package com.example.gl

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

enum class CameraPreset(
  val label: String,
  val yawDeg: Float,
  val pitchDeg: Float,
  val distance: Float,
  val targetY: Float,
) {
  TOP("TOP", 0f, 82f, 6.2f, 0.05f),
  DJ("DJ", 0f, 40f, 6.1f, 0.16f),
  HERO("HERO", -24f, 22f, 5.8f, 0.20f),
  LOCK("LOCK", 0f, 40f, 6.1f, 0.16f),
}

data class Deck3DSnapshot(
  val trackUri: String? = null,
  val title: String = "DECK",
  val bpm: Float? = null,
  val musicalKey: String? = null,
  val progressFraction: Float = 0f,
  val remainingSeconds: Float = 0f,
  val platterAngleDeg: Float = 0f,
  val isLoaded: Boolean = false,
  val isPlaying: Boolean = false,
  val isSynced: Boolean = false,
  val rms: Float = 0f,
  val stemVocals: Boolean = true,
  val stemDrums: Boolean = true,
  val stemBass: Boolean = true,
  val stemMelody: Boolean = true,
  val gain: Float = 1.0f,
  val eqHighDb: Float = 0f,
  val eqMidDb: Float = 0f,
  val eqLowDb: Float = 0f,
  val filterKnob: Float = 0f,
  val volume: Float = 0.85f,
  val pitchRate: Float = 1.0f,
  val hotCueSetMask: Int = 0,
  val waveformPeaks: FloatArray = FloatArray(0),
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is Deck3DSnapshot) return false
    return trackUri == other.trackUri &&
      title == other.title &&
      bpm == other.bpm &&
      musicalKey == other.musicalKey &&
      progressFraction == other.progressFraction &&
      remainingSeconds == other.remainingSeconds &&
      platterAngleDeg == other.platterAngleDeg &&
      isLoaded == other.isLoaded &&
      isPlaying == other.isPlaying &&
      isSynced == other.isSynced &&
      rms == other.rms &&
      stemVocals == other.stemVocals &&
      stemDrums == other.stemDrums &&
      stemBass == other.stemBass &&
      stemMelody == other.stemMelody &&
      gain == other.gain &&
      eqHighDb == other.eqHighDb &&
      eqMidDb == other.eqMidDb &&
      eqLowDb == other.eqLowDb &&
      filterKnob == other.filterKnob &&
      volume == other.volume &&
      pitchRate == other.pitchRate &&
      hotCueSetMask == other.hotCueSetMask &&
      waveformPeaks.contentEquals(other.waveformPeaks)
  }

  override fun hashCode(): Int {
    var result = trackUri?.hashCode() ?: 0
    result = 31 * result + title.hashCode()
    result = 31 * result + progressFraction.hashCode()
    result = 31 * result + platterAngleDeg.hashCode()
    result = 31 * result + hotCueSetMask
    result = 31 * result + waveformPeaks.contentHashCode()
    return result
  }
}

data class Stage3DState(
  val deckA: Deck3DSnapshot = Deck3DSnapshot(),
  val deckB: Deck3DSnapshot = Deck3DSnapshot(),
  val bassRms: Float = 0f,
  val midRms: Float = 0f,
  val highRms: Float = 0f,
  val crossfader: Float = 0f,
  val masterVolume: Float = 0.85f,
  val masterRmsL: Float = 0f,
  val masterRmsR: Float = 0f,
  val masterPeakL: Float = 0f,
  val masterPeakR: Float = 0f,
  val ecoQuality: Boolean = false,
  val cameraPreset: CameraPreset = CameraPreset.DJ,
)

/**
 * Interactive raycast pick targets on the unified 3D DJ controller.
 */
sealed class Control3DHit {
  data class PlatterInner(val deckIndex: Int, val angleRad: Double) : Control3DHit()
  data class PlatterOuter(val deckIndex: Int, val angleRad: Double) : Control3DHit()
  data object Crossfader : Control3DHit()
  data class ChannelFader(val deckIndex: Int) : Control3DHit()
  data class PitchFader(val deckIndex: Int) : Control3DHit()
  data class Knob(val deckIndex: Int, val kind: KnobKind) : Control3DHit()
  data object MasterKnob : Control3DHit()
  data class TransportButton(val deckIndex: Int, val kind: TransportKind) : Control3DHit()
  data class HotCuePad(val deckIndex: Int, val slotIndex: Int) : Control3DHit()
}

enum class KnobKind { GAIN, HIGH, MID, LOW, FILTER }

enum class TransportKind { SYNC, CUE, PLAY }

/**
 * Real-time OpenGL ES 3.0 renderer for DeckLab's unified 3D DJ controller:
 * - Sculpted brushed-aluminum chassis with rubber feet, sloped front edge & glowing LED side rails
 * - Full 2-channel center mixer: GAIN, HI, MID, LO, FLT rotary knobs, MASTER knob, dual 8-segment
 *   LED VU towers, CH A/B volume faders, and horizontal crossfader
 * - Dual platters with album art blended under vinyl micro-grooves, strobe rim dots, spinning
 *   center label badges, recessed LED progress rings, and bezel stem LEDs
 * - Symmetrical rear-inner articulated S-tonearms clear of the outer pitch faders
 * - Outer long pitch faders with center 0% detent LEDs
 * - 4 color-coded Hot Cue pads + 3 physical glowing transport buttons (SYNC/CUE/PLAY) per deck
 * - Angled backlit rear LCDs displaying real waveform peaks
 * - Full -180..+180 deg orbit, zoom, lock, and zero-alloc raycast picking for every control
 */
class Turntable3DRenderer : GLSurfaceView.Renderer {

  @Volatile var state: Stage3DState = Stage3DState()
  @Volatile private var artUriA: String? = null
  @Volatile private var artBitmapA: Bitmap? = null
  @Volatile private var artUriB: String? = null
  @Volatile private var artBitmapB: Bitmap? = null

  // Currently pressed transient pad/button for crisp visual depression feedback
  @Volatile var pressedDeckTransport: Int = -1
  @Volatile var pressedTransportKind: TransportKind? = null
  @Volatile var pressedHotCueDeck: Int = -1
  @Volatile var pressedHotCueSlot: Int = -1

  fun setDeckAlbumArt(deckIndex: Int, uri: String?, bitmap: Bitmap?) {
    if (deckIndex == 0) {
      artUriA = uri
      artBitmapA = bitmap
    } else {
      artUriB = uri
      artBitmapB = bitmap
    }
  }

  private var width = 1
  private var height = 1
  private var startTimeMs = System.currentTimeMillis()
  private var lastFrameNs = System.nanoTime()
  private var lastFrameMs = System.currentTimeMillis()

  // Camera spherical coordinates
  private var curYawDeg = CameraPreset.DJ.yawDeg
  private var curPitchDeg = CameraPreset.DJ.pitchDeg
  private var curDist = CameraPreset.DJ.distance
  private var curTargetY = CameraPreset.DJ.targetY

  @Volatile private var targetYawDeg = CameraPreset.DJ.yawDeg
  @Volatile private var targetPitchDeg = CameraPreset.DJ.pitchDeg
  @Volatile private var targetDist = CameraPreset.DJ.distance
  @Volatile private var targetTargetY = CameraPreset.DJ.targetY
  @Volatile private var lastPresetApplied: CameraPreset = CameraPreset.DJ
  @Volatile private var snapCameraImmediate = false

  // Reusable zero-alloc math/color scratch buffers
  private val camPos = FloatArray(3)
  private val projMatrix = FloatArray(16)
  private val viewMatrix = FloatArray(16)
  private val vpMatrix = FloatArray(16)
  private val invVpMatrix = FloatArray(16)
  private val modelMatrix = FloatArray(16)
  private val mvpMatrix = FloatArray(16)
  private val tmpMatrix = FloatArray(16)
  private val cwModel = FloatArray(16)
  private val hsModel = FloatArray(16)
  private val screenModel = FloatArray(16)
  private val rayNearIn = FloatArray(4)
  private val rayFarIn = FloatArray(4)
  private val rayNearOut = FloatArray(4)
  private val rayFarOut = FloatArray(4)
  private val glowColor4 = FloatArray(4)
  private val stemActiveFlags = BooleanArray(4)

