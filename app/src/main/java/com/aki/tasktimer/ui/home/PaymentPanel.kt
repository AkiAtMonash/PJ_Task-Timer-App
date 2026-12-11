package com.aki.tasktimer.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.R
import com.aki.tasktimer.domain.PaymentSummary
import com.aki.tasktimer.domain.PaymentSummaryRules
import com.aki.tasktimer.ui.theme.InkVariant
import com.aki.tasktimer.ui.theme.Mono
import com.aki.tasktimer.ui.theme.MonoLabel
import com.aki.tasktimer.ui.theme.OnInk
import com.aki.tasktimer.ui.theme.OnInkMuted
import com.aki.tasktimer.ui.theme.OutlineFaint
import com.aki.tasktimer.ui.theme.Warn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

// ふだんは灰色寄りに落とす（ADR 0003、2026-12-11 Aki の選択）。鮮やかなのは超過の Warn だけ。
private val CategoryColors = mapOf(
    "買い食い" to Color(0xFFA8977A),
    "外食" to Color(0xFFA0828B),
    "日用品" to Color(0xFF82998A),
    "趣味" to Color(0xFF8A86A6),
    "固定費" to Color(0xFF6E6E6E),
    "交通費" to Color(0xFF7C97A6),
    "その他" to Color(0xFF9A9A9A),
)
private fun categoryColor(name: String) = CategoryColors[name] ?: Color(0xFF9A9A9A)

private val Dim = Color(0xFF777777)
private val Bright = Color(0xFFD8D8D8)

// お札と肖像の写真は色を抜き気味にして暗くし、経過時間より目立たせない。
private val Calm = ColorFilter.colorMatrix(
    ColorMatrix().apply {
        setToSaturation(0.4f)
        val v = values
        for (row in 0..2) for (col in 0..2) v[row * 5 + col] *= 0.85f
    },
)
private val Gray = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

internal fun yen(n: Int): String = (if (n < 0) "−" else "") + "¥" + String.format(Locale.JAPAN, "%,d", kotlin.math.abs(n))

