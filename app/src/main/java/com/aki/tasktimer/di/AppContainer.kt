package com.aki.tasktimer.di

import com.aki.tasktimer.data.tasks.TaskTabRepository
import com.aki.tasktimer.data.payments.CoinPileStore
import com.aki.tasktimer.data.payments.PaymentSummaryRepository
import android.content.Context
import com.aki.tasktimer.block.AppForegroundTracker
import com.aki.tasktimer.data.db.TaskTimerDatabase
import com.aki.tasktimer.data.db.dao.SessionDao
import com.aki.tasktimer.data.db.dao.SyncQueueDao
import com.aki.tasktimer.data.prefs.SettingsRepository
import com.aki.tasktimer.data.prefs.TokenCipher
import com.aki.tasktimer.data.reward.RewardPackStore
import com.aki.tasktimer.data.repository.PresetRepository
import com.aki.tasktimer.data.repository.SessionRepository
import com.aki.tasktimer.data.video.VideoStore
import com.aki.tasktimer.permission.PermissionChecker
import com.aki.tasktimer.sync.D1Api
import com.aki.tasktimer.sync.SyncRepository
import com.aki.tasktimer.sync.SyncTrigger
import com.aki.tasktimer.sync.WorkManagerSyncTrigger
import com.aki.tasktimer.timer.AlarmScheduler
import com.aki.tasktimer.timer.DeadlineScheduler
import com.aki.tasktimer.timer.Vibration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 手動 DI のコンテナ（docs/02_ARCHITECTURE.md 2 章）。
 * **Hilt は入れない。** 単一モジュールの個人アプリにはこれで足りる。
 *
 * by lazy にしているのは、DB ファイルのオープンをアプリ起動の同期処理から外すため。
 * Application.onCreate を重くすると起動が目に見えて遅くなる。
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    /** 画面に紐づかない仕事（起動時の送信キック等）用。プロセスが生きている間ずっと有効。 */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 自アプリの画面が前面か。Application.onCreate で登録される。 */
    val foregroundTracker = AppForegroundTracker()

    /** 終了フロー（評価〜次のタスク開始）が開いているか。超過のアラートを抑えて覆いだけ残すために使う。 */
    val completionFlow = CompletionFlowState()

    private val database: TaskTimerDatabase by lazy { TaskTimerDatabase.build(appContext) }

    // Worker が直接 DAO を使うので公開する。画面からは Repository 経由で触ること。
    val sessionDao: SessionDao by lazy { database.sessionDao() }
    val syncQueueDao: SyncQueueDao by lazy { database.syncQueueDao() }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(appContext, TokenCipher())
    }

    val syncTrigger: SyncTrigger by lazy { WorkManagerSyncTrigger(appContext) }

    val deadlineScheduler: DeadlineScheduler by lazy { AlarmScheduler(appContext) }

    val d1Api: D1Api by lazy { D1Api() }

    val vibration: Vibration by lazy { Vibration(appContext) }

    val permissionChecker: PermissionChecker by lazy { PermissionChecker(appContext) }

    val sessionRepository: SessionRepository by lazy {
        SessionRepository(
            sessionDao = sessionDao,
            isSyncEnabled = { settingsRepository.isSyncEnabled() },
            syncTrigger = syncTrigger,
            deadlineScheduler = deadlineScheduler,
        )
    }

    val presetRepository: PresetRepository by lazy { PresetRepository(database.presetDao()) }

    /** 候補画面の「タスク」タブの一覧と完了の届け出。合言葉はタイムログの送信と同じもの。 */
    val taskTabRepository: TaskTabRepository by lazy {
        TaskTabRepository(appContext, secret = { settingsRepository.getToken() })
    }

    /** ホームの決済の欄に出す今月の集計。合言葉はタイムログの送信と同じもの。 */
    val paymentSummaryRepository: PaymentSummaryRepository by lazy {
        PaymentSummaryRepository(appContext, secret = { settingsRepository.getToken() })
    }

    /** ホームの背景の小銭の山（降り終わった位置）の置き場。 */
    val coinPileStore: CoinPileStore by lazy { CoinPileStore(appContext) }

    /** 褒美パックの未開封の数と図鑑の置き場。 */
    val rewardPackStore: RewardPackStore by lazy { RewardPackStore(appContext) }

    /** 評価画面で撮る2秒動画の置き場。 */
    val videoStore: VideoStore by lazy { VideoStore(appContext) }

    val syncRepository: SyncRepository by lazy {
        SyncRepository(syncQueueDao, sessionDao, syncTrigger)
    }
}
