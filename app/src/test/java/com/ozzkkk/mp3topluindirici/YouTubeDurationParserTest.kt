package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.remote.youtube.YouTubeDurationParser
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeDurationParserTest {

    @Test
    fun `iso 8601 süreleri doğru milisaniyeye çevirir`() {
        assertEquals(225_000L, YouTubeDurationParser.parseToMillis("PT3M45S"))
        assertEquals(3_723_000L, YouTubeDurationParser.parseToMillis("PT1H2M3S"))
        assertEquals(1_000L, YouTubeDurationParser.parseToMillis("PT1S"))
        assertEquals(86_400_000L, YouTubeDurationParser.parseToMillis("P1D"))
        assertEquals(0L, YouTubeDurationParser.parseToMillis("P0D"))
    }

    @Test
    fun `geçersiz veya boş süreler sıfır döndürür`() {
        assertEquals(0L, YouTubeDurationParser.parseToMillis(null))
        assertEquals(0L, YouTubeDurationParser.parseToMillis(""))
        assertEquals(0L, YouTubeDurationParser.parseToMillis("geçersiz"))
        assertEquals(60_000L, YouTubeDurationParser.parseToMillis("PT1M"))
        assertEquals(0L, YouTubeDurationParser.parseToMillis("1M"))
    }
}
