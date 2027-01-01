#!/usr/bin/env bash
# Telefonda kurulu uygulamanın sürümünü ve imza sertifikasını okur.
#
# Kullanım:
#   tools/cihaz-imza.sh                 # kurulu uygulama
#   tools/cihaz-imza.sh yeni.apk        # kurulu uygulama ile verilen APK'yı karşılaştır
#
# Not: Kurulu uygulama debuggable (debug derleme) olduğu için APK'sı `run-as` ile okunabilir.
# Hiçbir veri silinmez, uygulama kaldırılmaz; yalnızca okuma yapılır.
set -uo pipefail

PKG="com.ozzkkk.mp3topluindirici"
TMP_APK="${TMPDIR:-/tmp}/telefon-$PKG.apk"

if ! command -v adb >/dev/null 2>&1; then
  echo "adb bulunamadı. Android platform-tools kurun." >&2
  exit 2
fi
if ! adb get-state >/dev/null 2>&1; then
  echo "Bağlı cihaz yok. USB hata ayıklamayı açıp cihazı bağlayın." >&2
  exit 2
fi

echo "== Kurulu paket bilgisi =="
adb shell dumpsys package "$PKG" 2>/dev/null | grep -E "versionCode|versionName|firstInstallTime|lastUpdateTime|signatures" | sed 's/^[[:space:]]*//' || {
  echo "Paket kurulu görünmüyor: $PKG" >&2
  exit 2
}

APK_PATH=$(adb shell pm path "$PKG" 2>/dev/null | sed -n 's/^package://p' | head -n 1 | tr -d '\r')
if [ -z "$APK_PATH" ]; then
  echo "Kurulu APK yolu okunamadı." >&2
  exit 2
fi
echo
echo "== Kurulu APK: $APK_PATH =="

if adb exec-out run-as "$PKG" cat "$APK_PATH" > "$TMP_APK" 2>/dev/null && [ -s "$TMP_APK" ]; then
  echo "Kurulu APK çekildi: $TMP_APK ($(wc -c < "$TMP_APK") bayt)"
else
  rm -f "$TMP_APK"
  if adb pull "$APK_PATH" "$TMP_APK" >/dev/null 2>&1 && [ -s "$TMP_APK" ]; then
    echo "Kurulu APK çekildi (adb pull): $TMP_APK"
  else
    echo "Kurulu APK okunamadı (cihaz kısıtlaması). Karşılaştırma için:" >&2
    echo "  adb install -r <yeni.apk>   # hata metni imza uyuşmazlığını gösterir" >&2
    exit 2
  fi
fi

if [ "$#" -ge 1 ]; then
  SCRIPT_DIR=$(cd "$(dirname "$0")" && pwd)
  echo
  exec "$SCRIPT_DIR/imza-karsilastir.sh" "$TMP_APK" "$1"
fi
