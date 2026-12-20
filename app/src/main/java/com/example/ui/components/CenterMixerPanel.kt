package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.DeckUiState
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.TextMuted

@Composable
fun CenterMixerPanel(
  deckA: DeckUiState,
  deckB: DeckUiState,
  crossfader: Float,
  onGainA: (Float) -> Unit,
  onHighA: (Float) -> Unit,
  onMidA: (Float) -> Unit,
  onLowA: (Float) -> Unit,
  onFilterA: (Float) -> Unit,
  onVolumeA: (Float) -> Unit,
  onGainB: (Float) -> Unit,
  onHighB: (Float) -> Unit,
  onMidB: (Float) -> Unit,
  onLowB: (Float) -> Unit,
  onFilterB: (Float) -> Unit,
  onVolumeB: (Float) -> Unit,
  onCrossfaderChange: (Float) -> Unit,
  fxOpen: Boolean = false,
  fxActive: Boolean = false,
  eqOpen: Boolean = false,
  eqActive: Boolean = false,
  samplerOpen: Boolean = false,
  autoFadeActive: Boolean = false,
  autoFadeDurationSec: Int = 6,
  onToggleFx: () -> Unit = {},
  onToggleEq: () -> Unit = {},
  onToggleSampler: () -> Unit = {},
  onAutoFade: () -> Unit = {},
  onCycleAutoFadeDuration: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(
    modifier =
      modifier
        .fillMaxHeight()
        .clip(RoundedCornerShape(10.dp))
        .brushedMetalSurface()
        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
        .padding(horizontal = 6.dp, vertical = 5.dp),
  ) {
    // Adapt knob diameter smoothly to landscape viewport height (360dp phone vs tablet).
    val knobSize =
      when {
        maxHeight < 310.dp -> 21.dp
        maxHeight < 360.dp -> 23.dp
        else -> 26.dp
      }

    Column(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.SpaceBetween,
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // Channel headers A | [EQ] [FX] [PAD] | B
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("A", style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp, lineHeight = 14.sp), color = DeckACyan)
        Row(horizontalArrangement = Arrangement.spacedBy(2.5.dp), verticalAlignment = Alignment.CenterVertically) {
          Surface(
            onClick = onToggleEq,
            shape = RoundedCornerShape(4.dp),
            color =
              when {
                eqOpen -> DeckACyan
                eqActive -> DeckACyan.copy(alpha = 0.25f)
                else -> ControlWell
              },
            border = BorderStroke(0.8.dp, if (eqOpen || eqActive) DeckACyan else HairlineBorder),
            modifier = Modifier.height(18.dp).testTag("toggle_eq10_button"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
              Text(
                text = "EQ",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp),
                color = if (eqOpen) ConsoleBackground else if (eqActive) DeckACyan else TextMuted,
              )
            }
          }
          Surface(
            onClick = onToggleFx,
            shape = RoundedCornerShape(4.dp),
            color =
              when {
                fxOpen -> DeckACyan
                fxActive -> DeckACyan.copy(alpha = 0.25f)
                else -> ControlWell
              },
            border = BorderStroke(0.8.dp, if (fxOpen || fxActive) DeckACyan else HairlineBorder),
            modifier = Modifier.height(18.dp).testTag("toggle_fx_strip_button"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
              Text(
                text = "FX",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp),
                color = if (fxOpen) ConsoleBackground else if (fxActive) DeckACyan else TextMuted,
              )
            }
          }
          Surface(
            onClick = onToggleSampler,
            shape = RoundedCornerShape(4.dp),
            color = if (samplerOpen) DeckBAmber else ControlWell,
            border = BorderStroke(0.8.dp, if (samplerOpen) DeckBAmber else HairlineBorder),
            modifier = Modifier.height(18.dp).testTag("toggle_sampler_button"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
              Text(
                text = "PAD",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp),
                color = if (samplerOpen) ConsoleBackground else TextMuted,
              )
            }
          }
        }
        Text("B", style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp, lineHeight = 14.sp), color = DeckBAmber)
      }

      // Upper DSP section: [VU A] [Knobs A] | [Knobs B] [VU B]
      Row(
        modifier = Modifier.weight(1.48f).fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        VerticalLedVuMeter(
          peakL = deckA.peakHoldL,
          peakR = deckA.peakHoldR,
          rmsL = deckA.rmsL,
          rmsR = deckA.rmsR,
          segments = 20,
          modifier = Modifier.width(14.dp).padding(vertical = 2.dp),
        )

        Column(
          modifier = Modifier.fillMaxHeight(),
          verticalArrangement = Arrangement.SpaceEvenly,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          KnobColumn("GAIN", deckA.gain, 0f..2f, onGainA, 1f, DeckACyan, "mixer_gain_a", knobSize)
          KnobColumn("HIGH", deckA.eqHighDb, -24f..6f, onHighA, 0f, DeckACyan, "mixer_high_a", knobSize, bipolar = false)
          KnobColumn("MID", deckA.eqMidDb, -24f..6f, onMidA, 0f, DeckACyan, "mixer_mid_a", knobSize, bipolar = false)
          KnobColumn("LOW", deckA.eqLowDb, -24f..6f, onLowA, 0f, DeckACyan, "mixer_low_a", knobSize, bipolar = false)
          KnobColumn("LPF/HPF", deckA.filterKnob, -1f..1f, onFilterA, 0f, DeckACyan, "mixer_filter_a", knobSize, bipolar = true)
        }

        // Subtle vertical center groove separating channel strips A and B.
        Box(
          modifier = Modifier.width(0.75.dp).fillMaxHeight(0.88f).border(0.4.dp, HairlineSubtle)
        )

        Column(
          modifier = Modifier.fillMaxHeight(),
          verticalArrangement = Arrangement.SpaceEvenly,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          KnobColumn("GAIN", deckB.gain, 0f..2f, onGainB, 1f, DeckBAmber, "mixer_gain_b", knobSize)
          KnobColumn("HIGH", deckB.eqHighDb, -24f..6f, onHighB, 0f, DeckBAmber, "mixer_high_b", knobSize, bipolar = false)
          KnobColumn("MID", deckB.eqMidDb, -24f..6f, onMidB, 0f, DeckBAmber, "mixer_mid_b", knobSize, bipolar = false)
          KnobColumn("LOW", deckB.eqLowDb, -24f..6f, onLowB, 0f, DeckBAmber, "mixer_low_b", knobSize, bipolar = false)
          KnobColumn("LPF/HPF", deckB.filterKnob, -1f..1f, onFilterB, 0f, DeckBAmber, "mixer_filter_b", knobSize, bipolar = true)
        }

        VerticalLedVuMeter(
          peakL = deckB.peakHoldL,
          peakR = deckB.peakHoldR,
          rmsL = deckB.rmsL,
          rmsR = deckB.rmsR,
          segments = 20,
          modifier = Modifier.width(14.dp).padding(vertical = 2.dp),
        )
      }

      HorizontalDivider(color = HairlineSubtle, thickness = 0.8.dp)

      // Channel vertical volume faders
      Row(
        modifier = Modifier.weight(0.68f).fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        VerticalFader(
          value = deckA.volume,
          valueRange = 0f..1f,
          onValueChange = onVolumeA,
          defaultValue = 0.85f,
          accentColor = DeckACyan,
          testTag = "deck_a_volume_slider",
          modifier = Modifier.width(34.dp).fillMaxHeight(),
          tickCount = 7,
        )
        VerticalFader(
          value = deckB.volume,
          valueRange = 0f..1f,
          onValueChange = onVolumeB,
          defaultValue = 0.85f,
          accentColor = DeckBAmber,
          testTag = "deck_b_volume_slider",
          modifier = Modifier.width(34.dp).fillMaxHeight(),
          tickCount = 7,
        )
      }

      // Bottom horizontal equal-power Crossfader
      Row(
        modifier = Modifier.fillMaxWidth().height(26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Text("A", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = DeckACyan)
        HorizontalCrossfader(
          value = crossfader,
          onValueChange = onCrossfaderChange,
          leftAccent = DeckACyan,
          rightAccent = DeckBAmber,
          testTag = "crossfader_slider",
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        Text("B", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = DeckBAmber)
      }

      Spacer(modifier = Modifier.height(2.dp))
      Row(
        modifier = Modifier.fillMaxWidth().height(17.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          onClick = onAutoFade,
          shape = RoundedCornerShape(4.dp),
          color = if (autoFadeActive) DeckBAmber else ControlWell,
          border = BorderStroke(0.8.dp, if (autoFadeActive) DeckBAmber else HairlineBorder),
          modifier = Modifier.weight(1f).fillMaxHeight().testTag("auto_fade_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = if (autoFadeActive) "FADING..." else "AUTO FADE",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp),
              color = if (autoFadeActive) ConsoleBackground else TextMuted,
              maxLines = 1,
            )
          }
        }
        Surface(
          onClick = onCycleAutoFadeDuration,
          shape = RoundedCornerShape(4.dp),
          color = ControlWell,
          border = BorderStroke(0.8.dp, HairlineSubtle),
          modifier = Modifier.width(26.dp).fillMaxHeight().testTag("auto_fade_duration_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = "${autoFadeDurationSec}s",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp),
              color = DeckBAmber,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}
