package com.isscdev.aerocam

import android.app.Application
import com.isscdev.aerocam.diagnostics.CrashLog

class AeroCamApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
    }
}
