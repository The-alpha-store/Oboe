package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ChromeDark
import com.example.ui.theme.ChromeLight
import com.example.ui.theme.ControlWell
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MeterClipRed
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.MeterYellow
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Cached procedural brushed dark-metal surface with subtle horizontal machined striations.
 * Zero per-frame allocations (recomputed only on size change).
 */
fun Modifier.brushedMetalSurface(
  topColor: Color = Color(0xFF171C24),
  midColor: Color = Color(0xFF10141B),
  bottomColor: Color = Color(0xFF151A22),
  sheenAlpha: Float = 0.028f,
): Modifier =
  this.drawWithCache {
    val bgBrush = Brush.verticalGradient(listOf(topColor, midColor, bottomColor))
    val stepPx = 3.dp.toPx().coerceAtLeast(2f)
    onDrawBehind {
      drawRect(brush = bgBrush)
      var y = 0f
      var idx = 0
      while (y < size.height) {
        val alpha = if (idx % 3 == 0) sheenAlpha else sheenAlpha * 0.45f
        drawLine(
          color = Color.White.copy(alpha = alpha),
          start = Offset(0f, y),
          end = Offset(size.width, y),
          strokeWidth = 0.6f,
        )
        y += stepPx
        idx++
      }
      // Subtle top rim highlight.
      drawLine(
        color = Color.White.copy(alpha = 0.09f),
        start = Offset(0f, 0.5f),
        end = Offset(size.width, 0.5f),
        strokeWidth = 1f,
      )
    }
  }

/**
 * Interactive drag-to-turn hardware rotary knob drawn procedurally with Canvas.
 * Vertical drag turns knob smoothly; double-tap resets to defaultValue.
 */
@Composable
fun RotaryKnob(
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  defaultValue: Float,
  accentColor: Color,
  testTag: String,
  modifier: Modifier = Modifier,
  size: Dp = 32.dp,
  bipolar: Boolean = false,
) {
  val currentValue = rememberUpdatedState(value)
  val currentCallback = rememberUpdatedState(onValueChange)
  val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
  val norm = ((value - valueRange.start) / span).coerceIn(0f, 1f)

  Box(
    modifier =
      modifier
        .size(size)
        .testTag(testTag)
        .pointerInput(valueRange, defaultValue) {
          detectTapGestures(onDoubleTap = { currentCallback.value(defaultValue) })
        }
        .pointerInput(valueRange) {
          detectVerticalDragGestures { change, dragAmount ->
            change.consume()
            val sensitivity = span / 130f
            val next = (currentValue.value - dragAmount * sensitivity)
              .coerceIn(valueRange.start, valueRange.endInclusive)
            currentCallback.value(next)
          }
        },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val radius = (this.size.minDimension / 2f)
      val center = Offset(this.size.width / 2f, this.size.height / 2f)
      val arcRadius = radius - 2.dp.toPx()
      val startAngle = 135f
      val sweepTotal = 270f

      // Background arc groove.
      drawArc(
        color = HairlineBorder,
        startAngle = startAngle,
        sweepAngle = sweepTotal,
        useCenter = false,
        topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
        size = Size(arcRadius * 2f, arcRadius * 2f),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
      )

      // 12 o'clock center detent tick mark for tactile reset reference.
      val detentInner = center.y - arcRadius + 1.5.dp.toPx()
      val detentOuter = center.y - arcRadius - 2.dp.toPx()
      drawLine(
        color = ChromeLight.copy(alpha = 0.55f),
        start = Offset(center.x, detentInner),
        end = Offset(center.x, detentOuter),
        strokeWidth = 1.dp.toPx(),
        cap = StrokeCap.Round,
      )

      // Active glowing arc.
      val arcStart = if (bipolar) 270f else startAngle
      val arcSweep =
        if (bipolar) {
          (norm - 0.5f) * sweepTotal
        } else {
          norm * sweepTotal
        }
      if (kotlin.math.abs(arcSweep) > 1f) {
        drawArc(
          color = accentColor,
          startAngle = arcStart,
          sweepAngle = arcSweep,
          useCenter = false,
          topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
          size = Size(arcRadius * 2f, arcRadius * 2f),
          style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
        )
      }

      // Metallic knob body with radial sheen.
      val capRadius = radius * 0.72f
      drawCircle(
        color = Color(0xFF07090D),
        radius = capRadius + 1.5.dp.toPx(),
        center = center,
      )
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(Color(0xFF3A4352), Color(0xFF1C212A), Color(0xFF11151B)),
            center = Offset(center.x - capRadius * 0.25f, center.y - capRadius * 0.3f),
            radius = capRadius * 1.3f,
          ),
        radius = capRadius,
        center = center,
      )
      drawCircle(
        color = HairlineBorder,
        radius = capRadius,
        center = center,
        style = Stroke(width = 0.8.dp.toPx()),
      )

      // Crisp pointer line.
      val angleDeg = startAngle + norm * sweepTotal
      val rad = angleDeg * (PI / 180.0)
      val inner = Offset(
        center.x + (capRadius * 0.32f * cos(rad)).toFloat(),
        center.y + (capRadius * 0.32f * sin(rad)).toFloat(),
      )
      val outer = Offset(
        center.x + (capRadius * 0.90f * cos(rad)).toFloat(),
        center.y + (capRadius * 0.90f * sin(rad)).toFloat(),
      )
      drawLine(
        color = if (kotlin.math.abs(value - defaultValue) < span * 0.02f) ChromeLight else accentColor,
        start = inner,
        end = outer,
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
      )
    }
  }
}

