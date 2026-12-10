package com.tingeltangel.videoeditor.engine.android.vfi

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log

/**
 * Zeitstempel aller Bilder der Videospur (aufsteigend), aus dem Container gelesen – auch bei
 * variabler Bildrate (Handy-Aufnahmen) exakt. Grundlage dafür, welche zwei Quellbilder ein
 * Zwischenbild umgeben. Zwischengespeichert je Datei.
 */
object SourceTimestamps {
    private val cache = object : LinkedHashMap<String, LongArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LongArray>?) = size > 24
    }

    fun of(context: Context, uri: String): LongArray {
        synchronized(cache) { cache[uri]?.let { return it } }
        val extractor = MediaExtractor()
        val times = try {
            extractor.setDataSource(context, Uri.parse(uri), null)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?: return LongArray(0)
            extractor.selectTrack(track)
            extractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val list = ArrayList<Long>(2048)
            while (true) {
                val t = extractor.sampleTime
                if (t < 0) break
                list += t
                if (!extractor.advance()) break
            }
            // Dekodierreihenfolge → Anzeigereihenfolge (B-Bilder)
            list.sorted().distinct().toLongArray()
        } catch (t: Throwable) {
            Log.e("Interpolation", "Zeitstempel nicht lesbar: $uri", t)
            LongArray(0)
        } finally {
            extractor.release()
        }
        synchronized(cache) { cache[uri] = times }
        return times
    }
}
