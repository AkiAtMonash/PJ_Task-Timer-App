package com.aki.tasktimer.data.reward

import android.content.Context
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

    private val store = context.applicationContext.rewardPackDataStore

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
            put("style", dex?.optString("style", "A") ?: "A")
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
            put("marks", obj.optJSONArray("marks") ?: JSONArray())
            put("style", obj.optString("style", "A") ?: "A")
        }.toString()
        val packs = obj.optJSONArray("packs")
        store.edit { prefs ->
            if (unopened != null) prefs[KEY_UNOPENED] = unopened
            prefs[KEY_DEX] = dex
            if (packs != null) prefs[KEY_PACKS] = packs.toString()
        }
    }

    private companion object {
        val KEY_UNOPENED = intPreferencesKey("unopened")
        val KEY_DEX = stringPreferencesKey("dex")
        val KEY_PACKS = stringPreferencesKey("packs")
    }
}
