package com.example.ui.components

import android.os.SystemClock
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
import androidx.compose.ui.graphics.graphicsLayer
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Full-art DJ turntable platter:
 * - Album art fills the entire spinning vinyl disc inside the strobe rim
 * - Subtle translucent vinyl groove rings + anisotropic specular sheen overlay
 * - Outer glowing LED progress arc & Technics-style strobe dots
 * - Compact dark translucent center readout badge + spindle hole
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
  onScratchStartTimed: (Long) -> Unit = { onScratchStart() },
  onScratchVelocity: (Float, Long) -> Unit = { _, _ -> },
  onScratchEndTimed: (Long) -> Unit = { onScratchEnd() },
  onOuterRingNudge: (Float) -> Unit = {},
  testTag: String,
  modifier: Modifier = Modifier,
) {
  val currentStartTimed = rememberUpdatedState(onScratchStartTimed)
  val currentVelocity = rememberUpdatedState(onScratchVelocity)
  val currentEndTimed = rememberUpdatedState(onScratchEndTimed)
  val currentNudge = rememberUpdatedState(onOuterRingNudge)
  val isLoaded = rememberUpdatedState(state.isLoaded)

  val strobeCos = remember {
    FloatArray(72) { i -> cos((i.toDouble() / 72.0) * 2.0 * PI).toFloat() }
  }
  val strobeSin = remember {
    FloatArray(72) { i -> sin((i.toDouble() / 72.0) * 2.0 * PI).toFloat() }
  }
  val armPath = remember { Path() }
  val albumArt = rememberAlbumArt(state.trackUri, targetPx = 512)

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
            val outerR = minOf(size.width, size.height) * 0.49f
            val dist = hypot(down.position.x - cx, down.position.y - cy)
            val isOuterRing = dist >= outerR * 0.78f

            var prevAngleRad = atan2((down.position.y - cy).toDouble(), (down.position.x - cx).toDouble())
            var prevUptimeMs = down.uptimeMillis
            var emaVelRate = 0f
            var sentZero = false

            if (isOuterRing) {
              currentNudge.value(0f)
            } else {
              currentStartTimed.value(down.uptimeMillis * 1_000_000L)
              currentVelocity.value(0f, down.uptimeMillis * 1_000_000L)
              sentZero = true
            }

            try {
              while (true) {
                val event = withTimeoutOrNull(32L) { awaitPointerEvent() }
                if (event == null) {
                  // Finger is held still on the platter: silence inner disc or zero outer-ring nudge cleanly.
                  if (!sentZero) {
                    emaVelRate = 0f
                    sentZero = true
                    if (isOuterRing) {
                      currentNudge.value(0f)
                    } else {
                      currentVelocity.value(0f, SystemClock.uptimeMillis() * 1_000_000L)
                    }
                  }
                  continue
                }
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

                val curUptimeMs = change.uptimeMillis
                val dtSec = ((curUptimeMs - prevUptimeMs).coerceIn(4L, 120L)) / 1000.0
                prevUptimeMs = curUptimeMs
                val deltaDeg = (delta * 180.0 / PI).toFloat()

                // 33 1/3 RPM standard vinyl speed = 200 deg/sec -> rate 1.0.
                val rawRate = (deltaDeg / dtSec.toFloat()) / 200f
                emaVelRate = if (sentZero) rawRate else (emaVelRate * 0.45f + rawRate * 0.55f)
                sentZero = abs(emaVelRate) < 0.02f

                if (isOuterRing) {
                  // Outer ring nudges tempo gently without stopping or silencing playback.
                  val nudge = (emaVelRate * 0.06f).coerceIn(-0.12f, 0.12f)
                  currentNudge.value(nudge)
                } else {
                  val clampedRate = if (sentZero) 0f else emaVelRate.coerceIn(-6f, 6f)
                  currentVelocity.value(clampedRate, curUptimeMs * 1_000_000L)
                }
              }
            } finally {
              if (isOuterRing) {
                currentNudge.value(0f)
              } else {
                currentEndTimed.value(SystemClock.uptimeMillis() * 1_000_000L)
              }
            }
          }
        },
    contentAlignment = Alignment.Center,
  ) {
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
        accentColor.copy(alpha = 0.22f),
        accentColor.copy(alpha = 0.07f),
        accentColor.copy(alpha = 0.02f),
        Color.Transparent,
      )
    }
    val vinylSheenStops = remember(accentColor) {
      arrayOf(
        0.00f to Color.Transparent,
        0.08f to Color.White.copy(alpha = 0.20f),
        0.14f to Color.White.copy(alpha = 0.06f),
        0.21f to Color.Transparent,
        0.46f to Color.Transparent,
        0.56f to Color.White.copy(alpha = 0.18f),
        0.63f to Color.White.copy(alpha = 0.05f),
        0.70f to Color.Transparent,
        0.83f to accentColor.copy(alpha = 0.07f),
        0.90f to Color.Transparent,
        1.00f to Color.Transparent,
      )
    }

    // 1. Background well + outer LED progress ring + strobe rim
    Canvas(
      modifier =
        Modifier.fillMaxSize().drawWithCache {
          val cx = size.width / 2f
          val cy = size.height / 2f
          val center = Offset(cx, cy)
          val outerR = size.minDimension * 0.49f
          val strobeR = outerR * 0.902f
          val ledR = outerR * 0.962f

          val playingHaloBrush = Brush.radialGradient(playingHaloColors, center, outerR * 1.15f)
          val idleHaloBrush = Brush.radialGradient(idleHaloColors, center, outerR * 1.15f)
          val strobeBrush =
            Brush.radialGradient(
              colors = listOf(Color(0xFF14181F), Color(0xFF424B5C), Color(0xFF1A2029), Color(0xFF0A0D12)),
              center = center,
              radius = strobeR + 3.5.dp.toPx(),
            )

          onDrawBehind {
            drawCircle(
              brush = if (state.isPlaying) playingHaloBrush else idleHaloBrush,
              radius = outerR * 1.11f,
              center = center,
            )
            drawCircle(color = Color(0xFF06080B), radius = outerR, center = center)

            // Outer glowing LED progress ring
            drawCircle(
              color = accentColor.copy(alpha = 0.20f),
              radius = ledR,
              center = center,
              style = Stroke(width = 4.4.dp.toPx()),
            )
            val sweep = state.progressFraction.coerceIn(0f, 1f) * 360f
            val ledTopLeft = Offset(cx - ledR, cy - ledR)
            val ledSize = Size(ledR * 2f, ledR * 2f)
            if (state.isLoaded) {
              drawArc(
                color = accentColor.copy(alpha = 0.42f),
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = ledTopLeft,
                size = ledSize,
                style = Stroke(width = 5.6.dp.toPx(), cap = StrokeCap.Round),
              )
              drawArc(
                color = accentColor,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = ledTopLeft,
                size = ledSize,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
              )
              drawArc(
                color = Color.White.copy(alpha = 0.72f),
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = ledTopLeft,
                size = ledSize,
                style = Stroke(width = 0.85.dp.toPx(), cap = StrokeCap.Round),
              )
            } else {
              drawArc(
                color = accentColor.copy(alpha = 0.28f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = ledTopLeft,
                size = ledSize,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
              )
            }

            rotate(degrees = state.platterAngleDeg, pivot = center) {
              drawCircle(brush = strobeBrush, radius = strobeR + 3.dp.toPx(), center = center)
              if (state.isOuterRingNudging) {
                drawCircle(
                  color = accentColor.copy(alpha = 0.65f),
                  radius = strobeR + 1.5.dp.toPx(),
                  center = center,
                  style = Stroke(width = 3.2.dp.toPx()),
                )
              }
              val majorR0 = strobeR - 2.3.dp.toPx()
              val majorR1 = strobeR + 2.dp.toPx()
              val minorR0 = strobeR - 1.4.dp.toPx()
              val minorR1 = strobeR + 1.1.dp.toPx()
              val majorColor = if (state.isOuterRingNudging) accentColor else ChromeLight.copy(alpha = 0.86f)
              val minorColor = ChromeDark.copy(alpha = 0.62f)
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
            }
          }
        }
    ) {}

    // 2. Full-platter spinning album art disc (fills ~85.5% of the entire platter)
    Box(
      modifier =
        Modifier.fillMaxSize(0.855f)
          .graphicsLayer { rotationZ = state.platterAngleDeg }
          .clip(CircleShape)
          .background(Color(0xFF0A0D12)),
      contentAlignment = Alignment.Center,
    ) {
      if (albumArt != null) {
        Image(
          bitmap = albumArt,
          contentDescription = state.trackName?.let { "$it album art" },
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        // Subtle vignette so grooves, strobe rim, and needle pop over bright artwork
        Box(
          modifier =
            Modifier.fillMaxSize()
              .background(
                Brush.radialGradient(
                  listOf(Color(0x1806080B), Color(0x2806080B), Color(0x7006080B))
                )
              )
        )
      }
      // Concentric vinyl grooves + rotating sheen + cue marker line
      Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val center = Offset(cx, cy)
        val vinylR = size.minDimension * 0.5f
        val innerR = vinylR * 0.34f
        val sheenBrush = Brush.sweepGradient(colorStops = vinylSheenStops, center = center)
        drawCircle(brush = sheenBrush, radius = vinylR, center = center)

        val grooveCount = 24
        val grooveStep = (vinylR - innerR) / grooveCount.toFloat()
        val grooveStroke = Stroke(width = 0.6.dp.toPx())
        val baseAlpha = if (albumArt != null) 0.14f else 0.08f
        for (g in 1..grooveCount) {
          val gr = innerR + grooveStep * g
          val alpha =
            when {
              g % 7 == 0 -> baseAlpha * 1.4f
              g % 3 == 0 -> baseAlpha * 0.8f
              else -> baseAlpha * 0.36f
            }
          drawCircle(
            color = Color.White.copy(alpha = alpha),
            radius = gr,
            center = center,
            style = grooveStroke,
          )
        }
        // Bright 12 o'clock marker line for instant visual rotation & beat-cuing
        drawLine(
          color = accentColor,
          start = Offset(cx, cy - vinylR * 0.72f),
          end = Offset(cx, cy - vinylR * 0.98f),
          strokeWidth = 3.2.dp.toPx(),
          cap = StrokeCap.Round,
        )
        drawLine(
          color = Color.White.copy(alpha = 0.85f),
          start = Offset(cx, cy - vinylR * 0.74f),
          end = Offset(cx, cy - vinylR * 0.96f),
          strokeWidth = 1.2.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }
    }

    // 3. Compact non-rotating center readout badge (smaller so album art dominates the platter)
    val badgeSizeFraction = if (albumArt != null) 0.27f else 0.355f
    Box(
      modifier =
        Modifier.fillMaxSize(badgeSizeFraction)
          .clip(CircleShape)
          .background(
            Brush.radialGradient(
              colors = listOf(Color(0xEC141A24), Color(0xF2090C12))
            )
          )
          .border(
            width = if (state.isScratching) 2.0.dp else 1.4.dp,
            color = when {
              state.isScratchHeldSilent -> Color(0xFFFF8C1A)
              state.isScratching -> accentColor
              state.isLoaded -> accentColor.copy(alpha = 0.9f)
              else -> accentColor.copy(alpha = 0.38f)
            },
            shape = CircleShape,
          ),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        modifier = Modifier.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        if (!state.isLoaded) {
          Text(
            text = state.label,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
            color = accentColor,
          )
          Text(
            text = "TAP TO LOAD",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp),
            color = TextMuted,
            textAlign = TextAlign.Center,
          )
        } else {
          if (albumArt == null) {
            Text(
              text = state.trackName ?: "DECK ${state.label}",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.4.sp, lineHeight = 8.6.sp),
              color = TextPrimary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center,
            )
          }
          Text(
            text = formatTimecode(state.positionSeconds),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.4.sp, lineHeight = 9.2.sp),
            color = accentColor,
            maxLines = 1,
          )
          Row(
            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = state.effectiveBpm?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.4.sp),
              color = TextSecondary,
              maxLines = 1,
            )
            if (state.musicalKey != null) {
              Text(
                text = state.musicalKey,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.4.sp),
                color = accentColor,
                maxLines = 1,
              )
            }
          }
        }
      }
    }

    // 4. Articulated brushed-chrome S-tonearm drawn over platter edge
    Canvas(
      modifier =
        Modifier.fillMaxSize().drawWithCache {
          val cx = size.width / 2f
          val cy = size.height / 2f
          val outerR = size.minDimension * 0.49f
          val pivot = Offset(cx + outerR * 0.88f, cy - outerR * 0.67f)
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
            val armAngleDeg = -8f + state.progressFraction.coerceIn(0f, 1f) * 24f
            drawCircle(color = Color.Black.copy(alpha = 0.72f), radius = outerR * 0.145f, center = Offset(pivot.x, pivot.y + 2.dp.toPx()))
            drawCircle(brush = plinthBrush, radius = outerR * 0.135f, center = pivot)
            drawCircle(
              color = ChromeLight.copy(alpha = 0.45f),
              radius = outerR * 0.122f,
              center = pivot,
              style = Stroke(width = 0.9.dp.toPx()),
            )
            drawCircle(color = Color(0xFF141820), radius = outerR * 0.082f, center = pivot)
            drawCircle(brush = gimbalCenterBrush, radius = outerR * 0.050f, center = pivot)

            rotate(degrees = armAngleDeg, pivot = pivot) {
              val cwStart = Offset(pivot.x + outerR * 0.02f, pivot.y - outerR * 0.06f)
              val cwEnd = Offset(pivot.x + outerR * 0.075f, pivot.y - outerR * 0.22f)
              drawLine(
                color = Color.Black.copy(alpha = 0.65f),
                start = Offset(cwStart.x, cwStart.y + 2.dp.toPx()),
                end = Offset(cwEnd.x, cwEnd.y + 2.dp.toPx()),
                strokeWidth = 6.5.dp.toPx(),
                cap = StrokeCap.Round,
              )
              drawLine(brush = cwBrush, start = cwStart, end = cwEnd, strokeWidth = 5.8.dp.toPx(), cap = StrokeCap.Butt)
              drawPath(path = armPath, color = Color.Black.copy(alpha = 0.68f), style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round))
              drawPath(path = armPath, brush = tubeBrush, style = Stroke(width = 2.9.dp.toPx(), cap = StrokeCap.Round))
              drawPath(path = armPath, color = Color.White.copy(alpha = 0.62f), style = Stroke(width = 0.85.dp.toPx(), cap = StrokeCap.Round))

              val tip = Offset(pivot.x - outerR * 0.40f, pivot.y + outerR * 1.12f)
              val hsEnd = Offset(tip.x - outerR * 0.092f, tip.y + outerR * 0.16f)
              drawLine(brush = hsBrush, start = tip, end = hsEnd, strokeWidth = 5.8.dp.toPx(), cap = StrokeCap.Round)
              drawCircle(color = accentColor.copy(alpha = 0.45f), radius = 3.6.dp.toPx(), center = hsEnd)
              drawCircle(color = accentColor, radius = 1.7.dp.toPx(), center = hsEnd)
            }
          }
        }
    ) {}
  }
}
