package com.tobus

import android.app.Application
import com.tobus.data.diagnostics.CrashDiagnosticsStore

class ToBusApplication : Application() {

    override fun onCreate() {
        // Install global crash handler & Android 11+ ApplicationExitInfo diagnostics before anything else runs
        CrashDiagnosticsStore.install(this)
        super.onCreate()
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
