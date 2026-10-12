package com.bbdyno.hyroxsim.feature.racearchive

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
import com.bbdyno.hyroxsim.core.domain.race.RaceResult
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier
import com.bbdyno.hyroxsim.core.domain.subscription.PremiumFeature
import com.bbdyno.hyroxsim.core.persistence.RaceResultStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RaceArchiveViewModel @Inject constructor(
    private val store: RaceResultStore,
    private val subscription: SubscriptionRepository,
    private val scanner: RaceResultScanner,
    private val draft: RaceScanDraft,
) : ViewModel() {

    val results: StateFlow<List<RaceResult>> = store.results
    val tier: StateFlow<AccessTier> = subscription.tier

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    /** 디비전별로 가장 빠른 기록의 ID. 기록이 둘 이상인 디비전만 PB 를 표시한다. */
    fun personalBests(results: List<RaceResult>): Set<String> =
        results.groupBy { it.division }
            .filterValues { it.size > 1 }
            .mapNotNull { (_, group) -> group.minByOrNull { it.totalSeconds }?.id }
            .toSet()

    /** 기록을 하나 더 넣을 수 있으면 null, 아니면 페이월에 넘길 기능. */
    fun blockedFeatureForAdd(): PremiumFeature? =
        if (subscription.gate.canAddRaceResult(store.all().size)) null else PremiumFeature.RaceArchive

    fun blockedFeatureForScan(): PremiumFeature? =
        blockedFeatureForAdd() ?: if (subscription.gate.allows(PremiumFeature.ResultScan)) null else PremiumFeature.ResultScan

    /** 사진을 읽는다. 쓸 만한 것을 읽었으면 편집 화면으로 넘길 준비를 하고 true 를 넘긴다. */
    fun scan(context: Context, uri: Uri, onDone: (found: Boolean) -> Unit) {
        if (_scanning.value) return
        _scanning.value = true
        viewModelScope.launch {
            val parsed = runCatching { scanner.scan(context.applicationContext, uri) }.getOrNull()
            _scanning.value = false
            if (parsed == null || parsed.isEmpty) {
                onDone(false)
            } else {
                draft.put(parsed)
                onDone(true)
            }
        }
    }
}
