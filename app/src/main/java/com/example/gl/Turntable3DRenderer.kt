package com.example.gl

import android.graphics.Color
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class CameraPreset(
  val label: String,
  val yawDeg: Float,
  val pitchDeg: Float,
  val distance: Float,
  val targetY: Float,
) {
  TOP("TOP", 0f, 82f, 5.45f, -0.06f),
  DJ("DJ", 0f, 38f, 5.4f, 0.14f),
  HERO("HERO", -20f, 19f, 5.1f, 0.24f),
  LOCK("LOCK", 0f, 38f, 5.4f, 0.14f),
}

data class Deck3DSnapshot(
  val title: String = "DECK",
  val bpm: Float? = null,
  val musicalKey: String? = null,
  val progressFraction: Float = 0f,
  val remainingSeconds: Float = 0f,
  val platterAngleDeg: Float = 0f,
  val isLoaded: Boolean = false,
  val isPlaying: Boolean = false,
  val rms: Float = 0f,
  val stemVocals: Boolean = true,
  val stemDrums: Boolean = true,
  val stemBass: Boolean = true,
  val stemMelody: Boolean = true,
)

data class Stage3DState(
  val deckA: Deck3DSnapshot = Deck3DSnapshot(),
  val deckB: Deck3DSnapshot = Deck3DSnapshot(),
  val bassRms: Float = 0f,
  val midRms: Float = 0f,
  val highRms: Float = 0f,
  val crossfader: Float = 0f,
  val ecoQuality: Boolean = false,
  val cameraPreset: CameraPreset = CameraPreset.DJ,
)

/**
 * Real-time OpenGL ES 3.0 renderer for the DeckLab floating dual-turntable studio stage.
 * - Beveled brushed aluminum chassis plinths + center mixer bridge
 * - Procedural grooved vinyl platters with spinning strobe dots & dynamic Canvas labels
 * - Articulated 3D metallic S-tonearms tracking playback progress and lifting when paused
 * - 4 orbiting holographic Stem Rings per deck reacting to stem toggles and live energy
 * - Beat-reactive reflective obsidian studio floor with expanding bass light waves
 * - Raycast plane intersection for direct 3D vinyl scratching / nudging
 */
class Turntable3DRenderer : GLSurfaceView.Renderer {

  @Volatile var state: Stage3DState = Stage3DState()

  private var width = 1
  private var height = 1
  private var startTimeMs = System.currentTimeMillis()
  private var lastFrameNs = System.nanoTime()
  private var lastFrameMs = System.currentTimeMillis()

  // Camera spherical coordinates (smoothly interpolated toward target)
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
  private val bridgeBaseColor = floatArrayOf(0.08f, 0.10f, 0.13f)
  private val bridgeAccent = floatArrayOf(0.65f, 0.72f, 0.85f)
  private val plinthBaseColor = floatArrayOf(0.09f, 0.11f, 0.15f)
  private val platterBaseColor = floatArrayOf(0.16f, 0.19f, 0.24f)
  private val lcdBezelBaseColor = floatArrayOf(0.06f, 0.08f, 0.11f)
  private val gimbalBaseColor = floatArrayOf(0.22f, 0.26f, 0.32f)
  private val tubeBaseColor = floatArrayOf(0.76f, 0.80f, 0.86f)
  private val cwBaseColor = floatArrayOf(0.20f, 0.23f, 0.28f)

  // Shaders
  private var metalProg = 0
  private var vinylProg = 0
  private var texProg = 0
  private var lcdProg = 0
  private var glowProg = 0
  private var floorProg = 0

  // Cached uniform locations (zero driver string lookups per frame)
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
  private var plinthMesh: GlMesh? = null
  private var bridgeMesh: GlMesh? = null
  private var platterBaseMesh: GlMesh? = null
  private var vinylDiscMesh: GlMesh? = null
  private var labelDiscMesh: GlMesh? = null
  private var ledRingMesh: GlMesh? = null
  private var haloRingMesh: GlMesh? = null
  private var stemArcMesh: GlMesh? = null
  private var gimbalBaseMesh: GlMesh? = null
  private var counterweightMesh: GlMesh? = null
  private var headshellMesh: GlMesh? = null
  private var tonearmTubeMesh: GlMesh? = null
  private var lcdBezelMesh: GlMesh? = null
  private var lcdQuadMesh: GlMesh? = null

