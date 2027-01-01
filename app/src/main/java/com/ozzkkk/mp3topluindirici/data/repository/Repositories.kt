package com.ozzkkk.mp3topluindirici.data.repository

import com.ozzkkk.mp3topluindirici.domain.model.AppThemeMode
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import com.ozzkkk.mp3topluindirici.domain.model.DownloadedAudio
import com.ozzkkk.mp3topluindirici.domain.model.LocalAudioFile
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistLink
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/*
 * 1. aşama sözleşmeleri: arayüz ve durum yönetimi bu arayüzler üzerinden konuşur.
 * Sonraki aşamalarda gerçek uygulamalar (DataStore, Room, MediaStore, indirme motoru,
 * FFmpeg/dönüştürücü) bu sözleşmeleri uygulayarak arayüzü değiştirmeden devreye girebilir.
 */

interface PlaylistRepository {
    fun observeDrafts(): StateFlow<List<PlaylistLink>>
    suspend fun addDraft(link: PlaylistLink)
}

interface QueueRepository {
    fun observeItems(): StateFlow<List<QueueItem>>

    /** Tek bir işlemi veritabanından okur (StateFlow anlık görüntüsüne bağlı kalmaz). */
    suspend fun getById(id: String): QueueItem?

    /**
     * İşlemi çalıştırmak üzere atomik olarak sahiplenir: yalnızca `PLANNED`, `WAITING` veya
     * `PAUSED` durumundaki satır `RUNNING` olur. Aynı işlemin iki kez başlatılmasını engeller.
     */
    suspend fun claimForRun(id: String): Boolean

    suspend fun enqueue(item: QueueItem)
    suspend fun enqueueAll(items: List<QueueItem>)
    suspend fun updateProgress(id: String, progress: Int)
    suspend fun setStatus(
        id: String,
        status: QueueItemStatus,
        progress: Int = 0,
        errorMessage: String? = null,
    )
    suspend fun retry(id: String)

    /** Geçici hatadan (ağ kesintisi vb.) sonra işlemi bekleme durumuna alır ve deneme sayacını artırır. */
    suspend fun markRetryScheduled(id: String, errorMessage: String)

    suspend fun delete(id: String)
}

interface LocalAudioRepository {
    fun observeFiles(): StateFlow<List<LocalAudioFile>>
}

interface DownloadsRepository {
    fun observeDownloads(): StateFlow<List<DownloadedAudio>>

    /** Cihaz kitaplığını yeniden okur (MediaStore sorgusu). Gerçek veri olmayan uygulamalarda no-op'tur. */
    suspend fun refresh() = Unit
}

interface AudioSettingsRepository {
    fun observeSettings(): StateFlow<AudioSettings>
    suspend fun updateSettings(transform: (AudioSettings) -> AudioSettings)
}

interface AppPreferencesRepository {
    fun observeThemeMode(): StateFlow<AppThemeMode>
    suspend fun setThemeMode(mode: AppThemeMode)
}

/** Bağlantı taslaklarını bellekte tutan geçici uygulama. */
class InMemoryPlaylistRepository : PlaylistRepository {
    private val drafts = MutableStateFlow<List<PlaylistLink>>(emptyList())
    override fun observeDrafts(): StateFlow<List<PlaylistLink>> = drafts.asStateFlow()
    override suspend fun addDraft(link: PlaylistLink) {
        drafts.update { current ->
            if (current.any { it.url == link.url }) current else current + link
        }
    }
}

/** Kuyruğu bellekte tutan uygulama (testler ve yedek kullanım için); gerçek iş yürütme yapmaz. */
class InMemoryQueueRepository : QueueRepository {
    private val items = MutableStateFlow<List<QueueItem>>(emptyList())
    override fun observeItems(): StateFlow<List<QueueItem>> = items.asStateFlow()

    override suspend fun getById(id: String): QueueItem? = items.value.firstOrNull { it.id == id }

