package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.DeckUiState
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.CueBlue
import com.example.ui.theme.CueCyan
import com.example.ui.theme.CuePurple
import com.example.ui.theme.CueRed
import com.example.ui.theme.DeckSurfaceRaised
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.MeterYellow
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

private val PAD_COLORS = listOf(CueCyan, CueBlue, CueRed, CuePurple)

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
  onAutoLoop: (Int) -> Unit,
  onExitLoop: () -> Unit,
  onToggleStem: (String) -> Unit,
  onToggleSlip: () -> Unit = {},
  onHotCuePressSlip: (Int) -> Unit = {},
  onHotCueReleaseSlip: () -> Unit = {},
  onToggleHeadphoneCue: () -> Unit = {},
  onSplitStems: () -> Unit = {},
  onPitchBend: (Float) -> Unit = {},
  onSeekFraction: (Float) -> Unit = {},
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

  Column(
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
        .padding(horizontal = 8.dp, vertical = 5.dp),
    verticalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    // Backlit recessed Deck LCD Display Strip (title, timecode, BPM/Key, tappable overview waveform)
    DeckLcdStrip(
      state = state,
      accentColor = accentColor,
      onSeekFraction = onSeekFraction,
      onLoadClick = onLoadClick,
    )

    // Upper section: Badge + Turntable Platter (with 3D perspective tilt) + Vertical Pitch fader
    Row(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Deck badge & quick load tap with subtle ambient glow ring.
      Column(
        modifier = Modifier.fillMaxHeight().width(38.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier.size(36.dp)
              .background(
                brush = Brush.radialGradient(listOf(accentColor.copy(alpha = 0.34f), Color.Transparent)),
                shape = CircleShape,
              ),
        ) {
          Surface(
            onClick = onLoadClick,
            shape = CircleShape,
            color = accentContainer,
            border = BorderStroke(1.5.dp, accentColor),
            modifier = Modifier.size(31.dp).testTag("${deckTag}_load_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = state.label,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                color = accentColor,
              )
            }
          }
        }

        // Compact Slip Mode toggle pill right below deck badge.
        Surface(
          onClick = onToggleSlip,
          shape = RoundedCornerShape(4.dp),
          color = if (state.slipEnabled) accentColor else ControlWell,
          border =
            BorderStroke(
              0.8.dp,
              if (state.slipEnabled) accentColor else HairlineSubtle,
            ),
          modifier = Modifier.width(34.dp).height(18.dp).testTag("${deckTag}_slip_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = "SLIP",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp, letterSpacing = 0.2.sp),
              color = if (state.slipEnabled) ConsoleBackground else TextMuted,
              maxLines = 1,
            )
          }
        }

        // Headphone pre-cue (PFL) toggle for split-audio monitoring.
        Surface(
          onClick = onToggleHeadphoneCue,
          shape = RoundedCornerShape(4.dp),
          color = if (state.headphoneCue) accentColor.copy(alpha = 0.9f) else ControlWell,
          border =
            BorderStroke(
              0.8.dp,
              if (state.headphoneCue) accentColor else HairlineSubtle,
            ),
          modifier = Modifier.width(34.dp).height(20.dp).testTag("${deckTag}_pfl_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Filled.Headphones,
              contentDescription = "Headphone cue",
              tint = if (state.headphoneCue) ConsoleBackground else TextSecondary,
              modifier = Modifier.size(12.dp),
            )
          }
        }

        // Compact deck status label
        if (state.isAnalyzing) {
          Text(
            text = "ANLZ",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp),
            color = accentColor,
          )
        } else if (state.isLoading) {
          Text(
            text = "LOAD",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp),
            color = accentColor,
          )
        } else if (state.slipDiverged) {
          Text(
            text = "GHOST",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.sp),
            color = accentColor,
          )
        }
      }

      // Main procedural grooved vinyl platter with optional 3D tilt
      Box(
        modifier =
          Modifier.weight(1f)
            .fillMaxHeight()
            .padding(horizontal = 2.dp)
            .graphicsLayer {
              rotationX = tiltX
              scaleX = tiltScale
              scaleY = tiltScale
              cameraDistance = 12f * density
            },
        contentAlignment = Alignment.Center,
      ) {
        TurntablePlatter(
          state = state,
          accentColor = accentColor,
          onScratchStart = onScratchStart,
          onScratchRotateDegrees = onScratchRotateDegrees,
          onScratchEnd = onScratchEnd,
          testTag = "${deckTag}_platter",
          modifier = Modifier.fillMaxHeight(0.96f),
        )
      }

      // Side vertical Pitch slider with live +/- % readout
      Column(
        modifier = Modifier.fillMaxHeight().width(42.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "PITCH",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
          color = TextMuted,
        )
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
          tickCount = 9,
          testTag = "${deckTag}_pitch_slider",
          modifier = Modifier.weight(1f).width(32.dp),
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
              .border(0.6.dp, if (kotlin.math.abs(pct) < 0.05f) HairlineSubtle else accentColor.copy(alpha = 0.6f), RoundedCornerShape(3.dp))
              .padding(horizontal = 3.dp, vertical = 1.dp),
        ) {
          Text(
            text = String.format(Locale.US, "%s%.1f%%", if (pct >= 0f) "+" else "", pct),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.8.sp),
            color = if (kotlin.math.abs(pct) < 0.05f) TextSecondary else accentColor,
            maxLines = 1,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(5.dp))

    // Bottom performance pad bank: [SYNC/CUE/PLAY] | [HOT CUE 1-4 + IN/OUT/<< >>] | [LOOP 1-8 + STEMS]
    Row(
      modifier = Modifier.fillMaxWidth().height(74.dp),
      horizontalArrangement = Arrangement.spacedBy(5.dp),
      verticalAlignment = Alignment.Bottom,
    ) {
      // Transport cluster: SYNC, CUE, PLAY/PAUSE
      Column(
        modifier = Modifier.width(74.dp).fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Surface(
          onClick = onSyncClick,
          enabled = canSync,
          shape = RoundedCornerShape(5.dp),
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
          modifier = Modifier.fillMaxWidth().height(18.dp).testTag("${deckTag}_sync_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = "SYNC",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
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
          modifier = Modifier.fillMaxWidth().weight(1f),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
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
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.8.sp, letterSpacing = 0.2.sp),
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
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      // Hot Cues (1-4) + Loop IN/OUT + Beat Nudge << >>
      Column(
        modifier = Modifier.weight(1.15f).fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Text(
          text = "HOT CUE",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp, lineHeight = 8.sp),
          color = TextMuted,
          modifier = Modifier.padding(start = 2.dp),
        )
        Row(
          modifier = Modifier.fillMaxWidth().weight(1f),
          horizontalArrangement = Arrangement.spacedBy(3.dp),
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
                  .clip(RoundedCornerShape(5.dp))
                  .background(
                    Brush.verticalGradient(
                      if (isSet) {
                        listOf(padColor.copy(alpha = 0.34f), padColor.copy(alpha = 0.16f))
                      } else {
                        listOf(Color(0xFF1A202A), Color(0xFF0D1117))
                      }
                    )
                  )
                  .border(
                    width = if (isSet) 1.3.dp else 1.dp,
                    color = if (isSet) padColor else padColor.copy(alpha = 0.58f),
                    shape = RoundedCornerShape(5.dp),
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
          modifier = Modifier.fillMaxWidth().weight(0.9f),
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          SmallPad(
            text = "IN",
            active = state.loopInMs != null && !state.isLoopActive,
            activeColor = MeterYellow,
            enabled = state.isLoaded,
            onClick = onLoopIn,
            modifier = Modifier.weight(1f).fillMaxHeight(),
          )
          SmallPad(
            text = if (state.isLoopActive) "EXIT" else "OUT",
            active = state.isLoopActive,
            activeColor = MeterGreen,
            enabled = state.isLoaded && (state.loopInMs != null || state.isLoopActive),
            onClick = { if (state.isLoopActive) onExitLoop() else onLoopOut() },
            modifier = Modifier.weight(1f).fillMaxHeight(),
          )
          Surface(
            onClick = { onNudgeMs(-250.0) },
            enabled = state.isLoaded,
            shape = RoundedCornerShape(5.dp),
            color = ControlWell,
            border = BorderStroke(0.8.dp, HairlineBorder),
            modifier = Modifier.weight(0.9f).fillMaxHeight(),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.Filled.FastRewind, contentDescription = "Nudge back", tint = TextSecondary, modifier = Modifier.size(13.dp))
            }
          }
          Surface(
            onClick = { onNudgeMs(250.0) },
            enabled = state.isLoaded,
            shape = RoundedCornerShape(5.dp),
            color = ControlWell,
            border = BorderStroke(0.8.dp, HairlineBorder),
            modifier = Modifier.weight(0.9f).fillMaxHeight(),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.Filled.FastForward, contentDescription = "Nudge forward", tint = TextSecondary, modifier = Modifier.size(13.dp))
            }
          }
        }
      }

      // Auto-Loops (1, 2, 4, 8) + Stems toggle pills (Vocals, Drums, Bass, Melody)
      Column(
        modifier = Modifier.weight(1.1f).fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "LOOP",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp, lineHeight = 8.sp),
            color = TextMuted,
          )
          Surface(
            onClick = onSplitStems,
            enabled = state.isLoaded && !state.isSplittingStems,
            shape = RoundedCornerShape(3.dp),
            color = if (state.stemsMlReady) accentColor.copy(alpha = 0.22f) else ControlWell,
            border =
              BorderStroke(
                0.6.dp,
                if (state.stemsMlReady || state.isSplittingStems) accentColor else HairlineSubtle,
              ),
            modifier = Modifier.height(12.dp).testTag("${deckTag}_stems_split_button"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              if (state.isSplittingStems) {
                CircularProgressIndicator(
                  progress = { state.stemSplitProgress.coerceIn(0.05f, 1f) },
                  color = accentColor,
                  strokeWidth = 1.2.dp,
                  modifier = Modifier.size(8.dp),
                )
              }
              Text(
                text = if (state.stemsMlReady) "ML STEMS" else "STEMS",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 5.5.sp, lineHeight = 7.sp),
                color = if (state.isLoaded) accentColor else TextMuted.copy(alpha = 0.5f),
                maxLines = 1,
              )
            }
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth().weight(1f),
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          for (beats in listOf(1, 2, 4, 8)) {
            val active = state.isLoopActive && state.activeLoopBeats == beats
            SmallPad(
              text = "$beats",
              active = active,
              activeColor = accentColor,
              enabled = state.isLoaded && state.bpm != null,
              onClick = { onAutoLoop(beats) },
              modifier = Modifier.weight(1f).fillMaxHeight(),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth().weight(0.9f),
          horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        ) {
          StemPill("Vocals", state.stemVocals, accentColor, { onToggleStem("vocals") }, Modifier.weight(1f).fillMaxHeight())
          StemPill("Drums", state.stemDrums, accentColor, { onToggleStem("drums") }, Modifier.weight(1f).fillMaxHeight())
          StemPill("Bass", state.stemBass, accentColor, { onToggleStem("bass") }, Modifier.weight(1f).fillMaxHeight())
          StemPill("Melody", state.stemMelody, accentColor, { onToggleStem("melody") }, Modifier.weight(1f).fillMaxHeight())
        }
      }
    }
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
    shape = RoundedCornerShape(5.dp),
    color = if (active) activeColor.copy(alpha = 0.24f) else ControlWell,
    border = BorderStroke(0.8.dp, if (active) activeColor else if (enabled) HairlineBorder else HairlineSubtle),
    modifier = modifier,
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
        color = when {
          active -> activeColor
          enabled -> TextPrimary
          else -> TextMuted.copy(alpha = 0.55f)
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
    shape = RoundedCornerShape(5.dp),
    color = if (enabled) accentColor.copy(alpha = 0.16f) else Color(0xFF0A0C10),
    border = BorderStroke(0.8.dp, if (enabled) accentColor.copy(alpha = 0.72f) else HairlineSubtle),
    modifier = modifier,
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 1.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.5.sp, letterSpacing = 0.sp),
        color = if (enabled) accentColor else TextMuted.copy(alpha = 0.55f),
        maxLines = 1,
        overflow = TextOverflow.Clip,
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
      Modifier.width(28.dp)
        .height(16.dp)
        .clip(RoundedCornerShape(3.dp))
        .background(if (active) accentColor else ControlWell)
        .border(0.7.dp, if (active) accentColor else if (enabled) HairlineBorder else HairlineSubtle, RoundedCornerShape(3.dp))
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
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 10.sp),
      color = if (active) ConsoleBackground else if (enabled) accentColor else TextMuted,
    )
  }
}

