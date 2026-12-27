package com.aki.tasktimer.domain

import com.aki.tasktimer.data.model.CalendarEvent
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * 詳細画面の上半分に出す「今日のタスクと、いまから今日の終わりまでの予定」（2026-10-12、Aki の要望）。
 *
 * 次に何をするか決めるとき、朝に立てた予定を思い出せない。超過中は他のアプリが覆われていて
 * カレンダーを開けないので、決める画面の中に出す。
 */
data class DaySchedule(
    /** 「タスク」カレンダーの予定と、題名に「#タスク」が付いた予定のうち今日にかかるもの。題名から印は外してある */
    val tasks: List<String> = emptyList(),
    /** いまから今日の終わりまで。上から時刻順で、予定の無い時間は [ScheduleRow.Gap] が挟まる */
    val rows: List<ScheduleRow> = emptyList(),
) {
    val isEmpty: Boolean get() = tasks.isEmpty() && rows.isEmpty()
}

sealed interface ScheduleRow {
    /** 画面での高さを決める重み（分）。いまより前の部分と、今日の終わりより後の部分は含まない */
    val minutes: Int

    data class Block(
        val title: String,
        val begin: Long,
        val end: Long,
        /** もう始まっている予定 */
        val isNow: Boolean,
        override val minutes: Int,
    ) : ScheduleRow

    /** 予定の無い時間。[begin] から次の予定まで */
    data class Gap(val begin: Long, override val minutes: Int) : ScheduleRow
}

private const val TASK_TAG = "#タスク"

/** タスクだけを入れる Google カレンダーの名前。ここの予定は題名に印が無くてもタスクとして扱う */
const val TASK_CALENDAR_NAME = "タスク"

/** 題名に付けている分類の印。欄の名前で分かるので、出すときは外す */
private val TAG_PATTERN = Regex("""\s*#(タスク|予定)""")

private const val MINUTE_MS = 60_000L

/**
 * 予定を「タスク」と「予定」に振り分ける。
 *
 * - タスク：「タスク」カレンダーの予定と、題名に「#タスク」が付いた予定のうち、今日にかかるもの。
 *   「タスク」カレンダーの予定は着手日から締切までの数日にわたる終日の帯なので、今日が帯の中なら出す
 * - 予定：それ以外の、時刻つきで、まだ終わっていないもの
 * - 「#タスク」の付かない終日の予定は出さない。大学アカウントの「自宅」のような勤務場所が毎日並んでしまうため
 */
fun buildDaySchedule(events: List<CalendarEvent>, now: Long, zone: ZoneId): DaySchedule {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    // 終日の予定は端末の時間帯に関係なく UTC の 0:00〜翌 0:00 で入っている。今日の日付を UTC に置いて比べる。
    val todayInUtc = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    fun CalendarEvent.isToday() =
        if (allDay) begin <= todayInUtc && todayInUtc < end else begin < dayEnd && end > now
    fun CalendarEvent.isTask() = calendarName == TASK_CALENDAR_NAME || TASK_TAG in title
    fun CalendarEvent.cleanTitle() = title.replace(TAG_PATTERN, "").trim()

    // 完了にすると帯が今日に縮むので、除かないと終えたものばかり並ぶ。
    fun CalendarEvent.isDone() = title.trimStart().startsWith("✅")

    val (taskEvents, others) = events.filter { it.isToday() && !(it.isTask() && it.isDone()) }.partition { it.isTask() }

    val rows = buildList {
        var cursor = now
        others.filter { !it.allDay }.sortedBy { it.begin }.forEach { event ->
            val start = maxOf(event.begin, now)
            val gapMinutes = ((start - cursor) / MINUTE_MS).toInt()
            if (gapMinutes > 0) add(ScheduleRow.Gap(begin = cursor, minutes = gapMinutes))
            add(
                ScheduleRow.Block(
                    title = event.cleanTitle(),
                    begin = event.begin,
                    end = event.end,
                    isNow = event.begin <= now,
                    minutes = ((minOf(event.end, dayEnd) - start) / MINUTE_MS).toInt().coerceAtLeast(1),
                ),
            )
            cursor = maxOf(cursor, event.end)
        }
    }
    return DaySchedule(tasks = taskEvents.map { it.cleanTitle() }, rows = rows)
}

/** 予定の帯の寸法 */
data class ScheduleSpec(
    /** 予定 1 個の最低の高さ。これより低いと題名が読めない */
    val blockMinDp: Float = 28f,
    /** 予定の無い時間の最低の高さ。時刻の文字が入る高さ */
    val gapMinDp: Float = 22f,
    val spacingDp: Float = 3f,
    /** 予定の無い時間が長くても、ここまでしか伸ばさない。空白だらけになるため */
    val gapMaxMinutes: Int = 60,
    /** 1 分あたりに上乗せする高さの上限。予定が少ない日に 1 個が画面いっぱいに膨らまないように */
    val maxExtraDpPerMinute: Float = 1f,
)

/**
 * 予定の帯それぞれの高さ。全部にまず最低の高さを配り、余った高さを時間の長さに比例して上乗せする。
 * 長い予定ほど高くなり、朝のように予定が多いときも 1 個ずつは読める。
 *
 * 最低の高さでも入りきらないぶんは、後ろ（遠い予定）から落とす。返すリストは出せる行のぶんだけ。
 */
fun scheduleRowHeightsDp(
    rows: List<ScheduleRow>,
    availableDp: Float,
    spec: ScheduleSpec = ScheduleSpec(),
): List<Float> {
    fun minHeight(row: ScheduleRow) = if (row is ScheduleRow.Gap) spec.gapMinDp else spec.blockMinDp
    fun weight(row: ScheduleRow) =
        if (row is ScheduleRow.Gap) minOf(row.minutes, spec.gapMaxMinutes) else row.minutes

    var shown = rows
    while (shown.isNotEmpty()) {
        val needed = shown.sumOf { minHeight(it).toDouble() }.toFloat() + (shown.size - 1) * spec.spacingDp
        // 最後が空き時間で終わっても意味が無いので、それも落とす。
        if (needed <= availableDp && shown.last() !is ScheduleRow.Gap) {
            val totalWeight = shown.sumOf { weight(it) }
            val extraPerMinute = ((availableDp - needed) / totalWeight).coerceAtMost(spec.maxExtraDpPerMinute)
            return shown.map { minHeight(it) + weight(it) * extraPerMinute }
        }
        shown = shown.dropLast(1)
    }
    return emptyList()
}