  // Static reusable color arrays
  private val chassisBaseColor = floatArrayOf(0.085f, 0.100f, 0.132f)
  private val chassisTrimColor = floatArrayOf(0.055f, 0.066f, 0.090f)
  private val footBaseColor = floatArrayOf(0.03f, 0.035f, 0.045f)
  private val mixerPlateColor = floatArrayOf(0.052f, 0.062f, 0.084f)
  private val platterBaseColor = floatArrayOf(0.18f, 0.21f, 0.27f)
  private val lcdBezelBaseColor = floatArrayOf(0.055f, 0.072f, 0.102f)
  private val gimbalBaseColor = floatArrayOf(0.24f, 0.28f, 0.35f)
  private val tubeBaseColor = floatArrayOf(0.78f, 0.82f, 0.88f)
  private val cwBaseColor = floatArrayOf(0.20f, 0.23f, 0.28f)
  private val knobBodyColor = floatArrayOf(0.13f, 0.155f, 0.20f)
  private val knobCapMetal = floatArrayOf(0.32f, 0.37f, 0.45f)
  private val faderSlotColor = floatArrayOf(0.02f, 0.025f, 0.032f)
  private val faderCapColor = floatArrayOf(0.78f, 0.82f, 0.88f)
  private val padBodyOffColor = floatArrayOf(0.11f, 0.13f, 0.17f)
  private val silverAccent = floatArrayOf(0.84f, 0.88f, 0.96f)
  private val cyanVec = floatArrayOf(0.0f, 0.898f, 1.0f)
  private val amberVec = floatArrayOf(1.0f, 0.569f, 0.0f)
  private val greenLed = floatArrayOf(0.18f, 0.90f, 0.55f)
  private val redLed = floatArrayOf(1.0f, 0.27f, 0.34f)
  private val dimLed = floatArrayOf(0.10f, 0.12f, 0.16f)

  private val stemColors =
    arrayOf(
      floatArrayOf(0.0f, 0.898f, 1.0f),   // Vocals - Cyan
      floatArrayOf(1.0f, 0.294f, 0.361f), // Drums - Coral Red
      floatArrayOf(0.180f, 0.902f, 0.651f), // Bass - Emerald
      floatArrayOf(0.690f, 0.294f, 1.0f), // Melody - Violet
    )

  private val hotCueColors =
    arrayOf(
      floatArrayOf(0.0f, 0.898f, 1.0f),
      floatArrayOf(0.220f, 0.714f, 1.0f),
      floatArrayOf(1.0f, 0.294f, 0.361f),
      floatArrayOf(0.690f, 0.294f, 1.0f),
    )

  // Shaders
  private var metalProg = 0
  private var vinylProg = 0
  private var texProg = 0
  private var lcdProg = 0
  private var glowProg = 0
  private var floorProg = 0

  // Uniform locations
  private var floorMvpLoc = -1
  private var floorModelLoc = -1
  private var floorTimeLoc = -1
  private var floorBassLoc = -1
  private var floorMidLoc = -1
  private var floorEcoLoc = -1

  private var vinylMvpLoc = -1
  private var vinylModelLoc = -1
  private var vinylAccentLoc = -1
  private var vinylCamPosLoc = -1
  private var vinylBassLoc = -1
  private var vinylPlayingLoc = -1
  private var vinylEcoLoc = -1
  private var vinylHasArtLoc = -1
  private var vinylArtTexLoc = -1

  private var texMvpLoc = -1
  private var texSamplerLoc = -1
  private var lcdMvpLoc = -1
  private var lcdSamplerLoc = -1

  private var metalMvpLoc = -1
  private var metalModelLoc = -1
  private var metalBaseColorLoc = -1
  private var metalAccentColorLoc = -1
  private var metalCamPosLoc = -1
  private var metalMetallicLoc = -1
  private var metalRoughnessLoc = -1
  private var metalBrushedLoc = -1
  private var metalBassLoc = -1
  private var metalEcoLoc = -1

  private var glowMvpLoc = -1
  private var glowColorLoc = -1
  private var glowProgressLoc = -1
  private var glowUseProgressLoc = -1

  // Meshes
  private var floorMesh: GlMesh? = null
  private var chassisMesh: GlMesh? = null
  private var chassisFrontLipMesh: GlMesh? = null
  private var mixerPlateMesh: GlMesh? = null
  private var footMesh: GlMesh? = null
  private var sideLedRailMesh: GlMesh? = null
  private var rearDividerMesh: GlMesh? = null

  private var platterBaseMesh: GlMesh? = null
  private var vinylDiscMesh: GlMesh? = null
  private var labelDiscMesh: GlMesh? = null
  private var ledRingMesh: GlMesh? = null
  private var haloRingMesh: GlMesh? = null
  private var stemLedMesh: GlMesh? = null

  private var gimbalBaseMesh: GlMesh? = null
  private var counterweightMesh: GlMesh? = null
  private var headshellMesh: GlMesh? = null
  private var tonearmTubeMeshL: GlMesh? = null
  private var tonearmTubeMeshR: GlMesh? = null

  private var lcdBezelMesh: GlMesh? = null
  private var lcdQuadMesh: GlMesh? = null

  private var knobMesh: GlMesh? = null
  private var masterKnobMesh: GlMesh? = null
  private var knobPointerMesh: GlMesh? = null
  private var masterPointerMesh: GlMesh? = null
  private var knobRingMesh: GlMesh? = null

  private var vuBrickMesh: GlMesh? = null
  private var chSlotMesh: GlMesh? = null
  private var cfSlotMesh: GlMesh? = null
  private var pitchSlotMesh: GlMesh? = null
  private var faderCapMesh: GlMesh? = null
  private var cfCapMesh: GlMesh? = null
  private var detentLedMesh: GlMesh? = null

  private var hotCuePadMesh: GlMesh? = null
  private var hotCueTopMesh: GlMesh? = null
  private var transportBtnMesh: GlMesh? = null
  private var transportTopMesh: GlMesh? = null

  // Dynamic Textures
  private var labelTexA: LabelTextureRenderer? = null
  private var labelTexB: LabelTextureRenderer? = null
  private var lcdTexA: LcdScreenTextureRenderer? = null
  private var lcdTexB: LcdScreenTextureRenderer? = null
  private var artTexA: AlbumArtTextureUploader? = null
  private var artTexB: AlbumArtTextureUploader? = null

  companion object {
    const val CHASSIS_W = 6.00f
    const val CHASSIS_D = 2.72f
    const val DECK_TOP_Y = 0.22f

    const val DECK_A_X = -1.78f
    const val DECK_B_X = 1.78f
    const val PLATTER_Z = -0.06f
    const val PLATTER_Y = 0.285f
    const val PLATTER_RADIUS = 0.86f
    const val INNER_SCRATCH_RATIO = 0.78f

    // Mixer control layout (center X = 0)
    const val MIXER_CH_A_X = -0.36f
    const val MIXER_CH_B_X = 0.36f
    const val KNOB_GAIN_Z = -0.84f
    const val KNOB_HI_Z = -0.58f
    const val KNOB_MID_Z = -0.32f
    const val KNOB_LO_Z = -0.06f
    const val KNOB_FLT_Z = 0.20f
    const val KNOB_RADIUS = 0.074f
    const val MASTER_KNOB_RADIUS = 0.090f

    const val CH_FADER_Z_TOP = 0.40f
    const val CH_FADER_Z_BOT = 0.86f
    const val CF_Z = 1.11f
    const val CF_HALF_TRAVEL = 0.42f

    // Outer pitch faders
    const val PITCH_A_X = -2.78f
    const val PITCH_B_X = 2.78f
    const val PITCH_Z_TOP = -0.48f
    const val PITCH_Z_BOT = 0.48f

    // Pads & transport buttons
    const val HOT_CUE_Z = 0.92f
    const val HOT_CUE_W = 0.25f
    const val HOT_CUE_D = 0.15f
    const val TRANSPORT_Z = 1.17f
    const val TRANSPORT_W = 0.31f
    const val TRANSPORT_D = 0.17f

    fun pitchToFrac(rate: Float): Float {
      // Piecewise mapping so 1.0x sits dead-center (0.5f) at the detent LED.
      return if (rate <= 1.0f) {
        ((rate - 0.5f) / 0.5f) * 0.5f
      } else {
        0.5f + ((rate - 1.0f) / 1.0f) * 0.5f
      }.coerceIn(0f, 1f)
    }

    fun fracToPitch(frac: Float): Float {
      val f = frac.coerceIn(0f, 1f)
      return if (f <= 0.5f) {
        0.5f + (f / 0.5f) * 0.5f
      } else {
        1.0f + ((f - 0.5f) / 0.5f) * 1.0f
      }
    }
  }

