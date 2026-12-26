package com.aki.tasktimer.ui.home

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.aki.tasktimer.R
import com.aki.tasktimer.TaskTimerApp
import com.aki.tasktimer.ui.theme.TaskTimerTheme
import kotlinx.coroutines.*
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// MacroDroid が決済登録の応答をそのまま渡す。署名が合う直近の通知だけ表示する。
class PaymentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.aki.tasktimer.PAYMENT_RECORDED" ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val raw = intent.getStringExtra("response")?.takeIf { it.length <= 8192 } ?: return
        val notice = runCatching { JSONObject(raw).getJSONObject("data").getJSONObject("notice") }.getOrNull() ?: return
        val pending = goAsync()
        val app = context.applicationContext as TaskTimerApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val secret = app.container.settingsRepository.getToken()?.takeIf { it.isNotBlank() } ?: return@launch
                val text = notice.optString("text")
                val signature = runCatching { Base64.getDecoder().decode(notice.optString("signature")) }.getOrNull() ?: return@launch
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
                if (!MessageDigest.isEqual(mac.doFinal(("payment-notice:" + text).toByteArray()), signature)) return@launch
                val p = JSONObject(text)
                if (System.currentTimeMillis() - p.getLong("at") !in -60_000L..600_000L) return@launch
                val id = p.getString("id")
                val amount = yen(p.getInt("amount"))
                val manager = app.getSystemService(NotificationManager::class.java)
                val channel = "payment_edits"
                manager.createNotificationChannel(NotificationChannel(channel, "決済と立替", NotificationManager.IMPORTANCE_DEFAULT))
                val target = Intent(app, PaymentActivity::class.java).apply {
                    this.data = Uri.Builder().scheme("tasktimer").authority("payment").appendPath(id).build()
                }
                val open = PendingIntent.getActivity(app, 0, target, PendingIntent.FLAG_IMMUTABLE)
                val receive = p.getBoolean("receive")
                val notification = Notification.Builder(app, channel)
                    .setSmallIcon(R.drawable.ic_stat_timer).setAutoCancel(true)
                    .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open)
                    .setContentTitle(if (receive) "PayPayで${amount}受取" else "${p.getString("merchant")}　$amount")
                    .setContentText(if (receive) "立替分の調整は済んでる？" else "小銭への反映額を変更")
                    .build()
                manager.notify(id, 1, notification)
            } catch (_: SecurityException) {
                // 登録後に通知権限が外れた場合も明細には残る。
            } catch (_: java.io.IOException) {
                // 端末の設定が読み出せない間は通知を出さない。
            } finally {
                pending.finish()
            }
        }
    }
}

class PaymentActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = (application as TaskTimerApp).container.paymentSummaryRepository
        val id = intent.data?.lastPathSegment
        setContent {
            TaskTimerTheme {
                val latest by repo.latest.collectAsState()
                var attempt by remember { mutableIntStateOf(0) }
                var ready by remember { mutableStateOf<Boolean?>(null) }
                LaunchedEffect(attempt) { ready = repo.refresh() != null }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        val summary = latest?.summary
                        if (ready == true && summary != null) {
                            val found = summary.daily.any { day -> day.items.any { it.id == id } }
                            if (!found) {
                                val received = summary.todayPayments.any { it.id == id && it.kind == "receive" }
                                Text(if (received) "立替分は支払った日の明細から調整できます（今月分のみ）"
                                    else "この明細は今月の編集対象にありません")
                            }
                            PaymentSheet(summary, if (found) id else null)
                        } else if (ready == false) {
                            Button(onClick = { ready = null; attempt++ }) { Text("明細を再読み込み") }
                        } else CircularProgressIndicator()
                        TextButton(onClick = { finish() }) { Text("閉じる") }
                    }
                }
            }
        }
    }
}
