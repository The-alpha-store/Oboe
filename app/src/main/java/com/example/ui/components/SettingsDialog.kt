package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.AudioEngineInfo
import com.example.audio.RecordingFormat
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckACyanContainer
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun SettingsDialog(
  engineInfo: AudioEngineInfo,
  recordingFormat: RecordingFormat,
  isRecording: Boolean,
  recordedFiles: List<String>,
  splitCueMode: Boolean = false,
  cueMasterMix: Float = 0.35f,
  eco3DQuality: Boolean = false,
  onSelectRecordingFormat: (RecordingFormat) -> Unit,
  onToggleSplitCue: (Boolean) -> Unit = {},
  onCueMasterMixChange: (Float) -> Unit = {},
  onToggleEco3DQuality: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = DeckSurface,
    titleContentColor = TextPrimary,
    textContentColor = TextSecondary,
    title = {
      Text(text = "DeckLab Audio Settings", style = MaterialTheme.typography.titleMedium)
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(ControlWell)
              .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
              .padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text("OBOE NATIVE ENGINE", style = MaterialTheme.typography.labelSmall, color = DeckACyan)
          SettingRow("Status", if (engineInfo.isRunning) "RUNNING" else "STOPPED", MeterGreen)
          SettingRow("API", if (engineInfo.isAAudio) "AAudio" else "OpenSL ES")
          SettingRow("Mode", if (engineInfo.isExclusive) "Exclusive Low-Latency" else "Shared")
          SettingRow("Sample Rate", "${engineInfo.sampleRate} Hz")
          SettingRow(
            "Buffer",
            String.format(
              Locale.US,
              "%d / %d fr (%.1f ms)",
              engineInfo.framesPerBurst,
              engineInfo.bufferSizeFrames,
              engineInfo.latencyMs,
            ),
          )
        }

        HorizontalDivider(color = HairlineSubtle)

        Text(
          "RECORDING EXPORT FORMAT (Music/DeckLab/)",
          style = MaterialTheme.typography.labelSmall,
          color = TextMuted,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          RecordingFormat.entries.forEach { fmt ->
            val selected = recordingFormat == fmt
            Surface(
              onClick = { onSelectRecordingFormat(fmt) },
              enabled = !isRecording,
              shape = RoundedCornerShape(6.dp),
              color = if (selected) DeckACyanContainer else ControlWell,
              border = BorderStroke(1.dp, if (selected) DeckACyan else HairlineBorder),
              modifier = Modifier.weight(1f).height(34.dp).testTag("format_${fmt.name.lowercase()}"),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
              ) {
                Text(
                  text = fmt.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (selected) DeckACyan else TextSecondary,
                  maxLines = 1,
                )
              }
            }
          }
        }

        HorizontalDivider(color = HairlineSubtle)

        // Split-Audio Pre-Cueing (Master Mono -> Left, Headphone Cue Mono -> Right)
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              "SPLIT-AUDIO PRE-CUEING",
              style = MaterialTheme.typography.labelSmall,
              color = DeckACyan,
            )
            Text(
              "Master Mono → L • Headphone Cue → R (recording stays stereo)",
              style = MaterialTheme.typography.bodySmall,
              color = TextMuted,
            )
          }
          Switch(
            checked = splitCueMode,
            onCheckedChange = onToggleSplitCue,
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = DeckACyan,
                checkedTrackColor = DeckACyanContainer,
              ),
            modifier = Modifier.testTag("settings_split_cue_switch"),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Cue / Master Blend", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
          Text(
            String.format(Locale.US, "%d%% M / %d%% C", (cueMasterMix * 100).toInt(), ((1f - cueMasterMix) * 100).toInt()),
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
          )
        }
        Slider(
          value = cueMasterMix,
          onValueChange = onCueMasterMixChange,
          colors = SliderDefaults.colors(thumbColor = DeckACyan, activeTrackColor = DeckACyan),
          modifier = Modifier.fillMaxWidth().height(26.dp).testTag("settings_cue_mix_slider"),
        )

        HorizontalDivider(color = HairlineSubtle)

        // 3D Stage Quality toggle (HIGH 60fps vs ECO 30fps)
        Text("3D STAGE QUALITY", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(false to "HIGH (60 FPS)", true to "ECO (30 FPS)").forEach { (isEco, label) ->
            val selected = eco3DQuality == isEco
            Surface(
              onClick = { if (eco3DQuality != isEco) onToggleEco3DQuality() },
              shape = RoundedCornerShape(6.dp),
              color = if (selected) DeckACyanContainer else ControlWell,
              border = BorderStroke(1.dp, if (selected) DeckACyan else HairlineBorder),
              modifier = Modifier.weight(1f).height(34.dp).testTag(if (isEco) "quality_eco" else "quality_high"),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (selected) DeckACyan else TextSecondary,
                )
              }
            }
          }
        }

        HorizontalDivider(color = HairlineSubtle)

        Text(
          "SAVED MIXES (${recordedFiles.size})",
          style = MaterialTheme.typography.labelSmall,
          color = TextMuted,
        )
        if (recordedFiles.isEmpty()) {
          Text(
            "Tap REC in the top bar to record post-crossfader mixes directly to Music/DeckLab/.",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
          )
        } else {
          recordedFiles.take(5).forEach { fileLabel ->
            Text(fileLabel, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("DONE", color = DeckACyan)
      }
    },
  )
}

@Composable
private fun SettingRow(
  label: String,
  value: String,
  valueColor: androidx.compose.ui.graphics.Color = TextPrimary,
) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    Spacer(modifier = Modifier.height(1.dp))
    Text(value, style = MaterialTheme.typography.labelSmall, color = valueColor)
  }
}