  fun applyPreset(preset: CameraPreset) {
    lastPresetApplied = preset
    snapCameraImmediate = false
    if (preset != CameraPreset.LOCK) {
      targetYawDeg = preset.yawDeg
      targetPitchDeg = preset.pitchDeg
      targetDist = preset.distance
      targetTargetY = preset.targetY
    }
  }

  fun orbitCamera(deltaX: Float, deltaY: Float) {
    if (state.cameraPreset == CameraPreset.LOCK) return
    // Full 360-degree orbit around the entire 3D controller!
    targetYawDeg -= deltaX * 0.30f
    while (targetYawDeg > 180f) targetYawDeg -= 360f
    while (targetYawDeg < -180f) targetYawDeg += 360f
    targetPitchDeg = (targetPitchDeg + deltaY * 0.22f).coerceIn(12f, 84f)
    snapCameraImmediate = true
  }

  fun zoomCamera(scaleFactor: Float) {
    if (state.cameraPreset == CameraPreset.LOCK) return
    targetDist = (targetDist / scaleFactor).coerceIn(2.4f, 8.6f)
    snapCameraImmediate = true
  }

  private fun raycastPlaneY(touchX: Float, touchY: Float, planeY: Float, outXZ: FloatArray): Boolean {
    if (width <= 1 || height <= 1) return false
    val ndcX = (2f * touchX / width) - 1f
    val ndcY = 1f - (2f * touchY / height)

    rayNearIn[0] = ndcX; rayNearIn[1] = ndcY; rayNearIn[2] = -1f; rayNearIn[3] = 1f
    rayFarIn[0] = ndcX; rayFarIn[1] = ndcY; rayFarIn[2] = 1f; rayFarIn[3] = 1f
    synchronized(invVpMatrix) {
      Matrix.multiplyMV(rayNearOut, 0, invVpMatrix, 0, rayNearIn, 0)
      Matrix.multiplyMV(rayFarOut, 0, invVpMatrix, 0, rayFarIn, 0)
    }
    if (rayNearOut[3] == 0f || rayFarOut[3] == 0f) return false

    val invNw = 1f / rayNearOut[3]
    val invFw = 1f / rayFarOut[3]
    val nx = rayNearOut[0] * invNw
    val ny = rayNearOut[1] * invNw
    val nz = rayNearOut[2] * invNw
    val fx = rayFarOut[0] * invFw
    val fy = rayFarOut[1] * invFw
    val fz = rayFarOut[2] * invFw

    val dy = fy - ny
    if (abs(dy) < 1e-5f) return false
    val t = (planeY - ny) / dy
    if (t < 0f) return false

    outXZ[0] = nx + (fx - nx) * t
    outXZ[1] = nz + (fz - nz) * t
    return true
  }

  /**
   * Computes current angle in radians for a platter touch during active scratching/nudging.
   */
  fun platterAngleAt(touchX: Float, touchY: Float, deckIndex: Int): Double? {
    val xz = FloatArray(2)
    if (!raycastPlaneY(touchX, touchY, PLATTER_Y, xz)) return null
    val cx = if (deckIndex == 0) DECK_A_X else DECK_B_X
    return atan2((xz[1] - PLATTER_Z).toDouble(), (xz[0] - cx).toDouble())
  }

  /**
   * Maps a screen touch to a normalized crossfader value (-1..+1) on the deck top plane.
   */
  fun crossfaderAt(touchX: Float, touchY: Float): Float? {
    val xz = FloatArray(2)
    if (!raycastPlaneY(touchX, touchY, DECK_TOP_Y + 0.04f, xz)) return null
    return (xz[0] / CF_HALF_TRAVEL).coerceIn(-1f, 1f)
  }

  /**
   * Maps a screen touch to a normalized channel volume (0..1, top=1, bottom=0).
   */
  fun channelVolumeAt(touchX: Float, touchY: Float): Float? {
    val xz = FloatArray(2)
    if (!raycastPlaneY(touchX, touchY, DECK_TOP_Y + 0.04f, xz)) return null
    return ((CH_FADER_Z_BOT - xz[1]) / (CH_FADER_Z_BOT - CH_FADER_Z_TOP)).coerceIn(0f, 1f)
  }

  /**
   * Maps a screen touch to pitch rate (0.5..2.0, top=slower, bottom=faster, center=1.0).
   */
  fun pitchRateAt(touchX: Float, touchY: Float): Float? {
    val xz = FloatArray(2)
    if (!raycastPlaneY(touchX, touchY, DECK_TOP_Y + 0.04f, xz)) return null
    val frac = ((xz[1] - PITCH_Z_TOP) / (PITCH_Z_BOT - PITCH_Z_TOP)).coerceIn(0f, 1f)
    return fracToPitch(frac)
  }

  /**
   * Hit-tests all interactive controls on the 3D controller. Works identically in LOCK and
   * unlocked modes. Returns null if the user touched empty studio space or bare chassis.
   */
  fun hitTestControl(touchX: Float, touchY: Float): Control3DHit? {
    val xz = FloatArray(2)

    // 1. Elevated platters first (inner vinyl scratch vs outer rim tempo nudge)
    if (raycastPlaneY(touchX, touchY, PLATTER_Y, xz)) {
      val wx = xz[0]
      val wz = xz[1]
      val outerHitR = PLATTER_RADIUS * 1.07f
      val innerR = PLATTER_RADIUS * INNER_SCRATCH_RATIO
      val dxA = wx - DECK_A_X
      val dzA = wz - PLATTER_Z
      val distSqA = dxA * dxA + dzA * dzA
      if (distSqA <= outerHitR * outerHitR) {
        val ang = atan2(dzA.toDouble(), dxA.toDouble())
        return if (sqrt(distSqA) < innerR) {
          Control3DHit.PlatterInner(0, ang)
        } else {
          Control3DHit.PlatterOuter(0, ang)
        }
      }
      val dxB = wx - DECK_B_X
      val dzB = wz - PLATTER_Z
      val distSqB = dxB * dxB + dzB * dzB
      if (distSqB <= outerHitR * outerHitR) {
        val ang = atan2(dzB.toDouble(), dxB.toDouble())
        return if (sqrt(distSqB) < innerR) {
          Control3DHit.PlatterInner(1, ang)
        } else {
          Control3DHit.PlatterOuter(1, ang)
        }
      }
    }

    // 2. Deck faceplate controls (plane y = DECK_TOP_Y + 0.04f)
    if (!raycastPlaneY(touchX, touchY, DECK_TOP_Y + 0.04f, xz)) return null
    val wx = xz[0]
    val wz = xz[1]

    // Crossfader
    if (abs(wx) <= CF_HALF_TRAVEL + 0.14f && abs(wz - CF_Z) <= 0.14f) {
      return Control3DHit.Crossfader
    }

    // Channel volume faders
    if (wz in (CH_FADER_Z_TOP - 0.10f)..(CH_FADER_Z_BOT + 0.10f)) {
      if (abs(wx - MIXER_CH_A_X) <= 0.15f) return Control3DHit.ChannelFader(0)
      if (abs(wx - MIXER_CH_B_X) <= 0.15f) return Control3DHit.ChannelFader(1)
    }

    // Outer pitch faders
    if (wz in (PITCH_Z_TOP - 0.10f)..(PITCH_Z_BOT + 0.10f)) {
      if (abs(wx - PITCH_A_X) <= 0.18f) return Control3DHit.PitchFader(0)
      if (abs(wx - PITCH_B_X) <= 0.18f) return Control3DHit.PitchFader(1)
    }

    // Master knob
    val mdx = wx
    val mdz = wz - KNOB_GAIN_Z
    if (mdx * mdx + mdz * mdz <= 0.145f * 0.145f) {
      return Control3DHit.MasterKnob
    }

    // Channel A & B rotary knobs (generous hit radius for fingers)
    val knobHitRSq = 0.132f * 0.132f
    val knobZs = floatArrayOf(KNOB_GAIN_Z, KNOB_HI_Z, KNOB_MID_Z, KNOB_LO_Z, KNOB_FLT_Z)
    val knobKinds = KnobKind.entries
    for (deck in 0..1) {
      val kx = if (deck == 0) MIXER_CH_A_X else MIXER_CH_B_X
      val dx = wx - kx
      if (abs(dx) <= 0.15f) {
        for (i in knobZs.indices) {
          val dz = wz - knobZs[i]
          if (dx * dx + dz * dz <= knobHitRSq) {
            return Control3DHit.Knob(deck, knobKinds[i])
          }
        }
      }
    }

    // Hot Cue pads & Transport buttons for Deck A and Deck B
    for (deck in 0..1) {
      val cx = if (deck == 0) DECK_A_X else DECK_B_X
      if (abs(wz - HOT_CUE_Z) <= HOT_CUE_D * 0.68f) {
        for (slot in 0..3) {
          val px = cx + (slot - 1.5f) * 0.29f
          if (abs(wx - px) <= HOT_CUE_W * 0.56f) {
            return Control3DHit.HotCuePad(deck, slot)
          }
        }
      }
      if (abs(wz - TRANSPORT_Z) <= TRANSPORT_D * 0.68f) {
        val kindOffsets =
          arrayOf(
            TransportKind.SYNC to -0.36f,
            TransportKind.CUE to 0f,
            TransportKind.PLAY to 0.36f,
          )
        for ((kind, ox) in kindOffsets) {
          if (abs(wx - (cx + ox)) <= TRANSPORT_W * 0.56f) {
            return Control3DHit.TransportButton(deck, kind)
          }
        }
      }
    }

    return null
  }

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    GLES30.glClearColor(0.040f, 0.047f, 0.066f, 1.0f)
    GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    GLES30.glEnable(GLES30.GL_BLEND)
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

