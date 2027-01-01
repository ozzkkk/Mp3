package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.convert.TempCleanupPolicy
import com.ozzkkk.mp3topluindirici.data.convert.TempFileJanitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Uygulama beklenmedik şekilde kapandığında (süreç ölümü) kalan geçici dosyaların temizlenmesi.
 *
 * Politika saf (Android'siz) olduğundan doğrudan JVM'de doğrulanır; gerçek dosyalar üzerinde de
 * silme davranışı sınanır.
 */
class TempFileJanitorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val hour = 60L * 60 * 1000
    private val now = 1_700_000_000_000L
    private val policy = TempCleanupPolicy(
        staleAfterMillis = 24 * hour,
        orphanGraceMillis = hour,
    )

    private fun fileWithAge(name: String, ageMillis: Long): File {
        val file = tempFolder.newFile(name)
        file.writeText("veri")
        file.setLastModified(now - ageMillis)
        return file
    }

    @Test
    fun `kuyrukta referansi olan genc dosya korunur`() {
        val active = fileWithAge("aktif.m4a", ageMillis = 5 * 60 * 1000)

        val planned = TempFileJanitor.planCleanup(
            tempFiles = listOf(active),
            referencedSources = setOf(active.absolutePath),
            nowMillis = now,
            policy = policy,
        )

        assertTrue("Etkin işin dosyası silinmemeli", planned.isEmpty())
    }

    @Test
    fun `sahipsiz genc dosya ek sure icinde korunur`() {
        val fresh = fileWithAge("yeni.m4a", ageMillis = 10 * 60 * 1000)

        val planned = TempFileJanitor.planCleanup(
            tempFiles = listOf(fresh),
            referencedSources = emptySet(),
            nowMillis = now,
            policy = policy,
        )

        assertTrue("Sahipsizlik süresi dolmadan silinmemeli", planned.isEmpty())
    }

    @Test
    fun `sahipsiz ve eski dosya silinir`() {
        val orphan = fileWithAge("sahipsiz.m4a", ageMillis = 2 * hour)

        val planned = TempFileJanitor.planCleanup(
            tempFiles = listOf(orphan),
            referencedSources = emptySet(),
            nowMillis = now,
            policy = policy,
        )

        assertEquals(listOf(orphan), planned)
    }

    @Test
    fun `cok eski dosya referansi olsa bile silinir`() {
        val stale = fileWithAge("terk-edilmis.m4a", ageMillis = 25 * hour)

        val planned = TempFileJanitor.planCleanup(
            tempFiles = listOf(stale),
            referencedSources = setOf(stale.absolutePath),
            nowMillis = now,
            policy = policy,
        )

        assertEquals(listOf(stale), planned)
    }

    @Test
    fun `uygulama yeniden acildiginda eski gecici dosyalar gercekten silinir`() {
        val oldImport = fileWithAge("eski-ice-aktarma.m4a", ageMillis = 3 * hour)
        val freshImport = fileWithAge("yeni-ice-aktarma.m4a", ageMillis = 60 * 1000)

        val planned = TempFileJanitor.planCleanup(
            tempFiles = listOf(oldImport, freshImport),
            referencedSources = emptySet(),
            nowMillis = now,
            policy = policy,
        )
        val deleted = TempFileJanitor.deleteAll(planned)

        assertEquals(1, deleted)
        assertFalse("Eski geçici dosya silinmeli", oldImport.exists())
        assertTrue("Yeni dosya korunmalı", freshImport.exists())
    }

    @Test
    fun `referans yolu goreli veya bos olsa da guvenli davranir`() {
        val file = fileWithAge("dosya.m4a", ageMillis = 2 * hour)

        val planned = TempFileJanitor.planCleanup(
            tempFiles = listOf(file),
            referencedSources = setOf("", "   ", "goreli/yol/dosya.m4a"),
            nowMillis = now,
            policy = policy,
        )

        assertEquals(1, planned.size)
    }

    @Test
    fun `varsayilan politika degerleri belgelenen surelerle uyumlu`() {
        val defaults = TempCleanupPolicy()

        assertEquals(24 * hour, defaults.staleAfterMillis)
        assertEquals(hour, defaults.orphanGraceMillis)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `gecersiz bayatlik suresi reddedilir`() {
        TempCleanupPolicy(staleAfterMillis = 0)
    }
}
