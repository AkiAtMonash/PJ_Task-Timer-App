package com.aki.tasktimer.ui.switch

import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aki.tasktimer.TaskTimerApp
import com.aki.tasktimer.data.model.Rating
import com.aki.tasktimer.data.model.Session
import com.aki.tasktimer.data.model.Tag
import com.aki.tasktimer.data.model.TaskPreset
import com.aki.tasktimer.domain.CandidateGridSpec
import com.aki.tasktimer.domain.CandidateSections
import com.aki.tasktimer.domain.elapsedMinutes
import com.aki.tasktimer.music.playMusicolet
import com.aki.tasktimer.domain.overrunRate
import com.aki.tasktimer.domain.fitCandidateSections
import com.aki.tasktimer.ui.component.CandidateBlock
import com.aki.tasktimer.ui.component.Pill
import com.aki.tasktimer.ui.component.PrimaryButton
import com.aki.tasktimer.ui.component.RatingSelector
import com.aki.tasktimer.ui.component.TagChip
import com.aki.tasktimer.ui.theme.InkVariant
import com.aki.tasktimer.ui.theme.OnInk
import com.aki.tasktimer.ui.theme.OnInkMuted
import com.aki.tasktimer.ui.theme.Warn
import com.aki.tasktimer.ui.theme.color
import com.aki.tasktimer.ui.util.formatElapsed

/** 候補欄の寸法。何個入るかの計算と、実際に描く大きさの両方にこれを使う（ずれると溢れる）。 */
private val CANDIDATE_GRID = CandidateGridSpec()

@Composable
fun SwitchScreen(
    onDone: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as TaskTimerApp
    val viewModel: SwitchViewModel = viewModel {
        SwitchViewModel(
            app.container.sessionRepository,
            app.container.presetRepository,
            // 鳴らせなかったときだけ知らせる。黙っていると、壊れているのか
            // Musicolet の準備不足なのか区別がつかない（ADR 0001）。
            startMusic = {
                app.playMusicolet { playing ->
                    if (!playing) {
                        Toast.makeText(app, "Musicolet を鳴らせなかった", Toast.LENGTH_SHORT).show()
                    }
                }
            },
        )
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.done) {
        if (uiState.done) onDone()
    }

    BackHandler(enabled = !uiState.isSaving) {
        if (!viewModel.handleBack()) onCancel()
    }

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 24.dp),
        ) {
            when (uiState.step) {
                SwitchStep.RATING -> RatingStep(uiState, viewModel)
                SwitchStep.FORM -> TaskFormStep(uiState, viewModel)
            }
        }
    }

    uiState.error?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text("エラー") },
            text = { Text(error) },
            confirmButton = { TextButton(onClick = viewModel::dismissError) { Text("閉じる") } },
        )
    }
}

