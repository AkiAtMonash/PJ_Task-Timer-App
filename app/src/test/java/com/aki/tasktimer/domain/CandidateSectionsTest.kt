package com.aki.tasktimer.domain

import com.aki.tasktimer.data.model.Tag
import com.aki.tasktimer.data.model.TaskPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun preset(id: Long, uses: Int = 1, tag: Tag = Tag.CHORE, usedAt: Long = id) = TaskPreset(
    id = id,
    name = "task$id",
    tag = tag,
    lastGoal = null,
    lastPlannedMinutes = 30,
    useCount = uses,
    lastUsedAt = usedAt,
)

private fun ids(list: List<TaskPreset>) = list.map { it.id }

class CandidateSectionsTest {

    // ---- 振り分け ----

    @Test
    fun `タグごとにまとまり、タグの定義順に並ぶ。空のタグは入らない`() {
        val presets = listOf(
            preset(1, uses = 9, tag = Tag.CHORE),
            preset(2, uses = 8, tag = Tag.SLEEP),
            preset(3, uses = 7, tag = Tag.CHORE),
        )
        val sections = buildCandidateSections(presets, recent = emptyList())
        assertEquals(listOf(listOf(2L), listOf(1L, 3L)), sections.groups.map(::ids))
    }

    @Test
    fun `1回しか使っていない名前はタグのまとまりに入らない`() {
        val presets = listOf(preset(1, uses = 3), preset(2, uses = 1))
        val sections = buildCandidateSections(presets, recent = emptyList())
        assertEquals(listOf(listOf(1L)), sections.groups.map(::ids))
        assertTrue(sections.recent.isEmpty())
    }

    @Test
    fun `一度きりの名前は最近でだけ拾える。まとまりに出ているものは重ねて出さない`() {
        val frequent = preset(1, uses = 3)
        val oneOff = preset(2, uses = 1)
        val sections = buildCandidateSections(listOf(frequent, oneOff), recent = listOf(frequent, oneOff))
        assertEquals(listOf(listOf(1L)), sections.groups.map(::ids))
        assertEquals(listOf(2L), ids(sections.recent))
    }

    // ---- 高さ（3 列・候補 44dp・隙間 8dp・見出し 22dp・まとまりの間 12dp） ----

    @Test
    fun `候補が無ければ高さ0`() {
        assertEquals(0f, candidateSectionsHeightDp(CandidateSections()), 0.01f)
    }

    @Test
    fun `まとまりは見出しなしで行数ぶん、最近だけ見出しがつく`() {
        val sections = CandidateSections(
            groups = listOf((1L..4L).map { preset(it, uses = 3) }, listOf(preset(5, uses = 3))),
            recent = listOf(preset(6)),
        )
        // 4 個 = 2 行 96 ＋ 12 ＋ 1 行 44 ＋ 12 ＋ 最近（22 + 44）= 230
        assertEquals(230f, candidateSectionsHeightDp(sections), 0.01f)
    }

    // ---- 余白に収める ----

    @Test
    fun `収まっていれば削らない`() {
        val sections = CandidateSections(groups = listOf(listOf(preset(1, uses = 3))), recent = listOf(preset(2)))
        assertEquals(sections, fitCandidateSections(sections, availableHeightDp = 1000f))
    }

    @Test
    fun `溢れたらタグをまたいで使用回数の少ないものから削る。最近は残す`() {
        val sections = CandidateSections(
            groups = listOf(
                listOf(preset(1, uses = 9, tag = Tag.SLEEP)),
                listOf(preset(2, uses = 8), preset(3, uses = 5), preset(4, uses = 4), preset(5, uses = 2)),
            ),
            recent = listOf(preset(6)),
        )
        // 1 行 44 ＋ 12 ＋ 1 行 44 ＋ 12 ＋ 最近 66 = 178 まで入る。Chore が 2 行から 1 行に減るまで削る
        val fitted = fitCandidateSections(sections, availableHeightDp = 178f)
        assertEquals(listOf(listOf(1L), listOf(2L, 3L, 4L)), fitted.groups.map(::ids))
        assertEquals(listOf(6L), ids(fitted.recent))
    }

    @Test
    fun `同じ回数なら長く使っていないほうから削る`() {
        val sections = CandidateSections(
            groups = listOf((1L..4L).map { preset(it, uses = 2, usedAt = 10 - it) }),
        )
        val fitted = fitCandidateSections(sections, availableHeightDp = 44f)
        assertEquals(listOf(listOf(1L, 2L, 3L)), fitted.groups.map(::ids))
    }

    @Test
    fun `まとまりを全部削っても溢れるなら最近も削る`() {
        val sections = CandidateSections(groups = listOf(listOf(preset(1, uses = 3))), recent = listOf(preset(2)))
        val fitted = fitCandidateSections(sections, availableHeightDp = 10f)
        assertTrue(fitted.isEmpty)
    }
}
