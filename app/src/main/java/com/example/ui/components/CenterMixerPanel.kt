package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Center 2-channel hardware mixer strip: Gain/3-band EQ/Filter knobs, twin LED VU meters,
 * channel volume faders, FX/EQ/Sampler overlay triggers, crossfader, and Auto-Fade controls.
 */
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
  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(10.dp))
        .brushedMetalSurface(
          topColor = DeckSurfaceRaised,
          midColor = DeckSurface,
          bottomColor = ControlWell,
        )
        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
        .padding(horizontal = 4.dp, vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    // Channel header badges
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "A",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
        color = DeckACyan,
      )
      Text(
        text = "MIXER",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, letterSpacing = 0.8.sp),
        color = TextMuted,
      )
      Text(
        text = "B",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
        color = DeckBAmber,
      )
    }

    // Channel knobs + center twin stereo VU meters
    Row(
      modifier = Modifier.fillMaxWidth().weight(1f),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Deck A EQ column
      Column(
        modifier = Modifier.weight(1f).fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
      ) {
        KnobColumn(
          label = "GAIN",
          value = deckA.gain,
          valueRange = 0f..2f,
          onValueChange = onGainA,
          defaultValue = 1f,
          accentColor = DeckACyan,
          testTag = "deck_a_gain_knob",
          knobSize = 24.dp,
          bipolar = true,
        )
        KnobColumn(
          label = "HIGH",
          value = deckA.eqHighDb,
          valueRange = -12f..12f,
          onValueChange = onHighA,
          defaultValue = 0f,
          accentColor = DeckACyan,
          testTag = "deck_a_eq_high_knob",
          knobSize = 24.dp,
          bipolar = true,
        )
        KnobColumn(
          label = "MID",
          value = deckA.eqMidDb,
          valueRange = -12f..12f,
          onValueChange = onMidA,
          defaultValue = 0f,
          accentColor = DeckACyan,
          testTag = "deck_a_eq_mid_knob",
          knobSize = 24.dp,
          bipolar = true,
        )
        KnobColumn(
          label = "LOW",
          value = deckA.eqLowDb,
          valueRange = -12f..12f,
          onValueChange = onLowA,
          defaultValue = 0f,
          accentColor = DeckACyan,
          testTag = "deck_a_eq_low_knob",
          knobSize = 24.dp,
          bipolar = true,
        )
        KnobColumn(
          label = "FLT",
          value = deckA.filterKnob,
          valueRange = -1f..1f,
          onValueChange = onFilterA,
          defaultValue = 0f,
          accentColor = DeckACyan,
          testTag = "deck_a_filter_knob",
          knobSize = 24.dp,
          bipolar = true,
        )
      }

      // Twin vertical LED VU meters
      Row(
        modifier = Modifier.fillMaxHeight().padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        VerticalLedVuMeter(
          peakL = deckA.peakHoldL,
          peakR = deckA.peakHoldR,
          rmsL = deckA.rmsL,
          rmsR = deckA.rmsR,
          segments = 14,
          modifier = Modifier.width(8.dp),
        )
        VerticalLedVuMeter(
          peakL = deckB.peakHoldL,
          peakR = deckB.peakHoldR,
          rmsL = deckB.rmsL,
          rmsR = deckB.rmsR,
          segments = 14,
          modifier = Modifier.width(8.dp),
        )
      }

      // Deck B EQ column
      Column(
        modifier = Modifier.weight(1f).fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
      ) {
        KnobColumn(
          label = "GAIN",
          value = deckB.gain,
          valueRange = 0f..2f,
          onValueChange = onGainB,
          defaultValue = 1f,
          accentColor = DeckBAmber,
          testTag = "deck_b_gain_knob",
          knobSize = 24.dp,
          bipolar = true,
        )
        KnobColumn(
          label = "HIGH",
          value = deckB.eqHighDb,
          valueRange = -12f..12f,
          onValueChange = onHighB,
          defaultValue = 0f,
          accentColor = DeckBAmber,
          testTag = "deck_b_eq_high_knob",
          knobSize = 24.dp,
          bipolar = true,
        )
        KnobColumn(
          label = "MID",
          value = deckB.eqMidDb,
          valueRange = -12f..12f,
          onValueChange = onMidB,
          defaultValue = 0f,
          accentColor = DeckBAmber,
          testTag = "deck_b_eq_mid_knob",
          knobSize = 24.dp,
          bipolar = true,
        )
        KnobColumn(
          label = "LOW",
          value = deckB.eqLowDb,
          valueRange = -12f..12f,
          onValueChange = onLowB,
          defaultValue = 0f,
          accentColor = DeckBAmber,
          testTag = "deck_b_eq_low_knob",
          knobSize = 24.dp,
          bipolar = true,
        )
        KnobColumn(
          label = "FLT",
          value = deckB.filterKnob,
          valueRange = -1f..1f,
          onValueChange = onFilterB,
          defaultValue = 0f,
          accentColor = DeckBAmber,
          testTag = "deck_b_filter_knob",
          knobSize = 24.dp,
          bipolar = true,
        )
      }
    }

    // Channel volume faders
    Row(
      modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      VerticalFader(
        value = deckA.volume,
        valueRange = 0f..1f,
        onValueChange = onVolumeA,
        defaultValue = 0.85f,
        accentColor = DeckACyan,
        testTag = "deck_a_volume_fader",
        tickCount = 7,
        modifier = Modifier.width(34.dp).fillMaxHeight(),
      )
      VerticalFader(
        value = deckB.volume,
        valueRange = 0f..1f,
        onValueChange = onVolumeB,
        defaultValue = 0.85f,
        accentColor = DeckBAmber,
        testTag = "deck_b_volume_fader",
        tickCount = 7,
        modifier = Modifier.width(34.dp).fillMaxHeight(),
      )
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
        modifier = Modifier.weight(1f).height(30.dp),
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
            .height(22.dp)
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
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp, letterSpacing = 0.35.sp),
          color = if (autoFadeActive) DeckBAmber else TextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Clip,
        )
      }

      Box(
        modifier =
          Modifier
            .minimumInteractiveComponentSize()
            .width(28.dp)
            .height(22.dp)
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
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
          color = TextPrimary,
          maxLines = 1,
        )
      }
    }
    Spacer(modifier = Modifier.height(1.dp))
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
  modifier: Modifier = Modifier,
) {
  val bg = if (selected) containerColor else ControlWell
  val border = if (selected || indicatorActive) accentColor else HairlineBorder
  val fg = if (selected || indicatorActive) accentColor else TextSecondary

  Box(
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .height(22.dp)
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
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, fontWeight = FontWeight.Bold),
      color = fg,
      maxLines = 1,
    )
  }
}
