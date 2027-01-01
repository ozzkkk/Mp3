package com.ozzkkk.mp3topluindirici.di

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ozzkkk.mp3topluindirici.BuildConfig
import com.ozzkkk.mp3topluindirici.data.local.DataStoreLastPlaylistStore
import com.ozzkkk.mp3topluindirici.data.local.InMemoryLastPlaylistStore
import com.ozzkkk.mp3topluindirici.data.local.LastPlaylistStore
import com.ozzkkk.mp3topluindirici.data.local.Mp3Database
import com.ozzkkk.mp3topluindirici.data.local.PreferencesAudioSettingsRepository
import com.ozzkkk.mp3topluindirici.data.local.playlistDataStore
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionPipeline
import com.ozzkkk.mp3topluindirici.data.convert.LameMp3Encoder
import com.ozzkkk.mp3topluindirici.data.convert.LocalConversionImporter
import com.ozzkkk.mp3topluindirici.data.convert.MediaCodecPcmDecoder
import com.ozzkkk.mp3topluindirici.data.convert.TempFileJanitor
import com.ozzkkk.mp3topluindirici.data.download.AudioDownloader
import com.ozzkkk.mp3topluindirici.data.convert.MediaMetadataAudioReader
import com.ozzkkk.mp3topluindirici.data.download.AudioLinkProbe
import com.ozzkkk.mp3topluindirici.data.download.HttpAudioLinkProbe
import com.ozzkkk.mp3topluindirici.data.download.MediaStoreDownloadsRepository
import com.ozzkkk.mp3topluindirici.data.download.AudioFileSaver
import com.ozzkkk.mp3topluindirici.data.download.HttpAudioDownloader
import com.ozzkkk.mp3topluindirici.data.download.MediaStoreAudioSaver
import com.ozzkkk.mp3topluindirici.data.local.RoomQueueRepository
import com.ozzkkk.mp3topluindirici.data.remote.youtube.HttpYouTubeApiService
import com.ozzkkk.mp3topluindirici.data.remote.youtube.YouTubeDataApiRepository
import com.ozzkkk.mp3topluindirici.data.remote.youtube.YouTubePlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.AppPreferencesRepository
import com.ozzkkk.mp3topluindirici.data.repository.AudioSettingsRepository
import com.ozzkkk.mp3topluindirici.data.repository.DownloadsRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryAppPreferencesRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryAudioSettingsRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryPlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.data.repository.LocalAudioRepository
import com.ozzkkk.mp3topluindirici.data.repository.PlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.data.repository.StubDownloadsRepository
import com.ozzkkk.mp3topluindirici.data.repository.StubLocalAudioRepository
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase
import com.ozzkkk.mp3topluindirici.work.CacheDownloadTempFileProvider
import com.ozzkkk.mp3topluindirici.work.DirectAudioDownloadTaskExecutor
import com.ozzkkk.mp3topluindirici.work.LocalAudioQueueTaskExecutor
import com.ozzkkk.mp3topluindirici.work.LocalConversionTempFileProvider
import com.ozzkkk.mp3topluindirici.work.RoutingQueueTaskExecutor
import com.ozzkkk.mp3topluindirici.work.QueueEngine
import com.ozzkkk.mp3topluindirici.work.QueueItemRunner
import com.ozzkkk.mp3topluindirici.work.QueueTaskExecutor
import com.ozzkkk.mp3topluindirici.work.QueueWorkScheduler
import com.ozzkkk.mp3topluindirici.work.WorkManagerQueueScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import java.io.File

/** Uygulama genelinde bağımlılıkların tek giriş noktası (elle bağımlılık enjeksiyonu). */
interface AppContainer {
    val playlistRepository: PlaylistRepository
    val queueRepository: QueueRepository
    val localAudioRepository: LocalAudioRepository
    val downloadsRepository: DownloadsRepository
    val audioSettingsRepository: AudioSettingsRepository
    val appPreferencesRepository: AppPreferencesRepository
    val validatePlaylistUrl: ValidatePlaylistUrlUseCase
    val youtubePlaylistRepository: YouTubePlaylistRepository
    val lastPlaylistStore: LastPlaylistStore
    val permissionPolicy: AudioSourcePermissionPolicy
    val queueTaskExecutor: QueueTaskExecutor
    val audioDownloader: AudioDownloader
    val audioFileSaver: AudioFileSaver

