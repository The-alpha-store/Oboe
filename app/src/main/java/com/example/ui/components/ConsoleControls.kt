package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ControlWell
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MeterClipRed
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.MeterYellow
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.floor

/**
 * Formats seconds into crisp tabular mm:ss.t timecode.
 */
fun formatTimecode(seconds: Float): String {
  val safe = seconds.coerceAtLeast(0f)
  val totalTenths = floor(safe * 10f).toInt()
  val tenths = totalTenths % 10
  val totalSecs = totalTenths / 10
  val secs = totalSecs % 60
  val mins = totalSecs / 60
  return String.format(Locale.US, "%02d:%02d.%d", mins, secs, tenths)
}

/**
 * Horizontal segmented stereo LED VU meter bar.
 */
@Composable
fun StereoVuMeter(
  peakL: Float,
  peakR: Float,
  modifier: Modifier = Modifier,
  segments: Int = 14,
  height: Dp = 14.dp,
) {
  Canvas(
    modifier =
      modifier
        .height(height)
        .clip(RoundedCornerShape(3.dp))
        .background(ControlWell)
        .padding(horizontal = 2.dp, vertical = 2.dp)
  ) {
    val gapX = 2.dp.toPx()
    val gapY = 2.dp.toPx()
    val totalGapX = gapX * (segments - 1)
    val segW = ((size.width - totalGapX) / segments).coerceAtLeast(1f)
    val segH = ((size.height - gapY) / 2f).coerceAtLeast(1f)

    fun drawChannel(level: Float, yTop: Float) {
      val clamped = level.coerceIn(0f, 1.15f)
      for (i in 0 until segments) {
        val threshold = (i + 1).toFloat() / segments.toFloat()
        val isLit = clamped >= threshold * 0.92f
        val baseColor =
          when {
            threshold > 0.88f -> MeterClipRed
            threshold > 0.68f -> MeterYellow
            else -> MeterGreen
          }
        val color = if (isLit) baseColor else HairlineSubtle.copy(alpha = 0.7f)
        drawRoundRect(
          color = color,
          topLeft = Offset(x = i * (segW + gapX), y = yTop),
          size = Size(width = segW, height = segH),
          cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
        )
      }
    }

    drawChannel(peakL, 0f)
    drawChannel(peakR, segH + gapY)
  }
}

data class CueMarker(
  val fraction: Float,
  val color: Color,
)

/**
 * Interactive waveform playback progress scrubber.
 * Shows decoded peak envelope bars, optional loop region highlight, hot cue pins,
 * and supports tap + horizontal drag seeking.
 */
