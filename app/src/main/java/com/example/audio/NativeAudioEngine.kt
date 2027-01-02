package com.example.audio

/**
 * Hardware telemetry reported by the live Oboe stream.
 */
data class AudioEngineInfo(
  val sampleRate: Int = 48_000,
  val framesPerBurst: Int = 0,
  val bufferSizeFrames: Int = 0,
  val isLowLatency: Boolean = false,
  val isAAudio: Boolean = false,
  val isExclusive: Boolean = false,
  val isRunning: Boolean = false,
) {
  val latencyMs: Float
    get() =
      if (sampleRate > 0 && bufferSizeFrames > 0) {
        (bufferSizeFrames.toFloat() / sampleRate.toFloat()) * 1000f
      } else {
        0f
      }
}

/**
 * Snapshot of deck playback progress and VU meter peaks polled from native atomics.
 */
data class NativeDeckSnapshot(
  val progressFraction: Float = 0f,
  val positionSeconds: Float = 0f,
  val durationSeconds: Float = 0f,
  val isPlaying: Boolean = false,
  val peakL: Float = 0f,
  val peakR: Float = 0f,
  val rmsL: Float = 0f,
  val rmsR: Float = 0f,
  val ghostProgressFraction: Float = 0f,
  val slipDiverged: Boolean = false,
  val platterAngleDeg: Float = 0f,
  val touchToSoundMs: Float = -1f,
  val scratchActionMode: Int = 0,
  val scratchHeldSilent: Boolean = false,
)

data class MasterMeterSnapshot(
  val peakL: Float = 0f,
  val peakR: Float = 0f,
  val rmsL: Float = 0f,
  val rmsR: Float = 0f,
)

data class EnergyBandSnapshot(
  val bassRms: Float = 0f,
  val midRms: Float = 0f,
  val highRms: Float = 0f,
  val peakL: Float = 0f,
  val peakR: Float = 0f,
)

data class RecordingTelemetry(
  val elapsedSeconds: Float = 0f,
  val peakDb: Float = -96f,
  val clipped: Boolean = false,
)

/**
 * Kotlin JNI facade wrapping the real-time C++ Oboe AudioEngine.
 * Gracefully degrades if native library loading fails during JVM/Robolectric tests.
 */
class NativeAudioEngine {
  private var nativeHandle: Long = 0L
  private val deckTelemetryScratch = FloatArray(14)
  private val masterPeakScratch = FloatArray(2)
  private val masterMeterScratch = FloatArray(4)
  private val energyBandScratch = FloatArray(5)
  private val recTelemetryScratch = FloatArray(3)

  val isNativeAvailable: Boolean

  init {
    isNativeAvailable = libraryLoaded
    if (isNativeAvailable) {
      nativeHandle = nativeCreate()
    }
  }

  fun start(): Boolean {
    if (nativeHandle == 0L) return false
    return nativeStart(nativeHandle)
  }

  fun stop() {
    if (nativeHandle != 0L) {
      nativeStop(nativeHandle)
    }
  }

  fun release() {
    if (nativeHandle != 0L) {
      nativeStop(nativeHandle)
      nativeDestroy(nativeHandle)
      nativeHandle = 0L
    }
  }

  fun loadTrack(deckIndex: Int, pcmStereo: FloatArray, frameCount: Long, sampleRate: Int) {
    if (nativeHandle != 0L) {
      nativeLoadTrack(nativeHandle, deckIndex, pcmStereo, frameCount, sampleRate)
    }
  }

  fun beginTrackLoad(deckIndex: Int, sampleRate: Int, estimatedFrames: Long): Boolean {
    if (nativeHandle == 0L) return false
    return nativeBeginTrackLoad(nativeHandle, deckIndex, sampleRate, estimatedFrames)
  }

  fun appendTrackChunk(deckIndex: Int, chunk: FloatArray, floatCount: Int): Boolean {
    if (nativeHandle == 0L) return false
    return nativeAppendTrackChunk(nativeHandle, deckIndex, chunk, floatCount)
  }

