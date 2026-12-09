package com.tingeltangel.videoeditor.engine.android

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaFileFormat
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.SourceDetails
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.MediaProbe
import com.tingeltangel.videoeditor.engine.api.ProbeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import android.media.MediaFormat as AndroidMediaFormat

/**
 * Analysiert Mediendateien mit Android-Bordmitteln:
 * MediaExtractor (Spuren, Codecs, Bildrate, Abtastrate), MediaMetadataRetriever
 * (Dauer, Rotation, Bitrate) und BitmapFactory/Exif für Bilder. Es wird nichts dekodiert
 * oder vollständig in den Speicher geladen.
 */
class AndroidMediaProbe(
    context: Context,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = { System.currentTimeMillis() },
) : MediaProbe {

    private val context = context.applicationContext
    private val resolver: ContentResolver get() = context.contentResolver

    override suspend fun probe(uri: String): ProbeResult = withContext(Dispatchers.IO) {
        val parsed = Uri.parse(uri)
        val meta = fileMeta(parsed)
        val fileName = meta.displayName ?: parsed.lastPathSegment ?: "Datei"
        val mimeType = runCatching { resolver.getType(parsed) }.getOrNull()
        val format = MediaFileFormat.detect(mimeType, fileName)
            ?: return@withContext ProbeResult.Unsupported(fileName, unsupportedDetail(fileName, mimeType))
        val name = fileName.substringBeforeLast('.').ifBlank { fileName }

        try {
            val asset = when (format.type) {
                MediaType.IMAGE -> probeImage(parsed, uri, name, format, mimeType, meta.size)
                MediaType.VIDEO, MediaType.AUDIO -> probeAudioVideo(parsed, uri, name, format, mimeType, meta.size)
                MediaType.TEXT -> null
            }
            if (asset != null) {
                ProbeResult.Success(asset)
            } else {
                ProbeResult.Unreadable(fileName, "Keine lesbare Bild- oder Tonspur gefunden")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProbeResult.Unreadable(fileName, e.message ?: e.javaClass.simpleName)
        }
    }

    override fun retainAccess(uri: String): Boolean {
        val parsed = Uri.parse(uri)
        if (parsed.scheme != ContentResolver.SCHEME_CONTENT) return true
        return runCatching {
            resolver.takePersistableUriPermission(parsed, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        }.getOrDefault(false)
    }

    override suspend fun isAvailable(uri: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            resolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    private fun probeImage(
        uri: Uri,
        rawUri: String,
        name: String,
        format: MediaFileFormat,
        mimeType: String?,
        size: Long?,
    ): MediaAsset? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // Mit inJustDecodeBounds liefert decodeStream immer null – nur die Maße landen in options.
        val stream = resolver.openInputStream(uri) ?: throw IOException("Datei kann nicht geöffnet werden")
        stream.use { BitmapFactory.decodeStream(it, null, options) }
        if (options.outWidth <= 0 || options.outHeight <= 0) return null

        val rotation = if (format == MediaFileFormat.JPEG) exifRotation(context, uri) else 0
        val swap = rotation == 90 || rotation == 270
        return MediaAsset(
            id = newId(),
            uri = rawUri,
            name = name,
            type = MediaType.IMAGE,
            durationUs = TimelineOps.DEFAULT_STILL_DURATION_US,
            width = if (swap) options.outHeight else options.outWidth,
            height = if (swap) options.outWidth else options.outHeight,
            mimeType = options.outMimeType ?: mimeType,
            format = format,
            fileSizeBytes = size,
            importedAt = clock(),
        )
    }

    override suspend fun inspect(uri: String): SourceDetails? = withContext(Dispatchers.IO) {
        try {
            inspectFile(Uri.parse(uri))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Technische Daten für „Originalquelle“: Spurdaten aus dem MediaExtractor (Codec, Bitrate je
     * Spur, Bildrate, Farbübertragung/Profil für HDR, Ton), Drehung, Gesamtbitrate und Bildanzahl
     * aus dem MediaMetadataRetriever. Fehlende Werte bleiben null.
     */
    private fun inspectFile(uri: Uri): SourceDetails? {
        val meta = fileMeta(uri)
        val fileName = meta.displayName ?: uri.lastPathSegment ?: "Datei"
        var videoMime: String? = null
        var width: Int? = null
        var height: Int? = null
        var frameRate: Float? = null
        var videoBitrate: Int? = null
        var hdr: String? = null
        var bitDepth: Int? = null
        var audioMime: String? = null
        var sampleRate: Int? = null
        var channels: Int? = null
        var audioBitrate: Int? = null
        var trackDurationUs = 0L
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (index in 0 until extractor.trackCount) {
                val track = extractor.getTrackFormat(index)
                val mime = track.getString(AndroidMediaFormat.KEY_MIME) ?: continue
                track.longOrNull(AndroidMediaFormat.KEY_DURATION)?.let { trackDurationUs = max(trackDurationUs, it) }
                if (mime.startsWith("video/") && videoMime == null) {
                    videoMime = mime
                    width = track.intOrNull(AndroidMediaFormat.KEY_WIDTH)
                    height = track.intOrNull(AndroidMediaFormat.KEY_HEIGHT)
                    frameRate = track.numberOrNull(AndroidMediaFormat.KEY_FRAME_RATE)
                    videoBitrate = track.intOrNull(AndroidMediaFormat.KEY_BIT_RATE)
                    when (track.intOrNull(AndroidMediaFormat.KEY_COLOR_TRANSFER)) {
                        AndroidMediaFormat.COLOR_TRANSFER_HLG -> hdr = "HLG"
                        AndroidMediaFormat.COLOR_TRANSFER_ST2084 -> hdr = "HDR10"
                    }
                    val profile = track.intOrNull(AndroidMediaFormat.KEY_PROFILE)
                    if (mime == AndroidMediaFormat.MIMETYPE_VIDEO_HEVC && profile != null) {
                        when (profile) {
                            MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 -> bitDepth = 10
                            MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 -> { bitDepth = 10; hdr = hdr ?: "HDR10" }
                            MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus -> { bitDepth = 10; hdr = "HDR10+" }
                        }
                    }
                } else if (mime.startsWith("audio/") && audioMime == null) {
                    audioMime = mime
                    sampleRate = track.intOrNull(AndroidMediaFormat.KEY_SAMPLE_RATE)
                    channels = track.intOrNull(AndroidMediaFormat.KEY_CHANNEL_COUNT)
                    audioBitrate = track.intOrNull(AndroidMediaFormat.KEY_BIT_RATE)
                }
            }
        } finally {
            extractor.release()
        }
        if (videoMime == null && audioMime == null) return null

        var durationMs: Long? = null
        var rotation = 0
        var containerBitrate: Int? = null
        var frameCount: Long? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            containerBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
            if (Build.VERSION.SDK_INT >= 28 && videoMime != null) {
                frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
            }
            if (Build.VERSION.SDK_INT >= 30 && hdr == null) {
                when (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER)?.toIntOrNull()) {
                    AndroidMediaFormat.COLOR_TRANSFER_HLG -> hdr = "HLG"
                    AndroidMediaFormat.COLOR_TRANSFER_ST2084 -> hdr = "HDR10"
                }
            }
            if (width == null) width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            if (height == null) height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
        } catch (e: RuntimeException) {
            // Container, die der Retriever nicht kennt: Extractor-Daten reichen
        } finally {
            runCatching { retriever.release() }
        }
        val durationUs = durationMs?.takeIf { it > 0 }?.times(1_000) ?: trackDurationUs
        // Bildrate fehlt oder ist ungenau (variable Bildrate): aus Bildanzahl und Dauer
        if (videoMime != null && frameRate == null && frameCount != null && durationUs > 0) frameRate = frameCount * 1_000_000f / durationUs
        // Gesamtbitrate fehlt: aus Dateigröße und Dauer
        if (containerBitrate == null && meta.size != null && durationUs > 0) containerBitrate = (meta.size * 8_000_000.0 / durationUs).toInt()
        if (rotation == 90 || rotation == 270) {
            val swap = width
            width = height
            height = swap
        }
        return SourceDetails(
            name = fileName.substringBeforeLast('.').ifBlank { fileName },
            width = width, height = height,
            frameRate = frameRate?.let { (it * 1000).roundToInt() / 1000f },
            videoMime = videoMime,
            videoBitrate = videoBitrate,
            hdr = hdr,
            bitDepth = bitDepth,
            audioMime = audioMime,
            sampleRate = sampleRate,
            channels = channels,
            audioBitrate = audioBitrate,
            containerBitrate = containerBitrate,
            durationUs = durationUs,
        )
    }

    private fun probeAudioVideo(
        uri: Uri,
        rawUri: String,
        name: String,
        format: MediaFileFormat,
        mimeType: String?,
        size: Long?,
    ): MediaAsset? {
        var videoMime: String? = null
        var audioMime: String? = null
        var width: Int? = null
        var height: Int? = null
        var frameRate: Float? = null
        var sampleRate: Int? = null
        var channels: Int? = null
        var trackDurationUs = 0L

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (index in 0 until extractor.trackCount) {
                val track = extractor.getTrackFormat(index)
                val mime = track.getString(AndroidMediaFormat.KEY_MIME) ?: continue
                track.longOrNull(AndroidMediaFormat.KEY_DURATION)?.let { trackDurationUs = max(trackDurationUs, it) }
                if (mime.startsWith("video/") && videoMime == null) {
                    videoMime = mime
                    width = track.intOrNull(AndroidMediaFormat.KEY_WIDTH)
                    height = track.intOrNull(AndroidMediaFormat.KEY_HEIGHT)
                    frameRate = track.numberOrNull(AndroidMediaFormat.KEY_FRAME_RATE)
                } else if (mime.startsWith("audio/") && audioMime == null) {
                    audioMime = mime
                    sampleRate = track.intOrNull(AndroidMediaFormat.KEY_SAMPLE_RATE)
                    channels = track.intOrNull(AndroidMediaFormat.KEY_CHANNEL_COUNT)
                }
            }
        } finally {
            extractor.release()
        }

        var durationMs: Long? = null
        var rotation = 0
        var bitrate: Int? = null
        var frameCount: Long? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
            if (Build.VERSION.SDK_INT >= 28 && videoMime != null) {
                frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
            }
            if (width == null) width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            if (height == null) height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
        } catch (e: RuntimeException) {
            // Einige Container (z. B. rohe ADTS-AAC) kennt der Retriever nicht – die Extractor-Daten reichen.
        } finally {
            runCatching { retriever.release() }
        }

        val isVideo = format.type == MediaType.VIDEO && videoMime != null
        if (!isVideo && audioMime == null) return null

        val durationUs = durationMs?.takeIf { it > 0 }?.times(1_000) ?: trackDurationUs
        if (isVideo && frameRate == null && frameCount != null && durationUs > 0) {
            frameRate = frameCount * 1_000_000f / durationUs
        }
        if (rotation == 90 || rotation == 270) {
            val swap = width
            width = height
            height = swap
        }

        return MediaAsset(
            id = newId(),
            uri = rawUri,
            name = name,
            type = if (isVideo) MediaType.VIDEO else MediaType.AUDIO,
            durationUs = durationUs,
            width = if (isVideo) width else null,
            height = if (isVideo) height else null,
            hasAudio = audioMime != null,
            mimeType = mimeType,
            format = format,
            fileSizeBytes = size,
            frameRate = frameRate?.let { (it * 1000).roundToInt() / 1000f },
            videoCodec = if (isVideo) videoMime else null,
            audioCodec = audioMime,
            sampleRate = sampleRate,
            channelCount = channels,
            bitrate = bitrate,
            importedAt = clock(),
        )
    }

    private data class FileMeta(val displayName: String?, val size: Long?)

    private fun fileMeta(uri: Uri): FileMeta {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val file = File(uri.path.orEmpty())
            return FileMeta(file.name, file.length().takeIf { file.exists() })
        }
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                FileMeta(
                    displayName = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) cursor.getString(nameIndex) else null,
                    size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else null,
                )
            }
        }.getOrNull() ?: FileMeta(null, null)
    }

    private fun unsupportedDetail(fileName: String, mimeType: String?): String {
        val extension = fileName.substringAfterLast('.', "").uppercase()
        val what = when {
            extension.isNotEmpty() -> ".$extension"
            mimeType != null -> mimeType
            else -> "unbekanntes Format"
        }
        return "$what wird nicht unterstützt (erlaubt: ${MediaFileFormat.supportedLabel})"
    }
}

internal fun exifRotation(context: Context, uri: Uri): Int = runCatching {
    context.contentResolver.openInputStream(uri)?.use { stream ->
        when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
            else -> 0
        }
    } ?: 0
}.getOrDefault(0)

private fun AndroidMediaFormat.intOrNull(key: String): Int? =
    if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

private fun AndroidMediaFormat.longOrNull(key: String): Long? =
    if (containsKey(key)) runCatching { getLong(key) }.getOrNull() else null

/** Bildraten werden je nach Container als Integer oder Float abgelegt. */
private fun AndroidMediaFormat.numberOrNull(key: String): Float? {
    if (!containsKey(key)) return null
    return runCatching { getInteger(key).toFloat() }.getOrNull()
        ?: runCatching { getFloat(key) }.getOrNull()
}
