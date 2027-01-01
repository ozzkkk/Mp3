package com.ozzkkk.mp3topluindirici.work

import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionException
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionPipeline
import com.ozzkkk.mp3topluindirici.data.convert.LocalTempFileCleaner
import com.ozzkkk.mp3topluindirici.data.convert.OutputFileName
import com.ozzkkk.mp3topluindirici.data.download.AudioFileSaver
import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourceKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.domain.usecase.mp3ConversionTarget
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

    /** MP3 kodlama/dönüştürme başarısız (bozuk kaynak, kodek yok, yazma hatası…). */
    CONVERSION_FAILED,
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
 * Gerçek yürütücü: yalnızca **indirme izni doğrulanmış yerel ses dosyalarını** işler.
 *
 * - `LOCAL_CONVERSION` işleri ve dönüştürme hattı verilmişse dosya **gerçekten MP3'e dönüştürülür**
 *   ([AudioConversionPipeline]) ve MediaStore üzerinden Müzik klasörüne kaydedilir.
 * - Dönüştürme yapılandırılmamışsa dosya yalnızca okunup doğrulanır (5. aşama davranışı).
 * - Ağdan ses indirmez, YouTube kaynaklarını işlemez (izin politikası reddeder).
 * - İlerleme gerçek veriden bildirilir: okunan bayt veya çözülen ses süresi. Sahte ilerleme yoktur.
 */
class LocalAudioQueueTaskExecutor(
    private val permissionPolicy: AudioSourcePermissionPolicy,
    private val fileAccess: LocalAudioFileAccess = JavaLocalAudioFileAccess(),
    /** MP3 dönüştürme hattı; `null` ise yerel dosya yalnızca doğrulanır. */
    private val converter: AudioConversionPipeline? = null,
    /** Dönüştürülen dosyayı kitaplığa yazan bileşen. */
    private val saver: AudioFileSaver? = null,
    /** Kullanıcı ayarları (çıkış biçimi/kalite). */
    private val settingsProvider: (suspend () -> AudioSettings)? = null,
    /** Dönüştürme çıktısı için geçici dosya sağlayıcısı. */
    private val tempFiles: LocalConversionTempFileProvider? = null,
    /**
     * İçe aktarılmış geçici kaynak kopyasını temizleyen bileşen. Kullanıcının kaynak dosyasına
     * asla dokunmaz (yalnızca uygulama önbelleğindeki kopyaları siler).
     */
    private val importCleaner: LocalTempFileCleaner? = null,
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

        val conversion = prepareConversion(item, file)
        if (conversion != null) {
            convertAndSave(item, file, conversion, onProgress)
            return
        }

        try {
            streamVerifyMp3(file, totalBytes, onProgress)
            onProgress(100)
        } finally {
            // İş bitti: geçici kaynak kopyası artık gerekmiyor (kullanıcı dosyası korunur).
            importCleaner?.deleteImportedCopy(file)
        }
    }

    /** Dönüştürme yapılabilecek mi? Yapılamıyorsa `null` döner (yalnızca doğrulama yapılır). */
    private suspend fun prepareConversion(item: QueueItem, file: File): ConversionPlan? {
        val pipeline = converter ?: return null
        val fileSaver = saver ?: return null
        val provider = settingsProvider ?: return null
        val temp = tempFiles ?: return null
        if (item.kind != QueueItemKind.LOCAL_CONVERSION) return null

        val settings = provider()
        val target = settings.mp3ConversionTarget() ?: return null
        val inputFormat = detectFormat(file) ?: throw QueueTaskException(
            reason = QueueErrorReason.NOT_AN_AUDIO_FILE,
            userMessage = "Dosya ses dosyası olarak tanınmadı (MP3, M4A, WAV veya OGG bekleniyordu).",
        )
        if (inputFormat == AudioFileFormat.MP3) {
            // Kaynak zaten MP3: yeniden kodlama kalite kaybı yaratır, dönüştürme yapılmaz.
            return null
        }
        return ConversionPlan(
            settings = settings,
            target = target,
            inputFormat = inputFormat,
            pipeline = pipeline,
            saver = fileSaver,
            tempFiles = temp,
        )
    }

    private suspend fun convertAndSave(
        item: QueueItem,
        file: File,
        plan: ConversionPlan,
        onProgress: suspend (Int) -> Unit,
    ) {
        val tempFile = plan.tempFiles.createTempFile("${item.id}.converted.mp3")
        try {
            val result = try {
                plan.pipeline.convert(file, tempFile, plan.settings) { progress -> onProgress(progress) }
            } catch (error: AudioConversionException) {
                throw QueueTaskException(
                    reason = QueueErrorReason.CONVERSION_FAILED,
                    userMessage = error.message ?: "MP3 dönüştürme başarısız oldu.",
                    retryable = false,
                    cause = error,
                )
            }
            // Kaynak adı korunur; yalnızca uzantı MP3 olur. Çakışmada üzerine yazılmaz,
            // güvenli numaralandırma saver (MediaStore) katmanında uygulanır.
            val (baseName, _) = OutputFileName.baseAndExtension(file.name)
            plan.saver.save(
                sourceFile = result.file,
                displayName = "${baseName.ifBlank { "ses" }}.${AudioFileFormat.MP3.extension}",
                mimeType = AudioFileFormat.MP3.mimeType,
            )
            onProgress(100)
        } finally {
            // Dönüştürme çıktısı her durumda geçicidir.
            runCatching { tempFile.delete() }
            // Geçici kaynak kopyası: başarı, iptal veya hata — her durumda silinir.
            // (Yeniden deneme gerekirse dosya yeniden seçilir.) Kullanıcının kaynak dosyası silinmez;
            // temizleyici yalnızca uygulama önbelleğindeki kopyalara dokunur.
            importCleaner?.deleteImportedCopy(file)
        }
    }

    /** 5. aşama davranışı: dosyayı okuyup gerçekten MP3 olduğunu doğrular. */
    private suspend fun streamVerifyMp3(
        file: File,
        totalBytes: Long,
        onProgress: suspend (Int) -> Unit,
    ) {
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
    }

    /** Dosyanın gerçek biçimini ilk baytlardan okur. */
    private fun detectFormat(file: File): AudioFileFormat? {
        val header = ByteArray(HEADER_SIZE)
        val read = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        if (read < 4) return null
        return AudioFileFormat.fromMagicBytes(header, read) ?: AudioFileFormat.fromUrl(file.name)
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

    /** Dönüştürme için gereken bağımlılıklar (yalnızca doğrulama yapılacaksa `null`). */
    private data class ConversionPlan(
        val settings: AudioSettings,
        val target: com.ozzkkk.mp3topluindirici.domain.usecase.Mp3ConversionTarget,
        val inputFormat: AudioFileFormat,
        val pipeline: AudioConversionPipeline,
        val saver: AudioFileSaver,
        val tempFiles: LocalConversionTempFileProvider,
    )

    private companion object {
        const val DEFAULT_CHUNK_SIZE = 64 * 1024
        const val HEADER_SIZE = 16
    }
}

/** Yerel dönüştürme çıktısı için geçici dosya üretimi. */
interface LocalConversionTempFileProvider {
    fun createTempFile(suggestedName: String): File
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