  fun analyzeStagingTrack(deckIndex: Int): TrackAnalysisResult {
    if (nativeHandle == 0L) {
      return TrackAnalysisResult(bpm = null, beatOffsetMs = 0L, camelotKey = null, confidence = 0f)
    }
    val out = FloatArray(7) { -1f }
    nativeAnalyzeStagingTrack(nativeHandle, deckIndex, out)
    return parseAnalysisOutput(out)
  }

  private fun parseAnalysisOutput(out: FloatArray): TrackAnalysisResult {
    val bpm = out[0].takeIf { it in 50f..220f }
    val beatOffsetMs = out[1].coerceAtLeast(0f).toLong()
    val keyIdx = out[2].toInt()
    val confidence = out[3].coerceIn(0f, 1f)
    val energy = out[4].takeIf { it in 0f..1f }
    val introEndMs = out[5].takeIf { it >= 0f }?.toLong()
    val outroStartMs = out[6].takeIf { it >= 0f }?.toLong()
    return TrackAnalysisResult(
      bpm = bpm,
      beatOffsetMs = beatOffsetMs,
      camelotKey = CamelotWheel.fromKeyIndex(keyIdx),
      confidence = confidence,
      energy = energy,
      introEndMs = introEndMs,
      outroStartMs = outroStartMs,
    )
  }

  private external fun nativePublishTrackLoad(handle: Long, deckIndex: Int): Boolean

  fun publishTrackLoad(deckIndex: Int): Boolean =
    nativeHandle != 0L && nativePublishTrackLoad(nativeHandle, deckIndex)

  fun finishTrackLoad(deckIndex: Int): Long {
    if (nativeHandle == 0L) return 0L
    return nativeFinishTrackLoad(nativeHandle, deckIndex)
  }

  fun cancelTrackLoad(deckIndex: Int) {
    if (nativeHandle != 0L) {
      nativeCancelTrackLoad(nativeHandle, deckIndex)
    }
  }

  fun unloadTrack(deckIndex: Int) {
    if (nativeHandle != 0L) {
      nativeUnloadTrack(nativeHandle, deckIndex)
    }
  }

  fun setPlaying(deckIndex: Int, playing: Boolean) {
    if (nativeHandle != 0L) {
      nativeSetPlaying(nativeHandle, deckIndex, playing)
    }
  }

  fun cue(deckIndex: Int) {
    if (nativeHandle != 0L) {
      nativeCue(nativeHandle, deckIndex)
    }
  }

  fun seekFraction(deckIndex: Int, fraction: Float) {
    if (nativeHandle != 0L) {
      nativeSeekFraction(nativeHandle, deckIndex, fraction.coerceIn(0f, 1f))
    }
  }

  fun seekPositionMs(deckIndex: Int, positionMs: Double) {
    if (nativeHandle != 0L) {
      nativeSeekPositionMs(nativeHandle, deckIndex, positionMs.coerceAtLeast(0.0))
    }
  }

  fun nudgeMs(deckIndex: Int, deltaMs: Double) {
    if (nativeHandle != 0L) {
      nativeNudgeMs(nativeHandle, deckIndex, deltaMs)
    }
  }

  fun setGain(deckIndex: Int, gain: Float) {
    if (nativeHandle != 0L) {
      nativeSetGain(nativeHandle, deckIndex, gain.coerceIn(0f, 2.0f))
    }
  }

  fun setStems(deckIndex: Int, vocals: Boolean, drums: Boolean, bass: Boolean, melody: Boolean) {
    if (nativeHandle != 0L) {
      nativeSetStems(nativeHandle, deckIndex, vocals, drums, bass, melody)
    }
  }

  fun setRecording(recording: Boolean) {
    if (nativeHandle != 0L) {
      nativeSetRecording(nativeHandle, recording)
    }
  }

