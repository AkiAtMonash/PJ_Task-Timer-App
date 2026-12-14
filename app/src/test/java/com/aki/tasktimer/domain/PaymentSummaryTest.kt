package com.aki.tasktimer.domain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentSummaryTest {

    private val json = """
        {"status":"success","summary":{"v":1,"month":"2026-12","today":"2026-12-11","budget":100000,
         "days_in_month":31,"fixed":{"total":11620,"items":[]},"waku":2850,"today_spent":610,
         "today_payments":[
           {"time":"00:37","merchant":"モバイルSuica","amount":440,"category":"交通費","kind":"spend"},
           {"time":"09:00","merchant":"Google","amount":4120,"category":"その他","kind":"fixed"},
           {"time":"15:17","merchant":"アペックス","amount":170,"category":"買い食い","kind":"spend"}],
         "kozeni_settled":9454,"kozeni":11694,
         "daily":[{"day":1,"spent":2148,"delta":702},{"day":2,"spent":0,"delta":2850}]}}
    """.trimIndent()

    @Test
    fun parsesWorkerResponse() {
        val s = PaymentSummaryRules.parse(JSONObject(json))
        assertEquals(2850, s.waku)
        assertEquals(2240, s.left)
        assertEquals(11694, s.kozeni)
        assertEquals(3, s.todayPayments.size)
        assertEquals("fixed", s.todayPayments[1].kind)
        assertEquals(2, s.daily.size)
    }

    @Test
    fun ringSkipsFixedAndStopsAtOneLap() {
        val s = PaymentSummaryRules.parse(JSONObject(json))
        val seg = PaymentSummaryRules.ringSegments(s)
        assertEquals(listOf("交通費", "買い食い"), seg.map { it.first })
        assertEquals(440f / 2850, seg[0].second.endInclusive, 1e-4f)
        val over = s.copy(todayPayments = s.todayPayments + TodayPayment("21:30", "鳥貴族", 12000, "外食", "spend"))
        assertEquals(1f, PaymentSummaryRules.ringSegments(over).last().second.endInclusive, 1e-6f)
    }

    @Test
    fun ticksDisappearWhenOverBudget() {
        assertEquals(listOf(1000, 2000), PaymentSummaryRules.ticks(2850, 0.5f))
        assertTrue(PaymentSummaryRules.ticks(2850, 1.2f).isEmpty())
    }

    @Test
    fun axisTicksAreRoundAndIncludeZero() {
        assertEquals(listOf(-5000, 0, 5000, 10000, 15000), PaymentSummaryRules.axisTicks(-1700, 11694))
        assertEquals(listOf(0, 1000), PaymentSummaryRules.axisTicks(0, 0))
        assertEquals("¥5k", PaymentSummaryRules.shortYen(5000))
        assertEquals("−¥2k", PaymentSummaryRules.shortYen(-2000))
    }

    private val v2Json = """
        {"status":"success","summary":{"v":2,"month":"2026-12","today":"2026-12-14","budget":100000,
         "days_in_month":31,"fixed":{"total":48620,"items":[]},"waku":1657,"today_spent":600,
         "month_spent":31558,
         "today_payments":[{"time":"09:00","merchant":"カフェ","amount":600,"category":"買い食い","kind":"spend"}],
         "kozeni_settled":0,"kozeni":-11314,
         "daily":[{"day":13,"spent":-1000,"delta":2657,"by_category":{"送金":2000}},
                  {"day":14,"spent":600,"delta":1057,"by_category":{"買い食い":600}}]}}
    """.trimIndent()

    @Test
    fun readsMonthSpentAndCategoryTotals() {
        val s = PaymentSummaryRules.parse(JSONObject(v2Json))
        assertEquals(31558, s.monthSpent)
        assertEquals(mapOf("送金" to 2000), s.daily[0].byCategory)
        assertEquals(mapOf("買い食い" to 600), s.daily[1].byCategory)
    }

    @Test
    fun oldSummaryWithoutNewFieldsStillReads() {
        // v1 の集計が残っていても落ちない（作り直す前の端末でも動く）。
        val s = PaymentSummaryRules.parse(JSONObject(json))
        assertEquals(0, s.monthSpent)
        assertTrue(s.daily.all { it.byCategory.isEmpty() })
    }
}
