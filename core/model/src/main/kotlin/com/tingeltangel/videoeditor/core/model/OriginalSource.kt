package com.tingeltangel.videoeditor.core.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Technische Daten einer Quelldatei, direkt aus der Datei gelesen (bzw. aus den beim Import
 * gespeicherten Angaben, wenn die Datei nicht mehr lesbar ist). Breite und Höhe sind die
 * angezeigten Maße (Drehung berücksichtigt). Unbekannte Werte sind null.
 */
data class SourceDetails(
    val name: String,
    val width: Int? = null,
    val height: Int? = null,
    val frameRate: Float? = null,
    val videoMime: String? = null,
    val videoBitrate: Int? = null,
    /** „HLG“, „HDR10“ (PQ) bzw. null für SDR. */
    val hdr: String? = null,
    val bitDepth: Int? = null,
    val audioMime: String? = null,
    val sampleRate: Int? = null,
    val channels: Int? = null,
    val audioBitrate: Int? = null,
    /** Gesamtbitrate des Containers (Bild + Ton). */
    val containerBitrate: Int? = null,
    val durationUs: Long = 0L,
    /** true = aus den gespeicherten Importdaten, die Datei selbst war nicht lesbar. */
    val fromStoredInfo: Boolean = false,
) {
    /** Videobitrate: aus der Spur, sonst Gesamtbitrate minus Ton. */
    val effectiveVideoBitrate: Int?
        get() = videoBitrate?.takeIf { it > 0 }
            ?: containerBitrate?.takeIf { it > 0 }?.let { total -> (total - (audioBitrate ?: 0)).takeIf { it > 0 } }

    companion object {
        fun fromAsset(asset: MediaAsset): SourceDetails = SourceDetails(
            name = asset.name,
            width = asset.width,
            height = asset.height,
            frameRate = asset.frameRate,
            videoMime = asset.videoCodec,
            audioMime = asset.audioCodec,
            sampleRate = asset.sampleRate,
            channels = asset.channelCount,
            containerBitrate = asset.bitrate,
            durationUs = asset.durationUs,
            fromStoredInfo = true,
        )
    }
}

/** Eine übernommene Einstellung: Wert der Quelle, Wert im Export, exakt oder nächstbeste Wahl. */
data class OriginalSourceItem(
    val label: String,
    val source: String,
    val export: String,
    val exact: Boolean,
    /** Begründung bei Abweichung. */
    val note: String? = null,
)

data class OriginalSourceResult(
    val sourceName: String,
    /** Warum gerade diese Quelle (z. B. „längster Anteil an der Timeline“). */
    val reason: String,
    val settings: ExportSettings,
    val items: List<OriginalSourceItem>,
) {
    val exactCount: Int get() = items.count { it.exact }
    val adjusted: List<OriginalSourceItem> get() = items.filterNot { it.exact }
}

/**
 * Export-Einstellung „Originalquelle“: bestimmt das Hauptvideo des Projekts und übernimmt dessen
 * technische Daten in die Export-Einstellungen. Was das Gerät oder der Export nicht kann, wird
 * durch die nächstbeste unterstützte Einstellung ersetzt – jede Abweichung wird benannt.
 */
object OriginalSource {

    data class Pick(val asset: MediaAsset, val reason: String)

