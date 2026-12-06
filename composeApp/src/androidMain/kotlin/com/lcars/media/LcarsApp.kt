package com.lcars.media

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Process-wide singletons. The sync server starts with the process, so the PC can reach the
 * phone (Wi-Fi or USB) whenever LCARS Media is open or playing in the background.
 */
class LcarsApp : Application() {
    lateinit var platform: AndroidPlatform
        private set
    lateinit var controller: AppController
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        instance = this
        platform = AndroidPlatform(this)
        controller = AppController(platform, appScope)
        controller.start()
    }

    companion object {
        lateinit var instance: LcarsApp
            private set
    }
}
