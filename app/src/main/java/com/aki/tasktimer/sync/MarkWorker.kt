package com.aki.tasktimer.sync

import android.content.Context
import androidx.work.*
import com.aki.tasktimer.TaskTimerApp
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.UnknownHostException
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
    // テザリングの親機では .local が引けない場合がある。探索にはカード番号も認証情報も含めない。
    // 応答したアドレスでも従来のMac名と専用証明書でHTTPSを検証する。
    private fun findMac(host: String): List<InetAddress> {
        val found = linkedSetOf<InetAddress>()
        try {
            val targets = NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.name.startsWith("wlan") }
                .flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast }.distinct()
            if (targets.isNotEmpty()) DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 900
                val bytes = "buddy-marks-v1?".toByteArray()
                for (target in targets) {
                    try {
                        socket.send(DatagramPacket(bytes, bytes.size, target, 3198))
                    } catch (_: IOException) { continue }
                }
                val reply = DatagramPacket(ByteArray(32), 32)
                socket.receive(reply)
                if (reply.port == 3198 && String(reply.data, 0, reply.length) == "buddy-marks-v1!") {
                    found.add(reply.address)
                }
            }
        } catch (_: IOException) { /* 通常のWi-Fiでは .local でも探す */ }
        if (found.isEmpty()) {
            try {
                found.addAll(InetAddress.getAllByName(host))
            } catch (_: UnknownHostException) {
                val last = applicationContext.assets.open("mark-address.txt").bufferedReader().use { it.readText().trim() }
                if (last.isNotBlank()) found.add(InetAddress.getByName(last))
            }
        }
        if (found.isEmpty()) throw UnknownHostException()
        return found.toList()
    }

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
                .dns(object : okhttp3.Dns {
                    override fun lookup(hostname: String) = findMac(hostname)
                })
                .followRedirects(false).callTimeout(8, TimeUnit.SECONDS).build()
            val request = Request.Builder().url(pair[0])
                .header("Authorization", "Bearer " + pair[1])
                .post(changes.toString().toRequestBody("application/json".toMediaType())).build()
            val call = client.newCall(request)
            call.execute().use { response ->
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
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork("buddy-marks", ExistingWorkPolicy.REPLACE, work)
        }
    }
}
