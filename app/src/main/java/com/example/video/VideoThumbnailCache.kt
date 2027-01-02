package com.example.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Off-thread video thumbnail extractor & bounded memory LruCache (<= 12 MB).
 * Extracts a frame slightly past the start (10% or 1.5s) to avoid blank black intros.
 */
object VideoThumbnailCache {
  private const val MAX_CACHE_BYTES = 12 * 1024 * 1024

  private val cache =
    object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
      override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

  fun getCached(uri: String, targetPx: Int): Bitmap? = cache.get("$uri@$targetPx")

  suspend fun loadThumbnail(
    context: Context,
    uriString: String,
    targetPx: Int = 256,
  ): Bitmap? {
    val key = "$uriString@$targetPx"
    cache.get(key)?.let { return it }
    return withContext(Dispatchers.IO) {
      cache.get(key)?.let { return@withContext it }
      val retriever = MediaMetadataRetriever()
      try {
        retriever.setDataSource(context.applicationContext, Uri.parse(uriString))
        val durMs =
          retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?.coerceAtLeast(0L)
            ?: 0L
        val sampleTimeUs =
          if (durMs > 2_000L) {
            minOf(durMs / 10L, 10_000L) * 1_000L
          } else {
            0L
          }
        val frame =
          retriever.getFrameAtTime(sampleTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: return@withContext null
        val scaled = scaleDown(frame, targetPx)
        if (scaled !== frame) frame.recycle()
        cache.put(key, scaled)
        scaled
      } catch (_: Throwable) {
        null
      } finally {
        runCatching { retriever.release() }
      }
    }
  }

  private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
    val maxSide = max(src.width, src.height)
    if (maxSide <= maxDim || maxDim <= 0) return src
    val ratio = maxDim.toFloat() / maxSide.toFloat()
    val w = (src.width * ratio).roundToInt().coerceAtLeast(1)
    val h = (src.height * ratio).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(src, w, h, true)
  }
}

@Composable
fun rememberVideoThumbnail(uri: String?, targetPx: Int = 256): ImageBitmap? {
  val context = LocalContext.current
  var bitmap by remember(uri, targetPx) {
    mutableStateOf(uri?.let { VideoThumbnailCache.getCached(it, targetPx) })
  }
  LaunchedEffect(uri, targetPx) {
    if (uri == null) {
      bitmap = null
      return@LaunchedEffect
    }
    bitmap = VideoThumbnailCache.getCached(uri, targetPx)
      ?: VideoThumbnailCache.loadThumbnail(context, uri, targetPx)
  }
  return remember(bitmap) { bitmap?.asImageBitmap() }
}
