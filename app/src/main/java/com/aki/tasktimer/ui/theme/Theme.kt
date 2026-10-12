package com.aki.tasktimer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

// isSystemInDarkTheme() で分岐させない。端末がライトテーマでも
// このアプリだけは常に暗いままにする（docs/01_SPEC.md 7 章）。
// Dynamic Color も使わない。壁紙によって超過時の警告色が沈むと困るため。
private val TaskTimerColorScheme = darkColorScheme(
    // Material の部品（スイッチの ON、入力欄のフォーカス枠）はここからミントを拾う。
    primary = Accent,
    onPrimary = OnAccent,
    secondary = OnInkMuted,
    onSecondary = Ink,
    error = Warn,
    onError = Ink,
    background = Ink,
    onBackground = OnInk,
    surface = Ink,
    onSurface = OnInk,
    surfaceVariant = InkVariant,
    onSurfaceVariant = OnInkMuted,
    // スイッチの OFF の地。
    surfaceContainerHighest = InkVariant,
    // ダイアログの地。真っ黒の上で浮いて見えるよう一段明るくする。
    surfaceContainerHigh = InkVariant,
    outline = Outline,
)

// 入力欄（extraSmall を使う）を札やボタンと同じ丸みに揃える。
private val TaskTimerShapes = Shapes(
    extraSmall = RoundedCornerShape(24.dp),
    small = RoundedCornerShape(20.dp),
    medium = RoundedCornerShape(24.dp),
)

@Composable
fun TaskTimerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TaskTimerColorScheme,
        typography = TaskTimerTypography,
        shapes = TaskTimerShapes,
        content = content,
    )
}