  fun readRecordedSamples(outArray: FloatArray): Int {
    if (nativeHandle == 0L) return 0
    return nativeReadRecordedSamples(nativeHandle, outArray)
  }

  fun readRecordingTelemetry(): RecordingTelemetry {
    if (nativeHandle == 0L) return RecordingTelemetry()
    nativeGetRecordingTelemetry(nativeHandle, recTelemetryScratch)
    return RecordingTelemetry(
      elapsedSeconds = recTelemetryScratch[0],
      peakDb = recTelemetryScratch[1],
      clipped = recTelemetryScratch[2] > 0.5f,
    )
  }

  fun setLoopRangeMs(deckIndex: Int, startMs: Double, endMs: Double, enabled: Boolean) {
    if (nativeHandle != 0L) {
      nativeSetLoopRangeMs(nativeHandle, deckIndex, startMs, endMs, enabled)
    }
  }

  fun clearLoop(deckIndex: Int) {
    if (nativeHandle != 0L) {
      nativeClearLoop(nativeHandle, deckIndex)
    }
  }

  // ---- Phase 4B: Real-Time FX Chain ----

  private external fun nativeSetFxExtra(handle: Long, deckIndex: Int, kind: Int, on: Boolean)

  fun setFxExtra(deckIndex: Int, kind: Int, on: Boolean) {
    if (nativeHandle != 0L) nativeSetFxExtra(nativeHandle, deckIndex, kind, on)
  }

  fun setFxEcho(deckIndex: Int, active: Boolean) {
    if (nativeHandle != 0L) nativeSetFxEcho(nativeHandle, deckIndex, active)
  }

  fun setFxReverb(deckIndex: Int, active: Boolean) {
    if (nativeHandle != 0L) nativeSetFxReverb(nativeHandle, deckIndex, active)
  }

  fun setFxFlanger(deckIndex: Int, active: Boolean) {
    if (nativeHandle != 0L) nativeSetFxFlanger(nativeHandle, deckIndex, active)
  }

  fun setFxTapeStop(deckIndex: Int, active: Boolean) {
    if (nativeHandle != 0L) nativeSetFxTapeStop(nativeHandle, deckIndex, active)
  }

  fun setFxWetDry(deckIndex: Int, wetDry: Float) {
    if (nativeHandle != 0L) nativeSetFxWetDry(nativeHandle, deckIndex, wetDry.coerceIn(0f, 1f))
  }

  fun setFxParam(deckIndex: Int, param: Float) {
    if (nativeHandle != 0L) nativeSetFxParam(nativeHandle, deckIndex, param.coerceIn(0f, 1f))
  }

  fun setFxBeatDivision(deckIndex: Int, divIndex: Int) {
    if (nativeHandle != 0L) nativeSetFxBeatDivision(nativeHandle, deckIndex, divIndex.coerceIn(0, 3))
  }

  fun setFxBpm(deckIndex: Int, bpm: Float) {
    if (nativeHandle != 0L) nativeSetFxBpm(nativeHandle, deckIndex, bpm.coerceIn(50f, 240f))
  }

  // ---- Phase 4B: True Slip Mode ----

  fun setSlipEnabled(deckIndex: Int, enabled: Boolean) {
    if (nativeHandle != 0L) nativeSetSlipEnabled(nativeHandle, deckIndex, enabled)
  }

  fun setSlipScratching(deckIndex: Int, active: Boolean) {
    if (nativeHandle != 0L) nativeSetSlipScratching(nativeHandle, deckIndex, active)
  }

  fun setSlipHotCueHeld(deckIndex: Int, held: Boolean, targetMs: Double) {
    if (nativeHandle != 0L) nativeSetSlipHotCueHeld(nativeHandle, deckIndex, held, targetMs.coerceAtLeast(0.0))
  }

  // ---- Stage 3: Vinyl Scratch Engine ----

