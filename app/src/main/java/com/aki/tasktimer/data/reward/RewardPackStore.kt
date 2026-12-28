package com.aki.tasktimer.data.reward

import android.content.Context
import com.aki.tasktimer.sync.MarkWorker
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aki.tasktimer.domain.PACKS_PER_REWARD
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

// DataStore はプロセスに 1 つ。トップレベルで宣言するのが公式の作法。
private val Context.rewardPackDataStore: DataStore<Preferences> by preferencesDataStore(name = "reward_pack")

/**
 * 褒美パックの未開封の数と図鑑（持っているカード・ポイント・開けた弾）の置き場。
 * Pixel の中だけに残す。D1 や Notion には送らない（docs/07_REWARD_PACK.md §1）。
 * Room は使わない（DB の version を上げないため）。
 */
class RewardPackStore(context: Context) {

    private val app = context.applicationContext
    private val store = app.rewardPackDataStore

    fun observeUnopened(): Flow<Int> =
        store.data.map { it[KEY_UNOPENED] ?: 0 }.distinctUntilChanged()

    suspend fun getUnopened(): Int = store.data.first()[KEY_UNOPENED] ?: 0

    /** パックを 1 回分（同じ弾を 3 パック）足す。 */
    suspend fun addUnopened() {
        store.edit { it[KEY_UNOPENED] = (it[KEY_UNOPENED] ?: 0) + PACKS_PER_REWARD }
    }

    /** パックの画面（WebView）に渡す初期状態。未開封の数と図鑑を 1 つの JSON にする。 */
    suspend fun loadForWeb(): String {
        val prefs = store.data.first()
        val dex = prefs[KEY_DEX]?.let { runCatching { JSONObject(it) }.getOrNull() }
        return JSONObject().apply {
            put("unopened", prefs[KEY_UNOPENED] ?: 0)
            put("own", dex?.optJSONObject("own") ?: JSONObject())
            put(
                "pts",
                dex?.optJSONObject("pts")
                    ?: JSONObject().put("A", 0).put("B", 0).put("C", 0),
            )
            put("opened", dex?.optJSONArray("opened") ?: JSONArray())
            put("marks", dex?.optJSONArray("marks") ?: JSONArray())
            put("waiting", pending(prefs).length() > 0)
            put(
                "packs",
                prefs[KEY_PACKS]?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray(),
            )
        }.toString()
    }

    /**
     * パックの画面（WebView）から返ってきた状態を保存する。
     * unopened はホームのボタン用にも別のキーへ持つ。図鑑の中身はそのまま JSON で控える。
     */
    suspend fun saveFromWeb(json: String) {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return
        val unopened = obj.optInt("unopened", -1).takeIf { it >= 0 }
        val dex = JSONObject().apply {
            put("own", obj.optJSONObject("own") ?: JSONObject())
            put("pts", obj.optJSONObject("pts") ?: JSONObject())
            put("opened", obj.optJSONArray("opened") ?: JSONArray())
        }
        val packs = obj.optJSONArray("packs")
        store.edit { prefs ->
            if (unopened != null) prefs[KEY_UNOPENED] = unopened
            // ほかの画面保存では、同期で届いた星を古い画面の内容で上書きしない。
            val marks = current(prefs)
            val no = obj.optString("changed")
            if (no.isNotEmpty()) {
                val on = obj.getBoolean("on")
                if (on) marks.add(no) else marks.remove(no)
                prefs[KEY_PENDING] = pending(prefs).put(no, on).toString()
            }
            prefs[KEY_DEX] = dex.put("marks", JSONArray(marks)).toString()
            if (packs != null) prefs[KEY_PACKS] = packs.toString()
        }
        if (obj.optString("changed").isNotEmpty()) MarkWorker.request(app)
    }

    private fun current(prefs: Preferences): MutableSet<String> {
        val marks = JSONObject(prefs[KEY_DEX] ?: "{}").optJSONArray("marks") ?: JSONArray()
        return (0 until marks.length()).mapTo(linkedSetOf()) { marks.getString(it) }
    }

    // 旧版の星も初回に限って送る。
    private fun pending(prefs: Preferences) = prefs[KEY_PENDING]?.let { JSONObject(it) }
        ?: JSONObject().apply { current(prefs).forEach { put(it, true) } }

    suspend fun changes(): JSONObject = pending(store.data.first())

    val markState = store.data.map { prefs ->
        JSONObject().put("marks", JSONArray(current(prefs))).put("waiting", pending(prefs).length() > 0).toString()
    }.distinctUntilChanged()

    suspend fun receive(sent: JSONObject, remote: JSONArray) {
        store.edit { prefs ->
            val left = pending(prefs)
            for (no in sent.keys()) {
                if (sent.get(no) == left.opt(no)) left.remove(no)
            }
            val result = (0 until remote.length()).mapTo(linkedSetOf()) { remote.getString(it) }
            for (no in left.keys()) {
                if (left.getBoolean(no)) result.add(no) else result.remove(no)
            }
            prefs[KEY_PENDING] = left.toString()
            prefs[KEY_DEX] = JSONObject(prefs[KEY_DEX] ?: "{}").put("marks", JSONArray(result)).toString()
        }
    }

    private companion object {
        val KEY_PENDING = stringPreferencesKey("mark_changes")
        val KEY_UNOPENED = intPreferencesKey("unopened")
        val KEY_DEX = stringPreferencesKey("dex")
        val KEY_PACKS = stringPreferencesKey("packs")
    }
}
