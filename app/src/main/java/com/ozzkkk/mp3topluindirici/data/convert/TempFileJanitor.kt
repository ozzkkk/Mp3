package com.ozzkkk.mp3topluindirici.data.convert

import java.io.File

/**
 * Geçici dosya temizleme politikası.
 *
 * - [staleAfterMillis]: bu yaştan eski geçici dosyalar, kuyrukta referansı olsa bile silinir
 *   (yarıda kalmış/terk edilmiş işlerin artıkları).
 * - [orphanGraceMillis]: kuyrukta referansı olmayan dosyalar için tanınan ek süre. Uygulama açılırken
 *   Room akışı henüz yüklenmemiş olabilir; bu süre, geçerli işin dosyasının yanlışlıkla silinmesini
 *   engeller.
 */
data class TempCleanupPolicy(
    val staleAfterMillis: Long = 24L * 60 * 60 * 1000,
    val orphanGraceMillis: Long = 60L * 60 * 1000,
) {
    init {
        require(staleAfterMillis > 0) { "Bayatlık süresi pozitif olmalı." }
        require(orphanGraceMillis >= 0) { "Sahipsizlik süresi negatif olamaz." }
    }
}

/**
 * Uygulama beklenmedik şekilde kapandığında (süreç ölümü) geride kalan geçici dosyaların
 * hangilerinin silineceğini belirleyen **saf** mantık.
 *
 * Karar yalnızca dosya yaşı ve kuyruk referanslarına bağlıdır; Android API'si kullanmaz, bu yüzden
 * JVM testlerinde doğrudan doğrulanabilir. Kullanıcının **kaynak dosyaları** buraya hiç verilmez;
 * yalnızca uygulamanın kendi önbelleğindeki kopyalar değerlendirilir.
 */
object TempFileJanitor {

    /**
     * @param tempFiles uygulamanın önbelleğindeki geçici dosyalar
     * @param referencedSources kuyrukta etkin işlerin kullandığı dosya yolları
     * @param nowMillis şimdiki zaman (test edilebilirlik için dışarıdan verilir)
     * @return silinecek dosyalar
     */
    fun planCleanup(
        tempFiles: List<File>,
        referencedSources: Set<String>,
        nowMillis: Long,
        policy: TempCleanupPolicy = TempCleanupPolicy(),
    ): List<File> {
        val referenced = referencedSources
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { path -> runCatching { File(path).canonicalPath }.getOrNull() }
            .toHashSet()

        return tempFiles.filter { file ->
            val canonical = runCatching { file.canonicalPath }.getOrNull() ?: file.absolutePath
            val age = nowMillis - file.lastModified()
            when {
                // Terk edilmiş (çok eski) dosyalar: kuyrukta kalmış olsa bile temizlenir.
                age >= policy.staleAfterMillis -> true
                // Kuyrukta referansı yok ve ek süre geçmiş: sahipsiz artık.
                canonical !in referenced && age >= policy.orphanGraceMillis -> true
                else -> false
            }
        }
    }

    /** Verilen dosyaları siler; başarıyla silinen dosya sayısını döndürür. */
    fun deleteAll(files: List<File>): Int {
        var deleted = 0
        files.forEach { file ->
            if (runCatching { file.isFile && file.delete() }.getOrDefault(false)) {
                deleted += 1
            }
        }
        return deleted
    }
}
