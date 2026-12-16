package com.aki.tasktimer.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.aki.tasktimer.ui.home.HomeScreen
import com.aki.tasktimer.ui.reward.RewardPackScreen
import com.aki.tasktimer.ui.settings.SettingsScreen
import com.aki.tasktimer.ui.switch.SwitchScreen

object Routes {
    const val HOME = "home"
    const val SWITCH = "switch"
    const val SETTINGS = "settings"
    const val REWARD = "reward"
}

/**
 * 画面遷移の 1 本化（docs/02_ARCHITECTURE.md 4 章）。
 * ホーム・切り替えフロー・設定の 3 ルート。履歴は Phase 6 で追加する。
 *
 * @param openSwitchRequest 超過画面や覆いから「切り替えフローを開いて」と頼まれた回数。
 *        増えるたびに切り替え画面へ進む（すでに開いていれば何もしない）。
 * @param onSwitchFlowEntered 切り替えフローに入った。終了フロー中として超過アラートを抑える。
 * @param onSwitchFlowCancelled 次のタスクを始めずに、戻るボタンで切り替えフローを抜けた。
 */
@Composable
fun TaskTimerNavHost(
    openSwitchRequest: Int = 0,
    onSwitchFlowEntered: () -> Unit = {},
    onSwitchFlowFinished: () -> Unit = {},
    onSwitchFlowCancelled: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()

    LaunchedEffect(openSwitchRequest) {
        if (openSwitchRequest > 0 && navController.currentDestination?.route != Routes.SWITCH) {
            // 画面が描かれる前に「終了フロー中」を立てる。期限ちょうどの取りこぼしを減らす。
            onSwitchFlowEntered()
            navController.navigate(Routes.SWITCH) { launchSingleTop = true }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        modifier = modifier,
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                onStart = {
                    onSwitchFlowEntered()
                    navController.navigate(Routes.SWITCH)
                },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenReward = { navController.navigate(Routes.REWARD) },
            )
        }
        composable(Routes.REWARD) {
            RewardPackScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.SWITCH) {
            // 評価・コメントを書いている間は超過アラートを出さない。ここで「終了フロー中」を立てる。
            LaunchedEffect(Unit) { onSwitchFlowEntered() }
            SwitchScreen(
                onDone = {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                    onSwitchFlowFinished()
                },
                onCancel = {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                    onSwitchFlowCancelled()
                },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
            )
        }
    }
}
