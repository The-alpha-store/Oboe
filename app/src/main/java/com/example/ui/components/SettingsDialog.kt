package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.audio.AudioEngineInfo
import com.example.audio.RecordingFormat
import com.example.ui.*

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
  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Sheet(true, "SETTINGS", Orange, onDismiss) {
      Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Card("SOUND OUTPUT") {
          Text("Status: ${if (engineInfo.isRunning) "running" else "stopped"}", color = Green, fontSize = 13.sp)
          listOf(
            "Driver: ${if (engineInfo.isAAudio) "AAudio" else "OpenSL ES"}",
            "Mode: ${if (engineInfo.isExclusive) "exclusive" else "shared"}",
            "Sample rate: ${engineInfo.sampleRate} Hz",
            "Buffer delay: %.1f ms".format(engineInfo.latencyMs),
          ).forEach { Text(it, color = Color.White, fontSize = 13.sp) }
          Text("HEADPHONE CUE", color = Muted, fontSize = 11.sp)
          Key(if (splitCueMode) "SPLIT: MASTER LEFT, CUE RIGHT" else "SPLIT OFF", Blue, splitCueMode, Modifier.fillMaxWidth().height(36.dp)) {
            onToggleSplitCue(!splitCueMode)
          }
          Text("Cue / master blend", color = Muted, fontSize = 11.sp)
          Slide(cueMasterMix, 0f..1f, Blue, Modifier.fillMaxWidth().height(36.dp), onCueMasterMixChange)
        }
        Card("RECORDING AND DISPLAY") {
          Row(Modifier.fillMaxWidth().height(36.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RecordingFormat.entries.forEach { format ->
              Key(format.label, Orange, recordingFormat == format, Modifier.weight(1f).fillMaxHeight(), !isRecording) {
                onSelectRecordingFormat(format)
              }
            }
          }
          Key(if (eco3DQuality) "3D: BATTERY SAVER" else "3D: HIGH QUALITY", Blue, eco3DQuality, Modifier.fillMaxWidth().height(36.dp), onClick = onToggleEco3DQuality)
          Text("SAVED MIXES (${recordedFiles.size})", color = Muted, fontSize = 11.sp)
          if (recordedFiles.isEmpty()) Text("Press REC on the main screen to record a mix.", color = Muted, fontSize = 12.sp)
          recordedFiles.forEach { Text(it, color = Color.White, fontSize = 12.sp) }
        }
      }
    }
  }
}

@Composable
private fun RowScope.Card(title: String, content: @Composable ColumnScope.() -> Unit) {
  Column(
    Modifier.weight(1f).fillMaxHeight()
      .background(Panel, RoundedCornerShape(10.dp))
      .padding(10.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(title, color = Orange, fontSize = 13.sp)
    content()
  }
}
