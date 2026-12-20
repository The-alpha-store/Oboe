package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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

  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(6.dp))
        .background(ControlWell)
        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
        .testTag("dual_waveform_bar")
        .pointerInput(Unit) {
          detectTapGestures { offset ->
            val w = size.width.coerceAtLeast(1).toFloat()
            val frac = (offset.x / w).coerceIn(0f, 1f)
            if (offset.y < size.height / 2f) {
              if (curA.value.isLoaded) curSeekA.value(frac)
            } else {
              if (curB.value.isLoaded) curSeekB.value(frac)
            }
          }
        }
        .pointerInput(Unit) {
          detectHorizontalDragGestures { change, _ ->
            change.consume()
            val w = size.width.coerceAtLeast(1).toFloat()
            val frac = (change.position.x / w).coerceIn(0f, 1f)
            if (change.position.y < size.height / 2f) {
              if (curA.value.isLoaded) curSeekA.value(frac)
            } else {
              if (curB.value.isLoaded) curSeekB.value(frac)
            }
          }
        }
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val halfH = size.height / 2f
      val centerX = size.width / 2f

      // Subtle center horizontal divider between Deck A and Deck B waveforms.
      drawLine(
        color = HairlineBorder,
        start = Offset(0f, halfH),
        end = Offset(size.width, halfH),
        strokeWidth = 0.8.dp.toPx(),
      )

      fun drawDeckLane(deck: DeckUiState, topY: Float, laneH: Float, accent: Color, altAccent: Color) {
        val midY = topY + laneH / 2f
        val barCount = 96
        val gap = 1.dp.toPx()
        val barW = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(1f)

        // Show scrolling window centered around current playhead (approx 22 seconds window or full track).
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
                color = if (isBar) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                start = Offset(x, topY + 1.dp.toPx()),
                end = Offset(x, topY + laneH - 1.dp.toPx()),
                strokeWidth = if (isBar) 1.dp.toPx() else 0.6.dp.toPx(),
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
              color = (if (deck.isLoopActive) MeterGreen else accent).copy(alpha = 0.22f),
              topLeft = Offset(lx.coerceAtLeast(0f), topY),
              size = Size((rx.coerceAtMost(size.width) - lx.coerceAtLeast(0f)).coerceAtLeast(1f), laneH),
            )
          }
        }

        // Frequency-tinted waveform bars (deep low, bright mid, crisp white transient peaks).
        val peaks = deck.waveformPeaks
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
            val h = (amp * laneH * 0.44f).coerceAtLeast(1.dp.toPx())
            val isPlayed = x < centerX
            if (!deck.isLoaded) {
              drawRoundRect(
                color = HairlineBorder.copy(alpha = 0.55f),
                topLeft = Offset(x, midY - h),
                size = Size(barW, h * 2f),
                cornerRadius = CornerRadius(0.6.dp.toPx()),
              )
            } else {
              // Estimate local transient energy from neighbor slope for high/mid/low tinting.
              val prevPeak = if (pIdx > 0) peaks[pIdx - 1] else amp
              val nextPeak = if (pIdx in 0 until peaks.lastIndex) peaks[pIdx + 1] else amp
              val transient = (kotlin.math.abs(amp - prevPeak) + kotlin.math.abs(amp - nextPeak)) * 0.5f

              val alphaScale = if (isPlayed) 0.96f else 0.58f
              val lowColor = Color(
                red = accent.red * 0.52f,
                green = accent.green * 0.52f,
                blue = accent.blue * 0.65f,
                alpha = alphaScale,
              )
              val midColor = accent.copy(alpha = alphaScale)
              val highColor = Color.White.copy(alpha = if (isPlayed) 0.88f else 0.52f)

              // Outer low-frequency body (deep saturated tone).
              drawRoundRect(
                color = lowColor,
                topLeft = Offset(x, midY - h),
                size = Size(barW, h * 2f),
                cornerRadius = CornerRadius(0.6.dp.toPx()),
              )

              // Inner mid-frequency core (bright deck accent).
              val midH = (h * (0.48f + 0.34f * amp)).coerceAtLeast(0.8.dp.toPx())
              drawRoundRect(
                color = midColor,
                topLeft = Offset(x, midY - midH),
                size = Size(barW, midH * 2f),
                cornerRadius = CornerRadius(0.5.dp.toPx()),
              )

              // Crisp white peak highlight on sharp transients / high-energy hits.
              if (transient > 0.14f || amp > 0.78f) {
                val capH = (h * 0.24f).coerceIn(1.dp.toPx(), 3.dp.toPx())
                drawRect(
                  color = highColor,
                  topLeft = Offset(x, midY - h),
                  size = Size(barW, capH),
                )
                drawRect(
                  color = highColor,
                  topLeft = Offset(x, midY + h - capH),
                  size = Size(barW, capH),
                )
              }
            }
          }
        }

        // Hot Cue triangular markers along waveform edge.
        if (deck.isLoaded && deck.durationSeconds > 0f) {
          val durMs = deck.durationSeconds * 1000f
          for (cue in deck.hotCues) {
            val cf = cue.positionMs / durMs
            val cx = ((cf - startFrac) / visibleSpan) * size.width
            if (cx in 0f..size.width) {
              val col = cueColorFromHex(cue.colorHex, accent)
              val tri =
                Path().apply {
                  moveTo(cx, topY + 4.dp.toPx())
                  lineTo(cx - 3.dp.toPx(), topY)
                  lineTo(cx + 3.dp.toPx(), topY)
                  close()
                }
              drawPath(tri, color = col)
            }
          }
        }

        // Translucent dashed ghost playhead needle when Slip Mode is diverged.
        if (deck.isLoaded && deck.slipDiverged) {
          val gx = ((deck.ghostProgressFraction - startFrac) / visibleSpan) * size.width
          if (gx in 0f..size.width) {
            drawLine(
              color = accent.copy(alpha = 0.72f),
              start = Offset(gx, topY + 2.dp.toPx()),
              end = Offset(gx, topY + laneH - 2.dp.toPx()),
              strokeWidth = 1.6.dp.toPx(),
              pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f),
            )
            drawCircle(
              color = accent.copy(alpha = 0.85f),
              radius = 2.6.dp.toPx(),
              center = Offset(gx, topY + 3.dp.toPx()),
            )
          }
        }
      }

      drawDeckLane(deckA, 0f, halfH, DeckACyan, DeckACyan.copy(alpha = 0.48f))
      drawDeckLane(deckB, halfH, halfH, DeckBAmber, DeckBAmber.copy(alpha = 0.48f))

      // Subtle center glow gradient & crisp shared playhead needle.
      drawRect(
        brush =
          Brush.horizontalGradient(
            colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.08f), Color.Transparent),
            startX = centerX - 10.dp.toPx(),
            endX = centerX + 10.dp.toPx(),
          ),
        topLeft = Offset(centerX - 10.dp.toPx(), 0f),
        size = Size(20.dp.toPx(), size.height),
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