    metalProg = GlShaders.compileProgram(GlShaders.METALLIC_VS, GlShaders.METALLIC_FS)
    vinylProg = GlShaders.compileProgram(GlShaders.VINYL_VS, GlShaders.VINYL_FS)
    texProg = GlShaders.compileProgram(GlShaders.TEXTURE_VS, GlShaders.TEXTURE_FS)
    lcdProg = GlShaders.compileProgram(GlShaders.TEXTURE_VS, GlShaders.LCD_FS)
    glowProg = GlShaders.compileProgram(GlShaders.GLOW_VS, GlShaders.GLOW_FS)
    floorProg = GlShaders.compileProgram(GlShaders.FLOOR_VS, GlShaders.FLOOR_FS)

    floorMvpLoc = GLES30.glGetUniformLocation(floorProg, "uMvp")
    floorModelLoc = GLES30.glGetUniformLocation(floorProg, "uModel")
    floorTimeLoc = GLES30.glGetUniformLocation(floorProg, "uTime")
    floorBassLoc = GLES30.glGetUniformLocation(floorProg, "uBassEnergy")
    floorMidLoc = GLES30.glGetUniformLocation(floorProg, "uMidEnergy")
    floorEcoLoc = GLES30.glGetUniformLocation(floorProg, "uEcoMode")

    vinylMvpLoc = GLES30.glGetUniformLocation(vinylProg, "uMvp")
    vinylModelLoc = GLES30.glGetUniformLocation(vinylProg, "uModel")
    vinylAccentLoc = GLES30.glGetUniformLocation(vinylProg, "uAccentColor")
    vinylCamPosLoc = GLES30.glGetUniformLocation(vinylProg, "uCamPos")
    vinylBassLoc = GLES30.glGetUniformLocation(vinylProg, "uBassEnergy")
    vinylPlayingLoc = GLES30.glGetUniformLocation(vinylProg, "uIsPlaying")
    vinylEcoLoc = GLES30.glGetUniformLocation(vinylProg, "uEcoMode")
    vinylHasArtLoc = GLES30.glGetUniformLocation(vinylProg, "uHasArt")
    vinylArtTexLoc = GLES30.glGetUniformLocation(vinylProg, "uArtTex")

    texMvpLoc = GLES30.glGetUniformLocation(texProg, "uMvp")
    texSamplerLoc = GLES30.glGetUniformLocation(texProg, "uTex")
    lcdMvpLoc = GLES30.glGetUniformLocation(lcdProg, "uMvp")
    lcdSamplerLoc = GLES30.glGetUniformLocation(lcdProg, "uTex")

    metalMvpLoc = GLES30.glGetUniformLocation(metalProg, "uMvp")
    metalModelLoc = GLES30.glGetUniformLocation(metalProg, "uModel")
    metalBaseColorLoc = GLES30.glGetUniformLocation(metalProg, "uBaseColor")
    metalAccentColorLoc = GLES30.glGetUniformLocation(metalProg, "uAccentColor")
    metalCamPosLoc = GLES30.glGetUniformLocation(metalProg, "uCamPos")
    metalMetallicLoc = GLES30.glGetUniformLocation(metalProg, "uMetallic")
    metalRoughnessLoc = GLES30.glGetUniformLocation(metalProg, "uRoughness")
    metalBrushedLoc = GLES30.glGetUniformLocation(metalProg, "uBrushed")
    metalBassLoc = GLES30.glGetUniformLocation(metalProg, "uBassEnergy")
    metalEcoLoc = GLES30.glGetUniformLocation(metalProg, "uEcoMode")

    glowMvpLoc = GLES30.glGetUniformLocation(glowProg, "uMvp")
    glowColorLoc = GLES30.glGetUniformLocation(glowProg, "uColor")
    glowProgressLoc = GLES30.glGetUniformLocation(glowProg, "uProgress")
    glowUseProgressLoc = GLES30.glGetUniformLocation(glowProg, "uUseProgress")

    // Core unified chassis meshes
    floorMesh = MeshBuilder.createFloorQuad(11.0f)
    chassisMesh = MeshBuilder.createBox(CHASSIS_W, 0.20f, CHASSIS_D)
    chassisFrontLipMesh = MeshBuilder.createBox(CHASSIS_W - 0.08f, 0.10f, 0.12f)
    mixerPlateMesh = MeshBuilder.createBox(1.44f, 0.016f, 2.52f)
    footMesh = MeshBuilder.createCylinder(0.14f, 0.025f, 20)
    sideLedRailMesh = MeshBuilder.createBox(0.026f, 0.06f, CHASSIS_D - 0.18f)
    rearDividerMesh = MeshBuilder.createBox(0.024f, 0.014f, 2.30f)

    // Platter meshes
    platterBaseMesh = MeshBuilder.createCylinder(PLATTER_RADIUS + 0.024f, 0.062f, 64)
    vinylDiscMesh = MeshBuilder.createDisc(PLATTER_RADIUS, 64)
    labelDiscMesh = MeshBuilder.createDisc(PLATTER_RADIUS * 0.345f, 48)
    ledRingMesh = MeshBuilder.createTorusArc(PLATTER_RADIUS + 0.058f, 0.017f, -90f, 360f, 72, 10)
    haloRingMesh = MeshBuilder.createTorusArc(PLATTER_RADIUS + 0.16f, 0.036f, 0f, 360f, 64, 8)
    stemLedMesh = MeshBuilder.createBox(0.10f, 0.018f, 0.048f)

    // Symmetrical S-tonearms (shortened to keep completely clear of outer pitch faders)
    gimbalBaseMesh = MeshBuilder.createCylinder(0.115f, 0.13f, 24)
    counterweightMesh = MeshBuilder.createCylinder(0.048f, 0.115f, 18)
    headshellMesh = MeshBuilder.createBox(0.058f, 0.024f, 0.14f)
    tonearmTubeMeshL =
      MeshBuilder.createTubeAlongPath(
        listOf(
          floatArrayOf(0f, 0.02f, -0.10f),
          floatArrayOf(0f, 0.02f, 0.0f),
          floatArrayOf(-0.02f, 0.02f, 0.28f),
          floatArrayOf(-0.09f, 0.015f, 0.56f),
          floatArrayOf(-0.14f, 0.0f, 0.80f),
        ),
        radius = 0.014f,
        tubeSegs = 10,
      )
    tonearmTubeMeshR =
      MeshBuilder.createTubeAlongPath(
        listOf(
          floatArrayOf(0f, 0.02f, -0.10f),
          floatArrayOf(0f, 0.02f, 0.0f),
          floatArrayOf(0.02f, 0.02f, 0.28f),
          floatArrayOf(0.09f, 0.015f, 0.56f),
          floatArrayOf(0.14f, 0.0f, 0.80f),
        ),
        radius = 0.014f,
        tubeSegs = 10,
      )

    // Angled LCD screens
    lcdBezelMesh = MeshBuilder.createBox(1.76f, 0.44f, 0.08f)
    lcdQuadMesh = MeshBuilder.createScreenQuad(1.64f, 0.36f)