/**
 * ホームの進行中の画面に置く、今日の決済と小銭の欄（TaskTimer ADR 0003、決済確認 ADR 0018）。
 * 左に1日の枠を1周とするリング、右に小銭とお札のゲージ。押すと明細のシートが開く。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentPanel(state: PaymentPanelState, now: Long, modifier: Modifier = Modifier) {
    val cached = state.data
    if (cached == null) {
        // 一度も取れていない（合言葉が未設定、通信が無い）。空の枠で場所を取らず、ひと言だけ出す。
        Text(text = "今日の決済 —", color = OnInkMuted, style = MonoLabel, modifier = modifier)
        return
    }
    val s = cached.summary
    var sheetOpen by remember { mutableStateOf(false) }

    // 枠の2倍を超えたときだけ、一度揺らす（ADR 0003：揺れはこの1回だけ残す）。
    val shake = remember { Animatable(0f) }
    var wasOverTwice by remember { mutableStateOf(s.laps > 2f) }
    LaunchedEffect(s.laps > 2f) {
        if (s.laps > 2f && !wasOverTwice) {
            shake.animateTo(0f, keyframes {
                durationMillis = 500
                -5f at 100; 5f at 200; -3f at 300; 3f at 400
            })
        }
        wasOverTwice = s.laps > 2f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .offset { IntOffset(shake.value.dp.roundToPx(), 0) }
            .alpha(if (state.stale) 0.45f else 1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable { sheetOpen = true },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(160.dp)) {
                Ring(s)
                Text(
                    text = "1日の枠 ${yen(s.waku)}",
                    color = Dim,
                    fontSize = 10.sp,
                    fontFamily = Mono,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Legend(s)
            }
            Spacer(Modifier.width(10.dp))
            Kozeni(s, modifier = Modifier.padding(top = 10.dp))
        }
        LastPayment(s, staleAt = if (state.stale) cached.fetchedAt else null)
    }

    if (sheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF1C1C1C),
        ) {
            PaymentSheet(s)
        }
    }
}

@Composable
private fun Ring(s: PaymentSummary) {
    val portrait = ImageBitmap.imageResource(R.drawable.portrait_kitasato)
    val segments = remember(s) { PaymentSummaryRules.ringSegments(s) }
    val ticks = remember(s) { PaymentSummaryRules.ticks(s.waku, s.laps) }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(150.dp)) {
        Canvas(modifier = Modifier.size(150.dp)) {
            val c = center
            val r = 46.dp.toPx()
            val w = 13.dp.toPx()
            val laps = s.laps
            if (laps > 1f) {
                drawCircle(Warn.copy(alpha = minOf(0.08f + (laps - 1f) * 0.06f, 0.3f)), radius = r - w / 2 - 2.dp.toPx(), center = c)
            }
            drawCircle(InkVariant, radius = r, center = c, style = Stroke(w))
            val arcTopLeft = Offset(c.x - r, c.y - r)
            val arcSize = Size(r * 2, r * 2)
            for ((cat, range) in segments) {
                val sweep = (range.endInclusive - range.start) * 360f - 1.2f
                if (sweep <= 0f) continue
                drawArc(categoryColor(cat), -90f + range.start * 360f, sweep, false, arcTopLeft, arcSize, style = Stroke(w))
            }
            // 枠を超えた分は、外側にオレンジの輪を1周ごとに1本ずつ足す（最大4本）。
            val extra = minOf(4, ceil(laps - 1f).toInt())
            for (k in 1..extra) {
                val rr = r + w / 2 + 5.dp.toPx() + (k - 1) * 7.dp.toPx()
                val frac = minOf(laps - k, 0.999f)
                drawArc(
                    Warn.copy(alpha = 1f - (k - 1) * 0.12f), -90f, frac * 360f, false,
                    Offset(c.x - rr, c.y - rr), Size(rr * 2, rr * 2),
                    style = Stroke(5.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            // ¥1,000 ごとの目盛りに千円札の肖像（北里柴三郎）。2つ目からは ×2。
            for (v in ticks) {
                val a = (v.toFloat() / s.waku * 2 * Math.PI - Math.PI / 2).toFloat()
                fun p(rad: Float) = Offset(c.x + rad * cos(a), c.y + rad * sin(a))
                drawLine(Color(0xFF131313), p(r - w / 2 - 1), p(r + w / 2 + 1), strokeWidth = 2.5.dp.toPx())
                val b = p(r + w / 2 + 14.dp.toPx())
                drawPortrait(portrait, b, 10.dp.toPx())
                val n = v / 1000
                if (n > 1) {
                    val bc = Offset(b.x + 9.dp.toPx(), b.y - 8.dp.toPx())
                    drawCircle(Color(0xFF131313), 6.5.dp.toPx(), bc)
                    drawCircle(Color(0xFF5C6670), 6.5.dp.toPx(), bc, style = Stroke(1.dp.toPx()))
                    drawContext.canvas.nativeCanvas.drawText(
                        "×$n", bc.x, bc.y + 3.dp.toPx(),
                        android.graphics.Paint().apply {
                            color = android.graphics.Color.WHITE
                            textSize = 8.sp.toPx()
                            textAlign = android.graphics.Paint.Align.CENTER
                            isFakeBoldText = true
                            isAntiAlias = true
                        },
                    )
                }
            }
        }
        val left = s.left
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (left < 0) {
                Text("超過", color = Warn, fontSize = 10.sp, fontFamily = Mono, letterSpacing = 2.sp)
                Text(yen(-left), color = Warn, fontSize = 19.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
                Text("枠の${String.format(Locale.JAPAN, "%.1f", s.laps)}倍", color = Warn.copy(alpha = 0.85f), fontSize = 9.sp, fontFamily = Mono)
            } else {
                Text("あと", color = OnInkMuted, fontSize = 10.sp, fontFamily = Mono)
                Text(yen(left), color = Bright, fontSize = 19.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun DrawScope.drawPortrait(img: ImageBitmap, c: Offset, radius: Float) {
    val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, radius)) }
    clipPath(circle) {
        drawImage(
            img,
            dstOffset = IntOffset((c.x - radius).toInt(), (c.y - radius).toInt()),
            dstSize = IntSize((radius * 2).toInt(), (radius * 2).toInt()),
            alpha = 0.8f,
            colorFilter = Calm,
        )
    }
    drawCircle(Color(0xFF5C6670), radius, c, style = Stroke(1.2.dp.toPx()))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(s: PaymentSummary) {
    val used = s.todayPayments.filter { it.kind == "spend" }.map { it.category }.distinct()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        used.forEach { cat ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(categoryColor(cat)))
                Spacer(Modifier.width(4.dp))
                Text(cat, color = OnInkMuted, fontSize = 11.sp)
            }
        }
    }
}

/**
 * 右側の小銭。見出し・金額・千円札の札束だけを出す（2026-12-11 Aki の選択、見本 v5）。
 * 小銭はすべて千円札にして重ね、いちばん上の千円札がゲージになる（かげった札が左から色づく）。
 * 15枚を超えたら上下2段にし、枚数が増えるほど重ねのずれを詰めて、欄の高さを伸ばしすぎない。
 */
