package com.tingeltangel.videoeditor.engine.android

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.engine.api.MediaProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/** Liest Metadaten über die Android-Bordmittel (MediaMetadataRetriever, BitmapFactory). */
class AndroidMediaProbe(
    context: Context,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : MediaProbe {

    private val context = context.applicationContext

    override suspend fun probe(uri: String): MediaAsset? = withContext(Dispatchers.IO) {
        runCatching { probeBlocking(Uri.parse(uri), uri) }.getOrNull()
    }

    private fun probeBlocking(uri: Uri, rawUri: String): MediaAsset? {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri)
        val name = displayName(uri)?.substringBeforeLast('.')?.ifBlank { null }
            ?: uri.lastPathSegment
            ?: "Medium"

        if (mimeType?.startsWith("image/") == true) {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            return MediaAsset(
                id = newId(), uri = rawUri, name = name, type = MediaType.IMAGE,
                durationUs = TimelineOps.DEFAULT_STILL_DURATION_US,
                width = options.outWidth.takeIf { it > 0 },
                height = options.outHeight.takeIf { it > 0 },
                mimeType = mimeType,
            )
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            if (!hasVideo && !hasAudio) return null

            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            var width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            var height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) {
                val swap = width
                width = height
                height = swap
            }
            return MediaAsset(
                id = newId(), uri = rawUri, name = name,
                type = if (hasVideo) MediaType.VIDEO else MediaType.AUDIO,
                durationUs = durationMs * 1_000,
                width = width, height = height,
                hasAudio = hasAudio,
                mimeType = mimeType,
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
}
