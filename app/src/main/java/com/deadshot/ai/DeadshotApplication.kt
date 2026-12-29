package com.deadshot.ai
import android.app.Application
import com.deadshot.ai.di.AppContainer
import com.deadshot.ai.core.audio.AudioIntelligenceServiceBridge
class DeadshotApplication : Application() {
    lateinit var container: AppContainer
        private set
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.connectivityMonitor.start()
        AudioIntelligenceServiceBridge.factory = container.audioSessionFactory
    }
}
