package com.aki.tasktimer.ui.switch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import android.content.res.Configuration
import android.widget.Toast
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aki.tasktimer.TaskTimerApp
import com.aki.tasktimer.data.calendar.canWriteCalendar
import com.aki.tasktimer.data.calendar.hasCalendarPermission
import com.aki.tasktimer.data.calendar.loadDaySchedule
import com.aki.tasktimer.data.calendar.loadCalendarTasks
import com.aki.tasktimer.data.tasks.RunningTask
import com.aki.tasktimer.domain.TaskItem
import com.aki.tasktimer.domain.TaskSection
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.blur
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.text.style.TextOverflow
import com.aki.tasktimer.domain.TASKS_SHOWN_PER_PJ
import com.aki.tasktimer.domain.TaskKind
import com.aki.tasktimer.domain.color
import com.aki.tasktimer.domain.dueLabel
import com.aki.tasktimer.ui.theme.Accent
import com.aki.tasktimer.ui.theme.InkVariant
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
import com.aki.tasktimer.ui.component.SecondaryButton
import com.aki.tasktimer.ui.component.TagChip
import com.aki.tasktimer.ui.theme.Ink
import com.aki.tasktimer.ui.theme.Mono
import com.aki.tasktimer.ui.theme.MonoLabel
import com.aki.tasktimer.ui.theme.displayStyle
import com.aki.tasktimer.ui.theme.OnAccent
import com.aki.tasktimer.ui.theme.OnInk
import com.aki.tasktimer.ui.theme.OnAccent
import com.aki.tasktimer.ui.theme.OnInkMuted
import com.aki.tasktimer.ui.theme.Warn
import com.aki.tasktimer.ui.theme.color
import com.aki.tasktimer.ui.util.formatElapsed

/** 候補欄の寸法。何個入るかの計算と、実際に描く大きさの両方にこれを使う（ずれると溢れる）。 */
private val CANDIDATE_GRID = CandidateGridSpec()

