package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.NativeAudioEngine
import com.example.data.TrackEntity
import com.example.gl.CameraPreset
import com.example.gl.Controller3DCallbacks
import com.example.gl.Turntable3DStageView
import com.example.ui.components.CenterMixerPanel
import com.example.ui.components.DeckPanel
import com.example.ui.components.EditTrackMetaDialog
import com.example.ui.components.FxStripOverlay
import com.example.ui.components.GraphicEqOverlay
import com.example.ui.components.LibraryOverlayDrawer
import com.example.ui.components.SamplerPadOverlay
import com.example.ui.components.SettingsDialog
import com.example.ui.components.TopConsoleBar
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckACyanContainer
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.DeckBAmberContainer
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.abs

/**
 * Full-screen landscape dual-turntable DJ mixer ("DeckLab").
 * Zero vertical scrolling — top dual waveforms, both vinyl decks, center mixer,
 * and bottom performance pads all fit cleanly side-by-side on one screen.
 */
@Composable
fun DjConsoleScreen(viewModel: DjViewModel) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val libraryState by viewModel.libraryUiState.collectAsStateWithLifecycle()
  val sessionHistory by viewModel.sessionHistory.collectAsStateWithLifecycle()
  val playlists by viewModel.playlists.collectAsStateWithLifecycle()
  val selectedPlaylistId by viewModel.selectedPlaylistId.collectAsStateWithLifecycle()
  val selectedPlaylistTracks by viewModel.selectedPlaylistTracks.collectAsStateWithLifecycle()
  val queueEntries by viewModel.queueEntries.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current

  fun hapticCenterSnap(prev: Float, next: Float, center: Float = 0f, eps: Float = 0.001f) {
    if (abs(prev - center) > eps && abs(next - center) <= eps) {
      haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
  }

  var showLibrarySheet by remember { mutableStateOf(false) }
  var showSettingsDialog by remember { mutableStateOf(false) }
  var showFxStrip by remember { mutableStateOf(false) }
  var showEqOverlay by remember { mutableStateOf(false) }
  var showSampler by remember { mutableStateOf(false) }
  var pendingImportPadIndex by remember { mutableStateOf<Int?>(null) }
  var editMetaDeckIndex by remember { mutableStateOf<Int?>(null) }
  var editMetaLibraryTrack by remember { mutableStateOf<TrackEntity?>(null) }

  val pickDeckALauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
        viewModel.loadTrack(context, NativeAudioEngine.DECK_A, uri)
      }
    }

  val pickDeckBLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
        viewModel.loadTrack(context, NativeAudioEngine.DECK_B, uri)
      }
    }

  val pickVideoALauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
        viewModel.loadVideo(context, NativeAudioEngine.DECK_A, uri)
      }
    }

  val pickVideoBLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
        viewModel.loadVideo(context, NativeAudioEngine.DECK_B, uri)
      }
    }

  val pickSampleLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      val padIdx = pendingImportPadIndex
      pendingImportPadIndex = null
      if (uri != null && padIdx != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
        viewModel.importCustomSampleForPad(context, padIdx, uri)
      }
    }

  val canSyncA = uiState.deckA.bpm != null && uiState.deckB.effectiveBpm != null
  val canSyncB = uiState.deckB.bpm != null && uiState.deckA.effectiveBpm != null

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(ConsoleBackground)
        .windowInsetsPadding(WindowInsets.safeDrawing)
  ) {
    Column(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      // Top Bar: Logo + Offline pill + Master Vol | Dual Stacked Waveforms | Timecodes + REC + Lib + 3D + Settings
      TopConsoleBar(
        uiState = uiState,
        onMasterVolumeChange = viewModel::setMasterVolume,
        onSeekA = { frac -> viewModel.onSeekCommit(NativeAudioEngine.DECK_A, frac) },
        onSeekB = { frac -> viewModel.onSeekCommit(NativeAudioEngine.DECK_B, frac) },
        onSyncA = { viewModel.onSyncDeck(NativeAudioEngine.DECK_A) },
        onCueA = { viewModel.cue(NativeAudioEngine.DECK_A) },
        onSyncB = { viewModel.onSyncDeck(NativeAudioEngine.DECK_B) },
        onCueB = { viewModel.cue(NativeAudioEngine.DECK_B) },
        onToggleRec = viewModel::toggleRecording,
        onAutoMix = { viewModel.triggerAutoMix(context) },
        onOpenLibrary = { showLibrarySheet = true },
        onToggle3D = viewModel::toggle3D,
        onOpenSettings = {
          viewModel.refreshRecordings()
          showSettingsDialog = true
        },
      )

      // Main Stage: Full-bleed OpenGL ES 3.0 3D Stage (when 3D toggled ON) OR Classic 2D Hardware Console
      AnimatedContent(
        targetState = uiState.is3DEnabled,
        transitionSpec = {
          (fadeIn(tween(150, easing = FastOutSlowInEasing)) +
            scaleIn(initialScale = 0.965f, animationSpec = tween(160, easing = FastOutSlowInEasing))) togetherWith
            (fadeOut(tween(110, easing = FastOutSlowInEasing)) +
              scaleOut(targetScale = 0.985f, animationSpec = tween(110, easing = FastOutSlowInEasing)))
        },
        modifier = Modifier.weight(1f).fillMaxWidth(),
        label = "stage_mode_transition",
      ) { is3D ->
      if (is3D) {
        val stage3DState = remember(uiState) { buildStage3DState(uiState) }
        val latestUiState = rememberUpdatedState(uiState)
        val controller3DCallbacks =
          remember(viewModel, haptics) {
            Controller3DCallbacks(
              onScratchStartTimed = { deckIdx, ts -> viewModel.onScratchStart(deckIdx, ts) },
              onScratchVelocity = { deckIdx, rate, ts -> viewModel.onScratchVelocity(deckIdx, rate, ts) },
              onScratchEndTimed = { deckIdx, ts -> viewModel.onScratchEnd(deckIdx, ts) },
              onOuterRingNudge = { deckIdx, delta -> viewModel.onOuterRingNudge(deckIdx, delta) },
              onCrossfaderChange = { next ->
                val prev = latestUiState.value.crossfader
                viewModel.setCrossfader(next)
                hapticCenterSnap(prev, next, center = 0f)
              },
              onChannelVolumeChange = { deckIdx, vol -> viewModel.setVolume(deckIdx, vol) },
              onPitchChange = { deckIdx, rate ->
                val cur = latestUiState.value
                val prev = if (deckIdx == NativeAudioEngine.DECK_A) cur.deckA.pitchRate else cur.deckB.pitchRate
                viewModel.setPitch(deckIdx, rate)
                hapticCenterSnap(prev, rate, center = 1f)
              },
              onGainChange = { deckIdx, gain ->
                val cur = latestUiState.value
                val prev = if (deckIdx == NativeAudioEngine.DECK_A) cur.deckA.gain else cur.deckB.gain
                viewModel.setGain(deckIdx, gain)
                hapticCenterSnap(prev, gain, center = 1f)
              },
              onEqHighChange = { deckIdx, db ->
                val cur = latestUiState.value
                val prev = if (deckIdx == NativeAudioEngine.DECK_A) cur.deckA.eqHighDb else cur.deckB.eqHighDb
                viewModel.setEqHigh(deckIdx, db)
                hapticCenterSnap(prev, db)
              },
              onEqMidChange = { deckIdx, db ->
                val cur = latestUiState.value
                val prev = if (deckIdx == NativeAudioEngine.DECK_A) cur.deckA.eqMidDb else cur.deckB.eqMidDb
                viewModel.setEqMid(deckIdx, db)
                hapticCenterSnap(prev, db)
              },
              onEqLowChange = { deckIdx, db ->
                val cur = latestUiState.value
                val prev = if (deckIdx == NativeAudioEngine.DECK_A) cur.deckA.eqLowDb else cur.deckB.eqLowDb
                viewModel.setEqLow(deckIdx, db)
                hapticCenterSnap(prev, db)
              },
              onFilterChange = { deckIdx, amt ->
                val cur = latestUiState.value
                val prev = if (deckIdx == NativeAudioEngine.DECK_A) cur.deckA.filterKnob else cur.deckB.filterKnob
                viewModel.setFilter(deckIdx, amt)
                hapticCenterSnap(prev, amt)
              },
              onMasterVolumeChange = { vol -> viewModel.setMasterVolume(vol) },
              onPlayPause = { deckIdx -> viewModel.togglePlayPause(deckIdx) },
              onCue = { deckIdx -> viewModel.cue(deckIdx) },
              onSync = { deckIdx ->
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.onSyncDeck(deckIdx)
              },
              onHotCueTap = { deckIdx, slot ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.onHotCueTap(deckIdx, slot)
              },
            )
          }
        Box(
          modifier = Modifier.fillMaxSize(),
        ) {
          Turntable3DStageView(
            state = stage3DState,
            callbacks = controller3DCallbacks,
            modifier = Modifier.fillMaxSize().testTag("turntable_3d_stage"),
          )

          // Elevated glassmorphic Camera Preset Pills (TOP / DJ / HERO / LOCK)
          Row(
            modifier =
              Modifier.align(Alignment.TopCenter)
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(ConsoleBackground.copy(alpha = 0.72f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                .padding(horizontal = 5.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            CameraPreset.entries.forEach { preset ->
              val selected = uiState.cameraPreset == preset
              Surface(
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  viewModel.setCameraPreset(preset)
                },
                shape = RoundedCornerShape(16.dp),
                color = if (selected) DeckACyanContainer.copy(alpha = 0.88f) else Color.Transparent,
                border =
                  BorderStroke(
                    0.8.dp,
                    if (selected) DeckACyan else Color.White.copy(alpha = 0.12f),
                  ),
                modifier = Modifier.height(40.dp).testTag("camera_preset_${preset.name.lowercase()}"),
              ) {
                Box(
                  modifier = Modifier.padding(horizontal = 12.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = preset.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = if (selected) DeckACyan else TextSecondary,
                  )
                }
              }
            }
          }

          // Sleek floating Glass Dock (PLAY/CUE/SYNC/faders/knobs/cues are directly interactive on the 3D controller)
          Row(
            modifier =
              Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ConsoleBackground.copy(alpha = 0.72f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            GlassDeckQuickControls(
              deck = uiState.deckA,
              accent = DeckACyan,
              alignLeft = true,
              onToggleSlip = { viewModel.toggleSlipMode(NativeAudioEngine.DECK_A) },
              onTogglePfl = { viewModel.toggleHeadphoneCue(NativeAudioEngine.DECK_A) },
              onLoadClick = { pickDeckALauncher.launch(arrayOf("audio/*")) },
            )

            Row(
              horizontalArrangement = Arrangement.spacedBy(5.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              GlassActionPill(
                label = "EQ",
                active = showEqOverlay || uiState.deckA.eq10Enabled || uiState.deckB.eq10Enabled,
                accent = DeckACyan,
                testTag = "dock_3d_eq",
              ) {
                showEqOverlay = !showEqOverlay
                if (showEqOverlay) {
                  showFxStrip = false
                  showSampler = false
                }
              }
              GlassActionPill(
                label = "FX",
                active = showFxStrip || uiState.hasAnyFxActive,
                accent = DeckACyan,
                testTag = "dock_3d_fx",
              ) {
                showFxStrip = !showFxStrip
                if (showFxStrip) {
                  showSampler = false
                  showEqOverlay = false
                }
              }
              GlassActionPill(
                label = "PAD",
                active = showSampler,
                accent = DeckBAmber,
                testTag = "dock_3d_pad",
              ) {
                showSampler = !showSampler
                if (showSampler) {
                  showFxStrip = false
                  showEqOverlay = false
                }
              }
              GlassActionPill(
                label = if (uiState.autoFadeActive) "..." else "FADE",
                active = uiState.autoFadeActive,
                accent = DeckBAmber,
                testTag = "dock_3d_fade",
                onClick = viewModel::triggerAutoFade,
              )
            }

            GlassDeckQuickControls(
              deck = uiState.deckB,
              accent = DeckBAmber,
              alignLeft = false,
              onToggleSlip = { viewModel.toggleSlipMode(NativeAudioEngine.DECK_B) },
              onTogglePfl = { viewModel.toggleHeadphoneCue(NativeAudioEngine.DECK_B) },
              onLoadClick = { pickDeckBLauncher.launch(arrayOf("audio/*")) },
            )
          }
        }
      } else {
        // Main 3-column hardware console: [Deck A Turntable] | [Center Mixer] | [Deck B Turntable]
        BoxWithConstraints(
          modifier =
            Modifier.fillMaxSize()
              .padding(start = 5.dp, end = 5.dp, bottom = 4.dp),
        ) {
          val mixerWidth =
            when {
              maxWidth < 760.dp -> 134.dp
              maxWidth < 880.dp -> 144.dp
              else -> 156.dp
            }
          Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
          DeckPanel(
            state = uiState.deckA,
            accentColor = DeckACyan,
            accentContainer = DeckACyanContainer,
            is3DEnabled = false,
            canSync = canSyncA,
            onLoadClick = { pickDeckALauncher.launch(arrayOf("audio/*")) },
            onPlayPauseClick = { viewModel.togglePlayPause(NativeAudioEngine.DECK_A) },
            onCueClick = { viewModel.cue(NativeAudioEngine.DECK_A) },
            onSyncClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              viewModel.onSyncDeck(NativeAudioEngine.DECK_A)
            },
            onPitchChange = { next ->
              val prev = uiState.deckA.pitchRate
              viewModel.setPitch(NativeAudioEngine.DECK_A, next)
              hapticCenterSnap(prev, next, center = 1f)
            },
            onScratchStart = { viewModel.onScratchStart(NativeAudioEngine.DECK_A) },
            onScratchRotateDegrees = { viewModel.onScratchRotateDegrees(NativeAudioEngine.DECK_A, it) },
            onScratchEnd = { viewModel.onScratchEnd(NativeAudioEngine.DECK_A) },
            onNudgeMs = { viewModel.nudgeDeck(NativeAudioEngine.DECK_A, it) },
            onHotCueTap = { slot ->
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              viewModel.onHotCueTap(NativeAudioEngine.DECK_A, slot)
            },
            onHotCueLongPress = { slot -> viewModel.onHotCueLongPress(NativeAudioEngine.DECK_A, slot) },
            onLoopIn = { viewModel.onLoopIn(NativeAudioEngine.DECK_A) },
            onLoopOut = { viewModel.onLoopOut(NativeAudioEngine.DECK_A) },
            onAutoLoop = { beats -> viewModel.onAutoLoop(NativeAudioEngine.DECK_A, beats) },
            onExitLoop = { viewModel.onExitLoop(NativeAudioEngine.DECK_A) },
            onToggleStem = { stem -> viewModel.toggleStem(NativeAudioEngine.DECK_A, stem) },
            onToggleSlip = { viewModel.toggleSlipMode(NativeAudioEngine.DECK_A) },
            onHotCuePressSlip = { slot ->
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              viewModel.onHotCuePressSlip(NativeAudioEngine.DECK_A, slot)
            },
            onHotCueReleaseSlip = { viewModel.onHotCueReleaseSlip(NativeAudioEngine.DECK_A) },
            onToggleHeadphoneCue = { viewModel.toggleHeadphoneCue(NativeAudioEngine.DECK_A) },
            onSplitStems = { viewModel.triggerStemSplit(context, NativeAudioEngine.DECK_A) },
            onPitchBend = { delta -> viewModel.setPitchBend(NativeAudioEngine.DECK_A, delta) },
            onSeekFraction = { frac -> viewModel.onSeekCommit(NativeAudioEngine.DECK_A, frac) },
            onEditBpmClick = { editMetaDeckIndex = NativeAudioEngine.DECK_A },
            onToggleKeyLock = { viewModel.toggleKeyLock(NativeAudioEngine.DECK_A) },
            onScratchStartTimed = { ts -> viewModel.onScratchStart(NativeAudioEngine.DECK_A, ts) },
            onScratchVelocity = { rate, ts -> viewModel.onScratchVelocity(NativeAudioEngine.DECK_A, rate, ts) },
            onScratchEndTimed = { ts -> viewModel.onScratchEnd(NativeAudioEngine.DECK_A, ts) },
            onOuterRingNudge = { delta -> viewModel.onOuterRingNudge(NativeAudioEngine.DECK_A, delta) },
            onTriggerBackspin = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              viewModel.triggerBackspin(NativeAudioEngine.DECK_A)
            },
            onTriggerBrake = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              viewModel.triggerBrake(NativeAudioEngine.DECK_A)
            },
            onToggleScratchPattern = { mode ->
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              viewModel.toggleScratchPattern(NativeAudioEngine.DECK_A, mode)
            },
            onPickVideo = { pickVideoALauncher.launch(arrayOf("video/*")) },
            onToggleVideoView = { viewModel.toggleVideoView(NativeAudioEngine.DECK_A) },
            onVideoSyncTelemetry = { driftMs, drops, err ->
              viewModel.updateVideoSyncTelemetry(NativeAudioEngine.DECK_A, driftMs, drops, err)
            },
            modifier = Modifier.weight(1f).fillMaxHeight(),
          )

          CenterMixerPanel(
            deckA = uiState.deckA,
            deckB = uiState.deckB,
            crossfader = uiState.crossfader,
            masterVolume = uiState.masterVolume,
            onGainA = { next ->
              val prev = uiState.deckA.gain
              viewModel.setGain(NativeAudioEngine.DECK_A, next)
              hapticCenterSnap(prev, next, center = 1f)
            },
            onHighA = { next ->
              val prev = uiState.deckA.eqHighDb
              viewModel.setEqHigh(NativeAudioEngine.DECK_A, next)
              hapticCenterSnap(prev, next)
            },
            onMidA = { next ->
              val prev = uiState.deckA.eqMidDb
              viewModel.setEqMid(NativeAudioEngine.DECK_A, next)
              hapticCenterSnap(prev, next)
            },
            onLowA = { next ->
              val prev = uiState.deckA.eqLowDb
              viewModel.setEqLow(NativeAudioEngine.DECK_A, next)
              hapticCenterSnap(prev, next)
            },
            onFilterA = { next ->
              val prev = uiState.deckA.filterKnob
              viewModel.setFilter(NativeAudioEngine.DECK_A, next)
              hapticCenterSnap(prev, next)
            },
            onVolumeA = { viewModel.setVolume(NativeAudioEngine.DECK_A, it) },
            onGainB = { next ->
              val prev = uiState.deckB.gain
              viewModel.setGain(NativeAudioEngine.DECK_B, next)
              hapticCenterSnap(prev, next, center = 1f)
            },
            onHighB = { next ->
              val prev = uiState.deckB.eqHighDb
              viewModel.setEqHigh(NativeAudioEngine.DECK_B, next)
              hapticCenterSnap(prev, next)
            },
            onMidB = { next ->
              val prev = uiState.deckB.eqMidDb
              viewModel.setEqMid(NativeAudioEngine.DECK_B, next)
              hapticCenterSnap(prev, next)
            },
            onLowB = { next ->
              val prev = uiState.deckB.eqLowDb
              viewModel.setEqLow(NativeAudioEngine.DECK_B, next)
              hapticCenterSnap(prev, next)
            },
            onFilterB = { next ->
              val prev = uiState.deckB.filterKnob
              viewModel.setFilter(NativeAudioEngine.DECK_B, next)
              hapticCenterSnap(prev, next)
            },
            onVolumeB = { viewModel.setVolume(NativeAudioEngine.DECK_B, it) },
            onMasterVolume = viewModel::setMasterVolume,
            onCrossfaderChange = { next ->
              val prev = uiState.crossfader
              viewModel.setCrossfader(next)
              hapticCenterSnap(prev, next)
            },
            fxOpen = showFxStrip,
            fxActive = uiState.hasAnyFxActive,
            eqOpen = showEqOverlay,
            eqActive = uiState.deckA.eq10Enabled || uiState.deckB.eq10Enabled,
            samplerOpen = showSampler,
            autoFadeActive = uiState.autoFadeActive,
            autoFadeDurationSec = uiState.autoFadeDurationSec,
            onToggleFx = {
              showFxStrip = !showFxStrip
              if (showFxStrip) {
                showSampler = false
                showEqOverlay = false
              }
            },
            onToggleEq = {
              showEqOverlay = !showEqOverlay
              if (showEqOverlay) {
                showFxStrip = false
                showSampler = false
              }
            },
            onToggleSampler = {
              showSampler = !showSampler
              if (showSampler) {
                showFxStrip = false
                showEqOverlay = false
              }
            },
            onAutoFade = viewModel::triggerAutoFade,
            onCycleAutoFadeDuration = viewModel::cycleAutoFadeDuration,
            modifier = Modifier.width(mixerWidth).fillMaxHeight(),
          )

          DeckPanel(
            state = uiState.deckB,
            accentColor = DeckBAmber,
            accentContainer = DeckBAmberContainer,
            is3DEnabled = false,
            canSync = canSyncB,
            onLoadClick = { pickDeckBLauncher.launch(arrayOf("audio/*")) },
            onPlayPauseClick = { viewModel.togglePlayPause(NativeAudioEngine.DECK_B) },
            onCueClick = { viewModel.cue(NativeAudioEngine.DECK_B) },
            onSyncClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              viewModel.onSyncDeck(NativeAudioEngine.DECK_B)
            },
            onPitchChange = { next ->
              val prev = uiState.deckB.pitchRate
              viewModel.setPitch(NativeAudioEngine.DECK_B, next)
              hapticCenterSnap(prev, next, center = 1f)
            },
            onScratchStart = { viewModel.onScratchStart(NativeAudioEngine.DECK_B) },
            onScratchRotateDegrees = { viewModel.onScratchRotateDegrees(NativeAudioEngine.DECK_B, it) },
            onScratchEnd = { viewModel.onScratchEnd(NativeAudioEngine.DECK_B) },
            onNudgeMs = { viewModel.nudgeDeck(NativeAudioEngine.DECK_B, it) },
            onHotCueTap = { slot ->
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              viewModel.onHotCueTap(NativeAudioEngine.DECK_B, slot)
            },
            onHotCueLongPress = { slot -> viewModel.onHotCueLongPress(NativeAudioEngine.DECK_B, slot) },
            onLoopIn = { viewModel.onLoopIn(NativeAudioEngine.DECK_B) },
            onLoopOut = { viewModel.onLoopOut(NativeAudioEngine.DECK_B) },
            onAutoLoop = { beats -> viewModel.onAutoLoop(NativeAudioEngine.DECK_B, beats) },
            onExitLoop = { viewModel.onExitLoop(NativeAudioEngine.DECK_B) },
            onToggleStem = { stem -> viewModel.toggleStem(NativeAudioEngine.DECK_B, stem) },
            onToggleSlip = { viewModel.toggleSlipMode(NativeAudioEngine.DECK_B) },
            onHotCuePressSlip = { slot ->
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              viewModel.onHotCuePressSlip(NativeAudioEngine.DECK_B, slot)
            },
            onHotCueReleaseSlip = { viewModel.onHotCueReleaseSlip(NativeAudioEngine.DECK_B) },
            onToggleHeadphoneCue = { viewModel.toggleHeadphoneCue(NativeAudioEngine.DECK_B) },
            onSplitStems = { viewModel.triggerStemSplit(context, NativeAudioEngine.DECK_B) },
            onPitchBend = { delta -> viewModel.setPitchBend(NativeAudioEngine.DECK_B, delta) },
            onSeekFraction = { frac -> viewModel.onSeekCommit(NativeAudioEngine.DECK_B, frac) },
            onEditBpmClick = { editMetaDeckIndex = NativeAudioEngine.DECK_B },
            onToggleKeyLock = { viewModel.toggleKeyLock(NativeAudioEngine.DECK_B) },
            onScratchStartTimed = { ts -> viewModel.onScratchStart(NativeAudioEngine.DECK_B, ts) },
            onScratchVelocity = { rate, ts -> viewModel.onScratchVelocity(NativeAudioEngine.DECK_B, rate, ts) },
            onScratchEndTimed = { ts -> viewModel.onScratchEnd(NativeAudioEngine.DECK_B, ts) },
            onOuterRingNudge = { delta -> viewModel.onOuterRingNudge(NativeAudioEngine.DECK_B, delta) },
            onTriggerBackspin = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              viewModel.triggerBackspin(NativeAudioEngine.DECK_B)
            },
            onTriggerBrake = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              viewModel.triggerBrake(NativeAudioEngine.DECK_B)
            },
            onToggleScratchPattern = { mode ->
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              viewModel.toggleScratchPattern(NativeAudioEngine.DECK_B, mode)
            },
            onPickVideo = { pickVideoBLauncher.launch(arrayOf("video/*")) },
            onToggleVideoView = { viewModel.toggleVideoView(NativeAudioEngine.DECK_B) },
            onVideoSyncTelemetry = { driftMs, drops, err ->
              viewModel.updateVideoSyncTelemetry(NativeAudioEngine.DECK_B, driftMs, drops, err)
            },
            modifier = Modifier.weight(1f).fillMaxHeight(),
          )
          }
        }
      }
      }
    }

    // Slim non-blocking floating toast pill docked under the top bar (never covers transport controls).
    LaunchedEffect(uiState.infoBannerMessage) {
      if (uiState.infoBannerMessage != null) {
        delay(4500L)
        viewModel.dismissInfoBanner()
      }
    }
    AnimatedVisibility(
      visible = uiState.infoBannerMessage != null,
      enter =
        fadeIn(tween(120)) +
          slideInVertically(animationSpec = tween(150, easing = FastOutSlowInEasing)) { -it },
      exit =
        fadeOut(tween(100)) +
          slideOutVertically(animationSpec = tween(120, easing = FastOutSlowInEasing)) { -it },
      modifier = Modifier.align(Alignment.TopCenter).padding(top = 54.dp, start = 20.dp, end = 20.dp),
    ) {
      Row(
        modifier =
          Modifier.clip(RoundedCornerShape(20.dp))
            .background(Color(0xF0101620))
            .border(1.dp, DeckACyan.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = uiState.infoBannerMessage.orEmpty(),
          style = MaterialTheme.typography.labelSmall,
          color = TextPrimary,
          maxLines = 2,
          modifier = Modifier.weight(1f, fill = false),
        )
        IconButton(onClick = viewModel::dismissInfoBanner) {
          Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = TextSecondary, modifier = Modifier.size(16.dp))
        }
      }
    }
    // Translucent slide-over Library overlay drawer so decks remain visible behind it.
    LibraryOverlayDrawer(
      visible = showLibrarySheet,
      state = libraryState,
      history = sessionHistory,
      playlists = playlists,
      selectedPlaylistId = selectedPlaylistId,
      selectedPlaylistTracks = selectedPlaylistTracks,
      queueEntries = queueEntries,
      onSearchQueryChange = viewModel::onSearchQueryChange,
      onBpmFilterChange = viewModel::onBpmFilterChange,
      onKeyFilterChange = viewModel::onKeyFilterChange,
      onToggleMatchFilter = viewModel::onToggleMatchFilter,
      onPrimarySortChange = viewModel::setPrimarySortField,
      onSecondarySortChange = viewModel::setSecondarySortField,
      onToggleGroupDuplicates = viewModel::toggleGroupDuplicates,
      onEnergyGoalChange = viewModel::setEnergyGoal,
      onSkipSuggestion = viewModel::skipSuggestion,
      onToggleAnalyzeLibrary = { viewModel.toggleLibraryAnalysis(context) },
      onAutoMix = {
        viewModel.triggerAutoMix(context)
        showLibrarySheet = false
      },
      onEditTrackMetadata = { track -> editMetaLibraryTrack = track },
      onToggleFavorite = viewModel::toggleFavorite,
      onSelectPlaylist = viewModel::selectPlaylist,
      onCreatePlaylist = viewModel::createPlaylist,
      onRenamePlaylist = viewModel::renamePlaylist,
      onDeletePlaylist = viewModel::deletePlaylist,
      onAddTrackToPlaylist = viewModel::addTrackToPlaylist,
      onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
      onEnqueueTrack = viewModel::enqueueTrack,
      onEnqueueTrackNext = viewModel::enqueueTrackNext,
      onMoveQueueItem = viewModel::moveQueueItem,
      onRemoveQueueItem = viewModel::removeQueueItem,
      onClearQueue = viewModel::clearQueue,
      onScanRequest = { viewModel.scanDeviceLibrary(context) },
      onLoadToA = { track ->
        viewModel.loadTrackFromLibrary(context, NativeAudioEngine.DECK_A, track)
        showLibrarySheet = false
      },
      onLoadToB = { track ->
        viewModel.loadTrackFromLibrary(context, NativeAudioEngine.DECK_B, track)
        showLibrarySheet = false
      },
      onLoadHistoryToA = { entry ->
        viewModel.loadTrack(context, NativeAudioEngine.DECK_A, Uri.parse(entry.trackUri), entry.title, entry.artist)
        showLibrarySheet = false
      },
      onLoadHistoryToB = { entry ->
        viewModel.loadTrack(context, NativeAudioEngine.DECK_B, Uri.parse(entry.trackUri), entry.title, entry.artist)
        showLibrarySheet = false
      },
      onClearHistory = viewModel::clearSessionHistory,
      onDismiss = { showLibrarySheet = false },
    )

    // Translucent slide-up Real-Time FX Strip overlay drawer.
    FxStripOverlay(
      visible = showFxStrip,
      deckA = uiState.deckA,
      deckB = uiState.deckB,
      onSetHoldMode = viewModel::setFxHoldMode,
      onSetEffect = viewModel::setFxEffectState,
      onSetWetDry = viewModel::setFxWetDry,
      onSetParam = viewModel::setFxParam,
      onSetBeatDiv = viewModel::setFxBeatDivision,
      onDismiss = { showFxStrip = false },
      modifier = Modifier.align(Alignment.BottomCenter),
    )

    // 10-Band Graphic EQ: slides out from the right side in 3D mode, from bottom in 2D mode.
    GraphicEqOverlay(
      visible = showEqOverlay,
      deckA = uiState.deckA,
      deckB = uiState.deckB,
      onSetEnabled = viewModel::setEq10Enabled,
      onSetBand = viewModel::setEq10Band,
      onApplyPreset = viewModel::applyEq10Preset,
      onDismiss = { showEqOverlay = false },
      sideDrawer = uiState.is3DEnabled,
      modifier = Modifier.align(if (uiState.is3DEnabled) Alignment.CenterEnd else Alignment.BottomCenter),
    )

    // Translucent slide-up One-Shot Polyphonic Sampler Pad Bank overlay drawer.
    SamplerPadOverlay(
      visible = showSampler,
      pads = uiState.samplerPads,
      activeMask = uiState.activeSamplerMask,
      samplerVolume = uiState.samplerVolume,
      onTriggerPad = viewModel::triggerSamplerPad,
      onImportPad = { padIdx ->
        pendingImportPadIndex = padIdx
        pickSampleLauncher.launch(arrayOf("audio/*"))
      },
      onVolumeChange = viewModel::setSamplerVolume,
      onDismiss = { showSampler = false },
      modifier = Modifier.align(Alignment.BottomCenter),
    )
  }

  if (showSettingsDialog) {
    SettingsDialog(
      engineInfo = uiState.engineInfo,
      recordingFormat = uiState.recordingFormat,
      isRecording = uiState.isRecording,
      recordedFiles = uiState.recordedFiles,
      splitCueMode = uiState.splitCueMode,
      cueMasterMix = uiState.cueMasterMix,
      eco3DQuality = uiState.eco3DQuality,
      onSelectRecordingFormat = viewModel::setRecordingFormat,
      onToggleSplitCue = viewModel::setSplitCueMode,
      onCueMasterMixChange = viewModel::setCueMasterMix,
      onToggleEco3DQuality = viewModel::toggleEco3DQuality,
      onDismiss = { showSettingsDialog = false },
    )
  }

  editMetaDeckIndex?.let { idx ->
    val deck = if (idx == NativeAudioEngine.DECK_A) uiState.deckA else uiState.deckB
    val accent = if (idx == NativeAudioEngine.DECK_A) DeckACyan else DeckBAmber
    EditTrackMetaDialog(
      headerLabel = "DECK ${deck.label}",
      trackTitle = deck.trackName,
      currentBpm = deck.bpm,
      currentKey = deck.musicalKey,
      accentColor = accent,
      onSave = { newBpm, newKey, bpmChanged, keyChanged ->
        viewModel.updateDeckMetadata(idx, newBpm, newKey, bpmChanged, keyChanged)
      },
      onDismiss = { editMetaDeckIndex = null },
    )
  }

  editMetaLibraryTrack?.let { track ->
    EditTrackMetaDialog(
      headerLabel = "TRACK",
      trackTitle = track.title,
      currentBpm = track.bpm,
      currentKey = track.musicalKey,
      accentColor = DeckACyan,
      onSave = { newBpm, newKey, bpmChanged, keyChanged ->
        viewModel.updateLibraryTrackMetadata(track.uri, newBpm, newKey, bpmChanged, keyChanged)
      },
      onDismiss = { editMetaLibraryTrack = null },
    )
  }
}