  fun setScratchActive(deckIndex: Int, active: Boolean, eventUptimeNs: Long = 0L) {
    if (nativeHandle != 0L) nativeSetScratchActive(nativeHandle, deckIndex, active, eventUptimeNs)
  }

  fun setScratchVelocity(deckIndex: Int, rate: Float, eventUptimeNs: Long = 0L) {
    if (nativeHandle != 0L) nativeSetScratchVelocity(nativeHandle, deckIndex, rate.coerceIn(-6f, 6f), eventUptimeNs)
  }

  fun setOuterRingNudge(deckIndex: Int, rateDelta: Float) {
    if (nativeHandle != 0L) nativeSetOuterRingNudge(nativeHandle, deckIndex, rateDelta.coerceIn(-0.12f, 0.12f))
  }

  fun triggerBackspin(deckIndex: Int) {
    if (nativeHandle != 0L) nativeTriggerBackspin(nativeHandle, deckIndex)
  }

  fun triggerBrake(deckIndex: Int) {
    if (nativeHandle != 0L) nativeTriggerBrake(nativeHandle, deckIndex)
  }

  fun setScratchPattern(deckIndex: Int, mode: Int, bpm: Float) {
    if (nativeHandle != 0L) nativeSetScratchPattern(nativeHandle, deckIndex, mode, bpm)
  }

  // ---- Phase 4B: One-Shot Polyphonic Sampler ----

  fun loadSample(padIndex: Int, pcmStereo: FloatArray, frameCount: Long, sampleRate: Int) {
    if (nativeHandle != 0L) nativeLoadSample(nativeHandle, padIndex, pcmStereo, frameCount, sampleRate)
  }

  fun triggerSamplePad(padIndex: Int) {
    if (nativeHandle != 0L) nativeTriggerSamplePad(nativeHandle, padIndex)
  }

  fun setSamplerVolume(volume: Float) {
    if (nativeHandle != 0L) nativeSetSamplerVolume(nativeHandle, volume.coerceIn(0f, 1.5f))
  }

  fun readActiveSamplerMask(): Int {
    if (nativeHandle == 0L) return 0
    return nativeGetActiveSamplerMask(nativeHandle)
  }

  // ---- Phase 5: Energy Bands & Split-Audio Pre-Cueing ----

  fun readMasterEnergyBands(): EnergyBandSnapshot {
    if (nativeHandle == 0L) return EnergyBandSnapshot()
    nativeGetMasterEnergyBands(nativeHandle, energyBandScratch)
    return EnergyBandSnapshot(
      bassRms = energyBandScratch[0],
      midRms = energyBandScratch[1],
      highRms = energyBandScratch[2],
      peakL = energyBandScratch[3],
      peakR = energyBandScratch[4],
    )
  }

  fun setSplitCueMode(enabled: Boolean) {
    if (nativeHandle != 0L) nativeSetSplitCueMode(nativeHandle, enabled)
  }

  fun setHeadphoneCue(deckIndex: Int, enabled: Boolean) {
    if (nativeHandle != 0L) nativeSetHeadphoneCue(nativeHandle, deckIndex, enabled)
  }

  fun setCueMasterMix(mix: Float) {
    if (nativeHandle != 0L) nativeSetCueMasterMix(nativeHandle, mix.coerceIn(0f, 1f))
  }

  fun setKeyLock(deckIndex: Int, enabled: Boolean) {
    if (nativeHandle != 0L) {
      nativeSetKeyLock(nativeHandle, deckIndex, enabled)
    }
  }

  fun isKeyLockAvailable(): Boolean {
    if (nativeHandle == 0L) return false
    return nativeIsKeyLockAvailable(nativeHandle)
  }

  fun analyzeTrack(pcmStereo: FloatArray, frameCount: Long, sampleRate: Int): TrackAnalysisResult {
    if (!isNativeAvailable || frameCount <= 0L) {
      return TrackAnalysisResult(bpm = null, beatOffsetMs = 0L, camelotKey = null, confidence = 0f)
    }
    val out = FloatArray(7) { -1f }
    nativeAnalyzeTrack(pcmStereo, frameCount, sampleRate, out)
    return parseAnalysisOutput(out)
  }

