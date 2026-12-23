package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.CamelotMatchType
import com.example.audio.CamelotMatcher
import com.example.data.SessionHistoryEntity
import com.example.data.TrackEntity
import com.example.ui.BpmFilter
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun requiredAudioPermission(): String {
  return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    Manifest.permission.READ_MEDIA_AUDIO
  } else {
    Manifest.permission.READ_EXTERNAL_STORAGE
  }
}

/**
 * Translucent slide-over library overlay drawer docked on the right side so Deck A
 * and the Center Mixer remain visibly alive underneath while browsing and loading tracks.
 */
@Composable
fun LibraryOverlayDrawer(
  visible: Boolean,
  state: LibraryUiState,
  history: List<SessionHistoryEntity> = emptyList(),
  onSearchQueryChange: (String) -> Unit,
  onBpmFilterChange: (BpmFilter) -> Unit,
  onKeyFilterChange: (String?) -> Unit,
  onToggleMatchFilter: () -> Unit,
  onToggleSortAZ: () -> Unit = {},
  onScanRequest: () -> Unit,
  onLoadToA: (TrackEntity) -> Unit,
  onLoadToB: (TrackEntity) -> Unit,
  onLoadHistoryToA: (SessionHistoryEntity) -> Unit = {},
  onLoadHistoryToB: (SessionHistoryEntity) -> Unit = {},
  onClearHistory: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  if (visible) {
    BackHandler(onBack = onDismiss)
  }
  var showHistoryTab by remember { mutableStateOf(false) }
  var splitViewMode by remember { mutableStateOf(false) }

  val context = LocalContext.current
  val permission = remember { requiredAudioPermission() }
  var hasPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    )
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasPermission = granted
      if (granted) {
        onScanRequest()
      }
    }

  Box(modifier = Modifier.fillMaxSize()) {
    // Soft translucent scrim allowing live decks & VU meters to stay visible underneath.
    AnimatedVisibility(
      visible = visible,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = onDismiss,
            )
      )
    }

    // Translucent slide-over right panel.
    AnimatedVisibility(
      visible = visible,
      enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
      exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
      modifier = Modifier.align(Alignment.CenterEnd),
    ) {
      Column(
        modifier =
          Modifier.fillMaxHeight()
            .fillMaxWidth(if (splitViewMode && !showHistoryTab) 0.94f else 0.56f)
            .widthIn(min = 300.dp, max = if (splitViewMode && !showHistoryTab) 960.dp else 460.dp)
            .padding(top = 6.dp, bottom = 6.dp, end = 6.dp, start = if (splitViewMode && !showHistoryTab) 6.dp else 0.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(DeckSurface.copy(alpha = 0.92f))
            .border(1.dp, DeckACyan.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = {},
            )
            .padding(top = 10.dp)
            .testTag("library_drawer"),
      ) {
      // Compact Row 1: Title + count + inline LIBRARY/HISTORY tabs + actions
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.LibraryMusic,
          contentDescription = null,
          tint = DeckACyan,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = "${state.filteredTracks.size}/${state.totalTracks}",
          style = MaterialTheme.typography.labelSmall,
          color = TextPrimary,
          maxLines = 1,
        )

        // Inline segmented tab switcher
        Surface(
          onClick = { showHistoryTab = false },
          shape = RoundedCornerShape(7.dp),
          color = if (!showHistoryTab) DeckACyanContainer else ControlWell,
          border = BorderStroke(0.8.dp, if (!showHistoryTab) DeckACyan else HairlineSubtle),
          modifier = Modifier.height(30.dp).testTag("library_tab_tracks"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = "TRACKS",
              style = MaterialTheme.typography.labelSmall,
              color = if (!showHistoryTab) DeckACyan else TextSecondary,
            )
          }
        }
        Surface(
          onClick = { showHistoryTab = true },
          shape = RoundedCornerShape(7.dp),
          color = if (showHistoryTab) DeckBAmberContainer else ControlWell,
          border = BorderStroke(0.8.dp, if (showHistoryTab) DeckBAmber else HairlineSubtle),
          modifier = Modifier.height(30.dp).testTag("library_tab_history"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              Icons.Filled.History,
              contentDescription = null,
              tint = if (showHistoryTab) DeckBAmber else TextSecondary,
              modifier = Modifier.size(12.dp),
            )
            Text(
              text = "${history.size}",
              style = MaterialTheme.typography.labelSmall,
              color = if (showHistoryTab) DeckBAmber else TextSecondary,
            )
          }
        }

        if (state.statusMessage != null && !showHistoryTab) {
          Text(
            text = state.statusMessage,
            style = MaterialTheme.typography.labelSmall,
            color = MeterGreen,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
          )
        } else {
          Spacer(modifier = Modifier.weight(1f))
        }

        if (showHistoryTab && history.isNotEmpty()) {
          IconButton(
            onClick = onClearHistory,
            modifier = Modifier.size(32.dp).testTag("history_clear_button"),
          ) {
            Icon(
              Icons.Filled.DeleteOutline,
              contentDescription = "Clear session history",
              tint = TextSecondary,
              modifier = Modifier.size(16.dp),
            )
          }
        }
        if (!showHistoryTab) {
          Surface(
            onClick = onToggleSortAZ,
            shape = RoundedCornerShape(7.dp),
            color = if (state.sortAlphabetically) DeckACyanContainer else ControlWell,
            border = BorderStroke(0.8.dp, if (state.sortAlphabetically) DeckACyan else HairlineBorder),
            modifier = Modifier.height(30.dp).testTag("library_sort_az_button"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 7.dp)) {
              Icon(
                Icons.Filled.SortByAlpha,
                contentDescription = "Sort A to Z",
                tint = if (state.sortAlphabetically) DeckACyan else TextSecondary,
                modifier = Modifier.size(14.dp),
              )
            }
          }
          Surface(
            onClick = { splitViewMode = !splitViewMode },
            shape = RoundedCornerShape(7.dp),
            color = if (splitViewMode) DeckBAmberContainer else ControlWell,
            border = BorderStroke(0.8.dp, if (splitViewMode) DeckBAmber else HairlineBorder),
            modifier = Modifier.height(30.dp).testTag("library_split_mode_button"),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 7.dp),
              horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
              Icon(
                Icons.Filled.ViewColumn,
                contentDescription = "Toggle dual deck split library",
                tint = if (splitViewMode) DeckBAmber else TextSecondary,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = "SPLIT",
                style = MaterialTheme.typography.labelSmall,
                color = if (splitViewMode) DeckBAmber else TextSecondary,
              )
            }
          }
        }
        OutlinedButton(
          onClick = {
            if (hasPermission) onScanRequest() else permissionLauncher.launch(permission)
          },
          enabled = !state.isScanning,
          shape = RoundedCornerShape(7.dp),
          border = BorderStroke(0.8.dp, DeckACyan.copy(alpha = 0.6f)),
          contentPadding = PaddingValues(horizontal = 8.dp),
          modifier = Modifier.height(30.dp).testTag("library_scan_button"),
        ) {
          if (state.isScanning) {
            CircularProgressIndicator(modifier = Modifier.size(12.dp), color = DeckACyan, strokeWidth = 1.8.dp)
          } else {
            Icon(
              imageVector = Icons.Filled.Refresh,
              contentDescription = stringResource(R.string.library_scan),
              tint = DeckACyan,
              modifier = Modifier.size(14.dp),
            )
          }
          Spacer(modifier = Modifier.width(3.dp))
          Text(
            text = stringResource(if (state.isScanning) R.string.library_scanning else R.string.library_scan),
            style = MaterialTheme.typography.labelSmall,
            color = DeckACyan,
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.size(32.dp).testTag("library_close_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = "Close library",
            tint = TextSecondary,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      if (showHistoryTab) {
        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)
        if (history.isEmpty()) {
          Box(
            modifier = Modifier.fillMaxWidth().padding(32.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "Tracks played this session will appear here automatically.",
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
            items(items = history, key = { it.id }) { entry ->
              SessionHistoryRow(
                entry = entry,
                onLoadToA = { onLoadHistoryToA(entry) },
                onLoadToB = { onLoadHistoryToB(entry) },
              )
            }
          }
        }
      } else {

      // Compact Row 2: Slim Search Input + single horizontal strip of MATCH, BPM, and Key pills
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier =
            Modifier.weight(if (splitViewMode) 0.42f else 0.52f)
              .height(34.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(ControlWell)
              .border(0.8.dp, if (state.searchQuery.isNotEmpty()) DeckACyan else HairlineBorder, RoundedCornerShape(8.dp))
              .padding(horizontal = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(Icons.Filled.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
          androidx.compose.foundation.text.BasicTextField(
            value = state.searchQuery,
            onValueChange = onSearchQueryChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(DeckACyan),
            decorationBox = { innerTextField ->
              Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                if (state.searchQuery.isEmpty()) {
                  Text(
                    text = "Search title, artist, folder…",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                innerTextField()
              }
            },
            modifier = Modifier.weight(1f).testTag("library_search_input"),
          )
          if (state.searchQuery.isNotEmpty()) {
            Icon(
              imageVector = Icons.Filled.Close,
              contentDescription = "Clear search",
              tint = TextSecondary,
              modifier = Modifier.size(15.dp).clickable { onSearchQueryChange("") },
            )
          }
        }

        Row(
          modifier = Modifier.weight(if (splitViewMode) 0.58f else 0.48f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val hasRef = state.referenceKey != null || state.referenceBpm != null
          val matchLabel =
            if (hasRef && state.referenceDeckLabel != null) {
              val keyPart = state.referenceKey?.let { " $it" }.orEmpty()
              "MATCH ${state.referenceDeckLabel}$keyPart"
            } else {
              "MATCH"
            }
          Surface(
            onClick = { if (hasRef || state.matchFilterEnabled) onToggleMatchFilter() },
            shape = RoundedCornerShape(7.dp),
            color = if (state.matchFilterEnabled) MeterGreen.copy(alpha = 0.22f) else ControlWell,
            border = BorderStroke(0.8.dp, if (state.matchFilterEnabled) MeterGreen else if (hasRef) MeterGreen.copy(alpha = 0.48f) else HairlineBorder),
            modifier = Modifier.height(30.dp).testTag("library_match_chip"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
              Text(
                text = matchLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (state.matchFilterEnabled) MeterGreen else if (hasRef) MeterGreen.copy(alpha = 0.85f) else TextMuted,
              )
            }
          }

          BpmFilter.entries.forEach { filter ->
            val selected = state.bpmFilter == filter
            Surface(
              onClick = { onBpmFilterChange(filter) },
              shape = RoundedCornerShape(7.dp),
              color = if (selected) DeckACyanContainer else ControlWell,
              border = BorderStroke(0.8.dp, if (selected) DeckACyan else HairlineBorder),
              modifier = Modifier.height(30.dp),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 7.dp)) {
                Text(
                  text = filter.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (selected) DeckACyan else TextSecondary,
                )
              }
            }
          }

          if (state.availableKeys.isNotEmpty()) {
            state.availableKeys.forEach { key ->
              val selected = state.keyFilter == key
              Surface(
                onClick = { onKeyFilterChange(key) },
                shape = RoundedCornerShape(7.dp),
                color = if (selected) DeckBAmberContainer else ControlWell,
                border = BorderStroke(0.8.dp, if (selected) DeckBAmber else HairlineBorder),
                modifier = Modifier.height(30.dp),
              ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 7.dp)) {
                  Text(
                    text = key,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) DeckBAmber else TextSecondary,
                  )
                }
              }
            }
          }
        }
      }

      HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)

      when {
        !hasPermission && state.totalTracks == 0 -> {
          Column(
            modifier = Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Icon(
              imageVector = Icons.Filled.LibraryMusic,
              contentDescription = null,
              tint = DeckACyan,
              modifier = Modifier.size(36.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = stringResource(R.string.library_permission_title),
              style = MaterialTheme.typography.titleMedium,
              color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = stringResource(R.string.library_permission_body),
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
              onClick = { permissionLauncher.launch(permission) },
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = DeckACyan,
                  contentColor = ConsoleBackground,
                ),
              modifier = Modifier.height(48.dp).testTag("library_grant_permission_button"),
            ) {
              Text(
                text = stringResource(R.string.library_grant_permission),
                style = MaterialTheme.typography.labelMedium,
              )
            }
          }
        }

        state.totalTracks == 0 -> {
          Column(
            modifier = Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Icon(
              imageVector = Icons.Filled.LibraryMusic,
              contentDescription = null,
              tint = TextMuted,
              modifier = Modifier.size(36.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = stringResource(R.string.library_empty_title),
              style = MaterialTheme.typography.titleMedium,
              color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = stringResource(R.string.library_empty_body),
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          }
        }

        state.filteredTracks.isEmpty() -> {
          Box(
            modifier = Modifier.fillMaxWidth().padding(32.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = stringResource(R.string.library_no_matches),
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
            )
          }
        }

        splitViewMode -> {
          Row(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            SplitDeckTrackColumn(
              deckLabel = "DECK A",
              accent = DeckACyan,
              tracks = state.filteredTracks,
              referenceKey = state.referenceKey,
              referenceBpm = state.referenceBpm,
              onSelectTrack = onLoadToA,
              modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            SplitDeckTrackColumn(
              deckLabel = "DECK B",
              accent = DeckBAmber,
              tracks = state.filteredTracks,
              referenceKey = state.referenceKey,
              referenceBpm = state.referenceBpm,
              onSelectTrack = onLoadToB,
              modifier = Modifier.weight(1f).fillMaxHeight(),
            )
          }
        }

        else -> {
          SmartTrackList(state, onLoadToA, onLoadToB, Modifier.fillMaxWidth().weight(1f))
        }
      }
      } // end LIBRARY tab
    }
    }
  }
}

