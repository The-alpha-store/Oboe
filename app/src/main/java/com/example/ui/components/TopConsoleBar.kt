package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.DjConsoleUiState
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckACyanContainer
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MeterClipRed
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.MeterYellow
import com.example.ui.theme.StatusOfflineGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun TopConsoleBar(
  uiState: DjConsoleUiState,
  onMasterVolumeChange: (Float) -> Unit,
  onSeekA: (Float) -> Unit,
  onSeekB: (Float) -> Unit,
  onSyncA: () -> Unit,
  onCueA: () -> Unit,
  onSyncB: () -> Unit,
  onCueB: () -> Unit,
  onToggleRec: () -> Unit,
  onAutoMix: () -> Unit = {},
  onOpenLibrary: () -> Unit,
  onToggle3D: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .height(48.dp)
        .brushedMetalSurface(
          topColor = Color(0xFF181E29),
          midColor = Color(0xFF12161E),
          bottomColor = Color(0xFF0E1218),
        )
        .border(0.8.dp, HairlineBorder)
        .padding(horizontal = 8.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Left cluster: Procedural DeckLab logo + 100% OFFLINE badge + Master Volume bar
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      // Glowing procedural mini vinyl logo mark matching reference.
      Canvas(modifier = Modifier.size(30.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        drawCircle(
          brush = Brush.radialGradient(listOf(DeckACyan.copy(alpha = 0.40f), Color.Transparent), c, r * 1.1f),
          radius = r,
          center = c,
        )
        drawCircle(color = Color(0xFF0A0D12), radius = r * 0.88f, center = c)
        drawCircle(color = DeckACyan, radius = r * 0.84f, center = c, style = Stroke(width = 1.6.dp.toPx()))
        drawCircle(color = DeckACyan.copy(alpha = 0.35f), radius = r * 0.62f, center = c, style = Stroke(width = 0.8.dp.toPx()))
        drawCircle(color = DeckACyan, radius = r * 0.28f, center = c)
        drawCircle(color = ConsoleBackground, radius = r * 0.1f, center = c)
      }

      Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
          text = "DeckLab",
          style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, lineHeight = 14.sp),
          color = TextPrimary,
          maxLines = 1,
        )
        Box(
          modifier =
            Modifier.clip(RoundedCornerShape(3.dp))
              .background(StatusOfflineGreen.copy(alpha = 0.18f))
              .border(0.6.dp, StatusOfflineGreen.copy(alpha = 0.7f), RoundedCornerShape(3.dp))
              .padding(horizontal = 4.dp, vertical = 1.dp)
        ) {
          Text(
            text = if (uiState.areKeysHarmonic) "HARMONIC" else "100% OFFLINE",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp, lineHeight = 7.5.sp, letterSpacing = 0.4.sp),
            color = if (uiState.areKeysHarmonic) MeterGreen else StatusOfflineGreen,
            maxLines = 1,
          )
        }
      }

      // Compact Master Volume slider bar matching reference image.
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
      ) {
        MasterVolBar(
          value = uiState.masterVolume,
          meterL = uiState.masterRmsL,
          meterR = uiState.masterRmsR,
          onValueChange = onMasterVolumeChange,
          modifier = Modifier.width(68.dp).height(17.dp),
        )
        Text(
          text = "MASTER VOL",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp, lineHeight = 8.sp, letterSpacing = 0.3.sp),
          color = TextMuted,
          maxLines = 1,
        )
      }
    }

    // Center cluster: Tiny SYNC/CUE pills + Dual stacked live waveforms + Timecodes
    Row(
      modifier = Modifier.weight(1f).fillMaxHeight(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Column(
        modifier = Modifier.fillMaxHeight(),
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
          MiniEdgeTag(text = "SYNC", color = DeckACyan, active = uiState.deckA.isSynced, onClick = onSyncA)
          MiniEdgeTag(text = "CUE", color = TextSecondary, active = false, onClick = onCueA)
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
          MiniEdgeTag(text = "SYNC", color = DeckBAmber, active = uiState.deckB.isSynced, onClick = onSyncB)
          MiniEdgeTag(text = "CUE", color = TextSecondary, active = false, onClick = onCueB)
        }
      }

      DualWaveformBar(
        deckA = uiState.deckA,
        deckB = uiState.deckB,
        onSeekA = onSeekA,
        onSeekB = onSeekB,
        modifier = Modifier.weight(1f).fillMaxHeight(),
      )

      Column(
        modifier = Modifier.fillMaxHeight().width(42.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.End,
      ) {
        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = formatTimecode(uiState.deckA.positionSeconds),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 9.sp),
            color = TextPrimary,
            maxLines = 1,
          )
          Text(
            text = formatTimecode(uiState.deckA.durationSeconds),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp, lineHeight = 7.5.sp),
            color = TextMuted,
            maxLines = 1,
          )
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = formatTimecode(uiState.deckB.positionSeconds),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 9.sp),
            color = TextPrimary,
            maxLines = 1,
          )
          Text(
            text = formatTimecode(uiState.deckB.durationSeconds),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp, lineHeight = 7.5.sp),
            color = TextMuted,
            maxLines = 1,
          )
        }
      }
    }

    // Right cluster: REC button + timer, Library, 3D tilt toggle, Settings
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      RecButton(
        isRecording = uiState.isRecording,
        elapsedSec = uiState.recordingSeconds,
        clipWarning = uiState.recordingClipWarning,
        formatShortLabel = uiState.recordingFormat.extension.uppercase(Locale.US),
        onClick = onToggleRec,
      )

      Surface(
        onClick = onAutoMix,
        shape = RoundedCornerShape(6.dp),
        color = MeterGreen.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, MeterGreen.copy(alpha = 0.72f)),
        modifier = Modifier.height(36.dp).testTag("top_auto_mix_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 7.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = "Auto Mix next best song",
            tint = MeterGreen,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = "MIX",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.4.sp),
            color = MeterGreen,
            maxLines = 1,
          )
        }
      }

      TopIconButton(
        icon = Icons.Filled.FolderOpen,
        contentDescription = "Open local library",
        active = false,
        activeColor = DeckACyan,
        onClick = onOpenLibrary,
        testTag = "open_library_button",
      )

      TopIconButton(
        icon = Icons.Filled.ViewInAr,
        contentDescription = "Toggle 3D deck perspective tilt",
        active = uiState.is3DEnabled,
        activeColor = DeckACyan,
        onClick = onToggle3D,
        testTag = "toggle_3d_button",
      )

      TopIconButton(
        icon = Icons.Filled.Settings,
        contentDescription = "Audio engine settings",
        active = false,
        activeColor = DeckACyan,
        onClick = onOpenSettings,
        testTag = "open_settings_button",
      )
    }
  }
}

