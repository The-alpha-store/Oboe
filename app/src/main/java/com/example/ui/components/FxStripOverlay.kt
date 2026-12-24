package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.*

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
  Sheet(visible, "EFFECTS", Orange, onDismiss, modifier) {
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      listOf(deckA to Orange, deckB to Blue).forEach { (deck, color) ->
        val i = deck.deckIndex
        val fx = deck.fx
        Column(
          Modifier.weight(1f).fillMaxHeight().background(Panel, RoundedCornerShape(10.dp)).padding(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(Modifier.fillMaxWidth().height(30.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
              "DECK ${deck.label}   ${deck.effectiveBpm?.let { "%.1f BPM".format(it) } ?: "-- BPM"}",
              color = color, fontSize = 13.sp, modifier = Modifier.weight(1f),
            )
            Key("LATCH", color, !fx.holdMode, Modifier.width(62.dp).fillMaxHeight()) { onSetHoldMode(i, false) }
            Key("HOLD", color, fx.holdMode, Modifier.width(62.dp).fillMaxHeight()) { onSetHoldMode(i, true) }
          }
          Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
              Triple("ECHO", "echo", fx.echoActive),
              Triple("REVERB", "reverb", fx.reverbActive),
              Triple("TAPE STOP", "tape", fx.tapeStopActive),
              Triple("FLANGER", "flanger", fx.flangerActive),
            ).forEach { (label, id, on) ->
              FxButton(label, color, on, fx.holdMode, Modifier.weight(1f).fillMaxHeight()) { onSetEffect(i, id, it) }
            }
          }
          Row(Modifier.fillMaxWidth().height(30.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("1/4", "1/2", "3/4", "1 BEAT").forEachIndexed { index, label ->
              Key(label, color, fx.beatDivIndex == index, Modifier.weight(1f).fillMaxHeight()) { onSetBeatDiv(i, index) }
            }
          }
          XyPad(fx.param, fx.wetDry, color, Modifier.weight(1f).fillMaxWidth()) { x, y ->
            onSetParam(i, x)
            onSetWetDry(i, y)
          }
          Text("Drag: left–right = character, up–down = amount", color = Muted, fontSize = 10.sp)
        }
      }
    }
  }
}

@Composable
private fun FxButton(
  label: String,
  color: Color,
  active: Boolean,
  hold: Boolean,
  modifier: Modifier,
  onSet: (Boolean) -> Unit,
) {
  val set by rememberUpdatedState(onSet)
  val on by rememberUpdatedState(active)
  Box(
    modifier.clip(RoundedCornerShape(8.dp))
      .background(if (active) color else PanelHi)
      .pointerInput(hold) {
        detectTapGestures(
          onPress = {
            if (hold) {
              set(true)
              try {
                tryAwaitRelease()
              } finally {
                set(false)
              }
            }
          },
          onTap = { if (!hold) set(!on) },
        )
      },
    contentAlignment = Alignment.Center,
  ) { Text(label, color = if (active) Color.Black else Color.White, fontSize = 11.sp, maxLines = 1) }
}

@Composable
private fun XyPad(
  x: Float,
  y: Float,
  color: Color,
  modifier: Modifier,
  onChange: (Float, Float) -> Unit,
) {
  val change by rememberUpdatedState(onChange)
  Canvas(
    modifier.clip(RoundedCornerShape(8.dp)).background(PanelHi).pointerInput(Unit) {
      fun send(p: Offset) =
        change((p.x / size.width).coerceIn(0f, 1f), 1f - (p.y / size.height).coerceIn(0f, 1f))
      awaitEachGesture {
        send(awaitFirstDown().position)
        while (true) {
          val pointer = awaitPointerEvent().changes.firstOrNull() ?: break
          if (!pointer.pressed) break
          send(pointer.position)
          pointer.consume()
        }
      }
    }
  ) {
    val point = Offset(size.width * x, size.height * (1f - y))
    drawLine(color.copy(alpha = 0.4f), Offset(point.x, 0f), Offset(point.x, size.height))
    drawLine(color.copy(alpha = 0.4f), Offset(0f, point.y), Offset(size.width, point.y))
    drawCircle(color, 12.dp.toPx(), point)
  }
}
