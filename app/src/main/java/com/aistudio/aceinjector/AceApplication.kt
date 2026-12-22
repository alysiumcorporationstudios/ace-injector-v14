package com.aistudio.aceinjector

import android.app.Application
import com.aistudio.aceinjector.service.NotificationHelper

class AceApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
    }
}
