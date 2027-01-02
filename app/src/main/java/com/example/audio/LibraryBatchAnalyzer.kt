package com.example.audio

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import com.example.data.LibraryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.nio.ByteOrder

data class BatchAnalysisProgress(
  val isRunning: Boolean = false,
  val isPausedForPlayback: Boolean = false,
  val analyzedCount: Int = 0,
  val totalCount: Int = 0,
  val currentTrackTitle: String? = null,
) {
  val fraction: Float
    get() = if (totalCount > 0) (analyzedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Low-priority background library analyzer.
 * Decodes a compact stereo snippet per unanalyzed track (without touching either live deck buffer),
 * runs native C++ analysis for BPM, key, energy, intro/outro, and saves with edit-safe SQL.
 * Automatically pauses whenever playback is active so live audio never glitches.
 */
class LibraryBatchAnalyzer(
  private val context: Context,
  private val repository: LibraryRepository,
  private val engine: NativeAudioEngine,
  private val isPlaybackActive: () -> Boolean,
) {
  private val _progress = MutableStateFlow(BatchAnalysisProgress())
  val progress: StateFlow<BatchAnalysisProgress> = _progress.asStateFlow()

  @Volatile private var cancelRequested = false

  fun requestStop() {
    cancelRequested = true
  }

  suspend fun runAnalysisPass() = withContext(Dispatchers.IO) {
    if (!engine.isNativeAvailable) return@withContext
    cancelRequested = false

    var analyzedSoFar = 0
    val pendingBatch = repository.getUnanalyzedTracks(limit = 5000)
    if (pendingBatch.isEmpty()) {
      _progress.value = BatchAnalysisProgress(isRunning = false)
      return@withContext
    }

    val total = pendingBatch.size
    _progress.value = BatchAnalysisProgress(
      isRunning = true,
      isPausedForPlayback = false,
      analyzedCount = 0,
      totalCount = total,
    )

    // Reuse one compact ~6 MB scratch buffer across the entire batch pass to avoid GC churn.
    val scratchOutBuf = FloatArray(MAX_ANALYZE_SEC * TARGET_SAMPLE_RATE * 2)

    for (track in pendingBatch) {
      if (cancelRequested) break

      // Pause politely whenever any deck is playing so real-time audio has full CPU headroom.
      while (isPlaybackActive() && !cancelRequested) {
        _progress.value = _progress.value.copy(
          isRunning = true,
          isPausedForPlayback = true,
          currentTrackTitle = "Paused during playback",
        )
        delay(600L)
      }
      if (cancelRequested) break

      _progress.value = BatchAnalysisProgress(
        isRunning = true,
        isPausedForPlayback = false,
        analyzedCount = analyzedSoFar,
        totalCount = total,
        currentTrackTitle = track.title,
      )

      var completedTrack = true
      val uri = runCatching { Uri.parse(track.uri) }.getOrNull()
      if (uri != null) {
        val snippet = decodeAnalysisSnippet(context, uri, scratchOutBuf)
        when {
          cancelRequested || isPlaybackActive() -> {
            completedTrack = false
          }
          snippet != null -> {
            val res = engine.analyzeTrack(snippet.pcmStereo, snippet.frameCount, snippet.sampleRate)
            repository.saveAnalysis(
              uri = track.uri,
              bpm = res.bpm,
              musicalKey = res.camelotKey,
              beatOffsetMs = res.beatOffsetMs,
              energy = res.energy,
              introEndMs = res.introEndMs,
              outroStartMs = res.outroStartMs,
            )
          }
          else -> {
            // Mark timestamped as analyzed with nulls so unreadable files aren't retried endlessly.
            repository.saveAnalysis(
              uri = track.uri,
              bpm = null,
              musicalKey = null,
              beatOffsetMs = 0L,
              energy = null,
              introEndMs = null,
              outroStartMs = null,
            )
          }
        }
      }

      if (completedTrack) {
        analyzedSoFar++
        _progress.value = BatchAnalysisProgress(
          isRunning = true,
          isPausedForPlayback = false,
          analyzedCount = analyzedSoFar,
          totalCount = total,
          currentTrackTitle = track.title,
        )
      }
      // Tiny yield to keep UI & storage responsive when indexing large libraries.
      delay(40L)
    }

    _progress.value = BatchAnalysisProgress(
      isRunning = false,
      isPausedForPlayback = false,
      analyzedCount = analyzedSoFar,
      totalCount = total,
      currentTrackTitle = null,
    )
  }

  private data class PcmSnippet(val pcmStereo: FloatArray, val frameCount: Long, val sampleRate: Int)

  private companion object {
    const val MAX_ANALYZE_SEC = 65
    const val TARGET_SAMPLE_RATE = 11025
  }

  /**
   * Decodes up to ~65s into the caller's reusable downsampled stereo float buffer (~6 MB total).
   * Uses [AudioDecoder.openExtractorDataSource] for reliable SAF/MediaStore/SD card access.
   */
  private fun decodeAnalysisSnippet(
    context: Context,
    uri: Uri,
    outBuf: FloatArray,
  ): PcmSnippet? {
    var extractor: MediaExtractor? = null
    var afd: AssetFileDescriptor? = null
    var pfd: ParcelFileDescriptor? = null
    var codec: MediaCodec? = null
    return try {
      val opened = AudioDecoder.openExtractorDataSource(context, uri)
      extractor = opened.first
      afd = opened.second
      pfd = opened.third
      var audioTrack = -1
      var format: MediaFormat? = null
      for (i in 0 until extractor.trackCount) {
        val f = extractor.getTrackFormat(i)
        val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
        if (mime.startsWith("audio/")) {
          audioTrack = i
          format = f
          break
        }
      }
      if (audioTrack < 0 || format == null) return null
      extractor.selectTrack(audioTrack)
      val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
      val durationUs =
        if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
      // Seek ~12s in for typical tracks (> 65s) so BPM/key hits the main body instead of silent intro.
      var srcRate =
        if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
      var channels =
        if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
      if (durationUs > 65_000_000L) {
        extractor.seekTo(12_000_000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
      }

      codec = MediaCodec.createDecoderByType(mime)
      codec.configure(format, null, null, 0)
      codec.start()

      // Downsample by stride to ~11-12kHz inside the shared scratch buffer.
      val targetRate = TARGET_SAMPLE_RATE
      var stride = (srcRate / targetRate).coerceAtLeast(1)
      var outRate = srcRate / stride
      val maxFrames = (outBuf.size / 2).coerceAtMost(MAX_ANALYZE_SEC * targetRate)
      var outFrames = 0
      var strideAcc = 0

      val info = MediaCodec.BufferInfo()
      var inputDone = false
      var outputDone = false
      var encoding =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
          format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
          android.media.AudioFormat.ENCODING_PCM_16BIT
        }

      while (!outputDone && outFrames < maxFrames && !cancelRequested && !isPlaybackActive()) {
        while (!inputDone) {
          val inIdx = codec.dequeueInputBuffer(0L)
          if (inIdx < 0) break
          val inBuf = codec.getInputBuffer(inIdx)
          if (inBuf != null) {
            val read = extractor.readSampleData(inBuf, 0)
            if (read < 0) {
              codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              inputDone = true
            } else if (read == 0) {
              extractor.advance()
            } else {
              codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime.coerceAtLeast(0L), 0)
              extractor.advance()
            }
          }
        }

        val outIdx = codec.dequeueOutputBuffer(info, 8_000L)
        when {
          outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
            val newFmt = codec.outputFormat
            if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
              srcRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
              stride = (srcRate / targetRate).coerceAtLeast(1)
              outRate = srcRate / stride
            }
            if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
              channels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && newFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
              encoding = newFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
            }
          }
          outIdx >= 0 -> {
            val buf = codec.getOutputBuffer(outIdx)
            if (buf != null && info.size > 0) {
              buf.position(info.offset)
              buf.limit(info.offset + info.size)
              buf.order(ByteOrder.LITTLE_ENDIAN)
              val isFloat = encoding == android.media.AudioFormat.ENCODING_PCM_FLOAT
              val bytesPerSample = if (isFloat) 4 else 2
              val frameBytes = channels * bytesPerSample
              val frameCountInBuf = info.size / frameBytes
              for (f in 0 until frameCountInBuf) {
                if (strideAcc++ % stride != 0) continue
                if (outFrames >= maxFrames) break
                val bytePos = info.offset + f * frameBytes
                val l: Float
                val r: Float
                if (isFloat) {
                  l = buf.getFloat(bytePos)
                  r = if (channels > 1) buf.getFloat(bytePos + 4) else l
                } else {
                  l = buf.getShort(bytePos) / 32768f
                  r = if (channels > 1) buf.getShort(bytePos + 2) / 32768f else l
                }
                val dst = outFrames * 2
                outBuf[dst] = l
                outBuf[dst + 1] = r
                outFrames++
              }
            }
            val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
            codec.releaseOutputBuffer(outIdx, false)
            if (eos) outputDone = true
          }
        }
      }

      if (outFrames < outRate * 3 || cancelRequested) return null
      PcmSnippet(outBuf, outFrames.toLong(), outRate.coerceAtLeast(8000))
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: Throwable) {
      null
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { extractor?.release() }
      runCatching { afd?.close() }
      runCatching { pfd?.close() }
    }
  }
}