    // Mixer knobs & VU meters
    knobMesh = MeshBuilder.createCylinder(KNOB_RADIUS, 0.086f, 28)
    masterKnobMesh = MeshBuilder.createCylinder(MASTER_KNOB_RADIUS, 0.10f, 32)
    knobPointerMesh = MeshBuilder.createBox(0.016f, 0.014f, KNOB_RADIUS * 0.84f)
    masterPointerMesh = MeshBuilder.createBox(0.019f, 0.016f, MASTER_KNOB_RADIUS * 0.84f)
    knobRingMesh = MeshBuilder.createTorusArc(KNOB_RADIUS + 0.014f, 0.008f, 135f, 270f, 24, 6)
    vuBrickMesh = MeshBuilder.createBox(0.088f, 0.018f, 0.058f)

    // Faders
    chSlotMesh = MeshBuilder.createBox(0.045f, 0.012f, CH_FADER_Z_BOT - CH_FADER_Z_TOP + 0.08f)
    cfSlotMesh = MeshBuilder.createBox(CF_HALF_TRAVEL * 2f + 0.08f, 0.012f, 0.048f)
    pitchSlotMesh = MeshBuilder.createBox(0.045f, 0.012f, PITCH_Z_BOT - PITCH_Z_TOP + 0.08f)
    faderCapMesh = MeshBuilder.createBox(0.135f, 0.052f, 0.068f)
    cfCapMesh = MeshBuilder.createBox(0.072f, 0.056f, 0.145f)
    detentLedMesh = MeshBuilder.createBox(0.14f, 0.014f, 0.018f)

    // Hot Cue pads & transport buttons
    hotCuePadMesh = MeshBuilder.createBox(HOT_CUE_W, 0.042f, HOT_CUE_D)
    hotCueTopMesh = MeshBuilder.createBox(HOT_CUE_W - 0.032f, 0.012f, HOT_CUE_D - 0.032f)
    transportBtnMesh = MeshBuilder.createBox(TRANSPORT_W, 0.054f, TRANSPORT_D)
    transportTopMesh = MeshBuilder.createBox(TRANSPORT_W - 0.04f, 0.014f, TRANSPORT_D - 0.038f)

    labelTexA = LabelTextureRenderer(Color.parseColor("#00E5FF"), "A")
    labelTexB = LabelTextureRenderer(Color.parseColor("#FF9100"), "B")
    lcdTexA = LcdScreenTextureRenderer(Color.parseColor("#00E5FF"), "A")
    lcdTexB = LcdScreenTextureRenderer(Color.parseColor("#FF9100"), "B")
    artTexA = AlbumArtTextureUploader()
    artTexB = AlbumArtTextureUploader()