/** 横画面の候補欄。右の 7 割を候補だけに使うので 4 列にする（mockups/landscape-candidates.html の B 案）。 */
private val CANDIDATE_GRID_LANDSCAPE = CandidateGridSpec(columns = 4)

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
            app.container.videoStore,
            // 鳴らせなかったときだけ知らせる。黙っていると、壊れているのか
            // Musicolet の準備不足なのか区別がつかない（ADR 0001）。
            startMusic = {
                app.playMusicolet { playing ->
                    if (!playing) {
                        Toast.makeText(app, "Musicolet を鳴らせなかった", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            loadSchedule = { app.loadDaySchedule() },
            taskTab = object : TaskTabSource {
                val repo = app.container.taskTabRepository
                override suspend fun cached() = repo.cached()
                override suspend fun refresh() = repo.refresh()
                override suspend fun calendarTasks() = app.loadCalendarTasks()
                override suspend fun doneIds() = repo.doneIds()
                override suspend fun runningTask() = repo.runningTask()
                override suspend fun setRunningTask(task: RunningTask?) = repo.setRunningTask(task)
                override suspend fun markDone(task: RunningTask) = repo.markDone(task)
                override suspend fun flushDone() = repo.flushDone()
                override suspend fun pjOrder() = repo.pjOrder()
                override suspend fun setPjOrder(pjs: List<String>) = repo.setPjOrder(pjs)
            },
            completionFlow = app.container.completionFlow,
            rewardPackStore = app.container.rewardPackStore,
        )
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.done) {
        if (uiState.done) onDone()
    }

    // 読む許可だけだった頃から使っている端末でも、完了をカレンダーへ書けるようにする。
    // 読む許可と同じ組なので、画面には何も出ずに許可される。
    val askCalendarWrite = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (app.hasCalendarPermission() && !app.canWriteCalendar()) {
            askCalendarWrite.launch(Manifest.permission.WRITE_CALENDAR)
        }
    }

    val cancel = {
        // 保存しないので、撮った動画も消す。
        viewModel.discardVideo()
        onCancel()
    }
    BackHandler(enabled = !uiState.isSaving) {
        if (!viewModel.handleBack()) cancel()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp, vertical = 24.dp),
            ) {
                when (uiState.step) {
                    SwitchStep.RATING -> RatingStep(uiState, viewModel)
                    SwitchStep.CANDIDATES -> CandidatesStep(uiState, viewModel)
                    SwitchStep.DETAIL -> DetailStep(uiState, viewModel)
                }
            }
        }

        val running = uiState.runningSession
        if (uiState.cameraOpen && running != null) {
            VideoCaptureScreen(
                sessionId = running.id,
                videoStore = app.container.videoStore,
                onCaptured = { path ->
                    viewModel.setVideoPath(path)
                    viewModel.closeCamera()
                },
                onClose = viewModel::closeCamera,
                modifier = Modifier.fillMaxSize(),
            )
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
        // 進行中が無いときは候補画面から始まるのでここには来ないが、防御として空にしない。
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
    // 超過したら率ではなく分数で見せる。基準は超過率と同じ当初の予定。
    val over = elapsedMinutes(session.startedAt, now) - session.plannedMinutes
    Column(modifier = modifier) {
        TagChip(tag = session.tag)
        Text(
            text = session.name,
            color = OnInk,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.Bold,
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
                style = MonoLabel,
            )
            Text(
                text = formatElapsed(now - session.startedAt),
                color = OnInk,
                style = displayStyle(84.sp),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = "予定 ${session.plannedMinutes}分 / " +
                    if (over > 0) "${over}分超過" else "${rate}%",
                color = if (rate >= 150) Warn else OnInkMuted,
                style = MonoLabel,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** 評価画面の「触るもの」。3 択・2秒動画・コメント・次へ。 */
@Composable
private fun RatingChoice(
    state: SwitchUiState,
    viewModel: SwitchViewModel,
    keyboard: SoftwareKeyboardController?,
    horizontalSelector: Boolean,
    modifier: Modifier = Modifier,
) {
    val videoPath = state.videoPath
    Column(modifier = modifier) {
        if (videoPath != null) {
            // 撮影後：左に大きな動画、右に小さめの評価。動画の右下に「撮りなおす」を重ねる。
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VideoPreviewCard(
                    path = videoPath,
                    onRetake = viewModel::openCamera,
                    modifier = Modifier
                        .width(if (horizontalSelector) 100.dp else 200.dp)
                        .aspectRatio(9f / 16f),
                )
                RatingSelector(
                    selected = state.rating,
                    onSelect = viewModel::selectRating,
                    modifier = Modifier.weight(1f),
                    tileHeight = if (horizontalSelector) 44.dp else 56.dp,
                )
            }
        } else {
            // 未撮影：評価はアイコンだけを横に並べる。
            RatingSelector(
                selected = state.rating,
                onSelect = viewModel::selectRating,
                horizontal = true,
            )
        }

        val canProceed = state.rating == Rating.NORMAL || state.ratingNote.isNotBlank()
        val proceed = {
            if (canProceed && !state.isSaving) {
                keyboard?.hide()
                viewModel.confirmRating()
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        // 1 行固定。キーボードの右下ボタン（次へ）で「次へ」ボタンと同じく次の画面へ進む（タスク名の欄と同じ）。
        // ◯/✕ は理由が必須、△ は任意（空なら「特に無し」になる）。理由が空のうちは進まない。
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
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { proceed() }),
            modifier = Modifier.fillMaxWidth(),
        )

        if (videoPath == null) {
            Spacer(modifier = Modifier.height(8.dp))
            SecondaryButton(
                text = "2秒動画を残す（任意）",
                onClick = viewModel::openCamera,
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // タスクタブから始めた作業だけ。オンで次を始めると、そのタスクはもう出てこない（ファイルは Mac が 99_trash へ移す）。
        val runningTask = state.runningTask
        if (runningTask != null && runningTask.name == state.runningSession?.name) {
            CompleteTaskToggle(checked = state.completeTask, onChange = viewModel::setCompleteTask)
            Spacer(modifier = Modifier.height(12.dp))
        }

        PrimaryButton(
            text = "次へ",
            onClick = proceed,
            enabled = canProceed && !state.isSaving,
        )
    }
}

/** 評価画面の動画。2秒ループで自動再生し、右下の「撮りなおす」だけを置く。 */
@Composable
private fun VideoPreviewCard(
    path: String,
    onRetake: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Ink)
            .border(1.dp, OnInk, shape),
    ) {
        VideoLoop(path, modifier = Modifier.fillMaxSize())
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Ink.copy(alpha = 0.72f))
                .border(1.dp, OnInk, RoundedCornerShape(99.dp))
                .clickable(onClick = onRetake)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text("撮りなおす", color = OnInk, fontSize = 10.sp, fontFamily = Mono)
        }
    }
}

