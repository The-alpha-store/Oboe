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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.rememberAlbumArt
import com.example.data.TrackEntity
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
internal fun PlaylistsLibraryTab(
  playlists: List<PlaylistSummary>,
  selectedPlaylistId: Long?,
  selectedTracks: List<TrackEntity>,
  onSelectPlaylist: (Long?) -> Unit,
  onCreatePlaylist: (String) -> Unit,
  onRenamePlaylist: (Long, String) -> Unit,
  onDeletePlaylist: (Long) -> Unit,
  onRemoveTrack: (Long, String) -> Unit,
  onEnqueueTrack: (TrackEntity) -> Unit,
  onLoadToA: (TrackEntity) -> Unit,
  onLoadToB: (TrackEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showCreateDialog by remember { mutableStateOf(false) }
  var renamingPlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }
  var deletingPlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }

  val selectedSummary = playlists.firstOrNull { it.id == selectedPlaylistId }

  Row(
    modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Left pane: Playlist list + create
    Column(
      modifier =
        Modifier.width(172.dp)
          .fillMaxHeight()
          .clip(RoundedCornerShape(9.dp))
          .background(ControlWell.copy(alpha = 0.65f))
          .border(0.8.dp, HairlineSubtle, RoundedCornerShape(9.dp)),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "PLAYLISTS (${playlists.size})",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
          color = DeckACyan,
          maxLines = 1,
        )
        Surface(
          onClick = { showCreateDialog = true },
          shape = RoundedCornerShape(6.dp),
          color = DeckACyanContainer,
          border = BorderStroke(0.8.dp, DeckACyan),
          modifier = Modifier.minimumInteractiveComponentSize().height(30.dp).testTag("playlist_new_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Icon(Icons.Filled.Add, contentDescription = "Create playlist", tint = DeckACyan, modifier = Modifier.size(13.dp))
            Text("NEW", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold), color = DeckACyan)
          }
        }
      }
      HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)

      if (playlists.isEmpty()) {
        Box(
          modifier = Modifier.fillMaxSize().padding(12.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "Tap NEW to create a crate or playlist.",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(5.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          items(items = playlists, key = { it.id }) { pl ->
            val selected = pl.id == selectedPlaylistId
            Surface(
              onClick = { onSelectPlaylist(pl.id) },
              shape = RoundedCornerShape(7.dp),
              color = if (selected) DeckACyanContainer.copy(alpha = 0.72f) else DeckSurface.copy(alpha = 0.85f),
              border = BorderStroke(0.8.dp, if (selected) DeckACyan else HairlineSubtle),
              modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("playlist_item_${pl.id}"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = pl.name,
                  style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  ),
                  color = if (selected) DeckACyan else TextPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = "${pl.trackCount}",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                  color = if (selected) DeckACyan else TextMuted,
                )
              }
            }
          }
        }
      }
    }

    // Right pane: Selected playlist tracks + rename/delete
    Column(
      modifier =
        Modifier.weight(1f)
          .fillMaxHeight()
          .clip(RoundedCornerShape(9.dp))
          .background(ControlWell.copy(alpha = 0.45f))
          .border(0.8.dp, HairlineSubtle, RoundedCornerShape(9.dp)),
    ) {
      if (selectedSummary == null) {
        Box(modifier = Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.Center) {
          Text(
            text = if (playlists.isEmpty()) {
              "Create a playlist on the left, then use +PL on any song to organize your sets."
            } else {
              "Select a playlist to view and load its tracks."
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = selectedSummary.name,
              style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
              color = TextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${selectedTracks.size} track${if (selectedTracks.size == 1) "" else "s"}",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
              color = TextMuted,
            )
          }
          IconButton(
            onClick = { renamingPlaylist = selectedSummary },
            modifier = Modifier.size(40.dp).testTag("playlist_rename_button"),
          ) {
            Icon(Icons.Filled.Edit, contentDescription = "Rename playlist", tint = TextSecondary, modifier = Modifier.size(16.dp))
          }
          IconButton(
            onClick = { deletingPlaylist = selectedSummary },
            modifier = Modifier.size(40.dp).testTag("playlist_delete_button"),
          ) {
            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete playlist", tint = DeckBAmber, modifier = Modifier.size(16.dp))
          }
        }
        HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)

        if (selectedTracks.isEmpty()) {
          Box(modifier = Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.Center) {
            Text(
              text = "No songs yet. Open TRACKS and tap +PL on any song.",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            items(items = selectedTracks, key = { it.uri }) { track ->
              CompactCollectionTrackRow(
                track = track,
                leadingBadge = null,
                onEnqueue = { onEnqueueTrack(track) },
                onLoadToA = { onLoadToA(track) },
                onLoadToB = { onLoadToB(track) },
                trailingContent = {
                  IconButton(
                    onClick = { onRemoveTrack(selectedSummary.id, track.uri) },
                    modifier = Modifier.size(40.dp).testTag("playlist_remove_track"),
                  ) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove from playlist", tint = TextMuted, modifier = Modifier.size(16.dp))
                  }
                },
              )
            }
          }
        }
      }
    }
  }

  if (showCreateDialog) {
    PlaylistNameDialog(
      title = "New Playlist",
      initialName = "",
      confirmLabel = "Create",
      onConfirm = { name ->
        onCreatePlaylist(name)
        showCreateDialog = false
      },
      onDismiss = { showCreateDialog = false },
    )
  }

  renamingPlaylist?.let { pl ->
    PlaylistNameDialog(
      title = "Rename Playlist",
      initialName = pl.name,
      confirmLabel = "Save",
      onConfirm = { newName ->
        onRenamePlaylist(pl.id, newName)
        renamingPlaylist = null
      },
      onDismiss = { renamingPlaylist = null },
    )
  }

  deletingPlaylist?.let { pl ->
    AlertDialog(
      onDismissRequest = { deletingPlaylist = null },
      containerColor = DeckSurface,
      title = { Text("Delete \"${pl.name}\"?", color = TextPrimary) },
      text = { Text("Tracks stay in your library; only this playlist is removed.", color = TextSecondary) },
      confirmButton = {
        Button(
          onClick = {
            onDeletePlaylist(pl.id)
            deletingPlaylist = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = DeckBAmber, contentColor = ConsoleBackground),
        ) {
          Text("Delete")
        }
      },
      dismissButton = {
        TextButton(onClick = { deletingPlaylist = null }) {
          Text("Cancel", color = TextSecondary)
        }
      },
    )
  }
}

