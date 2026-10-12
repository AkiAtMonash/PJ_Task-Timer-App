package com.aki.tasktimer.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.ui.theme.Ink
import com.aki.tasktimer.ui.theme.Mono
import com.aki.tasktimer.ui.theme.color
import com.aki.tasktimer.data.model.Tag

/**
 * タグ名を表示する札（docs/01_SPEC.md 3.4）。
 * タグの色で塗りつぶし、黒い等幅の大文字で名前を載せる。
 * 色相は仕様で固定されているので、ここで色を計算しない。
 */
@Composable
fun TagChip(tag: Tag, modifier: Modifier = Modifier) {
    Text(
        text = tag.label.uppercase(),
        color = Ink,
        fontSize = 12.sp,
        fontFamily = Mono,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(tag.color)
            .padding(horizontal = 12.dp, vertical = 3.dp),
    )
}
