#!/usr/bin/env bash
# İki (veya daha fazla) APK'nın imza sertifikasını karşılaştırır.
#
# Kullanım:
#   tools/imza-karsilastir.sh eski.apk yeni.apk
#
# Çıkış kodu: 0 → bütün APK'lar aynı sertifikayla imzalanmış (güncelleme uyumlu)
#             1 → sertifikalar farklı (APK öncekinin üzerine kurulamaz)
#             2 → karşılaştırma yapılamadı (apksigner bulunamadı, dosya yok …)
set -uo pipefail

if [ "$#" -lt 2 ]; then
  echo "Kullanım: $0 <apk1> <apk2> [apk3 …]" >&2
  exit 2
fi

find_apksigner() {
  if command -v apksigner >/dev/null 2>&1; then
    command -v apksigner
    return 0
  fi
  local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  if [ -n "$sdk" ] && [ -d "$sdk/build-tools" ]; then
    # En yeni build-tools sürümünü kullan.
    ls -d "$sdk"/build-tools/* 2>/dev/null | sort -V | tail -n 1 | sed 's#$#/apksigner#'
    return 0
  fi
  return 1
}

APKSIGNER=$(find_apksigner)
if [ -z "${APKSIGNER:-}" ] || [ ! -x "$APKSIGNER" ]; then
  echo "apksigner bulunamadı. Android SDK build-tools kurun veya PATH'e ekleyin." >&2
  exit 2
fi

declare -a DIGESTS=()
STATUS=0

for apk in "$@"; do
  if [ ! -f "$apk" ]; then
    echo "Dosya yok: $apk" >&2
    exit 2
  fi
  digest=$("$APKSIGNER" verify --print-certs "$apk" 2>/dev/null \
    | sed -n 's/.*certificate SHA-256 digest: *//p' | head -n 1 | tr -d '[:space:]')
  if [ -z "$digest" ]; then
    echo "Okunamadı: $apk (imzasız veya bozuk olabilir)" >&2
    STATUS=2
    continue
  fi
  DIGESTS+=("$digest")
  printf '%-50s %s\n' "$apk" "$digest"
done

if [ "${#DIGESTS[@]}" -lt 2 ]; then
  exit "$STATUS"
fi

first="${DIGESTS[0]}"
for digest in "${DIGESTS[@]:1}"; do
  if [ "$digest" != "$first" ]; then
    echo
    echo "SONUÇ: sertifikalar FARKLI → bu APK'lar birbirinin üzerine kurulamaz."
    exit 1
  fi
done

echo
echo "SONUÇ: sertifikalar AYNI → APK'lar birbirinin üzerine kurulabilir (veriler korunur)."
exit 0
