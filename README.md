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

### GitHub Actions ile bağlama

CI, anahtarı **GitHub Repository Secret** üzerinden alır ve yalnızca derleme adımına ortam
değişkeni olarak geçirir:

```yaml
      - name: Debug APK derle, birim testleri ve lint çalıştır
        env:
          YOUTUBE_API_KEY: ${{ secrets.YOUTUBE_API_KEY }}
```

Workflow'daki güvenlik adımları:

| Adım | Amaç |
| --- | --- |
| `YouTube API anahtarını maskele` | `::add-mask::` ile anahtarın loglarda maskelenmesini garanti eder; yalnızca uzunluğu bildirilir. |
| `YouTube Data API bağlantısını test et` | Anahtarın gerçekten geçerli olduğunu canlı API çağrısıyla doğrular (HTTP kodu + öğe sayısı; anahtar ve URL asla yazdırılmaz). |
| `API anahtarı enjeksiyonunu ve sızıntıyı doğrula` | Anahtarın `BuildConfig` alanına ve APK'ya girdiğini doğrular; derleme logunda veya izlenen depo dosyalarında anahtar varsa CI'yı düşürür. Parmak izi olarak yalnızca SHA-256'nın ilk 12 karakteri raporlanır. |

Fork'lardan gelen pull request'lerde secret bulunmadığı için bu adımlar uyarı verip atlanır ve APK
anahtarsız derlenir.

### Anahtarın kullanım biçimi

- Anahtar **yalnızca** `BuildConfig.YOUTUBE_API_KEY` alanından okunur; kaynak kodda, `gradle.properties`
  içinde veya depoda hiçbir kopyası yoktur.
- İsteklerde anahtar URL sorgu parametresi olarak **gönderilmez**; `X-Goog-Api-Key` başlığıyla taşınır.
  Böylece anahtar adres çubuğunda, ağ kayıtlarında veya hata metinlerinde görünmez.
- Sunucu gövdesi bir hata döndürürse başlık değerleri `***` ile maskelenir (`HttpYouTubeApiService.redact`).
- Hiçbir sınıf `Log`/`println` ile anahtar yazmaz; Gradle çıktısı yalnızca anahtarın uzunluğunu bildirir.
- İstemci tarafında gömülü anahtar tersine mühendislikle çıkarılabilir. Google Cloud Console'da
  anahtarı **Android uygulamaları** ile sınırlayın (paket adı: `com.ozzkkk.mp3topluindirici` + imza SHA-1)
  ve yalnızca **YouTube Data API v3** için yetkilendirin.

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

## İzinler (AndroidManifest.xml)

| İzin | Neden |
| --- | --- |
| `android.permission.INTERNET` | YouTube Data API v3 meta verilerini HTTPS üzerinden okumak için zorunludur. İzin yoksa istekler `Permission denied (missing INTERNET permission?)` hatasıyla düşer. |
| `android.permission.ACCESS_NETWORK_STATE` | Bağlantı durumunu okuyup kullanıcıya anlaşılır hata göstermek için. |

`android:usesCleartextTraffic="false"` ile yalnızca HTTPS'e izin verilir; API anahtarı düz metin bir
bağlantı üzerinden gönderilmez. Depolama/medya izinleri istenmez (indirme henüz yok).

CI, derleme sonrası `aapt2 dump permissions` ile **INTERNET izninin APK'ya gerçekten girdiğini** doğrular.

## Derleme ve test

```bash
./gradlew assembleDebug testDebugUnitTest lintDebug
```

Çıktı: `app/build/outputs/apk/debug/app-debug.apk`

GitHub Actions (`Android CI`) her gönderimde JDK 17 + Android SDK 35 ile APK derler,
birim testlerini ve lint kontrollerini çalıştırır, APK'yi **Artifacts** bölümüne yükler.

### Canlı YouTube bağlantı testi

`YouTubeLiveApiTest`, uygulamanın gerçek HTTP katmanıyla herkese açık bir oynatma listesini okur
(liste → parçalar → süre → kapak görseli). `YOUTUBE_API_KEY` tanımlıysa çalışır, değilse atlanır:

