package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.NativeAudioEngine
import com.example.ui.DeckUiState
import com.example.video.DeckVideoSurface
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.CueBlue
import com.example.ui.theme.CueCyan
import com.example.ui.theme.CuePurple
import com.example.ui.theme.CueRed
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.MeterYellow
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.abs

private val PAD_COLORS = listOf(CueCyan, CueBlue, CueRed, CuePurple)
private val AUTO_LOOP_ROW_1 = listOf(0.125f to "1/8", 0.25f to "1/4", 0.5f to "1/2", 1f to "1")
private val AUTO_LOOP_ROW_2 = listOf(2f to "2", 4f to "4", 8f to "8", 16f to "16")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeckPanel(
  state: DeckUiState,
  accentColor: Color,
  accentContainer: Color,
  is3DEnabled: Boolean,
  canSync: Boolean,
  onLoadClick: () -> Unit,
  onPlayPauseClick: () -> Unit,
  onCueClick: () -> Unit,
  onSyncClick: () -> Unit,
  onPitchChange: (Float) -> Unit,
  onScratchStart: () -> Unit,
  onScratchRotateDegrees: (Float) -> Unit,
  onScratchEnd: () -> Unit,
  onNudgeMs: (Double) -> Unit,
  onHotCueTap: (Int) -> Unit,
  onHotCueLongPress: (Int) -> Unit,
  onLoopIn: () -> Unit,
  onLoopOut: () -> Unit,
  onAutoLoop: (Float) -> Unit,
  onExitLoop: () -> Unit,
  onToggleStem: (String) -> Unit,
  onToggleSlip: () -> Unit = {},
  onHotCuePressSlip: (Int) -> Unit = {},
  onHotCueReleaseSlip: () -> Unit = {},
  onToggleHeadphoneCue: () -> Unit = {},
  onSplitStems: () -> Unit = {},
  onPitchBend: (Float) -> Unit = {},
  onSeekFraction: (Float) -> Unit = {},
  onEditBpmClick: () -> Unit = {},
  onToggleKeyLock: () -> Unit = {},
  onScratchStartTimed: (Long) -> Unit = { onScratchStart() },
  onScratchVelocity: (Float, Long) -> Unit = { _, _ -> },
  onScratchEndTimed: (Long) -> Unit = { onScratchEnd() },
  onOuterRingNudge: (Float) -> Unit = {},
  onTriggerBackspin: () -> Unit = {},
  onTriggerBrake: () -> Unit = {},
  onToggleScratchPattern: (Int) -> Unit = {},
  onPickVideo: () -> Unit = {},
  onToggleVideoView: () -> Unit = {},
  onVideoSyncTelemetry: (Long, Int, String?) -> Unit = { _, _, _ -> },
  modifier: Modifier = Modifier,
) {
  val deckTag = if (state.deckIndex == 0) "deck_a" else "deck_b"
  val tiltX by animateFloatAsState(
    targetValue = if (is3DEnabled) 26f else 0f,
    animationSpec = spring(dampingRatio = 0.72f, stiffness = 210f),
    label = "deck_3d_tilt",
  )
  val tiltScale by animateFloatAsState(
    targetValue = if (is3DEnabled) 0.94f else 1f,
    animationSpec = spring(dampingRatio = 0.75f, stiffness = 210f),
    label = "deck_3d_scale",
  )

  BoxWithConstraints(
    modifier =
      modifier
        .fillMaxHeight()
        .clip(RoundedCornerShape(10.dp))
        .brushedMetalSurface(
          topColor = Color(0xFF171C24),
          midColor = Color(0xFF0F131A),
          bottomColor = Color(0xFF141922),
        )
        .border(
          width = 1.dp,
          color = if (state.isPlaying) accentColor.copy(alpha = 0.58f) else HairlineBorder,
          shape = RoundedCornerShape(10.dp),
        )
        .padding(horizontal = 5.dp, vertical = 3.dp),
  ) {
    val compactHeight = maxHeight < 330.dp
    val lcdHeight = if (compactHeight) 34.dp else 38.dp
    val scratchBarHeight = if (compactHeight) 22.dp else 25.dp
    val bottomStripHeight = if (compactHeight) 70.dp else 80.dp

    Column(
      modifier = Modifier.fillMaxWidth().fillMaxHeight(),
      verticalArrangement = Arrangement.spacedBy(2.5.dp),
    ) {
      // Top backlit Deck LCD Strip: scrolling title, elapsed/total time, editable BPM, drag-to-scrub overview strip
      DeckLcdStrip(
        state = state,
        accentColor = accentColor,
        deckTag = deckTag,
        stripHeight = lcdHeight,
        onSeekFraction = onSeekFraction,
        onLoadClick = onLoadClick,
        onEditBpmClick = onEditBpmClick,
      )

      // Main Deck Area: Utility rail | MAXIMIZED Full-Art Turntable Platter | Long Tempo Fader + Pitch Bend
      Row(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        // Left utility rail: Load badge, KEY lock, SLIP, PFL, Stems split trigger
        Column(
          modifier = Modifier.fillMaxHeight().width(42.dp),
          verticalArrangement = Arrangement.SpaceBetween,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Surface(
            onClick = onLoadClick,
            shape = CircleShape,
            color = accentContainer,
            border = BorderStroke(1.5.dp, accentColor),
            modifier = Modifier.minimumInteractiveComponentSize().size(32.dp).testTag("${deckTag}_load_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = state.label,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp),
                color = accentColor,
              )
            }
          }

          RailTogglePill(
            active = state.keyLockEnabled,
            enabled = state.keyLockAvailable || state.keyLockEnabled,
            accentColor = accentColor,
            testTag = "${deckTag}_key_lock_button",
            onClick = onToggleKeyLock,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center,
            ) {
              Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = "Key lock",
                tint =
                  when {
                    state.keyLockEnabled -> ConsoleBackground
                    state.keyLockAvailable -> TextSecondary
                    else -> TextMuted.copy(alpha = 0.45f)
                  },
                modifier = Modifier.size(9.dp),
              )
              Spacer(Modifier.width(1.5.dp))
              Text(
                text = "KEY",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.8.sp),
                color =
                  when {
                    state.keyLockEnabled -> ConsoleBackground
                    state.keyLockAvailable -> TextSecondary
                    else -> TextMuted.copy(alpha = 0.55f)
                  },
                maxLines = 1,
              )
            }
          }

          RailTogglePill(
            active = state.slipEnabled,
            enabled = true,
            accentColor = accentColor,
            testTag = "${deckTag}_slip_button",
            onClick = onToggleSlip,
          ) {
            Text(
              text = "SLIP",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
              color = if (state.slipEnabled) ConsoleBackground else TextSecondary,
              maxLines = 1,
            )
          }

          RailTogglePill(
            active = state.headphoneCue,
            enabled = true,
            accentColor = accentColor,
            testTag = "${deckTag}_pfl_button",
            onClick = onToggleHeadphoneCue,
          ) {
            Icon(
              imageVector = Icons.Filled.Headphones,
              contentDescription = "Headphone cue",
              tint = if (state.headphoneCue) ConsoleBackground else TextSecondary,
              modifier = Modifier.size(14.dp),
            )
          }

          RailTogglePill(
            active = state.stemsMlReady || state.isSplittingStems,
            enabled = state.isLoaded && !state.isSplittingStems,
            accentColor = accentColor,
            testTag = "${deckTag}_stems_split_button",
            onClick = onSplitStems,
          ) {
            if (state.isSplittingStems) {
              CircularProgressIndicator(
                progress = { state.stemSplitProgress.coerceIn(0.05f, 1f) },
                color = accentColor,
                strokeWidth = 1.4.dp,
                modifier = Modifier.size(12.dp),
              )
            } else {
              Text(
                text = when {
                  state.isAnalyzing -> "ANLZ"
                  state.isLoading -> "LOAD"
                  state.stemsMlReady -> "ML"
                  else -> "STM"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.6.sp),
                color =
                  when {
                    state.stemsMlReady -> ConsoleBackground
                    state.isLoaded -> accentColor
                    else -> TextMuted.copy(alpha = 0.5f)
                  },
                maxLines = 1,
              )
            }
          }
        }

        // Maximized full-art turntable platter OR Stage 7 Part 1 muted synced video preview
        Box(
          modifier =
            Modifier.weight(1f)
              .fillMaxHeight()
              .graphicsLayer {
                rotationX = if (state.showVideoOnDeck) 0f else tiltX
                scaleX = if (state.showVideoOnDeck) 1f else tiltScale
                scaleY = if (state.showVideoOnDeck) 1f else tiltScale
                cameraDistance = 12f * density
              },
          contentAlignment = Alignment.Center,
        ) {
          if (state.showVideoOnDeck && state.videoUri != null) {
            DeckVideoSurface(
              deck = state,
              accentColor = accentColor,
              deckTag = deckTag,
              onSyncTelemetry = onVideoSyncTelemetry,
              onPickVideo = onPickVideo,
              onSwitchToDisc = onToggleVideoView,
              modifier = Modifier.fillMaxHeight(0.98f),
            )
          } else {
            TurntablePlatter(
              state = state,
              accentColor = accentColor,
              onScratchStart = onScratchStart,
              onScratchRotateDegrees = onScratchRotateDegrees,
              onScratchEnd = onScratchEnd,
              onScratchStartTimed = onScratchStartTimed,
              onScratchVelocity = onScratchVelocity,
              onScratchEndTimed = onScratchEndTimed,
              onOuterRingNudge = onOuterRingNudge,
              testTag = "${deckTag}_platter",
              modifier = Modifier.fillMaxHeight(0.99f),
            )
          }
        }

        // Long Tempo Fader + Pitch Bend (+/-) + double-tap reset readout
        Column(
          modifier = Modifier.fillMaxHeight().width(44.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.SpaceBetween,
        ) {
          PitchBendButton(
            symbol = "+",
            active = state.pitchBendDelta > 0.001f,
            enabled = state.isLoaded,
            accentColor = accentColor,
            testTag = "${deckTag}_pitch_bend_plus",
            onPressChange = { pressed -> onPitchBend(if (pressed) 0.04f else 0f) },
          )
          VerticalFader(
            value = state.pitchRate,
            valueRange = 0.5f..2.0f,
            onValueChange = onPitchChange,
            defaultValue = 1.0f,
            accentColor = accentColor,
            invert = false,
            tickCount = 11,
            testTag = "${deckTag}_pitch_slider",
            modifier = Modifier.weight(1f).width(42.dp),
          )
          PitchBendButton(
            symbol = "−",
            active = state.pitchBendDelta < -0.001f,
            enabled = state.isLoaded,
            accentColor = accentColor,
            testTag = "${deckTag}_pitch_bend_minus",
            onPressChange = { pressed -> onPitchBend(if (pressed) -0.04f else 0f) },
          )
          val pct = (state.pitchRate - 1f) * 100f
          Box(
            modifier =
              Modifier.clip(RoundedCornerShape(3.dp))
                .background(Color(0xFF0A0D12))
                .border(0.6.dp, if (abs(pct) < 0.05f) HairlineSubtle else accentColor.copy(alpha = 0.6f), RoundedCornerShape(3.dp))
                .pointerInput(Unit) {
                  detectTapGestures(onDoubleTap = { onPitchChange(1.0f) })
                }
                .padding(horizontal = 3.dp, vertical = 1.5.dp),
          ) {
            Text(
              text = String.format(Locale.US, "%s%.1f%%", if (pct >= 0f) "+" else "", pct),
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.8.sp),
              color = if (abs(pct) < 0.05f) TextSecondary else accentColor,
              maxLines = 1,
            )
          }
        }
      }

      // Stage 3 Scratch Action Bar: Backspin, Brake, and BPM-synced Baby/Chirp/Transformer
      Row(
        modifier = Modifier.fillMaxWidth().height(scratchBarHeight),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val bpmKnown = state.bpm != null
        SmallPad(
          text = "BS",
          active = state.scratchActionMode == NativeAudioEngine.SCRATCH_BACKSPIN,
          activeColor = Color(0xFFFF8C1A),
          enabled = state.isLoaded,
          onClick = onTriggerBackspin,
          modifier = Modifier.weight(1f).fillMaxHeight().testTag("${deckTag}_backspin_button"),
        )
        SmallPad(
          text = "BRK",
          active = state.scratchActionMode == NativeAudioEngine.SCRATCH_BRAKE,
          activeColor = CueRed,
          enabled = state.isLoaded,
          onClick = onTriggerBrake,
          modifier = Modifier.weight(1f).fillMaxHeight().testTag("${deckTag}_brake_button"),
        )
        SmallPad(
          text = "BABY",
          active = state.scratchActionMode == NativeAudioEngine.SCRATCH_BABY,
          activeColor = accentColor,
          enabled = state.isLoaded && bpmKnown,
          onClick = { onToggleScratchPattern(NativeAudioEngine.SCRATCH_BABY) },
          modifier = Modifier.weight(1f).fillMaxHeight().testTag("${deckTag}_scratch_baby"),
        )
        SmallPad(
          text = "CHRP",
          active = state.scratchActionMode == NativeAudioEngine.SCRATCH_CHIRP,
          activeColor = accentColor,
          enabled = state.isLoaded && bpmKnown,
          onClick = { onToggleScratchPattern(NativeAudioEngine.SCRATCH_CHIRP) },
          modifier = Modifier.weight(1f).fillMaxHeight().testTag("${deckTag}_scratch_chirp"),
        )
        SmallPad(
          text = "TRNS",
          active = state.scratchActionMode == NativeAudioEngine.SCRATCH_TRANSFORMER,
          activeColor = accentColor,
          enabled = state.isLoaded && bpmKnown,
          onClick = { onToggleScratchPattern(NativeAudioEngine.SCRATCH_TRANSFORMER) },
          modifier = Modifier.weight(1f).fillMaxHeight().testTag("${deckTag}_scratch_transformer"),
        )
        SmallPad(
          text = if (state.videoUri != null && state.showVideoOnDeck) "DISC" else "VID",
          active = state.videoUri != null,
          activeColor = MeterGreen,
          enabled = true,
          onClick = { if (state.videoUri == null) onPickVideo() else onToggleVideoView() },
          modifier = Modifier.weight(1f).fillMaxHeight().testTag("${deckTag}_video_button"),
        )
      }

      // Bottom performance deck strip: [Transport] | [Hot Cue 1-4 / IN OUT << >>] | [Loops 1/8..16] | [Stems V/D/B/M]
      Row(
        modifier = Modifier.fillMaxWidth().height(bottomStripHeight),
        horizontalArrangement = Arrangement.spacedBy(3.5.dp),
        verticalAlignment = Alignment.Bottom,
      ) {
        // Transport cluster: SYNC + CUE + PLAY/PAUSE
        Column(
          modifier = Modifier.width(78.dp).fillMaxHeight(),
          verticalArrangement = Arrangement.spacedBy(2.5.dp),
        ) {
          Surface(
            onClick = onSyncClick,
            enabled = canSync,
            shape = RoundedCornerShape(4.dp),
            color =
              when {
                state.isSynced -> accentColor
                canSync -> accentContainer
                else -> ControlWell
              },
            border =
              BorderStroke(
                if (state.isSynced) 1.2.dp else 0.8.dp,
                when {
                  state.isSynced -> accentColor
                  canSync -> accentColor.copy(alpha = 0.7f)
                  else -> HairlineSubtle
                },
              ),
            modifier = Modifier.fillMaxWidth().weight(0.62f).testTag("${deckTag}_sync_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = "SYNC",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, letterSpacing = 0.5.sp),
                color =
                  when {
                    state.isSynced -> ConsoleBackground
                    canSync -> accentColor
                    else -> TextMuted
                  },
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth().weight(1.18f),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            HardwareRingButton(
              ringColor = Color(0xFFFF8C1A),
              active = state.isLoaded && !state.isPlaying,
              enabled = state.isLoaded,
              onClick = onCueClick,
              testTag = "${deckTag}_cue_button",
              modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
              Text(
                text = "CUE",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.6.sp, letterSpacing = 0.2.sp),
                color = if (state.isLoaded) Color.White else TextSecondary,
                maxLines = 1,
              )
            }

            HardwareRingButton(
              ringColor = if (state.isPlaying) MeterGreen else accentColor,
              active = state.isPlaying,
              enabled = state.isLoaded,
              onClick = onPlayPauseClick,
              testTag = "${deckTag}_play_pause_button",
              modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
              Icon(
                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                tint =
                  when {
                    !state.isLoaded -> TextSecondary
                    state.isPlaying -> MeterGreen
                    else -> Color.White
                  },
                modifier = Modifier.size(19.dp),
              )
            }
          }
        }

        // Hot Cues (1-4) + Loop IN/OUT + Nudge << >>
        Column(
          modifier = Modifier.weight(1.06f).fillMaxHeight(),
          verticalArrangement = Arrangement.spacedBy(2.5.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
          ) {
            for (slot in 1..4) {
              val cue = state.hotCueForSlot(slot)
              val isSet = cue != null
              val padColor = PAD_COLORS[slot - 1]
              val padModifier =
                if (state.isLoaded && isSet && state.slipEnabled) {
                  Modifier.pointerInput(slot, state.slipEnabled) {
                    awaitEachGesture {
                      awaitFirstDown(requireUnconsumed = false)
                      onHotCuePressSlip(slot)
                      waitForUpOrCancellation()
                      onHotCueReleaseSlip()
                    }
                  }
                } else {
                  Modifier.combinedClickable(
                    enabled = state.isLoaded,
                    onClick = { onHotCueTap(slot) },
                    onLongClick = { onHotCueLongPress(slot) },
                  )
                }
              Box(
                modifier =
                  Modifier.weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                      Brush.verticalGradient(
                        if (isSet) listOf(padColor.copy(alpha = 0.36f), padColor.copy(alpha = 0.16f))
                        else listOf(Color(0xFF1A202A), Color(0xFF0D1117))
                      )
                    )
                    .border(
                      width = if (isSet) 1.2.dp else 0.9.dp,
                      color = if (isSet) padColor else padColor.copy(alpha = 0.55f),
                      shape = RoundedCornerShape(4.dp),
                    )
                    .then(padModifier)
                    .testTag("${deckTag}_hot_cue_$slot"),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = "$slot",
                  style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.5.sp),
                  color = if (isSet) Color.White else padColor.copy(alpha = 0.9f),
                )
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
          ) {
            SmallPad(
              text = "IN",
              active = state.loopInMs != null && !state.isLoopActive,
              activeColor = MeterYellow,
              enabled = state.isLoaded,
              onClick = onLoopIn,
              modifier = Modifier.weight(1f).fillMaxHeight().testTag("${deckTag}_loop_in"),
            )
            SmallPad(
              text = if (state.isLoopActive) "EXIT" else "OUT",
              active = state.isLoopActive,
              activeColor = MeterGreen,
              enabled = state.isLoaded && (state.loopInMs != null || state.isLoopActive),
              onClick = { if (state.isLoopActive) onExitLoop() else onLoopOut() },
              modifier = Modifier.weight(1f).fillMaxHeight().testTag("${deckTag}_loop_out"),
            )
            Surface(
              onClick = { onNudgeMs(-250.0) },
              enabled = state.isLoaded,
              shape = RoundedCornerShape(4.dp),
              color = ControlWell,
              border = BorderStroke(0.8.dp, HairlineBorder),
              modifier = Modifier.weight(0.85f).fillMaxHeight(),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.FastRewind, contentDescription = "Nudge back", tint = TextSecondary, modifier = Modifier.size(14.dp))
              }
            }
            Surface(
              onClick = { onNudgeMs(250.0) },
              enabled = state.isLoaded,
              shape = RoundedCornerShape(4.dp),
              color = ControlWell,
              border = BorderStroke(0.8.dp, HairlineBorder),
              modifier = Modifier.weight(0.85f).fillMaxHeight(),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.FastForward, contentDescription = "Nudge forward", tint = TextSecondary, modifier = Modifier.size(14.dp))
              }
            }
          }
        }

        // Auto-Loops: 1/8, 1/4, 1/2, 1  /  2, 4, 8, 16
        Column(
          modifier = Modifier.weight(1.12f).fillMaxHeight(),
          verticalArrangement = Arrangement.spacedBy(2.5.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            AUTO_LOOP_ROW_1.forEach { (beats, label) ->
              val active = state.isLoopActive && state.activeLoopBeats == beats
              SmallPad(
                text = label,
                active = active,
                activeColor = accentColor,
                enabled = state.isLoaded && state.bpm != null,
                onClick = { onAutoLoop(beats) },
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("${deckTag}_loop_$label"),
              )
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            AUTO_LOOP_ROW_2.forEach { (beats, label) ->
              val active = state.isLoopActive && state.activeLoopBeats == beats
              SmallPad(
                text = label,
                active = active,
                activeColor = accentColor,
                enabled = state.isLoaded && state.bpm != null,
                onClick = { onAutoLoop(beats) },
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("${deckTag}_loop_$label"),
              )
            }
          }
        }

        // Spacious 2x2 Stem isolation toggles (V / D / B / M)
        Column(
          modifier = Modifier.width(38.dp).fillMaxHeight(),
          verticalArrangement = Arrangement.spacedBy(2.5.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            StemPill("V", state.stemVocals, accentColor, { onToggleStem("vocals") }, Modifier.weight(1f).fillMaxHeight())
            StemPill("D", state.stemDrums, accentColor, { onToggleStem("drums") }, Modifier.weight(1f).fillMaxHeight())
          }
          Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            StemPill("B", state.stemBass, accentColor, { onToggleStem("bass") }, Modifier.weight(1f).fillMaxHeight())
            StemPill("M", state.stemMelody, accentColor, { onToggleStem("melody") }, Modifier.weight(1f).fillMaxHeight())
          }
        }
      }
    }
  }
}

