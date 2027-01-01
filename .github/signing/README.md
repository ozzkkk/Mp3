# İmza anahtarı kurulumu (güncelleme uyumluluğu için zorunlu)

Android, bir uygulamanın güncellenebilmesi için yeni APK'nın **aynı sertifikayla** imzalanmasını
zorunlu tutar. Anahtar depoya konmaz; GitHub Secret'ından base64 olarak okunur.

## Neden gerekli oldu

Bu depoda CI, her çalıştırmada AGP'nin **geçici** debug anahtarını üretiyordu. Bu yüzden ardışık
sürümler farklı sertifikalarla imzalanıyor ve APK'lar öncekinin üzerine kurulamıyordu
(`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Çözüm: tek, kalıcı bir yükleme anahtarı ve zorunlu parmak izi
doğrulaması.


## 0) Önce: telefondaki kurulumun anahtarı sizde olabilir

Telefondaki uygulama **kendi bilgisayarınızda** derlenmiş bir APK'dan geldiyse, imza anahtarı
`~/.android/debug.keystore` dosyasıdır ve sizde duruyor demektir. Bu durumda CI'ya bu anahtarı
vererek **kaldırmadan güncelleme** sağlanabilir. Kontrol:

```bash
# 1) Telefondaki kurulumun sertifikası
tools/cihaz-imza.sh                # kurulu sürümü ve kurulu APK'nın sertifika SHA-256'sını yazar

# 2) Yerel debug anahtarınızın sertifikası
keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android \
  | grep SHA256
```

İki değer **aynıysa** aşağıdaki secret'lar bu anahtarla kurulur (dosya depoya eklenmez):

```bash
base64 -w0 ~/.android/debug.keystore > yerel-debug.b64
gh secret set ANDROID_KEYSTORE_BASE64 < yerel-debug.b64
gh secret set ANDROID_KEYSTORE_PASSWORD --body android
gh secret set ANDROID_KEY_ALIAS --body androiddebugkey
gh secret set ANDROID_KEY_PASSWORD --body android
gh secret set ANDROID_CERT_SHA256 --body <1. adımdaki parmak izi>
rm yerel-debug.b64
```

Değerler **farklıysa** telefondaki kurulumun özel anahtarı bu makinede yoktur; o kurulumun üzerine
kurulabilecek bir APK üretilemez. Bu durum gizlenmez ve "güncelleme uyumlu" denmez.

## 1) Anahtarı yalnızca kendi bilgisayarınızda oluşturun

Anahtarı **sohbete, depoya veya bir yapıştırma sitesine** koymayın. Aşağıdaki komut dosyayı yerelde
üretir (anahtar deposu ve parolalar yalnızca sizde kalır):

```bash
keytool -genkeypair -v \
  -keystore yukleme.jks \
  -storetype PKCS12 \
  -keyalg RSA -keysize 4096 -validity 10950 \
  -alias yukleme
```

- `-validity 10950` ≈ 30 yıl: güncellemeler uzun süre aynı anahtarla imzalanabilsin.
- Parolayı güvenli bir parola yöneticisinde saklayın; kaybı, uygulamanın bir daha güncellenememesi
  demektir.

Parmak izini hemen not edin (CI'ya bu değer verilecek):

```bash
keytool -list -v -keystore yukleme.jks -alias yukleme | grep SHA256
```

## 2) Secret'ları ekleyin

```bash
base64 -w0 yukleme.jks > yukleme.jks.b64

gh secret set ANDROID_KEYSTORE_BASE64   < yukleme.jks.b64   # anahtar deposu (base64)
gh secret set ANDROID_KEYSTORE_PASSWORD                      # anahtar deposu parolası
gh secret set ANDROID_KEY_ALIAS  --body yukleme              # alias
gh secret set ANDROID_KEY_PASSWORD                           # anahtar parolası (PKCS12'de deposuyla aynı)
gh secret set ANDROID_CERT_SHA256 --body <64 karakterlik hex> # beklenen sertifika parmak izi
```

`yukleme.jks` ve `yukleme.jks.b64` dosyalarını işiniz bitince silin; güvenli bir yerde yalnızca
şifreli bir kopyasını saklayın.

## 3) CI neyi doğrular

| Kontrol | Davranış |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` var mı | Yoksa derleme **başarısız** (geçici anahtarla dağıtım yok) |
| APK sertifikası = beklenen parmak izi | Farklıysa derleme **başarısız** |
| `applicationId` | `com.ozzkkk.mp3topluindirici` değilse **başarısız** |
| `versionCode` | Kaynakla uyuşmazsa veya `main` dalındakinden büyük değilse **başarısız** |

Yerel derlemede bu secret'lar yoktur; Gradle AGP'nin yerel debug anahtarını kullanır. Yerel APK ile CI
APK'sı arasında imza farkı olur, bu yüzden cihazda güncelleme denemesi **hep aynı kaynaktan** gelen
APK'larla yapılmalıdır.
