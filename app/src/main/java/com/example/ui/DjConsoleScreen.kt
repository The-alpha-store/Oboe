package com.example.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Size as PixelSize
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.CamelotMatchType
import com.example.audio.CamelotMatcher
import com.example.audio.TrackCache
import com.example.data.TrackEntity
import com.example.ui.components.FxStripOverlay
import com.example.ui.components.GraphicEqOverlay
import com.example.ui.components.LibraryOverlayDrawer
import com.example.ui.components.SamplerPadOverlay
import com.example.ui.components.SettingsDialog
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal val Bg = Color(0xFF050507)
internal val Panel = Color(0xFF111216)
internal val PanelHi = Color(0xFF1B1D23)
internal val Line = Color(0xFF2C2F38)
internal val Muted = Color(0xFF8B909C)
internal val Orange = Color(0xFFFF6A13)
internal val Blue = Color(0xFF19C8FF)
internal val Green = Color(0xFF39E67A)

@Composable
fun DjConsoleScreen(viewModel: DjViewModel) {
  val ui by viewModel.uiState.collectAsStateWithLifecycle()
  val library by viewModel.libraryUiState.collectAsStateWithLifecycle()
  val history by viewModel.sessionHistory.collectAsStateWithLifecycle()
  val context = LocalContext.current

  var showLibrary by remember { mutableStateOf(false) }
  var showSettings by remember { mutableStateOf(false) }
  var drawer by remember { mutableStateOf("") }
  var importPad by rememberSaveable { mutableStateOf(-1) }
  val scope = rememberCoroutineScope()
  val autoMix = remember(viewModel) { AutoMix(viewModel, scope) }
  val next = rankNext(ui, library.filteredTracks, autoMix.played)

  val pickSample = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    val pad = importPad
    importPad = -1
    if (uri != null && pad >= 0) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      viewModel.importCustomSampleForPad(context, pad, uri)
    }
  }
  fun toggle(name: String) {
    drawer = if (drawer == name) "" else name
  }

  Box(Modifier.fillMaxSize().background(Bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
    Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      TopStrip(
        ui, viewModel,
        onLibrary = { showLibrary = true },
        onSettings = {
          viewModel.refreshRecordings()
          showSettings = true
        },
      ) {
        NextRail(next, autoMix.status, onMix = { autoMix.toggle(context, next.firstOrNull()) }) { track ->
          val idle = if (!ui.deckA.isPlaying) 0 else if (!ui.deckB.isPlaying) 1 else null
          if (idle != null) viewModel.loadTrackFromLibrary(context, idle, track)
        }
      }
      Waves(ui, viewModel)
      val console: @Composable (Modifier) -> Unit = { m ->
        Row(m, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Deck(ui.deckA, Orange, viewModel, { showLibrary = true }, Modifier.weight(1f).fillMaxHeight())
          Mixer(ui, viewModel, drawer, ::toggle, Modifier.width(196.dp).fillMaxHeight())
          Deck(ui.deckB, Blue, viewModel, { showLibrary = true }, Modifier.weight(1f).fillMaxHeight())
        }
      }
      if (ui.is3DEnabled) {
        Stage3D(Modifier.weight(1f).fillMaxWidth()) { console(Modifier.fillMaxSize()) }
      } else {
        console(Modifier.weight(1f).fillMaxWidth())
      }
    }

    LaunchedEffect(ui.infoBannerMessage) {
      if (ui.infoBannerMessage != null) {
        delay(3500)
        viewModel.dismissInfoBanner()
      }
    }
    ui.infoBannerMessage?.let {
      Text(
        it,
        color = Color.White,
        fontSize = 12.sp,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 48.dp)
          .background(PanelHi, RoundedCornerShape(16.dp))
          .clickable { viewModel.dismissInfoBanner() }
          .padding(horizontal = 14.dp, vertical = 6.dp),
      )
    }

    LibraryOverlayDrawer(
      visible = showLibrary,
      state = library,
      history = history,
      onSearchQueryChange = viewModel::onSearchQueryChange,
      onBpmFilterChange = viewModel::onBpmFilterChange,
      onKeyFilterChange = viewModel::onKeyFilterChange,
      onToggleMatchFilter = viewModel::onToggleMatchFilter,
      onToggleSortAZ = viewModel::toggleLibrarySortAZ,
      onScanRequest = { viewModel.scanDeviceLibrary(context) },
      onLoadToA = { viewModel.loadTrackFromLibrary(context, 0, it); showLibrary = false },
      onLoadToB = { viewModel.loadTrackFromLibrary(context, 1, it); showLibrary = false },
      onLoadHistoryToA = {
        viewModel.loadTrack(context, 0, Uri.parse(it.trackUri), it.title, it.artist)
        showLibrary = false
      },
      onLoadHistoryToB = {
        viewModel.loadTrack(context, 1, Uri.parse(it.trackUri), it.title, it.artist)
        showLibrary = false
      },
      onClearHistory = viewModel::clearSessionHistory,
      onDismiss = { showLibrary = false },
    )
    FxStripOverlay(
      visible = drawer == "FX",
      deckA = ui.deckA,
      deckB = ui.deckB,
      onSetHoldMode = viewModel::setFxHoldMode,
      onSetEffect = viewModel::setFxEffectState,
      onSetWetDry = viewModel::setFxWetDry,
      onSetParam = viewModel::setFxParam,
      onSetBeatDiv = viewModel::setFxBeatDivision,
      onDismiss = { drawer = "" },
      modifier = Modifier.align(Alignment.BottomCenter),
    )
    GraphicEqOverlay(
      visible = drawer == "EQ",
      deckA = ui.deckA,
      deckB = ui.deckB,
      onSetEnabled = viewModel::setEq10Enabled,
      onSetBand = viewModel::setEq10Band,
      onApplyPreset = viewModel::applyEq10Preset,
      onDismiss = { drawer = "" },
      modifier = Modifier.align(Alignment.BottomCenter),
    )
    SamplerPadOverlay(
      visible = drawer == "PADS",
      pads = ui.samplerPads,
      activeMask = ui.activeSamplerMask,
      samplerVolume = ui.samplerVolume,
      onTriggerPad = viewModel::triggerSamplerPad,
      onImportPad = {
        importPad = it
        pickSample.launch(arrayOf("audio/*"))
      },
      onVolumeChange = viewModel::setSamplerVolume,
      onDismiss = { drawer = "" },
      modifier = Modifier.align(Alignment.BottomCenter),
    )
  }

  if (showSettings) {
    SettingsDialog(
      engineInfo = ui.engineInfo,
      recordingFormat = ui.recordingFormat,
      isRecording = ui.isRecording,
      recordedFiles = ui.recordedFiles,
      splitCueMode = ui.splitCueMode,
      cueMasterMix = ui.cueMasterMix,
      eco3DQuality = ui.eco3DQuality,
      onSelectRecordingFormat = viewModel::setRecordingFormat,
      onToggleSplitCue = viewModel::setSplitCueMode,
      onCueMasterMixChange = viewModel::setCueMasterMix,
      onToggleEco3DQuality = viewModel::toggleEco3DQuality,
      onDismiss = { showSettings = false },
    )
  }
}

