package com.ozzkkk.mp3topluindirici

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.ozzkkk.mp3topluindirici.di.AppContainer
import com.ozzkkk.mp3topluindirici.di.DefaultAppContainer
import com.ozzkkk.mp3topluindirici.work.Mp3WorkerFactory

/** WorkManager ve bağımlılık kapsayıcısının uygulama genelinde başlatıldığı nokta. */
class Mp3Application : Application(), Configuration.Provider, ImageLoaderFactory {

    val container: AppContainer by lazy { DefaultAppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // Uygulama kapanırken yarıda kalan işlemler "Duraklatıldı" durumuna alınır; kuyruk kaybolmaz.
        container.applicationScope.launch {
            container.queueEngine.recoverInterrupted()
        }
        // Kalıcı hatalardan kalan kısmi indirme dosyaları önbellekte birikmesin.
        container.applicationScope.launch(Dispatchers.IO) {
            runCatching { container.cleanupStaleDownloadBuffers() }
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(Mp3WorkerFactory(container))
            .setMinimumLoggingLevel(Log.INFO)
            .build()

    /**
     * Uzun listelerde (200+ satır) kaydırma sırasında bellek taşmasını önleyen görsel yükleyici.
     * Bellek önbelleği RAM'in %20'siyle sınırlıdır, disk önbelleği 64 MB'dir; küçük kapak
     * görselleri tekrar indirilmez ve `respectCacheHeaders(false)` ile yeniden kullanılır.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(0.2)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(64L * 1024 * 1024)
                .build()
        }
        .crossfade(false)
        .respectCacheHeaders(false)
        .build()
}
