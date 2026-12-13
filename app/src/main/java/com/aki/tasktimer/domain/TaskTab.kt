package com.aki.tasktimer.domain

import com.aki.tasktimer.data.model.Tag
import java.time.LocalDate

/**
 * 候補画面の「タスク」タブ（knowledge-base 04_records/日報/adr/0002・0003）。
 *
 * 上から「カレンダー」（「タスク」カレンダーの締切つきタスク）、「PJ_KnowledgeBase」（一番上の 05_tasks）、
 * そのあと各 PJ_〇〇 の 05_tasks の順に並べる。札の色は PJ ごと、押したときのタグも PJ ごとに 1 つ。
 */
enum class TaskKind { FILE, CALENDAR }

/** タスクタブの札 1 枚。 */
data class TaskItem(
    /** FILE はリポジトリの中のパス（05_tasks/〇〇.md）、CALENDAR は予定の ID */
    val id: String,
    val kind: TaskKind,
    /** FILE はフォルダ名（PJ_〇〇）、CALENDAR は題名の [ ] の中 */
    val pj: String,
    val name: String,
    /** 詳細画面で名前とタグのあいだに出す本文。FILE はファイルの本文、CALENDAR は予定の説明欄 */
    val body: String = "",
    /** 本文の下に小さく添える一言（「優先度 高」など） */
    val meta: String = "",
    /** CALENDAR の締切 */
    val due: LocalDate? = null,
)

/** PJ ごとの色（ARGB）とタグ。 */
data class PjStyle(val tag: Tag, val color: Long)

/** タスクタブの見出し 1 つと、その下の札。 */
data class TaskSection(
    val title: String,
    val color: Long,
    val tag: Tag?,
    val items: List<TaskItem>,
    /** カレンダーの欄は件数を絞らない */
    val isCalendar: Boolean = false,
)

const val CALENDAR_SECTION_TITLE = "カレンダー"
const val KNOWLEDGE_BASE_PJ = "PJ_KnowledgeBase"

/** PJ ごとに最初から見せる件数。残りは「ほか N 件」を押すと出る。 */
const val TASKS_SHOWN_PER_PJ = 3

/** pj.json に無い PJ の色（灰）とタグ。 */
val DEFAULT_PJ_STYLE = PjStyle(Tag.FOR_MYSELF, 0xFFC9C9C9)

/**
 * タスクタブの欄を組む。
 *
 * @param files 締切なしのタスク（サーバーの一覧の順。KnowledgeBase が先、PJ はフォルダ名の順）
 * @param calendar 締切つきのタスク
 * @param done 完了にしたタスクの ID。ここにあるものは出さない
 * @param lastUsedAt タスク名 → 最後に使った時刻。PJ の中は長く手をつけていない順（使ったことが無いものが先）
 * @param pjOrders PJ → 並べ替えた札の ID の順（端末の中だけで覚える）。ここにある札はこの順で先に、無い札（新しく増えたもの）はそのあとに今までの順で並ぶ
 */
fun buildTaskSections(
    files: List<TaskItem>,
    calendar: List<TaskItem>,
    styles: Map<String, PjStyle>,
    done: Set<String>,
    lastUsedAt: Map<String, Long>,
    pjOrders: Map<String, List<String>> = emptyMap(),
): List<TaskSection> {
    fun style(pj: String) = styles[pj] ?: DEFAULT_PJ_STYLE
    val sections = mutableListOf<TaskSection>()

    val cal = calendar.filter { it.id !in done }.sortedBy { it.due ?: LocalDate.MAX }
    if (cal.isNotEmpty()) {
        sections += TaskSection(CALENDAR_SECTION_TITLE, 0, null, cal, isCalendar = true)
    }

    val open = files.filter { it.id !in done }
    val pjOrder = open.map { it.pj }.distinct()
        .sortedBy { if (it == KNOWLEDGE_BASE_PJ) 0 else 1 }
    for (pj in pjOrder) {
        val items = open.filter { it.pj == pj }
            .withIndex()
            .sortedWith(compareBy({ lastUsedAt[it.value.name] ?: Long.MIN_VALUE }, { it.index }))
            .map { it.value }
            .let { applyPjOrder(it, pjOrders[pj]) }
        val s = style(pj)
        sections += TaskSection(pj, s.color, s.tag, items)
    }
    return sections
}

/** 並べ替えた順を当てる。順に載っている札が先（その順）、載っていない札は後ろに元の順のまま。 */
fun applyPjOrder(items: List<TaskItem>, order: List<String>?): List<TaskItem> {
    if (order.isNullOrEmpty()) return items
    val rank = order.withIndex().associate { it.value to it.index }
    val (known, rest) = items.partition { it.id in rank }
    return known.sortedBy { rank.getValue(it.id) } + rest
}

/** [index] の札を [delta] だけ動かした ID の並び。端を越えるときは null。 */
fun moveInOrder(ids: List<String>, index: Int, delta: Int): List<String>? {
    val to = index + delta
    if (index !in ids.indices || to !in ids.indices) return null
    return ids.toMutableList().apply { add(to, removeAt(index)) }
}

/** 札の色。カレンダーの札は題名の [ ] の PJ の色。 */
fun TaskItem.color(styles: Map<String, PjStyle>): Long = (styles[pj] ?: DEFAULT_PJ_STYLE).color

/** 押したときに付けるタグ。 */
fun TaskItem.tag(styles: Map<String, PjStyle>): Tag = (styles[pj] ?: DEFAULT_PJ_STYLE).tag

private val CAL_TITLE = Regex("""^\s*(?:⚠\s*)?\[([^\]]+)]\s*(.+?)\s*$""")
private val CAL_DUE_SUFFIX = Regex("""\s*（〆\d{1,2}/\d{1,2}）\s*$""")
private val CAL_DUE_LINE = Regex("""締切[:：]\s*(\d{4}-\d{2}-\d{2})""")

/**
 * 「タスク」カレンダーの予定を札にする。題名が `[PJ名] やること` の形で、✅ の付いていないものだけ。
 * 締切は説明欄の `締切: YYYY-MM-DD`、無ければ帯の最後の日。
 *
 * @param lastDay 帯の最後の日（終日予定の終了日はその日を含まないので、1 日引いた日）
 */
fun parseCalendarTask(id: String, title: String, description: String, lastDay: LocalDate): TaskItem? {
    if (title.trimStart().startsWith("✅")) return null
    val m = CAL_TITLE.matchEntire(title) ?: return null
    val due = CAL_DUE_LINE.find(description)?.groupValues?.get(1)
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: lastDay
    // 説明欄の 1・2 行目（所要・締切）は札の〆と重なるので本文から外す。
    val body = description.lines()
        .filterNot { it.startsWith("所要") || it.startsWith("締切") }
        .joinToString("\n").trim()
    return TaskItem(
        id = id,
        kind = TaskKind.CALENDAR,
        pj = m.groupValues[1].trim(),
        name = m.groupValues[2].replace(CAL_DUE_SUFFIX, "").trim(),
        body = body,
        due = due,
    )
}

/** 札に添える「〆12/16」。 */
fun LocalDate.dueLabel(): String = "〆${monthValue}/${dayOfMonth}"
