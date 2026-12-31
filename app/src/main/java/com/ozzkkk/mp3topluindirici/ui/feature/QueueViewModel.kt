package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.model.QueueStatusFilter
import com.ozzkkk.mp3topluindirici.work.QueueWorkScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class QueueViewModel(
    private val queueRepository: QueueRepository,
    private val workScheduler: QueueWorkScheduler? = null,
) : ViewModel() {

    val items: StateFlow<List<QueueItem>> = queueRepository.observeItems()

    private val _filter = MutableStateFlow(QueueStatusFilter.ALL)
    val filter: StateFlow<QueueStatusFilter> = _filter.asStateFlow()

    val visibleItems: StateFlow<List<QueueItem>> = combine(items, _filter) { list, selectedFilter ->
        when (selectedFilter) {
            QueueStatusFilter.ALL -> list
            QueueStatusFilter.PENDING -> list.filter { it.isPending }
            QueueStatusFilter.RUNNING -> list.filter { it.status == QueueItemStatus.RUNNING }
            QueueStatusFilter.COMPLETED -> list.filter { it.status == QueueItemStatus.COMPLETED }
            QueueStatusFilter.FAILED -> list.filter { it.status == QueueItemStatus.FAILED }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val failedCount: StateFlow<Int> = combine(items, _filter) { list, _ ->
        list.count { it.status == QueueItemStatus.FAILED }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun setFilter(filter: QueueStatusFilter) {
        _filter.value = filter
    }

    fun retry(id: String) = viewModelScope.launch {
        queueRepository.retry(id)
        queueRepository.observeItems().value.firstOrNull { it.id == id }
            ?.let { workScheduler?.schedule(it) }
    }

    fun retryAllFailed() = viewModelScope.launch {
        queueRepository.observeItems().value
            .filter { it.status == QueueItemStatus.FAILED }
            .forEach { failed ->
                queueRepository.retry(failed.id)
                queueRepository.observeItems().value.firstOrNull { it.id == failed.id }
                    ?.let { workScheduler?.schedule(it) }
            }
    }

    fun delete(id: String) = viewModelScope.launch {
        workScheduler?.cancel(id)
        queueRepository.delete(id)
    }
}
