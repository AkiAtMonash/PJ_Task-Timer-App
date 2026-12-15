package com.aki.tasktimer.sync

import com.aki.tasktimer.data.model.Rating
import com.aki.tasktimer.data.model.Session
import com.aki.tasktimer.data.model.SessionStatus
import com.aki.tasktimer.data.model.Tag
import java.time.LocalDateTime
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private val TOKYO: ZoneId = ZoneId.of("Asia/Tokyo")

private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
    LocalDateTime.of(y, mo, d, h, mi).atZone(TOKYO).toInstant().toEpochMilli()

private fun session(start: Long, end: Long?, goal: String = "", note: String? = null) = Session(
    id = 7,
    name = "バディファイト",
    tag = Tag.FOR_MYSELF,
    goal = goal,
    plannedMinutes = 50,
    totalPlannedMinutes = 50,
    startedAt = start,
    endedAt = end,
    status = if (end == null) SessionStatus.RUNNING else SessionStatus.DONE,
    rating = if (end == null) null else Rating.GOOD,
    ratingNote = note,
)

class D1PayloadTest {

    @Test
    fun runningAndFinishedShareTheSameIdSoTheRowIsOverwritten() {
        val s = session(at(2026, 12, 8, 9, 29), at(2026, 12, 8, 10, 30))
        val running = D1Payload.runningRow(s)
        val finished = D1Payload.finishedRows(s, TOKYO)
        assertEquals(1, finished.size)
        assertEquals(running.getString("id"), finished[0].getString("id"))
        assertEquals("tasktimer/${s.startedAt}", running.getString("id"))
    }

    @Test
    fun timesAreUtcInTheMigratedFormat() {
        val s = session(at(2026, 12, 8, 9, 29), at(2026, 12, 8, 10, 30))
        val row = D1Payload.finishedRows(s, TOKYO)[0]
        assertEquals("2026-12-08 00:29:00", row.getString("start_utc"))
        assertEquals("2026-12-08 01:30:00", row.getString("end_utc"))
        assertEquals("完了", row.getString("status"))
        assertEquals("For Myself", row.getString("tag"))
        assertEquals("◯（良い）", row.getString("eval"))
        assertEquals("特に無し", row.getString("memo"))
        assertTrue(row.isNull("goal"))
    }

    @Test
    fun runningRowHasNoEnd() {
        val row = D1Payload.runningRow(session(at(2026, 12, 8, 9, 29), null, goal = "データ記録"))
        assertEquals("進行中", row.getString("status"))
        assertTrue(row.isNull("end_utc"))
        assertEquals("データ記録", row.getString("goal"))
    }

    @Test
    fun crossingMidnightGivesOneRowPerDay() {
        val s = session(at(2026, 12, 7, 23, 30), at(2026, 12, 8, 0, 45))
        val rows = D1Payload.finishedRows(s, TOKYO)
        assertEquals(2, rows.size)
        assertEquals("tasktimer/${s.startedAt}", rows[0].getString("id"))
        assertEquals(rows[0].getString("end_utc"), rows[1].getString("start_utc"))
        assertEquals("2026-12-07 15:00:00", rows[1].getString("start_utc"))
    }

    @Test
    fun bodyWrapsRows() {
        val body = D1Payload.body(listOf(JSONObject().put("id", "tasktimer/1")))
        assertEquals(1, body.getJSONArray("rows").length())
    }

    @Test
    fun rowsCarryThePlannedMinutesIncludingExtensions() {
        val s = session(at(2026, 12, 8, 9, 29), null).copy(totalPlannedMinutes = 80)
        assertEquals(80, D1Payload.runningRow(s).getInt("planned_min"))
        val done = s.copy(endedAt = at(2026, 12, 8, 10, 30), status = SessionStatus.DONE)
        assertEquals(80, D1Payload.finishedRows(done, TOKYO)[0].getInt("planned_min"))
    }
}
