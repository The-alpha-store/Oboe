package com.example.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.GLUtils
import java.util.Locale

/**
 * Generates crisp procedural 512x512 dynamic vinyl center-label textures using Android Canvas
 * (zero external image assets). Re-uploads to GL only when text or whole-second time changes.
 */
class LabelTextureRenderer(private val accentColorInt: Int, private val deckBadge: String) {
  private val size = 512
  private val bitmap: Bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
  private val canvas = Canvas(bitmap)
  private var textureId = 0
  private var lastKey: String = ""

  private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 10f
    color = accentColorInt
  }
  private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(65, Color.red(accentColorInt), Color.green(accentColorInt), Color.blue(accentColorInt))
  }
  private val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 3f
    color = accentColorInt
  }
  private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE
    textSize = 36f
    textAlign = Paint.Align.CENTER
    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
  }
  private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = accentColorInt
    textSize = 30f
    textAlign = Paint.Align.CENTER
    typeface = Typeface.MONOSPACE
  }
  private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(235, 225, 232, 244)
    textSize = 34f
    textAlign = Paint.Align.CENTER
    typeface = Typeface.MONOSPACE
  }
  private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(190, Color.red(accentColorInt), Color.green(accentColorInt), Color.blue(accentColorInt))
    textSize = 24f
    textAlign = Paint.Align.CENTER
    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
  }
  private val spindlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.rgb(11, 13, 18)
  }

  fun ensureTexture(): Int {
    if (textureId == 0) {
      val ids = IntArray(1)
      GLES30.glGenTextures(1, ids, 0)
      textureId = ids[0]
      GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
      lastKey = ""
    }
    return textureId
  }

  fun updateIfNeeded(title: String, bpm: Float?, camelotKey: String?, remainingSec: Float, isLoaded: Boolean) {
    val remInt = remainingSec.toInt().coerceAtLeast(0)
    val bpmStr = bpm?.let { String.format(Locale.US, "%.1f BPM", it) } ?: "-- BPM"
    val keyStr = camelotKey ?: "--"
    val signature = "$title|$bpmStr|$keyStr|$remInt|$isLoaded"
    if (signature == lastKey) return
    lastKey = signature

    val c = size / 2f
    canvas.drawColor(Color.TRANSPARENT)

    bgPaint.shader =
      RadialGradient(
        c, c * 0.85f, c,
        intArrayOf(Color.rgb(30, 36, 48), Color.rgb(14, 17, 24), Color.rgb(9, 11, 16)),
        floatArrayOf(0f, 0.72f, 1f),
        Shader.TileMode.CLAMP,
      )
    canvas.drawCircle(c, c, c - 4f, bgPaint)
    canvas.drawCircle(c, c, c - 10f, ringPaint)

    canvas.drawText("DECK $deckBadge", c, 108f, badgePaint)

    val trimmedTitle = if (title.length > 15) title.take(14) + "…" else title
    canvas.drawText(if (isLoaded) trimmedTitle else "LOAD TRACK", c, 178f, titlePaint)

    // Key pill + BPM readout
    val keyRect = RectF(c - 56f, 206f, c + 56f, 256f)
    canvas.drawRoundRect(keyRect, 14f, 14f, pillPaint)
    canvas.drawRoundRect(keyRect, 14f, 14f, pillStroke)
    canvas.drawText(keyStr, c, 242f, subPaint)

    canvas.drawText(bpmStr, c, 326f, subPaint)

    val mins = remInt / 60
    val secs = remInt % 60
    val timeText = if (isLoaded) String.format(Locale.US, "-%02d:%02d", mins, secs) else "--:--"
    canvas.drawText(timeText, c, 384f, timePaint)

    // Center spindle hole
    canvas.drawCircle(c, c, 24f, spindlePaint)

    val tex = ensureTexture()
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
    GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
    GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
  }

  fun release() {
    if (textureId != 0) {
      GLES30.glDeleteTextures(1, intArrayOf(textureId), 0)
      textureId = 0
    }
    bitmap.recycle()
  }
}

/**
 * Generates procedural 512x128 backlit angled LCD screen textures mounted behind each 3D platter.
 * Zero external assets — drawn entirely via Android Canvas.
 */