    /**
     * Hauptvideo: das Video mit dem größten Anteil an den Videospuren der Timeline (bei Gleichstand
     * das früher beginnende). Ohne Video auf der Timeline: das einzige Video im Medienpool.
     * null = nicht eindeutig bestimmbar ([explainMissing] liefert die Meldung).
     */
    fun primary(project: Project): Pick? {
        val usage = LinkedHashMap<String, Pair<Long, Long>>() // assetId → (Dauer, frühester Start)
        project.timeline.tracks.filter { it.type == TrackType.VIDEO }.forEach { track ->
            track.clips.filter { it.type == MediaType.VIDEO }.forEach { clip ->
                val (d, s) = usage[clip.assetId] ?: (0L to Long.MAX_VALUE)
                usage[clip.assetId] = (d + clip.durationUs) to minOf(s, clip.startUs)
            }
        }
        val candidates = usage.mapNotNull { (id, v) -> project.asset(id)?.takeIf { it.type == MediaType.VIDEO }?.let { it to v } }
        if (candidates.isNotEmpty()) {
            val best = candidates.sortedWith(compareByDescending<Pair<MediaAsset, Pair<Long, Long>>> { it.second.first }.thenBy { it.second.second }).first()
            val total = candidates.sumOf { it.second.first }
            val reason = when {
                candidates.size == 1 -> "einziges Video auf der Timeline"
                else -> "größter Anteil an der Timeline (${seconds(best.second.first)} von ${seconds(total)})"
            }
            return Pick(best.first, reason)
        }
        val videos = project.mediaPool.filter { it.type == MediaType.VIDEO }
        return if (videos.size == 1) Pick(videos.first(), "einziges Video im Medienpool") else null
    }

    /** Meldung, wenn [primary] keine Quelle findet. */
    fun explainMissing(project: Project): String {
        val videos = project.mediaPool.count { it.type == MediaType.VIDEO }
        return if (videos == 0) {
            "Keine Originalquelle: Das Projekt enthält kein Video. Die Export-Einstellungen bleiben unverändert."
        } else {
            "Originalquelle nicht eindeutig: $videos Videos im Medienpool, aber keins auf der Timeline. Lege das Hauptvideo auf eine Videospur."
        }
    }