@Composable
internal fun Key(
  label: String,
  color: Color,
  active: Boolean,
  modifier: Modifier,
  enabled: Boolean = true,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(8.dp)
  Box(
    modifier.clip(shape)
      .background(if (active) color else PanelHi)
      .border(1.dp, if (enabled) color.copy(alpha = 0.7f) else Line, shape)
      .clickable(enabled = enabled, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      label,
      color = if (active) Color.Black else if (enabled) Color.White else Muted,
      fontSize = 11.sp,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
    )
  }
}

/** Momentary pad: true on press, false on release. */
@Composable
private fun Hold(label: String, color: Color, modifier: Modifier, onPress: (Boolean) -> Unit) {
  val action by rememberUpdatedState(onPress)
  var held by remember { mutableStateOf(false) }
  val shape = RoundedCornerShape(8.dp)
  Box(
    modifier.clip(shape)
      .background(if (held) color else PanelHi)
      .border(1.dp, color.copy(alpha = 0.7f), shape)
      .pointerInput(Unit) {
        detectTapGestures(onPress = {
          held = true
          action(true)
          try {
            tryAwaitRelease()
          } finally {
            held = false
            action(false)
          }
        })
      },
    contentAlignment = Alignment.Center,
  ) { Text(label, color = if (held) Color.Black else Color.White, fontSize = 11.sp, maxLines = 1) }
}

