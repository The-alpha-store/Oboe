package com.example.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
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

        try {
          extractor.setDataSource(context, uri, null)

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
        }
      }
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
