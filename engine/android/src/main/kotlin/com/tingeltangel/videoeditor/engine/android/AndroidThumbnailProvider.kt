package com.tingeltangel.videoeditor.engine.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.MediaFileFormat
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.engine.api.Filmstrip
import com.tingeltangel.videoeditor.engine.api.ThumbnailProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Vorschaubilder mit Festplatten-Cache.
 *
 * Speicherschonend:
 * - Videos: MediaMetadataRetriever liefert direkt ein verkleinertes Einzelbild (ab API 27).
 * - Bilder: Dekodierung mit inSampleSize, nie in voller Auflösung.
 * - Höchstens zwei Dekodierungen gleichzeitig; Bitmaps werden sofort nach dem Schreiben freigegeben.
 * - Ergebnis als JPEG im Cache-Verzeichnis, Größe begrenzt (älteste Dateien zuerst gelöscht).
 */
class AndroidThumbnailProvider(
    context: Context,
    private val cacheDir: File = File(context.cacheDir, "thumbnails"),
    private val maxCacheBytes: Long = 64L * 1024 * 1024,
) : ThumbnailProvider {

    private val context = context.applicationContext

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher = Dispatchers.IO.limitedParallelism(2)
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val noThumbnail = ConcurrentHashMap.newKeySet<String>()
    private val writes = AtomicInteger(0)

    override suspend fun thumbnail(asset: MediaAsset, maxSizePx: Int): String? = withContext(dispatcher) {
        val key = "${baseKey(asset)}_$maxSizePx"
        if (key in noThumbnail) return@withContext null
        val file = File(cacheDir, "$key.jpg")
        if (file.length() > 0) {
            file.setLastModified(System.currentTimeMillis())
            return@withContext file.path
        }

        val mutex = locks.getOrPut(key) { Mutex() }
        mutex.withLock {
            if (file.length() > 0) return@withLock file.path
            val bitmap = try {
                render(asset, maxSizePx)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } catch (e: OutOfMemoryError) {
                null
            }
            if (bitmap == null) {
                noThumbnail += key
                return@withLock null
            }
            try {
                write(bitmap, file)
            } finally {
                bitmap.recycle()
            }
            if (writes.incrementAndGet() % TRIM_EVERY_WRITES == 0) trimCache()
            file.path
        }
    }

    override suspend fun filmstrip(asset: MediaAsset, frameCount: Int, frameHeightPx: Int): Filmstrip? = withContext(dispatcher) {
        if (asset.type == MediaType.AUDIO) return@withContext null
        val count = if (asset.type == MediaType.IMAGE) 1 else frameCount.coerceIn(1, MAX_FILMSTRIP_FRAMES)
        val aspect = asset.aspectRatio ?: (16f / 9f)
        val frameWidth = (frameHeightPx * aspect).roundToInt().coerceIn(8, frameHeightPx * 4)
        val key = "${baseKey(asset)}_strip${count}_$frameHeightPx"
        if (key in noThumbnail) return@withContext null
        val file = File(cacheDir, "$key.jpg")
        val result = Filmstrip(file.path, count, frameWidth, frameHeightPx)
        if (file.length() > 0) {
            file.setLastModified(System.currentTimeMillis())
            return@withContext result
        }

        locks.getOrPut(key) { Mutex() }.withLock {
            if (file.length() > 0) return@withLock result
            val sprite = try {
                renderFilmstrip(asset, count, frameWidth, frameHeightPx)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } catch (e: OutOfMemoryError) {
                null
            }
            if (sprite == null) {
                noThumbnail += key
                return@withLock null
            }
            try {
                write(sprite, file)
            } finally {
                sprite.recycle()
            }
            if (writes.incrementAndGet() % TRIM_EVERY_WRITES == 0) trimCache()
            result
        }
    }

    /** Zeichnet alle Einzelbilder nebeneinander in ein Bitmap (Center-Crop je Feld). */
    private fun renderFilmstrip(asset: MediaAsset, count: Int, frameWidth: Int, frameHeight: Int): Bitmap? {
        val uri = Uri.parse(asset.uri)
        val sprite = Bitmap.createBitmap(frameWidth * count, frameHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sprite).apply { drawColor(0xFF101214.toInt()) }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        var drawn = 0

        fun place(frame: Bitmap, index: Int) {
            val dst = Rect(index * frameWidth, 0, (index + 1) * frameWidth, frameHeight)
            val dstAspect = frameWidth.toFloat() / frameHeight
            val srcAspect = frame.width.toFloat() / frame.height
            val src = if (srcAspect > dstAspect) {
                val w = (frame.height * dstAspect).roundToInt()
                Rect((frame.width - w) / 2, 0, (frame.width + w) / 2, frame.height)
            } else {
                val h = (frame.width / dstAspect).roundToInt()
                Rect(0, (frame.height - h) / 2, frame.width, (frame.height + h) / 2)
            }
            canvas.drawBitmap(frame, src, dst, paint)
            drawn++
        }

        if (asset.type == MediaType.IMAGE) {
            decodeImage(uri, max(frameWidth, frameHeight) * 2, rotate = asset.format == MediaFileFormat.JPEG)?.let {
                place(it, 0)
                it.recycle()
            }
        } else {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val duration = asset.durationUs.coerceAtLeast(1L)
                // Kurze Clips exakt (sonst wären bei langen GOPs alle Bilder gleich), lange am Keyframe (schnell).
                val option = if (duration <= EXACT_FRAMES_UP_TO_US) {
                    MediaMetadataRetriever.OPTION_CLOSEST
                } else {
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                }
                for (index in 0 until count) {
                    val timeUs = ((index + 0.5) / count * duration).toLong()
                    val frame = if (Build.VERSION.SDK_INT >= 27) {
                        retriever.getScaledFrameAtTime(timeUs, option, frameWidth * 2, frameHeight * 2)
                    } else {
                        retriever.getFrameAtTime(timeUs, option)
                    } ?: continue
                    place(frame, index)
                    frame.recycle()
                }
            } finally {
                runCatching { retriever.release() }
            }
        }
        if (drawn == 0) {
            sprite.recycle()
            return null
        }
        return sprite
    }

    override suspend fun evict(asset: MediaAsset) = withContext(Dispatchers.IO) {
        val prefix = baseKey(asset)
        cacheDir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() }
        noThumbnail.removeAll { it.startsWith(prefix) }
        Unit
    }

    private fun render(asset: MediaAsset, maxSize: Int): Bitmap? {
        val uri = Uri.parse(asset.uri)
        return when (asset.type) {
            MediaType.IMAGE -> decodeImage(uri, maxSize, rotate = asset.format == MediaFileFormat.JPEG)
            MediaType.VIDEO -> videoFrame(uri, asset.durationUs, maxSize)
            MediaType.AUDIO -> embeddedArtwork(uri, maxSize)
            MediaType.TEXT -> null
        }
    }

    private fun videoFrame(uri: Uri, durationUs: Long, maxSize: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            // Leicht hinter dem Anfang, damit Schwarzbilder am Start vermieden werden.
            val timeUs = (durationUs / 10).coerceIn(0L, 1_000_000L)
            val atTime: Bitmap? = if (Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxSize, maxSize)
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            val frame = atTime ?: retriever.frameAtTime ?: return null
            return scaleDown(frame, maxSize)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun embeddedArtwork(uri: Uri, maxSize: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        val picture: ByteArray? = try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture
        } catch (e: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
        }
        val bytes = picture ?: return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSize) }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        return scaleDown(decoded, maxSize)
    }

    private fun decodeImage(uri: Uri, maxSize: Int, rotate: Boolean): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // inJustDecodeBounds: Rückgabe ist immer null, die Maße stehen in bounds.
        val boundsStream = resolver.openInputStream(uri) ?: return null
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSize) }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        var result = flattenAlpha(scaleDown(decoded, maxSize))

        val rotation = if (rotate) exifRotation(context, uri) else 0
        if (rotation != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            val rotated = Bitmap.createBitmap(result, 0, 0, result.width, result.height, matrix, true)
            if (rotated !== result) result.recycle()
            result = rotated
        }
        return result
    }

    /** Größte Zweierpotenz, bei der die lange Kante noch mindestens [maxSize] groß bleibt. */
    private fun sampleSize(width: Int, height: Int, maxSize: Int): Int {
        var sample = 1
        val longest = max(width, height)
        while (longest / (sample * 2) >= maxSize) sample *= 2
        return sample
    }

    private fun scaleDown(bitmap: Bitmap, maxSize: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxSize) return bitmap
        val scale = maxSize.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    /** Transparente PNGs auf dunklem Grund, da JPEG keinen Alphakanal kennt. */
    private fun flattenAlpha(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha()) return bitmap
        val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply {
            drawColor(0xFF1A1D21.toInt())
            drawBitmap(bitmap, 0f, 0f, null)
        }
        bitmap.recycle()
        return flat
    }

    private fun write(bitmap: Bitmap, target: File) {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val temp = File(cacheDir, "${target.name}.tmp")
        FileOutputStream(temp).use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    private fun trimCache() {
        val files = cacheDir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxCacheBytes) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= maxCacheBytes * 3 / 4) break
            total -= file.length()
            file.delete()
        }
    }

    private fun baseKey(asset: MediaAsset): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("${asset.uri}|${asset.fileSizeBytes}".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    private companion object {
        const val JPEG_QUALITY = 85
        const val TRIM_EVERY_WRITES = 20
        const val MAX_FILMSTRIP_FRAMES = 32
        const val EXACT_FRAMES_UP_TO_US = 60_000_000L
    }
}
