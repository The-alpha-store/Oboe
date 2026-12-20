package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
        .padding(horizontal = 8.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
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
        Text(
          text = "+",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
          color = TextMuted,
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
        Text(
          text = "-",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
          color = TextMuted,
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
        modifier = Modifier.width(56.dp).fillMaxHeight(),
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

        Surface(
          onClick = onCueClick,
          enabled = state.isLoaded,
          shape = RoundedCornerShape(6.dp),
          color = DeckSurfaceRaised,
          border = BorderStroke(0.8.dp, if (state.isLoaded) HairlineBorder else HairlineSubtle),
          modifier = Modifier.fillMaxWidth().weight(1f).testTag("${deckTag}_cue_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = "CUE",
              style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.5.sp),
              color = if (state.isLoaded) TextPrimary else TextMuted,
            )
          }
        }

        Surface(
          onClick = onPlayPauseClick,
          enabled = state.isLoaded,
          shape = RoundedCornerShape(6.dp),
          color = if (state.isPlaying) accentColor else ControlWell,
          border = BorderStroke(1.dp, if (state.isLoaded) accentColor else HairlineSubtle),
          modifier = Modifier.fillMaxWidth().weight(1.05f).testTag("${deckTag}_play_pause_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
              contentDescription = if (state.isPlaying) "Pause" else "Play",
              tint =
                when {
                  !state.isLoaded -> TextMuted
                  state.isPlaying -> ConsoleBackground
                  else -> accentColor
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