@Composable
private fun LibraryTrackRow(
  track: TrackEntity,
  onMore: () -> Unit,
  isFavorite: Boolean,
  onToggleFavorite: () -> Unit,
  keyMatch: CamelotMatchType,
  isHarmonicMatch: Boolean,
  onLoadToA: () -> Unit,
  onLoadToB: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = if (isHarmonicMatch) MeterGreen.copy(alpha = 0.08f) else ControlWell,
    border =
      BorderStroke(
        width = 1.dp,
        color = if (isHarmonicMatch) MeterGreen.copy(alpha = 0.55f) else HairlineSubtle,
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TrackArt(track.uri)
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = track.title,
          style = MaterialTheme.typography.titleSmall,
          color = TextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${track.artist} • ${track.folder}",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = formatDurationMs(track.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
          )
          Box(
            modifier =
              Modifier.clip(RoundedCornerShape(4.dp))
                .background(DeckSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(4.dp))
                .padding(horizontal = 5.dp, vertical = 2.dp)
          ) {
            Text(
              text =
                if (track.bpm != null) String.format(Locale.US, "%.1f BPM", track.bpm) else "-- BPM",
              style = MaterialTheme.typography.labelSmall,
              color = if (track.bpm != null) DeckACyan else TextMuted,
            )
          }
          Box(
            modifier =
              Modifier.clip(RoundedCornerShape(4.dp))
                .background(DeckSurface)
                .border(1.dp, if (keyMatch.isCompatible) MeterGreen.copy(alpha = 0.65f) else HairlineBorder, RoundedCornerShape(4.dp))
                .padding(horizontal = 5.dp, vertical = 2.dp)
          ) {
            Text(
              text = track.musicalKey ?: "--",
              style = MaterialTheme.typography.labelSmall,
              color =
                when {
                  keyMatch.isCompatible -> MeterGreen
                  track.musicalKey != null -> DeckBAmber
                  else -> TextMuted
                },
            )
          }
          if (isHarmonicMatch && keyMatch.badge != null) {
            Box(
              modifier =
                Modifier.clip(RoundedCornerShape(4.dp))
                  .background(MeterGreen.copy(alpha = 0.18f))
                  .border(0.8.dp, MeterGreen.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                  .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
              Text(
                text = "MATCH ${keyMatch.badge}",
                style = MaterialTheme.typography.labelSmall,
                color = MeterGreen,
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.width(8.dp))

      androidx.compose.material3.TextButton(onClick = onToggleFavorite, modifier = Modifier.size(48.dp)) {
        Text(if (isFavorite) "★" else "☆", color = if (isFavorite) DeckBAmber else TextMuted)
      }

      androidx.compose.material3.TextButton(onClick = onMore, modifier = Modifier.size(48.dp)) {
        Text("＋", color = DeckACyan)
      }

      // One-tap Load to A / B buttons (48.dp touch targets)
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
          onClick = onLoadToA,
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, DeckACyan.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckACyanContainer.copy(alpha = 0.45f)),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.size(48.dp).testTag("library_load_a"),
        ) {
          Text(
            text = stringResource(R.string.load_to_a),
            style = MaterialTheme.typography.labelLarge,
            color = DeckACyan,
          )
        }

        OutlinedButton(
          onClick = onLoadToB,
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, DeckBAmber.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckBAmberContainer.copy(alpha = 0.45f)),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.size(48.dp).testTag("library_load_b"),
        ) {
          Text(
            text = stringResource(R.string.load_to_b),
            style = MaterialTheme.typography.labelLarge,
            color = DeckBAmber,
          )
        }
      }
    }
  }
}

