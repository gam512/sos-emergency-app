package com.example.sossafe

import android.app.Application
import com.example.sossafe.core.di.AppContainer
import com.example.sossafe.core.di.DefaultAppContainer

/**
 * Application gốc của SOS Safe, giữ singleton [AppContainer] cho toàn bộ vòng đời tiến trình
 * (bao gồm Activity, Foreground Service và FirebaseMessagingService).
 */
class SosApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
    }
}
