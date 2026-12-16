package com.aki.tasktimer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MIN = 60_000L
private const val START = 1_784_000_000_000L

class RewardPackRulesTest {

    @Test
    fun `1 回で足すパックの数は 3`() {
        assertEquals(3, PACKS_PER_REWARD)
    }

    @Test
    fun `期限の 1 ミリ秒前ならもらえる`() {
        assertTrue(
            earnsPack(
                startedAt = START,
                plannedMinutes = 30,
                finishPressedAt = START + 30 * MIN - 1,
                extensionCount = 0,
            ),
        )
    }

    @Test
    fun `期限ちょうどならもらえない`() {
        assertFalse(
            earnsPack(
                startedAt = START,
                plannedMinutes = 30,
                finishPressedAt = START + 30 * MIN,
                extensionCount = 0,
            ),
        )
    }

    @Test
    fun `延長が 1 回でもあればもらえない`() {
        assertFalse(
            earnsPack(
                startedAt = START,
                plannedMinutes = 30,
                finishPressedAt = START + 10 * MIN,
                extensionCount = 1,
            ),
        )
    }

    @Test
    fun `plannedMinutes と totalPlannedMinutes が違っても当初の予定で判定する`() {
        // 当初 30 分、延長で合計 60 分になっていたとしても、延長回数が 0 なら
        // 判定に使う plannedMinutes は当初の 30 分。31 分時点は超過なのでもらえない。
        assertFalse(
            earnsPack(
                startedAt = START,
                plannedMinutes = 30,
                finishPressedAt = START + 31 * MIN,
                extensionCount = 0,
            ),
        )
        // 一方、29 分時点なら当初の 30 分以内なのでもらえる（合計 60 分で判定すると
        // 延長を含んだ期限になってしまうが、ここは当初の予定で見る）。
        assertTrue(
            earnsPack(
                startedAt = START,
                plannedMinutes = 30,
                finishPressedAt = START + 29 * MIN,
                extensionCount = 0,
            ),
        )
    }
}
