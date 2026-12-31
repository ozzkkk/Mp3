# MP3 Toplu İndirici

Kotlin ve Jetpack Compose ile geliştirilen, Android 8.0 (API 26) ve üzerini destekleyen Android uygulaması.

> **1. Aşama:** Modern Türkçe arayüz, gezinme, durum yönetimi ve genişletilebilir mimari hazırlandı.
> Gerçek indirme, YouTube liste okuma ve MP3 dönüştürme işlemleri **bu aşamada etkin değildir**.

## Teknolojiler

| Katman | Teknoloji |
| --- | --- |
| Dil | Kotlin 2.0 |
| Arayüz | Jetpack Compose + Material 3 |
| Gezinme | Navigation Compose |
| Durum yönetimi | ViewModel + StateFlow |
| Derleme | Android Gradle Plugin 8.5.2 / Gradle 8.7 / JDK 17 |
| Minimum Android | 8.0 (API 26) |
| Hedef / Derleme SDK | 35 |

## Ana ekran menüleri

1. **YouTube liste bağlantısı ekle** — liste URL'si biçimsel olarak doğrulanır ve kuyruğa taslak olarak eklenir (ağ isteği yapılmaz).
2. **Yerel ses dosyaları** — yerel ses dosyası yönetimi için hazırlanmış ekran.
3. **Toplu işlem kuyruğu** — planlanan taslak işlemleri gösterir.
4. **İndirilenler** — tamamlanan ses dosyaları için hazırlanmış ekran.
5. **Ses ayarları** — çıkış biçimi, kalite ve işlem tercihleri (bellekte tutulur).
6. **Ayarlar** — açık/koyu/sistem teması, dil ve sürüm bilgisi.

## Mimari

Uygulama, ileride eklenecek **toplu ses indirme**, **MP3 dönüştürme** ve **ses düzenleme** özelliklerine uyarlanabilmesi için arayüzler üzerinden tasarlandı:

```
app/src/main/java/com/ozzkkk/mp3topluindirici/
├── MainActivity.kt                 # Compose giriş noktası
├── Mp3App.kt                       # Tema ve uygulama kapsayıcısı
├── di/AppContainer.kt              # Bağımlılık enjeksiyonu (elle, arayüz tabanlı)
├── domain/
│   ├── model/Models.kt             # Kuyruk, bağlantı, ses ayarları modelleri
│   └── usecase/                    # Bağlantı doğrulama kullanım senaryosu
├── data/repository/Repositories.kt # Sözleşmeler + 1. aşama bellek/işlevsiz uygulamalar
└── ui/
    ├── theme/                      # Material 3 renk, tipografi ve tema
    ├── navigation/AppNavigation.kt # Ana ekran ve 6 bölüm rotası
    ├── home/HomeScreen.kt          # Menü kartları
    └── feature/                    # Bölüm ekranları ve ViewModel'ler
```

**Sonraki aşamalarda** `PlaylistRepository`, `LocalAudioRepository`, `QueueRepository`,
`DownloadsRepository`, `AudioSettingsRepository` ve `AppPreferencesRepository`
arayüzlerinin gerçek uygulamaları (ağ/indirme motoru, MediaStore, Room, DataStore,
dönüştürücü) yazıldığında arayüz katmanı değiştirilmeden devreye alınabilir.

## Derleme ve test

Android Studio (Ladybug veya üzeri) ya da komut satırı:

```bash
./gradlew assembleDebug testDebugUnitTest lintDebug
```

Çıktı: `app/build/outputs/apk/debug/app-debug.apk`

GitHub Actions (`Android CI`) her gönderimde JDK 17 + Android SDK 35 ile APK derler,
birim testlerini ve lint kontrollerini çalıştırır, APK'yi yapıt (artifact) olarak yükler.

## Yol haritası

- [x] 1. Aşama: Proje altyapısı, Türkçe arayüz, menüler, mimari, CI
- [ ] 2. Aşama: YouTube liste bağlantısı çözümleme ve toplu indirme kuyruğu motoru
- [ ] 3. Aşama: MP3 dönüştürme ve kalıcı ayarlar (DataStore)
- [ ] 4. Aşama: Yerel ses dosyaları ve temel ses düzenleme
