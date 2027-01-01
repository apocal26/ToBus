package com.tobus

import android.app.Application
import com.tobus.data.diagnostics.CrashDiagnosticsStore
import com.tobus.data.realtime.ServiceMatoLiveBridge
import com.tobus.notifications.StopArrivalLiveTrackingService

class ToBusApplication : Application() {

    override fun onCreate() {
        // Install global crash handler & Android 11+ ApplicationExitInfo diagnostics before anything else runs
        CrashDiagnosticsStore.install(this)
        super.onCreate()
        // Wire background MaTO service stream without touching GttRealtimeRepository or inverting data -> notifications.
        ServiceMatoLiveBridge.readActiveServiceVehicles = { nowMillis ->
            if (StopArrivalLiveTrackingService.isServiceRunning) {
                StopArrivalLiveTrackingService.currentServiceMatoVehicles(nowMillis)
            } else {
                emptyList()
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        CrashDiagnosticsStore.recordTrimMemory(level)
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        super.onLowMemory()
        CrashDiagnosticsStore.recordLowMemory()
    }
}
