package com.aki.tasktimer.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.R
import com.aki.tasktimer.data.model.CalendarEvent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import com.aki.tasktimer.domain.DayDelta
import com.aki.tasktimer.domain.PaymentItem
import com.aki.tasktimer.domain.PaymentSummary
import com.aki.tasktimer.domain.PaymentSummaryRules
import com.aki.tasktimer.ui.theme.Accent
import com.aki.tasktimer.ui.theme.InkVariant
import com.aki.tasktimer.ui.theme.Mono
import com.aki.tasktimer.ui.theme.MonoLabel
import com.aki.tasktimer.ui.theme.OnInk
import com.aki.tasktimer.ui.theme.OnInkMuted
import com.aki.tasktimer.ui.theme.OutlineFaint
import com.aki.tasktimer.ui.theme.Warn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.math.sin

// 明るくカテゴリを分ける（2026-12-13 Aki の決定。ADR 0003 の「灰色寄りに落とす」はやめる）。
private val CategoryColors = mapOf(
    "交通費" to Color(0xFF4FA3E3),
    "買い食い" to Color(0xFFE8C75A),
    "外食" to Color(0xFFE2726E),
    "日用品" to Color(0xFF69C08C),
    "趣味" to Color(0xFFA98BE0),
    "その他" to Color(0xFF42C5B0),
    "未分類" to Color(0xFF74797B),
    // 送金は「その他」と混ぜず、オレンジで分ける（2026-12-13 Aki の決定）。
    "送金" to Color(0xFFE8964B),
    "固定費" to Color(0xFF6E6E6E),
)
internal fun categoryColor(name: String) = CategoryColors[name] ?: Color(0xFF9AA0A6)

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
 * 左に1日の枠を1周とするリング、右に小銭の金額。押すと明細のシートが開く。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentPanel(
    state: PaymentPanelState,
    now: Long,
    modifier: Modifier = Modifier,
    kozeniShown: Int? = null,
    onSavePlans: (Map<Int, Int?>) -> Unit = {},
    loadEvents: suspend () -> Map<Int, List<CalendarEvent>> = { emptyMap() },
) {
    val cached = state.data
    if (cached == null) {
        // 一度も取れていない（合言葉が未設定、通信が無い）。空の枠で場所を取らず、ひと言だけ出す。
        Text(text = "今日の決済 —", color = OnInkMuted, style = MonoLabel, modifier = modifier)
        return
    }
    val s = cached.summary
    var sheetOpen by remember { mutableStateOf(false) }
    var planOpen by remember { mutableStateOf(false) }
    val todayDay = s.today.takeLast(2).toIntOrNull() ?: 0
    val plannedToday = s.plans[todayDay]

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
            // 背景の小銭の山の上でも小さな文字が読めるよう、欄の後ろを少し暗くする（見本 v9）。
            .background(Color(0xB8131313))
            .clickable { sheetOpen = true },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(160.dp)) {
                Ring(s, plannedToday = plannedToday)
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
            Kozeni(
                s,
                shown = kozeniShown,
                plannedToday = plannedToday,
                onOpenPlan = { planOpen = true },
                modifier = Modifier.padding(top = 10.dp),
            )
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

    if (planOpen) {
        ModalBottomSheet(
            onDismissRequest = { planOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF1C1C1C),
        ) {
            PlanSheet(
                s = s,
                loadEvents = loadEvents,
                onSave = { changes ->
                    onSavePlans(changes)
                    planOpen = false
                },
            )
        }
    }
}