private fun formatDurationMs(durationMs: Long): String {
  val totalSecs = (durationMs / 1000L).coerceAtLeast(0L)
  val mins = totalSecs / 60L
  val secs = totalSecs % 60L
  return String.format(Locale.US, "%d:%02d", mins, secs)
}

@Composable
private fun SessionHistoryRow(
  entry: SessionHistoryEntity,
  onLoadToA: () -> Unit,
  onLoadToB: () -> Unit,
) {
  val timeLabel = remember(entry.playedAtMs) {
    SimpleDateFormat("HH:mm", Locale.US).format(Date(entry.playedAtMs))
  }
  val deckAccent = if (entry.deckLabel == "A") DeckACyan else DeckBAmber
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = ControlWell,
    border = BorderStroke(1.dp, HairlineSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = entry.title,
          style = MaterialTheme.typography.titleSmall,
          color = TextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${entry.artist} • $timeLabel",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier =
              Modifier.clip(RoundedCornerShape(4.dp))
                .background(deckAccent.copy(alpha = 0.16f))
                .border(0.8.dp, deckAccent.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                .padding(horizontal = 5.dp, vertical = 1.dp)
          ) {
            Text(text = "DECK ${entry.deckLabel}", style = MaterialTheme.typography.labelSmall, color = deckAccent)
          }
          entry.bpm?.let { bpm ->
            Text(
              text = String.format(Locale.US, "%.1f BPM", bpm),
              style = MaterialTheme.typography.labelSmall,
              color = TextMuted,
            )
          }
          entry.musicalKey?.let { key ->
            Text(text = key, style = MaterialTheme.typography.labelSmall, color = MeterGreen)
          }
        }
      }
      Spacer(modifier = Modifier.width(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
          onClick = onLoadToA,
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, DeckACyan.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckACyanContainer.copy(alpha = 0.45f)),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.size(48.dp),
        ) {
          Text(text = "A", style = MaterialTheme.typography.labelLarge, color = DeckACyan)
        }
        OutlinedButton(
          onClick = onLoadToB,
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, DeckBAmber.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckBAmberContainer.copy(alpha = 0.45f)),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.size(48.dp),
        ) {
          Text(text = "B", style = MaterialTheme.typography.labelLarge, color = DeckBAmber)
        }
      }
    }
  }
}

