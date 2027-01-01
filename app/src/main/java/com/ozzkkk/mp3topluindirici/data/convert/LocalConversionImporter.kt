package com.ozzkkk.mp3topluindirici.data.convert

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** Kullanıcının seçtiği yerel ses dosyası ve kitaplık bilgisi. */
data class ImportedAudioFile(
    val file: File,
    val displayName: String,
    val sizeBytes: Long,
)

/**
 * Uygulamanın **kendi önbelleğindeki** geçici kopyaları temizleme sözleşmesi.
 *
 * Uygulama yalnızca kendi oluşturduğu kopyaları siler; kullanıcının kaynak dosyası hiçbir koşulda
 * silinmez (bkz. [LocalConversionImporter.deleteImportedCopy] içindeki yol denetimi).
 */
interface LocalTempFileCleaner {

    /** Dosya uygulamanın içe aktarma klasöründe mi (yani silinebilir geçici kopya mı)? */
    fun isManagedCopy(file: File): Boolean

    /** Geçici kopyayı siler; kullanıcının kaynak dosyasına dokunmaz. */
    fun deleteImportedCopy(file: File): Boolean
}

/**
 * Kullanıcının **kendi seçtiği** dosyayı (Storage Access Framework) akış halinde önbelleğe aktarır.
 *
 * - Dosya belleğe alınmaz; 64 KB tamponla kopyalanır (büyük dosyalarda bellek sabit kalır).
 * - Ağdan indirme yapılmaz; erişim yalnızca kullanıcının seçtiği `content://` URI ile sağlanır.
 * - **Kaynak adı korunur:** her içe aktarma kendi klasörüne (`imports/<iş-kimliği>/<kaynak adı>`)
 *   yapılır; böylece aynı adlı iki farklı dosya birbirinin adını bozmaz ve çıktı adı kaynağı yansıtır.
 * - Kopya, iş başarıyla bitince/iptal edilince/başarısız olunca silinir; uygulama beklenmedik şekilde
 *   kapanırsa [removeStaleImports] açılışta temizler.
 */
class LocalConversionImporter(
    private val context: Context,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : LocalTempFileCleaner {

    /** Kullanıcının seçtiği dosyayı önbelleğe kopyalar. */
    suspend fun import(uri: Uri): ImportedAudioFile {
        val displayName = safeFileName(queryDisplayName(uri))
        val jobDirectory = File(importsRoot(), jobToken()).apply { mkdirs() }
        val target = File(jobDirectory, displayName)

        val input = context.contentResolver.openInputStream(uri)
            ?: throw AudioConversionException(
                message = "Seçilen dosya açılamadı: $displayName",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
            )

        var copied = 0L
        try {
            input.use { source ->
                FileOutputStream(target).use { sink ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        sink.write(buffer, 0, read)
                        copied += read
                    }
                }
            }
        } catch (error: Exception) {
            deleteImportedCopy(target)
            throw AudioConversionException(
                message = "Dosya okunamadı: ${error.message ?: error.javaClass.simpleName}",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
                cause = error,
            )
        }

        if (copied <= 0L) {
            deleteImportedCopy(target)
            throw AudioConversionException(
                message = "Seçilen dosya boş: $displayName",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
            )
        }

        return ImportedAudioFile(file = target, displayName = displayName, sizeBytes = copied)
    }

    override fun isManagedCopy(file: File): Boolean = isInsideImportsRoot(file)

    override fun deleteImportedCopy(file: File): Boolean {
        // Güvenlik: yalnızca uygulamanın önbelleğindeki kopyalar silinir, kullanıcı dosyası asla.
        if (!isInsideImportsRoot(file)) return false
        val parent = file.parentFile
        val deleted = runCatching { file.isFile && file.delete() }.getOrDefault(false)
        // Boş kalan iş klasörü de temizlenir (imports kökü korunur).
        if (parent != null && parent.canonicalPath != importsRoot().canonicalPath) {
            val remaining = parent.listFiles()
            if (remaining != null && remaining.isEmpty()) {
                runCatching { parent.delete() }
            }
        }
        return deleted
    }

    /**
     * Açılışta (veya periyodik olarak) eski/sahipsiz geçici kopyaları temizler.
     *
     * @param referencedSources kuyrukta etkin işlerin kullandığı dosya yolları
     * @return silinen dosya sayısı
     */
    fun removeStaleImports(
        referencedSources: Set<String> = emptySet(),
        nowMillis: Long = this.nowMillis(),
        policy: TempCleanupPolicy = TempCleanupPolicy(),
    ): Int {
        val planned = TempFileJanitor.planCleanup(
            tempFiles = listImportedFiles(),
            referencedSources = referencedSources,
            nowMillis = nowMillis,
            policy = policy,
        )
        return planned.count { deleteImportedCopy(it) }
    }

    /** Önbellekteki tüm içe aktarma dosyaları (tanılama/testler için). */
    fun listImportedFiles(): List<File> {
        val root = importsRoot()
        if (!root.isDirectory) return emptyList()
        val files = mutableListOf<File>()
        root.listFiles()?.forEach { entry ->
            if (entry.isDirectory) {
                entry.listFiles()?.filterTo(files) { it.isFile }
            } else if (entry.isFile) {
                files += entry
            }
        }
        return files
    }

    fun importsRoot(): File = File(context.cacheDir, IMPORTS_DIRECTORY)

    private fun isInsideImportsRoot(file: File): Boolean {
        val rootPath = runCatching { importsRoot().canonicalPath }.getOrNull() ?: return false
        val filePath = runCatching { file.canonicalPath }.getOrNull() ?: return false
        return filePath.startsWith(rootPath + File.separator)
    }

    private fun queryDisplayName(uri: Uri): String? {
        val cursor = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        }.getOrNull() ?: return uri.lastPathSegment
        return cursor.use {
            if (it.moveToFirst() && it.columnCount > 0) it.getString(0) else uri.lastPathSegment
        }
    }

    /** Kaynak adını korur; yalnızca dosya sistemi için tehlikeli karakterleri değiştirir. */
    private fun safeFileName(raw: String?): String {
        val cleaned = (raw ?: "").trim()
            .replace(INVALID_NAME_CHARACTERS, "_")
            .trim('.', ' ')
        if (cleaned.isBlank()) return "ses_${nowMillis()}.bin"
        if (cleaned.length <= MAX_NAME_LENGTH) return cleaned

        val (base, extension) = OutputFileName.baseAndExtension(cleaned)
        val keep = (MAX_NAME_LENGTH - extension.length - 1).coerceAtLeast(1)
        return if (extension.isEmpty()) cleaned.take(MAX_NAME_LENGTH) else "${base.take(keep)}.$extension"
    }

    private fun jobToken(): String = UUID.randomUUID().toString().take(TOKEN_LENGTH)

    private companion object {
        const val IMPORTS_DIRECTORY = "imports"
        const val BUFFER_SIZE = 64 * 1024
        const val MAX_NAME_LENGTH = 120
        const val TOKEN_LENGTH = 12
        val INVALID_NAME_CHARACTERS = Regex("[\\\\/\\u0000-\\u001F]")
    }
}
