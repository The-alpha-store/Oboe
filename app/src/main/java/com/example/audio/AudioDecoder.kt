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
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * Lightweight metadata returned by zero-OOM streaming decode directly into native C++ heap.
 */
data class DecodedTrackMeta(
  val displayName: String,
  val frameCount: Long,
  val sampleRate: Int,
  val durationSeconds: Float,
  val waveformPeaks: FloatArray,
  val truncated: Boolean,
  val analysis: TrackAnalysisResult?,
  val fromCache: Boolean = false,
  val timeToPlayableMs: Long = 0L,
  val totalDecodeMs: Long = 0L,
)

/** Reusable stereo float scratch buffer to eliminate per-chunk allocations in MediaCodec loops. */
class FloatScratchBuffer(initialFloats: Int = 8192) {
  var data: FloatArray = FloatArray(initialFloats)
    private set

  fun ensureCapacity(floats: Int): FloatArray {
    if (data.size < floats) {
      var next = data.size.coerceAtLeast(1024)
      while (next < floats) next *= 2
      data = FloatArray(next)
    }
    return data
  }
}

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
  // Safety limit (~12 minutes of stereo 48 kHz float in native heap) to prevent OOM on long mixes.
  private const val MAX_OUTPUT_FRAMES = 48_000L * 60L * 12L

  private const val TAG = "DeckLabTiming"
  private const val EARLY_PLAY_SECONDS = 3L

  /**
   * Streams decoded PCM chunks directly into native C++ memory via [NativeAudioEngine] so the
   * JVM heap never allocates giant FloatArrays for 5–45 minute tracks/mixes.
   *
   * Publishes the preallocated buffer to the deck after ~3 seconds of audio (when duration is known)
   * and continues decoding into it in the background. BPM/key analysis is intentionally NOT run
   * here so first sound and playback readiness are never delayed.
   */
  suspend fun decodeToNative(
    context: Context,
    uri: Uri,
    engine: NativeAudioEngine,
    deckIndex: Int,
    runAnalysis: Boolean = false,
    onPlayable: (name: String, sampleRate: Int, durationSeconds: Float, previewPeaks: FloatArray) -> Unit = { _, _, _, _ -> },
  ): Result<DecodedTrackMeta> = deckLocks[deckIndex].withLock {
    withContext(Dispatchers.IO) {
      runCatching {
        val startMs = SystemClock.elapsedRealtime()
        val displayName = resolveDisplayName(context, uri)
        val cacheKey = uri.toString()
        TrackCache.find(context.cacheDir, cacheKey)?.let { cached ->
          return@runCatching loadCached(
            file = cached,
            key = cacheKey,
            name = displayName,
            engine = engine,
            deckIndex = deckIndex,
            startMs = startMs,
            ensureActiveCheck = { ensureActive() },
            onPlayable = onPlayable,
          )
        }
        val writer = TrackCache.Writer(context.cacheDir, cacheKey)
        val scratch = FloatScratchBuffer()
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        var afd: AssetFileDescriptor? = null
        var pfd: ParcelFileDescriptor? = null
        var stagingActive = false

        try {
          val opened = openExtractorDataSource(context, uri)
          extractor = opened.first
          afd = opened.second
          pfd = opened.third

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
          val durationUs =
            if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
              inputFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
            } else {
              0L
            }
          codec = MediaCodec.createDecoderByType(mime)
          codec.configure(inputFormat, null, null, 0)
          codec.start()

          val bufferInfo = MediaCodec.BufferInfo()
          val peakBins = ArrayList<Float>(512)
          var framesInCurrentBin = 0L
          var currentBinPeak = 0f
          var binFramesTarget = max(1L, sampleRate.toLong() / 4L) // 4 bins/sec, resampled to 96 bars
          var totalFrames = 0L
          var inputDone = false
          var outputDone = false
          var truncated = false
          var published = false
          var timeToPlayableMs = 0L

          while (!outputDone) {
            ensureActive()
            // Keep every free input buffer filled without blocking.
            while (!inputDone) {
              val inIndex = codec.dequeueInputBuffer(0L)
              if (inIndex < 0) break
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
                  } else if (sampleSize == 0) {
                    extractor.advance()
                  } else {
                    val pts = extractor.sampleTime.coerceAtLeast(0L)
                    codec.queueInputBuffer(inIndex, 0, sampleSize, pts, 0)
                    extractor.advance()
                  }
                }
            }

            val outIndex = codec.dequeueOutputBuffer(bufferInfo, DECODE_TIMEOUT_US)
            when {
              outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                val outFormat = codec.outputFormat
                sampleRate = outFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
                binFramesTarget = max(1L, sampleRate.toLong() / 4L)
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

                  val stereoFloats =
                    convertToStereoFloatInto(
                      outputBuffer = outputBuffer,
                      sizeBytes = bufferInfo.size,
                      channels = max(1, channelCount),
                      pcmEncoding = pcmEncoding,
                      scratch = scratch,
                    )
                  val stereoChunk = scratch.data

                  if (stereoFloats > 0) {
                    val chunkFrames = stereoFloats / 2L
                    val allowedFrames =
                      if (totalFrames + chunkFrames <= MAX_OUTPUT_FRAMES) {
                        chunkFrames
                      } else {
                        truncated = true
                        (MAX_OUTPUT_FRAMES - totalFrames).coerceAtLeast(0L)
                      }
                    val allowedFloats = (allowedFrames * 2L).toInt()
                    if (allowedFloats > 0) {
                      if (!stagingActive) {
                        stagingActive = engine.beginTrackLoad(deckIndex, sampleRate, estimate(durationUs, sampleRate)) ||
                          engine.beginTrackLoad(deckIndex, sampleRate, 0L)
                        check(stagingActive) { "Not enough free memory to load this track." }
                      }
                      val appended = engine.appendTrackChunk(deckIndex, stereoChunk, allowedFloats)
                      if (!appended) {
                        truncated = true
                      } else {
                        // Track rolling peak bins for lightweight waveform generation.
                        var i = 0
                        while (i < allowedFloats) {
                          val mag = max(abs(stereoChunk[i]), abs(stereoChunk[i + 1]))
                          if (mag > currentBinPeak) currentBinPeak = mag
                          framesInCurrentBin++
                          if (framesInCurrentBin >= binFramesTarget) {
                            peakBins.add(currentBinPeak)
                            currentBinPeak = 0f
                            framesInCurrentBin = 0L
                          }
                          i += 2
                        }
                        writer.add(stereoChunk, allowedFloats, sampleRate)
                        totalFrames += allowedFrames
                        // Publish after ~3 s of audio when duration is known; decoding continues in background.
                        if (!published && durationUs > 0L && totalFrames >= sampleRate * EARLY_PLAY_SECONDS &&
                          engine.publishTrackLoad(deckIndex)
                        ) {
                          published = true
                          timeToPlayableMs = SystemClock.elapsedRealtime() - startMs
                          TrackCache.putWaveform50Hz(cacheKey, writer.snapshotPeaks())
                          val estDuration = durationUs / 1_000_000f
                          Log.i(TAG, "Deck $deckIndex playable (codec) in ${timeToPlayableMs}ms: $displayName (${sampleRate}Hz)")
                          onPlayable(displayName, sampleRate, estDuration, resampleWaveformBins(peakBins, WAVEFORM_BARS))
                        }
                      }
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

          if (framesInCurrentBin > 0L) {
            peakBins.add(currentBinPeak)
          }

          if (totalFrames <= 0L) {
            throw IllegalStateException("Decoded audio stream is empty.")
          }

          val loadedFrames = engine.finishTrackLoad(deckIndex)
          stagingActive = false
          if (loadedFrames <= 0L) {
            throw IllegalStateException("Audio engine rejected decoded buffer.")
          }

          val waveform = resampleWaveformBins(peakBins, WAVEFORM_BARS)
          val durationSec = loadedFrames.toFloat() / max(8000, sampleRate).toFloat()

          writer.commit()
          val totalDecodeMs = SystemClock.elapsedRealtime() - startMs
          if (!published) {
            timeToPlayableMs = totalDecodeMs
            Log.i(TAG, "Deck $deckIndex playable (full codec) in ${timeToPlayableMs}ms: $displayName (${sampleRate}Hz)")
          } else {
            Log.i(TAG, "Deck $deckIndex decode finished in ${totalDecodeMs}ms (playable=${timeToPlayableMs}ms): $displayName")
          }

          DecodedTrackMeta(
            displayName = displayName,
            frameCount = loadedFrames,
            sampleRate = sampleRate,
            durationSeconds = durationSec,
            waveformPeaks = waveform,
            truncated = truncated,
            analysis = null,
            fromCache = false,
            timeToPlayableMs = timeToPlayableMs,
            totalDecodeMs = totalDecodeMs,
          )
        } catch (t: Throwable) {
          writer.abort()
          if (stagingActive) {
            engine.cancelTrackLoad(deckIndex)
          }
          throw wrapFriendlyAudioError(t)
        } finally {
          try { codec?.stop() } catch (_: Throwable) {}
          try { codec?.release() } catch (_: Throwable) {}
          try { extractor?.release() } catch (_: Throwable) {}
          try { afd?.close() } catch (_: Throwable) {}
          try { pfd?.close() } catch (_: Throwable) {}
        }
      }
    }

  }

  private val deckLocks = arrayOf(Mutex(), Mutex())

  suspend fun decode(
    context: Context,
    uri: Uri,
    maxDurationSeconds: Int = 720,
  ): Result<DecodedTrack> =
    withContext(Dispatchers.IO) {
      runCatching {
        val displayName = resolveDisplayName(context, uri)
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        var afd: AssetFileDescriptor? = null
        var pfd: ParcelFileDescriptor? = null

        try {
          val opened = openExtractorDataSource(context, uri)
          extractor = opened.first
          afd = opened.second
          pfd = opened.third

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

          val scratch = FloatScratchBuffer()
          while (!outputDone) {
            while (!inputDone) {
              val inIndex = codec.dequeueInputBuffer(0L)
              if (inIndex < 0) break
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
                } else if (sampleSize == 0) {
                  extractor.advance()
                } else {
                  val pts = extractor.sampleTime.coerceAtLeast(0L)
                  codec.queueInputBuffer(inIndex, 0, sampleSize, pts, 0)
                  extractor.advance()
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

                  val floatCount =
                    convertToStereoFloatInto(
                      outputBuffer = outputBuffer,
                      sizeBytes = bufferInfo.size,
                      channels = max(1, channelCount),
                      pcmEncoding = pcmEncoding,
                      scratch = scratch,
                    )

                  if (floatCount > 0) {
                    val chunkFrames = floatCount / 2L
                    val maxFramesForCall =
                      min(
                        MAX_OUTPUT_FRAMES,
                        maxDurationSeconds.coerceAtLeast(1).toLong() * max(8000, sampleRate).toLong(),
                      )
                    if (totalFrames + chunkFrames <= maxFramesForCall) {
                      chunks.add(scratch.data.copyOf(floatCount))
                      totalFrames += chunkFrames
                    } else {
                      val remainingFrames = (maxFramesForCall - totalFrames).toInt()
                      if (remainingFrames > 0) {
                        chunks.add(scratch.data.copyOf(remainingFrames * 2))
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
            extractor?.release()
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
   * Creates a fresh MediaExtractor per fallback attempt so failed bindings never poison the next try.
   */
  internal fun openExtractorDataSource(
    context: Context,
    uri: Uri,
  ): Triple<MediaExtractor, AssetFileDescriptor?, ParcelFileDescriptor?> {
    val resolver = context.contentResolver
    val candidates = buildCandidateUris(uri)
    var lastError: Throwable? = null

    for (candidate in candidates) {
      // 1) AssetFileDescriptor — handles scoped storage MediaStore & SAF offsets cleanly.
      try {
        val afd = resolver.openAssetFileDescriptor(candidate, "r")
        if (afd != null) {
          val ex = MediaExtractor()
          try {
            if (afd.declaredLength < 0L) {
              ex.setDataSource(afd.fileDescriptor)
            } else {
              ex.setDataSource(afd.fileDescriptor, afd.startOffset, afd.declaredLength)
            }
            return Triple(ex, afd, null)
          } catch (t: Throwable) {
            lastError = t
            runCatching { ex.release() }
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
          val ex = MediaExtractor()
          try {
            ex.setDataSource(pfd.fileDescriptor)
            return Triple(ex, null, pfd)
          } catch (t: Throwable) {
            lastError = t
            runCatching { ex.release() }
            runCatching { pfd.close() }
          }
        }
      } catch (t: Throwable) {
        lastError = t
      }

      // 3) Direct context + Uri binding.
      run {
        val ex = MediaExtractor()
        try {
          ex.setDataSource(context, candidate, null)
          return Triple(ex, null, null)
        } catch (t: Throwable) {
          lastError = t
          runCatching { ex.release() }
        }
      }

      // 4) File path fallback for file:// URIs.
      if (candidate.scheme == "file" && !candidate.path.isNullOrBlank()) {
        val ex = MediaExtractor()
        try {
          val file = File(candidate.path!!)
          if (file.canRead()) {
            ex.setDataSource(file.absolutePath)
            return Triple(ex, null, null)
          } else {
            runCatching { ex.release() }
          }
        } catch (t: Throwable) {
          lastError = t
          runCatching { ex.release() }
        }
      }
    }

    // 5) Last resort for MediaStore URIs: query DATA path if readable directly.
    val dataPath = resolveMediaStoreDataPath(context, uri)
    if (dataPath != null) {
      val ex = MediaExtractor()
      try {
        val file = File(dataPath)
        if (file.canRead()) {
          ex.setDataSource(file.absolutePath)
          return Triple(ex, null, null)
        } else {
          runCatching { ex.release() }
        }
      } catch (t: Throwable) {
        lastError = t
        runCatching { ex.release() }
      }
    }

    throw lastError
      ?: IllegalStateException("Cannot open audio file. Check storage permission or re-scan library.")
  }

  private fun wrapFriendlyAudioError(t: Throwable): Throwable {
    val msg = t.message.orEmpty()
    return when {
      t is OutOfMemoryError ->
        IllegalStateException("Track is too large for available memory.")
      msg.contains("instantiate extractor", ignoreCase = true) ->
        IllegalStateException("Unsupported or unreadable audio format (try MP3, M4A, WAV, or FLAC).")
      else -> t
    }
  }

  private fun resampleWaveformBins(bins: List<Float>, targetBars: Int): FloatArray {
    if (bins.isEmpty() || targetBars <= 0) return FloatArray(0)
    val out = FloatArray(targetBars)
    var maxPeak = 0.001f
    for (b in 0 until targetBars) {
      val start = ((b.toLong() * bins.size) / targetBars).toInt().coerceIn(0, bins.lastIndex)
      val end = (((b + 1).toLong() * bins.size) / targetBars).toInt().coerceIn(start + 1, bins.size)
      var peak = 0f
      for (i in start until end) {
        if (bins[i] > peak) peak = bins[i]
      }
      out[b] = peak
      if (peak > maxPeak) maxPeak = peak
    }
    for (b in 0 until targetBars) {
      out[b] = (out[b] / maxPeak).coerceIn(0.08f, 1.0f)
    }
    return out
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

  private fun loadCached(
    file: File,
    key: String,
    name: String,
    engine: NativeAudioEngine,
    deckIndex: Int,
    startMs: Long,
    ensureActiveCheck: () -> Unit,
    onPlayable: (String, Int, Float, FloatArray) -> Unit,
  ): DecodedTrackMeta {
    var rate = 44_100
    var total = 0L
    var done = 0L
    var published = false
    var timeToPlayableMs = 0L
    val bins = ArrayList<Float>(16384)
    var peak = 0f
    var count = 0
    var binTarget = 882
    try {
      TrackCache.read(
        file,
        onStart = { r, f ->
          ensureActiveCheck()
          rate = r
          binTarget = max(1, rate / 50)
          total = f
          check(engine.beginTrackLoad(deckIndex, r, f)) { "Not enough free memory to load this track." }
        },
      ) { chunk, floats ->
        ensureActiveCheck()
        engine.appendTrackChunk(deckIndex, chunk, floats)
        for (i in 0 until floats step 2) {
          val m = max(abs(chunk[i]), abs(chunk[i + 1]))
          if (m > peak) peak = m
          if (++count >= binTarget) {
            bins.add(peak.coerceIn(0.05f, 1f))
            peak = 0f
            count = 0
          }
        }
        done += floats / 2
        if (!published && done >= rate * EARLY_PLAY_SECONDS && engine.publishTrackLoad(deckIndex)) {
          published = true
          timeToPlayableMs = SystemClock.elapsedRealtime() - startMs
          TrackCache.putWaveform50Hz(key, bins.toFloatArray())
          val estDuration = total.toFloat() / max(8000, rate)
          Log.i(TAG, "Deck $deckIndex playable (PCM cache) in ${timeToPlayableMs}ms: $name (${rate}Hz)")
          onPlayable(name, rate, estDuration, resampleWaveformBins(bins, WAVEFORM_BARS))
        }
      }
      ensureActiveCheck()
      if (count > 0) bins.add(peak.coerceIn(0.05f, 1f))
      TrackCache.putWaveform50Hz(key, bins.toFloatArray())
      val frames = engine.finishTrackLoad(deckIndex)
      check(frames > 0L) { "Audio engine rejected cached buffer." }
      val totalDecodeMs = SystemClock.elapsedRealtime() - startMs
      if (!published) {
        timeToPlayableMs = totalDecodeMs
      }
      Log.i(TAG, "Deck $deckIndex cache load finished in ${totalDecodeMs}ms (playable=${timeToPlayableMs}ms): $name")
      return DecodedTrackMeta(
        displayName = name,
        frameCount = frames,
        sampleRate = rate,
        durationSeconds = frames.toFloat() / max(8000, rate),
        waveformPeaks = resampleWaveformBins(bins, WAVEFORM_BARS),
        truncated = false,
        analysis = null,
        fromCache = true,
        timeToPlayableMs = timeToPlayableMs,
        totalDecodeMs = totalDecodeMs,
      )
    } catch (t: kotlinx.coroutines.CancellationException) {
      engine.cancelTrackLoad(deckIndex)
      throw t
    } catch (t: Throwable) {
      engine.cancelTrackLoad(deckIndex)
      file.delete()
      throw t
    }
  }

  private fun estimate(durationUs: Long, sampleRate: Int): Long {
    if (durationUs <= 0L) return 0L
    // Add 2% headroom to absorb VBR duration under-reporting without reallocating in C++.
    val est = ((durationUs / 1_000_000.0) * sampleRate.coerceAtLeast(8000) * 1.02).toLong()
    return est.coerceIn(0L, MAX_OUTPUT_FRAMES)
  }

  /**
   * Converts a decoded MediaCodec output buffer into interleaved stereo floats inside [scratch]
   * with zero allocations once the scratch buffer has warmed up. Returns number of floats written.
   */
  internal fun convertToStereoFloatInto(
    outputBuffer: java.nio.ByteBuffer,
    sizeBytes: Int,
    channels: Int,
    pcmEncoding: Int,
    scratch: FloatScratchBuffer,
  ): Int {
    if (sizeBytes <= 0 || channels <= 0) return 0
    return when (pcmEncoding) {
      AudioFormat.ENCODING_PCM_FLOAT -> {
        val sampleCount = sizeBytes / 4
        val frameCount = sampleCount / channels
        val outFloats = frameCount * 2
        val out = scratch.ensureCapacity(outFloats)
        val fb = outputBuffer.asFloatBuffer()
        for (f in 0 until frameCount) {
          val base = f * channels
          val left = fb.get(base)
          val right = if (channels >= 2) fb.get(base + 1) else left
          out[f * 2] = left.coerceIn(-1.0f, 1.0f)
          out[f * 2 + 1] = right.coerceIn(-1.0f, 1.0f)
        }
        outFloats
      }

      AudioFormat.ENCODING_PCM_8BIT -> {
        val frameCount = sizeBytes / channels
        val outFloats = frameCount * 2
        val out = scratch.ensureCapacity(outFloats)
        val startPos = outputBuffer.position()
        for (f in 0 until frameCount) {
          val base = f * channels
          val left = ((outputBuffer.get(startPos + base).toInt() and 0xFF) - 128) / 128.0f
          val right =
            if (channels >= 2) {
              ((outputBuffer.get(startPos + base + 1).toInt() and 0xFF) - 128) / 128.0f
            } else {
              left
            }
          out[f * 2] = left
          out[f * 2 + 1] = right
        }
        outFloats
      }

      else -> {
        // Default: ENCODING_PCM_16BIT
        val sampleCount = sizeBytes / 2
        val frameCount = sampleCount / channels
        val outFloats = frameCount * 2
        val out = scratch.ensureCapacity(outFloats)
        val sb = outputBuffer.asShortBuffer()
        val invScale = 1.0f / 32768.0f
        for (f in 0 until frameCount) {
          val base = f * channels
          val left = sb.get(base) * invScale
          val right = if (channels >= 2) sb.get(base + 1) * invScale else left
          out[f * 2] = left
          out[f * 2 + 1] = right
        }
        outFloats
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