  // Dynamic Center Label & Rear LCD Textures
  private var labelTexA: LabelTextureRenderer? = null
  private var labelTexB: LabelTextureRenderer? = null
  private var lcdTexA: LcdScreenTextureRenderer? = null
  private var lcdTexB: LcdScreenTextureRenderer? = null

  // Colors
  private val cyanVec = floatArrayOf(0.0f, 0.898f, 1.0f)
  private val amberVec = floatArrayOf(1.0f, 0.569f, 0.0f)
  private val stemColors =
    arrayOf(
      floatArrayOf(0.0f, 0.898f, 1.0f),   // Vocals - Cyan
      floatArrayOf(1.0f, 0.294f, 0.361f), // Drums - Coral Red
      floatArrayOf(0.180f, 0.902f, 0.651f), // Bass - Emerald
      floatArrayOf(0.690f, 0.294f, 1.0f), // Melody - Violet
    )

  // Deck world-space layout constants
  companion object {
    const val DECK_A_X = -1.42f
    const val DECK_B_X = 1.42f
    const val PLATTER_Y = 0.255f
    const val PLATTER_RADIUS = 0.96f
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
    targetYawDeg = (targetYawDeg - deltaX * 0.28f).coerceIn(-68f, 68f)
    targetPitchDeg = (targetPitchDeg + deltaY * 0.22f).coerceIn(10f, 84f)
    snapCameraImmediate = true
  }

  fun zoomCamera(scaleFactor: Float) {
    if (state.cameraPreset == CameraPreset.LOCK) return
    targetDist = (targetDist / scaleFactor).coerceIn(2.6f, 8.2f)
    snapCameraImmediate = true
  }

  /**
   * Zero-allocation raycast of a screen touch (px) against the horizontal platter disc plane.
   * Returns deckIndex (0 or 1) and writes angle (radians) into outAngleRad[0], or -1 on miss.
   */
  fun hitTestPlatterInto(touchX: Float, touchY: Float, outAngleRad: DoubleArray): Int {
    if (width <= 1 || height <= 1) return -1
    val ndcX = (2f * touchX / width) - 1f
    val ndcY = 1f - (2f * touchY / height)

    rayNearIn[0] = ndcX; rayNearIn[1] = ndcY; rayNearIn[2] = -1f; rayNearIn[3] = 1f
    rayFarIn[0] = ndcX; rayFarIn[1] = ndcY; rayFarIn[2] = 1f; rayFarIn[3] = 1f
    synchronized(invVpMatrix) {
      Matrix.multiplyMV(rayNearOut, 0, invVpMatrix, 0, rayNearIn, 0)
      Matrix.multiplyMV(rayFarOut, 0, invVpMatrix, 0, rayFarIn, 0)
    }
    if (rayNearOut[3] == 0f || rayFarOut[3] == 0f) return -1

    val invNw = 1f / rayNearOut[3]
    val invFw = 1f / rayFarOut[3]
    val nx = rayNearOut[0] * invNw
    val ny = rayNearOut[1] * invNw
    val nz = rayNearOut[2] * invNw
    val fx = rayFarOut[0] * invFw
    val fy = rayFarOut[1] * invFw
    val fz = rayFarOut[2] * invFw

    val dy = fy - ny
    if (kotlin.math.abs(dy) < 1e-5f) return -1
    val t = (PLATTER_Y - ny) / dy
    if (t < 0f) return -1

    val wx = nx + (fx - nx) * t
    val wz = nz + (fz - nz) * t
    val hitRadiusSq = PLATTER_RADIUS * PLATTER_RADIUS * 1.15f

    val dxA = wx - DECK_A_X
    if (dxA * dxA + wz * wz <= hitRadiusSq) {
      outAngleRad[0] = atan2(wz.toDouble(), dxA.toDouble())
      return 0
    }
    val dxB = wx - DECK_B_X
    if (dxB * dxB + wz * wz <= hitRadiusSq) {
      outAngleRad[0] = atan2(wz.toDouble(), dxB.toDouble())
      return 1
    }
    return -1
  }

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    GLES30.glClearColor(0.043f, 0.051f, 0.071f, 1.0f) // Obsidian #0B0D12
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

