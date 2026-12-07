package com.bbdyno.hyroxsim

import android.app.Application
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
import com.bbdyno.hyroxsim.core.design.HyroxThemeStore
import com.bbdyno.hyroxsim.core.domain.WearSyncBridge
import com.bbdyno.hyroxsim.core.pacedata.PaceDataRepository
import com.bbdyno.hyroxsim.core.persistence.WorkoutCheckpointStore
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import com.bbdyno.hyroxsim.sync.GarminPairingCoordinator
import com.bbdyno.hyroxsim.sync.garmin.GarminImportService
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class HyroxApplication : Application() {

    @Inject lateinit var garminImportService: GarminImportService
    @Inject lateinit var garminPairingCoordinator: GarminPairingCoordinator
    @Inject lateinit var wearSyncBridge: WearSyncBridge
    @Inject lateinit var checkpointStore: WorkoutCheckpointStore
    @Inject lateinit var workoutRepository: WorkoutRepository
    @Inject lateinit var subscription: SubscriptionRepository
    @Inject lateinit var paceData: PaceDataRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        HyroxThemeStore.init(this)
        garminImportService.start()
        garminPairingCoordinator.start()
        wearSyncBridge.refreshStatus()
        recoverInterruptedWorkout()
        subscription.start()
        appScope.launch { paceData.refreshIfNeeded() }
    }

    private fun recoverInterruptedWorkout() {
        appScope.launch {
            val workout = checkpointStore.load() ?: return@launch
            if (workout.totalDurationMs < MIN_RECOVERABLE_MS) {
                checkpointStore.clear()
                return@launch
            }
            runCatching { workoutRepository.save(workout) }
                .onSuccess { checkpointStore.clear() }
        }
    }

    private companion object {
        const val MIN_RECOVERABLE_MS = 60_000L
    }
}
