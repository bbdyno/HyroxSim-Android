package com.bbdyno.hyroxsim.core.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object WearSyncPaths {
    const val SYNC_STATE = "/hyroxsim/sync_state"
    const val REQUEST_SYNC = "/hyroxsim/request_sync"
    const val COMPLETED_WORKOUT = "/hyroxsim/completed_workout"
}

@Serializable
data class WearGoalSummary(
    val templateId: String,
    val divisionRaw: String? = null,
    val targetTotalMs: Long,
    val targetSegmentsMs: List<Long> = emptyList(),
)

@Serializable
data class WearSyncStatePayload(
    val themeId: String = "apexVolt",
    val raceEpochDay: Long? = null,
    val raceGoalSeconds: Int? = null,
    val selectedDivisionRaw: String? = null,
    val goals: List<WearGoalSummary> = emptyList(),
    val customTemplates: List<WorkoutTemplate> = emptyList(),
    val syncedAtEpochMs: Long = 0L,
)

@Serializable
data class WearWorkoutSyncPayload(
    val workout: CompletedWorkout,
    val sentAtEpochMs: Long = 0L,
)

data class WearConnectionState(
    val connectedNodeNames: List<String> = emptyList(),
    val lastSyncedEpochMs: Long? = null,
    val isSyncing: Boolean = false,
) {
    val isConnected: Boolean get() = connectedNodeNames.isNotEmpty()
    val primaryNodeName: String? get() = connectedNodeNames.firstOrNull()
}

interface WearSyncBridge {
    val connectionState: StateFlow<WearConnectionState>
    fun refreshStatus()
    fun pushSyncState()
}

object NoOpWearSyncBridge : WearSyncBridge {
    override val connectionState: StateFlow<WearConnectionState> = MutableStateFlow(WearConnectionState())
    override fun refreshStatus() = Unit
    override fun pushSyncState() = Unit
}

object WearSyncCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeSyncState(payload: WearSyncStatePayload): ByteArray =
        json.encodeToString(WearSyncStatePayload.serializer(), payload).encodeToByteArray()

    fun decodeSyncState(bytes: ByteArray): WearSyncStatePayload? =
        runCatching {
            json.decodeFromString(WearSyncStatePayload.serializer(), bytes.decodeToString())
        }.getOrNull()

    fun encodeCompletedWorkout(payload: WearWorkoutSyncPayload): ByteArray =
        json.encodeToString(WearWorkoutSyncPayload.serializer(), payload).encodeToByteArray()

    fun decodeCompletedWorkout(bytes: ByteArray): WearWorkoutSyncPayload? =
        runCatching {
            json.decodeFromString(WearWorkoutSyncPayload.serializer(), bytes.decodeToString())
        }.getOrNull()
}
