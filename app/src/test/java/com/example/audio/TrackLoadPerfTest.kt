package com.example.audio

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests and micro-benchmarks for the DeckLab track-loading fast path:
 * - 16-bit PCM disk cache roundtrip, 50 peaks/second waveform extraction, and keep-6 LRU eviction
 * - FloatScratchBuffer reuse across variable-size chunks (eliminating per-chunk GC churn)
 * - Simulated 60s 48kHz stereo cache write, 3s time-to-playable, and full reload timings
 */
class TrackLoadPerfTest {

  @Test
  fun floatScratchBuffer_reusesBackingArrayAcrossVariableChunks() {
    val scratch = FloatScratchBuffer(initialFloats = 4096)
    val initialRef = scratch.data

    // Smaller and equal chunks (e.g., partial AAC/MP3 frames) must reuse the exact same array.
    val small = scratch.ensureCapacity(1152 * 2)
    assertSame(initialRef, small)

    val exact = scratch.ensureCapacity(2048 * 2)
    assertSame(initialRef, exact)

    // Larger chunk grows geometrically once, then subsequent smaller chunks keep reusing it.
    val grown = scratch.ensureCapacity(6000)
    assertTrue(grown.size >= 6000)
    val afterGrow = scratch.ensureCapacity(2304)
    assertSame(grown, afterGrow)
  }

