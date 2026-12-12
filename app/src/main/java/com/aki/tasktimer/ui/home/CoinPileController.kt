package com.aki.tasktimer.ui.home

import com.aki.tasktimer.data.payments.CoinPileStore
import com.aki.tasktimer.domain.CoinPileRules
import com.aki.tasktimer.domain.PaymentSummary
import com.aki.tasktimer.domain.PileSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 背景の3Dの画面にさせること。 */
sealed interface PileCommand {
    /** タスク開始の演出：pieces を月初の分から降らせ、着地した分だけ ¥0 から target まで数え上げる。 */
    data class Start(val pieces: List<Int>, val target: Int, val seed: Long) : PileCommand

    /** 止まった山をそのまま描く（物理は動かさない）。 */
    data class Show(val json: String) : PileCommand
}

/**
 * タスク開始の演出の段取りを受け持つ。ViewModel が持つ。
 *
 * - 進行中の画面が出て、そのタスクの山がまだ保存されていなければ、月初からの硬貨とお札を降らせる（Start）。
 * - 降り終わったら（[onDone]）山を保存し、以後は保存した山を描くだけにする（Show）。
 *   画面を回したり、ほかのアプリから戻ったり、アプリが落ちたりしても、同じタスクの間は降り直さない。
 * - 物理と数え上げは背景の3Dの画面（WebView）がする。ここは途中の金額（[shown]）を受け取って小銭の欄に渡すだけ。
 */
class CoinPileController(private val store: CoinPileStore, private val scope: CoroutineScope) {

    private val _command = MutableStateFlow<PileCommand?>(null)
    val command: StateFlow<PileCommand?> = _command.asStateFlow()

    /** 演出中に数え上がっていく小銭の額。演出していないときは null（本当の額を出す）。 */
    private val _shown = MutableStateFlow<Int?>(null)
    val shown: StateFlow<Int?> = _shown.asStateFlow()

    private var boundSession: Long? = null

    /** 進行中の画面が出るたびに呼ぶ。同じタスクなら2回目以降は何もしない。 */
    fun bind(sessionId: Long, summary: PaymentSummary) {
        if (boundSession == sessionId) return
        boundSession = sessionId
        _command.value = null
        _shown.value = null
        scope.launch {
            val saved = store.load()
            if (boundSession != sessionId) return@launch
            if (saved != null && saved.sessionId == sessionId) {
                _command.value = PileCommand.Show(saved.json)
            } else {
                _shown.value = 0
                _command.value = PileCommand.Start(CoinPileRules.pieces(summary), summary.kozeni, seed = sessionId)
            }
        }
    }

    /** 3Dの画面から：数え上げの途中の額。 */
    fun onCount(value: Int) {
        if (_command.value is PileCommand.Start) _shown.value = value
    }

    /** 3Dの画面から：降り終わった。山を保存し、以後はこれを描く。 */
    fun onDone(json: String) {
        val session = boundSession ?: return
        if (_command.value !is PileCommand.Start) return
        _command.value = PileCommand.Show(json)
        _shown.value = null
        scope.launch { store.save(PileSnapshot(session, json)) }
    }
}
