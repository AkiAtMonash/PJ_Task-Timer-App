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

    private val v3Json = """
        {"status":"success","summary":{"v":3,"month":"2026-12","today":"2026-12-14","budget":100000,
         "days_in_month":31,"fixed":{"total":48620,"items":[]},"waku":1657,"today_spent":600,
         "month_spent":31558,
         "today_payments":[{"time":"09:00","merchant":"カフェ","amount":600,"category":"買い食い","kind":"spend"}],
         "kozeni_settled":0,"kozeni":-11314,
         "daily":[{"day":11,"spent":6610,"delta":-5164,
                   "by_category":{"交通費":440,"送金":6000},
                   "items":[{"time":"00:37","merchant":"モバイルSuica","amount":440,"category":"交通費"},
                            {"time":"16:58","merchant":"あんりさんに送る","amount":6000,"category":"送金"}]},
                  {"day":14,"spent":600,"delta":1057,"by_category":{"買い食い":600},
                   "items":[{"time":"09:00","merchant":"カフェ","amount":600,"category":"買い食い"}]}]}}
    """.trimIndent()

    @Test
    fun readsMonthSpentAndCategoryTotals() {
        val s = PaymentSummaryRules.parse(JSONObject(v3Json))
        assertEquals(31558, s.monthSpent)
        assertEquals(mapOf("交通費" to 440, "送金" to 6000), s.daily[0].byCategory)
        assertEquals(mapOf("買い食い" to 600), s.daily[1].byCategory)
    }

    @Test
    fun readsTheDayItemsBehindABar() {
        val s = PaymentSummaryRules.parse(JSONObject(v3Json))
        assertEquals(listOf("交通費", "送金"), s.daily[0].items.map { it.category })
        assertEquals("あんりさんに送る", s.daily[0].items[1].merchant)
        assertEquals(6000, s.daily[0].items[1].amount)
        assertEquals("00:37", s.daily[0].items[0].time)
        assertEquals(600, s.daily[1].items.single().amount)
    }

    @Test
    fun oldSummaryWithoutNewFieldsStillReads() {
        // v1・v2 の集計が残っていても落ちない（作り直す前の端末でも動く）。
        val s = PaymentSummaryRules.parse(JSONObject(json))
        assertEquals(0, s.monthSpent)
        assertTrue(s.daily.all { it.byCategory.isEmpty() })
        assertTrue(s.daily.all { it.items.isEmpty() })
    }

    private val v4Json = """
        {"status":"success","summary":{"v":4,"month":"2026-12","today":"2026-12-12","budget":100000,
         "days_in_month":31,"fixed":{"total":54620,"items":[]},"waku":1463,"today_spent":610,
         "month_spent":20000,"today_payments":[],"kozeni_settled":-4416,"kozeni":-3563,
         "plans":{"13":1000,"22":1141},"repay_date":"2026-12-22","repay_days_left":10,
         "daily":[]}}
    """.trimIndent()

    @Test
    fun readsPlansAndRepayDays() {
        val s = PaymentSummaryRules.parse(JSONObject(v4Json))
        assertEquals(mapOf(13 to 1000, 22 to 1141), s.plans)
        assertEquals("2026-12-22", s.repayDate)
        assertEquals(10, s.repayDaysLeft)
    }

    @Test
    fun missingRepayFieldsBecomeNull() {
        val s = PaymentSummaryRules.parse(JSONObject(v3Json))
        assertTrue(s.plans.isEmpty())
        assertEquals(null, s.repayDate)
        assertEquals(null, s.repayDaysLeft)
    }

    @Test fun shareKeepsOriginalAndZeroCanBeReopened() {
        val s = PaymentSummaryRules.parse(JSONObject("""
            {"waku":2000,"today_payments":[
              {"id":"a","original":3000,"amount":1000,"category":"外食"},
              {"id":"r","amount":2000,"kind":"receive"}],
              "daily":[{"day":1,"items":[{"id":"b","amount":0,"original":150000}]}]}
        """))
        assertEquals(3000, s.todayPayments.first().original)
        assertEquals(0.5f, PaymentSummaryRules.ringSegments(s).single().second.endInclusive)
        assertTrue(!s.todayPayments.last().editable)
        assertTrue(s.daily.single().items.single().editable)
        assertTrue(!PaymentSummaryRules.parse(JSONObject(json)).todayPayments.first().editable)
    }

    @Test fun specialExpenseSeparatesTheAdvanceFromPreparedMoney() {
        val s = PaymentSummaryRules.parse(JSONObject("""
          {"daily":[{"day":12,"items":[{"id":"t","original":150000,"amount":0,"own":75000,"funds":50000}]}],
           "allocation":{"month":"2026-12","cash":18000,"ready":true,
             "items":[{"id":"t","merchant":"航空券","date":"2026-12-12","due":25000}]}}
        """))
        val p = s.daily.single().items.single()
        assertEquals(75000, p.own)
        assertEquals(50000, p.funds)
        assertEquals(0, p.amount)
        val plan = requireNotNull(s.allocation)
        assertEquals(p.own - p.funds, plan.items.single().due)
        assertTrue(plan.ready)
    }
}
