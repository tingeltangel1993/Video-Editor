package com.tingeltangel.videoeditor.core.model

import kotlin.math.abs
import kotlin.math.min

/** Projektnamen prüfen und bereinigen. */
object ProjectNames {
    const val MAX_LENGTH = 60

    /** Bereinigter Name oder null, wenn er leer ist (nur Leerzeichen zählen als leer). */
    fun clean(raw: String): String? =
        raw.replace(Regex("\\s+"), " ").trim().take(MAX_LENGTH).trim().takeIf { it.isNotEmpty() }
}

/**
 * Vorschaubild eines Projekts: Woraus wird es erzeugt? Der erste Videoclip der Timeline (frühester
 * Start, bei Gleichstand die obere Spur), sonst ein Bildclip, sonst das erste Video bzw. Bild im
 * Medienpool. [Source.key] ändert sich genau dann, wenn sich das Bild ändern würde.
 */
object ProjectPoster {
    data class Source(val asset: MediaAsset, val sourceUs: Long) {
        val key: String get() = "${asset.uri}|${asset.type}|$sourceUs"
    }

    /** Etwas hinter dem Clipanfang (Schwarzblenden, Klappen am Anfang), höchstens 1 s. */
    private fun frameIn(clip: Clip): Long = clip.sourceInUs + clip.sourceOffset(min(1_000_000L, clip.durationUs / 3))

    fun source(project: Project): Source? {
        val timeline = project.timeline
        val videoTracks = timeline.tracks.filter { it.type == TrackType.VIDEO && it.isVisible }
        // Obere Spuren stehen in der Liste zuerst
        val clips = videoTracks.flatMapIndexed { order, track -> track.clips.map { it to order } }
            .sortedWith(compareBy({ it.first.startUs }, { it.second }))
            .map { it.first }
        for (type in listOf(MediaType.VIDEO, MediaType.IMAGE)) {
            for (clip in clips) {
                if (clip.type != type) continue
                val asset = project.asset(clip.assetId) ?: continue
                return Source(asset, if (type == MediaType.VIDEO) frameIn(clip) else 0L)
            }
        }
        val pooled = project.mediaPool.firstOrNull { it.type == MediaType.VIDEO } ?: project.mediaPool.firstOrNull { it.type == MediaType.IMAGE }
            ?: return null
        return Source(pooled, if (pooled.type == MediaType.VIDEO) min(1_000_000L, pooled.durationUs / 10) else 0L)
    }
}

/** Projekteinstellungen für ein neues Projekt aus importierten Medien. */
object ImportedProjectSettings {
    /**
     * Format des ersten Videos (sonst des ersten Bilds): hochkant → 9:16 (1080 × 1920), quadratisch →
     * 1:1 (1080 × 1080), sonst 16:9 (1920 × 1080); Bildrate des Videos, gerundet auf 24/25/30/50/60
     * (23,976 und 29,97 bleiben erhalten). Ohne Video/Bild: Standard (16:9, 30 fps).
     */
    fun forMedia(assets: List<MediaAsset>): ProjectSettings {
        val visual = assets.firstOrNull { it.type == MediaType.VIDEO && (it.width ?: 0) > 0 }
            ?: assets.firstOrNull { it.type == MediaType.IMAGE && (it.width ?: 0) > 0 }
            ?: return ProjectSettings()
        val ratio = visual.aspectRatio ?: return ProjectSettings()
        val resolution = when {
            abs(ratio - 1f) < 0.05f -> Resolution(1080, 1080)
            ratio < 1f -> Resolution(1080, 1920)
            else -> Resolution(1920, 1080)
        }
        val fps = visual.frameRate?.takeIf { visual.type == MediaType.VIDEO && it > 0f }
        val frameRate = if (fps == null) FrameRate.FPS_30 else FrameRate.presets.minBy { abs(it.fps - fps) }
        return ProjectSettings(resolution = resolution, frameRate = frameRate)
    }
}
