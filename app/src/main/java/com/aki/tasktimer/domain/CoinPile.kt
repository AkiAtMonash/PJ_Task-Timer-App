package com.aki.tasktimer.domain

/**
 * ホームの背景に降らせる小銭の山の決まり（2026-12-12 Aki、見本 v7〜v12）。
 *
 * 締まった日（昨日まで）の余りを、1日ずつ実際の硬貨とお札の枚数に崩して並べる。
 * 使いすぎた日は 0 枚。今日の分はまだ動くので入れない。
 * タスクを始めると、これを月初の分から順に上から降らせ、着地した分だけ小銭の金額を ¥0 から数え上げる（数えるのは背景の3Dの画面）。
 */
object CoinPileRules {

    /** 崩す単位。5千円札・1万円札は使わず、千円札までにする（山に札ばかり積もらないように）。 */
    val DENOMS = listOf(1000, 500, 100, 50, 10, 5, 1)

    /** 金額を大きい単位から順に崩す。510 → [500, 10]。0 以下は空。 */
    fun breakDown(amount: Int): List<Int> {
        var r = maxOf(0, amount)
        val out = mutableListOf<Int>()
        for (d in DENOMS) while (r >= d) { out += d; r -= d }
        return out
    }

    /** 今日が何日か。summary.today（YYYY-MM-DD）から取る。読めなければ daily のいちばん後ろの日。 */
    fun todayDay(s: PaymentSummary): Int =
        s.today.takeLast(2).toIntOrNull() ?: (s.daily.maxOfOrNull { it.day } ?: 0)

    /** 山にする硬貨とお札を、降らせる順（月初の日から）に並べる。 */
    fun pieces(s: PaymentSummary): List<Int> {
        val today = todayDay(s)
        return s.daily.filter { it.day < today && it.delta > 0 }.sortedBy { it.day }.flatMap { breakDown(it.delta) }
    }
}

/**
 * 降り終わって止まった山。中身（json）は背景の3Dの画面が作る、硬貨とお札1枚ずつの位置と向き。
 * 端末に保存し、同じタスクの間は物理を動かさずにこれを描く。
 */
data class PileSnapshot(val sessionId: Long, val json: String) {

    fun encode(): String = "$sessionId\n$json"

    companion object {
        fun decode(text: String): PileSnapshot? {
            val nl = text.indexOf('\n')
            if (nl <= 0) return null
            val id = text.substring(0, nl).toLongOrNull() ?: return null
            return PileSnapshot(id, text.substring(nl + 1))
        }
    }
}
