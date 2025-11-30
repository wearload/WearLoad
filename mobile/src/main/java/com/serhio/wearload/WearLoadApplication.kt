package com.serhio.wearload

import android.app.Application

class WearLoadApplication : Application() {

    val logViewModel: LogViewModel by lazy {
        LogViewModel()
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: WearLoadApplication
            private set
    }
}
