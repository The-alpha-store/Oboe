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
        .padding(horizontal = 6.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    // Left cluster: Procedural DeckLab logo + 100% OFFLINE badge + Master Volume bar (40dp tall touch target)
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Canvas(modifier = Modifier.size(28.dp)) {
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
          style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp, lineHeight = 14.sp),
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
            text = if (uiState.areKeysHarmonic) "HARMONIC" else "OFFLINE",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp, lineHeight = 7.2.sp, letterSpacing = 0.4.sp),
            color = if (uiState.areKeysHarmonic) MeterGreen else StatusOfflineGreen,
            maxLines = 1,
          )
        }
      }

      // Master Volume bar with full 40dp touch height.
      MasterVolBar(
        value = uiState.masterVolume,
        meterL = uiState.masterRmsL,
        meterR = uiState.masterRmsR,
        onValueChange = onMasterVolumeChange,
        modifier = Modifier.width(64.dp).height(40.dp),
      )
    }

    // Center cluster: Deck A/B status badges + Dual stacked live waveforms + Timecodes
    Row(
      modifier = Modifier.weight(1f).fillMaxHeight(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Column(
        modifier = Modifier.fillMaxHeight().padding(vertical = 1.dp),
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        DeckLaneBadge(label = "A", color = DeckACyan, synced = uiState.deckA.isSynced)
        DeckLaneBadge(label = "B", color = DeckBAmber, synced = uiState.deckB.isSynced)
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
            text = if (uiState.deckA.isLoaded) formatTimecode(uiState.deckA.positionSeconds) else "--:--",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.8.sp, lineHeight = 8.8.sp),
            color = TextPrimary,
            maxLines = 1,
          )
          Text(
            text = if (uiState.deckA.isLoaded) formatTimecode(uiState.deckA.durationSeconds) else "--:--",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp, lineHeight = 7.4.sp),
            color = TextMuted,
            maxLines = 1,
          )
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = if (uiState.deckB.isLoaded) formatTimecode(uiState.deckB.positionSeconds) else "--:--",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.8.sp, lineHeight = 8.8.sp),
            color = TextPrimary,
            maxLines = 1,
          )
          Text(
            text = if (uiState.deckB.isLoaded) formatTimecode(uiState.deckB.durationSeconds) else "--:--",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp, lineHeight = 7.4.sp),
            color = TextMuted,
            maxLines = 1,
          )
        }
      }
    }

    // Right cluster: REC, Auto Mix, Library, 3D, Settings (all >= 40dp touch height)
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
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
        color = if (uiState.autoMixActive) MeterGreen else MeterGreen.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, if (uiState.autoMixActive) MeterGreen else MeterGreen.copy(alpha = 0.72f)),
        modifier = Modifier.height(40.dp).testTag("top_auto_mix_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = "Auto Mix next best song",
            tint = if (uiState.autoMixActive) ConsoleBackground else MeterGreen,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = "MIX",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.4.sp),
            color = if (uiState.autoMixActive) ConsoleBackground else MeterGreen,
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
        contentDescription = "Toggle 3D deck perspective",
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
    modifier = Modifier.height(40.dp).testTag("rec_button"),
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
private fun DeckLaneBadge(label: String, color: Color, synced: Boolean) {
  Box(
    modifier =
      Modifier.width(18.dp)
        .height(17.dp)
        .clip(RoundedCornerShape(3.dp))
        .background(if (synced) color else Color(0xFF0A0D12))
        .border(0.8.dp, if (synced) color else color.copy(alpha = 0.55f), RoundedCornerShape(3.dp)),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, lineHeight = 8.sp),
      color = if (synced) ConsoleBackground else color,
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
    modifier = Modifier.size(40.dp).testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = if (active) activeColor else TextSecondary,
        modifier = Modifier.size(19.dp),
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
  Column(
    modifier =
      modifier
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
        },
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(19.dp)
          .clip(RoundedCornerShape(4.dp))
          .background(ControlWell)
          .border(0.8.dp, HairlineBorder, RoundedCornerShape(4.dp))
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
    Text(
      text = "MASTER",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp, lineHeight = 8.sp, letterSpacing = 0.3.sp),
      color = TextMuted,
      maxLines = 1,
    )
  }
}

private fun formatRecTimer(totalSec: Int): String {
  val s = totalSec.coerceAtLeast(0)
  val mins = s / 60
  val secs = s % 60
  return String.format(Locale.US, "%02d:%02d", mins, secs)
}