@Composable
private fun DeckLcdStrip(
  state: DeckUiState,
  accentColor: Color,
  onSeekFraction: (Float) -> Unit,
  onLoadClick: () -> Unit,
) {
  val curSecs = state.positionSeconds.toInt().coerceAtLeast(0)
  val durSecs = state.durationSeconds.toInt().coerceAtLeast(0)
  val timeText =
    if (state.isLoaded) {
      String.format(Locale.US, "%02d:%02d/%02d:%02d", curSecs / 60, curSecs % 60, durSecs / 60, durSecs % 60)
    } else {
      "--:--/--:--"
    }
  val bpmText = state.effectiveBpm?.let { String.format(Locale.US, "%.1f", it) } ?: "--.-"

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .height(27.dp)
        .clip(RoundedCornerShape(5.dp))
        .background(
          Brush.verticalGradient(
            listOf(Color(0xFF0A1018), Color(0xFF06090E), Color(0xFF0C121B))
          )
        )
        .border(0.8.dp, if (state.isLoaded) accentColor.copy(alpha = 0.48f) else HairlineSubtle, RoundedCornerShape(5.dp))
        .padding(horizontal = 6.dp, vertical = 2.dp),
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = state.trackName ?: "TAP ${state.label} TO LOAD TRACK",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, lineHeight = 8.sp),
        color = if (state.isLoaded) TextPrimary else TextMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
          Modifier.weight(1f)
            .pointerInput(state.isLoaded) {
              if (!state.isLoaded) {
                detectTapGestures(onTap = { onLoadClick() })
              }
            },
      )
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = timeText,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.8.sp, lineHeight = 7.sp),
          color = TextSecondary,
          maxLines = 1,
        )
        Text(
          text = "BPM:$bpmText",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.8.sp, lineHeight = 7.sp),
          color = accentColor,
          maxLines = 1,
        )
        if (state.musicalKey != null) {
          Box(
            modifier =
              Modifier.clip(RoundedCornerShape(2.dp))
                .background(accentColor.copy(alpha = 0.18f))
                .border(0.5.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(2.dp))
                .padding(horizontal = 2.5.dp),
          ) {
            Text(
              text = state.musicalKey,
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.sp, lineHeight = 7.sp),
              color = accentColor,
              maxLines = 1,
            )
          }
        }
      }
    }

    // Interactive mini overview waveform scrubber right inside the deck LCD.
    Canvas(
      modifier =
        Modifier.fillMaxWidth()
          .height(9.dp)
          .pointerInput(state.isLoaded) {
            if (!state.isLoaded) return@pointerInput
            detectTapGestures { offset ->
              onSeekFraction((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f))
            }
          },
    ) {
      val peaks = state.waveformPeaks
      val barCount = if (peaks.isNotEmpty()) minOf(peaks.size, 72) else 72
      val stepX = size.width / barCount.toFloat()
      val barW = (stepX * 0.66f).coerceAtLeast(1f)
      val midY = size.height * 0.5f
      val playX = state.progressFraction.coerceIn(0f, 1f) * size.width

      for (i in 0 until barCount) {
        val amp =
          if (peaks.isNotEmpty()) {
            val idx = ((i.toFloat() / barCount) * peaks.size).toInt().coerceIn(0, peaks.lastIndex)
            peaks[idx].coerceIn(0.12f, 1f)
          } else {
            0.14f
          }
        val h = amp * size.height * 0.88f
        val x = i * stepX
        val played = x <= playX
        drawRoundRect(
          color =
            when {
              !state.isLoaded -> Color.White.copy(alpha = 0.08f)
              played -> accentColor
              else -> Color.White.copy(alpha = 0.32f)
            },
          topLeft = Offset(x, midY - h * 0.5f),
          size = Size(barW, h.coerceAtLeast(1.dp.toPx())),
          cornerRadius = CornerRadius(1f, 1f),
        )
      }

      if (state.isLoaded) {
        drawLine(
          color = Color.White,
          start = Offset(playX, 0f),
          end = Offset(playX, size.height),
          strokeWidth = 1.2.dp.toPx(),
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
            // Hardware CDJ feel: fire immediately on press down (0ms latency).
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

      // Ambient outer LED glow bloom
      if (enabled && active) {
        drawCircle(
          brush = Brush.radialGradient(listOf(effectiveRing.copy(alpha = 0.55f), Color.Transparent), c, radius * 1.18f),
          radius = radius * 1.18f,
          center = c,
        )
      }

      // Dark outer bezel well
      drawCircle(color = Color(0xFF0A0D12), radius = radius, center = c)

      // Illuminated tactile ring border
      drawCircle(
        color = if (active) effectiveRing else effectiveRing.copy(alpha = if (enabled) 0.85f else 0.35f),
        radius = radius * 0.90f,
        center = c,
        style = Stroke(width = if (active) 2.6.dp.toPx() else 2.0.dp.toPx()),
      )

      // Brushed machined metallic center disc (brighter silver sheen for high contrast)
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
