package com.bbdyno.hyroxsim.core.persistence

import android.content.Context
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Single-slot on-disk checkpoint of the workout in progress. Mirrors iOS
 * `WorkoutCheckpointStore`: the active screen overwrites it periodically,
 * a clean finish clears it, and app start restores whatever is left.
 */
class WorkoutCheckpointStore(private val directory: File) {

    constructor(context: Context) : this(context.applicationContext.filesDir)

    private val file get() = File(directory, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true }

    fun save(workout: CompletedWorkout) {
        runCatching {
            // Write-then-rename so a kill mid-write can't leave a torn file.
            val tmp = File(directory, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(workout))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    fun load(): CompletedWorkout? = runCatching {
        if (!file.exists()) null else json.decodeFromString<CompletedWorkout>(file.readText())
    }.getOrNull()

    fun clear() {
        runCatching { file.delete() }
    }

    private companion object {
        const val FILE_NAME = "workout-checkpoint.json"
    }
}
