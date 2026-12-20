package com.example.audio

import android.content.ContentUris
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Result of decoding a local audio file into interleaved stereo float PCM.
 */
data class DecodedTrack(
  val displayName: String,
  val pcmStereo: FloatArray,
  val frameCount: Long,
  val sampleRate: Int,
  val durationSeconds: Float,
  val waveformPeaks: FloatArray,
)

/**
 * Decodes local MP3, WAV, M4A, AAC, FLAC, and OGG files picked via Android's
 * Storage Access Framework (SAF) into interleaved stereo float PCM buffers
 * using native MediaExtractor + MediaCodec.
 *
 * Zero storage permissions and zero third-party C++ decoder dependencies required.
 */
object AudioDecoder {
  private const val DECODE_TIMEOUT_US = 10_000L
  private const val WAVEFORM_BARS = 96
  // Safety limit (~10 minutes of stereo 48 kHz float = ~220 MB) to guard against OOM.
  private const val MAX_OUTPUT_FRAMES = 48_000L * 60L * 10L

  suspend fun decode(context: Context, uri: Uri): Result<DecodedTrack> =
    withContext(Dispatchers.IO) {
      runCatching {
        val displayName = resolveDisplayName(context, uri)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var afd: AssetFileDescriptor? = null
        var pfd: ParcelFileDescriptor? = null

        try {
          val opened = openExtractorDataSource(context, uri, extractor)
          afd = opened.first
          pfd = opened.second

          val audioTrackIndex = findFirstAudioTrack(extractor)
            ?: throw IllegalArgumentException("No audio track found in selected file.")

          extractor.selectTrack(audioTrackIndex)
          val inputFormat = extractor.getTrackFormat(audioTrackIndex)
          val mime = inputFormat.getString(MediaFormat.KEY_MIME)
            ?: throw IllegalArgumentException("Unsupported audio format (missing MIME type).")

          var sampleRate = inputFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44_100)
          var channelCount = inputFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 2)
          var pcmEncoding =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
              inputFormat.getIntegerOrDefault(
                MediaFormat.KEY_PCM_ENCODING,
                AudioFormat.ENCODING_PCM_16BIT,
              )
            } else {
              AudioFormat.ENCODING_PCM_16BIT
            }

          codec = MediaCodec.createDecoderByType(mime)
          codec.configure(inputFormat, null, null, 0)
          codec.start()

          val bufferInfo = MediaCodec.BufferInfo()
          val chunks = ArrayList<FloatArray>(64)
          var totalFrames = 0L
          var inputDone = false
          var outputDone = false
          var truncated = false

