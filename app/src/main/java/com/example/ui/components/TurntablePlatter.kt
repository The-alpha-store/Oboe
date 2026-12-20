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

      // Subtle outer neon ambient glow.
      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                accentColor.copy(alpha = if (state.isPlaying) 0.28f else 0.14f),
                accentColor.copy(alpha = 0.04f),
                Color.Transparent,
              ),
            center = center,
            radius = outerR * 1.12f,
          ),
        radius = outerR * 1.08f,
        center = center,
      )

      // Dark outer bezel housing.
      drawCircle(color = Color(0xFF07090D), radius = outerR, center = center)

      // Progress LED ring track.
      val ledR = outerR * 0.96f
      drawCircle(
        color = accentColor.copy(alpha = 0.18f),
        radius = ledR,
        center = center,
        style = Stroke(width = 3.2.dp.toPx()),
      )
      drawArc(
        color = accentColor,
        startAngle = -90f,
        sweepAngle = (state.progressFraction.coerceIn(0f, 1f)) * 360f,
        useCenter = false,
        topLeft = Offset(cx - ledR, cy - ledR),
        size = Size(ledR * 2f, ledR * 2f),
        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
      )

      // Spinning platter body (strobe dots + vinyl grooves + anisotropic sheen).
      val strobeR = outerR * 0.895f
      val vinylR = outerR * 0.845f
      rotate(degrees = state.platterAngleDeg, pivot = center) {
        // Metallic strobe bevel ring.
        drawCircle(
          brush =
            Brush.radialGradient(
              colors = listOf(Color(0xFF171B22), Color(0xFF2B323F), Color(0xFF0E1116)),
              center = center,
              radius = strobeR + 3.dp.toPx(),
            ),
          radius = strobeR + 2.dp.toPx(),
          center = center,
        )

        // Technics strobe dot ring (64 crisp dots).
        val dotCount = 64
        for (i in 0 until dotCount) {
          val a = (i.toDouble() / dotCount.toDouble()) * 2.0 * PI
          val dx = cx + (strobeR * cos(a)).toFloat()
          val dy = cy + (strobeR * sin(a)).toFloat()
          val major = i % 4 == 0
          drawCircle(
            color = if (major) ChromeLight.copy(alpha = 0.72f) else ChromeDark.copy(alpha = 0.55f),
            radius = if (major) 1.4.dp.toPx() else 0.9.dp.toPx(),
            center = Offset(dx, dy),
          )
        }

        // Vinyl disc base.
        drawCircle(color = Color(0xFF0A0C10), radius = vinylR, center = center)

        // Rotating anisotropic vinyl light reflections (classic X-shape sheen).
        drawCircle(
          brush =
            Brush.sweepGradient(
              colorStops =
                arrayOf(
                  0.00f to Color.Transparent,
                  0.10f to Color.White.copy(alpha = 0.14f),
                  0.18f to Color.Transparent,
                  0.45f to Color.Transparent,
                  0.58f to Color.White.copy(alpha = 0.11f),
                  0.68f to Color.Transparent,
                  1.00f to Color.Transparent,
                ),
              center = center,
            ),
          radius = vinylR,
          center = center,
        )

        // Concentric procedural vinyl grooves.
        val labelR = outerR * 0.42f
        val grooveCount = 20
        for (g in 1..grooveCount) {
          val gr = labelR + ((vinylR - labelR) * (g.toFloat() / grooveCount.toFloat()))
          drawCircle(
            color =
              if (g % 5 == 0) Color.White.copy(alpha = 0.08f)
              else Color.White.copy(alpha = 0.032f),
            radius = gr,
            center = center,
            style = Stroke(width = 0.6.dp.toPx()),
          )
        }

        // Tactile rotation marker tick on vinyl edge.
        drawLine(
          color = accentColor,
          start = Offset(cx, cy - vinylR * 0.88f),
          end = Offset(cx, cy - vinylR * 0.98f),
          strokeWidth = 2.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }

      // Label rim glow.
      val labelR = outerR * 0.42f
      drawCircle(color = Color(0xFF090B0F), radius = labelR + 1.5.dp.toPx(), center = center)
      drawCircle(
        color = accentColor.copy(alpha = 0.55f),
        radius = labelR,
        center = center,
        style = Stroke(width = 1.4.dp.toPx()),
      )

      // Pivoting metallic S-tonearm on right side of platter.
      val pivot = Offset(cx + outerR * 0.88f, cy - outerR * 0.68f)
      // Swing from outer groove (progress = 0) to inner groove (progress = 1).
      val armAngleDeg = -8f + state.progressFraction.coerceIn(0f, 1f) * 24f

      // Pivot gimbal base.
      drawCircle(color = Color(0xFF07090D), radius = outerR * 0.14f, center = pivot)
      drawCircle(
        brush = Brush.radialGradient(listOf(ChromeLight, Color(0xFF454E5C), Color(0xFF1A1F27)), pivot, outerR * 0.14f),
        radius = outerR * 0.12f,
        center = pivot,
      )
      drawCircle(color = Color(0xFF13171F), radius = outerR * 0.055f, center = pivot)

      rotate(degrees = armAngleDeg, pivot = pivot) {
        // Counterweight behind pivot.
        val cwEnd = Offset(pivot.x + outerR * 0.06f, pivot.y - outerR * 0.18f)
        drawLine(
          color = Color(0xFF2B3340),
          start = pivot,
          end = cwEnd,
          strokeWidth = 5.5.dp.toPx(),
          cap = StrokeCap.Butt,
        )

        // S-curved chrome tonearm path.
        val armPath =
          Path().apply {
            moveTo(pivot.x, pivot.y)
            cubicTo(
              pivot.x - outerR * 0.05f, pivot.y + outerR * 0.38f,
              pivot.x - outerR * 0.28f, pivot.y + outerR * 0.72f,
              pivot.x - outerR * 0.40f, pivot.y + outerR * 1.12f,
            )
          }
        // Subtle shadow behind arm.
        drawPath(
          path = armPath,
          color = Color.Black.copy(alpha = 0.55f),
          style = Stroke(width = 4.6.dp.toPx(), cap = StrokeCap.Round),
        )
        drawPath(
          path = armPath,
          brush = Brush.linearGradient(listOf(ChromeLight, ChromeDark, ChromeLight)),
          style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
        )

        // Headshell & cartridge at tip of arm.
        val tip = Offset(pivot.x - outerR * 0.40f, pivot.y + outerR * 1.12f)
        drawLine(
          color = Color(0xFF1E242E),
          start = tip,
          end = Offset(tip.x - outerR * 0.09f, tip.y + outerR * 0.16f),
          strokeWidth = 6.dp.toPx(),
          cap = StrokeCap.Round,
        )
        drawCircle(
          color = accentColor,
          radius = 1.8.dp.toPx(),
          center = Offset(tip.x - outerR * 0.09f, tip.y + outerR * 0.15f),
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
              colors = listOf(Color(0xFF1D232E), Color(0xFF0E1218))
            )
          )
          .padding(4.dp),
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
            text = state.effectiveBpm?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
            color = accentColor,
          )
          if (state.musicalKey != null) {
            Box(
              modifier =
                Modifier.clip(RoundedCornerShape(3.dp))
                  .background(ControlWell)
                  .border(0.6.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
                  .padding(horizontal = 3.dp, vertical = 1.dp)
            ) {
              Text(
                text = state.musicalKey,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp, lineHeight = 8.sp),
                color = accentColor,
              )
            }
          }
        }
        Text(
          text = if (state.isLoaded) formatTimecode(state.positionSeconds) else "LOAD",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 9.sp),
          color = if (state.isLoaded) accentColor else TextSecondary,
          maxLines = 1,
        )
        if (state.isLoaded) {
          Text(
            text = "-${formatTimecode(state.remainingSeconds)}",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp, lineHeight = 8.sp),
            color = TextMuted,
            maxLines = 1,
          )
        }
      }
    }
  }
}
