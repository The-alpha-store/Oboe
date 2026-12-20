package com.example.audio

import android.content.Context
import com.example.data.LibraryRepository
import com.example.data.StemCacheEntity
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Result of an offline 4-stem separation attempt.
 * When no ONNX Runtime / LiteRT model weights are bundled in app-internal storage,
 * [usedFallbackDspIsolation] is true and DeckLab seamlessly drives its fast C++
 * real-time biquad / mid-side stem isolation approximations.
 */
data class StemSplitResult(
  val trackUri: String,
  val isSplitReady: Boolean,
  val usedFallbackDspIsolation: Boolean,
  val cache: StemCacheEntity? = null,
  val message: String,
)

/**
 * Interface structured for future drop-in offline ONNX Runtime Mobile or LiteRT
 * 4-stem separation models (e.g. Demucs / MDX-Net quantized `.onnx` / `.tflite`).
 */
interface OnDeviceStemSplitter {
  val isMlModelInstalled: Boolean
  suspend fun splitTrackToCache(
    context: Context,
    trackUri: String,
    repository: LibraryRepository,
    onProgress: (Float) -> Unit,
  ): StemSplitResult
}

/**
 * Default strictly-offline implementation checking Room [StemCacheEntity] and
 * local model directory `filesDir/models/`. Falls back gracefully to fast C++
 * biquad/mid-side frequency isolation when no neural model is installed.
 */
class OfflineStemSplitter : OnDeviceStemSplitter {
  override val isMlModelInstalled: Boolean = false

  override suspend fun splitTrackToCache(
    context: Context,
    trackUri: String,
    repository: LibraryRepository,
    onProgress: (Float) -> Unit,
  ): StemSplitResult =
    withContext(Dispatchers.Default) {
      // 1. Check Room cache first so previously separated stems load instantaneously.
      val existing = repository.getStemCache(trackUri)
      if (existing != null &&
        File(existing.vocalsPath).exists() &&
        File(existing.drumsPath).exists() &&
        File(existing.bassPath).exists() &&
        File(existing.melodyPath).exists()
      ) {
        onProgress(1f)
        return@withContext StemSplitResult(
          trackUri = trackUri,
          isSplitReady = true,
          usedFallbackDspIsolation = false,
          cache = existing,
          message = "Loaded cached offline stems (${existing.modelName}).",
        )
      }

      // 2. Check if an offline ONNX / LiteRT model file exists inside app-internal storage.
      val modelDir = File(context.filesDir, "models")
      val modelFile =
        modelDir.listFiles()?.firstOrNull {
          it.extension.equals("onnx", ignoreCase = true) ||
            it.extension.equals("tflite", ignoreCase = true)
        }

      if (modelFile == null) {
        // Quick visual progress sweep to show DSP isolation readiness with zero fake ML claim.
        onProgress(0.35f)
        delay(120L)
        onProgress(0.75f)
        delay(120L)
        onProgress(1.0f)
        return@withContext StemSplitResult(
          trackUri = trackUri,
          isSplitReady = false,
          usedFallbackDspIsolation = true,
          message = "DSP isolation active (add .onnx/.tflite model to filesDir/models/ for ML stems).",
        )
      }

      // Extension hook: invoke ONNX Runtime Mobile / LiteRT session here, write 4 WAV stems
      // into filesDir/stems/<hash>/, and persist StemCacheEntity in Room.
      onProgress(1.0f)
      StemSplitResult(
        trackUri = trackUri,
        isSplitReady = false,
        usedFallbackDspIsolation = true,
        message = "Model detected (${modelFile.name}); using C++ DSP stem isolation fallback.",
      )
    }
}
