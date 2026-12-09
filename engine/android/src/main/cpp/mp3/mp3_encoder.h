#ifndef VE_MP3_ENCODER_H
#define VE_MP3_ENCODER_H

#include <stdint.h>

typedef struct {
    void *gf; /* lame_global_flags* */
    int channels;
} ve_mp3;

/* Kodierer öffnen: Abtastrate (32/44,1/48 kHz), 1 oder 2 Kanäle, konstante Bitrate in kbit/s. */
ve_mp3 *ve_mp3_open(int sample_rate, int channels, int bitrate_kbps);
/* pcm: [frames × channels] Float (−1…1, verschachtelt). Liefert Bytes in out oder < 0 bei Fehler. */
int ve_mp3_encode(ve_mp3 *enc, const float *pcm, int frames, unsigned char *out, int out_size);
int ve_mp3_flush(ve_mp3 *enc, unsigned char *out, int out_size);
/* LAME/Info-Kopf (ersetzt das erste Bild der Datei); Länge in Byte. */
int ve_mp3_tag(ve_mp3 *enc, unsigned char *out, int out_size);
int ve_mp3_delay(ve_mp3 *enc);
void ve_mp3_close(ve_mp3 *enc);

#endif
