#pragma once

#include <atomic>
#include <cstdint>

#include "BiquadFilter.h"
#include "DeckFx.h"
#include "TimeStretcher.h"
#include "TrackBuffer.h"

namespace decklab {

/**
 * Real-time safe single DJ deck.
 * All setters are lock-free atomics safe to call from the UI or control threads.
 * processAdd() performs ZERO heap allocations, ZERO locks, and ZERO deallocations.
 */
class Deck {
public:
    Deck() = default;

    // Called from control thread only (serialized by AudioEngine::controlMutex_).
    const TrackBuffer* swapTrack(const TrackBuffer* newBuffer) noexcept;
    void updateTotalFrames(int64_t frames) noexcept {
        totalFrames_.store(frames > 0 ? frames : 0, std::memory_order_release);
    }
    const TrackBuffer* activeBuffer() const noexcept {
        return activeBuffer_.load(std::memory_order_acquire);
    }

    void setPlaying(bool playing) noexcept;
    void cue() noexcept;
    void seekFraction(float fraction) noexcept;
    void seekPositionMs(double positionMs) noexcept;
    void nudgeMs(double deltaMs) noexcept;
    void setGain(float gain) noexcept;
    void setVolume(float volume) noexcept;
    void setPitch(float rate) noexcept;
    void setEq(float lowDb, float midDb, float highDb) noexcept;
    static constexpr int32_t kEq10BandCount = 10;
    void setEq10Band(int32_t bandIndex, float gainDb) noexcept;
    void setEq10Enabled(bool enabled) noexcept;
    void setFilter(float amount) noexcept;
    void setStems(bool vocals, bool drums, bool bass, bool melody) noexcept;

    // Real-time seamless looping (lock-free atomics).
    void setLoopRangeMs(double startMs, double endMs, bool enabled) noexcept;
    void clearLoop() noexcept;

    // Real-time FX chain & Tape Stop (lock-free atomics).
    void setFxExtra(int32_t kind, bool on) noexcept { fx_.setExtra(kind, on); }
    void setFxEcho(bool active) noexcept { fx_.setEchoActive(active); }
    void setFxReverb(bool active) noexcept { fx_.setReverbActive(active); }
    void setFxFlanger(bool active) noexcept { fx_.setFlangerActive(active); }
    void setFxTapeStop(bool active) noexcept;
    void setFxWetDry(float wetDry) noexcept { fx_.setWetDry(wetDry); }
    void setFxParam(float param) noexcept;
    void setFxBeatDivision(int32_t divIndex) noexcept { fx_.setBeatDivision(divIndex); }
    void setFxBpm(float bpm) noexcept { fx_.setBpm(bpm); }

    // True Slip Mode (lock-free atomics).
    void setSlipEnabled(bool enabled) noexcept;
    void setSlipScratching(bool active) noexcept;
    void setSlipHotCueHeld(bool held, double targetMs) noexcept;

    // Vinyl Scratch Engine (Stage 3, lock-free atomics).
    // Action modes: 0=None, 1=Backspin, 2=Brake, 3=Baby, 4=Chirp, 5=Transformer.
    static constexpr int32_t kScratchNone = 0;
    static constexpr int32_t kScratchBackspin = 1;
    static constexpr int32_t kScratchBrake = 2;
    static constexpr int32_t kScratchBaby = 3;
    static constexpr int32_t kScratchChirp = 4;
    static constexpr int32_t kScratchTransformer = 5;

    void setScratchActive(bool active, int64_t eventUptimeNs) noexcept;
    void setScratchVelocity(float rate, int64_t eventUptimeNs) noexcept;
    void setOuterRingNudge(float rateDelta) noexcept;
    void triggerBackspin() noexcept;
    void triggerBrake() noexcept;
    void setScratchPattern(int32_t mode, float bpm) noexcept;

    // Key Lock / Master Tempo hook (wired to TimeStretcher interface).
    void setKeyLock(bool enabled) noexcept;
    bool isKeyLockAvailable() const noexcept { return timeStretcher_.isAvailable(); }

    // Real-time audio thread only. Accumulates stereo output into mixL/mixR buffers
    // and optional pre-crossfader cueL/cueR buffers for split-audio headphone cueing.
    void processAdd(
        float* mixL,
        float* mixR,
        float* cueL,
        float* cueR,
        int32_t numFrames,
        int32_t engineSampleRate,
        float targetCrossfaderGain
    ) noexcept;

    void setHeadphoneCue(bool enabled) noexcept { headphoneCue_.store(enabled, std::memory_order_relaxed); }

    DeckTelemetry getTelemetryAndDecayPeaks() const noexcept;

private:
    void updateDspIfNeeded(float sampleRate) noexcept;
    void beginSlipIfNeeded() noexcept;
    void tryExitSlipAndSnap() noexcept;
    static int64_t monotonicNowNs() noexcept;

    // Lock-free track buffer pointer (written on control thread, read on audio thread).
    std::atomic<const TrackBuffer*> activeBuffer_{nullptr};
    std::atomic<int64_t> totalFrames_{0};
    std::atomic<int32_t> trackSampleRate_{48000};

    // Transport & mixer parameters (atomics; zero locks).
    std::atomic<bool> playing_{false};
    std::atomic<double> playheadFrames_{0.0};
    std::atomic<bool> resetFiltersFlag_{false};

