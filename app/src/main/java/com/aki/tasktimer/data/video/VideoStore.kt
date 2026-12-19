package com.aki.tasktimer.data.video

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.camera.video.MediaStoreOutputOptions
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** DB の videoPath が端末のムービー（MediaStore）を指すか。false なら旧来のファイルの絶対パス。 */
fun isContentRef(ref: String): Boolean = ref.startsWith("content://")

/**
 * 評価画面の2秒動画の置き場。
 *
 * 端末の Movies/TaskTimer に置く。以前はアプリ専用の filesDir に置いていたが、
 * ギャラリーから見えず、アンインストールで消えてしまうため移した。
 * 自分で作った動画の保存と削除だけなので、ストレージの権限は要らない。
 * 1 セッション 1 本。撮り直したときとフローをキャンセルしたときに消す。
 *
 * DB の videoPath には content:// の URI を入れる。引っ越しに失敗した古い動画は
 * 絶対パスのまま残るので、どちらの形も扱う（[isContentRef]）。
 */
class VideoStore(context: Context) {

    private val resolver = context.contentResolver
    private val packageName = context.packageName
    private val legacyDirectory = File(context.filesDir, "videos")

    /** これより後に作られた行は今まさに撮っている動画かもしれないので、掃除の対象にしない。 */
    private val createdAtSeconds = System.currentTimeMillis() / 1000

    /** 新しい録画先。ファイル名だけでいつのどのセッションか分かるようにしておく。 */
    fun newOutputOptions(sessionId: Long): MediaStoreOutputOptions {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return MediaStoreOutputOptions.Builder(resolver, COLLECTION)
            .setContentValues(baseValues("TaskTimer_${timestamp}_s$sessionId"))
            .build()
    }

    fun delete(ref: String?) {
        if (ref.isNullOrBlank()) return
        runCatching {
            if (isContentRef(ref)) resolver.delete(Uri.parse(ref), null, null) else File(ref).delete()
        }
    }

    /**
     * アプリ専用の場所にある今までの動画をムービーへ移す。アプリ起動時、[cleanupOrphans] より前に呼ぶ。
     *
     * DB の付け替えが済むまで元のファイルは消さない。途中で失敗した動画は元のまま残り、次の起動でやり直す。
     */
    suspend fun migrateLegacy(
        referenced: Collection<String>,
        replaceRef: suspend (oldRef: String, newRef: String) -> Unit,
    ) {
        referenced.filterNot(::isContentRef).distinct().forEach { oldRef ->
            val source = File(oldRef)
            if (!source.isFile) return@forEach
            var inserted: Uri? = null
            try {
                val uri = checkNotNull(insertPending(source))
                inserted = uri
                checkNotNull(resolver.openOutputStream(uri)).use { output ->
                    source.inputStream().use { it.copyTo(output) }
                }
                val published = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                check(resolver.update(uri, published, null, null) == 1)
                replaceRef(oldRef, uri.toString())
            } catch (e: Exception) {
                delete(inserted?.toString())
                return@forEach
            }
            runCatching { source.delete() }
        }
    }

    /**
     * DB から参照されていない動画を消す。アプリ起動時に呼ぶ。
     * 録画中にプロセスが死んだときなどに残る孤児を掃除するため。
     */
    fun cleanupOrphans(referenced: Set<String>) {
        legacyDirectory.listFiles()?.forEach { file ->
            if (file.absolutePath !in referenced) runCatching { file.delete() }
        }
        cleanupMediaStoreOrphans(referenced)
    }

    /** このアプリが Movies/TaskTimer に作った動画だけを見る。他のアプリやフォルダの動画には触らない。 */
    private fun cleanupMediaStoreOrphans(referenced: Set<String>) {
        // URI の書き方の揺れで消してしまわないよう、文字列ではなく番号で比べる。
        val referencedIds = referenced.filter(::isContentRef).map { ContentUris.parseId(Uri.parse(it)) }.toSet()
        val query = Bundle().apply {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Video.Media.RELATIVE_PATH} = ? AND " +
                    "${MediaStore.Video.Media.OWNER_PACKAGE_NAME} = ? AND " +
                    "${MediaStore.Video.Media.DATE_ADDED} < ? AND " +
                    "${MediaStore.Video.Media.DATE_ADDED} >= ?",
            )
            putStringArray(
                ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(
                    "$RELATIVE_PATH/",
                    packageName,
                    createdAtSeconds.toString(),
                    (createdAtSeconds - ORPHAN_WINDOW_SECONDS).toString(),
                ),
            )
            // 録画の途中で落ちた動画は「保留中」のまま残り、ふつうの検索には出てこない。
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        }
        val orphanIds = buildList {
            resolver.query(COLLECTION, arrayOf(MediaStore.Video.Media._ID), query, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    if (id !in referencedIds) add(id)
                }
            }
        }
        orphanIds.forEach { delete(ContentUris.withAppendedId(COLLECTION, it).toString()) }
    }

    private fun insertPending(source: File): Uri? = resolver.insert(
        COLLECTION,
        baseValues(source.nameWithoutExtension).apply {
            put(MediaStore.Video.Media.DATE_TAKEN, source.lastModified())
            put(MediaStore.Video.Media.IS_PENDING, 1)
        },
    )

    private fun baseValues(displayName: String) = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        put(MediaStore.Video.Media.RELATIVE_PATH, RELATIVE_PATH)
    }

    private companion object {
        const val RELATIVE_PATH = "Movies/TaskTimer"

        /**
         * 掃除するのはここ数日に作られた動画だけ。撮り直し・キャンセル・録画中に落ちた動画は
         * すぐ次の起動で見つかる。「データを消去」で DB が空になっても、
         * それより前の動画をギャラリーから消してしまわないようにする。
         */
        const val ORPHAN_WINDOW_SECONDS = 3L * 24 * 60 * 60
        val COLLECTION: Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }
}
