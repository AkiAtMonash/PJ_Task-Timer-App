package com.aki.tasktimer.block

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.aki.tasktimer.MainActivity
import com.aki.tasktimer.TaskTimerApp
import com.aki.tasktimer.data.model.Session
import com.aki.tasktimer.domain.DismissedOccurrence
import com.aki.tasktimer.domain.deadlineMillis
import com.aki.tasktimer.domain.guardDecision
import com.aki.tasktimer.domain.GuardDecision
import com.aki.tasktimer.timer.OverdueNotifications
import com.aki.tasktimer.ui.overdue.OverdueActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

/**
 * 超過している間だけ生きるサービス。バイブ・覆い・常駐通知の生殺与奪をここに集約する。
 *
 * 状態は DB から導く（docs/02_ARCHITECTURE.md 5.1）：
 * - 「進行中セッションが期限を過ぎている」間だけ動く
 * - 次のタスクが始まる（進行中の id が変わる）か、延長で期限が未来になれば、自分で止まる
 * - 「タスクを終了する」を押したか（acknowledged）だけはメモリ内で持つ。
 *   押したらバイブは止めるが、覆いは次のタスクが始まるまで続ける
 * - 終了フロー中（completionFlow）はアラートを出さず、他アプリやホームに行ったときだけ覆う
 *
 * 覆いは自アプリの画面が前面のときは外し、他アプリやホームに行ったら被せる。
 */
class OverdueGuardService : Service() {

    private val container by lazy { (application as TaskTimerApp).container }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var overlay: OverlayView? = null
    private var watchJob: Job? = null
    private var acknowledged = false
    private var vibrating = false
    private var lastForeground: Boolean? = null
    private var lastNotifiedQuiet: Boolean? = null
    private var broughtBackOnce = false

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * 画面の ON/OFF。電源ボタンで画面を消すと Android がバイブを止めてしまうので、
     * 画面が消えた／点いたタイミングで鳴らし直す（Aki の要望：電源ボタンで止まらない）。
     */
    private val screenState = kotlinx.coroutines.flow.MutableStateFlow(0L)
    private val screenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenState.value = System.currentTimeMillis()
            if (vibrating && !isQuiet()) {
                scope.launch {
                    delay(400)
                    if (vibrating && !isQuiet()) container.vibration.startRepeating()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(
            screenReceiver,
            android.content.IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
        )
        // 覆いの準備に失敗しても（機種差など）サービス自体は落とさない。バイブと通知だけで続行する。
        overlay = runCatching {
            OverlayView(
                context = this,
                onTap = ::bringBack,
                onEmergencyExit = ::emergencyStop,
            )
        }.onFailure { Log.w(TAG, "覆いを準備できませんでした", it) }.getOrNull()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 起動から 5 秒以内に startForeground を呼ばないと ANR で殺される（docs/05 2.3）。何より先に呼ぶ。
        val finishing = container.completionFlow.active.value
        val quiet = acknowledged || finishing
        ServiceCompat.startForeground(
            this,
            OverdueNotifications.ID_GUARD,
            OverdueNotifications.guard(this, quiet = quiet, finishing = finishing),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        lastNotifiedQuiet = quiet

        when (intent?.action) {
            ACTION_OVERDUE -> {
                // 超過画面が出ている＝まだ答えていない。間違えて「タスクを終了する」を押して
                // 評価画面から戻ってきたときも、ここで「答える前」に戻す。
                acknowledged = false
                startWatching()
            }
            ACTION_FINISHING -> {
                // 終了フロー中。フラグは completionFlow が持つので、ここでは観測を始めるだけ。
                startWatching()
            }
            ACTION_RECHECK -> startWatching()
            ACTION_ACKNOWLEDGE -> {
                acknowledged = true
                startWatching()
            }
            ACTION_BRING_BACK -> {
                startWatching()
                bringBack()
            }
            ACTION_EMERGENCY_STOP -> emergencyStop()
            else -> startWatching()
        }
        return START_NOT_STICKY
    }

    /** バイブを止めてよいか。応答済みか、終了フロー中なら true。 */
    private fun isQuiet(): Boolean = acknowledged || container.completionFlow.active.value

    private fun startWatching() {
        if (watchJob != null) return
        val settings = container.settingsRepository
        watchJob = scope.launch {
            combine(
                combine(
                    container.sessionRepository.observeRunningSession(),
                    settings.observeBlockEnabled(),
                    settings.observeDismissedOccurrence(),
                ) { session, blockEnabled, dismissed -> Triple(session, blockEnabled, dismissed) },
                container.foregroundTracker.isForeground,
                container.completionFlow.active,
                ticker(),
            ) { base, foreground, completionFlowActive, now ->
                Snapshot(
                    session = base.first,
                    blockEnabled = base.second,
                    dismissed = base.third,
                    foreground = foreground,
                    completionFlowActive = completionFlowActive,
                    now = now,
                )
            }.collect { apply(it) }
        }
    }

    private fun apply(s: Snapshot) {
        val decision = guardDecision(
            session = s.session,
            now = s.now,
            blockEnabled = s.blockEnabled,
            dismissed = s.dismissed,
            completionFlowActive = s.completionFlowActive,
        )
        if (decision == GuardDecision.NONE) {
            // 次のタスクが始まった／延長した／非常口で閉じた。役目終了。
            stopAll()
            return
        }

        // 終了フロー中は、すでに出ている全画面通知も消す。
        if (s.completionFlowActive) {
            OverdueNotifications.cancelFullScreen(this)
        }

        val quiet = acknowledged || s.completionFlowActive

        // バイブ：応答（タスクを終了する／延長）まで鳴らし続ける。
        // 自アプリが前面から外れた瞬間（電源ボタンで画面が消えた等）にも鳴らし直す。
        // 終了フロー中と応答後は鳴らさない。
        if (!quiet && (!vibrating || s.foreground != lastForeground)) {
            container.vibration.startRepeating()
            vibrating = true
        } else if (quiet && vibrating) {
            container.vibration.stop()
            vibrating = false
        }
        lastForeground = s.foreground

        // 覆い：強制力 ON で、権限があり、自アプリが前面でないときだけ。
        // 終了フロー中はアラートを出さない代わりに、他アプリやホームに行ったときだけ覆う。
        val wantsBlock = decision == GuardDecision.ALERT || decision == GuardDecision.BLOCK_ONLY
        val shouldCover = wantsBlock &&
            s.blockEnabled &&
            Settings.canDrawOverlays(this) &&
            !s.foreground
        val ov = overlay ?: return
        if (shouldCover && !ov.isShowing) {
            ov.show()
            // 最初に覆いを出したとき、超過画面を前に持ってくることを 1 回だけ試す。
            // 終了フロー中と応答後は、覆いをタップして戻ってもらう（勝手に画面を奪わない）。
            if (!broughtBackOnce && !quiet) {
                broughtBackOnce = true
                bringBack()
            }
        } else if (!shouldCover && ov.isShowing) {
            ov.hide()
        }

        if (lastNotifiedQuiet != quiet) {
            lastNotifiedQuiet = quiet
            NotificationManagerCompat.from(this)
                .notify(
                    OverdueNotifications.ID_GUARD,
                    OverdueNotifications.guard(
                        this,
                        quiet = quiet,
                        finishing = s.completionFlowActive,
                    ),
                )
        }
    }

    /** 覆いのタップ／通知のタップ：まだ答えていなければ超過画面、答えた後なら切り替えフローへ。 */
    private fun bringBack() {
        val quiet = isQuiet()
        val intent = if (!quiet) {
            Intent(this, OverdueActivity::class.java)
        } else {
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_SWITCH, true)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "画面を前に出せませんでした", e)
        }
    }

