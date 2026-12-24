package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.audio.CamelotMatcher
import com.example.data.SessionHistoryEntity
import com.example.data.TrackEntity
import com.example.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val artCache = LruCache<String, Bitmap>(80)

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
  val context = LocalContext.current
  val permission =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
  var granted by remember {
    mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED)
  }
  val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    granted = it
    if (it) onScanRequest()
  }

  val prefs = remember { context.getSharedPreferences("library", android.content.Context.MODE_PRIVATE) }
  var version by remember { mutableStateOf(0) }
  fun list(key: String): List<String> {
    version
    return prefs.getString(key, "").orEmpty().split('\n').filter { it.isNotEmpty() }
  }
  fun save(key: String, value: List<String>) {
    prefs.edit().putString(key, value.joinToString("\n")).apply()
    version++
  }

  var section by remember { mutableStateOf("ALL") }
  var adding by remember { mutableStateOf<TrackEntity?>(null) }
  var newName by remember { mutableStateOf("") }
  val listState = rememberLazyListState()
  val scope = rememberCoroutineScope()

  val favs = list("fav")
  val playlists = list("playlists")
  val byUri = state.filteredTracks.associateBy { it.uri }
  val shown = when (section) {
    "ALL" -> state.filteredTracks
    "FAVOURITES" -> state.filteredTracks.filter { it.uri in favs }
    "RECENT" -> list("recent").mapNotNull { byUri[it] }
    "NEXT UP" -> list("queue").mapNotNull { byUri[it] }
    "MATCHES" -> state.filteredTracks.filter {
      CamelotMatcher.isFullMatch(state.referenceKey, state.referenceBpm, it.musicalKey, it.bpm)
    }
    else -> list("pl:$section").mapNotNull { byUri[it] }
  }
  fun load(track: TrackEntity, target: (TrackEntity) -> Unit) {
    save("recent", (listOf(track.uri) + (list("recent") - track.uri)).take(50))
    save("queue", list("queue") - track.uri)
    target(track)
  }

  Sheet(visible, "CHOOSE A SONG", Orange, onDismiss) {
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Column(
        Modifier.width(132.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        (listOf("ALL", "FAVOURITES", "RECENT", "NEXT UP", "MATCHES", "HISTORY") + playlists).forEach { name ->
          Key(name, Orange, section == name, Modifier.fillMaxWidth().height(34.dp)) { section = name }
        }
        if (section in playlists) {
          Key("DELETE LIST", Color.Red, false, Modifier.fillMaxWidth().height(34.dp)) {
            save("playlists", playlists - section)
            save("pl:$section", emptyList())
            section = "ALL"
          }
        }
      }

      Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth().height(38.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          Box(
            Modifier.weight(1f).fillMaxHeight().background(PanelHi, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
          ) {
            if (state.searchQuery.isEmpty()) Text("Search title, artist or folder", color = Muted, fontSize = 13.sp)
            BasicTextField(
              value = state.searchQuery,
              onValueChange = onSearchQueryChange,
              singleLine = true,
              textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
              cursorBrush = SolidColor(Orange),
              modifier = Modifier.fillMaxWidth(),
            )
          }
          val button = Modifier.width(70.dp).fillMaxHeight()
          if (state.searchQuery.isNotEmpty()) Key("CLEAR", Muted, false, button) { onSearchQueryChange("") }
          Key("A–Z", Blue, state.sortAlphabetically, button, onClick = onToggleSortAZ)
          Key(if (state.isScanning) "…" else "SCAN", Green, false, button, !state.isScanning) {
            if (granted) onScanRequest() else ask.launch(permission)
          }
        }

        Row(Modifier.fillMaxWidth().height(30.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          val chip = Modifier.width(72.dp).fillMaxHeight()
          Key("MATCH", Green, state.matchFilterEnabled, chip, onClick = onToggleMatchFilter)
          BpmFilter.entries.forEach { filter ->
            Key(filter.label, Blue, state.bpmFilter == filter, chip) { onBpmFilterChange(filter) }
          }
          state.availableKeys.forEach { key ->
            Key(key, Orange, state.keyFilter == key, Modifier.width(46.dp).fillMaxHeight()) { onKeyFilterChange(key) }
          }
        }

        Text(
          state.statusMessage ?: "${shown.size} of ${state.totalTracks} songs",
          color = Muted, fontSize = 11.sp,
        )

        if (section == "HISTORY") {
          if (history.isNotEmpty()) Key("CLEAR HISTORY", Color.Red, false, Modifier.width(140.dp).height(30.dp), onClick = onClearHistory)
          LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(history, key = { it.id }) { entry ->
              SongRow(entry.trackUri, entry.title, entry.artist, entry.bpm, entry.musicalKey, false,
                onA = { onLoadHistoryToA(entry) }, onB = { onLoadHistoryToB(entry) })
            }
          }
        } else {
          Row(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.weight(1f), state = listState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
              items(shown, key = { it.uri }) { track ->
                SongRow(
                  track.uri, track.title, track.artist, track.bpm, track.musicalKey,
                  CamelotMatcher.isFullMatch(state.referenceKey, state.referenceBpm, track.musicalKey, track.bpm),
                  onA = { load(track, onLoadToA) },
                  onB = { load(track, onLoadToB) },
                  favorite = track.uri in favs,
                  onFavorite = { save("fav", if (track.uri in favs) favs - track.uri else favs + track.uri) },
                  onAdd = { adding = track },
                )
              }
            }
            if (shown.size > 20 && (section == "ALL" || section == "FAVOURITES")) {
              val letters = shown.map { it.title.firstOrNull()?.uppercaseChar() ?: '#' }
              Column(Modifier.width(26.dp).fillMaxHeight()) {
                letters.distinct().take(28).forEach { letter ->
                  Box(
                    Modifier.fillMaxWidth().weight(1f).clickable { scope.launch { listState.scrollToItem(letters.indexOf(letter)) } },
                    contentAlignment = Alignment.Center,
                  ) { Text(letter.toString(), color = Orange, fontSize = 10.sp, lineHeight = 10.sp) }
                }
              }
            }
          }
          if (shown.isEmpty()) {
            Text(
              if (state.totalTracks == 0) "Press SCAN to find the music on this phone." else "Nothing here yet.",
              color = Muted, fontSize = 13.sp,
            )
          }
        }
      }
    }
  }

  adding?.let { track ->
    AlertDialog(
      onDismissRequest = { adding = null },
      containerColor = Panel,
      title = { Text("Add to", color = Color.White) },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          TextButton(onClick = {
            save("queue", list("queue") - track.uri + track.uri)
            adding = null
          }) { Text("Next up", color = Orange) }
          playlists.forEach { name ->
            TextButton(onClick = {
              save("pl:$name", list("pl:$name") - track.uri + track.uri)
              adding = null
            }) { Text(name, color = Orange) }
          }
          OutlinedTextField(newName, { newName = it.replace("\n", "") }, label = { Text("New playlist") }, singleLine = true)
        }
      },
      confirmButton = {
        TextButton(onClick = {
          val name = newName.trim()
          if (name.isNotEmpty()) {
            save("playlists", playlists - name + name)
            save("pl:$name", list("pl:$name") - track.uri + track.uri)
            newName = ""
          }
          adding = null
        }) { Text("OK", color = Orange) }
      },
    )
  }
}

