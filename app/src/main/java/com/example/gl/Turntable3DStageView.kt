package com.example.gl

import android.annotation.SuppressLint
import android.opengl.GLSurfaceView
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI

/**
 * Jetpack Compose wrapper embedding the real-time OpenGL ES 3.0 3D turntable stage.
 * Routes single-finger touches via raycasting:
 * - Hits a 3D vinyl platter -> scratch/scrub playback smoothly (compatible with Slip Mode)
 * - Hits empty studio space -> orbit/tilt camera smoothly (unless preset == LOCK)
 * Two-finger pinch zooms camera smoothly.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun Turntable3DStageView(
  state: Stage3DState,
  onScratchStart: (Int) -> Unit,
  onScratchRotateDegrees: (Int, Float) -> Unit,
  onScratchEnd: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val curStart = rememberUpdatedState(onScratchStart)
  val curRotate = rememberUpdatedState(onScratchRotateDegrees)
  val curEnd = rememberUpdatedState(onScratchEnd)

  val renderer = remember { Turntable3DRenderer() }
  renderer.state = state

  LaunchedEffect(state.cameraPreset) {
    renderer.applyPreset(state.cameraPreset)
  }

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

      var activeDeckScratch = -1
      var prevAngleRad = 0.0
      var prevTouchX = 0f
      var prevTouchY = 0f
      var isOrbiting = false
      val hitAngleOut = DoubleArray(1)

      glView.setOnTouchListener { _, event ->
        scaleDetector.onTouchEvent(event)
        if (event.pointerCount > 1) {
          if (activeDeckScratch != -1) {
            curEnd.value(activeDeckScratch)
            activeDeckScratch = -1
          }
          isOrbiting = false
          return@setOnTouchListener true
        }

        when (event.actionMasked) {
          MotionEvent.ACTION_DOWN -> {
            prevTouchX = event.x
            prevTouchY = event.y
            val hitDeck = renderer.hitTestPlatterInto(event.x, event.y, hitAngleOut)
            if (hitDeck != -1) {
              activeDeckScratch = hitDeck
              prevAngleRad = hitAngleOut[0]
              isOrbiting = false
              curStart.value(activeDeckScratch)
            } else {
              activeDeckScratch = -1
              isOrbiting = true
            }
          }
          MotionEvent.ACTION_MOVE -> {
            if (activeDeckScratch != -1) {
              val hitDeck = renderer.hitTestPlatterInto(event.x, event.y, hitAngleOut)
              if (hitDeck == activeDeckScratch) {
                var delta = hitAngleOut[0] - prevAngleRad
                if (delta > PI) delta -= 2.0 * PI
                if (delta < -PI) delta += 2.0 * PI
                prevAngleRad = hitAngleOut[0]
                curRotate.value(activeDeckScratch, (delta * 180.0 / PI).toFloat())
              }
            } else if (isOrbiting) {
              val dx = event.x - prevTouchX
              val dy = event.y - prevTouchY
              prevTouchX = event.x
              prevTouchY = event.y
              renderer.orbitCamera(dx, dy)
            }
          }
          MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
            if (activeDeckScratch != -1) {
              curEnd.value(activeDeckScratch)
              activeDeckScratch = -1
            }
            isOrbiting = false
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
