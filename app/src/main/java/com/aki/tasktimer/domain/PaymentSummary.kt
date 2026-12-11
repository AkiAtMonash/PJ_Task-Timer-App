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
) {
    /** 1日の枠のうち今日あと使える額。マイナスなら超過。 */
    val left: Int get() = waku - todaySpent

    /** 今日の小銭の出入り（枠 − 今日使った額）。 */
    val todayDelta: Int get() = waku - todaySpent

    /** 今日使った額が枠の何倍か。 */
    val laps: Float get() = if (waku <= 0) 0f else todaySpent.toFloat() / waku
}

/** kind: "spend"（枠と比べる支出）・"fixed"（固定費。比べない）・"receive"（受取。支出から引く） */
data class TodayPayment(val time: String, val merchant: String, val amount: Int, val category: String, val kind: String)

data class DayDelta(val day: Int, val spent: Int, val delta: Int)

/**
 * 小銭の千円札の札束の並べ方。total はいちばん上のゲージの札を含む枚数。15枚を超えたら上下2段にする。
 * step は重ねのずれ（dp）。列が長くなるほど詰めて、札束の高さを一定に抑える。
 */
data class BillStack(val total: Int, val rows: Int, val perRow: Int, val step: Float, val topFraction: Float)

object PaymentSummaryRules {

    fun parse(json: JSONObject): PaymentSummary {
        val s = json.optJSONObject("summary") ?: json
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
                    category = o.optString("category").ifBlank { "その他" },
                    kind = o.optString("kind").ifBlank { "spend" },
                )
            },
            kozeniSettled = s.optInt("kozeni_settled"),
            kozeni = s.optInt("kozeni"),
            daily = (0 until (daily?.length() ?: 0)).mapNotNull { i ->
                val o = daily?.optJSONObject(i) ?: return@mapNotNull null
                DayDelta(o.optInt("day"), o.optInt("spent"), o.optInt("delta"))
            },
        )
    }

    const val PER_ROW = 15
    private const val MAX_STEP = 2.4f
    private const val STACK_SPAN = 22f

    /** 小銭（マイナスは借りている額）を千円札の枚数と、いちばん上の札の満ち具合に分けて並べ方を決める。 */
    fun billStack(amount: Int): BillStack {
        val abs = kotlin.math.abs(amount)
        val total = abs / 1000 + 1
        val rows = if (total > PER_ROW) 2 else 1
        val per = (total + rows - 1) / rows
        val step = if (per > 1) minOf(MAX_STEP, STACK_SPAN / (per - 1)) else 0f
        return BillStack(total, rows, per, step, (abs % 1000) / 1000f)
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
