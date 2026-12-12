package com.aki.tasktimer.ui.home

import com.aki.tasktimer.coinpile.CoinPileSim
import com.aki.tasktimer.data.payments.CoinPileStore
import com.aki.tasktimer.domain.CoinPileRules
import com.aki.tasktimer.domain.PaymentSummary
import com.aki.tasktimer.domain.PileSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 背景の小銭の山の、いま描く中身。
 * pieces の y は画面の上からの位置（幅 392 換算の px）。height はその計算に使った画面の高さ。
 * shown は演出中に数え上がっていく小銭の額（演出していないときは null で、本当の額を出す）。
 */
data class PileFrame(val height: Float, val pieces: List<CoinPileSim.Drawn>, val shown: Int?, val animating: Boolean)

/**
 * タスク開始の演出を受け持つ。ViewModel が持つので、演出の途中で画面を回しても続きから動く。
 *
 * - 進行中の画面が出て、そのタスクの山がまだ保存されていなければ、月初からの硬貨とお札を降らせる。
 * - 降り終わったら山を保存して物理を止める。同じタスクの間は保存した山を描くだけにする。
 * - 横画面には決済の欄も山も出さないので、縦の画面の高さが分かってから始める。
 */
class CoinPileController(private val store: CoinPileStore, private val scope: CoroutineScope) {

    private val _frame = MutableStateFlow<PileFrame?>(null)
    val frame: StateFlow<PileFrame?> = _frame.asStateFlow()

    private var boundSession: Long? = null
    private var sim: CoinPileSim? = null
    private var simSession = 0L

    /** 進行中の画面が出るたびに呼ぶ。同じタスクなら2回目以降は何もしない。 */
    fun bind(sessionId: Long, summary: PaymentSummary, height: Float) {
        if (boundSession == sessionId) return
        boundSession = sessionId
        sim = null
        _frame.value = null
        scope.launch {
            val saved = store.load()
            if (boundSession != sessionId) return@launch
            if (saved != null && saved.sessionId == sessionId) {
                // 同じタスクの山がある（アプリが落ちて開き直したなど）。降らせずにそのまま描く。
                _frame.value = PileFrame(height, saved.pieces.map { p ->
                    CoinPileSim.Drawn(p.d, p.x, height - p.y, p.angle, p.tilt, live = false, spin = 0f)
                }.sortedBy { it.y }, shown = null, animating = false)
                return@launch
            }
            val s = CoinPileSim(height, CoinPileRules.pieces(summary), summary.kozeni, seed = sessionId)
            sim = s
            simSession = sessionId
            _frame.value = PileFrame(height, emptyList(), s.shown, animating = true)
        }
    }

    /** 描く側が毎コマ呼ぶ。frames は前回からのコマ数（1/60 秒単位、1〜4）。 */
    fun advance(frames: Int) {
        val s = sim ?: return
        repeat(frames) { s.frame() }
        if (s.done) {
            sim = null
            val pieces = s.drawn()
            _frame.value = PileFrame(s.height, pieces, shown = null, animating = false)
            val snapshot = PileSnapshot(simSession, s.snapshot())
            scope.launch { store.save(snapshot) }
        } else {
            _frame.value = PileFrame(s.height, s.drawn(), s.shown, animating = true)
        }
    }
}
