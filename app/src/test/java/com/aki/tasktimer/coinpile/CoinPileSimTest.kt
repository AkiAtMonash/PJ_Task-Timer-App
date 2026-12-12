package com.aki.tasktimer.coinpile

import com.aki.tasktimer.domain.CoinPileRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoinPileSimTest {

    // 見本と同じ1か月（30日で ¥14,593 前後）を、1日の枠 ¥2,850 の余りとして作る
    private fun month(rich: Float = 1f): List<Int> {
        var x = 7L
        fun r(): Double { x = (x * 1103515245 + 12345) % 2147483648; return x / 2147483648.0 }
        return (0 until 30).flatMap {
            val u = r()
            val v = if (u < .3) 0 else (r() * 2850).toInt()
            CoinPileRules.breakDown((v * rich).toInt())
        }
    }

    private fun run(sim: CoinPileSim): Int {
        var f = 0
        while (!sim.done && f < 2000) { sim.frame(); f++ }
        return f
    }

    @Test
    fun monthFallsAndCountsUpInAFewSeconds() {
        val pieces = month()
        val target = pieces.sum()
        val sim = CoinPileSim(height = 895f, pieces = pieces, target = target, seed = 1L)
        var sawMiddle = false
        var f = 0
        while (!sim.done && f < 2000) {
            sim.frame(); f++
            if (sim.shown in 1 until target) sawMiddle = true
        }
        assertTrue("途中の金額が出る", sawMiddle)
        assertEquals(target, sim.shown)
        assertTrue("10秒以内に終わる（$f コマ）", f < 600)
        val fill = sim.fill()
        assertTrue("30日で画面の約7割（$fill）", fill in .5f..0.9f)
        assertEquals(pieces.size, sim.snapshot().size)
    }

    @Test
    fun richMonthStopsBelowCap() {
        val pieces = month(2.75f)
        val sim = CoinPileSim(height = 895f, pieces = pieces, target = pieces.sum(), seed = 2L)
        run(sim)
        assertTrue("上から1割より下で止まる（${sim.fill()}）", sim.fill() <= 0.92f)
    }

    @Test
    fun negativeMonthCountsDownWithoutCoins() {
        val sim = CoinPileSim(height = 895f, pieces = listOf(500, 10), target = -3563, seed = 3L)
        val f = run(sim)
        assertEquals(-3563, sim.shown)
        assertEquals(CoinPileRules.COUNT_FRAMES, f)
        assertTrue(sim.drawn().isEmpty())
    }
}
