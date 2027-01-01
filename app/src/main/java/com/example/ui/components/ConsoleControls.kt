package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckSurfaceRaised
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MeterClipRed
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.MeterYellow
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.floor

/**
 * Formats seconds as MM:SS.t (tenths precision) for deck and waveform timecodes.
 */
fun formatTimecode(seconds: Float): String {
  val safe = seconds.coerceAtLeast(0f)
  val totalTenths = floor(safe * 10f).toLong()
  val mins = totalTenths / 600L
  val secs = (totalTenths / 10L) % 60L
  val tenths = totalTenths % 10L
  return "%02d:%02d.%d".format(mins, secs, tenths)
}

data class CueMarker(
  val slotIndex: Int,
  val fraction: Float,
  val color: Color,
)

/**
 * Compact horizontal stereo VU meter bar with green/yellow/red peak segments.
 */
@Composable
fun StereoVuMeter(
  peakL: Float,
  peakR: Float,
  modifier: Modifier = Modifier,
  segments: Int = 16,
) {
  Canvas(modifier = modifier.height(10.dp)) {
    val gap = 2.dp.toPx()
    val segW = ((size.width - gap * (segments - 1)) / segments).coerceAtLeast(1f)
    val rowH = ((size.height - gap) / 2f).coerceAtLeast(1f)

    fun drawRow(level: Float, y: Float) {
      val clamped = level.coerceIn(0f, 1.1f)
      for (i in 0 until segments) {
        val threshold = (i + 1).toFloat() / segments.toFloat()
        val color =
          if (clamped >= threshold * 0.9f) {
            when {
              threshold > 0.85f -> MeterClipRed
              threshold > 0.62f -> MeterYellow
              else -> MeterGreen
            }
          } else {
            ControlWell
          }
        drawRoundRect(
          color = color,
          topLeft = Offset(i * (segW + gap), y),
          size = Size(segW, rowH),
          cornerRadius = CornerRadius(1.dp.toPx()),
        )
      }
    }

    drawRow(peakL, 0f)
    drawRow(peakR, rowH + gap)
  }
}

/**
 * Scrubbable waveform progress bar with optional hot-cue markers and zero-slop touch tracking.
 */
@Composable
fun WaveformProgressBar(
  peaks: FloatArray,
  progressFraction: Float,
  accentColor: Color,
  onSeek: (Float) -> Unit,
  modifier: Modifier = Modifier,
  cueMarkers: List<CueMarker> = emptyList(),
  testTag: String = "waveform_progress_bar",
) {
  val currentSeek = rememberUpdatedState(onSeek)
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(36.dp)
        .clip(RoundedCornerShape(6.dp))
        .background(ControlWell)
        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
        .testTag(testTag)
        .pointerInput(Unit) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val w = size.width.coerceAtLeast(1).toFloat()
            currentSeek.value((down.position.x / w).coerceIn(0f, 1f))
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == down.id } ?: break
              if (!change.pressed) {
                change.consume()
                break
              }
              change.consume()
              currentSeek.value((change.position.x / w).coerceIn(0f, 1f))
            }
          }
        }
  ) {
    Canvas(modifier = Modifier.matchParentSize()) {
      val midY = size.height / 2f
      val barCount = if (peaks.isNotEmpty()) peaks.size else 48
      val step = size.width / barCount.toFloat()
      val barW = (step * 0.65f).coerceAtLeast(1f)
      val playheadX = progressFraction.coerceIn(0f, 1f) * size.width

      for (i in 0 until barCount) {
        val amp = if (peaks.isNotEmpty()) peaks[i].coerceIn(0.05f, 1f) else 0.12f
        val barH = amp * (size.height * 0.84f)
        val x = i * step
        val color = if (x <= playheadX) accentColor else TextMuted.copy(alpha = 0.45f)
        drawRoundRect(
          color = color,
          topLeft = Offset(x, midY - barH / 2f),
          size = Size(barW, barH),
          cornerRadius = CornerRadius(1.dp.toPx()),
        )
      }

      cueMarkers.forEach { marker ->
        val mx = marker.fraction.coerceIn(0f, 1f) * size.width
        drawLine(
          color = marker.color,
          start = Offset(mx, 0f),
          end = Offset(mx, size.height),
          strokeWidth = 2.dp.toPx(),
        )
      }

      drawLine(
        color = TextPrimary,
        start = Offset(playheadX, 0f),
        end = Offset(playheadX, size.height),
        strokeWidth = 2.dp.toPx(),
      )
    }
  }
}

/**
 * Labeled slider row for hardware console and settings panels.
 */
@Composable
fun HardwareSliderRow(
  label: String,
  valueText: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  accentColor: Color,
  modifier: Modifier = Modifier,
  testTag: String = "hardware_slider",
) {
  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = TextSecondary,
      )
      Text(
        text = valueText,
        style = MaterialTheme.typography.labelSmall,
        color = accentColor,
      )
    }
    Slider(
      value = value.coerceIn(valueRange.start, valueRange.endInclusive),
      onValueChange = onValueChange,
      valueRange = valueRange,
      colors =
        SliderDefaults.colors(
          thumbColor = accentColor,
          activeTrackColor = accentColor,
          inactiveTrackColor = ControlWell,
        ),
      modifier = Modifier.fillMaxWidth().testTag(testTag),
    )
  }
}

/**
 * Compact status indicator pill with dot and uppercase label.
 */
@Composable
fun StatusPill(
  text: String,
  dotColor: Color,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .clip(RoundedCornerShape(50))
        .background(DeckSurfaceRaised)
        .border(1.dp, HairlineBorder, RoundedCornerShape(50))
        .padding(horizontal = 8.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier.size(6.dp).clip(CircleShape).background(dotColor)
    )
    Spacer(modifier = Modifier.width(5.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, letterSpacing = 0.6.sp),
      color = TextPrimary,
      maxLines = 1,
    )
  }
}