  fun setVolume(deckIndex: Int, volume: Float) {
    if (nativeHandle != 0L) {
      nativeSetVolume(nativeHandle, deckIndex, volume.coerceIn(0f, 1.5f))
    }
  }

  fun setPitch(deckIndex: Int, rate: Float) {
    if (nativeHandle != 0L) {
      nativeSetPitch(nativeHandle, deckIndex, rate.coerceIn(0.5f, 2.0f))
    }
  }

  fun setEq(deckIndex: Int, lowDb: Float, midDb: Float, highDb: Float) {
    if (nativeHandle != 0L) {
      nativeSetEq(
        nativeHandle,
        deckIndex,
        lowDb.coerceIn(-24f, 6f),
        midDb.coerceIn(-24f, 6f),
        highDb.coerceIn(-24f, 6f),
      )
    }
  }

  fun setEq10Band(deckIndex: Int, bandIndex: Int, gainDb: Float) {
    if (nativeHandle != 0L) {
      nativeSetEq10Band(nativeHandle, deckIndex, bandIndex.coerceIn(0, 9), gainDb.coerceIn(-12f, 12f))
    }
  }

  fun setEq10Enabled(deckIndex: Int, enabled: Boolean) {
    if (nativeHandle != 0L) {
      nativeSetEq10Enabled(nativeHandle, deckIndex, enabled)
    }
  }

  fun setFilter(deckIndex: Int, amount: Float) {
    if (nativeHandle != 0L) {
      nativeSetFilter(nativeHandle, deckIndex, amount.coerceIn(-1f, 1f))
    }
  }

  fun setCrossfader(value: Float) {
    if (nativeHandle != 0L) {
      nativeSetCrossfader(nativeHandle, value.coerceIn(-1f, 1f))
    }
  }

  fun setMasterVolume(volume: Float) {
    if (nativeHandle != 0L) {
      nativeSetMasterVolume(nativeHandle, volume.coerceIn(0f, 1.5f))
    }
  }

  fun readDeckTelemetry(deckIndex: Int): NativeDeckSnapshot {
    if (nativeHandle == 0L) return NativeDeckSnapshot()
    nativeGetDeckTelemetry(nativeHandle, deckIndex, deckTelemetryScratch)
    return NativeDeckSnapshot(
      progressFraction = deckTelemetryScratch[0],
      positionSeconds = deckTelemetryScratch[1],
      durationSeconds = deckTelemetryScratch[2],
      isPlaying = deckTelemetryScratch[3] > 0.5f,
      peakL = deckTelemetryScratch[4],
      peakR = deckTelemetryScratch[5],
      rmsL = deckTelemetryScratch[6],
      rmsR = deckTelemetryScratch[7],
      ghostProgressFraction = deckTelemetryScratch[8],
      slipDiverged = deckTelemetryScratch[9] > 0.5f,
      platterAngleDeg = deckTelemetryScratch[10],
      touchToSoundMs = deckTelemetryScratch[11],
      scratchActionMode = deckTelemetryScratch[12].toInt(),
      scratchHeldSilent = deckTelemetryScratch[13] > 0.5f,
    )
  }

  fun readMasterPeaks(): Pair<Float, Float> {
    if (nativeHandle == 0L) return 0f to 0f
    nativeGetMasterPeaks(nativeHandle, masterPeakScratch)
    return masterPeakScratch[0] to masterPeakScratch[1]
  }

  fun readMasterMeters(): MasterMeterSnapshot {
    if (nativeHandle == 0L) return MasterMeterSnapshot()
    nativeGetMasterMeters(nativeHandle, masterMeterScratch)
    return MasterMeterSnapshot(
      peakL = masterMeterScratch[0],
      peakR = masterMeterScratch[1],
      rmsL = masterMeterScratch[2],
      rmsR = masterMeterScratch[3],
    )
  }

