package com.deadshot.ai
import android.app.Application
import com.deadshot.ai.di.AppContainer
class DeadshotApplication : Application() {
    lateinit var container: AppContainer
        private set
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.connectivityMonitor.start()
    }
}
