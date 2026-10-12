package com.aki.tasktimer.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.aki.tasktimer.R

// 書体は 3 つ（いずれも Google Fonts の OFL。res/font に同梱）。
// どれも日本語の字を持たないので、日本語は端末の書体に自動で落ちる。

/** 経過時間・超過率の特大の数字だけに使う。 */
internal val Display = FontFamily(Font(R.font.anton_regular))

/** 小さなラベル・数字の添え書き・ボタンの文字。 */
internal val Mono = FontFamily(
    Font(R.font.space_mono_regular, FontWeight.Normal),
    Font(R.font.space_mono_bold, FontWeight.Bold),
)

// Space Grotesk は太さを 1 ファイルで切り替える書体。使う太さごとに同じファイルを登録する。
@OptIn(ExperimentalTextApi::class)
private fun grotesk(weight: FontWeight) = Font(
    R.font.space_grotesk,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** 本文。Text に何も指定しなければこれになる。 */
internal val Grotesk = FontFamily(
    grotesk(FontWeight.Normal),
    grotesk(FontWeight.Medium),
    grotesk(FontWeight.SemiBold),
    grotesk(FontWeight.Bold),
)

/** 見出し代わりの小さなラベル（「タグ」「最近」「経過時間」など）。色は使う側で決める。 */
internal val MonoLabel = TextStyle(fontFamily = Mono, fontSize = 12.sp, letterSpacing = 1.2.sp)

/**
 * 特大の数字。Anton は字の上下に大きな余白を持っているので、行の高さを字の大きさに揃えて切り詰める。
 * そうしないと数字の上下に 1/4 行ぶんずつ空きができ、前後の要素が離れて見える。
 */
internal fun displayStyle(size: TextUnit) = TextStyle(
    fontFamily = Display,
    fontSize = size,
    lineHeight = 1.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

private fun TextStyle.grotesk() = copy(fontFamily = Grotesk)

// Material の部品（入力欄・ダイアログ・上のバー）も本文と同じ書体にする。
internal val TaskTimerTypography = Typography().run {
    copy(
        displayLarge = displayLarge.grotesk(),
        displayMedium = displayMedium.grotesk(),
        displaySmall = displaySmall.grotesk(),
        headlineLarge = headlineLarge.grotesk(),
        headlineMedium = headlineMedium.grotesk(),
        headlineSmall = headlineSmall.grotesk(),
        titleLarge = titleLarge.grotesk(),
        titleMedium = titleMedium.grotesk(),
        titleSmall = titleSmall.grotesk(),
        bodyLarge = bodyLarge.grotesk(),
        bodyMedium = bodyMedium.grotesk(),
        bodySmall = bodySmall.grotesk(),
        labelLarge = labelLarge.grotesk(),
        labelMedium = labelMedium.grotesk(),
        labelSmall = labelSmall.grotesk(),
    )
}
