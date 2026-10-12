package com.bbdyno.hyroxsim.feature.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.design.HyroxLabels
import com.bbdyno.hyroxsim.core.domain.BuiltInTemplates
import com.bbdyno.hyroxsim.core.domain.PaceReference
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.TrainingSessions
import com.bbdyno.hyroxsim.core.domain.WorkoutSegment
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.persistence.repository.GoalRepository
import com.bbdyno.hyroxsim.core.persistence.repository.TemplateRepository
import com.bbdyno.hyroxsim.sync.garmin.GarminTemplateSyncService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 템플릿 상세. 저장된 템플릿 ID 나 빌트인 키(`builtin:` / `session:`)를 템플릿으로 되살리고,
 * 저장해 둔 목표가 있으면 구간 목표에 입힌다.
 *
 * `preservedRoxZones` 는 록스존을 껐다 켜도 원래 목표 시간이 사라지지 않게 들고 있는 값이다.
 */
data class TemplateDetailUiState(
    val template: WorkoutTemplate? = null,
    val goalTotalSeconds: Int? = null,
    val preservedRoxZones: List<WorkoutSegment> = emptyList(),
) {
    /** 저장된(사용자가 만든) 템플릿인가. 지울 수 있고 록스존을 바꿀 수 있다. */
    val isCustom: Boolean get() = template?.isBuiltIn == false
    val isSession: Boolean get() = template?.id?.startsWith(TrainingSessions.SESSION_PREFIX) == true
}

@HiltViewModel
class TemplateDetailViewModel @Inject constructor(
    application: Application,
    private val templates: TemplateRepository,
    private val goals: GoalRepository,
    private val garminSync: GarminTemplateSyncService,
) : AndroidViewModel(application) {

    private val _ui = MutableStateFlow(TemplateDetailUiState())
    val ui: StateFlow<TemplateDetailUiState> = _ui.asStateFlow()

    fun load(routeKey: String) {
        viewModelScope.launch {
            val base = templates.findById(routeKey)
                ?: BuiltInTemplates.resolve(routeKey) { HyroxLabels.sessionName(getApplication(), it) }
                ?: return@launch
            val goal = goals.find(base.id)
            val targets = goal?.targetSegmentsMs?.map { (it / 1000).toInt() }?.takeIf { it.size == base.segments.size }
                // 디비전 프리셋은 목표를 정하기 전에도 기준 기록으로 채워 보여 준다.
                ?: if (base.id.startsWith(WorkoutTemplate.BUILTIN_PREFIX)) PaceReference.defaultTargetSegmentsSeconds(base) else null
            val template = targets?.let(base::withTargets) ?: base
            _ui.value = TemplateDetailUiState(
                template = template,
                goalTotalSeconds = goal?.targetTotalMs?.div(1000)?.toInt(),
                preservedRoxZones = template.segments.filter { it.type == SegmentType.RoxZone },
            )
        }
    }

    /** 록스존 켜기/끄기. 저장된 템플릿만 바꾼다 — 구간 수가 달라지므로 저장해 둔 목표는 지운다. */
    fun onRoxZoneToggled(enabled: Boolean) {
        val state = _ui.value
        val template = state.template ?: return
        if (template.isBuiltIn) return

        val logical = template.segments.filter { it.type != SegmentType.RoxZone }
        val newSegments = WorkoutTemplate.materialize(
            logicalSegments = logical,
            usesRoxZone = enabled,
            preservedRoxZones = if (enabled) state.preservedRoxZones else emptyList(),
        )
        val updated = template.copy(segments = newSegments, usesRoxZone = enabled)
        _ui.value = state.copy(
            template = updated,
            goalTotalSeconds = null,
            preservedRoxZones = if (enabled) state.preservedRoxZones
            else template.segments.filter { it.type == SegmentType.RoxZone }.ifEmpty { state.preservedRoxZones },
        )
        viewModelScope.launch {
            runCatching {
                templates.save(updated)
                goals.delete(updated.id)
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val template = _ui.value.template ?: return
        if (template.isBuiltIn) return
        viewModelScope.launch {
            runCatching {
                templates.delete(template.id)
                goals.delete(template.id)
                garminSync.delete(template.id)
            }
            onDeleted()
        }
    }
}
