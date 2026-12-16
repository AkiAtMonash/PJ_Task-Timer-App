package com.aki.tasktimer.di

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 「タスクを終了する」で開く完了フロー（評価〜次のタスク開始）が生きているか。
 *
 * DB には残さない。プロセスが死んだらフローも消えるので、そのときは通常の超過判定に戻る。
 * 受信側（OverdueReceiver）とガードサービスはこれを見て「アラートは出さず、ブロックだけ」に切り替える。
 */
class CompletionFlowState {

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    /** 「タスクを終了する」を押した時刻。褒美パックの判定に使う（docs/07_REWARD_PACK.md §3）。 */
    private val _finishPressedAt = MutableStateFlow<Long?>(null)
    val finishPressedAt: StateFlow<Long?> = _finishPressedAt.asStateFlow()

    fun begin() {
        // 画面の表示直後などに begin() が続けて呼ばれても、最初に押した時刻を残す。
        if (!_active.value) _finishPressedAt.value = System.currentTimeMillis()
        _active.value = true
    }

    fun end() {
        _active.value = false
        _finishPressedAt.value = null
    }
}
