package com.bbdyno.hyroxsim.sync

import android.util.Log
import com.bbdyno.hyroxsim.core.domain.WearSyncBridge
import com.bbdyno.hyroxsim.core.domain.WearSyncCodec
import com.bbdyno.hyroxsim.core.domain.WearSyncPaths
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class PhoneWearListenerService : WearableListenerService() {

    @Inject lateinit var workouts: WorkoutRepository
    @Inject lateinit var wearSync: WearSyncBridge

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            WearSyncPaths.COMPLETED_WORKOUT -> {
                val payload = WearSyncCodec.decodeCompletedWorkout(messageEvent.data)
                if (payload != null) {
                    serviceScope.launch {
                        runCatching { workouts.save(payload.workout) }
                            .onFailure { Log.w(TAG, "Failed saving Wear OS workout", it) }
                    }
                }
            }
            WearSyncPaths.REQUEST_SYNC -> {
                wearSync.pushSyncState()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    private companion object {
        const val TAG = "PhoneWearListener"
    }
}
