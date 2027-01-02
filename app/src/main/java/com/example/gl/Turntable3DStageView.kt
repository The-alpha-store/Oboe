package com.example.gl

import android.annotation.SuppressLint
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.audio.AlbumArtCache
import kotlin.math.PI
import kotlin.math.abs

/**
 * Callbacks for every interactive physical control on the 3D DJ controller.
 */
data class Controller3DCallbacks(
  val onScratchStartTimed: (deckIndex: Int, eventUptimeNs: Long) -> Unit,
  val onScratchVelocity: (deckIndex: Int, rate: Float, eventUptimeNs: Long) -> Unit,
  val onScratchEndTimed: (deckIndex: Int, eventUptimeNs: Long) -> Unit,
  val onOuterRingNudge: (deckIndex: Int, rateDelta: Float) -> Unit,
  val onCrossfaderChange: (Float) -> Unit,
  val onChannelVolumeChange: (deckIndex: Int, volume: Float) -> Unit,
  val onPitchChange: (deckIndex: Int, rate: Float) -> Unit,
  val onGainChange: (deckIndex: Int, gain: Float) -> Unit,
  val onEqHighChange: (deckIndex: Int, db: Float) -> Unit,
  val onEqMidChange: (deckIndex: Int, db: Float) -> Unit,
  val onEqLowChange: (deckIndex: Int, db: Float) -> Unit,
  val onFilterChange: (deckIndex: Int, value: Float) -> Unit,
  val onMasterVolumeChange: (Float) -> Unit,
  val onPlayPause: (deckIndex: Int) -> Unit,
  val onCue: (deckIndex: Int) -> Unit,
  val onSync: (deckIndex: Int) -> Unit,
  val onHotCueTap: (deckIndex: Int, slotIndex: Int) -> Unit,
)

