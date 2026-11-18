package com.alertalert.ps5

import android.app.Application
import com.alertalert.ps5.engine.Monitor
import com.alertalert.ps5.service.Notifier

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        Monitor.init(this)
    }
}
