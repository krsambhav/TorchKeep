package com.captaintorch.vault

import android.app.Application
import com.captaintorch.vault.diag.ErrorLog

class TorchKeepApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Installed here, not in MainActivity, so crashes in reminders and other receivers are logged too
        ErrorLog.installCrashHandler(this)
    }
}
