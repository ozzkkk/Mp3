package com.ozzkkk.mp3topluindirici.work

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.WorkerFactory
import com.ozzkkk.mp3topluindirici.di.AppContainer

/** WorkManager çalışanlarına uygulama bağımlılık kapsayıcısını enjekte eder. */
class Mp3WorkerFactory(
    private val container: AppContainer,
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        QueueWorker::class.java.name -> QueueWorker(appContext, workerParameters, container.queueItemRunner)
        else -> null
    }
}
