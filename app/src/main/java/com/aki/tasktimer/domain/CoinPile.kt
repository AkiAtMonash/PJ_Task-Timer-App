package com.aki.tasktimer.domain

import java.util.Locale

/**
 * ホームの背景に降らせる小銭の山の決まり（2026-12-12 Aki、見本 v7〜v10）。
 *
 * 締まった日（昨日まで）の余りを、1日ずつ実際の硬貨とお札の枚数に崩して並べる。
 * 使いすぎた日は 0 枚。今日の分はまだ動くので入れない。
 * タスクを始めると、これを月初の分から順に上から降らせ、着地した分だけ小銭の金額を ¥0 から数え上げる。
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

    /**
     * 演出中に出す金額。着地した額の割合だけ、本当の小銭（target）に近づける。
     * 山は締まった日の余りだけなので、今日の出入りがあっても最後はぴったり target になる。
     */
    fun shown(target: Int, landed: Int, total: Int): Int =
        if (total <= 0 || landed >= total) target else (target.toLong() * landed / total).toInt()

    /** マイナスの月・山が空の月：硬貨は降らせず、frames コマかけて ¥0 から target まで数える。 */
    fun shownByTime(target: Int, frame: Int, frames: Int = COUNT_FRAMES): Int =
        if (frame >= frames) target else (target.toLong() * frame / frames).toInt()

    const val COUNT_FRAMES = 70
}

/** 山の中の1枚。x・y は画面の幅を 392 とした座標（px）で、y は床からの高さ。angle はラジアン。 */
data class PilePiece(val d: Int, val x: Float, val y: Float, val angle: Float, val tilt: Float)

/** 降り終わって止まった山。端末に保存し、同じタスクの間は物理を動かさずにこれを描く。 */
data class PileSnapshot(val sessionId: Long, val pieces: List<PilePiece>) {

    fun encode(): String = buildString {
        append(sessionId)
        for (p in pieces) {
            append(';')
            append(String.format(Locale.US, "%d,%.1f,%.1f,%.3f,%.3f", p.d, p.x, p.y, p.angle, p.tilt))
        }
    }

    companion object {
        fun decode(text: String): PileSnapshot? = runCatching {
            val parts = text.split(';')
            val id = parts.first().toLong()
            val pieces = parts.drop(1).filter { it.isNotBlank() }.map { row ->
                val v = row.split(',')
                PilePiece(v[0].toInt(), v[1].toFloat(), v[2].toFloat(), v[3].toFloat(), v[4].toFloat())
            }
            PileSnapshot(id, pieces)
        }.getOrNull()
    }
}
