# LAME 3.100 — kaynak kökeni ve lisans bilgisi

Bu dizindeki dosyalar **LAME 3.100 MP3 kodlayıcısının** kaynak dosyalarıdır ve projeye
**değiştirilmeden** alınmıştır. `libmp3lame/vector/` dizinindeki x86 SIMD kaynağı derlenmez
(`fft.c` tarafından koşullu olarak `#include` edilen başlık olduğu için dizinde tutulur).

| Alan | Değer |
| --- | --- |
| Proje | LAME (LAME Ain't an MP3 Encoder) 3.100 |
| Resmî site | https://lame.sourceforge.io/ |
| Alındığı yer | `https://github.com/nedhuohuo/android-lame-mp3` · `native/third_party/lame-3.100` · commit `5b42f14` |
| Lisans | **GNU LGPL 2.0 veya üzeri** — tam metin: `COPYING` |
| Kullanım | Yalnızca MP3 **kodlama** (`libmp3lame`); MP3 çözücü (`mpglib`) dahil edilmez |

## Neden bu dizinde?

LGPL, ikili (`.so`) dağıtımında **kaynak kodun erişilebilir olmasını** ve kullanıcının kütüphaneyi
değiştirip yeniden bağlayabilmesini şart koşar. Kaynak bu depoda tutulduğu için uygulama ile birlikte
dağıtılan `libmp3lame_jni.so` için bu koşul sağlanır. Lisans metni ayrıca APK içinde
`assets/licenses/lame-LGPL-2.0.txt` olarak bulunur.

## Yapılan yerel değişiklikler

- `app/src/main/cpp/config/config.h`: Android/Bionic için hazırlanmış yapılandırma başlığı
  (LAME'in `configure` çıktısının Android karşılığı; çok örnekli kullanım için `USE_FAST_LOG` ve
  `TAKEHIRO_IEEE754_HACK` kapalı).
- `app/src/main/cpp/lame_jni.c`: projeye ait JNI sarmalayıcı (LAME kaynağı değildir).
- `app/src/main/cpp/CMakeLists.txt`: yalnızca kodlayıcı dosyalarını derler.

LAME kaynağının kendisinde **hiçbir değişiklik yapılmamıştır**.