@Composable
private fun Kozeni(s: PaymentSummary, modifier: Modifier = Modifier) {
    val v = s.kozeni
    val neg = v < 0
    val bill = ImageBitmap.imageResource(R.drawable.bill_1000)
    val stack = PaymentSummaryRules.billStack(v)
    Column(modifier = modifier) {
        Text("小銭", color = Bright, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(
            yen(v),
            color = if (neg) Warn else OnInk,
            fontSize = 24.sp,
            fontFamily = Mono,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        // 札は欄の幅いっぱい近くまで大きくする（2026-12-11 Aki「小さ過ぎ。もっとデカく」）。
        // 横に2列並べる幅は無いので、15枚を超えたら上下2段にする。
        val billW = 150.dp
        val billH = 71.dp
        val rowGap = 6.dp
        val step = stack.step.dp
        val rowH = billH + step * (stack.perRow - 1)
        Canvas(
            Modifier.size(
                width = billW + step * (stack.perRow - 1),
                height = rowH * stack.rows + rowGap * (stack.rows - 1),
            ),
        ) {
            val bw = billW.toPx()
            val bh = billH.toPx()
            val st = step.toPx()
            val rh = rowH.toPx() + rowGap.toPx()
            for (i in 0 until stack.total) {
                val r = i / stack.perRow
                val j = i % stack.perRow
                val top = i == stack.total - 1
                val frac = if (top) stack.topFraction else 1f
                translate(left = j * st, top = r * rh + (stack.perRow - 1 - j) * st) {
                    clipRect(right = bw, bottom = bh) {
                        if (neg) drawHatchBill(frac, Size(bw, bh)) else drawBill(bill, frac, Size(bw, bh))
                    }
                }
            }
        }
    }
}

/** お札の絵。まだ貯まっていない分は白黒でかげらせ、貯まった分（左から frac）だけ落ち着いた色で出す。 */
private fun DrawScope.drawBill(img: ImageBitmap, frac: Float, size: Size) {
    val dst = IntSize(size.width.toInt(), size.height.toInt())
    // 下の札が透けないよう、まず地を塗る
    drawRect(Color(0xFF1E1E1E), size = size)
    drawImage(img, dstSize = dst, alpha = if (frac >= 1f) 0f else 0.28f, colorFilter = Gray)
    if (frac > 0f) clipRect(right = size.width * frac, bottom = size.height) { drawImage(img, dstSize = dst, colorFilter = Calm) }
    drawRoundRect(Color(0xFF3A3A3A), size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = Stroke(1.dp.toPx()))
}

/** 借りている分。オレンジの斜線の札にする。 */
private fun DrawScope.drawHatchBill(frac: Float, size: Size) {
    drawRect(Color(0xFF1A1A1A), size = size)
    clipRect(right = size.width * frac, bottom = size.height) {
        drawRect(Warn.copy(alpha = 0.12f), size = size)
        rotate(45f) {
            var x = -size.height * 2
            while (x < size.width * 2) {
                drawLine(Warn, Offset(x, -size.width), Offset(x, size.width * 2), strokeWidth = 2.dp.toPx())
                x += 6.dp.toPx()
            }
        }
    }
    drawRoundRect(
        Warn, size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
        style = Stroke(1.dp.toPx(), pathEffect = if (frac >= 1f) null else androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 4f))),
    )
}

@Composable
private fun LastPayment(s: PaymentSummary, staleAt: Long?) {
    val last = s.todayPayments.lastOrNull()
    val at = staleAt?.let { "・" + DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(it)) + "時点" } ?: ""
    Row(verticalAlignment = Alignment.Top) {
        if (last == null) {
            Text("今日の決済はまだありません$at", color = OnInkMuted, fontSize = 12.sp)
            return@Row
        }
        Text(last.time, color = OnInkMuted, style = MonoLabel)
        Spacer(Modifier.width(10.dp))
        Text(yen(last.amount), color = OnInk, fontSize = 13.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        // 店名は切らずに折り返す（ADR 0003）。
        Text(last.merchant + at, color = OnInkMuted, fontSize = 12.sp)
    }
}

