package com.aki.tasktimer.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aki.tasktimer.data.model.Session
import com.aki.tasktimer.data.payments.CachedPaymentSummary
import com.aki.tasktimer.data.payments.CoinPileStore
import com.aki.tasktimer.data.payments.PaymentSummaryRepository
import com.aki.tasktimer.data.repository.SessionRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.stateIn

/**
 * ホーム画面の状態。1 秒ごとの now と進行中／最後の記録を束ねる。
 *
 * 経過時間はここでは計算しない。now を供給するだけで、UI 側が
 * elapsedMinutes(startedAt, now) で導く（docs/02_ARCHITECTURE.md 5.2）。
 * 積算カウンタを持たないので、プロセス再生成でも値が狂わない。
 */
data class HomeUiState(
    val runningSession: Session?,
    val lastFinishedSession: Session?,
    val now: Long,
    val payments: PaymentPanelState = PaymentPanelState(null, stale = false),
)

/**
 * 決済の欄の状態。data が null なら一度も取れていない（「—」を出す）。
 * stale は最後の取得に失敗したことを表し、そのときは控えの値を薄く「〇時点」付きで出す（ADR 0003）。
 */
data class PaymentPanelState(val data: CachedPaymentSummary?, val stale: Boolean)

class HomeViewModel(
    private val sessionRepository: SessionRepository,
    private val paymentRepository: PaymentSummaryRepository,
    coinPileStore: CoinPileStore,
) : ViewModel() {

    /**
     * 背景の小銭の山の段取り。演出中の金額は毎コマ変わるので uiState とは分ける。保存した山の有無で、降らせるか描くだけかを決める。
     */
    val pile = CoinPileController(coinPileStore, viewModelScope)

    // 稼ぐ日を保存した直後に集計を取り直すための合図
    private val refreshNow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    // 画面を開いた時と、表示中は 60 秒ごとに取りに行く（ADR 0003）。
    // 画面が見えなくなると WhileSubscribed で止まるので、裏で通信し続けない。
    private val payments = flow {
        var current = paymentRepository.cached()
        if (current != null) emit(PaymentPanelState(current, stale = false))
        while (true) {
            val fresh = paymentRepository.refresh()
            if (fresh != null) current = fresh
            emit(PaymentPanelState(current, stale = fresh == null && current != null))
            withTimeoutOrNull(60_000) { refreshNow.first() }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PaymentPanelState(null, stale = false))

    /** 稼ぐ日の変更をまとめて保存する（amount が null なら解除）。全部送れたら集計を取り直す。 */
    fun savePlans(changes: Map<Int, Int?>) {
        if (changes.isEmpty()) return
        viewModelScope.launch {
            // 1日ずつ順に送る。Worker は1件ごとに集計を作り直すので、行き違わないよう待つ
            var ok = true
            for ((day, amount) in changes) {
                if (!paymentRepository.savePlan(day, amount)) ok = false
            }
            if (ok) refreshNow.tryEmit(Unit)
        }
    }

    // 1 秒ごとに現在時刻を流すだけ。while(true) の無限ループは
    // WhileSubscribed(5_000) により画面が見えなくなると止まる。
    private val ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000)
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        sessionRepository.observeRunningSession(),
        sessionRepository.observeLastFinishedSession(),
        ticker,
        payments, paymentRepository.latest,
    ) { running, lastFinished, now, pay, latest ->
        HomeUiState(
            runningSession = running,
            lastFinishedSession = lastFinished,
            now = now,
            payments = if (latest != null && latest.fetchedAt > (pay.data?.fetchedAt ?: 0)) PaymentPanelState(latest, false) else pay,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(null, null, System.currentTimeMillis()),
    )
}
