/*
 * LAME 3.100 için ince JNI sarmalayıcı (MP3 kodlama).
 *
 * Tasarım ilkeleri:
 *  - Akış tabanlı: her çağrı yalnızca verilen PCM parçasını kodlar; tüm dosya belleğe alınmaz.
 *  - Sabit bellek: çıktı, çağıran tarafından sağlanan yeniden kullanılabilir bayt tamponuna yazılır.
 *  - İptal/iş birliği Kotlin katmanında yapılır (JNI kilidi tutulmaz).
 *
 * Bu dosya projeye aittir; LAME kaynağı (app/src/main/cpp/lame/) değiştirilmemiştir.
 */

#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "lame.h"

/* Kotlin tarafındaki sınıf: com.ozzkkk.mp3topluindirici.data.convert.LameNativeBridge */
#define JNI_FN(name) \
    Java_com_ozzkkk_mp3topluindirici_data_convert_LameNativeBridge_##name

/* LAME'in bir çağrıda üretebileceği en kötü durum çıktı boyutu. */
static int max_output_bytes(int samples_per_channel) {
    /* LAME dokümantasyonu: 1.25 * num_samples + 7200 bayt */
    return (int)((double)samples_per_channel * 1.25 + 7200.0);
}

JNIEXPORT jstring JNICALL
JNI_FN(nativeVersion)(JNIEnv *env, jobject thiz) {
    (void)thiz;
    return (*env)->NewStringUTF(env, get_lame_version());
}

JNIEXPORT jint JNICALL
JNI_FN(nativeMaxOutputBytes)(JNIEnv *env, jobject thiz, jint samplesPerChannel) {
    (void)env;
    (void)thiz;
    if (samplesPerChannel <= 0) return 0;
    return (jint)max_output_bytes((int)samplesPerChannel);
}

JNIEXPORT jlong JNICALL
JNI_FN(nativeCreate)(
        JNIEnv *env, jobject thiz,
        jint inSampleRate, jint outSampleRate, jint channels,
        jint bitrateKbps, jint quality) {
    (void)env;
    (void)thiz;

    if (inSampleRate < 8000 || inSampleRate > 48000) return 0;
    if (outSampleRate <= 0) outSampleRate = inSampleRate;
    if (channels != 1 && channels != 2) return 0;
    if (bitrateKbps < 8 || bitrateKbps > 320) return 0;

    lame_t gfp = lame_init();
    if (gfp == NULL) return 0;

    if (lame_set_in_samplerate(gfp, inSampleRate) < 0) goto fail;
    if (lame_set_out_samplerate(gfp, outSampleRate) < 0) goto fail;
    if (lame_set_num_channels(gfp, channels) < 0) goto fail;
    if (lame_set_mode(gfp, channels == 1 ? MONO : JOINT_STEREO) < 0) goto fail;

    /* Kullanıcı bit hızı seçimi birebir uygulanır (CBR). */
    if (lame_set_VBR(gfp, vbr_off) < 0) goto fail;
    if (lame_set_brate(gfp, bitrateKbps) < 0) goto fail;
    /* quality 2 = yüksek kalite / makul hız (LAME önerisi). */
    if (lame_set_quality(gfp, quality) < 0) goto fail;

    /* ID3 etiketleri uygulama tarafından yazılır; LAME kendi etiketini eklemesin. */
    lame_set_write_id3tag_automatic(gfp, 0);
    lame_set_bWriteVbrTag(gfp, 0);

    if (lame_init_params(gfp) < 0) goto fail;

    return (jlong)(intptr_t)gfp;

fail:
    lame_close(gfp);
    return 0;
}

JNIEXPORT jint JNICALL
JNI_FN(nativeEncode)(
        JNIEnv *env, jobject thiz,
        jlong handle, jshortArray pcm, jint offset, jint length,
        jbyteArray out, jint outOffset) {
    (void)thiz;

    lame_t gfp = (lame_t)(intptr_t)handle;
    if (gfp == NULL || pcm == NULL || out == NULL) return -1;
    if (offset < 0 || length <= 0) return 0;

    const jint outCapacity = (*env)->GetArrayLength(env, out) - outOffset;
    if (outCapacity <= 0) return -1;

    jshort *samples = (*env)->GetShortArrayElements(env, pcm, NULL);
    if (samples == NULL) return -1;
    jbyte *outBytes = (*env)->GetByteArrayElements(env, out, NULL);
    if (outBytes == NULL) {
        (*env)->ReleaseShortArrayElements(env, pcm, samples, JNI_ABORT);
        return -1;
    }

    int channels = lame_get_num_channels(gfp);
    int written;
    if (channels == 1) {
        written = lame_encode_buffer(
                gfp, samples + offset, samples + offset,
                length, (unsigned char *) (outBytes + outOffset), outCapacity);
    } else {
        written = lame_encode_buffer_interleaved(
                gfp, samples + offset, length / 2,
                (unsigned char *) (outBytes + outOffset), outCapacity);
    }

    (*env)->ReleaseShortArrayElements(env, pcm, samples, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, out, outBytes, 0);
    return (jint)written;
}

JNIEXPORT jint JNICALL
JNI_FN(nativeFlush)(
        JNIEnv *env, jobject thiz,
        jlong handle, jbyteArray out) {
    (void)thiz;

    lame_t gfp = (lame_t)(intptr_t)handle;
    if (gfp == NULL || out == NULL) return -1;

    const jint outCapacity = (*env)->GetArrayLength(env, out);
    if (outCapacity <= 0) return -1;

    jbyte *outBytes = (*env)->GetByteArrayElements(env, out, NULL);
    if (outBytes == NULL) return -1;

    int written = lame_encode_flush(gfp, (unsigned char *) outBytes, outCapacity);

    (*env)->ReleaseByteArrayElements(env, out, outBytes, 0);
    return (jint)written;
}

JNIEXPORT void JNICALL
JNI_FN(nativeClose)(JNIEnv *env, jobject thiz, jlong handle) {
    (void)env;
    (void)thiz;
    lame_t gfp = (lame_t)(intptr_t)handle;
    if (gfp != NULL) {
        lame_close(gfp);
    }
}
