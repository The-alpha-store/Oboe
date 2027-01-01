package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioDecoder
import com.example.audio.AudioEngineInfo
import com.example.audio.CamelotMatcher
import com.example.audio.CamelotWheel
import com.example.audio.MixRecorder
import com.example.audio.NativeAudioEngine
import com.example.audio.OfflineStemSplitter
import com.example.audio.RecordingFormat
import com.example.data.DeckLabDatabase
import com.example.data.HotCueEntity
import com.example.data.LibraryRepository
import com.example.data.LoopEntity
import com.example.data.SamplerPadEntity
import com.example.data.SessionHistoryEntity
import com.example.data.TrackEntity
import com.example.gl.CameraPreset
import com.example.gl.Deck3DSnapshot
import com.example.gl.Stage3DState
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

enum class BpmFilter(val label: String) {
  ALL("All BPM"),
  UNDER_100("<100"),
  RANGE_100_120("100–120"),
  RANGE_120_130("120–130"),
  RANGE_130_145("130–145"),
  OVER_145("145+");

  fun matches(bpm: Float?): Boolean {
    return when (this) {
      ALL -> true
      UNDER_100 -> bpm != null && bpm < 100f
      RANGE_100_120 -> bpm != null && bpm >= 100f && bpm < 120f
      RANGE_120_130 -> bpm != null && bpm >= 120f && bpm < 130f
      RANGE_130_145 -> bpm != null && bpm >= 130f && bpm < 145f
      OVER_145 -> bpm != null && bpm >= 145f
    }
  }
}

enum class Eq10Preset(val label: String, val gainsDb: List<Float>) {
  FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
  CLUB("Club", listOf(4f, 5f, 3.5f, 1f, -1f, -0.5f, 1.5f, 3f, 3.5f, 2f)),
  BASS_BOOST("Bass Boost", listOf(7f, 6.5f, 5f, 2.5f, 0.5f, 0f, 0f, 0f, 0.5f, 0f)),
  ELECTRONIC("Electronic", listOf(5.5f, 4.5f, 1.5f, -1f, -2f, 1.5f, 3f, 4f, 4.5f, 5f)),
  HIP_HOP("Hip-Hop", listOf(6f, 5f, 2f, 2.5f, -1f, -0.5f, 1.5f, 1f, 2.5f, 3.5f)),
  VOCAL("Vocal", listOf(-2f, -1.5f, -0.5f, 1.5f, 4f, 4.5f, 3f, 1f, -0.5f, -1.5f)),
  TREBLE("Treble", listOf(-1f, -0.5f, 0f, 0f, 0.5f, 1.5f, 3.5f, 5f, 6f, 6.5f)),
  SOFT("Soft", listOf(2f, 1.5f, 0.5f, -0.5f, -1f, -1.5f, -2f, -2f, -1.5f, -1f)),
}

val EQ_10_BAND_LABELS = listOf("31Hz", "63Hz", "125Hz", "250Hz", "500Hz", "1KHz", "2KHz", "4KHz", "8KHz", "16KHz")

data class DeckUiState(
  val deckIndex: Int,
  val label: String,
  val trackUri: String? = null,
  val trackName: String? = null,
  val trackArtist: String? = null,
  val trackSampleRate: Int = 0,
  val isLoading: Boolean = false,
  val isAnalyzing: Boolean = false,
  val errorMessage: String? = null,
  val isPlaying: Boolean = false,
  val progressFraction: Float = 0f,
  val positionSeconds: Float = 0f,
  val durationSeconds: Float = 0f,
  val gain: Float = 1.0f, // 0.0 .. 2.0 (1.0 = 0 dB unity)
  val volume: Float = 0.85f,
  val pitchRate: Float = 1.0f,
  val eqLowDb: Float = 0f,
  val eqMidDb: Float = 0f,
  val eqHighDb: Float = 0f,
  val filterKnob: Float = 0f,
  val peakL: Float = 0f,
  val peakR: Float = 0f,
  val rmsL: Float = 0f,
  val rmsR: Float = 0f,
  val peakHoldL: Float = 0f,
  val peakHoldR: Float = 0f,
  val waveformPeaks: FloatArray = FloatArray(0),
  val bpm: Float? = null,
  val musicalKey: String? = null,
  val beatOffsetMs: Long = 0L,
  val hotCues: List<HotCueEntity> = emptyList(),
  val loopInMs: Long? = null,
  val loopOutMs: Long? = null,
  val activeLoopBeats: Int? = null,
  val isLoopActive: Boolean = false,
  val keyLockEnabled: Boolean = false,
  val keyLockAvailable: Boolean = false,
  val isSynced: Boolean = false,
  // 4-Stem EQ toggle approximations
  val stemVocals: Boolean = true,
  val stemDrums: Boolean = true,
  val stemBass: Boolean = true,
  val stemMelody: Boolean = true,
  // Procedural platter rotation state (degrees)
  val platterAngleDeg: Float = 0f,
  // Phase 4B: True Slip Mode state
  val slipEnabled: Boolean = false,
  val ghostProgressFraction: Float = 0f,
  val slipDiverged: Boolean = false,
  // Phase 4B: Per-deck real-time FX state
  val fx: DeckFxUiState = DeckFxUiState(),
  // Phase 5: Headphone pre-cue (PFL) and on-device stem splitter status
  val headphoneCue: Boolean = false,
  val stemSplitProgress: Float = 0f,
  val isSplittingStems: Boolean = false,
  val stemsMlReady: Boolean = false,
  // 10-band Graphic EQ + momentary Pitch Bend
  val eq10Enabled: Boolean = false,
  val eq10Bands: List<Float> = Eq10Preset.FLAT.gainsDb,
  val eq10Preset: Eq10Preset = Eq10Preset.FLAT,
  val pitchBendDelta: Float = 0f,
) {
  val isLoaded: Boolean get() = trackName != null
  val effectiveBpm: Float? get() = bpm?.let { it * pitchRate }
  val positionMs: Long get() = (positionSeconds * 1000f).toLong().coerceAtLeast(0L)
  val remainingSeconds: Float get() = (durationSeconds - positionSeconds).coerceAtLeast(0f)

  fun hotCueForSlot(slotIndex: Int): HotCueEntity? = hotCues.firstOrNull { it.slotIndex == slotIndex }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is DeckUiState) return false
    return deckIndex == other.deckIndex &&
      label == other.label &&
      trackUri == other.trackUri &&
      trackName == other.trackName &&
      trackArtist == other.trackArtist &&
      trackSampleRate == other.trackSampleRate &&
      isLoading == other.isLoading &&
      isAnalyzing == other.isAnalyzing &&
      errorMessage == other.errorMessage &&
      isPlaying == other.isPlaying &&
      progressFraction == other.progressFraction &&
      positionSeconds == other.positionSeconds &&
      durationSeconds == other.durationSeconds &&
      gain == other.gain &&
      volume == other.volume &&
      pitchRate == other.pitchRate &&
      eqLowDb == other.eqLowDb &&
      eqMidDb == other.eqMidDb &&
      eqHighDb == other.eqHighDb &&
      filterKnob == other.filterKnob &&
      peakL == other.peakL &&
      peakR == other.peakR &&
      rmsL == other.rmsL &&
      rmsR == other.rmsR &&
      peakHoldL == other.peakHoldL &&
      peakHoldR == other.peakHoldR &&
      waveformPeaks.contentEquals(other.waveformPeaks) &&
      bpm == other.bpm &&
      musicalKey == other.musicalKey &&
      beatOffsetMs == other.beatOffsetMs &&
      hotCues == other.hotCues &&
      loopInMs == other.loopInMs &&
      loopOutMs == other.loopOutMs &&
      activeLoopBeats == other.activeLoopBeats &&
      isLoopActive == other.isLoopActive &&
      keyLockEnabled == other.keyLockEnabled &&
      keyLockAvailable == other.keyLockAvailable &&
      isSynced == other.isSynced &&
      stemVocals == other.stemVocals &&
      stemDrums == other.stemDrums &&
      stemBass == other.stemBass &&
      stemMelody == other.stemMelody &&
      platterAngleDeg == other.platterAngleDeg &&
      slipEnabled == other.slipEnabled &&
      ghostProgressFraction == other.ghostProgressFraction &&
      slipDiverged == other.slipDiverged &&
      fx == other.fx &&
      headphoneCue == other.headphoneCue &&
      stemSplitProgress == other.stemSplitProgress &&
      isSplittingStems == other.isSplittingStems &&
      stemsMlReady == other.stemsMlReady &&
      eq10Enabled == other.eq10Enabled &&
      eq10Bands == other.eq10Bands &&
      eq10Preset == other.eq10Preset &&
      pitchBendDelta == other.pitchBendDelta
  }

  override fun hashCode(): Int {
    var result = deckIndex
    result = 31 * result + label.hashCode()
    result = 31 * result + (trackUri?.hashCode() ?: 0)
    result = 31 * result + (trackName?.hashCode() ?: 0)
    result = 31 * result + progressFraction.hashCode()
    result = 31 * result + platterAngleDeg.hashCode()
    result = 31 * result + peakL.hashCode()
    result = 31 * result + peakR.hashCode()
    result = 31 * result + rmsL.hashCode()
    result = 31 * result + rmsR.hashCode()
    result = 31 * result + hotCues.hashCode()
    result = 31 * result + waveformPeaks.contentHashCode()
    return result
  }
}

data class LibraryUiState(
  val searchQuery: String = "",
  val bpmFilter: BpmFilter = BpmFilter.ALL,
  val keyFilter: String? = null,
  val matchFilterEnabled: Boolean = false,
  val referenceDeckLabel: String? = null,
  val referenceKey: String? = null,
  val referenceBpm: Float? = null,
  val isScanning: Boolean = false,
  val totalTracks: Int = 0,
  val filteredTracks: List<TrackEntity> = emptyList(),
  val availableKeys: List<String> = emptyList(),
  val statusMessage: String? = null,
  val sortAlphabetically: Boolean = false,
)