          while (!outputDone) {
            if (!inputDone) {
              val inIndex = codec.dequeueInputBuffer(DECODE_TIMEOUT_US)
              if (inIndex >= 0) {
                val inputBuffer = codec.getInputBuffer(inIndex)
                if (inputBuffer != null) {
                  val sampleSize = extractor.readSampleData(inputBuffer, 0)
                  if (sampleSize < 0) {
                    codec.queueInputBuffer(
                      inIndex,
                      0,
                      0,
                      0L,
                      MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                    )
                    inputDone = true
                  } else {
                    val pts = extractor.sampleTime.coerceAtLeast(0L)
                    codec.queueInputBuffer(inIndex, 0, sampleSize, pts, 0)
                    extractor.advance()
                  }
                }
              }
            }

            val outIndex = codec.dequeueOutputBuffer(bufferInfo, DECODE_TIMEOUT_US)
            when {
              outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                val outFormat = codec.outputFormat
                sampleRate = outFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
                channelCount =
                  outFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channelCount)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                  pcmEncoding =
                    outFormat.getIntegerOrDefault(MediaFormat.KEY_PCM_ENCODING, pcmEncoding)
                }
              }

              outIndex >= 0 -> {
                val outputBuffer = codec.getOutputBuffer(outIndex)
                if (outputBuffer != null && bufferInfo.size > 0 && !truncated) {
                  outputBuffer.position(bufferInfo.offset)
                  outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                  outputBuffer.order(ByteOrder.LITTLE_ENDIAN)

                  val stereoChunk =
                    convertToStereoFloat(
                      outputBuffer = outputBuffer,
                      sizeBytes = bufferInfo.size,
                      channels = max(1, channelCount),
                      pcmEncoding = pcmEncoding,
                    )

                  if (stereoChunk.isNotEmpty()) {
                    val chunkFrames = stereoChunk.size / 2L
                    if (totalFrames + chunkFrames <= MAX_OUTPUT_FRAMES) {
                      chunks.add(stereoChunk)
                      totalFrames += chunkFrames
                    } else {
                      val remainingFrames = (MAX_OUTPUT_FRAMES - totalFrames).toInt()
                      if (remainingFrames > 0) {
                        chunks.add(stereoChunk.copyOf(remainingFrames * 2))
                        totalFrames += remainingFrames
                      }
                      truncated = true
                    }
                  }
                }

                codec.releaseOutputBuffer(outIndex, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || truncated) {
                  outputDone = true
                }
              }

              outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                // Continue polling until EOS is reached.
              }
            }
          }

          if (totalFrames <= 0L) {
            throw IllegalStateException("Decoded audio stream is empty.")
          }

          val totalSamples = (totalFrames * 2L).toInt()
          val merged = FloatArray(totalSamples)
          var writePos = 0
          for (chunk in chunks) {
            System.arraycopy(chunk, 0, merged, writePos, chunk.size)
            writePos += chunk.size
          }
          chunks.clear()

          val waveform = buildWaveformPeaks(merged, totalFrames, WAVEFORM_BARS)
          val durationSec = totalFrames.toFloat() / max(8000, sampleRate).toFloat()

          DecodedTrack(
            displayName = displayName,
            pcmStereo = merged,
            frameCount = totalFrames,
            sampleRate = sampleRate,
            durationSeconds = durationSec,
            waveformPeaks = waveform,
          )
        } finally {
          try {
            codec?.stop()
          } catch (_: Throwable) {
          }
          try {
            codec?.release()
          } catch (_: Throwable) {
          }
          try {
            extractor.release()
          } catch (_: Throwable) {
          }
          try {
            afd?.close()
          } catch (_: Throwable) {
          }
          try {
            pfd?.close()
          } catch (_: Throwable) {
          }
        }
      }
    }

  /**
   * Opens a MediaExtractor data source reliably across SAF document URIs, MediaStore URIs
   * (including external_primary / SD card volumes), and file:// URIs on Android 8–16+.
   */
  private fun openExtractorDataSource(
    context: Context,
    uri: Uri,
    extractor: MediaExtractor,
  ): Pair<AssetFileDescriptor?, ParcelFileDescriptor?> {
    val resolver = context.contentResolver
    val candidates = buildCandidateUris(uri)
    var lastError: Throwable? = null

    for (candidate in candidates) {
      // 1) AssetFileDescriptor — handles scoped storage MediaStore & SAF offsets cleanly.
      try {
        val afd = resolver.openAssetFileDescriptor(candidate, "r")
        if (afd != null) {
          try {
            if (afd.declaredLength < 0L) {
              extractor.setDataSource(afd.fileDescriptor)
            } else {
              extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.declaredLength)
            }
            return afd to null
          } catch (t: Throwable) {
            lastError = t
            runCatching { afd.close() }
          }
        }
      } catch (t: Throwable) {
        lastError = t
      }

      // 2) ParcelFileDescriptor — works on some OEM ROMs where openAssetFileDescriptor fails.
      try {
        val pfd = resolver.openFileDescriptor(candidate, "r")
        if (pfd != null) {
          try {
            extractor.setDataSource(pfd.fileDescriptor)
            return null to pfd
          } catch (t: Throwable) {
            lastError = t
            runCatching { pfd.close() }
          }
        }
      } catch (t: Throwable) {
        lastError = t
      }

      // 3) Direct context + Uri binding.
      try {
        extractor.setDataSource(context, candidate, null)
        return null to null
      } catch (t: Throwable) {
        lastError = t
      }

      // 4) File path fallback for file:// URIs or readable MediaStore DATA paths.
      if (candidate.scheme == "file" && !candidate.path.isNullOrBlank()) {
        try {
          val file = File(candidate.path!!)
          if (file.canRead()) {
            extractor.setDataSource(file.absolutePath)
            return null to null
          }
        } catch (t: Throwable) {
          lastError = t
        }
      }
    }

    // 5) Last resort for MediaStore URIs: query DATA path or copy-stream? Try DATA if readable.
    val dataPath = resolveMediaStoreDataPath(context, uri)
    if (dataPath != null) {
      try {
        val file = File(dataPath)
        if (file.canRead()) {
          extractor.setDataSource(file.absolutePath)
          return null to null
        }
      } catch (t: Throwable) {
        lastError = t
      }
    }

    throw lastError
      ?: IllegalStateException("Cannot open audio file. Check storage permission or re-scan library.")
  }

  private fun buildCandidateUris(uri: Uri): List<Uri> {
    val list = ArrayList<Uri>(3)
    list.add(uri)
    val id = runCatching { ContentUris.parseId(uri) }.getOrNull()
    if (id != null && uri.authority == MediaStore.AUTHORITY) {
      val externalUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
      if (externalUri != uri) list.add(externalUri)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val primaryUri =
          ContentUris.withAppendedId(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            id,
          )
        if (primaryUri != uri && primaryUri != externalUri) list.add(primaryUri)
      }
    }
    return list
  }

  @Suppress("DEPRECATION")
  private fun resolveMediaStoreDataPath(context: Context, uri: Uri): String? {
    if (uri.authority != MediaStore.AUTHORITY) return null
    return runCatching {
      context.contentResolver.query(
        uri,
        arrayOf(MediaStore.Audio.Media.DATA),
        null,
        null,
        null,
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          val idx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
          if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
        } else {
          null
        }
      }
    }.getOrNull()
  }

  private fun findFirstAudioTrack(extractor: MediaExtractor): Int? {
    for (i in 0 until extractor.trackCount) {
      val format = extractor.getTrackFormat(i)
      val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
      if (mime.startsWith("audio/")) {
        return i
      }
    }
    return null
  }

  private fun convertToStereoFloat(
    outputBuffer: java.nio.ByteBuffer,
    sizeBytes: Int,
    channels: Int,
    pcmEncoding: Int,
  ): FloatArray {
    return when (pcmEncoding) {
      AudioFormat.ENCODING_PCM_FLOAT -> {
        val sampleCount = sizeBytes / 4
        val frameCount = sampleCount / channels
        val out = FloatArray(frameCount * 2)
        val fb = outputBuffer.asFloatBuffer()
        for (f in 0 until frameCount) {
          val base = f * channels
          val left = fb.get(base)
          val right = if (channels >= 2) fb.get(base + 1) else left
          out[f * 2] = left.coerceIn(-1.0f, 1.0f)
          out[f * 2 + 1] = right.coerceIn(-1.0f, 1.0f)
        }
        out
      }

      AudioFormat.ENCODING_PCM_8BIT -> {
        val frameCount = sizeBytes / channels
        val out = FloatArray(frameCount * 2)
        for (f in 0 until frameCount) {
          val base = f * channels
          val left = ((outputBuffer.get(outputBuffer.position() + base).toInt() and 0xFF) - 128) / 128.0f
          val right =
            if (channels >= 2) {
              ((outputBuffer.get(outputBuffer.position() + base + 1).toInt() and 0xFF) - 128) / 128.0f
            } else {
              left
            }
          out[f * 2] = left
          out[f * 2 + 1] = right
        }
        out
      }

      else -> {
        // Default: ENCODING_PCM_16BIT
        val sampleCount = sizeBytes / 2
        val frameCount = sampleCount / channels
        val out = FloatArray(frameCount * 2)
        val sb = outputBuffer.asShortBuffer()
        val invScale = 1.0f / 32768.0f
        for (f in 0 until frameCount) {
          val base = f * channels
          val left = sb.get(base) * invScale
          val right = if (channels >= 2) sb.get(base + 1) * invScale else left
          out[f * 2] = left
          out[f * 2 + 1] = right
        }
        out
      }
    }
  }

  private fun buildWaveformPeaks(
    pcmStereo: FloatArray,
    frameCount: Long,
    bars: Int,
  ): FloatArray {
    if (frameCount <= 0L || bars <= 0) return FloatArray(0)
    val peaks = FloatArray(bars)
    val framesPerBar = max(1L, frameCount / bars)
    var maxPeak = 0.001f

    for (b in 0 until bars) {
      val startFrame = b * framesPerBar
      val endFrame = min(frameCount, startFrame + framesPerBar)
      val step = max(1L, (endFrame - startFrame) / 128L)
      var barMax = 0f
      var f = startFrame
      while (f < endFrame) {
        val idx = (f * 2L).toInt()
        val mag = max(abs(pcmStereo[idx]), abs(pcmStereo[idx + 1]))
        if (mag > barMax) barMax = mag
        f += step
      }
      peaks[b] = barMax
      if (barMax > maxPeak) maxPeak = barMax
    }

    // Normalize for crisp waveform visualization.
    for (b in 0 until bars) {
      peaks[b] = (peaks[b] / maxPeak).coerceIn(0.08f, 1.0f)
    }
    return peaks
  }

  private fun resolveDisplayName(context: Context, uri: Uri): String {
    runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
              val name = cursor.getString(idx)
              if (!name.isNullOrBlank()) return name
            }
          }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "Local Track"
  }

  private fun MediaFormat.getIntegerOrDefault(key: String, defaultValue: Int): Int {
    return if (containsKey(key)) getInteger(key) else defaultValue
  }
}
