package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.TrackCache
import com.example.ui.DeckUiState
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.TextPrimary

private fun cueColorFromHex(hex: String, fallback: Color): Color {
  return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
}

/**
 * Dual stacked scrolling live waveforms (Deck A Cyan top, Deck B Amber bottom)
 * with beatgrid lines, hot cue triangular markers, active loop glow,
 * and shared center playhead needle.
 */
@Composable
fun DualWaveformBar(
  deckA: DeckUiState,
  deckB: DeckUiState,
  onSeekA: (Float) -> Unit,
  onSeekB: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val curA = rememberUpdatedState(deckA)
  val curB = rememberUpdatedState(deckB)
  val curSeekA = rememberUpdatedState(onSeekA)
  val curSeekB = rememberUpdatedState(onSeekB)
  // Subscribe to 50Hz waveform cache updates so newly published high-res peaks render immediately.
  val waveRev = TrackCache.wavesRevision
  val highResA = remember(deckA.trackUri, waveRev) { TrackCache.getWaveform50Hz(deckA.trackUri) }
  val highResB = remember(deckB.trackUri, waveRev) { TrackCache.getWaveform50Hz(deckB.trackUri) }

  val topTriPath = remember { Path() }
  val botTriPath = remember { Path() }
  val ghostDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(6.dp))
        .background(ControlWell)
        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
        .testTag("dual_waveform_bar")
        .pointerInput(Unit) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val w = size.width.coerceAtLeast(1).toFloat()
            val isTopLane = down.position.y < size.height / 2f
            fun seekAt(x: Float) {
              val frac = (x / w).coerceIn(0f, 1f)
              if (isTopLane) {
                if (curA.value.isLoaded) curSeekA.value(frac)
              } else {
                if (curB.value.isLoaded) curSeekB.value(frac)
              }
            }
            seekAt(down.position.x)
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == down.id } ?: break
              if (!change.pressed) {
                change.consume()
                break
              }
              change.consume()
              seekAt(change.position.x)
            }
          }
        }
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val halfH = size.height / 2f
      val centerX = size.width / 2f

      // Subtle recessed top/bottom inner vignette for glass-display depth.
      drawRect(
        brush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.48f), Color.Transparent)),
        topLeft = Offset.Zero,
        size = Size(size.width, 6.dp.toPx()),
      )
      drawRect(
        brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.48f))),
        topLeft = Offset(0f, size.height - 6.dp.toPx()),
        size = Size(size.width, 6.dp.toPx()),
      )

      // Subtle center horizontal divider between Deck A and Deck B waveforms.
      drawLine(
        color = HairlineBorder.copy(alpha = 0.85f),
        start = Offset(0f, halfH),
        end = Offset(size.width, halfH),
        strokeWidth = 0.8.dp.toPx(),
      )

      fun spectralBlend(fracX: Float, baseAccent: Color): Color {
        // Matches reference: electric cyan/teal on left -> warm amber/orange across right.
        val t = fracX.coerceIn(0f, 1f)
        val cool = Color(
          red = baseAccent.red * 0.35f,
          green = (0.72f + baseAccent.green * 0.28f).coerceAtMost(1f),
          blue = (0.85f + baseAccent.blue * 0.15f).coerceAtMost(1f),
        )
        val mid = Color(0xFF2EE6A6)
        val warm = Color(0xFFFF9100)
        val hot = Color(0xFFFF5A1F)
        return when {
          t < 0.38f -> {
            val k = t / 0.38f
            Color(
              red = cool.red + (mid.red - cool.red) * k,
              green = cool.green + (mid.green - cool.green) * k,
              blue = cool.blue + (mid.blue - cool.blue) * k,
            )
          }
          t < 0.68f -> {
            val k = (t - 0.38f) / 0.30f
            Color(
              red = mid.red + (warm.red - mid.red) * k,
              green = mid.green + (warm.green - mid.green) * k,
              blue = mid.blue + (warm.blue - mid.blue) * k,
            )
          }
          else -> {
            val k = (t - 0.68f) / 0.32f
            Color(
              red = warm.red + (hot.red - warm.red) * k,
              green = warm.green + (hot.green - warm.green) * k,
              blue = warm.blue + (hot.blue - warm.blue) * k,
            )
          }
        }
      }

      fun drawDeckLane(
        deck: DeckUiState,
        highResPeaks: FloatArray?,
        topY: Float,
        laneH: Float,
        accent: Color,
        altAccent: Color,
      ) {
        val midY = topY + laneH / 2f
        val barCount = 112
        val gap = 0.85.dp.toPx()
        val barW = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(1f)

        // Show scrolling window centered around current playhead (approx 24 seconds window or full track).
        val visibleSpan = if (deck.durationSeconds > 24f) 24f / deck.durationSeconds else 1f
        val startFrac = deck.progressFraction - visibleSpan * 0.5f

        // Beatgrid lines if BPM is known.
        val bpm = deck.bpm
        if (deck.isLoaded && bpm != null && bpm > 0f && deck.durationSeconds > 0f) {
          val beatSec = 60f / bpm
          val offsetSec = deck.beatOffsetMs / 1000f
          val winStartSec = startFrac * deck.durationSeconds
          val winEndSec = (startFrac + visibleSpan) * deck.durationSeconds
          val firstBeat = kotlin.math.ceil(((winStartSec - offsetSec) / beatSec).toDouble()).toInt()
          var beatIdx = firstBeat
          var safety = 0
          while (safety < 80) {
            val tSec = offsetSec + beatIdx * beatSec
            if (tSec > winEndSec) break
            if (tSec >= 0f && tSec <= deck.durationSeconds) {
              val x = ((tSec / deck.durationSeconds - startFrac) / visibleSpan) * size.width
              val isBar = beatIdx % 4 == 0
              drawLine(
                color = if (isBar) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f),
                start = Offset(x, topY + 1.dp.toPx()),
                end = Offset(x, topY + laneH - 1.dp.toPx()),
                strokeWidth = if (isBar) 1.dp.toPx() else 0.55.dp.toPx(),
              )
            }
            beatIdx++
            safety++
          }
        }

        // Loop region highlight.
        if (deck.isLoaded && deck.durationSeconds > 0f && deck.loopInMs != null && deck.loopOutMs != null) {
          val durMs = deck.durationSeconds * 1000f
          val f0 = deck.loopInMs / durMs
          val f1 = deck.loopOutMs / durMs
          val lx = ((f0 - startFrac) / visibleSpan) * size.width
          val rx = ((f1 - startFrac) / visibleSpan) * size.width
          if (rx > 0f && lx < size.width) {
            drawRect(
              color = (if (deck.isLoopActive) MeterGreen else accent).copy(alpha = 0.24f),
              topLeft = Offset(lx.coerceAtLeast(0f), topY),
              size = Size((rx.coerceAtMost(size.width) - lx.coerceAtLeast(0f)).coerceAtLeast(1f), laneH),
            )
          }
        }

        // Spectral frequency-tinted waveform bars (50 peaks/sec when cached, 96-bar fallback otherwise).
        val peaks = if (highResPeaks != null && highResPeaks.isNotEmpty()) highResPeaks else deck.waveformPeaks
        for (i in 0 until barCount) {
          val localFrac = i.toFloat() / (barCount - 1).toFloat()
          val trackFrac = startFrac + localFrac * visibleSpan
          val x = i * (barW + gap)

          val pIdx =
            if (peaks.isNotEmpty() && trackFrac in 0f..1f) {
              (trackFrac * (peaks.size - 1)).toInt().coerceIn(0, peaks.size - 1)
            } else {
              -1
            }

          val amp =
            if (!deck.isLoaded || pIdx < 0) {
              if (!deck.isLoaded) 0.14f else 0f
            } else {
              peaks[pIdx].coerceIn(0.10f, 1f)
            }

          if (amp > 0f) {
            val h = (amp * laneH * 0.45f).coerceAtLeast(1.dp.toPx())
            if (!deck.isLoaded) {
              drawRoundRect(
                color = HairlineBorder.copy(alpha = 0.42f),
                topLeft = Offset(x, midY - h),
                size = Size(barW, h * 2f),
                cornerRadius = CornerRadius(0.5.dp.toPx()),
              )
            } else {
              val prevPeak = if (pIdx > 0) peaks[pIdx - 1] else amp
              val nextPeak = if (pIdx in 0 until peaks.lastIndex) peaks[pIdx + 1] else amp
              val transient = (kotlin.math.abs(amp - prevPeak) + kotlin.math.abs(amp - nextPeak)) * 0.5f

              val spec = spectralBlend(localFrac, accent)
              val isPlayed = x < centerX
              val alphaScale = if (isPlayed) 0.96f else 0.72f
              val lowColor = Color(
                red = spec.red * 0.58f,
                green = spec.green * 0.58f,
                blue = spec.blue * 0.68f,
                alpha = alphaScale,
              )
              val midColor = spec.copy(alpha = alphaScale)
              val highColor = Color.White.copy(alpha = if (isPlayed) 0.9f else 0.6f)

              // Outer body (deep saturated low energy).
              drawRoundRect(
                color = lowColor,
                topLeft = Offset(x, midY - h),
                size = Size(barW, h * 2f),
                cornerRadius = CornerRadius(0.55.dp.toPx()),
              )
              // Inner bright core (mid energy).
              val midH = (h * (0.45f + 0.36f * amp)).coerceAtLeast(0.8.dp.toPx())
              drawRoundRect(
                color = midColor,
                topLeft = Offset(x, midY - midH),
                size = Size(barW, midH * 2f),
                cornerRadius = CornerRadius(0.45.dp.toPx()),
              )
              // Crisp white transient peaks.
              if (transient > 0.13f || amp > 0.76f) {
                val capH = (h * 0.22f).coerceIn(1.dp.toPx(), 2.8.dp.toPx())
                drawRect(color = highColor, topLeft = Offset(x, midY - h), size = Size(barW, capH))
                drawRect(color = highColor, topLeft = Offset(x, midY + h - capH), size = Size(barW, capH))
              }
            }
          }
        }

        // Hot Cue triangular markers along top and bottom lane edges.
        if (deck.isLoaded && deck.durationSeconds > 0f) {
          val durMs = deck.durationSeconds * 1000f
          for (cue in deck.hotCues) {
            val cf = cue.positionMs / durMs
            val cx = ((cf - startFrac) / visibleSpan) * size.width
            if (cx in 0f..size.width) {
              val col = cueColorFromHex(cue.colorHex, accent)
              topTriPath.reset()
              topTriPath.moveTo(cx, topY + 4.5.dp.toPx())
              topTriPath.lineTo(cx - 3.dp.toPx(), topY)
              topTriPath.lineTo(cx + 3.dp.toPx(), topY)
              topTriPath.close()

              botTriPath.reset()
              botTriPath.moveTo(cx, topY + laneH - 4.5.dp.toPx())
              botTriPath.lineTo(cx - 3.dp.toPx(), topY + laneH)
              botTriPath.lineTo(cx + 3.dp.toPx(), topY + laneH)
              botTriPath.close()

              drawPath(topTriPath, color = col)
              drawPath(botTriPath, color = col.copy(alpha = 0.85f))
            }
          }
        }

        // Translucent dashed ghost playhead needle when Slip Mode is diverged.
        if (deck.isLoaded && deck.slipDiverged) {
          val gx = ((deck.ghostProgressFraction - startFrac) / visibleSpan) * size.width
          if (gx in 0f..size.width) {
            drawLine(
              color = accent.copy(alpha = 0.78f),
              start = Offset(gx, topY + 2.dp.toPx()),
              end = Offset(gx, topY + laneH - 2.dp.toPx()),
              strokeWidth = 1.6.dp.toPx(),
              pathEffect = ghostDashEffect,
            )
            drawCircle(
              color = accent.copy(alpha = 0.9f),
              radius = 2.6.dp.toPx(),
              center = Offset(gx, topY + 3.dp.toPx()),
            )
          }
        }
      }

      drawDeckLane(deckA, highResA, 0f, halfH, DeckACyan, DeckACyan.copy(alpha = 0.56f))
      drawDeckLane(deckB, highResB, halfH, halfH, DeckBAmber, DeckBAmber.copy(alpha = 0.56f))

      // Subtle glowing center playhead needle.
      drawRect(
        brush =
          Brush.horizontalGradient(
            colors = listOf(Color.Transparent, Color(0xFFFF4B5C).copy(alpha = 0.16f), Color.White.copy(alpha = 0.14f), Color.Transparent),
            startX = centerX - 11.dp.toPx(),
            endX = centerX + 11.dp.toPx(),
          ),
        topLeft = Offset(centerX - 11.dp.toPx(), 0f),
        size = Size(22.dp.toPx(), size.height),
      )
      drawLine(
        color = TextPrimary,
        start = Offset(centerX, 0f),
        end = Offset(centerX, size.height),
        strokeWidth = 1.6.dp.toPx(),
      )
    }
  }
}
