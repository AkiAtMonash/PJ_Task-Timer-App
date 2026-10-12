package com.aki.tasktimer.domain

import com.aki.tasktimer.data.model.Tag
import com.aki.tasktimer.data.model.TaskPreset
import kotlin.math.ceil

/**
 * 候補画面に並べる候補。上からタグのまとまり、一番下（入力欄のすぐ上）に「最近」。
 *
 * 2026-10-12、Aki の要望で 3 欄（固定・よくやる・最近）からタグ分けに変えた。
 * 候補画面を詳細画面から切り離して画面いっぱいに使えるようになったので、8 個に絞るのをやめ、
 * 2 回以上使った名前を入るだけ出す。数が増えても選べるよう、タグでまとめる。
 * 固定は無くした。出る数が増えて「必ず出す」約束が要らなくなったため。
 */
data class CandidateSections(
    /** タグごとのまとまり。Tag の定義順（詳細画面のタグの並びと同じ）。空のタグは入らない。中は使用回数順 */
    val groups: List<List<TaskPreset>> = emptyList(),
    /** 直近に使った一度きりの名前。中断した作業に戻るときはここで拾う */
    val recent: List<TaskPreset> = emptyList(),
) {
    val isEmpty: Boolean get() = groups.isEmpty() && recent.isEmpty()
}

/** タグのまとまりに入るのに必要な使用回数。1 回きりの名前はここで弾かれ「最近」でだけ拾える */
const val FREQUENT_MIN_USES = 2

/** 「最近」の最大数 */
const val RECENT_CANDIDATE_COUNT = 2

/**
 * 候補をタグごとに振り分ける。まとまりの中の並びは SQL で確定済みの順（使用回数順）をそのまま使う。
 *
 * @param presets 全候補。使用回数順
 * @param recent 一度きりの名前を直近に使った順に [RECENT_CANDIDATE_COUNT] 件
 */
fun buildCandidateSections(presets: List<TaskPreset>, recent: List<TaskPreset>): CandidateSections {
    val frequent = presets.filter { it.useCount >= FREQUENT_MIN_USES }
    return CandidateSections(
        groups = Tag.entries.map { tag -> frequent.filter { it.tag == tag } }.filter { it.isNotEmpty() },
        recent = recent.filter { it.useCount < FREQUENT_MIN_USES },
    )
}

/**
 * 候補欄の寸法。候補は全部同じ大きさなので、行数から高さが決まる。
 */
data class CandidateGridSpec(
    /** 3 列。2 回以上使う名前はほとんど 8 文字以内で、3 列でも切れない（2026-10-12 に 30 日ぶんの記録で確認） */
    val columns: Int = 3,
    val blockHeightDp: Float = 44f,
    /** 候補どうしの隙間（縦・横とも） */
    val gapDp: Float = 8f,
    /** 「最近」の見出し 1 行ぶん（文字 ＋ 下の余白）。タグのまとまりに見出しは付けない */
    val labelHeightDp: Float = 22f,
    /** まとまりとまとまりのあいだ */
    val sectionGapDp: Float = 12f,
)

/** 候補欄全体の高さ。タグのまとまりは見出しなし、「最近」だけ見出しつき。 */
fun candidateSectionsHeightDp(sections: CandidateSections, spec: CandidateGridSpec = CandidateGridSpec()): Float {
    fun rowsHeight(count: Int): Float {
        val rows = ceil(count / spec.columns.toFloat()).toInt()
        return rows * spec.blockHeightDp + (rows - 1) * spec.gapDp
    }
    val parts = sections.groups.map { rowsHeight(it.size) } +
        listOfNotNull(sections.recent.takeIf { it.isNotEmpty() }?.let { spec.labelHeightDp + rowsHeight(it.size) })
    if (parts.isEmpty()) return 0f
    return parts.sum() + (parts.size - 1) * spec.sectionGapDp
}

/**
 * 候補欄が [availableHeightDp] に収まるまで、使用回数の少ないものから削る（同点なら長く使っていないほう）。
 * スクロールしないと見えない候補は作らない。「最近」は数が少なく役目が別なので、最後まで残す。
 */
fun fitCandidateSections(
    sections: CandidateSections,
    availableHeightDp: Float,
    spec: CandidateGridSpec = CandidateGridSpec(),
): CandidateSections {
    var fitted = sections
    while (candidateSectionsHeightDp(fitted, spec) > availableHeightDp) {
        val leastUsed = fitted.groups.flatten().minWithOrNull(compareBy({ it.useCount }, { it.lastUsedAt }))
        fitted = when {
            leastUsed != null -> fitted.copy(groups = fitted.groups.map { it - leastUsed }.filter { it.isNotEmpty() })
            fitted.recent.isNotEmpty() -> fitted.copy(recent = fitted.recent.dropLast(1))
            else -> return fitted
        }
    }
    return fitted
}