    /**
     * Übernimmt [details] in [current]. [codecAvailable]: kann das Gerät den Codec kodieren;
     * [maxVideoBitrate]: höchste Encoder-Bitrate je Codec (bit/s) oder null; [check]: Prüfung
     * gegen die Encoder (null = machbar). Der Dateiname bleibt.
     */
    fun apply(
        details: SourceDetails,
        reason: String,
        current: ExportSettings,
        projectAudio: AudioSettings,
        codecAvailable: (VideoCodec) -> Boolean = { true },
        maxVideoBitrate: (VideoCodec) -> Int? = { null },
        check: (ExportSettings) -> String? = { it.validate() },
    ): OriginalSourceResult {
        val items = ArrayList<OriginalSourceItem>()
        var s = current

        // Auflösung und Seitenverhältnis
        val w = details.width?.takeIf { it > 0 }
        val h = details.height?.takeIf { it > 0 }
        if (w != null && h != null) {
            var tw = w
            var th = h
            var note: String? = null
            val longest = max(tw, th)
            if (longest > ExportSettings.MAX_SIDE) {
                val f = ExportSettings.MAX_SIDE.toDouble() / longest
                tw = (tw * f).roundToInt()
                th = (th * f).roundToInt()
                note = "Export höchstens ${ExportSettings.MAX_SIDE} Pixel je Seite"
            }
            if (minOf(tw, th) < ExportSettings.MIN_SIDE) {
                val f = ExportSettings.MIN_SIDE.toDouble() / minOf(tw, th)
                tw = (tw * f).roundToInt()
                th = (th * f).roundToInt()
                note = "Export mindestens ${ExportSettings.MIN_SIDE} Pixel je Seite"
            }
            if (tw % 2 != 0 || th % 2 != 0) {
                tw -= tw % 2
                th -= th % 2
                if (note == null) note = "Encoder brauchen gerade Kantenlängen"
            }
            s = withSize(s, tw, th)
            items += OriginalSourceItem("Auflösung", "$w × $h", "${s.size.width} × ${s.size.height}", s.size.width == w && s.size.height == h, note)
            val sourceAspect = aspectLabel(w, h)
            val exportAspect = aspectLabel(s.size.width, s.size.height)
            items += OriginalSourceItem("Seitenverhältnis", sourceAspect, exportAspect, sourceAspect == exportAspect)
        } else {
            items += OriginalSourceItem("Auflösung", "nicht auslesbar", "${s.size.width} × ${s.size.height}", false, "bisherige Einstellung bleibt")
        }

        // Bildrate
        val fps = details.frameRate?.takeIf { it > 0f }
        if (fps != null) {
            val nearest = ExportSettings.FRAME_RATES.minBy { abs(it.fps - fps) }
            val exact = abs(nearest.fps - fps) < 0.005
            s = s.copy(frameRate = nearest)
            items += OriginalSourceItem(
                "Bildrate", fpsLabel(fps.toDouble()), fpsLabel(nearest.fps), exact,
                when {
                    exact -> null
                    fps > 60.5f -> "Export höchstens 60 fps"
                    abs(nearest.fps - fps) < 0.1 -> "Export nur mit ganzzahligen Bildraten"
                    else -> "nächste angebotene Bildrate"
                },
            )
        } else {
            items += OriginalSourceItem("Bildrate", "nicht auslesbar", fpsLabel(s.frameRate.fps), false, "bisherige Einstellung bleibt")
        }

        // Codec
        val sourceCodec = when (details.videoMime?.lowercase(Locale.ROOT)) {
            "video/avc" -> VideoCodec.H264
            "video/hevc" -> VideoCodec.H265
            else -> null
        }
        val wantCodec = sourceCodec ?: if (codecAvailable(VideoCodec.H265)) VideoCodec.H265 else VideoCodec.H264
        val codec = if (codecAvailable(wantCodec)) wantCodec else listOf(VideoCodec.H264, VideoCodec.H265).firstOrNull(codecAvailable) ?: VideoCodec.H264
        // Container behalten, wenn er den Codec aufnimmt (MP4/MOV/MKV), sonst MP4
        s = s.copy(codec = codec, container = if (codec in s.container.codecs) s.container else VideoContainer.MP4)
        items += OriginalSourceItem(
            "Video-Codec", MediaInfo.codecLabel(details.videoMime) ?: "nicht auslesbar", codec.label, sourceCodec == codec,
            when {
                sourceCodec == codec -> null
                sourceCodec == null && details.videoMime != null -> "${MediaInfo.codecLabel(details.videoMime)} kann nicht exportiert werden – vergleichbarer Codec"
                sourceCodec == null -> "Codec der Quelle unbekannt"
                else -> "${sourceCodec.label} kann dieses Gerät nicht kodieren"
            },
        )

        // Bitrate
        val sourceBitrate = details.effectiveVideoBitrate
        if (sourceBitrate != null) {
            // Andere Codec-Familie: für vergleichbare Qualität umrechnen (H.265 braucht etwa 60 %)
            var target = sourceBitrate.toDouble()
            var note: String? = null
            if (sourceCodec == VideoCodec.H265 && codec == VideoCodec.H264) {
                target /= 0.6
                note = "für vergleichbare Qualität mit H.264 erhöht"
            } else if (sourceCodec == VideoCodec.H264 && codec == VideoCodec.H265) {
                target *= 0.6
                note = "für vergleichbare Qualität mit H.265 gesenkt"
            }
            // Bitrate je Pixel und Bild beibehalten, falls die Bildgröße oder -rate angepasst wurde
            if (w != null && h != null && fps != null) {
                val scale = (s.size.width.toDouble() * s.size.height * s.frameRate.fps) / (w.toDouble() * h * fps)
                if (abs(scale - 1.0) > 0.02) {
                    target *= scale
                    note = listOfNotNull(note, "an Bildgröße/Bildrate angepasst").joinToString(", ")
                }
            }
            var kbps = (target / 1000).roundToInt()
            val limit = maxVideoBitrate(codec)?.takeIf { it > 0 }?.div(1000)
            if (limit != null && kbps > limit) {
                kbps = limit
                note = "Encoder schafft höchstens ${MediaInfo.bitrate(limit * 1000)}"
            }
            val clamped = kbps.coerceIn(ExportSettings.MIN_VIDEO_KBPS, ExportSettings.MAX_VIDEO_KBPS)
            if (clamped != kbps) note = "Export zwischen 0,5 und 200 Mbit/s"
            s = s.copy(videoBitrateKbps = clamped)
            val exact = note == null && abs(clamped * 1000 - sourceBitrate) < 1000
            items += OriginalSourceItem("Videobitrate", MediaInfo.bitrate(sourceBitrate), MediaInfo.bitrate(clamped * 1000), exact, note)
        } else {
            // Unbekannt: Qualitätsstufe „Hoch“ als nächstbeste Wahl
            s = s.copy(videoBitrateKbps = null, quality = ExportQuality.HIGH)
            items += OriginalSourceItem("Videobitrate", "nicht auslesbar", "Qualität Hoch (${MediaInfo.bitrate(s.videoBitrate)})", false, "vergleichbare Qualitätsstufe")
        }

        // HDR → SDR
        if (details.hdr != null || (details.bitDepth ?: 8) > 8) {
            val source = listOfNotNull(details.hdr, details.bitDepth?.let { "$it Bit" }).joinToString(" · ")
            items += OriginalSourceItem("Farbraum", source, "SDR · 8 Bit (BT.709)", false, "HDR-Export wird nicht unterstützt")
        }

        // Ton
        if (details.audioMime != null || details.sampleRate != null) {
            val rate = details.sampleRate
            if (rate != null && rate > 0) {
                val nearest = ExportSettings.AUDIO_SAMPLE_RATES.minBy { abs(it - rate) }
                s = s.copy(audioSampleRate = nearest)
                items += OriginalSourceItem("Abtastrate", MediaInfo.sampleRate(rate), MediaInfo.sampleRate(nearest), nearest == rate, if (nearest == rate) null else "AAC-Export mit 44,1 oder 48 kHz")
            } else {
                items += OriginalSourceItem("Abtastrate", "nicht auslesbar", MediaInfo.sampleRate(s.audioSampleRateFor(projectAudio)), false, "Projekteinstellung")
            }
            val ch = details.channels
            if (ch != null && ch > 0) {
                val target = if (ch == 1) AudioChannels.MONO else AudioChannels.STEREO
                s = s.copy(audioChannels = target)
                items += OriginalSourceItem("Audiokanäle", MediaInfo.channels(ch), target.label, target.count == ch, if (target.count == ch) null else "Mehrkanalton wird als Stereo gemischt")
            } else {
                items += OriginalSourceItem("Audiokanäle", "nicht auslesbar", s.audioChannelsFor(projectAudio).label, false, "Projekteinstellung")
            }
            val ab = details.audioBitrate?.takeIf { it > 0 }
            if (ab != null) {
                val kbps = ab / 1000.0
                val nearest = ExportSettings.AUDIO_BITRATES.minBy { abs(it - kbps) }
                s = s.copy(audioBitrateKbps = nearest)
                val exact = nearest == kbps.roundToInt()
                items += OriginalSourceItem("Audiobitrate", "${kbps.roundToInt()} kbit/s", "$nearest kbit/s", exact, if (exact) null else "nächste angebotene Stufe")
            } else {
                items += OriginalSourceItem("Audiobitrate", "nicht auslesbar", "${s.audioBitrateKbps} kbit/s", false, "bisherige Einstellung bleibt")
            }
            val audioCodec = MediaInfo.codecLabel(details.audioMime)
            if (audioCodec != null && audioCodec != "AAC") {
                items += OriginalSourceItem("Audio-Codec", audioCodec, "AAC", false, "Ton wird immer als AAC exportiert")
            }
        } else {
            items += OriginalSourceItem("Ton", "keine Tonspur", "${MediaInfo.sampleRate(s.audioSampleRateFor(projectAudio))} · ${s.audioChannelsFor(projectAudio).label}", false, "Projekteinstellung für den Ton der übrigen Spuren")
        }

        // Gerät: Encoder-Grenzen – nächstbeste Einstellung, die das Gerät schafft
        if (check(s) != null) {
            val fallback = fallbacks(s).firstOrNull { check(it.first) == null }
            if (fallback != null) {
                items += OriginalSourceItem("Gerät", "${s.size.width} × ${s.size.height} · ${fpsLabel(s.frameRate.fps)} · ${s.codec.label}", fallback.second, false, "Encoder dieses Geräts schafft die Originalwerte nicht")
                s = fallback.first
            }
        }
        return OriginalSourceResult(details.name, reason, s, items)
    }