    override suspend fun claimForRun(id: String): Boolean {
        var claimed = false
        items.update { current ->
            current.map { item ->
                val claimable = item.status == QueueItemStatus.PLANNED ||
                    item.status == QueueItemStatus.WAITING ||
                    item.status == QueueItemStatus.PAUSED
                if (item.id == id && claimable) {
                    claimed = true
                    item.copy(
                        status = QueueItemStatus.RUNNING,
                        progress = 0,
                        errorMessage = null,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                } else {
                    item
                }
            }
        }
        return claimed
    }

    override suspend fun enqueue(item: QueueItem) {
        items.update { current ->
            if (current.any { it.sourceUrl == item.sourceUrl && it.sourceUrl != null }) {
                current
            } else {
                current + item
            }
        }
    }

    override suspend fun enqueueAll(newItems: List<QueueItem>) {
        newItems.forEach { enqueue(it) }
    }

    override suspend fun updateProgress(id: String, progress: Int) {
        items.update { current ->
            current.map {
                if (it.id == id) it.copy(progress = progress.coerceIn(0, 100)) else it
            }
        }
    }

    override suspend fun setStatus(
        id: String,
        status: QueueItemStatus,
        progress: Int,
        errorMessage: String?,
    ) {
        items.update { current ->
            current.map {
                if (it.id == id) {
                    it.copy(
                        status = status,
                        progress = progress.coerceIn(0, 100),
                        errorMessage = errorMessage,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                } else {
                    it
                }
            }
        }
    }

    override suspend fun retry(id: String) {
        items.update { current ->
            current.map {
                if (it.id == id && it.status == QueueItemStatus.FAILED) {
                    it.copy(
                        status = QueueItemStatus.PLANNED,
                        progress = 0,
                        errorMessage = null,
                        retryCount = it.retryCount + 1,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                } else {
                    it
                }
            }
        }
    }

    override suspend fun markRetryScheduled(id: String, errorMessage: String) {
        items.update { current ->
            current.map { item ->
                if (item.id == id) {
                    item.copy(
                        status = QueueItemStatus.WAITING,
                        errorMessage = errorMessage,
                        retryCount = item.retryCount + 1,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                } else {
                    item
                }
            }
        }
    }

    override suspend fun delete(id: String) {
        items.update { current -> current.filterNot { it.id == id } }
    }
}

/** Yerel dosya erişimi henüz etkin değil; boş liste döndürür. */
class StubLocalAudioRepository : LocalAudioRepository {
    private val files = MutableStateFlow<List<LocalAudioFile>>(emptyList())
    override fun observeFiles(): StateFlow<List<LocalAudioFile>> = files.asStateFlow()
}

/** İndirilenler henüz etkin değil; boş liste döndürür. */
class StubDownloadsRepository : DownloadsRepository {
    private val downloads = MutableStateFlow<List<DownloadedAudio>>(emptyList())
    override fun observeDownloads(): StateFlow<List<DownloadedAudio>> = downloads.asStateFlow()
}

/** Ses tercihlerini bellekte tutan geçici uygulama; ileride DataStore'a taşınacaktır. */
class InMemoryAudioSettingsRepository : AudioSettingsRepository {
    private val settings = MutableStateFlow(AudioSettings())
    override fun observeSettings(): StateFlow<AudioSettings> = settings.asStateFlow()
    override suspend fun updateSettings(transform: (AudioSettings) -> AudioSettings) {
        settings.update(transform)
    }
}

/** Tema tercihini bellekte tutan geçici uygulama; ileride DataStore'a taşınacaktır. */
class InMemoryAppPreferencesRepository : AppPreferencesRepository {
    private val themeMode = MutableStateFlow(AppThemeMode.SYSTEM)
    override fun observeThemeMode(): StateFlow<AppThemeMode> = themeMode.asStateFlow()
    override suspend fun setThemeMode(mode: AppThemeMode) {
        themeMode.value = mode
    }
}