class LcdScreenTextureRenderer(private val accentColorInt: Int, private val deckBadge: String) {
  private val width = 512
  private val height = 128
  private val bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  private val canvas = Canvas(bitmap)
  private var textureId = 0
  private var lastKey: String = ""

  private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 4f
    color = accentColorInt
  }
  private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE
    textSize = 30f
    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
  }
  private val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = accentColorInt
    textSize = 24f
    typeface = Typeface.MONOSPACE
  }
  private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(235, 225, 232, 244)
    textSize = 24f
    textAlign = Paint.Align.RIGHT
    typeface = Typeface.MONOSPACE
  }
  private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(95, 255, 255, 255)
  }
  private val progPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = accentColorInt
  }

  fun ensureTexture(): Int {
    if (textureId == 0) {
      val ids = IntArray(1)
      GLES30.glGenTextures(1, ids, 0)
      textureId = ids[0]
      GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
      lastKey = ""
    }
    return textureId
  }

  fun updateIfNeeded(
    title: String,
    bpm: Float?,
    key: String?,
    progress: Float,
    remainingSec: Float,
    isLoaded: Boolean,
  ) {
    val remInt = remainingSec.toInt().coerceAtLeast(0)
    val progBucket = (progress.coerceIn(0f, 1f) * 60f).toInt()
    val bpmStr = bpm?.let { String.format(Locale.US, "BPM:%.1f", it) } ?: "BPM:--"
    val keyStr = key ?: "--"
    val sig = "$title|$bpmStr|$keyStr|$remInt|$progBucket|$isLoaded"
    if (sig == lastKey) return
    lastKey = sig

    canvas.drawColor(Color.rgb(7, 11, 17))
    bgPaint.color = Color.argb(30, Color.red(accentColorInt), Color.green(accentColorInt), Color.blue(accentColorInt))
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
    canvas.drawRect(3f, 3f, width - 3f, height - 3f, borderPaint)

    val labelTitle = if (isLoaded) title.take(24) else "DECK $deckBadge — LOAD TRACK"
    canvas.drawText(labelTitle, 18f, 40f, titlePaint)
    canvas.drawText("$bpmStr  $keyStr", 18f, 74f, metaPaint)

    val remText = if (isLoaded) String.format(Locale.US, "-%02d:%02d", remInt / 60, remInt % 60) else "--:--"
    canvas.drawText(remText, width - 18f, 74f, timePaint)

    // Backlit procedural overview waveform bar + playhead cursor
    val barLeft = 18f
    val barRight = width - 18f
    val barTop = 86f
    val barBot = 116f
    val barMid = (barTop + barBot) * 0.5f
    val maxHalf = (barBot - barTop) * 0.44f
    canvas.drawRoundRect(RectF(barLeft, barTop, barRight, barBot), 4f, 4f, trackPaint)
    val barCount = 64
    val step = (barRight - barLeft) / barCount
    val clampedProg = progress.coerceIn(0f, 1f)
    val seedBase = if (isLoaded) title.hashCode() else 42
    val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(115, 220, 230, 244) }
    val playheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      strokeWidth = 3f
    }
    for (i in 0 until barCount) {
      val frac = i.toFloat() / barCount
      val hVal =
        if (!isLoaded) 0.16f
        else {
          val n = kotlin.math.abs(kotlin.math.sin((i + (seedBase % 17)) * 0.61f) * kotlin.math.cos((i + 3) * 0.27f)).toFloat()
          (0.20f + n * 0.78f).coerceIn(0.18f, 1f)
        }
      val x0 = barLeft + i * step + 1.2f
      val x1 = x0 + (step - 2.4f).coerceAtLeast(1.5f)
      val hh = maxHalf * hVal
      val p = if (isLoaded && frac <= clampedProg) progPaint else dimPaint
      canvas.drawRect(x0, barMid - hh, x1, barMid + hh, p)
    }
    if (isLoaded) {
      val px = barLeft + (barRight - barLeft) * clampedProg
      canvas.drawLine(px, barTop - 1f, px, barBot + 1f, playheadPaint)
    }

    val tex = ensureTexture()
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
    GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
  }

  fun release() {
    if (textureId != 0) {
      GLES30.glDeleteTextures(1, intArrayOf(textureId), 0)
      textureId = 0
    }
    bitmap.recycle()
  }
}
