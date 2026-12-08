package com.aki.tasktimer.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aki.tasktimer.TaskTimerApp
import com.aki.tasktimer.data.db.dao.SessionDao
import com.aki.tasktimer.data.db.dao.SyncQueueDao
import com.aki.tasktimer.data.db.entity.toDomain
import com.aki.tasktimer.data.model.Session
import com.aki.tasktimer.data.model.SyncOperation
import com.aki.tasktimer.data.prefs.SettingsRepository
import java.time.ZoneId

/**
 * 送信待ち行列を上から順に Cloudflare D1（Worker `life-logs-ingest`）へ送る。
 * 2026-12-08 に Notion から切り替えた（Notion 解約のため）。クラス名は WorkManager の
 * 登録名を変えないために残している。
 *
 * 動き：
 * 1. 同期 OFF、または合言葉（Worker の WEBHOOK_SECRET）が無いなら何もせず終わる（行列は残る）
 * 2. PENDING の先頭を取り、CREATE なら「進行中」の行を、FINISH なら区間ごとの「完了」の行を送る
 * 3. 成功 → DONE。合言葉の誤りなど直さないと通らないもの → FAILED（次の行へ進む）。
 *    通信エラーなど → 回数を数えて Worker ごと再実行（WorkManager が間隔を空ける）
 * 4. 行列が空になったら終了
 *
 * 行の id は区間の開始時刻から決まり、Worker 側は同じ id を上書きする。だから送り直しても
 * 重複しない（Notion 時代の「進行中ページの取り残し」対策は要らなくなった）。
 */
class NotionSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    private val container = (applicationContext as TaskTimerApp).container
    private val settings: SettingsRepository get() = container.settingsRepository
    private val queueDao: SyncQueueDao get() = container.syncQueueDao
    private val sessionDao: SessionDao get() = container.sessionDao
    private val api: D1Api get() = container.d1Api

    override suspend fun doWork(): Result {
        if (!settings.isSyncEnabled()) return Result.success()
        val secret = settings.getToken() ?: return Result.success()
        // 合言葉が壊れていると全件が失敗に落ちるので、送らずに行列ごと残す（設定画面で入れ直す）。
        if (!D1Api.isValidSecret(secret)) return Result.success()
        val zone = ZoneId.systemDefault()

        while (true) {
            val item = queueDao.nextPending() ?: return Result.success()
            val session = sessionDao.getById(item.sessionId)?.toDomain()
            if (session == null) {
                queueDao.markFailed(item.id, "対応する記録が端末にありません（id=${item.sessionId}）")
                continue
            }

            val result = when (item.operation) {
                SyncOperation.CREATE -> api.upsert(secret, listOf(D1Payload.runningRow(session)))
                SyncOperation.FINISH -> finish(secret, session, zone)
            }

            when (result) {
                is NotionResult.Ok -> queueDao.markDone(item.id)
                is NotionResult.ClientError -> queueDao.markFailed(item.id, result.message)
                is NotionResult.Retryable -> {
                    queueDao.bumpRetry(item.id, result.message)
                    if (item.retryCount + 1 >= MAX_RETRY) {
                        // 諦めて FAILED にし、後ろの行に進む（設定画面の「再試行」で戻せる）。
                        queueDao.markFailed(item.id, "再試行の上限（$MAX_RETRY 回）に達しました: ${result.message}")
                    } else {
                        // WorkManager に間隔を空けて再実行してもらう。この行より後ろは送らない。
                        return Result.retry()
                    }
                }
            }
        }
    }

    private suspend fun finish(secret: String, session: Session, zone: ZoneId): NotionResult {
        if (session.endedAt == null) {
            return NotionResult.ClientError(0, "まだ終わっていない記録です（id=${session.id}）")
        }
        val rows = D1Payload.finishedRows(session, zone)
        if (rows.isEmpty()) return NotionResult.ClientError(0, "終了が開始より前です（id=${session.id}）")
        return api.upsert(secret, rows)
    }

    private companion object {
        const val MAX_RETRY = 15
    }
}
