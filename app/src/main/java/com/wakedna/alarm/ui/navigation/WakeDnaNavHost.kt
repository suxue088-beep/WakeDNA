package com.wakedna.alarm.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wakedna.alarm.WakeDnaApp
import com.wakedna.alarm.ui.editor.AlarmEditorScreen
import com.wakedna.alarm.ui.game2048.BedtimeSleepScreen
import com.wakedna.alarm.ui.home.HomeScreen
import com.wakedna.alarm.ui.settings.PermissionCheckScreen
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val EDITOR = "editor/{alarmId}"
    const val BEDTIME = "bedtime"
    const val PERMISSIONS = "permissions"

    fun editorRoute(alarmId: Long?): String = "editor/${alarmId ?: -1L}"
}

@Composable
fun WakeDnaNavHost() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val app = context.applicationContext as WakeDnaApp
    val settings by app.alarmRepository.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    NavHost(
        navController = navController,
        startDestination = Routes.HOME
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                onCreateAlarm = { navController.navigate(Routes.editorRoute(null)) },
                onEditAlarm = { id -> navController.navigate(Routes.editorRoute(id)) },
                onOpenBedtimeSleep = { navController.navigate(Routes.BEDTIME) },
                onOpenPermissions = { navController.navigate(Routes.PERMISSIONS) }
            )
        }

        composable(
            route = Routes.EDITOR,
            arguments = listOf(
                navArgument("alarmId") {
                    type = NavType.LongType
                    defaultValue = -1L
                }
            )
        ) { backStackEntry ->
            val rawId = backStackEntry.arguments?.getLong("alarmId") ?: -1L
            AlarmEditorScreen(
                alarmId = rawId.takeIf { it > 0L },
                onSaved = { navController.popBackStack() },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.BEDTIME) {
            BedtimeSleepScreen(
                initialMinutes = settings.bedtimeDefaultMinutes,
                onMinutesChanged = { mins ->
                    scope.launch {
                        app.alarmRepository.updateSettings { it.copy(bedtimeDefaultMinutes = mins) }
                    }
                },
                onExit = { navController.popBackStack() }
            )
        }

        composable(Routes.PERMISSIONS) {
            PermissionCheckScreen(
                onBack = { navController.popBackStack() }
            )
        }
    }
}
