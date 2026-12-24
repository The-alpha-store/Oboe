package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SamplerPadOverlay(
  visible: Boolean,
  pads: List<SamplerPadUiState>,
  activeMask: Int,
  samplerVolume: Float,
  onTriggerPad: (Int) -> Unit,
  onImportPad: (Int) -> Unit,
  onVolumeChange: (Float) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var bank by rememberSaveable { mutableStateOf(0) }
  Sheet(visible, "SAMPLER", Blue, onDismiss, modifier) {
    Row(Modifier.fillMaxWidth().height(36.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
      listOf("BANK A", "BANK B", "BANK C").forEachIndexed { index, name ->
        Key(name, Blue, bank == index, Modifier.width(86.dp).fillMaxHeight()) { bank = index }
      }
      Spacer(Modifier.weight(1f))
      Text("VOLUME", color = Muted, fontSize = 10.sp)
      Slide(samplerVolume, 0f..1.2f, Blue, Modifier.width(220.dp).fillMaxHeight(), onVolumeChange)
    }
    pads.drop(bank * 8).take(8).chunked(4).forEach { row ->
      Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        row.forEach { pad ->
          val color = runCatching { Color(android.graphics.Color.parseColor(pad.colorHex)) }.getOrDefault(Blue)
          val playing = activeMask and (1 shl pad.padIndex) != 0
          val shape = RoundedCornerShape(12.dp)
          Box(
            Modifier.weight(1f).fillMaxHeight().clip(shape)
              .background(if (playing) color else Panel)
              .border(2.dp, if (pad.isLoaded) color else Line, shape)
              .combinedClickable(
                onClick = { if (pad.isLoaded) onTriggerPad(pad.padIndex) else onImportPad(pad.padIndex) },
                onLongClick = { onImportPad(pad.padIndex) },
              )
              .padding(8.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              if (pad.isLoaded) pad.label else "+ ADD SOUND",
              color = if (playing) Color.Black else if (pad.isLoaded) Color.White else Muted,
              fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
    Text("Tap to play. Long-press to replace the sound.", color = Muted, fontSize = 10.sp)
  }
}
