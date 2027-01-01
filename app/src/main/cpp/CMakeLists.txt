cmake_minimum_required(VERSION 3.22.1)

project(mp3lame_jni LANGUAGES C)

# ---------------------------------------------------------------------------
# LAME 3.100 (MP3 kodlayıcı) — yalnızca kodlayıcı kaynakları derlenir.
# Not: fft.c, "vector/lame_intrin.h" başlığını koşullu olarak include eder; başlık dizinde
# tutulur, x86 SIMD kaynağı (vector/lame_intrin.c) derlenmez.
# Kaynak dosyalar app/src/main/cpp/lame/ altında, değiştirilmeden taşınır
# (LGPL-2.0+; bkz. lame/COPYING ve lame/PROVENANCE.md).
# ---------------------------------------------------------------------------
set(LAME_DIR "${CMAKE_CURRENT_SOURCE_DIR}/lame")

set(LAME_SOURCES
    "${LAME_DIR}/libmp3lame/VbrTag.c"
    "${LAME_DIR}/libmp3lame/bitstream.c"
    "${LAME_DIR}/libmp3lame/encoder.c"
    "${LAME_DIR}/libmp3lame/fft.c"
    "${LAME_DIR}/libmp3lame/gain_analysis.c"
    "${LAME_DIR}/libmp3lame/id3tag.c"
    "${LAME_DIR}/libmp3lame/lame.c"
    "${LAME_DIR}/libmp3lame/newmdct.c"
    "${LAME_DIR}/libmp3lame/presets.c"
    "${LAME_DIR}/libmp3lame/psymodel.c"
    "${LAME_DIR}/libmp3lame/quantize.c"
    "${LAME_DIR}/libmp3lame/quantize_pvt.c"
    "${LAME_DIR}/libmp3lame/reservoir.c"
    "${LAME_DIR}/libmp3lame/set_get.c"
    "${LAME_DIR}/libmp3lame/tables.c"
    "${LAME_DIR}/libmp3lame/takehiro.c"
    "${LAME_DIR}/libmp3lame/util.c"
    "${LAME_DIR}/libmp3lame/vbrquantize.c"
    "${LAME_DIR}/libmp3lame/version.c"
)

add_library(mp3lame_jni SHARED
    ${LAME_SOURCES}
    "${CMAKE_CURRENT_SOURCE_DIR}/lame_jni.c"
)

target_include_directories(mp3lame_jni PRIVATE
    "${LAME_DIR}/include"
    "${LAME_DIR}/libmp3lame"
    "${CMAKE_CURRENT_SOURCE_DIR}/config"
)

target_compile_definitions(mp3lame_jni PRIVATE
    HAVE_CONFIG_H
    NDEBUG
)

# LAME 3.100 kaynağı eski C alışkanlıkları taşır; uyarıları susturan bayraklar
# dahil edilir (davranışı değiştirmez, yalnızca derleme gürültüsünü azaltır).
target_compile_options(mp3lame_jni PRIVATE
    -O3
    -fPIC
    -fvisibility=hidden
    -fno-strict-aliasing
    -ffunction-sections
    -fdata-sections
    -Wno-unused-parameter
    -Wno-sign-compare
    -Wno-deprecated-non-prototype
    -Wno-tautological-pointer-compare
    -Wno-absolute-value
    -Wno-shift-negative-value
)

target_link_libraries(mp3lame_jni PRIVATE m)

# Android 15+ 16 KB sayfa boyutu uyumu ve kullanılmayan bölümlerin atılması.
target_link_options(mp3lame_jni PRIVATE
    -Wl,--gc-sections
    -Wl,-z,max-page-size=16384
)
