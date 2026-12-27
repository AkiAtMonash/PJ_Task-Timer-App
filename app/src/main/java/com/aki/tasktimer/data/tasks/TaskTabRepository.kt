package com.aki.tasktimer.data.tasks

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aki.tasktimer.data.calendar.finishCalendarTask
import com.aki.tasktimer.data.model.Tag
import com.aki.tasktimer.domain.PjStyle
import com.aki.tasktimer.domain.TaskItem
import com.aki.tasktimer.domain.TaskKind
import com.aki.tasktimer.sync.D1Api
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

private val Context.taskTabDataStore: DataStore<Preferences> by preferencesDataStore(name = "task_tab")

/** サーバーから受け取った締切なしタスクの一覧と、PJ ごとの色・タグ。 */
data class TaskList(val items: List<TaskItem>, val styles: Map<String, PjStyle>)

/**
 * タスクタブの一覧の受け取りと、完了の届け出（knowledge-base 04_records/日報/adr/0003）。
 *
 * 一覧は Worker `life-logs-ingest` の GET /tasks/list から取る。取れなければ最後に取れた一覧を使う。
 * 完了は POST /tasks/done で届け、Mac がファイルを 99_trash へ移す。届けられなかったものは残して次に送り直す。
 * カレンダーのタスクは、端末の中の予定も完了の形に書き換える（Worker からは端末の予定番号で予定を探せないため）。
 * 認証はタイムログの送信と同じ合言葉（Worker の WEBHOOK_SECRET）。
 */
