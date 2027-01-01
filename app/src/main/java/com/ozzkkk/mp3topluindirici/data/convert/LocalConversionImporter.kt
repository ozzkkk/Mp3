package com.ozzkkk.mp3topluindirici.data.convert

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream

/** Kullanıcının seçtiği yerel ses dosyası ve kitaplık bilgisi. */
data class ImportedAudioFile(
    val file: File,
    val displayName: String,
    val sizeBytes: Long,
)

/**
 * Kullanıcının **kendi seçtiği** dosyayı (Storage Access Framework) akış halinde önbelleğe aktarır.
 *
 * - Dosya belleğe alınmaz; 64 KB tamponla kopyalanır (büyük dosyalarda bellek sabit kalır).
 * - Ağdan indirme yapılmaz; erişim yalnızca kullanıcının seçtiği `content://` URI ile sağlanır.
 * - Aktarılan kopya, kuyruk işi tamamlandıktan sonra silinir.
 */
class LocalConversionImporter(
    private val context: Context,
) {

    suspend fun import(uri: Uri): ImportedAudioFile {
        val displayName = queryDisplayName(uri) ?: "ses_${System.currentTimeMillis()}.bin"
        val directory = File(context.cacheDir, IMPORTS_DIRECTORY).apply { mkdirs() }
        val target = File(directory, uniqueName(directory, displayName))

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
            target.delete()
            throw AudioConversionException(
                message = "Dosya okunamadı: ${error.message ?: error.javaClass.simpleName}",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
                cause = error,
            )
        }

        if (copied <= 0L) {
            target.delete()
            throw AudioConversionException(
                message = "Seçilen dosya boş: $displayName",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
            )
        }

        return ImportedAudioFile(file = target, displayName = displayName, sizeBytes = copied)
    }

    fun delete(file: File) {
        runCatching { file.delete() }
    }

    /** Önbellekte biriken eski içe aktarma kopyalarını temizler. */
    fun removeStaleImports(now: Long = System.currentTimeMillis()) {
        val files = File(context.cacheDir, IMPORTS_DIRECTORY).listFiles() ?: return
        files.filter { it.isFile && now - it.lastModified() > STALE_AFTER_MILLIS }
            .forEach { runCatching { it.delete() } }
    }

    private fun queryDisplayName(uri: Uri): String? {
        val cursor = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        }.getOrNull() ?: return uri.lastPathSegment
        return cursor.use {
            if (it.moveToFirst() && it.columnCount > 0) it.getString(0) else uri.lastPathSegment
        }
    }

    private fun uniqueName(directory: File, displayName: String): String {
        val safe = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_')
            .ifBlank { "ses.bin" }
        var candidate = File(directory, safe)
        var counter = 1
        val base = safe.substringBeforeLast('.', safe)
        val extension = safe.substringAfterLast('.', "")
        while (candidate.exists()) {
            val name = if (extension.isEmpty()) "${base}_$counter" else "${base}_$counter.$extension"
            candidate = File(directory, name)
            counter++
        }
        return candidate.name
    }

    private companion object {
        const val IMPORTS_DIRECTORY = "imports"
        const val BUFFER_SIZE = 64 * 1024
        const val STALE_AFTER_MILLIS = 24L * 60 * 60 * 1000
    }
}
