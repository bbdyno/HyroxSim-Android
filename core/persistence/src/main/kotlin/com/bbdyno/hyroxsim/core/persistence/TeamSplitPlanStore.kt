package com.bbdyno.hyroxsim.core.persistence

import android.content.Context
import com.bbdyno.hyroxsim.core.domain.team.TeamSplitPlan
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.File

/**
 * 팀 분담 계획을 대회별로 기억한다 (iOS `TeamSplitPlanStore`).
 *
 * 계획은 파트너와 합의한 내용이라 화면을 닫았다고 사라지면 쓸모가 없다. 기록이나 템플릿과
 * 달리 가민으로 보낼 일이 없어(운동 자체가 아니라 *약속* 이다) DB 가 아니라 JSON 파일 하나에
 * 둔다. 키를 대회 ID 로 나누므로 대회가 둘이면 계획도 둘이다.
 *
 * 저장 실패는 조용히 넘긴다 — 분담 계획을 저장하지 못했다고 사용자가 할 수 있는 일이 없고,
 * 화면은 메모리에 든 값으로 계속 동작한다. 결과가 궁금한 쪽은 반환값을 보면 된다.
 */
class TeamSplitPlanStore(private val directory: File) {

    constructor(context: Context) : this(context.applicationContext.filesDir)

    private val file get() = File(directory, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = MapSerializer(String.serializer(), JsonElement.serializer())

    /** 대회 ID 에 해당하는 계획. 없거나 읽을 수 없으면 null. */
    @Synchronized
    fun plan(raceTargetId: String?): TeamSplitPlan? {
        val stored = read()[storageKey(raceTargetId)] ?: return null
        // 계획 하나가 깨졌다고 다른 대회의 계획까지 버리지 않도록 하나씩 푼다.
        return runCatching { json.decodeFromJsonElement(TeamSplitPlan.serializer(), stored) }.getOrNull()
    }

    @Synchronized
    fun save(plan: TeamSplitPlan, raceTargetId: String?): Boolean = runCatching {
        val encoded = json.encodeToJsonElement(TeamSplitPlan.serializer(), plan)
        write(read() + (storageKey(raceTargetId) to encoded))
    }.getOrDefault(false)

    /** 대회를 지울 때 그 대회의 분담 계획도 함께 지우는 자리. */
    @Synchronized
    fun remove(raceTargetId: String?): Boolean {
        val stored = read()
        val key = storageKey(raceTargetId)
        return if (key in stored) write(stored - key) else true
    }

    private fun read(): Map<String, JsonElement> = runCatching {
        if (!file.exists()) emptyMap() else json.decodeFromString(serializer, file.readText())
    }.getOrDefault(emptyMap())

    private fun write(plans: Map<String, JsonElement>): Boolean = runCatching {
        // 임시 파일에 쓰고 이름을 바꾼다 — 쓰다 죽어도 저장된 계획이 깨지지 않는다.
        val tmp = File(directory, "$FILE_NAME.tmp")
        tmp.writeText(json.encodeToString(serializer, plans))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    companion object {
        private const val FILE_NAME = "team-split-plans.json"

        /** 대회 ID 별 저장 키. 대회를 고르지 않은 경우(null)를 위한 공용 슬롯도 둔다. */
        fun storageKey(raceTargetId: String?): String = "com.hyroxsim.teamSplitPlan.${raceTargetId ?: "default"}"
    }
}
