package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.*

@Composable
fun GraphicEqOverlay(
  visible: Boolean,
  deckA: DeckUiState,
  deckB: DeckUiState,
  onSetEnabled: (Int, Boolean) -> Unit,
  onSetBand: (Int, Int, Float) -> Unit,
  onApplyPreset: (Int, Eq10Preset) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Sheet(visible, "10-BAND EQUALIZER", Orange, onDismiss, modifier) {
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      listOf(deckA to Orange, deckB to Blue).forEach { (deck, color) ->
        val i = deck.deckIndex
        Column(
          Modifier.weight(1f).fillMaxHeight().background(Panel, RoundedCornerShape(10.dp)).padding(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(Modifier.fillMaxWidth().height(32.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Key("DECK ${deck.label} ${if (deck.eq10Enabled) "ON" else "OFF"}", color, deck.eq10Enabled, Modifier.width(96.dp).fillMaxHeight()) {
              onSetEnabled(i, !deck.eq10Enabled)
            }
            Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Eq10Preset.entries.forEach { preset ->
                Key(preset.label, color, deck.eq10Preset == preset, Modifier.width(78.dp).fillMaxHeight()) { onApplyPreset(i, preset) }
              }
            }
          }
          Row(Modifier.weight(1f).fillMaxWidth()) {
            EQ_10_BAND_LABELS.forEachIndexed { band, label ->
              val db = deck.eq10Bands.getOrElse(band) { 0f }
              Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%+.0f".format(db), color = color, fontSize = 9.sp)
                Fader(db, -12f..12f, color, Modifier.weight(1f).fillMaxWidth(), 0f) { onSetBand(i, band, it) }
                Text(label.removeSuffix("Hz"), color = Muted, fontSize = 9.sp)
              }
            }
          }
        }
      }
    }
    Text("Double-tap a fader to return it to zero.", color = Muted, fontSize = 10.sp)
  }
}
