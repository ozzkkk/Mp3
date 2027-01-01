package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.model.QueueStatusFilter
import com.ozzkkk.mp3topluindirici.work.QueueEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Kuyruk durum sayaçları; doğrudan Room'daki gerçek durumlardan türetilir. */
data class QueueCounts(
    val pending: Int = 0,
    val running: Int = 0,
    val completed: Int = 0,
    val failed: Int = 0,
    val paused: Int = 0,
    val progressPercent: Int = 0,
) {
    val total: Int get() = pending + running + completed + failed + paused
    val hasStartable: Boolean get() = pending > 0 || paused > 0
    val hasActive: Boolean get() = running > 0 || pending > 0
    val hasPaused: Boolean get() = paused > 0
}

class QueueViewModel(
    private val queueRepository: QueueRepository,
    private val queueEngine: QueueEngine? = null,
) : ViewModel() {

    val items: StateFlow<List<QueueItem>> = queueRepository.observeItems()

    private val _filter = MutableStateFlow(QueueStatusFilter.ALL)
    val filter: StateFlow<QueueStatusFilter> = _filter.asStateFlow()

    /** Kullanıcıya gösterilecek bilgi/uyarı metni (snackbar). */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val visibleItems: StateFlow<List<QueueItem>> = combine(items, _filter) { list, selectedFilter ->
        when (selectedFilter) {
            QueueStatusFilter.ALL -> list
            // Bekleyen filtresi hem sıradaki hem duraklatılmış işlemleri gösterir.
            QueueStatusFilter.PENDING -> list.filter {
                it.isPending || it.status == QueueItemStatus.PAUSED
            }
            QueueStatusFilter.RUNNING -> list.filter { it.status == QueueItemStatus.RUNNING }
            QueueStatusFilter.COMPLETED -> list.filter { it.status == QueueItemStatus.COMPLETED }
            QueueStatusFilter.FAILED -> list.filter { it.status == QueueItemStatus.FAILED }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val counts: StateFlow<QueueCounts> = items
        .map { list ->
            QueueCounts(
                pending = list.count { it.isPending },
                running = list.count { it.status == QueueItemStatus.RUNNING },
                completed = list.count { it.status == QueueItemStatus.COMPLETED },
                failed = list.count { it.status == QueueItemStatus.FAILED },
                paused = list.count { it.status == QueueItemStatus.PAUSED },
                progressPercent = if (list.isEmpty()) 0 else list.sumOf { it.progress } / list.size,
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, QueueCounts())

    val failedCount: StateFlow<Int> = items
        .map { list -> list.count { it.status == QueueItemStatus.FAILED } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun setFilter(filter: QueueStatusFilter) {
        _filter.value = filter
    }

    /** Bekleyen ve duraklatılmış işlemleri WorkManager üzerinden başlatır. */
    fun onStartAll() = viewModelScope.launch {
        val engine = queueEngine
        if (engine == null) {
            _message.value = "Kuyruk motoru yapılandırılmadı."
            return@launch
        }
        _message.value = engine.startPending().message
    }

    /** Çalışan ve sıradaki işlemleri duraklatır; ilerleme korunur. */
    fun onPauseAll() = viewModelScope.launch {
        val engine = queueEngine
        if (engine == null) {
            _message.value = "Kuyruk motoru yapılandırılmadı."
            return@launch
        }
        val paused = engine.pauseRunning()
        _message.value = if (paused > 0) {
            "$paused işlem duraklatıldı. Devam et ile sürdürebilirsiniz."
        } else {
            "Duraklatılacak işlem yok."
        }
    }

    /** Duraklatılmış işlemleri yeniden başlatır. */
    fun onResumeAll() = viewModelScope.launch {
        val engine = queueEngine
        if (engine == null) {
            _message.value = "Kuyruk motoru yapılandırılmadı."
            return@launch
        }
        _message.value = engine.resumePaused().message
    }

    fun onMessageShown() {
        _message.value = null
    }

    fun retry(id: String) = viewModelScope.launch {
        queueRepository.retry(id)
        val result = queueEngine?.startItems(listOf(id))
        _message.value = result?.message
    }

    fun retryAllFailed() = viewModelScope.launch {
        val failedIds = queueRepository.observeItems().value
            .filter { it.status == QueueItemStatus.FAILED }
            .map { it.id }
        if (failedIds.isEmpty()) {
            _message.value = "Yeniden denenecek başarısız işlem yok."
            return@launch
        }
        failedIds.forEach { queueRepository.retry(it) }
        val result = queueEngine?.startItems(failedIds)
        _message.value = result?.message
    }

    fun delete(id: String) = viewModelScope.launch {
        queueEngine?.cancel(id)
        queueRepository.delete(id)
    }
}