class TaskTabRepository(
    context: Context,
    private val secret: suspend () -> String?,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = D1Api.BASE_URL,
) {
    private val appContext = context.applicationContext
    private val store = appContext.taskTabDataStore

    /** 最後に取れた一覧。まだ一度も取れていなければ空。 */
    suspend fun cached(): TaskList =
        store.data.first()[KEY_LIST]?.let { runCatching { parse(JSONObject(it)) }.getOrNull() }
            ?: TaskList(emptyList(), emptyMap())

    /** サーバーから取り直す。取れたら保存して返す。取れなければ null。 */
    suspend fun refresh(): TaskList? = withContext(Dispatchers.IO) {
        val key = secret()?.takeIf { D1Api.isValidSecret(it) } ?: return@withContext null
        val request = Request.Builder().url("$baseUrl/tasks/list").header("X-Webhook-Secret", key).get().build()
        try {
            client.newCall(request).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val text = res.body?.string() ?: return@withContext null
                val list = parse(JSONObject(text))
                store.edit { it[KEY_LIST] = text }
                list
            }
        } catch (e: IOException) {
            null
        } catch (e: org.json.JSONException) {
            null
        }
    }

    /** 完了にしたタスク（端末の中だけで覚える）。サーバーの一覧からも消えるが、届くまでの間もここで隠す。 */
    suspend fun doneIds(): Set<String> = store.data.first()[KEY_DONE] ?: emptySet()

    /** 完了にする。端末で隠し、サーバーへ届ける（届かなければ次の [flushDone] で送り直す）。 */
    suspend fun markDone(item: RunningTask) {
        store.edit {
            it[KEY_DONE] = (it[KEY_DONE] ?: emptySet()) + item.id
            it[KEY_PENDING] = (it[KEY_PENDING] ?: emptySet()) + item.toJson().toString()
            if (item.kind == TaskKind.CALENDAR) {
                // 後で書き直しても完了した日が残るよう、日付も一緒に覚える。
                it[KEY_PENDING_CALENDAR] = (it[KEY_PENDING_CALENDAR] ?: emptySet()) + "${item.id}|${LocalDate.now()}"
            }
        }
        flushDone()
    }

    /** まだ書けていない完了をカレンダーへ書き、まだ届いていない完了をサーバーへ送る。 */
    suspend fun flushDone() = withContext(Dispatchers.IO) {
        // 圏外や合言葉が無いときも端末のカレンダーには書けるので、送信より先に済ませる。
        flushCalendar()
        val key = secret()?.takeIf { D1Api.isValidSecret(it) } ?: return@withContext
        val pending = store.data.first()[KEY_PENDING] ?: return@withContext
        for (raw in pending) {
            val sent = try {
                val request = Request.Builder()
                    .url("$baseUrl/tasks/done")
                    .header("X-Webhook-Secret", key)
                    .post(raw.toRequestBody(JSON))
                    .build()
                client.newCall(request).execute().use { it.isSuccessful }
            } catch (e: IOException) {
                false
            }
            if (sent) store.edit { it[KEY_PENDING] = (it[KEY_PENDING] ?: emptySet()) - raw }
        }
    }

    private suspend fun flushCalendar() {
        for (raw in store.data.first()[KEY_PENDING_CALENDAR] ?: return) {
            val eventId = raw.substringBefore('|').removePrefix("cal:").toLongOrNull()
            val doneOn = runCatching { LocalDate.parse(raw.substringAfter('|')) }.getOrNull()
            val settled = eventId == null || doneOn == null || appContext.finishCalendarTask(eventId, doneOn)
            if (settled) store.edit { it[KEY_PENDING_CALENDAR] = (it[KEY_PENDING_CALENDAR] ?: emptySet()) - raw }
        }
    }

    /** 並べ替えた PJ の順（端末の中だけで覚える）。 */
    suspend fun pjOrder(): List<String> =
        store.data.first()[KEY_PJ_ORDER]?.let { raw ->
            runCatching { JSONArray(raw).let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrNull()
        } ?: emptyList()

    suspend fun setPjOrder(pjs: List<String>) {
        store.edit { it[KEY_PJ_ORDER] = JSONArray(pjs).toString() }
    }

    /** いま計測中のタスクがタスクタブから始めたものなら、それ。評価画面の「このタスクは完了」に使う。 */
    suspend fun runningTask(): RunningTask? =
        store.data.first()[KEY_RUNNING]?.let { runCatching { RunningTask.fromJson(JSONObject(it)) }.getOrNull() }

    suspend fun setRunningTask(task: RunningTask?) {
        store.edit { if (task == null) it.remove(KEY_RUNNING) else it[KEY_RUNNING] = task.toJson().toString() }
    }

    companion object {
        private val KEY_LIST = stringPreferencesKey("list_json")
        private val KEY_DONE = stringSetPreferencesKey("done_ids")
        private val KEY_PENDING = stringSetPreferencesKey("pending_done")
        private val KEY_PENDING_CALENDAR = stringSetPreferencesKey("pending_calendar_done")
        private val KEY_RUNNING = stringPreferencesKey("running_task")
        private val KEY_PJ_ORDER = stringPreferencesKey("pj_order")
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun parse(json: JSONObject): TaskList {
            val items = json.optJSONArray("items") ?: JSONArray()
            val list = (0 until items.length()).mapNotNull { i ->
                val o = items.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                TaskItem(
                    id = id,
                    kind = TaskKind.FILE,
                    pj = o.optString("pj"),
                    name = o.optString("name").ifBlank { id.substringAfterLast('/').removeSuffix(".md") },
                    body = o.optString("body"),
                    meta = o.optString("meta"),
                )
            }
            val pj = json.optJSONObject("pj") ?: JSONObject()
            val styles = pj.keys().asSequence().mapNotNull { name ->
                val o = pj.optJSONObject(name) ?: return@mapNotNull null
                val tag = runCatching { Tag.valueOf(o.optString("tag")) }.getOrNull() ?: return@mapNotNull null
                val color = parseColor(o.optString("color")) ?: return@mapNotNull null
                name to PjStyle(tag, color)
            }.toMap()
            return TaskList(list, styles)
        }

        /** "#RRGGBB" → 0xFFRRGGBB */
        fun parseColor(hex: String): Long? {
            val h = hex.removePrefix("#")
            if (h.length != 6) return null
            return h.toLongOrNull(16)?.let { 0xFF000000 or it }
        }
    }
}

/** タスクタブから始めた、いま計測中のタスク。 */
data class RunningTask(val id: String, val kind: TaskKind, val name: String) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("kind", if (kind == TaskKind.CALENDAR) "calendar" else "file")
        .put("name", name)

    companion object {
        fun fromJson(o: JSONObject) = RunningTask(
            id = o.getString("id"),
            kind = if (o.optString("kind") == "calendar") TaskKind.CALENDAR else TaskKind.FILE,
            name = o.optString("name"),
        )
    }
}
