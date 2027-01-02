package com.example.audio

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ShortBuffer
import java.security.MessageDigest
import java.util.LinkedHashMap
import kotlin.math.abs
import kotlin.math.max

/** Keeps the last 6 decoded tracks as 16-bit PCM plus detailed 50 peaks/second waveforms in memory. */
object TrackCache {
  const val KEEP = 6
  private const val MAX_WAVES_IN_MEMORY = 12
  private const val PEAKS_PER_SECOND = 50

  private val mainHandler: Handler? by lazy {
    runCatching { Looper.getMainLooper()?.let { Handler(it) } }.getOrNull()
  }

  private val waveLock = Any()
  private val waveCache =
    object : LinkedHashMap<String, FloatArray>(MAX_WAVES_IN_MEMORY, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?): Boolean =
        size > MAX_WAVES_IN_MEMORY
    }

  /** Bumped on the main thread whenever a 50Hz waveform entry is published so Canvas recomposes cleanly. */
  var wavesRevision by mutableIntStateOf(0)
    private set

  fun putWaveform50Hz(key: String, peaks: FloatArray) {
    if (peaks.isEmpty()) return
    synchronized(waveLock) {
      waveCache[key] = peaks
    }
    notifyWavesChanged()
  }

  fun getWaveform50Hz(key: String?): FloatArray? {
    if (key.isNullOrEmpty()) return null
    return synchronized(waveLock) { waveCache[key] }
  }

  private fun notifyWavesChanged() {
    val handler = mainHandler
    if (handler != null && Looper.myLooper() != Looper.getMainLooper()) {
      handler.post { wavesRevision++ }
    } else {
      wavesRevision++
    }
  }

  private fun base(dir: File, key: String): File {
    val id = MessageDigest.getInstance("MD5").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
    return File(File(dir, "pcm").apply { mkdirs() }, id)
  }

  fun find(dir: File, key: String): File? = File(base(dir, key).path + ".pcm").takeIf { it.length() > 4L }

  /** Feeds interleaved stereo float chunks to [sink]; returns total frames. */
  fun read(file: File, onStart: (rate: Int, frames: Long) -> Unit, sink: (FloatArray, Int) -> Unit): Long {
    file.setLastModified(System.currentTimeMillis())
    return RandomAccessFile(file, "r").use { raf ->
      val rate = raf.readInt()
      val frames = (raf.length() - 4L) / 4L
      onStart(rate, frames)
      val bytes = ByteArray(65536)
      val shortBuf = ByteBuffer.wrap(bytes).asShortBuffer()
      val floats = FloatArray(32768)
      val invScale = 1f / 32768f
      var left = frames * 4L
      while (left > 0L) {
        val n = minOf(left, bytes.size.toLong()).toInt()
        raf.readFully(bytes, 0, n)
        val sampleCount = n / 2
        shortBuf.clear()
        for (i in 0 until sampleCount) floats[i] = shortBuf.get(i) * invScale
        sink(floats, sampleCount)
        left -= n
      }
      frames
    }
  }

  /** Helper for pruning the on-disk PCM cache to [keep] most-recently-used files. */
  fun pruneDiskCache(dir: File, keep: Int = KEEP) {
    File(dir, "pcm").listFiles { f -> f.extension == "pcm" }
      ?.sortedByDescending { it.lastModified() }
      ?.drop(keep)
      ?.forEach { it.delete() }
  }

  class Writer(private val dir: File, private val key: String) {
    private val baseFile = base(dir, key)
    private val tmp = File(baseFile.path + ".tmp")
    private var out: java.io.OutputStream? = runCatching { tmp.outputStream().buffered(1 shl 16) }.getOrNull()
    private var bytes = ByteArray(0)
    private var shortBuf: ShortBuffer? = null
    private val peaks = ArrayList<Float>(16384)
    private var rate = 0
    private var binTarget = 882
    private var count = 0
    private var peak = 0f

    private val headerBytes = ByteArray(4)

    fun add(chunk: FloatArray, floats: Int, sampleRate: Int) {
      if (rate == 0 && sampleRate > 0) {
        rate = sampleRate
        binTarget = max(1, rate / PEAKS_PER_SECOND)
        headerBytes[0] = ((rate ushr 24) and 0xFF).toByte()
        headerBytes[1] = ((rate ushr 16) and 0xFF).toByte()
        headerBytes[2] = ((rate ushr 8) and 0xFF).toByte()
        headerBytes[3] = (rate and 0xFF).toByte()
        runCatching { out?.write(headerBytes, 0, 4) }
      }
      val neededBytes = floats * 2
      if (bytes.size < neededBytes) {
        bytes = ByteArray(neededBytes)
        shortBuf = ByteBuffer.wrap(bytes).asShortBuffer()
      }
      val sb = shortBuf ?: return
      var i = 0
      while (i < floats) {
        val sample = chunk[i]
        sb.put(i, (sample * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        val a = abs(sample)
        if (a > peak) peak = a
        if ((i and 1) == 1 && ++count >= binTarget) {
          peaks.add(peak.coerceIn(0.05f, 1f))
          peak = 0f
          count = 0
        }
        i++
      }
      runCatching { out?.write(bytes, 0, neededBytes) }.onFailure { abort() }
    }

    /** Returns a copy of the 50 peaks/second array accumulated so far (safe for progressive preview). */
    fun snapshotPeaks(): FloatArray {
      if (peaks.isEmpty()) return FloatArray(0)
      return peaks.toFloatArray()
    }

    fun commit() {
      if (count > 0) {
        peaks.add(peak.coerceIn(0.05f, 1f))
        peak = 0f
        count = 0
      }
      if (peaks.isNotEmpty()) {
        putWaveform50Hz(key, peaks.toFloatArray())
      }
      val stream = out ?: return
      out = null
      runCatching {
        stream.close()
        val target = File(baseFile.path + ".pcm")
        if (!tmp.renameTo(target)) {
          if (target.exists()) target.delete()
          tmp.renameTo(target)
        }
        pruneDiskCache(dir, KEEP)
      }
    }

    fun abort() {
      runCatching { out?.close() }
      out = null
      tmp.delete()
    }
  }
}