/**
 * 候補画面。過去に使った名前を画面いっぱいに並べ、1 つ押すと詳細画面へ進む（「次へ」ボタンは無い）。
 * 候補に無い名前は一番下の入力欄に打ち、キーボード右下の「次へ」で進む。
 * 入力欄と「最近」を下に置くのは、右手の親指が届く側だから。
 */
@Composable
private fun CandidatesStep(state: SwitchUiState, viewModel: SwitchViewModel) {
    val keyboard = LocalSoftwareKeyboardController.current
    val onSelect: (TaskPreset) -> Unit = { preset ->
        keyboard?.hide()
        viewModel.selectPreset(preset)
    }

    // 長押しで中身を見ているあいだは、後ろの一覧をぼかす（LINE のトークの長押しと同じ見え方）。
    state.peekTask?.let { task ->
        TaskPeekDialog(
            task = task,
            color = Color(task.color(state.taskStyles)),
            onOpen = { keyboard?.hide(); viewModel.openPeek() },
            onComplete = viewModel::completePeek,
            onDismiss = viewModel::closePeek,
        )
    }
    val peekBlur = if (state.peekTask != null) Modifier.blur(14.dp) else Modifier

    // 横画面は縦が縦画面の 3 分の 1 ほどしかなく、縦積みのままだと候補が 41 件中 6 件まで削られる。
    // 左に問いかけ・「最近」・入力欄、右の 7 割を候補だけに使う（2026-10-16 Aki の選択）。
    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        Row(
            modifier = Modifier.fillMaxSize().imePadding().then(peekBlur),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(modifier = Modifier.width(300.dp).fillMaxHeight()) {
                // キーボードが出て縦が足りないときは問いかけから削る。入力欄は最後まで見せる。
                Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    Text(
                        text = "次は\n何をする？",
                        color = OnInk,
                        fontSize = 22.sp,
                        lineHeight = 29.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (state.candidates.recent.isNotEmpty()) {
                    CandidateLabel("最近")
                    CandidateRows(state.candidates.recent, state.draft.name, onSelect, CANDIDATE_GRID.copy(columns = 1))
                    Spacer(modifier = Modifier.height(12.dp))
                }
                NameField(state, viewModel, keyboard)
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                CandidateTabs(state.tab, viewModel::selectTab)
                Spacer(modifier = Modifier.height(8.dp))
                CandidatePager(state, viewModel, Modifier.weight(1f).fillMaxWidth(), keyboard) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val available = maxHeight.value
                        val groupsOnly = state.candidates.copy(recent = emptyList())
                        val candidates = remember(groupsOnly, available) {
                            fitCandidateSections(groupsOnly, available, CANDIDATE_GRID_LANDSCAPE)
                        }
                        CandidateSectionsView(
                            sections = candidates,
                            selectedName = state.draft.name,
                            onSelect = onSelect,
                            spec = CANDIDATE_GRID_LANDSCAPE,
                        )
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().imePadding().then(peekBlur)) {
        Text(
            text = "次は何をする？",
            color = OnInk,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(10.dp))
        CandidateTabs(state.tab, viewModel::selectTab)
        Spacer(modifier = Modifier.height(10.dp))

        CandidatePager(state, viewModel, Modifier.weight(1f).fillMaxWidth(), keyboard) {
            // 候補を何個出すかは、この枠の高さで決める。入りきらないぶんは使用回数の少ない順に落とす。
            // スクロールしないと見えない候補は作らない。
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val available = maxHeight.value
                val candidates = remember(state.candidates, available) {
                    fitCandidateSections(state.candidates, available, CANDIDATE_GRID)
                }
                CandidateSectionsView(
                    sections = candidates,
                    selectedName = state.draft.name,
                    onSelect = onSelect,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        NameField(state, viewModel, keyboard)
    }
}

/** 候補に無い名前を打つ欄。キーボード右下の「次へ」で詳細画面へ進む。 */
@Composable
private fun NameField(state: SwitchUiState, viewModel: SwitchViewModel, keyboard: SoftwareKeyboardController?) {
    OutlinedTextField(
        value = state.draft.name,
        onValueChange = viewModel::setName,
        label = { Text("タスク名") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(
            onNext = {
                if (state.draft.name.isNotBlank()) keyboard?.hide()
                viewModel.confirmName()
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * 詳細画面。選んだ名前のタグ・ゴール・予定時間を確かめて開始する。
 * 候補を押して来たときは前回の値が埋まっているので、直すものが無ければ「開始する」だけ。
 * 入力は下に寄せて並べる。いちばん直す予定時間（3 回に 1 回は前回と違う）が開始ボタンのすぐ上に来る。
 * 上の空きには今日のタスクと予定を出す。朝に立てた予定を、次を決めるその場で思い出せるように。
 * キーボードが出ている間は予定の欄が縮み、それでも足りなければ入力がスクロールできる。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailStep(state: SwitchUiState, viewModel: SwitchViewModel) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val draft = state.draft
    val context = LocalContext.current
    var calendarPermitted by remember { mutableStateOf(context.hasCalendarPermission()) }
    val askCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        calendarPermitted = context.hasCalendarPermission()
        if (calendarPermitted) viewModel.refreshSchedule()
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        // 入力の高さを先に確保し、残りを予定に回す（Column は weight の無いほうを先に測る）。
        Column(modifier = Modifier.weight(1f)) {
        Box(contentAlignment = Alignment.BottomStart, modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = 14.dp)) {
            if (!calendarPermitted) {
                // 許可は頼まれて出すものなので、ここで押されるまで聞かない。断られてもタスクは始められる。
                SecondaryButton(
                    text = "今日の予定をここに出す",
                    onClick = {
                        askCalendar.launch(
                            arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR),
                        )
                    },
                )
            } else {
                state.schedule?.let { ScheduleView(it, modifier = Modifier.fillMaxSize()) }
            }
        }
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            Text(
                text = draft.name,
                color = OnInk,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            draft.task?.let { TaskBodyBox(it) }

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

/**
 * 候補欄。上からタグのまとまり（見出しなし。地の色と行の切れ目で見分ける）、一番下に「最近」。
 * 高さは [CANDIDATE_GRID] どおりになるように組む。候補を何個出すかの計算がそれを前提にしている。
 */
@Composable
private fun CandidateSectionsView(
    sections: CandidateSections,
    selectedName: String,
    onSelect: (TaskPreset) -> Unit,
    spec: CandidateGridSpec = CANDIDATE_GRID,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(verticalArrangement = Arrangement.spacedBy(spec.sectionGapDp.dp)) {
            sections.groups.forEach { group -> CandidateRows(group, selectedName, onSelect, spec) }
        }
        if (sections.recent.isNotEmpty()) {
            if (sections.groups.isNotEmpty()) Spacer(modifier = Modifier.height(spec.sectionGapDp.dp))
            // 余った高さはここに寄せて、「最近」を入力欄のすぐ上に置く。
            Spacer(modifier = Modifier.weight(1f))
            CandidateLabel("最近")
            CandidateRows(sections.recent, selectedName, onSelect, spec)
        }
    }
}

@Composable
private fun CandidateRows(
    items: List<TaskPreset>,
    selectedName: String,
    onSelect: (TaskPreset) -> Unit,
    spec: CandidateGridSpec = CANDIDATE_GRID,
) {
    val gap = spec.gapDp.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        items.chunked(spec.columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
                row.forEach { preset ->
                    CandidateBlock(
                        text = preset.name,
                        // 地を前回のタグの色でうっすら塗る。どれがどのタグのタスクか一目で分かる。
                        accent = preset.tag.color,
                        // 詳細画面から戻ってきたとき、さっき選んだものが分かるようにする。
                        selected = preset.name == selectedName,
                        onClick = { onSelect(preset) },
                        height = spec.blockHeightDp.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
                // 行が埋まらないとき残りが横いっぱいに伸びないよう、空きマスで幅を揃える。
                repeat(spec.columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

/** 「最近」の見出し。高さを CandidateGridSpec.labelHeightDp に固定して、計算と実際を揃える。 */
@Composable
private fun CandidateLabel(text: String) {
    Box(modifier = Modifier.height(CANDIDATE_GRID.labelHeightDp.dp)) {
        Text(text = text, color = OnInkMuted, style = MonoLabel)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = OnInkMuted,
        style = MonoLabel,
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
                    val shape = RoundedCornerShape(30.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (isSelected) tag.color else Color.Transparent)
                            .border(1.dp, if (isSelected) tag.color else OnInk, shape)
                            .clickable { onSelect(tag) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) Ink else tag.color),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tag.label,
                            color = if (isSelected) Ink else OnInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

// ---- タスクタブ（knowledge-base 04_records/日報/adr/0002） ----

/** 「タスク」「いつもの」の切り替え。開くと必ず「タスク」から。 */
@Composable
private fun CandidateTabs(selected: CandidateTab, onSelect: (CandidateTab) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(InkVariant)
            .padding(3.dp),
    ) {
        listOf(CandidateTab.TASKS to "タスク", CandidateTab.USUAL to "いつもの").forEach { (tab, label) ->
            val on = tab == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (on) OnInk else Color.Transparent)
                    .clickable { onSelect(tab) }
                    .padding(vertical = 7.dp),
            ) {
                Text(
                    text = label,
                    color = if (on) Color.Black else Color(0xFFAAAAAA),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

/**
 * タスクタブ。1 列の札。PJ ごとに 3 件まで見せ、残りは「ほか N 件」で開く。縦に収まらなければ縦に送れる。
 * 大きめの PJ 見出し（≡）を押しながら上下にドラッグすると、そのまま PJ ごと並べ替えられる（カレンダー欄は先頭固定）。
 */
@Composable
private fun TaskTabView(
    state: SwitchUiState,
    onSelect: (TaskItem) -> Unit,
    onExpand: (String) -> Unit,
    onPeek: (TaskItem) -> Unit,
    onMovePj: (String, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val styles = state.taskStyles
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scrollState = rememberScrollState()

    val calendarSections = state.taskSections.filter { it.isCalendar }
    val pjSections = state.taskSections.filterNot { it.isCalendar }

    var draggingPj by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val sectionBounds = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    val latestPjSections by rememberUpdatedState(pjSections)
    val latestOnMovePj by rememberUpdatedState(onMovePj)

    val pjGap = 12.dp
    val pjGapPx = with(density) { pjGap.toPx() }
    val headerHalfPx = with(density) { 19.dp.toPx() }

    fun computeTarget(list: List<TaskSection>, fromIdx: Int, offsetY: Float): Int {
        if (fromIdx !in list.indices) return -1
        val (fromTop, _) = sectionBounds[list[fromIdx].title] ?: return fromIdx
        val dragHeaderMid = fromTop + headerHalfPx + offsetY
        var to = fromIdx
        while (to > 0) {
            val (t, h) = sectionBounds[list[to - 1].title] ?: break
            if (dragHeaderMid < t + h * 0.5f) to-- else break
        }
        while (to < list.lastIndex) {
            val (t, h) = sectionBounds[list[to + 1].title] ?: break
            if (dragHeaderMid > t + h * 0.5f) to++ else break
        }
        return to
    }

    val fromIndex = pjSections.indexOfFirst { it.title == draggingPj }
    val toIndex = if (fromIndex < 0) -1 else computeTarget(pjSections, fromIndex, dragOffsetY)
    val draggedSpan = if (fromIndex >= 0) {
        (sectionBounds[pjSections[fromIndex].title]?.second ?: 0f) + pjGapPx
    } else {
        0f
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(pjGap),
        modifier = modifier.verticalScroll(scrollState, enabled = draggingPj == null),
    ) {
        if (state.taskSections.isEmpty()) {
            Text(
                text = "タスクがまだ読み込めていません。通信できる所で開き直すと出ます。",
                color = OnInkMuted,
                fontSize = 12.sp,
            )
        }
        calendarSections.forEach { section ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 2.dp, bottom = 5.dp)) {
                    Text(text = section.title, color = OnInkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                TaskSectionItems(
                    section = section,
                    state = state,
                    styles = styles,
                    onSelect = onSelect,
                    onExpand = onExpand,
                    onPeek = onPeek,
                )
            }
        }
        if (pjSections.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(pjGap)) {
                pjSections.forEachIndexed { index, section ->
                    key(section.title) {
                        val isDragged = index == fromIndex
                        val shift = when {
                            isDragged -> dragOffsetY
                            fromIndex < 0 -> 0f
                            fromIndex < toIndex && index in (fromIndex + 1)..toIndex -> -draggedSpan
                            fromIndex > toIndex && index in toIndex until fromIndex -> draggedSpan
                            else -> 0f
                        }
                        val animatedShift by animateFloatAsState(
                            targetValue = shift,
                            animationSpec = if (isDragged) snap() else tween(160),
                            label = "pjShift",
                        )
                        Column(
                            modifier = Modifier
                                .onGloballyPositioned { coords ->
                                    if (draggingPj == null) {
                                        sectionBounds[section.title] =
                                            coords.positionInParent().y to coords.size.height.toFloat()
                                    }
                                }
                                .zIndex(if (isDragged) 10f else 0f)
                                .graphicsLayer {
                                    translationY = animatedShift
                                    if (isDragged) {
                                        scaleX = 1.02f
                                        scaleY = 1.02f
                                        shadowElevation = 18f
                                    }
                                }
                                .then(
                                    if (isDragged) {
                                        Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color(0xEB1F1F1F))
                                            .border(1.5.dp, Color(0x29FFFFFF), RoundedCornerShape(14.dp))
                                            .padding(4.dp)
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(if (isDragged) Color(0xFF2C2C2C) else Color(0xFF1F1F1F))
                                    .padding(start = 10.dp, end = 4.dp),
                            ) {
                                // 左側（色丸・PJ名・件数）を 1 つの weight(1f) にまとめて、右端の ≡ を常に同じ位置に揃える。
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 7.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(Color(section.color)),
                                    )
                                    Spacer(modifier = Modifier.width(9.dp))
                                    Text(
                                        text = section.title,
                                        color = OnInk,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${section.items.size}",
                                        color = OnInkMuted,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                                // ドラッグ判定は右端の ≡ ボタンだけ。見出し文字に触れてスクロールしても誤って動かないようにする。
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .width(44.dp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isDragged) Color(0xFF3A3A3A) else Color(0xFF2A2A2A))
                                        .pointerInput(section.title) {
                                            detectVerticalDragGestures(
                                                onDragStart = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    draggingPj = section.title
                                                    dragOffsetY = 0f
                                                },
                                                onVerticalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragOffsetY += dragAmount
                                                },
                                                onDragEnd = {
                                                    val list = latestPjSections
                                                    val f = list.indexOfFirst { it.title == section.title }
                                                    val t = computeTarget(list, f, dragOffsetY)
                                                    draggingPj = null
                                                    dragOffsetY = 0f
                                                    if (f >= 0 && t >= 0 && t != f) {
                                                        latestOnMovePj(section.title, t - f)
                                                    }
                                                },
                                                onDragCancel = {
                                                    draggingPj = null
                                                    dragOffsetY = 0f
                                                },
                                            )
                                        },
                                ) {
                                    Text(
                                        text = "≡",
                                        color = if (isDragged) OnInk else OnInkMuted,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            TaskSectionItems(
                                section = section,
                                state = state,
                                styles = styles,
                                onSelect = onSelect,
                                onExpand = onExpand,
                                onPeek = onPeek,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskSectionItems(
    section: TaskSection,
    state: SwitchUiState,
    styles: Map<String, com.aki.tasktimer.domain.PjStyle>,
    onSelect: (TaskItem) -> Unit,
    onExpand: (String) -> Unit,
    onPeek: (TaskItem) -> Unit,
) {
    val expanded = section.isCalendar || section.title in state.expandedPjs ||
        section.items.size <= TASKS_SHOWN_PER_PJ
    val shown = if (expanded) section.items else section.items.take(TASKS_SHOWN_PER_PJ)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        shown.forEach { item ->
            TaskRow(
                item = item,
                color = Color(item.color(styles)),
                selected = state.draft.task?.id == item.id,
                onClick = { onSelect(item) },
                onLongClick = { onPeek(item) },
            )
        }
        if (!expanded) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.5.dp, InkVariant, RoundedCornerShape(12.dp))
                    .clickable { onExpand(section.title) }
                    .height(30.dp)
                    .padding(horizontal = 14.dp),
            ) {
                Text(
                    text = "ほか ${section.items.size - TASKS_SHOWN_PER_PJ} 件",
                    color = Color(0xFFCCCCCC),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Composable
private fun TaskRow(item: TaskItem, color: Color, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(shape)
            .background(color)
            .then(if (selected) Modifier.border(3.dp, OnInk, shape) else Modifier)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .padding(horizontal = 14.dp),
    ) {
        Text(
            text = item.name,
            color = Ink,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        item.due?.let {
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = it.dueLabel(), color = Ink.copy(alpha = 0.75f), fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

/** 詳細画面で、名前とタグのあいだに出すタスクの本文。 */
@Composable
private fun TaskBodyBox(task: TaskItem) {
    val foot = listOfNotNull(
        task.pj.takeIf { task.kind == TaskKind.CALENDAR },
        task.due?.dueLabel(),
        task.meta.takeIf { it.isNotBlank() },
        task.id.takeIf { task.kind == TaskKind.FILE },
    ).joinToString(" · ")
    if (task.body.isBlank() && foot.isBlank()) return
    Column(
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .heightIn(max = 170.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1F1F1F))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (task.body.isNotBlank()) {
            Text(text = task.body, color = Color(0xFFDDDDDD), fontSize = 12.5.sp, lineHeight = 20.sp)
        }
        if (foot.isNotBlank()) {
            Text(text = foot, color = OnInkMuted, fontSize = 10.5.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** 評価画面の「このタスクは完了」。 */
@Composable
private fun CompleteTaskToggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.5.dp, if (checked) Accent else InkVariant, shape)
            .clickable { onChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Accent,
                checkedThumbColor = Color.Black,
            ),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = "このタスクは完了", color = OnInk, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
    }
}


/**
 * 「タスク」「いつもの」を左右のスワイプでも切り替える。上のタブを押しても同じ所へ動く。
 * [usual] は「いつもの」のページの中身。
 */
@Composable
private fun CandidatePager(
    state: SwitchUiState,
    viewModel: SwitchViewModel,
    modifier: Modifier,
    keyboard: SoftwareKeyboardController?,
    usual: @Composable () -> Unit,
) {
    val pager = rememberPagerState(initialPage = state.tab.ordinal) { CandidateTab.entries.size }
    // タブを押したとき → ページを動かす
    LaunchedEffect(state.tab) {
        if (pager.currentPage != state.tab.ordinal) pager.animateScrollToPage(state.tab.ordinal)
    }
    // 指でめくったとき → タブを合わせる
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { viewModel.selectTab(CandidateTab.entries[it]) }
    }
    HorizontalPager(
        state = pager,
        modifier = modifier,
        verticalAlignment = Alignment.Top,
        pageSpacing = 16.dp,
    ) { page ->
        if (CandidateTab.entries[page] == CandidateTab.TASKS) {
            TaskTabView(
                state = state,
                onSelect = { task -> keyboard?.hide(); viewModel.selectTask(task) },
                onExpand = viewModel::expandPj,
                onPeek = viewModel::peek,
                onMovePj = viewModel::movePj,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            usual()
        }
    }
}

/**
 * タスクの札を長押ししたときの中身の表示。
 * カードをタップすると始める画面へ、右へスワイプするとその場で完了、外側を押すと閉じる。
 */
@Composable
private fun TaskPeekDialog(
    task: TaskItem,
    color: Color,
    onOpen: () -> Unit,
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val thresholdPx = with(density) { 72.dp.toPx() }
    val flyOutPx = with(density) { 440.dp.toPx() }
    val offsetX = remember(task.id) { Animatable(0f) }
    var flyingOut by remember(task.id) { mutableStateOf(false) }
    var wasReady by remember(task.id) { mutableStateOf(false) }

    val rawX = offsetX.value
    // 左方向には強めの抵抗をかけ、右方向だけが完了アクションであることを身体で感じられるようにする。
    val displayX = if (rawX < 0f) rawX * 0.16f else rawX
    val progress = (rawX / thresholdPx).coerceIn(0f, 1f)
    val ready = rawX >= thresholdPx
    val cardAlpha by animateFloatAsState(
        targetValue = if (flyingOut) 0f else 1f,
        animationSpec = tween(200),
        label = "peekCardAlpha",
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = 18.dp),
        ) {
            val foot = listOfNotNull(
                task.due?.dueLabel(),
                task.meta.takeIf { it.isNotBlank() },
                task.id.takeIf { task.kind == TaskKind.FILE },
            ).joinToString(" · ")

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationX = displayX
                            rotationZ = (displayX / density.density * 0.042f).coerceIn(-3f, 14f)
                            alpha = cardAlpha
                        }
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF1F1F1F))
                        .pointerInput(task.id) {
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { _, dragAmount ->
                                    if (flyingOut) return@detectHorizontalDragGestures
                                    val next = offsetX.value + dragAmount
                                    val nowReady = next >= thresholdPx
                                    if (nowReady && !wasReady) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    wasReady = nowReady
                                    scope.launch { offsetX.snapTo(next) }
                                },
                                onDragEnd = {
                                    if (flyingOut) return@detectHorizontalDragGestures
                                    if (offsetX.value >= thresholdPx) {
                                        flyingOut = true
                                        scope.launch {
                                            offsetX.animateTo(
                                                targetValue = flyOutPx,
                                                animationSpec = tween(210, easing = FastOutLinearInEasing),
                                            )
                                            onComplete()
                                        }
                                    } else {
                                        wasReady = false
                                        scope.launch {
                                            offsetX.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                            )
                                        }
                                    }
                                },
                                onDragCancel = {
                                    if (flyingOut) return@detectHorizontalDragGestures
                                    wasReady = false
                                    scope.launch {
                                        offsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMediumLow,
                                            ),
                                        )
                                    }
                                },
                            )
                        }
                        .clickable(enabled = !flyingOut, onClick = onOpen),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(color)
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
                    ) {
                        Text(text = task.pj, color = Ink.copy(alpha = 0.7f), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            text = task.name,
                            color = Ink,
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Text(
                        text = task.body.ifBlank { "本文はありません" },
                        color = Color(0xFFDDDDDD),
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                        modifier = Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                    )
                    if (foot.isNotBlank()) {
                        Text(
                            text = foot,
                            color = OnInkMuted,
                            fontSize = 10.5.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp),
                        )
                    } else {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                SwipeCompleteCapsule(
                    progress = progress,
                    ready = ready,
                    alpha = cardAlpha,
                )
            }
        }
    }
}

/** 詳細ポップアップの下に出す右スワイプ完了のカプセルゲージ（案 C）。 */
@Composable
private fun SwipeCompleteCapsule(progress: Float, ready: Boolean, alpha: Float) {
    val scale by animateFloatAsState(
        targetValue = if (ready) 1.05f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "capsuleScale",
    )
    val shape = RoundedCornerShape(999.dp)
    val contentColor = if (ready) OnAccent else OnInk.copy(alpha = 0.78f)
    Box(
        modifier = Modifier
            .width(196.dp)
            .height(36.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .clip(shape)
            .background(Color(0xEB1C1C1C))
            .border(1.5.dp, if (ready) Accent else OnInk.copy(alpha = 0.16f), shape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(if (ready) 1f else progress)
                .background(Accent.copy(alpha = if (ready) 1f else 0.26f)),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize(),
        ) {
            Canvas(modifier = Modifier.size(15.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.22f, size.height * 0.52f)
                    lineTo(size.width * 0.41f, size.height * 0.71f)
                    lineTo(size.width * 0.78f, size.height * 0.32f)
                }
                drawPath(
                    path = path,
                    color = contentColor,
                    style = Stroke(
                        width = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (ready) "DONE" else "右スワイプで完了",
                color = contentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp,
            )
        }
    }
}
