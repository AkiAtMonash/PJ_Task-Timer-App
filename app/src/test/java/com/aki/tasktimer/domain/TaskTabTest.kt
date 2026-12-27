package com.aki.tasktimer.domain

import com.aki.tasktimer.data.model.Tag
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskTabTest {

    private fun file(id: String, pj: String, name: String = id) = TaskItem(id, TaskKind.FILE, pj, name)

    @Test
    fun calendarFirstThenKnowledgeBaseThenPjs() {
        val files = listOf(
            file("a", "PJ_buddyfight-app"),
            file("b", KNOWLEDGE_BASE_PJ),
            file("c", "PJ_卒論"),
        )
        val cal = listOf(TaskItem("cal:1", TaskKind.CALENDAR, "バイト", "シフト", due = LocalDate.of(2026, 12, 16)))
        val sections = buildTaskSections(files, cal, emptyMap(), emptySet(), emptyMap())
        assertEquals(listOf(CALENDAR_SECTION_TITLE, KNOWLEDGE_BASE_PJ, "PJ_buddyfight-app", "PJ_卒論"), sections.map { it.title })
    }

    @Test
    fun doneTasksAreHidden() {
        val sections = buildTaskSections(listOf(file("a", "PJ_x"), file("b", "PJ_x")), emptyList(), emptyMap(), setOf("a"), emptyMap())
        assertEquals(listOf("b"), sections.single().items.map { it.id })
    }

    @Test
    fun untouchedFirstThenLongestAgo() {
        val files = listOf(file("new", "PJ_x"), file("recent", "PJ_x"), file("old", "PJ_x"), file("never", "PJ_x"))
        val used = mapOf("new" to 300L, "recent" to 200L, "old" to 100L)
        val sections = buildTaskSections(files, emptyList(), emptyMap(), emptySet(), used)
        assertEquals(listOf("never", "old", "recent", "new"), sections.single().items.map { it.id })
    }

    @Test
    fun pjStyleGivesTagAndUnknownIsDefault() {
        val styles = mapOf("PJ_卒論" to PjStyle(Tag.UNI_STUDY, 0xFFDFCA7D))
        assertEquals(Tag.UNI_STUDY, file("a", "PJ_卒論").tag(styles))
        assertEquals(DEFAULT_PJ_STYLE.tag, file("a", "PJ_謎").tag(styles))
    }

    @Test
    fun parsesCalendarTitleAndDeadline() {
        val t = parseCalendarTask(
            "cal:1", "⚠[バイト] 年末年始のシフトを提出する（〆12/16）",
            "所要: 1日\n締切: 2026-12-16\n店長に LINE で", LocalDate.of(2026, 12, 20),
        )!!
        assertEquals("バイト", t.pj)
        assertEquals("年末年始のシフトを提出する", t.name)
        assertEquals(LocalDate.of(2026, 12, 16), t.due)
        assertEquals("店長に LINE で", t.body)
    }

    @Test
    fun skipsDoneAndUnprefixedEvents() {
        assertNull(parseCalendarTask("1", "✅[卒論] 何か", "", LocalDate.of(2026, 12, 1)))
        assertNull(parseCalendarTask("2", "週次見直し", "", LocalDate.of(2026, 12, 1)))
    }

    @Test
    fun finishingShrinksAllDayBandToTheDoneDay() {
        val e = finishCalendarEvent("⚠[卒論] 図を直す", allDay = true, doneOn = LocalDate.of(2026, 12, 31))!!
        assertEquals("✅⚠[卒論] 図を直す", e.title)
        assertEquals(Instant.parse("2026-12-31T00:00:00Z").toEpochMilli(), e.begin)
        assertEquals(Instant.parse("2027-01-01T00:00:00Z").toEpochMilli(), e.end)
    }

    @Test
    fun finishingKeepsTimedEventTimesAndSkipsAlreadyDone() {
        val timed = finishCalendarEvent("[卒論] 面談", allDay = false, doneOn = LocalDate.of(2026, 12, 27))!!
        assertEquals("✅[卒論] 面談", timed.title)
        assertNull(timed.begin)
        assertNull(timed.end)
        assertNull(finishCalendarEvent("✅[卒論] 面談", allDay = true, doneOn = LocalDate.of(2026, 12, 27)))
    }

    @Test
    fun savedPjOrderFirstThenNewPjsInUsualOrder() {
        val files = listOf(
            file("a", "PJ_x"),
            file("b", KNOWLEDGE_BASE_PJ),
            file("c", "PJ_y"),
            file("d", "PJ_z"),
        )
        val cal = listOf(TaskItem("cal:1", TaskKind.CALENDAR, "バイト", "シフト", due = LocalDate.of(2026, 12, 16)))
        val sections = buildTaskSections(files, cal, emptyMap(), emptySet(), emptyMap(), listOf("PJ_y", "gone", KNOWLEDGE_BASE_PJ))
        assertEquals(
            listOf(CALENDAR_SECTION_TITLE, "PJ_y", KNOWLEDGE_BASE_PJ, "PJ_x", "PJ_z"),
            sections.map { it.title },
        )
    }

    @Test
    fun moveInOrderSwapsAndStopsAtEnds() {
        assertEquals(listOf("b", "a", "c"), moveInOrder(listOf("a", "b", "c"), 1, -1))
        assertEquals(listOf("a", "c", "b"), moveInOrder(listOf("a", "b", "c"), 1, 1))
        assertNull(moveInOrder(listOf("a", "b", "c"), 0, -1))
        assertNull(moveInOrder(listOf("a", "b", "c"), 2, 1))
    }
}
