package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.DeckUiState
import com.example.ui.theme.ChromeDark
import com.example.ui.theme.ChromeLight
import com.example.ui.theme.ControlWell
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedurally drawn grooved vinyl turntable platter with:
 * - Outer glowing LED progress arc
 * - Spinning Technics-style strobe rim dots
 * - Concentric dark vinyl grooves & rotating anisotropic highlight sheen
 * - Center track label (Title, BPM, Key, live timecode / remaining time)
 * - Pivoting metallic S-tonearm tracking song progress
 * - Direct touch angular drag to scratch/scrub playback
 */
@Composable
fun TurntablePlatter(
  state: DeckUiState,
  accentColor: Color,
  onScratchStart: () -> Unit,
  onScratchRotateDegrees: (Float) -> Unit,
  onScratchEnd: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  val currentStart = rememberUpdatedState(onScratchStart)
  val currentRotate = rememberUpdatedState(onScratchRotateDegrees)
  val currentEnd = rememberUpdatedState(onScratchEnd)
  val isLoaded = rememberUpdatedState(state.isLoaded)

  Box(
    modifier =
      modifier
        .aspectRatio(1f)
        .testTag(testTag)
        .pointerInput(Unit) {
          var prevAngleRad = 0.0
          detectDragGestures(
            onDragStart = { offset ->
              if (!isLoaded.value) return@detectDragGestures
              val cx = size.width / 2f
              val cy = size.height / 2f
              prevAngleRad = atan2((offset.y - cy).toDouble(), (offset.x - cx).toDouble())
              currentStart.value()
            },
            onDrag = { change, _ ->
              if (!isLoaded.value) return@detectDragGestures
              change.consume()
              val cx = size.width / 2f
              val cy = size.height / 2f
              val curAngleRad = atan2((change.position.y - cy).toDouble(), (change.position.x - cx).toDouble())
              var delta = curAngleRad - prevAngleRad
              if (delta > PI) delta -= 2.0 * PI
              if (delta < -PI) delta += 2.0 * PI
              prevAngleRad = curAngleRad
              currentRotate.value((delta * 180.0 / PI).toFloat())
            },
            onDragEnd = {
              if (!isLoaded.value) return@detectDragGestures
              currentEnd.value()
            },
            onDragCancel = {
              if (!isLoaded.value) return@detectDragGestures
              currentEnd.value()
            },
          )
        },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val cx = size.width / 2f
      val cy = size.height / 2f
      val center = Offset(cx, cy)
      val outerR = size.minDimension * 0.485f

      // Lush multi-layer outer neon ambient halo (matching reference bloom).
      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                accentColor.copy(alpha = if (state.isPlaying) 0.44f else 0.24f),
                accentColor.copy(alpha = if (state.isPlaying) 0.16f else 0.08f),
                accentColor.copy(alpha = 0.02f),
                Color.Transparent,
              ),
            center = center,
            radius = outerR * 1.18f,
          ),
        radius = outerR * 1.12f,
        center = center,
      )

      // Dark anodized recessed platter well.
      drawCircle(color = Color(0xFF06080B), radius = outerR, center = center)

      // Multi-layer glowing LED progress ring around platter perimeter.
      val ledR = outerR * 0.958f
      drawCircle(
        color = accentColor.copy(alpha = 0.20f),
        radius = ledR,
        center = center,
        style = Stroke(width = 4.6.dp.toPx()),
      )
      drawCircle(
        color = accentColor.copy(alpha = 0.42f),
        radius = ledR,
        center = center,
        style = Stroke(width = 1.6.dp.toPx()),
      )
      val sweep = (state.progressFraction.coerceIn(0f, 1f)) * 360f
      // Outer soft glow on active progress arc.
      drawArc(
        color = accentColor.copy(alpha = 0.42f),
        startAngle = -90f,
        sweepAngle = if (state.isLoaded) sweep else 360f,
        useCenter = false,
        topLeft = Offset(cx - ledR, cy - ledR),
        size = Size(ledR * 2f, ledR * 2f),
        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
      )
      drawArc(
        color = accentColor,
        startAngle = -90f,
        sweepAngle = if (state.isLoaded) sweep else 360f,
        useCenter = false,
        topLeft = Offset(cx - ledR, cy - ledR),
        size = Size(ledR * 2f, ledR * 2f),
        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
      )
      drawArc(
        color = Color.White.copy(alpha = 0.72f),
        startAngle = -90f,
        sweepAngle = if (state.isLoaded) sweep else 360f,
        useCenter = false,
        topLeft = Offset(cx - ledR, cy - ledR),
        size = Size(ledR * 2f, ledR * 2f),
        style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round),
      )

      // Spinning platter body (machined strobe rim teeth + grooved vinyl + studio sheen).
      val strobeR = outerR * 0.892f
      val vinylR = outerR * 0.835f
      val labelR = outerR * 0.415f
      rotate(degrees = state.platterAngleDeg, pivot = center) {
        // Brushed aluminum strobe bezel rim.
        drawCircle(
          brush =
            Brush.radialGradient(
              colors = listOf(Color(0xFF14181F), Color(0xFF3E4757), Color(0xFF1A2029), Color(0xFF0A0D12)),
              center = center,
              radius = strobeR + 3.5.dp.toPx(),
            ),
          radius = strobeR + 3.dp.toPx(),
          center = center,
        )

        // Technics SL-1200 style machined strobe rim bars (double staggered band).
        val toothCount = 72
        for (i in 0 until toothCount) {
          val a = (i.toDouble() / toothCount.toDouble()) * 2.0 * PI
          val cosA = cos(a).toFloat()
          val sinA = sin(a).toFloat()
          val isMajor = i % 3 == 0
          val r0 = strobeR - if (isMajor) 2.3.dp.toPx() else 1.4.dp.toPx()
          val r1 = strobeR + if (isMajor) 2.dp.toPx() else 1.1.dp.toPx()
          drawLine(
            color = if (isMajor) ChromeLight.copy(alpha = 0.82f) else ChromeDark.copy(alpha = 0.60f),
            start = Offset(cx + r0 * cosA, cy + r0 * sinA),
            end = Offset(cx + r1 * cosA, cy + r1 * sinA),
            strokeWidth = if (isMajor) 1.6.dp.toPx() else 0.95.dp.toPx(),
            cap = StrokeCap.Round,
          )
        }

        // Deep matte obsidian vinyl record base.
        drawCircle(color = Color(0xFF080A0E), radius = vinylR, center = center)

        // Rotating dual-axis anisotropic studio light reflection sheen.
        drawCircle(
          brush =
            Brush.sweepGradient(
              colorStops =
                arrayOf(
                  0.00f to Color.Transparent,
                  0.08f to Color.White.copy(alpha = 0.19f),
                  0.14f to Color.White.copy(alpha = 0.06f),
                  0.21f to Color.Transparent,
                  0.46f to Color.Transparent,
                  0.56f to Color.White.copy(alpha = 0.17f),
                  0.63f to Color.White.copy(alpha = 0.05f),
                  0.70f to Color.Transparent,
                  0.83f to accentColor.copy(alpha = 0.06f),
                  0.90f to Color.Transparent,
                  1.00f to Color.Transparent,
                ),
              center = center,
            ),
          radius = vinylR,
          center = center,
        )

        // Dense concentric vinyl micro-grooves (34 crisp tracks).
        val grooveCount = 34
        for (g in 1..grooveCount) {
          val gr = labelR + ((vinylR - labelR) * (g.toFloat() / grooveCount.toFloat()))
          val alpha =
            when {
              g % 11 == 0 -> 0.11f
              g % 4 == 0 -> 0.062f
              else -> 0.026f
            }
          drawCircle(
            color = Color.White.copy(alpha = alpha),
            radius = gr,
            center = center,
            style = Stroke(width = 0.55.dp.toPx()),
          )
        }

        // High-visibility luminous rotation marker tick on vinyl lip.
        drawLine(
          color = accentColor,
          start = Offset(cx, cy - vinylR * 0.87f),
          end = Offset(cx, cy - vinylR * 0.99f),
          strokeWidth = 2.2.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }

      // Label collar rim + subtle inner track progress arc.
      drawCircle(color = Color(0xFF07090D), radius = labelR + 2.2.dp.toPx(), center = center)
      drawCircle(
        color = accentColor.copy(alpha = 0.25f),
        radius = labelR + 0.4.dp.toPx(),
        center = center,
        style = Stroke(width = 1.6.dp.toPx()),
      )
      if (state.isLoaded) {
        drawArc(
          color = accentColor.copy(alpha = 0.92f),
          startAngle = -90f,
          sweepAngle = sweep,
          useCenter = false,
          topLeft = Offset(cx - labelR, cy - labelR),
          size = Size(labelR * 2f, labelR * 2f),
          style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
        )
      }

      // Articulated brushed-chrome S-tonearm (gimbal yoke, knurled counterweight, headshell & stylus).
      val pivot = Offset(cx + outerR * 0.88f, cy - outerR * 0.67f)
      val armAngleDeg = -8f + state.progressFraction.coerceIn(0f, 1f) * 24f

      // Heavy cast pivot plinth & machined aluminum gimbal ring.
      drawCircle(color = Color.Black.copy(alpha = 0.72f), radius = outerR * 0.155f, center = Offset(pivot.x, pivot.y + 2.dp.toPx()))
      drawCircle(
        brush = Brush.radialGradient(listOf(Color(0xFF4F596A), Color(0xFF202631), Color(0xFF0C0F14)), pivot, outerR * 0.145f),
        radius = outerR * 0.145f,
        center = pivot,
      )
      drawCircle(
        color = ChromeLight.copy(alpha = 0.45f),
        radius = outerR * 0.132f,
        center = pivot,
        style = Stroke(width = 0.9.dp.toPx()),
      )
      drawCircle(color = Color(0xFF141820), radius = outerR * 0.088f, center = pivot)
      drawCircle(
        brush = Brush.radialGradient(listOf(ChromeLight, Color(0xFF3E4654), Color(0xFF171B22)), pivot, outerR * 0.055f),
        radius = outerR * 0.055f,
        center = pivot,
      )

      rotate(degrees = armAngleDeg, pivot = pivot) {
        // Knurled metallic counterweight barrel behind pivot.
        val cwStart = Offset(pivot.x + outerR * 0.02f, pivot.y - outerR * 0.06f)
        val cwEnd = Offset(pivot.x + outerR * 0.075f, pivot.y - outerR * 0.22f)
        drawLine(
          color = Color.Black.copy(alpha = 0.65f),
          start = Offset(cwStart.x, cwStart.y + 2.dp.toPx()),
          end = Offset(cwEnd.x, cwEnd.y + 2.dp.toPx()),
          strokeWidth = 7.dp.toPx(),
          cap = StrokeCap.Round,
        )
        drawLine(
          brush = Brush.linearGradient(listOf(Color(0xFF6B778C), Color(0xFF232A36), Color(0xFF566175))),
          start = cwStart,
          end = cwEnd,
          strokeWidth = 6.4.dp.toPx(),
          cap = StrokeCap.Butt,
        )
        drawLine(
          color = ChromeLight.copy(alpha = 0.65f),
          start = Offset(pivot.x + outerR * 0.058f, pivot.y - outerR * 0.17f),
          end = Offset(pivot.x + outerR * 0.068f, pivot.y - outerR * 0.20f),
          strokeWidth = 6.6.dp.toPx(),
          cap = StrokeCap.Butt,
        )

        // S-curved chrome tonearm tube with drop shadow + crisp specular highlight core.
        val armPath =
          Path().apply {
            moveTo(pivot.x, pivot.y)
            cubicTo(
              pivot.x - outerR * 0.04f, pivot.y + outerR * 0.36f,
              pivot.x - outerR * 0.27f, pivot.y + outerR * 0.72f,
              pivot.x - outerR * 0.40f, pivot.y + outerR * 1.12f,
            )
          }
        drawPath(
          path = armPath,
          color = Color.Black.copy(alpha = 0.68f),
          style = Stroke(width = 5.4.dp.toPx(), cap = StrokeCap.Round),
        )
        drawPath(
          path = armPath,
          brush = Brush.linearGradient(listOf(Color(0xFFD5DCE8), Color(0xFF495261), Color(0xFFBCC6D6))),
          style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
        )
        drawPath(
          path = armPath,
          color = Color.White.copy(alpha = 0.62f),
          style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round),
        )

        // Detailed angled headshell + glowing stylus indicator LED.
        val tip = Offset(pivot.x - outerR * 0.40f, pivot.y + outerR * 1.12f)
        val hsEnd = Offset(tip.x - outerR * 0.095f, tip.y + outerR * 0.165f)
        drawLine(
          color = Color.Black.copy(alpha = 0.75f),
          start = Offset(tip.x, tip.y + 1.5.dp.toPx()),
          end = Offset(hsEnd.x, hsEnd.y + 1.5.dp.toPx()),
          strokeWidth = 7.dp.toPx(),
          cap = StrokeCap.Round,
        )
        drawLine(
          brush = Brush.linearGradient(listOf(Color(0xFF3E4656), Color(0xFF151921))),
          start = tip,
          end = hsEnd,
          strokeWidth = 6.4.dp.toPx(),
          cap = StrokeCap.Round,
        )
        // Soft stylus LED glow.
        drawCircle(
          color = accentColor.copy(alpha = 0.45f),
          radius = 3.8.dp.toPx(),
          center = hsEnd,
        )
        drawCircle(
          color = accentColor,
          radius = 1.8.dp.toPx(),
          center = hsEnd,
        )
      }
    }

    // Center label info overlay inside the vinyl disc.
    Box(
      modifier =
        Modifier.fillMaxSize(0.39f)
          .clip(CircleShape)
          .background(
            Brush.radialGradient(
              colors = listOf(Color(0xFF202734), Color(0xFF0E1218), Color(0xFF080A0F))
            )
          )
          .padding(5.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Text(
          text = state.trackName ?: "DECK ${state.label}",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 9.5.sp),
          color = if (state.isLoaded) TextPrimary else TextMuted,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Center,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(3.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(top = 2.dp),
        ) {
          Text(
            text = state.effectiveBpm?.let { String.format(Locale.US, "%.1f BPM", it) } ?: "-- BPM",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp),
            color = TextSecondary,
          )
          if (state.musicalKey != null) {
            Box(
              modifier =
                Modifier.clip(RoundedCornerShape(3.dp))
                  .background(accentColor.copy(alpha = 0.16f))
                  .border(0.6.dp, accentColor.copy(alpha = 0.72f), RoundedCornerShape(3.dp))
                  .padding(horizontal = 3.dp, vertical = 0.5.dp)
            ) {
              Text(
                text = state.musicalKey,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp, lineHeight = 7.5.sp),
                color = accentColor,
              )
            }
          }
        }
        Text(
          text = if (state.isLoaded) formatTimecode(state.positionSeconds) else "TAP TO LOAD",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 9.5.sp),
          color = if (state.isLoaded) accentColor else TextMuted,
          maxLines = 1,
        )
        if (state.isLoaded) {
          Text(
            text = formatTimecode(state.durationSeconds),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp, lineHeight = 7.5.sp),
            color = TextMuted,
            maxLines = 1,
          )
        }
      }
    }
  }
}
