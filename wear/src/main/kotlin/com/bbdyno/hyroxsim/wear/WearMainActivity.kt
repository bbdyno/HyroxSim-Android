package com.bbdyno.hyroxsim.wear

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

class WearMainActivity : ComponentActivity() {

    private val vm: WearWorkoutViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val ui by vm.ui.collectAsState()
            WearHyroxTheme(themeId = ui.syncState.themeId) {
                when (ui.screen) {
                    WearScreenRoute.Home -> WearHomeScreen(
                        ui = ui,
                        onStartDivision = vm::startDivision,
                        onStartTemplate = vm::startTemplate,
                        onSyncNow = vm::refreshPhoneSync,
                    )
                    WearScreenRoute.Active -> WearActiveWorkoutScreen(
                        hud = ui.activeHud,
                        onTogglePause = vm::onTogglePause,
                        onNext = vm::onAdvanceSegment,
                        onFinish = vm::onFinishWorkout,
                    )
                    WearScreenRoute.Summary -> WearSummaryScreen(
                        summary = ui.summary,
                        onDone = vm::onDoneSummary,
                    )
                }
            }
        }
    }
}
