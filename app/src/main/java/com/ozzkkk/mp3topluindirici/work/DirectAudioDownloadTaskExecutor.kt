package com.ozzkkk.mp3topluindirici.work

import android.content.Context
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionException
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionPipeline
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionResult
import com.ozzkkk.mp3topluindirici.data.download.AudioDownloadException
import com.ozzkkk.mp3topluindirici.data.download.AudioDownloader
import com.ozzkkk.mp3topluindirici.data.download.AudioFileSaver
import com.ozzkkk.mp3topluindirici.data.download.AudioSaveException
import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourceKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlValidation
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidateDirectAudioUrlUseCase
import com.ozzkkk.mp3topluindirici.domain.usecase.mp3ConversionTarget
import java.io.File

/** İndirme için geçici dosya üretimi (test edilebilirlik için soyutlanmıştır). */
interface DownloadTempFileProvider {
    fun createTempFile(suggestedName: String): File
}

/** Uygulama önbelleğinde geçici indirme dosyası oluşturur. */
class CacheDownloadTempFileProvider(
    private val context: Context,
) : DownloadTempFileProvider {

    override fun createTempFile(suggestedName: String): File {
        val directory = File(context.cacheDir, DOWNLOAD_DIRECTORY).apply { mkdirs() }
        // Ad, işlem kimliğine göre belirlenimcidir: yeniden denemede aynı dosya bulunur ve
        // HTTP `Range` ile indirme kaldığı yerden sürer.
        return File(directory, sanitizeFileName(suggestedName))
    }

    /**
     * Yarıda kalmış ve süresi geçmiş geçici indirme dosyalarını siler.
     * Kalıcı hatalarda kalan kısmi dosyalar önbellekte birikmesin diye açılışta çağrılır.
     */
    fun removeStaleFiles(now: Long = System.currentTimeMillis()) {
        val files = File(context.cacheDir, DOWNLOAD_DIRECTORY).listFiles() ?: return
        files.filter { it.isFile && now - it.lastModified() > STALE_AFTER_MILLIS }
            .forEach { runCatching { it.delete() } }
    }

    private fun sanitizeFileName(name: String): String {
        val cleaned = name.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_')
        return cleaned.ifBlank { "ses.mp3" }.take(120)
    }

    companion object {
        private const val DOWNLOAD_DIRECTORY = "downloads"
        /** Bu süreden eski kısmi indirmeler artık yeniden denemede kullanılmaz. */
        const val STALE_AFTER_MILLIS = 24L * 60 * 60 * 1000
    }
}

/**
 * İzinli **doğrudan ses bağlantılarını** gerçekten indiren yürütücü.
 *
 * Akış: izin kontrolü → URL doğrulama → HTTP(S) akış indirmesi (düşük bellek, resume destekli)
 * → indirilen içeriğin gerçekten ses dosyası olduğunun bayt düzeyinde doğrulanması
 * → (ayarlar MP3 istiyorsa ve kaynak MP3 değilse) LAME ile MP3'e dönüştürme
 * → MediaStore ile Müzik klasörüne kayıt.
 *
 * İlerleme yalnızca gerçek veriden bildirilir: indirmede bayt oranı, dönüştürmede çözülen süre.
 */