/**
 * Interactive vertical hardware fader (used for Pitch and Mixer Channel Volume).
 */
@Composable
fun VerticalFader(
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  defaultValue: Float,
  accentColor: Color,
  testTag: String,
  modifier: Modifier = Modifier,
  invert: Boolean = false, // false = bottom is min, top is max (volume). true = top is min (pitch -)
  tickCount: Int = 9,
) {
  val currentCallback = rememberUpdatedState(onValueChange)
  val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
  val norm = ((value - valueRange.start) / span).coerceIn(0f, 1f)
  val visualFrac = if (invert) norm else (1f - norm)

  Box(
    modifier =
      modifier
        .testTag(testTag)
        .pointerInput(valueRange, defaultValue) {
          detectTapGestures(onDoubleTap = { currentCallback.value(defaultValue) })
        }
        .pointerInput(valueRange, invert) {
          detectVerticalDragGestures(
            onDragStart = { offset ->
              val frac = (offset.y / size.height.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
              val nextNorm = if (invert) frac else (1f - frac)
              currentCallback.value(valueRange.start + nextNorm * span)
            },
            onVerticalDrag = { change, _ ->
              change.consume()
              val frac = (change.position.y / size.height.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
              val nextNorm = if (invert) frac else (1f - frac)
              currentCallback.value(valueRange.start + nextNorm * span)
            },
          )
        }
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val padY = 10.dp.toPx()
      val travelH = (size.height - padY * 2f).coerceAtLeast(1f)
      val midX = size.width / 2f

      // Side scale tick marks.
      for (i in 0 until tickCount) {
        val f = i.toFloat() / (tickCount - 1).toFloat()
        val y = padY + f * travelH
        val isCenter = i == tickCount / 2
        val tickLen = if (isCenter) 9.dp.toPx() else 5.dp.toPx()
        val tickColor = if (isCenter) accentColor.copy(alpha = 0.7f) else HairlineBorder
        drawLine(
          color = tickColor,
          start = Offset(midX - 6.dp.toPx() - tickLen, y),
          end = Offset(midX - 6.dp.toPx(), y),
          strokeWidth = if (isCenter) 1.5.dp.toPx() else 1.dp.toPx(),
        )
        drawLine(
          color = tickColor,
          start = Offset(midX + 6.dp.toPx(), y),
          end = Offset(midX + 6.dp.toPx() + tickLen, y),
          strokeWidth = if (isCenter) 1.5.dp.toPx() else 1.dp.toPx(),
        )
      }

      // Recessed slot track.
      drawRoundRect(
        color = ControlWell,
        topLeft = Offset(midX - 2.5.dp.toPx(), padY - 2.dp.toPx()),
        size = Size(5.dp.toPx(), travelH + 4.dp.toPx()),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      drawLine(
        color = Color(0xFF040507),
        start = Offset(midX, padY),
        end = Offset(midX, padY + travelH),
        strokeWidth = 2.dp.toPx(),
      )

      // Active LED glow strip from bottom (or center) up to cap.
      val capY = padY + visualFrac * travelH
      if (!invert) {
        drawLine(
          color = accentColor.copy(alpha = 0.6f),
          start = Offset(midX, padY + travelH),
          end = Offset(midX, capY),
          strokeWidth = 2.dp.toPx(),
        )
      }

      // Beveled metallic fader cap.
      val capW = size.width.coerceAtMost(28.dp.toPx())
      val capH = 14.dp.toPx()
      drawRoundRect(
        color = Color(0xFF06070A),
        topLeft = Offset(midX - capW / 2f, capY - capH / 2f + 1.5.dp.toPx()),
        size = Size(capW, capH),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      drawRoundRect(
        brush =
          Brush.verticalGradient(
            colors = listOf(Color(0xFF424B5B), Color(0xFF202630), Color(0xFF333B48))
          ),
        topLeft = Offset(midX - capW / 2f, capY - capH / 2f),
        size = Size(capW, capH),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      drawRoundRect(
        color = ChromeDark,
        topLeft = Offset(midX - capW / 2f, capY - capH / 2f),
        size = Size(capW, capH),
        cornerRadius = CornerRadius(3.dp.toPx()),
        style = Stroke(width = 0.8.dp.toPx()),
      )
      // Illuminated cap center marker.
      drawLine(
        color = accentColor,
        start = Offset(midX - capW * 0.36f, capY),
        end = Offset(midX + capW * 0.36f, capY),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
      )
    }
  }
}

/**
 * Interactive horizontal equal-power Crossfader with beveled cap & LED guide.
 */
@Composable
fun HorizontalCrossfader(
  value: Float, // -1.0 .. +1.0
  onValueChange: (Float) -> Unit,
  leftAccent: Color,
  rightAccent: Color,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  val currentCallback = rememberUpdatedState(onValueChange)
  val norm = ((value + 1f) * 0.5f).coerceIn(0f, 1f)

  Box(
    modifier =
      modifier
        .testTag(testTag)
        .pointerInput(Unit) {
          detectTapGestures(onDoubleTap = { currentCallback.value(0f) })
        }
        .pointerInput(Unit) {
          detectHorizontalDragGestures(
            onDragStart = { offset ->
              val frac = (offset.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
              currentCallback.value(frac * 2f - 1f)
            },
            onHorizontalDrag = { change, _ ->
              change.consume()
              val frac = (change.position.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
              currentCallback.value(frac * 2f - 1f)
            },
          )
        }
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val padX = 10.dp.toPx()
      val travelW = (size.width - padX * 2f).coerceAtLeast(1f)
      val midY = size.height / 2f

      // Tick marks above and below track.
      val ticks = 9
      for (i in 0 until ticks) {
        val x = padX + (i.toFloat() / (ticks - 1)) * travelW
        val isCenter = i == ticks / 2
        val len = if (isCenter) 7.dp.toPx() else 4.dp.toPx()
        val col = if (isCenter) ChromeLight.copy(alpha = 0.7f) else HairlineBorder
        drawLine(col, Offset(x, midY - 6.dp.toPx() - len), Offset(x, midY - 6.dp.toPx()), 1.dp.toPx())
        drawLine(col, Offset(x, midY + 6.dp.toPx()), Offset(x, midY + 6.dp.toPx() + len), 1.dp.toPx())
      }

      // Track slot with cyan-to-amber guide.
      drawRoundRect(
        color = ControlWell,
        topLeft = Offset(padX - 2.dp.toPx(), midY - 3.dp.toPx()),
        size = Size(travelW + 4.dp.toPx(), 6.dp.toPx()),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      drawLine(
        brush = Brush.horizontalGradient(listOf(leftAccent.copy(alpha = 0.65f), HairlineSubtle, rightAccent.copy(alpha = 0.65f))),
        start = Offset(padX, midY),
        end = Offset(padX + travelW, midY),
        strokeWidth = 2.dp.toPx(),
      )

      // Cap.
      val capX = padX + norm * travelW
      val capW = 14.dp.toPx()
      val capH = (size.height - 2.dp.toPx()).coerceAtMost(26.dp.toPx())
      drawRoundRect(
        color = Color(0xFF06070A),
        topLeft = Offset(capX - capW / 2f, midY - capH / 2f + 1.5.dp.toPx()),
        size = Size(capW, capH),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      drawRoundRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF424B5B), Color(0xFF1F2530), Color(0xFF333B48))),
        topLeft = Offset(capX - capW / 2f, midY - capH / 2f),
        size = Size(capW, capH),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      drawRoundRect(
        color = ChromeDark,
        topLeft = Offset(capX - capW / 2f, midY - capH / 2f),
        size = Size(capW, capH),
        cornerRadius = CornerRadius(3.dp.toPx()),
        style = Stroke(width = 0.8.dp.toPx()),
      )
      drawLine(
        color = ChromeLight,
        start = Offset(capX, midY - capH * 0.36f),
        end = Offset(capX, midY + capH * 0.36f),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
      )
    }
  }
}

/**
 * Vertical segmented dual LED VU meter (green bottom -> yellow mid -> red peak)
 * driven by atomic Oboe RMS + Peak-Hold levels.
 */
@Composable
fun VerticalLedVuMeter(
  peakL: Float,
  peakR: Float,
  modifier: Modifier = Modifier,
  rmsL: Float = peakL,
  rmsR: Float = peakR,
  segments: Int = 18,
) {
  Canvas(
    modifier = modifier.fillMaxHeight()
  ) {
    val gapY = 1.6.dp.toPx()
    val gapX = 2.dp.toPx()
    val segH = ((size.height - gapY * (segments - 1)) / segments).coerceAtLeast(1f)
    val colW = ((size.width - gapX) / 2f).coerceAtLeast(1f)

    // Recessed bezel channel.
    drawRoundRect(
      color = Color(0xFF07090D),
      topLeft = Offset(-1.dp.toPx(), -1.dp.toPx()),
      size = Size(size.width + 2.dp.toPx(), size.height + 2.dp.toPx()),
      cornerRadius = CornerRadius(2.dp.toPx()),
    )

    fun drawCol(rms: Float, peakHold: Float, x: Float) {
      val clampedRms = (rms * 1.35f).coerceIn(0f, 1.15f)
      val clampedHold = peakHold.coerceIn(0f, 1.15f)
      val holdIndex =
        if (clampedHold > 0.04f) {
          ((clampedHold / 1.05f) * segments).toInt().coerceIn(0, segments - 1)
        } else {
          -1
        }
      for (i in 0 until segments) {
        val threshold = (i + 1).toFloat() / segments.toFloat()
        val isBodyLit = clampedRms >= threshold * 0.88f
        val isPeakCap = i == holdIndex
        val base =
          when {
            threshold > 0.85f -> MeterClipRed
            threshold > 0.62f -> MeterYellow
            else -> MeterGreen
          }
        val color =
          when {
            isPeakCap -> base
            isBodyLit -> base.copy(alpha = 0.92f)
            else -> Color(0xFF1A202A)
          }
        val y = size.height - (i + 1) * segH - i * gapY
        drawRoundRect(
          color = color,
          topLeft = Offset(x, y),
          size = Size(colW, segH),
          cornerRadius = CornerRadius(1.dp.toPx()),
        )
      }
    }

    drawCol(rmsL, peakL, 0f)
    drawCol(rmsR, peakR, colW + gapX)
  }
}

/**
 * Compact label above a mixer knob.
 */
@Composable
fun KnobColumn(
  label: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  defaultValue: Float,
  accentColor: Color,
  testTag: String,
  knobSize: Dp = 28.dp,
  bipolar: Boolean = false,
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(1.dp),
  ) {
    RotaryKnob(
      value = value,
      valueRange = valueRange,
      onValueChange = onValueChange,
      defaultValue = defaultValue,
      accentColor = accentColor,
      size = knobSize,
      bipolar = bipolar,
      testTag = testTag,
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, lineHeight = 9.sp, letterSpacing = 0.4.sp),
      color = TextMuted,
      maxLines = 1,
      overflow = TextOverflow.Clip,
    )
  }
}
