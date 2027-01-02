package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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

private val KNOB_DOT_ANGLES_RAD = DoubleArray(9) { i -> (135f + (i / 8f) * 270f) * (PI / 180.0) }
private val KNOB_DOT_COS = FloatArray(9) { i -> cos(KNOB_DOT_ANGLES_RAD[i]).toFloat() }
private val KNOB_DOT_SIN = FloatArray(9) { i -> sin(KNOB_DOT_ANGLES_RAD[i]).toFloat() }
private val KNURL_COS = FloatArray(16) { k -> cos((k.toDouble() / 16.0) * 2.0 * PI).toFloat() }
private val KNURL_SIN = FloatArray(16) { k -> sin((k.toDouble() / 16.0) * 2.0 * PI).toFloat() }

/**
 * Cached procedural brushed dark-metal surface with subtle horizontal machined striations.
 * Batches all striations into 2 cached Paths (zero per-frame allocations, minimal draw calls).
 */
fun Modifier.brushedMetalSurface(
  topColor: Color = Color(0xFF171C24),
  midColor: Color = Color(0xFF10141B),
  bottomColor: Color = Color(0xFF151A22),
  sheenAlpha: Float = 0.028f,
): Modifier =
  this.drawWithCache {
    val bgBrush = Brush.verticalGradient(listOf(topColor, midColor, bottomColor))
    val stepPx = 6.dp.toPx().coerceAtLeast(3f)
    val majorPath = Path()
    val minorPath = Path()
    var y = 0f
    var idx = 0
    while (y < size.height) {
      val target = if (idx % 3 == 0) majorPath else minorPath
      target.moveTo(0f, y)
      target.lineTo(size.width, y)
      y += stepPx
      idx++
    }
    val majorColor = Color.White.copy(alpha = sheenAlpha)
    val minorColor = Color.White.copy(alpha = sheenAlpha * 0.45f)
    val lineStroke = Stroke(width = 0.65f)
    onDrawBehind {
      drawRect(brush = bgBrush)
      drawPath(path = majorPath, color = majorColor, style = lineStroke)
      drawPath(path = minorPath, color = minorColor, style = lineStroke)
      // Subtle top rim highlight & bottom bevel shadow.
      drawLine(
        color = Color.White.copy(alpha = 0.11f),
        start = Offset(0f, 0.7f),
        end = Offset(size.width, 0.7f),
        strokeWidth = 1.2f,
      )
      drawLine(
        color = Color.Black.copy(alpha = 0.45f),
        start = Offset(0f, size.height - 0.7f),
        end = Offset(size.width, size.height - 0.7f),
        strokeWidth = 1.4f,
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
  interactive: Boolean = true,
) {
  val currentValue = rememberUpdatedState(value)
  val currentCallback = rememberUpdatedState(onValueChange)
  val currentDefault = rememberUpdatedState(defaultValue)
  var isDragging by remember { mutableStateOf(false) }
  val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
  val norm = ((value - valueRange.start) / span).coerceIn(0f, 1f)

  val dragModifier =
    if (interactive) {
      Modifier.pointerInput(valueRange) {
        var lastTapMs = 0L
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false)
          down.consume()
          val downTime = System.currentTimeMillis()
          var lastY = down.position.y
          var movedTotal = 0f
          isDragging = true
          try {
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == down.id } ?: break
              if (!change.pressed) {
                change.consume()
                if (movedTotal < 10f) {
                  if (downTime - lastTapMs <= 280L) {
                    currentCallback.value(currentDefault.value)
                    lastTapMs = 0L
                  } else {
                    lastTapMs = downTime
                  }
                } else {
                  lastTapMs = 0L
                }
                break
              }
              val dy = change.position.y - lastY
              if (kotlin.math.abs(dy) > 0.01f) {
                lastY = change.position.y
                movedTotal += kotlin.math.abs(dy)
                change.consume()
                val sensitivity = span / 115f
                val next = (currentValue.value - dy * sensitivity)
                  .coerceIn(valueRange.start, valueRange.endInclusive)
                currentCallback.value(next)
              }
            }
          } finally {
            isDragging = false
          }
        }
      }
    } else {
      Modifier
    }

  Box(
    modifier =
      modifier
        .size(size)
        .testTag(testTag)
        .then(dragModifier),
    contentAlignment = Alignment.Center,
  ) {
    val domeColors = remember { listOf(Color(0xFF4A5568), Color(0xFF1F2530), Color(0xFF0D1117)) }
    val bevelColors = remember { listOf(Color.White.copy(alpha = 0.24f), Color.Transparent) }
    val activeGlowStroke = remember(accentColor, isDragging) { accentColor.copy(alpha = if (isDragging) 0.52f else 0.28f) }

    Box(
      modifier =
        Modifier.fillMaxSize().drawWithCache {
          val radius = this.size.minDimension / 2f
          val center = Offset(this.size.width / 2f, this.size.height / 2f)
          val arcRadius = radius - 2.dp.toPx()
          val capRadius = radius * 0.72f
          val domeBrush =
            Brush.radialGradient(
              colors = domeColors,
              center = Offset(center.x - capRadius * 0.28f, center.y - capRadius * 0.32f),
              radius = capRadius * 1.35f,
            )
          val bevelBrush = Brush.verticalGradient(bevelColors)
          val startAngle = 135f
          val sweepTotal = 270f
          val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
          val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

          onDrawBehind {
            // Background arc groove.
            drawArc(
              color = HairlineBorder,
              startAngle = startAngle,
              sweepAngle = sweepTotal,
              useCenter = false,
              topLeft = arcTopLeft,
              size = arcSize,
              style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )

            // Subtle radial scale dots around knob collar.
            val dotRadius = arcRadius + 0.6.dp.toPx()
            for (i in 0..8) {
              val isCenter = i == 4
              drawCircle(
                color = if (isCenter) ChromeLight.copy(alpha = 0.78f) else HairlineBorder.copy(alpha = 0.9f),
                radius = if (isCenter) 1.2.dp.toPx() else 0.7.dp.toPx(),
                center = Offset(
                  center.x + dotRadius * KNOB_DOT_COS[i],
                  center.y + dotRadius * KNOB_DOT_SIN[i],
                ),
              )
            }

            // Active glowing arc (brighter bloom while dragging).
            val arcStart = if (bipolar) 270f else startAngle
            val arcSweep = if (bipolar) (norm - 0.5f) * sweepTotal else norm * sweepTotal
            if (kotlin.math.abs(arcSweep) > 1f) {
              drawArc(
                color = activeGlowStroke,
                startAngle = arcStart,
                sweepAngle = arcSweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = if (isDragging) 5.dp.toPx() else 4.2.dp.toPx(), cap = StrokeCap.Round),
              )
              drawArc(
                color = accentColor,
                startAngle = arcStart,
                sweepAngle = arcSweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
              )
            }

            // Cast drop shadow behind knob skirt.
            drawCircle(
              color = Color.Black.copy(alpha = 0.68f),
              radius = capRadius + 1.8.dp.toPx(),
              center = Offset(center.x, center.y + 1.4.dp.toPx()),
            )
            // Outer knurled skirt ring (16 machined flutes).
            drawCircle(
              color = Color(0xFF0B0E14),
              radius = capRadius + 1.dp.toPx(),
              center = center,
            )
            val rIn = capRadius - 0.8.dp.toPx()
            val rOut = capRadius + 0.7.dp.toPx()
            for (k in 0 until 16) {
              val ca = KNURL_COS[k]
              val sa = KNURL_SIN[k]
              drawLine(
                color = Color(0xFF3E4756).copy(alpha = 0.65f),
                start = Offset(center.x + rIn * ca, center.y + rIn * sa),
                end = Offset(center.x + rOut * ca, center.y + rOut * sa),
                strokeWidth = 0.9.dp.toPx(),
              )
            }

            // Machined anodized knob dome with cached top-left studio specular sheen.
            drawCircle(brush = domeBrush, radius = capRadius * 0.90f, center = center)
            drawCircle(
              brush = bevelBrush,
              radius = capRadius * 0.88f,
              center = center,
              style = Stroke(width = 0.7.dp.toPx()),
            )

            // Crisp illuminated pointer line.
            val angleDeg = startAngle + norm * sweepTotal
            val rad = angleDeg * (PI / 180.0)
            val cr = cos(rad).toFloat()
            val sr = sin(rad).toFloat()
            val atDefault = kotlin.math.abs(value - defaultValue) < span * 0.02f
            drawLine(
              color = if (isDragging || !atDefault) accentColor else ChromeLight,
              start = Offset(center.x + capRadius * 0.28f * cr, center.y + capRadius * 0.28f * sr),
              end = Offset(center.x + capRadius * 0.88f * cr, center.y + capRadius * 0.88f * sr),
              strokeWidth = 2.dp.toPx(),
              cap = StrokeCap.Round,
            )
          }
        }
    )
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
  val currentDefault = rememberUpdatedState(defaultValue)
  var isDragging by remember { mutableStateOf(false) }
  val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
  val norm = ((value - valueRange.start) / span).coerceIn(0f, 1f)
  val visualFrac = if (invert) norm else (1f - norm)

  Box(
    modifier =
      modifier
        .testTag(testTag)
        .pointerInput(valueRange, invert) {
          var lastTapMs = 0L
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val h = size.height.coerceAtLeast(1).toFloat()
            val now = System.currentTimeMillis()
            val isDoubleTap = now - lastTapMs <= 280L
            lastTapMs = if (isDoubleTap) 0L else now
            isDragging = true
            fun emitAtY(y: Float) {
              val frac = (y / h).coerceIn(0f, 1f)
              val nextNorm = if (invert) frac else (1f - frac)
              currentCallback.value(valueRange.start + nextNorm * span)
            }
            if (isDoubleTap) {
              currentCallback.value(currentDefault.value)
            } else {
              emitAtY(down.position.y)
            }
            var moved = false
            try {
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                  change.consume()
                  if (moved) lastTapMs = 0L
                  break
                }
                if (kotlin.math.abs(change.position.y - down.position.y) > 4f) moved = true
                change.consume()
                emitAtY(change.position.y)
              }
            } finally {
              isDragging = false
            }
          }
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

      // Recessed milled metal slot track.
      drawRoundRect(
        color = Color(0xFF040608),
        topLeft = Offset(midX - 3.dp.toPx(), padY - 2.dp.toPx()),
        size = Size(6.dp.toPx(), travelH + 4.dp.toPx()),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      drawRoundRect(
        color = HairlineSubtle,
        topLeft = Offset(midX - 3.dp.toPx(), padY - 2.dp.toPx()),
        size = Size(6.dp.toPx(), travelH + 4.dp.toPx()),
        cornerRadius = CornerRadius(3.dp.toPx()),
        style = Stroke(width = 0.6.dp.toPx()),
      )

      // Active LED glow strip from bottom (or center) up to cap.
      val capY = padY + visualFrac * travelH
      if (!invert) {
        drawLine(
          color = accentColor.copy(alpha = 0.28f),
          start = Offset(midX, padY + travelH),
          end = Offset(midX, capY),
          strokeWidth = 4.2.dp.toPx(),
          cap = StrokeCap.Round,
        )
        drawLine(
          color = accentColor.copy(alpha = 0.9f),
          start = Offset(midX, padY + travelH),
          end = Offset(midX, capY),
          strokeWidth = 1.6.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }

      // Beveled metallic fader cap with drop shadow and machined grip lines.
      val capW = size.width.coerceAtMost(29.dp.toPx())
      val capH = 15.dp.toPx()
      drawRoundRect(
        color = Color.Black.copy(alpha = 0.72f),
        topLeft = Offset(midX - capW / 2f, capY - capH / 2f + 2.dp.toPx()),
        size = Size(capW, capH),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      drawRoundRect(
        brush =
          Brush.verticalGradient(
            colors = listOf(Color(0xFF4F5A6B), Color(0xFF232A35), Color(0xFF141820), Color(0xFF394252))
          ),
        topLeft = Offset(midX - capW / 2f, capY - capH / 2f),
        size = Size(capW, capH),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      // Top & bottom subtle machined grip ridges on cap.
      drawLine(
        color = Color.White.copy(alpha = 0.14f),
        start = Offset(midX - capW * 0.34f, capY - capH * 0.26f),
        end = Offset(midX + capW * 0.34f, capY - capH * 0.26f),
        strokeWidth = 0.8.dp.toPx(),
      )
      drawLine(
        color = Color.White.copy(alpha = 0.14f),
        start = Offset(midX - capW * 0.34f, capY + capH * 0.26f),
        end = Offset(midX + capW * 0.34f, capY + capH * 0.26f),
        strokeWidth = 0.8.dp.toPx(),
      )
      drawRoundRect(
        color = ChromeDark.copy(alpha = 0.9f),
        topLeft = Offset(midX - capW / 2f, capY - capH / 2f),
        size = Size(capW, capH),
        cornerRadius = CornerRadius(3.dp.toPx()),
        style = Stroke(width = 0.75.dp.toPx()),
      )
      // Glowing recessed center line on fader cap.
      drawLine(
        color = accentColor.copy(alpha = 0.38f),
        start = Offset(midX - capW * 0.40f, capY),
        end = Offset(midX + capW * 0.40f, capY),
        strokeWidth = 3.8.dp.toPx(),
        cap = StrokeCap.Round,
      )
      drawLine(
        color = Color.White.copy(alpha = 0.92f),
        start = Offset(midX - capW * 0.38f, capY),
        end = Offset(midX + capW * 0.38f, capY),
        strokeWidth = 1.6.dp.toPx(),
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
  var isDragging by remember { mutableStateOf(false) }

  Box(
    modifier =
      modifier
        .testTag(testTag)
        .pointerInput(Unit) {
          var lastTapMs = 0L
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val w = size.width.coerceAtLeast(1).toFloat()
            val now = System.currentTimeMillis()
            val isDoubleTap = now - lastTapMs <= 280L
            lastTapMs = if (isDoubleTap) 0L else now
            isDragging = true
            fun emitAtX(x: Float) {
              val frac = (x / w).coerceIn(0f, 1f)
              currentCallback.value(frac * 2f - 1f)
            }
            if (isDoubleTap) {
              currentCallback.value(0f)
            } else {
              emitAtX(down.position.x)
            }
            var moved = false
            try {
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                  change.consume()
                  if (moved) lastTapMs = 0L
                  break
                }
                if (kotlin.math.abs(change.position.x - down.position.x) > 4f) moved = true
                change.consume()
                emitAtX(change.position.x)
              }
            } finally {
              isDragging = false
            }
          }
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

      // Track slot with cyan-to-amber glowing guide.
      drawRoundRect(
        color = Color(0xFF040608),
        topLeft = Offset(padX - 2.dp.toPx(), midY - 3.dp.toPx()),
        size = Size(travelW + 4.dp.toPx(), 6.dp.toPx()),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      drawLine(
        brush = Brush.horizontalGradient(listOf(leftAccent.copy(alpha = 0.85f), HairlineSubtle, rightAccent.copy(alpha = 0.85f))),
        start = Offset(padX, midY),
        end = Offset(padX + travelW, midY),
        strokeWidth = 2.2.dp.toPx(),
        cap = StrokeCap.Round,
      )

      // Machined crossfader cap with glow hairline.
      val capX = padX + norm * travelW
      val capW = 15.dp.toPx()
      val capH = (size.height - 2.dp.toPx()).coerceAtMost(26.dp.toPx())
      drawRoundRect(
        color = Color.Black.copy(alpha = 0.72f),
        topLeft = Offset(capX - capW / 2f, midY - capH / 2f + 1.8.dp.toPx()),
        size = Size(capW, capH),
        cornerRadius = CornerRadius(3.dp.toPx()),
      )
      drawRoundRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF4F5A6B), Color(0xFF1F2530), Color(0xFF141820), Color(0xFF3A4354))),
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
        color = Color.White.copy(alpha = 0.32f),
        start = Offset(capX, midY - capH * 0.36f),
        end = Offset(capX, midY + capH * 0.36f),
        strokeWidth = 3.4.dp.toPx(),
        cap = StrokeCap.Round,
      )
      drawLine(
        color = Color.White,
        start = Offset(capX, midY - capH * 0.36f),
        end = Offset(capX, midY + capH * 0.36f),
        strokeWidth = 1.6.dp.toPx(),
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

    // Recessed bezel channel with fine metallic frame.
    drawRoundRect(
      color = Color(0xFF05070A),
      topLeft = Offset(-1.5.dp.toPx(), -1.5.dp.toPx()),
      size = Size(size.width + 3.dp.toPx(), size.height + 3.dp.toPx()),
      cornerRadius = CornerRadius(2.5.dp.toPx()),
    )
    drawRoundRect(
      color = HairlineBorder.copy(alpha = 0.7f),
      topLeft = Offset(-1.5.dp.toPx(), -1.5.dp.toPx()),
      size = Size(size.width + 3.dp.toPx(), size.height + 3.dp.toPx()),
      cornerRadius = CornerRadius(2.5.dp.toPx()),
      style = Stroke(width = 0.7.dp.toPx()),
    )

    fun drawCol(rms: Float, peakHold: Float, x: Float) {
      val clampedRms = (rms * 1.42f).coerceIn(0f, 1.15f)
      val clampedHold = peakHold.coerceIn(0f, 1.15f)
      val holdIndex =
        if (clampedHold > 0.04f) {
          ((clampedHold / 1.05f) * segments).toInt().coerceIn(0, segments - 1)
        } else {
          -1
        }
      for (i in 0 until segments) {
        val threshold = (i + 1).toFloat() / segments.toFloat()
        val isBodyLit = clampedRms >= threshold * 0.86f
        val isPeakCap = i == holdIndex
        val base =
          when {
            threshold > 0.86f -> MeterClipRed
            threshold > 0.60f -> MeterYellow
            else -> MeterGreen
          }
        val y = size.height - (i + 1) * segH - i * gapY
        if (isBodyLit || isPeakCap) {
          // Soft LED glow bloom behind active bar.
          drawRoundRect(
            color = base.copy(alpha = 0.28f),
            topLeft = Offset(x - 0.8.dp.toPx(), y - 0.4.dp.toPx()),
            size = Size(colW + 1.6.dp.toPx(), segH + 0.8.dp.toPx()),
            cornerRadius = CornerRadius(1.4.dp.toPx()),
          )
        }
        drawRoundRect(
          color = when {
            isPeakCap -> Color.White.copy(alpha = 0.9f)
            isBodyLit -> base
            else -> Color(0xFF161C26)
          },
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
  modifier: Modifier = Modifier,
) {
  val currentValue = rememberUpdatedState(value)
  val currentCallback = rememberUpdatedState(onValueChange)
  val currentDefault = rememberUpdatedState(defaultValue)
  val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .pointerInput(valueRange) {
          var lastTapMs = 0L
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val downTime = System.currentTimeMillis()
            var lastY = down.position.y
            var movedTotal = 0f
            try {
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                  change.consume()
                  if (movedTotal < 10f) {
                    if (downTime - lastTapMs <= 280L) {
                      currentCallback.value(currentDefault.value)
                      lastTapMs = 0L
                    } else {
                      lastTapMs = downTime
                    }
                  } else {
                    lastTapMs = 0L
                  }
                  break
                }
                val dy = change.position.y - lastY
                if (kotlin.math.abs(dy) > 0.01f) {
                  lastY = change.position.y
                  movedTotal += kotlin.math.abs(dy)
                  change.consume()
                  val sensitivity = span / 115f
                  val next = (currentValue.value - dy * sensitivity)
                    .coerceIn(valueRange.start, valueRange.endInclusive)
                  currentCallback.value(next)
                }
              }
            } finally {
              // No extra state needed.
            }
          }
        },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    RotaryKnob(
      value = value,
      valueRange = valueRange,
      onValueChange = onValueChange,
      defaultValue = defaultValue,
      accentColor = accentColor,
      size = knobSize,
      bipolar = bipolar,
      interactive = false,
      testTag = testTag,
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.8.sp, lineHeight = 8.sp, letterSpacing = 0.35.sp),
      color = TextMuted,
      maxLines = 1,
      overflow = TextOverflow.Clip,
    )
  }
}
