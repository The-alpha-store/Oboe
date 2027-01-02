package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.DeckUiState
import com.example.ui.EQ_10_BAND_LABELS
import com.example.ui.Eq10Preset
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Dual 10-band Graphic Equalizer overlay (31Hz – 16KHz, ±12dB per band)
 * backed by real-time C++ biquad filters inside each Deck.
 * - In 2D mode (`sideDrawer = false`): slides up from the bottom showing both Deck A & B side-by-side.
 * - In 3D mode (`sideDrawer = true`): slides out from the right side so the 3D controller stays visible.
 */
@Composable
fun GraphicEqOverlay(
  visible: Boolean,
  deckA: DeckUiState,
  deckB: DeckUiState,
  onSetEnabled: (Int, Boolean) -> Unit,
  onSetBand: (Int, Int, Float) -> Unit,
  onApplyPreset: (Int, Eq10Preset) -> Unit,
  onDismiss: () -> Unit,
  sideDrawer: Boolean = false,
  modifier: Modifier = Modifier,
) {
  BackHandler(enabled = visible) { onDismiss() }
  var selectedDeckTab by remember { mutableIntStateOf(0) }

  AnimatedVisibility(
    visible = visible,
    enter =
      fadeIn(tween(120)) +
        if (sideDrawer) {
          slideInHorizontally(
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 760f, visibilityThreshold = IntOffset(1, 0)),
          ) { it }
        } else {
          slideInVertically(
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 760f, visibilityThreshold = IntOffset(0, 1)),
          ) { it / 3 }
        },
    exit =
      fadeOut(tween(100)) +
        if (sideDrawer) {
          slideOutHorizontally(animationSpec = tween(140, easing = FastOutSlowInEasing)) { it }
        } else {
          slideOutVertically(animationSpec = tween(120, easing = FastOutSlowInEasing)) { it / 3 }
        },
    modifier = modifier,
  ) {
    if (sideDrawer) {
      val activeDeck = if (selectedDeckTab == 0) deckA else deckB
      val activeAccent = if (selectedDeckTab == 0) DeckACyan else DeckBAmber
      Column(
        modifier =
          Modifier.width(340.dp)
            .fillMaxHeight()
            .padding(top = 56.dp, bottom = 58.dp, end = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xEE0B0E14))
            .border(1.dp, activeAccent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("graphic_eq_side_drawer"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        // Side drawer header
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column {
            Text(
              text = "10-BAND GRAPHIC EQ",
              style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp, letterSpacing = 1.sp),
              color = TextPrimary,
            )
            Text(
              text = "31Hz – 16KHz • 2x tap to zero",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
              color = TextMuted,
            )
          }
          IconButton(onClick = onDismiss, modifier = Modifier.testTag("eq_overlay_close")) {
            Icon(
              Icons.Filled.Close,
              contentDescription = "Close 10-band EQ",
              tint = TextSecondary,
              modifier = Modifier.size(18.dp),
            )
          }
        }

        // Deck A / Deck B switcher tabs (>= 40dp touch target)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(0 to ("DECK A" to DeckACyan), 1 to ("DECK B" to DeckBAmber)).forEach { (idx, pair) ->
            val (label, col) = pair
            val selected = selectedDeckTab == idx
            val enabled = if (idx == 0) deckA.eq10Enabled else deckB.eq10Enabled
            Surface(
              onClick = { selectedDeckTab = idx },
              shape = RoundedCornerShape(8.dp),
              color = if (selected) col.copy(alpha = 0.22f) else ControlWell.copy(alpha = 0.7f),
              border = BorderStroke(1.dp, if (selected) col else HairlineSubtle),
              modifier = Modifier.weight(1f).height(40.dp).testTag("eq_side_tab_$idx"),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp),
              ) {
                Text(
                  text = if (enabled) "$label • ON" else label,
                  style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.5.sp),
                  color = if (selected) col else TextSecondary,
                )
              }
            }
          }
        }

        // Single tall Deck EQ Bank with dB scale
        Row(
          modifier = Modifier.weight(1f).fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(
            modifier = Modifier.width(26.dp).fillMaxHeight().padding(top = 44.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text("+12", style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp), color = TextMuted)
            Text("0dB", style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp), color = TextPrimary)
            Text("-12", style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp), color = TextMuted)
          }
          DeckEqBank(
            deck = activeDeck,
            accent = activeAccent,
            onToggleEnabled = { onSetEnabled(selectedDeckTab, !activeDeck.eq10Enabled) },
            onSetBand = { bandIdx, db -> onSetBand(selectedDeckTab, bandIdx, db) },
            onApplyPreset = { preset -> onApplyPreset(selectedDeckTab, preset) },
            modifier = Modifier.weight(1f).fillMaxHeight(),
          )
        }
      }
    } else {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xF50B0E14))
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("graphic_eq_overlay"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        // Header bar
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "DUAL 10-BAND GRAPHIC EQ",
              style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp, letterSpacing = 1.sp),
              color = TextPrimary,
            )
            Text(
              text = "31Hz – 16KHz  •  DOUBLE-TAP SLIDER TO ZERO",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
              color = TextMuted,
            )
          }
          IconButton(onClick = onDismiss, modifier = Modifier.testTag("eq_overlay_close")) {
            Icon(
              Icons.Filled.Close,
              contentDescription = "Close 10-band EQ",
              tint = TextSecondary,
              modifier = Modifier.size(18.dp),
            )
          }
        }

        // Side-by-side Deck A | dB Scale | Deck B
        Row(
          modifier = Modifier.fillMaxWidth().height(194.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          DeckEqBank(
            deck = deckA,
            accent = DeckACyan,
            onToggleEnabled = { onSetEnabled(0, !deckA.eq10Enabled) },
            onSetBand = { bandIdx, db -> onSetBand(0, bandIdx, db) },
            onApplyPreset = { preset -> onApplyPreset(0, preset) },
            modifier = Modifier.weight(1f).fillMaxHeight(),
          )

          // Shared center dB scale ruler
          Column(
            modifier = Modifier.width(30.dp).fillMaxHeight().padding(top = 34.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text("+12", style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp), color = TextMuted)
            Text("0dB", style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp), color = TextPrimary)
            Text("-12", style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp), color = TextMuted)
          }

          DeckEqBank(
            deck = deckB,
            accent = DeckBAmber,
            onToggleEnabled = { onSetEnabled(1, !deckB.eq10Enabled) },
            onSetBand = { bandIdx, db -> onSetBand(1, bandIdx, db) },
            onApplyPreset = { preset -> onApplyPreset(1, preset) },
            modifier = Modifier.weight(1f).fillMaxHeight(),
          )
        }
      }
    }
  }
}

