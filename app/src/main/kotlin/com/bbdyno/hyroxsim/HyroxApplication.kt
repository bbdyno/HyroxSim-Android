package com.bbdyno.hyroxsim

import android.app.Application
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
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
    @Inject lateinit var checkpointStore: WorkoutCheckpointStore
    @Inject lateinit var workoutRepository: WorkoutRepository
    @Inject lateinit var subscription: SubscriptionRepository
    @Inject lateinit var paceData: PaceDataRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        garminImportService.start()
        garminPairingCoordinator.start()
        recoverInterruptedWorkout()
        // 구독 상태를 확인하고 구매 변경을 듣기 시작한다.
        subscription.start()
        // 대회 기록 표가 새로 나왔는지 본다 (하루 한 번). 실패해도 쓰던 표를 계속 쓴다.
        appScope.launch { paceData.refreshIfNeeded() }
    }

    /**
     * A checkpoint still on disk at process start means the last workout
     * never reached a clean finish (crash or system kill). Keep what was
     * recorded instead of losing the session. Saving is an upsert by id,
     * and the file is only removed after the save succeeds.
     */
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