@Composable
private fun TopStrip(
  ui: DjConsoleUiState,
  vm: DjViewModel,
  onLibrary: () -> Unit,
  onSettings: () -> Unit,
  middle: @Composable RowScope.() -> Unit,
) {
  val size = Modifier.width(68.dp).fillMaxHeight()
  Row(
    Modifier.fillMaxWidth().height(36.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Key("LIBRARY", Orange, false, size, onClick = onLibrary)
    middle()
    val rec = if (ui.isRecording) "■ %d:%02d".format(ui.recordingSeconds / 60, ui.recordingSeconds % 60) else "● REC"
    Key(rec, Color(0xFFFF3B4A), ui.isRecording, size, onClick = vm::toggleRecording)
    Key("3D", Blue, ui.is3DEnabled, size, onClick = vm::toggle3D)
    Key("SETTINGS", Muted, false, size, onClick = onSettings)
  }
}

/** Horizontal fader. */
@Composable
internal fun Slide(
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  color: Color,
  modifier: Modifier,
  onChange: (Float) -> Unit,
) {
  val change by rememberUpdatedState(onChange)
  Canvas(
    modifier
      .pointerInput(range) {
        detectTapGestures { change(range.start + (it.x / size.width).coerceIn(0f, 1f) * (range.endInclusive - range.start)) }
      }
      .pointerInput(range) {
        detectHorizontalDragGestures { event, _ ->
          val f = (event.position.x / size.width).coerceIn(0f, 1f)
          change(range.start + f * (range.endInclusive - range.start))
        }
      }
  ) {
    val f = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    val y = size.height / 2f
    drawLine(Line, Offset(0f, y), Offset(size.width, y), 6.dp.toPx(), StrokeCap.Round)
    drawLine(color, Offset(0f, y), Offset(size.width * f, y), 6.dp.toPx(), StrokeCap.Round)
    val w = 14.dp.toPx()
    drawRoundRect(
      Color.White,
      Offset((size.width * f - w / 2).coerceIn(0f, size.width - w), y - 11.dp.toPx()),
      Size(w, 22.dp.toPx()),
      CornerRadius(4.dp.toPx()),
    )
  }
}

/** Vertical fader. */
@Composable
internal fun Fader(
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  color: Color,
  modifier: Modifier,
  reset: Float,
  onChange: (Float) -> Unit,
) {
  val change by rememberUpdatedState(onChange)
  Canvas(
    modifier
      .pointerInput(range) { detectTapGestures(onDoubleTap = { change(reset) }) }
      .pointerInput(range) {
        detectVerticalDragGestures { event, _ ->
          val f = 1f - (event.position.y / size.height).coerceIn(0f, 1f)
          change(range.start + f * (range.endInclusive - range.start))
        }
      }
  ) {
    val f = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    val x = size.width / 2f
    val h = 14.dp.toPx()
    val y = (size.height - h) * (1f - f)
    drawLine(Line, Offset(x, 0f), Offset(x, size.height), 5.dp.toPx(), StrokeCap.Round)
    drawLine(color, Offset(x, y + h / 2), Offset(x, size.height), 5.dp.toPx(), StrokeCap.Round)
    drawRoundRect(Color.White, Offset(x - 13.dp.toPx(), y), Size(26.dp.toPx(), h), CornerRadius(3.dp.toPx()))
  }
}

/** Rotary knob: drag up or down, double-tap to reset. */
@Composable
internal fun Knob(
  label: String,
  value: Float,
  min: Float,
  max: Float,
  reset: Float,
  color: Color,
  modifier: Modifier,
  onChange: (Float) -> Unit,
) {
  val current by rememberUpdatedState(value)
  val change by rememberUpdatedState(onChange)
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Canvas(
      Modifier.weight(1f).aspectRatio(1f, matchHeightConstraintsFirst = true)
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { change(reset) }) }
        .pointerInput(Unit) {
          var v = 0f
          detectVerticalDragGestures(onDragStart = { v = current }) { _, dy ->
            v = (v - dy / 140.dp.toPx() * (max - min)).coerceIn(min, max)
            change(v)
          }
        }
    ) {
      val f = ((value - min) / (max - min)).coerceIn(0f, 1f)
      val stroke = 3.dp.toPx()
      val inset = Offset(stroke, stroke)
      val arc = Size(size.width - stroke * 2, size.height - stroke * 2)
      drawArc(Line, 135f, 270f, false, inset, arc, style = Stroke(stroke))
      drawArc(color, 135f, 270f * f, false, inset, arc, style = Stroke(stroke))
      val radius = size.minDimension / 2f - stroke * 2
      drawCircle(PanelHi, radius)
      val a = Math.toRadians((135f + 270f * f).toDouble())
      drawLine(
        Color.White,
        center,
        Offset(center.x + cos(a).toFloat() * radius, center.y + sin(a).toFloat() * radius),
        2.dp.toPx(),
        StrokeCap.Round,
      )
    }
    Text(label, color = Muted, fontSize = 8.sp, lineHeight = 9.sp)
  }
}

