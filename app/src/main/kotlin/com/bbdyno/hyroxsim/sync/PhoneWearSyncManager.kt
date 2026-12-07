package com.bbdyno.hyroxsim.sync

import android.content.Context
import android.util.Log
import com.bbdyno.hyroxsim.core.design.HyroxThemeStore
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.WearConnectionState
import com.bbdyno.hyroxsim.core.domain.WearGoalSummary
import com.bbdyno.hyroxsim.core.domain.WearSyncBridge
import com.bbdyno.hyroxsim.core.domain.WearSyncCodec
import com.bbdyno.hyroxsim.core.domain.WearSyncPaths
import com.bbdyno.hyroxsim.core.domain.WearSyncStatePayload
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.persistence.ProfileStore
import com.bbdyno.hyroxsim.core.persistence.repository.GoalRepository
import com.bbdyno.hyroxsim.core.persistence.repository.TemplateRepository
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class PhoneWearSyncManager(
    private val context: Context,
    private val templateRepo: TemplateRepository,
    private val goalRepo: GoalRepository,
    private val profileStore: ProfileStore,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
) : WearSyncBridge {

    private val _connectionState = MutableStateFlow(WearConnectionState())
    override val connectionState: StateFlow<WearConnectionState> = _connectionState.asStateFlow()

    override fun refreshStatus() {
        scope.launch {
            val nodes = runCatching {
                Wearable.getNodeClient(context).connectedNodes.awaitResult()
            }.getOrDefault(emptyList())
            _connectionState.update { state ->
                state.copy(connectedNodeNames = nodes.map { it.displayName })
            }
        }
    }

    override fun pushSyncState() {
        scope.launch {
            _connectionState.update { it.copy(isSyncing = true) }
            runCatching {
                val nodes = Wearable.getNodeClient(context).connectedNodes.awaitResult()
                _connectionState.update { it.copy(connectedNodeNames = nodes.map { n -> n.displayName }) }
                if (nodes.isEmpty()) return@runCatching

                val customTemplates = templateRepo.observeAll().first().filter { !it.isBuiltIn }
                val goalSummaries = buildList {
                    HyroxDivision.entries.forEach { div ->
                        val id = WorkoutTemplate.builtInId(div)
                        val g = goalRepo.find(id)
                        if (g != null) {
                            add(
                                WearGoalSummary(
                                    templateId = id,
                                    divisionRaw = div.raw,
                                    targetTotalMs = g.targetTotalMs,
                                    targetSegmentsMs = g.targetSegmentsMs ?: emptyList(),
                                ),
                            )
                        }
                    }
                    customTemplates.forEach { tpl ->
                        val g = goalRepo.find(tpl.id)
                        if (g != null) {
                            add(
                                WearGoalSummary(
                                    templateId = tpl.id,
                                    divisionRaw = tpl.division?.raw,
                                    targetTotalMs = g.targetTotalMs,
                                    targetSegmentsMs = g.targetSegmentsMs ?: emptyList(),
                                ),
                            )
                        }
                    }
                }

                val racePlan = profileStore.racePlan.value
                val payload = WearSyncStatePayload(
                    themeId = HyroxThemeStore.currentTheme.id,
                    raceEpochDay = racePlan?.raceEpochDay,
                    raceGoalSeconds = racePlan?.goalSeconds,
                    selectedDivisionRaw = profileStore.lastDivision?.raw,
                    goals = goalSummaries,
                    customTemplates = customTemplates,
                    syncedAtEpochMs = System.currentTimeMillis(),
                )
                val bytes = WearSyncCodec.encodeSyncState(payload)
                val messageClient = Wearable.getMessageClient(context)
                nodes.forEach { node ->
                    runCatching {
                        messageClient.sendMessage(node.id, WearSyncPaths.SYNC_STATE, bytes).awaitResult()
                    }.onFailure { err ->
                        Log.w(TAG, "Failed to send sync state to ${node.displayName}", err)
                    }
                }
                _connectionState.update { it.copy(lastSyncedEpochMs = System.currentTimeMillis()) }
            }.onFailure { err ->
                Log.w(TAG, "Wear sync failed", err)
            }
            _connectionState.update { it.copy(isSyncing = false) }
        }
    }

    private companion object {
        const val TAG = "PhoneWearSync"
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { exc ->
        if (cont.isActive) cont.resumeWithException(exc)
    }
    addOnCanceledListener {
        if (cont.isActive) cont.cancel()
    }
}
