# MP3 Toplu İndirici

Kotlin ve Jetpack Compose ile geliştirilen, Android 8.0 (API 26) ve üzerini destekleyen Android uygulaması.

> **5. Aşama:** Ana menüden **doğrudan ses bağlantısı** eklenebilir; bağlantı doğrulanır, dosya adı/biçim/boyut
> sunucudan okunur ve **gerçek indirme** mevcut Room + WorkManager kuyruğuyla çalışır
> (MP3/M4A/WAV/OGG → MediaStore, `Music/Mp3 Toplu İndirici`). İndirilenler ekranı cihaz kitaplığını listeler.
> **YouTube ses indirmesi yoktur.** YouTube kısıtlamaları veya DRM aşılmaz; indirme yalnızca indirme izni
> doğrulanmış doğrudan bağlantılarla ve cihazdaki yerel dosyalarla sınırlıdır.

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
2. **Doğrudan ses bağlantısı** — mp3/m4a/wav/ogg bağlantısını doğrular, dosya adı/biçim/boyutunu sunucudan okur ve **gerçek** indirmeyi başlatır (YouTube akışından ayrıdır).
3. **Yerel ses dosyaları** — yerel ses dosyası yönetimi için hazırlanmış ekran.
4. **Toplu işlem kuyruğu** — bekleyen, işlenen, tamamlanan ve başarısız işleri durum filtresi, ilerleme yüzdesi ve yeniden deneme ile gösterir; Room veritabanında saklanır.
5. **İndirilenler** — cihaz kitaplığındaki (MediaStore) gerçek indirilen dosyaları listeler, "Oynat" ile açar.
6. **Ses ayarları** — çıkış biçimi, kalite ve işlem tercihleri (bellekte tutulur).
7. **Ayarlar** — açık/koyu/sistem teması, dil ve sürüm bilgisi.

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
| `android.permission.WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`) | Yalnızca Android 8–9'da Müzik klasörüne kayıt için; Android 10+ sürümlerinde istenmez (MediaStore `RELATIVE_PATH`). |

`android:usesCleartextTraffic="true"`: kullanıcının yapıştırdığı doğrudan ses bağlantıları `http://` veya
`https://` olabilir (5. aşama gereksinimi). YouTube Data API istekleri koda gömülü `https://` adresine
sabittir; API anahtarı hiçbir zaman düz metin bir bağlantıyla gönderilmez. Medya izinleri (ör.
`READ_MEDIA_AUDIO`) **istenmez**: uygulama yalnızca kendi kaydettiği dosyaları MediaStore üzerinden
görüntüler, başka uygulamaların kitaplığına erişmez.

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

## 3. Aşama: Kuyruk işlem motoru

### İşlemler neden başlamıyordu?

1. `AudioSourcePermissionPolicy.permissionFor()` **her kaynak için** `UNVERIFIED` döndürüyordu →
   `canSchedule()` her zaman `false` → `WorkManagerQueueScheduler.schedule()` işi hiç oluşturmuyordu.
   Bu yüzden WorkManager'da tek bir istek bile yoktu; kuyruk sonsuza kadar "Bekleyen · %0" kalıyordu.
2. `QueueWorker`, işlemi `repository.observeItems().value` (boş başlayan `StateFlow` anlık görüntüsü)
   üzerinden arıyordu → yarış durumunda işlem bulunamıyor, durum hiç güncellenmiyordu.
3. Kuyrukta "Başlat" tetikleyicisi yoktu; iş planlama yalnızca sessizce `false` dönen tek bir çağrıydı.

### Motor

| Bileşen | Görev |
| --- | --- |
| `QueueEngine` | Bekleyen/duraklatılmış işlemleri başlatır, duraklatır (`pauseRunning`), sürdürür (`resumePaused`), yarıda kalanları kurtarır (`recoverInterrupted`). İzin verilmeyen kaynakları **açıklayıcı hata mesajıyla** `FAILED` işaretler. |
| `QueueItemRunner` | Tek işlemi yürütür: `claimForRun` ile atomik sahiplenme → `RUNNING` → ilerleme kaydı → `COMPLETED`/`FAILED`. İkinci çalıştırma `Skipped` döner, yürütücü hiç çağrılmaz. |
| `QueueWorker` | `CoroutineWorker`; işi `QueueItemRunner`'a devreder, ilerlemeyi `setProgress` ile WorkManager'a bildirir, hata metnini çıktı verisine yazar. |
| `LocalAudioQueueTaskExecutor` | **Gerçek** yürütücü: yalnızca indirme izni doğrulanmış yerel ses dosyalarını okur (MP3 başlık doğrulaması) ve ilerlemeyi okunan baytlara göre bildirir. Ağdan indirme yapmaz. |
| `WorkManagerQueueScheduler` | `enqueueUniqueWork(..., KEEP)` ile aynı işlemin iki kez planlanmasını engeller; yerel dosyalar için ağ şartı koymaz. |

