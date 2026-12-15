package com.aki.tasktimer.data.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import com.aki.tasktimer.data.model.CalendarEvent
import com.aki.tasktimer.domain.DaySchedule
import com.aki.tasktimer.domain.TASK_CALENDAR_NAME
import com.aki.tasktimer.domain.buildDaySchedule
import com.aki.tasktimer.domain.TaskItem
import com.aki.tasktimer.domain.parseCalendarTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZoneId

fun Context.hasCalendarPermission(): Boolean =
    checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

/**
 * 今日のタスクと予定を、スマホ本体のカレンダーから読む。許可が無ければ null。
 *
 * Google カレンダーの予定は Google のアプリがスマホの中に同期してくれているので、それをそのまま読む。
 * 通信もログインも要らず、圏外でも出る。そのぶん、PC で入れた予定は同期が届くまで出ない。
 */
suspend fun Context.loadDaySchedule(): DaySchedule? = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    readTodayEvents(now, zone)?.let { buildDaySchedule(it, now, zone) }
}

private fun Context.readTodayEvents(now: Long, zone: ZoneId): List<CalendarEvent>? {
    if (!hasCalendarPermission()) return null
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, today.atStartOfDay(zone).toInstant().toEpochMilli())
        ContentUris.appendId(it, today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
    }.build()
    val projection = arrayOf(
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
    )
    // 各アカウントの本人のカレンダーと、タスク専用の「タスク」カレンダーだけ読む。
    // 部活の共有カレンダーや祝日は「自分が次に何をするか」の役に立たない。
    // 「タスク」カレンダーは本人が追加で作ったカレンダーなので、本人のカレンダーの条件には入らない（2026-12-09）。
    val selection = "(${CalendarContract.Calendars.IS_PRIMARY} = 1 OR " +
        "${CalendarContract.Instances.CALENDAR_DISPLAY_NAME} = ?)"
    return try {
        contentResolver.query(uri, projection, selection, arrayOf(TASK_CALENDAR_NAME), null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        CalendarEvent(
                            title = cursor.getString(0).orEmpty(),
                            begin = cursor.getLong(1),
                            end = cursor.getLong(2),
                            allDay = cursor.getInt(3) == 1,
                            calendarName = cursor.getString(4).orEmpty(),
                        ),
                    )
                }
            }
        }
    } catch (e: SecurityException) {
        // 読む直前に許可を外された場合。予定が出ないだけで、タスクの開始は続けられる。
        null
    }
}

/**
 * 稼ぐ日を選ぶシートに薄く出す予定（今日から月末まで、時間の決まったものだけ）。
 * 読むカレンダーは今日の予定と同じく、本人のメインと「タスク」だけ（2026-12-09 の決定）。
 * 許可が無ければ空。日 → その日の予定（時刻順）。
 */
suspend fun Context.loadMonthPlanEvents(year: Int, month: Int): Map<Int, List<CalendarEvent>> = withContext(Dispatchers.IO) {
    if (!hasCalendarPermission()) return@withContext emptyMap()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val first = LocalDate.of(year, month, 1)
    val last = first.withDayOfMonth(first.lengthOfMonth())
    if (last.isBefore(today)) return@withContext emptyMap()
    val from = maxOf(today, first).atStartOfDay(zone).toInstant().toEpochMilli()
    val to = last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, from)
        ContentUris.appendId(it, to)
    }.build()
    val projection = arrayOf(
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
    )
    val selection = "(${CalendarContract.Calendars.IS_PRIMARY} = 1 OR " +
        "${CalendarContract.Instances.CALENDAR_DISPLAY_NAME} = ?)"
    return@withContext try {
        contentResolver.query(uri, projection, selection, arrayOf(TASK_CALENDAR_NAME), null)?.use { cursor ->
            val byDay = mutableMapOf<Int, MutableList<CalendarEvent>>()
            while (cursor.moveToNext()) {
                if (cursor.getInt(3) == 1) continue
                val begin = cursor.getLong(1)
                val ev = CalendarEvent(
                    title = cursor.getString(0).orEmpty(),
                    begin = begin,
                    end = cursor.getLong(2),
                    allDay = false,
                    calendarName = cursor.getString(4).orEmpty(),
                )
                val day = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate().dayOfMonth
                byDay.getOrPut(day) { mutableListOf() }.add(ev)
            }
            byDay.mapValues { (_, list) -> list.sortedBy { it.begin } }
        } ?: emptyMap()
    } catch (e: SecurityException) {
        emptyMap()
    }
}

/**
 * 「タスク」カレンダーの締切つきタスク（タスクタブの「カレンダー」欄）。許可が無ければ空。
 *
 * 今日から 120 日先までに帯がかかるもので、題名が `[PJ名] やること` の形、✅ の付いていないもの。
 * このカレンダーはタスクだけを入れる場所なので、詳細画面に出すために説明欄も読む
 * （ほかのカレンダーの説明欄は読まない。振込先などが入っていることがあるため）。
 */
suspend fun Context.loadCalendarTasks(): List<TaskItem> = withContext(Dispatchers.IO) {
    if (!hasCalendarPermission()) return@withContext emptyList()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        ContentUris.appendId(it, today.plusDays(120).atStartOfDay(zone).toInstant().toEpochMilli())
    }.build()
    val projection = arrayOf(
        CalendarContract.Instances.EVENT_ID,
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.DESCRIPTION,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
    )
    val selection = "${CalendarContract.Instances.CALENDAR_DISPLAY_NAME} = ?"
    try {
        contentResolver.query(uri, projection, selection, arrayOf(TASK_CALENDAR_NAME), null)?.use { c ->
            val seen = mutableSetOf<Long>()
            buildList {
                while (c.moveToNext()) {
                    val eventId = c.getLong(0)
                    if (!seen.add(eventId)) continue
                    val end = c.getLong(3)
                    val allDay = c.getInt(4) == 1
                    // 終日の予定の終了日はその日を含まず、UTC の 0:00 で入っている。
                    val lastDay = if (allDay) {
                        Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
                    } else {
                        Instant.ofEpochMilli(end).atZone(zone).toLocalDate()
                    }
                    if (lastDay.isBefore(today.minusDays(1))) continue
                    parseCalendarTask(
                        id = "cal:$eventId",
                        title = c.getString(1).orEmpty(),
                        description = c.getString(2).orEmpty(),
                        lastDay = lastDay,
                    )?.let { add(it) }
                }
            }
        } ?: emptyList()
    } catch (e: SecurityException) {
        emptyList()
    }
}
