package com.aki.tasktimer.coinpile

import com.aki.tasktimer.domain.CoinPileRules
import com.aki.tasktimer.domain.PilePiece
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random
import org.jbox2d.collision.shapes.EdgeShape
import org.jbox2d.collision.shapes.PolygonShape
import org.jbox2d.common.Vec2
import org.jbox2d.dynamics.Body
import org.jbox2d.dynamics.BodyDef
import org.jbox2d.dynamics.BodyType
import org.jbox2d.dynamics.FixtureDef
import org.jbox2d.dynamics.World

/**
 * タスク開始の演出：月初からの硬貨とお札を上から降らせて山にする（見本 v10 の B 案を移したもの）。
 *
 * 画面の幅を [W]＝392 とした座標（px）で動かし、描く側が実際の幅に合わせて拡大する。
 * 物理は降っている数秒だけ動かす。止まったら [snapshot] を保存し、以後は静止画として描く（電池と負荷を抑えるため）。
 * 1コマは 1/60 秒。描く側が経過時間に合わせて [frame] を呼ぶ。
 *
 * @param height 画面の高さ（幅 392 に換算した px）。
 * @param pieces 降らせる硬貨とお札（[CoinPileRules.pieces]）。空なら物理は動かさず、金額だけ時間で数える。
 * @param target 数え上げの行き先（いまの小銭）。マイナスなら ¥0 から数え下がるだけで、硬貨は降らせない。
 */
