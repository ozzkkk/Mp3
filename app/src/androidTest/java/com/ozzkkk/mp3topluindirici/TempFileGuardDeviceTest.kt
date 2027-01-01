package com.ozzkkk.mp3topluindirici

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ozzkkk.mp3topluindirici.data.convert.LocalConversionImporter
import com.ozzkkk.mp3topluindirici.data.convert.TempCleanupPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Cihazda geçici dosya güvenliği: **yalnızca** uygulamanın `cache/imports/` altındaki kopyaları
 * silinebilir; kullanıcı dosyalarına dokunulmaz. Ayrıca açılış temizliği (eski kopyalar) cihazda
 * gerçek dosyalarla sınanır.
 */
@RunWith(AndroidJUnit4::class)
class TempFileGuardDeviceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val importer = LocalConversionImporter(context)
    private val created = mutableListOf<File>()

    @After
    fun cleanUp() {
        created.forEach { runCatching { it.delete() } }
        created.clear()
        runCatching { importer.importsRoot().deleteRecursively() }
    }

    private fun fileInJobs(name: String, size: Int = 1_024): File {
        val jobDirectory = File(importer.importsRoot(), "device-test-${System.currentTimeMillis()}").apply { mkdirs() }
        val file = File(jobDirectory, name).apply { writeBytes(ByteArray(size) { 7 }) }
        created += file
        return file
    }

    @Test
    fun iceAktarilanKopyaSilinirVeBosKlasorTemizlenir() {
        val copy = fileInJobs("Deneme.m4a")

        assertTrue("Kopya yönetilen yol olmalı", importer.isManagedCopy(copy))
        assertTrue("Kopya silinmeli", importer.deleteImportedCopy(copy))
        assertFalse(copy.exists())
        assertFalse("Boş iş klasörü de temizlenmeli", copy.parentFile!!.exists())
    }

    @Test
    fun importsDisindakiDosyaSilinmez() {
        val userLike = File(context.cacheDir, "kullanici-kopyasi.m4a").apply {
            writeBytes(ByteArray(2_048) { 3 })
        }
        created += userLike

        assertFalse("imports dışındaki yol yönetilen kopya değil", importer.isManagedCopy(userLike))
        assertFalse("Silme reddedilmeli", importer.deleteImportedCopy(userLike))
        assertTrue("Dosya korunmalı", userLike.exists())
    }

    @Test
    fun acilistaEskiKopyalarTemizlenirGuncelOlanlarKorunur() {
        val now = System.currentTimeMillis()
        val stale = fileInJobs("eski.m4a").apply { setLastModified(now - 3L * 60 * 60 * 1000) }
        val fresh = fileInJobs("yeni.m4a")

        val deleted = importer.removeStaleImports(
            referencedSources = emptySet(),
            nowMillis = now,
            policy = TempCleanupPolicy(),
        )

        assertTrue("En az bir eski dosya silinmeli", deleted >= 1)
        assertFalse("Eski kopya silinmeli", stale.exists())
        assertTrue("Yeni kopya korunmalı", fresh.exists())
    }

    @Test
    fun kuyruktaReferansiOlanDosyaTemizlenmez() {
        val now = System.currentTimeMillis()
        val referenced = fileInJobs("kuyrukta.m4a").apply { setLastModified(now - 2L * 60 * 60 * 1000) }

        importer.removeStaleImports(
            referencedSources = setOf(referenced.absolutePath),
            nowMillis = now,
            policy = TempCleanupPolicy(),
        )

        assertTrue("Kuyrukta bekleyen işin dosyası korunmalı", referenced.exists())
        assertEquals(1, created.count { it == referenced })
    }
}
