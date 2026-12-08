package com.aki.tasktimer.sync

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Worker `life-logs-ingest` の POST /timelogs/upsert を呼ぶ薄いラッパ。
 * 認証は X-Webhook-Secret ヘッダー（Worker の WEBHOOK_SECRET と同じ値）。
 * 結果は Notion 時代と同じ [NotionResult] の 3 択に畳む（送信側の分岐をそのまま使うため）。
 */
class D1Api(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = BASE_URL,
) {

    suspend fun upsert(secret: String, rows: List<JSONObject>): NotionResult = withContext(Dispatchers.IO) {
        // ヘッダーに使えない文字（全角・かななど）が混ざると OkHttp は値ごと例外文に書き出す。
        // 合言葉がログに残らないよう、組み立て前に弾いて中身を含まないエラーにする。
        if (!isValidSecret(secret)) {
            return@withContext NotionResult.ClientError(0, "合言葉に使えない文字が含まれています。入れ直してください")
        }
        val request = Request.Builder()
            .url("$baseUrl/timelogs/upsert")
            .post(D1Payload.body(rows).toString().toRequestBody(JSON))
            .header("X-Webhook-Secret", secret)
            .header("Content-Type", "application/json")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> NotionResult.Ok(rows.first().optString("id"))
                    response.code == 429 || response.code >= 500 ->
                        NotionResult.Retryable("HTTP ${response.code}: ${summarize(text)}")
                    else ->
                        NotionResult.ClientError(response.code, "HTTP ${response.code}: ${summarize(text)}")
                }
            }
        } catch (e: IOException) {
            NotionResult.Retryable("通信エラー: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun summarize(body: String): String {
        val message = runCatching { JSONObject(body).optString("message") }.getOrDefault("")
        val text = message.ifBlank { body }
        return if (text.length > MAX_ERROR_LENGTH) text.take(MAX_ERROR_LENGTH) + "…" else text
    }

    companion object {
        /** HTTP ヘッダーに載せられる、目に見える ASCII 文字だけか。 */
        fun isValidSecret(secret: String): Boolean =
            secret.isNotEmpty() && secret.all { it in '!'..'~' }

        const val BASE_URL = "https://life-logs-ingest.pj-mylink.workers.dev"
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private const val MAX_ERROR_LENGTH = 300
    }
}
