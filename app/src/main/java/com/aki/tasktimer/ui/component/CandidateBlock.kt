package com.aki.tasktimer.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.ui.theme.Ink
import com.aki.tasktimer.ui.theme.OnInk

/**
 * 候補画面の候補 1 個ぶん（2026-09-10、Aki の要望）。
 *
 * 名前の長さぶん伸びる札を並べると、行の切れ目がガタつき、色付きの縁が散って選べなかった。
 * 全部同じ大きさ・1 行（入りきらない名前は末尾を省略）にして列を揃える。
 *
 * タグの色で塗りつぶし、文字は黒（2026-10-12、The Verge 風への作り替え。Aki の選択）。
 * 以前は左端の帯、その次は地にうっすら塗っていた。帯は見た目が嫌われてやめた。
 *
 * @param height 高さ。候補の数を決める計算（CandidateGridSpec.blockHeightDp）と揃えること
 */
@Composable
fun CandidateBlock(
    text: String,
    accent: Color,
    onClick: () -> Unit,
    height: Dp,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(accent)
            // 選択中は白い太枠で囲む。地はもう塗りつぶしているので、濃さでは差が付けられない。
            .then(if (selected) Modifier.border(3.dp, OnInk, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        Text(
            text = text,
            color = Ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