data class DjConsoleUiState(
  val deckA: DeckUiState = DeckUiState(deckIndex = NativeAudioEngine.DECK_A, label = "A"),
  val deckB: DeckUiState = DeckUiState(deckIndex = NativeAudioEngine.DECK_B, label = "B"),
  val crossfader: Float = 0f,
  val masterVolume: Float = 0.85f,
  val masterPeakL: Float = 0f,
  val masterPeakR: Float = 0f,
  val masterRmsL: Float = 0f,
  val masterRmsR: Float = 0f,
  val engineInfo: AudioEngineInfo = AudioEngineInfo(),
  val engineError: String? = null,
  val infoBannerMessage: String? = null,
  val isRecording: Boolean = false,
  val recordingSeconds: Int = 0,
  val recordingPeakDb: Float = -96f,
  val recordingClipWarning: Boolean = false,
  val recordingFormat: RecordingFormat = RecordingFormat.WAV_16,
  val recordedFiles: List<String> = emptyList(),
  val is3DEnabled: Boolean = false,
  // Phase 4B: One-Shot Polyphonic Sampler bank (8 pads)
  val samplerPads: List<SamplerPadUiState> = defaultSamplerPads(),
  val samplerVolume: Float = 0.85f,
  val activeSamplerMask: Int = 0,
  // Phase 5: Real-time audio energy bands, split-cueing, and 3D stage options
  val bassRms: Float = 0f,
  val midRms: Float = 0f,
  val highRms: Float = 0f,
  val splitCueMode: Boolean = false,
  val cueMasterMix: Float = 0.35f,
  val cameraPreset: CameraPreset = CameraPreset.DJ,
  val eco3DQuality: Boolean = false,
  // Auto-Fade crossfader transition controls
  val autoFadeActive: Boolean = false,
  val autoFadeDurationSec: Int = 6,
) {
  val areKeysHarmonic: Boolean
    get() = CamelotWheel.areCompatible(deckA.musicalKey, deckB.musicalKey)

  val hasAnyFxActive: Boolean
    get() = deckA.fx.anyActive || deckB.fx.anyActive
}

data class DeckFxUiState(
  val echoActive: Boolean = false,
  val reverbActive: Boolean = false,
  val tapeStopActive: Boolean = false,
  val flangerActive: Boolean = false,
  val wetDry: Float = 0.45f,
  val param: Float = 0.50f,
  val beatDivIndex: Int = 1, // 0=1/4, 1=1/2, 2=3/4, 3=1 beat
  val holdMode: Boolean = false,
) {
  val anyActive: Boolean
    get() = echoActive || reverbActive || tapeStopActive || flangerActive
}

data class SamplerPadUiState(
  val padIndex: Int,
  val label: String,
  val isLoaded: Boolean,
  val isCustom: Boolean = false,
  val colorHex: String,
)

private fun defaultSamplerPads(): List<SamplerPadUiState> = listOf(
  SamplerPadUiState(0, "SUB DROP", isLoaded = true, isCustom = false, colorHex = "#00E5FF"),
  SamplerPadUiState(1, "RISER", isLoaded = true, isCustom = false, colorHex = "#38B6FF"),
  SamplerPadUiState(2, "KICK", isLoaded = true, isCustom = false, colorHex = "#FF9100"),
  SamplerPadUiState(3, "CLAP", isLoaded = true, isCustom = false, colorHex = "#FF4B5C"),
  SamplerPadUiState(4, "PAD 5", isLoaded = false, isCustom = false, colorHex = "#2EE6A6"),
  SamplerPadUiState(5, "PAD 6", isLoaded = false, isCustom = false, colorHex = "#B04BFF"),
  SamplerPadUiState(6, "PAD 7", isLoaded = false, isCustom = false, colorHex = "#FFD166"),
  SamplerPadUiState(7, "PAD 8", isLoaded = false, isCustom = false, colorHex = "#5E6B80"),
)

class DjViewModel(application: Application) : AndroidViewModel(application) {
  private val appContext: Context = application.applicationContext
  @Volatile private var audioEngine: NativeAudioEngine? = null
  @Volatile private var repository: LibraryRepository? = null
  @Volatile private var isCleared = false

  private val _uiState = MutableStateFlow(DjConsoleUiState())
  val uiState: StateFlow<DjConsoleUiState> = _uiState.asStateFlow()

  private val _allTracks = MutableStateFlow<List<TrackEntity>>(emptyList())
  private val _searchQuery = MutableStateFlow("")
  private val _bpmFilter = MutableStateFlow(BpmFilter.ALL)
  private val _keyFilter = MutableStateFlow<String?>(null)
  private val _matchFilterEnabled = MutableStateFlow(false)
  private val _sortAZ = MutableStateFlow(false)
  private val _isScanning = MutableStateFlow(false)
  private val _scanStatus = MutableStateFlow<String?>(null)
  private val _sessionHistory = MutableStateFlow<List<SessionHistoryEntity>>(emptyList())
  val sessionHistory: StateFlow<List<SessionHistoryEntity>> = _sessionHistory.asStateFlow()
  private val stemSplitter = OfflineStemSplitter()

  private data class DeckRef(val label: String, val key: String?, val bpm: Float?)