@Composable
internal fun QueueLibraryTab(
  entries: List<QueueEntry>,
  onMoveItem: (Long, Boolean) -> Unit,
  onRemoveItem: (Long) -> Unit,
  onClearQueue: () -> Unit,
  onLoadToA: (TrackEntity) -> Unit,
  onLoadToB: (TrackEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = MeterGreen, modifier = Modifier.size(16.dp))
        Text(
          text = "NEXT-UP QUEUE (${entries.size})",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )
      }
      if (entries.isNotEmpty()) {
        OutlinedButton(
          onClick = onClearQueue,
          shape = RoundedCornerShape(6.dp),
          border = BorderStroke(0.8.dp, HairlineBorder),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
          modifier = Modifier.minimumInteractiveComponentSize().height(34.dp).testTag("queue_clear_button"),
        ) {
          Icon(Icons.Filled.DeleteOutline, contentDescription = "Clear queue", tint = TextSecondary, modifier = Modifier.size(14.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("CLEAR", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
      }
    }
    HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)

    if (entries.isEmpty()) {
      Box(modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
          text = "Queue is empty. Tap +Q on any track, favourite, or suggestion to line up your next songs.",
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
        itemsIndexed(items = entries, key = { _, item -> item.queueId }) { idx, entry ->
          CompactCollectionTrackRow(
            track = entry.track,
            leadingBadge = "#${idx + 1}",
            onEnqueue = null,
            onLoadToA = { onLoadToA(entry.track) },
            onLoadToB = { onLoadToB(entry.track) },
            trailingContent = {
              IconButton(
                onClick = { onMoveItem(entry.queueId, true) },
                enabled = idx > 0,
                modifier = Modifier.size(40.dp).testTag("queue_move_up"),
              ) {
                Icon(
                  Icons.Filled.ArrowUpward,
                  contentDescription = "Move up",
                  tint = if (idx > 0) TextSecondary else TextMuted.copy(alpha = 0.35f),
                  modifier = Modifier.size(15.dp),
                )
              }
              IconButton(
                onClick = { onMoveItem(entry.queueId, false) },
                enabled = idx < entries.lastIndex,
                modifier = Modifier.size(40.dp).testTag("queue_move_down"),
              ) {
                Icon(
                  Icons.Filled.ArrowDownward,
                  contentDescription = "Move down",
                  tint = if (idx < entries.lastIndex) TextSecondary else TextMuted.copy(alpha = 0.35f),
                  modifier = Modifier.size(15.dp),
                )
              }
              IconButton(
                onClick = { onRemoveItem(entry.queueId) },
                modifier = Modifier.size(40.dp).testTag("queue_remove_item"),
              ) {
                Icon(Icons.Filled.Close, contentDescription = "Remove from queue", tint = TextMuted, modifier = Modifier.size(15.dp))
              }
            },
          )
        }
      }
    }
  }
}