class CoinPileSim(
    val height: Float,
    pieces: List<Int>,
    private val target: Int,
    seed: Long,
) {
    /** 描く側に渡す1枚。live は落ちている途中（濃く描き、回して見せる）。 */
    data class Drawn(val d: Int, val x: Float, val y: Float, val angle: Float, val tilt: Float, val live: Boolean, val spin: Float)

    private class Piece(val d: Int, val body: Body, val tilt: Float, val phase: Float) {
        var landed = false
        var t = 0
        var slow = 0
        var spin = 0f
    }

    private class Queued(val d: Int, var wait: Int, val x: Float)

    private val rand = Random(seed)
    private val world = World(Vec2(0f, GRAVITY))
    private val objs = mutableListOf<Piece>()
    private val queue = mutableListOf<Queued>()
    private val total = if (target > 0) pieces.sum() else 0
    private val byTime = target <= 0 || pieces.isEmpty()
    private var landedSum = 0
    private var frames = 0
    private var calm = 0

    /** 演出が終わったら true。以後 [frame] を呼んでも何もしない。 */
    var done = false
        private set

    init {
        val ground = world.createBody(BodyDef())
        fun edge(x1: Float, y1: Float, x2: Float, y2: Float) {
            val s = EdgeShape().apply { set(Vec2(x1 / PX, y1 / PX), Vec2(x2 / PX, y2 / PX)) }
            ground.createFixture(FixtureDef().apply { shape = s; friction = .9f })
        }
        edge(-W, height - FLOOR, 2 * W, height - FLOOR)
        edge(0f, -3 * height, 0f, height)
        edge(W, -3 * height, W, height)
        if (!byTime) {
            // 数秒で降り終わるよう、枚数が多いほど間隔を詰める（全部で約2.5秒のうちに出し切る）
            val gap = (150f / pieces.size).coerceIn(1.2f, 10f)
            pieces.forEachIndexed { i, d ->
                val spread = (rand.nextFloat() + rand.nextFloat() + rand.nextFloat() - 1.5f) * W * .6f
                queue += Queued(d, (i * gap).roundToInt() + 1, W / 2 + spread)
            }
        }
    }

    /** いま出す金額。演出が終わったら本当の小銭。 */
    val shown: Int
        get() = when {
            done -> target
            byTime -> CoinPileRules.shownByTime(target, frames)
            else -> CoinPileRules.shown(target, landedSum, total)
        }

    /** 1コマ進める。 */
    fun frame() {
        if (done) return
        frames++
        if (byTime) {
            if (frames >= CoinPileRules.COUNT_FRAMES) done = true
            return
        }
        for (q in queue) q.wait--
        queue.filter { it.wait <= 0 }.forEach { spawn(it.d, it.x, -40f) }
        queue.removeAll { it.wait <= 0 }
        for (o in objs) {
            if (o.landed) continue
            o.t++
            val v = o.body.linearVelocity
            val vy = v.y * PX / 60
            if (o.d == 1000) {
                // お札：左右に揺れながら舞い落ちる。何かに乗って止まったら物理に任せる
                if (o.t > 8 && vy < 1.2f) o.slow++ else o.slow = 0
                if (o.slow >= 3 || o.t > 600) { land(o); continue }
                val sway = cos(o.t * .05f + o.phase)
                o.body.isAwake = true
                o.body.linearVelocity = Vec2(sway * 1.5f * 60 / PX, BILL_FALL * 60 / PX)
                o.body.angularVelocity = sway * .012f * 60
                o.spin += .06f
            } else {
                // 硬貨：重力のまま落ちて弾む。止まるまでは回って見せる
                o.spin += min(.35f, abs(vy) * .05f + .05f)
                val speed = hypot(v.x, v.y) * PX / 60
                if (o.t > 20 && speed < .25f) o.slow++ else o.slow = 0
                if (o.slow >= 12 || o.t > 240) land(o)
            }
        }
        world.step(1f / 60, 8, 3)
        val busy = queue.isNotEmpty() || objs.any { !it.landed }
        calm = if (busy) 0 else calm + 1
        if (calm == 1) capPile()
        if (calm >= 40 || frames > MAX_FRAMES) done = true
    }

    /** 描く順（奥＝画面の上から手前へ）に並べた全部の硬貨とお札。 */
    fun drawn(): List<Drawn> = objs.map { o ->
        val p = o.body.position
        Drawn(o.d, p.x * PX, p.y * PX, o.body.angle, o.tilt, !o.landed, o.spin)
    }.sortedBy { it.y }

    /** 止まった山。y は床からの高さにして保存する（画面の高さが変わっても床にそろえて描けるように）。 */
    fun snapshot(): List<PilePiece> = drawn().map { PilePiece(it.d, it.x, height - it.y, it.angle, it.tilt) }

    /** 山の頭が画面の上から何割の所まで来ているか（0〜1）。テストと調整用。 */
    fun fill(): Float = (height - FLOOR - pileTop(settled = true)) / height

    private fun land(o: Piece) {
        o.landed = true
        landedSum += o.d
    }

    private fun spawn(d: Int, x: Float, y: Float) {
        val tilt: Float
        val w: Float
        val h: Float
        val heavy = d != 1000
        if (heavy) {
            tilt = pickTilt()
            val r = coinRadius(d)
            w = 2 * r
            h = 2 * r * tilt + r * .18f
        } else {
            tilt = 1f
            w = BILL_W
            h = BILL_H
        }
        val def = BodyDef().apply {
            type = BodyType.DYNAMIC
            position.set(x / PX, y / PX)
            linearDamping = if (heavy) 0f else 1.5f
            angularDamping = if (heavy) 1f else 3f
        }
        val body = world.createBody(def)
        val shape = PolygonShape().apply { setAsBox(w / 2 / PX, h / 2 / PX) }
        body.createFixture(FixtureDef().apply {
            this.shape = shape
            density = if (heavy) 6f else .5f
            friction = if (heavy) .7f else .9f
            restitution = if (heavy) .25f else 0f
        })
        objs += Piece(d, body, tilt, rand.nextFloat() * 6)
    }

    /** 硬貨の寝かせ方：多くは斜めに寝た楕円、1割ほどは横倒しで縁だけが見える。 */
    private fun pickTilt(): Float {
        val u = rand.nextFloat()
        return if (u < .1f) .07f + rand.nextFloat() * .06f else .3f + rand.nextFloat() * .32f
    }

    private fun pileTop(settled: Boolean): Float {
        var m = height - FLOOR
        for (o in objs) {
            if (settled) {
                val v = o.body.linearVelocity
                if (hypot(v.x, v.y) * PX / 60 > .6f || !o.landed) continue
            }
            m = min(m, o.body.position.y * PX)
        }
        return m
    }

    /** 多い月：山の頭が上限を超えたら、いちばん下にあるものから消して沈める。 */
    private fun capPile() {
        var guard = 0
        while (pileTop(settled = true) < height * CAP && objs.isNotEmpty() && guard++ < 12) {
            val deep = objs.filter { it.landed }.sortedByDescending { it.body.position.y }.take(4)
            for (o in deep) {
                world.destroyBody(o.body)
                objs.remove(o)
            }
            repeat(40) { world.step(1f / 60, 8, 3) }
        }
    }

    companion object {
        /** 画面の幅を 392 として計算する（見本と同じ。描く側が実際の幅に拡大する）。 */
        const val W = 392f

        /** Box2D は m 単位なので 1m＝30px として換算する。 */
        private const val PX = 30f
        private const val GRAVITY = 55f
        private const val FLOOR = 4f

        /** 30日目で画面の約7割が埋まるよう合わせた大きさ（見本 v10 の B 案）。 */
        const val SIZE = 1.15f
        val BILL_W = 105f * SIZE
        val BILL_H = 12f * SIZE

        /** 演出中のお札の落ちる速さ（px/コマ）。v9 の 3.2 より速くして数秒で終わらせる。 */
        private const val BILL_FALL = 6f

        /** 山の頭は画面の上から12%で頭打ち。 */
        private const val CAP = .12f

        /** 何かあっても約15秒で物理を止める。 */
        private const val MAX_FRAMES = 900

        /** 硬貨の直径（mm）。画面上の半径（px）は mm × SIZE。 */
        val COIN_MM = mapOf(500 to 26.5f, 100 to 22.6f, 50 to 21f, 10 to 23.5f, 5 to 22f, 1 to 20f)

        fun coinRadius(d: Int): Float = (COIN_MM[d] ?: 22f) * SIZE
    }
}
