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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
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
