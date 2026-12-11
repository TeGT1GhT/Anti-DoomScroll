package com.antidoom.app

import android.app.Application
import com.antidoom.app.data.AppRepository
import com.antidoom.app.feedback.SoundPlayer
import com.antidoom.app.monitor.AppMonitorService
import com.antidoom.app.notify.IntervalNotifier

class AntiDoomApp : Application() {
    lateinit var repository: AppRepository
        private set
    val sound: SoundPlayer by lazy { SoundPlayer() }

    override fun onCreate() {
        super.onCreate()
        repository = AppRepository(this)
        IntervalNotifier.createChannel(this)
        AppMonitorService.createChannel(this)
    }
}

