package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.DeckUiState
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.DeckSurfaceRaised
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MeterClipRed
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.MeterYellow
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.abs

private fun parseCueColor(hex: String): Color {
  return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Cyan)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeckCard(
  state: DeckUiState,
  accentColor: Color,
  accentContainer: Color,
  isHarmonicMatch: Boolean,
  canSyncToOtherDeck: Boolean,
  onLoadClick: () -> Unit,
  onPlayPauseClick: () -> Unit,
  onCueClick: () -> Unit,
  onSyncClick: () -> Unit,
  onKeyLockClick: () -> Unit,
  onHotCueTap: (Int) -> Unit,
  onHotCueLongPress: (Int) -> Unit,
  onLoopInClick: () -> Unit,
  onLoopOutClick: () -> Unit,
  onAutoLoopClick: (Int) -> Unit,
  onExitLoopClick: () -> Unit,
  onSeekPreview: (Float) -> Unit,
  onSeekCommit: (Float) -> Unit,
  onVolumeChange: (Float) -> Unit,
  onPitchChange: (Float) -> Unit,
  onEqLowChange: (Float) -> Unit,
  onEqMidChange: (Float) -> Unit,
  onEqHighChange: (Float) -> Unit,
  onFilterChange: (Float) -> Unit,
  onResetEqAndFilter: () -> Unit,
  onDismissError: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val deckTag = if (state.deckIndex == 0) "deck_a" else "deck_b"
  val durationMs = (state.durationSeconds * 1000f).coerceAtLeast(1f)

  val cueMarkers =
    if (state.isLoaded && state.durationSeconds > 0f) {
      state.hotCues.map { cue ->
        CueMarker(
          fraction = (cue.positionMs / durationMs).coerceIn(0f, 1f),
          color = parseCueColor(cue.colorHex),
        )
      }
    } else {
      emptyList()
    }

  val loopStartFrac = state.loopInMs?.let { (it / durationMs).coerceIn(0f, 1f) }
  val loopEndFrac = state.loopOutMs?.let { (it / durationMs).coerceIn(0f, 1f) }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .border(
          width = 1.dp,
          color = if (state.isPlaying) accentColor.copy(alpha = 0.55f) else HairlineBorder,
          shape = RoundedCornerShape(16.dp),
        ),
    shape = RoundedCornerShape(16.dp),
    color = DeckSurface,
    tonalElevation = 2.dp,
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      // Header row: deck badge, track title, LOAD button
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.clip(RoundedCornerShape(6.dp))
              .background(accentContainer)
              .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
              .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
          Text(
            text = state.label,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
          )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text =
              when {
                state.isLoading -> stringResource(R.string.loading_track)
                state.trackName != null -> state.trackName
                else -> stringResource(R.string.no_track_loaded)
              },
            style = MaterialTheme.typography.titleMedium,
            color = if (state.trackName != null) TextPrimary else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              when {
                state.isLoaded && !state.trackArtist.isNullOrBlank() ->
                  "${state.trackArtist} • ${String.format(Locale.US, "%.1f kHz", state.trackSampleRate / 1000f)}"
                state.isLoaded && state.trackSampleRate > 0 ->
                  String.format(Locale.US, "%.1f kHz • STEREO", state.trackSampleRate / 1000f)
                else -> stringResource(R.string.tap_load_hint)
              },
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Spacer(modifier = Modifier.width(8.dp))

        OutlinedButton(
          onClick = onLoadClick,
          enabled = !state.isLoading,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
          modifier = Modifier.height(48.dp).testTag("${deckTag}_load_button"),
        ) {
          if (state.isLoading) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              color = accentColor,
              strokeWidth = 2.dp,
            )
          } else {
            Icon(
              imageVector = Icons.Filled.FolderOpen,
              contentDescription = stringResource(R.string.load_file),
              tint = accentColor,
              modifier = Modifier.size(18.dp),
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.load_file),
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
          )
        }
      }

      // Analysis readout bar: Live BPM, Camelot key, SYNC & Key Lock hook
      Spacer(modifier = Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        // BPM pill
        val bpmText =
          when {
            state.isAnalyzing -> stringResource(R.string.analyzing_badge)
            state.effectiveBpm != null -> String.format(Locale.US, "%.1f BPM", state.effectiveBpm)
            else -> stringResource(R.string.bpm_unknown)
          }
        MetadataChip(
          text = bpmText,
          accent = if (state.bpm != null) accentColor else TextMuted,
          highlighted = state.isAnalyzing,
        )

        // Camelot Key pill
        val keyText = state.musicalKey ?: stringResource(R.string.key_unknown)
        MetadataChip(
          text = keyText,
          accent =
            when {
              isHarmonicMatch -> MeterGreen
              state.musicalKey != null -> TextPrimary
              else -> TextMuted
            },
          highlighted = isHarmonicMatch,
        )

        Spacer(modifier = Modifier.weight(1f))

        // Key Lock / Master Tempo hook toggle
        OutlinedButton(
          onClick = onKeyLockClick,
          enabled = state.isLoaded,
          shape = RoundedCornerShape(8.dp),
          border =
            BorderStroke(
              1.dp,
              if (state.keyLockEnabled) MeterGreen else HairlineBorder,
            ),
          contentPadding = PaddingValues(horizontal = 8.dp),
          modifier = Modifier.height(48.dp).testTag("${deckTag}_key_lock_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = stringResource(R.string.key_lock_desc),
            tint = if (state.keyLockEnabled) MeterGreen else TextSecondary,
            modifier = Modifier.size(15.dp),
          )
          Spacer(modifier = Modifier.width(3.dp))
          Text(
            text = stringResource(R.string.key_lock_label),
            style = MaterialTheme.typography.labelSmall,
            color = if (state.keyLockEnabled) MeterGreen else TextSecondary,
          )
        }

        // Beat SYNC button
        Button(
          onClick = onSyncClick,
          enabled = canSyncToOtherDeck && !state.isLoading,
          shape = RoundedCornerShape(8.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = accentContainer,
              contentColor = accentColor,
              disabledContainerColor = ControlWell,
              disabledContentColor = TextMuted,
            ),
          contentPadding = PaddingValues(horizontal = 10.dp),
          modifier =
            Modifier.height(48.dp)
              .border(
                1.dp,
                if (canSyncToOtherDeck) accentColor.copy(alpha = 0.6f) else HairlineSubtle,
                RoundedCornerShape(8.dp),
              )
              .testTag("${deckTag}_sync_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Sync,
            contentDescription = stringResource(R.string.sync_desc),
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.sync_label),
            style = MaterialTheme.typography.labelSmall,
          )
        }
      }

      // Error banner if decoding failed
      AnimatedVisibility(visible = state.errorMessage != null) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(top = 8.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(MeterClipRed.copy(alpha = 0.14f))
              .border(1.dp, MeterClipRed.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
              .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.error_decode_prefix, state.errorMessage.orEmpty()),
            style = MaterialTheme.typography.bodySmall,
            color = MeterClipRed,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = onDismissError,
            modifier = Modifier.testTag("${deckTag}_dismiss_error"),
          ) {
            Icon(
              imageVector = Icons.Filled.Close,
              contentDescription = "Dismiss error",
              tint = MeterClipRed,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      // Live waveform & interactive seek bar with cue pins and loop overlay
      WaveformProgressBar(
        peaks = state.waveformPeaks,
        progressFraction = state.progressFraction,
        accentColor = accentColor,
        enabled = state.isLoaded && !state.isLoading,
        onSeekPreview = onSeekPreview,
        onSeekCommit = onSeekCommit,
        contentDescriptionText = "${state.label} playback progress",
        testTag = "${deckTag}_waveform_scrubber",
        cueMarkers = cueMarkers,
        loopStartFraction = loopStartFrac,
        loopEndFraction = loopEndFrac,
        isLoopActive = state.isLoopActive,
      )

      Spacer(modifier = Modifier.height(6.dp))

      // Timecode + stereo pre-fader VU meter row
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = formatTimecode(state.positionSeconds),
          style = MaterialTheme.typography.labelMedium,
          color = if (state.isLoaded) TextPrimary else TextMuted,
        )

        StereoVuMeter(
          peakL = state.peakL,
          peakR = state.peakR,
          modifier = Modifier.weight(1f),
        )

        Text(
          text = formatTimecode(state.durationSeconds),
          style = MaterialTheme.typography.labelMedium,
          color = TextSecondary,
        )
      }

      Spacer(modifier = Modifier.height(10.dp))

      // Transport row: CUE, PLAY/PAUSE, and Volume slider
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onCueClick,
          enabled = state.isLoaded && !state.isLoading,
          shape = RoundedCornerShape(10.dp),
          contentPadding = PaddingValues(horizontal = 12.dp),
          modifier = Modifier.height(48.dp).testTag("${deckTag}_cue_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.SkipPrevious,
            contentDescription = stringResource(R.string.cue_desc),
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.cue_label),
            style = MaterialTheme.typography.labelMedium,
          )
        }

        Button(
          onClick = onPlayPauseClick,
          enabled = state.isLoaded && !state.isLoading,
          shape = RoundedCornerShape(10.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = if (state.isPlaying) accentColor else DeckSurfaceRaised,
              contentColor = if (state.isPlaying) ConsoleBackground else TextPrimary,
              disabledContainerColor = ControlWell,
              disabledContentColor = TextMuted,
            ),
          contentPadding = PaddingValues(horizontal = 16.dp),
          modifier = Modifier.height(48.dp).testTag("${deckTag}_play_pause_button"),
        ) {
          Icon(
            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription =
              stringResource(if (state.isPlaying) R.string.pause_desc else R.string.play_desc),
            modifier = Modifier.size(22.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = if (state.isPlaying) "PAUSE" else "PLAY",
            style = MaterialTheme.typography.labelMedium,
          )
        }

        Box(modifier = Modifier.weight(1f)) {
          HardwareSliderRow(
            label = stringResource(R.string.volume_label),
            valueText = String.format(Locale.US, "%d%%", (state.volume * 100f).toInt()),
            value = state.volume,
            valueRange = 0f..1f,
            onValueChange = onVolumeChange,
            accentColor = accentColor,
            onReset = { onVolumeChange(1.0f) },
            testTag = "${deckTag}_volume_slider",
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      // Hot Cues (Slots 1–4) + Loops section
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ControlWell)
            .border(1.dp, HairlineSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.hot_cues_label),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
          )
          Text(
            text = stringResource(R.string.hot_cue_hint),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted.copy(alpha = 0.75f),
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          for (slot in 1..4) {
            val cue = state.hotCueForSlot(slot)
            val isSet = cue != null
            val cueColor = if (cue != null) parseCueColor(cue.colorHex) else TextMuted
            Box(
              modifier =
                Modifier.weight(1f)
                  .height(48.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .background(if (isSet) cueColor.copy(alpha = 0.22f) else DeckSurface)
                  .border(
                    width = 1.dp,
                    color = if (isSet) cueColor else HairlineBorder,
                    shape = RoundedCornerShape(8.dp),
                  )
                  .combinedClickable(
                    enabled = state.isLoaded && !state.isLoading,
                    onClick = { onHotCueTap(slot) },
                    onLongClick = { onHotCueLongPress(slot) },
                  )
                  .testTag("${deckTag}_hot_cue_$slot"),
              contentAlignment = Alignment.Center,
            ) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                  text = "$slot",
                  style = MaterialTheme.typography.labelMedium,
                  color =
                    when {
                      !state.isLoaded -> TextMuted.copy(alpha = 0.5f)
                      isSet -> cueColor
                      else -> TextSecondary
                    },
                )
                Text(
                  text =
                    if (cue != null) formatShortCueTime(cue.positionMs) else "SET",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (isSet) TextPrimary else TextMuted.copy(alpha = 0.6f),
                )
              }
            }
          }
        }

        HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)

        // Loops strip: IN, OUT, 1/2/4/8 Auto-Loops, EXIT
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.loops_label),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
          )
          if (state.isLoopActive) {
            Text(
              text =
                if (state.activeLoopBeats != null) {
                  "LOOP ${state.activeLoopBeats}B ACTIVE"
                } else {
                  "LOOP ACTIVE"
                },
              style = MaterialTheme.typography.labelSmall,
              color = MeterGreen,
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          LoopPadButton(
            text = stringResource(R.string.loop_in),
            active = state.loopInMs != null && !state.isLoopActive,
            activeColor = MeterYellow,
            enabled = state.isLoaded && !state.isLoading,
            onClick = onLoopInClick,
            testTag = "${deckTag}_loop_in",
            modifier = Modifier.weight(1f),
          )
          LoopPadButton(
            text = stringResource(R.string.loop_out),
            active = state.isLoopActive && state.activeLoopBeats == null,
            activeColor = MeterGreen,
            enabled = state.isLoaded && !state.isLoading && state.loopInMs != null,
            onClick = onLoopOutClick,
            testTag = "${deckTag}_loop_out",
            modifier = Modifier.weight(1f),
          )
          for (beats in listOf(1, 2, 4, 8)) {
            LoopPadButton(
              text = "${beats}B",
              active = state.isLoopActive && state.activeLoopBeats == beats,
              activeColor = MeterGreen,
              enabled = state.isLoaded && !state.isLoading && state.bpm != null,
              onClick = { onAutoLoopClick(beats) },
              testTag = "${deckTag}_autoloop_$beats",
              modifier = Modifier.weight(0.85f),
            )
          }
          LoopPadButton(
            text = stringResource(R.string.loop_exit),
            active = false,
            activeColor = MeterClipRed,
            enabled = state.isLoopActive,
            onClick = onExitLoopClick,
            testTag = "${deckTag}_loop_exit",
            modifier = Modifier.weight(1.05f),
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
      HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)
      Spacer(modifier = Modifier.height(6.dp))

      // Pitch / Playback speed (0.5x to 2.0x)
      val pctDelta = (state.pitchRate - 1.0f) * 100f
      val pitchText =
        String.format(
          Locale.US,
          "%.2fx (%s%.1f%%)",
          state.pitchRate,
          if (pctDelta >= 0f) "+" else "",
          pctDelta,
        )
      HardwareSliderRow(
        label = stringResource(R.string.pitch_label),
        valueText = pitchText,
        value = state.pitchRate,
        valueRange = 0.5f..2.0f,
        centerValue = 1.0f,
        onValueChange = onPitchChange,
        onReset = { onPitchChange(1.0f) },
        accentColor = accentColor,
        testTag = "${deckTag}_pitch_slider",
      )

      Spacer(modifier = Modifier.height(6.dp))

      // Recessed DSP bay: 3-band EQ + Resonant LPF/HPF filter
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ControlWell)
            .border(1.dp, HairlineSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "3-BAND EQ  •  RESONANT FILTER",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
          )
          IconButton(
            onClick = onResetEqAndFilter,
            modifier = Modifier.testTag("${deckTag}_reset_dsp_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.RestartAlt,
              contentDescription = stringResource(R.string.reset_desc),
              tint = TextSecondary,
              modifier = Modifier.size(18.dp),
            )
          }
        }

        HardwareSliderRow(
          label = "${stringResource(R.string.eq_high_label)} 4kHz",
          valueText = formatDb(state.eqHighDb),
          value = state.eqHighDb,
          valueRange = -24f..6f,
          centerValue = 0f,
          onValueChange = onEqHighChange,
          onReset = { onEqHighChange(0f) },
          accentColor = accentColor,
          testTag = "${deckTag}_eq_high_slider",
        )

        HardwareSliderRow(
          label = "${stringResource(R.string.eq_mid_label)} 1kHz",
          valueText = formatDb(state.eqMidDb),
          value = state.eqMidDb,
          valueRange = -24f..6f,
          centerValue = 0f,
          onValueChange = onEqMidChange,
          onReset = { onEqMidChange(0f) },
          accentColor = accentColor,
          testTag = "${deckTag}_eq_mid_slider",
        )

        HardwareSliderRow(
          label = "${stringResource(R.string.eq_low_label)} 250Hz",
          valueText = formatDb(state.eqLowDb),
          value = state.eqLowDb,
          valueRange = -24f..6f,
          centerValue = 0f,
          onValueChange = onEqLowChange,
          onReset = { onEqLowChange(0f) },
          accentColor = accentColor,
          testTag = "${deckTag}_eq_low_slider",
        )

        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)
        Spacer(modifier = Modifier.height(4.dp))

        val filterLabelText =
          when {
            abs(state.filterKnob) <= 0.025f -> stringResource(R.string.filter_off)
            state.filterKnob < 0f ->
              "${stringResource(R.string.filter_lpf)} ${String.format(Locale.US, "%d%%", (abs(state.filterKnob) * 100f).toInt())}"
            else ->
              "${stringResource(R.string.filter_hpf)} ${String.format(Locale.US, "%d%%", (abs(state.filterKnob) * 100f).toInt())}"
          }

        HardwareSliderRow(
          label = "${stringResource(R.string.filter_label)}  (LPF ↔ HPF)",
          valueText = filterLabelText,
          value = state.filterKnob,
          valueRange = -1f..1f,
          centerValue = 0f,
          onValueChange = onFilterChange,
          onReset = { onFilterChange(0f) },
          accentColor = accentColor,
          valueTextColor = if (abs(state.filterKnob) <= 0.025f) TextSecondary else accentColor,
          testTag = "${deckTag}_filter_slider",
        )
      }
    }
  }
}

