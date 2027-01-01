package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.DeckFxUiState
import com.example.ui.DeckUiState
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

private val BEAT_DIV_LABELS = listOf("1/4", "1/2", "3/4", "1")

@Composable
fun FxStripOverlay(
  visible: Boolean,
  deckA: DeckUiState,
  deckB: DeckUiState,
  onSetHoldMode: (Int, Boolean) -> Unit,
  onSetEffect: (Int, String, Boolean) -> Unit,
  onSetWetDry: (Int, Float) -> Unit,
  onSetParam: (Int, Float) -> Unit,
  onSetBeatDiv: (Int, Int) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(enabled = visible) { onDismiss() }

  AnimatedVisibility(
    visible = visible,
    enter =
      fadeIn(tween(120)) +
        slideInVertically(
          animationSpec = spring(dampingRatio = 0.86f, stiffness = 760f, visibilityThreshold = IntOffset(0, 1)),
        ) { it / 3 },
    exit =
      fadeOut(tween(100)) +
        slideOutVertically(animationSpec = tween(120, easing = FastOutSlowInEasing)) { it / 3 },
    modifier = modifier,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 8.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(Color(0xF00B0E14))
          .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
          .padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      // Header bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "REAL-TIME FX STRIP",
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp, letterSpacing = 1.sp),
            color = TextPrimary,
          )
          Text(
            text = "ECHO · REVERB · TAPE STOP · FLANGER",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
            color = TextMuted,
          )
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("fx_overlay_close")) {
          Icon(Icons.Filled.Close, contentDescription = "Close FX strip", tint = TextSecondary, modifier = Modifier.size(18.dp))
        }
      }

      // Side-by-side Deck A | Deck B FX banks
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        DeckFxBank(
          label = "DECK A FX",
          bpm = deckA.effectiveBpm,
          fx = deckA.fx,
          accentColor = DeckACyan,
          onSetHoldMode = { onSetHoldMode(0, it) },
          onSetEffect = { key, active -> onSetEffect(0, key, active) },
          onSetWetDry = { onSetWetDry(0, it) },
          onSetParam = { onSetParam(0, it) },
          onSetBeatDiv = { onSetBeatDiv(0, it) },
          modifier = Modifier.weight(1f),
        )
        DeckFxBank(
          label = "DECK B FX",
          bpm = deckB.effectiveBpm,
          fx = deckB.fx,
          accentColor = DeckBAmber,
          onSetHoldMode = { onSetHoldMode(1, it) },
          onSetEffect = { key, active -> onSetEffect(1, key, active) },
          onSetWetDry = { onSetWetDry(1, it) },
          onSetParam = { onSetParam(1, it) },
          onSetBeatDiv = { onSetBeatDiv(1, it) },
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun DeckFxBank(
  label: String,
  bpm: Float?,
  fx: DeckFxUiState,
  accentColor: Color,
  onSetHoldMode: (Boolean) -> Unit,
  onSetEffect: (String, Boolean) -> Unit,
  onSetWetDry: (Float) -> Unit,
  onSetParam: (Float) -> Unit,
  onSetBeatDiv: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(9.dp))
        .background(ControlWell.copy(alpha = 0.85f))
        .border(
          1.dp,
          if (fx.anyActive) accentColor.copy(alpha = 0.65f) else HairlineSubtle,
          RoundedCornerShape(9.dp),
        )
        .padding(8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    // Bank header + LATCH/HOLD mode toggle + BPM badge
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.5.sp),
          color = accentColor,
        )
        Text(
          text = bpm?.let { String.format(Locale.US, "%.1f BPM", it) } ?: "124.0 BPM",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
          color = TextMuted,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        ModePill("LATCH", !fx.holdMode, accentColor) { onSetHoldMode(false) }
        ModePill("HOLD", fx.holdMode, accentColor) { onSetHoldMode(true) }
      }
    }

    // 4 FX buttons
    Row(
      modifier = Modifier.fillMaxWidth().height(34.dp),
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      FxTriggerButton("ECHO", fx.echoActive, fx.holdMode, accentColor, { onSetEffect("echo", it) }, Modifier.weight(1f))
      FxTriggerButton("REVERB", fx.reverbActive, fx.holdMode, accentColor, { onSetEffect("reverb", it) }, Modifier.weight(1f))
      FxTriggerButton("TAPE", fx.tapeStopActive, fx.holdMode, accentColor, { onSetEffect("tape", it) }, Modifier.weight(1f))
      FxTriggerButton("FLANGE", fx.flangerActive, fx.holdMode, accentColor, { onSetEffect("flanger", it) }, Modifier.weight(1f))
    }

    // Interactive X/Y Touch Pad + Beat divisions + Wet/Dry & Param rotary knobs
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FxXyTouchPad(
        xParam = fx.param,
        yWetDry = fx.wetDry,
        active = fx.anyActive,
        accentColor = accentColor,
        onUpdate = { x, y ->
          onSetParam(x)
          onSetWetDry(y)
        },
        modifier = Modifier.width(104.dp).height(64.dp),
      )

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = "BEAT SYNC",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp),
          color = TextMuted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
          BEAT_DIV_LABELS.forEachIndexed { idx, divLabel ->
            val selected = fx.beatDivIndex == idx
            Surface(
              onClick = { onSetBeatDiv(idx) },
              shape = RoundedCornerShape(4.dp),
              color = if (selected) accentColor.copy(alpha = 0.25f) else ConsoleBackground,
              border = BorderStroke(0.8.dp, if (selected) accentColor else HairlineSubtle),
              modifier = Modifier.height(24.dp),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                Text(
                  text = divLabel,
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
                  color = if (selected) accentColor else TextSecondary,
                )
              }
            }
          }
        }
        Text(
          text =
            if (fx.tapeStopActive) {
              String.format(Locale.US, "X/Y  STOP %.1fs  •  WET %d%%", 0.3f + fx.param * 1.2f, (fx.wetDry * 100).toInt())
            } else {
              String.format(Locale.US, "X PARAM %d%%  •  Y WET %d%%", (fx.param * 100).toInt(), (fx.wetDry * 100).toInt())
            },
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp),
          color = if (fx.anyActive) accentColor else TextMuted,
          maxLines = 1,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          RotaryKnob(
            value = fx.wetDry,
            valueRange = 0f..1f,
            onValueChange = onSetWetDry,
            defaultValue = 0.45f,
            accentColor = accentColor,
            testTag = "fx_wet_dry_${label.lowercase(Locale.US)}",
            size = 28.dp,
          )
          Text(
            text = "WET ${(fx.wetDry * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp),
            color = TextMuted,
          )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          RotaryKnob(
            value = fx.param,
            valueRange = 0f..1f,
            onValueChange = onSetParam,
            defaultValue = 0.50f,
            accentColor = accentColor,
            testTag = "fx_param_${label.lowercase(Locale.US)}",
            size = 28.dp,
          )
          Text(
            text = "PRM ${(fx.param * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp),
            color = TextMuted,
          )
        }
      }
    }
  }
}

