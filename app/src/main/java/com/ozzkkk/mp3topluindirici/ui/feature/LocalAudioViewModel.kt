package com.ozzkkk.mp3topluindirici.ui.feature

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionPipeline
import com.ozzkkk.mp3topluindirici.data.convert.ImportedAudioFile
import com.ozzkkk.mp3topluindirici.data.convert.LocalConversionImporter
import com.ozzkkk.mp3topluindirici.data.repository.AudioSettingsRepository
import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.work.QueueEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Yerel dosya dönüştürme ekranının durumu. */
data class LocalAudioUiState(
    val isImporting: Boolean = false,
    val message: String? = null,
    /** Native LAME kütüphanesi bu derlemede yüklendi mi? */
    val encoderAvailable: Boolean = false,
    /** Gerçek kodlayıcı sürümü (ör. "3.100"); yüklenemediyse `null`. */
    val encoderVersion: String? = null,
    val settings: AudioSettings = AudioSettings(),
    /** Yalnızca yerel dönüştürme işleri (Room'daki gerçek kayıtlar). */
    val items: List<QueueItem> = emptyList(),
) {
    val canStart: Boolean
        get() = items.any { it.canStart } && !isImporting

    val completedCount: Int
        get() = items.count { it.status == QueueItemStatus.COMPLETED }

    val failedCount: Int
        get() = items.count { it.status == QueueItemStatus.FAILED }

    /** Seçili çıkış biçimi MP3 değilse dönüştürme yapılmaz. */
    val conversionEnabled: Boolean
        get() = settings.outputFormat == com.ozzkkk.mp3topluindirici.domain.model.AudioFormat.MP3
}

/**
 * 6. aşama: **kullanıcının kendi seçtiği** yerel ses dosyalarını MP3'e dönüştürme ekranı.
 *
 * - Dosya seçimi Storage Access Framework ile yapılır; yalnızca kullanıcının açıkça seçtiği dosyalar
 *   işlenir (ağdan indirme, YouTube veya DRM aşımı yok).
 * - İşler mevcut Room kuyruğuna `LOCAL_CONVERSION` olarak eklenir ve mevcut kuyruk motoru çalıştırır.
 * - İlerleme Room satırından okunur; değer gerçek çözülen/ kodlanan veriden güncellenir.
 */
class LocalAudioViewModel(
    private val queueRepository: QueueRepository,
    private val importer: LocalConversionImporter?,
    private val queueEngine: QueueEngine?,
    audioSettingsRepository: AudioSettingsRepository,
    conversionPipeline: AudioConversionPipeline,
) : ViewModel() {

    private val localState = MutableStateFlow(
        LocalAudioUiState(
            encoderAvailable = conversionPipeline.isEncoderAvailable,
            encoderVersion = conversionPipeline.encoderVersion,
        ),
    )

    val uiState: StateFlow<LocalAudioUiState> = combine(
        localState,
        queueRepository.observeItems(),
        audioSettingsRepository.observeSettings(),
    ) { state, items, settings ->
        state.copy(
            settings = settings,
            items = items
                .filter { it.kind == QueueItemKind.LOCAL_CONVERSION }
                .sortedByDescending { it.createdAtMillis },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, localState.value)

    /** Kullanıcının seçtiği dosyaları içe aktarır, kuyruğa ekler ve dönüştürmeyi başlatır. */
    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val activeImporter = importer
        if (activeImporter == null) {
            localState.update {
                it.copy(message = "Dosya seçimi bu sürümde kullanılamıyor (depolama erişimi yok).")
            }
            return
        }

        viewModelScope.launch {
            localState.update { it.copy(isImporting = true, message = null) }
            val imported = mutableListOf<ImportedAudioFile>()
            val failures = mutableListOf<String>()
            withContext(Dispatchers.IO) {
                uris.forEach { uri ->
                    runCatching { activeImporter.import(uri) }
                        .onSuccess { imported += it }
                        .onFailure { failures += (it.message ?: "dosya okunamadı") }
                }
            }

            if (imported.isEmpty()) {
                localState.update {
                    it.copy(
                        isImporting = false,
                        message = "Dosya içe aktarılamadı: ${failures.firstOrNull() ?: "bilinmeyen hata"}",
                    )
                }
                return@launch
            }

            val now = System.currentTimeMillis()
            val queueItems = imported.map { importedFile ->
                QueueItem(
                    id = UUID.randomUUID().toString(),
                    title = importedFile.displayName,
                    sourceUrl = importedFile.file.absolutePath,
                    kind = QueueItemKind.LOCAL_CONVERSION,
                    status = QueueItemStatus.PLANNED,
                    progress = 0,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
            }
            queueRepository.enqueueAll(queueItems)
            val start = queueEngine?.startItems(queueItems.map { it.id })

            val skipped = uris.size - imported.size
            localState.update {
                it.copy(
                    isImporting = false,
                    message = buildString {
                        append("${queueItems.size} dosya dönüştürme kuyruğuna eklendi.")
                        if (skipped > 0) append(" $skipped dosya atlandı: ${failures.first()}")
                        start?.message?.let { note -> append(" $note") }
                    },
                )
            }
        }
    }

    /** Kuyrukta bekleyen yerel dönüştürme işlerini başlatır. */
    fun onStartClicked() {
        val ids = uiState.value.items.filter { it.canStart }.map { it.id }
        if (ids.isEmpty()) {
            localState.update { it.copy(message = "Başlatılacak bekleyen dönüştürme yok.") }
            return
        }
        viewModelScope.launch {
            localState.update { it.copy(isImporting = true, message = null) }
            val start = queueEngine?.startItems(ids)
            localState.update {
                it.copy(
                    isImporting = false,
                    message = start?.message ?: "Dönüştürme başlatıldı.",
                )
            }
        }
    }

    /** Başarısız dönüştürmeyi yeniden dener. */
    fun onRetryClicked(itemId: String) {
        viewModelScope.launch {
            queueRepository.retry(itemId)
            val start = queueEngine?.startItems(listOf(itemId))
            localState.update { it.copy(message = start?.message ?: "Yeniden deneme başlatıldı.") }
        }
    }

    fun onMessageShown() {
        localState.update { it.copy(message = null) }
    }
}
