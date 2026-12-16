package com.aki.tasktimer.ui.switch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aki.tasktimer.data.model.Rating
import com.aki.tasktimer.data.model.Session
import com.aki.tasktimer.data.model.Tag
import com.aki.tasktimer.data.model.TaskPreset
import com.aki.tasktimer.data.repository.PresetRepository
import com.aki.tasktimer.data.repository.SessionRepository
import com.aki.tasktimer.data.reward.RewardPackStore
import com.aki.tasktimer.data.video.VideoStore
import com.aki.tasktimer.di.CompletionFlowState
import com.aki.tasktimer.domain.CandidateSections
import com.aki.tasktimer.domain.DaySchedule
import com.aki.tasktimer.domain.FREQUENT_MIN_USES
import com.aki.tasktimer.domain.RECENT_CANDIDATE_COUNT
import com.aki.tasktimer.domain.buildCandidateSections
import com.aki.tasktimer.domain.earnsPack
import com.aki.tasktimer.data.tasks.RunningTask
import com.aki.tasktimer.data.tasks.TaskList
import com.aki.tasktimer.domain.PjStyle
import com.aki.tasktimer.domain.TaskItem
import com.aki.tasktimer.domain.TaskSection
import com.aki.tasktimer.domain.buildTaskSections
import com.aki.tasktimer.domain.moveInOrder
import com.aki.tasktimer.domain.tag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 切り替えフローの 3 ステップ（評価 → 候補画面 → 詳細画面）。
 * 元は「評価 → 名前 → ゴール → 予定時間」の 4 画面で、次へを押し続けるのが面倒という Aki の要望で
 * 名前以降を 1 画面にまとめた（2026-09-07）。ただ 1 画面だと候補を 14 個しか置けなかったので、
 * 候補だけを画面いっぱいに並べる画面を切り出した（2026-10-12）。候補を押せば自動で進むので
 * 「次へ」ボタンは無く、タップ数は 1 画面のときと変わらない。
 */
enum class SwitchStep { RATING, CANDIDATES, DETAIL }

/** 候補画面のタブ。開くと必ず「タスク」から（knowledge-base 04_records/日報/用語集）。 */
enum class CandidateTab { TASKS, USUAL }

/** 次のセッションの下書き。名前は候補画面、残りは詳細画面で埋まる。 */
data class TaskDraft(
    val name: String = "",
    val tag: Tag? = null,
    val goal: String = "",
    val plannedMinutes: Int? = null,
    /** 予定時間の自由入力欄の文字列 */
    val plannedInput: String = "",
    /** タスクタブの札から選んだときの、その札。詳細画面に本文を出し、終えるときに完了にできる */
    val task: TaskItem? = null,
)

data class SwitchUiState(
    val step: SwitchStep,
    val runningSession: Session?,
    /** 名前の候補。タグごとのまとまりと「最近」（画面の余白に合わせた削りは画面側） */
    val candidates: CandidateSections = CandidateSections(),
    val tab: CandidateTab = CandidateTab.TASKS,
    /** タスクタブの欄。上から カレンダー → PJ_KnowledgeBase → 各 PJ */
    val taskSections: List<TaskSection> = emptyList(),
    val taskStyles: Map<String, PjStyle> = emptyMap(),
    /** 「ほか N 件」を押して開いた PJ。次の切り替えではまた閉じた状態から始める */
    val expandedPjs: Set<String> = emptySet(),
    /** いま計測中のタスクがタスクタブから始めたものなら、それ。評価画面に「このタスクは完了」を出す */
    val runningTask: RunningTask? = null,
    /** 評価画面の「このタスクは完了」 */
    val completeTask: Boolean = false,
    /** タスクの札を長押しして中身を見ているタスク */
    val peekTask: TaskItem? = null,
    val rating: Rating = Rating.NORMAL,
    val ratingNote: String = "",
    val draft: TaskDraft = TaskDraft(),
    /** 詳細画面の上に出す今日のタスクと予定。カレンダーの許可が無い間は null */
    val schedule: DaySchedule? = null,
    /** 音符ボタン。押してあるときだけ、開始と同時に Musicolet に再生を指示する。
     *  TaskDraft ではなくここに置くのは、候補を選ぶと下書きが丸ごと入れ替わって消えてしまうため。 */
    val playMusic: Boolean = false,
    /** 評価画面で撮った2秒動画。null なら未撮影。 */
    val videoPath: String? = null,
    /** 全画面の撮影画面を開いているか。 */
    val cameraOpen: Boolean = false,
    val isSaving: Boolean = false,
    val done: Boolean = false,
    val error: String? = null,
) {
    val canStart: Boolean
        get() = draft.name.isNotBlank() && draft.tag != null && (draft.plannedMinutes ?: 0) > 0 && !isSaving
}