/**
 * Jetpack Compose wrapper embedding the real-time OpenGL ES 3.0 unified 3D DJ controller.
 * - Loads deck album art off the main thread via [AlbumArtCache] and uploads cleanly to GL.
 * - Every physical control works identically in LOCK and unlocked modes:
 *   inner platter (Stage 3 timed vinyl scratch + 32 ms held-still silence gate), outer ring
 *   (tempo nudge), crossfader, CH A/B volume faders, pitch faders, GAIN/HI/MID/LO/FLT knobs,
 *   MASTER knob, PLAY/CUE/SYNC buttons, and 4 Hot Cue pads per deck.
 * - Empty studio space or bare chassis drags orbit 360° around the controller (unless LOCK).
 * - Two-finger pinch zooms smoothly (unless LOCK).
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun Turntable3DStageView(
  state: Stage3DState,
  callbacks: Controller3DCallbacks,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val curState = rememberUpdatedState(state)
  val curCb = rememberUpdatedState(callbacks)
  val renderer = remember { Turntable3DRenderer() }
  renderer.state = state

  LaunchedEffect(state.cameraPreset) {
    renderer.applyPreset(state.cameraPreset)
  }

  // Load album art off-thread whenever deck URIs change and forward Bitmaps to GL renderer.
  LaunchedEffect(state.deckA.trackUri) {
    val uri = state.deckA.trackUri
    if (uri.isNullOrBlank()) {
      renderer.setDeckAlbumArt(0, null, null)
    } else {
      val cached = AlbumArtCache.getCached(uri, 256)
      if (cached != null) {
        renderer.setDeckAlbumArt(0, uri, cached)
      } else {
        val loaded = AlbumArtCache.load(context, uri, 256)
        renderer.setDeckAlbumArt(0, uri, loaded)
      }
    }
  }
  LaunchedEffect(state.deckB.trackUri) {
    val uri = state.deckB.trackUri
    if (uri.isNullOrBlank()) {
      renderer.setDeckAlbumArt(1, null, null)
    } else {
      val cached = AlbumArtCache.getCached(uri, 256)
      if (cached != null) {
        renderer.setDeckAlbumArt(1, uri, cached)
      } else {
        val loaded = AlbumArtCache.load(context, uri, 256)
        renderer.setDeckAlbumArt(1, uri, loaded)
      }
    }
  }

  val mainHandler = remember { Handler(Looper.getMainLooper()) }
  val lifecycleOwner = LocalLifecycleOwner.current
  var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }

  DisposableEffect(lifecycleOwner) {
    val observer =
      LifecycleEventObserver { _, event ->
        when (event) {
          Lifecycle.Event.ON_RESUME -> glViewRef?.onResume()
          Lifecycle.Event.ON_PAUSE -> glViewRef?.onPause()
          else -> Unit
        }
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      mainHandler.removeCallbacksAndMessages(null)
      lifecycleOwner.lifecycle.removeObserver(observer)
      glViewRef?.onPause()
    }
  }

  AndroidView(
    modifier = modifier,
    factory = { ctx ->
      val glView =
        GLSurfaceView(ctx).apply {
          setEGLContextClientVersion(3)
          setEGLConfigChooser(8, 8, 8, 8, 16, 0)
          preserveEGLContextOnPause = true
          setRenderer(renderer)
          renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }

      val scaleDetector =
        ScaleGestureDetector(
          ctx,
          object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
              renderer.zoomCamera(detector.scaleFactor)
              return true
            }
          },
        )

      var activeHit: Control3DHit? = null
      var prevAngleRad = 0.0
      var prevMoveTimeMs = 0L
      var smoothedRate = 0f
      var prevTouchX = 0f
      var prevTouchY = 0f
      var dragStartY = 0f
      var dragStartVal = 0f
      var isOrbiting = false

      var activeScratchDeck = -1
      val holdStillRunnable =
        Runnable {
          if (activeScratchDeck != -1) {
            smoothedRate = 0f
            curCb.value.onScratchVelocity(activeScratchDeck, 0f, SystemClock.elapsedRealtimeNanos())
          }
        }
      val outerNudgeReleaseRunnable =
        Runnable {
          val hit = activeHit
          if (hit is Control3DHit.PlatterOuter) {
            curCb.value.onOuterRingNudge(hit.deckIndex, 0f)
          }
        }

      fun clearTransientVisuals() {
        renderer.pressedDeckTransport = -1
        renderer.pressedTransportKind = null
        renderer.pressedHotCueDeck = -1
        renderer.pressedHotCueSlot = -1
      }

      fun releaseActiveInteraction(eventTimeNs: Long) {
        mainHandler.removeCallbacks(holdStillRunnable)
        mainHandler.removeCallbacks(outerNudgeReleaseRunnable)
        when (val h = activeHit) {
          is Control3DHit.PlatterInner -> {
            curCb.value.onScratchEndTimed(h.deckIndex, eventTimeNs)
          }
          is Control3DHit.PlatterOuter -> {
            curCb.value.onOuterRingNudge(h.deckIndex, 0f)
          }
          else -> Unit
        }
        activeScratchDeck = -1
        activeHit = null
        isOrbiting = false
        clearTransientVisuals()
      }

      glView.setOnTouchListener { view, event ->
        scaleDetector.onTouchEvent(event)
        val nowNs = event.eventTime * 1_000_000L
        if (event.pointerCount > 1) {
          releaseActiveInteraction(nowNs)
          return@setOnTouchListener true
        }

        when (event.actionMasked) {
          MotionEvent.ACTION_DOWN -> {
            prevTouchX = event.x
            prevTouchY = event.y
            dragStartY = event.y
            val hit = renderer.hitTestControl(event.x, event.y)
            activeHit = hit
            isOrbiting = hit == null

            when (hit) {
              is Control3DHit.PlatterInner -> {
                activeScratchDeck = hit.deckIndex
                prevAngleRad = hit.angleRad
                prevMoveTimeMs = event.eventTime
                smoothedRate = 0f
                curCb.value.onScratchStartTimed(hit.deckIndex, nowNs)
                mainHandler.removeCallbacks(holdStillRunnable)
                mainHandler.postDelayed(holdStillRunnable, 32L)
              }
              is Control3DHit.PlatterOuter -> {
                prevAngleRad = hit.angleRad
                prevMoveTimeMs = event.eventTime
              }
              is Control3DHit.Crossfader -> {
                renderer.crossfaderAt(event.x, event.y)?.let { curCb.value.onCrossfaderChange(it) }
              }
              is Control3DHit.ChannelFader -> {
                renderer.channelVolumeAt(event.x, event.y)?.let {
                  curCb.value.onChannelVolumeChange(hit.deckIndex, it)
                }
              }
              is Control3DHit.PitchFader -> {
                renderer.pitchRateAt(event.x, event.y)?.let {
                  curCb.value.onPitchChange(hit.deckIndex, it)
                }
              }
              is Control3DHit.Knob -> {
                val deck = if (hit.deckIndex == 0) curState.value.deckA else curState.value.deckB
                dragStartVal =
                  when (hit.kind) {
                    KnobKind.GAIN -> deck.gain
                    KnobKind.HIGH -> deck.eqHighDb
                    KnobKind.MID -> deck.eqMidDb
                    KnobKind.LOW -> deck.eqLowDb
                    KnobKind.FILTER -> deck.filterKnob
                  }
              }
              is Control3DHit.MasterKnob -> {
                dragStartVal = curState.value.masterVolume
              }
              is Control3DHit.TransportButton -> {
                renderer.pressedDeckTransport = hit.deckIndex
                renderer.pressedTransportKind = hit.kind
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                when (hit.kind) {
                  TransportKind.PLAY -> curCb.value.onPlayPause(hit.deckIndex)
                  TransportKind.CUE -> curCb.value.onCue(hit.deckIndex)
                  TransportKind.SYNC -> curCb.value.onSync(hit.deckIndex)
                }
              }
              is Control3DHit.HotCuePad -> {
                renderer.pressedHotCueDeck = hit.deckIndex
                renderer.pressedHotCueSlot = hit.slotIndex
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                curCb.value.onHotCueTap(hit.deckIndex, hit.slotIndex)
              }
              null -> Unit
            }
          }

          MotionEvent.ACTION_MOVE -> {
            when (val hit = activeHit) {
              is Control3DHit.PlatterInner -> {
                val ang = renderer.platterAngleAt(event.x, event.y, hit.deckIndex)
                if (ang != null) {
                  var deltaRad = ang - prevAngleRad
                  if (deltaRad > PI) deltaRad -= 2.0 * PI
                  if (deltaRad < -PI) deltaRad += 2.0 * PI
                  val dtMs = (event.eventTime - prevMoveTimeMs).coerceAtLeast(1L)
                  prevAngleRad = ang
                  prevMoveTimeMs = event.eventTime
                  val deltaDeg = (deltaRad * 180.0 / PI).toFloat()
                  val rawRate = ((deltaDeg / (dtMs / 1000f)) / 200f).coerceIn(-6f, 6f)
                  smoothedRate = smoothedRate * 0.45f + rawRate * 0.55f
                  curCb.value.onScratchVelocity(hit.deckIndex, smoothedRate, nowNs)
                  mainHandler.removeCallbacks(holdStillRunnable)
                  mainHandler.postDelayed(holdStillRunnable, 32L)
                }
              }
              is Control3DHit.PlatterOuter -> {
                val ang = renderer.platterAngleAt(event.x, event.y, hit.deckIndex)
                if (ang != null) {
                  var deltaRad = ang - prevAngleRad
                  if (deltaRad > PI) deltaRad -= 2.0 * PI
                  if (deltaRad < -PI) deltaRad += 2.0 * PI
                  val dtMs = (event.eventTime - prevMoveTimeMs).coerceAtLeast(1L)
                  prevAngleRad = ang
                  prevMoveTimeMs = event.eventTime
                  val degPerSec = (deltaRad * 180.0 / PI).toFloat() / (dtMs / 1000f)
                  val nudge = (degPerSec / 1400f).coerceIn(-0.12f, 0.12f)
                  curCb.value.onOuterRingNudge(hit.deckIndex, nudge)
                  mainHandler.removeCallbacks(outerNudgeReleaseRunnable)
                  mainHandler.postDelayed(outerNudgeReleaseRunnable, 80L)
                }
              }
              is Control3DHit.Crossfader -> {
                renderer.crossfaderAt(event.x, event.y)?.let { curCb.value.onCrossfaderChange(it) }
              }
              is Control3DHit.ChannelFader -> {
                renderer.channelVolumeAt(event.x, event.y)?.let {
                  curCb.value.onChannelVolumeChange(hit.deckIndex, it)
                }
              }
              is Control3DHit.PitchFader -> {
                renderer.pitchRateAt(event.x, event.y)?.let {
                  curCb.value.onPitchChange(hit.deckIndex, it)
                }
              }
              is Control3DHit.Knob -> {
                val dyNorm = (dragStartY - event.y) / (glView.height.coerceAtLeast(1) * 0.34f)
                when (hit.kind) {
                  KnobKind.GAIN -> curCb.value.onGainChange(hit.deckIndex, (dragStartVal + dyNorm * 2.0f).coerceIn(0f, 2f))
                  KnobKind.HIGH -> {
                    val v = (dragStartVal + dyNorm * 30f).coerceIn(-24f, 6f)
                    curCb.value.onEqHighChange(hit.deckIndex, if (abs(v) < 0.6f) 0f else v)
                  }
                  KnobKind.MID -> {
                    val v = (dragStartVal + dyNorm * 30f).coerceIn(-24f, 6f)
                    curCb.value.onEqMidChange(hit.deckIndex, if (abs(v) < 0.6f) 0f else v)
                  }
                  KnobKind.LOW -> {
                    val v = (dragStartVal + dyNorm * 30f).coerceIn(-24f, 6f)
                    curCb.value.onEqLowChange(hit.deckIndex, if (abs(v) < 0.6f) 0f else v)
                  }
                  KnobKind.FILTER -> {
                    val v = (dragStartVal + dyNorm * 2.0f).coerceIn(-1f, 1f)
                    curCb.value.onFilterChange(hit.deckIndex, if (abs(v) < 0.04f) 0f else v)
                  }
                }
              }
              is Control3DHit.MasterKnob -> {
                val dyNorm = (dragStartY - event.y) / (glView.height.coerceAtLeast(1) * 0.34f)
                curCb.value.onMasterVolumeChange((dragStartVal + dyNorm * 1.2f).coerceIn(0f, 1.2f))
              }
              is Control3DHit.TransportButton, is Control3DHit.HotCuePad -> Unit
              null -> {
                if (isOrbiting) {
                  val dx = event.x - prevTouchX
                  val dy = event.y - prevTouchY
                  prevTouchX = event.x
                  prevTouchY = event.y
                  renderer.orbitCamera(dx, dy)
                }
              }
            }
          }

          MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
            releaseActiveInteraction(nowNs)
          }
        }
        true
      }

      glViewRef = glView
      glView
    },
    update = {
      renderer.state = state
    },
  )
}
