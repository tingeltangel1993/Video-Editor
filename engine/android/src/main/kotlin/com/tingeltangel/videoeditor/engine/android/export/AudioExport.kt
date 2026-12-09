package com.tingeltangel.videoeditor.engine.android.export

import android.util.Log
import com.tingeltangel.videoeditor.core.model.AudioFileFormat
import com.tingeltangel.videoeditor.core.model.ExportPlan
import com.tingeltangel.videoeditor.core.model.ExportSettings
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.engine.android.AudioConformer
import com.tingeltangel.videoeditor.engine.api.ExportPhase
import com.tingeltangel.videoeditor.engine.api.audio.MixPlan
import com.tingeltangel.videoeditor.engine.api.audio.SourceLookup
import com.tingeltangel.videoeditor.engine.api.audio.WavWriter
import java.io.File

/**
 * Nur Ton exportieren: derselbe Mix wie Wiedergabe und Video-Export ([ExportAudio] → [MixPlan],
 * alle hörbaren Spuren an ihrer Timeline-Position mit Lautstärke, Panorama, Effekten, Hüllkurven
 * und Master-Kette; stumme Spuren und Solo wie in der Wiedergabe) über die ganze Timeline-Länge –
 * also synchron zum Video-Export. Ausgabe: MP3 (LAME, CBR) oder WAV (16/24 Bit, 32 Bit Float).
 */
internal class AudioOnlyJob(
    private val project: Project,
    private val settings: ExportSettings,
    private val output: File,
    private val sources: SourceLookup,
    private val isCancelled: () -> Boolean,
) {
    var encoder = ""
        private set

    fun execute(progress: (AudioOnlyJob, ExportPhase, Long, Long) -> Unit): ExportStats {
        val mixRate = AudioConformer.MIX_SAMPLE_RATE
        val outRate = settings.audioSampleRateFor(project.settings.audio).takeIf { it in ExportSettings.AUDIO_SAMPLE_RATES } ?: mixRate
        val channels = settings.audioChannelsFor(project.settings.audio).count.coerceIn(1, 2)
        val durationUs = project.timeline.durationUs
        val total = ExportPlan.audioFrames(durationUs, outRate)
        val sound = ExportAudio(MixPlan.build(project, mixRate), sources, mixRate, outRate, 0L)
        val block = ExportAudio.BLOCK
        val stereo = FloatArray(block * 2)
        val pcm = FloatArray(block * channels)
        var mp3: Mp3Encoder? = null
        var wav: WavWriter? = null
        var ok = false
        try {
            when (settings.audioFormat) {
                AudioFileFormat.MP3 -> {
                    mp3 = Mp3Encoder(output, outRate, channels, settings.mp3BitrateKbps)
                    encoder = Mp3Encoder.version() ?: "LAME"
                }
                AudioFileFormat.WAV -> {
                    val e = settings.wavEncoding
                    wav = WavWriter(output, outRate, channels, e.bitsPerSample, e.isFloat)
                    encoder = "PCM ${e.label}"
                }
            }
            Log.i(AndroidExportEngine.TAG, "Audio-Export ${settings.audioFormat.label} ${settings.summary}, ${outRate} Hz, ${if (channels == 1) "Mono" else "Stereo"}, $total Samples (${durationUs / 1000} ms)")
            progress(this, ExportPhase.RENDERING, 0, total)
            var done = 0L
            var lastReport = 0L
            while (done < total) {
                if (isCancelled()) throw ExportCancelled()
                val n = minOf(block.toLong(), total - done).toInt()
                sound.read(stereo, n)
                val data = if (channels == 2) stereo else {
                    for (i in 0 until n) pcm[i] = (stereo[i * 2] + stereo[i * 2 + 1]) * 0.5f
                    pcm
                }
                mp3?.write(data, n)
                wav?.write(data, n)
                done += n
                if (done - lastReport >= outRate / 10 || done == total) {
                    progress(this, ExportPhase.RENDERING, done, total)
                    lastReport = done
                }
            }
            progress(this, ExportPhase.FINISHING, total, total)
            mp3?.finish()
            wav?.close()
            ok = true
            return ExportStats(total, durationUs, 0, 0, encoder, hardware = false, inexactFrames = 0)
        } finally {
            if (!ok) {
                mp3?.abort()
                wav?.abort()
            }
        }
    }
}