### Durum eşlemesi (Room ↔ ekran)

| Durum | Anlamı | Ekran |
| --- | --- | --- |
| `PLANNED` | Kuyruğa eklendi, planlanmadı | Bekleyen · "İşlem bekliyor" |
| `WAITING` | WorkManager'a planlandı | Bekleyen · "Sıraya alındı" |
| `RUNNING` | İşleniyor | İşlenen · ilerleme yüzdesi |
| `COMPLETED` | Tamamlandı (%100) | Tamamlandı |
| `FAILED` | Başarısız | Başarısız · hata mesajı + "Yeniden dene" |
| `PAUSED` | Duraklatıldı | Bekleyen · "Devam et" ile sürdürülebilir |

Kuyruk ekranında **Başlat / Duraklat / Devam et** düğmeleri ve dört durumun gerçek sayaçları vardır.
Uygulama kapanıp açıldığında kuyruk Room'dan aynen geri gelir; yarıda kalan `RUNNING` işlemler
2 dakikadan eski ise `PAUSED` durumuna alınır ve "Devam et" ile sürdürülür.

### İzin sınırı (değişmedi)

- YouTube ses indirmesi **yoktur**: `AudioSourcePermissionPolicy` YouTube kaynakları için izni hiçbir
  zaman doğrulamaz, işlem planlanmaz ve kullanıcıya "YouTube ses indirmesi bu sürümde desteklenmiyor"
  mesajı gösterilir. Kısıt/DRM aşımı yapılmaz.
- Yerel dosya işlemleri (`LOCAL_CONVERSION`, `file://...`) gerçek yürütücüde gerçekten okunur;
  ilerleme yüzdesi sahte değil, okunan bayt oranıdır.

### Test kapsamı

`QueueEngineTest` (JVM, 15 test): planlama, YouTube reddi ve mesajı, çift planlama engeli,
duraklat/devam, kesinti kurtarma, gerçek MP3 dosyasıyla uçtan uca yürütme ve %100 ilerleme,
eksik/bozuk dosya hataları, aynı işlemin iki kez çalıştırılmaması, çoklu dosya sırası.

> Not: Depoda emülatör/gerçek cihaz yok; `adb logcat` çökme kaydı CI'da toplanamaz. Cihaz kontrolü
> için: `adb logcat -b crash -s AndroidRuntime` ve `adb shell dumpsys jobscheduler | grep -i mp3`.

## 4. Aşama: Gerçek ses indirme motoru

### Desteklenen kaynaklar

| Kaynak | Destek | Not |
| --- | --- | --- |
| Doğrudan `http(s)://.../dosya.mp3` (m4a, wav, ogg) | ✅ gerçek indirme | Yalnızca kullanıcının indirme hakkına sahip olduğu dosyalar eklenmelidir. |
| Cihazdaki yerel ses dosyası (`file://`) | ✅ yerel işlem | Ağdan indirme yapılmaz, dosya doğrulanır. |
| YouTube ses indirmesi | ❌ | Liste okuma korunur; ses indirme izni hiçbir zaman doğrulanmaz, kısıt/DRM aşımı yapılmaz. |

### İndirme hattı

1. **İzin + URL doğrulama** — `ValidateDirectAudioUrlUseCase`: `http`/`https`, YouTube dışı adres,
   uzantı `mp3`/`m4a`/`wav`/`ogg`.
2. **Akış indirme** — `HttpAudioDownloader`: 64 KB tamponla **doğrudan diske** yazım (bellek kullanımı
   sabit), `Range` başlığıyla **kaldığı yerden devam**, gerçek `Content-Length` üzerinden ilerleme.
   408/429/5xx ve giriş-çıkış hataları **yeniden denenebilir**, 4xx kalıcıdır.
3. **İçerik doğrulama** — indirilen dosyanın ilk baytları (`ID3`, `ftyp`, `RIFF/WAVE`, `OggS`)
   kontrol edilir; ses olmayan içerik kaydedilmez.
