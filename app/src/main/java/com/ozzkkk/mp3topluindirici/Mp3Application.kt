package com.ozzkkk.mp3topluindirici

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import com.ozzkkk.mp3topluindirici.di.AppContainer
import com.ozzkkk.mp3topluindirici.di.DefaultAppContainer
import com.ozzkkk.mp3topluindirici.work.Mp3WorkerFactory

/** WorkManager ve bağımlılık kapsayıcısının uygulama genelinde başlatıldığı nokta. */
class Mp3Application : Application(), Configuration.Provider {

    val container: AppContainer by lazy { DefaultAppContainer(this) }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(Mp3WorkerFactory(container))
            .setMinimumLoggingLevel(Log.INFO)
            .build()
}
