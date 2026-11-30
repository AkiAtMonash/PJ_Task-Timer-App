package com.aki.tasktimer.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.data.model.Rating
import com.aki.tasktimer.ui.theme.Accent
import com.aki.tasktimer.ui.theme.Mono
import com.aki.tasktimer.ui.theme.OnAccent
import com.aki.tasktimer.ui.theme.OnInk

/** ◯/△/✕ の記号。履歴やホームの「最後の記録」でも使う。 */
fun ratingSymbol(rating: Rating): String = when (rating) {
    Rating.GOOD -> "◯"
    Rating.NORMAL -> "△"
    Rating.BAD -> "✕"
}

/** 読み上げ用のラベル。画面には出さない（アイコンだけにする）。 */
fun ratingLabel(rating: Rating): String = when (rating) {
    Rating.GOOD -> "良かった"
    Rating.NORMAL -> "普通"
    Rating.BAD -> "悪かった"
}

/**
 * Step 1 の ◯/△/✕ 3 択（docs/01_SPEC.md 4.3 Step 1）。
 * 評価はアイコンだけ。デフォルトは △（普通）。選択中は操作色で塗りつぶす。
 *
 * @param horizontal 横に 3 つ並べる。未撮影の評価画面用。
 * @param tileHeight 縦に並べるときの 1 つの高さ。撮影後は動画を大きくしたいので低くする。
 */
@Composable
fun RatingSelector(
    selected: Rating,
    onSelect: (Rating) -> Unit,
    modifier: Modifier = Modifier,
    horizontal: Boolean = false,
    tileHeight: Dp = 64.dp,
) {
    if (horizontal) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Rating.entries.forEach { rating ->
                RatingIconTile(
                    rating = rating,
                    isSelected = selected == rating,
                    onClick = { onSelect(rating) },
                    modifier = Modifier.weight(1f).height(64.dp),
                )
            }
        }
        return
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Rating.entries.forEach { rating ->
            RatingIconTile(
                rating = rating,
                isSelected = selected == rating,
                onClick = { onSelect(rating) },
                modifier = Modifier.fillMaxWidth().height(tileHeight),
            )
        }
    }
}

@Composable
private fun RatingIconTile(
    rating: Rating,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (isSelected) Accent else Color.Transparent)
            .border(1.dp, if (isSelected) Accent else OnInk, shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = ratingLabel(rating) },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = ratingSymbol(rating),
            color = if (isSelected) OnAccent else OnInk,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = Mono,
        )
    }
}