    startTimeMs = System.currentTimeMillis()
    lastFrameNs = System.nanoTime()
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
    this.width = width.coerceAtLeast(1)
    this.height = height.coerceAtLeast(1)
    GLES30.glViewport(0, 0, this.width, this.height)
    val aspect = this.width.toFloat() / this.height.toFloat()
    Matrix.perspectiveM(projMatrix, 0, 42f, aspect, 0.2f, 45f)
  }

  override fun onDrawFrame(gl: GL10?) {
    val s = state
    val nowMs = System.currentTimeMillis()

    if (s.ecoQuality) {
      val elapsed = nowMs - lastFrameMs
      if (elapsed < 31L) {
        try {
          Thread.sleep((31L - elapsed).coerceAtLeast(1L))
        } catch (_: InterruptedException) {}
      }
    }
    val nowNs = System.nanoTime()
    val dtSec = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.08f)
    lastFrameNs = nowNs
    lastFrameMs = System.currentTimeMillis()
    val timeSec = (lastFrameMs - startTimeMs) / 1000f

    if (s.cameraPreset != lastPresetApplied) {
      applyPreset(s.cameraPreset)
    }

    // Shortest-arc yaw interpolation for clean 360-degree orbit transitions
    var yawDiff = targetYawDeg - curYawDeg
    while (yawDiff > 180f) yawDiff -= 360f
    while (yawDiff < -180f) yawDiff += 360f

    val camAlpha =
      if (snapCameraImmediate) {
        (1f - exp(-36f * dtSec)).coerceIn(0f, 1f)
      } else {
        (1f - exp(-12f * dtSec)).coerceIn(0f, 1f)
      }
    curYawDeg += yawDiff * camAlpha
    while (curYawDeg > 180f) curYawDeg -= 360f
    while (curYawDeg < -180f) curYawDeg += 360f
    curPitchDeg += (targetPitchDeg - curPitchDeg) * camAlpha
    curDist += (targetDist - curDist) * camAlpha
    curTargetY += (targetTargetY - curTargetY) * camAlpha

    val breath = if (s.ecoQuality) 0f else (s.bassRms.coerceIn(0f, 1f) * 0.04f)
    val effDist = curDist - breath
    val yawRad = curYawDeg * PI / 180.0
    val pitchRad = curPitchDeg * PI / 180.0
    val camX = (effDist * cos(pitchRad) * sin(yawRad)).toFloat()
    val camY = (curTargetY + effDist * sin(pitchRad)).toFloat()
    val camZ = (effDist * cos(pitchRad) * cos(yawRad)).toFloat()
    camPos[0] = camX
    camPos[1] = camY
    camPos[2] = camZ

    Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, 0f, curTargetY, 0f, 0f, 1f, 0f)
    Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
    synchronized(invVpMatrix) {
      Matrix.invertM(invVpMatrix, 0, vpMatrix, 0)
    }

    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

    // 1. Beat-reactive obsidian studio floor
    drawFloor(timeSec, s.bassRms, s.midRms, s.ecoQuality)

    // 2. Unified sculpted controller chassis + feet + side LED edge rails
    drawChassis(s.bassRms, s.ecoQuality)

    // 3. Center Mixer (knobs, VU LED towers, channel volume faders, crossfader)
    drawCenterMixer(s)

    // 4. Deck A (Cyan) & Deck B (Amber) platters, art, tonearms, LCDs, pitch, cues & transport
    drawDeck(0, DECK_A_X, PITCH_A_X, s.deckA, cyanVec, labelTexA, lcdTexA, artTexA, artUriA, artBitmapA, s.bassRms, s.ecoQuality)
    drawDeck(1, DECK_B_X, PITCH_B_X, s.deckB, amberVec, labelTexB, lcdTexB, artTexB, artUriB, artBitmapB, s.bassRms, s.ecoQuality)
  }

  private fun drawFloor(timeSec: Float, bass: Float, mid: Float, eco: Boolean) {
    val mesh = floorMesh ?: return
    GLES30.glUseProgram(floorProg)
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
    GLES30.glUniformMatrix4fv(floorMvpLoc, 1, false, mvpMatrix, 0)
    GLES30.glUniformMatrix4fv(floorModelLoc, 1, false, modelMatrix, 0)
    GLES30.glUniform1f(floorTimeLoc, timeSec)
    GLES30.glUniform1f(floorBassLoc, bass)
    GLES30.glUniform1f(floorMidLoc, mid)
    GLES30.glUniform1f(floorEcoLoc, if (eco) 1f else 0f)
    mesh.draw()
  }

  private fun drawChassis(bass: Float, eco: Boolean) {
    // 4 corner rubber feet
    val fx = CHASSIS_W * 0.5f - 0.36f
    val fz = CHASSIS_D * 0.5f - 0.28f
    drawMetallicBox(footMesh, -fx, 0.012f, -fz, footBaseColor, silverAccent, 0.15f, 0.85f, false, bass, eco)
    drawMetallicBox(footMesh, fx, 0.012f, -fz, footBaseColor, silverAccent, 0.15f, 0.85f, false, bass, eco)
    drawMetallicBox(footMesh, -fx, 0.012f, fz, footBaseColor, silverAccent, 0.15f, 0.85f, false, bass, eco)
    drawMetallicBox(footMesh, fx, 0.012f, fz, footBaseColor, silverAccent, 0.15f, 0.85f, false, bass, eco)

    // Main brushed-aluminum controller body
    drawMetallicBox(chassisMesh, 0f, 0.12f, 0f, chassisBaseColor, silverAccent, 0.72f, 0.34f, true, bass, eco)

    // Sloped front trim lip
    chassisFrontLipMesh?.let { lip ->
      Matrix.setIdentityM(tmpMatrix, 0)
      Matrix.translateM(tmpMatrix, 0, 0f, 0.14f, CHASSIS_D * 0.5f + 0.01f)
      Matrix.rotateM(tmpMatrix, 0, 26f, 1f, 0f, 0f)
      drawMetallicWithModel(lip, tmpMatrix, chassisTrimColor, silverAccent, 0.65f, 0.38f, false, bass, eco)
    }

    // Center darker mixer faceplate + divider trim strips
    drawMetallicBox(mixerPlateMesh, 0f, DECK_TOP_Y + 0.002f, 0f, mixerPlateColor, silverAccent, 0.68f, 0.38f, true, bass, eco)
    drawMetallicBox(rearDividerMesh, -0.73f, DECK_TOP_Y + 0.005f, 0.02f, cyanVec, cyanVec, 0.5f, 0.25f, false, bass, eco)
    drawMetallicBox(rearDividerMesh, 0.73f, DECK_TOP_Y + 0.005f, 0.02f, amberVec, amberVec, 0.5f, 0.25f, false, bass, eco)

    // Glowing side LED rails (Cyan left, Amber right)
    sideLedRailMesh?.let { rail ->
      val boost = (0.68f + bass * 0.30f).coerceIn(0.6f, 1f)
      setGlow(cyanVec, boost)
      drawGlowMesh(rail, -CHASSIS_W * 0.5f - 0.008f, 0.13f, 0f, 0f, glowColor4, 1f, false)
      setGlow(amberVec, boost)
      drawGlowMesh(rail, CHASSIS_W * 0.5f + 0.008f, 0.13f, 0f, 0f, glowColor4, 1f, false)
    }
  }

  private fun drawCenterMixer(s: Stage3DState) {
    val bass = s.bassRms
    val eco = s.ecoQuality

    // Channel A & B 5-knob columns: GAIN, HI, MID, LO, FLT
    drawMixerChannelKnobs(MIXER_CH_A_X, s.deckA, cyanVec, bass, eco)
    drawMixerChannelKnobs(MIXER_CH_B_X, s.deckB, amberVec, bass, eco)

    // Master Volume knob (center-top)
    val masterNorm = (s.masterVolume / 1.2f).coerceIn(0f, 1f)
    val masterDeg = 135f - masterNorm * 270f
    drawRotaryKnob3D(0f, KNOB_GAIN_Z, masterDeg, silverAccent, isMaster = true, bass = bass, eco = eco)

    // Dual 8-segment 3D LED VU towers
    drawVuTower(-0.075f, s.masterRmsL, s.masterPeakL)
    drawVuTower(0.075f, s.masterRmsR, s.masterPeakR)

    // Channel A & B volume faders
    drawVerticalFader(MIXER_CH_A_X, CH_FADER_Z_TOP, CH_FADER_Z_BOT, s.deckA.volume, cyanVec, chSlotMesh, false, bass, eco)
    drawVerticalFader(MIXER_CH_B_X, CH_FADER_Z_TOP, CH_FADER_Z_BOT, s.deckB.volume, amberVec, chSlotMesh, false, bass, eco)

    // Horizontal Crossfader
    cfSlotMesh?.let { slot ->
      drawMetallicBox(slot, 0f, DECK_TOP_Y + 0.009f, CF_Z, faderSlotColor, silverAccent, 0.2f, 0.7f, false, bass, eco)
    }
    val cfX = s.crossfader.coerceIn(-1f, 1f) * CF_HALF_TRAVEL
    cfCapMesh?.let { cap ->
      drawMetallicBox(cap, cfX, DECK_TOP_Y + 0.036f, CF_Z, faderCapColor, silverAccent, 0.86f, 0.22f, false, bass, eco)
    }
    // Center crossfader detent indicator
    if (abs(s.crossfader) <= 0.03f) {
      setGlow(greenLed, 0.95f)
      detentLedMesh?.let { led ->
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, DECK_TOP_Y + 0.014f, CF_Z + 0.105f)
        Matrix.scaleM(modelMatrix, 0, 0.4f, 1f, 1f)
        drawGlowWithModel(led, modelMatrix, glowColor4)
      }
    }
  }

  private fun drawMixerChannelKnobs(
    cx: Float,
    deck: Deck3DSnapshot,
    accent: FloatArray,
    bass: Float,
    eco: Boolean,
  ) {
    // Gain: 0..2, unity 1.0 -> 0 deg
    val gainNorm = (deck.gain / 2.0f).coerceIn(0f, 1f)
    drawRotaryKnob3D(cx, KNOB_GAIN_Z, 135f - gainNorm * 270f, accent, false, bass, eco)

    // EQ HI/MID/LO: -24..+6 dB, 0 dB sits at 12 o'clock (0 deg)
    fun eqToDeg(db: Float): Float {
      val norm = if (db <= 0f) (db + 24f) / 48f else 0.5f + (db / 12f)
      return 135f - norm.coerceIn(0f, 1f) * 270f
    }
    drawRotaryKnob3D(cx, KNOB_HI_Z, eqToDeg(deck.eqHighDb), accent, false, bass, eco)
    drawRotaryKnob3D(cx, KNOB_MID_Z, eqToDeg(deck.eqMidDb), accent, false, bass, eco)
    drawRotaryKnob3D(cx, KNOB_LO_Z, eqToDeg(deck.eqLowDb), accent, false, bass, eco)

    // Filter: -1..+1, center 0 -> 0 deg
    val fltNorm = ((deck.filterKnob + 1f) * 0.5f).coerceIn(0f, 1f)
    drawRotaryKnob3D(cx, KNOB_FLT_Z, 135f - fltNorm * 270f, accent, false, bass, eco)
  }

  private fun drawRotaryKnob3D(
    x: Float,
    z: Float,
    angleDeg: Float,
    accent: FloatArray,
    isMaster: Boolean,
    bass: Float,
    eco: Boolean,
  ) {
    val body = (if (isMaster) masterKnobMesh else knobMesh) ?: return
    val ptr = (if (isMaster) masterPointerMesh else knobPointerMesh) ?: return
    val h = if (isMaster) 0.10f else 0.086f
    val r = if (isMaster) MASTER_KNOB_RADIUS else KNOB_RADIUS

    // Knob cylinder
    drawMetallicBox(body, x, DECK_TOP_Y + h * 0.5f + 0.008f, z, knobBodyColor, accent, 0.72f, 0.34f, false, bass, eco)

    // Subtle bezel LED arc around base (channel knobs only)
    if (!isMaster) {
      knobRingMesh?.let { ring ->
        setGlow(accent, 0.38f)
        drawGlowMesh(ring, x, DECK_TOP_Y + 0.015f, z, 0f, glowColor4, 1f, false)
      }
    }

    // Rotating pointer bar on top face
    Matrix.setIdentityM(tmpMatrix, 0)
    Matrix.translateM(tmpMatrix, 0, x, DECK_TOP_Y + h + 0.012f, z)
    Matrix.rotateM(tmpMatrix, 0, angleDeg, 0f, 1f, 0f)
    Matrix.translateM(tmpMatrix, 0, 0f, 0f, -r * 0.36f)
    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, tmpMatrix, 0)
    setGlow(if (abs(angleDeg) < 6f) silverAccent else accent, 0.96f)
    drawGlowWithModel(ptr, tmpMatrix, glowColor4)
  }

  private fun drawVuTower(x: Float, rms: Float, peak: Float) {
    val brick = vuBrickMesh ?: return
    val zTop = -0.52f
    val zBot = 0.14f
    val level = (rms * 1.45f).coerceIn(0f, 1f)
    val peakLevel = peak.coerceIn(0f, 1f)
    for (i in 0 until 8) {
      val frac = (i + 1) / 8f
      val z = zBot + (zTop - zBot) * (i / 7f)
      val lit = level >= frac - 0.07f
      val isPeak = peakLevel >= frac - 0.05f && peakLevel < frac + 0.10f
      val col =
        when {
          !lit && !isPeak -> dimLed
          i >= 6 -> redLed
          i >= 4 -> amberVec
          else -> greenLed
        }
      setGlow(col, if (lit || isPeak) 0.95f else 0.55f)
      drawGlowMesh(brick, x, DECK_TOP_Y + 0.018f, z, 0f, glowColor4, 1f, false)
    }
  }

  private fun drawVerticalFader(
    x: Float,
    zTop: Float,
    zBot: Float,
    value01: Float,
    accent: FloatArray,
    slotMesh: GlMesh?,
    isPitch: Boolean,
    bass: Float,
    eco: Boolean,
  ) {
    val zMid = (zTop + zBot) * 0.5f
    slotMesh?.let { slot ->
      drawMetallicBox(slot, x, DECK_TOP_Y + 0.008f, zMid, faderSlotColor, accent, 0.2f, 0.75f, false, bass, eco)
    }
    // Center detent LED on pitch fader
    if (isPitch) {
      val atCenter = abs(value01 - 0.5f) < 0.018f
      setGlow(if (atCenter) greenLed else dimLed, if (atCenter) 0.95f else 0.45f)
      detentLedMesh?.let { led ->
        drawGlowMesh(led, x, DECK_TOP_Y + 0.013f, zMid, 0f, glowColor4, 1f, false)
      }
    }
    val capZ = if (isPitch) {
      zTop + value01.coerceIn(0f, 1f) * (zBot - zTop)
    } else {
      zBot - value01.coerceIn(0f, 1f) * (zBot - zTop)
    }
    faderCapMesh?.let { cap ->
      drawMetallicBox(cap, x, DECK_TOP_Y + 0.036f, capZ, faderCapColor, accent, 0.85f, 0.24f, false, bass, eco)
    }
    // Thin glowing center line on top of fader cap
    detentLedMesh?.let { line ->
      setGlow(accent, 0.95f)
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, x, DECK_TOP_Y + 0.064f, capZ)
      Matrix.scaleM(modelMatrix, 0, 0.72f, 0.5f, 0.45f)
      drawGlowWithModel(line, modelMatrix, glowColor4)
    }
  }

  private fun drawDeck(
    deckIndex: Int,
    deckX: Float,
    pitchX: Float,
    deck: Deck3DSnapshot,
    accent: FloatArray,
    labelTex: LabelTextureRenderer?,
    lcdTex: LcdScreenTextureRenderer?,
    artTex: AlbumArtTextureUploader?,
    artUri: String?,
    artBitmap: Bitmap?,
    bass: Float,
    eco: Boolean,
  ) {
    // 1. Platter metallic base cylinder
    drawMetallicBox(platterBaseMesh, deckX, DECK_TOP_Y + 0.031f, PLATTER_Z, platterBaseColor, accent, 0.84f, 0.24f, false, bass, eco)

    // 2. Vinyl surface with real album art blended underneath grooves & strobe dots
    val hasArt =
      if (artTex != null && artUri != null && artUri == deck.trackUri) {
        artTex.updateIfNeeded(artUri, artBitmap)
      } else {
        false
      }
    vinylDiscMesh?.let { mesh ->
      GLES30.glUseProgram(vinylProg)
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, deckX, PLATTER_Y, PLATTER_Z)
      Matrix.rotateM(modelMatrix, 0, -deck.platterAngleDeg, 0f, 1f, 0f)
      Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
      GLES30.glUniformMatrix4fv(vinylMvpLoc, 1, false, mvpMatrix, 0)
      GLES30.glUniformMatrix4fv(vinylModelLoc, 1, false, modelMatrix, 0)
      GLES30.glUniform3fv(vinylAccentLoc, 1, accent, 0)
      GLES30.glUniform3fv(vinylCamPosLoc, 1, camPos, 0)
      GLES30.glUniform1f(vinylBassLoc, bass)
      GLES30.glUniform1f(vinylPlayingLoc, if (deck.isPlaying) 1f else 0f)
      GLES30.glUniform1f(vinylEcoLoc, if (eco) 1f else 0f)
      GLES30.glUniform1f(vinylHasArtLoc, if (hasArt) 1f else 0f)
      if (hasArt && artTex != null) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, artTex.textureHandle())
        GLES30.glUniform1i(vinylArtTexLoc, 0)
      }
      mesh.draw()
    }

    // 3. Spinning compact center label badge
    if (labelTex != null && labelDiscMesh != null) {
      labelTex.updateIfNeeded(deck.title, deck.bpm, deck.musicalKey, deck.remainingSeconds, deck.isLoaded)
      val texId = labelTex.ensureTexture()
      GLES30.glUseProgram(texProg)
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, deckX, PLATTER_Y + 0.004f, PLATTER_Z)
      Matrix.rotateM(modelMatrix, 0, -deck.platterAngleDeg, 0f, 1f, 0f)
      Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
      GLES30.glUniformMatrix4fv(texMvpLoc, 1, false, mvpMatrix, 0)
      GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
      GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
      GLES30.glUniform1i(texSamplerLoc, 0)
      labelDiscMesh?.draw()
    }

    // 4. Recessed glowing LED progress ring encircling the platter
    ledRingMesh?.let { mesh ->
      setGlow(accent, 0.94f)
      drawGlowMesh(mesh, deckX, DECK_TOP_Y + 0.014f, PLATTER_Z, 0f, glowColor4, deck.progressFraction.coerceIn(0f, 1f), true)
    }

    // 5. Subtle floor bass glow halo
    if (!eco) {
      haloRingMesh?.let { mesh ->
        val pulse = 0.10f + bass * 0.28f + deck.rms * 0.18f
        setGlow(accent, pulse.coerceIn(0.05f, 0.45f))
        drawGlowMesh(mesh, deckX, 0.025f, PLATTER_Z, 0f, glowColor4, 1f, false, additive = true)
      }
    }

    // 6. 4 recessed bezel stem status LEDs (replaces old floating wireframe arcs)
    drawStemLeds(deckX, deck)

    // 7. Articulated 3D symmetrical S-tonearm (rear-inner space, clear of outer pitch faders)
    drawTonearm(deckIndex, deckX, deck, accent, bass, eco)

    // 8. Angled backlit rear LCD screen with real waveform peaks
    drawDeckLcd(deckX, deck, lcdTex, accent, bass, eco)

    // 9. Outer pitch fader with center 0% detent LED
    drawVerticalFader(pitchX, PITCH_Z_TOP, PITCH_Z_BOT, pitchToFrac(deck.pitchRate), accent, pitchSlotMesh, true, bass, eco)

    // 10. 4 glowing Hot Cue pads
    for (slot in 0..3) {
      val px = deckX + (slot - 1.5f) * 0.29f
      val isSet = (deck.hotCueSetMask and (1 shl slot)) != 0
      val isPressed = pressedHotCueDeck == deckIndex && pressedHotCueSlot == slot
      val depress = if (isPressed) 0.018f else 0f
      val cueColor = hotCueColors[slot]
      drawMetallicBox(hotCuePadMesh, px, DECK_TOP_Y + 0.021f - depress, HOT_CUE_Z, padBodyOffColor, cueColor, 0.4f, 0.55f, false, bass, eco)
      hotCueTopMesh?.let { top ->
        val alpha = if (isPressed) 1.0f else if (isSet) 0.88f else 0.20f
        setGlow(if (isSet || isPressed) cueColor else dimLed, alpha)
        drawGlowMesh(top, px, DECK_TOP_Y + 0.044f - depress, HOT_CUE_Z, 0f, glowColor4, 1f, false)
      }
    }

    // 11. 3 physical glowing transport buttons (SYNC, CUE, PLAY)
    drawTransportButton(deckIndex, deckX - 0.36f, TransportKind.SYNC, deck.isSynced, accent, bass, eco)
    drawTransportButton(deckIndex, deckX, TransportKind.CUE, deck.isLoaded, amberVec, bass, eco)
    drawTransportButton(deckIndex, deckX + 0.36f, TransportKind.PLAY, deck.isPlaying, if (deck.isPlaying) greenLed else accent, bass, eco)
  }

  private fun drawStemLeds(deckX: Float, deck: Deck3DSnapshot) {
    val mesh = stemLedMesh ?: return
    stemActiveFlags[0] = deck.stemVocals
    stemActiveFlags[1] = deck.stemDrums
    stemActiveFlags[2] = deck.stemBass
    stemActiveFlags[3] = deck.stemMelody
    val dir = if (deckX < 0f) -1f else 1f
    val startX = deckX + dir * 0.56f
    for (i in 0 until 4) {
      val on = stemActiveFlags[i]
      val lx = startX + dir * (i * 0.08f)
      val lz = -0.82f + (i * 0.055f)
      setGlow(if (on) stemColors[i] else dimLed, if (on) 0.90f else 0.35f)
      drawGlowMesh(mesh, lx, DECK_TOP_Y + 0.012f, lz, 0f, glowColor4, 1f, false)
    }
  }

  private fun drawTransportButton(
    deckIndex: Int,
    x: Float,
    kind: TransportKind,
    active: Boolean,
    ledColor: FloatArray,
    bass: Float,
    eco: Boolean,
  ) {
    val isPressed = pressedDeckTransport == deckIndex && pressedTransportKind == kind
    val depress = if (isPressed) 0.022f else 0f
    drawMetallicBox(transportBtnMesh, x, DECK_TOP_Y + 0.027f - depress, TRANSPORT_Z, padBodyOffColor, ledColor, 0.5f, 0.45f, false, bass, eco)
    transportTopMesh?.let { top ->
      val alpha =
        when {
          isPressed -> 1.0f
          active && kind == TransportKind.PLAY -> 0.96f
          active && kind == TransportKind.SYNC -> 0.90f
          active && kind == TransportKind.CUE -> 0.48f
          else -> 0.16f
        }
      setGlow(if (active || isPressed) ledColor else dimLed, alpha)
      drawGlowMesh(top, x, DECK_TOP_Y + 0.056f - depress, TRANSPORT_Z, 0f, glowColor4, 1f, false)
    }
  }

  private fun drawDeckLcd(
    deckX: Float,
    deck: Deck3DSnapshot,
    lcdTex: LcdScreenTextureRenderer?,
    accent: FloatArray,
    bass: Float,
    eco: Boolean,
  ) {
    val bezel = lcdBezelMesh ?: return
    val quad = lcdQuadMesh ?: return

    Matrix.setIdentityM(tmpMatrix, 0)
    Matrix.translateM(tmpMatrix, 0, deckX, 0.43f, -1.14f)
    Matrix.rotateM(tmpMatrix, 0, -30f, 1f, 0f, 0f)

    drawMetallicWithModel(bezel, tmpMatrix, lcdBezelBaseColor, accent, 0.78f, 0.30f, true, bass, eco)

    if (lcdTex != null) {
      lcdTex.updateIfNeeded(
        title = deck.title,
        bpm = deck.bpm,
        key = deck.musicalKey,
        progress = deck.progressFraction,
        remainingSec = deck.remainingSeconds,
        isLoaded = deck.isLoaded,
        waveformPeaks = deck.waveformPeaks,
      )
      val texId = lcdTex.ensureTexture()
      Matrix.translateM(screenModel, 0, tmpMatrix, 0, 0f, 0f, 0.043f)
      Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, screenModel, 0)
      GLES30.glUseProgram(lcdProg)
      GLES30.glUniformMatrix4fv(lcdMvpLoc, 1, false, mvpMatrix, 0)
      GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
      GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
      GLES30.glUniform1i(lcdSamplerLoc, 0)
      quad.draw()
    }
  }

  private fun drawTonearm(
    deckIndex: Int,
    deckX: Float,
    deck: Deck3DSnapshot,
    accent: FloatArray,
    bass: Float,
    eco: Boolean,
  ) {
    val isLeft = deckIndex == 0
    val pivotX = if (isLeft) deckX + 0.78f else deckX - 0.78f
    val pivotY = DECK_TOP_Y + 0.12f
    val pivotZ = -0.76f

    drawMetallicBox(gimbalBaseMesh, pivotX, DECK_TOP_Y + 0.065f, pivotZ, gimbalBaseColor, accent, 0.80f, 0.30f, false, bass, eco)

    val prog = deck.progressFraction.coerceIn(0f, 1f)
    val swingDeg =
      if (deck.isPlaying) {
        if (isLeft) (-6f - prog * 18f) else (6f + prog * 18f)
      } else {
        if (isLeft) 10f else -10f
      }
    val liftDeg = if (deck.isPlaying) 0f else -6f

    Matrix.setIdentityM(tmpMatrix, 0)
    Matrix.translateM(tmpMatrix, 0, pivotX, pivotY, pivotZ)
    Matrix.rotateM(tmpMatrix, 0, swingDeg, 0f, 1f, 0f)
    Matrix.rotateM(tmpMatrix, 0, liftDeg, 1f, 0f, 0f)

    val tube = if (isLeft) tonearmTubeMeshL else tonearmTubeMeshR
    tube?.let { mesh ->
      drawMetallicWithModel(mesh, tmpMatrix, tubeBaseColor, accent, 0.92f, 0.20f, false, bass, eco)
    }

    counterweightMesh?.let { mesh ->
      Matrix.translateM(cwModel, 0, tmpMatrix, 0, 0f, 0.02f, -0.10f)
      Matrix.rotateM(cwModel, 0, 90f, 1f, 0f, 0f)
      drawMetallicWithModel(mesh, cwModel, cwBaseColor, accent, 0.85f, 0.35f, false, bass, eco)
    }

    headshellMesh?.let { mesh ->
      val tipX = if (isLeft) -0.14f else 0.14f
      Matrix.translateM(hsModel, 0, tmpMatrix, 0, tipX, -0.008f, 0.82f)
      Matrix.rotateM(hsModel, 0, if (isLeft) -14f else 14f, 0f, 1f, 0f)
      drawMetallicWithModel(mesh, hsModel, accent, accent, 0.65f, 0.28f, false, bass, eco)
    }
  }

  private fun setGlow(rgb: FloatArray, alpha: Float) {
    glowColor4[0] = rgb[0]
    glowColor4[1] = rgb[1]
    glowColor4[2] = rgb[2]
    glowColor4[3] = alpha
  }

  private fun drawMetallicBox(
    mesh: GlMesh?,
    tx: Float,
    ty: Float,
    tz: Float,
    baseColor: FloatArray,
    accent: FloatArray,
    metallic: Float,
    roughness: Float,
    brushed: Boolean,
    bass: Float,
    eco: Boolean,
  ) {
    if (mesh == null) return
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.translateM(modelMatrix, 0, tx, ty, tz)
    drawMetallicWithModel(mesh, modelMatrix, baseColor, accent, metallic, roughness, brushed, bass, eco)
  }

  private fun drawMetallicWithModel(
    mesh: GlMesh,
    model: FloatArray,
    baseColor: FloatArray,
    accent: FloatArray,
    metallic: Float,
    roughness: Float,
    brushed: Boolean,
    bass: Float,
    eco: Boolean,
  ) {
    GLES30.glUseProgram(metalProg)
    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0)
    GLES30.glUniformMatrix4fv(metalMvpLoc, 1, false, mvpMatrix, 0)
    GLES30.glUniformMatrix4fv(metalModelLoc, 1, false, model, 0)
    GLES30.glUniform3fv(metalBaseColorLoc, 1, baseColor, 0)
    GLES30.glUniform3fv(metalAccentColorLoc, 1, accent, 0)
    GLES30.glUniform3fv(metalCamPosLoc, 1, camPos, 0)
    GLES30.glUniform1f(metalMetallicLoc, metallic)
    GLES30.glUniform1f(metalRoughnessLoc, roughness)
    GLES30.glUniform1f(metalBrushedLoc, if (brushed) 1f else 0f)
    GLES30.glUniform1f(metalBassLoc, bass)
    GLES30.glUniform1f(metalEcoLoc, if (eco) 1f else 0f)
    mesh.draw()
  }

  private fun drawGlowMesh(
    mesh: GlMesh,
    tx: Float,
    ty: Float,
    tz: Float,
    rotY: Float,
    color: FloatArray,
    progress: Float,
    useProgress: Boolean,
    additive: Boolean = false,
  ) {
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.translateM(modelMatrix, 0, tx, ty, tz)
    if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
    drawGlowWithModel(mesh, modelMatrix, color, progress, useProgress, additive)
  }

  private fun drawGlowWithModel(
    mesh: GlMesh,
    model: FloatArray,
    color: FloatArray,
    progress: Float = 1f,
    useProgress: Boolean = false,
    additive: Boolean = false,
  ) {
    if (additive) {
      GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
      GLES30.glDepthMask(false)
    }
    GLES30.glUseProgram(glowProg)
    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0)
    GLES30.glUniformMatrix4fv(glowMvpLoc, 1, false, mvpMatrix, 0)
    GLES30.glUniform4fv(glowColorLoc, 1, color, 0)
    GLES30.glUniform1f(glowProgressLoc, progress)
    GLES30.glUniform1f(glowUseProgressLoc, if (useProgress) 1f else 0f)
    mesh.draw()
    if (additive) {
      GLES30.glDepthMask(true)
      GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
    }
  }
}
