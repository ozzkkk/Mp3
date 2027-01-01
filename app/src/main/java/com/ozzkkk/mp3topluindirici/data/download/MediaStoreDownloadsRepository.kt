package com.ozzkkk.mp3topluindirici.data.download

import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import com.ozzkkk.mp3topluindirici.data.repository.DownloadsRepository
import com.ozzkkk.mp3topluindirici.domain.model.DownloadedAudio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Cihazın **gerçek** medya kitaplığından, uygulamanın Müzik klasörüne kaydettiği dosyaları okur.
 *
 * - Liste MediaStore'dan sorgulanır (`RELATIVE_PATH`/`DATA` filtresi), uydurma kayıt üretilmez.
 * - MediaStore değiştiğinde `ContentObserver` ile otomatik yenilenir; ayrıca elle [refresh] çağrılabilir.
 * - Kitaplık okunamazsa liste boş kalır ve hata günlüğe yazılır (kullanıcıya sahte içerik gösterilmez).
 */
class MediaStoreDownloadsRepository(
    context: Context,
) : DownloadsRepository {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloads = MutableStateFlow<List<DownloadedAudio>>(emptyList())

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scope.launch { runCatching { refresh() } }
        }
    }

    init {
        runCatching {
            appContext.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
        }
        scope.launch { runCatching { refresh() } }
    }

    override fun observeDownloads(): StateFlow<List<DownloadedAudio>> = downloads.asStateFlow()

    override suspend fun refresh() {
        downloads.value = queryFolder()
    }

    private suspend fun queryFolder(): List<DownloadedAudio> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection: String
        val arguments: Array<String>
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            arguments = arrayOf("%${MediaStoreAudioSaver.FOLDER_NAME}%")
        } else {
            selection = "${MediaStore.Audio.Media.DATA} LIKE ?"
            arguments = arrayOf("%/${MediaStoreAudioSaver.FOLDER_NAME}/%")
        }

        val rows = mutableListOf<MediaAudioRow>()
        runCatching {
            appContext.contentResolver.query(
                collection,
                projection,
                selection,
                arguments,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val nameIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val mimeIndex = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val sizeIndex = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val dateIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val dataIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val pathIndex = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    -1
                }
                while (cursor.moveToNext()) {
                    val id = if (idIndex >= 0) cursor.getLong(idIndex) else -1L
                    if (id < 0L) continue
                    rows += MediaAudioRow(
                        id = id,
                        displayName = nameIndex.takeIf { it >= 0 }?.let(cursor::getString),
                        mimeType = mimeIndex.takeIf { it >= 0 }?.let(cursor::getString),
                        sizeBytes = sizeIndex.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                        relativePath = pathIndex.takeIf { it >= 0 }?.let(cursor::getString),
                        dataPath = dataIndex.takeIf { it >= 0 }?.let(cursor::getString),
                        dateAddedSeconds = dateIndex.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                    )
                }
            }
        }.onFailure { error ->
            Log.w(LOG_TAG, "MediaStore indirilen listesi okunamadı", error)
        }

        rows.toDownloadedAudio(collection.toString())
    }

    private companion object {
        const val LOG_TAG = "Mp3Downloads"
    }
}