@Composable
private fun SplitDeckTrackColumn(
  deckLabel: String,
  accent: Color,
  tracks: List<TrackEntity>,
  referenceKey: String?,
  referenceBpm: Float?,
  onSelectTrack: (TrackEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(10.dp))
        .background(ControlWell.copy(alpha = 0.7f))
        .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(10.dp)),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .background(accent.copy(alpha = 0.14f))
          .padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = "TAP TO LOAD → $deckLabel",
        style = MaterialTheme.typography.labelSmall,
        color = accent,
      )
      Text(
        text = "${tracks.size}",
        style = MaterialTheme.typography.labelSmall,
        color = TextMuted,
      )
    }
    HorizontalDivider(color = accent.copy(alpha = 0.25f), thickness = 1.dp)
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(6.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      items(items = tracks, key = { "${deckLabel}_${it.uri}" }) { track ->
        val keyMatch = CamelotMatcher.matchKeys(referenceKey, track.musicalKey)
        val fullMatch = keyMatch.isCompatible && CamelotMatcher.isBpmCompatible(referenceBpm, track.bpm)
        Surface(
          onClick = { onSelectTrack(track) },
          shape = RoundedCornerShape(7.dp),
          color = if (fullMatch) MeterGreen.copy(alpha = 0.10f) else DeckSurface.copy(alpha = 0.85f),
          border = BorderStroke(0.8.dp, if (fullMatch) MeterGreen.copy(alpha = 0.55f) else HairlineSubtle),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${track.artist} • ${formatDurationMs(track.durationMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (track.bpm != null) {
              Text(
                text = String.format(Locale.US, "%.0f", track.bpm),
                style = MaterialTheme.typography.labelSmall,
                color = accent,
              )
            }
            if (track.musicalKey != null) {
              Text(
                text = track.musicalKey,
                style = MaterialTheme.typography.labelSmall,
                color = if (keyMatch.isCompatible) MeterGreen else DeckBAmber,
              )
            }
          }
        }
      }
    }
  }
}

