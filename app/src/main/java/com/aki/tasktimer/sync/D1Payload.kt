package com.aki.tasktimer.sync

import com.aki.tasktimer.data.model.Session
import com.aki.tasktimer.domain.DaySegment
import com.aki.tasktimer.domain.planFinish
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cloudflare D1（life-logs の time_logs）へ送る行の組み立て（純関数。ネットワークには触らない）。
 *
 * 送り先は knowledge-base の Worker `life-logs-ingest` の POST /timelogs/upsert。
 * 行の id は「tasktimer/区間の開始 epoch millis」。開始時に送る「進行中」の行と、終了時に送る
 * 先頭区間の「完了」の行は同じ id になるので、Worker 側で上書きされる。何度送っても重複しない。
 *
 * 列の値は Notion 時代（2026-12-07 に D1 へ移した分）と同じ形にそろえる：
 * 時刻は UTC の "yyyy-MM-dd HH:mm:ss"、status は「進行中」「完了」、評価は「◯（良い）」など。
 */
object D1Payload {

    const val STATUS_RUNNING = "進行中"
    const val STATUS_DONE = "完了"
    const val EMPTY_MEMO = "特に無し"

    private val UTC_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC)

    fun rowId(segmentStartMillis: Long): String = "tasktimer/$segmentStartMillis"

    fun toUtc(millis: Long): String = UTC_FORMAT.format(Instant.ofEpochMilli(millis))

    /**
     * 開始時と延長時：「進行中」の 1 行。planned_min は延長込みの予定時間（分）。
     * ホーム画面のウィジェットが Worker の GET /timelogs/current で読み、残り時間を出す。
     */
    fun runningRow(session: Session): JSONObject =
        JSONObject()
            .put("id", rowId(session.startedAt))
            .put("name", session.name)
            .put("start_utc", toUtc(session.startedAt))
            .put("end_utc", JSONObject.NULL)
            .put("status", STATUS_RUNNING)
            .put("tag", session.tag.label)
            .put("eval", JSONObject.NULL)
            .put("goal", session.goal.ifBlank { null } ?: JSONObject.NULL)
            .put("memo", JSONObject.NULL)
            .put("planned_min", session.totalPlannedMinutes)

    /**
     * 終了時：日境界で切った区間ごとに「完了」の行。日をまたがなければ 1 行。
     * 終了が無い・開始以前なら空（呼び出し側でエラー扱いにする）。
     */
    fun finishedRows(session: Session, zone: ZoneId): List<JSONObject> {
        val endedAt = session.endedAt ?: return emptyList()
        val plan = planFinish(session.startedAt, endedAt, zone) ?: return emptyList()
        return plan.allSegments.map { finishedRow(session, it) }
    }

    private fun finishedRow(session: Session, segment: DaySegment): JSONObject =
        JSONObject()
            .put("id", rowId(segment.startMillis))
            .put("name", session.name)
            .put("start_utc", toUtc(segment.startMillis))
            .put("end_utc", toUtc(segment.endMillis))
            .put("status", STATUS_DONE)
            .put("tag", session.tag.label)
            .put("eval", session.rating?.let { NotionPayload.ratingName(it) } ?: JSONObject.NULL)
            .put("goal", session.goal.ifBlank { null } ?: JSONObject.NULL)
            .put("memo", session.ratingNote?.takeIf { it.isNotBlank() } ?: EMPTY_MEMO)
            .put("planned_min", session.totalPlannedMinutes)

    fun body(rows: List<JSONObject>): JSONObject =
        JSONObject().put("rows", JSONArray().also { arr -> rows.forEach { arr.put(it) } })
}
