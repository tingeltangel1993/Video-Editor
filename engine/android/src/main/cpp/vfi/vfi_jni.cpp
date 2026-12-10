// JNI-Anbindung der Bildinterpolation (Kotlin: engine/android/vfi/RifeNative.kt).
// Bilder kommen als direkte ByteBuffer (RGBA, w×h, dicht gepackt).
#include <android/log.h>
#include <jni.h>

#include <cstring>
#include <string>

#include "vfi_core.h"

#define TAG "Interpolation"

static uint8_t* address(JNIEnv* env, jobject buffer, size_t needed) {
    if (!buffer) return nullptr;
    void* p = env->GetDirectBufferAddress(buffer);
    jlong capacity = env->GetDirectBufferCapacity(buffer);
    if (!p || capacity < (jlong)needed) return nullptr;
    return (uint8_t*)p;
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_tingeltangel_videoeditor_engine_android_vfi_RifeNative_nativeCreate(JNIEnv* env, jclass, jstring modelDir, jboolean preferGpu, jint threads, jobjectArray infoOut) {
    const char* dir = env->GetStringUTFChars(modelDir, nullptr);
    std::string info;
    VfiEngine* engine = vfi_create(dir, preferGpu, threads, info);
    env->ReleaseStringUTFChars(modelDir, dir);
    __android_log_print(engine ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR, TAG, "RIFE v4.6 %s: %s", engine ? "geladen" : "nicht ladbar", info.c_str());
    if (infoOut && env->GetArrayLength(infoOut) > 0) {
        jstring s = env->NewStringUTF(info.c_str());
        env->SetObjectArrayElement(infoOut, 0, s);
    }
    return (jlong)(intptr_t)engine;
}

JNIEXPORT jboolean JNICALL
Java_com_tingeltangel_videoeditor_engine_android_vfi_RifeNative_nativeUsesGpu(JNIEnv*, jclass, jlong handle) {
    return vfi_uses_gpu((VfiEngine*)(intptr_t)handle);
}

JNIEXPORT jint JNICALL
Java_com_tingeltangel_videoeditor_engine_android_vfi_RifeNative_nativeInterpolate(JNIEnv* env, jclass, jlong handle, jobject a, jobject b, jint w, jint h, jfloat t, jobject out, jboolean flipOut) {
    size_t bytes = (size_t)w * h * 4;
    uint8_t* pa = address(env, a, bytes);
    uint8_t* pb = address(env, b, bytes);
    uint8_t* po = address(env, out, bytes);
    if (!pa || !pb || !po || w <= 0 || h <= 0) return -10;
    return vfi_interpolate((VfiEngine*)(intptr_t)handle, pa, pb, w, h, w * 4, t, po, w * 4, flipOut);
}

JNIEXPORT jboolean JNICALL
Java_com_tingeltangel_videoeditor_engine_android_vfi_RifeNative_nativeCompare(JNIEnv* env, jclass, jobject a, jobject b, jint w, jint h, jfloatArray result) {
    size_t bytes = (size_t)w * h * 4;
    uint8_t* pa = address(env, a, bytes);
    uint8_t* pb = address(env, b, bytes);
    if (!pa || !pb || w <= 0 || h <= 0) return JNI_FALSE;
    float mad = 0, hist = 0;
    vfi_compare(pa, pb, w, h, w * 4, &mad, &hist);
    float values[2] = {hist, mad};
    env->SetFloatArrayRegion(result, 0, 2, values);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_tingeltangel_videoeditor_engine_android_vfi_RifeNative_nativeFlipCopy(JNIEnv* env, jclass, jobject src, jobject dst, jint w, jint h) {
    size_t row = (size_t)w * 4;
    uint8_t* ps = address(env, src, row * h);
    uint8_t* pd = address(env, dst, row * h);
    if (!ps || !pd) return JNI_FALSE;
    for (int y = 0; y < h; y++) memcpy(pd + (size_t)(h - 1 - y) * row, ps + (size_t)y * row, row);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_tingeltangel_videoeditor_engine_android_vfi_RifeNative_nativeRelease(JNIEnv*, jclass, jlong handle) {
    vfi_destroy((VfiEngine*)(intptr_t)handle);
}

}  // extern "C"
