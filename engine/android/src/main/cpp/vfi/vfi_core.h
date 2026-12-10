// Bildinterpolation (Zwischenbilder für Zeitlupe) mit RIFE v4.6 über ncnn – plattformunabhängiger Kern.
// Auf Android über JNI (vfi_jni.cpp) genutzt, auf dem Entwicklungsrechner direkt (Tests).
#pragma once

#include <cstdint>
#include <string>

struct VfiEngine;

// Lädt das Modell aus [modelDir] (flownet.param/.bin). [preferGpu]: Vulkan-GPU nutzen, falls
// vorhanden und kein Software-Renderer. [threads] <= 0: Zahl der großen CPU-Kerne.
// Liefert nullptr, wenn das Modell nicht geladen werden kann; [info] beschreibt das Rechenwerk.
VfiEngine* vfi_create(const char* modelDir, bool preferGpu, int threads, std::string& info);

// Zwischenbild zur Zeit [t] (0 < t < 1) zwischen [rgba0] und [rgba1] (je w×h, RGBA, [stride] Byte
// je Zeile) nach [out] (RGBA, [outStride]); [flipOut]: Zeilen in umgekehrter Reihenfolge schreiben
// (GPU-Auslesung beginnt unten, Texturen der Vorschau oben). Rückgabe 0 = erfolgreich.
int vfi_interpolate(VfiEngine* engine, const uint8_t* rgba0, const uint8_t* rgba1, int w, int h, int stride,
                    float t, uint8_t* out, int outStride, bool flipOut);

// Vergleich zweier Bilder auf einem groben Raster, um Szenenwechsel zu erkennen (dort liegt keine
// Bewegung zwischen den Bildern, die sich interpolieren ließe):
//  - [mad]: mittlere absolute Helligkeitsdifferenz (0–255), groß bei Schnitt, aber auch bei schneller Bewegung
//  - [histogram]: L1-Abstand der Helligkeitshistogramme (0–2), unabhängig von Bewegung, groß bei Schnitt
void vfi_compare(const uint8_t* rgba0, const uint8_t* rgba1, int w, int h, int stride, float* mad, float* histogram);

bool vfi_uses_gpu(const VfiEngine* engine);

void vfi_destroy(VfiEngine* engine);
