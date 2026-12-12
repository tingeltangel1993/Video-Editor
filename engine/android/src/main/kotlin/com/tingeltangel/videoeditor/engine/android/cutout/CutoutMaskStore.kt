package com.tingeltangel.videoeditor.engine.android.cutout

import android.content.Context
import android.util.Log
import com.tingeltangel.videoeditor.core.motion.FrameMask
import com.tingeltangel.videoeditor.core.motion.MaskFile
import java.io.File
import java.util.UUID

/**
 * Masken-Dateien der Freistellung im App-Speicher (`files/cutout-masks`), getrennt vom Projekt und
 * vom Originalvideo. Dateien sind unveränderlich: eine Neuberechnung schreibt eine neue Datei,
 * Projektkopien und Rückgängig-Schritte teilen sich Dateien gefahrlos.
 *
 * Lesen aus mehreren Threads (Vorschau, Export, Analyse): offene Dateien und zuletzt gelesene
 * Masken werden begrenzt zwischengespeichert.
 */
object CutoutMaskStore {
    private const val TAG = "Freistellung"
    private const val MAX_READERS = 6
    private const val MAX_FRAMES = 24

    @Volatile private var root: File? = null

    private val readers = object : LinkedHashMap<String, MaskFile.Reader>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MaskFile.Reader>): Boolean {
            if (size > MAX_READERS) { runCatching { eldest.value.close() }; return true }
            return false
        }
    }
    private val frames = object : LinkedHashMap<String, FrameMask>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FrameMask>) = size > MAX_FRAMES
    }
    private val missing = HashSet<String>()

    fun init(context: Context) {
        if (root == null) root = File(context.applicationContext.filesDir, "cutout-masks").apply { mkdirs() }
    }

    fun dir(context: Context): File { init(context); return root!! }

    fun file(context: Context, name: String): File = File(dir(context), name)

    fun newName(): String = "cut-${UUID.randomUUID()}.vecm"

    /**
     * Maske der Datei [name] zum Quellbild an [timeUs] (nächstgelegene Maske, höchstens [maxDistanceUs]
     * entfernt – sonst wurde dieses Bild nicht analysiert); null = keine.
     */
    @Synchronized
    fun frame(name: String, timeUs: Long, maxDistanceUs: Long = Long.MAX_VALUE): Pair<String, FrameMask>? {
        val reader = reader(name) ?: return null
        val index = reader.nearest(timeUs)
        if (index < 0 || kotlin.math.abs(reader.timeAt(index) - timeUs) > maxDistanceUs) return null
        val key = "$name#$index"
        frames[key]?.let { return key to it }
        val f = runCatching { reader.read(index) }.getOrElse {
            Log.e(TAG, "Maske $key nicht lesbar", it)
            return null
        }
        frames[key] = f
        return key to f
    }

    @Synchronized
    fun reader(name: String): MaskFile.Reader? {
        readers[name]?.let { return it }
        if (name in missing) return null
        val dir = root ?: return null
        val f = File(dir, name)
        if (!f.isFile) {
            missing += name
            Log.w(TAG, "Maskendatei $name fehlt")
            return null
        }
        return runCatching { MaskFile.Reader(f) }.onFailure { Log.e(TAG, "Maskendatei $name defekt", it); missing += name }.getOrNull()
            ?.also { readers[name] = it }
    }

    /** Nach dem Schreiben einer neuen Datei: Merker „fehlt“ zurücksetzen. */
    @Synchronized
    fun refresh(name: String) {
        missing -= name
    }

    /** Dateien löschen, die in keinem Projekt mehr vorkommen. */
    @Synchronized
    fun cleanUp(context: Context, used: Set<String>): Int {
        var n = 0
        dir(context).listFiles()?.forEach { f ->
            // Nur ältere Dateien: eine gerade fertig gewordene Berechnung steht evtl. noch in keinem Projekt
            if (f.name.endsWith(".vecm") && f.name !in used && System.currentTimeMillis() - f.lastModified() > 10 * 60_000L) {
                readers.remove(f.name)?.let { runCatching { it.close() } }
                frames.keys.removeAll { it.startsWith(f.name + "#") }
                if (f.delete()) n++
            } else if (f.name.endsWith(".tmp") && System.currentTimeMillis() - f.lastModified() > 24 * 3600_000L) {
                // Reste abgebrochener Berechnungen (nicht die einer gerade laufenden)
                f.delete()
            }
        }
        if (n > 0) Log.i(TAG, "$n nicht mehr benutzte Maskendateien gelöscht")
        return n
    }
}
