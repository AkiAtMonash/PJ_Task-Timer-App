package com.aki.tasktimer.sync

import android.content.Context
import androidx.work.*
import com.aki.tasktimer.TaskTimerApp
import java.io.IOException
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** 対戦用Macにだけ接続。タスクの送信設定・記録・所持枚数は使わない。 */
class MarkWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = (applicationContext as TaskTimerApp).container.rewardPackStore
        val changes = store.changes()
        try {
            val pair = applicationContext.assets.open("mark-pair.txt").bufferedReader().use { it.readText() }.split("\n", limit = 3)
            val cert = CertificateFactory.getInstance("X.509").generateCertificate(pair[2].byteInputStream())
            val keys = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null)
                setCertificateEntry("buddy", cert)
            }
            val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(keys)
            }.trustManagers.filterIsInstance<X509TrustManager>().single()
            val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
            val client = OkHttpClient.Builder().sslSocketFactory(tls.socketFactory, trust)
                .followRedirects(false).callTimeout(8, TimeUnit.SECONDS).build()
            val request = Request.Builder().url(pair[0])
                .header("Authorization", "Bearer " + pair[1])
                .post(changes.toString().toRequestBody("application/json".toMediaType())).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException()
                store.receive(changes, JSONObject(response.body!!.string()).getJSONArray("marks"))
            }
            Result.success()
        } catch (_: IOException) {
            if (changes.length() > 0) Result.retry() else Result.success()
        }
    }

    companion object {
        fun request(context: Context) {
            val work = OneTimeWorkRequestBuilder<MarkWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork("buddy-marks", ExistingWorkPolicy.REPLACE, work)
        }
    }
}
