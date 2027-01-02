package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.EnergyGoal
import com.example.audio.ScoredTrackMatch
import com.example.audio.rememberAlbumArt
import com.example.data.TrackEntity
import com.example.ui.LibraryUiState
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckACyanContainer
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.DeckBAmberContainer
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.MeterYellow
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun LibraryTopSuggestionsTab(
  state: LibraryUiState,
  onEnergyGoalChange: (EnergyGoal) -> Unit,
  onAutoMix: () -> Unit,
  onSkipSuggestion: (String) -> Unit,
  onLoadToA: (TrackEntity) -> Unit,
  onLoadToB: (TrackEntity) -> Unit,
  onEnqueue: ((TrackEntity) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth()) {
    // Compact controls row: energy direction pills + reference readout + AUTO MIX CTA
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      EnergyGoal.entries.forEach { goal ->
        val selected = state.energyGoal == goal
        Surface(
          onClick = { onEnergyGoalChange(goal) },
          shape = RoundedCornerShape(7.dp),
          color = if (selected) MeterGreen.copy(alpha = 0.22f) else ControlWell,
          border = BorderStroke(0.8.dp, if (selected) MeterGreen else HairlineBorder),
          modifier = Modifier.minimumInteractiveComponentSize().height(30.dp).testTag("energy_goal_${goal.name.lowercase(Locale.US)}"),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 9.dp)) {
            Text(
              text = goal.label,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
              color = if (selected) MeterGreen else TextSecondary,
              maxLines = 1,
            )
          }
        }
      }

      Spacer(modifier = Modifier.weight(1f))

      val refText =
        if (state.referenceDeckLabel != null) {
          val bpm = state.referenceBpm?.let { String.format(Locale.US, "%.0f", it) } ?: "--"
          val key = state.referenceKey ?: "--"
          val eng = state.referenceEnergy?.let { formatEnergyLevel(it) } ?: "--"
          "${state.referenceDeckLabel}: $bpm · $key · $eng"
        } else {
          "Load a deck first"
        }
      Text(
        text = refText,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
        color = TextMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      Button(
        onClick = onAutoMix,
        enabled = state.topSuggestions.isNotEmpty(),
        shape = RoundedCornerShape(7.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = MeterGreen,
          contentColor = ConsoleBackground,
          disabledContainerColor = ControlWell,
          disabledContentColor = TextMuted,
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = Modifier.minimumInteractiveComponentSize().height(30.dp).testTag("library_auto_mix_button"),
      ) {
        Icon(
          imageVector = Icons.Filled.AutoAwesome,
          contentDescription = null,
          modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = "AUTO MIX",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          maxLines = 1,
        )
      }
    }

    HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)

    if (state.topSuggestions.isEmpty()) {
      Box(
        modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "Load a song on Deck A or B (and run Analyze) to see the top 10 harmonic & tempo suggestions.",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxWidth().weight(1f),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        itemsIndexed(
          items = state.topSuggestions,
          key = { _, item -> item.track.uri },
        ) { index, suggestion ->
          LibrarySuggestionRow(
            rank = index + 1,
            suggestion = suggestion,
            onSkip = { onSkipSuggestion(suggestion.track.uri) },
            onEnqueue = onEnqueue?.let { fn -> { fn(suggestion.track) } },
            onLoadToA = { onLoadToA(suggestion.track) },
            onLoadToB = { onLoadToB(suggestion.track) },
          )
        }
      }
    }
  }
}