4. **MediaStore kaydı** — `MediaStoreAudioSaver`: Android 10+ `RELATIVE_PATH` + `IS_PENDING` ile
   `Music/Mp3 Toplu İndirici` klasörüne yazar (izin gerekmez); Android 8–9'da
   `WRITE_EXTERNAL_STORAGE` (yalnızca `maxSdkVersion=28`) ile aynı klasöre yazıp medya taraması yapar.
5. **Kuyruk bağlantısı** — durum/ilerleme Room'a yazılır; geçici hatalarda işlem `WAITING` +
   `retryCount` artırılarak WorkManager'ın geri çekilmesiyle (lineer 10 sn) otomatik yeniden denenir,
   `DEFAULT_MAX_ATTEMPTS` aşılırsa `FAILED` olur. Aynı anda **tek indirme** çalışır (`Mutex`).
6. **Yeniden denemede devam** — geçici dosya işlem kimliğiyle adlandırılır ve geçici ağ hatasında
   **silinmez**; yeniden denemede `Range` başlığıyla kaldığı yerden sürer. Kalıcı hatada/başarıda
   geçici dosya silinir, 24 saatten eski artıklar açılışta temizlenir.

### Arayüz

YouTube liste bağlantısı ekranına "**Doğrudan ses bağlantısı (mp3, m4a, wav, ogg)**" alanı eklendi;
bağlantı doğrulandıktan sonra kuyruğa eklenir ve indirme hemen başlar. Kuyruk ekranındaki
Başlat / Duraklat / Devam et kontrolleri ve gerçek yüzde göstergesi aynen kullanılır.

### Test kapsamı (JVM)

| Test | Kapsam |
| --- | --- |
| `HttpAudioDownloaderTest` | Yerel HTTP sunucusuyla gerçek indirme, ilerleme adımları, 5xx (yeniden denenebilir) / 4xx (kalıcı) ve `Range` ile devam |
| `DirectAudioDownloadTaskExecutorTest` | İndirme → içerik doğrulama → kayıt akışı, YouTube/yanlış uzantı reddi, geçici hata işaretleme, yeniden deneme için kısmi dosyanın korunması, geçici dosya temizliği |
| `AudioFileFormatTest` | MP3/M4A/WAV/OGG biçim tanıma (uzantı, `Content-Type`, ilk baytlar) ve URL doğrulama |
| `QueueRetryTest` | Yeniden deneme, deneme sınırı, sıralı yürütme (aynı anda tek iş) |

## 5. Aşama: Doğrudan ses bağlantısı ekleme

4. aşamadaki indirme motoru **yeniden yazılmadı**; bu aşama motoru cihazda kullanılabilir hâle getiren
giriş noktasını ekler. YouTube liste okuma akışı korunur ve doğrudan ses akışından ayrı tutulur.

### Akış

1. **Bağlantı doğrulama** — `ValidateDirectAudioUrlUseCase`: `http`/`https`, YouTube dışı adres,
   uzantı `mp3`/`m4a`/`wav`/`ogg`. Hatalar Türkçe açıklanır.
2. **Gerçek bağlantı bilgisi** — `HttpAudioLinkProbe`: `HEAD` isteğiyle dosya adı (`Content-Disposition`),
   içerik türü ve boyut (`Content-Length`) okunur; `HEAD` desteklenmiyorsa `Range: bytes=0-0` isteğiyle
   toplam boyut `Content-Range` başlığından alınır. Sunucu bildirmiyorsa alan **boş kalır** (tahmin yok).
3. **Onay ve kuyruk** — işlem `DIRECT_AUDIO` türüyle Room kuyruğuna eklenir, `QueueEngine` ile
   WorkManager'a planlanır. Aynı URL ikinci kez eklenmez.
4. **Gerçek indirme** — 4. aşama hattı çalışır: akış indirme, `Range` ile devam, içerik doğrulama,
   MediaStore kaydı → `Music/Mp3 Toplu İndirici`.
5. **Gerçek ilerleme** — yüzde Room'daki işlem satırından okunur; değer indirme sırasında gerçek
   baytlardan güncellenir. Sahte/tahmini yüzde gösterilmez.
6. **İndirilenler** — `MediaStoreDownloadsRepository` cihaz kitaplığını sorgular (`ContentObserver` ile
   otomatik yenilenir); liste ad, biçim ve boyutla gösterilir, "Oynat" dosyayı sistem oynatıcısıyla açar.
7. **Hata yönetimi** — doğrulama hatası, erişim reddi (401/403), bulunamadı (404), sunucu hatası (5xx),
   geçici ağ hatası ve kayıt hatası ayrı mesajlarla; geçici hatalarda işlem `FAILED` ise "Yeniden dene"
   düğmesi `retry` + planlama yapar.

