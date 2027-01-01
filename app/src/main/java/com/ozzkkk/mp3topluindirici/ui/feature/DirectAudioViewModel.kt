package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozzkkk.mp3topluindirici.data.download.AudioLinkProbe
import com.ozzkkk.mp3topluindirici.data.download.AudioLinkProbeException
import com.ozzkkk.mp3topluindirici.data.download.AudioLinkProbeResult
import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioLink
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlError
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlValidation
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidateDirectAudioUrlUseCase
import com.ozzkkk.mp3topluindirici.work.QueueEngine
import com.ozzkkk.mp3topluindirici.work.QueueStartResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Doğrudan ses bağlantısı ekranının durumu.
 *
 * Ekranda gösterilen dosya adı, biçim ve boyut yalnızca **sunucudan okunan gerçek** bilgilerden gelir;
 * sunucu bildirmiyorsa alan `null` kalır ve arayüz "bilinmiyor" gösterir.
 */
data class DirectAudioUiState(
    val url: String = "",
    val urlError: DirectAudioUrlError? = null,
    val isChecking: Boolean = false,
    /** URL doğrulamasından geçen bağlantı (indirme için gerekli). */
    val checkedLink: DirectAudioLink? = null,
    /** Sunucudan okunan bağlantı bilgisi (boyut/tür/ad). */
    val probe: AudioLinkProbeResult? = null,
    val probeError: String? = null,
    val isEnqueuing: Boolean = false,
    /** Kuyruğa eklenen işlemin Room'daki **gerçek** durumu. */
    val item: QueueItem? = null,
    val message: String? = null,
) {
    val fileName: String?
        get() = probe?.fileName?.takeIf { it.isNotBlank() } ?: checkedLink?.suggestedFileName

    val format: AudioFileFormat?
        get() = probe?.format ?: checkedLink?.format

    val sizeBytes: Long?
        get() = probe?.sizeBytes

    /** Bağlantı doğrulandı ve işlem hâlihazırda etkin değilse indirme başlatılabilir. */
    val canDownload: Boolean
        get() = checkedLink != null && !isEnqueuing && !isItemActive

    val isItemActive: Boolean
        get() = item?.status == QueueItemStatus.PLANNED ||
            item?.status == QueueItemStatus.WAITING ||
            item?.status == QueueItemStatus.RUNNING ||
            item?.status == QueueItemStatus.PAUSED
}

/**
 * 5. aşama: izinli doğrudan ses bağlantısı ekleme ekranının görünüm modeli.
 *
 * - Bağlantı doğrulanır (`ValidateDirectAudioUrlUseCase`), ardından sunucudan **gerçek** dosya
 *   bilgisi sorgulanır ([AudioLinkProbe]) — sahte boyut/ad üretilmez.
 * - Onay verildiğinde işlem mevcut Room kuyruğuna eklenir ve 4. aşamadaki indirme motoru
 *   (WorkManager + `QueueItemRunner`) çalıştırılır; motor yeniden yazılmaz.
 * - İlerleme, Room'daki işlem satırından okunur; bu değer indirme sırasında **gerçek baytlardan**
 *   güncellenir.
 */