    // Slip Mode ghost playhead state.
    std::atomic<bool> slipEnabled_{false};
    std::atomic<bool> slipActive_{false};
    std::atomic<bool> slipScratching_{false};
    std::atomic<bool> slipHotCueHeld_{false};
    std::atomic<bool> slipLoopActive_{false};
    std::atomic<bool> slipWasPlayingBeforeAction_{false};
    std::atomic<double> ghostPlayheadFrames_{0.0};

    // Vinyl Scratch state (lock-free atomics).
    std::atomic<bool> scratchActive_{false};
    std::atomic<float> scratchTargetVelocity_{0.0f};
    std::atomic<bool> scratchWasPlaying_{false};
    std::atomic<bool> scratchReleaseRampActive_{false};
    std::atomic<bool> scratchDeclickFlag_{false};
    std::atomic<bool> scratchHeldSilent_{false};
    std::atomic<float> outerRingNudge_{0.0f};
    std::atomic<int32_t> scratchActionMode_{kScratchNone};
    std::atomic<bool> scratchActionResetFlag_{false};
    std::atomic<float> scratchPatternBpm_{0.0f};
    std::atomic<bool> actionWasPlaying_{false};
    // Touch-to-sound latency measurement (monotonic nanoseconds).
    std::atomic<int64_t> pendingTouchNs_{0};
    std::atomic<float> lastTouchToSoundMs_{-1.0f};

    // Tape Stop state.
    std::atomic<bool> tapeStopActive_{false};
    std::atomic<float> fxParamCopy_{0.50f};
    std::atomic<bool> tapeStopPausedDeck_{false};

    std::atomic<float> gain_{1.0f};
    std::atomic<float> volume_{0.85f};
    std::atomic<float> playbackRate_{1.0f};
    std::atomic<float> eqLowDb_{0.0f};
    std::atomic<float> eqMidDb_{0.0f};
    std::atomic<float> eqHighDb_{0.0f};
    std::atomic<bool> eq10Enabled_{false};
    std::atomic<float> eq10Db_[kEq10BandCount]{};
    std::atomic<float> filterKnob_{0.0f}; // -1.0 = LPF, 0.0 = flat, +1.0 = HPF

    // 4-stem EQ approximation flags (true = active/heard, false = muted/attenuated).
    std::atomic<bool> stemVocals_{true};
    std::atomic<bool> stemDrums_{true};
    std::atomic<bool> stemBass_{true};
    std::atomic<bool> stemMelody_{true};

    // Loop parameters (atomics; zero locks).
    std::atomic<bool> loopEnabled_{false};
    std::atomic<double> loopStartFrames_{0.0};
    std::atomic<double> loopEndFrames_{0.0};

    // Key lock hook state.
    std::atomic<bool> keyLockEnabled_{false};
    std::atomic<bool> headphoneCue_{false};
    PassThroughTimeStretcher timeStretcher_;

    // Peak & RMS telemetry (audio thread writes atomically, UI thread reads & decays).
    mutable std::atomic<float> peakL_{0.0f};
    mutable std::atomic<float> peakR_{0.0f};
    mutable std::atomic<float> rmsL_{0.0f};
    mutable std::atomic<float> rmsR_{0.0f};

    // Audio-thread-only smoothed parameter state & filter instances.
    float smoothedGain_ = 1.0f;
    float smoothedVolume_ = 0.85f;
    float smoothedRate_ = 1.0f;
    float smoothedScratchVel_ = 0.0f;
    float scratchGateGain_ = 1.0f;
    float scratchDeclickGain_ = 1.0f;
    int32_t scratchDeclickSamplesLeft_ = 0;
    float smoothedNudge_ = 0.0f;
    float smoothedCrossfaderGain_ = 0.70710678f;
    float tapeStopMult_ = 1.0f;
    bool prevTapeStopActive_ = false;
    float actionElapsedSec_ = 0.0f;
    float brakeStartRate_ = 1.0f;
    double patternBeatPhase_ = 0.0;
    double patternOriginFrames_ = 0.0;
    float releaseTargetRate_ = 1.0f;
    bool releaseRampStarted_ = false;
    float releaseRampElapsedSec_ = 0.0f;
    float releaseStartRate_ = 0.0f;

    float cachedSampleRate_ = 0.0f;
    float cachedLowDb_ = 0.0f;
    float cachedMidDb_ = 0.0f;
    float cachedHighDb_ = 0.0f;
    bool cachedEq10Enabled_ = false;
    float cachedEq10Db_[kEq10BandCount]{};
    float cachedFilterKnob_ = 0.0f;
    uint8_t cachedStemMask_ = 0x0F;

    BiquadFilter lowShelf_;
    BiquadFilter midPeak_;
    BiquadFilter highShelf_;
    BiquadFilter eq10Bands_[kEq10BandCount];
    BiquadFilter djFilter_;
    // Lightweight stem EQ approximation filters (bypassed when all stems are enabled).
    BiquadFilter stemBassCut_;
    BiquadFilter stemVocalCut_;
    BiquadFilter stemDrumsCut_;
    BiquadFilter stemMelodyCut_;

    // Pre-allocated real-time FX processor (Echo, Reverb, Flanger).
    DeckFx fx_;
};

} // namespace decklab
