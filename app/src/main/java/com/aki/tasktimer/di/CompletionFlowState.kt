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

    fun begin() {
        _active.value = true
    }

    fun end() {
        _active.value = false
    }
}
