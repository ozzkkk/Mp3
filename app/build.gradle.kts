import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.util.Properties

/**
 * YouTube Data API anahtarı kaynak koda yazılmaz ve loglara basılmaz.
 * Öncelik sırası: Gradle özelliği (-PYOUTUBE_API_KEY=...) → local.properties → ortam değişkeni (CI: secrets.YOUTUBE_API_KEY).
 * Anahtar yoksa uygulama açılır; liste okuma ekranı kurulum bilgisini gösterir.
 * Anahtar yalnızca BuildConfig üzerinden okunur ve isteklerde `X-Goog-Api-Key` başlığıyla taşınır.
 */
fun resolveYouTubeApiKey(): String {
    val fromGradleProperty = project.findProperty("YOUTUBE_API_KEY") as String?
    val fromLocalProperties = runCatching {
        val localFile = rootProject.file("local.properties")
        if (localFile.exists()) {
            Properties().apply { localFile.inputStream().use { load(it) } }
                .getProperty("YOUTUBE_API_KEY")
        } else {
            null
        }
    }.getOrNull()
    val fromEnvironment = System.getenv("YOUTUBE_API_KEY")
    val raw = fromGradleProperty?.takeIf { it.isNotBlank() }
        ?: fromLocalProperties?.takeIf { it.isNotBlank() }
        ?: fromEnvironment?.takeIf { it.isNotBlank() }
        ?: ""
    return raw.trim().replace("\\", "\\\\").replace("\"", "\\\"")
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.ozzkkk.mp3topluindirici"
    compileSdk = 35

    // LAME (libmp3lame_jni) yalnızca bu NDK ile derlenir; CI aynı sürümü kurar.
    ndkVersion = "26.1.10909125"

    defaultConfig {
        applicationId = "com.ozzkkk.mp3topluindirici"
        minSdk = 26 // Android 8.0 (Oreo)
        targetSdk = 35
        // Her sürümde artırılır: APK mevcut kurulumun üzerine kurulabilsin.
        versionCode = 3
        versionName = "0.3.0"
        // Cihaz (instrumentation) testleri: androidTest kaynakları bu runner ile çalışır.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // MP3 kodlayıcı .so dosyaları yalnızca gerçekten kullanılan mimariler için derlenir.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                // Yalnızca C kullanılır; C++ çalışma zamanı APK'ya eklenmez.
                arguments += listOf("-DANDROID_STL=none")
            }
        }

        val youTubeApiKey = resolveYouTubeApiKey()
        buildConfigField("String", "YOUTUBE_API_KEY", "\"$youTubeApiKey\"")
        // Yalnızca uzunluk bildirilir; anahtarın kendisi hiçbir zaman loglanmaz.
        logger.lifecycle(
            "YouTube Data API anahtarı: " +
                if (youTubeApiKey.isEmpty()) "tanımlı değil (liste okuma devre dışı)" else "tanımlı (${youTubeApiKey.length} karakter)",
        )
    }

    /**
     * İmza sürekliliği: APK'ların mevcut kurulumun **üzerine** kurulabilmesi için bütün sürümlerin
     * aynı anahtarla imzalanması gerekir. Anahtar depoda tutulmaz; derlemeye ortam değişkenleriyle
     * verilir (CI'da GitHub Secret'larından):
     *
     *   MP3_KEYSTORE_PATH=/yol/yukleme.jks
     *   MP3_KEYSTORE_PASSWORD=…
     *   MP3_KEY_ALIAS=…
     *   MP3_KEY_PASSWORD=…
     *
     * Değişken tanımlı değilse (yerel geliştirme) davranış değişmez: AGP kendi debug anahtarını
     * kullanır. CI'da anahtar zorunludur; eksikse derleme, imza doğrulama adımında bilinçli olarak
     * başarısız olur (sessizce yeni anahtar üretilip dağıtılmaz).
     */
    signingConfigs {
        getByName("debug") {
            val keystorePath = sequenceOf(
                System.getenv("MP3_KEYSTORE_PATH"),
                // Geriye dönük uyumluluk (önceki CI anahtar değişkeni).
                System.getenv("MP3_DEBUG_KEYSTORE"),
            ).mapNotNull { it?.takeIf(String::isNotBlank) }.firstOrNull()
            val keystoreFile = keystorePath?.let { File(it) }
            if (keystoreFile != null && keystoreFile.isFile) {
                storeFile = keystoreFile
                storePassword = System.getenv("MP3_KEYSTORE_PASSWORD") ?: "android"
                keyAlias = System.getenv("MP3_KEY_ALIAS") ?: "androiddebugkey"
                keyPassword = System.getenv("MP3_KEY_PASSWORD") ?: "android"
                // Anahtarın kendisi loglanmaz; yalnızca yol ve parmak izi sonradan CI'da doğrulanır.
                logger.lifecycle("İmza anahtarı: $keystorePath")
            } else if (!System.getenv("CI").isNullOrBlank()) {
                logger.lifecycle(
                    "İmza anahtarı: tanımlı değil. CI'da ANDROID_KEYSTORE_BASE64 secret'ı zorunludur; " +
                        "bu derleme AGP'nin geçici debug anahtarıyla imzalanır ve dağıtılmamalıdır.",
                )
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.gson)
    implementation(libs.coil.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    ksp(libs.androidx.room.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // Cihaz doğrulamaları (aynı adlı dosya çakışması, ID3 etiketleri, gerçek LAME kodlama).
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