class DirectAudioViewModel(
    private val queueRepository: QueueRepository,
    private val probe: AudioLinkProbe,
    private val queueEngine: QueueEngine? = null,
    private val validateUrl: ValidateDirectAudioUrlUseCase = ValidateDirectAudioUrlUseCase(),
) : ViewModel() {

    private val formState = MutableStateFlow(DirectAudioUiState())
    private val activeItemId = MutableStateFlow<String?>(null)

    val uiState: StateFlow<DirectAudioUiState> = combine(
        formState,
        activeItemId,
        queueRepository.observeItems(),
    ) { form, itemId, items ->
        form.copy(item = itemId?.let { id -> items.firstOrNull { it.id == id } })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DirectAudioUiState())

    fun onUrlChanged(value: String) {
        formState.update {
            it.copy(
                url = value,
                urlError = null,
                probe = null,
                probeError = null,
                checkedLink = null,
                message = null,
            )
        }
    }

    /** Bağlantıyı doğrular ve sunucudan gerçek dosya bilgisini (ad, tür, boyut) okur. */
    fun onCheckLinkClicked() {
        val state = formState.value
        if (state.isChecking) return

        when (val result = validateUrl(state.url)) {
            is DirectAudioUrlValidation.Invalid -> {
                formState.update {
                    it.copy(
                        urlError = result.error,
                        checkedLink = null,
                        probe = null,
                        probeError = null,
                        message = null,
                    )
                }
            }
            is DirectAudioUrlValidation.Valid -> {
                formState.update {
                    it.copy(
                        isChecking = true,
                        urlError = null,
                        checkedLink = null,
                        probe = null,
                        probeError = null,
                        message = null,
                    )
                }
                viewModelScope.launch {
                    val probed = runCatching { probe.probe(result.link.url) }
                    formState.update { current ->
                        probed.fold(
                            onSuccess = { info ->
                                current.copy(isChecking = false, checkedLink = result.link, probe = info)
                            },
                            onFailure = { error ->
                                current.copy(
                                    isChecking = false,
                                    checkedLink = result.link,
                                    probe = null,
                                    probeError = probeErrorMessage(error),
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    /**
     * Onaylanan bağlantıyı Room kuyruğuna ekler ve gerçek indirmeyi başlatır.
     * Aynı bağlantı ikinci kez eklenmez (repository tekrarı engeller, ekran da bilgi verir).
     */
    fun onDownloadClicked() {
        val state = formState.value
        if (state.isEnqueuing) return
        if (state.isItemActive) {
            formState.update {
                it.copy(message = "Bu bağlantının indirmesi zaten kuyrukta. Kuyruk ekranından izleyebilirsiniz.")
            }
            return
        }
        val link = state.checkedLink
        if (link == null) {
            formState.update { it.copy(urlError = DirectAudioUrlError.EMPTY) }
            return
        }

        val displayName = state.fileName ?: link.suggestedFileName
        val now = System.currentTimeMillis()
        val queueItem = QueueItem(
            id = UUID.randomUUID().toString(),
            title = displayName,
            sourceUrl = link.url,
            kind = QueueItemKind.DIRECT_AUDIO,
            status = QueueItemStatus.PLANNED,
            progress = 0,
            createdAtMillis = now,
            updatedAtMillis = now,
        )

        viewModelScope.launch {
            formState.update { it.copy(isEnqueuing = true, message = null) }
            queueRepository.enqueue(queueItem)
            val stored = queueRepository.getById(queueItem.id)
            if (stored == null) {
                // Kuyrukta aynı URL zaten var: yeni kayıt oluşmadı (uydurma sonuç gösterilmez).
                formState.update {
                    it.copy(
                        isEnqueuing = false,
                        message = "Bu bağlantı zaten kuyrukta. Kuyruk ekranından izleyebilirsiniz.",
                    )
                }
                return@launch
            }
            activeItemId.value = queueItem.id
            val start = queueEngine?.startItems(listOf(queueItem.id))
            formState.update {
                it.copy(
                    isEnqueuing = false,
                    item = queueRepository.observeItems().value.firstOrNull { item -> item.id == queueItem.id },
                    message = "İndirme kuyruğa eklendi. " + (start?.message ?: START_HINT),
                )
            }
        }
    }

    /** Başarısız işlemi yeniden dener (aynı kimlikle, mevcut kuyruk motoru üzerinden). */
    fun onRetryClicked() {
        val itemId = activeItemId.value ?: return
        viewModelScope.launch {
            queueRepository.retry(itemId)
            val start: QueueStartResult? = queueEngine?.startItems(listOf(itemId))
            formState.update {
                it.copy(message = start?.message ?: "Yeniden deneme başlatıldı.")
            }
        }
    }

    fun onMessageShown() {
        formState.update { it.copy(message = null) }
    }

    private fun probeErrorMessage(error: Throwable): String = when (error) {
        is AudioLinkProbeException -> "Bağlantı bilgisi alınamadı: ${error.message}"
        else -> "Bağlantı bilgisi alınamadı: ${error.message ?: "bilinmeyen hata"}"
    }

    private companion object {
        const val START_HINT = "Kuyruk ekranından Başlat ile çalıştırabilirsiniz."
    }
}
