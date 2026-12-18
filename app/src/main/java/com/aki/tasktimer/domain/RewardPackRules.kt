package com.aki.tasktimer.domain

/** 褒美パックを 1 回もらうごとに足すパックの数（同じ弾を 3 パック）。 */
const val PACKS_PER_REWARD = 3

/**
 * 褒美パックがもらえるかの判定（docs/07_REWARD_PACK.md §7、2026-12-18）。**純関数。**
 *
 * 前のタスク（進行中のセッション）があって、それを終えて次を始めたら必ずもらえる。
 * 予定時間を超過しても、延長しても、終えるボタンを押した時刻は見ない。
 * 進行中のセッションが無いまま始めた回（最初の1件）はもらえない。
 */
fun earnsPack(hadRunningSession: Boolean): Boolean = hadRunningSession
