/*
 * MP3-Kodierung mit LAME 3.100 (LGPL-2.0+, siehe third_party/lame/COPYING).
 * Kern ohne JNI (auf dem Rechner testbar) plus JNI-Brücke für Mp3Encoder.kt.
 */
#include <stdlib.h>
#include <string.h>
#include "lame.h"
#include "mp3_encoder.h"

ve_mp3 *ve_mp3_open(int sample_rate, int channels, int bitrate_kbps) {
    lame_global_flags *gf = lame_init();
    if (!gf) return NULL;
    lame_set_in_samplerate(gf, sample_rate);
    lame_set_out_samplerate(gf, sample_rate);
    lame_set_num_channels(gf, channels);
    lame_set_mode(gf, channels == 1 ? MONO : JOINT_STEREO);
    lame_set_VBR(gf, vbr_off); /* konstante Bitrate wie eingestellt */
    lame_set_brate(gf, bitrate_kbps);
    lame_set_quality(gf, 2);   /* hohe Qualität (0 = beste, 9 = schnellste) */
    lame_set_bWriteVbrTag(gf, 1); /* LAME/Info-Kopf: Länge und Encoder-Verzögerung für lückenlose Wiedergabe */
    if (lame_init_params(gf) < 0) {
        lame_close(gf);
        return NULL;
    }
    ve_mp3 *enc = (ve_mp3 *) calloc(1, sizeof(ve_mp3));
    enc->gf = gf;
    enc->channels = channels;
    return enc;
}

int ve_mp3_encode(ve_mp3 *enc, const float *pcm, int frames, unsigned char *out, int out_size) {
    if (enc->channels == 2) {
        return lame_encode_buffer_interleaved_ieee_float(enc->gf, pcm, frames, out, out_size);
    }
    return lame_encode_buffer_ieee_float(enc->gf, pcm, pcm, frames, out, out_size);
}

int ve_mp3_flush(ve_mp3 *enc, unsigned char *out, int out_size) {
    return lame_encode_flush(enc->gf, out, out_size);
}

int ve_mp3_tag(ve_mp3 *enc, unsigned char *out, int out_size) {
    return (int) lame_get_lametag_frame(enc->gf, out, (size_t) out_size);
}

int ve_mp3_delay(ve_mp3 *enc) {
    return lame_get_encoder_delay(enc->gf);
}

void ve_mp3_close(ve_mp3 *enc) {
    if (!enc) return;
    lame_close(enc->gf);
    free(enc);
}

#ifdef __ANDROID__
#include <jni.h>

#define FN(name) Java_com_tingeltangel_videoeditor_engine_android_export_Mp3Native_##name

JNIEXPORT jlong JNICALL FN(nativeOpen)(JNIEnv *env, jclass cls, jint rate, jint channels, jint kbps) {
    return (jlong) (intptr_t) ve_mp3_open(rate, channels, kbps);
}

JNIEXPORT jint JNICALL FN(nativeEncode)(JNIEnv *env, jclass cls, jlong handle, jfloatArray pcm, jint frames, jbyteArray out) {
    ve_mp3 *enc = (ve_mp3 *) (intptr_t) handle;
    jfloat *in = (*env)->GetFloatArrayElements(env, pcm, NULL);
    jbyte *dst = (*env)->GetByteArrayElements(env, out, NULL);
    int n = ve_mp3_encode(enc, in, frames, (unsigned char *) dst, (*env)->GetArrayLength(env, out));
    (*env)->ReleaseByteArrayElements(env, out, dst, 0);
    (*env)->ReleaseFloatArrayElements(env, pcm, in, JNI_ABORT);
    return n;
}

JNIEXPORT jint JNICALL FN(nativeFlush)(JNIEnv *env, jclass cls, jlong handle, jbyteArray out) {
    ve_mp3 *enc = (ve_mp3 *) (intptr_t) handle;
    jbyte *dst = (*env)->GetByteArrayElements(env, out, NULL);
    int n = ve_mp3_flush(enc, (unsigned char *) dst, (*env)->GetArrayLength(env, out));
    (*env)->ReleaseByteArrayElements(env, out, dst, 0);
    return n;
}

JNIEXPORT jint JNICALL FN(nativeTag)(JNIEnv *env, jclass cls, jlong handle, jbyteArray out) {
    ve_mp3 *enc = (ve_mp3 *) (intptr_t) handle;
    jbyte *dst = (*env)->GetByteArrayElements(env, out, NULL);
    int n = ve_mp3_tag(enc, (unsigned char *) dst, (*env)->GetArrayLength(env, out));
    (*env)->ReleaseByteArrayElements(env, out, dst, 0);
    return n;
}

JNIEXPORT jint JNICALL FN(nativeDelay)(JNIEnv *env, jclass cls, jlong handle) {
    return ve_mp3_delay((ve_mp3 *) (intptr_t) handle);
}

JNIEXPORT void JNICALL FN(nativeClose)(JNIEnv *env, jclass cls, jlong handle) {
    ve_mp3_close((ve_mp3 *) (intptr_t) handle);
}

JNIEXPORT jstring JNICALL FN(nativeVersion)(JNIEnv *env, jclass cls) {
    return (*env)->NewStringUTF(env, get_lame_version());
}
#endif