  @Test
  fun floatConversion_reuseVsPerChunkAllocationBenchmark() {
    val iterations = 1_000
    val channels = 2
    val frameSizes = intArrayOf(576, 1024, 1152, 960, 1152) // Realistic VBR/partial chunk jitter
    val maxBytes = 1152 * channels * 2
    val pcmBytes = ByteBuffer.allocate(maxBytes).order(ByteOrder.LITTLE_ENDIAN)
    for (i in 0 until 1152 * channels) {
      pcmBytes.putShort(((sin(i * 0.05) * 20_000.0).toInt()).toShort())
    }
    val rawArray = pcmBytes.array()
    val invScale = 1.0f / 32768.0f

    // Warm up JIT.
    val warmScratch = FloatScratchBuffer(4096)
    repeat(200) { iter ->
      val frames = frameSizes[iter % frameSizes.size]
      val floats = frames * 2
      val out = warmScratch.ensureCapacity(floats)
      val sb = ByteBuffer.wrap(rawArray, 0, frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
      for (f in 0 until frames) {
        val base = f * channels
        out[f * 2] = sb.get(base) * invScale
        out[f * 2 + 1] = sb.get(base + 1) * invScale
      }
    }

    // Old pattern: allocate a new FloatArray per chunk whenever size != exact match.
    var oldChecksum = 0.0
    var oldAllocCount = 0
    val oldStartNs = System.nanoTime()
    var lastReuse = FloatArray(0)
    for (iter in 0 until iterations) {
      val frames = frameSizes[iter % frameSizes.size]
      val floats = frames * 2
      val out =
        if (lastReuse.size == floats) {
          lastReuse
        } else {
          oldAllocCount++
          FloatArray(floats).also { lastReuse = it }
        }
      val sb = ByteBuffer.wrap(rawArray, 0, frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
      for (f in 0 until frames) {
        val base = f * channels
        val l = sb.get(base) * invScale
        val r = sb.get(base + 1) * invScale
        out[f * 2] = l
        out[f * 2 + 1] = r
      }
      oldChecksum += out[0]
    }
    val oldMs = (System.nanoTime() - oldStartNs) / 1_000_000.0

    // New pattern: FloatScratchBuffer reused across all variable frame sizes.
    var newChecksum = 0.0
    val scratch = FloatScratchBuffer(4096)
    val initialRef = scratch.data
    var newAllocCount = 0
    val newStartNs = System.nanoTime()
    for (iter in 0 until iterations) {
      val frames = frameSizes[iter % frameSizes.size]
      val floats = frames * 2
      val out = scratch.ensureCapacity(floats)
      if (out !== initialRef) newAllocCount++
      val sb = ByteBuffer.wrap(rawArray, 0, frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
      for (f in 0 until frames) {
        val base = f * channels
        val l = sb.get(base) * invScale
        val r = sb.get(base + 1) * invScale
        out[f * 2] = l
        out[f * 2 + 1] = r
      }
      newChecksum += out[0]
    }
    val newMs = (System.nanoTime() - newStartNs) / 1_000_000.0

    assertEquals(oldChecksum, newChecksum, 1e-4)
    assertTrue("Expected old pattern to reallocate frequently, got $oldAllocCount", oldAllocCount > 500)
    assertEquals("Expected zero reallocations with FloatScratchBuffer", 0, newAllocCount)
    println(
      "PERF floatConversion (1000 variable chunks): old=${"%.2f".format(oldMs)}ms ($oldAllocCount allocs) " +
        "vs new=${"%.2f".format(newMs)}ms ($newAllocCount allocs)",
    )
  }

  @Test
  fun trackCache_roundtrip50HzPeaksAndKeep6LruEviction() {
    val tmpDir = Files.createTempDirectory("decklab_cache_test").toFile()
    try {
      val sampleRate = 48_000
      val durationSec = 4
      val totalFrames = sampleRate * durationSec
      val chunkFrames = 2048
      val key = "content://test/track_roundtrip"

      val writer = TrackCache.Writer(tmpDir, key)
      val chunk = FloatArray(chunkFrames * 2)
      var written = 0
      while (written < totalFrames) {
        val count = minOf(chunkFrames, totalFrames - written)
        for (f in 0 until count) {
          val amp = if (((written + f) / sampleRate) % 2 == 0) 0.75f else 0.25f
          chunk[f * 2] = amp
          chunk[f * 2 + 1] = -amp * 0.8f
        }
        writer.add(chunk, count * 2, sampleRate)
        written += count
      }
      writer.commit()

      // Verify 50 peaks/second cached in memory (~200 peaks for 4 seconds).
      val wave50Hz = TrackCache.getWaveform50Hz(key)
      assertNotNull(wave50Hz)
      assertTrue(
        "Expected ~${durationSec * 50} peaks at 50Hz, got ${wave50Hz!!.size}",
        abs(wave50Hz.size - durationSec * 50) <= 2,
      )

      // Verify 16-bit PCM disk cache roundtrip fidelity.
      val cached = TrackCache.find(tmpDir, key)
      assertNotNull(cached)
      var readRate = 0
      var readFrames = 0L
      var sumReadFrames = 0L
      var maxSampleErr = 0f
      val actualFrames =
        TrackCache.read(
          file = cached!!,
          onStart = { r, f ->
            readRate = r
            readFrames = f
          },
          sink = { floats, count ->
            for (i in 0 until count step 2) {
              val fIdx = (sumReadFrames + i / 2).toInt()
              val expectedL = if ((fIdx / sampleRate) % 2 == 0) 0.75f else 0.25f
              val err = abs(floats[i] - expectedL)
              if (err > maxSampleErr) maxSampleErr = err
            }
            sumReadFrames += count / 2
          },
        )
      assertEquals(sampleRate, readRate)
      assertEquals(totalFrames.toLong(), readFrames)
      assertEquals(totalFrames.toLong(), actualFrames)
      assertEquals(totalFrames.toLong(), sumReadFrames)
      assertTrue("16-bit PCM quantization error too high: $maxSampleErr", maxSampleErr < 0.001f)

      // Verify LRU disk eviction keeps only the 6 most-recently-used PCM files.
      val keys = (1..8).map { "content://test/track_$it" }
      val pcmDir = File(tmpDir, "pcm").apply { mkdirs() }
      keys.forEachIndexed { idx, k ->
        val w = TrackCache.Writer(tmpDir, k)
        val tiny = floatArrayOf(0.1f, -0.1f, 0.2f, -0.2f)
        w.add(tiny, tiny.size, sampleRate)
        w.commit()
        TrackCache.find(tmpDir, k)?.setLastModified(1_000_000L + idx * 10_000L)
      }
      TrackCache.pruneDiskCache(tmpDir, TrackCache.KEEP)
      val remaining = pcmDir.listFiles { f -> f.extension == "pcm" }.orEmpty()
      assertEquals(TrackCache.KEEP, remaining.size)
      // Oldest 2 (track_1, track_2) plus original roundtrip key (oldest) should be gone; newest 6 kept.
      assertNull(TrackCache.find(tmpDir, keys[0]))
      assertNull(TrackCache.find(tmpDir, keys[1]))
      assertNotNull(TrackCache.find(tmpDir, keys[7]))
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun trackCache_60Second48kHzReadWriteTiming() {
    val tmpDir = Files.createTempDirectory("decklab_perf_60s").toFile()
    try {
      val sampleRate = 48_000
      val durationSec = 60
      val totalFrames = sampleRate * durationSec
      val chunkFrames = 2048
      val chunk = FloatArray(chunkFrames * 2) { idx -> sin(idx * 0.02).toFloat() * 0.6f }
      val key = "content://test/perf_60s"

      // Measure writing 60s of stereo 48kHz audio to 16-bit PCM cache + extracting 50Hz peaks.
      val writeStartNs = System.nanoTime()
      val writer = TrackCache.Writer(tmpDir, key)
      var written = 0
      while (written < totalFrames) {
        val count = minOf(chunkFrames, totalFrames - written)
        writer.add(chunk, count * 2, sampleRate)
        written += count
      }
      writer.commit()
      val writeMs = (System.nanoTime() - writeStartNs) / 1_000_000.0

      val cached = TrackCache.find(tmpDir, key)!!
      val earlyPlayFrames = sampleRate * 3L
      var timeTo3sPlayableMs = -1.0
      var framesSoFar = 0L

      // Measure reloading 60s from PCM cache (both 3s playable and full load).
      val readStartNs = System.nanoTime()
      TrackCache.read(
        file = cached,
        onStart = { _, _ -> },
        sink = { _, count ->
          framesSoFar += count / 2
          if (timeTo3sPlayableMs < 0.0 && framesSoFar >= earlyPlayFrames) {
            timeTo3sPlayableMs = (System.nanoTime() - readStartNs) / 1_000_000.0
          }
        },
      )
      val fullReadMs = (System.nanoTime() - readStartNs) / 1_000_000.0

      val wave = TrackCache.getWaveform50Hz(key)!!
      assertEquals(totalFrames.toLong(), framesSoFar)
      assertTrue(timeTo3sPlayableMs >= 0.0)
      assertTrue(abs(wave.size - durationSec * 50) <= 2)
      println(
        "PERF TrackCache 60s stereo 48kHz (${cached.length() / (1024 * 1024)} MB PCM, ${wave.size} peaks@50Hz): " +
          "write=${"%.2f".format(writeMs)}ms, read_to_3s_playable=${"%.2f".format(timeTo3sPlayableMs)}ms, " +
          "read_full_60s=${"%.2f".format(fullReadMs)}ms",
      )
    } finally {
      tmpDir.deleteRecursively()
    }
  }
}