@Composable
private fun RailTogglePill(
  active: Boolean,
  enabled: Boolean,
  accentColor: Color,
  testTag: String,
  onClick: () -> Unit,
  content: @Composable () -> Unit,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(5.dp),
    color =
      when {
        active -> accentColor
        enabled -> ControlWell
        else -> Color(0xFF0A0D12)
      },
    border =
      BorderStroke(
        0.8.dp,
        when {
          active -> accentColor
          enabled -> HairlineBorder
          else -> HairlineSubtle
        },
      ),
    modifier = Modifier.minimumInteractiveComponentSize().width(40.dp).height(26.dp).testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center) { content() }
  }
}

@Composable
private fun SmallPad(
  text: String,
  active: Boolean,
  activeColor: Color,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(4.dp),
    color = if (active) activeColor.copy(alpha = 0.26f) else ControlWell,
    border = BorderStroke(0.8.dp, if (active) activeColor else if (enabled) HairlineBorder else HairlineSubtle),
    modifier = modifier,
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.8.sp),
        color = when {
          active -> activeColor
          enabled -> TextPrimary
          else -> TextMuted.copy(alpha = 0.5f)
        },
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun StemPill(
  label: String,
  enabled: Boolean,
  accentColor: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(4.dp),
    color = if (enabled) accentColor.copy(alpha = 0.18f) else Color(0xFF0A0C10),
    border = BorderStroke(0.7.dp, if (enabled) accentColor.copy(alpha = 0.72f) else HairlineSubtle),
    modifier = modifier,
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.4.sp),
        color = if (enabled) accentColor else TextMuted.copy(alpha = 0.5f),
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun PitchBendButton(
  symbol: String,
  active: Boolean,
  enabled: Boolean,
  accentColor: Color,
  testTag: String,
  onPressChange: (Boolean) -> Unit,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.minimumInteractiveComponentSize()
        .width(38.dp)
        .height(24.dp)
        .clip(RoundedCornerShape(4.dp))
        .background(if (active) accentColor else ControlWell)
        .border(0.8.dp, if (active) accentColor else if (enabled) HairlineBorder else HairlineSubtle, RoundedCornerShape(4.dp))
        .pointerInput(enabled) {
          if (!enabled) return@pointerInput
          awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            onPressChange(true)
            waitForUpOrCancellation()
            onPressChange(false)
          }
        }
        .testTag(testTag),
  ) {
    Text(
      text = symbol,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, lineHeight = 12.sp),
      color = if (active) ConsoleBackground else if (enabled) accentColor else TextMuted,
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeckLcdStrip(
  state: DeckUiState,
  accentColor: Color,
  deckTag: String,
  stripHeight: androidx.compose.ui.unit.Dp,
  onSeekFraction: (Float) -> Unit,
  onLoadClick: () -> Unit,
  onEditBpmClick: () -> Unit,
) {
  val curSecs = state.positionSeconds.toInt().coerceAtLeast(0)
  val durSecs = state.durationSeconds.toInt().coerceAtLeast(0)
  val timeText =
    if (state.isLoaded) {
      String.format(Locale.US, "%02d:%02d/%02d:%02d", curSecs / 60, curSecs % 60, durSecs / 60, durSecs % 60)
    } else {
      "--:--/--:--"
    }
  val bpmText = state.effectiveBpm?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
  val curSeek = rememberUpdatedState(onSeekFraction)

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .height(stripHeight)
        .clip(RoundedCornerShape(5.dp))
        .background(
          Brush.verticalGradient(
            listOf(Color(0xFF0A1018), Color(0xFF06090E), Color(0xFF0C121B))
          )
        )
        .border(0.8.dp, if (state.isLoaded) accentColor.copy(alpha = 0.50f) else HairlineSubtle, RoundedCornerShape(5.dp))
        .padding(horizontal = 6.dp, vertical = 2.dp),
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Text(
        text = state.trackName ?: "TAP ${state.label} TO LOAD TRACK",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.8.sp, lineHeight = 10.sp),
        color = if (state.isLoaded) TextPrimary else TextMuted,
        maxLines = 1,
        modifier =
          Modifier.weight(1f)
            .basicMarquee(iterations = Int.MAX_VALUE)
            .pointerInput(state.isLoaded) {
              if (!state.isLoaded) {
                detectTapGestures(onTap = { onLoadClick() })
              }
            },
      )
      Text(
        text = timeText,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.6.sp, lineHeight = 8.6.sp),
        color = TextSecondary,
        maxLines = 1,
      )
      Box(
        modifier =
          Modifier.clip(RoundedCornerShape(3.dp))
            .background(if (state.isLoaded) accentColor.copy(alpha = 0.14f) else Color.Transparent)
            .border(0.6.dp, if (state.isLoaded) accentColor.copy(alpha = 0.55f) else HairlineSubtle, RoundedCornerShape(3.dp))
            .clickable(enabled = state.isLoaded, onClick = onEditBpmClick)
            .padding(horizontal = 5.dp, vertical = 1.dp)
            .testTag("${deckTag}_bpm_edit_button"),
      ) {
        Text(
          text = "BPM:$bpmText",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.4.sp, lineHeight = 8.5.sp),
          color = accentColor,
          maxLines = 1,
        )
      }
      if (state.musicalKey != null) {
        Box(
          modifier =
            Modifier.clip(RoundedCornerShape(2.dp))
              .background(accentColor.copy(alpha = 0.18f))
              .border(0.5.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(2.dp))
              .padding(horizontal = 3.dp, vertical = 0.5.dp),
        ) {
          Text(
            text = state.musicalKey,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.8.sp, lineHeight = 8.sp),
            color = accentColor,
            maxLines = 1,
          )
        }
      }
      if (state.touchToSoundMs != null && (state.isScratching || state.scratchActionMode != NativeAudioEngine.SCRATCH_NONE)) {
        Box(
          modifier =
            Modifier.clip(RoundedCornerShape(2.dp))
              .background(MeterGreen.copy(alpha = 0.18f))
              .border(0.5.dp, MeterGreen.copy(alpha = 0.65f), RoundedCornerShape(2.dp))
              .padding(horizontal = 3.dp, vertical = 0.5.dp)
              .testTag("${deckTag}_touch_latency_badge"),
        ) {
          Text(
            text = String.format(Locale.US, "%.1fms", state.touchToSoundMs),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.4.sp, lineHeight = 7.6.sp),
            color = MeterGreen,
            maxLines = 1,
          )
        }
      }
    }

    // Whole-song overview strip: tap or drag to scrub, with intro/outro tint, loop span, and hot cue markers
    Canvas(
      modifier =
        Modifier.fillMaxWidth()
          .height(if (stripHeight > 36.dp) 16.dp else 14.dp)
          .pointerInput(state.isLoaded) {
            if (!state.isLoaded) return@pointerInput
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              down.consume()
              val w = size.width.coerceAtLeast(1).toFloat()
              curSeek.value((down.position.x / w).coerceIn(0f, 1f))
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                  change.consume()
                  break
                }
                change.consume()
                curSeek.value((change.position.x / w).coerceIn(0f, 1f))
              }
            }
          }
          .testTag("${deckTag}_overview_strip"),
    ) {
      val durMs = (state.durationSeconds * 1000f).coerceAtLeast(1f)
      val peaks = state.waveformPeaks
      val barCount = if (peaks.isNotEmpty()) minOf(peaks.size, 96) else 96
      val stepX = size.width / barCount.toFloat()
      val barW = (stepX * 0.68f).coerceAtLeast(1f)
      val midY = size.height * 0.55f
      val playX = state.progressFraction.coerceIn(0f, 1f) * size.width

      // Intro / outro zone guides when analyzed
      if (state.isLoaded) {
        state.introEndMs?.takeIf { it > 0L }?.let { introEnd ->
          val ix = (introEnd / durMs).coerceIn(0f, 1f) * size.width
          drawRect(color = CueCyan.copy(alpha = 0.10f), topLeft = Offset.Zero, size = Size(ix, size.height))
        }
        state.outroStartMs?.takeIf { it > 0L }?.let { outroStart ->
          val ox = (outroStart / durMs).coerceIn(0f, 1f) * size.width
          drawRect(color = CueRed.copy(alpha = 0.10f), topLeft = Offset(ox, 0f), size = Size((size.width - ox).coerceAtLeast(0f), size.height))
        }
      }

      // Active loop region shading
      if (state.isLoaded && state.loopInMs != null && state.loopOutMs != null && state.loopOutMs > state.loopInMs) {
        val lx0 = (state.loopInMs / durMs).coerceIn(0f, 1f) * size.width
        val lx1 = (state.loopOutMs / durMs).coerceIn(0f, 1f) * size.width
        drawRect(
          color = MeterGreen.copy(alpha = if (state.isLoopActive) 0.28f else 0.14f),
          topLeft = Offset(lx0, 0f),
          size = Size((lx1 - lx0).coerceAtLeast(2f), size.height),
        )
      }

      for (i in 0 until barCount) {
        val amp =
          if (peaks.isNotEmpty()) {
            val idx = ((i.toFloat() / barCount) * peaks.size).toInt().coerceIn(0, peaks.lastIndex)
            peaks[idx].coerceIn(0.12f, 1f)
          } else {
            0.14f
          }
        val h = amp * size.height * 0.78f
        val x = i * stepX
        val played = x <= playX
        drawRoundRect(
          color =
            when {
              !state.isLoaded -> Color.White.copy(alpha = 0.08f)
              played -> accentColor
              else -> Color.White.copy(alpha = 0.34f)
            },
          topLeft = Offset(x, midY - h * 0.5f),
          size = Size(barW, h.coerceAtLeast(1.dp.toPx())),
          cornerRadius = CornerRadius(1f, 1f),
        )
      }

      // Hot cue vertical ticks + top triangle flags
      if (state.isLoaded) {
        state.hotCues.forEach { cue ->
          val frac = (cue.positionMs / durMs).coerceIn(0f, 1f)
          val cx = frac * size.width
          val cColor = PAD_COLORS.getOrElse(cue.slotIndex - 1) { accentColor }
          drawLine(
            color = cColor,
            start = Offset(cx, 0f),
            end = Offset(cx, size.height),
            strokeWidth = 1.4.dp.toPx(),
          )
          val tri = Path().apply {
            moveTo(cx - 2.6.dp.toPx(), 0f)
            lineTo(cx + 2.6.dp.toPx(), 0f)
            lineTo(cx, 3.6.dp.toPx())
            close()
          }
          drawPath(tri, color = cColor)
        }

        // Playhead cursor
        drawLine(
          color = Color.White,
          start = Offset(playX, 0f),
          end = Offset(playX, size.height),
          strokeWidth = 1.4.dp.toPx(),
        )
      }
    }
  }
}

