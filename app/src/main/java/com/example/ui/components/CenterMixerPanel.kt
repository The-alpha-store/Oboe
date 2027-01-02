package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.DeckUiState
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckACyanContainer
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.DeckBAmberContainer
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.DeckSurfaceRaised
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Center 2-channel hardware mixer strip: Gain/3-band EQ/Filter knobs, twin LED VU meters,
 * channel A/B + Master volume faders, FX/EQ/Sampler overlay triggers, crossfader, and Auto-Fade.
 */
@Composable
fun CenterMixerPanel(
  deckA: DeckUiState,
  deckB: DeckUiState,
  crossfader: Float,
  masterVolume: Float,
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
  onMasterVolume: (Float) -> Unit,
  onCrossfaderChange: (Float) -> Unit,
  fxOpen: Boolean,
  fxActive: Boolean,
  eqOpen: Boolean,
  eqActive: Boolean,
  samplerOpen: Boolean,
  autoFadeActive: Boolean,
  autoFadeDurationSec: Int,
  onToggleFx: () -> Unit,
  onToggleEq: () -> Unit,
  onToggleSampler: () -> Unit,
  onAutoFade: () -> Unit,
  onCycleAutoFadeDuration: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(
    modifier =
      modifier
        .clip(RoundedCornerShape(10.dp))
        .brushedMetalSurface(
          topColor = DeckSurfaceRaised,
          midColor = DeckSurface,
          bottomColor = ControlWell,
        )
        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
        .padding(horizontal = 4.dp, vertical = 3.dp),
  ) {
    val compact = maxHeight < 330.dp
    val knobSize = if (compact) 21.dp else if (maxHeight < 365.dp) 24.dp else 27.dp
    val faderHeight = if (compact) 58.dp else if (maxHeight < 365.dp) 68.dp else 78.dp
    val chipHeight = if (compact) 23.dp else 26.dp
    val xfaderHeight = if (compact) 30.dp else 34.dp
    val fadeBtnHeight = if (compact) 24.dp else 28.dp

    Column(
      modifier = Modifier.fillMaxWidth().fillMaxHeight(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 3.dp),
    ) {
      // Channel header badges
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "A",
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.ExtraBold),
          color = DeckACyan,
        )
        Text(
          text = "MIXER",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp, letterSpacing = 0.8.sp),
          color = TextMuted,
        )
        Text(
          text = "B",
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.ExtraBold),
          color = DeckBAmber,
        )
      }

      // Channel knobs (GAIN, HI, MID, LO, FLT) + center twin stereo VU meters
      Row(
        modifier = Modifier.fillMaxWidth().weight(1f),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier.weight(1f).fillMaxHeight(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.SpaceEvenly,
        ) {
          KnobColumn("GAIN", deckA.gain, 0f..2f, onGainA, 1f, DeckACyan, "deck_a_gain_knob", knobSize, true, Modifier.weight(1f))
          KnobColumn("HI", deckA.eqHighDb, -12f..12f, onHighA, 0f, DeckACyan, "deck_a_eq_high_knob", knobSize, true, Modifier.weight(1f))
          KnobColumn("MID", deckA.eqMidDb, -12f..12f, onMidA, 0f, DeckACyan, "deck_a_eq_mid_knob", knobSize, true, Modifier.weight(1f))
          KnobColumn("LO", deckA.eqLowDb, -12f..12f, onLowA, 0f, DeckACyan, "deck_a_eq_low_knob", knobSize, true, Modifier.weight(1f))
          KnobColumn("FLT", deckA.filterKnob, -1f..1f, onFilterA, 0f, DeckACyan, "deck_a_filter_knob", knobSize, true, Modifier.weight(1f))
        }

        // Twin vertical LED VU meters
        Row(
          modifier = Modifier.fillMaxHeight().padding(vertical = 6.dp, horizontal = 2.dp),
          horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        ) {
          VerticalLedVuMeter(
            peakL = deckA.peakHoldL,
            peakR = deckA.peakHoldR,
            rmsL = deckA.rmsL,
            rmsR = deckA.rmsR,
            segments = if (compact) 12 else 14,
            modifier = Modifier.width(8.dp),
          )
          VerticalLedVuMeter(
            peakL = deckB.peakHoldL,
            peakR = deckB.peakHoldR,
            rmsL = deckB.rmsL,
            rmsR = deckB.rmsR,
            segments = if (compact) 12 else 14,
            modifier = Modifier.width(8.dp),
          )
        }

        Column(
          modifier = Modifier.weight(1f).fillMaxHeight(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.SpaceEvenly,
        ) {
          KnobColumn("GAIN", deckB.gain, 0f..2f, onGainB, 1f, DeckBAmber, "deck_b_gain_knob", knobSize, true, Modifier.weight(1f))
          KnobColumn("HI", deckB.eqHighDb, -12f..12f, onHighB, 0f, DeckBAmber, "deck_b_eq_high_knob", knobSize, true, Modifier.weight(1f))
          KnobColumn("MID", deckB.eqMidDb, -12f..12f, onMidB, 0f, DeckBAmber, "deck_b_eq_mid_knob", knobSize, true, Modifier.weight(1f))
          KnobColumn("LO", deckB.eqLowDb, -12f..12f, onLowB, 0f, DeckBAmber, "deck_b_eq_low_knob", knobSize, true, Modifier.weight(1f))
          KnobColumn("FLT", deckB.filterKnob, -1f..1f, onFilterB, 0f, DeckBAmber, "deck_b_filter_knob", knobSize, true, Modifier.weight(1f))
        }
      }

      // Channel A + Master + Channel B vertical faders
      Row(
        modifier = Modifier.fillMaxWidth().height(faderHeight).padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Bottom,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
          VerticalFader(
            value = deckA.volume,
            valueRange = 0f..1f,
            onValueChange = onVolumeA,
            defaultValue = 0.85f,
            accentColor = DeckACyan,
            testTag = "deck_a_volume_fader",
            tickCount = 7,
            modifier = Modifier.width(34.dp).weight(1f),
          )
          Text("CH A", style = MaterialTheme.typography.labelSmall.copy(fontSize = 5.8.sp, lineHeight = 7.sp), color = DeckACyan)
        }
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.weight(0.92f).fillMaxHeight(),
        ) {
          VerticalFader(
            value = masterVolume,
            valueRange = 0f..1.2f,
            onValueChange = onMasterVolume,
            defaultValue = 0.9f,
            accentColor = MeterGreen,
            testTag = "mixer_master_fader",
            tickCount = 7,
            modifier = Modifier.width(30.dp).weight(1f),
          )
          Text("MSTR", style = MaterialTheme.typography.labelSmall.copy(fontSize = 5.8.sp, lineHeight = 7.sp), color = MeterGreen)
        }
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
          VerticalFader(
            value = deckB.volume,
            valueRange = 0f..1f,
            onValueChange = onVolumeB,
            defaultValue = 0.85f,
            accentColor = DeckBAmber,
            testTag = "deck_b_volume_fader",
            tickCount = 7,
            modifier = Modifier.width(34.dp).weight(1f),
          )
          Text("CH B", style = MaterialTheme.typography.labelSmall.copy(fontSize = 5.8.sp, lineHeight = 7.sp), color = DeckBAmber)
        }
      }

      // Overlay panel toggle row (FX / EQ / PAD)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MixerToggleChip(
          label = "FX",
          selected = fxOpen,
          indicatorActive = fxActive,
          accentColor = DeckACyan,
          containerColor = DeckACyanContainer,
          onClick = onToggleFx,
          testTag = "mixer_fx_toggle",
          height = chipHeight,
          modifier = Modifier.weight(1f),
        )
        MixerToggleChip(
          label = "EQ",
          selected = eqOpen,
          indicatorActive = eqActive,
          accentColor = DeckACyan,
          containerColor = DeckACyanContainer,
          onClick = onToggleEq,
          testTag = "mixer_eq_toggle",
          height = chipHeight,
          modifier = Modifier.weight(1f),
        )
        MixerToggleChip(
          label = "PAD",
          selected = samplerOpen,
          indicatorActive = false,
          accentColor = DeckBAmber,
          containerColor = DeckBAmberContainer,
          onClick = onToggleSampler,
          testTag = "mixer_sampler_toggle",
          height = chipHeight,
          modifier = Modifier.weight(1f),
        )
      }

      // Crossfader row
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Text(
          text = "A",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
          color = DeckACyan,
        )
        HorizontalCrossfader(
          value = crossfader,
          onValueChange = onCrossfaderChange,
          leftAccent = DeckACyan,
          rightAccent = DeckBAmber,
          testTag = "mixer_crossfader",
          modifier = Modifier.weight(1f).height(xfaderHeight),
        )
        Text(
          text = "B",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
          color = DeckBAmber,
        )
      }

      // Auto-Fade action bar + duration cycle pill
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .height(fadeBtnHeight)
              .clip(RoundedCornerShape(5.dp))
              .background(if (autoFadeActive) DeckBAmberContainer else ControlWell)
              .border(
                1.dp,
                if (autoFadeActive) DeckBAmber else HairlineBorder,
                RoundedCornerShape(5.dp),
              )
              .testTag("mixer_auto_fade_button")
              .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = DeckBAmber),
                onClick = onAutoFade,
              ),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = if (autoFadeActive) "FADING…" else "AUTO FADE",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.2.sp, letterSpacing = 0.35.sp),
            color = if (autoFadeActive) DeckBAmber else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Clip,
          )
        }

        Box(
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .width(30.dp)
              .height(fadeBtnHeight)
              .clip(RoundedCornerShape(5.dp))
              .background(ControlWell)
              .border(1.dp, HairlineSubtle, RoundedCornerShape(5.dp))
              .testTag("mixer_auto_fade_duration")
              .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = DeckACyan),
                onClick = onCycleAutoFadeDuration,
              ),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "${autoFadeDurationSec}s",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.6.sp),
            color = TextPrimary,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun MixerToggleChip(
  label: String,
  selected: Boolean,
  indicatorActive: Boolean,
  accentColor: Color,
  containerColor: Color,
  onClick: () -> Unit,
  testTag: String,
  height: androidx.compose.ui.unit.Dp,
  modifier: Modifier = Modifier,
) {
  val bg = if (selected) containerColor else ControlWell
  val border = if (selected || indicatorActive) accentColor else HairlineBorder
  val fg = if (selected || indicatorActive) accentColor else TextSecondary

  Box(
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .height(height)
        .clip(RoundedCornerShape(5.dp))
        .background(bg)
        .border(1.dp, border, RoundedCornerShape(5.dp))
        .testTag(testTag)
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = ripple(bounded = true, color = accentColor),
          onClick = onClick,
        ),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.8.sp, fontWeight = FontWeight.Bold),
      color = fg,
      maxLines = 1,
    )
  }
}