@Composable
private fun SongRow(
  uri: String,
  title: String,
  artist: String,
  bpm: Float?,
  key: String?,
  match: Boolean,
  onA: () -> Unit,
  onB: () -> Unit,
  favorite: Boolean = false,
  onFavorite: (() -> Unit)? = null,
  onAdd: (() -> Unit)? = null,
) {
  Row(
    Modifier.fillMaxWidth().height(52.dp).background(Panel, RoundedCornerShape(8.dp)).padding(4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Art(uri)
    Column(Modifier.weight(1f)) {
      Text(title, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(artist, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Text(bpm?.let { "%.0f".format(it) } ?: "--", color = Color.White, fontSize = 13.sp, modifier = Modifier.width(34.dp))
    Text(key ?: "--", color = if (match) Green else Muted, fontSize = 13.sp, modifier = Modifier.width(34.dp))
    val button = Modifier.width(42.dp).fillMaxHeight()
    if (onFavorite != null) Key(if (favorite) "★" else "☆", Orange, false, button, onClick = onFavorite)
    if (onAdd != null) Key("＋", Muted, false, button, onClick = onAdd)
    Key("A", Orange, false, button, onClick = onA)
    Key("B", Blue, false, button, onClick = onB)
  }
}

@Composable
private fun Art(uri: String) {
  val context = LocalContext.current
  var art by remember(uri) { mutableStateOf(artCache.get(uri)) }
  LaunchedEffect(uri) {
    if (art == null && Build.VERSION.SDK_INT >= 29) {
      art = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.loadThumbnail(Uri.parse(uri), Size(128, 128), null) }
          .getOrNull()
          ?.also { artCache.put(uri, it) }
      }
    }
  }
  Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(PanelHi), contentAlignment = Alignment.Center) {
    val bitmap = art
    if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize()) else Text("♪", color = Muted)
  }
}
