package com.bbdyno.hyroxsim.wear

import android.content.Context
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.WearSyncCodec
import com.bbdyno.hyroxsim.core.domain.WearSyncStatePayload
import com.bbdyno.hyroxsim.core.domain.WearWorkoutSyncPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

object WearStateStore {
    private const val PREFS = "hyrox_wear_state"
    private const val KEY_SYNC_JSON = "sync_payload"
    private const val KEY_PENDING_WORKOUTS = "pending_workouts"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _syncState = MutableStateFlow(WearSyncStatePayload())
    val syncState: StateFlow<WearSyncStatePayload> = _syncState.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_SYNC_JSON, null)
            if (raw != null) {
                WearSyncCodec.decodeSyncState(raw.encodeToByteArray())?.let {
                    _syncState.value = it
                }
            }
            loaded = true
        }
    }

    fun saveSyncState(context: Context, payload: WearSyncStatePayload) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = WearSyncCodec.encodeSyncState(payload).decodeToString()
        prefs.edit().putString(KEY_SYNC_JSON, raw).apply()
        _syncState.value = payload
        loaded = true
    }

    fun enqueuePendingWorkout(context: Context, workout: CompletedWorkout) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = loadPendingWorkouts(context).toMutableList()
        if (current.none { it.id == workout.id }) {
            current.add(workout)
        }
        val encoded = json.encodeToString(ListSerializer(CompletedWorkout.serializer()), current)
        prefs.edit().putString(KEY_PENDING_WORKOUTS, encoded).apply()
    }

    fun loadPendingWorkouts(context: Context): List<CompletedWorkout> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PENDING_WORKOUTS, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(CompletedWorkout.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    fun removePendingWorkout(context: Context, workoutId: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val remaining = loadPendingWorkouts(context).filterNot { it.id == workoutId }
        val encoded = json.encodeToString(ListSerializer(CompletedWorkout.serializer()), remaining)
        prefs.edit().putString(KEY_PENDING_WORKOUTS, encoded).apply()
    }

    fun encodeWorkoutMessage(workout: CompletedWorkout): ByteArray =
        WearSyncCodec.encodeCompletedWorkout(
            WearWorkoutSyncPayload(workout = workout, sentAtEpochMs = System.currentTimeMillis()),
        )
}