@Composable
private fun DeckEqBank(
  deck: DeckUiState,
  accent: Color,
  onToggleEnabled: () -> Unit,
  onSetBand: (Int, Float) -> Unit,
  onApplyPreset: (Eq10Preset) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(9.dp))
        .background(ControlWell.copy(alpha = 0.85f))
        .border(
          1.dp,
          if (deck.eq10Enabled) accent.copy(alpha = 0.6f) else HairlineSubtle,
          RoundedCornerShape(9.dp),
        )
        .padding(horizontal = 6.dp, vertical = 5.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    // Bank header: Deck label + ON/OFF toggle + Preset strip
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "EQ ${deck.label}",
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.5.sp),
        color = accent,
      )
      Surface(
        onClick = onToggleEnabled,
        shape = RoundedCornerShape(4.dp),
        color = if (deck.eq10Enabled) accent else ConsoleBackground,
        border = BorderStroke(0.8.dp, if (deck.eq10Enabled) accent else HairlineBorder),
        modifier = Modifier.height(22.dp).testTag("eq10_toggle_${deck.label.lowercase()}"),
      ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 7.dp)) {
          Text(
            text = if (deck.eq10Enabled) "ON" else "OFF",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
            color = if (deck.eq10Enabled) ConsoleBackground else TextMuted,
          )
        }
      }

      Row(
        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Eq10Preset.entries.forEach { preset ->
          val selected = deck.eq10Preset == preset && (deck.eq10Enabled || preset == Eq10Preset.FLAT)
          Surface(
            onClick = { onApplyPreset(preset) },
            shape = RoundedCornerShape(4.dp),
            color = if (selected) accent.copy(alpha = 0.24f) else ConsoleBackground,
            border = BorderStroke(0.7.dp, if (selected) accent else HairlineSubtle),
            modifier = Modifier.height(22.dp),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
              Text(
                text = preset.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.8.sp),
                color = if (selected) accent else TextSecondary,
                maxLines = 1,
              )
            }
          }
        }
      }
    }

    // 10 Vertical Band Sliders
    Row(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.Bottom,
    ) {
      for (i in 0 until 10) {
        val db = deck.eq10Bands.getOrElse(i) { 0f }
        EqVerticalSlider(
          label = EQ_10_BAND_LABELS[i].replace("Hz", ""),
          valueDb = db,
          enabled = deck.eq10Enabled,
          accent = accent,
          onValueChange = { onSetBand(i, it) },
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
      }
    }
  }
}