    floorMesh = MeshBuilder.createFloorQuad(10.0f)
    plinthMesh = MeshBuilder.createBox(2.26f, 0.14f, 2.38f)
    bridgeMesh = MeshBuilder.createBox(0.56f, 0.11f, 2.32f)
    platterBaseMesh = MeshBuilder.createCylinder(PLATTER_RADIUS + 0.02f, 0.08f, 64)
    vinylDiscMesh = MeshBuilder.createDisc(PLATTER_RADIUS, 64)
    labelDiscMesh = MeshBuilder.createDisc(PLATTER_RADIUS * 0.415f, 48)
    ledRingMesh = MeshBuilder.createTorusArc(PLATTER_RADIUS + 0.06f, 0.018f, -90f, 360f, 72, 10)
    haloRingMesh = MeshBuilder.createTorusArc(PLATTER_RADIUS + 0.16f, 0.04f, 0f, 360f, 64, 8)
    stemArcMesh = MeshBuilder.createTorusArc(PLATTER_RADIUS * 0.80f, 0.012f, -32f, 64f, 24, 8)

    gimbalBaseMesh = MeshBuilder.createCylinder(0.14f, 0.16f, 24)
    counterweightMesh = MeshBuilder.createCylinder(0.055f, 0.14f, 18)
    headshellMesh = MeshBuilder.createBox(0.065f, 0.028f, 0.18f)
    tonearmTubeMesh =
      MeshBuilder.createTubeAlongPath(
        listOf(
          floatArrayOf(0f, 0.02f, -0.14f),
          floatArrayOf(0f, 0.02f, 0.0f),
          floatArrayOf(-0.04f, 0.02f, 0.36f),
          floatArrayOf(-0.18f, 0.015f, 0.72f),
          floatArrayOf(-0.26f, 0.0f, 1.06f),
        ),
        radius = 0.016f,
        tubeSegs = 10,
      )

    lcdBezelMesh = MeshBuilder.createBox(1.94f, 0.48f, 0.09f)
    lcdQuadMesh = MeshBuilder.createScreenQuad(1.82f, 0.39f)

