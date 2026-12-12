package com.aki.tasktimer.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aki.tasktimer.R
import com.aki.tasktimer.coinpile.CoinPileSim
import com.aki.tasktimer.domain.PaymentSummary
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.isActive

/** 山の濃さ。時間の数字や「タスクを終了する」より目立たないよう、暗く薄く描く（見本 v7〜v10）。 */
private const val PILE_ALPHA = 0.27f

/** 落ちている途中の硬貨とお札は少し濃くして、動きが見えるようにする。 */
private const val LIVE_ALPHA = 0.67f

/** 硬貨の色。c：面、e：縁と刻印、h：光の当たる所。hole は穴あき（5円・50円）。 */
private class CoinLook(val c: Color, val e: Color, val h: Color, val hole: Boolean = false)

private val COIN_LOOK = mapOf(
    500 to CoinLook(Color(0xFFC9B37A), Color(0xFF7E6D42), Color(0xFFEFE3B8)),
    100 to CoinLook(Color(0xFFC4C4C4), Color(0xFF7A7A7A), Color(0xFFF2F2F2)),
    50 to CoinLook(Color(0xFFCFCFCF), Color(0xFF808080), Color(0xFFF5F5F5), hole = true),
    10 to CoinLook(Color(0xFFB9785A), Color(0xFF6E412D), Color(0xFFE0A88A)),
    5 to CoinLook(Color(0xFFD1B45A), Color(0xFF7E6A30), Color(0xFFF1DE98), hole = true),
    1 to CoinLook(Color(0xFFDADADA), Color(0xFF9A9A9A), Color(0xFFFFFFFF)),
)

