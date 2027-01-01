package com.ozzkkk.mp3topluindirici.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ozzkkk.mp3topluindirici.data.convert.OutputFileName
import java.io.File

/** Müzik klasörüne kaydedilen dosya bilgisi. */
data class SavedAudio(
    val uri: String,
    val displayName: String,
    val sizeBytes: Long,
)

/** Kaydetme hatası (depolama izni yok, alan yetersiz vb.). */
class AudioSaveException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** İndirilen dosyayı cihazın müzik kitaplığına kaydetme sözleşmesi. */
interface AudioFileSaver {
    suspend fun save(sourceFile: File, displayName: String, mimeType: String): SavedAudio
}

/**
 * İndirilen dosyayı **MediaStore** üzerinden `Music/Mp3 Toplu İndirici` klasörüne kaydeder.
 *
 * - Android 10+ (`Q`): `RELATIVE_PATH` + `IS_PENDING` kullanılır; ek izin gerekmez.
 * - Android 8–9: `WRITE_EXTERNAL_STORAGE` izni gerekir (manifest'te `maxSdkVersion=28`);
 *   izin yoksa açıklayıcı hata fırlatılır, dosya yarım kaydedilmiş bırakılmaz.
 * - **Çakışma davranışı (7. aşama):** hedef klasördeki adlar önceden okunur ve
 *   [OutputFileName.firstAvailable] ile boş ad seçilir (`parça.mp3` → `parça (1).mp3`).
 *   Böylece **var olan dosyanın üzerine asla yazılmaz** ve MediaStore'un belirsiz otomatik
 *   yeniden adlandırmasına bağımlı kalınmaz. Android 8–9 yolunda dosya `createNewFile()` ile
 *   atomik olarak oluşturulur; bu da eşzamanlı çakışmada üzerine yazmayı engeller.
 */
class MediaStoreAudioSaver(
    private val context: Context,
) : AudioFileSaver {

    override suspend fun save(sourceFile: File, displayName: String, mimeType: String): SavedAudio =
        withContext(Dispatchers.IO) {
            if (!sourceFile.isFile || sourceFile.length() <= 0L) {
                throw AudioSaveException("Kaydedilecek dosya bulunamadı: ${sourceFile.name}")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveWithMediaStore(sourceFile, displayName, mimeType)
            } else {
                saveToPublicMusicDirectory(sourceFile, displayName, mimeType)
            }
        }

    private fun saveWithMediaStore(sourceFile: File, displayName: String, mimeType: String): SavedAudio {
        val resolver = context.contentResolver
        val finalName = OutputFileName.firstAvailable(displayName, existingNames())
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, finalName)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(
                MediaStore.Audio.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_MUSIC}/$FOLDER_NAME",
            )
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values)
            ?: throw AudioSaveException("Müzik klasörüne kayıt oluşturulamadı.")

        try {
            resolver.openOutputStream(uri)?.use { output ->
                sourceFile.inputStream().use { input -> input.copyTo(output, BUFFER_SIZE) }
            } ?: throw AudioSaveException("Müzik klasörüne yazılamadı.")

            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                null,
                null,
            )
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw AudioSaveException(
                "Dosya Müzik klasörüne yazılamadı: ${error.message ?: "bilinmeyen hata"}",
                error,
            )
        }

        return SavedAudio(uri.toString(), finalName, sourceFile.length())
    }

    private fun saveToPublicMusicDirectory(
        sourceFile: File,
        displayName: String,
        mimeType: String,
    ): SavedAudio {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            throw AudioSaveException(
                "Android 8–9 sürümlerinde Müzik klasörüne kaydetmek için depolama izni gerekli. " +
                    "İzni verip işlemi yeniden deneyin.",
            )
        }
        val musicDirectory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            FOLDER_NAME,
        )
        if (!musicDirectory.exists() && !musicDirectory.mkdirs()) {
            throw AudioSaveException("Müzik klasörü oluşturulamadı.")
        }

        var target: File? = null
        for (attempt in 0 until MAX_NAME_ATTEMPTS) {
            val candidate = File(
                musicDirectory,
                OutputFileName.firstAvailable(displayName, existingNames()),
            )
            // Atomik oluşturma: aynı anda yazılan başka bir dosyanın üzerine yazılmaz.
            if (runCatching { candidate.createNewFile() }.getOrDefault(false)) {
                target = candidate
                break
            }
        }
        val resolved = target ?: throw AudioSaveException(
            "Müzik klasöründe boş bir dosya adı bulunamadı: $displayName",
        )

        try {
            sourceFile.inputStream().use { input ->
                resolved.outputStream().use { output -> input.copyTo(output, BUFFER_SIZE) }
            }
        } catch (error: Exception) {
            runCatching { resolved.delete() }
            throw AudioSaveException(
                "Dosya Müzik klasörüne yazılamadı: ${error.message ?: "bilinmeyen hata"}",
                error,
            )
        }
        MediaScannerConnection.scanFile(context, arrayOf(resolved.absolutePath), arrayOf(mimeType), null)
        return SavedAudio(resolved.toURI().toString(), resolved.name, resolved.length())
    }

    /**
     * `Music/Mp3 Toplu Indirici` klasöründe **hâlihazırda kullanılan** dosya adları.
     *
     * Android 10+: MediaStore sorgusu (`RELATIVE_PATH LIKE ...`); Android 8–9: klasör listesi.
     */
    private fun existingNames(): Set<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val projection = arrayOf(MediaStore.Audio.Media.DISPLAY_NAME)
            val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            val arguments = arrayOf("${Environment.DIRECTORY_MUSIC}/$FOLDER_NAME%")
            val names = runCatching {
                context.contentResolver.query(collection, projection, selection, arguments, null)
                    ?.use { cursor ->
                        val index = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                        if (index < 0) return@use emptySet()
                        val found = mutableSetOf<String>()
                        while (cursor.moveToNext()) {
                            cursor.getString(index)?.takeIf { it.isNotBlank() }?.let(found::add)
                        }
                        found
                    }
            }.getOrNull()
            return names ?: emptySet()
        }
        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            FOLDER_NAME,
        )
        return runCatching { directory.listFiles()?.mapNotNull { it.name }?.toSet() }
            .getOrNull()
            ?: emptySet()
    }

    companion object {
        /** Dosyaların kaydedildiği Müzik alt klasörü (indirilenler listesi de bu klasörü sorgular). */
        const val FOLDER_NAME = "Mp3 Toplu Indirici"

        private const val BUFFER_SIZE = 64 * 1024
        private const val MAX_NAME_ATTEMPTS = 5
    }
}
