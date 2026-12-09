package com.aki.tasktimer.data.model

/**
 * スマホ本体のカレンダーにある予定 1 件（Google カレンダーの同期ぶん）。
 * 読むのは題名と時刻だけ。メモ欄には振込先などが入っていることがあるので持ち込まない。
 */
data class CalendarEvent(
    val title: String,
    /** 開始。終日の予定は、その日の 0:00（UTC）が入っている */
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    /** 予定が入っているカレンダーの表示名（「タスク」など） */
    val calendarName: String = "",
)
