package com.aki.tasktimer.data.video

import android.content.Context
import java.io.File

/**
 * 評価画面の2秒動画の置き場。
 *
 * アプリ専用の filesDir に置く。他アプリからは見えず、アンインストールで消える。
 * 1 セッション 1 本。撮り直したときとフローをキャンセルしたときに消す。
 */
class VideoStore(context: Context) {

    private val directory: File = File(context.filesDir, "videos").apply { mkdirs() }

    /** 新しい録画先。ファイル名だけでどのセッションか分かるようにしておく。 */
    fun newFile(sessionId: Long): File =
        File(directory, "session_${sessionId}_${System.currentTimeMillis()}.mp4")

    fun delete(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    /**
     * DB から参照されていない動画を消す。アプリ起動時に呼ぶ。
     * 録画中にプロセスが死んだときなどに残る孤児を掃除するため。
     */
    fun cleanupOrphans(referenced: Set<String>) {
        directory.listFiles()?.forEach { file ->
            if (file.absolutePath !in referenced) runCatching { file.delete() }
        }
    }
}
