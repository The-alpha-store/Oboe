package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.SamplerPadUiState
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private fun padColorFromHex(hex: String, fallback: Color): Color =
  runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)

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
  BackHandler(enabled = visible) { onDismiss() }

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn() + slideInVertically { it / 2 },
    exit = fadeOut() + slideOutVertically { it / 2 },
    modifier = modifier,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(Color(0xF00B0E14))
          .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
          .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Header + Master Sampler Volume slider
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column {
          Text(
            text = "ONE-SHOT SAMPLER BANK",
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp, letterSpacing = 1.sp),
            color = TextPrimary,
          )
          Text(
            text = "Tap to trigger · Long-press pad to load local WAV/MP3 · Recorded with master mix",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
            color = TextMuted,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "SAMPLER VOL ${(samplerVolume * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
            color = DeckBAmber,
          )
          Slider(
            value = samplerVolume,
            onValueChange = onVolumeChange,
            valueRange = 0f..1.2f,
            colors =
              SliderDefaults.colors(
                thumbColor = DeckBAmber,
                activeTrackColor = DeckBAmber,
                inactiveTrackColor = HairlineBorder,
              ),
            modifier = Modifier.width(120.dp).height(24.dp).testTag("sampler_volume_slider"),
          )
          IconButton(onClick = onDismiss, modifier = Modifier.testTag("sampler_overlay_close")) {
            Icon(Icons.Filled.Close, contentDescription = "Close Sampler", tint = TextSecondary, modifier = Modifier.size(18.dp))
          }
        }
      }

      // 8-pad grid (2 rows x 4 pads)
      var bank by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(0) }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("BANK A", "BANK B", "BANK C").forEachIndexed { i, n ->
          androidx.compose.material3.FilterChip(selected = bank == i, onClick = { bank = i }, label = { Text(n) })
        }
      }
      val rows = pads.drop(bank * 8).take(8).chunked(4)
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { rowPads ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            rowPads.forEach { pad ->
              val isPlaying = (activeMask and (1 shl pad.padIndex)) != 0
              val accent = padColorFromHex(pad.colorHex, DeckACyan)
              Box(
                modifier =
                  Modifier.weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                      when {
                        isPlaying -> accent.copy(alpha = 0.42f)
                        pad.isLoaded -> ControlWell
                        else -> ConsoleBackground
                      }
                    )
                    .border(
                      width = if (isPlaying) 1.6.dp else 1.dp,
                      color =
                        when {
                          isPlaying -> accent
                          pad.isLoaded -> accent.copy(alpha = 0.65f)
                          else -> HairlineSubtle
                        },
                      shape = RoundedCornerShape(8.dp),
                    )
                    .combinedClickable(
                      onClick = {
                        if (pad.isLoaded) onTriggerPad(pad.padIndex) else onImportPad(pad.padIndex)
                      },
                      onLongClick = { onImportPad(pad.padIndex) },
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("sampler_pad_${pad.padIndex}"),
              ) {
                Row(
                  modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "PAD ${pad.padIndex % 8 + 1}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
                    color = TextMuted,
                  )
                  Box(
                    modifier =
                      Modifier.size(6.dp)
                        .clip(CircleShape)
                        .background(
                          when {
                            isPlaying -> accent
                            pad.isCustom -> DeckBAmber
                            pad.isLoaded -> accent.copy(alpha = 0.55f)
                            else -> HairlineSubtle
                          }
                        )
                  )
                }

                Text(
                  text = if (pad.isLoaded) pad.label else "TAP TO LOAD",
                  style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                  color = if (pad.isLoaded) (if (isPlaying) TextPrimary else accent) else TextMuted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.align(Alignment.BottomStart),
                )
              }
            }
          }
        }
      }
    }
  }
}