private val artCache = android.util.LruCache<String, android.graphics.Bitmap>(80)

@Composable
private fun TrackArt(uri: String) {
  val ctx = androidx.compose.ui.platform.LocalContext.current
  val art = remember(uri) { androidx.compose.runtime.mutableStateOf(artCache.get(uri)) }
  androidx.compose.runtime.LaunchedEffect(uri) {
    if (art.value == null && android.os.Build.VERSION.SDK_INT >= 29) {
      art.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
          ctx.contentResolver.loadThumbnail(android.net.Uri.parse(uri), android.util.Size(128, 128), null)
        }.getOrNull()?.also { artCache.put(uri, it) }
      }
    }
  }
  Box(
    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(DeckSurface),
    contentAlignment = Alignment.Center,
  ) {
    val bmp = art.value
    if (bmp != null) {
      androidx.compose.foundation.Image(bmp.asImageBitmap(), null, Modifier.size(48.dp))
    } else {
      Text("♪", color = TextMuted)
    }
  }
}

@Composable
private fun SmartTrackList(
  state: LibraryUiState,
  onLoadToA: (TrackEntity) -> Unit,
  onLoadToB: (TrackEntity) -> Unit,
  modifier: Modifier,
) {
  val ctx = androidx.compose.ui.platform.LocalContext.current
  val prefs = remember { ctx.getSharedPreferences("library", android.content.Context.MODE_PRIVATE) }
  val version = remember { androidx.compose.runtime.mutableStateOf(0) }
  fun list(key: String): List<String> {
    version.value
    return prefs.getString(key, "").orEmpty().split('\n').filter { it.isNotEmpty() }
  }
  fun save(key: String, value: List<String>) {
    prefs.edit().putString(key, value.joinToString("\n")).apply()
    version.value++
  }
  val chip = remember { androidx.compose.runtime.mutableStateOf("ALL") }
  val adding = remember { androidx.compose.runtime.mutableStateOf<TrackEntity?>(null) }
  val newName = remember { androidx.compose.runtime.mutableStateOf("") }
  val scope = androidx.compose.runtime.rememberCoroutineScope()
  val listState = androidx.compose.foundation.lazy.rememberLazyListState()

  val favs = list("fav")
  val playlists = list("playlists")
  val byUri = state.filteredTracks.associateBy { it.uri }
  val shown = when (val c = chip.value) {
    "ALL" -> state.filteredTracks
    "★ FAVS" -> state.filteredTracks.filter { it.uri in favs }
    "RECENT" -> list("recent").mapNotNull { byUri[it] }
    "NEXT UP" -> list("queue").mapNotNull { byUri[it] }
    "SUGGESTED" -> state.filteredTracks.filter {
      CamelotMatcher.matchKeys(state.referenceKey, it.musicalKey).isCompatible &&
        CamelotMatcher.isBpmCompatible(state.referenceBpm, it.bpm)
    }
    else -> list("pl:$c").mapNotNull { byUri[it] }
  }

  fun load(track: TrackEntity, target: (TrackEntity) -> Unit) {
    save("recent", (listOf(track.uri) + (list("recent") - track.uri)).take(50))
    save("queue", list("queue") - track.uri)
    target(track)
  }

  Column(modifier) {
    Row(
      Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      (listOf("ALL", "★ FAVS", "RECENT", "NEXT UP", "SUGGESTED") + playlists).forEach { name ->
        androidx.compose.material3.FilterChip(
          selected = chip.value == name,
          onClick = { chip.value = name },
          label = { Text(name) },
        )
      }
    }
    Row(Modifier.fillMaxWidth().weight(1f)) {
      LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxHeight(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(items = shown, key = { it.uri }) { track ->
          val keyMatch = CamelotMatcher.matchKeys(state.referenceKey, track.musicalKey)
          LibraryTrackRow(
            track = track,
            onMore = { adding.value = track },
            isFavorite = track.uri in favs,
            onToggleFavorite = { save("fav", if (track.uri in favs) favs - track.uri else favs + track.uri) },
            keyMatch = keyMatch,
            isHarmonicMatch = keyMatch.isCompatible && CamelotMatcher.isBpmCompatible(state.referenceBpm, track.bpm),
            onLoadToA = { load(track, onLoadToA) },
            onLoadToB = { load(track, onLoadToB) },
          )
        }
      }
      // Fast-scroll letters (the list is title-ordered in ALL and FAVS).
      if (chip.value == "ALL" || chip.value == "★ FAVS") {
        val letters = shown.map { it.title.firstOrNull()?.uppercaseChar() ?: '#' }
        Column(Modifier.width(28.dp).fillMaxHeight()) {
          letters.distinct().take(30).forEach { ch ->
            Box(
              Modifier.fillMaxWidth().weight(1f).clickable {
                scope.launch { listState.scrollToItem(letters.indexOf(ch)) }
              },
              contentAlignment = Alignment.Center,
            ) { Text(ch.toString(), style = MaterialTheme.typography.labelSmall, color = DeckACyan) }
          }
        }
      }
    }
  }

  adding.value?.let { track ->
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { adding.value = null },
      title = { Text("Add to") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          androidx.compose.material3.TextButton(onClick = {
            save("queue", list("queue") - track.uri + track.uri)
            adding.value = null
          }) { Text("Next up") }
          playlists.forEach { name ->
            androidx.compose.material3.TextButton(onClick = {
              save("pl:$name", list("pl:$name") - track.uri + track.uri)
              adding.value = null
            }) { Text(name) }
          }
          androidx.compose.material3.OutlinedTextField(
            value = newName.value,
            onValueChange = { newName.value = it.replace("\n", "") },
            label = { Text("New playlist") },
            singleLine = true,
          )
        }
      },
      confirmButton = {
        androidx.compose.material3.TextButton(onClick = {
          val name = newName.value.trim()
          if (name.isNotEmpty()) {
            save("playlists", list("playlists") - name + name)
            save("pl:$name", list("pl:$name") - track.uri + track.uri)
            newName.value = ""
          }
          adding.value = null
        }) { Text("OK") }
      },
    )
  }
}
