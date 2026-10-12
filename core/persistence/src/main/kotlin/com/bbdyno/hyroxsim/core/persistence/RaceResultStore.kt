package com.bbdyno.hyroxsim.core.persistence

import android.content.Context
import com.bbdyno.hyroxsim.core.domain.race.RaceResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 대회 기록 보관함. iOS `RaceResultStore` 처럼 JSON 파일 하나에 둔다 — 건수가 적고(시즌에
 * 몇 건) 통째로 읽고 쓰는 값이라 DB 스키마를 건드릴 이유가 없다.
 */
class RaceResultStore(private val directory: File) {

    constructor(context: Context) : this(context.applicationContext.filesDir)

    private val file get() = File(directory, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = ListSerializer(RaceResult.serializer())

    private val _results = MutableStateFlow(read())
    /** 대회 날짜 최신순. */
    val results: StateFlow<List<RaceResult>> = _results.asStateFlow()

    fun all(): List<RaceResult> = _results.value

    fun find(id: String): RaceResult? = _results.value.firstOrNull { it.id == id }

    /** 같은 ID 가 있으면 바꾸고 없으면 더한다. 저장에 실패하면 false — 목록은 바뀌지 않는다. */
    @Synchronized
    fun upsert(result: RaceResult): Boolean {
        val next = (_results.value.filter { it.id != result.id } + result).sortedByDescending { it.dateEpochMs }
        return write(next)
    }

    @Synchronized
    fun delete(id: String): Boolean = write(_results.value.filter { it.id != id })

    private fun read(): List<RaceResult> = runCatching {
        if (!file.exists()) emptyList()
        else json.decodeFromString(serializer, file.readText()).sortedByDescending { it.dateEpochMs }
    }.getOrDefault(emptyList())

    private fun write(results: List<RaceResult>): Boolean = runCatching {
        // 임시 파일에 쓰고 이름을 바꾼다 — 쓰다 죽어도 보관함이 깨지지 않는다.
        val tmp = File(directory, "$FILE_NAME.tmp")
        tmp.writeText(json.encodeToString(serializer, results))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
        _results.value = results
        true
    }.getOrDefault(false)

    private companion object {
        const val FILE_NAME = "race-results.json"
    }
}
