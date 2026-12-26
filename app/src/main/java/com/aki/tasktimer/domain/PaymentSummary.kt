package com.aki.tasktimer.domain

import org.json.JSONObject

/**
 * Worker `life-logs-ingest` の GET /payments/summary が返す、今月の決済の集計（決済確認 ADR 0017・0018）。
 * 計算の決まりは Worker だけが持つ。アプリはここで受け取った数字を並べるだけで、足し引きの判断はしない。
 */
data class PaymentSummary(
    val today: String,
    val budget: Int,
    val daysInMonth: Int,
    val fixedTotal: Int,
    val waku: Int,
    val todaySpent: Int,
    val todayPayments: List<TodayPayment>,
    val kozeniSettled: Int,
    val kozeni: Int,
    val daily: List<DayDelta>,
    /** 今月の決済（固定費を除く。送金は含む）。Worker が数える。 */
    val monthSpent: Int = 0,
    /** 稼ぐ日：その日はこの額で過ごすと決めた日（日 → 予定額）。ADR 0019 */
    val plans: Map<Int, Int> = emptyMap(),
    /** 小銭がゼロに戻る日（YYYY-MM-DD）。予定の合計で届かないときは null */
    val repayDate: String? = null,
    /** 今日からゼロに戻る日まで何日か。今日なら 0、届かないときは null */
    val repayDaysLeft: Int? = null,
    val allocation: Allocation? = null,
) {
    /** 1日の枠のうち今日あと使える額。マイナスなら超過。 */
    val left: Int get() = waku - todaySpent

    /** 今日の小銭の出入り（枠 − 今日使った額）。 */
    val todayDelta: Int get() = waku - todaySpent

    /** 今日使った額が枠の何倍か。 */
    val laps: Float get() = if (waku <= 0) 0f else todaySpent.toFloat() / waku
}

/** kind: "spend"（枠と比べる支出）・"fixed"（固定費。比べない）・"receive"（受取。小銭に加算しない） */
typealias TodayPayment = PaymentItem

/**
 * 1日の棒。byCategory は固定費を除いた支出のカテゴリ別の額（送金は「送金」）。
 * items は棒を押したときに出すその日の決済（固定費と受取は含まない）。
 * 古い集計（v1・v2）には無いので、空のまま読む。
 */
data class DayDelta(
    val day: Int,
    val spent: Int,
    val delta: Int,
    val byCategory: Map<String, Int> = emptyMap(),
    val items: List<PaymentItem> = emptyList(),
)

/** 棒を押したときに出す、その日の決済1件。 */
data class PaymentItem(
    val time: String, val merchant: String, val amount: Int, val category: String,
    val kind: String = "spend", val id: String = "", val original: Int = amount,
    val own: Int = amount, val funds: Int = 0,
) {
    val editable get() = kind == "spend" && id.isNotBlank() && original > 0
}

data class Due(val id: String, val merchant: String, val date: String, val due: Int)
data class Allocation(val month: String, val cash: Int, val ready: Boolean, val items: List<Due>)

object PaymentSummaryRules {