class DirectAudioDownloadTaskExecutor(
    private val permissionPolicy: AudioSourcePermissionPolicy,
    private val downloader: AudioDownloader,
    private val saver: AudioFileSaver,
    private val tempFiles: DownloadTempFileProvider,
    private val validateUrl: ValidateDirectAudioUrlUseCase = ValidateDirectAudioUrlUseCase(),
    /** MP3 dönüştürme hattı; `null` ise dönüştürme yapılmaz (özgün biçim kaydedilir). */
    private val converter: AudioConversionPipeline? = null,
    /** Kullanıcı ayarları; dönüştürme kararı bu değerlere göre verilir. */
    private val settingsProvider: (suspend () -> AudioSettings)? = null,
) : QueueTaskExecutor {

    override suspend fun execute(item: QueueItem, onProgress: suspend (Int) -> Unit) {
        val sourceKind = permissionPolicy.kindOf(item.kind, item.sourceUrl)
        val permission = permissionPolicy.permissionFor(sourceKind, item.sourceUrl)
        if (!permissionPolicy.canDownload(sourceKind, permission)) {
            throw QueueTaskException(
                reason = QueueErrorReason.PERMISSION_DENIED,
                userMessage = permissionPolicy.blockedReason(item),
                retryable = false,
            )
        }
        if (sourceKind == AudioSourceKind.YOUTUBE) {
            throw QueueTaskException(
                reason = QueueErrorReason.PERMISSION_DENIED,
                userMessage = permissionPolicy.blockedReason(item),
                retryable = false,
            )
        }

        val url = item.sourceUrl?.takeIf { it.isNotBlank() }
            ?: throw QueueTaskException(
                reason = QueueErrorReason.MISSING_SOURCE,
                userMessage = "İndirme için ses bağlantısı tanımlı değil.",
                retryable = false,
            )

        val link = (validateUrl(url) as? DirectAudioUrlValidation.Valid)?.link
            ?: throw QueueTaskException(
                reason = QueueErrorReason.PERMISSION_DENIED,
                userMessage = "Geçerli bir doğrudan ses bağlantısı değil. Yalnızca mp3, m4a, wav ve ogg " +
                    "uzantılı HTTP(S) adresleri indirilebilir.",
                retryable = false,
            )

        val displayName = link.suggestedFileName.ifBlank {
            "${item.title}.${link.format.extension}"
        }
        // Geçici dosya işlem kimliğiyle adlandırılır; ağ kesintisinden sonraki denemede
        // kısmi içerik korunur ve indirme `Range` ile devam eder.
        val tempFile = tempFiles.createTempFile("${item.id}.${link.format.extension}")
        var keepForResume = false
        var convertedFile: File? = null

        // Ayarlar MP3 istiyor ve bağlantı uzantısı MP3 değilse indirme ilerlemesi %70'e ölçeklenir;
        // kalan %30 gerçek dönüştürme ilerlemesine ayrılır.
        val settings = settingsProvider?.invoke()
        val mp3Target = settings?.mp3ConversionTarget()
        val expectsConversion = converter != null && mp3Target != null && link.format != AudioFileFormat.MP3
        val downloadProgressMax = if (expectsConversion) CONVERSION_PROGRESS_START else 100

        try {
            downloader.download(link.url, tempFile) { progress ->
                onProgress(progress.percent * downloadProgressMax / 100)
            }.let { /* indirme tamamlandı */ }

            // İçerik gerçekten ses dosyası mı? Biçim baytlardan doğrulanır, kayıt buna göre yapılır.
            val actualFormat = verifyAudioContent(tempFile, link.url)

            var fileToSave = tempFile
            var fileNameToSave = displayName
            var mimeTypeToSave = actualFormat.mimeType

            if (converter != null && settings != null && mp3Target != null &&
                actualFormat != AudioFileFormat.MP3
            ) {
                val target = tempFiles.createTempFile("${item.id}.converted.mp3")
                convertedFile = target
                val result: AudioConversionResult = try {
                    converter.convert(tempFile, target, settings) { conversionProgress ->
                        onProgress(
                            CONVERSION_PROGRESS_START +
                                conversionProgress * (100 - CONVERSION_PROGRESS_START) / 100,
                        )
                    }
                } catch (error: AudioConversionException) {
                    throw QueueTaskException(
                        reason = QueueErrorReason.CONVERSION_FAILED,
                        userMessage = error.message ?: "MP3 dönüştürme başarısız oldu.",
                        retryable = false,
                        cause = error,
                    )
                }
                fileToSave = result.file
                fileNameToSave = mp3FileName(displayName, link.format)
                mimeTypeToSave = AudioFileFormat.MP3.mimeType
            }

            saver.save(
                sourceFile = fileToSave,
                displayName = fileNameToSave,
                mimeType = mimeTypeToSave,
            )

            onProgress(100)
        } catch (error: AudioDownloadException) {
            keepForResume = error.retryable
            throw QueueTaskException(
                reason = if (error.retryable) QueueErrorReason.READ_ERROR else QueueErrorReason.MISSING_SOURCE,
                userMessage = error.message ?: "İndirme başarısız oldu.",
                retryable = error.retryable,
                cause = error,
            )
        } catch (error: AudioSaveException) {
            throw QueueTaskException(
                reason = QueueErrorReason.READ_ERROR,
                userMessage = error.message ?: "Dosya Müzik klasörüne kaydedilemedi.",
                retryable = false,
                cause = error,
            )
        } finally {
            // Başarılı işte veya kalıcı hatada geçici dosya silinir; geçici ağ hatasında
            // yeniden denemede kaldığı yerden devam edebilmek için korunur.
            if (!keepForResume) {
                runCatching { tempFile.delete() }
            }
            // Dönüştürme çıktısı her durumda geçicidir; MediaStore'a yazıldıktan sonra silinir.
            convertedFile?.let { runCatching { it.delete() } }
        }
    }

    /** İndirilen içeriğin gerçekten ses dosyası olduğunu ilk baytlardan doğrular. */
    private fun verifyAudioContent(file: File, url: String): AudioFileFormat {
        val header = ByteArray(HEADER_SIZE)
        val read = runCatching { file.inputStream().use { stream -> stream.read(header) } }.getOrDefault(0)
        if (read <= 0) {
            throw QueueTaskException(
                reason = QueueErrorReason.READ_ERROR,
                userMessage = "İndirilen dosya okunamadı: $url",
                retryable = true,
            )
        }
        return AudioFileFormat.fromMagicBytes(header, read)
            ?: throw QueueTaskException(
                reason = QueueErrorReason.NOT_AN_AUDIO_FILE,
                userMessage = "İndirilen içerik ses dosyası olarak tanınmadı; dosya kaydedilmedi ($url).",
                retryable = false,
            )
    }

    /** Kaydedilecek adı MP3 uzantısına çevirir (ör. `parca.m4a` → `parca.mp3`). */
    private fun mp3FileName(displayName: String, sourceFormat: AudioFileFormat): String {
        val suffix = ".${sourceFormat.extension}"
        val base = if (displayName.endsWith(suffix, ignoreCase = true)) {
            displayName.dropLast(suffix.length)
        } else {
            displayName.substringBeforeLast('.', displayName)
        }
        return "${base.ifBlank { "ses" }}.${AudioFileFormat.MP3.extension}"
    }

    private companion object {
        const val HEADER_SIZE = 16

        /** Dönüştürme bekleniyorsa indirme ilerlemesinin ulaşacağı üst sınır. */
        const val CONVERSION_PROGRESS_START = 70
    }
}