/** 明細のシート：今日の決済、毎日の小銭の出入りとたまった額、下に小さく1日の枠の式。 */
@Composable
private fun PaymentSheet(s: PaymentSummary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
    ) {
        Text("今日の決済", color = OnInk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        if (s.todayPayments.isEmpty()) {
            Text("まだありません", color = OnInkMuted, fontSize = 13.sp)
        }
        s.todayPayments.asReversed().forEach { p ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            ) {
                Text(p.time, color = OnInkMuted, style = MonoLabel)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(7.dp).clip(CircleShape).background(categoryColor(p.category)))
                Spacer(Modifier.width(6.dp))
                val note = when (p.kind) {
                    "fixed" -> "（固定費・枠と比べない）"
                    "receive" -> "（受取）"
                    else -> ""
                }
                Text(p.merchant + note, color = Color(0xFFCCCCCC), fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                Text(
                    (if (p.kind == "receive") "+" else "") + yen(p.amount),
                    color = OnInk, fontSize = 13.sp, fontFamily = Mono, fontWeight = FontWeight.Bold,
                )
            }
        }

        Text(
            "小銭 ${yen(s.kozeni)}", color = OnInk, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            "棒が毎日の出入り（枠 − 使った額）、線がたまった小銭。薄い棒は今日の見込み",
            color = OnInkMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp),
        )
        KozeniChart(s)
        // 枠の式は大きく出さず、下に1行だけ添える（2026-12-11 Aki の指摘）。
        Text(
            "1日の枠 ${yen(s.waku)} ＝（予算 ${yen(s.budget)} − 固定費の見込み ${yen(s.fixedTotal)}）÷ ${s.daysInMonth}日",
            color = OnInkMuted, fontSize = 10.5.sp, fontFamily = Mono,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun KozeniChart(s: PaymentSummary) {
    val deltas = s.daily.map { it.delta }
    if (deltas.isEmpty()) return
    var acc = 0
    val cum = deltas.map { acc += it; acc }
    Canvas(modifier = Modifier.fillMaxWidth().height(190.dp)) {
        val n = deltas.size
        val axisW = 40.dp.toPx()
        val padX = 12.dp.toPx()
        val labelH = 16.dp.toPx()
        // 縦軸：棒と線は同じ円の目盛り。きりのいい刻みで3〜4本（2026-12-11 Aki の指摘）。
        val ticks = PaymentSummaryRules.axisTicks(minOf(0, deltas.min(), cum.min()), maxOf(0, deltas.max(), cum.max()))
        val lo = ticks.first().toFloat()
        val hi = ticks.last().toFloat()
        fun x(i: Int) = if (n == 1) (axisW + size.width) / 2 else axisW + padX + i * (size.width - axisW - padX * 2) / (n - 1)
        fun y(v: Number) = 8.dp.toPx() + (hi - v.toFloat()) / (hi - lo) * (size.height - labelH - 16.dp.toPx())
        val axisPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.GRAY
            textSize = 9.sp.toPx()
            textAlign = android.graphics.Paint.Align.RIGHT
            isAntiAlias = true
        }
        for (t in ticks) {
            drawLine(
                if (t == 0) Color(0xFF8A8A8A) else Color(0xFF2C2C2C),
                Offset(axisW, y(t)), Offset(size.width, y(t)),
                strokeWidth = if (t == 0) 1.2.dp.toPx() else 1.dp.toPx(),
            )
            drawContext.canvas.nativeCanvas.drawText(PaymentSummaryRules.shortYen(t), axisW - 6.dp.toPx(), y(t) + 3.dp.toPx(), axisPaint)
        }
        val bw = minOf(18.dp.toPx(), (size.width - padX * 2) / n * 0.7f)
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.GRAY
            textSize = 9.sp.toPx()
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
        deltas.forEachIndexed { i, v ->
            val today = i == n - 1
            val top = minOf(y(0), y(v))
            drawRoundRect(
                (if (v < 0) Warn else Color(0xFF84909B)).copy(alpha = if (today) 0.4f else 0.9f),
                topLeft = Offset(x(i) - bw / 2, top),
                size = Size(bw, maxOf(1f, kotlin.math.abs(y(v) - y(0)))),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
            )
            drawContext.canvas.nativeCanvas.drawText("${s.daily[i].day}", x(i), size.height - 3.dp.toPx(), paint)
        }
        val path = Path()
        cum.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        drawPath(path, OnInk, style = Stroke(2.dp.toPx()))
        cum.forEachIndexed { i, v -> drawCircle(OnInk, if (i == n - 1) 4.dp.toPx() else 2.5.dp.toPx(), Offset(x(i), y(v))) }
    }
}
