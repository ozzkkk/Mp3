package com.ozzkkk.mp3topluindirici

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ozzkkk.mp3topluindirici.data.download.MediaStoreAudioSaver
import com.ozzkkk.mp3topluindirici.data.download.SavedAudio
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Cihazda **aynı adlı iki çıktının** çakışması: üzerine yazma olmamalı, `(1)` numaralandırması
 * uygulanmalı ve iki kayıt da okunabilir olmalı.
 *
 * Not: JVM testleri (OutputFileName + taklit saver) yalnızca adlandırma mantığını doğrular; MediaStore
 * davranışı yalnızca cihazda sınanabilir. Bu test `./gradlew connectedDebugAndroidTest` ile çalışır.
 */
@RunWith(AndroidJUnit4::class)
class MediaStoreSaverDeviceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val saver = MediaStoreAudioSaver(context)
    private val created = mutableListOf<SavedAudio>()
    private val tempFiles = mutableListOf<File>()

    @After
    fun cleanUp() {
        // Kitaplığı kirletmemek için bu testin oluşturduğu kayıtlar silinir.
        created.forEach { saved ->
            runCatching {
                context.contentResolver.delete(Uri.parse(saved.uri), null, null)
            }
        }
        created.clear()
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    private fun sourceFile(name: String, size: Int, fill: Byte): File {
        val file = File(context.cacheDir, name)
        file.writeBytes(ByteArray(size) { fill })
        tempFiles += file
        return file
    }

    private fun readAll(uri: Uri): ByteArray =
        requireNotNull(context.contentResolver.openInputStream(uri)) { "İçerik okunamadı: $uri" }
            .use { it.readBytes() }

    @Test
    fun ayniAdliIkiKayitCakismadanKaydedilir() = runBlocking {
        val base = "Deneme_${System.currentTimeMillis()}"
        val first = sourceFile("kaynak-1.mp3", size = 20_000, fill = 1)
        val second = sourceFile("kaynak-2.mp3", size = 30_000, fill = 2)

        val savedFirst = saver.save(first, "$base.mp3", "audio/mpeg")
        val savedSecond = saver.save(second, "$base.mp3", "audio/mpeg")
        created += savedFirst
        created += savedSecond

        assertEquals("İlk kayıt istenen adı almalı", "$base.mp3", savedFirst.displayName)
        assertEquals("İkinci kayıt (1) ile numaralanmalı", "$base (1).mp3", savedSecond.displayName)
        assertTrue("İki kayıt farklı URI olmalı", savedFirst.uri != savedSecond.uri)

        // Üzerine yazılmadı: içerikler ayrı ayrı okunabiliyor ve boyutları farklı.
        val firstBytes = readAll(Uri.parse(savedFirst.uri))
        val secondBytes = readAll(Uri.parse(savedSecond.uri))
        assertEquals(20_000, firstBytes.size)
        assertEquals(30_000, secondBytes.size)
        assertTrue("Birinci dosyanın içeriği korunmalı", firstBytes.all { it == 1.toByte() })
        assertTrue("İkinci dosyanın içeriği korunmalı", secondBytes.all { it == 2.toByte() })
    }

    @Test
    fun kaydedilenSatirlarMediaStoreSorgusundaGorunur() = runBlocking {
        val base = "Sorgu_${System.currentTimeMillis()}"
        val first = sourceFile("sorgu-1.mp3", size = 8_000, fill = 3)
        val second = sourceFile("sorgu-2.mp3", size = 9_000, fill = 4)

        val savedFirst = saver.save(first, "$base.mp3", "audio/mpeg")
        val savedSecond = saver.save(second, "$base.mp3", "audio/mpeg")
        created += savedFirst
        created += savedSecond

        val found = mutableListOf<String>()
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.MIME_TYPE),
            "${MediaStore.Audio.Media.DISPLAY_NAME} IN (?, ?)",
            arrayOf("$base.mp3", "$base (1).mp3"),
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0)
                val mime = cursor.getString(1)
                found += name
                assertEquals("Tür audio/mpeg olmalı", "audio/mpeg", mime)
            }
        }

        assertTrue("İki ayrı satır beklenirdi, bulunan: $found", found.containsAll(listOf("$base.mp3", "$base (1).mp3")))
    }

    @Test
    fun olusturulanKayitSilinebilir() = runBlocking {
        val base = "Silme_${System.currentTimeMillis()}"
        val source = sourceFile("silme.mp3", size = 4_000, fill = 5)

        val saved = saver.save(source, "$base.mp3", "audio/mpeg")
        val uri = Uri.parse(saved.uri)
        val id = ContentUris.parseId(uri)
        assertTrue("MediaStore kimliği okunabilmeli", id > 0)

        val deleted = context.contentResolver.delete(uri, null, null)
        assertEquals("Kayıt silinebilmeli", 1, deleted)
    }
}