@Composable
private fun CompactCollectionTrackRow(
  track: TrackEntity,
  leadingBadge: String?,
  onEnqueue: (() -> Unit)?,
  onLoadToA: () -> Unit,
  onLoadToB: () -> Unit,
  trailingContent: @Composable () -> Unit,
) {
  val albumArt = rememberAlbumArt(track.uri, targetPx = 88)
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = DeckSurface.copy(alpha = 0.88f),
    border = BorderStroke(0.8.dp, HairlineSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 7.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (leadingBadge != null) {
        Text(
          text = leadingBadge,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
          color = MeterGreen,
          modifier = Modifier.width(24.dp),
        )
      }
      Box(
        modifier =
          Modifier.size(32.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(ControlWell)
            .border(0.7.dp, HairlineBorder, RoundedCornerShape(6.dp)),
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
          Icon(Icons.Filled.LibraryMusic, contentDescription = null, tint = TextMuted, modifier = Modifier.size(15.dp))
        }
      }
      Spacer(modifier = Modifier.width(7.dp))
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
          text = track.title,
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.5.sp, lineHeight = 13.sp),
          color = TextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = track.artist,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = TextSecondary,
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
            color = if (track.musicalKey != null) MeterGreen else TextMuted,
          )
        }
      }
      Spacer(modifier = Modifier.width(2.dp))
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (onEnqueue != null) {
          IconButton(
            onClick = onEnqueue,
            modifier = Modifier.size(40.dp).testTag("collection_enqueue_button"),
          ) {
            Icon(
              Icons.AutoMirrored.Filled.QueueMusic,
              contentDescription = "Add to next-up queue",
              tint = MeterGreen,
              modifier = Modifier.size(16.dp),
            )
          }
        }
        trailingContent()
        OutlinedButton(
          onClick = onLoadToA,
          shape = RoundedCornerShape(7.dp),
          border = BorderStroke(1.dp, DeckACyan.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckACyanContainer.copy(alpha = 0.45f)),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.minimumInteractiveComponentSize().size(width = 40.dp, height = 38.dp),
        ) {
          Text(text = "A", style = MaterialTheme.typography.labelLarge, color = DeckACyan)
        }
        OutlinedButton(
          onClick = onLoadToB,
          shape = RoundedCornerShape(7.dp),
          border = BorderStroke(1.dp, DeckBAmber.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = DeckBAmberContainer.copy(alpha = 0.45f)),
          contentPadding = PaddingValues(horizontal = 0.dp),
          modifier = Modifier.minimumInteractiveComponentSize().size(width = 40.dp, height = 38.dp),
        ) {
          Text(text = "B", style = MaterialTheme.typography.labelLarge, color = DeckBAmber)
        }
      }
    }
  }
}

@Composable
internal fun AddToPlaylistDialog(
  track: TrackEntity,
  playlists: List<PlaylistSummary>,
  onAddToPlaylist: (Long) -> Unit,
  onCreateAndAdd: (String) -> Unit,
  onEnqueueNext: () -> Unit,
  onDismiss: () -> Unit,
) {
  var newName by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = DeckSurface,
    title = {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = DeckACyan, modifier = Modifier.size(20.dp))
        Text("Add Track", color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = track.title,
          style = MaterialTheme.typography.labelMedium,
          color = TextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        OutlinedButton(
          onClick = {
            onEnqueueNext()
            onDismiss()
          },
          shape = RoundedCornerShape(7.dp),
          border = BorderStroke(0.9.dp, MeterGreen.copy(alpha = 0.7f)),
          modifier = Modifier.fillMaxWidth().height(40.dp).testTag("dialog_play_next_button"),
        ) {
          Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = MeterGreen, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Play Next in Queue", color = MeterGreen)
        }
        HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)
        if (playlists.isNotEmpty()) {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().height(128.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            items(items = playlists, key = { it.id }) { pl ->
              Surface(
                onClick = {
                  onAddToPlaylist(pl.id)
                  onDismiss()
                },
                shape = RoundedCornerShape(7.dp),
                color = ControlWell,
                border = BorderStroke(0.8.dp, HairlineBorder),
                modifier = Modifier.fillMaxWidth().height(40.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(pl.name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                  Text("${pl.trackCount}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
              }
            }
          }
        }
        OutlinedTextField(
          value = newName,
          onValueChange = { newName = it },
          label = { Text("New playlist name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("dialog_new_playlist_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onCreateAndAdd(newName)
          onDismiss()
        },
        enabled = newName.trim().isNotEmpty(),
        colors = ButtonDefaults.buttonColors(containerColor = DeckACyan, contentColor = ConsoleBackground),
      ) {
        Text("Create & Add")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Close", color = TextSecondary)
      }
    },
  )
}

@Composable
internal fun PlaylistNameDialog(
  title: String,
  initialName: String,
  confirmLabel: String,
  onConfirm: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var name by remember(initialName) { mutableStateOf(initialName) }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = DeckSurface,
    title = { Text(title, color = TextPrimary) },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Playlist name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("playlist_name_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(name) },
        enabled = name.trim().isNotEmpty(),
        colors = ButtonDefaults.buttonColors(containerColor = DeckACyan, contentColor = ConsoleBackground),
      ) {
        Text(confirmLabel)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel", color = TextSecondary)
      }
    },
  )
}
