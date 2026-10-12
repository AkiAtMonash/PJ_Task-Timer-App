package com.aki.tasktimer.ui.switch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.domain.DaySchedule
import com.aki.tasktimer.domain.ScheduleRow
import com.aki.tasktimer.domain.ScheduleSpec
import com.aki.tasktimer.domain.scheduleRowHeightsDp
import com.aki.tasktimer.ui.theme.Mono
import com.aki.tasktimer.ui.theme.MonoLabel
import com.aki.tasktimer.ui.theme.OnAccent
import com.aki.tasktimer.ui.theme.OutlineFaint
import com.aki.tasktimer.ui.theme.Accent
import com.aki.tasktimer.ui.theme.InkVariant
import com.aki.tasktimer.ui.theme.OnInk
import com.aki.tasktimer.ui.theme.OnInkMuted
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 予定の帯の寸法。高さの計算と、実際に描く隙間の両方にこれを使う（ずれると溢れる）。 */
private val SCHEDULE = ScheduleSpec()

/** タスクの行の高さ（札 ＋ 下の余白）。予定の帯に使える高さから先に引く */
private val TASKS_ROW_HEIGHT = 44.dp

private val TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm")

/**
 * 今日のタスクと、いまから今日の終わりまでの予定。詳細画面の上の空きを埋める。
 *
 * 作りは既存のアプリに寄せた（2026-10-12）。終日のものを上に小さな札で並べるのは Structured、
 * 予定を面で塗って詰めて積むのは Google カレンダーのスケジュール表示。
 * 予定の高さを時間の長さに合わせ、空いた時間は点線にして、残りの一日の形が一目で分かるようにしている。
 */
@Composable
fun ScheduleView(schedule: DaySchedule, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier) {
        if (schedule.isEmpty) {
            Text("今日これからの予定はありません", color = OnInkMuted, fontSize = 12.sp)
            return@BoxWithConstraints
        }
        // キーボードが出て枠が縮んだときは、入るぶんだけ出す。タスクの行すら入らなければ何も出さない。
        val showTasks = schedule.tasks.isNotEmpty() && maxHeight >= TASKS_ROW_HEIGHT
        val rowsHeight = maxHeight - if (showTasks) TASKS_ROW_HEIGHT else 0.dp
        val heights = remember(schedule.rows, rowsHeight) {
            scheduleRowHeightsDp(schedule.rows, rowsHeight.value, SCHEDULE)
        }
        val zone = remember { ZoneId.systemDefault() }

        Column {
            if (showTasks) TaskChips(schedule.tasks)
            Column(verticalArrangement = Arrangement.spacedBy(SCHEDULE.spacingDp.dp)) {
                heights.forEachIndexed { index, height ->
                    when (val row = schedule.rows[index]) {
                        is ScheduleRow.Block -> BlockRow(row, zone, Modifier.height(height.dp))
                        is ScheduleRow.Gap -> GapRow(
                            // いまが空き時間のときは、先頭の空きがいまを指す。
                            label = if (index == 0) "いま" else formatTime(row.begin, zone),
                            highlighted = index == 0,
                            modifier = Modifier.height(height.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskChips(tasks: List<String>) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .height(TASKS_ROW_HEIGHT)
            .padding(bottom = 10.dp)
            // タスクが多い日は横に流す。縦に積むと予定の帯が押しつぶされる。
            .horizontalScroll(rememberScrollState()),
    ) {
        Text("タスク", color = OnInkMuted, style = MonoLabel)
        tasks.forEach { task ->
            Text(
                text = task,
                color = OnInk,
                fontSize = 14.sp,
                maxLines = 1,
                modifier = Modifier
                    .border(1.dp, OnInk, RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun BlockRow(block: ScheduleRow.Block, zone: ZoneId, modifier: Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        TimeLabel(
            text = if (block.isNow) "いま" else formatTime(block.begin, zone),
            highlighted = block.isNow,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(14.dp))
                .background(if (block.isNow) Accent else InkVariant)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
            Text(
                text = block.title,
                color = if (block.isNow) OnAccent else OnInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                // 進行中は「あとどれだけか」、これからの予定は「どれだけかかるか」が知りたい。
                text = if (block.isNow) "〜${formatTime(block.end, zone)}" else formatMinutes(block.minutes),
                color = if (block.isNow) OnAccent else OnInkMuted,
                fontSize = 12.sp,
            )
        }
    }
}

/** 予定の無い時間。帯を置かず点線だけにして、空いていることが分かるようにする。 */
@Composable
private fun GapRow(label: String, highlighted: Boolean, modifier: Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        TimeLabel(text = label, highlighted = highlighted)
        Spacer(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .drawBehind {
                    val y = 12.dp.toPx().coerceAtMost(size.height / 2)
                    drawLine(
                        color = OutlineFaint,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                    )
                },
        )
    }
}

@Composable
private fun TimeLabel(text: String, highlighted: Boolean) {
    Text(
        text = text,
        color = if (highlighted) Accent else OnInkMuted,
        fontSize = 12.sp,
        fontFamily = Mono,
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier = Modifier
            .width(44.dp)
            .padding(top = 5.dp),
    )
}

private fun formatTime(millis: Long, zone: ZoneId): String =
    TIME_FORMAT.format(Instant.ofEpochMilli(millis).atZone(zone))

private fun formatMinutes(minutes: Int): String = when {
    minutes < 60 -> "${minutes}分"
    minutes % 60 == 0 -> "${minutes / 60}時間"
    else -> "${minutes / 60}時間${minutes % 60}分"
}
