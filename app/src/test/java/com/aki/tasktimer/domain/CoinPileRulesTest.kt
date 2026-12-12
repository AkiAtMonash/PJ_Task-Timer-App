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
    fun shownCountsUpToTarget() {
        assertEquals(0, CoinPileRules.shown(14593, 0, 1710))
        assertEquals(7296, CoinPileRules.shown(14593, 855, 1710))
        assertEquals(14593, CoinPileRules.shown(14593, 1710, 1710))
        assertEquals(-3563, CoinPileRules.shownByTime(-3563, 70))
        assertEquals(-1781, CoinPileRules.shownByTime(-3563, 35))
    }

    @Test
    fun snapshotRoundTrips() {
        val snap = PileSnapshot(42L, listOf(PilePiece(500, 120.5f, 30.2f, 0.125f, 0.4f), PilePiece(1000, 10f, 3f, -1f, 1f)))
        val back = PileSnapshot.decode(snap.encode())!!
        assertEquals(42L, back.sessionId)
        assertEquals(2, back.pieces.size)
        assertEquals(500, back.pieces[0].d)
        assertEquals(120.5f, back.pieces[0].x, 0.05f)
        assertEquals(0.4f, back.pieces[0].tilt, 0.001f)
        assertEquals(PileSnapshot(7L, emptyList()), PileSnapshot.decode("7"))
        assertNull(PileSnapshot.decode("abc"))
    }
}
