// Spracherkennung mit whisper.cpp (MIT, siehe third_party/whisper/LICENSE).
// Kern ohne JNI (auf dem Rechner testbar) plus JNI-Brücke für WhisperNative.kt.
#include "speech.h"

#include <atomic>
#include <cstring>
#include <string>
#include <thread>

#include "whisper.h"

struct ve_speech {
    whisper_context *ctx = nullptr;
};

ve_speech *ve_speech_open(const char *model_path) {
    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    cparams.flash_attn = false;
    whisper_context *ctx = whisper_init_from_file_with_params(model_path, cparams);
    if (!ctx) return nullptr;
    auto *s = new ve_speech();
    s->ctx = ctx;
    return s;
}

int ve_speech_is_multilingual(ve_speech *s) {
    return whisper_is_multilingual(s->ctx);
}

namespace {
struct Callbacks {
    ve_speech_progress_fn progress;
    ve_speech_abort_fn abort;
    void *user;
};

void on_progress(whisper_context *, whisper_state *, int progress, void *user) {
    auto *cb = static_cast<Callbacks *>(user);
    if (cb->progress) cb->progress(progress, cb->user);
}

bool on_abort(void *user) {
    auto *cb = static_cast<Callbacks *>(user);
    return cb->abort && cb->abort(cb->user);
}

bool on_encoder_begin(whisper_context *, whisper_state *, void *user) {
    // false = abbrechen, bevor der (teure) Encoder läuft
    return !on_abort(user);
}
}  // namespace

int ve_speech_transcribe(ve_speech *s, const float *pcm, int samples, const char *language, int max_len, int threads,
                         ve_speech_progress_fn progress, ve_speech_abort_fn abort, void *user) {
    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.n_threads = threads > 0 ? threads : 4;
    p.translate = false;
    p.no_context = true;
    p.single_segment = false;
    p.print_special = false;
    p.print_progress = false;
    p.print_realtime = false;
    p.print_timestamps = false;
    p.suppress_blank = true;
    p.language = (language && language[0]) ? language : "auto";
    p.detect_language = false;
    // Kurze, wortgenaue Untertitel: Zeitstempel je Wort, Segmente höchstens max_len Zeichen
    p.token_timestamps = max_len > 0;
    p.max_len = max_len > 0 ? max_len : 0;
    p.split_on_word = true;
    Callbacks cb{progress, abort, user};
    p.progress_callback = on_progress;
    p.progress_callback_user_data = &cb;
    p.abort_callback = on_abort;
    p.abort_callback_user_data = &cb;
    p.encoder_begin_callback = on_encoder_begin;
    p.encoder_begin_callback_user_data = &cb;
    int rc = whisper_full(s->ctx, p, pcm, samples);
    if (abort && abort(user)) return VE_SPEECH_CANCELLED;
    if (rc != 0) return rc < 0 ? rc : -rc;
    return whisper_full_n_segments(s->ctx);
}

int ve_speech_segments(ve_speech *s) { return whisper_full_n_segments(s->ctx); }

long long ve_speech_t0_ms(ve_speech *s, int i) { return (long long) whisper_full_get_segment_t0(s->ctx, i) * 10; }

long long ve_speech_t1_ms(ve_speech *s, int i) { return (long long) whisper_full_get_segment_t1(s->ctx, i) * 10; }

const char *ve_speech_text(ve_speech *s, int i) { return whisper_full_get_segment_text(s->ctx, i); }

const char *ve_speech_language(ve_speech *s) {
    int id = whisper_full_lang_id(s->ctx);
    return id >= 0 ? whisper_lang_str(id) : "";
}

void ve_speech_close(ve_speech *s) {
    if (!s) return;
    whisper_free(s->ctx);
    delete s;
}

const char *ve_speech_system_info() { return whisper_print_system_info(); }

#ifdef __ANDROID__
#include <android/log.h>
#include <jni.h>

#define FN(name) Java_com_tingeltangel_videoeditor_engine_android_speech_WhisperNative_##name

