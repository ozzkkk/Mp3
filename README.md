# MP3 Toplu İndirici

Kotlin ve Jetpack Compose ile geliştirilen, Android 8.0 (API 26) ve üzerini destekleyen Android uygulaması.

> **2. Aşama:** YouTube Data API ile oynatma listesi okuma, parça seçimi, Room kuyruğu ve WorkManager altyapısı hazır.
> **Gerçek YouTube ses indirmesi bu aşamada yoktur.** YouTube kısıtlamaları veya DRM aşılmaz; indirme altyapısı yalnızca indirme izni doğrulanmış kaynakları destekleyecektir.

## Teknolojiler

| Katman | Teknoloji |
| --- | --- |
| Dil | Kotlin 2.0 |
| Arayüz | Jetpack Compose + Material 3 + Coil |
| Gezinme | Navigation Compose |
| Durum yönetimi | ViewModel + StateFlow |
| Veritabanı | Room 2.6.1 (KSP) |
| Arka plan işleri | WorkManager 2.9.1 |
| Liste okuma | YouTube Data API v3 + Gson (`HttpURLConnection`) |
| Derleme | Android Gradle Plugin 8.5.2 / Gradle 8.7 / JDK 17 |
| Minimum Android | 8.0 (API 26) |
| Hedef / Derleme SDK | 35 |

## Ana ekran menüleri

1. **YouTube liste bağlantısı ekle** — YouTube Data API ile parça adı, kanal adı, süre ve kapak görselini okur; tümünü seç / seçimleri kaldır / tek tek seç ve seçilenleri kuyruğa aktar.
2. **Yerel ses dosyaları** — yerel ses dosyası yönetimi için hazırlanmış ekran.
3. **Toplu işlem kuyruğu** — bekleyen, işlenen, tamamlanan ve başarısız işleri durum filtresi, ilerleme yüzdesi ve yeniden deneme ile gösterir; Room veritabanında saklanır.
4. **İndirilenler** — tamamlanan ses dosyaları için hazırlanmış ekran.
5. **Ses ayarları** — çıkış biçimi, kalite ve işlem tercihleri (bellekte tutulur).
6. **Ayarlar** — açık/koyu/sistem teması, dil ve sürüm bilgisi.

## YouTube Data API anahtarı (zorunlu değil, kaynak koda yazılmaz)

API anahtarı hiçbir kaynak dosyasına veya CI yapılandırmasına yazılmaz. Derleme sırasında
`BuildConfig.YOUTUBE_API_KEY` alanına aşağıdaki kaynaklardan biriyle aktarılır:

1. `local.properties` (git tarafından yoksayılır):
   ```properties
   YOUTUBE_API_KEY=YOUR_API_KEY
   ```
2. Ortam değişkeni: `YOUTUBE_API_KEY=YOUR_API_KEY ./gradlew assembleDebug`
3. Gradle parametresi: `./gradlew -PYOUTUBE_API_KEY=YOUR_API_KEY assembleDebug`

Anahtar tanımlı değilse uygulama normal açılır; liste okuma ekranı kurulum bilgisini gösterir.
Liste okuma, yalnızca YouTube Data API v3 `playlists`, `playlistItems` ve `videos` uç noktalarını
(meta veri) çağırır.

## Mimari ve izin sınırı

```
app/src/main/java/com/ozzkkk/mp3topluindirici/
├── Mp3Application.kt               # WorkManager Configuration.Provider
├── di/AppContainer.kt              # Arayüz tabanlı bağımlılık kapsayıcısı
├── domain/
│   ├── model/                      # Parça, liste, kuyruk ve ses ayarı modelleri
│   └── usecase/                    # URL doğrulama, liste kimliği, indirme izni politikası
├── data/
│   ├── local/                      # Room Entity, DAO, Database, RoomQueueRepository
│   ├── remote/youtube/             # YouTube Data API DTO, HTTP servis, süre ayrıştırıcı, repository
│   └── repository/                 # Sözleşmeler + bellek içi uygulamalar
├── work/                           # WorkManager çalışanı, zamanlayıcı, yürütücü, WorkerFactory
└── ui/
    ├── theme/                      # Material 3 renk, tipografi ve tema
    ├── navigation/AppNavigation.kt # Ana ekran ve 6 bölüm rotası
    ├── home/HomeScreen.kt          # Menü kartları
    └── feature/                    # Bölüm ekranları ve ViewModel'ler
```

**Liste okuma ve ses indirme tamamen ayrılmıştır:** `YouTubePlaylistRepository` yalnızca meta veri okur.
`AudioSourcePermissionPolicy` YouTube kaynakları için indirme iznini her zaman reddeder ve
`QueueWorkScheduler` yalnızca izin doğrulanmış kaynaklar için arka plan işi oluşturur.
Bu aşamada `PlaceholderQueueTaskExecutor` hiçbir ses dosyası indirmez.

## Derleme ve test

```bash
./gradlew assembleDebug testDebugUnitTest lintDebug
```

Çıktı: `app/build/outputs/apk/debug/app-debug.apk`

GitHub Actions (`Android CI`) her gönderimde JDK 17 + Android SDK 35 ile APK derler,
birim testlerini ve lint kontrollerini çalıştırır, APK'yi **Artifacts** bölümüne yükler.

## Yol haritası

- [x] 1. Aşama: Proje altyapısı, Türkçe arayüz, menüler, mimari, CI
- [x] 2. Aşama: YouTube Data API liste okuma, parça seçimi, Room kuyruğu, WorkManager altyapısı
- [ ] 3. Aşama: İzinli kaynaklar için gerçek indirme/dönüştürme ve ilerleme takibi
- [ ] 4. Aşama: Yerel ses dosyaları ve temel ses düzenleme
