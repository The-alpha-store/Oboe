package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.CamelotMatchType
import com.example.audio.CamelotMatcher
import com.example.audio.EnergyGoal
import com.example.audio.TrackGroup
import com.example.audio.TrackSortField
import com.example.audio.rememberAlbumArt
import com.example.data.SessionHistoryEntity
import com.example.data.TrackEntity
import com.example.ui.BpmFilter
import com.example.ui.LibraryUiState
import com.example.ui.PlaylistSummary
import com.example.ui.QueueEntry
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LibraryTab {
  TRACKS,
  FAVORITES,
  PLAYLISTS,
  QUEUE,
  TOP_10,
  HISTORY,
}

private fun requiredAudioPermission(): String {
  return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    Manifest.permission.READ_MEDIA_AUDIO
  } else {
    Manifest.permission.READ_EXTERNAL_STORAGE
  }
}

/**
 * Compact slide-over library overlay drawer optimized for phone landscape and 5,000+ songs.
 * Features multi-key sorting, duplicate grouping, background library analysis progress,
 * Top 10 smart suggestions with learning & Auto Mix, and inline BPM/Key editing.
 */
@Composable
fun LibraryOverlayDrawer(
  visible: Boolean,
  state: LibraryUiState,
  history: List<SessionHistoryEntity> = emptyList(),
  playlists: List<PlaylistSummary> = emptyList(),
  selectedPlaylistId: Long? = null,
  selectedPlaylistTracks: List<TrackEntity> = emptyList(),
  queueEntries: List<QueueEntry> = emptyList(),
  onSearchQueryChange: (String) -> Unit,
  onBpmFilterChange: (BpmFilter) -> Unit,
  onKeyFilterChange: (String?) -> Unit,
  onToggleMatchFilter: () -> Unit,
  onPrimarySortChange: (TrackSortField) -> Unit = {},
  onSecondarySortChange: (TrackSortField?) -> Unit = {},
  onToggleGroupDuplicates: () -> Unit = {},
  onEnergyGoalChange: (EnergyGoal) -> Unit = {},
  onSkipSuggestion: (String) -> Unit = {},
  onToggleAnalyzeLibrary: () -> Unit = {},
  onAutoMix: () -> Unit = {},
  onEditTrackMetadata: (TrackEntity) -> Unit = {},
  onToggleFavorite: (TrackEntity) -> Unit = {},
  onSelectPlaylist: (Long?) -> Unit = {},
  onCreatePlaylist: (String, String?) -> Unit = { _, _ -> },
  onRenamePlaylist: (Long, String) -> Unit = { _, _ -> },
  onDeletePlaylist: (Long) -> Unit = {},
  onAddTrackToPlaylist: (Long, TrackEntity) -> Unit = { _, _ -> },
  onRemoveTrackFromPlaylist: (Long, String) -> Unit = { _, _ -> },
  onEnqueueTrack: (TrackEntity) -> Unit = {},
  onEnqueueTrackNext: (TrackEntity) -> Unit = {},
  onMoveQueueItem: (Long, Boolean) -> Unit = { _, _ -> },
  onRemoveQueueItem: (Long) -> Unit = {},
  onClearQueue: () -> Unit = {},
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
  var activeTab by remember { mutableStateOf(LibraryTab.TRACKS) }
  var splitViewMode by remember { mutableStateOf(false) }
  var showSecondaryMenu by remember { mutableStateOf(false) }
  var expandedDuplicateUri by remember { mutableStateOf<String?>(null) }
  var addToPlaylistTrack by remember { mutableStateOf<TrackEntity?>(null) }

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
      if (granted) onScanRequest()
    }

  Box(modifier = Modifier.fillMaxSize()) {
    AnimatedVisibility(
      visible = visible,
      enter = fadeIn(tween(130)),
      exit = fadeOut(tween(110)),
    ) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.44f))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = onDismiss,
            )
      )
    }

    AnimatedVisibility(
      visible = visible,
      enter =
        slideInHorizontally(
          animationSpec = spring(dampingRatio = 0.88f, stiffness = 720f, visibilityThreshold = IntOffset(1, 0)),
          initialOffsetX = { it },
        ) + fadeIn(tween(120)),
      exit =
        slideOutHorizontally(
          animationSpec = tween(140, easing = FastOutSlowInEasing),
          targetOffsetX = { it },
        ) + fadeOut(tween(110)),
      modifier = Modifier.align(Alignment.CenterEnd),
    ) {
      val wideDrawer = (splitViewMode && activeTab == LibraryTab.TRACKS) || activeTab == LibraryTab.PLAYLISTS
      Column(
        modifier =
          Modifier.fillMaxHeight()
            .fillMaxWidth(if (wideDrawer) 0.94f else 0.78f)
            .widthIn(min = 420.dp, max = if (wideDrawer) 980.dp else 680.dp)
            .padding(top = 4.dp, bottom = 4.dp, end = 4.dp, start = if (wideDrawer) 4.dp else 0.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(DeckSurface.copy(alpha = 0.94f))
            .border(1.dp, DeckACyan.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = {},
            )
            .padding(top = 6.dp)
            .testTag("library_drawer"),
      ) {
        // Ultra-compact Row 1: Count + scrollable tabs + Analyze + Split + Scan + Close
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.LibraryMusic,
            contentDescription = null,
            tint = DeckACyan,
            modifier = Modifier.size(15.dp),
          )
          Text(
            text = "${state.groupedTracks.size}/${state.totalTracks}",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = TextPrimary,
            maxLines = 1,
          )

          Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            LibraryTabPill(
              label = "TRACKS",
              selected = activeTab == LibraryTab.TRACKS,
              accent = DeckACyan,
              container = DeckACyanContainer,
              testTag = "library_tab_tracks",
              onClick = { activeTab = LibraryTab.TRACKS },
            )
            LibraryTabPill(
              label = "FAV ${state.favoritesCount}",
              selected = activeTab == LibraryTab.FAVORITES,
              accent = MeterYellow,
              container = MeterYellow.copy(alpha = 0.22f),
              icon = Icons.Filled.Star,
              testTag = "library_tab_favorites",
              onClick = { activeTab = LibraryTab.FAVORITES },
            )
            LibraryTabPill(
              label = "LISTS ${playlists.size}",
              selected = activeTab == LibraryTab.PLAYLISTS,
              accent = DeckACyan,
              container = DeckACyanContainer,
              icon = Icons.AutoMirrored.Filled.PlaylistAdd,
              testTag = "library_tab_playlists",
              onClick = { activeTab = LibraryTab.PLAYLISTS },
            )
            LibraryTabPill(
              label = "Q ${queueEntries.size}",
              selected = activeTab == LibraryTab.QUEUE,
              accent = MeterGreen,
              container = MeterGreen.copy(alpha = 0.22f),
              icon = Icons.AutoMirrored.Filled.QueueMusic,
              testTag = "library_tab_queue",
              onClick = { activeTab = LibraryTab.QUEUE },
            )
            LibraryTabPill(
              label = "TOP 10",
              selected = activeTab == LibraryTab.TOP_10,
              accent = MeterGreen,
              container = MeterGreen.copy(alpha = 0.22f),
              icon = Icons.Filled.AutoAwesome,
              testTag = "library_tab_top10",
              onClick = { activeTab = LibraryTab.TOP_10 },
            )
            LibraryTabPill(
              label = "${history.size}",
              selected = activeTab == LibraryTab.HISTORY,
              accent = DeckBAmber,
              container = DeckBAmberContainer,
              icon = Icons.Filled.History,
              testTag = "library_tab_history",
              onClick = { activeTab = LibraryTab.HISTORY },
            )
          }

          if (activeTab == LibraryTab.HISTORY && history.isNotEmpty()) {
            IconButton(
              onClick = onClearHistory,
              modifier = Modifier.minimumInteractiveComponentSize().size(32.dp).testTag("history_clear_button"),
            ) {
              Icon(Icons.Filled.DeleteOutline, contentDescription = "Clear history", tint = TextSecondary, modifier = Modifier.size(16.dp))
            }
          }

          if (activeTab != LibraryTab.HISTORY) {
            val analyzing = state.analysisProgress.isRunning
            val paused = state.analysisProgress.isPausedForPlayback
            Surface(
              onClick = onToggleAnalyzeLibrary,
              shape = RoundedCornerShape(6.dp),
              color = when {
                paused -> MeterYellow.copy(alpha = 0.2f)
                analyzing -> MeterGreen.copy(alpha = 0.2f)
                else -> ControlWell
              },
              border = BorderStroke(
                0.8.dp,
                when {
                  paused -> MeterYellow
                  analyzing -> MeterGreen
                  else -> HairlineBorder
                },
              ),
              modifier = Modifier.minimumInteractiveComponentSize().height(28.dp).testTag("library_analyze_button"),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                if (analyzing && !paused) {
                  CircularProgressIndicator(modifier = Modifier.size(10.dp), color = MeterGreen, strokeWidth = 1.6.dp)
                } else {
                  Icon(
                    imageVector = Icons.Filled.Analytics,
                    contentDescription = "Analyze library",
                    tint = if (paused) MeterYellow else if (analyzing) MeterGreen else TextSecondary,
                    modifier = Modifier.size(13.dp),
                  )
                }
                Text(
                  text = when {
                    paused -> "PAUSED"
                    analyzing -> "STOP"
                    else -> "ANALYZE"
                  },
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                  color = if (paused) MeterYellow else if (analyzing) MeterGreen else TextSecondary,
                  maxLines = 1,
                )
              }
            }
          }

          if (activeTab == LibraryTab.TRACKS) {
            Surface(
              onClick = { splitViewMode = !splitViewMode },
              shape = RoundedCornerShape(6.dp),
              color = if (splitViewMode) DeckBAmberContainer else ControlWell,
              border = BorderStroke(0.8.dp, if (splitViewMode) DeckBAmber else HairlineBorder),
              modifier = Modifier.minimumInteractiveComponentSize().height(28.dp).testTag("library_split_mode_button"),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Icon(
                  Icons.Filled.ViewColumn,
                  contentDescription = "Toggle dual deck split library",
                  tint = if (splitViewMode) DeckBAmber else TextSecondary,
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = "SPLIT",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                  color = if (splitViewMode) DeckBAmber else TextSecondary,
                )
              }
            }
          }

          OutlinedButton(
            onClick = { if (hasPermission) onScanRequest() else permissionLauncher.launch(permission) },
            enabled = !state.isScanning,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(0.8.dp, DeckACyan.copy(alpha = 0.6f)),
            contentPadding = PaddingValues(horizontal = 6.dp),
            modifier = Modifier.minimumInteractiveComponentSize().height(28.dp).testTag("library_scan_button"),
          ) {
            if (state.isScanning) {
              CircularProgressIndicator(modifier = Modifier.size(10.dp), color = DeckACyan, strokeWidth = 1.6.dp)
            } else {
              Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.library_scan), tint = DeckACyan, modifier = Modifier.size(13.dp))
            }
            Spacer(modifier = Modifier.width(3.dp))
            Text(
              text = stringResource(if (state.isScanning) R.string.library_scanning else R.string.library_scan),
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
              color = DeckACyan,
            )
          }

          IconButton(
            onClick = onDismiss,
            modifier = Modifier.minimumInteractiveComponentSize().size(32.dp).testTag("library_close_button"),
          ) {
            Icon(Icons.Filled.Close, contentDescription = "Close library", tint = TextSecondary, modifier = Modifier.size(17.dp))
          }
        }

        // Inline background analysis progress strip
        val prog = state.analysisProgress
        if (prog.isRunning || state.statusMessage != null) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = when {
                  prog.isPausedForPlayback -> "Paused during playback (${prog.analyzedCount}/${prog.totalCount})"
                  prog.isRunning -> "Analyzing ${prog.analyzedCount}/${prog.totalCount}: ${prog.currentTrackTitle.orEmpty()}"
                  else -> state.statusMessage.orEmpty()
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = if (prog.isPausedForPlayback) MeterYellow else MeterGreen,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              if (state.totalTracks > 0 && !prog.isRunning) {
                Text(
                  text = "${state.analyzedCount}/${state.totalTracks} analyzed",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                  color = TextMuted,
                  maxLines = 1,
                )
              }
            }
            if (prog.isRunning) {
              LinearProgressIndicator(
                progress = { prog.fraction },
                color = if (prog.isPausedForPlayback) MeterYellow else MeterGreen,
                trackColor = ControlWell,
                modifier = Modifier.fillMaxWidth().height(2.5.dp).clip(RoundedCornerShape(2.dp)),
              )
            }
          }
        }

        when (activeTab) {
          LibraryTab.HISTORY -> {
            Spacer(modifier = Modifier.height(3.dp))
            HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)
            if (history.isEmpty()) {
              Box(modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                  text = "Tracks played this session will appear here automatically.",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
              }
            } else {
              LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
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
          }

          LibraryTab.FAVORITES -> {
            Spacer(modifier = Modifier.height(3.dp))
            HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)
            if (state.favoriteGroups.isEmpty()) {
              Box(modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                  text = "No favourites yet. Tap the star on any track to save it here.",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
              }
            } else {
              LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                items(items = state.favoriteGroups, key = { "fav_${it.primary.uri}" }) { group ->
                  val track = group.primary
                  val keyMatch = CamelotMatcher.matchKeys(state.referenceKey, track.musicalKey)
                  val isFullMatch =
                    keyMatch.isCompatible && CamelotMatcher.isBpmCompatible(state.referenceBpm, track.bpm)
                  val isExpanded = expandedDuplicateUri == track.uri
                  LibraryTrackRow(
                    group = group,
                    keyMatch = keyMatch,
                    isHarmonicMatch = isFullMatch,
                    duplicatesExpanded = isExpanded,
                    onToggleDuplicates = {
                      expandedDuplicateUri = if (isExpanded) null else track.uri
                    },
                    onToggleFavorite = onToggleFavorite,
                    onEnqueue = onEnqueueTrack,
                    onAddToPlaylist = { addToPlaylistTrack = it },
                    onEditMetadata = onEditTrackMetadata,
                    onLoadToA = onLoadToA,
                    onLoadToB = onLoadToB,
                  )
                }
              }
            }
          }

          LibraryTab.PLAYLISTS -> {
            Spacer(modifier = Modifier.height(2.dp))
            PlaylistsLibraryTab(
              playlists = playlists,
              selectedPlaylistId = selectedPlaylistId,
              selectedTracks = selectedPlaylistTracks,
              onSelectPlaylist = onSelectPlaylist,
              onCreatePlaylist = { name -> onCreatePlaylist(name, null) },
              onRenamePlaylist = onRenamePlaylist,
              onDeletePlaylist = onDeletePlaylist,
              onRemoveTrack = onRemoveTrackFromPlaylist,
              onEnqueueTrack = onEnqueueTrack,
              onLoadToA = onLoadToA,
              onLoadToB = onLoadToB,
              modifier = Modifier.weight(1f),
            )
          }

          LibraryTab.QUEUE -> {
            Spacer(modifier = Modifier.height(2.dp))
            QueueLibraryTab(
              entries = queueEntries,
              onMoveItem = onMoveQueueItem,
              onRemoveItem = onRemoveQueueItem,
              onClearQueue = onClearQueue,
              onLoadToA = onLoadToA,
              onLoadToB = onLoadToB,
              modifier = Modifier.weight(1f),
            )
          }

          LibraryTab.TOP_10 -> {
            Spacer(modifier = Modifier.height(2.dp))
            LibraryTopSuggestionsTab(
              state = state,
              onEnergyGoalChange = onEnergyGoalChange,
              onAutoMix = onAutoMix,
              onSkipSuggestion = onSkipSuggestion,
              onEnqueue = onEnqueueTrack,
              onLoadToA = onLoadToA,
              onLoadToB = onLoadToB,
              modifier = Modifier.weight(1f),
            )
          }

          LibraryTab.TRACKS -> {
            // Compact Row 2: Search + Match/BPM/Key filter chips
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Row(
                modifier =
                  Modifier.weight(if (splitViewMode) 0.40f else 0.48f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(ControlWell)
                    .border(0.8.dp, if (state.searchQuery.isNotEmpty()) DeckACyan else HairlineBorder, RoundedCornerShape(7.dp))
                    .padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                BasicTextField(
                  value = state.searchQuery,
                  onValueChange = onSearchQueryChange,
                  singleLine = true,
                  textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary, fontSize = 11.sp),
                  cursorBrush = SolidColor(DeckACyan),
                  decorationBox = { inner ->
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                      if (state.searchQuery.isEmpty()) {
                        Text(
                          text = "Search title, artist, genre…",
                          style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                          color = TextMuted,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                      inner()
                    }
                  },
                  modifier = Modifier.weight(1f).testTag("library_search_input"),
                )
                if (state.searchQuery.isNotEmpty()) {
                  Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Clear search",
                    tint = TextSecondary,
                    modifier = Modifier.size(14.dp).clickable { onSearchQueryChange("") },
                  )
                }
              }

              Row(
                modifier = Modifier.weight(if (splitViewMode) 0.60f else 0.52f).horizontalScroll(rememberScrollState()),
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
                CompactFilterChip(
                  label = matchLabel,
                  selected = state.matchFilterEnabled,
                  accent = MeterGreen,
                  container = MeterGreen.copy(alpha = 0.22f),
                  enabled = hasRef || state.matchFilterEnabled,
                  testTag = "library_match_chip",
                  onClick = { if (hasRef || state.matchFilterEnabled) onToggleMatchFilter() },
                )
                BpmFilter.entries.forEach { filter ->
                  CompactFilterChip(
                    label = filter.label,
                    selected = state.bpmFilter == filter,
                    accent = DeckACyan,
                    container = DeckACyanContainer,
                    onClick = { onBpmFilterChange(filter) },
                  )
                }
                state.availableKeys.forEach { key ->
                  CompactFilterChip(
                    label = key,
                    selected = state.keyFilter == key,
                    accent = DeckBAmber,
                    container = DeckBAmberContainer,
                    onClick = { onKeyFilterChange(key) },
                  )
                }
              }
            }

            // Compact Row 3: Multi-key Sort bar + Secondary sort dropdown + Duplicate group toggle
            val sortPref = state.sortPreference
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                TrackSortField.entries.forEach { field ->
                  val isPrimary = sortPref.primary == field
                  val label = if (isPrimary) "${field.label} ${sortPref.primaryDirection.arrow}" else field.label
                  CompactFilterChip(
                    label = label,
                    selected = isPrimary,
                    accent = DeckACyan,
                    container = DeckACyanContainer,
                    testTag = "sort_primary_${field.name.lowercase(Locale.US)}",
                    onClick = { onPrimarySortChange(field) },
                  )
                }
              }

              Box {
                val secLabel = sortPref.secondary?.let { "2nd: ${it.label} ${sortPref.secondaryDirection.arrow}" } ?: "2nd: —"
                CompactFilterChip(
                  label = secLabel,
                  selected = sortPref.secondary != null,
                  accent = DeckBAmber,
                  container = DeckBAmberContainer,
                  testTag = "sort_secondary_button",
                  onClick = { showSecondaryMenu = true },
                )
                DropdownMenu(
                  expanded = showSecondaryMenu,
                  onDismissRequest = { showSecondaryMenu = false },
                ) {
                  DropdownMenuItem(
                    text = { Text("None") },
                    onClick = {
                      onSecondarySortChange(null)
                      showSecondaryMenu = false
                    },
                  )
                  TrackSortField.entries.filter { it != sortPref.primary }.forEach { field ->
                    val isSec = sortPref.secondary == field
                    DropdownMenuItem(
                      text = {
                        Text(if (isSec) "${field.label} ${sortPref.secondaryDirection.arrow} (tap flips)" else field.label)
                      },
                      onClick = {
                        onSecondarySortChange(field)
                        showSecondaryMenu = false
                      },
                    )
                  }
                }
              }

              val dupLabel =
                if (sortPref.groupDuplicates && state.duplicateCopiesHidden > 0) {
                  "DUP -${state.duplicateCopiesHidden}"
                } else {
                  "GROUP"
                }
              CompactFilterChip(
                label = dupLabel,
                selected = sortPref.groupDuplicates,
                accent = MeterGreen,
                container = MeterGreen.copy(alpha = 0.2f),
                testTag = "library_group_duplicates_toggle",
                onClick = onToggleGroupDuplicates,
              )
            }

            HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)

            when {
              !hasPermission && state.totalTracks == 0 -> {
                EmptyLibraryMessage(
                  title = stringResource(R.string.library_permission_title),
                  body = stringResource(R.string.library_permission_body),
                  buttonLabel = stringResource(R.string.library_grant_permission),
                  onButtonClick = { permissionLauncher.launch(permission) },
                  buttonTag = "library_grant_permission_button",
                )
              }

              state.totalTracks == 0 -> {
                EmptyLibraryMessage(
                  title = stringResource(R.string.library_empty_title),
                  body = stringResource(R.string.library_empty_body),
                )
              }

              state.groupedTracks.isEmpty() -> {
                Box(modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
                  Text(
                    text = stringResource(R.string.library_no_matches),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                  )
                }
              }

              splitViewMode -> {
                Row(
                  modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp, vertical = 5.dp),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  SplitDeckTrackColumn(
                    deckLabel = "DECK A",
                    accent = DeckACyan,
                    groups = state.groupedTracks,
                    referenceKey = state.referenceKey,
                    referenceBpm = state.referenceBpm,
                    onSelectTrack = onLoadToA,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                  )
                  SplitDeckTrackColumn(
                    deckLabel = "DECK B",
                    accent = DeckBAmber,
                    groups = state.groupedTracks,
                    referenceKey = state.referenceKey,
                    referenceBpm = state.referenceBpm,
                    onSelectTrack = onLoadToB,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                  )
                }
              }

              else -> {
                LazyColumn(
                  modifier = Modifier.fillMaxWidth().weight(1f),
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                  verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  items(items = state.groupedTracks, key = { it.primary.uri }) { group ->
                    val track = group.primary
                    val keyMatch = CamelotMatcher.matchKeys(state.referenceKey, track.musicalKey)
                    val isFullMatch =
                      keyMatch.isCompatible && CamelotMatcher.isBpmCompatible(state.referenceBpm, track.bpm)
                    val isExpanded = expandedDuplicateUri == track.uri
                    LibraryTrackRow(
                      group = group,
                      keyMatch = keyMatch,
                      isHarmonicMatch = isFullMatch,
                      duplicatesExpanded = isExpanded,
                      onToggleDuplicates = {
                        expandedDuplicateUri = if (isExpanded) null else track.uri
                      },
                      onToggleFavorite = onToggleFavorite,
                      onEnqueue = onEnqueueTrack,
                      onAddToPlaylist = { addToPlaylistTrack = it },
                      onEditMetadata = onEditTrackMetadata,
                      onLoadToA = onLoadToA,
                      onLoadToB = onLoadToB,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  addToPlaylistTrack?.let { track ->
    AddToPlaylistDialog(
      track = track,
      playlists = playlists,
      onAddToPlaylist = { playlistId -> onAddTrackToPlaylist(playlistId, track) },
      onCreateAndAdd = { name -> onCreatePlaylist(name, track.uri) },
      onEnqueueNext = { onEnqueueTrackNext(track) },
      onDismiss = { addToPlaylistTrack = null },
    )
  }
}

@Composable
private fun LibraryTabPill(
  label: String,
  selected: Boolean,
  accent: Color,
  container: Color,
  testTag: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(6.dp),
    color = if (selected) container else ControlWell,
    border = BorderStroke(0.8.dp, if (selected) accent else HairlineSubtle),
    modifier = Modifier.minimumInteractiveComponentSize().height(28.dp).testTag(testTag),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 7.dp),
      horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      if (icon != null) {
        Icon(icon, contentDescription = null, tint = if (selected) accent else TextSecondary, modifier = Modifier.size(12.dp))
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
        color = if (selected) accent else TextSecondary,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun CompactFilterChip(
  label: String,
  selected: Boolean,
  accent: Color,
  container: Color,
  enabled: Boolean = true,
  testTag: String? = null,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(6.dp),
    color = if (selected) container else ControlWell,
    border = BorderStroke(0.8.dp, if (selected) accent else if (enabled) HairlineBorder else HairlineSubtle),
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .height(25.dp)
      .let { if (testTag != null) it.testTag(testTag) else it },
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
        color = if (selected) accent else if (enabled) TextSecondary else TextMuted,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun EmptyLibraryMessage(
  title: String,
  body: String,
  buttonLabel: String? = null,
  onButtonClick: (() -> Unit)? = null,
  buttonTag: String = "",
) {
  Column(
    modifier = Modifier.fillMaxWidth().padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(Icons.Filled.LibraryMusic, contentDescription = null, tint = DeckACyan, modifier = Modifier.size(32.dp))
    Spacer(modifier = Modifier.height(8.dp))
    Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
    Spacer(modifier = Modifier.height(4.dp))
    Text(text = body, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    if (buttonLabel != null && onButtonClick != null) {
      Spacer(modifier = Modifier.height(12.dp))
      Button(
        onClick = onButtonClick,
        colors = ButtonDefaults.buttonColors(containerColor = DeckACyan, contentColor = ConsoleBackground),
        modifier = Modifier.height(44.dp).testTag(buttonTag),
      ) {
        Text(text = buttonLabel, style = MaterialTheme.typography.labelMedium)
      }
    }
  }
}

@Composable
private fun LibraryTrackRow(
  group: TrackGroup,
  keyMatch: CamelotMatchType,
  isHarmonicMatch: Boolean,
  duplicatesExpanded: Boolean,
  onToggleDuplicates: () -> Unit,
  onToggleFavorite: (TrackEntity) -> Unit,
  onEnqueue: (TrackEntity) -> Unit,
  onAddToPlaylist: (TrackEntity) -> Unit,
  onEditMetadata: (TrackEntity) -> Unit,
  onLoadToA: (TrackEntity) -> Unit,
  onLoadToB: (TrackEntity) -> Unit,
) {
  val track = group.primary
  Surface(
    shape = RoundedCornerShape(9.dp),
    color = if (isHarmonicMatch) MeterGreen.copy(alpha = 0.08f) else ControlWell,
    border = BorderStroke(0.9.dp, if (isHarmonicMatch) MeterGreen.copy(alpha = 0.55f) else HairlineSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val albumArt = rememberAlbumArt(track.uri, targetPx = 96)
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(36.dp)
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
            Icon(Icons.Filled.LibraryMusic, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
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
          val genrePart = track.genre?.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
          Text(
            text = "${track.artist} • ${track.folder}$genrePart • ${formatDurationMs(track.durationMs)}",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, lineHeight = 11.sp),
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            MetaBadge(
              text = track.bpm?.let { String.format(Locale.US, "%.1f BPM", it) } ?: "-- BPM",
              color = if (track.bpm != null) DeckACyan else TextMuted,
            )
            MetaBadge(
              text = track.musicalKey ?: "--",
              color = when {
                keyMatch.isCompatible -> MeterGreen
                track.musicalKey != null -> DeckBAmber
                else -> TextMuted
              },
            )
            MetaBadge(
              text = track.energy?.let { formatEnergyLevel(it) } ?: "--",
              color = if (track.energy != null) TextSecondary else TextMuted,
            )
            if (track.bpmUserEdited || track.keyUserEdited) {
              Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = "User edited BPM or key",
                tint = DeckBAmber,
                modifier = Modifier.size(11.dp),
              )
            }
            if (group.duplicates.isNotEmpty()) {
              Surface(
                onClick = onToggleDuplicates,
                shape = RoundedCornerShape(4.dp),
                color = DeckBAmberContainer.copy(alpha = 0.6f),
                border = BorderStroke(0.7.dp, DeckBAmber.copy(alpha = 0.6f)),
                modifier = Modifier.minimumInteractiveComponentSize().height(18.dp),
              ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                  Text(
                    text = "+${group.duplicates.size} ${if (group.duplicates.size == 1) "copy" else "copies"}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = DeckBAmber,
                    maxLines = 1,
                  )
                }
              }
            }
            if (isHarmonicMatch && keyMatch.badge != null) {
              MetaBadge(text = "MATCH ${keyMatch.badge}", color = MeterGreen)
            }
          }
        }

        Spacer(modifier = Modifier.width(4.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(1.dp), verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = { onToggleFavorite(track) },
            modifier = Modifier.size(40.dp).testTag("library_favorite_toggle"),
          ) {
            Icon(
              imageVector = if (track.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
              contentDescription = if (track.isFavorite) "Remove from favourites" else "Add to favourites",
              tint = if (track.isFavorite) MeterYellow else TextMuted,
              modifier = Modifier.size(16.dp),
            )
          }
          IconButton(
            onClick = { onEnqueue(track) },
            modifier = Modifier.size(40.dp).testTag("library_enqueue_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.QueueMusic,
              contentDescription = "Add to next-up queue",
              tint = MeterGreen,
              modifier = Modifier.size(16.dp),
            )
          }
          IconButton(
            onClick = { onAddToPlaylist(track) },
            modifier = Modifier.size(40.dp).testTag("library_add_playlist_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
              contentDescription = "Add to playlist or play next",
              tint = DeckACyan,
              modifier = Modifier.size(16.dp),
            )
          }
          IconButton(
            onClick = { onEditMetadata(track) },
            modifier = Modifier.size(40.dp).testTag("library_edit_meta"),
          ) {
            Icon(Icons.Filled.Edit, contentDescription = "Edit BPM and key", tint = TextSecondary, modifier = Modifier.size(15.dp))
          }
          OutlinedButton(
            onClick = { onLoadToA(track) },
            shape = RoundedCornerShape(7.dp),
            border = BorderStroke(1.dp, DeckACyan.copy(alpha = 0.7f)),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckACyanContainer.copy(alpha = 0.45f)),
            contentPadding = PaddingValues(horizontal = 0.dp),
            modifier = Modifier.minimumInteractiveComponentSize().size(width = 42.dp, height = 38.dp).testTag("library_load_a"),
          ) {
            Text(text = stringResource(R.string.load_to_a), style = MaterialTheme.typography.labelLarge, color = DeckACyan)
          }
          OutlinedButton(
            onClick = { onLoadToB(track) },
            shape = RoundedCornerShape(7.dp),
            border = BorderStroke(1.dp, DeckBAmber.copy(alpha = 0.7f)),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckBAmberContainer.copy(alpha = 0.45f)),
            contentPadding = PaddingValues(horizontal = 0.dp),
            modifier = Modifier.minimumInteractiveComponentSize().size(width = 42.dp, height = 38.dp).testTag("library_load_b"),
          ) {
            Text(text = stringResource(R.string.load_to_b), style = MaterialTheme.typography.labelLarge, color = DeckBAmber)
          }
        }
      }

      if (duplicatesExpanded && group.duplicates.isNotEmpty()) {
        HorizontalDivider(color = HairlineSubtle, thickness = 0.7.dp)
        Column(
          modifier = Modifier.fillMaxWidth().background(DeckSurface.copy(alpha = 0.65f)).padding(horizontal = 10.dp, vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          group.duplicates.forEach { copy ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "Copy • ${copy.folder} • ${copy.title}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              Text(
                text = "A",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = DeckACyan,
                modifier = Modifier.minimumInteractiveComponentSize().clickable { onLoadToA(copy) }.padding(horizontal = 6.dp, vertical = 2.dp),
              )
              Text(
                text = "B",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = DeckBAmber,
                modifier = Modifier.minimumInteractiveComponentSize().clickable { onLoadToB(copy) }.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }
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
    shape = RoundedCornerShape(9.dp),
    color = ControlWell,
    border = BorderStroke(0.9.dp, HairlineSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(text = entry.title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(text = "${entry.artist} • $timeLabel", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(modifier = Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
          MetaBadge(text = "DECK ${entry.deckLabel}", color = deckAccent)
          MetaBadge(text = entry.bpm?.let { String.format(Locale.US, "%.1f BPM", it) } ?: "-- BPM", color = if (entry.bpm != null) DeckACyan else TextMuted)
          MetaBadge(text = entry.musicalKey ?: "--", color = if (entry.musicalKey != null) MeterGreen else TextMuted)
        }
      }
      Spacer(modifier = Modifier.width(6.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
          onClick = onLoadToA,
          shape = RoundedCornerShape(7.dp),
          border = BorderStroke(1.dp, DeckACyan.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckACyanContainer.copy(alpha = 0.45f)),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.minimumInteractiveComponentSize().size(width = 42.dp, height = 38.dp),
        ) {
          Text(text = "A", style = MaterialTheme.typography.labelLarge, color = DeckACyan)
        }
        OutlinedButton(
          onClick = onLoadToB,
          shape = RoundedCornerShape(7.dp),
          border = BorderStroke(1.dp, DeckBAmber.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckBAmberContainer.copy(alpha = 0.45f)),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.minimumInteractiveComponentSize().size(width = 42.dp, height = 38.dp),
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
  groups: List<TrackGroup>,
  referenceKey: String?,
  referenceBpm: Float?,
  onSelectTrack: (TrackEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(9.dp))
        .background(ControlWell.copy(alpha = 0.7f))
        .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(9.dp)),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().background(accent.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(text = "TAP TO LOAD → $deckLabel", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = accent)
      Text(text = "${groups.size}", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = TextMuted)
    }
    HorizontalDivider(color = accent.copy(alpha = 0.25f), thickness = 1.dp)
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(5.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      items(items = groups, key = { "${deckLabel}_${it.primary.uri}" }) { group ->
        val track = group.primary
        val keyMatch = CamelotMatcher.matchKeys(referenceKey, track.musicalKey)
        val fullMatch = keyMatch.isCompatible && CamelotMatcher.isBpmCompatible(referenceBpm, track.bpm)
        Surface(
          onClick = { onSelectTrack(track) },
          shape = RoundedCornerShape(6.dp),
          color = if (fullMatch) MeterGreen.copy(alpha = 0.10f) else DeckSurface.copy(alpha = 0.85f),
          border = BorderStroke(0.8.dp, if (fullMatch) MeterGreen.copy(alpha = 0.55f) else HairlineSubtle),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(text = track.title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                text = "${track.artist} • ${formatDurationMs(track.durationMs)}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Text(
              text = track.bpm?.let { String.format(Locale.US, "%.0f", it) } ?: "--",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
              color = if (track.bpm != null) accent else TextMuted,
            )
            Text(
              text = track.musicalKey ?: "--",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
              color = if (keyMatch.isCompatible) MeterGreen else if (track.musicalKey != null) DeckBAmber else TextMuted,
            )
          }
        }
      }
    }
  }
}
