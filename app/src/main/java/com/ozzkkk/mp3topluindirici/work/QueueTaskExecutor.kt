package com.ozzkkk.mp3topluindirici.work

import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourceKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import kotlinx.coroutines.yield
import java.io.File
import java.io.IOException
import java.net.URI

/** Kuyruk işi sırasında oluşan, kullanıcıya gösterilebilir hata nedeni. */
enum class QueueErrorReason {
    PERMISSION_DENIED,
    MISSING_SOURCE,
    SOURCE_NOT_FOUND,
    NOT_AN_AUDIO_FILE,
    READ_ERROR,
}

/** Kullanıcıya Türkçe açıklama taşıyan işlem hatası. */
class QueueTaskException(
    val reason: QueueErrorReason,
    val userMessage: String,
    /** Ağ kesintisi gibi geçici hatalarda `true`: işlem otomatik olarak yeniden denenir. */
    val retryable: Boolean = false,
    cause: Throwable? = null,
) : Exception(userMessage, cause)

/** Kuyruk işleminin yürütme sözleşmesi. */
interface QueueTaskExecutor {
    suspend fun execute(item: QueueItem, onProgress: suspend (Int) -> Unit)
}

/** Yerel dosya erişimi; birim testlerinde değiştirilebilmesi için soyutlanmıştır. */
interface LocalAudioFileAccess {
    fun resolve(source: String): File?
}

class JavaLocalAudioFileAccess : LocalAudioFileAccess {

    override fun resolve(source: String): File? {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) return null
        val path = when {
            trimmed.startsWith("file://") -> runCatching { URI(trimmed).path }.getOrNull()
            // content://, http(s):// gibi uzak/URI kaynaklar bu aşamada desteklenmez.
            trimmed.contains("://") -> null
            else -> trimmed
        } ?: return null
        val file = File(path)
        return file.takeIf { it.isFile && it.canRead() }
    }
}

/**
 * Gerçek yürütücü: yalnızca **indirme izni doğrulanmış yerel ses dosyalarını** okur ve doğrular.
 *
 * - Ağdan ses indirmez, YouTube kaynaklarını işlemez (izin politikası reddeder).
 * - İlerleme yüzdesi gerçekten okunan bayt sayısına göre bildirilir; sahte/placeholder ilerleme yoktur.
 */
class LocalAudioQueueTaskExecutor(
    private val permissionPolicy: AudioSourcePermissionPolicy,
    private val fileAccess: LocalAudioFileAccess = JavaLocalAudioFileAccess(),
) : QueueTaskExecutor {

    override suspend fun execute(item: QueueItem, onProgress: suspend (Int) -> Unit) {
        val sourceKind = permissionPolicy.kindOf(item.kind, item.sourceUrl)
        val permission = permissionPolicy.permissionFor(sourceKind, item.sourceUrl)
        if (!permissionPolicy.canDownload(sourceKind, permission)) {
            throw QueueTaskException(
                reason = QueueErrorReason.PERMISSION_DENIED,
                userMessage = permissionPolicy.blockedReason(item),
            )
        }

        val source = item.sourceUrl?.takeIf { it.isNotBlank() }
            ?: throw QueueTaskException(
                reason = QueueErrorReason.MISSING_SOURCE,
                userMessage = "İşlem için kaynak dosya yolu tanımlı değil.",
            )

        val file = fileAccess.resolve(source)
            ?: throw QueueTaskException(
                reason = QueueErrorReason.SOURCE_NOT_FOUND,
                userMessage = "Kaynak dosya bulunamadı veya okunamıyor: $source",
            )

        val totalBytes = file.length()
        if (totalBytes <= 0L) {
            throw QueueTaskException(
                reason = QueueErrorReason.READ_ERROR,
                userMessage = "Kaynak dosya boş: ${file.name}",
            )
        }

        try {
            file.inputStream().use { stream ->
                val buffer = ByteArray(DEFAULT_CHUNK_SIZE)
                var readBytes = 0L
                var headerChecked = false
                var lastPercent = -1
                while (true) {
                    val count = stream.read(buffer)
                    if (count <= 0) break
                    if (!headerChecked) {
                        verifyAudioHeader(buffer, count)
                        headerChecked = true
                    }
                    readBytes += count
                    val percent = ((readBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
                    if (percent != lastPercent) {
                        lastPercent = percent
                        onProgress(percent)
                    }
                    yield()
                }
                if (!headerChecked) {
                    throw QueueTaskException(
                        reason = QueueErrorReason.READ_ERROR,
                        userMessage = "Kaynak dosya okunamadı: ${file.name}",
                    )
                }
            }
        } catch (error: QueueTaskException) {
            throw error
        } catch (error: IOException) {
            throw QueueTaskException(
                reason = QueueErrorReason.READ_ERROR,
                userMessage = "Dosya okunamadı: ${error.message ?: "giriş/çıkış hatası"}",
                cause = error,
            )
        }

        onProgress(100)
    }

    /** ID3 etiketi veya MPEG çerçeve eşleşmesi arar; farklı bir dosya ise işlemi durdurur. */
    private fun verifyAudioHeader(buffer: ByteArray, count: Int) {
        val isId3 = count >= 3 &&
            buffer[0] == 'I'.code.toByte() &&
            buffer[1] == 'D'.code.toByte() &&
            buffer[2] == '3'.code.toByte()
        val isFrameSync = count >= 2 &&
            (buffer[0].toInt() and 0xFF) == 0xFF &&
            (buffer[1].toInt() and 0xE0) == 0xE0
        if (!isId3 && !isFrameSync) {
            throw QueueTaskException(
                reason = QueueErrorReason.NOT_AN_AUDIO_FILE,
                userMessage = "Dosya MP3 olarak tanınmadı; işlem durduruldu.",
            )
        }
    }

    private companion object {
        const val DEFAULT_CHUNK_SIZE = 64 * 1024
    }
}

/**
 * Kaynak türüne göre doğru yürütücüyü seçer:
 * yerel dosya → [LocalAudioQueueTaskExecutor], izinli doğrudan ses → [DirectAudioDownloadTaskExecutor],
 * YouTube → hiç çalıştırılmaz (izin reddi).
 */
class RoutingQueueTaskExecutor(
    private val localExecutor: QueueTaskExecutor,
    private val directDownloadExecutor: QueueTaskExecutor,
    private val permissionPolicy: AudioSourcePermissionPolicy,
) : QueueTaskExecutor {

    override suspend fun execute(item: QueueItem, onProgress: suspend (Int) -> Unit) {
        when (permissionPolicy.kindOf(item.kind, item.sourceUrl)) {
            AudioSourceKind.LOCAL_FILE -> localExecutor.execute(item, onProgress)
            AudioSourceKind.PERMITTED_DIRECT -> directDownloadExecutor.execute(item, onProgress)
            AudioSourceKind.YOUTUBE -> throw QueueTaskException(
                reason = QueueErrorReason.PERMISSION_DENIED,
                userMessage = permissionPolicy.blockedReason(item),
                retryable = false,
            )
        }
    }
}
