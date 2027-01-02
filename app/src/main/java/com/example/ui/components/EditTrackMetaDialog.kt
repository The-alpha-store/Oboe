package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.audio.CamelotWheel
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

/**
 * Dialog allowing users to edit (or clear) both BPM and Camelot Key for a track.
 * Saved edits are protected by bpmUserEdited / keyUserEdited so background analysis never overwrites them.
 */
@Composable
fun EditTrackMetaDialog(
  headerLabel: String,
  trackTitle: String?,
  currentBpm: Float?,
  currentKey: String?,
  accentColor: Color,
  onSave: (newBpm: Float?, newKey: String?, bpmChanged: Boolean, keyChanged: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  var bpmText by remember(currentBpm) {
    mutableStateOf(currentBpm?.let { String.format(Locale.US, "%.1f", it) } ?: "")
  }
  var selectedKey by remember(currentKey) { mutableStateOf(currentKey) }

  val parsedBpm = bpmText.trim().replace(',', '.').toFloatOrNull()
  val isBpmValid = bpmText.isBlank() || (parsedBpm != null && parsedBpm in 40f..240f)

  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = Color(0xFF10151E),
      border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "$headerLabel — EDIT BPM & KEY",
            style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 0.7.sp),
            color = accentColor,
          )
          if (!trackTitle.isNullOrBlank()) {
            Text(
              text = trackTitle,
              style = MaterialTheme.typography.labelSmall,
              color = TextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        // BPM row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = bpmText,
            onValueChange = { raw ->
              bpmText = raw.filter { it.isDigit() || it == '.' || it == ',' }.take(6)
            },
            label = { Text("BPM (40–240)") },
            placeholder = { Text("--") },
            singleLine = true,
            isError = !isBpmValid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = accentColor,
              unfocusedBorderColor = HairlineBorder,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary,
              focusedLabelColor = accentColor,
              unfocusedLabelColor = TextMuted,
              cursorColor = accentColor,
              focusedContainerColor = ControlWell,
              unfocusedContainerColor = ControlWell,
            ),
            modifier = Modifier.weight(1f).testTag("edit_bpm_input"),
          )
          OutlinedButton(
            onClick = {
              val base = parsedBpm ?: currentBpm ?: return@OutlinedButton
              bpmText = String.format(Locale.US, "%.1f", (base * 0.5f).coerceIn(40f, 240f))
            },
            enabled = (parsedBpm ?: currentBpm) != null,
            border = BorderStroke(1.dp, HairlineBorder),
            modifier = Modifier.heightIn(min = 44.dp).testTag("edit_bpm_half"),
          ) { Text("÷2", color = TextPrimary) }
          OutlinedButton(
            onClick = {
              val base = parsedBpm ?: currentBpm ?: return@OutlinedButton
              bpmText = String.format(Locale.US, "%.1f", (base * 2f).coerceIn(40f, 240f))
            },
            enabled = (parsedBpm ?: currentBpm) != null,
            border = BorderStroke(1.dp, HairlineBorder),
            modifier = Modifier.heightIn(min = 44.dp).testTag("edit_bpm_double"),
          ) { Text("×2", color = TextPrimary) }
          OutlinedButton(
            onClick = { bpmText = "" },
            border = BorderStroke(1.dp, HairlineSubtle),
            modifier = Modifier.heightIn(min = 44.dp).testTag("edit_bpm_clear"),
          ) { Text("--", color = TextMuted) }
        }

        // Camelot Key picker (1A..12B + Clear)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "MUSICAL KEY (CAMELOT): ${selectedKey ?: "--"}",
              style = MaterialTheme.typography.labelSmall,
              color = TextSecondary,
            )
            TextButton(
              onClick = { selectedKey = null },
              modifier = Modifier.heightIn(min = 36.dp).testTag("edit_key_clear"),
            ) {
              Text("CLEAR KEY", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            CamelotWheel.ALL_CAMELOT_KEYS.forEach { k ->
              val active = selectedKey == k
              Surface(
                onClick = { selectedKey = k },
                shape = RoundedCornerShape(6.dp),
                color = if (active) accentColor else ControlWell,
                border = BorderStroke(0.8.dp, if (active) accentColor else HairlineBorder),
                modifier = Modifier.heightIn(min = 40.dp).testTag("edit_key_$k"),
              ) {
                Box(
                  contentAlignment = Alignment.Center,
                  modifier = Modifier.padding(horizontal = 10.dp),
                ) {
                  Text(
                    text = k,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) ConsoleBackground else TextPrimary,
                  )
                }
              }
            }
          }
        }

        if (!isBpmValid) {
          Text(
            text = "BPM must be between 40.0 and 240.0, or leave empty for unknown.",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFF6B6B),
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 42.dp)) {
            Text("CANCEL", color = TextSecondary)
          }
          Button(
            onClick = {
              val nextBpm = if (bpmText.isBlank()) null else parsedBpm
              val bpmChanged = nextBpm != currentBpm
              val keyChanged = selectedKey != currentKey
              onSave(nextBpm, selectedKey, bpmChanged, keyChanged)
              onDismiss()
            },
            enabled = isBpmValid,
            colors = ButtonDefaults.buttonColors(
              containerColor = accentColor,
              contentColor = ConsoleBackground,
            ),
            modifier = Modifier.heightIn(min = 42.dp).testTag("edit_bpm_save"),
          ) {
            Text("SAVE")
          }
        }
      }
    }
  }
}