  val libraryUiState: StateFlow<LibraryUiState> =
    combine(
      _allTracks,
      combine(_searchQuery, _bpmFilter, _keyFilter, _matchFilterEnabled, _sortAZ) { q, b, k, m, az ->
        LibraryFilterTuple(q, b, k, m, az)
      },
      combine(_isScanning, _scanStatus) { s, m -> s to m },
      _uiState,
    ) { tracks, filter, scanState, console ->
      val refDeck = selectReferenceDeck(console)
      val trimmed = filter.query.trim().lowercase()
      val filteredRaw =
        tracks.filter { track ->
          val matchesQuery =
            trimmed.isEmpty() ||
              track.title.lowercase().contains(trimmed) ||
              track.artist.lowercase().contains(trimmed) ||
              track.folder.lowercase().contains(trimmed)
          val matchesBpm = filter.bpmFilter.matches(track.bpm)
          val matchesKey = filter.keyFilter == null || track.musicalKey == filter.keyFilter
          val matchesHarmonic =
            !filter.matchEnabled ||
              (refDeck != null &&
                CamelotMatcher.isFullMatch(
                  referenceKey = refDeck.key,
                  referenceBpm = refDeck.bpm,
                  candidateKey = track.musicalKey,
                  candidateBpm = track.bpm,
                ))
          matchesQuery && matchesBpm && matchesKey && matchesHarmonic
        }
      val filtered =
        if (filter.sortAZ) filteredRaw.sortedBy { it.title.lowercase() } else filteredRaw
      val availableKeys =
        tracks.mapNotNull { it.musicalKey }.distinct().sortedBy { key ->
          val num = key.dropLast(1).toIntOrNull() ?: 99
          val mode = if (key.endsWith("A")) 0 else 1
          num * 2 + mode
        }

      LibraryUiState(
        searchQuery = filter.query,
        bpmFilter = filter.bpmFilter,
        keyFilter = filter.keyFilter,
        matchFilterEnabled = filter.matchEnabled,
        referenceDeckLabel = refDeck?.label,
        referenceKey = refDeck?.key,
        referenceBpm = refDeck?.bpm,
        isScanning = scanState.first,
        totalTracks = tracks.size,
        filteredTracks = filtered,
        availableKeys = availableKeys,
        statusMessage = scanState.second,
        sortAlphabetically = filter.sortAZ,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = LibraryUiState(),
    )

  private data class LibraryFilterTuple(
    val query: String,
    val bpmFilter: BpmFilter,
    val keyFilter: String?,
    val matchEnabled: Boolean,
    val sortAZ: Boolean,
  )

  private fun selectReferenceDeck(state: DjConsoleUiState): DeckRef? {
    val a = state.deckA
    val b = state.deckB
    val chosen =
      when {
        a.isPlaying && !b.isPlaying -> a
        b.isPlaying && !a.isPlaying -> b
        a.isPlaying && b.isPlaying -> a
        a.bpm != null || a.musicalKey != null -> a
        b.bpm != null || b.musicalKey != null -> b
        else -> null
      }
    return chosen?.let { DeckRef(it.label, it.musicalKey, it.effectiveBpm ?: it.bpm) }
  }

  private var telemetryJob: Job? = null
  private var recordingJob: Job? = null
  private var autoFadeJob: Job? = null
  private var activeRecorder: MixRecorder? = null
  private val loadJobs = arrayOfNulls<Job>(2)
  private val analysisJobs = arrayOfNulls<Job>(2)
  private val loadGenerations = LongArray(2)

  private var isSeekingA = false
  private var isSeekingB = false
  private var scratchWasPlayingA = false
  private var scratchWasPlayingB = false
  private var engineRunning = false

  init {
    // Perform all native audio library loading, Oboe stream startup, Room DB opening,
    // and file scanning off the main thread so the first UI frame renders immediately.
    viewModelScope.launch(Dispatchers.IO) {
      // Let the initial Activity frame complete its SurfaceSyncGroup commit before
      // contending for CPU/IO with Room startup, library load, and Oboe stream creation.
      delay(150L)
      if (isCleared) return@launch
      val repo = getRepository()
      repo.deduplicateTracks()
      val recordings = MixRecorder.listRecordings(appContext)
      _uiState.update { it.copy(recordedFiles = recordings) }

      launch {
        repo.allTracks.collect { tracks ->
          _allTracks.value = tracks
        }
      }
      launch {
        repo.sessionHistory.collect { history ->
          _sessionHistory.value = history
        }
      }

      if (isCleared) return@launch
      val engine = NativeAudioEngine()
      if (isCleared) {
        engine.release()
        return@launch
      }
      audioEngine = engine
      val keyLockReady = engine.isKeyLockAvailable()
      _uiState.update { state ->
        state.copy(
          deckA = state.deckA.copy(keyLockAvailable = keyLockReady),
          deckB = state.deckB.copy(keyLockAvailable = keyLockReady),
        )
      }

      startEngineInternal(engine)
      if (!isCleared) {
        loadSavedSamplerPadsFromRoom(repo, engine)
        startTelemetryLoop()
      }
    }
  }

  private suspend fun getRepository(): LibraryRepository {
    repository?.let { return it }
    return withContext(Dispatchers.IO) {
      repository
        ?: LibraryRepository(DeckLabDatabase.getInstance(appContext).djDao()).also {
          repository = it
        }
    }
  }

  private fun startEngineInternal(engine: NativeAudioEngine) {
    if (isCleared) return
    if (!engine.isNativeAvailable) {
      _uiState.update {
        it.copy(
          engineInfo = AudioEngineInfo(isRunning = false),
          engineError = "Native audio engine unavailable on this runtime.",
        )
      }
      return
    }
    val started = engine.start()
    engineRunning = started
    _uiState.update {
      it.copy(
        engineInfo = engine.getEngineInfo(isRunning = started),
        engineError = if (started) null else "Failed to start low-latency Oboe audio stream.",
      )
    }
    syncAllParamsToNative(engine)
  }

  private fun ensureEngineStarted() {
    val engine = audioEngine ?: return
    if (!engineRunning && engine.isNativeAvailable) {
      viewModelScope.launch(Dispatchers.IO) {
        startEngineInternal(engine)
      }
    }
  }

  private fun syncAllParamsToNative(engine: NativeAudioEngine) {
    val s = _uiState.value
    listOf(s.deckA, s.deckB).forEach { d ->
      engine.setGain(d.deckIndex, d.gain)
      engine.setVolume(d.deckIndex, d.volume)
      engine.setPitch(d.deckIndex, d.pitchRate)
      engine.setEq(d.deckIndex, d.eqLowDb, d.eqMidDb, d.eqHighDb)
      engine.setFilter(d.deckIndex, d.filterKnob)
      engine.setStems(d.deckIndex, d.stemVocals, d.stemDrums, d.stemBass, d.stemMelody)
      engine.setSlipEnabled(d.deckIndex, d.slipEnabled)
      engine.setFxEcho(d.deckIndex, d.fx.echoActive)
      engine.setFxReverb(d.deckIndex, d.fx.reverbActive)
      engine.setFxFlanger(d.deckIndex, d.fx.flangerActive)
      engine.setFxTapeStop(d.deckIndex, d.fx.tapeStopActive)
      engine.setFxWetDry(d.deckIndex, d.fx.wetDry)
      engine.setFxParam(d.deckIndex, d.fx.param)
      engine.setFxBeatDivision(d.deckIndex, d.fx.beatDivIndex)
      engine.setHeadphoneCue(d.deckIndex, d.headphoneCue)
      d.effectiveBpm?.let { engine.setFxBpm(d.deckIndex, it) }
    }
    engine.setCrossfader(s.crossfader)
    engine.setMasterVolume(s.masterVolume)
    engine.setSamplerVolume(s.samplerVolume)
    engine.setSplitCueMode(s.splitCueMode)
    engine.setCueMasterMix(s.cueMasterMix)
  }

  private fun startTelemetryLoop() {
    telemetryJob?.cancel()
    telemetryJob =
      viewModelScope.launch(Dispatchers.Default) {
        var lastTickMs = System.currentTimeMillis()
        while (isActive) {
          val now = System.currentTimeMillis()
          val dtSec = ((now - lastTickMs).coerceIn(1L, 120L)) / 1000f
          lastTickMs = now

          val engine = audioEngine
          if (engine != null && engine.isNativeAvailable) {
            val snapA = engine.readDeckTelemetry(NativeAudioEngine.DECK_A)
            val snapB = engine.readDeckTelemetry(NativeAudioEngine.DECK_B)
            val master = engine.readMasterMeters()
            val bands = engine.readMasterEnergyBands()
            val samplerMask = engine.readActiveSamplerMask()

            val current = _uiState.value
            val hasActivity =
              snapA.isPlaying ||
                snapB.isPlaying ||
                current.deckA.isPlaying ||
                current.deckB.isPlaying ||
                snapA.slipDiverged ||
                snapB.slipDiverged ||
                current.deckA.slipDiverged ||
                current.deckB.slipDiverged ||
                samplerMask != 0 ||
                current.activeSamplerMask != 0 ||
                snapA.peakL > 0.002f ||
                snapA.peakR > 0.002f ||
                snapB.peakL > 0.002f ||
                snapB.peakR > 0.002f ||
                master.peakL > 0.002f ||
                master.peakR > 0.002f ||
                bands.bassRms > 0.004f ||
                current.bassRms > 0.005f ||
                current.deckA.peakHoldL > 0.005f ||
                current.deckA.peakHoldR > 0.005f ||
                current.deckB.peakHoldL > 0.005f ||
                current.deckB.peakHoldR > 0.005f ||
                current.deckA.rmsL > 0.005f ||
                current.deckB.rmsL > 0.005f ||
                current.masterPeakL > 0.005f ||
                current.masterPeakR > 0.005f

            if (hasActivity) {
              _uiState.update { state ->
                val peakDecay = 0.80f
                val rmsDecay = 0.76f
                val holdDecay = 0.945f
                val dAngleA = if (snapA.isPlaying && !isSeekingA) 200f * state.deckA.pitchRate * dtSec else 0f
                val dAngleB = if (snapB.isPlaying && !isSeekingB) 200f * state.deckB.pitchRate * dtSec else 0f

                fun decay(live: Float, prev: Float, coeff: Float): Float =
                  max(live, prev * coeff).let { if (it < 0.002f) 0f else it }

                val nextPeakAL = decay(snapA.peakL, state.deckA.peakL, peakDecay)
                val nextPeakAR = decay(snapA.peakR, state.deckA.peakR, peakDecay)
                val nextRmsAL = decay(snapA.rmsL, state.deckA.rmsL, rmsDecay)
                val nextRmsAR = decay(snapA.rmsR, state.deckA.rmsR, rmsDecay)
                val nextHoldAL = decay(snapA.peakL, state.deckA.peakHoldL, holdDecay)
                val nextHoldAR = decay(snapA.peakR, state.deckA.peakHoldR, holdDecay)

                val nextPeakBL = decay(snapB.peakL, state.deckB.peakL, peakDecay)
                val nextPeakBR = decay(snapB.peakR, state.deckB.peakR, peakDecay)
                val nextRmsBL = decay(snapB.rmsL, state.deckB.rmsL, rmsDecay)
                val nextRmsBR = decay(snapB.rmsR, state.deckB.rmsR, rmsDecay)
                val nextHoldBL = decay(snapB.peakL, state.deckB.peakHoldL, holdDecay)
                val nextHoldBR = decay(snapB.peakR, state.deckB.peakHoldR, holdDecay)

                val nextMPeakL = decay(master.peakL, state.masterPeakL, peakDecay)
                val nextMPeakR = decay(master.peakR, state.masterPeakR, peakDecay)
                val nextMRmsL = decay(master.rmsL, state.masterRmsL, rmsDecay)
                val nextMRmsR = decay(master.rmsR, state.masterRmsR, rmsDecay)
                val nextBassRms = decay(bands.bassRms, state.bassRms, 0.72f)
                val nextMidRms = decay(bands.midRms, state.midRms, 0.74f)
                val nextHighRms = decay(bands.highRms, state.highRms, 0.76f)

                val nextAngleA = (state.deckA.platterAngleDeg + dAngleA) % 360f
                val nextAngleB = (state.deckB.platterAngleDeg + dAngleB) % 360f
                val nextProgA = if (isSeekingA) state.deckA.progressFraction else snapA.progressFraction
                val nextPosA = if (isSeekingA) state.deckA.positionSeconds else snapA.positionSeconds
                val nextDurA = if (snapA.durationSeconds > 0f) snapA.durationSeconds else state.deckA.durationSeconds
                val nextProgB = if (isSeekingB) state.deckB.progressFraction else snapB.progressFraction
                val nextPosB = if (isSeekingB) state.deckB.positionSeconds else snapB.positionSeconds
                val nextDurB = if (snapB.durationSeconds > 0f) snapB.durationSeconds else state.deckB.durationSeconds

                val changed =
                  state.deckA.isPlaying != snapA.isPlaying ||
                    state.deckB.isPlaying != snapB.isPlaying ||
                    state.deckA.slipDiverged != snapA.slipDiverged ||
                    state.deckB.slipDiverged != snapB.slipDiverged ||
                    state.activeSamplerMask != samplerMask ||
                    kotlin.math.abs(nextAngleA - state.deckA.platterAngleDeg) > 0.01f ||
                    kotlin.math.abs(nextAngleB - state.deckB.platterAngleDeg) > 0.01f ||
                    kotlin.math.abs(nextProgA - state.deckA.progressFraction) > 0.0001f ||
                    kotlin.math.abs(nextProgB - state.deckB.progressFraction) > 0.0001f ||
                    kotlin.math.abs(nextPeakAL - state.deckA.peakL) > 0.002f ||
                    kotlin.math.abs(nextPeakBL - state.deckB.peakL) > 0.002f ||
                    kotlin.math.abs(nextHoldAL - state.deckA.peakHoldL) > 0.002f ||
                    kotlin.math.abs(nextHoldBL - state.deckB.peakHoldL) > 0.002f ||
                    kotlin.math.abs(nextMPeakL - state.masterPeakL) > 0.002f ||
                    kotlin.math.abs(nextMPeakR - state.masterPeakR) > 0.002f ||
                    kotlin.math.abs(nextBassRms - state.bassRms) > 0.002f

                if (!changed) {
                  state
                } else {
                  val nextA =
                    state.deckA.copy(
                      isPlaying = snapA.isPlaying,
                      progressFraction = nextProgA,
                      positionSeconds = nextPosA,
                      durationSeconds = nextDurA,
                      peakL = nextPeakAL,
                      peakR = nextPeakAR,
                      rmsL = nextRmsAL,
                      rmsR = nextRmsAR,
                      peakHoldL = nextHoldAL,
                      peakHoldR = nextHoldAR,
                      platterAngleDeg = nextAngleA,
                      ghostProgressFraction = snapA.ghostProgressFraction,
                      slipDiverged = snapA.slipDiverged,
                    )
                  val nextB =
                    state.deckB.copy(
                      isPlaying = snapB.isPlaying,
                      progressFraction = nextProgB,
                      positionSeconds = nextPosB,
                      durationSeconds = nextDurB,
                      peakL = nextPeakBL,
                      peakR = nextPeakBR,
                      rmsL = nextRmsBL,
                      rmsR = nextRmsBR,
                      peakHoldL = nextHoldBL,
                      peakHoldR = nextHoldBR,
                      platterAngleDeg = nextAngleB,
                      ghostProgressFraction = snapB.ghostProgressFraction,
                      slipDiverged = snapB.slipDiverged,
                    )
                  state.copy(
                    deckA = nextA,
                    deckB = nextB,
                    masterPeakL = nextMPeakL,
                    masterPeakR = nextMPeakR,
                    masterRmsL = nextMRmsL,
                    masterRmsR = nextMRmsR,
                    bassRms = nextBassRms,
                    midRms = nextMidRms,
                    highRms = nextHighRms,
                    activeSamplerMask = samplerMask,
                  )
                }
              }
            }
          }
          delay(16L) // ~60 fps ultra-smooth VU & platter refresh when active
        }
      }
  }

  // ---- UI Toggles ----

  fun toggle3D() {
    _uiState.update { it.copy(is3DEnabled = !it.is3DEnabled) }
  }

  fun setCameraPreset(preset: CameraPreset) {
    _uiState.update { it.copy(cameraPreset = preset) }
  }

  fun toggleEco3DQuality() {
    _uiState.update { it.copy(eco3DQuality = !it.eco3DQuality) }
  }

  fun setSplitCueMode(enabled: Boolean) {
    audioEngine?.setSplitCueMode(enabled)
    _uiState.update { it.copy(splitCueMode = enabled) }
  }

  fun setCueMasterMix(mix: Float) {
    val clamped = mix.coerceIn(0f, 1f)
    audioEngine?.setCueMasterMix(clamped)
    _uiState.update { it.copy(cueMasterMix = clamped) }
  }

  fun toggleHeadphoneCue(deckIndex: Int) {
    val next = !getDeck(deckIndex).headphoneCue
    audioEngine?.setHeadphoneCue(deckIndex, next)
    updateDeck(deckIndex) { it.copy(headphoneCue = next) }
  }

  fun triggerStemSplit(context: Context, deckIndex: Int) {
    val deck = getDeck(deckIndex)
    val uri = deck.trackUri ?: return
    if (deck.isSplittingStems) return
    val ctx = context.applicationContext
    updateDeck(deckIndex) { it.copy(isSplittingStems = true, stemSplitProgress = 0.08f) }
    viewModelScope.launch {
      val repo = getRepository()
      val res =
        stemSplitter.splitTrackToCache(
          context = ctx,
          trackUri = uri,
          repository = repo,
          onProgress = { progress ->
            if (getDeck(deckIndex).trackUri == uri) {
              updateDeck(deckIndex) { it.copy(stemSplitProgress = progress) }
            }
          },
        )
      if (getDeck(deckIndex).trackUri == uri) {
        updateDeck(deckIndex) {
          it.copy(
            isSplittingStems = false,
            stemSplitProgress = if (res.isSplitReady) 1f else 0f,
            stemsMlReady = res.isSplitReady,
          )
        }
        _uiState.update { it.copy(infoBannerMessage = res.message) }
      }
    }
  }

  fun clearSessionHistory() {
    viewModelScope.launch(Dispatchers.IO) {
      getRepository().clearSessionHistory()
    }
  }

  fun dismissInfoBanner() {
    _uiState.update { it.copy(infoBannerMessage = null) }
  }

  fun refreshRecordings() {
    viewModelScope.launch(Dispatchers.IO) {
      val recordings = MixRecorder.listRecordings(appContext)
      _uiState.update { it.copy(recordedFiles = recordings) }
    }
  }

  fun setRecordingFormat(format: RecordingFormat) {
    if (_uiState.value.isRecording) return
    _uiState.update { it.copy(recordingFormat = format) }
  }

  // ---- Live Offline Mix Recording ----

  fun toggleRecording() {
    if (_uiState.value.isRecording) {
      stopRecording()
    } else {
      startRecording()
    }
  }

  private fun startRecording() {
    val engine = audioEngine ?: return
    if (!engine.isNativeAvailable) return
    val sr = _uiState.value.engineInfo.sampleRate.coerceAtLeast(44_100)
    val format = _uiState.value.recordingFormat
    val recorder = runCatching { MixRecorder(appContext, sr, format) }.getOrNull() ?: return
    activeRecorder = recorder
    engine.setRecording(true)
    _uiState.update {
      it.copy(
        isRecording = true,
        recordingSeconds = 0,
        recordingPeakDb = -96f,
        recordingClipWarning = false,
      )
    }

    recordingJob?.cancel()
    recordingJob =
      viewModelScope.launch(Dispatchers.IO) {
        val scratch = FloatArray(16_384)
        var clipHoldUntilMs = 0L
        while (isActive) {
          val read = engine.readRecordedSamples(scratch)
          if (read > 0) {
            recorder.writeFloatSamples(scratch, read)
          }
          val tel = engine.readRecordingTelemetry()
          val nowMs = System.currentTimeMillis()
          if (tel.clipped) {
            clipHoldUntilMs = nowMs + 650L
          }
          _uiState.update {
            it.copy(
              recordingSeconds = tel.elapsedSeconds.toInt().coerceAtLeast(0),
              recordingPeakDb = tel.peakDb,
              recordingClipWarning = nowMs < clipHoldUntilMs,
            )
          }
          delay(35L)
        }
      }
  }

  private fun stopRecording() {
    val engine = audioEngine
    engine?.setRecording(false)
    val job = recordingJob
    recordingJob = null
    val recorder = activeRecorder
    activeRecorder = null

    _uiState.update {
      it.copy(
        isRecording = false,
        recordingClipWarning = false,
        infoBannerMessage = "Finalizing ${recorder?.format?.label ?: "mix"}...",
      )
    }

    viewModelScope.launch(Dispatchers.IO) {
      job?.cancel()
      if (engine != null) {
        val scratch = FloatArray(16_384)
        var read = engine.readRecordedSamples(scratch)
        while (read > 0) {
          recorder?.writeFloatSamples(scratch, read)
          read = engine.readRecordedSamples(scratch)
        }
      }
      val saved = runCatching { recorder?.finish() }.getOrNull()
      val updatedList = MixRecorder.listRecordings(appContext)
      _uiState.update {
        val message =
          when {
            saved == null -> "Recording failed to save."
            saved.usedFallbackFormat -> "FLAC unavailable; saved ${saved.locationLabel}"
            else -> "Saved ${saved.locationLabel}"
          }
        it.copy(
          isRecording = false,
          recordingSeconds = 0,
          recordingPeakDb = -96f,
          recordingClipWarning = false,
          recordedFiles = updatedList,
          infoBannerMessage = message,
        )
      }
    }
  }

  // ---- Library Scanning & Filters ----

  fun scanDeviceLibrary(context: Context) {
    if (_isScanning.value) return
    val ctx = context.applicationContext
    viewModelScope.launch {
      _isScanning.value = true
      _scanStatus.value = null
      runCatching { getRepository().scanAndSyncDeviceLibrary(ctx) }
        .onSuccess { count ->
          _scanStatus.value =
            if (count == 0) "No audio files found on device." else "Indexed $count local tracks."
        }
        .onFailure { err ->
          _scanStatus.value = "Scan failed: ${err.message ?: "Unknown error"}"
        }
      _isScanning.value = false
    }
  }

  fun onSearchQueryChange(query: String) {
    _searchQuery.value = query
  }

  fun onBpmFilterChange(filter: BpmFilter) {
    _bpmFilter.value = filter
  }

  fun onKeyFilterChange(key: String?) {
    _keyFilter.value = if (_keyFilter.value == key) null else key
  }

  fun onToggleMatchFilter() {
    _matchFilterEnabled.value = !_matchFilterEnabled.value
  }

  fun toggleLibrarySortAZ() {
    _sortAZ.value = !_sortAZ.value
  }

  // ---- Track Loading & Offline Background Analysis ----

  fun loadTrackFromLibrary(context: Context, deckIndex: Int, track: TrackEntity) {
    loadTrack(context, deckIndex, Uri.parse(track.uri), track.title, track.artist)
  }

  fun loadTrack(
    context: Context,
    deckIndex: Int,
    uri: Uri,
    knownTitle: String? = null,
    knownArtist: String? = null,
  ) {
    if (deckIndex !in 0..1) return
    val ctx = context.applicationContext
    val uriStr = uri.toString()

    loadJobs[deckIndex]?.cancel()
    analysisJobs[deckIndex]?.cancel()
    val gen = ++loadGenerations[deckIndex]
    val tapMs = SystemClock.elapsedRealtime()
    audioEngine?.clearLoop(deckIndex)

    updateDeck(deckIndex) {
      it.copy(
        isLoading = true,
        isAnalyzing = false,
        errorMessage = null,
        isLoopActive = false,
        activeLoopBeats = null,
        loopInMs = null,
        loopOutMs = null,
        isSynced = false,
      )
    }

    loadJobs[deckIndex] =
      viewModelScope.launch {
        val engine = audioEngine
        val repo = getRepository()
        val existingRecord = repo.ensureTrackRecord(
          uri = uriStr,
          title = knownTitle ?: "Loading…",
          durationMs = 0L,
          artist = knownArtist ?: "Local File",
        )
        if (loadGenerations[deckIndex] != gen) return@launch
        val savedCues = repo.getHotCues(uriStr)
        val savedLoop = repo.getSavedLoop(uriStr)
        if (loadGenerations[deckIndex] != gen) return@launch
        val baseArtist = knownArtist ?: existingRecord.artist.takeIf { it.isNotBlank() } ?: "Local File"
        val shouldAnalyze = existingRecord.lastAnalyzedAt == null && engine?.isNativeAvailable == true

        if (engine != null && engine.isNativeAvailable) {
          var playablePublished = false
          val result =
            AudioDecoder.decodeToNative(
              context = ctx,
              uri = uri,
              engine = engine,
              deckIndex = deckIndex,
              runAnalysis = false,
              onPlayable = { name, sampleRate, estDuration, previewPeaks ->
                if (loadGenerations[deckIndex] != gen) return@decodeToNative
                playablePublished = true
                val titleNow = knownTitle ?: name
                val earlyBpm = existingRecord.bpm
                updateDeck(deckIndex) {
                  it.copy(
                    trackUri = uriStr,
                    trackName = titleNow,
                    trackArtist = baseArtist,
                    trackSampleRate = sampleRate,
                    isLoading = false,
                    isAnalyzing = shouldAnalyze,
                    errorMessage = null,
                    isPlaying = false,
                    progressFraction = 0f,
                    positionSeconds = 0f,
                    durationSeconds = estDuration,
                    waveformPeaks = previewPeaks,
                    bpm = earlyBpm,
                    musicalKey = existingRecord.musicalKey,
                    beatOffsetMs = existingRecord.beatOffsetMs,
                    hotCues = savedCues,
                    loopInMs = savedLoop?.inPositionMs,
                    loopOutMs = savedLoop?.outPositionMs,
                    activeLoopBeats = null,
                    isLoopActive = false,
                    platterAngleDeg = 0f,
                  )
                }
                ensureEngineStarted()
                earlyBpm?.let { engine.setFxBpm(deckIndex, it * getDeck(deckIndex).pitchRate) }
              },
            )
          result
            .onSuccess { meta ->
              if (loadGenerations[deckIndex] != gen) return@onSuccess
              val finalTitle = knownTitle ?: meta.displayName
              val finalArtist = baseArtist
              val trackRecord =
                repo.ensureTrackRecord(
                  uri = uriStr,
                  title = finalTitle,
                  durationMs = (meta.durationSeconds * 1000f).toLong(),
                  artist = finalArtist,
                )
              if (loadGenerations[deckIndex] != gen) return@onSuccess
              val savedBpm = trackRecord.bpm ?: existingRecord.bpm
              val savedKey = trackRecord.musicalKey ?: existingRecord.musicalKey
              val savedOffset = if (trackRecord.bpm != null) trackRecord.beatOffsetMs else existingRecord.beatOffsetMs

              updateDeck(deckIndex) {
                it.copy(
                  trackUri = uriStr,
                  trackName = finalTitle,
                  trackArtist = finalArtist,
                  trackSampleRate = meta.sampleRate,
                  isLoading = false,
                  isAnalyzing = shouldAnalyze,
                  errorMessage = null,
                  // Preserve live playhead/play state if the deck became playable early (~3s).
                  isPlaying = if (playablePublished) it.isPlaying else false,
                  progressFraction = if (playablePublished) it.progressFraction else 0f,
                  positionSeconds = if (playablePublished) it.positionSeconds else 0f,
                  durationSeconds = meta.durationSeconds,
                  waveformPeaks = meta.waveformPeaks,
                  bpm = savedBpm,
                  musicalKey = savedKey,
                  beatOffsetMs = savedOffset,
                  hotCues = savedCues,
                  loopInMs = savedLoop?.inPositionMs,
                  loopOutMs = savedLoop?.outPositionMs,
                  platterAngleDeg = if (playablePublished) it.platterAngleDeg else 0f,
                )
              }

              ensureEngineStarted()
              savedBpm?.let { engine.setFxBpm(deckIndex, it * getDeck(deckIndex).pitchRate) }
              val tapToPlayable = SystemClock.elapsedRealtime() - tapMs
              Log.i(
                "DeckLabTiming",
                "Deck $deckIndex ready (cache=${meta.fromCache}, playable=${meta.timeToPlayableMs}ms, total=${meta.totalDecodeMs}ms, tap->final=${tapToPlayable}ms)",
              )
              if (meta.truncated) {
                val deckLabel = if (deckIndex == NativeAudioEngine.DECK_A) "A" else "B"
                val mins = (meta.durationSeconds / 60f).toInt()
                _uiState.update {
                  it.copy(infoBannerMessage = "Deck $deckLabel loaded first $mins min of long mix.")
                }
              }

              if (shouldAnalyze) {
                analysisJobs[deckIndex]?.cancel()
                analysisJobs[deckIndex] =
                  viewModelScope.launch(Dispatchers.Default) {
                    val analysisStart = SystemClock.elapsedRealtime()
                    val analysis = runCatching { engine.analyzeStagingTrack(deckIndex) }.getOrNull()
                    if (loadGenerations[deckIndex] != gen) return@launch
                    val analysisMs = SystemClock.elapsedRealtime() - analysisStart
                    Log.i("DeckLabTiming", "Deck $deckIndex analysis finished in ${analysisMs}ms (ok=${analysis != null})")
                    if (analysis != null) {
                      val bpm = analysis.bpm
                      val key = analysis.camelotKey
                      val offset = analysis.beatOffsetMs
                      repo.saveAnalysis(uriStr, bpm, key, offset)
                      if (loadGenerations[deckIndex] != gen) return@launch
                      updateDeck(deckIndex) {
                        it.copy(
                          isAnalyzing = false,
                          bpm = bpm ?: it.bpm,
                          musicalKey = key ?: it.musicalKey,
                          beatOffsetMs = if (bpm != null) offset else it.beatOffsetMs,
                        )
                      }
                      bpm?.let { engine.setFxBpm(deckIndex, it * getDeck(deckIndex).pitchRate) }
                    } else {
                      updateDeck(deckIndex) { it.copy(isAnalyzing = false) }
                    }
                  }
              }
            }
            .onFailure { err ->
              if (err is CancellationException || loadGenerations[deckIndex] != gen) return@onFailure
              val deckLabel = if (deckIndex == NativeAudioEngine.DECK_A) "A" else "B"
              val reason =
                when (err) {
                  is SecurityException -> "Permission denied — re-scan Library or pick from storage"
                  else -> err.message ?: "Unsupported or unreadable audio file"
                }
              updateDeck(deckIndex) {
                it.copy(isLoading = false, isAnalyzing = false, errorMessage = reason)
              }
              _uiState.update {
                it.copy(infoBannerMessage = "Deck $deckLabel load failed: $reason")
              }
            }
        } else {
          // Graceful fallback when native library is unavailable (e.g. unit tests)
          val result = AudioDecoder.decode(ctx, uri)
          result
            .onSuccess { decoded ->
              val trackRecord =
                repo.ensureTrackRecord(
                  uri = uriStr,
                  title = knownTitle ?: decoded.displayName,
                  durationMs = (decoded.durationSeconds * 1000f).toLong(),
                  artist = knownArtist ?: "Local File",
                )
              updateDeck(deckIndex) {
                it.copy(
                  trackUri = uriStr,
                  trackName = trackRecord.title,
                  trackArtist = trackRecord.artist,
                  trackSampleRate = decoded.sampleRate,
                  isLoading = false,
                  errorMessage = null,
                  isPlaying = false,
                  progressFraction = 0f,
                  positionSeconds = 0f,
                  durationSeconds = decoded.durationSeconds,
                  waveformPeaks = decoded.waveformPeaks,
                  bpm = trackRecord.bpm,
                  musicalKey = trackRecord.musicalKey,
                  beatOffsetMs = trackRecord.beatOffsetMs,
                  platterAngleDeg = 0f,
                )
              }
            }
            .onFailure { err ->
              val deckLabel = if (deckIndex == NativeAudioEngine.DECK_A) "A" else "B"
              val reason = err.message ?: "Unsupported or unreadable audio file"
              updateDeck(deckIndex) { it.copy(isLoading = false, errorMessage = reason) }
              _uiState.update { it.copy(infoBannerMessage = "Deck $deckLabel load failed: $reason") }
            }
        }
      }
  }

  private fun launchTrackAnalysis(
    deckIndex: Int,
    trackUri: String,
    pcmStereo: FloatArray,
    frameCount: Long,
    sampleRate: Int,
  ) {
    val engine = audioEngine ?: return
    analysisJobs[deckIndex]?.cancel()
    updateDeck(deckIndex) { it.copy(isAnalyzing = true) }
    analysisJobs[deckIndex] =
      viewModelScope.launch {
        val analysis =
          withContext(Dispatchers.Default) {
            engine.analyzeTrack(pcmStereo, frameCount, sampleRate)
          }
        getRepository().saveAnalysis(trackUri, analysis.bpm, analysis.camelotKey, analysis.beatOffsetMs)
        if (getDeck(deckIndex).trackUri == trackUri) {
          analysis.bpm?.let { bpm ->
            audioEngine?.setFxBpm(deckIndex, bpm * getDeck(deckIndex).pitchRate)
          }
          updateDeck(deckIndex) {
            it.copy(
              isAnalyzing = false,
              bpm = analysis.bpm,
              musicalKey = analysis.camelotKey,
              beatOffsetMs = analysis.beatOffsetMs,
            )
          }
        }
      }
  }

  // ---- Platter Scratch / Scrub ----

  fun onScratchStart(deckIndex: Int) {
    val deck = getDeck(deckIndex)
    if (!deck.isLoaded) return
    if (deckIndex == NativeAudioEngine.DECK_A) {
      isSeekingA = true
      scratchWasPlayingA = deck.isPlaying
    } else {
      isSeekingB = true
      scratchWasPlayingB = deck.isPlaying
    }
    if (deck.isPlaying) {
      if (deck.slipEnabled) {
        audioEngine?.setSlipScratching(deckIndex, true)
      }
      audioEngine?.setPlaying(deckIndex, false)
    } else if (deck.slipEnabled) {
      audioEngine?.setSlipScratching(deckIndex, true)
    }
  }

  fun onScratchRotateDegrees(deckIndex: Int, deltaDegrees: Float) {
    val deck = getDeck(deckIndex)
    if (!deck.isLoaded) return
    // One full 360-degree revolution equals 1.8 seconds of vinyl (classic 33 1/3 RPM feel).
    val deltaSec = (deltaDegrees / 360f) * 1.8f
    val dur = deck.durationSeconds.coerceAtLeast(0.1f)
    val nextPosSec = (deck.positionSeconds + deltaSec).coerceIn(0f, dur)
    val nextFrac = (nextPosSec / dur).coerceIn(0f, 1f)
    audioEngine?.seekPositionMs(deckIndex, nextPosSec * 1000.0)
    updateDeck(deckIndex) {
      it.copy(
        positionSeconds = nextPosSec,
        progressFraction = nextFrac,
        platterAngleDeg = (it.platterAngleDeg + deltaDegrees) % 360f,
      )
    }
  }

  fun onScratchEnd(deckIndex: Int) {
    val resume =
      if (deckIndex == NativeAudioEngine.DECK_A) {
        isSeekingA = false
        scratchWasPlayingA.also { scratchWasPlayingA = false }
      } else {
        isSeekingB = false
        scratchWasPlayingB.also { scratchWasPlayingB = false }
      }
    audioEngine?.setSlipScratching(deckIndex, false)
    if (resume) {
      audioEngine?.setPlaying(deckIndex, true)
    }
  }

  fun nudgeDeck(deckIndex: Int, deltaMs: Double) {
    val deck = getDeck(deckIndex)
    if (!deck.isLoaded) return
    audioEngine?.nudgeMs(deckIndex, deltaMs)
    val dur = deck.durationSeconds.coerceAtLeast(0.1f)
    val nextSec = (deck.positionSeconds + (deltaMs / 1000.0).toFloat()).coerceIn(0f, dur)
    updateDeck(deckIndex) {
      it.copy(positionSeconds = nextSec, progressFraction = (nextSec / dur).coerceIn(0f, 1f))
    }
  }

  // ---- Hot Cues ----

  fun onHotCueTap(deckIndex: Int, slotIndex: Int) {
    val deck = getDeck(deckIndex)
    val uri = deck.trackUri ?: return
    val existing = deck.hotCueForSlot(slotIndex)
    if (existing != null) {
      audioEngine?.seekPositionMs(deckIndex, existing.positionMs.toDouble())
      val durMs = (deck.durationSeconds * 1000f).coerceAtLeast(1f)
      updateDeck(deckIndex) {
        it.copy(
          positionSeconds = existing.positionMs / 1000f,
          progressFraction = (existing.positionMs / durMs).coerceIn(0f, 1f),
        )
      }
    } else {
      val posMs = deck.positionMs
      val colorHex = HOT_CUE_COLORS.getOrElse(slotIndex - 1) { "#00E5FF" }
      viewModelScope.launch {
        val updated = getRepository().setHotCue(uri, slotIndex, posMs, colorHex)
        if (getDeck(deckIndex).trackUri == uri) {
          updateDeck(deckIndex) { it.copy(hotCues = updated) }
        }
      }
    }
  }

  fun onHotCueLongPress(deckIndex: Int, slotIndex: Int) {
    val deck = getDeck(deckIndex)
    val uri = deck.trackUri ?: return
    if (deck.hotCueForSlot(slotIndex) == null) return
    viewModelScope.launch {
      val updated = getRepository().clearHotCue(uri, slotIndex)
      if (getDeck(deckIndex).trackUri == uri) {
        updateDeck(deckIndex) { it.copy(hotCues = updated) }
      }
    }
  }

  // ---- Seamless Loops ----

  fun onLoopIn(deckIndex: Int) {
    val deck = getDeck(deckIndex)
    if (!deck.isLoaded) return
    val inMs = deck.positionMs
    updateDeck(deckIndex) {
      it.copy(
        loopInMs = inMs,
        loopOutMs = it.loopOutMs?.takeIf { out -> out > inMs + 40L },
        activeLoopBeats = null,
        isLoopActive = false,
      )
    }
    audioEngine?.clearLoop(deckIndex)
  }

  fun onLoopOut(deckIndex: Int) {
    val deck = getDeck(deckIndex)
    val uri = deck.trackUri ?: return
    val inMs = deck.loopInMs ?: return
    val outMs = deck.positionMs
    if (outMs <= inMs + 40L) return

    audioEngine?.setLoopRangeMs(deckIndex, inMs.toDouble(), outMs.toDouble(), true)
    updateDeck(deckIndex) { it.copy(loopOutMs = outMs, isLoopActive = true, activeLoopBeats = null) }
    viewModelScope.launch {
      getRepository().saveLoop(LoopEntity(trackUri = uri, inPositionMs = inMs, outPositionMs = outMs, beatLength = null, label = "Manual"))
    }
  }

  fun onAutoLoop(deckIndex: Int, beats: Int) {
    val deck = getDeck(deckIndex)
    val uri = deck.trackUri ?: return
    val bpm = deck.bpm ?: return
    if (bpm <= 0f) return

    if (deck.isLoopActive && deck.activeLoopBeats == beats) {
      onExitLoop(deckIndex)
      return
    }

    val beatMs = 60_000.0 / bpm.toDouble()
    val currentMs = deck.positionMs.toDouble()
    val offsetMs = deck.beatOffsetMs.toDouble()
    val startMs =
      (if (currentMs >= offsetMs) offsetMs + round((currentMs - offsetMs) / beatMs) * beatMs else currentMs)
        .coerceAtLeast(0.0)
    val maxMs = (deck.durationSeconds * 1000.0).coerceAtLeast(startMs + 100.0)
    val endMs = (startMs + beatMs * beats).coerceAtMost(maxMs)
    if (endMs <= startMs + 40.0) return

    audioEngine?.setLoopRangeMs(deckIndex, startMs, endMs, true)
    updateDeck(deckIndex) {
      it.copy(loopInMs = startMs.toLong(), loopOutMs = endMs.toLong(), activeLoopBeats = beats, isLoopActive = true)
    }
    viewModelScope.launch {
      getRepository().saveLoop(LoopEntity(trackUri = uri, inPositionMs = startMs.toLong(), outPositionMs = endMs.toLong(), beatLength = beats, label = "${beats}B"))
    }
  }

  fun onExitLoop(deckIndex: Int) {
    audioEngine?.clearLoop(deckIndex)
    updateDeck(deckIndex) { it.copy(isLoopActive = false, activeLoopBeats = null) }
  }

  // ---- Stems, Gain, Sync, Key Lock, Transport, Mixer ----

  fun toggleStem(deckIndex: Int, stem: String) {
    val d = getDeck(deckIndex)
    val vocals = if (stem == "vocals") !d.stemVocals else d.stemVocals
    val drums = if (stem == "drums") !d.stemDrums else d.stemDrums
    val bass = if (stem == "bass") !d.stemBass else d.stemBass
    val melody = if (stem == "melody") !d.stemMelody else d.stemMelody
    audioEngine?.setStems(deckIndex, vocals, drums, bass, melody)
    updateDeck(deckIndex) {
      it.copy(stemVocals = vocals, stemDrums = drums, stemBass = bass, stemMelody = melody)
    }
  }

  fun setGain(deckIndex: Int, gain: Float) {
    val snapped = snapZero(gain, 0f, 2f, 0.04f, center = 1f)
    audioEngine?.setGain(deckIndex, snapped)
    updateDeck(deckIndex) { it.copy(gain = snapped) }
  }

  /**
   * True Beat-Sync:
   * 1. Matches this deck's playback speed to the opposite deck's effective BPM (BPM * pitchRate).
   * 2. Aligns playback phase to the nearest beatgrid downbeat within ±0.5 beat so grooves lock
   *    tightly without jarring skips.
   * 3. Highlights SYNC until manually overridden by moving the pitch slider.
   */
  fun onSyncDeck(deckIndex: Int) {
    val thisDeck = getDeck(deckIndex)
    val masterDeck = getDeck(1 - deckIndex)
    val thisBpm = thisDeck.bpm
    val masterEffectiveBpm = masterDeck.effectiveBpm
    if (thisBpm == null || thisBpm <= 0f || masterEffectiveBpm == null || masterEffectiveBpm <= 0f) return

    var targetRate = masterEffectiveBpm / thisBpm
    if (targetRate > 1.55f) targetRate *= 0.5f
    if (targetRate < 0.65f) targetRate *= 2.0f
    val clampedRate = targetRate.coerceIn(0.5f, 2.0f)

    // Apply matched tempo without clearing isSynced.
    audioEngine?.setPitch(deckIndex, clampedRate)
    audioEngine?.setFxBpm(deckIndex, thisBpm * clampedRate)

    // Phase-align to nearest beatgrid position (max shift ±0.5 beat).
    val masterBeatMs = 60_000.0 / masterEffectiveBpm.toDouble()
    val thisEffectiveBpm = thisBpm.toDouble() * clampedRate.toDouble()
    val thisBeatMs = 60_000.0 / thisEffectiveBpm
    var alignedPosSec = thisDeck.positionSeconds

    if (thisDeck.isLoaded && masterDeck.isLoaded && thisBeatMs > 50.0 && masterBeatMs > 50.0) {
      val masterPhase =
        positiveMod((masterDeck.positionMs.toDouble() - masterDeck.beatOffsetMs.toDouble()) / masterBeatMs, 1.0)
      val thisPhase =
        positiveMod((thisDeck.positionMs.toDouble() - thisDeck.beatOffsetMs.toDouble()) / thisBeatMs, 1.0)
      var phaseDelta = masterPhase - thisPhase
      if (phaseDelta > 0.5) phaseDelta -= 1.0
      if (phaseDelta < -0.5) phaseDelta += 1.0
      val shiftMs = phaseDelta * thisBeatMs
      val maxMs = (thisDeck.durationSeconds * 1000.0).coerceAtLeast(0.0)
      val targetMs = (thisDeck.positionMs.toDouble() + shiftMs).coerceIn(0.0, maxMs)
      audioEngine?.seekPositionMs(deckIndex, targetMs)
      alignedPosSec = (targetMs / 1000.0).toFloat()
    }

    val dur = thisDeck.durationSeconds.coerceAtLeast(0.1f)
    updateDeck(deckIndex) {
      it.copy(
        pitchRate = clampedRate,
        positionSeconds = alignedPosSec,
        progressFraction = (alignedPosSec / dur).coerceIn(0f, 1f),
        isSynced = true,
      )
    }
  }

  private fun positiveMod(value: Double, mod: Double): Double {
    val r = value % mod
    return if (r < 0.0) r + mod else r
  }

  fun togglePlayPause(deckIndex: Int) {
    val deck = getDeck(deckIndex)
    if (!deck.isLoaded || deck.isLoading) return
    val nextPlaying = !deck.isPlaying
    audioEngine?.setPlaying(deckIndex, nextPlaying)
    updateDeck(deckIndex) { it.copy(isPlaying = nextPlaying) }
    if (nextPlaying && deck.trackUri != null && deck.trackName != null) {
      viewModelScope.launch(Dispatchers.IO) {
        getRepository().logSessionPlay(
          SessionHistoryEntity(
            trackUri = deck.trackUri,
            title = deck.trackName,
            artist = deck.trackArtist ?: "Local File",
            deckLabel = deck.label,
            bpm = deck.bpm,
            musicalKey = deck.musicalKey,
          )
        )
      }
    }
  }

  fun cue(deckIndex: Int) {
    val deck = getDeck(deckIndex)
    if (!deck.isLoaded) return
    audioEngine?.cue(deckIndex)
    updateDeck(deckIndex) { it.copy(isPlaying = false, progressFraction = 0f, positionSeconds = 0f) }
  }

  fun onSeekPreview(deckIndex: Int, fraction: Float) {
    val clamped = fraction.coerceIn(0f, 1f)
    if (deckIndex == NativeAudioEngine.DECK_A) isSeekingA = true else isSeekingB = true
    updateDeck(deckIndex) { it.copy(progressFraction = clamped, positionSeconds = clamped * it.durationSeconds) }
  }

  fun onSeekCommit(deckIndex: Int, fraction: Float) {
    val clamped = fraction.coerceIn(0f, 1f)
    audioEngine?.seekFraction(deckIndex, clamped)
    updateDeck(deckIndex) { it.copy(progressFraction = clamped, positionSeconds = clamped * it.durationSeconds) }
    if (deckIndex == NativeAudioEngine.DECK_A) isSeekingA = false else isSeekingB = false
  }

  fun setVolume(deckIndex: Int, volume: Float) {
    val clamped = volume.coerceIn(0f, 1.0f)
    audioEngine?.setVolume(deckIndex, clamped)
    updateDeck(deckIndex) { it.copy(volume = clamped) }
  }

  fun setPitch(deckIndex: Int, rate: Float) {
    val snapped = snapZero(rate, 0.5f, 2.0f, 0.012f, center = 1f)
    audioEngine?.setPitch(deckIndex, snapped)
    getDeck(deckIndex).bpm?.let { bpm -> audioEngine?.setFxBpm(deckIndex, bpm * snapped) }
    // Manual pitch adjustment disengages active SYNC highlight.
    updateDeck(deckIndex) { it.copy(pitchRate = snapped, isSynced = false) }
  }

  // ---- Phase 4B: True Slip Mode ----

  fun toggleSlipMode(deckIndex: Int) {
    val next = !getDeck(deckIndex).slipEnabled
    audioEngine?.setSlipEnabled(deckIndex, next)
    updateDeck(deckIndex) {
      it.copy(
        slipEnabled = next,
        slipDiverged = if (!next) false else it.slipDiverged,
      )
    }
  }

  fun onHotCuePressSlip(deckIndex: Int, slotIndex: Int) {
    val deck = getDeck(deckIndex)
    val existing = deck.hotCueForSlot(slotIndex)
    if (existing != null && deck.slipEnabled) {
      audioEngine?.setSlipHotCueHeld(deckIndex, true, existing.positionMs.toDouble())
      val durMs = (deck.durationSeconds * 1000f).coerceAtLeast(1f)
      updateDeck(deckIndex) {
        it.copy(
          positionSeconds = existing.positionMs / 1000f,
          progressFraction = (existing.positionMs / durMs).coerceIn(0f, 1f),
        )
      }
    } else {
      onHotCueTap(deckIndex, slotIndex)
    }
  }

  fun onHotCueReleaseSlip(deckIndex: Int) {
    val deck = getDeck(deckIndex)
    if (deck.slipEnabled) {
      audioEngine?.setSlipHotCueHeld(deckIndex, false, 0.0)
    }
  }

  // ---- Phase 4B: Real-Time Per-Deck FX Strip ----

  fun setFxHoldMode(deckIndex: Int, holdMode: Boolean) {
    updateDeck(deckIndex) { it.copy(fx = it.fx.copy(holdMode = holdMode)) }
  }

  fun setFxWetDry(deckIndex: Int, value: Float) {
    val clamped = value.coerceIn(0f, 1f)
    audioEngine?.setFxWetDry(deckIndex, clamped)
    updateDeck(deckIndex) { it.copy(fx = it.fx.copy(wetDry = clamped)) }
  }

  fun setFxParam(deckIndex: Int, value: Float) {
    val clamped = value.coerceIn(0f, 1f)
    audioEngine?.setFxParam(deckIndex, clamped)
    updateDeck(deckIndex) { it.copy(fx = it.fx.copy(param = clamped)) }
  }

  fun setFxBeatDivision(deckIndex: Int, divIndex: Int) {
    val clamped = divIndex.coerceIn(0, 3)
    audioEngine?.setFxBeatDivision(deckIndex, clamped)
    updateDeck(deckIndex) { it.copy(fx = it.fx.copy(beatDivIndex = clamped)) }
  }

  fun setFxEffectState(deckIndex: Int, fxKey: String, active: Boolean) {
    getDeck(deckIndex).effectiveBpm?.let { audioEngine?.setFxBpm(deckIndex, it) }
    when (fxKey) {
      "echo" -> {
        audioEngine?.setFxEcho(deckIndex, active)
        updateDeck(deckIndex) { it.copy(fx = it.fx.copy(echoActive = active)) }
      }
      "reverb" -> {
        audioEngine?.setFxReverb(deckIndex, active)
        updateDeck(deckIndex) { it.copy(fx = it.fx.copy(reverbActive = active)) }
      }
      "flanger" -> {
        audioEngine?.setFxFlanger(deckIndex, active)
        updateDeck(deckIndex) { it.copy(fx = it.fx.copy(flangerActive = active)) }
      }
      "tape" -> {
        audioEngine?.setFxTapeStop(deckIndex, active)
        updateDeck(deckIndex) { it.copy(fx = it.fx.copy(tapeStopActive = active)) }
      }
    }
  }

  // ---- Phase 4B: One-Shot Polyphonic Sampler Pads ----

  fun triggerSamplerPad(padIndex: Int) {
    if (padIndex !in 0..7) return
    ensureEngineStarted()
    audioEngine?.triggerSamplePad(padIndex)
  }

  fun setSamplerVolume(volume: Float) {
    val clamped = volume.coerceIn(0f, 1.2f)
    audioEngine?.setSamplerVolume(clamped)
    _uiState.update { it.copy(samplerVolume = clamped) }
  }

  fun importCustomSampleForPad(context: Context, padIndex: Int, uri: Uri) {
    if (padIndex !in 0..7) return
    val ctx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) {
      val result = AudioDecoder.decode(ctx, uri)
      result
        .onSuccess { decoded ->
          val samplerDir = File(ctx.filesDir, "sampler").apply { mkdirs() }
          val ext = decoded.displayName.substringAfterLast('.', "wav").take(4).lowercase()
          val destFile = File(samplerDir, "pad_${padIndex}.$ext")
          runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
              destFile.outputStream().use { output -> input.copyTo(output) }
            }
          }
          val label = decoded.displayName.substringBeforeLast('.').take(10).uppercase()
          audioEngine?.loadSample(padIndex, decoded.pcmStereo, decoded.frameCount, decoded.sampleRate)
          val colorHex = defaultSamplerPads().getOrNull(padIndex)?.colorHex ?: "#00E5FF"
          getRepository().saveSamplerPad(
            SamplerPadEntity(
              padIndex = padIndex,
              label = label,
              localFilePath = destFile.absolutePath,
              colorHex = colorHex,
              isCustom = true,
            )
          )
          _uiState.update { state ->
            val updated =
              state.samplerPads.map { pad ->
                if (pad.padIndex == padIndex) pad.copy(label = label, isLoaded = true, isCustom = true)
                else pad
              }
            state.copy(samplerPads = updated, infoBannerMessage = "Loaded sample \"$label\" on Pad ${padIndex + 1}")
          }
        }
        .onFailure { err ->
          _uiState.update { it.copy(infoBannerMessage = "Sample load failed: ${err.message ?: "Unsupported format"}") }
        }
    }
  }

  private suspend fun loadSavedSamplerPadsFromRoom(repo: LibraryRepository, engine: NativeAudioEngine) {
    val saved = runCatching { repo.getSamplerPads() }.getOrDefault(emptyList())
    if (saved.isEmpty()) return
    saved.forEach { entity ->
      val file = File(entity.localFilePath)
      if (file.exists() && file.length() > 0L) {
        val decoded = AudioDecoder.decode(appContext, Uri.fromFile(file)).getOrNull()
        if (decoded != null) {
          engine.loadSample(entity.padIndex, decoded.pcmStereo, decoded.frameCount, decoded.sampleRate)
        }
      }
    }
    _uiState.update { state ->
      val byIdx = saved.associateBy { it.padIndex }
      val updated =
        state.samplerPads.map { pad ->
          val e = byIdx[pad.padIndex]
          if (e != null && File(e.localFilePath).exists()) {
            pad.copy(label = e.label, isLoaded = true, isCustom = true, colorHex = e.colorHex)
          } else {
            pad
          }
        }
      state.copy(samplerPads = updated)
    }
  }

  fun setEqLow(deckIndex: Int, gainDb: Float) {
    val snapped = snapZero(gainDb, -24f, 6f, 0.35f)
    val d = getDeck(deckIndex)
    audioEngine?.setEq(deckIndex, snapped, d.eqMidDb, d.eqHighDb)
    updateDeck(deckIndex) { it.copy(eqLowDb = snapped) }
  }

  fun setEqMid(deckIndex: Int, gainDb: Float) {
    val snapped = snapZero(gainDb, -24f, 6f, 0.35f)
    val d = getDeck(deckIndex)
    audioEngine?.setEq(deckIndex, d.eqLowDb, snapped, d.eqHighDb)
    updateDeck(deckIndex) { it.copy(eqMidDb = snapped) }
  }

  fun setEqHigh(deckIndex: Int, gainDb: Float) {
    val snapped = snapZero(gainDb, -24f, 6f, 0.35f)
    val d = getDeck(deckIndex)
    audioEngine?.setEq(deckIndex, d.eqLowDb, d.eqMidDb, snapped)
    updateDeck(deckIndex) { it.copy(eqHighDb = snapped) }
  }

  fun setFilter(deckIndex: Int, amount: Float) {
    val snapped = snapZero(amount, -1f, 1f, 0.03f)
    audioEngine?.setFilter(deckIndex, snapped)
    updateDeck(deckIndex) { it.copy(filterKnob = snapped) }
  }

  fun setCrossfader(value: Float) {
    if (autoFadeJob?.isActive == true) {
      autoFadeJob?.cancel()
      autoFadeJob = null
    }
    val snapped = snapZero(value, -1f, 1f, 0.025f)
    audioEngine?.setCrossfader(snapped)
    _uiState.update { it.copy(crossfader = snapped, autoFadeActive = false) }
  }

  // ---- Auto-Fade Crossfader Transition ----

  fun cycleAutoFadeDuration() {
    val options = listOf(2, 4, 6, 8, 12)
    _uiState.update { state ->
      val idx = options.indexOf(state.autoFadeDurationSec)
      val next = options[(idx + 1) % options.size]
      state.copy(autoFadeDurationSec = next)
    }
  }

  fun triggerAutoFade() {
    if (autoFadeJob?.isActive == true) {
      autoFadeJob?.cancel()
      autoFadeJob = null
      _uiState.update { it.copy(autoFadeActive = false) }
      return
    }
    val current = _uiState.value
    val startXf = current.crossfader
    val targetXf = if (startXf >= 0f) -1f else 1f
    val targetDeckIdx = if (targetXf < 0f) NativeAudioEngine.DECK_A else NativeAudioEngine.DECK_B
    val targetDeck = getDeck(targetDeckIdx)
    if (targetDeck.isLoaded && !targetDeck.isPlaying) {
      audioEngine?.setPlaying(targetDeckIdx, true)
      updateDeck(targetDeckIdx) { it.copy(isPlaying = true) }
    }
    val durationMs = current.autoFadeDurationSec.coerceIn(2, 12) * 1000L
    _uiState.update { it.copy(autoFadeActive = true) }
    autoFadeJob =
      viewModelScope.launch {
        val stepMs = 25L
        val steps = (durationMs / stepMs).coerceAtLeast(1L)
        for (i in 1..steps) {
          val t = i.toFloat() / steps.toFloat()
          val smooth = t * t * (3f - 2f * t)
          val xf = startXf + (targetXf - startXf) * smooth
          audioEngine?.setCrossfader(xf)
          _uiState.update { it.copy(crossfader = xf) }
          delay(stepMs)
        }
        audioEngine?.setCrossfader(targetXf)
        _uiState.update { it.copy(crossfader = targetXf, autoFadeActive = false) }
        autoFadeJob = null
      }
  }

  // ---- 10-Band Graphic Equalizer ----

  fun setEq10Enabled(deckIndex: Int, enabled: Boolean) {
    audioEngine?.setEq10Enabled(deckIndex, enabled)
    updateDeck(deckIndex) { it.copy(eq10Enabled = enabled) }
  }

  fun setEq10Band(deckIndex: Int, bandIndex: Int, gainDb: Float) {
    if (bandIndex !in 0..9) return
    val snapped = snapZero(gainDb, -12f, 12f, 0.35f)
    audioEngine?.setEq10Band(deckIndex, bandIndex, snapped)
    if (!getDeck(deckIndex).eq10Enabled) {
      audioEngine?.setEq10Enabled(deckIndex, true)
    }
    updateDeck(deckIndex) { deck ->
      val updated = deck.eq10Bands.toMutableList()
      updated[bandIndex] = snapped
      deck.copy(eq10Enabled = true, eq10Bands = updated)
    }
  }

  fun applyEq10Preset(deckIndex: Int, preset: Eq10Preset) {
    val shouldEnable = preset != Eq10Preset.FLAT
    audioEngine?.setEq10Enabled(deckIndex, shouldEnable)
    preset.gainsDb.forEachIndexed { idx, gain ->
      audioEngine?.setEq10Band(deckIndex, idx, gain)
    }
    updateDeck(deckIndex) {
      it.copy(eq10Enabled = shouldEnable, eq10Bands = preset.gainsDb, eq10Preset = preset)
    }
  }

  // ---- Momentary Pitch Bend (- / + Nudge) ----

  fun setPitchBend(deckIndex: Int, delta: Float) {
    val clampedDelta = delta.coerceIn(-0.08f, 0.08f)
    val d = getDeck(deckIndex)
    val effectiveRate = (d.pitchRate + clampedDelta).coerceIn(0.5f, 2.0f)
    audioEngine?.setPitch(deckIndex, effectiveRate)
    d.bpm?.let { audioEngine?.setFxBpm(deckIndex, it * effectiveRate) }
    updateDeck(deckIndex) { it.copy(pitchBendDelta = clampedDelta) }
  }

  fun setMasterVolume(volume: Float) {
    val clamped = volume.coerceIn(0f, 1.2f)
    audioEngine?.setMasterVolume(clamped)
    _uiState.update { it.copy(masterVolume = clamped) }
  }

  fun dismissDeckError(deckIndex: Int) {
    updateDeck(deckIndex) { it.copy(errorMessage = null) }
  }

  override fun onCleared() {
    isCleared = true
    val engine = audioEngine
    audioEngine = null
    if (_uiState.value.isRecording) {
      engine?.setRecording(false)
      runCatching { activeRecorder?.finish() }
    }
    autoFadeJob?.cancel()
    recordingJob?.cancel()
    telemetryJob?.cancel()
    loadJobs.forEach { it?.cancel() }
    analysisJobs.forEach { it?.cancel() }
    engine?.release()
    super.onCleared()
  }

  private fun getDeck(deckIndex: Int): DeckUiState =
    if (deckIndex == NativeAudioEngine.DECK_A) _uiState.value.deckA else _uiState.value.deckB

  private fun updateDeck(deckIndex: Int, transform: (DeckUiState) -> DeckUiState) {
    _uiState.update { state ->
      if (deckIndex == NativeAudioEngine.DECK_A) state.copy(deckA = transform(state.deckA))
      else state.copy(deckB = transform(state.deckB))
    }
  }

  private fun snapZero(
    value: Float,
    minVal: Float,
    maxVal: Float,
    threshold: Float,
    center: Float = 0f,
  ): Float {
    val clamped = value.coerceIn(minVal, maxVal)
    return if (abs(clamped - center) <= threshold) center else clamped
  }

  companion object {
    val HOT_CUE_COLORS = listOf("#00E5FF", "#38B6FF", "#FF4B5C", "#B04BFF")
  }
}

fun buildStage3DState(uiState: DjConsoleUiState): Stage3DState {
  fun DeckUiState.to3DSnapshot(): Deck3DSnapshot =
    Deck3DSnapshot(
      title = trackName ?: "DECK $label",
      bpm = effectiveBpm ?: bpm,
      musicalKey = musicalKey,
      progressFraction = progressFraction,
      remainingSeconds = remainingSeconds,
      platterAngleDeg = platterAngleDeg,
      isLoaded = isLoaded,
      isPlaying = isPlaying,
      rms = max(rmsL, rmsR),
      stemVocals = stemVocals,
      stemDrums = stemDrums,
      stemBass = stemBass,
      stemMelody = stemMelody,
    )

  return Stage3DState(
    deckA = uiState.deckA.to3DSnapshot(),
    deckB = uiState.deckB.to3DSnapshot(),
    bassRms = uiState.bassRms,
    midRms = uiState.midRms,
    highRms = uiState.highRms,
    crossfader = uiState.crossfader,
    ecoQuality = uiState.eco3DQuality,
    cameraPreset = uiState.cameraPreset,
  )
}
