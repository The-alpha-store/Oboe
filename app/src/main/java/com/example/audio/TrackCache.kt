package com.example.audio

import androidx.compose.runtime.mutableStateMapOf
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max

/** Keeps the last few decoded tracks as 16-bit PCM plus 50 peaks/second. */
object TrackCache {
  private const val KEEP = 6
  val waves = mutableStateMapOf<String, FloatArray>()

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
      val floats = FloatArray(32768)
      var left = frames * 4L
      while (left > 0L) {
        val n = minOf(left, bytes.size.toLong()).toInt()
        raf.readFully(bytes, 0, n)
        val shorts = ByteBuffer.wrap(bytes, 0, n).asShortBuffer()
        for (i in 0 until n / 2) floats[i] = shorts.get(i) / 32768f
        sink(floats, n / 2)
        left -= n
      }
      frames
    }
  }

  class Writer(private val dir: File, private val key: String) {
    private val tmp = File(base(dir, key).path + ".tmp")
    private var out: java.io.OutputStream? = runCatching { tmp.outputStream().buffered(1 shl 16) }.getOrNull()
    private var bytes = ByteArray(0)
    private val peaks = ArrayList<Float>(16384)
    private var rate = 0
    private var count = 0
    private var peak = 0f

    fun add(chunk: FloatArray, floats: Int, sampleRate: Int) {
      if (rate == 0) {
        rate = sampleRate
        runCatching { out?.write(ByteBuffer.allocate(4).putInt(rate).array()) }
      }
      if (bytes.size < floats * 2) bytes = ByteArray(floats * 2)
      val shorts = ByteBuffer.wrap(bytes).asShortBuffer()
      var i = 0
      while (i < floats) {
        shorts.put(i, (chunk[i] * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        peak = max(peak, abs(chunk[i]))
        if (i % 2 == 1 && ++count >= rate / 50) {
          peaks.add(peak.coerceIn(0.05f, 1f))
          peak = 0f
          count = 0
        }
        i++
      }
      runCatching { out?.write(bytes, 0, floats * 2) }.onFailure { abort() }
    }

    fun commit() {
      waves[key] = peaks.toFloatArray()
      val stream = out ?: return
      out = null
      runCatching {
        stream.close()
        tmp.renameTo(File(base(dir, key).path + ".pcm"))
        File(dir, "pcm").listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
      }
    }

    fun abort() {
      runCatching { out?.close() }
      out = null
      tmp.delete()
    }
  }
}
