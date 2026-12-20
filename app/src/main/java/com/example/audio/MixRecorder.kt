package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class RecordingFormat(
  val label: String,
  val extension: String,
  val mimeType: String,
  val bitsPerSample: Int,
) {
  WAV_16("WAV 16-bit", "wav", "audio/wav", 16),
  WAV_24("WAV 24-bit", "wav", "audio/wav", 24),
  FLAC("FLAC", "flac", "audio/flac", 16),
}

data class SavedMixResult(
  val displayName: String,
  val locationLabel: String,
  val usedFallbackFormat: Boolean = false,
)

/**
 * Offline live mix recorder writing from C++ Oboe SPSC ring buffer into a temp file
 * on a background coroutine, then exporting finalized WAV (16/24-bit) or FLAC (via
 * Android platform MediaCodec audio/flac encoder with clean WAV-16 fallback) into
 * Music/DeckLab/ through MediaStore scoped storage.
 */
class MixRecorder(
  private val context: Context,
  private val sampleRate: Int,
  val format: RecordingFormat,
) {
  private val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
  private val tempPcmFile: File = File(context.cacheDir, "decklab_rec_$stamp.tmp")
  private val stream = BufferedOutputStream(FileOutputStream(tempPcmFile))
  private var dataBytesWritten: Long = 0L
  private val byteScratch = ByteArray(24_576)

  private val use24Bit: Boolean = format == RecordingFormat.WAV_24

  init {
    if (format != RecordingFormat.FLAC) {
      // Reserve 44-byte RIFF/WAVE header (updated on finish).
      writeWavHeader(0L, if (use24Bit) 24 else 16)
    }
  }

  fun writeFloatSamples(samples: FloatArray, count: Int) {
    if (count <= 0) return
    if (use24Bit) {
      writePcm24(samples, count)
    } else {
      writePcm16(samples, count)
    }
  }

  private fun writePcm16(samples: FloatArray, count: Int) {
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

  private fun writePcm24(samples: FloatArray, count: Int) {
    var i = 0
    while (i < count) {
      var outIdx = 0
      val batchEnd = minOf(count, i + (byteScratch.size / 3))
      while (i < batchEnd) {
        val clamped = samples[i].coerceIn(-1.0f, 1.0f)
        val pcm24 = (clamped * 8388607.0f).toInt()
        byteScratch[outIdx++] = (pcm24 and 0xFF).toByte()
        byteScratch[outIdx++] = ((pcm24 shr 8) and 0xFF).toByte()
        byteScratch[outIdx++] = ((pcm24 shr 16) and 0xFF).toByte()
        i++
      }
      stream.write(byteScratch, 0, outIdx)
      dataBytesWritten += outIdx.toLong()
    }
  }

  fun finish(): SavedMixResult {
    stream.flush()
    stream.close()

    return when (format) {
      RecordingFormat.WAV_16, RecordingFormat.WAV_24 -> {
        finalizeWavHeader(tempPcmFile, dataBytesWritten)
        val fileName = "DeckLab_Mix_${stamp}.${format.extension}"
        val location = publishToMediaStore(tempPcmFile, fileName, format.mimeType)
        tempPcmFile.delete()
        SavedMixResult(displayName = fileName, locationLabel = location)
      }

      RecordingFormat.FLAC -> {
        val flacTemp = File(context.cacheDir, "decklab_rec_$stamp.flac")
        val flacOk = runCatching { encodePcm16ToFlac(tempPcmFile, flacTemp, sampleRate) }.getOrDefault(false)
        if (flacOk && flacTemp.exists() && flacTemp.length() > 64L) {
          val fileName = "DeckLab_Mix_${stamp}.flac"
          val location = publishToMediaStore(flacTemp, fileName, "audio/flac")
          tempPcmFile.delete()
          flacTemp.delete()
          SavedMixResult(displayName = fileName, locationLabel = location)
        } else {
          // Graceful fallback: wrap the already-captured raw PCM16 into a valid WAV 16-bit file.
          flacTemp.delete()
          val wavTemp = File(context.cacheDir, "decklab_rec_${stamp}_fallback.wav")
          BufferedOutputStream(FileOutputStream(wavTemp)).use { out ->
            out.write(buildWavHeaderBytes(dataBytesWritten, sampleRate, 16))
            FileInputStream(tempPcmFile).use { input -> input.copyTo(out) }
          }
          tempPcmFile.delete()
          val fileName = "DeckLab_Mix_${stamp}.wav"
          val location = publishToMediaStore(wavTemp, fileName, "audio/wav")
          wavTemp.delete()
          SavedMixResult(displayName = fileName, locationLabel = location, usedFallbackFormat = true)
        }
      }
    }
  }

  private fun encodePcm16ToFlac(rawPcmFile: File, outFlacFile: File, sr: Int): Boolean {
    val format =
      MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_FLAC, sr, 2).apply {
        setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5)
        setInteger(MediaFormat.KEY_PCM_ENCODING, android.media.AudioFormat.ENCODING_PCM_16BIT)
      }
    val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_FLAC)
    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    codec.start()

    val info = MediaCodec.BufferInfo()
    var inputDone = false
    var outputDone = false
    var presentationTimeUs = 0L
    val bytesPerFrame = 4L // stereo 16-bit PCM

    try {
      FileInputStream(rawPcmFile).use { input ->
        BufferedOutputStream(FileOutputStream(outFlacFile)).use { output ->
          while (!outputDone) {
            if (!inputDone) {
              val inIndex = codec.dequeueInputBuffer(10_000L)
              if (inIndex >= 0) {
                val inBuf = codec.getInputBuffer(inIndex) ?: continue
                inBuf.clear()
                val tmp = ByteArray(inBuf.remaining())
                val read = input.read(tmp)
                if (read <= 0) {
                  codec.queueInputBuffer(
                    inIndex,
                    0,
                    0,
                    presentationTimeUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                  )
                  inputDone = true
                } else {
                  inBuf.put(tmp, 0, read)
                  codec.queueInputBuffer(inIndex, 0, read, presentationTimeUs, 0)
                  presentationTimeUs += (read / bytesPerFrame) * 1_000_000L / sr.toLong()
                }
              }
            }

            val outIndex = codec.dequeueOutputBuffer(info, 10_000L)
            if (outIndex >= 0) {
              val outBuf = codec.getOutputBuffer(outIndex)
              if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                val chunk = ByteArray(info.size)
                outBuf.position(info.offset)
                outBuf.limit(info.offset + info.size)
                outBuf.get(chunk)
                output.write(chunk)
              } else if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                val chunk = ByteArray(info.size)
                outBuf.position(info.offset)
                outBuf.limit(info.offset + info.size)
                outBuf.get(chunk)
                output.write(chunk)
              }
              codec.releaseOutputBuffer(outIndex, false)
              if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                outputDone = true
              }
            }
          }
          output.flush()
        }
      }
      return true
    } finally {
      runCatching { codec.stop() }
      runCatching { codec.release() }
    }
  }

  private fun publishToMediaStore(sourceFile: File, fileName: String, mimeType: String): String {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val resolver = context.contentResolver
      val values =
        ContentValues().apply {
          put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
          put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
          put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/DeckLab")
          put(MediaStore.Audio.Media.IS_MUSIC, 1)
          put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
      val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
      if (uri != null) {
        val wrote =
          runCatching {
            resolver.openOutputStream(uri)?.use { dest ->
              FileInputStream(sourceFile).use { src -> src.copyTo(dest) }
            }
            val doneValues = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, doneValues, null, null)
            true
          }.getOrDefault(false)
        if (wrote) {
          return "Music/DeckLab/$fileName"
        }
        runCatching { resolver.delete(uri, null, null) }
      }
    }

    // Legacy fallback (API 24–28 or MediaStore unavailable).
    val appDir = File(context.filesDir, "recordings").apply { mkdirs() }
    val destFile = File(appDir, fileName)
    sourceFile.copyTo(destFile, overwrite = true)
    return "recordings/$fileName"
  }

  private fun writeWavHeader(dataSize: Long, bitsPerSample: Int) {
    stream.write(buildWavHeaderBytes(dataSize, sampleRate, bitsPerSample))
  }

  private fun finalizeWavHeader(file: File, dataSize: Long) {
    RandomAccessFile(file, "rw").use { raf ->
      raf.seek(4L)
      raf.writeIntLE((dataSize + 36L).toInt())
      raf.seek(40L)
      raf.writeIntLE(dataSize.toInt())
    }
  }

  private fun RandomAccessFile.writeIntLE(value: Int) {
    write(value and 0xFF)
    write((value shr 8) and 0xFF)
    write((value shr 16) and 0xFF)
    write((value shr 24) and 0xFF)
  }

  companion object {
    private fun buildWavHeaderBytes(dataSize: Long, sr: Int, bitsPerSample: Int): ByteArray {
      val channels = 2
      val byteRate = sr * channels * bitsPerSample / 8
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
      putIntLE(header, 24, sr)
      putIntLE(header, 28, byteRate)
      putShortLE(header, 32, blockAlign.toShort())
      putShortLE(header, 34, bitsPerSample.toShort())
      header[36] = 'd'.code.toByte()
      header[37] = 'a'.code.toByte()
      header[38] = 't'.code.toByte()
      header[39] = 'a'.code.toByte()
      putIntLE(header, 40, dataSize.toInt())
      return header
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

    fun listRecordings(context: Context): List<String> {
      val results = mutableListOf<String>()
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val projection =
          arrayOf(
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
          )
        val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("%DeckLab%")
        runCatching {
          context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            args,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
          )?.use { cursor ->
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            while (cursor.moveToNext()) {
              val name = cursor.getString(nameIdx) ?: continue
              val kb = (cursor.getLong(sizeIdx) / 1024L).coerceAtLeast(0L)
              results.add("$name ($kb KB)")
            }
          }
        }
      }
      // Also include any app-local recordings (legacy API or earlier builds).
      val dir = File(context.filesDir, "recordings")
      if (dir.exists()) {
        dir.listFiles()
          ?.filter { it.isFile && (it.name.endsWith(".wav") || it.name.endsWith(".flac")) }
          ?.sortedByDescending { it.lastModified() }
          ?.forEach { f ->
            val label = "${f.name} (${f.length() / 1024L} KB)"
            if (results.none { it.startsWith(f.name) }) results.add(label)
          }
      }
      return results
    }
  }
}
