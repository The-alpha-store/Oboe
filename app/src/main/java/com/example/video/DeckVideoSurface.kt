package com.example.video

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.DeckUiState
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ControlWell
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MeterClipRed
import com.example.ui.theme.MeterGreen
import com.example.ui.theme.MeterYellow
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Stage 7 Part 1: Muted per-deck video preview locked to the C++ Oboe deck master clock.
 *
 * - Always strictly muted (`setVolume(0f, 0f)`) so the C++ engine remains the sole sound source.
 * - Tracks play/pause, cue, seek, loop bounds, and tempo (pitch + bend) changes.
 * - Drops/corrects frames with cooldown on drift > 40 ms so video never interrupts audio.
 */
@Composable
fun DeckVideoSurface(
  deck: DeckUiState,
  accentColor: Color,
  deckTag: String,
  onSyncTelemetry: (driftMs: Long, droppedCorrections: Int, errorMessage: String?) -> Unit,
  onPickVideo: () -> Unit,
  onSwitchToDisc: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val videoUri = deck.videoUri
  val thumbnail = rememberVideoThumbnail(videoUri, targetPx = 280)
  val latestDeck = rememberUpdatedState(deck)
  val latestOnTelemetry = rememberUpdatedState(onSyncTelemetry)

  var playerRef by remember(videoUri) { mutableStateOf<MediaPlayer?>(null) }
  var surfaceRef by remember(videoUri) { mutableStateOf<Surface?>(null) }
  var isPrepared by remember(videoUri) { mutableStateOf(false) }
  var videoDurationMs by remember(videoUri) { mutableLongStateOf(0L) }
  var localDriftMs by remember(videoUri) { mutableLongStateOf(0L) }
  var localDrops by remember(videoUri) { mutableIntStateOf(0) }
  var localError by remember(videoUri) { mutableStateOf<String?>(null) }
  var videoAspect by remember(videoUri) { mutableStateOf(16f / 9f) }

  // Clean up MediaPlayer & Surface whenever video URI changes or composable leaves screen.
  DisposableEffect(videoUri) {
    onDispose {
      runCatching { playerRef?.stop() }
      runCatching { playerRef?.release() }
      playerRef = null
      runCatching { surfaceRef?.release() }
      surfaceRef = null
      isPrepared = false
    }
  }

  // Prepare muted MediaPlayer once a SurfaceTexture is attached for this URI.
  LaunchedEffect(videoUri, surfaceRef) {
    val uriStr = videoUri ?: return@LaunchedEffect
    val surface = surfaceRef ?: return@LaunchedEffect
    runCatching { playerRef?.release() }
    playerRef = null
    isPrepared = false
    localError = null

    val mp = MediaPlayer()
    runCatching {
      mp.setDataSource(context.applicationContext, Uri.parse(uriStr))
      mp.setSurface(surface)
      mp.setVolume(0f, 0f)
      mp.isLooping = false
      mp.setOnVideoSizeChangedListener { _, w, h ->
        if (w > 0 && h > 0) {
          videoAspect = (w.toFloat() / h.toFloat()).coerceIn(0.6f, 2.6f)
        }
      }
      mp.setOnErrorListener { _, _, _ ->
        localError = "Video decode error (audio unaffected)"
        latestOnTelemetry.value(localDriftMs, localDrops, localError)
        true
      }
      mp.setOnPreparedListener { prepared ->
        prepared.setVolume(0f, 0f)
        videoDurationMs = prepared.duration.toLong().coerceAtLeast(0L)
        isPrepared = true
        playerRef = prepared
        val d = latestDeck.value
        val startMs = VideoSyncMath.computeEffectiveTargetMs(
          audioPosMs = d.positionMs,
          videoDurationMs = videoDurationMs,
          isLoopActive = d.isLoopActive,
          loopInMs = d.loopInMs,
          loopOutMs = d.loopOutMs,
        )
        seekMediaPlayerCompat(prepared, startMs, precise = !d.isPlaying)
        if (d.isPlaying) {
          applyMutedPlaybackSpeed(prepared, (d.pitchRate + d.pitchBendDelta).coerceIn(0.5f, 2.0f))
          runCatching { prepared.start() }
        }
      }
      mp.prepareAsync()
      playerRef = mp
    }.onFailure { err ->
      runCatching { mp.release() }
      localError = err.message ?: "Unable to open video"
      latestOnTelemetry.value(0L, 0, localError)
    }
  }

  // Tight ~30 ms sync loop reading the latest C++ deck telemetry without triggering Compose recomposition.
  LaunchedEffect(videoUri, isPrepared) {
    val mp = playerRef ?: return@LaunchedEffect
    if (!isPrepared) return@LaunchedEffect
    var lastAppliedRate = 1.0f
    var lastSeekElapsedMs = 0L
    var lastReportElapsedMs = 0L

    while (true) {
      val nowMs = SystemClock.elapsedRealtime()
      val d = latestDeck.value
      val audioRate = (d.pitchRate + d.pitchBendDelta).coerceIn(0.5f, 2.0f)
      val vidPosMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
      val vidPlaying = runCatching { mp.isPlaying }.getOrDefault(false)

      val action = VideoSyncMath.evaluateSyncAction(
        audioPosMs = d.positionMs,
        videoPosMs = vidPosMs,
        videoDurationMs = videoDurationMs,
        audioPlaying = d.isPlaying,
        videoPlaying = vidPlaying,
        audioRate = audioRate,
        lastAppliedRate = lastAppliedRate,
        isLoopActive = d.isLoopActive,
        loopInMs = d.loopInMs,
        loopOutMs = d.loopOutMs,
        lastSeekElapsedMs = lastSeekElapsedMs,
        nowElapsedMs = nowMs,
      )

      when (action) {
        VideoSyncAction.None -> Unit
        VideoSyncAction.Play -> {
          applyMutedPlaybackSpeed(mp, audioRate)
          lastAppliedRate = audioRate
          runCatching {
            mp.setVolume(0f, 0f)
            mp.start()
          }
        }
        VideoSyncAction.Pause -> {
          runCatching { mp.pause() }
        }
        is VideoSyncAction.SetRate -> {
          if (applyMutedPlaybackSpeed(mp, action.rate)) {
            lastAppliedRate = action.rate
          }
        }
        is VideoSyncAction.Seek -> {
          seekMediaPlayerCompat(mp, action.targetMs, precise = action.precise)
          lastSeekElapsedMs = nowMs
          if (action.reason == "drift_correct" || action.reason == "jump_or_loop") {
            localDrops++
          }
        }
      }

      val targetMs = VideoSyncMath.computeEffectiveTargetMs(
        d.positionMs, videoDurationMs, d.isLoopActive, d.loopInMs, d.loopOutMs
      )
      val driftNow = abs(vidPosMs - targetMs)
      if (nowMs - lastReportElapsedMs >= 200L) {
        lastReportElapsedMs = nowMs
        localDriftMs = driftNow
        latestOnTelemetry.value(driftNow, localDrops, localError)
      }
      delay(30L)
    }
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .padding(vertical = 2.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(Color(0xFF06080C))
        .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
        .testTag("${deckTag}_video_preview"),
    contentAlignment = Alignment.Center,
  ) {
    // Letterboxed thumbnail behind the live TextureView so switching feels instant.
    if (thumbnail != null && !isPrepared) {
      Image(
        bitmap = thumbnail,
        contentDescription = "Video thumbnail",
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )
    }

    AndroidView(
      factory = { ctx ->
        TextureView(ctx).apply {
          isOpaque = true
          surfaceTextureListener =
            object : TextureView.SurfaceTextureListener {
              override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                runCatching { surfaceRef?.release() }
                surfaceRef = Surface(st)
              }
              override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit
              override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                runCatching { playerRef?.setSurface(null) }
                runCatching { surfaceRef?.release() }
                surfaceRef = null
                return true
              }
              override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
            }
        }
      },
      modifier = Modifier.aspectRatio(videoAspect),
    )

    // Top-left muted + sync telemetry badge
    Row(
      modifier =
        Modifier.align(Alignment.TopStart)
          .padding(5.dp)
          .clip(RoundedCornerShape(5.dp))
          .background(ConsoleBackground.copy(alpha = 0.78f))
          .border(0.7.dp, HairlineBorder, RoundedCornerShape(5.dp))
          .padding(horizontal = 5.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Filled.VolumeOff,
        contentDescription = "Video muted",
        tint = accentColor,
        modifier = Modifier.size(11.dp),
      )
      val syncColor = when {
        localError != null -> MeterClipRed
        !isPrepared -> TextMuted
        localDriftMs <= 50L -> MeterGreen
        else -> MeterYellow
      }
      Text(
        text = when {
          localError != null -> "ERR"
          !isPrepared -> "LOAD…"
          else -> "±${localDriftMs}ms"
        },
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
        color = syncColor,
        maxLines = 1,
      )
      if (localDrops > 0 && localError == null) {
        Text(
          text = "D$localDrops",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
          color = TextMuted,
          maxLines = 1,
        )
      }
    }

    // Bottom overlay actions (40dp height): swap video / return to vinyl platter
    Row(
      modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        onClick = onPickVideo,
        shape = RoundedCornerShape(6.dp),
        color = ControlWell.copy(alpha = 0.85f),
        border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.7f)),
        modifier = Modifier.minimumInteractiveComponentSize().height(34.dp).testTag("${deckTag}_video_swap_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Icon(Icons.Filled.VideoFile, contentDescription = "Pick another video", tint = accentColor, modifier = Modifier.size(13.dp))
          Text("LOAD", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp), color = TextPrimary)
        }
      }
      Surface(
        onClick = onSwitchToDisc,
        shape = RoundedCornerShape(6.dp),
        color = ControlWell.copy(alpha = 0.85f),
        border = BorderStroke(0.8.dp, HairlineBorder),
        modifier = Modifier.minimumInteractiveComponentSize().height(34.dp).testTag("${deckTag}_video_to_disc_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Icon(Icons.Filled.Album, contentDescription = "Show turntable platter", tint = TextPrimary, modifier = Modifier.size(13.dp))
          Text("DISC", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp), color = TextPrimary)
        }
      }
    }

    if (localError != null) {
      Box(
        modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp)
          .clip(RoundedCornerShape(6.dp))
          .background(ConsoleBackground.copy(alpha = 0.86f))
          .padding(horizontal = 8.dp, vertical = 4.dp),
      ) {
        Text(text = localError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MeterClipRed)
      }
    }
  }
}

private fun seekMediaPlayerCompat(mp: MediaPlayer, targetMs: Long, precise: Boolean) {
  runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val mode = if (precise) MediaPlayer.SEEK_CLOSEST else MediaPlayer.SEEK_CLOSEST_SYNC
      mp.seekTo(targetMs.coerceAtLeast(0L), mode)
    } else {
      mp.seekTo(targetMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
    }
  }
}

private fun applyMutedPlaybackSpeed(mp: MediaPlayer, rate: Float): Boolean {
  return runCatching {
    val params = runCatching { mp.playbackParams }.getOrElse { PlaybackParams() }
    params.speed = rate.coerceIn(0.5f, 2.0f)
    mp.playbackParams = params
    mp.setVolume(0f, 0f)
    true
  }.getOrDefault(false)
}
