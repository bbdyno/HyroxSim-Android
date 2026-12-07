package com.bbdyno.hyroxsim.wear

import com.bbdyno.hyroxsim.core.domain.WearSyncCodec
import com.bbdyno.hyroxsim.core.domain.WearSyncPaths
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService

class WearSyncListenerService : WearableListenerService() {
    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path == WearSyncPaths.SYNC_STATE) {
            val payload = WearSyncCodec.decodeSyncState(messageEvent.data) ?: return
            WearStateStore.saveSyncState(applicationContext, payload)
        }
    }
}