```bash
YOUTUBE_API_KEY=YOUR_API_KEY ./gradlew testDebugUnitTest --tests '*YouTubeLiveApiTest'
```

CI'da secret mevcut olduğu için bu test her derlemede gerçek API'ye bağlanır.

## Uzun liste kararlılığı ve son listenin saklanması

### Çöküşün nedeni

Playlist satırları `LazyColumn` içinde **yalnızca `videoId`** anahtarıyla üretiliyordu:

```kotlin
items(items = playlist.tracks, key = { it.videoId })   // hatalı
```

YouTube oynatma listelerinde aynı video birden fazla kez yer alabilir. Tekrar eden öğe kaydırma
sırasında kompozisyona girdiğinde Compose şu istisnayı fırlatır ve uygulama çöker:

```
IllegalArgumentException: Key "..." was already used.
If you are using LazyColumn/Row please make sure you provide a unique key for each item.
```

Bu yüzden çöküş listenin başında değil, **221 parçalık listenin sonuna doğru kaydırılırken** görülüyordu.

### Yapılan düzeltmeler

| Konu | Değişiklik |
| --- | --- |
| LazyColumn anahtarları | `itemsIndexed` + `PlaylistRowKeys.trackKey(index, videoId)` → anahtar her zaman benzersiz; `contentType` ile satır geri dönüşümü iyileştirildi. Taslak listesi de index'li anahtara geçti. |
| Görsel yükleme | `Thumbnail`, Coil `ImageRequest` ile **hedef piksel boyutuna** küçültülerek yükleniyor; istek `remember(url, hedefPx)` ile korunuyor, kaydırmada yeniden oluşturulmuyor. |
| Bellek yönetimi | `Mp3Application` artık `ImageLoaderFactory`: bellek önbelleği RAM'in **%20**'si, disk önbelleği **64 MB**, `crossfade(false)`, `respectCacheHeaders(false)` (kapak görselleri yeniden indirilmez). |
| Tekrar eden API istekleri | İstek sürerken ikinci çağrı yok sayılır; aynı liste ekranda dururken tekrar "Listeyi getir" API çağrısı yapmaz (kota korunur). |
| Kalıcılık | `DataStoreLastPlaylistStore` (Preferences DataStore, `last_playlist`): liste bağlantısı, parçalar (Gson JSON) ve seçimler saklanır. İşlem kuyruğu Room'da olduğu gibi korunur. |
| Geri yükleme | ViewModel açılışta cihazdaki kaydı yükler; ekran "Son liste cihazda saklanan kopyadan geri yüklendi." bilgisini gösterir ve **API isteği yapılmaz**. |
| Yeni liste | Başarılı okumada kayıt yeni liste, bağlantı ve (boşaltılan) seçimlerle değiştirilir. |
| Temizleme | "Son listeyi temizle" düğmesi DataStore kaydını ve ekrandaki listeyi siler; kuyruk korunur. |

### Test kapsamı

`PlaylistPersistenceTest` (JVM): 221 parçalık ve tekrar eden video kimliği içeren listede anahtar
benzersizliği, kayıttan geri yükleme, kaydetme, aynı liste için ikinci isteğin engellenmesi, yeni
listenin eskisini değiştirmesi, seçimlerin saklanması, temizleme ve boş kayıt davranışı.

> Not: Bu depoda emülatör/gerçek cihaz bulunmadığı için `adb logcat` çıktısı CI'da toplanamaz.
> Çöküş nedeni yukarıdaki kod yolundan (tekrar eden `key`) belirlendi ve JVM testleriyle
> güvenceye alındı. Cihazda doğrulamak için: `adb logcat -b crash -s AndroidRuntime` ve
> `adb shell dumpsys meminfo com.ozzkkk.mp3topluindirici`.

## Yol haritası

- [x] 1. Aşama: Proje altyapısı, Türkçe arayüz, menüler, mimari, CI
- [x] 2. Aşama: YouTube Data API liste okuma, parça seçimi, Room kuyruğu, WorkManager altyapısı
- [ ] 3. Aşama: İzinli kaynaklar için gerçek indirme/dönüştürme ve ilerleme takibi
- [ ] 4. Aşama: Yerel ses dosyaları ve temel ses düzenleme