@Composable
private fun MetadataChip(
  text: String,
  accent: Color,
  highlighted: Boolean,
) {
  Box(
    modifier =
      Modifier.clip(RoundedCornerShape(6.dp))
        .background(if (highlighted) accent.copy(alpha = 0.16f) else ControlWell)
        .border(
          width = 1.dp,
          color = if (highlighted) accent.copy(alpha = 0.65f) else HairlineBorder,
          shape = RoundedCornerShape(6.dp),
        )
        .padding(horizontal = 8.dp, vertical = 5.dp)
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = accent,
      maxLines = 1,
    )
  }
}

@Composable
private fun LoopPadButton(
  text: String,
  active: Boolean,
  activeColor: Color,
  enabled: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(7.dp),
    color = if (active) activeColor.copy(alpha = 0.24f) else DeckSurface,
    border =
      BorderStroke(
        width = 1.dp,
        color =
          when {
            active -> activeColor
            enabled -> HairlineBorder
            else -> HairlineSubtle
          },
      ),
    modifier = modifier.height(48.dp).testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color =
          when {
            active -> activeColor
            enabled -> TextPrimary
            else -> TextMuted.copy(alpha = 0.5f)
          },
        maxLines = 1,
      )
    }
  }
}

private fun formatDb(db: Float): String {
  return when {
    db <= -23.5f -> "KILL"
    abs(db) < 0.05f -> "0.0 dB"
    db > 0f -> String.format(Locale.US, "+%.1f dB", db)
    else -> String.format(Locale.US, "%.1f dB", db)
  }
}

private fun formatShortCueTime(ms: Long): String {
  val totalSecs = (ms / 1000L).coerceAtLeast(0L)
  val mins = totalSecs / 60L
  val secs = totalSecs % 60L
  return String.format(Locale.US, "%d:%02d", mins, secs)
}
