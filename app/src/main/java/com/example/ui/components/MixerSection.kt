package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioEngineInfo
import com.example.ui.theme.ControlWell
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineSubtle
import com.example.ui.theme.MeterClipRed
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MixerSection(
  crossfader: Float,
  masterVolume: Float,
  masterPeakL: Float,
  masterPeakR: Float,
  engineInfo: AudioEngineInfo,
  engineError: String?,
  onCrossfaderChange: (Float) -> Unit,
  onMasterVolumeChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  // Compute exact equal-power blend percentages to mirror native C++ AudioEngine math.
  val t = (crossfader + 1f) * 0.5f
  val gainA = cos(t * PI * 0.5).toFloat()
  val gainB = sin(t * PI * 0.5).toFloat()

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp)),
    shape = RoundedCornerShape(16.dp),
    color = DeckSurface,
    tonalElevation = 4.dp,
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.mixer_title),
          style = MaterialTheme.typography.titleSmall,
          color = TextPrimary,
        )
        Text(
          text = "EQUAL POWER",
          style = MaterialTheme.typography.labelSmall,
          color = TextMuted,
        )
      }

      Spacer(modifier = Modifier.height(10.dp))

      // Crossfader panel
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ControlWell)
            .border(1.dp, HairlineSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "A  ${(gainA * 100f).toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = DeckACyan,
          )
          Text(
            text = stringResource(R.string.crossfader_label),
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
          )
          Text(
            text = "${(gainB * 100f).toInt()}%  B",
            style = MaterialTheme.typography.labelMedium,
            color = DeckBAmber,
          )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Subtle cyan-to-amber guide rail behind crossfader
        Spacer(
          modifier =
            Modifier.fillMaxWidth()
              .height(3.dp)
              .clip(RoundedCornerShape(2.dp))
              .background(
                Brush.horizontalGradient(
                  colors = listOf(DeckACyan.copy(alpha = 0.7f), HairlineBorder, DeckBAmber.copy(alpha = 0.7f))
                )
              )
        )

        Slider(
          value = crossfader,
          onValueChange = onCrossfaderChange,
          valueRange = -1f..1f,
          modifier = Modifier.fillMaxWidth().testTag("crossfader_slider"),
          colors =
            SliderDefaults.colors(
              thumbColor = TextPrimary,
              activeTrackColor = DeckBAmber.copy(alpha = 0.55f),
              inactiveTrackColor = DeckACyan.copy(alpha = 0.55f),
            ),
        )
      }

      Spacer(modifier = Modifier.height(10.dp))
      HorizontalDivider(color = HairlineSubtle, thickness = 1.dp)
      Spacer(modifier = Modifier.height(10.dp))

      // Master volume + stereo LED VU meter
      HardwareSliderRow(
        label = stringResource(R.string.master_label),
        valueText = String.format(Locale.US, "%d%%", (masterVolume * 100f).toInt()),
        value = masterVolume,
        valueRange = 0f..1.2f,
        centerValue = 0.85f,
        onValueChange = onMasterVolumeChange,
        onReset = { onMasterVolumeChange(0.85f) },
        accentColor = MeterGreen,
        testTag = "master_volume_slider",
      )

      Spacer(modifier = Modifier.height(6.dp))

      StereoVuMeter(
        peakL = masterPeakL,
        peakR = masterPeakR,
        segments = 20,
        height = 16.dp,
        modifier = Modifier.fillMaxWidth(),
      )

      Spacer(modifier = Modifier.height(10.dp))

      // Live low-latency engine readout
      val apiText =
        if (!engineInfo.isRunning) {
          engineError ?: stringResource(R.string.error_audio_engine)
        } else {
          val api = if (engineInfo.isAAudio) "AAudio" else "OpenSL ES"
          val mode = if (engineInfo.isExclusive) "EXCL" else "SHARED"
          String.format(
            Locale.US,
            "%d Hz • %d/%d fr (%.1f ms) • %s %s",
            engineInfo.sampleRate,
            engineInfo.framesPerBurst,
            engineInfo.bufferSizeFrames,
            engineInfo.latencyMs,
            api,
            mode,
          )
        }

      Text(
        text = apiText,
        style = MaterialTheme.typography.labelSmall,
        color = if (engineInfo.isRunning) TextMuted else MeterClipRed,
      )
    }
  }
}
