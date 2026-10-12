package com.aki.tasktimer.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.ui.theme.Accent
import com.aki.tasktimer.ui.theme.Mono
import com.aki.tasktimer.ui.theme.OnAccent
import com.aki.tasktimer.ui.theme.OnInk
import com.aki.tasktimer.ui.theme.OnInkMuted

/**
 * 選択式のピル。白い罫線だけの丸い札。
 * 予定時間プリセットと延長プリセットで共用する（タスク名の候補は CandidateBlock）。
 * 選択中は操作色（Accent）で塗りつぶし、文字を黒にする。
 */
@Composable
fun Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    subText: String? = null,
) {
    val shape = RoundedCornerShape(30.dp)
    val background = if (selected) Accent else Color.Transparent
    val border = BorderStroke(1.dp, if (selected) Accent else OnInk)
    val contentColor = if (selected) OnAccent else OnInk

    Box(
        modifier = modifier
            .clip(shape)
            .background(background)
            .border(border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = text,
                color = contentColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            // 押した結果どうなるかを小さく添える（超過画面の「計 57分」）。
            if (subText != null) {
                Text(
                    text = subText,
                    color = if (selected) OnAccent else OnInkMuted,
                    fontSize = 10.sp,
                    fontFamily = Mono,
                )
            }
        }
    }
}