@Composable
private fun GlassDeckQuickControls(
  deck: DeckUiState,
  accent: Color,
  alignLeft: Boolean,
  onToggleSlip: () -> Unit,
  onTogglePfl: () -> Unit,
  onLoadClick: () -> Unit,
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(5.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (alignLeft) {
      Surface(
        onClick = onLoadClick,
        shape = RoundedCornerShape(7.dp),
        color = accent.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.75f)),
        modifier = Modifier.size(40.dp).testTag("dock_3d_load_${deck.label.lowercase()}"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Text(deck.label, style = MaterialTheme.typography.labelMedium, color = accent)
        }
      }
      GlassActionPill("SLIP", deck.slipEnabled, accent, onClick = onToggleSlip)
      Surface(
        onClick = onTogglePfl,
        shape = RoundedCornerShape(6.dp),
        color = if (deck.headphoneCue) accent else ControlWell.copy(alpha = 0.7f),
        border = BorderStroke(0.8.dp, if (deck.headphoneCue) accent else HairlineSubtle),
        modifier = Modifier.size(40.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Filled.Headphones,
            contentDescription = "Headphone cue",
            tint = if (deck.headphoneCue) ConsoleBackground else TextSecondary,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    } else {
      Surface(
        onClick = onTogglePfl,
        shape = RoundedCornerShape(6.dp),
        color = if (deck.headphoneCue) accent else ControlWell.copy(alpha = 0.7f),
        border = BorderStroke(0.8.dp, if (deck.headphoneCue) accent else HairlineSubtle),
        modifier = Modifier.size(40.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Filled.Headphones,
            contentDescription = "Headphone cue",
            tint = if (deck.headphoneCue) ConsoleBackground else TextSecondary,
            modifier = Modifier.size(16.dp),
          )
        }
      }
      GlassActionPill("SLIP", deck.slipEnabled, accent, onClick = onToggleSlip)
      Surface(
        onClick = onLoadClick,
        shape = RoundedCornerShape(7.dp),
        color = accent.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.75f)),
        modifier = Modifier.size(40.dp).testTag("dock_3d_load_${deck.label.lowercase()}"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Text(deck.label, style = MaterialTheme.typography.labelMedium, color = accent)
        }
      }
    }
  }
}

@Composable
private fun GlassActionPill(
  label: String,
  active: Boolean,
  accent: Color,
  enabled: Boolean = true,
  testTag: String? = null,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(6.dp),
    color = if (active) accent.copy(alpha = 0.9f) else ControlWell.copy(alpha = 0.7f),
    border = BorderStroke(0.8.dp, if (active) accent else if (enabled) HairlineBorder else HairlineSubtle),
    modifier = Modifier.height(40.dp).then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
  ) {
    Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
        color = if (active) ConsoleBackground else if (enabled) TextPrimary else TextMuted,
        maxLines = 1,
      )
    }
  }
}