@Composable
private fun EqVerticalSlider(
  label: String,
  valueDb: Float,
  enabled: Boolean,
  accent: Color,
  onValueChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val curCallback = rememberUpdatedState(onValueChange)
  val norm = ((valueDb + 12f) / 24f).coerceIn(0f, 1f) // 0 = -12dB, 0.5 = 0dB, 1 = +12dB

  Column(
    modifier = modifier,
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Box(
      modifier =
        Modifier.weight(1f)
          .fillMaxWidth()
          .pointerInput(Unit) {
            var lastTapMs = 0L
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              down.consume()
              val h = size.height.coerceAtLeast(1).toFloat()
              val now = System.currentTimeMillis()
              val isDoubleTap = now - lastTapMs <= 280L
              lastTapMs = if (isDoubleTap) 0L else now
              fun emitAtY(y: Float) {
                val frac = 1f - (y / h).coerceIn(0f, 1f)
                curCallback.value(frac * 24f - 12f)
              }
              if (isDoubleTap) {
                curCallback.value(0f)
              } else {
                emitAtY(down.position.y)
              }
              var moved = false
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                  change.consume()
                  if (moved) lastTapMs = 0L
                  break
                }
                if (kotlin.math.abs(change.position.y - down.position.y) > 4f) moved = true
                change.consume()
                emitAtY(change.position.y)
              }
            }
          },
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width * 0.5f
        val topPad = 6.dp.toPx()
        val botPad = 6.dp.toPx()
        val trackH = (size.height - topPad - botPad).coerceAtLeast(1f)
        val midY = topPad + trackH * 0.5f
        val slotW = 4.dp.toPx()

        // Horizontal subtle dB tick lines
        for (t in 0..4) {
          val ty = topPad + trackH * (t / 4f)
          val isCenter = t == 2
          drawLine(
            color = if (isCenter) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f),
            start = Offset(size.width * 0.14f, ty),
            end = Offset(size.width * 0.86f, ty),
            strokeWidth = if (isCenter) 1.2.dp.toPx() else 0.7.dp.toPx(),
          )
        }

        // Recessed track slot
        drawRoundRect(
          color = Color(0xFF07090D),
          topLeft = Offset(cx - slotW * 0.5f, topPad),
          size = Size(slotW, trackH),
          cornerRadius = CornerRadius(slotW * 0.5f),
        )

        val thumbY = topPad + (1f - norm) * trackH
        val activeColor = if (enabled) accent else accent.copy(alpha = 0.35f)

        // Glowing fill from 0dB center line to current value
        val fillTop = minOf(midY, thumbY)
        val fillH = kotlin.math.abs(thumbY - midY).coerceAtLeast(1.dp.toPx())
        drawRoundRect(
          color = activeColor.copy(alpha = 0.28f),
          topLeft = Offset(cx - slotW * 0.95f, fillTop),
          size = Size(slotW * 1.9f, fillH),
          cornerRadius = CornerRadius(slotW),
        )
        drawRoundRect(
          color = activeColor,
          topLeft = Offset(cx - slotW * 0.45f, fillTop),
          size = Size(slotW * 0.9f, fillH),
          cornerRadius = CornerRadius(slotW * 0.45f),
        )

        // Metallic fader cap
        val capW = (size.width * 0.78f).coerceAtMost(22.dp.toPx())
        val capH = 7.dp.toPx()
        drawRoundRect(
          color = Color.Black.copy(alpha = 0.55f),
          topLeft = Offset(cx - capW * 0.5f, thumbY - capH * 0.5f + 1.dp.toPx()),
          size = Size(capW, capH),
          cornerRadius = CornerRadius(2.dp.toPx()),
        )
        drawRoundRect(
          brush =
            Brush.verticalGradient(
              listOf(Color(0xFF4B5565), Color(0xFF1F252F), Color(0xFF0E1218)),
              startY = thumbY - capH * 0.5f,
              endY = thumbY + capH * 0.5f,
            ),
          topLeft = Offset(cx - capW * 0.5f, thumbY - capH * 0.5f),
          size = Size(capW, capH),
          cornerRadius = CornerRadius(2.dp.toPx()),
        )
        drawLine(
          color = if (enabled) Color.White else Color.White.copy(alpha = 0.4f),
          start = Offset(cx - capW * 0.35f, thumbY),
          end = Offset(cx + capW * 0.35f, thumbY),
          strokeWidth = 1.2.dp.toPx(),
        )
      }
    }

    Spacer(modifier = Modifier.height(1.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp),
      color = if (enabled && kotlin.math.abs(valueDb) > 0.2f) accent else TextMuted,
      textAlign = TextAlign.Center,
      maxLines = 1,
    )
  }
}