@Composable
private fun RecButton(
  isRecording: Boolean,
  elapsedSec: Int,
  clipWarning: Boolean,
  formatShortLabel: String,
  onClick: () -> Unit,
) {
  val dotAlpha =
    if (isRecording) {
      val transition = rememberInfiniteTransition(label = "rec_pulse")
      transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(animation = tween(520), repeatMode = RepeatMode.Reverse),
        label = "rec_dot_alpha",
      ).value
    } else {
      0.55f
    }

  val borderColor =
    when {
      clipWarning -> MeterYellow
      isRecording -> MeterClipRed
      else -> HairlineBorder
    }
  val bgColor =
    when {
      clipWarning -> MeterYellow.copy(alpha = 0.28f)
      isRecording -> MeterClipRed.copy(alpha = 0.24f)
      else -> ControlWell
    }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(6.dp),
    color = bgColor,
    border = BorderStroke(if (clipWarning) 1.5.dp else 1.dp, borderColor),
    modifier = Modifier.height(36.dp).testTag("rec_button"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Box(
        modifier =
          Modifier.size(8.dp)
            .clip(CircleShape)
            .background(
              if (clipWarning) MeterYellow else MeterClipRed.copy(alpha = dotAlpha)
            )
      )
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
          text = if (clipWarning) "CLIP" else "REC",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
          color =
            when {
              clipWarning -> MeterYellow
              isRecording -> MeterClipRed
              else -> TextPrimary
            },
          maxLines = 1,
        )
        Text(
          text = if (isRecording) formatRecTimer(elapsedSec) else formatShortLabel,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp, lineHeight = 8.sp),
          color = if (isRecording) TextPrimary else TextMuted,
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
private fun MiniEdgeTag(text: String, color: Color, active: Boolean = false, onClick: () -> Unit) {
  Box(
    modifier =
      Modifier.width(26.dp)
        .clip(RoundedCornerShape(2.5.dp))
        .background(if (active) color else Color(0xFF0A0D12))
        .border(0.6.dp, if (active) color else color.copy(alpha = 0.45f), RoundedCornerShape(2.5.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 2.dp, vertical = 1.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 5.8.sp, lineHeight = 6.5.sp),
      color = if (active) ConsoleBackground else color,
      maxLines = 1,
    )
  }
}

