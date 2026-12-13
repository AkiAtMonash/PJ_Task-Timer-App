package com.aki.tasktimer.domain

import com.aki.tasktimer.data.model.Tag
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
    fun savedOrderFirstThenNewTasksInUsualOrder() {
        val files = listOf(file("a", "PJ_x"), file("b", "PJ_x"), file("c", "PJ_x"), file("d", "PJ_x"))
        val orders = mapOf("PJ_x" to listOf("c", "gone", "a"))
        val sections = buildTaskSections(files, emptyList(), emptyMap(), emptySet(), emptyMap(), orders)
        assertEquals(listOf("c", "a", "b", "d"), sections.single().items.map { it.id })
    }

    @Test
    fun savedOrderOnlyAppliesToItsPj() {
        val files = listOf(file("a", "PJ_x"), file("b", "PJ_x"), file("c", "PJ_y"), file("d", "PJ_y"))
        val orders = mapOf("PJ_x" to listOf("b", "a"))
        val sections = buildTaskSections(files, emptyList(), emptyMap(), emptySet(), emptyMap(), orders)
        assertEquals(listOf(listOf("b", "a"), listOf("c", "d")), sections.map { s -> s.items.map { it.id } })
    }

    @Test
    fun moveInOrderSwapsAndStopsAtEnds() {
        assertEquals(listOf("b", "a", "c"), moveInOrder(listOf("a", "b", "c"), 1, -1))
        assertEquals(listOf("a", "c", "b"), moveInOrder(listOf("a", "b", "c"), 1, 1))
        assertNull(moveInOrder(listOf("a", "b", "c"), 0, -1))
        assertNull(moveInOrder(listOf("a", "b", "c"), 2, 1))
    }
}