@Composable
private fun RatingStep(state: SwitchUiState, viewModel: SwitchViewModel) {
    val session = state.runningSession
    if (session == null) {
        // 進行中が無いときは FORM から始まるのでここには来ないが、防御として空にしない。
        Text("評価するセッションがありません", color = OnInkMuted)
        return
    }
    val keyboard = LocalSoftwareKeyboardController.current
    // 評価はその瞬間の経過で十分。ティックは要らないので静的なスナップショットにする。
    val now = remember { System.currentTimeMillis() }
    val elapsed = elapsedMinutes(session.startedAt, now)
    val rate = overrunRate(elapsed, session.plannedMinutes)

    // 横画面は縦が 350dp ほどしかなく、縦積みのままでは「次へ」が画面の外に出て進めなくなる。
    // スクロールで逃がさず、見るもの（左）と触るもの（右）に分けて 1 画面に収める。
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    if (landscape) {
        Row(
            modifier = Modifier.fillMaxSize().imePadding(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            RatingSummary(session, now, rate, modifier = Modifier.weight(1f))
            RatingChoice(
                state = state,
                viewModel = viewModel,
                keyboard = keyboard,
                horizontalSelector = true,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        RatingSummary(session, now, rate)
        Spacer(modifier = Modifier.height(24.dp))
        RatingChoice(
            state = state,
            viewModel = viewModel,
            keyboard = keyboard,
            horizontalSelector = false,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 評価画面の「見るもの」。タグ・タスク名・経過時間。 */
@Composable
private fun RatingSummary(
    session: Session,
    now: Long,
    rate: Int,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        TagChip(tag = session.tag)
        Text(
            text = session.name,
            color = OnInk,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp),
        )

        Spacer(modifier = Modifier.height(24.dp))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "経過時間",
                color = OnInkMuted,
                fontSize = 10.sp,
                letterSpacing = 2.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = formatElapsed(now - session.startedAt),
                color = OnInk,
                fontSize = 32.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = "予定 ${session.plannedMinutes}分 / ${rate}%",
                color = if (rate >= 150) Warn else OnInkMuted,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** 評価画面の「触るもの」。3 択・コメント・次へ。 */
@Composable
private fun RatingChoice(
    state: SwitchUiState,
    viewModel: SwitchViewModel,
    keyboard: SoftwareKeyboardController?,
    horizontalSelector: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = "この時間の使い方は？",
            color = OnInk,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(12.dp))
        RatingSelector(
            selected = state.rating,
            onSelect = viewModel::selectRating,
            horizontal = horizontalSelector,
        )

        Spacer(modifier = Modifier.height(16.dp))
        // 1 行固定。キーボードの右下ボタン（完了）で入力を終えてキーボードを閉じる。
        // ◯/✕ は理由が必須、△ は任意（空なら「特に無し」になる）。
        OutlinedTextField(
            value = state.ratingNote,
            onValueChange = viewModel::setRatingNote,
            label = {
                Text(
                    when (state.rating) {
                        Rating.GOOD -> "なぜ良かったか"
                        Rating.BAD -> "なぜ悪かったか"
                        Rating.NORMAL -> "コメント（任意）"
                    },
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.weight(1f))

        val canProceed = state.rating == Rating.NORMAL || state.ratingNote.isNotBlank()
        PrimaryButton(
            text = "次へ",
            onClick = viewModel::confirmRating,
            enabled = canProceed && !state.isSaving,
        )
    }
}

/**
 * 次のタスクの入力を 1 画面にまとめたフォーム（2026-09-07、Aki の要望）。
 * 上から：名前のプリセット → 名前 → タグ（3×2）→ ゴール → 予定時間 → 開始。
 * キーボードの右下ボタンで 名前 → ゴール → 予定時間 と進み、最後は完了でキーボードが閉じる。
 * キーボードが出ている間だけスクロールできる（出ていなければ 1 画面に収まる）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskFormStep(state: SwitchUiState, viewModel: SwitchViewModel) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val draft = state.draft

    // 候補（プリセット）を何個出すかを、画面の余白から決める。
    // キーボードを出していない状態の画面の高さから、候補以外の部分（入力欄・タグ・ボタン等）の高さを引き、
    // 残りに収まるまで画面の下の欄（最近 → よくやる）から削る。固定だけは必ず全部出す。
    var otherContentHeightPx by remember { mutableIntStateOf(0) }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val availableHeight = maxHeight - with(density) { otherContentHeightPx.toDp() }
        val candidates = if (otherContentHeightPx == 0) {
            // 最初の 1 フレームは余白が分からない。溢れないよう固定だけ出し、測れた次のフレームで埋める。
            state.candidates.copy(frequent = emptyList(), recent = emptyList())
        } else {
            fitCandidateSections(state.candidates, availableHeight.value, CANDIDATE_GRID)
        }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "次は何をする？",
                color = OnInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (!candidates.isEmpty) {
                CandidateSectionsView(
                    sections = candidates,
                    selectedName = draft.name,
                    onSelect = { preset ->
                        viewModel.selectPreset(preset)
                        focus.clearFocus()
                        keyboard?.hide()
                    },
                    onPin = viewModel::pinPreset,
                    onUnpin = viewModel::unpinPreset,
                )
                Spacer(modifier = Modifier.height(14.dp))
            }

            Column(
                modifier = Modifier.onSizeChanged { size ->
                    // 候補以外の高さ。見出し・候補との間隔・開始ボタンぶんも足しておく。
                    val extra = with(density) { (14.sp.toPx() + 10.dp.toPx() + 14.dp.toPx() + 48.dp.toPx() + 8.dp.toPx()).toInt() }
                    otherContentHeightPx = size.height + extra
                },
            ) {
            OutlinedTextField(
                value = draft.name,
                onValueChange = viewModel::setName,
                label = { Text("タスク名") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(14.dp))
            SectionLabel("タグ")
            TagGrid(selected = draft.tag, onSelect = viewModel::selectTag)

            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = draft.goal,
                onValueChange = viewModel::setGoal,
                label = { Text("ゴール（省略可）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(14.dp))
            SectionLabel("何分でやる？")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                SwitchViewModel.PLANNED_MINUTE_PRESETS.forEach { minutes ->
                    Pill(
                        text = "$minutes",
                        selected = draft.plannedMinutes == minutes && draft.plannedInput.isEmpty(),
                        onClick = {
                            viewModel.selectPlannedMinutes(minutes)
                            focus.clearFocus()
                            keyboard?.hide()
                        },
                    )
                }
                // 一番右：自由入力。ここが最後の項目なので、右下ボタンは完了。
                OutlinedTextField(
                    value = draft.plannedInput,
                    onValueChange = viewModel::setPlannedMinutesInput,
                    placeholder = { Text("自由", fontSize = 13.sp) },
                    suffix = { Text("分", fontSize = 13.sp, color = OnInkMuted) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); keyboard?.hide() }),
                    textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
                    modifier = Modifier
                        .width(104.dp)
                        .height(52.dp),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            }
        }

        // 音符は右。右手の親指が届く側に置く（Aki の指定）。縦は開始ボタンと同じ高さに揃える。
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(IntrinsicSize.Min),
        ) {
            PrimaryButton(
                text = "開始する",
                onClick = viewModel::start,
                enabled = state.canStart,
                modifier = Modifier.weight(1f),
            )
            Pill(
                text = "♪",
                selected = state.playMusic,
                onClick = viewModel::toggleMusic,
                modifier = Modifier.fillMaxHeight().width(56.dp),
            )
        }
    }
    }
}

/**
 * 候補の 3 欄（固定 → よくやる → 最近）。空の欄は見出しごと出さない。
 * 高さは [CANDIDATE_GRID] どおりになるように組む。候補を何個出すかの計算がそれを前提にしている。
 */
@Composable
private fun CandidateSectionsView(
    sections: CandidateSections,
    selectedName: String,
    onSelect: (TaskPreset) -> Unit,
    onPin: (TaskPreset) -> Unit,
    onUnpin: (TaskPreset) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CANDIDATE_GRID.sectionGapDp.dp)) {
        // 固定した候補は下スワイプで外すだけ。すでに固定済みなので上スワイプは無反応にする。
        CandidateGroup("固定", sections.pinned, selectedName, onSelect, onSwipeUp = null, onSwipeDown = onUnpin)
        CandidateGroup("よくやる", sections.frequent, selectedName, onSelect, onSwipeUp = onPin, onSwipeDown = null)
        CandidateGroup("最近", sections.recent, selectedName, onSelect, onSwipeUp = onPin, onSwipeDown = null)
        // スワイプは見た目に手がかりが無いので、固定を 1 つも使っていない間だけ案内する。
        if (sections.showPinHint) CandidateLabel("候補を上にスワイプすると固定できます")
    }
}

@Composable
private fun CandidateGroup(
    label: String,
    items: List<TaskPreset>,
    selectedName: String,
    onSelect: (TaskPreset) -> Unit,
    onSwipeUp: ((TaskPreset) -> Unit)?,
    onSwipeDown: ((TaskPreset) -> Unit)?,
) {
    if (items.isEmpty()) return
    val gap = CANDIDATE_GRID.gapDp.dp
    Column {
        CandidateLabel(label)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            items.chunked(CANDIDATE_GRID.columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { preset ->
                        CandidateBlock(
                            text = preset.name,
                            // 左端の帯を前回のタグの色で塗る。どれがどのタグのタスクか一目で分かる。
                            accent = preset.tag.color,
                            selected = preset.name == selectedName,
                            onClick = { onSelect(preset) },
                            onSwipeUp = onSwipeUp?.let { action -> { action(preset) } },
                            onSwipeDown = onSwipeDown?.let { action -> { action(preset) } },
                            height = CANDIDATE_GRID.blockHeightDp.dp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // 奇数個のとき最後の 1 個が横いっぱいに伸びないよう、空きマスで幅を揃える。
                    repeat(CANDIDATE_GRID.columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** 欄の見出し。高さを CandidateGridSpec.labelHeightDp に固定して、計算と実際を揃える。 */
@Composable
private fun CandidateLabel(text: String) {
    Box(modifier = Modifier.height(CANDIDATE_GRID.labelHeightDp.dp)) {
        Text(text = text, color = OnInkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = OnInkMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

/** タグを 3 列 × 2 行で並べる。ダイアログを挟まず、その場で選べる。 */
@Composable
private fun TagGrid(selected: Tag?, onSelect: (Tag) -> Unit) {
    val tags = Tag.entries
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tags.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { tag ->
                    val isSelected = tag == selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (isSelected) tag.color.copy(alpha = 0.18f) else InkVariant)
                            .clickable { onSelect(tag) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(tag.color),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tag.label,
                            color = if (isSelected) tag.color else OnInk,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