@Composable
private fun Waves(ui: DjConsoleUiState, vm: DjViewModel) {
  Column(Modifier.fillMaxWidth().height(54.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Wave(ui.deckA, Orange, vm, Modifier.weight(1f).fillMaxWidth())
    Wave(ui.deckB, Blue, vm, Modifier.weight(1f).fillMaxWidth())
  }
}

/** 12-second scrolling window with a fixed centre playhead; drag to seek. */
@Composable
private fun Wave(deck: DeckUiState, color: Color, vm: DjViewModel, modifier: Modifier) {
  val current by rememberUpdatedState(deck)
  val detail = TrackCache.waves[deck.trackUri.orEmpty()]
  Canvas(
    modifier.background(Panel).pointerInput(deck.deckIndex) {
      var target = 0f
      detectHorizontalDragGestures(
        onDragStart = { target = current.progressFraction },
        onDragEnd = { vm.onSeekCommit(current.deckIndex, target) },
      ) { _, dx ->
        val duration = current.durationSeconds
        if (duration > 0f) target = (target - dx / size.width * 12f / duration).coerceIn(0f, 1f)
      }
    }
  ) {
    val duration = deck.durationSeconds
    if (duration > 0f) {
      val peaks = detail ?: deck.waveformPeaks
      val perSecond = if (detail != null) 50f else peaks.size / duration
      val bars = 160
      val step = size.width / bars
      if (peaks.isNotEmpty()) {
        for (i in 0 until bars) {
          val t = deck.positionSeconds + (i - bars / 2) * 12f / bars
          if (t < 0f || t > duration) continue
          val p = peaks[(t * perSecond).toInt().coerceIn(0, peaks.size - 1)]
          val h = size.height * p.coerceIn(0.06f, 1f)
          drawRect(
            if (i < bars / 2) color.copy(alpha = 0.4f) else color,
            Offset(i * step, (size.height - h) / 2f),
            Size(step * 0.7f, h),
          )
        }
      }
    }
    val bpm = deck.bpm
    if (bpm != null && bpm > 0f && duration > 0f) {
      val bar = 240f / bpm
      val offset = deck.beatOffsetMs / 1000f
      var n = kotlin.math.ceil((deck.positionSeconds - 6f - offset) / bar).toInt()
      while (offset + n * bar <= deck.positionSeconds + 6f) {
        val x = size.width / 2f + (offset + n * bar - deck.positionSeconds) / 12f * size.width
        drawLine(Color.White.copy(alpha = if (n % 8 == 0) 0.8f else 0.25f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        n++
      }
    }
    drawLine(Color.White, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 2.dp.toPx())
  }
}

@Composable
private fun Platter(deck: DeckUiState, color: Color, vm: DjViewModel, modifier: Modifier) {
  val context = LocalContext.current
  val current by rememberUpdatedState(deck)
  var art by remember(deck.trackUri) { mutableStateOf<Bitmap?>(null) }
  LaunchedEffect(deck.trackUri) {
    val uri = deck.trackUri
    if (uri != null && android.os.Build.VERSION.SDK_INT >= 29) {
      art = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.loadThumbnail(Uri.parse(uri), PixelSize(512, 512), null) }.getOrNull()
      }
    }
  }
  Box(
    modifier.aspectRatio(1f, matchHeightConstraintsFirst = true)
      .pointerInput(deck.deckIndex) {
        var last = 0f
        var scratching = false
        fun angle(p: Offset) = Math.toDegrees(atan2(p.y - size.height / 2f, p.x - size.width / 2f).toDouble()).toFloat()
        fun finish() {
          if (scratching) vm.onScratchEnd(current.deckIndex)
          scratching = false
        }
        detectDragGestures(
          onDragStart = {
            last = angle(it)
            scratching = current.isLoaded
            if (scratching) vm.onScratchStart(current.deckIndex)
          },
          onDragEnd = { finish() },
          onDragCancel = { finish() },
        ) { event, _ ->
          val now = angle(event.position)
          var delta = now - last
          if (delta > 180f) delta -= 360f
          if (delta < -180f) delta += 360f
          last = now
          if (scratching) vm.onScratchRotateDegrees(current.deckIndex, delta)
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(Modifier.fillMaxSize()) {
      val r = size.minDimension / 2f
      drawCircle(Brush.radialGradient(listOf(PanelHi, Color.Black)), r)
      drawCircle(color, r - 2.dp.toPx(), style = Stroke(4.dp.toPx()))
      var ring = r * 0.92f
      while (ring > r * 0.64f) {
        drawCircle(Color.White.copy(alpha = 0.07f), ring, style = Stroke(1f))
        ring -= 4.dp.toPx()
      }
    }
    Box(
      Modifier.fillMaxSize(0.82f).rotate(deck.platterAngleDeg).clip(CircleShape).background(PanelHi),
      contentAlignment = Alignment.Center,
    ) {
      val bitmap = art
      if (bitmap != null) {
        Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      } else {
        Canvas(Modifier.fillMaxSize()) {
          drawCircle(Brush.sweepGradient(listOf(Color(0xFF777C88), Color(0xFFE8EAF0), Color(0xFF777C88))))
        }
      }
      Box(
        Modifier.size(34.dp).background(Color.White, CircleShape),
        contentAlignment = Alignment.Center,
      ) { Text(deck.label, color = Color.Black, fontWeight = FontWeight.Black) }
    }
    Canvas(Modifier.fillMaxSize().rotate(deck.platterAngleDeg)) {
      drawLine(color, Offset(size.width / 2f, 6.dp.toPx()), Offset(size.width / 2f, size.height * 0.16f), 4.dp.toPx(), StrokeCap.Round)
    }
    if (deck.isLoading) Text("LOADING", color = Color.White, fontSize = 11.sp, modifier = Modifier.background(Color.Black).padding(4.dp))
  }
}

@Composable
private fun Deck(deck: DeckUiState, color: Color, vm: DjViewModel, onLibrary: () -> Unit, modifier: Modifier) {
  val context = LocalContext.current
  val i = deck.deckIndex
  var tab by rememberSaveable { mutableStateOf("CUE") }
  Column(
    modifier.background(Panel, RoundedCornerShape(10.dp)).padding(6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      Column(Modifier.weight(1f).clickable { if (deck.errorMessage != null) vm.dismissDeckError(i) else onLibrary() }) {
        Text(
          deck.errorMessage ?: deck.trackName ?: "Tap to choose a song",
          color = Color.White, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val left = deck.remainingSeconds.toInt()
        val bpm = deck.effectiveBpm?.let { "%.1f".format(it) } ?: "--"
        Text("-%d:%02d  %s BPM  %s".format(left / 60, left % 60, bpm, deck.musicalKey ?: ""), color = color, fontSize = 10.sp, lineHeight = 12.sp)
      }
      val chip = Modifier.width(34.dp).fillMaxHeight()
      Key("SLIP", color, deck.slipEnabled, chip) { vm.toggleSlipMode(i) }
      Key("PFL", color, deck.headphoneCue, chip) { vm.toggleHeadphoneCue(i) }
    }

    Overview(deck, color, vm)

    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Column(Modifier.width(36.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        Hold("+", color, Modifier.fillMaxWidth().height(24.dp)) { vm.setPitchBend(i, if (it) 0.04f else 0f) }
        Fader(deck.pitchRate, 0.84f..1.16f, color, Modifier.weight(1f).fillMaxWidth(), 1f) { vm.setPitch(i, it) }
        Hold("−", color, Modifier.fillMaxWidth().height(24.dp)) { vm.setPitchBend(i, if (it) -0.04f else 0f) }
        Text("%+.1f".format((deck.pitchRate - 1f) * 100f), color = Muted, fontSize = 9.sp)
      }
      Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
        Platter(deck, color, vm, Modifier.fillMaxHeight())
      }
      Column(Modifier.width(58.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val key = Modifier.fillMaxWidth().weight(1f)
        Key("SYNC", color, deck.isSynced, key, deck.isLoaded) { vm.onSyncDeck(i) }
        Key("CUE", color, false, key, deck.isLoaded) { vm.cue(i) }
        Key(if (deck.isPlaying) "PAUSE" else "PLAY", Green, deck.isPlaying, key, deck.isLoaded) { vm.togglePlayPause(i) }
      }
    }

    Row(Modifier.fillMaxWidth().height(24.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
      listOf("CUE", "LOOP", "JUMP", "ROLL", "STEMS").forEach { name ->
        Key(name, color, tab == name, Modifier.weight(1f).fillMaxHeight()) { tab = name }
      }
    }
    Row(Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
      val pad = Modifier.weight(1f).fillMaxHeight()
      when (tab) {
        "CUE" -> {
          var erase by remember { mutableStateOf(false) }
          for (slot in 1..4) {
            val set = deck.hotCueForSlot(slot) != null
            Key(if (set) "● $slot" else "$slot", color, false, pad, deck.isLoaded) {
              if (erase) {
                vm.onHotCueLongPress(i, slot)
                erase = false
              } else {
                vm.onHotCueTap(i, slot)
              }
            }
          }
          Key("DEL", Color(0xFFFF3B4A), erase, pad) { erase = !erase }
        }
        "LOOP" -> {
          Key("IN", color, deck.loopInMs != null && !deck.isLoopActive, pad, deck.isLoaded) { vm.onLoopIn(i) }
          Key(if (deck.isLoopActive) "EXIT" else "OUT", color, deck.isLoopActive, pad, deck.isLoaded) {
            if (deck.isLoopActive) vm.onExitLoop(i) else vm.onLoopOut(i)
          }
          listOf(1, 2, 4, 8).forEach { beats ->
            Key("$beats", color, deck.isLoopActive && deck.activeLoopBeats == beats, pad, deck.bpm != null) { vm.onAutoLoop(i, beats) }
          }
        }
        "JUMP" -> listOf(-16, -4, -1, 1, 4, 16).forEach { beats ->
          Key(if (beats < 0) "◀${-beats}" else "$beats▶", color, false, pad, deck.bpm != null) { vm.beatJump(i, beats) }
        }
        "ROLL" -> {
          listOf("⅛" to 0.125f, "¼" to 0.25f, "½" to 0.5f, "1" to 1f).forEach { (name, beats) ->
            Hold(name, color, pad) { vm.loopRoll(i, beats, it) }
          }
          Hold("CRUSH", color, pad) { vm.setExtraFx(i, 0, it) }
          Hold("GATE", color, pad) { vm.setExtraFx(i, 1, it) }
        }
        else -> {
          Key("VOCAL", color, deck.stemVocals, pad) { vm.toggleStem(i, "vocals") }
          Key("DRUMS", color, deck.stemDrums, pad) { vm.toggleStem(i, "drums") }
          Key("BASS", color, deck.stemBass, pad) { vm.toggleStem(i, "bass") }
          Key("MELODY", color, deck.stemMelody, pad) { vm.toggleStem(i, "melody") }
          Key(if (deck.isSplittingStems) "…" else "SPLIT", color, deck.stemsMlReady, pad, deck.isLoaded && !deck.isSplittingStems) {
            vm.triggerStemSplit(context, i)
          }
        }
      }
    }
  }
}

@Composable
private fun Mixer(
  ui: DjConsoleUiState,
  vm: DjViewModel,
  drawer: String,
  toggle: (String) -> Unit,
  modifier: Modifier,
) {
  Column(
    modifier.background(Panel, RoundedCornerShape(10.dp)).padding(6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(Modifier.fillMaxWidth().height(28.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
      listOf("EQ", "FX", "PADS").forEach { name ->
        Key(name, Orange, drawer == name, Modifier.weight(1f).fillMaxHeight()) { toggle(name) }
      }
      Key("FADE", Blue, ui.autoFadeActive, Modifier.weight(1f).fillMaxHeight(), onClick = vm::triggerAutoFade)
    }
    Row(Modifier.weight(1f).fillMaxWidth()) {
      Strip(ui.deckA, Orange, vm, Modifier.width(44.dp).fillMaxHeight())
      Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
      Knob("MASTER", ui.masterVolume, 0f, 1f, 0.85f, Color.White, Modifier.height(52.dp), vm::setMasterVolume)
      Row(Modifier.weight(1f).fillMaxWidth()) {
        listOf(ui.deckA to Orange, ui.deckB to Blue).forEach { (deck, color) ->
          Meter(deck.rmsL, Modifier.width(6.dp).fillMaxHeight())
          Fader(deck.volume, 0f..1f, color, Modifier.weight(1f).fillMaxHeight(), 0.85f) { vm.setVolume(deck.deckIndex, it) }
        }
      }
      }
      Strip(ui.deckB, Blue, vm, Modifier.width(44.dp).fillMaxHeight())
    }
    Text("A   CROSSFADER   B", color = Muted, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    Slide(ui.crossfader, -1f..1f, Color.White, Modifier.fillMaxWidth().height(34.dp), vm::setCrossfader)
    Key("AUTO ${ui.autoFadeDurationSec}s", Muted, false, Modifier.fillMaxWidth().height(22.dp), onClick = vm::cycleAutoFadeDuration)
  }
}

@Composable
private fun Strip(deck: DeckUiState, color: Color, vm: DjViewModel, modifier: Modifier) {
  val i = deck.deckIndex
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    val knob = Modifier.weight(1f).fillMaxWidth()
    Knob("GAIN", deck.gain, 0f, 2f, 1f, color, knob) { vm.setGain(i, it) }
    Knob("HIGH", deck.eqHighDb, -24f, 6f, 0f, color, knob) { vm.setEqHigh(i, it) }
    Knob("MID", deck.eqMidDb, -24f, 6f, 0f, color, knob) { vm.setEqMid(i, it) }
    Knob("BASS", deck.eqLowDb, -24f, 6f, 0f, color, knob) { vm.setEqLow(i, it) }
    Knob("FILTER", deck.filterKnob, -1f, 1f, 0f, color, knob) { vm.setFilter(i, it) }
  }
}

@Composable
private fun Meter(level: Float, modifier: Modifier) {
  Canvas(modifier.background(Color.Black)) {
    val h = size.height * level.coerceIn(0f, 1f)
    drawRect(Green, Offset(0f, size.height - h), Size(size.width, h))
  }
}

/** Best follow-ups for the playing song: harmonic key first, then tempo distance. */
private fun rankNext(ui: DjConsoleUiState, tracks: List<TrackEntity>, played: Set<String>): List<TrackEntity> {
  val ref = if (ui.deckB.isPlaying && (!ui.deckA.isPlaying || ui.crossfader > 0f)) ui.deckB else ui.deckA
  val refBpm = ref.effectiveBpm
  val taken = setOfNotNull(ui.deckA.trackUri, ui.deckB.trackUri) + played
  return tracks.asSequence()
    .filter { it.uri !in taken }
    .sortedByDescending { track ->
      val key = when (CamelotMatcher.matchKeys(ref.musicalKey, track.musicalKey)) {
        CamelotMatchType.EXACT -> 3f
        CamelotMatchType.RELATIVE, CamelotMatchType.ADJACENT -> 2f
        CamelotMatchType.NONE -> 0f
      }
      val bpm = track.bpm
      val tempo = if (refBpm == null || bpm == null || bpm <= 0f) {
        0f
      } else {
        val diff = listOf(bpm, bpm * 2f, bpm / 2f).minOf { abs(it - refBpm) / refBpm }
        (1f - diff / 0.08f).coerceAtLeast(0f) * 3f
      }
      key + tempo
    }
    .distinctBy { it.title }
    .take(2)
    .toList()
}

/** One-press transition: load, tempo match, start on the bar, swap bass, crossfade over 32 beats. */
private class AutoMix(private val vm: DjViewModel, private val scope: CoroutineScope) {
  var status by mutableStateOf<String?>(null)
    private set
  var played by mutableStateOf(emptySet<String>())
    private set
  private var job: Job? = null
  private var bassTouched = false

  private fun notice(text: String) {
    status = text
    scope.launch {
      delay(2500)
      if (status == text) status = null
    }
  }

  private fun deck(i: Int) = vm.uiState.value.let { if (i == 0) it.deckA else it.deckB }

  fun toggle(context: android.content.Context, suggestion: TrackEntity?) {
    if (job?.isActive == true) {
      job?.cancel()
      return
    }
    val state = vm.uiState.value
    val from = when {
      state.deckA.isPlaying && state.deckB.isPlaying -> if (state.crossfader > 0f) 1 else 0
      state.deckA.isPlaying -> 0
      state.deckB.isPlaying -> 1
      else -> {
        notice("Play a song first")
        return
      }
    }
    val to = 1 - from
    job = scope.launch {
      try {
        run(context, from, to, suggestion)
      } finally {
        if (bassTouched) {
          vm.setEqLow(0, 0f)
          vm.setEqLow(1, 0f)
          bassTouched = false
        }
        if (status?.startsWith("Mixing") == true || status?.startsWith("Waiting") == true) status = null
      }
    }
  }

  private suspend fun run(context: android.content.Context, from: Int, to: Int, suggestion: TrackEntity?) {
    val queued = deck(to)
    if (!queued.isPlaying && (!queued.isLoaded || queued.positionSeconds > 1f)) {
      if (suggestion == null) {
        notice("Scan your library first")
        return
      }
      status = "Loading ${suggestion.title}"
      vm.loadTrackFromLibrary(context, to, suggestion)
      val ready = withTimeoutOrNull(45_000) {
        while (deck(to).let { it.errorMessage == null && (it.trackUri != suggestion.uri || it.isLoading || it.isAnalyzing) }) delay(100)
        deck(to).errorMessage == null
      }
      if (ready != true) {
        notice("Could not load next song")
        return
      }
    }
    val fromSide = if (from == 0) -1f else 1f
    vm.setCrossfader(fromSide)
    vm.setVolume(to, 0.85f)
    vm.setEqLow(to, -24f)
    bassTouched = true

    status = "Waiting for the bar"
    val source = deck(from)
    val bpm = source.bpm
    if (bpm != null && bpm > 0f) {
      val bar = 240_000.0 / bpm
      fun phase() = (deck(from).positionMs - deck(from).beatOffsetMs).toDouble().mod(bar)
      var last = phase()
      withTimeoutOrNull(5_000) {
        while (true) {
          delay(8)
          val now = phase()
          if (now < last) break
          last = now
        }
      }
    }
    if (!deck(from).isPlaying) return
    vm.onSyncDeck(to)
    if (!deck(to).isPlaying) vm.togglePlayPause(to)
    delay(60)
    vm.onSyncDeck(to)

    val beatMs = 60_000f / (deck(from).effectiveBpm ?: 120f)
    val total = (beatMs * 32).toLong()
    val start = System.currentTimeMillis()
    var swapped = false
    while (true) {
      val t = ((System.currentTimeMillis() - start).toFloat() / total).coerceAtMost(1f)
      vm.setCrossfader(fromSide - 2f * fromSide * (t * t * (3f - 2f * t)))
      if (!swapped && t >= 0.5f) {
        swapped = true
        vm.setEqLow(from, -24f)
        vm.setEqLow(to, 0f)
      }
      status = "Mixing ${(t * 100).toInt()}%"
      if (t >= 1f) break
      delay(30)
    }
    if (deck(from).isPlaying) vm.togglePlayPause(from)
    deck(from).trackUri?.let { played = played + it }
    status = null
  }
}

@Composable
private fun RowScope.NextRail(tracks: List<TrackEntity>, status: String?, onMix: () -> Unit, onPick: (TrackEntity) -> Unit) {
  Key(status ?: "AUTO MIX", Green, status?.startsWith("Mixing") == true, Modifier.width(130.dp).fillMaxHeight(), onClick = onMix)
  tracks.take(2).forEach { track ->
    val info = listOfNotNull(track.bpm?.let { "%.0f".format(it) }, track.musicalKey).joinToString(" ")
    Key("${track.title.take(18)}  $info", Muted, false, Modifier.weight(1f).fillMaxHeight()) { onPick(track) }
  }
  if (tracks.isEmpty()) Spacer(Modifier.weight(1f))
}

/** Whole song at a glance: tap to jump, numbered marks show hot cues. */
@Composable
private fun Overview(deck: DeckUiState, color: Color, vm: DjViewModel) {
  val current by rememberUpdatedState(deck)
  val peaks = TrackCache.waves[deck.trackUri.orEmpty()] ?: deck.waveformPeaks
  Canvas(
    Modifier.fillMaxWidth().height(20.dp).background(Color.Black).pointerInput(deck.deckIndex) {
      detectTapGestures { if (current.isLoaded) vm.onSeekCommit(current.deckIndex, it.x / size.width) }
    }
  ) {
    val bars = 120
    val step = size.width / bars
    if (peaks.isNotEmpty()) {
      for (i in 0 until bars) {
        val h = size.height * peaks[i * peaks.size / bars].coerceIn(0.08f, 1f)
        val done = i.toFloat() / bars < current.progressFraction
        drawRect(if (done) color else Color.White.copy(alpha = 0.45f), Offset(i * step, (size.height - h) / 2f), Size(step * 0.7f, h))
      }
    }
    val duration = deck.durationSeconds * 1000f
    if (duration > 0f) {
      deck.hotCues.forEach { cue ->
        val x = size.width * (cue.positionMs / duration).coerceIn(0f, 1f)
        drawRect(Green, Offset(x, 0f), Size(2.dp.toPx(), size.height))
      }
    }
  }
}

/**
 * The working console as a solid object on a wooden floor. Drag the floor to tilt,
 * pinch to zoom, twist with two fingers to turn it. LOCK freezes the view.
 */
@Composable
private fun Stage3D(modifier: Modifier, console: @Composable () -> Unit) {
  var tilt by rememberSaveable { mutableStateOf(32f) }
  var side by rememberSaveable { mutableStateOf(0f) }
  var spin by rememberSaveable { mutableStateOf(0f) }
  var zoom by rememberSaveable { mutableStateOf(0.82f) }
  var locked by rememberSaveable { mutableStateOf(false) }
  fun view(newTilt: Float, newZoom: Float) {
    tilt = newTilt
    zoom = newZoom
    side = 0f
    spin = 0f
  }

  Box(
    modifier.clipToBounds().pointerInput(locked) {
      if (!locked) {
        detectTransformGestures { _, pan, pinch, twist ->
          side = (side + pan.x * 0.12f).coerceIn(-35f, 35f)
          tilt = (tilt - pan.y * 0.15f).coerceIn(0f, 55f)
          zoom = (zoom * pinch).coerceIn(0.5f, 1.4f)
          spin = (spin + twist) % 360f
        }
      }
    }
  ) {
    Canvas(Modifier.fillMaxSize()) {
      val plank = 34.dp.toPx()
      var y = 0f
      var row = 0
      while (y < size.height) {
        drawRect(if (row % 2 == 0) Color(0xFF5A3A22) else Color(0xFF4C301C), Offset(0f, y), Size(size.width, plank - 1f))
        var x = (row * 97f) % 240.dp.toPx()
        while (x < size.width) {
          drawLine(Color.Black.copy(alpha = 0.35f), Offset(x, y), Offset(x, y + plank), 2f)
          x += 240.dp.toPx()
        }
        y += plank
        row++
      }
      drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)), center, size.width * 0.65f))
    }
    Box(
      Modifier.fillMaxSize()
        .graphicsLayer {
          rotationX = tilt
          rotationY = side
          rotationZ = spin
          scaleX = zoom
          scaleY = zoom
          cameraDistance = 14f * density
        }
        .drawBehind {
          val round = CornerRadius(14.dp.toPx())
          drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(0f, 34.dp.toPx()), size, round)
          for (depth in 16 downTo 1) {
            drawRoundRect(Color(0xFF17181D), Offset(0f, depth.dp.toPx()), size, round)
          }
          drawRoundRect(Orange, Offset(0f, 0f), size, round, style = Stroke(2.dp.toPx()))
        }
        .padding(6.dp)
    ) { console() }
    Column(Modifier.align(Alignment.CenterEnd).padding(4.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
      val button = Modifier.width(52.dp).height(34.dp)
      Key("TOP", Orange, false, button) { view(0f, 0.9f) }
      Key("DJ", Orange, false, button) { view(32f, 0.82f) }
      Key("HERO", Orange, false, button) { view(50f, 0.95f) }
      Key("LOCK", Blue, locked, button) { locked = !locked }
    }
  }
}