    /** 非常口。この超過の 1 回分を記憶して、次に自分で切り替えるまで何もしない。 */
    private fun emergencyStop() {
        scope.launch {
            runCatching {
                val session: Session? = container.sessionRepository.getRunningSession()
                if (session != null) {
                    container.settingsRepository.setDismissedOccurrence(
                        DismissedOccurrence(
                            sessionId = session.id,
                            deadlineMillis = deadlineMillis(session.startedAt, session.totalPlannedMinutes),
                        ),
                    )
                }
            }
            stopAll()
        }
    }

    private fun stopAll() {
        watchJob?.cancel()
        watchJob = null
        container.vibration.stop()
        vibrating = false
        overlay?.hide()
        OverdueNotifications.cancelFullScreen(this)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        watchJob?.cancel()
        container.vibration.stop()
        overlay?.hide()
        scope.cancel()
        super.onDestroy()
    }

    private fun ticker() = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000)
        }
    }

    private data class Snapshot(
        val session: Session?,
        val blockEnabled: Boolean,
        val dismissed: DismissedOccurrence?,
        val foreground: Boolean,
        val completionFlowActive: Boolean,
        val now: Long,
    )

    companion object {
        const val ACTION_OVERDUE = "com.aki.tasktimer.action.OVERDUE"
        const val ACTION_FINISHING = "com.aki.tasktimer.action.FINISHING"
        const val ACTION_ACKNOWLEDGE = "com.aki.tasktimer.action.ACKNOWLEDGE"
        const val ACTION_RECHECK = "com.aki.tasktimer.action.RECHECK"
        const val ACTION_BRING_BACK = "com.aki.tasktimer.action.BRING_BACK"
        const val ACTION_EMERGENCY_STOP = "com.aki.tasktimer.action.EMERGENCY_STOP"
        private const val TAG = "OverdueGuardService"

        fun intent(context: Context, action: String): Intent =
            Intent(context, OverdueGuardService::class.java).setAction(action)
    }
}