### Yeni/değişen dosyalar

| Dosya | Görev |
| --- | --- |
| `data/download/AudioLinkProbe.kt` | `HEAD`/`Range` ile gerçek dosya adı, tür ve boyut sorgusu |
| `ui/feature/DirectAudioViewModel.kt` | Doğrulama, sorgu, kuyruğa ekleme, gerçek durum/ilerleme |
| `ui/feature/DirectAudioScreen.kt` | Yeni menü ekranı (bilgi kartı, durum kartı, hata mesajları) |
| `data/download/MediaStoreDownloadsRepository.kt` | İndirilenler listesi (MediaStore + `ContentObserver`) |
| `data/download/DownloadedAudioMapper.kt` | MediaStore satırı → liste modeli eşlemesi (saf fonksiyon) |
| `ui/feature/DownloadsScreen.kt` | Gerçek liste, boyut/biçim, "Oynat" ve "Yenile" |

### Test kapsamı (JVM)

| Test | Kapsam |
| --- | --- |
| `AudioLinkProbeTest` | `HEAD` ile boyut/tür/ad, `HEAD` yok → `Range` + `Content-Range`, boyut bildirilmeyen sunucu, 404 (kalıcı) / 500 (yeniden denenebilir), başlık ayrıştırma |
| `DirectAudioViewModelTest` | Geçersiz bağlantı, gerçek bilgi gösterimi, kuyruğa ekleme + planlama, Room'dan gelen ilerleme, tekrar ekleme engeli, sorgu hatası uyarısı, tamamlanma/hata yansıması, yeniden deneme |
| `DownloadsListingTest` | MediaStore satır eşlemesi, tanınmayan/adsız kayıtların elenmesi, sıralama, boş kitaplık, boyut biçimlendirme |
| `DirectAudioLiveDownloadTest` | **Gerçek** bir MP3 bağlantısıyla uçtan uca indirme: doğrulama → izin → bağlantı sorgusu → akış indirme → magic-byte doğrulaması (varsayılan adres kamu malı 1 sn sessizlik MP3'ü; `MP3_TEST_URL` ile değiştirilebilir) |

### Cihazda elle doğrulama (emülatör/cihaz)

CI'da emülatör bulunmadığı için şu adımlar cihazda yapılmalıdır:

1. `./gradlew installDebug` ile kurun, ana menüden **Doğrudan ses bağlantısı** ekranını açın.
2. İzinli bir MP3 bağlantısı yapıştırın → **Bağlantıyı kontrol et**: dosya adı, biçim ve boyut görünür.
3. **İndirmeyi başlat** → Kuyruk ve bu ekranda yüzde gerçek verilerle artar.
4. Kaydı doğrulayın: `adb shell content query --uri content://media/external/audio/media \
   --projection _display_name,relative_path,size --where "relative_path LIKE '%Mp3 Toplu Indirici%'"`.
5. Oynatma: **İndirilenler** ekranındaki **Oynat** düğmesi dosyayı sistem oynatıcısıyla açar.
6. Ağ kesintisi: indirme sırasında ağ bağlantısını kapatın → işlem `WAITING` + "Yeniden denenecek"
   mesajıyla bekler, bağlantı gelince `Range` ile kaldığı yerden sürer.
7. Kuyruk kalıcılığı: `adb shell am force-stop com.ozzkkk.mp3topluindirici` → uygulamayı yeniden açın,
   kuyruk durumu Room'dan geri gelir (yarıda kalan işlem "Duraklatıldı" olarak görünür).

## 6. Aşama: MP3 dönüştürme altyapısı (MediaCodec + LAME/JNI)

4. aşamadaki indirme motoru ve 5. aşamadaki doğrudan bağlantı akışı **yeniden yazılmadı**; bu aşama
indirme sonrasına ve yerel dosyalara **gerçek MP3 kodlama** ekler. YouTube ses akışı indirme veya
kısıt/DRM aşma kodu **yoktur**; YouTube liste okuma değişmeden korunur.

### Neden libmp3lame (LAME 3.100)?

Android platformunda MP3 **kodlayıcı** yoktur. `ffmpeg-kit` arşivlendi ve Maven yayınları kaldırıldı;
`youtubedl-android` + `yt-dlp` yolu GPL-3.0 zorunluluğu ve ~25 MB/ABI boyut getirir. Bu nedenle
**LGPL-2.0+** lisanslı, yalnızca kodlayıcı içeren **LAME 3.100** kaynaktan derlenir
(`app/src/main/cpp/lame`, ABIs: arm64-v8a / armeabi-v7a / x86_64, semboller gizli, 16 KB sayfa uyumlu).

| Katman | Dosya | Görev |
| --- | --- | --- |
| Native | `app/src/main/cpp/lame/**`, `config/config.h` | LAME 3.100 kaynağı (değiştirilmemiş, LGPL) |
| Native | `app/src/main/cpp/lame_jni.c` | İnce JNI sarmalayıcı: `nativeCreate/Encode/Flush/Close` |
| Native | `app/src/main/cpp/CMakeLists.txt` | Yalnızca kodlayıcı kaynakları, sabit bellek, 16 KB hizalama |
| Kodlayıcı | `data/convert/LameMp3Encoder.kt` | `Mp3Encoder` arayüzünün gerçek uygulaması (JVM'de `isAvailable=false`) |
| Çözücü | `data/convert/MediaCodecPcmDecoder.kt` | `MediaExtractor`+`MediaCodec` → 16-bit PCM (WAV için kodeksiz yol) |
| PCM | `data/convert/PcmAudio.kt` | Kanal indirgeme (mono/5.1 → stereo) ve akış tabanlı yeniden örnekleme (>48 kHz) |
| Hat | `data/convert/AudioConversionPipeline.kt` | Çöz → (normalize) → kodla → ID3 yaz; ilerleme/iptal/hata |
| Etiket | `data/convert/Id3TagWriter.kt` | ID3v2.3 (TIT2/TPE1/TALB/TYER, UTF-16 — Türkçe karakterler korunur) |
| Etiket | `data/convert/AudioMetadata.kt` | Kaynak etiketleri `MediaMetadataRetriever` ile okunur ve taşınır |
| Ayar | `domain/usecase/Mp3ConversionPolicy.kt` | `AudioSettings` → bit hızı/örnekleme eşlemesi |
| Ayar | `data/local/AudioSettingsStore.kt` | Ayarlar cihazda saklanır (arka plan işi doğru ayarla çalışır) |
| Yerel | `data/convert/LocalConversionImporter.kt` | SAF ile seçilen dosyayı akışla önbelleğe alır |
| Yerel | `ui/feature/LocalAudioViewModel.kt` + `LocalAudioScreen.kt` | Dosya seç → kuyruk → gerçek ilerleme |
| Kuyruk | `work/DirectAudioDownloadTaskExecutor.kt` | İndirme → dönüştürme → MediaStore (ilerleme %0-70 / %70-100) |
| Kuyruk | `work/QueueTaskExecutor.kt` | `LOCAL_CONVERSION` işleri gerçekten dönüştürülür; `CONVERSION_FAILED` nedeni |

### Akış ve sınırlar

1. **Kaynak türü** — yalnızca kullanıcının seçtiği yerel dosya (`LOCAL_CONVERSION`) veya izinli
   doğrudan ses bağlantısı (`DIRECT_AUDIO`). YouTube bağlantıları izin politikası tarafından reddedilir.
2. **Zaten MP3 ise yeniden kodlanmaz** — kalite kaybını önlemek için bayt kopyalama yapılır, ID3
   etiketleri olduğu gibi korunur.
3. **Akış tabanlı, sabit bellek** — PCM parçaları çözücü tamponu boyutundadır (≤ ~16 KB); MP3 çıktısı
   yeniden kullanılan tampona yazılır. 8.192.000 örneklik testte çıktı tamponu büyümez.
4. **Gerçek ilerleme** — dönüştürmede çözülen **ses süresi** oranı, indirmede **bayt** oranı kullanılır;
   kaynak süresi bilinmiyorsa ara yüzde uydurulmaz (iş bitince %100).
5. **İptal/hata** — `ensureActive()` her parçada kontrol edilir; iptalde veya hatada yarım kalan hedef
   dosya **silinir**. Hata mesajları Türkçe ve nedeni açıklar.
6. **Normalizasyon** — `AudioSettings.normalizeVolume` açıkken tepe (peak) tabanlı kazanç ölçülür
   (−1 dBFS hedefi, en fazla +6 dB); kapalıyken ses verisine dokunulmaz.

### Test kapsamı (JVM)

| Test | Kapsam |
| --- | --- |
| `AudioConversionPipelineTest` | M4A→MP3 dönüşümü, ayar→bit hızı eşlemesi, ID3 başlığı, MP3 passthrough, MP3 dışı çıkış reddi, kodlayıcı yokken sahte çıktı üretilmemesi, bozuk/desteklenmeyen dosya, kodlama hatası, iptal (yarım dosya silinir), ilerlemenin tek yönlü artması, normalizasyon kazancı, **500 parça / 8,19 M örnekte sabit bellek**, 96 kHz kaynak, 5.1 → stereo |
| `PcmAudioTest` | Mono→stereo, 5.1 indirgeme, kırpma, yeniden örnekleme oranı ve parçalı akışta uzunluk korunumu |
| `Id3TagWriterTest` | TIT2/TPE1/TALB/TYER çerçeveleri, Türkçe karakterler, boş alanların atlanması, syncsafe boyut, UTF-16 kodlama |
| `Mp3ConversionPolicyTest` | 128/192/320 kbps eşlemesi, MP3 dışı biçimde dönüştürme yok, JVM'de native kodlayıcı yokluğu |
| `DirectAudioConversionTest` | M4A bağlantısı → `.mp3` adı + `audio/mpeg` + ID3, MP3 bağlantısı yeniden kodlanmaz, kodlayıcı yoksa `CONVERSION_FAILED`, MP3 dışı ayarda özgün biçim korunur |
| `LocalAudioConversionTest` | Yerel M4A → MP3 + MediaStore, yerel MP3 kopyalanmaz, kodlayıcı yoksa açıklayıcı hata, ses olmayan dosya reddi, dönüştürme yapılandırılmamışsa 5. aşama davranışı |

### Cihazda elle doğrulama

1. **Yerel dosya**: ana menü → **Yerel ses dosyaları** → **Dosya seç** → bir M4A/WAV/OGG seçin.
   İşlem kuyruğa eklenir ve otomatik başlar; yüzde gerçek çözülen süreden artar.
2. **Çıktı doğrulama**: `adb shell content query --uri content://media/external/audio/media \
   --projection _display_name,mime_type,relative_path --where "relative_path LIKE '%Mp3 Toplu Indirici%'"`.
3. **Oynatma**: **İndirilenler** → **Oynat** ile MP3'ün açıldığını doğrulayın.
4. **Etiket**: `adb shell dumpsys media.audio_flinger` yerine dosyayı bir etiket okuyucuyla açın;
   başlık/sanatçı/albüm alanları kaynaktan taşınmış olmalı.
5. **İndirme + dönüştürme**: **Doğrudan ses bağlantısı** ekranında `.m4a` bir bağlantı indirin;
   kayıt `.mp3` uzantılı ve `audio/mpeg` türünde olmalı.
6. **İptal**: kuyruk ekranından işlemi duraklatın/silin; önbellekte yarım dosya kalmamalı
   (`adb shell run-as com.ozzkkk.mp3topluindirici ls cache/conversions`).
7. **Büyük dosya**: 1 saatlik bir M4A dönüştürün; `adb shell dumpsys meminfo com.ozzkkk.mp3topluindirici`
   ile bellek kullanımının dosya boyutuyla artmadığını doğrulayın.

### Lisans

LAME **LGPL-2.0+** altındadır. Kaynak bu depoda (`app/src/main/cpp/lame`, `COPYING`) ve lisans metni
APK içinde (`assets/licenses/lame-LGPL-2.0.txt`) bulunur; kütüphane ayrı bir `.so` olarak dinamik
yüklenir, böylece LGPL'nin yeniden bağlama koşulu sağlanır. Uygulamanın kendi kodu GPL değildir.

## 7. Aşama: Geçici dosya yönetimi ve çıktı adlandırma

Cihaz testinde (6. aşama) çıktının `Over_the_Horizon_1.mp3` adıyla kaydedilmesi iki sorunu ortaya
çıkardı: içe aktarılan geçici kopya iş sonunda silinmiyordu ve ad, MediaStore/önbellek çakışması
yüzünden bozuluyordu. Bu aşama yalnızca bu iki konuyu düzeltir; kuyruk/dönüştürme motoru değişmez.

### Yapılan düzeltmeler

| Konu | Önce | Şimdi |
| --- | --- | --- |
| Geçici kopya adı | `imports/<ad>_1.m4a` (çakışmada `_1`) | `imports/<iş-kimliği>/<kaynak adı>` — her iş kendi klasöründe, **ad birebir korunur** |
| Başarılı iş sonrası | Kopya önbellekte kalıyordu | Kopya silinir, boş iş klasörü de temizlenir |
| İptal / hata sonrası | Kopya kalıyordu | `finally` bloğunda silinir (iptal ve kalıcı hata dahil) |
| Süreç ölümü (uygulama çökmesi) | Yalnızca 24 saatten eskiler açılışta | `TempFileJanitor`: 24 saatten eskiler **her durumda**, kuyrukta referansı olmayanlar 1 saat sonra silinir |
| Çıktı adı | MediaStore'un belirsiz otomatik yeniden adlandırması | `OutputFileName`: `parça.mp3` → `parça (1).mp3` → `parça (2).mp3` (üzerine asla yazılmaz) |
| Kullanıcı kaynak dosyası | — | **Hiçbir koşulda silinmez**: temizleyici yalnızca `cache/imports/` altındaki yolları siler (kanonik yol denetimi) |

### Dosyalar

| Dosya | Görev |
| --- | --- |
| `data/convert/LocalConversionImporter.kt` | İş başına klasör, ad koruma, güvenli silme (`LocalTempFileCleaner`), eski kopya temizliği |
| `data/convert/TempFileJanitor.kt` | Saf temizleme politikası (yaş + kuyruk referansı) |
| `data/convert/OutputFileName.kt` | Saf adlandırma politikası (çakışmada güvenli numaralandırma) |
| `work/QueueTaskExecutor.kt` | Başarı/iptal/hata sonrası geçici kopya temizliği, ad korunarak kayıt |
| `data/download/AudioFileSaver.kt` | MediaStore çakışma denetimi (`RELATIVE_PATH` sorgusu), Android 8–9'da atomik `createNewFile()` |
| `di/AppContainer.kt` | Açılış temizliği: kuyrukta etkin işlerin kaynakları korunur |

### Test kapsamı (JVM)

| Test | Kapsam |
| --- | --- |
| `OutputFileNameTest` | Ad koruma, `(1)`/`(2)` numaralandırma, dolu numaraların atlanması, büyük/küçük harf duyarsızlığı, uzantısız ad, çok noktalı ad, üst sınır |
| `TempFileJanitorTest` | Etkin işin dosyası korunur, sahipsiz genç dosya korunur, sahipsiz eski dosya silinir, çok eski dosya referansla birlikte silinir, açılışta gerçek silme |
| `LocalAudioTempCleanupTest` | Başarı sonrası kopya silinir + kullanıcı dosyası korunur, aynı adlı iki farklı kaynak → `parca.mp3` / `parca (1).mp3`, hata sonrası temizlik, iptal sonrası temizlik, MP3 kaynağının kopyası da temizlenir, temizleyici yokken silme yok |

### Cihazda doğrulanması gerekenler (bu aşamada otomatik test edilemez)

- MediaStore `RELATIVE_PATH` sorgusunun gerçek cihazda doğru adları döndürmesi (JVM'de Android API yok).
- Aynı adlı iki dosyanın kitaplıkta `parça.mp3` ve `parça (1).mp3` olarak görünmesi.
- Android 8–9 yolunda `createNewFile()` ile çakışmasız kayıt.
- Uygulama zorla kapatıldıktan sonra açılışta `cache/imports` altında eski kopya kalmaması:
  `adb shell run-as com.ozzkkk.mp3topluindirici ls cache/imports`.

## Cihaz doğrulamaları (issue #3) ve APK güncelleme uyumluluğu

### Cihaz testlerini çalıştırma

CI'da emülatör yok; cihaz testleri **elle** çalıştırılır. Tüm doğrulamalar tek komutla yapılır:

```bash
# Cihazı bağlayın (USB hata ayıklama açık) ve kurulumun üzerine yazılmasına izin verin.
./gradlew connectedDebugAndroidTest
```

| Test sınıfı | Doğruladığı şey |
| --- | --- |
| `LameEncoderDeviceTest` | Gerçek LAME kütüphanesi yükleniyor, sürüm bildiriyor, geçerli MPEG çerçevesi üretiyor; iki oturum aynı anda bağımsız kodluyor; geçersiz yapılandırma hata veriyor |
| `Id3TagDeviceTest` | ID3v2.3 etiketleri (Türkçe karakterler dahil) yazılıyor ve **sistem** (`MediaMetadataRetriever`) tarafından okunuyor; kaynakta olmayan alanlar uydurulmuyor |
| `MediaStoreSaverDeviceTest` | **Aynı adlı iki kayıt** `X.mp3` / `X (1).mp3` olarak kaydediliyor, üzerine yazılmıyor, içerikler ayrı ayrı okunuyor, satırlar MediaStore sorgusunda görünüyor |
| `ConversionPipelineDeviceTest` | Gerçek `MediaExtractor`/`MediaCodec` (WAV) → gerçek LAME → ID3: çıktı çalınabilir, süre okunuyor; MP3 kaynağı yeniden kodlanmıyor; bozuk dosya açık hata veriyor |
| `TempFileGuardDeviceTest` | Yalnızca `cache/imports` altındaki kopyalar siliniyor, kullanıcı dosyası korunuyor; açılış temizliği eski kopyaları siliyor, kuyrukta referanslı olanı koruyor |

> Bu testler bu depoda **henüz çalıştırılmadı** (geliştirme ortamında cihaz yok). Sonuçlar PR #2
> yorumlarında "doğrulanmadı" olarak işaretlenmiştir; cihazda çalıştırıldıktan sonra güncellenir.

### APK güncelleme uyumluluğu (her sürümde)

Android, bir uygulamanın güncellenebilmesi için yeni APK'nın **aynı sertifikayla** imzalanmasını
zorunlu tutar. Bu yüzden tek ve kalıcı bir yükleme anahtarı kullanılır; anahtar depoda tutulmaz.

| Kural | Nasıl sağlanıyor |
| --- | --- |
| `applicationId` sabit | `com.ozzkkk.mp3topluindirici`; CI APK'dan okuyup karşılaştırır, farklıysa **başarısız** |
| Aynı imzalama anahtarı | GitHub Secret `ANDROID_KEYSTORE_BASE64`'ten çözülen anahtar depoya `MP3_KEYSTORE_PATH` ile verilir. Secret yoksa CI **başarısız** olur; geçici/otomatik üretilen anahtar kullanılmaz |
| İmza doğrulaması (zorunlu) | APK'nın sertifika SHA-256'sı `ANDROID_CERT_SHA256` secret'ı veya `.github/signing/expected-cert-sha256.txt` ile karşılaştırılır; farklıysa/ tanımsızsa **başarısız** |
| `versionCode` artırılır | `versionCode`, kaynakla ve `main` dalındaki değerle karşılaştırılır; `main`'den büyük değilse **başarısız** |
| Kaldırmadan üstüne kurulum | Cihazda doğrulanır: `adb install -r app-debug.apk` (veriler korunur) |

Kurulum adımları: [`.github/signing/README.md`](.github/signing/README.md) — anahtar kendi
bilgisayarınızda üretilir, base64 olarak secret'a eklenir, parmak izi sabitlenir. Anahtar veya parola
sohbete/depoya yazılmaz.

### İmza doğrulama araçları

| Betik | Ne yapar |
| --- | --- |
| `tools/imza-karsilastir.sh eski.apk yeni.apk` | APK'ların sertifika SHA-256'larını yazdırır, aynıysa "üstüne kurulabilir" der; farklıysa çıkış kodu 1 |
| `tools/cihaz-imza.sh [yeni.apk]` | Telefonda kurulu sürümü, kurulum/güncelleme tarihini ve (debuggable olduğu için) kurulu APK'nın sertifikasını okur; isteğe bağlı olarak verilen APK ile karşılaştırır |

Her iki betik de yalnızca **okuma** yapar: veri silmez, uygulama kaldırmaz.

Yerel derlemelerde bu secret yoktur; Gradle yerel debug anahtarını kullanır. Bu yüzden **yerel APK ile
CI APK'sı arasında** imza farkı olur: cihazda güncelleme testi hep aynı kaynaktan gelen APK'larla
yapılmalıdır.

## Yol haritası

- [x] 1. Aşama: Proje altyapısı, Türkçe arayüz, menüler, mimari, CI
- [x] 2. Aşama: YouTube Data API liste okuma, parça seçimi, Room kuyruğu, WorkManager altyapısı
- [x] 3. Aşama: Kuyruk işlem motoru (planlama, ilerleme, duraklat/devam, hata mesajları)
- [x] 4. Aşama: İzinli kaynaklar için gerçek ses indirme, MediaStore kaydı, otomatik yeniden deneme
- [x] 5. Aşama: Doğrudan ses bağlantısı ekleme (menü, doğrulama, gerçek boyut, kuyruk, indirilenler listesi)
- [x] 6. Aşama: MP3 dönüştürme altyapısı (MediaCodec → LAME/JNI, ID3 etiketleme, ayarların bağlanması)
- [x] 7. Aşama: Geçici dosya yönetimi ve güvenli çıktı adlandırma
- [ ] 8. Aşama: Gelişmiş ses düzenleme (kesme/birleştirme) ve gelişmiş kuyruk yönetimi