  fun getEngineInfo(isRunning: Boolean): AudioEngineInfo {
    if (nativeHandle == 0L) return AudioEngineInfo(isRunning = false)
    val info = nativeGetEngineInfo(nativeHandle) ?: return AudioEngineInfo(isRunning = isRunning)
    return AudioEngineInfo(
      sampleRate = info[0],
      framesPerBurst = info[1],
      bufferSizeFrames = info[2],
      isLowLatency = info[3] != 0,
      isAAudio = info[4] != 0,
      isExclusive = info[5] != 0,
      isRunning = isRunning,
    )
  }

  private external fun nativeCreate(): Long
  private external fun nativeDestroy(handle: Long)
  private external fun nativeStart(handle: Long): Boolean
  private external fun nativeStop(handle: Long)
  private external fun nativeLoadTrack(
    handle: Long,
    deckIndex: Int,
    pcmStereoArray: FloatArray,
    frameCount: Long,
    sampleRate: Int,
  )
  private external fun nativeBeginTrackLoad(
    handle: Long,
    deckIndex: Int,
    sampleRate: Int,
    estimatedFrames: Long,
  ): Boolean
  private external fun nativeAppendTrackChunk(
    handle: Long,
    deckIndex: Int,
    chunkArray: FloatArray,
    floatCount: Int,
  ): Boolean
  private external fun nativeAnalyzeStagingTrack(
    handle: Long,
    deckIndex: Int,
    outArray: FloatArray,
  )
  private external fun nativeFinishTrackLoad(handle: Long, deckIndex: Int): Long
  private external fun nativeCancelTrackLoad(handle: Long, deckIndex: Int)
  private external fun nativeUnloadTrack(handle: Long, deckIndex: Int)
  private external fun nativeSetPlaying(handle: Long, deckIndex: Int, playing: Boolean)
  private external fun nativeCue(handle: Long, deckIndex: Int)
  private external fun nativeSeekFraction(handle: Long, deckIndex: Int, fraction: Float)
  private external fun nativeSeekPositionMs(handle: Long, deckIndex: Int, positionMs: Double)
  private external fun nativeNudgeMs(handle: Long, deckIndex: Int, deltaMs: Double)
  private external fun nativeSetGain(handle: Long, deckIndex: Int, gain: Float)
  private external fun nativeSetStems(
    handle: Long,
    deckIndex: Int,
    vocals: Boolean,
    drums: Boolean,
    bass: Boolean,
    melody: Boolean,
  )
  private external fun nativeSetRecording(handle: Long, recording: Boolean)
  private external fun nativeReadRecordedSamples(handle: Long, outArray: FloatArray): Int
  private external fun nativeGetRecordingTelemetry(handle: Long, outArray: FloatArray)
  private external fun nativeSetLoopRangeMs(
    handle: Long,
    deckIndex: Int,
    startMs: Double,
    endMs: Double,
    enabled: Boolean,
  )
  private external fun nativeClearLoop(handle: Long, deckIndex: Int)
  private external fun nativeSetFxEcho(handle: Long, deckIndex: Int, active: Boolean)
  private external fun nativeSetFxReverb(handle: Long, deckIndex: Int, active: Boolean)
  private external fun nativeSetFxFlanger(handle: Long, deckIndex: Int, active: Boolean)
  private external fun nativeSetFxTapeStop(handle: Long, deckIndex: Int, active: Boolean)
  private external fun nativeSetFxWetDry(handle: Long, deckIndex: Int, wetDry: Float)
  private external fun nativeSetFxParam(handle: Long, deckIndex: Int, param: Float)
  private external fun nativeSetFxBeatDivision(handle: Long, deckIndex: Int, divIndex: Int)
  private external fun nativeSetFxBpm(handle: Long, deckIndex: Int, bpm: Float)
  private external fun nativeSetSlipEnabled(handle: Long, deckIndex: Int, enabled: Boolean)
  private external fun nativeSetSlipScratching(handle: Long, deckIndex: Int, active: Boolean)
  private external fun nativeSetSlipHotCueHeld(handle: Long, deckIndex: Int, held: Boolean, targetMs: Double)
  private external fun nativeSetScratchActive(handle: Long, deckIndex: Int, active: Boolean, eventUptimeNs: Long)
  private external fun nativeSetScratchVelocity(handle: Long, deckIndex: Int, rate: Float, eventUptimeNs: Long)
  private external fun nativeSetOuterRingNudge(handle: Long, deckIndex: Int, rateDelta: Float)
  private external fun nativeTriggerBackspin(handle: Long, deckIndex: Int)
  private external fun nativeTriggerBrake(handle: Long, deckIndex: Int)
  private external fun nativeSetScratchPattern(handle: Long, deckIndex: Int, mode: Int, bpm: Float)
  private external fun nativeLoadSample(
    handle: Long,
    padIndex: Int,
    pcmStereoArray: FloatArray,
    frameCount: Long,
    sampleRate: Int,
  )
  private external fun nativeTriggerSamplePad(handle: Long, padIndex: Int)
  private external fun nativeSetSamplerVolume(handle: Long, volume: Float)
  private external fun nativeGetActiveSamplerMask(handle: Long): Int
  private external fun nativeGetMasterEnergyBands(handle: Long, outArray: FloatArray)
  private external fun nativeSetSplitCueMode(handle: Long, enabled: Boolean)
  private external fun nativeSetHeadphoneCue(handle: Long, deckIndex: Int, enabled: Boolean)
  private external fun nativeSetCueMasterMix(handle: Long, mix: Float)
  private external fun nativeSetKeyLock(handle: Long, deckIndex: Int, enabled: Boolean)
  private external fun nativeIsKeyLockAvailable(handle: Long): Boolean
  private external fun nativeAnalyzeTrack(
    pcmStereoArray: FloatArray,
    frameCount: Long,
    sampleRate: Int,
    outArray: FloatArray,
  )
  private external fun nativeSetVolume(handle: Long, deckIndex: Int, volume: Float)
  private external fun nativeSetPitch(handle: Long, deckIndex: Int, rate: Float)
  private external fun nativeSetEq(
    handle: Long,
    deckIndex: Int,
    lowDb: Float,
    midDb: Float,
    highDb: Float,
  )
  private external fun nativeSetEq10Band(
    handle: Long,
    deckIndex: Int,
    bandIndex: Int,
    gainDb: Float,
  )
  private external fun nativeSetEq10Enabled(
    handle: Long,
    deckIndex: Int,
    enabled: Boolean,
  )
  private external fun nativeSetFilter(handle: Long, deckIndex: Int, amount: Float)
  private external fun nativeSetCrossfader(handle: Long, value: Float)
  private external fun nativeSetMasterVolume(handle: Long, volume: Float)
  private external fun nativeGetDeckTelemetry(handle: Long, deckIndex: Int, outArray: FloatArray)
  private external fun nativeGetMasterPeaks(handle: Long, outArray: FloatArray)
  private external fun nativeGetMasterMeters(handle: Long, outArray: FloatArray)
  private external fun nativeGetEngineInfo(handle: Long): IntArray?

  companion object {
    const val DECK_A = 0
    const val DECK_B = 1

    const val SCRATCH_NONE = 0
    const val SCRATCH_BACKSPIN = 1
    const val SCRATCH_BRAKE = 2
    const val SCRATCH_BABY = 3
    const val SCRATCH_CHIRP = 4
    const val SCRATCH_TRANSFORMER = 5

    private val libraryLoaded: Boolean =
      try {
        System.loadLibrary("decklab_audio")
        true
      } catch (_: UnsatisfiedLinkError) {
        false
      }
  }
}
