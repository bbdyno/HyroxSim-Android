package com.bbdyno.hyroxsim.core.billing

import android.content.Context
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier

/** [TierCache] 의 SharedPreferences 구현. */
class PrefsTierCache(context: Context) : TierCache {

    private val prefs = context.applicationContext.getSharedPreferences("subscription", Context.MODE_PRIVATE)

    override fun loadTier(): AccessTier? = AccessTier.fromRaw(prefs.getString(KEY_TIER, null))

    override fun saveTier(tier: AccessTier) {
        prefs.edit().putString(KEY_TIER, tier.raw).apply()
    }

    override fun loadDebugOverride(): AccessTier? = AccessTier.fromRaw(prefs.getString(KEY_DEBUG, null))

    override fun saveDebugOverride(tier: AccessTier?) {
        prefs.edit().apply { if (tier == null) remove(KEY_DEBUG) else putString(KEY_DEBUG, tier.raw) }.apply()
    }

    private companion object {
        const val KEY_TIER = "cachedTier"
        const val KEY_DEBUG = "debugTierOverride"
    }
}