@Composable
fun WaveformProgressBar(
  peaks: FloatArray,
  progressFraction: Float,
  accentColor: Color,
  enabled: Boolean,
  onSeekPreview: (Float) -> Unit,
  onSeekCommit: (Float) -> Unit,
  contentDescriptionText: String,
  testTag: String,
  modifier: Modifier = Modifier,
  cueMarkers: List<CueMarker> = emptyList(),
  loopStartFraction: Float? = null,
  loopEndFraction: Float? = null,
  isLoopActive: Boolean = false,
) {
  val currentEnabled = rememberUpdatedState(enabled)
  val currentOnPreview = rememberUpdatedState(onSeekPreview)
  val currentOnCommit = rememberUpdatedState(onSeekCommit)

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(54.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(ControlWell)
        .border(
          width = 1.dp,
          color = if (isLoopActive) MeterGreen.copy(alpha = 0.7f) else HairlineBorder,
          shape = RoundedCornerShape(8.dp),
        )
        .testTag(testTag)
        .semantics { contentDescription = contentDescriptionText }
        .pointerInput(Unit) {
          detectTapGestures { offset ->
            if (!currentEnabled.value || size.width <= 0) return@detectTapGestures
            val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
            currentOnCommit.value(frac)
          }
        }
        .pointerInput(Unit) {
          var lastFrac = 0f
          detectHorizontalDragGestures(
            onDragStart = { offset ->
              if (!currentEnabled.value || size.width <= 0) return@detectHorizontalDragGestures
              lastFrac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
              currentOnPreview.value(lastFrac)
            },
            onHorizontalDrag = { change, _ ->
              if (!currentEnabled.value || size.width <= 0) return@detectHorizontalDragGestures
              change.consume()
              lastFrac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
              currentOnPreview.value(lastFrac)
            },
            onDragEnd = {
              if (!currentEnabled.value) return@detectHorizontalDragGestures
              currentOnCommit.value(lastFrac)
            },
            onDragCancel = {
              if (!currentEnabled.value) return@detectHorizontalDragGestures
              currentOnCommit.value(lastFrac)
            },
          )
        }
  ) {
    Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 6.dp)) {
      val midY = size.height / 2f

      // Highlight loop region behind waveform bars when set.
      if (enabled && loopStartFraction != null && loopEndFraction != null && loopEndFraction > loopStartFraction) {
        val lx = loopStartFraction.coerceIn(0f, 1f) * size.width
        val rx = loopEndFraction.coerceIn(0f, 1f) * size.width
        val loopColor = if (isLoopActive) MeterGreen.copy(alpha = 0.22f) else MeterYellow.copy(alpha = 0.14f)
        drawRect(
          color = loopColor,
          topLeft = Offset(lx, 0f),
          size = Size((rx - lx).coerceAtLeast(2f), size.height),
        )
        drawLine(
          color = if (isLoopActive) MeterGreen else MeterYellow.copy(alpha = 0.7f),
          start = Offset(lx, 0f),
          end = Offset(lx, size.height),
          strokeWidth = 1.5.dp.toPx(),
        )
        drawLine(
          color = if (isLoopActive) MeterGreen else MeterYellow.copy(alpha = 0.7f),
          start = Offset(rx, 0f),
          end = Offset(rx, size.height),
          strokeWidth = 1.5.dp.toPx(),
        )
      }

      val barCount = if (peaks.isNotEmpty()) peaks.size else 64
      val gap = 1.8.dp.toPx()
      val totalGap = gap * (barCount - 1)
      val barW = ((size.width - totalGap) / barCount).coerceAtLeast(1f)
      val playedX = progressFraction.coerceIn(0f, 1f) * size.width

      for (i in 0 until barCount) {
        val x = i * (barW + gap)
        val normAmp = if (peaks.isNotEmpty()) peaks[i].coerceIn(0.08f, 1f) else 0.14f
        val halfH = (normAmp * (size.height * 0.44f)).coerceAtLeast(1.5.dp.toPx())
        val isPlayed = x + barW * 0.5f <= playedX
        val barColor =
          when {
            !enabled -> HairlineSubtle
            isPlayed -> accentColor
            else -> TextMuted.copy(alpha = 0.45f)
          }
        drawRoundRect(
          color = barColor,
          topLeft = Offset(x, midY - halfH),
          size = Size(barW, halfH * 2f),
          cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
        )
      }

      if (enabled) {
        // Hot cue vertical pin markers.
        for (marker in cueMarkers) {
          val mx = marker.fraction.coerceIn(0f, 1f) * size.width
          drawLine(
            color = marker.color,
            start = Offset(mx, 0f),
            end = Offset(mx, size.height),
            strokeWidth = 1.8.dp.toPx(),
          )
          drawCircle(
            color = marker.color,
            radius = 3.dp.toPx(),
            center = Offset(mx, 3.dp.toPx()),
          )
        }

        // Crisp playhead marker.
        val headX = playedX.coerceIn(0f, size.width)
        drawLine(
          color = TextPrimary,
          start = Offset(headX, 0f),
          end = Offset(headX, size.height),
          strokeWidth = 2.dp.toPx(),
        )
      }
    }
  }
}

/**
 * Compact hardware slider row with monospace readout, optional center tick marker,
 * and tap-label-to-reset gesture (meeting 48.dp touch target via minimumInteractiveComponentSize).
 */
@Composable
fun HardwareSliderRow(
  label: String,
  valueText: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  accentColor: Color,
  testTag: String,
  modifier: Modifier = Modifier,
  centerValue: Float? = null,
  onReset: (() -> Unit)? = null,
  valueTextColor: Color = TextPrimary,
  enabled: Boolean = true,
) {
  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      val labelModifier =
        if (onReset != null) {
          Modifier.minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onReset)
            .padding(end = 6.dp, top = 2.dp, bottom = 2.dp)
        } else {
          Modifier.padding(end = 6.dp)
        }

      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (onReset != null) TextSecondary else TextMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = labelModifier,
      )

      Text(
        text = valueText,
        style = MaterialTheme.typography.labelMedium,
        color = if (enabled) valueTextColor else TextMuted,
        maxLines = 1,
      )
    }

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
      if (centerValue != null) {
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
        val frac = ((centerValue - valueRange.start) / span).coerceIn(0f, 1f)
        Canvas(modifier = Modifier.fillMaxWidth().height(16.dp).padding(horizontal = 10.dp)) {
          val x = frac * size.width
          drawLine(
            color = HairlineBorder,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = 2.dp.toPx(),
          )
        }
      }

      Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag(testTag),
        colors =
          SliderDefaults.colors(
            thumbColor = if (enabled) accentColor else TextMuted,
            activeTrackColor = accentColor,
            inactiveTrackColor = HairlineBorder,
            disabledThumbColor = TextMuted,
            disabledActiveTrackColor = HairlineBorder,
            disabledInactiveTrackColor = HairlineSubtle,
          ),
      )
    }
  }
}

/**
 * Small status chip with indicator dot.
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
        .background(ControlWell)
        .border(1.dp, HairlineBorder, RoundedCornerShape(50))
        .padding(horizontal = 10.dp, vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier =
        Modifier.size(6.dp)
          .clip(RoundedCornerShape(50))
          .background(dotColor)
    )
    Spacer(modifier = Modifier.width(6.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = TextSecondary,
      maxLines = 1,
    )
  }
}
