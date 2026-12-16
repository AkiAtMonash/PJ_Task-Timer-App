package com.aki.tasktimer.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.Manifest
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aki.tasktimer.permission.PermissionKind
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aki.tasktimer.TaskTimerApp
import com.aki.tasktimer.data.calendar.loadMonthPlanEvents
import com.aki.tasktimer.data.model.CalendarEvent
import com.aki.tasktimer.data.model.Session
import com.aki.tasktimer.domain.elapsedMinutes
import com.aki.tasktimer.ui.component.DisplayNumber
import com.aki.tasktimer.ui.component.GoalRow
import com.aki.tasktimer.ui.component.PrimaryButton
import com.aki.tasktimer.ui.component.TagChip
import com.aki.tasktimer.ui.component.ratingSymbol
import com.aki.tasktimer.ui.theme.Accent
import com.aki.tasktimer.ui.theme.Ink
import com.aki.tasktimer.ui.theme.InkVariant
import com.aki.tasktimer.ui.theme.Mono
import com.aki.tasktimer.ui.theme.MonoLabel
import com.aki.tasktimer.ui.theme.OnAccent
import com.aki.tasktimer.ui.theme.OnInk
import com.aki.tasktimer.ui.theme.OnInkMuted
import com.aki.tasktimer.ui.theme.Warn
import com.aki.tasktimer.ui.theme.color
import com.aki.tasktimer.ui.util.formatElapsed
import java.time.LocalDate

/**
 * ホーム画面。進行中／未計測の 2 状態（docs/01_SPEC.md 4.1 / 4.2）。
 * ViewModel は画面スコープで生成し、バックスタックに残る限り生きる。
 */
@Composable
fun HomeScreen(
    onStart: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReward: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as TaskTimerApp
    val viewModel: HomeViewModel = viewModel { HomeViewModel(app.container.sessionRepository, app.container.paymentSummaryRepository, app.container.coinPileStore) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // 通知の許可（docs/05 2.5）。全画面の超過画面は通知の一種なので、これが無いと何も出ない。
    // 初回に 1 度だけ聞く。拒否されたらホーム上部に案内を出し、Android の設定へ誘導する。
    val permissionChecker = app.container.permissionChecker
    var notificationsDenied by remember { mutableStateOf(!permissionChecker.hasNotifications()) }
    var fullScreenDenied by remember { mutableStateOf(!permissionChecker.canUseFullScreenIntent()) }
    var overlayDenied by remember { mutableStateOf(!permissionChecker.canDrawOverlays()) }
    val blockEnabled by app.container.settingsRepository.observeBlockEnabled()
        .collectAsStateWithLifecycle(initialValue = true)
    val requestNotifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> notificationsDenied = !granted }
    LaunchedEffect(Unit) {
        if (!permissionChecker.hasNotifications()) {
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    // 設定画面から戻ったときに許可の状態を読み直す。再インストールで権限が外れても、
    // 「バイブだけ鳴って画面が出ない」で終わらないようにホームで気づけるようにする。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsDenied = !permissionChecker.hasNotifications()
                fullScreenDenied = !permissionChecker.canUseFullScreenIntent()
                overlayDenied = !permissionChecker.canDrawOverlays()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val session = uiState.runningSession
    // 横画面の計測中は右側をタグの色で上から塗る（mockups/landscape-home.html の C 案、2026-10-16 Aki の選択）。
    val poster = session != null &&
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val unopenedPacks by app.container.rewardPackStore.observeUnopened()
        .collectAsStateWithLifecycle(initialValue = 0)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            Column {
                // 設定（Notion 連携・強制力・権限）への入口。タイマー表示の邪魔にならないよう右上に小さく置く。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "設定",
                            // タグの色の上では灰色が沈むので、札の文字と同じ黒にする。
                            tint = if (poster) Ink.copy(alpha = 0.7f) else OnInkMuted,
                        )
                    }
                }
                if (notificationsDenied) {
                    PermissionWarning(
                        text = "通知が許可されていません。予定時間が来ても超過画面が出ません。タップして設定を開く",
                        onClick = {
                            context.startActivity(permissionChecker.intentFor(PermissionKind.NOTIFICATIONS))
                        },
                    )
                }
                if (fullScreenDenied) {
                    PermissionWarning(
                        text = "全画面表示が許可されていません。超過画面が他のアプリの上に出ません。タップして設定を開く",
                        onClick = {
                            context.startActivity(permissionChecker.intentFor(PermissionKind.FULL_SCREEN_INTENT))
                        },
                    )
                }
                if (overlayDenied && blockEnabled) {
                    PermissionWarning(
                        text = "画面ブロックが許可されていません。ホームに逃げられます。タップして設定を開く",
                        onClick = {
                            context.startActivity(permissionChecker.intentFor(PermissionKind.OVERLAY))
                        },
                    )
                }
            }
        },
    ) { innerPadding ->
        if (session != null && poster) {
            RunningHomeLandscape(
                session = session,
                now = uiState.now,
                onSwitch = onStart,
                contentPadding = innerPadding,
            )
        } else if (session != null) {
            val appContext = context.applicationContext
            RunningHome(
                session = session,
                now = uiState.now,
                payments = uiState.payments,
                pile = viewModel.pile,
                onSwitch = onStart,
                onSavePlans = viewModel::savePlans,
                loadMonthEvents = {
                    val today = LocalDate.now()
                    appContext.loadMonthPlanEvents(today.year, today.monthValue)
                },
                unopenedPacks = unopenedPacks,
                onOpenReward = onOpenReward,
                modifier = Modifier.padding(innerPadding),
            )
        } else {
            IdleHome(
                lastFinished = uiState.lastFinishedSession,
                onStart = onStart,
                unopenedPacks = unopenedPacks,
                onOpenReward = onOpenReward,
                modifier = Modifier.padding(innerPadding),
            )
        }
    }
}