@Composable
private fun TopIconButton(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  contentDescription: String,
  active: Boolean,
  activeColor: Color,
  onClick: () -> Unit,
  testTag: String,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(6.dp),
    color = if (active) DeckACyanContainer else DeckSurface,
    border = BorderStroke(1.dp, if (active) activeColor else HairlineBorder),
    modifier = Modifier.size(36.dp).testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = if (active) activeColor else TextSecondary,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

@Composable
private fun MasterVolBar(
  value: Float,
  meterL: Float,
  meterR: Float,
  onValueChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val cb = rememberUpdatedState(onValueChange)
  val norm = (value / 1.2f).coerceIn(0f, 1f)
  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(4.dp))
        .background(ControlWell)
        .border(0.8.dp, HairlineBorder, RoundedCornerShape(4.dp))
        .testTag("master_volume_slider")
        .pointerInput(Unit) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val w = size.width.coerceAtLeast(1).toFloat()
            cb.value(((down.position.x / w) * 1.2f).coerceIn(0f, 1.2f))
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == down.id } ?: break
              if (!change.pressed) {
                change.consume()
                break
              }
              change.consume()
              cb.value(((change.position.x / w) * 1.2f).coerceIn(0f, 1.2f))
            }
          }
        }
  ) {
    Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight().padding(2.dp)) {
      val fillW = size.width * norm
      val barH = size.height * 0.56f
      drawRoundRect(
        brush = Brush.horizontalGradient(listOf(TextSecondary, TextPrimary)),
        topLeft = Offset.Zero,
        size = Size(fillW, barH),
        cornerRadius = CornerRadius(1.5.dp.toPx()),
      )
      // Live mini stereo RMS master bus output bars underneath slider track.
      val meterY = barH + 1.5.dp.toPx()
      val meterH = ((size.height - meterY) * 0.45f).coerceAtLeast(1f)
      val mW = (meterL * 1.4f).coerceIn(0f, 1f) * size.width
      val mR = (meterR * 1.4f).coerceIn(0f, 1f) * size.width
      if (mW > 0.5f) {
        drawRoundRect(
          color = if (meterL > 0.72f) MeterClipRed else MeterGreen,
          topLeft = Offset(0f, meterY),
          size = Size(mW, meterH),
          cornerRadius = CornerRadius(1.dp.toPx()),
        )
      }
      if (mR > 0.5f) {
        drawRoundRect(
          color = if (meterR > 0.72f) MeterClipRed else MeterGreen,
          topLeft = Offset(0f, meterY + meterH + 0.8.dp.toPx()),
          size = Size(mR, meterH),
          cornerRadius = CornerRadius(1.dp.toPx()),
        )
      }
    }
  }
}

private fun formatRecTimer(totalSec: Int): String {
  val s = totalSec.coerceAtLeast(0)
  val mins = s / 60
  val secs = s % 60
  return String.format(Locale.US, "%02d:%02d", mins, secs)
}
