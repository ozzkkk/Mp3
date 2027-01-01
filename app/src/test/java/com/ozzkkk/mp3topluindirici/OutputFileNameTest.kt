package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.convert.OutputFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Çıktı adlandırma: ad korunur, çakışmada üzerine yazılmaz, güvenli numaralandırma uygulanır. */
class OutputFileNameTest {

    @Test
    fun `cakisma yoksa kaynak adi korunur`() {
        assertEquals("Over_the_Horizon.mp3", OutputFileName.firstAvailable("Over_the_Horizon.mp3", emptySet()))
        assertEquals("Şanlı Türkü.mp3", OutputFileName.firstAvailable("Şanlı Türkü.mp3", emptySet()))
    }

    @Test
    fun `ayni ad varsa bir ile numaralandirilir`() {
        val existing = setOf("parça.mp3")

        assertEquals("parça (1).mp3", OutputFileName.firstAvailable("parça.mp3", existing))
    }

    @Test
    fun `dolu numaralar atlanir`() {
        val existing = setOf("parça.mp3", "parça (1).mp3", "parça (2).mp3")

        assertEquals("parça (3).mp3", OutputFileName.firstAvailable("parça.mp3", existing))
    }

    @Test
    fun `karsilastirma buyuk kucuk harf duyarsiz`() {
        val existing = setOf("PARÇA.MP3", "Parça (1).mp3")

        assertEquals("Parça (2).mp3", OutputFileName.firstAvailable("Parça.mp3", existing))
    }

    @Test
    fun `uzantisiz adda numara dogru yazilir`() {
        assertEquals("kayit (1)", OutputFileName.firstAvailable("kayit", setOf("kayit")))
    }

    @Test
    fun `cok noktali adin yalnizca son parcasi uzanti sayilir`() {
        assertEquals("canli.2024", OutputFileName.baseAndExtension("canli.2024.m4a").first)
        assertEquals("m4a", OutputFileName.baseAndExtension("canli.2024.m4a").second)
        assertEquals("canli.2024 (1).mp3", OutputFileName.firstAvailable("canli.2024.mp3", setOf("canli.2024.mp3")))
    }

    @Test
    fun `bos ad icin varsayilan kullanilir`() {
        assertEquals("ses", OutputFileName.firstAvailable("   ", emptySet()))
        assertEquals("ses (1)", OutputFileName.firstAvailable("", setOf("ses")))
    }

    @Test
    fun `taken kontrolu dogru calisir`() {
        val existing = listOf("a.mp3", "B.MP3")

        assertTrue(OutputFileName.isTaken("a.MP3", existing))
        assertTrue(OutputFileName.isTaken(" b.mp3", existing))
        assertFalse(OutputFileName.isTaken("c.mp3", existing))
    }

    @Test
    fun `numaralandirma ust siniri asilirsa zaman damgasi eklenir`() {
        val existing = (0..OutputFileName.MAX_ATTEMPTS).map { index ->
            if (index == 0) "ad.mp3" else "ad ($index).mp3"
        }.toSet()

        val resolved = OutputFileName.firstAvailable("ad.mp3", existing)

        assertFalse(existing.contains(resolved))
        assertTrue(resolved.startsWith("ad ("))
    }
}