    /** Stufenweise geringere Anforderungen: anderer Codec, niedrigere Bildrate, kleinere Bildgröße. */
    private fun fallbacks(s: ExportSettings): List<Pair<ExportSettings, String>> {
        val list = ArrayList<Pair<ExportSettings, String>>()
        val otherCodec = if (s.codec == VideoCodec.H265) VideoCodec.H264 else VideoCodec.H265
        val codecs = listOf(s.codec, otherCodec)
        val rates = ExportSettings.FRAME_RATES.filter { it.fps <= s.frameRate.fps + 0.01 }.sortedByDescending { it.fps }
        val sizes = listOf(s.size) + listOf(2160, 1440, 1080, 720).filter { it < s.size.shortSide }.map { short ->
            val f = short.toDouble() / s.size.shortSide
            Resolution(even((s.size.width * f).roundToInt()), even((s.size.height * f).roundToInt()))
        }
        for (size in sizes) for (rate in rates) for (codec in codecs) {
            if (size == s.size && rate == s.frameRate && codec == s.codec) continue
            var next = withSize(s.copy(frameRate = rate, codec = codec), size.width, size.height)
            // Bitrate mit der Bildgröße/-rate und dem Codec mitführen
            s.videoBitrateKbps?.let { kbps ->
                var t = kbps.toDouble() * (size.width.toDouble() * size.height * rate.fps) / (s.size.width.toDouble() * s.size.height * s.frameRate.fps)
                if (codec != s.codec) t = if (codec == VideoCodec.H264) t / 0.6 else t * 0.6
                next = next.copy(videoBitrateKbps = t.roundToInt().coerceIn(ExportSettings.MIN_VIDEO_KBPS, ExportSettings.MAX_VIDEO_KBPS))
            }
            list += next to "${size.width} × ${size.height} · ${fpsLabel(rate.fps)} · ${codec.label}"
        }
        return list
    }

