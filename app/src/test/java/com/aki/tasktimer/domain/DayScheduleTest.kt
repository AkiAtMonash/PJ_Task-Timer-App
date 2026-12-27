package com.aki.tasktimer.domain

import com.aki.tasktimer.data.model.CalendarEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

private val TOKYO = ZoneId.of("Asia/Tokyo")

/** 2026-10-12 の東京の時刻 */
private fun at(hour: Int, minute: Int = 0, day: Int = 12) =
    LocalDateTime.of(2026, 10, day, hour, minute).atZone(TOKYO).toInstant().toEpochMilli()

private fun timed(title: String, from: Long, to: Long) = CalendarEvent(title, from, to, allDay = false)

/** 終日の予定。端末の時間帯に関係なく UTC の 0:00〜翌 0:00 で入る。[lastDay] まで続く帯にもできる */
private fun allDay(title: String, day: Int, lastDay: Int = day, calendar: String = "") = CalendarEvent(
    title = title,
    begin = LocalDateTime.of(2026, 10, day, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
    end = LocalDateTime.of(2026, 10, lastDay + 1, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
    allDay = true,
    calendarName = calendar,
)

class DayScheduleTest {

    // ---- 振り分け ----

    @Test
    fun `タスクの印が付いた今日の予定はタスクに入り、印は外れる`() {
        val schedule = buildDaySchedule(listOf(allDay("請求書振込 #タスク", day = 12)), now = at(14), zone = TOKYO)
        assertEquals(listOf("請求書振込"), schedule.tasks)
        assertTrue(schedule.rows.isEmpty())
    }

    @Test
    fun `昨日の終日の予定は今日に出さない`() {
        // 昨日の終日（UTC 11 日 0:00〜12 日 0:00）は、東京の 12 日 0:00〜9:00 と重なるが今日のものではない
        val schedule = buildDaySchedule(listOf(allDay("昨日のタスク #タスク", day = 11)), now = at(1), zone = TOKYO)
        assertTrue(schedule.isEmpty)
    }

    @Test
    fun `タスクの印が無い終日の予定は出さない`() {
        val schedule = buildDaySchedule(listOf(allDay("自宅", day = 12)), now = at(14), zone = TOKYO)
        assertTrue(schedule.isEmpty)
    }

    @Test
    fun `タスクカレンダーの予定は印が無くてもタスクに入る`() {
        val schedule = buildDaySchedule(listOf(allDay("[卒論] 2章を書く", day = 12, calendar = "タスク")), now = at(14), zone = TOKYO)
        assertEquals(listOf("[卒論] 2章を書く"), schedule.tasks)
    }

    @Test
    fun `完了の印が付いたタスクは出さない`() {
        val schedule = buildDaySchedule(listOf(allDay("✅[卒論] 2章を書く", day = 12, calendar = "タスク")), now = at(14), zone = TOKYO)
        assertTrue(schedule.isEmpty)
    }

    @Test
    fun `着手日から締切までの帯は、帯の中の日なら毎日出る`() {
        val band = listOf(allDay("[卒論] 2章を書く", day = 10, lastDay = 14, calendar = "タスク"))
        assertEquals(listOf("[卒論] 2章を書く"), buildDaySchedule(band, now = at(0, 30, day = 10), zone = TOKYO).tasks)
        assertEquals(listOf("[卒論] 2章を書く"), buildDaySchedule(band, now = at(14), zone = TOKYO).tasks)
        assertEquals(listOf("[卒論] 2章を書く"), buildDaySchedule(band, now = at(23, 59, day = 14), zone = TOKYO).tasks)
    }

    @Test
    fun `帯の前の日と締切の翌日には出ない`() {
        val band = listOf(allDay("[卒論] 2章を書く", day = 10, lastDay = 14, calendar = "タスク"))
        assertTrue(buildDaySchedule(band, now = at(23, day = 9), zone = TOKYO).isEmpty)
        assertTrue(buildDaySchedule(band, now = at(1, day = 15), zone = TOKYO).isEmpty)
    }

    @Test
    fun `ほかのカレンダーの印の無い終日の帯は出さない`() {
        val schedule = buildDaySchedule(listOf(allDay("旅行", day = 10, lastDay = 14, calendar = "予定")), now = at(14), zone = TOKYO)
        assertTrue(schedule.isEmpty)
    }

    @Test
    fun `終わった予定は出さず、進行中の予定は残り時間ぶんの重みになる`() {
        val events = listOf(
            timed("機械学習理論（2限） #予定", at(10, 45), at(12, 30)),
            timed("タスク", at(14), at(16)),
            timed("ジム", at(16), at(17)),
        )
        val schedule = buildDaySchedule(events, now = at(14, 30), zone = TOKYO)
        assertEquals(
            listOf(
                ScheduleRow.Block("タスク", at(14), at(16), isNow = true, minutes = 90),
                ScheduleRow.Block("ジム", at(16), at(17), isNow = false, minutes = 60),
            ),
            schedule.rows,
        )
    }

    @Test
    fun `予定の無い時間は空きとして挟まる。いまから最初の予定までも空き`() {
        val events = listOf(timed("風呂", at(21), at(22)), timed("寝る", at(22, 30), at(0, day = 13)))
        val schedule = buildDaySchedule(events, now = at(20), zone = TOKYO)
        assertEquals(
            listOf(
                ScheduleRow.Gap(begin = at(20), minutes = 60),
                ScheduleRow.Block("風呂", at(21), at(22), isNow = false, minutes = 60),
                ScheduleRow.Gap(begin = at(22), minutes = 30),
                ScheduleRow.Block("寝る", at(22, 30), at(0, day = 13), isNow = false, minutes = 90),
            ),
            schedule.rows,
        )
    }

    @Test
    fun `日をまたぐ予定の重みは今日の終わりまで。明日の予定は出さない`() {
        val events = listOf(timed("寝る", at(23), at(7, day = 13)), timed("朝飯", at(8, day = 13), at(9, day = 13)))
        val schedule = buildDaySchedule(events, now = at(22), zone = TOKYO)
        assertEquals(
            listOf(
                ScheduleRow.Gap(begin = at(22), minutes = 60),
                ScheduleRow.Block("寝る", at(23), at(7, day = 13), isNow = false, minutes = 60),
            ),
            schedule.rows,
        )
    }

    @Test
    fun `重なっている予定は両方出て、あいだに空きは挟まらない`() {
        val events = listOf(timed("ウォーキング", at(8, 15), at(13)), timed("経済史C", at(8, 45), at(10, 30)))
        val schedule = buildDaySchedule(events, now = at(8), zone = TOKYO)
        assertEquals(listOf("空き", "ウォーキング", "経済史C"), schedule.rows.map { (it as? ScheduleRow.Block)?.title ?: "空き" })
    }

    // ---- 高さ（予定の最低 28dp・空きの最低 22dp・隙間 3dp・空きは 60 分まで・上乗せは 1 分 1dp まで） ----

    private fun block(minutes: Int) = ScheduleRow.Block("x", 0, 0, isNow = false, minutes = minutes)
    private fun gap(minutes: Int) = ScheduleRow.Gap(0, minutes)

    @Test
    fun `余った高さは時間の長さに比例して上乗せされ、合計は使える高さに一致する`() {
        // 最低 28*2 + 隙間 3 = 59。余り 90 を 60 分：120 分 = 30：60 で分ける
        val heights = scheduleRowHeightsDp(listOf(block(60), block(120)), availableDp = 149f)
        assertEquals(listOf(58f, 88f), heights)
    }

    @Test
    fun `予定が少ない日は膨らみすぎない`() {
        // 1 分 1dp までなので 28 + 30 = 58。使える高さ 400 を埋めきらない
        assertEquals(listOf(58f), scheduleRowHeightsDp(listOf(block(30)), availableDp = 400f))
    }

    @Test
    fun `長い空きは60分ぶんまでしか伸びない`() {
        val heights = scheduleRowHeightsDp(listOf(block(60), gap(300), block(60)), availableDp = 1000f)
        assertEquals(listOf(88f, 82f, 88f), heights)
    }

    @Test
    fun `入りきらないぶんは後ろから落とし、空きで終わらせない`() {
        // 予定 28 ＋ 3 ＋ 空き 22 = 53 までは入るが、空きで終わるので予定 1 個だけになる
        val heights = scheduleRowHeightsDp(listOf(block(60), gap(60), block(60)), availableDp = 60f)
        assertEquals(1, heights.size)
    }

    @Test
    fun `1個も入らなければ空`() {
        assertTrue(scheduleRowHeightsDp(listOf(block(60)), availableDp = 20f).isEmpty())
    }
}
