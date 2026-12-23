package com.aki.tasktimer.data.payments

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aki.tasktimer.domain.PaymentSummary
import com.aki.tasktimer.domain.PaymentSummaryRules
import com.aki.tasktimer.sync.D1Api
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.aki.tasktimer.domain.PaymentItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

private val Context.paymentDataStore: DataStore<Preferences> by preferencesDataStore(name = "payment_summary")

/** 端末に控えた集計と、それを取れた時刻。 */
data class CachedPaymentSummary(val summary: PaymentSummary, val fetchedAt: Long)

/**
 * ホームの決済の欄に出す、今月の集計の受け取り（TaskTimer ADR 0003、決済確認 ADR 0017）。
 *
 * Worker `life-logs-ingest` の GET /payments/summary が月1行の集計を返すだけなので、
 * 60 秒ごとに取りに行っても D1 の読み取りは1回1行で済む。
 * 取れたら端末に控え、取れないときは最後の値を「〇時点」として出す。
 * 認証はタイムログの送信と同じ合言葉（Worker の WEBHOOK_SECRET）。
 */
class PaymentSummaryRepository(
    context: Context,
    private val secret: suspend () -> String?,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = D1Api.BASE_URL,
) {
    private val store = context.applicationContext.paymentDataStore

    suspend fun cached(): CachedPaymentSummary? {
        val prefs = store.data.first()
        val text = prefs[KEY_JSON] ?: return null
        val at = prefs[KEY_AT] ?: return null
        return runCatching { CachedPaymentSummary(PaymentSummaryRules.parse(JSONObject(text)), at) }.getOrNull()
    }

    private val lock = Mutex()
    private val updates = MutableStateFlow<CachedPaymentSummary?>(null)
    val latest: kotlinx.coroutines.flow.StateFlow<CachedPaymentSummary?> = updates

    suspend fun refresh(now: Long = System.currentTimeMillis()) = fetch(now, null)

    suspend fun saveShare(item: PaymentItem, amount: Int): Boolean {
        if (!item.editable || amount !in 0..item.original) return false
        val body = JSONObject().put("id", item.id).put("amount", amount).put("original", item.original)
        val saved = fetch(System.currentTimeMillis(), body) ?: return false
        return saved.summary.daily.any { day -> day.items.any { it.id == item.id && it.amount == amount } }
    }

    private suspend fun fetch(now: Long, body: JSONObject?): CachedPaymentSummary? = lock.withLock {
        withContext(Dispatchers.IO) {
            val key = secret()?.takeIf { D1Api.isValidSecret(it) } ?: return@withContext null
            val request = Request.Builder().header("X-Webhook-Secret", key).apply {
                if (body == null) url("$baseUrl/payments/summary")
                else url("$baseUrl/payments/share").post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            }.build()
            try {
                client.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) return@withContext null
                    val text = res.body?.string() ?: return@withContext null
                    val summary = PaymentSummaryRules.parse(JSONObject(text))
                    if (summary.today.isBlank()) return@withContext null
                    store.edit {
                        it[KEY_JSON] = text
                        it[KEY_AT] = now
                    }
                    CachedPaymentSummary(summary, now).also { updates.value = it }
                }
            } catch (e: IOException) {
                null
            } catch (e: org.json.JSONException) {
                null
            }
        }
    }

    /**
     * 稼ぐ日を1日ぶん登録する（決済確認 ADR 0019）。amount が null なら解除。
     * 成功したら true。呼ぶ側は続けて refresh() で集計を取り直す。
     */
    suspend fun savePlan(day: Int, amount: Int?): Boolean = withContext(Dispatchers.IO) {
        val key = secret()?.takeIf { D1Api.isValidSecret(it) } ?: return@withContext false
        val body = JSONObject().put("day", day).put("amount", amount ?: JSONObject.NULL).toString()
        val request = Request.Builder()
            .url("$baseUrl/payments/plans")
            .header("X-Webhook-Secret", key)
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        try {
            client.newCall(request).execute().use { res -> res.isSuccessful }
        } catch (e: IOException) {
            false
        }
    }

    companion object {
        private val KEY_JSON = stringPreferencesKey("summary_json")
        private val KEY_AT = longPreferencesKey("fetched_at")
    }
}