    /** İndirme öncesi bağlantı bilgisi sorgusu (dosya adı, tür, boyut). */
    val audioLinkProbe: AudioLinkProbe
    val queueWorkScheduler: QueueWorkScheduler
    val queueItemRunner: QueueItemRunner
    val queueEngine: QueueEngine
    val applicationScope: CoroutineScope

    /** MP3'e dönüştürme hattı (MediaCodec → LAME/JNI). */
    val audioConversionPipeline: AudioConversionPipeline

    /** Kullanıcının seçtiği yerel dosyayı içe aktaran bileşen (Context yoksa `null`). */
    val localConversionImporter: LocalConversionImporter?

    /** Yerel dönüştürme çıktısı için geçici dosya sağlayıcısı. */
    val localConversionTempFiles: LocalConversionTempFileProvider

    /** Kullanıcının geçerli ses ayarları (dönüştürme kararı buradan okunur). */
    suspend fun currentAudioSettings(): AudioSettings

    /** Yarıda kalmış geçici indirme dosyalarını temizler (ana iş parçacığı dışında çağrılır). */
    fun cleanupStaleDownloadBuffers()
}

class DefaultAppContainer(
    context: Context? = null,
) : AppContainer {
    private val appContext: Context? = context
    override val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database by lazy { Mp3Database.create(requireNotNull(context)) }

    override val playlistRepository = InMemoryPlaylistRepository()

    /** Context verildiğinde kuyruk Room'da saklanır; yoksa bellek içi yedek kullanılır. */
    override val queueRepository: QueueRepository by lazy {
        if (context != null) {
            RoomQueueRepository(database.queueItemDao(), applicationScope)
        } else {
            InMemoryQueueRepository()
        }
    }

    override val localAudioRepository: LocalAudioRepository = StubLocalAudioRepository()

    /** İndirilenler: cihaz kitaplığından gerçek dosyalar (önizlemede boş stub). */
    override val downloadsRepository: DownloadsRepository by lazy {
        val activeContext = appContext
        if (activeContext == null) {
            StubDownloadsRepository()
        } else {
            MediaStoreDownloadsRepository(activeContext)
        }
    }
    /** Ses ayarları cihazda saklanır; böylece arka plandaki dönüştürme doğru ayarla çalışır. */
    override val audioSettingsRepository: AudioSettingsRepository by lazy {
        val activeContext = context
        if (activeContext != null) {
            PreferencesAudioSettingsRepository(activeContext)
        } else {
            InMemoryAudioSettingsRepository()
        }
    }
    override val appPreferencesRepository = InMemoryAppPreferencesRepository()
    override val validatePlaylistUrl = ValidatePlaylistUrlUseCase()

    /** API anahtarı kaynak koda yazılmaz; derleme zamanında BuildConfig'e enjekte edilir. */
    override val youtubePlaylistRepository: YouTubePlaylistRepository by lazy {
        YouTubeDataApiRepository(
            apiService = HttpYouTubeApiService(),
            apiKeyProvider = { BuildConfig.YOUTUBE_API_KEY },
        )
    }

    /** Son liste DataStore'da saklanır; Context yoksa (önizleme/test) bellek içi depo kullanılır. */
    override val lastPlaylistStore: LastPlaylistStore by lazy {
        val activeContext = context
        if (activeContext != null) {
            DataStoreLastPlaylistStore(activeContext.playlistDataStore)
        } else {
            InMemoryLastPlaylistStore()
        }
    }

    override val permissionPolicy = AudioSourcePermissionPolicy()

    override val audioDownloader: AudioDownloader by lazy { HttpAudioDownloader() }

    override val audioLinkProbe: AudioLinkProbe by lazy { HttpAudioLinkProbe() }

    override val audioFileSaver: AudioFileSaver by lazy {
        MediaStoreAudioSaver(requireNotNull(context))
    }

    /** Geçici dosyalar (indirme tamponu) uygulama önbelleğinde tutulur. */
    private val downloadTempFiles: CacheDownloadTempFileProvider by lazy {
        CacheDownloadTempFileProvider(requireNotNull(context))
    }

    /** MP3 kodlayıcı yalnızca ilk dönüştürmede yüklenir (LAME/JNI). */
    override val audioConversionPipeline: AudioConversionPipeline by lazy {
        AudioConversionPipeline(
            decoder = MediaCodecPcmDecoder(),
            encoder = LameMp3Encoder(),
            metadataReader = MediaMetadataAudioReader(),
        )
    }

    override val localConversionImporter: LocalConversionImporter? by lazy {
        appContext?.let { LocalConversionImporter(it) }
    }

    override val localConversionTempFiles: LocalConversionTempFileProvider by lazy {
        val activeContext = requireNotNull(context) { "Dönüştürme için Context gerekir." }
        object : LocalConversionTempFileProvider {
            override fun createTempFile(suggestedName: String): File {
                val directory = File(activeContext.cacheDir, CONVERSION_DIRECTORY).apply { mkdirs() }
                val safeName = suggestedName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "donusum.mp3" }
                return File(directory, safeName)
            }
        }
    }

    override suspend fun currentAudioSettings(): AudioSettings =
        audioSettingsRepository.observeSettings().value

    /** Kuyruk işlemleri sırayla çalışsın diye tek bir kilit tüm çalışanlarca paylaşılır. */
    private val queueGate = Mutex()

    /**
     * Gerçek yürütücü: yerel dosyaları okur, izinli doğrudan ses bağlantılarını indirir,
     * YouTube kaynaklarını hiç çalıştırmaz (izin politikası reddeder).
     */
    override val queueTaskExecutor: QueueTaskExecutor by lazy {
        RoutingQueueTaskExecutor(
            localExecutor = LocalAudioQueueTaskExecutor(
                permissionPolicy = permissionPolicy,
                converter = audioConversionPipeline,
                saver = audioFileSaver,
                settingsProvider = { currentAudioSettings() },
                tempFiles = localConversionTempFiles,
                importCleaner = localConversionImporter,
            ),
            directDownloadExecutor = DirectAudioDownloadTaskExecutor(
                permissionPolicy = permissionPolicy,
                downloader = audioDownloader,
                saver = audioFileSaver,
                tempFiles = downloadTempFiles,
                converter = audioConversionPipeline,
                settingsProvider = { currentAudioSettings() },
            ),
            permissionPolicy = permissionPolicy,
        )
    }

    override val queueWorkScheduler: QueueWorkScheduler by lazy {
        WorkManagerQueueScheduler(requireNotNull(context), permissionPolicy)
    }

    override val queueItemRunner: QueueItemRunner by lazy {
        QueueItemRunner(queueRepository, queueTaskExecutor, executionGate = queueGate)
    }

    override val queueEngine: QueueEngine by lazy {
        QueueEngine(queueRepository, queueWorkScheduler, permissionPolicy)
    }

    /**
     * Uygulama beklenmedik şekilde kapandığında geride kalan geçici dosyaları temizler.
     *
     * - İndirme tamponları 24 saatten eskiyse silinir ([CacheDownloadTempFileProvider.removeStaleFiles]).
     * - İçe aktarılan kaynak kopyaları: kuyrukta etkin bir işe ait **değilse** ve 1 saatten eskiyse,
     *   ayrıca 24 saatten eski olanlar her durumda silinir ([TempFileJanitor]).
     * - Dönüştürme çıktıları aynı politikayla temizlenir.
     *
     * Kullanıcının kaynak dosyaları hiçbir koşulda silinmez: yalnızca uygulamanın önbelleği taranır.
     */
    override fun cleanupStaleDownloadBuffers() {
        val activeContext = appContext ?: return
        downloadTempFiles.removeStaleFiles()

        // Kuyrukta etkin (henüz bitmemiş) işlerin kaynak yolları korunur.
        val referencedSources = queueRepository.observeItems().value
            .filter { item ->
                item.kind == QueueItemKind.LOCAL_CONVERSION &&
                    (item.isPending || item.isRunning || item.status == QueueItemStatus.PAUSED)
            }
            .mapNotNull { item -> item.sourceUrl }
            .toSet()
        localConversionImporter?.removeStaleImports(referencedSources = referencedSources)

        val now = System.currentTimeMillis()
        val conversionFiles = File(activeContext.cacheDir, CONVERSION_DIRECTORY)
            .listFiles()
            ?.filter { it.isFile }
            ?: emptyList()
        TempFileJanitor.deleteAll(TempFileJanitor.planCleanup(conversionFiles, emptySet(), now))
    }

    private companion object {
        const val CONVERSION_DIRECTORY = "conversions"
        const val CONVERSION_STALE_MILLIS = 24L * 60 * 60 * 1000
    }
}

/** Composable ekranlar için kapsayıcıdan ViewModel oluşturan yardımcı. */
@Composable
inline fun <reified VM : ViewModel> rememberAppViewModel(
    container: AppContainer,
    crossinline create: (AppContainer) -> VM,
): VM {
    val factory = remember(container) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = create(container) as T
        }
    }
    return viewModel(factory = factory)
}