@Composable
private fun FxXyTouchPad(
  xParam: Float,
  yWetDry: Float,
  active: Boolean,
  accentColor: Color,
  onUpdate: (Float, Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val curUpdate = rememberUpdatedState(onUpdate)
  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(6.dp))
        .background(Color(0xFF07090E))
        .border(
          1.dp,
          if (active) accentColor.copy(alpha = 0.78f) else HairlineBorder,
          RoundedCornerShape(6.dp),
        )
        .pointerInput(Unit) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val x0 = (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
            val y0 = (1f - down.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
            curUpdate.value(x0, y0)
            do {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == down.id } ?: break
              if (change.pressed) {
                change.consume()
                val x = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                val y = (1f - change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                curUpdate.value(x, y)
              }
            } while (change.pressed)
          }
        },
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val cols = 6
      val rows = 4
      val gridColor = Color.White.copy(alpha = 0.08f)
      for (c in 1 until cols) {
        val x = size.width * (c.toFloat() / cols)
        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.8.dp.toPx())
      }
      for (r in 1 until rows) {
        val y = size.height * (r.toFloat() / rows)
        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.8.dp.toPx())
      }

      val px = xParam.coerceIn(0f, 1f) * size.width
      val py = (1f - yWetDry.coerceIn(0f, 1f)) * size.height
      val dotColor = if (active) accentColor else accentColor.copy(alpha = 0.55f)

      // Subtle crosshair glow
      drawLine(dotColor.copy(alpha = 0.45f), Offset(px, 0f), Offset(px, size.height), strokeWidth = 1.dp.toPx())
      drawLine(dotColor.copy(alpha = 0.45f), Offset(0f, py), Offset(size.width, py), strokeWidth = 1.dp.toPx())

      drawCircle(
        brush = Brush.radialGradient(listOf(dotColor.copy(alpha = 0.55f), Color.Transparent), Offset(px, py), 14.dp.toPx()),
        radius = 14.dp.toPx(),
        center = Offset(px, py),
      )
      drawCircle(color = Color.White, radius = 3.5.dp.toPx(), center = Offset(px, py))
      drawCircle(color = dotColor, radius = 5.5.dp.toPx(), center = Offset(px, py), style = Stroke(1.4.dp.toPx()))
    }
    Text(
      text = "X/Y",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.sp),
      color = TextMuted,
      modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 4.dp, vertical = 2.dp),
    )
  }
}

@Composable
private fun ModePill(text: String, active: Boolean, accentColor: Color, onClick: () -> Unit) {
  Box(
    modifier =
      Modifier.clip(RoundedCornerShape(4.dp))
        .background(if (active) accentColor.copy(alpha = 0.24f) else ConsoleBackground)
        .border(0.8.dp, if (active) accentColor else HairlineSubtle, RoundedCornerShape(4.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 6.dp, vertical = 3.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
      color = if (active) accentColor else TextMuted,
    )
  }
}

@Composable
private fun FxTriggerButton(
  text: String,
  active: Boolean,
  holdMode: Boolean,
  accentColor: Color,
  onChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val curActive = rememberUpdatedState(active)
  val curChange = rememberUpdatedState(onChange)

  val gestureModifier =
    if (holdMode) {
      Modifier.pointerInput(Unit) {
        awaitEachGesture {
          awaitFirstDown(requireUnconsumed = false)
          curChange.value(true)
          waitForUpOrCancellation()
          curChange.value(false)
        }
      }
    } else {
      Modifier.clickable { curChange.value(!curActive.value) }
    }

  Box(
    modifier =
      modifier
        .height(34.dp)
        .clip(RoundedCornerShape(6.dp))
        .background(if (active) accentColor else ConsoleBackground)
        .border(1.dp, if (active) accentColor else HairlineBorder, RoundedCornerShape(6.dp))
        .then(gestureModifier),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp),
      color = if (active) ConsoleBackground else TextPrimary,
      maxLines = 1,
    )
  }
}