@Composable
private fun Ring(s: PaymentSummary, plannedToday: Int? = null) {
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
            // 今日が稼ぐ日なら、予定額の位置に印を付ける（決済確認 ADR 0019）。
            if (plannedToday != null && plannedToday > 0 && s.waku > 0) {
                val a = (plannedToday.toFloat() / s.waku * 2 * Math.PI - Math.PI / 2).toFloat()
                fun q(rad: Float) = Offset(c.x + rad * cos(a), c.y + rad * sin(a))
                drawLine(Accent, q(r - w / 2 - 3.dp.toPx()), q(r + w / 2 + 3.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        val left = s.left
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (plannedToday != null) {
                val diff = plannedToday - s.todaySpent
                val over = diff < 0
                Text(if (over) "予定を超えた" else "予定まで", color = OnInkMuted, fontSize = 10.sp, fontFamily = Mono)
                Text(yen(kotlin.math.abs(diff)), color = if (over) Warn else Bright, fontSize = 19.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
            } else if (left < 0) {
                // 超過時は「合計／総額／超過／超過額」の4行で並べ、円の中に収まるよう行間を詰める。
                val overAmount = -left
                Text("合計", color = Warn, fontSize = 9.sp, lineHeight = 11.sp, fontFamily = Mono, letterSpacing = 2.sp)
                Text(
                    yen(s.todaySpent),
                    color = Warn,
                    fontSize = if (s.todaySpent >= 10_000) 14.sp else 17.sp,
                    lineHeight = if (s.todaySpent >= 10_000) 16.sp else 20.sp,
                    fontFamily = Mono,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text("超過", color = Warn.copy(alpha = 0.85f), fontSize = 8.sp, lineHeight = 10.sp, fontFamily = Mono, letterSpacing = 2.sp)
                Text(
                    yen(overAmount),
                    color = Warn.copy(alpha = 0.85f),
                    fontSize = if (overAmount >= 10_000) 10.sp else 12.sp,
                    lineHeight = if (overAmount >= 10_000) 12.sp else 14.sp,
                    fontFamily = Mono,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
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
    val used = s.todayPayments.filter { it.kind == "spend" && it.amount > 0 }.map { it.category }.distinct()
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
 * 右側の小銭。見出しと金額だけを出す（2026-12-12 Aki：札束はやめ、小銭は背景に降って積もる山で見せる）。
 * shown はタスク開始の演出中に数え上がっていく額。null なら本当の小銭を出す。
 * マイナスの見せ方は保留中なので、金額を橙で出すだけにする。
 */
@Composable
private fun Kozeni(
    s: PaymentSummary,
    shown: Int?,
    plannedToday: Int?,
    onOpenPlan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val v = shown ?: s.kozeni
    Column(modifier = modifier) {
        Text("小銭", color = Bright, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(
            yen(v),
            color = if (v < 0) Warn else OnInk,
            fontSize = 24.sp,
            fontFamily = Mono,
            fontWeight = FontWeight.Bold,
        )
        // 小銭がマイナスのときだけ：ゼロに戻るまでの日数と、稼ぐ日を決める入口（ADR 0019）。
        if (v < 0) {
            val days = s.repayDaysLeft
            if (days != null && days > 0) {
                Row {
                    Text("あと", color = OnInkMuted, fontSize = 12.sp, fontFamily = Mono, modifier = Modifier.alignByBaseline())
                    Text(
                        "${days}日",
                        color = Bright,
                        fontSize = 22.sp,
                        fontFamily = Mono,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 1.dp).alignByBaseline(),
                    )
                    Text("で返済", color = OnInkMuted, fontSize = 12.sp, fontFamily = Mono, modifier = Modifier.alignByBaseline())
                }
            }
            if (plannedToday != null && s.todaySpent > plannedToday) {
                Text(
                    "今日 予定より ${yen(s.todaySpent - plannedToday)} 多い",
                    color = Warn,
                    fontSize = 12.sp,
                    fontFamily = Mono,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Text(
                "稼ぐ日を決める ›",
                color = Accent,
                fontSize = 12.sp,
                fontFamily = Mono,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .border(1.dp, Accent, RoundedCornerShape(20.dp))
                    .clickable { onOpenPlan() }
                    .padding(horizontal = 11.dp, vertical = 5.dp),
            )
        }
    }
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
        Text((if (last.kind == "receive") "+" else "") + yen(last.original), color = OnInk, fontSize = 13.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        // 店名は切らずに折り返す（ADR 0003）。
        Text(last.merchant + at, color = OnInkMuted, fontSize = 12.sp)
    }
}

private val WEEKDAY_JA = listOf("月", "火", "水", "木", "金", "土", "日")
private fun weekdayJa(year: Int, month: Int, day: Int): String =
    WEEKDAY_JA[LocalDate.of(year, month, day).dayOfWeek.value - 1]

/**
 * 稼ぐ日を決めるシート（決済確認 ADR 0019）。明細のシートとは別に開く。
 * 今日から月末までの日を横に並べ、押した日を「その日はこの額で過ごす」予定にする。
 * 予定は端末に持たず、閉じるときに変わった日だけを Worker へ送る。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanSheet(
    s: PaymentSummary,
    loadEvents: suspend () -> Map<Int, List<CalendarEvent>>,
    onSave: (Map<Int, Int?>) -> Unit,
) {
    val year = s.today.take(4).toIntOrNull() ?: 2026
    val month = s.today.substring(5, 7).toIntOrNull() ?: 12
    val today = s.today.takeLast(2).toIntOrNull() ?: 1
    val original = remember(s) { s.plans.filterKeys { it >= today } }
    var draft by remember(s) { mutableStateOf(original) }
    var sel by remember(s) { mutableStateOf<Int?>(null) }
    var events by remember { mutableStateOf<Map<Int, List<CalendarEvent>>>(emptyMap()) }
    LaunchedEffect(Unit) {
        events = runCatching { loadEvents() }.getOrDefault(emptyMap())
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.88f)
            .padding(start = 14.dp, end = 14.dp, bottom = 18.dp),
    ) {
        Text("稼ぐ日を決める", color = OnInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val axisWidth = 24.dp
            val colWidth = (maxWidth - axisWidth - 3.dp * 6) / 7
            val headerHeight = 42.dp
            val timelineHeight = maxHeight - headerHeight - 3.dp
            Row {
                // 時刻の軸（8〜24時。見本と同じ）
                Box(Modifier.width(axisWidth).height(headerHeight + timelineHeight)) {
                    listOf(8, 12, 16, 20).forEach { h ->
                        val y = headerHeight + ((h - 8).toFloat() / 16f * timelineHeight.value).dp
                        Text(
                            "$h", color = Color(0xFF777777), fontSize = 10.sp, fontFamily = Mono,
                            modifier = Modifier.offset(y = y - 7.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    for (d in today..s.daysInMonth) {
                        val amount = draft[d]
                        val on = amount != null
                        Column(
                            modifier = Modifier.width(colWidth).clickable {
                                val cur = draft[d]
                                if (cur != null && sel == d) {
                                    draft = draft - d
                                    sel = null
                                } else {
                                    sel = d
                                    if (cur == null) draft = draft + (d to 1000)
                                }
                            },
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth().height(headerHeight)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (on) Color(0xFF2F3A37) else Color(0xFF242424))
                                    .then(if (on) Modifier.border(1.5.dp, Accent, RoundedCornerShape(10.dp)) else Modifier),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    "$d ${weekdayJa(year, month, d)}",
                                    color = OnInk, fontSize = 12.sp, fontFamily = Mono,
                                    fontWeight = FontWeight.Bold, maxLines = 1,
                                )
                                Text(
                                    if (on) yen(amount) else if (d == today) "今日" else " ",
                                    color = if (on) Accent else OnInkMuted,
                                    fontSize = 10.sp, fontFamily = Mono,
                                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth().height(timelineHeight)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1F1F1F)),
                            ) {
                                (events[d] ?: emptyList()).forEach { ev ->
                                    val z = ZoneId.systemDefault()
                                    val start = Instant.ofEpochMilli(ev.begin).atZone(z)
                                    val end = Instant.ofEpochMilli(ev.end).atZone(z)
                                    val startH = start.hour + start.minute / 60f
                                    val endH = end.hour + end.minute / 60f
                                    val a = max(8f, minOf(24f, startH))
                                    val b = max(a + 0.5f, minOf(24f, if (endH > startH) endH else startH + 1f))
                                    if (b > 8f) {
                                        val top = ((a - 8f) / 16f * timelineHeight.value).dp
                                        val h = max(18f, (b - a) / 16f * timelineHeight.value).dp
                                        Box(
                                            modifier = Modifier
                                                .padding(horizontal = 2.dp)
                                                .offset(y = top)
                                                .fillMaxWidth().height(h)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(Color(0xFF3A3F44))
                                                .padding(horizontal = 3.dp, vertical = 3.dp),
                                        ) {
                                            Text(
                                                ev.title,
                                                color = Color(0xFFE6E6E6),
                                                fontSize = 10.sp,
                                                lineHeight = 12.sp,
                                                maxLines = 4,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val selDay = sel
        val sv = selDay?.let { draft[it] }
        if (selDay != null && sv != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth().padding(top = 10.dp)
                    .clip(RoundedCornerShape(14.dp)).background(Color(0xFF242424))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "12/$selDay（${weekdayJa(year, month, selDay)}）の予定額",
                    color = OnInk, fontSize = 13.sp, modifier = Modifier.weight(1f),
                )
                StepButton("−") { draft = draft + (selDay to max(0, sv - 100)) }
                Text(
                    yen(sv), color = OnInk, fontSize = 16.sp, fontFamily = Mono, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, modifier = Modifier.width(74.dp),
                )
                StepButton("＋") { draft = draft + (selDay to minOf(s.waku - 100, sv + 100)) }
            }
        } else {
            Text(
                "日を押すと ¥1,000 の予定にします",
                color = Color(0xFF777777), fontSize = 12.sp, fontFamily = Mono,
                modifier = Modifier
                    .fillMaxWidth().padding(top = 10.dp)
                    .clip(RoundedCornerShape(14.dp)).background(Color(0xFF242424))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            )
        }

        val plus = draft.values.sumOf { maxOf(0, s.waku - it) }
        val after = s.kozeni + plus
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("${draft.size}日で +${yen(plus)}", color = Color(0xFFDDDDDD), fontSize = 11.sp, fontFamily = Mono)
            Text(
                if (after < 0) "あと ${yen(-after)}" else "¥0 に戻る（${yen(after)} 余る）",
                color = if (after < 0) Warn else Accent,
                fontSize = 11.sp, fontFamily = Mono,
            )
        }

        val changes = remember(draft, original) {
            (original.keys + draft.keys).mapNotNull { d ->
                val old = original[d]
                val new = draft[d]
                if (old != new) d to new else null
            }.toMap()
        }
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .fillMaxWidth(0.62f)
                .align(Alignment.End)
                .clip(RoundedCornerShape(24.dp))
                .background(Accent)
                .clickable { onSave(changes) }
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("これで決める", color = Color.Black, fontSize = 14.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        }
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(0xFF333333))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = OnInk, fontSize = 16.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
    }
}

/** 明細のシート：上の数字（小銭と今月の決済）、積み上げ棒と小銭の線、押した日の決済、今日の決済。 */
@Composable
internal fun PaymentSheet(s: PaymentSummary, initialId: String? = null) {
    var editing by remember(s.today, initialId) { mutableStateOf(initialId) }
    val item = editing?.let { id -> s.daily.firstNotNullOfOrNull { day -> day.items.find { it.id == id && it.editable } } }
    if (item != null) {
        ShareEditor(item) { editing = null }
    }

    // グラフで押した日。null なら何も出さない（見本 payments-trend.html と同じ）。
    var selected by remember(s.today) { mutableStateOf<Int?>(null) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 高さを決めておく。日を押して一覧が増えてもシートが伸びず、グラフの位置が動かない。
            .fillMaxHeight(0.66f)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("小銭", color = Bright, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text(
                    yen(s.kozeni),
                    color = if (s.kozeni < 0) Warn else OnInk,
                    fontSize = 22.sp, fontFamily = Mono, fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text("今月の決済", color = OnInkMuted, fontSize = 11.sp)
                Text(yen(s.monthSpent), color = OnInk, fontSize = 14.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
            }
        }
        s.allocation?.let { AllocationButton(it) }
        StackedChart(
            s,
            selectedDay = selected,
            onSelect = { day -> selected = if (selected == day) null else day },
            modifier = Modifier.padding(top = 12.dp),
        )
        ChartLegend(s, modifier = Modifier.padding(top = 8.dp))
        selected?.let { day ->
            val d = s.daily.firstOrNull { it.day == day }
            if (d != null) {
                DayBox(
                    month = s.today.take(7).substring(5).toIntOrNull() ?: 0,
                    day = day,
                    items = d.items,
                    onEdit = { editing = it.id },
                    onClose = { selected = null },
                )
            }
        }

        Text(
            "今日の決済", color = OnInk, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 22.dp),
        )
        Spacer(Modifier.height(8.dp))
        // 固定費は小銭に効かないので、一覧にも出さない（2026-12-13 の決定）。
        val shown = s.todayPayments.filter { it.kind != "fixed" }
        if (shown.isEmpty()) {
            Text("まだありません", color = OnInkMuted, fontSize = 13.sp)
        }
        shown.asReversed().forEach { p ->
            PaymentRow(p) { editing = it.id }
        }
    }
}

/** 棒に積む順番。その月に無いカテゴリは凡例にも出さない。 */
internal val ExpenseCategories = listOf("交通費", "買い食い", "外食", "日用品", "趣味", "その他")
private val CategoryOrder = ExpenseCategories + listOf("未分類", "送金")

private fun monthCategories(days: List<DayDelta>): List<String> {
    val totals = mutableMapOf<String, Int>()
    for (d in days) for ((k, v) in d.byCategory) totals[k] = (totals[k] ?: 0) + v
    val known = CategoryOrder.filter { (totals[it] ?: 0) > 0 }
    val unknown = totals.keys.filter { it !in CategoryOrder && (totals[it] ?: 0) > 0 }.sorted()
    return known + unknown
}

@Composable
private fun ChartLegend(s: PaymentSummary, modifier: Modifier = Modifier) {
    val cats = remember(s) { monthCategories(s.daily) }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        cats.forEach { cat ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(categoryColor(cat)))
                Spacer(Modifier.width(4.dp))
                Text(cat, color = OnInkMuted, fontSize = 10.5.sp)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(12.dp).height(2.dp).background(OnInk))
            Spacer(Modifier.width(4.dp))
            Text("小銭", color = OnInkMuted, fontSize = 10.5.sp)
        }
    }
}

/**
 * 1日1本の積み上げ棒（カテゴリ別。固定費は入れない）と、たまった小銭の折れ線。
 * 棒と線は同じ目盛りに置く（2026-12-13 のD案）。棒を押すとその日を選ぶ。
 */
@Composable
private fun StackedChart(
    s: PaymentSummary,
    selectedDay: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val days = s.daily
    if (days.isEmpty()) return
    val cats = remember(s) { monthCategories(days) }
    val bars = days.map { d -> cats.sumOf { d.byCategory[it] ?: 0 } }
    var acc = 0
    val cum = days.map { acc += it.delta; acc }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(190.dp)
            // 指が動いたときはスクロールに譲り、ほぼ動かなかったときだけ日を選ぶ（見本と同じ）。
            .pointerInput(days) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    // down を消費しない。消費すると、上に重なるスクロールが動かなくなる。
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var moved = false
                    var upX: Float? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if ((change.position - down.position).getDistance() > slop) moved = true
                        if (change.changedToUpIgnoreConsumed()) {
                            upX = change.position.x
                            break
                        }
                        if (!change.pressed) break
                    }
                    val x0 = upX
                    if (!moved && x0 != null) {
                        val n = days.size
                        val axisW = 40.dp.toPx()
                        val padX = 12.dp.toPx()
                        val left = axisW + padX
                        val right = size.width - padX
                        val idx = if (n <= 1) {
                            0
                        } else {
                            val slot = (right - left) / (n - 1)
                            // 棒の中心に近い日を選ぶ（中心から半マスずらさない）。
                            ((x0 - left) / slot).roundToInt().coerceIn(0, n - 1)
                        }
                        onSelect(days[idx].day)
                    }
                }
            },
    ) {
        val n = days.size
        val axisW = 40.dp.toPx()
        val padX = 12.dp.toPx()
        val labelH = 16.dp.toPx()
        // 縦軸：棒と線は同じ円の目盛り。きりのいい刻みで3〜4本（2026-12-11 Aki の指摘）。
        val ticks = PaymentSummaryRules.axisTicks(
            minOf(0, bars.min(), cum.min()),
            maxOf(0, bars.max(), cum.max()),
        )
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
        // 押した日は、うっすら帯を敷いてどれを選んでいるか分かるようにする。
        val selIdx = days.indexOfFirst { it.day == selectedDay }
        if (selIdx >= 0) {
            val half = if (n == 1) bw * 1.6f else (size.width - axisW - padX * 2) / (n - 1) / 2
            drawRoundRect(
                Color.White.copy(alpha = 0.07f),
                topLeft = Offset(x(selIdx) - half, 4.dp.toPx()),
                size = Size(half * 2, size.height - labelH - 8.dp.toPx()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()),
            )
        }
        days.forEachIndexed { i, d ->
            // 今日の棒は、まだ終わっていないことが分かるよう薄くする。押した日は濃くする。
            val alpha = when {
                d.day == selectedDay -> 1f
                i == n - 1 -> 0.45f
                else -> 0.95f
            }
            var base = 0
            for (cat in cats) {
                val v = d.byCategory[cat] ?: 0
                if (v <= 0) continue
                val from = y(base)
                base += v
                val to = y(base)
                drawRect(
                    categoryColor(cat).copy(alpha = alpha),
                    topLeft = Offset(x(i) - bw / 2, to),
                    size = Size(bw, maxOf(1f, from - to)),
                )
            }
            drawContext.canvas.nativeCanvas.drawText("${d.day}", x(i), size.height - 3.dp.toPx(), paint)
        }
        val path = Path()
        cum.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        drawPath(path, OnInk, style = Stroke(2.dp.toPx()))
        cum.forEachIndexed { i, v -> drawCircle(OnInk, if (i == n - 1) 4.dp.toPx() else 2.5.dp.toPx(), Offset(x(i), y(v))) }
    }
}

/** グラフで押した日の決済。見本（payments-trend.html）の日ごとの箱に合わせる。 */
@Composable
private fun DayBox(month: Int, day: Int, items: List<PaymentItem>, onEdit: (PaymentItem) -> Unit, onClose: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$month/$day の決済", color = OnInk, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                yen(items.sumOf { it.amount }),
                color = OnInk, fontSize = 13.sp, fontFamily = Mono, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "×", color = OnInkMuted, fontSize = 15.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onClose)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        if (items.isEmpty()) {
            Text("決済はありません", color = OnInkMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
        }
        items.forEach { p ->
            PaymentRow(p) { onEdit(it) }
        }
    }
}

@Composable
private fun PaymentRow(p: PaymentItem, edit: (PaymentItem) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = p.editable) { edit(p) }.padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(p.time, color = OnInkMuted, style = MonoLabel)
        Box(Modifier.size(7.dp).clip(CircleShape).background(categoryColor(p.category)))
        Text(p.merchant, Modifier.weight(1f), color = OnInk, fontSize = 13.sp)
        Column(horizontalAlignment = Alignment.End) {
            Text((if (p.kind == "receive") "+" else "") + yen(p.original), color = OnInk, fontFamily = Mono)
            val label = when {
                p.kind == "receive" -> "受取・反映なし"
                p.amount == 0 -> "特別な支出　${yen(p.own)}"
                p.amount != p.original -> "自分の分 ${yen(p.amount)}"
                else -> null
            }
            if (label != null) Text(label, color = Color(0xFFA6EED6), fontSize = 12.sp)
        }
        if (p.editable) Text("›", color = OnInkMuted)
    }
}