/** お札は色を抑えて沈ませる（彩度 0.45、明るさ 0.8）。 */
private val BillTone = ColorFilter.colorMatrix(
    ColorMatrix().apply {
        setToSaturation(0.45f)
        timesAssign(ColorMatrix(floatArrayOf(0.8f, 0f, 0f, 0f, 0f, 0f, 0.8f, 0f, 0f, 0f, 0f, 0f, 0.8f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
    },
)

/**
 * 進行中の画面の背景に、今月の小銭の硬貨とお札の山を描く。
 * タスクを始めた直後だけ上から降らせ（[CoinPileController]）、止まったあとは静止画として描く。
 * 山は画面の下にそろえる（上に警告の帯が出て画面の高さが変わっても、床に乗ったままにする）。
 */
@Composable
fun CoinPileBackground(
    controller: CoinPileController,
    sessionId: Long,
    summary: PaymentSummary?,
    modifier: Modifier = Modifier,
) {
    val frame by controller.frame.collectAsStateWithLifecycle()
    val bill = ImageBitmap.imageResource(R.drawable.bill_1000)
    val label = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            isFakeBoldText = true
            typeface = android.graphics.Typeface.MONOSPACE
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        if (w <= 0 || h <= 0) return@BoxWithConstraints
        val worldH = CoinPileSim.W * h / w
        LaunchedEffect(sessionId, summary != null) {
            if (summary != null) controller.bind(sessionId, summary, worldH)
        }
        val animating = frame?.animating == true
        LaunchedEffect(animating) {
            if (!animating) return@LaunchedEffect
            var last = 0L
            while (isActive) {
                withFrameNanos { t ->
                    // 画面のコマが飛んでも、物理は 1/60 秒ずつ進める（最大4コマまで追いつく）
                    val n = if (last == 0L) 1 else ((t - last) / 16_666_667.0).roundToInt().coerceIn(1, 4)
                    last = t
                    controller.advance(n)
                }
            }
        }
        val f = frame ?: return@BoxWithConstraints
        Canvas(Modifier.fillMaxSize()) {
            val k = size.width / CoinPileSim.W
            val dy = size.height - f.height * k
            for (p in f.pieces) {
                withTransform({
                    translate(p.x * k, p.y * k + dy)
                    scale(k, k, pivot = Offset.Zero)
                }) {
                    if (p.d == 1000) drawBill(bill, p) else drawCoin(p, label)
                }
            }
        }
    }
}

/** 寝た円盤を斜め上から見た絵：下に縁の厚みとぎざ、上に光の当たった面。 */
private fun DrawScope.drawCoin(p: CoinPileSim.Drawn, label: android.graphics.Paint) {
    val look = COIN_LOOK[p.d] ?: return
    val alpha = if (p.live) LIVE_ALPHA else PILE_ALPHA
    val tilt = if (p.live) max(.08f, abs(cos(p.spin))) else p.tilt
    val r = CoinPileSim.coinRadius(p.d)
    val ry = max(r * .04f, r * tilt)
    val th = r * .18f
    val top = -th / 2
    val bot = th / 2
    withTransform({ rotate(Math.toDegrees(p.angle.toDouble()).toFloat(), pivot = Offset.Zero) }) {
        // 縁（厚み）
        drawOval(look.e, Offset(-r, bot - ry), Size(2 * r, 2 * ry), alpha = alpha)
        drawRect(look.e, Offset(-r, top), Size(2 * r, th), alpha = alpha)
        var i = -r + 3
        while (i < r - 2) {
            val kk = sqrt(1 - (i / r) * (i / r))
            drawLine(Color.Black.copy(alpha = .35f), Offset(i, top + ry * kk), Offset(i, bot + ry * kk), strokeWidth = .6f, alpha = alpha)
            i += 3.2f
        }
        // 面
        if (ry > r * .06f) {
            val brush = Brush.linearGradient(
                0f to look.h, .55f to look.c, 1f to look.e,
                start = Offset(-r * .6f, top - ry), end = Offset(r * .6f, top + ry),
            )
            drawOval(brush, Offset(-r, top - ry), Size(2 * r, 2 * ry), alpha = alpha)
            drawOval(look.e, Offset(-r * .82f, top - ry * .82f), Size(2 * r * .82f, 2 * ry * .82f), alpha = alpha, style = Stroke(1f))
            if (look.hole) {
                drawOval(Color(0xFF0B0B0B), Offset(-r * .27f, top - ry * .27f), Size(2 * r * .27f, 2 * ry * .27f), alpha = alpha)
            } else if (tilt > .28f) {
                withTransform({ scale(1f, tilt, pivot = Offset(0f, top)) }) {
                    label.color = android.graphics.Color.argb((alpha * 255).toInt(), (look.e.red * 255).toInt(), (look.e.green * 255).toInt(), (look.e.blue * 255).toInt())
                    label.textSize = r * .62f
                    drawContext.canvas.nativeCanvas.drawText(p.d.toString(), 0f, top + r * .22f, label)
                }
            }
        }
    }
}

/** お札：寝た紙を斜め上から見た絵。落ちている間は裏返りながら舞う。 */
private fun DrawScope.drawBill(img: ImageBitmap, p: CoinPileSim.Drawn) {
    val alpha = if (p.live) LIVE_ALPHA else PILE_ALPHA
    val w = CoinPileSim.BILL_W
    val h = (if (p.live) 52f * max(.12f, abs(cos(p.spin))) else 30f) * CoinPileSim.SIZE
    val angle = p.angle + if (p.live) sin(p.spin) * .35f else 0f
    withTransform({ rotate(Math.toDegrees(angle.toDouble()).toFloat(), pivot = Offset.Zero) }) {
        if (!p.live) drawRect(Color(0xFF5F6658), Offset(-w / 2, -h / 2 + CoinPileSim.BILL_H / 2 - 1), Size(w, 2.5f), alpha = alpha)
        val y0 = if (p.live) -h / 2 else -h + CoinPileSim.BILL_H / 2
        drawImage(
            img,
            dstOffset = IntOffset((-w / 2).roundToInt(), y0.roundToInt()),
            dstSize = IntSize(w.roundToInt(), max(1f, h).roundToInt()),
            alpha = alpha,
            colorFilter = BillTone,
        )
    }
}
