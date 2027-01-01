package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.rememberAlbumArt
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

  // Precompute strobe rim cos/sin once so 60fps spinning skips 144 trig calls per frame.
  val strobeCos = remember {
    FloatArray(72) { i -> cos((i.toDouble() / 72.0) * 2.0 * PI).toFloat() }
  }
  val strobeSin = remember {
    FloatArray(72) { i -> sin((i.toDouble() / 72.0) * 2.0 * PI).toFloat() }
  }
  val armPath = remember { Path() }

  Box(
    modifier =
      modifier
        .aspectRatio(1f)
        .testTag(testTag)
        .pointerInput(Unit) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!isLoaded.value) return@awaitEachGesture
            down.consume()
            val cx = size.width / 2f
            val cy = size.height / 2f
            var prevAngleRad = atan2((down.position.y - cy).toDouble(), (down.position.x - cx).toDouble())
            currentStart.value()
            try {
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                  change.consume()
                  break
                }
                change.consume()
                val curAngleRad = atan2((change.position.y - cy).toDouble(), (change.position.x - cx).toDouble())
                var delta = curAngleRad - prevAngleRad
                if (delta > PI) delta -= 2.0 * PI
                if (delta < -PI) delta += 2.0 * PI
                prevAngleRad = curAngleRad
                if (kotlin.math.abs(delta) > 0.0005) {
                  currentRotate.value((delta * 180.0 / PI).toFloat())
                }
              }
            } finally {
              currentEnd.value()
            }
          }
        },
    contentAlignment = Alignment.Center,
  ) {
    val labelBgBrush = remember {
      Brush.radialGradient(colors = listOf(Color(0xFF202734), Color(0xFF0E1218), Color(0xFF080A0F)))
    }
    val playingHaloColors = remember(accentColor) {
      listOf(
        accentColor.copy(alpha = 0.44f),
        accentColor.copy(alpha = 0.16f),
        accentColor.copy(alpha = 0.02f),
        Color.Transparent,
      )
    }
    val idleHaloColors = remember(accentColor) {
      listOf(
        accentColor.copy(alpha = 0.24f),
        accentColor.copy(alpha = 0.08f),
        accentColor.copy(alpha = 0.02f),
        Color.Transparent,
      )
    }
    val vinylSheenStops = remember(accentColor) {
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
      )
    }

    Box(
      modifier =
        Modifier.fillMaxSize().drawWithCache {
          val cx = size.width / 2f
          val cy = size.height / 2f
          val center = Offset(cx, cy)
          val outerR = size.minDimension * 0.485f
          val strobeR = outerR * 0.892f
          val vinylR = outerR * 0.835f
          val labelR = outerR * 0.415f
          val ledR = outerR * 0.958f
          val pivot = Offset(cx + outerR * 0.88f, cy - outerR * 0.67f)

          val playingHaloBrush = Brush.radialGradient(playingHaloColors, center, outerR * 1.18f)
          val idleHaloBrush = Brush.radialGradient(idleHaloColors, center, outerR * 1.18f)
          val strobeBrush =
            Brush.radialGradient(
              colors = listOf(Color(0xFF14181F), Color(0xFF3E4757), Color(0xFF1A2029), Color(0xFF0A0D12)),
              center = center,
              radius = strobeR + 3.5.dp.toPx(),
            )
          val sheenBrush = Brush.sweepGradient(colorStops = vinylSheenStops, center = center)
          val plinthBrush =
            Brush.radialGradient(listOf(Color(0xFF4F596A), Color(0xFF202631), Color(0xFF0C0F14)), pivot, outerR * 0.145f)
          val gimbalCenterBrush =
            Brush.radialGradient(listOf(ChromeLight, Color(0xFF3E4654), Color(0xFF171B22)), pivot, outerR * 0.055f)
          val cwBrush = Brush.linearGradient(listOf(Color(0xFF6B778C), Color(0xFF232A36), Color(0xFF566175)))
          val tubeBrush = Brush.linearGradient(listOf(Color(0xFFD5DCE8), Color(0xFF495261), Color(0xFFBCC6D6)))
          val hsBrush = Brush.linearGradient(listOf(Color(0xFF3E4656), Color(0xFF151921)))

          armPath.reset()
          armPath.moveTo(pivot.x, pivot.y)
          armPath.cubicTo(
            pivot.x - outerR * 0.04f, pivot.y + outerR * 0.36f,
            pivot.x - outerR * 0.27f, pivot.y + outerR * 0.72f,
            pivot.x - outerR * 0.40f, pivot.y + outerR * 1.12f,
          )

          onDrawBehind {
            // Lush multi-layer outer neon ambient halo.
            drawCircle(
              brush = if (state.isPlaying) playingHaloBrush else idleHaloBrush,
              radius = outerR * 1.12f,
              center = center,
            )

            // Dark anodized recessed platter well.
            drawCircle(color = Color(0xFF06080B), radius = outerR, center = center)

            // Multi-layer glowing LED progress ring around platter perimeter.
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
            val ledTopLeft = Offset(cx - ledR, cy - ledR)
            val ledSize = Size(ledR * 2f, ledR * 2f)
            val sweepAngle = if (state.isLoaded) sweep else 360f
            drawArc(
              color = accentColor.copy(alpha = 0.42f),
              startAngle = -90f,
              sweepAngle = sweepAngle,
              useCenter = false,
              topLeft = ledTopLeft,
              size = ledSize,
              style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
              color = accentColor,
              startAngle = -90f,
              sweepAngle = sweepAngle,
              useCenter = false,
              topLeft = ledTopLeft,
              size = ledSize,
              style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
              color = Color.White.copy(alpha = 0.72f),
              startAngle = -90f,
              sweepAngle = sweepAngle,
              useCenter = false,
              topLeft = ledTopLeft,
              size = ledSize,
              style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round),
            )

            // Spinning platter body (using precomputed trig tables + cached brushes).
            rotate(degrees = state.platterAngleDeg, pivot = center) {
              drawCircle(brush = strobeBrush, radius = strobeR + 3.dp.toPx(), center = center)

              val majorR0 = strobeR - 2.3.dp.toPx()
              val majorR1 = strobeR + 2.dp.toPx()
              val minorR0 = strobeR - 1.4.dp.toPx()
              val minorR1 = strobeR + 1.1.dp.toPx()
              val majorColor = ChromeLight.copy(alpha = 0.82f)
              val minorColor = ChromeDark.copy(alpha = 0.60f)
              val majorW = 1.6.dp.toPx()
              val minorW = 0.95.dp.toPx()
              for (i in 0 until 72) {
                val cosA = strobeCos[i]
                val sinA = strobeSin[i]
                val isMajor = i % 3 == 0
                val r0 = if (isMajor) majorR0 else minorR0
                val r1 = if (isMajor) majorR1 else minorR1
                drawLine(
                  color = if (isMajor) majorColor else minorColor,
                  start = Offset(cx + r0 * cosA, cy + r0 * sinA),
                  end = Offset(cx + r1 * cosA, cy + r1 * sinA),
                  strokeWidth = if (isMajor) majorW else minorW,
                  cap = StrokeCap.Round,
                )
              }

              drawCircle(color = Color(0xFF080A0E), radius = vinylR, center = center)
              drawCircle(brush = sheenBrush, radius = vinylR, center = center)

              val grooveCount = 22
              val grooveStep = (vinylR - labelR) / grooveCount.toFloat()
              val grooveStroke = Stroke(width = 0.6.dp.toPx())
              for (g in 1..grooveCount) {
                val gr = labelR + grooveStep * g
                val alpha =
                  when {
                    g % 7 == 0 -> 0.11f
                    g % 3 == 0 -> 0.062f
                    else -> 0.028f
                  }
                drawCircle(
                  color = Color.White.copy(alpha = alpha),
                  radius = gr,
                  center = center,
                  style = grooveStroke,
                )
              }

              drawLine(
                color = accentColor,
                start = Offset(cx, cy - vinylR * 0.87f),
                end = Offset(cx, cy - vinylR * 0.99f),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
              )
            }

            // Label collar rim + inner progress arc.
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

            // Articulated brushed-chrome S-tonearm with cached brushes & Path.
            val armAngleDeg = -8f + state.progressFraction.coerceIn(0f, 1f) * 24f
            drawCircle(color = Color.Black.copy(alpha = 0.72f), radius = outerR * 0.155f, center = Offset(pivot.x, pivot.y + 2.dp.toPx()))
            drawCircle(brush = plinthBrush, radius = outerR * 0.145f, center = pivot)
            drawCircle(
              color = ChromeLight.copy(alpha = 0.45f),
              radius = outerR * 0.132f,
              center = pivot,
              style = Stroke(width = 0.9.dp.toPx()),
            )
            drawCircle(color = Color(0xFF141820), radius = outerR * 0.088f, center = pivot)
            drawCircle(brush = gimbalCenterBrush, radius = outerR * 0.055f, center = pivot)

            rotate(degrees = armAngleDeg, pivot = pivot) {
              val cwStart = Offset(pivot.x + outerR * 0.02f, pivot.y - outerR * 0.06f)
              val cwEnd = Offset(pivot.x + outerR * 0.075f, pivot.y - outerR * 0.22f)
              drawLine(
                color = Color.Black.copy(alpha = 0.65f),
                start = Offset(cwStart.x, cwStart.y + 2.dp.toPx()),
                end = Offset(cwEnd.x, cwEnd.y + 2.dp.toPx()),
                strokeWidth = 7.dp.toPx(),
                cap = StrokeCap.Round,
              )
              drawLine(brush = cwBrush, start = cwStart, end = cwEnd, strokeWidth = 6.4.dp.toPx(), cap = StrokeCap.Butt)
              drawLine(
                color = ChromeLight.copy(alpha = 0.65f),
                start = Offset(pivot.x + outerR * 0.058f, pivot.y - outerR * 0.17f),
                end = Offset(pivot.x + outerR * 0.068f, pivot.y - outerR * 0.20f),
                strokeWidth = 6.6.dp.toPx(),
                cap = StrokeCap.Butt,
              )
              drawPath(path = armPath, color = Color.Black.copy(alpha = 0.68f), style = Stroke(width = 5.4.dp.toPx(), cap = StrokeCap.Round))
              drawPath(path = armPath, brush = tubeBrush, style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round))
              drawPath(path = armPath, color = Color.White.copy(alpha = 0.62f), style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round))

              val tip = Offset(pivot.x - outerR * 0.40f, pivot.y + outerR * 1.12f)
              val hsEnd = Offset(tip.x - outerR * 0.095f, tip.y + outerR * 0.165f)
              drawLine(
                color = Color.Black.copy(alpha = 0.75f),
                start = Offset(tip.x, tip.y + 1.5.dp.toPx()),
                end = Offset(hsEnd.x, hsEnd.y + 1.5.dp.toPx()),
                strokeWidth = 7.dp.toPx(),
                cap = StrokeCap.Round,
              )
              drawLine(brush = hsBrush, start = tip, end = hsEnd, strokeWidth = 6.4.dp.toPx(), cap = StrokeCap.Round)
              drawCircle(color = accentColor.copy(alpha = 0.45f), radius = 3.8.dp.toPx(), center = hsEnd)
              drawCircle(color = accentColor, radius = 1.8.dp.toPx(), center = hsEnd)
            }
          }
        }
    )
    // Center label info overlay inside the vinyl disc with LruCache-backed album art.
    val albumArt = rememberAlbumArt(state.trackUri, targetPx = 256)
    Box(
      modifier =
        Modifier.fillMaxSize(0.39f)
          .clip(CircleShape)
          .background(labelBgBrush),
      contentAlignment = Alignment.Center,
    ) {
      if (albumArt != null) {
        Image(
          bitmap = albumArt,
          contentDescription = state.trackName?.let { "$it album art" },
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier =
            Modifier.fillMaxSize()
              .background(Color(0xB3080A0F)),
        )
      }
      Column(
        modifier = Modifier.padding(5.dp),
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
