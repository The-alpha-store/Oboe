package com.example.audio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.util.Collections
import java.util.LinkedHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Off-main-thread album artwork loader backed by a byte-budgeted [LruCache].
 * Caches misses too so fast Library scrolling never re-opens MediaMetadataRetriever
 * for tracks without embedded artwork.
 */
object AlbumArtCache {
  private const val MAX_CACHE_BYTES = 8 * 1024 * 1024
  private const val MAX_MISSING_KEYS = 256

  private val cacheBytes: Int =
    ((Runtime.getRuntime().maxMemory() / 16L).toInt()).coerceIn(2 * 1024 * 1024, MAX_CACHE_BYTES)

  private val memoryCache =
    object : LruCache<String, Bitmap>(cacheBytes) {
      override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

  private val missingKeys: MutableSet<String> =
    Collections.synchronizedSet(
      Collections.newSetFromMap(
        object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
          override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
            size > MAX_MISSING_KEYS
        }
      )
    )

  fun getCached(uriString: String?, targetPx: Int = 192): Bitmap? {
    if (uriString.isNullOrBlank()) return null
    return memoryCache.get(cacheKey(uriString, targetPx))
  }

  suspend fun load(context: Context, uriString: String?, targetPx: Int = 192): Bitmap? {
    if (uriString.isNullOrBlank()) return null
    val key = cacheKey(uriString, targetPx)
    memoryCache.get(key)?.let { return it }
    if (missingKeys.contains(key)) return null

    val appCtx = context.applicationContext
    return withContext(Dispatchers.IO) {
      memoryCache.get(key)?.let { return@withContext it }
      if (missingKeys.contains(key)) return@withContext null

      val uri = runCatching { Uri.parse(uriString) }.getOrNull()
      val bitmap =
        if (uri != null) {
          loadThumbnailApi29(appCtx, uri, targetPx) ?: loadEmbeddedArt(appCtx, uri, targetPx)
        } else {
          null
        }

      if (bitmap != null) {
        memoryCache.put(key, bitmap)
      } else {
        missingKeys.add(key)
      }
      bitmap
    }
  }

  fun clear() {
    memoryCache.evictAll()
    missingKeys.clear()
  }

  private fun cacheKey(uriString: String, targetPx: Int): String {
    val bucket = if (targetPx <= 128) 128 else 256
    return "$bucket|$uriString"
  }

  private fun loadThumbnailApi29(context: Context, uri: Uri, targetPx: Int): Bitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    return runCatching {
      context.contentResolver.loadThumbnail(uri, Size(targetPx, targetPx), null)
    }.getOrNull()
  }

  private fun loadEmbeddedArt(context: Context, uri: Uri, targetPx: Int): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(context, uri)
      val bytes = retriever.embeddedPicture ?: return null
      decodeDownsampled(bytes, targetPx)
    } catch (_: Throwable) {
      null
    } finally {
      runCatching { retriever.release() }
    }
  }

  internal fun decodeDownsampled(bytes: ByteArray, targetPx: Int): Bitmap? {
    if (bytes.isEmpty() || targetPx <= 0) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (bounds.outWidth / (sampleSize * 2) >= targetPx && bounds.outHeight / (sampleSize * 2) >= targetPx) {
      sampleSize *= 2
    }
    val opts =
      BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.RGB_565
      }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
  }
}

/**
 * Loads album art asynchronously off the main thread with instant [LruCache] hits.
 */
@Composable
fun rememberAlbumArt(uriString: String?, targetPx: Int = 192): ImageBitmap? {
  val context = LocalContext.current
  val bitmap by produceState<Bitmap?>(
    initialValue = AlbumArtCache.getCached(uriString, targetPx),
    key1 = uriString,
    key2 = targetPx,
  ) {
    if (uriString.isNullOrBlank()) {
      value = null
    } else if (value == null) {
      value = AlbumArtCache.load(context, uriString, targetPx)
    }
  }
  return bitmap?.asImageBitmap()
}
