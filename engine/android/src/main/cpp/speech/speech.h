#ifndef VE_SPEECH_H
#define VE_SPEECH_H

#include <vector>

#define VE_SPEECH_CANCELLED (-1000)

struct ve_speech;

typedef void (*ve_speech_progress_fn)(int percent, void *user);
typedef int (*ve_speech_abort_fn)(void *user);

/* Modell (ggml-*.bin) laden; nullptr bei Fehler. */
ve_speech *ve_speech_open(const char *model_path);
int ve_speech_is_multilingual(ve_speech *s);
/*
 * 16 kHz Mono-Float erkennen. language: "auto" oder ISO-Code. max_len: höchstens so viele Zeichen
 * je Segment (0 = Whisper-Standard). Liefert die Anzahl Segmente, VE_SPEECH_CANCELLED oder < 0.
 */
int ve_speech_transcribe(ve_speech *s, const float *pcm, int samples, const char *language, int max_len, int threads,
                         ve_speech_progress_fn progress, ve_speech_abort_fn abort, void *user);
int ve_speech_segments(ve_speech *s);
long long ve_speech_t0_ms(ve_speech *s, int i);
long long ve_speech_t1_ms(ve_speech *s, int i);
const char *ve_speech_text(ve_speech *s, int i);
const char *ve_speech_language(ve_speech *s);
void ve_speech_close(ve_speech *s);
const char *ve_speech_system_info();

#endif
