package com.example.audio

import android.content.Context
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes stereo 16-bit PCM RIFF/WAVE recordings completely offline inside app storage.
 * Header sizes are finalized cleanly when close() is called.
 */
class WavRecorder(context: Context, private val sampleRate: Int) {
  val outputFile: File
  private val stream: BufferedOutputStream
  private var dataBytesWritten: Long = 0L
  private val byteScratch = ByteArray(16_384)

  init {
    val dir = File(context.filesDir, "recordings").apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    outputFile = File(dir, "DeckLab_Mix_$stamp.wav")
    stream = BufferedOutputStream(FileOutputStream(outputFile))
    writeHeader(0L)
  }

  fun writeFloatSamples(samples: FloatArray, count: Int) {
    if (count <= 0) return
    var i = 0
    while (i < count) {
      var outIdx = 0
      val batchEnd = minOf(count, i + (byteScratch.size / 2))
      while (i < batchEnd) {
        val clamped = samples[i].coerceIn(-1.0f, 1.0f)
        val pcm16 = (clamped * 32767.0f).toInt()
        byteScratch[outIdx++] = (pcm16 and 0xFF).toByte()
        byteScratch[outIdx++] = ((pcm16 shr 8) and 0xFF).toByte()
        i++
      }
      stream.write(byteScratch, 0, outIdx)
      dataBytesWritten += outIdx.toLong()
    }
  }

  fun finish(): File {
    stream.flush()
    stream.close()
    RandomAccessFile(outputFile, "rw").use { raf ->
      val totalDataLen = dataBytesWritten + 36L
      raf.seek(4L)
      raf.writeIntLE(totalDataLen.toInt())
      raf.seek(40L)
      raf.writeIntLE(dataBytesWritten.toInt())
    }
    return outputFile
  }

  private fun writeHeader(dataSize: Long) {
    val channels = 2
    val bitsPerSample = 16
    val byteRate = sampleRate * channels * bitsPerSample / 8
    val blockAlign = channels * bitsPerSample / 8
    val header = ByteArray(44)

    header[0] = 'R'.code.toByte()
    header[1] = 'I'.code.toByte()
    header[2] = 'F'.code.toByte()
    header[3] = 'F'.code.toByte()
    putIntLE(header, 4, (dataSize + 36L).toInt())
    header[8] = 'W'.code.toByte()
    header[9] = 'A'.code.toByte()
    header[10] = 'V'.code.toByte()
    header[11] = 'E'.code.toByte()
    header[12] = 'f'.code.toByte()
    header[13] = 'm'.code.toByte()
    header[14] = 't'.code.toByte()
    header[15] = ' '.code.toByte()
    putIntLE(header, 16, 16)
    putShortLE(header, 20, 1) // PCM
    putShortLE(header, 22, channels.toShort())
    putIntLE(header, 24, sampleRate)
    putIntLE(header, 28, byteRate)
    putShortLE(header, 32, blockAlign.toShort())
    putShortLE(header, 34, bitsPerSample.toShort())
    header[36] = 'd'.code.toByte()
    header[37] = 'a'.code.toByte()
    header[38] = 't'.code.toByte()
    header[39] = 'a'.code.toByte()
    putIntLE(header, 40, dataSize.toInt())
    stream.write(header)
  }

  private fun putIntLE(arr: ByteArray, offset: Int, value: Int) {
    arr[offset] = (value and 0xFF).toByte()
    arr[offset + 1] = ((value shr 8) and 0xFF).toByte()
    arr[offset + 2] = ((value shr 16) and 0xFF).toByte()
    arr[offset + 3] = ((value shr 24) and 0xFF).toByte()
  }

  private fun putShortLE(arr: ByteArray, offset: Int, value: Short) {
    val v = value.toInt()
    arr[offset] = (v and 0xFF).toByte()
    arr[offset + 1] = ((v shr 8) and 0xFF).toByte()
  }

  private fun RandomAccessFile.writeIntLE(value: Int) {
    write(value and 0xFF)
    write((value shr 8) and 0xFF)
    write((value shr 16) and 0xFF)
    write((value shr 24) and 0xFF)
  }

  companion object {
    fun listRecordings(context: Context): List<String> {
      val dir = File(context.filesDir, "recordings")
      if (!dir.exists()) return emptyList()
      return dir.listFiles()
        ?.filter { it.isFile && it.name.endsWith(".wav") }
        ?.sortedByDescending { it.lastModified() }
        ?.map { "${it.name} (${it.length() / 1024L} KB)" }
        .orEmpty()
    }
  }
}
