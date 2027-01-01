package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.audio.AudioEngineInfo
import com.example.audio.RecordingFormat
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckACyanContainer
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.DeckSurfaceRaised
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.StatusOfflineGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Offline hardware console settings dialog: Oboe audio engine telemetry, mix recording format
 * and saved session log, split-cue PFL headphone routing, and 3D stage Eco quality toggle.
 */
@Composable
fun SettingsDialog(
  engineInfo: AudioEngineInfo,
  recordingFormat: RecordingFormat,
  isRecording: Boolean,
  recordedFiles: List<String>,
  splitCueMode: Boolean,
  cueMasterMix: Float,
  eco3DQuality: Boolean,
  onSelectRecordingFormat: (RecordingFormat) -> Unit,
  onToggleSplitCue: (Boolean) -> Unit,
  onCueMasterMixChange: (Float) -> Unit,
  onToggleEco3DQuality: () -> Unit,
  onDismiss: () -> Unit,
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Column(
      modifier =
        Modifier
          .widthIn(max = 520.dp)
          .fillMaxWidth(0.92f)
          .heightIn(max = 460.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(DeckSurface)
          .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
          .padding(16.dp)
          .testTag("settings_dialog"),
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text(
            text = "CONSOLE SETTINGS",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
          )
          StatusPill(
            text = if (engineInfo.isRunning) "OBOE LIVE • 100% OFFLINE" else "ENGINE IDLE",
            dotColor = if (engineInfo.isRunning) StatusOfflineGreen else DeckBAmber,
            modifier = Modifier.padding(top = 4.dp),
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("settings_close_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Close settings",
            tint = TextSecondary,
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))
      HorizontalDivider(color = HairlineSubtle)
      Spacer(modifier = Modifier.height(10.dp))

      Column(
        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Audio Engine Telemetry
        SettingsSectionCard(title = "AUDIO ENGINE") {
          val backend = if (engineInfo.isAAudio) "AAudio" else "OpenSL ES"
          val sharing = if (engineInfo.isExclusive) "Exclusive" else "Shared"
          val latencyStr = "%.1f ms".format(engineInfo.latencyMs)
          InfoRow("Backend", "$backend ($sharing)")
          InfoRow("Sample Rate", "${engineInfo.sampleRate} Hz")
          InfoRow("Buffer / Burst", "${engineInfo.bufferSizeFrames} / ${engineInfo.framesPerBurst} frames")
          InfoRow("Estimated Latency", latencyStr)
          InfoRow("Low Latency Path", if (engineInfo.isLowLatency) "Active" else "Standard")
        }

        // Recording format selector
        SettingsSectionCard(title = "MIX RECORDING") {
          Text(
            text = if (isRecording) "Recording in progress — format locked until stopped." else "Export format saved to Music/DeckLab/",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
          )
          Spacer(modifier = Modifier.height(6.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            RecordingFormat.entries.forEach { fmt ->
              val selected = fmt == recordingFormat
              Box(
                modifier =
                  Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .height(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) DeckACyanContainer else ControlWell)
                    .border(1.dp, if (selected) DeckACyan else HairlineBorder, RoundedCornerShape(8.dp))
                    .testTag("recording_format_${fmt.name.lowercase()}")
                    .clickable(enabled = !isRecording) { onSelectRecordingFormat(fmt) },
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = fmt.label,
                  style = MaterialTheme.typography.labelMedium,
                  color = if (selected) DeckACyan else if (isRecording) TextMuted else TextSecondary,
                  maxLines = 1,
                )
              }
            }
          }

          if (recordedFiles.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = "Recent Recordings",
              style = MaterialTheme.typography.labelSmall,
              color = TextSecondary,
            )
            recordedFiles.take(4).forEach { entry ->
              Text(
                text = "• $entry",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        // Headphone Cue / Split-Cue
        SettingsSectionCard(title = "HEADPHONE PFL CUE") {
          SettingsSwitchRow(
            title = "Split-Cue Mode",
            subtitle = "Route pre-cue deck to Left channel and Master to Right",
            checked = splitCueMode,
            onCheckedChange = onToggleSplitCue,
            testTag = "settings_split_cue_switch",
          )
          Spacer(modifier = Modifier.height(6.dp))
          HardwareSliderRow(
            label = "Cue / Master Blend",
            valueText = "${(cueMasterMix * 100f).toInt()}%",
            value = cueMasterMix,
            valueRange = 0f..1f,
            onValueChange = onCueMasterMixChange,
            accentColor = DeckACyan,
            testTag = "settings_cue_mix_slider",
          )
        }

        // 3D Stage Graphics
        SettingsSectionCard(title = "3D STAGE DISPLAY") {
          SettingsSwitchRow(
            title = "Eco 3D Quality",
            subtitle = "Reduce shader load for smoother thermals on older GPUs",
            checked = eco3DQuality,
            onCheckedChange = { onToggleEco3DQuality() },
            testTag = "settings_eco_3d_switch",
          )
        }
      }
    }
  }
}

@Composable
private fun SettingsSectionCard(
  title: String,
  content: @Composable () -> Unit,
) {
  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(DeckSurfaceRaised)
        .border(1.dp, HairlineSubtle, RoundedCornerShape(10.dp))
        .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelMedium,
      color = DeckACyan,
    )
    Spacer(modifier = Modifier.height(2.dp))
    content()
  }
}

@Composable
private fun InfoRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = TextSecondary,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelSmall,
      color = TextPrimary,
    )
  }
}

@Composable
private fun SettingsSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        color = TextPrimary,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors =
        SwitchDefaults.colors(
          checkedThumbColor = ControlWell,
          checkedTrackColor = DeckACyan,
          uncheckedThumbColor = TextSecondary,
          uncheckedTrackColor = ControlWell,
          uncheckedBorderColor = HairlineBorder,
        ),
      modifier = Modifier.testTag(testTag),
    )
  }
}
