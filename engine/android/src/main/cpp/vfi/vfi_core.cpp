#include "vfi_core.h"

#include <algorithm>
#include <cctype>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <thread>
#include <vector>

#include "cpu.h"
#include "gpu.h"
#include "net.h"
#include "rife.h"

struct VfiEngine {
    RIFE* rife = nullptr;
    bool gpu = false;
};

static bool g_gpuInstance = false;

static bool isSoftwareRenderer(const char* name) {
    std::string n = name ? name : "";
    for (auto& c : n) c = (char)std::tolower((unsigned char)c);
    return n.find("swiftshader") != std::string::npos || n.find("llvmpipe") != std::string::npos ||
           n.find("lavapipe") != std::string::npos;
}

/*
 * OpenMP (statisch in dieser Bibliothek) beendet sich vollständig, sobald der letzte Thread endet,
 * der es benutzt hat – etwa der Hintergrund-Thread eines geschlossenen Editors. Die erneute
 * Initialisierung auf einem neuen Thread bricht dann in der Affinitätsprüfung ab (SIGABRT in
 * __kmp_create_affinity_none_places). Deshalb wird OpenMP einmal auf einem eigenen, dauerhaft
 * wartenden Thread initialisiert: Er bleibt als OpenMP-Wurzel registriert, die Laufzeit bleibt
 * bestehen, und alle weiteren Threads nutzen sie nur noch.
 */
static void keepOpenMpAlive(int threads) {
#if defined(_OPENMP)
    static std::once_flag once;
    std::call_once(once, [threads] {
        std::mutex m;
        std::condition_variable cv;
        bool ready = false;
        std::thread([&m, &cv, &ready, threads] {
            volatile int sum = 0;
#pragma omp parallel num_threads(threads)
            {
#pragma omp atomic
                sum += 1;
            }
            {
                std::lock_guard<std::mutex> lock(m);
                ready = true;
                cv.notify_one();
            }
            // Ab hier keine Verweise mehr auf m/cv/ready; nur noch warten
            for (;;) std::this_thread::sleep_for(std::chrono::hours(24));
        }).detach();
        std::unique_lock<std::mutex> lock(m);
        cv.wait(lock, [&ready] { return ready; });
    });
#else
    (void)threads;
#endif
}

VfiEngine* vfi_create(const char* modelDir, bool preferGpu, int threads, std::string& info) {
    keepOpenMpAlive(threads > 0 ? threads : std::max(1, ncnn::get_big_cpu_count()));
    int gpuId = -1;
    if (preferGpu) {
        if (!g_gpuInstance) {
            g_gpuInstance = ncnn::create_gpu_instance() == 0;
        }
        if (g_gpuInstance && ncnn::get_gpu_count() > 0) {
            int def = ncnn::get_default_gpu_index();
            const ncnn::GpuInfo& gi = ncnn::get_gpu_info(def);
            if (!isSoftwareRenderer(gi.device_name())) {
                gpuId = def;
                info = std::string("GPU (Vulkan): ") + gi.device_name();
            } else {
                info = std::string("CPU (Vulkan nur als Software: ") + gi.device_name() + ")";
            }
        }
    }
    int n = threads > 0 ? threads : ncnn::get_big_cpu_count();
    if (n < 1) n = 1;
    if (gpuId < 0) {
        if (info.empty()) info = "CPU";
        info += " · " + std::to_string(n) + " Threads";
    }
    VfiEngine* e = new VfiEngine();
    // RIFE v4.x: beliebige Zeitpunkte zwischen zwei Bildern; ohne TTA (doppelte Rechenzeit), ohne UHD-Modus
    e->rife = new RIFE(gpuId, false, false, false, n, false, true);
    std::string dir(modelDir);
    if (e->rife->load(dir) != 0) {
        delete e->rife;
        delete e;
        return nullptr;
    }
    e->gpu = gpuId >= 0;
    return e;
}

bool vfi_uses_gpu(const VfiEngine* engine) { return engine && engine->gpu; }

int vfi_interpolate(VfiEngine* engine, const uint8_t* rgba0, const uint8_t* rgba1, int w, int h, int stride,
                    float t, uint8_t* out, int outStride, bool flipOut) {
    if (!engine || !engine->rife || w <= 0 || h <= 0) return -1;
    // OpenMP-Threads nach der Rechnung sofort schlafen lassen (kein Aktiv-Warten neben Vorschau und Dekodern)
    ncnn::set_kmp_blocktime(0);
    std::vector<uint8_t> a((size_t)w * h * 3), b((size_t)w * h * 3);
    for (int y = 0; y < h; y++) {
        const uint8_t* p0 = rgba0 + (size_t)y * stride;
        const uint8_t* p1 = rgba1 + (size_t)y * stride;
        uint8_t* q0 = a.data() + (size_t)y * w * 3;
        uint8_t* q1 = b.data() + (size_t)y * w * 3;
        for (int x = 0; x < w; x++) {
            q0[0] = p0[0]; q0[1] = p0[1]; q0[2] = p0[2];
            q1[0] = p1[0]; q1[1] = p1[1]; q1[2] = p1[2];
            p0 += 4; p1 += 4; q0 += 3; q1 += 3;
        }
    }
    ncnn::Mat in0(w, h, (void*)a.data(), (size_t)3, 3);
    ncnn::Mat in1(w, h, (void*)b.data(), (size_t)3, 3);
    ncnn::Mat result(w, h, (size_t)3, 3);
    if (result.empty()) return -2;
    int ret = engine->rife->process(in0, in1, t, result);
    if (ret != 0) return ret;
    const uint8_t* src = (const uint8_t*)result.data;
    for (int y = 0; y < h; y++) {
        const uint8_t* p = src + (size_t)y * w * 3;
        uint8_t* q = out + (size_t)(flipOut ? h - 1 - y : y) * outStride;
        for (int x = 0; x < w; x++) {
            q[0] = p[0]; q[1] = p[1]; q[2] = p[2]; q[3] = 255;
            p += 3; q += 4;
        }
    }
    return 0;
}

void vfi_compare(const uint8_t* rgba0, const uint8_t* rgba1, int w, int h, int stride, float* mad, float* histogram) {
    const int step = std::max(1, std::min(w, h) / 90);
    double sum = 0;
    long count = 0;
    double h0[32] = {0}, h1[32] = {0};
    for (int y = 0; y < h; y += step) {
        const uint8_t* p0 = rgba0 + (size_t)y * stride;
        const uint8_t* p1 = rgba1 + (size_t)y * stride;
        for (int x = 0; x < w; x += step) {
            const uint8_t* a = p0 + (size_t)x * 4;
            const uint8_t* b = p1 + (size_t)x * 4;
            int l0 = (a[0] * 77 + a[1] * 150 + a[2] * 29) >> 8;
            int l1 = (b[0] * 77 + b[1] * 150 + b[2] * 29) >> 8;
            sum += std::abs(l0 - l1);
            h0[l0 >> 3] += 1;
            h1[l1 >> 3] += 1;
            count++;
        }
    }
    double dist = 0;
    for (int i = 0; i < 32; i++) dist += std::fabs(h0[i] - h1[i]);
    if (mad) *mad = count > 0 ? (float)(sum / count) : 0.f;
    if (histogram) *histogram = count > 0 ? (float)(dist / count) : 0.f;
}

void vfi_destroy(VfiEngine* engine) {
    if (!engine) return;
    delete engine->rife;
    delete engine;
}