@Composable
private fun RunningHome(
    session: Session,
    now: Long,
    payments: PaymentPanelState,
    pile: CoinPileController,
    onSwitch: () -> Unit,
    onSavePlans: (Map<Int, Int?>) -> Unit,
    loadMonthEvents: suspend () -> Map<Int, List<CalendarEvent>>,
    unopenedPacks: Int,
    onOpenReward: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val elapsed = elapsedMinutes(session.startedAt, now)
    val planned = session.totalPlannedMinutes
    val remaining = planned - elapsed
    val isOver = remaining < 0
    val kozeniShown by pile.shown.collectAsStateWithLifecycle()

    Box(modifier = modifier.fillMaxSize()) {
    // 背景：今月の小銭が硬貨とお札になって積もった山。タスクを始めた直後だけ上から降ってくる（2026-12-12 Aki）。
    CoinPileBackground(controller = pile, sessionId = session.id, summary = payments.data?.summary)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 24.dp),
    ) {
        TagChip(tag = session.tag)

        // 経過時間が主役。画面幅いっぱいの極太の数字にする。
        DisplayNumber(
            text = formatElapsed(now - session.startedAt),
            color = if (isOver) Warn else OnInk,
            modifier = Modifier.padding(top = 12.dp),
        )

        PlanStatus(planned = planned, remaining = remaining)

        ProgressBar(
            elapsed = elapsed,
            planned = planned,
            modifier = Modifier.fillMaxWidth(),
        )

        // いまのタスク。タグの色で塗りつぶした札に黒い文字で載せる。
        Column(
            modifier = Modifier
                .padding(top = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(session.tag.color)
                .padding(20.dp),
        ) {
            Text(text = "いまのタスク", color = Ink.copy(alpha = 0.7f), style = MonoLabel)
            Text(
                text = session.name,
                color = Ink,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (session.goal.isNotBlank()) {
                GoalRow(
                    goal = session.goal,
                    textColor = Ink,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // 進捗バーと終了ボタンの間の余白に、今日の決済と小銭を経過時間より控えめに出す（ADR 0003）。
        // 硬貨が降っている間は、小銭の金額が ¥0 から着地した分だけ数え上がる。
        PaymentPanel(
            state = payments,
            now = now,
            modifier = Modifier.padding(bottom = 14.dp),
            kozeniShown = kozeniShown,
            onSavePlans = onSavePlans,
            loadEvents = loadMonthEvents,
        )

        // 「中断（記録して停止）」は置かない。記録が止まっている瞬間を作らないのがこのアプリの前提で、
        // 「今のを終えて別のことを始める」は切り替えそのもの（docs/01_SPEC.md 4.1）。
        // ボタンの言葉は「終了する」（2026-09-10 Aki の希望）。押しても評価 → 次のタスクへ進むだけで、記録は止まらない。
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrimaryButton(
                text = "タスクを終了する",
                onClick = onSwitch,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            RewardPackButton(unopened = unopenedPacks, onClick = onOpenReward)
        }
    }
    }
}

/**
 * 横画面の計測中。縦が 400dp ほどしかないので縦積みをやめ、
 * 左に時間と終了ボタン、右の 4 割にタグの色で塗った札（いまのタスク）を置く。
 * 札は画面の端まで塗るため、Scaffold の余白は左右の列それぞれで受け取る。
 */
@Composable
private fun RunningHomeLandscape(
    session: Session,
    now: Long,
    onSwitch: () -> Unit,
    contentPadding: PaddingValues,
) {
    val elapsed = elapsedMinutes(session.startedAt, now)
    val planned = session.totalPlannedMinutes
    val remaining = planned - elapsed
    val isOver = remaining < 0
    val direction = LocalLayoutDirection.current
    val top = contentPadding.calculateTopPadding()
    val bottom = contentPadding.calculateBottomPadding()

    Row(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(0.62f)
                .fillMaxHeight()
                .padding(start = contentPadding.calculateStartPadding(direction), top = top, bottom = bottom)
                .padding(start = 16.dp, end = 32.dp, top = 4.dp, bottom = 16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                // 予定とバーを測った残りの高さに収まる大きさにする（DisplayNumber が高さも見る）。
                DisplayNumber(
                    text = formatElapsed(now - session.startedAt),
                    color = if (isOver) Warn else OnInk,
                    modifier = Modifier.weight(1f, fill = false),
                )
                PlanStatus(planned = planned, remaining = remaining)
                ProgressBar(elapsed = elapsed, planned = planned, modifier = Modifier.fillMaxWidth())
            }
            Spacer(modifier = Modifier.height(20.dp))
            PrimaryButton(text = "タスクを終了する", onClick = onSwitch)
        }

        Column(
            modifier = Modifier
                .weight(0.38f)
                .fillMaxHeight()
                .background(session.tag.color)
                .padding(top = top, end = contentPadding.calculateEndPadding(direction), bottom = bottom)
                .padding(horizontal = 32.dp, vertical = 16.dp),
        ) {
            Text(
                text = session.tag.label.uppercase(),
                color = Ink,
                fontSize = 13.sp,
                fontFamily = Mono,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = session.name,
                color = Ink,
                fontSize = 34.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (session.goal.isNotBlank()) {
                GoalRow(
                    goal = session.goal,
                    textColor = Ink,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            Text(
                text = "いまのタスク",
                color = Ink.copy(alpha = 0.7f),
                style = MonoLabel,
                modifier = Modifier.padding(top = 18.dp),
            )
        }
    }
}

/** 経過時間の下に添える「予定 ○分 ／ 残り ○分」。超過したら警告色で超過分を出す。 */
@Composable
private fun PlanStatus(planned: Int, remaining: Int) {
    val isOver = remaining < 0
    Text(
        text = if (isOver) {
            "予定 ${planned}分 ／ ${-remaining}分 超過"
        } else {
            "予定 ${planned}分 ／ 残り ${remaining}分"
        },
        color = if (isOver) Warn else OnInkMuted,
        style = MonoLabel,
        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
    )
}

/**
 * 進捗バー。予定内は白、超過ぶんは警告色で継ぎ足す。
 * total = max(elapsed, planned) とし、中立部分と超過部分を合計 1.0 になるよう按分する。
 */
@Composable
private fun ProgressBar(elapsed: Int, planned: Int, modifier: Modifier = Modifier) {
    val total = maxOf(elapsed, planned)
    val neutral = if (total == 0) 0f else minOf(elapsed, planned).toFloat() / total
    val over = if (total == 0) 0f else maxOf(0, elapsed - planned).toFloat() / total

    Box(
        modifier = modifier
            .height(14.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(InkVariant),
    ) {
        Row(modifier = Modifier.fillMaxHeight()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(neutral)
                    .fillMaxHeight()
                    // 超過ぶんが続くときは継ぎ目を丸めない。
                    .clip(if (over > 0f) RectangleShape else RoundedCornerShape(20.dp))
                    .background(OnInk),
            )
            if (over > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(over)
                        .fillMaxHeight()
                        .background(Warn),
                )
            }
        }
    }
}

@Composable
private fun IdleHome(
    lastFinished: Session?,
    onStart: () -> Unit,
    unopenedPacks: Int,
    onOpenReward: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = "計測していません",
            color = OnInkMuted,
            fontSize = 16.sp,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrimaryButton(
                text = "タスクを開始する",
                onClick = onStart,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            RewardPackButton(unopened = unopenedPacks, onClick = onOpenReward)
        }

        Spacer(modifier = Modifier.weight(1f))

        if (lastFinished != null) {
            LastRecordCard(lastFinished = lastFinished)
        }
    }
}

@Composable
private fun LastRecordCard(lastFinished: Session, modifier: Modifier = Modifier) {
    // observeLastFinishedSession は DONE のみ返すので endedAt/rating は必ず非 null。
    val durationMinutes = lastFinished.endedAt?.let { elapsedMinutes(lastFinished.startedAt, it) } ?: 0
    val symbol = lastFinished.rating?.let { ratingSymbol(it) } ?: ""

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "最後の記録",
            color = OnInkMuted,
            style = MonoLabel,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = lastFinished.name,
                color = OnInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${durationMinutes}分",
                color = OnInkMuted,
                fontSize = 12.sp,
                fontFamily = Mono,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = symbol,
                color = OnInk,
                fontSize = 14.sp,
                fontFamily = Mono,
            )
        }
    }
}

/** 褒美パックの画面を開くボタン。右下に置き、未開封の数を重ねて出す。 */
@Composable
private fun RewardPackButton(
    unopened: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.size(56.dp)) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(52.dp)
                .clip(CircleShape)
                .background(InkVariant)
                .border(1.dp, OnInkMuted, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "🎁", fontSize = 22.sp)
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .clip(CircleShape)
                .background(Accent)
                .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = unopened.toString(),
                color = OnAccent,
                fontSize = 10.sp,
                fontFamily = Mono,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** 権限が足りないときにホーム上部へ出す案内。タップで Android の設定へ。 */
@Composable
private fun PermissionWarning(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = Warn,
        fontSize = 12.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