/**
 * 切り替えフロー。「前のタスクを評価して終える → 次のタスクを始める」を 1 本の流れで行う。
 *
 * 「評価だけして止める（中断）」という出口は用意しない。記録が止まっている瞬間を作らないのが
 * このアプリの前提なので、終えるときは必ず次を始める（docs/01_SPEC.md 1 章・4.1）。
 */
class SwitchViewModel(
    private val sessionRepository: SessionRepository,
    private val presetRepository: PresetRepository,
    private val videoStore: VideoStore,
    /** 開始できたときに音楽を鳴らす。画面側が Musicolet への指示を差し込む。 */
    private val startMusic: () -> Unit = {},
    /** 今日のタスクと予定を読む。許可が無ければ null。画面側がスマホのカレンダーの読み取りを差し込む。 */
    private val loadSchedule: suspend () -> DaySchedule? = { null },
    /** タスクタブの一覧（最後に取れたもの → サーバーから取り直したもの）。 */
    private val taskTab: TaskTabSource? = null,
    /** 終了ボタンを押した時刻を覚えておく。褒美パックの判定に使う。 */
    private val completionFlow: CompletionFlowState = CompletionFlowState(),
    /** 褒美パックの未開封の数の置き場。 */
    private val rewardPackStore: RewardPackStore? = null,
) : ViewModel() {

    private var taskList = TaskList(emptyList(), emptyMap())
    private var calendarTasks: List<TaskItem> = emptyList()
    private var doneIds: Set<String> = emptySet()
    private var pjOrder: List<String> = emptyList()
    private var presetsLastUsed: Map<String, Long> = emptyMap()
    private var allPresets: List<TaskPreset> = emptyList()

    private val _uiState = MutableStateFlow(
        SwitchUiState(step = SwitchStep.RATING, runningSession = null),
    )
    val uiState: StateFlow<SwitchUiState> = _uiState.asStateFlow()

    init {
        // 進行中セッションがあれば評価から、無ければ（初回起動）候補画面から。
        viewModelScope.launch {
            val running = sessionRepository.getRunningSession()
            val initialStep = if (running != null) SwitchStep.RATING else SwitchStep.CANDIDATES
            _uiState.update { it.copy(runningSession = running, step = initialStep) }
        }
        // 候補は並び順を DAO のまま保つ。学習で変わるのに追従させる。
        viewModelScope.launch {
            combine(
                presetRepository.observeTaskPresets(),
                presetRepository.observeRecentTaskPresets(FREQUENT_MIN_USES, RECENT_CANDIDATE_COUNT),
            ) { presets, recent -> presets to buildCandidateSections(presets, recent) }
                .collect { (presets, candidates) ->
                    presetsLastUsed = presets.associate { it.name to it.lastUsedAt }
                    allPresets = presets
                    _uiState.update { it.copy(candidates = candidates) }
                    rebuildTaskSections()
                }
        }
        loadTaskTab()
    }


    /** タスクタブを読み込む。まず端末に残っている一覧で描き、取り直せたら描き直す。 */
    private fun loadTaskTab() {
        val source = taskTab ?: return
        viewModelScope.launch {
            val running = runCatching { source.runningTask() }.getOrNull()
            _uiState.update { it.copy(runningTask = running) }
            doneIds = runCatching { source.doneIds() }.getOrDefault(emptySet())
            pjOrder = runCatching { source.pjOrder() }.getOrDefault(emptyList())
            taskList = runCatching { source.cached() }.getOrDefault(taskList)
            calendarTasks = runCatching { source.calendarTasks() }.getOrDefault(emptyList())
            rebuildTaskSections()
            runCatching { source.refresh() }.getOrNull()?.let {
                taskList = it
                rebuildTaskSections()
            }
            runCatching { source.flushDone() }
        }
    }

    private fun rebuildTaskSections() {
        val sections = buildTaskSections(taskList.items, calendarTasks, taskList.styles, doneIds, presetsLastUsed, pjOrder)
        _uiState.update { it.copy(taskSections = sections, taskStyles = taskList.styles) }
    }

    fun selectTab(tab: CandidateTab) = _uiState.update { it.copy(tab = tab) }

    fun expandPj(pj: String) = _uiState.update { it.copy(expandedPjs = it.expandedPjs + pj) }

    fun peek(task: TaskItem) = _uiState.update { it.copy(peekTask = task) }

    fun closePeek() = _uiState.update { it.copy(peekTask = null) }

    /** 中身の表示をもう一度押したとき。札を押したのと同じく始める画面へ進む。 */
    fun openPeek() {
        val task = _uiState.value.peekTask ?: return
        _uiState.update { it.copy(peekTask = null) }
        selectTask(task)
    }

    /** 中身の表示から「完了」を押したとき。その場で完了にして一覧から消し、表示を閉じる。 */
    fun completePeek() {
        val task = _uiState.value.peekTask ?: return
        doneIds = doneIds + task.id
        _uiState.update {
            it.copy(
                peekTask = null,
                draft = if (it.draft.task?.id == task.id) it.draft.copy(task = null) else it.draft,
            )
        }
        rebuildTaskSections()
        val source = taskTab ?: return
        viewModelScope.launch {
            runCatching { source.markDone(RunningTask(task.id, task.kind, task.name)) }
        }
    }

    /** PJ を [delta] ぶん上下へ動かす。カレンダー欄は先頭固定で動かさない。順は端末に覚えさせる。 */
    fun movePj(pj: String, delta: Int) {
        val pjs = _uiState.value.taskSections.filterNot { it.isCalendar }.map { it.title }
        val moved = moveInOrder(pjs, pjs.indexOf(pj), delta) ?: return
        pjOrder = moved
        rebuildTaskSections()
        val source = taskTab ?: return
        viewModelScope.launch { runCatching { source.setPjOrder(moved) } }
    }

    fun setCompleteTask(complete: Boolean) = _uiState.update { it.copy(completeTask = complete) }

    /**
     * タスクタブの札を押したとき。タグは PJ ごとに決めた 1 つを付ける。
     * 前にも同じ名前で始めたことがあれば、そのときのゴールと予定時間を入れる（いつもの札と同じ）。
     */
    fun selectTask(task: TaskItem) {
        val styles = _uiState.value.taskStyles
        val preset = allPresets.firstOrNull { it.name == task.name }
        _uiState.update {
            it.copy(
                step = SwitchStep.DETAIL,
                draft = TaskDraft(
                    name = task.name,
                    tag = task.tag(styles),
                    goal = preset?.lastGoal ?: "",
                    plannedMinutes = preset?.lastPlannedMinutes,
                    plannedInput = preset?.lastPlannedMinutes
                        ?.takeIf { m -> m !in PLANNED_MINUTE_PRESETS }?.toString() ?: "",
                    task = task,
                ),
            )
        }
        refreshSchedule()
    }

    /**
     * 今日の予定を読み直す。詳細画面に入るたびに呼ぶ（「いま」の位置が時間で動くため）。
     * 読めなくても何も言わない。予定は判断の助けで、無くてもタスクは始められる。
     */
    fun refreshSchedule() {
        viewModelScope.launch {
            val schedule = runCatching { loadSchedule() }.getOrNull()
            _uiState.update { it.copy(schedule = schedule) }
        }
    }

    // ---- Step 1（評価） ----

    fun selectRating(rating: Rating) = _uiState.update { it.copy(rating = rating) }

    fun setRatingNote(note: String) = _uiState.update { it.copy(ratingNote = note.replace("\n", " ")) }

    fun openCamera() = _uiState.update { it.copy(cameraOpen = true) }

    fun closeCamera() = _uiState.update { it.copy(cameraOpen = false) }

    /** 撮り直したときは、前のファイルを消してから差し替える（1セッション1本）。 */
    fun setVideoPath(path: String?) {
        val previous = _uiState.value.videoPath
        if (previous != null && previous != path) videoStore.delete(previous)
        _uiState.update { it.copy(videoPath = path) }
    }

    /** フローをキャンセルしたとき。保存しないのでファイルも消す。 */
    fun discardVideo() {
        videoStore.delete(_uiState.value.videoPath)
        _uiState.update { it.copy(videoPath = null) }
    }

    fun confirmRating() {
        val state = _uiState.value
        // ◯/✕ は理由が必須。空なら進ませない（UI 側でもボタンを無効化するが二重に守る）。
        if (state.rating != Rating.NORMAL && state.ratingNote.isBlank()) return
        _uiState.update { it.copy(step = SwitchStep.CANDIDATES, tab = CandidateTab.TASKS, expandedPjs = emptySet()) }
    }

    // ---- Step 2（候補画面：名前を決める） ----

    /**
     * 候補をタップすると前回のタグ・ゴール・予定時間が全部埋まり、そのまま詳細画面へ進む（docs/01_SPEC.md 3.3）。
     * ここで即開始にはしない。開始すると前のタスクが確定して Notion に送られるので、押し間違いを詳細画面で止める。
     */
    fun selectPreset(preset: TaskPreset) {
        _uiState.update {
            it.copy(
                step = SwitchStep.DETAIL,
                draft = TaskDraft(
                    name = preset.name,
                    tag = preset.tag,
                    goal = preset.lastGoal ?: "",
                    plannedMinutes = preset.lastPlannedMinutes,
                    plannedInput = if (preset.lastPlannedMinutes in PLANNED_MINUTE_PRESETS) "" else preset.lastPlannedMinutes.toString(),
                ),
            )
        }
        refreshSchedule()
    }

    /** 候補に無い名前を打ってキーボードの「次へ」を押したとき。名前が空なら進ませない。 */
    fun confirmName() {
        if (_uiState.value.draft.name.isBlank()) return
        _uiState.update { it.copy(step = SwitchStep.DETAIL) }
        refreshSchedule()
    }

    fun setName(name: String) =
        _uiState.update { it.copy(draft = it.draft.copy(name = name.replace("\n", ""), task = null)) }

    // ---- Step 3（詳細画面：タグ・ゴール・予定時間を決めて開始） ----

    fun selectTag(tag: Tag) = _uiState.update { it.copy(draft = it.draft.copy(tag = tag)) }

    fun setGoal(goal: String) =
        _uiState.update { it.copy(draft = it.draft.copy(goal = goal.replace("\n", " "))) }

    fun selectPlannedMinutes(minutes: Int) =
        _uiState.update { it.copy(draft = it.draft.copy(plannedMinutes = minutes, plannedInput = "")) }

    /** 音符ボタン。覚えないので毎回 OFF から始まる（そのタスクの間だけの指定）。 */
    fun toggleMusic() = _uiState.update { it.copy(playMusic = !it.playMusic) }

    fun setPlannedMinutesInput(text: String) {
        val trimmed = text.trim()
        val minutes = if (trimmed.isEmpty()) null else trimmed.toIntOrNull()
        // 数値以外は受け付けない（無視）。空入力は「未選択」に戻す。
        if (trimmed.isNotEmpty() && minutes == null) return
        _uiState.update {
            it.copy(draft = it.draft.copy(plannedMinutes = minutes?.takeIf { m -> m > 0 }, plannedInput = trimmed))
        }
    }

    fun start() {
        val state = _uiState.value
        if (!state.canStart) return
        val draft = state.draft
        val tag = draft.tag ?: return
        val planned = draft.plannedMinutes ?: return
        val name = draft.name.trim()
        // 「タスクを終了する」を押した瞬間の時刻。Flow が閉じる前に読んでおく。
        val finishPressedAt = completionFlow.finishPressedAt.value

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val previous = state.runningSession
            val extensionCount = previous
                ?.let { runCatching { sessionRepository.getExtensions(it.id).size }.getOrDefault(0) }
                ?: 0
            var earned = false
            runCatching {
                val at = System.currentTimeMillis()
                // 進行中があれば終了＋開始、無ければ単に開始。DAO が rating=null を吸収する。
                sessionRepository.switchSession(
                    rating = state.rating,
                    ratingNote = resolvedNote(state),
                    videoPath = state.videoPath,
                    name = name,
                    tag = tag,
                    goal = draft.goal.trim(),
                    plannedMinutes = planned,
                    at = at,
                )
                // プリセット自動学習（docs/01_SPEC.md 3.3）。開始に成功したときだけ増やす。
                presetRepository.recordTaskUse(
                    name = name,
                    tag = tag,
                    goal = draft.goal.trim().ifBlank { null },
                    plannedMinutes = planned,
                    usedAt = at,
                )
                // 前のセッションを予定どおり終えていたら、褒美パックを 1 つ足す。
                // 進行中のセッションが無かった回は対象外（docs/07_REWARD_PACK.md §3）。
                earned = previous != null && finishPressedAt != null &&
                    earnsPack(
                        startedAt = previous.startedAt,
                        plannedMinutes = previous.plannedMinutes,
                        finishPressedAt = finishPressedAt,
                        extensionCount = extensionCount,
                    )
            }.onSuccess {
                if (earned) runCatching { rewardPackStore?.addUnopened() }
                taskTab?.let { source ->
                    runCatching {
                        val finished = state.runningTask
                        if (state.completeTask && finished != null && state.runningSession != null) source.markDone(finished)
                        source.setRunningTask(draft.task?.let { t -> RunningTask(t.id, t.kind, name) })
                    }
                }
                if (state.playMusic) startMusic()
                _uiState.update { it.copy(isSaving = false, done = true) }
            }.onFailure { e ->
                _uiState.update { it.copy(isSaving = false, error = e.message ?: "開始に失敗しました") }
            }
        }
    }

    fun dismissError() = _uiState.update { it.copy(error = null) }

    // ---- 戻る ----

    /**
     * 戻るを処理する。ステップを 1 つ戻せたら true、最初のステップで戻れなければ false
     * （false のときは呼び出し側が画面ごと閉じる）。
     */
    fun handleBack(): Boolean {
        val state = _uiState.value
        // 撮影画面が開いているときは、フローを抜けずにカメラだけ閉じる。
        if (state.cameraOpen) {
            _uiState.update { it.copy(cameraOpen = false) }
            return true
        }
        return when (state.step) {
            SwitchStep.RATING -> false
            SwitchStep.DETAIL -> {
                _uiState.update { it.copy(step = SwitchStep.CANDIDATES) }
                true
            }
            SwitchStep.CANDIDATES -> {
                if (state.runningSession != null) {
                    _uiState.update { it.copy(step = SwitchStep.RATING) }
                    true
                } else {
                    false
                }
            }
        }
    }

    /**
     * △（普通）はコメント任意。空なら「特に無し」にする（docs/01_SPEC.md 4.3 Step 1）。
     * 書いてあればそれを使う（2026-09-07、Aki の要望）。
     */
    private fun resolvedNote(state: SwitchUiState): String =
        state.ratingNote.trim().ifBlank { "特に無し" }

    companion object {
        // 予定時間プリセット。仕様 3 章に頻度を記録するテーブルが無いため固定値
        // （docs/01_SPEC.md 4.3 とワイヤーフレームの表示に合わせる）。
        // 2026-09-07 Aki の希望で 10 / 50 / 180 / 240 を追加、25 / 45 / 90 を削除。
        val PLANNED_MINUTE_PRESETS = listOf(10, 15, 30, 50, 60, 120, 180, 240)
    }
}

/** 切り替えフローがタスクタブに使うもの。テストでは差し替える。 */
interface TaskTabSource {
    suspend fun cached(): TaskList
    suspend fun refresh(): TaskList?
    suspend fun calendarTasks(): List<TaskItem>
    suspend fun doneIds(): Set<String>
    suspend fun runningTask(): RunningTask?
    suspend fun setRunningTask(task: RunningTask?)
    suspend fun markDone(task: RunningTask)
    suspend fun flushDone()
    suspend fun pjOrder(): List<String> = emptyList()
    suspend fun setPjOrder(pjs: List<String>) {}
}
