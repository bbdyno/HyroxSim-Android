package com.bbdyno.hyroxsim.wear

import android.content.Context
import android.util.Log
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.WearSyncPaths
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object WearSyncClient {
    private const val TAG = "WearSyncClient"

    suspend fun requestPhoneSync(context: Context): Boolean = runCatching {
        val nodes = Wearable.getNodeClient(context).connectedNodes.awaitResult()
        if (nodes.isEmpty()) return false
        val client = Wearable.getMessageClient(context)
        nodes.forEach { node ->
            client.sendMessage(node.id, WearSyncPaths.REQUEST_SYNC, ByteArray(0)).awaitResult()
        }
        true
    }.onFailure {
        Log.w(TAG, "requestPhoneSync failed", it)
    }.getOrDefault(false)

    suspend fun sendCompletedWorkout(context: Context, workout: CompletedWorkout): Boolean {
        val sent = runCatching {
            val nodes = Wearable.getNodeClient(context).connectedNodes.awaitResult()
            if (nodes.isEmpty()) return false
            val bytes = WearStateStore.encodeWorkoutMessage(workout)
            val client = Wearable.getMessageClient(context)
            nodes.forEach { node ->
                client.sendMessage(node.id, WearSyncPaths.COMPLETED_WORKOUT, bytes).awaitResult()
            }
            true
        }.onFailure {
            Log.w(TAG, "sendCompletedWorkout failed", it)
        }.getOrDefault(false)

        if (!sent) {
            WearStateStore.enqueuePendingWorkout(context, workout)
        }
        return sent
    }

    suspend fun flushPendingWorkouts(context: Context) {
        val pending = WearStateStore.loadPendingWorkouts(context)
        if (pending.isEmpty()) return
        val nodes = runCatching { Wearable.getNodeClient(context).connectedNodes.awaitResult() }.getOrDefault(emptyList())
        if (nodes.isEmpty()) return
        val client = Wearable.getMessageClient(context)
        for (workout in pending) {
            val bytes = WearStateStore.encodeWorkoutMessage(workout)
            val ok = runCatching {
                nodes.forEach { node ->
                    client.sendMessage(node.id, WearSyncPaths.COMPLETED_WORKOUT, bytes).awaitResult()
                }
                true
            }.getOrDefault(false)
            if (ok) WearStateStore.removePendingWorkout(context, workout.id)
        }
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
