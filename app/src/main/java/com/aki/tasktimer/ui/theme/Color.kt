package com.aki.tasktimer.ui.theme

import androidx.compose.ui.graphics.Color

// ダークモード専用のパレット（docs/01_SPEC.md 7 章：テーマ切り替えは作らない）。
// 2026-10-12 に The Verge 風へ作り替えた（mockups/redesign-bold.html の B 案、Aki の選択）。
// 地はほぼ黒、色はタグの色とミントを「面」で使う。薄く混ぜた中間色は作らない。

internal val Ink = Color(0xFF131313)
// 塗りの無い面（進捗バーの残り、押せないボタン、予定の帯）に使う濃い灰。
internal val InkVariant = Color(0xFF2D2D2D)

internal val OnInk = Color(0xFFFFFFFF)
internal val OnInkMuted = Color(0xFF949494)

// 操作色。いちばん押してほしいもの（主ボタン・選択中）にだけ塗る。
internal val Accent = Color(0xFF3CFFD0)
internal val OnAccent = Color(0xFF000000)

// 超過表示に使う警告色。赤よりオレンジ寄りにしているのは、
// 「失敗」ではなく「計測データ」として見せたいから（docs/01_SPEC.md 1 章）。
internal val Warn = Color(0xFFFF8A6B)

// 入力欄の枠と、予定の空き時間の点線。押せる札の枠は OnInk（白）で、こちらより強い。
internal val Outline = Color(0xFF949494)
internal val OutlineFaint = Color(0xFF4D4D4D)
