package com.lingren.app

import android.app.Application
import android.content.Context

class LingRenApplication : Application() {
    override fun attachBaseContext(base: Context) {
        CrashReportStore.install(base)
        super.attachBaseContext(base)
    }
}
