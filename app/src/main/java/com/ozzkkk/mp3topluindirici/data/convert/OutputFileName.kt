package com.ozzkkk.mp3topluindirici.data.convert

import java.util.Locale

/**
 * Çıktı dosyası adlandırma politikası.
 *
 * - Kaynak dosya adı **mümkün olduğunca korunur** (yalnızca uzantı MP3 olur).
 * - Aynı adlı çıktı varsa **üzerine yazılmaz**; güvenli numaralandırma uygulanır:
 *   `parça.mp3` → `parça (1).mp3` → `parça (2).mp3` …
 * - Karşılaştırma büyük/küçük harf duyarsızdır (MediaStore ve FAT32/sdcard böyle davranır).
 *
 * Android'e bağlı değildir; JVM birim testlerinde doğrudan doğrulanır.
 */
object OutputFileName {

    /** Numaralandırmada denenen üst sınır (aşılırsa zaman damgası eklenir). */
    const val MAX_ATTEMPTS = 999

    /** Adı taban ve uzantıya ayırır (`canli.2024.m4a` → `canli.2024` + `m4a`). */
    fun baseAndExtension(name: String): Pair<String, String> {
        val trimmed = name.trim()
        val dot = trimmed.lastIndexOf('.')
        return if (dot <= 0 || dot == trimmed.lastIndex) {
            trimmed to ""
        } else {
            trimmed.substring(0, dot) to trimmed.substring(dot + 1)
        }
    }

    /** [existingNames] kümesiyle çakışmayan ilk adı döndürür. */
    fun firstAvailable(desiredName: String, existingNames: Collection<String>): String {
        val desired = desiredName.trim().ifBlank { "ses" }
        val taken = existingNames.map { it.normalize() }.toHashSet()
        if (desired.normalize() !in taken) return desired

        val (base, extension) = baseAndExtension(desired)
        for (index in 1..MAX_ATTEMPTS) {
            val candidate = suffixed(base, extension, index)
            if (candidate.normalize() !in taken) return candidate
        }
        return suffixed(base, extension, System.currentTimeMillis().toInt())
    }

    /** `ad` + `(index)` + uzantı biçiminde ad üretir. */
    fun suffixed(base: String, extension: String, index: Int): String =
        if (extension.isEmpty()) "$base ($index)" else "$base ($index).$extension"

    fun isTaken(name: String, existingNames: Collection<String>): Boolean {
        val normalized = name.normalize()
        return existingNames.any { it.normalize() == normalized }
    }

    private fun String.normalize(): String = trim().lowercase(Locale.ROOT)
}