@Composable
private fun LibrarySuggestionRow(
  rank: Int,
  suggestion: ScoredTrackMatch,
  onSkip: () -> Unit,
  onEnqueue: (() -> Unit)?,
  onLoadToA: () -> Unit,
  onLoadToB: () -> Unit,
) {
  val track = suggestion.track
  val scoreColor =
    when {
      suggestion.isUncertain -> MeterYellow
      suggestion.score >= 80 -> MeterGreen
      suggestion.score >= 60 -> DeckACyan
      else -> TextSecondary
    }
  val albumArt = rememberAlbumArt(track.uri, targetPx = 96)

  Surface(
    shape = RoundedCornerShape(9.dp),
    color = if (rank == 1) MeterGreen.copy(alpha = 0.09f) else ControlWell,
    border = BorderStroke(
      width = if (rank == 1) 1.dp else 0.8.dp,
      color = if (rank == 1) MeterGreen.copy(alpha = 0.55f) else HairlineSubtle,
    ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Score badge (prefixed with ~ when metadata is incomplete / less certain)
      Box(
        modifier =
          Modifier.width(50.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(scoreColor.copy(alpha = 0.14f))
            .border(0.8.dp, scoreColor.copy(alpha = 0.65f), RoundedCornerShape(7.dp))
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = if (suggestion.isUncertain) "~${suggestion.score}" else "${suggestion.score}",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, lineHeight = 14.sp),
            color = scoreColor,
            maxLines = 1,
          )
          Text(
            text = if (suggestion.isUncertain) "${suggestion.knownWeight}% info" else "#$rank",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, lineHeight = 8.5.sp),
            color = if (suggestion.isUncertain) MeterYellow else TextMuted,
            maxLines = 1,
          )
        }
      }

      Spacer(modifier = Modifier.width(7.dp))

      Box(
        modifier =
          Modifier.size(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(DeckSurface)
            .border(0.8.dp, HairlineBorder, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
      ) {
        if (albumArt != null) {
          Image(
            bitmap = albumArt,
            contentDescription = "${track.title} album art",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(
            imageVector = Icons.Filled.LibraryMusic,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(16.dp),
          )
        }
      }

      Spacer(modifier = Modifier.width(8.dp))

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = track.title,
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp, lineHeight = 14.sp),
          color = TextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = suggestion.reason,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
          color = if (suggestion.isUncertain) MeterYellow else MeterGreen,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = track.artist,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          MetaBadge(
            text = track.bpm?.let { String.format(Locale.US, "%.0f", it) } ?: "--",
            color = if (track.bpm != null) DeckACyan else TextMuted,
          )
          MetaBadge(
            text = track.musicalKey ?: "--",
            color = if (track.musicalKey != null) DeckBAmber else TextMuted,
          )
          MetaBadge(
            text = track.energy?.let { formatEnergyLevel(it) } ?: "--",
            color = if (track.energy != null) TextSecondary else TextMuted,
          )
          if (suggestion.matchedBpmMultiplier != 1.0f) {
            MetaBadge(
              text = if (suggestion.matchedBpmMultiplier < 1f) "÷2" else "×2",
              color = MeterGreen,
            )
          }
        }
      }

      Spacer(modifier = Modifier.width(6.dp))

      Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onEnqueue != null) {
          IconButton(
            onClick = onEnqueue,
            modifier = Modifier.size(40.dp).testTag("suggestion_enqueue_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.QueueMusic,
              contentDescription = "Add to next-up queue",
              tint = MeterGreen,
              modifier = Modifier.size(16.dp),
            )
          }
        }
        OutlinedButton(
          onClick = onSkip,
          shape = RoundedCornerShape(7.dp),
          border = BorderStroke(0.8.dp, HairlineBorder),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.minimumInteractiveComponentSize().size(width = 40.dp, height = 38.dp).testTag("suggestion_skip_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.SkipNext,
            contentDescription = "Skip suggestion and show less often",
            tint = TextSecondary,
            modifier = Modifier.size(16.dp),
          )
        }
        OutlinedButton(
          onClick = onLoadToA,
          shape = RoundedCornerShape(7.dp),
          border = BorderStroke(1.dp, DeckACyan.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckACyanContainer.copy(alpha = 0.45f)),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.minimumInteractiveComponentSize().size(width = 42.dp, height = 38.dp).testTag("suggestion_load_a"),
        ) {
          Text(text = "A", style = MaterialTheme.typography.labelLarge, color = DeckACyan)
        }
        OutlinedButton(
          onClick = onLoadToB,
          shape = RoundedCornerShape(7.dp),
          border = BorderStroke(1.dp, DeckBAmber.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckBAmberContainer.copy(alpha = 0.45f)),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.minimumInteractiveComponentSize().size(width = 42.dp, height = 38.dp).testTag("suggestion_load_b"),
        ) {
          Text(text = "B", style = MaterialTheme.typography.labelLarge, color = DeckBAmber)
        }
      }
    }
  }
}

@Composable
internal fun MetaBadge(text: String, color: Color) {
  Box(
    modifier =
      Modifier.clip(RoundedCornerShape(4.dp))
        .background(DeckSurface)
        .border(0.7.dp, HairlineBorder, RoundedCornerShape(4.dp))
        .padding(horizontal = 4.dp, vertical = 1.dp)
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
      color = color,
      maxLines = 1,
    )
  }
}

internal fun formatEnergyLevel(energy: Float): String {
  val lvl = (energy.coerceIn(0f, 1f) * 10f).toInt().coerceIn(1, 10)
  return "E$lvl"
}
