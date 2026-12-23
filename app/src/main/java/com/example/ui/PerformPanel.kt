package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.audio.TrackCache
import com.example.ui.components.DualWaveformBar
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBAmber

@Composable
fun PerformPanel(ui: DjConsoleUiState, vm: DjViewModel) {
  var open by rememberSaveable { mutableStateOf(false) }
  Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
    Text(
      if (open) "▲ WAVE / PERFORM" else "▼ WAVE / PERFORM",
      color = DeckACyan,
      modifier = Modifier.align(Alignment.CenterHorizontally).clickable { open = !open }.padding(horizontal = 24.dp, vertical = 6.dp),
    )
    if (open) {
      fun detailed(d: DeckUiState) =
        TrackCache.waves[d.trackUri.orEmpty()]?.let { d.copy(waveformPeaks = it) } ?: d
      DualWaveformBar(
        deckA = detailed(ui.deckA),
        deckB = detailed(ui.deckB),
        onSeekA = { vm.onSeekCommit(0, it) },
        onSeekB = { vm.onSeekCommit(1, it) },
        modifier = Modifier.fillMaxWidth().height(80.dp),
      )
      Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        DeckPerform(0, DeckACyan, vm)
        Spacer(Modifier.width(18.dp))
        DeckPerform(1, DeckBAmber, vm)
      }
    }
  }
}

@Composable
private fun DeckPerform(deck: Int, accent: Color, vm: DjViewModel) {
  listOf(-16, -4, -1, 1, 4, 16).forEach { b ->
    Pad(if (b < 0) "◀${-b}" else "$b▶", accent) { down -> if (down) vm.beatJump(deck, b) }
  }
  listOf("⅛" to 0.125f, "¼" to 0.25f, "½" to 0.5f, "1" to 1f).forEach { (n, b) ->
    Pad("ROLL $n", accent) { down -> vm.loopRoll(deck, b, down) }
  }
  listOf("CRUSH", "GATE").forEachIndexed { kind, n ->
    Pad(n, accent) { down -> vm.setExtraFx(deck, kind, down) }
  }
}

/** Hold-style pad: reports press and release. */
@Composable
private fun Pad(label: String, accent: Color, onPress: (Boolean) -> Unit) {
  val action = rememberUpdatedState(onPress)
  var held by remember { mutableStateOf(false) }
  Box(
    Modifier.height(48.dp).widthIn(min = 52.dp)
      .background(accent.copy(alpha = if (held) 0.5f else 0.12f), RoundedCornerShape(10.dp))
      .border(1.dp, accent, RoundedCornerShape(10.dp))
      .pointerInput(Unit) {
        detectTapGestures(onPress = {
          held = true
          action.value(true)
          try {
            tryAwaitRelease()
          } finally {
            held = false
            action.value(false)
          }
        })
      }
      .padding(horizontal = 8.dp),
    contentAlignment = Alignment.Center,
  ) { Text(label, color = accent) }
}
