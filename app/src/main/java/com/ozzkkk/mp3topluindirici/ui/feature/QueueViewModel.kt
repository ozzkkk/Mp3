package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import kotlinx.coroutines.flow.StateFlow

class QueueViewModel(queueRepository: QueueRepository) : ViewModel() {
    val items: StateFlow<List<QueueItem>> = queueRepository.observeItems()
}
