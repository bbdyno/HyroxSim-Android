package com.bbdyno.hyroxsim.core.pacedata

import android.content.Context

class PrefsPaceDataRefreshLog(context: Context) : PaceDataRefreshLog {
    private val prefs = context.applicationContext.getSharedPreferences("pace_data", Context.MODE_PRIVATE)

    override var lastSuccessEpochMs: Long
        get() = prefs.getLong("lastSuccess", 0)
        set(value) = prefs.edit().putLong("lastSuccess", value).apply()

    override var lastFailureEpochMs: Long
        get() = prefs.getLong("lastFailure", 0)
        set(value) = prefs.edit().putLong("lastFailure", value).apply()
}
