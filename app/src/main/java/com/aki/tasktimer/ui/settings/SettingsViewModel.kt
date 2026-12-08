package com.aki.tasktimer.ui.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aki.tasktimer.data.model.SyncQueueItem
import com.aki.tasktimer.data.prefs.SettingsRepository
import com.aki.tasktimer.permission.PermissionChecker
import com.aki.tasktimer.permission.PermissionKind
import com.aki.tasktimer.permission.PermissionState
import com.aki.tasktimer.sync.SyncRepository
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val syncEnabled: Boolean = false,
    val hasToken: Boolean = false,
    /** 保存はされているが鍵が失われて読めない。再入力を促す。 */
    val tokenUnreadable: Boolean = false,
    val databaseId: String = SettingsRepository.DEFAULT_DATABASE_ID,
    val tokenInput: String = "",
    val databaseIdInput: String = SettingsRepository.DEFAULT_DATABASE_ID,
    val pendingCount: Int = 0,
    val failedCount: Int = 0,
    val failedItems: List<SyncQueueItem> = emptyList(),
    /** 超過時に覆いで他のアプリに行けなくするか */
    val blockEnabled: Boolean = true,
    val permissions: List<PermissionState> = emptyList(),
    /** 操作の結果を 1 行で知らせる。null なら何も出さない。 */
    val message: String? = null,
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val syncRepository: SyncRepository,
    private val permissionChecker: PermissionChecker,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState(permissions = permissionChecker.checkAll()))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                settingsRepository.observe(),
                syncRepository.observePendingCount(),
                syncRepository.observeFailedCount(),
                syncRepository.observeFailed(),
                settingsRepository.observeBlockEnabled(),
            ) { settings, pending, failed, failedItems, block ->
                Snapshot(settings.enabled, settings.hasToken, settings.databaseId, pending, failed, failedItems, block)
            }.collect { s ->
                _uiState.update { state ->
                    state.copy(
                        syncEnabled = s.enabled,
                        hasToken = s.hasToken,
                        databaseId = s.databaseId,
                        // 入力欄は保存値で初期化するが、編集中の値は上書きしない。
                        databaseIdInput = if (state.databaseIdInput == state.databaseId) s.databaseId else state.databaseIdInput,
                        pendingCount = s.pending,
                        failedCount = s.failed,
                        failedItems = s.failedItems,
                        blockEnabled = s.block,
                    )
                }
            }
        }
        // 保存済みトークンが読めるか確かめる。読めなければ Repository が消してくれるので、
        // ここでは「再入力してください」を出すためのフラグだけ立てる。
        viewModelScope.launch {
            val hadToken = settingsRepository.observe().first().hasToken
            if (hadToken && settingsRepository.getToken() == null) {
                _uiState.update { it.copy(tokenUnreadable = true) }
            }
        }
    }

    private data class Snapshot(
        val enabled: Boolean,
        val hasToken: Boolean,
        val databaseId: String,
        val pending: Int,
        val failed: Int,
        val failedItems: List<SyncQueueItem>,
        val block: Boolean,
    )

    // ---- Notion 連携 ----

    fun setTokenInput(value: String) = _uiState.update { it.copy(tokenInput = value) }

    fun saveToken() {
        val token = _uiState.value.tokenInput.trim()
        if (token.isEmpty()) return
        if (!com.aki.tasktimer.sync.D1Api.isValidSecret(token)) {
            _uiState.update { it.copy(message = "半角英数字と記号だけで入れてください（全角やかなが混ざっています）") }
            return
        }
        viewModelScope.launch {
            runCatching { settingsRepository.saveToken(token) }
                .onSuccess {
                    _uiState.update { it.copy(tokenInput = "", tokenUnreadable = false, message = "合言葉を保存しました") }
                }
                .onFailure { e -> _uiState.update { it.copy(message = "保存できませんでした: ${e.message}") } }
        }
    }

    fun clearToken() {
        viewModelScope.launch {
            settingsRepository.clearToken()
            _uiState.update { it.copy(tokenUnreadable = false, message = "合言葉を削除し、連携を OFF にしました") }
        }
    }

    fun setSyncEnabled(enabled: Boolean) {
        val state = _uiState.value
        if (enabled && !state.hasToken) {
            _uiState.update { it.copy(message = "先に合言葉を保存してください") }
            return
        }
        viewModelScope.launch {
            settingsRepository.setSyncEnabled(enabled)
            if (enabled) syncRepository.requestSync()
        }
    }

    fun setDatabaseIdInput(value: String) = _uiState.update { it.copy(databaseIdInput = value) }

    fun saveDatabaseId() {
        val value = _uiState.value.databaseIdInput
        viewModelScope.launch {
            runCatching { settingsRepository.setDatabaseId(value) }
                .onSuccess { _uiState.update { it.copy(message = "データベース ID を保存しました") } }
                .onFailure { e -> _uiState.update { it.copy(message = "保存できませんでした: ${e.message}") } }
        }
    }

    fun retryFailed() {
        viewModelScope.launch {
            syncRepository.retryAllFailed()
            _uiState.update { it.copy(message = "失敗した分を送り直します") }
        }
    }

    /** 端末にある記録を全部、送り先（D1）へ送り直す。同じ行は上書きされるので重複しない。 */
    fun resendAll() {
        if (!_uiState.value.syncEnabled) {
            _uiState.update { it.copy(message = "先に連携を ON にしてください") }
            return
        }
        viewModelScope.launch {
            runCatching { syncRepository.enqueueAll(System.currentTimeMillis()) }
                .onSuccess { n -> _uiState.update { it.copy(message = "端末の記録 $n 件を送り直します") } }
                .onFailure { e -> _uiState.update { it.copy(message = "積めませんでした: ${e.message}") } }
        }
    }

    fun syncNow() {
        syncRepository.requestSync()
        _uiState.update { it.copy(message = "送信を開始しました") }
    }

    fun insertCrossMidnightTest() {
        viewModelScope.launch {
            runCatching {
                syncRepository.insertCrossMidnightTestSession(System.currentTimeMillis(), ZoneId.systemDefault())
            }.onSuccess {
                _uiState.update { it.copy(message = "日またぎのテスト記録を作りました。Notion に 2 行出るか確認してください") }
            }.onFailure { e ->
                _uiState.update { it.copy(message = "作れませんでした: ${e.message}") }
            }
        }
    }

    // ---- 強制力・権限 ----

    fun setBlockEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setBlockEnabled(enabled) }
    }

    /** Android の設定画面から戻ってきたときに呼ぶ。許可の状態は Flow で流れてこないので手で取り直す。 */
    fun refreshPermissions() {
        _uiState.update { it.copy(permissions = permissionChecker.checkAll()) }
    }

    fun intentFor(kind: PermissionKind): Intent = permissionChecker.intentFor(kind)

    fun dismissMessage() = _uiState.update { it.copy(message = null) }
}