    fun parse(json: JSONObject): PaymentSummary {
        val s = json.optJSONObject("summary") ?: json
        fun category(raw: String) = if (raw.isBlank() || (s.optInt("v") < 6 && raw == "その他")) "未分類" else raw
        val payments = s.optJSONArray("today_payments")
        val daily = s.optJSONArray("daily")
        return PaymentSummary(
            today = s.optString("today"),
            budget = s.optInt("budget"),
            daysInMonth = s.optInt("days_in_month"),
            fixedTotal = s.optJSONObject("fixed")?.optInt("total") ?: 0,
            waku = s.optInt("waku"),
            todaySpent = s.optInt("today_spent"),
            todayPayments = (0 until (payments?.length() ?: 0)).mapNotNull { i ->
                val o = payments?.optJSONObject(i) ?: return@mapNotNull null
                TodayPayment(
                    time = o.optString("time"),
                    merchant = o.optString("merchant"),
                    amount = o.optInt("amount"),
                    id = o.optString("id"), original = o.optInt("original", o.optInt("amount")),
                    own = o.optInt("own", o.optInt("amount")), funds = o.optInt("funds"),
                    category = category(o.optString("category")),
                    kind = o.optString("kind").ifBlank { "spend" },
                )
            },
            kozeniSettled = s.optInt("kozeni_settled"),
            kozeni = s.optInt("kozeni"),
            daily = (0 until (daily?.length() ?: 0)).mapNotNull { i ->
                val o = daily?.optJSONObject(i) ?: return@mapNotNull null
                val cats = o.optJSONObject("by_category")
                val items = o.optJSONArray("items")
                DayDelta(
                    day = o.optInt("day"),
                    spent = o.optInt("spent"),
                    delta = o.optInt("delta"),
                    byCategory = if (cats == null) emptyMap() else cats.keys().asSequence()
                        .associate { k -> category(k) to cats.optInt(k) }
                        .filterValues { it != 0 },
                    items = (0 until (items?.length() ?: 0)).mapNotNull { j ->
                        val item = items?.optJSONObject(j) ?: return@mapNotNull null
                        PaymentItem(
                            time = item.optString("time"),
                            merchant = item.optString("merchant"),
                            amount = item.optInt("amount"),
                            id = item.optString("id"), original = item.optInt("original", item.optInt("amount")),
                            own = item.optInt("own", item.optInt("amount")), funds = item.optInt("funds"),
                            category = category(item.optString("category")),
                        )
                    },
                )
            },
            monthSpent = s.optInt("month_spent"),
            allocation = s.optJSONObject("allocation")?.let { plan ->
                val rows = plan.getJSONArray("items")
                Allocation(plan.getString("month"), plan.getInt("cash"), plan.getBoolean("ready"),
                    List(rows.length()) { i ->
                        val row = rows.getJSONObject(i)
                        Due(row.getString("id"), row.getString("merchant"), row.getString("date"), row.getInt("due"))
                    })
            },
            plans = s.optJSONObject("plans")?.let { o ->
                o.keys().asSequence().mapNotNull { k -> k.toIntOrNull() }
                    .associateWith { d -> o.optInt(d.toString()) }
            } ?: emptyMap(),
            repayDate = if (s.isNull("repay_date")) null else s.optString("repay_date").ifBlank { null },
            repayDaysLeft = if (s.isNull("repay_days_left")) null else s.optInt("repay_days_left"),
        )
    }

    /**
     * リングの塗り。枠を超えるまでの支出を、届いた順に1件ずつ割合（0〜1）で返す。
     * 受取・固定費は塗らない（枠との比較に入らないか、支出から引くものなので）。
     */
    fun ringSegments(summary: PaymentSummary): List<Pair<String, ClosedFloatingPointRange<Float>>> {
        if (summary.waku <= 0) return emptyList()
        var acc = 0
        val out = mutableListOf<Pair<String, ClosedFloatingPointRange<Float>>>()
        for (p in summary.todayPayments) {
            if (p.kind != "spend") continue
            val from = minOf(acc.toFloat() / summary.waku, 1f)
            acc += p.amount
            val to = minOf(acc.toFloat() / summary.waku, 1f)
            if (to > from) out += p.category to (from..to)
        }
        return out
    }

    /** グラフの縦軸の目盛り。0 を含み、きりのいい刻みで線が5本以内になるようにする。 */
    fun axisTicks(lo: Int, hi: Int): List<Int> {
        val step = listOf(1_000, 2_000, 5_000, 10_000, 20_000, 50_000, 100_000)
            .firstOrNull { st -> ceilDiv(maxOf(hi, 0), st) - floorDiv(minOf(lo, 0), st) <= 4 } ?: 200_000
        val from = floorDiv(minOf(lo, 0), step) * step
        val to = maxOf(ceilDiv(maxOf(hi, 0), step) * step, from + step)
        return (from..to step step).toList()
    }

    /** 軸のラベル用の短い金額。5000 → "¥5k"、−2000 → "−¥2k"。 */
    fun shortYen(v: Int): String = if (v == 0) "¥0" else (if (v < 0) "−" else "") + "¥" + (kotlin.math.abs(v) / 1000) + "k"

    private fun floorDiv(a: Int, b: Int) = Math.floorDiv(a, b)
    private fun ceilDiv(a: Int, b: Int) = -Math.floorDiv(-a, b)

    /** ¥1,000 ごとの目盛り。枠を超えたら出さない。 */
    fun ticks(waku: Int, laps: Float): List<Int> =
        if (laps > 1f) emptyList() else (1..3).map { it * 1000 }.filter { it < waku }
}