    /** Bildgröße setzen: Stufe 1080p/4K, wenn sie genau passt, sonst individuell. */
    private fun withSize(s: ExportSettings, w: Int, h: Int): ExportSettings {
        val aspect = AspectRatioPreset.matching(Resolution(w, h))
        if (aspect != null && aspect in ExportSettings.ASPECTS) {
            for (r in listOf(ExportResolution.FULL_HD, ExportResolution.UHD)) {
                val candidate = s.copy(resolution = r, aspect = aspect)
                if (candidate.size == Resolution(w, h)) return candidate
            }
        }
        return s.copy(resolution = ExportResolution.CUSTOM, customWidth = w, customHeight = h, aspect = aspect?.takeIf { it in ExportSettings.ASPECTS } ?: s.aspect)
    }

    private fun even(v: Int) = v - v % 2

    /** „16:9“, „9:16“, „4:3“ … oder gekürztes Verhältnis. */
    fun aspectLabel(w: Int, h: Int): String {
        AspectRatioPreset.matching(Resolution(w, h))?.let { return it.label }
        val g = gcd(w, h).coerceAtLeast(1)
        val a = w / g
        val b = h / g
        return if (a <= 64 && b <= 64) "$a:$b" else String.format(Locale.GERMANY, "%.2f:1", w.toDouble() / h)
    }

    fun fpsLabel(fps: Double): String {
        val rounded = (fps * 1000).roundToInt() / 1000.0
        return if (abs(rounded - rounded.roundToInt()) < 0.001) "${rounded.roundToInt()} fps" else String.format(Locale.GERMANY, "%.3f fps", rounded).replace(Regex("0+ fps$"), " fps")
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) abs(a) else gcd(b, a % b)

    private fun seconds(us: Long) = String.format(Locale.GERMANY, "%.1f s", us / 1_000_000.0)
}