@Composable
private fun HardwareRingButton(
  ringColor: Color,
  active: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  var isPressed by remember { mutableStateOf(false) }
  val curOnClick = rememberUpdatedState(onClick)
  val pressScale by animateFloatAsState(
    targetValue = if (isPressed) 0.90f else 1f,
    animationSpec = spring(dampingRatio = 0.56f, stiffness = 950f),
    label = "ring_btn_scale",
  )

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .graphicsLayer {
          scaleX = pressScale
          scaleY = pressScale
        }
        .clip(CircleShape)
        .pointerInput(enabled) {
          if (!enabled) return@pointerInput
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            isPressed = true
            curOnClick.value()
            try {
              waitForUpOrCancellation()
            } finally {
              isPressed = false
            }
          }
        }
        .testTag(testTag),
  ) {
    Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
      val radius = minOf(size.width, size.height) * 0.48f
      val c = center
      val effectiveRing = if (enabled) ringColor else Color.White.copy(alpha = 0.14f)

      if (enabled && active) {
        drawCircle(
          brush = Brush.radialGradient(listOf(effectiveRing.copy(alpha = 0.55f), Color.Transparent), c, radius * 1.18f),
          radius = radius * 1.18f,
          center = c,
        )
      }

      drawCircle(color = Color(0xFF0A0D12), radius = radius, center = c)
      drawCircle(
        color = if (active) effectiveRing else effectiveRing.copy(alpha = if (enabled) 0.85f else 0.35f),
        radius = radius * 0.90f,
        center = c,
        style = Stroke(width = if (active) 2.6.dp.toPx() else 2.0.dp.toPx()),
      )
      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              if (active) listOf(Color(0xFF566277), Color(0xFF2B3444), Color(0xFF151B24))
              else listOf(Color(0xFF434E60), Color(0xFF232B38), Color(0xFF12171F)),
            center = Offset(c.x - radius * 0.24f, c.y - radius * 0.28f),
            radius = radius * 1.3f,
          ),
        radius = radius * 0.76f,
        center = c,
      )
      drawCircle(
        brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), Color.Transparent)),
        radius = radius * 0.75f,
        center = c,
        style = Stroke(width = 0.8.dp.toPx()),
      )
    }
    content()
  }
}
