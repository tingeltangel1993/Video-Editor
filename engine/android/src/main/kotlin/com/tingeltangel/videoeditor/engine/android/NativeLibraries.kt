package com.tingeltangel.videoeditor.engine.android

import android.os.Build
import android.util.Log
import java.io.File

/**
 * Laden der nativen Bibliotheken (MP3: LAME, Spracherkennung: whisper.cpp). Gebaut für arm64-v8a
 * und x86_64; die Spracherkennung braucht auf ARM zusätzlich ARMv8.2 mit Dot-Product und FP16
 * (Snapdragon 845 und neuer) – geprüft, bevor die Bibliothek geladen wird (sonst Absturz).
 */
object NativeLibraries {
    private const val TAG = "Native"

    val mp3: Boolean by lazy { load("vemp3") }

    /** null = geladen; sonst der Grund, warum die Spracherkennung fehlt. */
    val speechProblem: String? by lazy {
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        when {
            abi != "arm64-v8a" && abi != "x86_64" -> "Die Spracherkennung ist nur für 64-Bit-Geräte (arm64/x86_64) gebaut – dieses Gerät: $abi"
            abi == "arm64-v8a" && !armFeatures().let { "asimddp" in it && ("asimdhp" in it || "fphp" in it) } ->
                "Der Prozessor dieses Geräts unterstützt die nötigen Rechenbefehle (ARMv8.2 Dot-Product/FP16) nicht"
            !load("vespeech") -> "Die Spracherkennung konnte nicht geladen werden"
            else -> null
        }
    }

    private fun armFeatures(): Set<String> = runCatching {
        File("/proc/cpuinfo").readLines().filter { it.startsWith("Features") }.flatMap { it.substringAfter(':').trim().split(' ') }.toSet()
    }.getOrDefault(emptySet())

    private fun load(name: String): Boolean = try {
        System.loadLibrary(name)
        true
    } catch (t: Throwable) {
        Log.e(TAG, "lib$name.so nicht ladbar", t)
        false
    }
}
