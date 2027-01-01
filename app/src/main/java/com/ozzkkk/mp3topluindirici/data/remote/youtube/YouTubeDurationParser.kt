package com.ozzkkk.mp3topluindirici.data.remote.youtube

/** YouTube Data API'nin ISO-8601 süre biçimini (PT4M13S, PT1H2M3S) milisaniyeye çevirir. */
object YouTubeDurationParser {

    private val PATTERN = Regex(
        "^P(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?$",
    )

    fun parseToMillis(isoDuration: String?): Long {
        if (isoDuration.isNullOrBlank()) return 0L
        val match = PATTERN.matchEntire(isoDuration.trim()) ?: return 0L
        val days = match.groupValues[1].toLongOrNull() ?: 0L
        val hours = match.groupValues[2].toLongOrNull() ?: 0L
        val minutes = match.groupValues[3].toLongOrNull() ?: 0L
        val seconds = match.groupValues[4].toLongOrNull() ?: 0L
        return days * 86_400_000L +
            hours * 3_600_000L +
            minutes * 60_000L +
            seconds * 1_000L
    }
}
