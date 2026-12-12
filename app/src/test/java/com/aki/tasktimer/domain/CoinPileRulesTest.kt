package com.aki.tasktimer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoinPileRulesTest {

    private fun summary(today: String, daily: List<DayDelta>, kozeni: Int = 0) = PaymentSummary(
        today = today, budget = 100000, daysInMonth = 31, fixedTotal = 0, waku = 2850, todaySpent = 0,
        todayPayments = emptyList(), kozeniSettled = 0, kozeni = kozeni, daily = daily,
    )

    @Test
    fun breakDownUsesRealCoins() {
        assertEquals(listOf(500, 10), CoinPileRules.breakDown(510))
        assertEquals(listOf(1000, 100, 100), CoinPileRules.breakDown(1200))
        assertEquals(listOf(1000, 100, 100, 100, 100, 50, 10, 1, 1, 1), CoinPileRules.breakDown(1463))
        assertTrue(CoinPileRules.breakDown(0).isEmpty())
        assertTrue(CoinPileRules.breakDown(-300).isEmpty())
    }

    @Test
    fun piecesAreSettledSurplusDaysInOrder() {
        val s = summary(
            "2026-12-04",
            listOf(DayDelta(2, 2340, 510), DayDelta(1, 1650, 1200), DayDelta(3, 5000, -2150), DayDelta(4, 0, 2850)),
        )
        // 4日（今日）はまだ動くので入れない。3日は使いすぎで 0 枚。
        assertEquals(listOf(1000, 100, 100, 500, 10), CoinPileRules.pieces(s))
        assertEquals(4, CoinPileRules.todayDay(s))
    }

    @Test
    fun snapshotRoundTrips() {
        val json = """{"floor":0,"pieces":[[500,1.2,0.3,0,0,0,0,1]]}"""
        val back = PileSnapshot.decode(PileSnapshot(42L, json).encode())!!
        assertEquals(42L, back.sessionId)
        assertEquals(json, back.json)
        assertNull(PileSnapshot.decode("abc"))
        assertNull(PileSnapshot.decode("x\n{}"))
    }
}
