package com.aki.tasktimer.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.ui.theme.Accent
import com.aki.tasktimer.ui.theme.InkVariant
import com.aki.tasktimer.ui.theme.Mono
import com.aki.tasktimer.ui.theme.OnAccent
import com.aki.tasktimer.ui.theme.OnInkMuted

/**
 * 主ボタン。ミントの地に黒い文字。画面でいちばん押してほしいものにだけ使う。
 * 押せないときは灰色に沈める。
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TaskTimerButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        background = if (enabled) Accent else InkVariant,
        contentColor = if (enabled) OnAccent else OnInkMuted,
        border = null,
        shape = RoundedCornerShape(24.dp),
    )
}

/**
 * 副ボタン。透明地にミントの罫線。
 * 主操作と同列にしない操作に使う。
 */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TaskTimerButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        background = Color.Transparent,
        contentColor = if (enabled) Accent else OnInkMuted,
        border = BorderStroke(1.dp, if (enabled) Accent else OnInkMuted),
        shape = RoundedCornerShape(40.dp),
    )
}

@Composable
private fun TaskTimerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    background: Color,
    contentColor: Color,
    border: BorderStroke?,
    shape: Shape,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 14.sp,
            fontFamily = Mono,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
            maxLines = 1,
        )
    }
}