    labelTexA = LabelTextureRenderer(Color.parseColor("#00E5FF"), "A")
    labelTexB = LabelTextureRenderer(Color.parseColor("#FF9100"), "B")
    lcdTexA = LcdScreenTextureRenderer(Color.parseColor("#00E5FF"), "A")
    lcdTexB = LcdScreenTextureRenderer(Color.parseColor("#FF9100"), "B")
    startTimeMs = System.currentTimeMillis()
    lastFrameNs = System.nanoTime()
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
    this.width = width.coerceAtLeast(1)
    this.height = height.coerceAtLeast(1)
    GLES30.glViewport(0, 0, this.width, this.height)
    val aspect = this.width.toFloat() / this.height.toFloat()
    Matrix.perspectiveM(projMatrix, 0, 42f, aspect, 0.2f, 40f)
  }

  override fun onDrawFrame(gl: GL10?) {
    val s = state
    val nowMs = System.currentTimeMillis()

    // Throttle to ~30 fps in ECO quality mode to save battery on older phones.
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

    // Instant 1:1 tracking while user orbits/zooms; delta-time exponential smoothing on preset snaps.
    val camAlpha =
      if (snapCameraImmediate) {
        (1f - kotlin.math.exp(-36f * dtSec)).coerceIn(0f, 1f)
      } else {
        (1f - kotlin.math.exp(-13f * dtSec)).coerceIn(0f, 1f)
      }
    curYawDeg += (targetYawDeg - curYawDeg) * camAlpha
    curPitchDeg += (targetPitchDeg - curPitchDeg) * camAlpha
    curDist += (targetDist - curDist) * camAlpha
    curTargetY += (targetTargetY - curTargetY) * camAlpha

    // Subtle bass-reactive camera micro-breathing (capped gently so scratching stays rock-steady)
    val breath = if (s.ecoQuality) 0f else (s.bassRms.coerceIn(0f, 1f) * 0.055f)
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

    // 1. Reflective obsidian studio floor with beat-reactive waves
    drawFloor(timeSec, s.bassRms, s.midRms, s.ecoQuality)

    // 2. Center mixer bridge
    drawMetallicBox(
      mesh = bridgeMesh,
      tx = 0f, ty = 0.09f, tz = -0.08f,
      baseColor = bridgeBaseColor,
      accent = bridgeAccent,
      brushed = true,
      bass = s.bassRms,
      eco = s.ecoQuality,
    )

    // 3. Deck A (Cyan) & Deck B (Amber) floating turntables
    drawTurntable(DECK_A_X, s.deckA, cyanVec, labelTexA, lcdTexA, timeSec, s.bassRms, s.ecoQuality)
    drawTurntable(DECK_B_X, s.deckB, amberVec, labelTexB, lcdTexB, timeSec, s.bassRms, s.ecoQuality)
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

  private fun drawTurntable(
    deckX: Float,
    deck: Deck3DSnapshot,
    accent: FloatArray,
    labelTex: LabelTextureRenderer?,
    lcdTex: LcdScreenTextureRenderer?,
    timeSec: Float,
    bass: Float,
    eco: Boolean,
  ) {
    // Beveled brushed-aluminum plinth chassis hovering subtly above floor
    val floatY = if (eco) 0f else sin(timeSec * 1.4f + (if (deckX < 0f) 0f else 1.5f)) * 0.012f
    drawMetallicBox(
      mesh = plinthMesh,
      tx = deckX, ty = 0.12f + floatY, tz = -0.08f,
      baseColor = plinthBaseColor,
      accent = accent,
      brushed = true,
      bass = bass,
      eco = eco,
    )

    // Platter metallic side cylinder
    drawMetallicBox(
      mesh = platterBaseMesh,
      tx = deckX, ty = 0.21f + floatY, tz = 0f,
      baseColor = platterBaseColor,
      accent = accent,
      brushed = false,
      bass = bass,
      eco = eco,
    )

    // Procedural spinning vinyl disc surface
    vinylDiscMesh?.let { mesh ->
      GLES30.glUseProgram(vinylProg)
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, deckX, PLATTER_Y + floatY, 0f)
      Matrix.rotateM(modelMatrix, 0, -deck.platterAngleDeg, 0f, 1f, 0f)
      Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
      GLES30.glUniformMatrix4fv(vinylMvpLoc, 1, false, mvpMatrix, 0)
      GLES30.glUniformMatrix4fv(vinylModelLoc, 1, false, modelMatrix, 0)
      GLES30.glUniform3fv(vinylAccentLoc, 1, accent, 0)
      GLES30.glUniform3fv(vinylCamPosLoc, 1, camPos, 0)
      GLES30.glUniform1f(vinylBassLoc, bass)
      GLES30.glUniform1f(vinylPlayingLoc, if (deck.isPlaying) 1f else 0f)
      GLES30.glUniform1f(vinylEcoLoc, if (eco) 1f else 0f)
      mesh.draw()
    }

    // Dynamic center label texture rotating with vinyl
    if (labelTex != null && labelDiscMesh != null) {
      labelTex.updateIfNeeded(deck.title, deck.bpm, deck.musicalKey, deck.remainingSeconds, deck.isLoaded)
      val texId = labelTex.ensureTexture()
      GLES30.glUseProgram(texProg)
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, deckX, PLATTER_Y + 0.004f + floatY, 0f)
      Matrix.rotateM(modelMatrix, 0, -deck.platterAngleDeg, 0f, 1f, 0f)
      Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
      GLES30.glUniformMatrix4fv(texMvpLoc, 1, false, mvpMatrix, 0)
      GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
      GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
      GLES30.glUniform1i(texSamplerLoc, 0)
      labelDiscMesh?.draw()
    }

    // Dynamic glowing LED progress ring encircling the platter
    ledRingMesh?.let { mesh ->
      glowColor4[0] = accent[0]
      glowColor4[1] = accent[1]
      glowColor4[2] = accent[2]
      glowColor4[3] = 0.92f
      drawGlowMesh(
        mesh = mesh,
        tx = deckX, ty = 0.22f + floatY, tz = 0f,
        rotY = 0f,
        color = glowColor4,
        progress = deck.progressFraction.coerceIn(0f, 1f),
        useProgress = true,
      )
    }

    // Volumetric-style bass glow halo underneath platter
    if (!eco) {
      haloRingMesh?.let { mesh ->
        val pulse = 0.14f + bass * 0.34f + deck.rms * 0.24f
        glowColor4[0] = accent[0]
        glowColor4[1] = accent[1]
        glowColor4[2] = accent[2]
        glowColor4[3] = pulse.coerceIn(0.05f, 0.55f)
        drawGlowMesh(
          mesh = mesh,
          tx = deckX, ty = 0.04f, tz = 0f,
          rotY = 0f,
          color = glowColor4,
          progress = 1f,
          useProgress = false,
          additive = true,
        )
      }
    }

    // Articulated 3D metallic S-tonearm (pivots inward with progress, lifts when paused)
    drawTonearm(deckX, floatY, deck, accent, bass, eco)

    // Angled backlit rear LCD deck readout screen
    drawDeckLcd(deckX, floatY, deck, lcdTex, accent, bass, eco)

    // Floating 3D Holographic Stem Rings (4 segmented glowing arcs: Vocals, Drums, Bass, Melody)
    drawHolographicStemRings(deckX, floatY, deck, timeSec, bass, eco)
  }

  private fun drawDeckLcd(
    deckX: Float,
    floatY: Float,
    deck: Deck3DSnapshot,
    lcdTex: LcdScreenTextureRenderer?,
    accent: FloatArray,
    bass: Float,
    eco: Boolean,
  ) {
    val bezel = lcdBezelMesh ?: return
    val quad = lcdQuadMesh ?: return

    Matrix.setIdentityM(tmpMatrix, 0)
    Matrix.translateM(tmpMatrix, 0, deckX, 0.39f + floatY, -1.16f)
    Matrix.rotateM(tmpMatrix, 0, -26f, 1f, 0f, 0f)

    drawMetallicWithModel(
      mesh = bezel,
      model = tmpMatrix,
      baseColor = lcdBezelBaseColor,
      accent = accent,
      metallic = 0.78f,
      roughness = 0.30f,
      brushed = true,
      bass = bass,
      eco = eco,
    )

    if (lcdTex != null) {
      lcdTex.updateIfNeeded(
        title = deck.title,
        bpm = deck.bpm,
        key = deck.musicalKey,
        progress = deck.progressFraction,
        remainingSec = deck.remainingSeconds,
        isLoaded = deck.isLoaded,
      )
      val texId = lcdTex.ensureTexture()
      Matrix.translateM(screenModel, 0, tmpMatrix, 0, 0f, 0f, 0.048f)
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
    deckX: Float,
    floatY: Float,
    deck: Deck3DSnapshot,
    accent: FloatArray,
    bass: Float,
    eco: Boolean,
  ) {
    val pivotX = deckX + 0.86f
    val pivotY = 0.34f + floatY
    val pivotZ = -0.68f

    drawMetallicBox(
      mesh = gimbalBaseMesh,
      tx = pivotX, ty = 0.26f + floatY, tz = pivotZ,
      baseColor = gimbalBaseColor,
      accent = accent,
      brushed = false,
      bass = bass,
      eco = eco,
    )

    // Swing inward from outer groove (progress = 0) to inner groove (progress = 1).
    val swingDeg = -18f + deck.progressFraction.coerceIn(0f, 1f) * 26f
    // Lift subtly when paused or unloaded.
    val liftDeg = if (deck.isPlaying) 0f else -5.5f

    Matrix.setIdentityM(tmpMatrix, 0)
    Matrix.translateM(tmpMatrix, 0, pivotX, pivotY, pivotZ)
    Matrix.rotateM(tmpMatrix, 0, swingDeg, 0f, 1f, 0f)
    Matrix.rotateM(tmpMatrix, 0, liftDeg, 1f, 0f, 0f)

    // S-tube arm
    tonearmTubeMesh?.let { mesh ->
      drawMetallicWithModel(mesh, tmpMatrix, tubeBaseColor, accent, 0.92f, 0.20f, false, bass, eco)
    }

    // Counterweight cylinder behind pivot
    counterweightMesh?.let { mesh ->
      Matrix.translateM(cwModel, 0, tmpMatrix, 0, 0f, 0.02f, -0.14f)
      Matrix.rotateM(cwModel, 0, 90f, 1f, 0f, 0f)
      drawMetallicWithModel(mesh, cwModel, cwBaseColor, accent, 0.85f, 0.35f, false, bass, eco)
    }

    // Headshell & cartridge at tip of S-tube
    headshellMesh?.let { mesh ->
      Matrix.translateM(hsModel, 0, tmpMatrix, 0, -0.26f, -0.01f, 1.09f)
      Matrix.rotateM(hsModel, 0, -14f, 0f, 1f, 0f)
      drawMetallicWithModel(mesh, hsModel, accent, accent, 0.65f, 0.28f, false, bass, eco)
    }
  }

  private fun drawHolographicStemRings(
    deckX: Float,
    floatY: Float,
    deck: Deck3DSnapshot,
    timeSec: Float,
    bass: Float,
    eco: Boolean,
  ) {
    val mesh = stemArcMesh ?: return
    stemActiveFlags[0] = deck.stemVocals
    stemActiveFlags[1] = deck.stemDrums
    stemActiveFlags[2] = deck.stemBass
    stemActiveFlags[3] = deck.stemMelody
    val baseRot = timeSec * (if (deck.isPlaying) 18f else 6f) + (if (deckX < 0f) 0f else 45f)

    for (i in 0 until 4) {
      val on = stemActiveFlags[i]
      val col = stemColors[i]
      val hoverOffset = if (eco) 0.08f else (0.07f + i * 0.028f + sin(timeSec * 2.2f + i * 1.4f) * 0.014f + (if (on) bass * 0.045f else -0.025f))
      val alpha = if (on) (0.50f + bass * 0.30f).coerceIn(0.32f, 0.85f) else 0.08f
      val arcAngle = baseRot + i * 90f

      glowColor4[0] = col[0]
      glowColor4[1] = col[1]
      glowColor4[2] = col[2]
      glowColor4[3] = alpha
      drawGlowMesh(
        mesh = mesh,
        tx = deckX,
        ty = PLATTER_Y + floatY + hoverOffset,
        tz = 0f,
        rotY = arcAngle,
        color = glowColor4,
        progress = 1f,
        useProgress = false,
        additive = true,
      )
    }
  }

  private fun drawMetallicBox(
    mesh: GlMesh?,
    tx: Float, ty: Float, tz: Float,
    baseColor: FloatArray,
    accent: FloatArray,
    brushed: Boolean,
    bass: Float,
    eco: Boolean,
  ) {
    if (mesh == null) return
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.translateM(modelMatrix, 0, tx, ty, tz)
    drawMetallicWithModel(mesh, modelMatrix, baseColor, accent, 0.72f, 0.36f, brushed, bass, eco)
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
    tx: Float, ty: Float, tz: Float,
    rotY: Float,
    color: FloatArray,
    progress: Float,
    useProgress: Boolean,
    additive: Boolean = false,
  ) {
    if (additive) {
      GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
      GLES30.glDepthMask(false)
    }
    GLES30.glUseProgram(glowProg)
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.translateM(modelMatrix, 0, tx, ty, tz)
    if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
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
