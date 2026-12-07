package com.tingeltangel.videoeditor.core.designsystem

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Prozessweiter Speicher-Cache für kleine Vorschaubilder.
 * Größe: 1/16 des verfügbaren Heaps, gemessen in tatsächlichen Pixelbytes.
 */
object ImageMemoryCache {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 16).toInt().coerceAtLeast(4 * 1024)

    private val cache = object : LruCache<String, ImageBitmap>(maxKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = (value.width * value.height * 4 / 1024).coerceAtLeast(1)
    }

    fun get(key: String): ImageBitmap? = cache.get(key)

    fun put(key: String, image: ImageBitmap) {
        cache.put(key, image)
    }

    fun clear() = cache.evictAll()
}

/**
 * Lädt ein Bild asynchron aus einer Datei, die [loadPath] (z. B. ein Thumbnail-Dienst)
 * liefert. Während des Ladens oder wenn kein Bild existiert, wird [placeholder] gezeigt.
 *
 * @param cache false für große Einzelbilder (Vollbildansicht), damit sie keine Vorschaubilder verdrängen.
 */
@Composable
fun AsyncFileImage(
    key: String,
    loadPath: suspend () -> String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    cache: Boolean = true,
    placeholder: @Composable () -> Unit = {},
) {
    val cached = remember(key) { if (cache) ImageMemoryCache.get(key) else null }
    val image by produceState(initialValue = cached, key) {
        if (value != null) return@produceState
        val path = loadPath() ?: return@produceState
        val decoded = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        }
        if (decoded != null && cache) ImageMemoryCache.put(key, decoded)
        value = decoded
    }
    val current = image
    if (current != null) {
        Image(bitmap = current, contentDescription = null, modifier = modifier, contentScale = contentScale)
    } else {
        placeholder()
    }
}