namespace {
struct JniCallback {
    JNIEnv *env;
    jobject listener;
    jmethodID progress;
    jmethodID cancelled;
};

void jni_progress(int percent, void *user) {
    auto *cb = static_cast<JniCallback *>(user);
    cb->env->CallVoidMethod(cb->listener, cb->progress, percent);
    if (cb->env->ExceptionCheck()) cb->env->ExceptionClear();
}

int jni_abort(void *user) {
    auto *cb = static_cast<JniCallback *>(user);
    jboolean c = cb->env->CallBooleanMethod(cb->listener, cb->cancelled);
    if (cb->env->ExceptionCheck()) {
        cb->env->ExceptionClear();
        return 1;
    }
    return c ? 1 : 0;
}

void log_cb(enum ggml_log_level level, const char *text, void *) {
    if (level >= GGML_LOG_LEVEL_WARN) __android_log_print(ANDROID_LOG_WARN, "Whisper", "%s", text);
}
}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL FN(nativeOpen)(JNIEnv *env, jclass, jstring path) {
    whisper_log_set(log_cb, nullptr);
    const char *p = env->GetStringUTFChars(path, nullptr);
    ve_speech *s = ve_speech_open(p);
    env->ReleaseStringUTFChars(path, p);
    return reinterpret_cast<jlong>(s);
}

JNIEXPORT jboolean JNICALL FN(nativeMultilingual)(JNIEnv *, jclass, jlong handle) {
    return ve_speech_is_multilingual(reinterpret_cast<ve_speech *>(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL FN(nativeTranscribe)(JNIEnv *env, jclass, jlong handle, jfloatArray pcm, jint samples, jstring language,
                                            jint maxLen, jint threads, jobject listener) {
    auto *s = reinterpret_cast<ve_speech *>(handle);
    jclass cls = env->GetObjectClass(listener);
    JniCallback cb{env, listener, env->GetMethodID(cls, "onProgress", "(I)V"), env->GetMethodID(cls, "isCancelled", "()Z")};
    const char *lang = language ? env->GetStringUTFChars(language, nullptr) : nullptr;
    // Kopie: whisper_full kann lange laufen, das Java-Array soll nicht so lange festgehalten werden
    std::vector<float> buffer(samples);
    env->GetFloatArrayRegion(pcm, 0, samples, buffer.data());
    int rc = ve_speech_transcribe(s, buffer.data(), samples, lang, maxLen, threads, jni_progress, jni_abort, &cb);
    if (lang) env->ReleaseStringUTFChars(language, lang);
    return rc;
}

JNIEXPORT jint JNICALL FN(nativeSegments)(JNIEnv *, jclass, jlong handle) {
    return ve_speech_segments(reinterpret_cast<ve_speech *>(handle));
}

JNIEXPORT jlong JNICALL FN(nativeStartMs)(JNIEnv *, jclass, jlong handle, jint i) {
    return ve_speech_t0_ms(reinterpret_cast<ve_speech *>(handle), i);
}

JNIEXPORT jlong JNICALL FN(nativeEndMs)(JNIEnv *, jclass, jlong handle, jint i) {
    return ve_speech_t1_ms(reinterpret_cast<ve_speech *>(handle), i);
}

// Text als UTF-8-Bytes: Whisper-Tokens können mitten in einem Zeichen enden (NewStringUTF würde abstürzen)
JNIEXPORT jbyteArray JNICALL FN(nativeText)(JNIEnv *env, jclass, jlong handle, jint i) {
    const char *t = ve_speech_text(reinterpret_cast<ve_speech *>(handle), i);
    jsize n = t ? (jsize) strlen(t) : 0;
    jbyteArray out = env->NewByteArray(n);
    if (n > 0) env->SetByteArrayRegion(out, 0, n, reinterpret_cast<const jbyte *>(t));
    return out;
}

JNIEXPORT jstring JNICALL FN(nativeLanguage)(JNIEnv *env, jclass, jlong handle) {
    return env->NewStringUTF(ve_speech_language(reinterpret_cast<ve_speech *>(handle)));
}

JNIEXPORT void JNICALL FN(nativeClose)(JNIEnv *, jclass, jlong handle) {
    ve_speech_close(reinterpret_cast<ve_speech *>(handle));
}

JNIEXPORT jstring JNICALL FN(nativeSystemInfo)(JNIEnv *env, jclass) {
    return env->NewStringUTF(ve_speech_system_info());
}

}  // extern "C"
#endif
