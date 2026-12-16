package com.aki.tasktimer.domain

/** 褒美パックを 1 回もらうごとに足すパックの数（同じ弾を 3 パック）。 */
const val PACKS_PER_REWARD = 3

/**
 * 褒美パックがもらえるかの判定（docs/07_REWARD_PACK.md §3）。**純関数。**
 *
 * 延長していない計測で、当初の予定時間の期限より前に「タスクを終了する」を押したときだけもらえる。
 * 期限ちょうどは超過とみなすので、既存の超過判定（[isOverdue]）と同じく `<` で比べる。
 * plannedMinutes は延長を足す前の当初の見積もりを渡す（totalPlannedMinutes ではない）。
 */
fun earnsPack(
    startedAt: Long,
    plannedMinutes: Int,
    finishPressedAt: Long,
    extensionCount: Int,
): Boolean = extensionCount == 0 && finishPressedAt < deadlineMillis(startedAt, plannedMinutes)
