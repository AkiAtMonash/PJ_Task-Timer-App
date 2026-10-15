package com.aki.tasktimer.ui.component

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.ui.theme.displayStyle

/** これ以上は大きくしない。短い表示（「0:05」など）が画面を埋め尽くさないための上限。 */
private const val MAX_SIZE_SP = 220f

/**
 * 横幅いっぱいに広がる極太の数字。ホームの経過時間に使う。
 *
 * 字の大きさを固定にしないのは、端末の表示サイズ設定で画面の幅（dp）が変わるのと、
 * 1 時間を超えると桁が増えるため。どちらでも「幅いっぱい」を保つ。
 */
@Composable
fun DisplayNumber(text: String, color: Color, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        // 数字ごとの幅の差で 1 秒ごとに大きさが揺れないよう、全部を 0 に置き換えた形で測る。
        val template = text.map { if (it.isDigit()) '0' else it }.joinToString("")
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val density = LocalDensity.current
        val size = remember(template, width, height, density) {
            val probe = measurer.measure(template, displayStyle(100.sp), softWrap = false).size.width
            // 0 より幅のある数字が来てもはみ出さないよう、わずかに控える。
            val byWidth = 97f * width / probe
            // 横画面では幅より先に高さが尽き、数字の下の要素が画面の外へ押し出される。
            // 行の高さ＝字の大きさ（displayStyle）なので、使える高さをそのまま上限にする。
            val byHeight = if (constraints.hasBoundedHeight) with(density) { height.toSp().value } else Float.MAX_VALUE
            minOf(MAX_SIZE_SP, byWidth, byHeight)
        }
        Text(
            text = text,
            color = color,
            style = displayStyle(size.sp),
            maxLines = 1,
            softWrap = false,
        )
    }
}
