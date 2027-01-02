#pragma once

#include <array>
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <vector>

#include <oboe/Oboe.h>

#include "Deck.h"
#include "SamplePlayer.h"
#include "TrackBuffer.h"

namespace decklab {

struct EngineInfo {
    int32_t sampleRate = 48000;
    int32_t framesPerBurst = 0;
    int32_t bufferSizeFrames = 0;
    int32_t isLowLatency = 0;
    int32_t isAAudio = 0;
    int32_t isExclusive = 0;
};

/**
 * Dual-deck low-latency Oboe audio engine.
 * - Zero locks and zero heap allocations inside onAudioReady().
 * - Control thread serializes stream lifecycle and retired PCM buffer reclamation.
 * - Smooth equal-power crossfader + master gain + soft-clip limiter.
 */
class AudioEngine final : public oboe::AudioStreamDataCallback,
                          public oboe::AudioStreamErrorCallback {
public:
    static constexpr int32_t kDeckCount = 2;
    static constexpr int32_t kMaxBlockFrames = 4096;

    AudioEngine();
    ~AudioEngine() override;

    AudioEngine(const AudioEngine&) = delete;
    AudioEngine& operator=(const AudioEngine&) = delete;

    bool start();
    void stop();

    void loadTrack(int32_t deckIndex, std::vector<float>&& pcmStereo, int64_t frameCount, int32_t sampleRate);
    bool beginTrackLoad(int32_t deckIndex, int32_t sampleRate, int64_t estimatedFrames);
    bool appendTrackChunk(int32_t deckIndex, const float* pcmInterleaved, int32_t floatCount);
    bool analyzeStagingTrack(
        int32_t deckIndex,
        float& outBpm,
        float& outBeatOffsetMs,
        int32_t& outKeyIndex,
        float& outConfidence,
        float& outEnergy,
        float& outIntroEndMs,
        float& outOutroStartMs
    );
    int64_t finishTrackLoad(int32_t deckIndex);
    bool publishTrackLoad(int32_t deckIndex);
    void cancelTrackLoad(int32_t deckIndex);
    void unloadTrack(int32_t deckIndex);

    void setPlaying(int32_t deckIndex, bool playing) noexcept;
    void cue(int32_t deckIndex) noexcept;
    void seekFraction(int32_t deckIndex, float fraction) noexcept;
    void seekPositionMs(int32_t deckIndex, double positionMs) noexcept;
    void nudgeMs(int32_t deckIndex, double deltaMs) noexcept;
    void setGain(int32_t deckIndex, float gain) noexcept;
    void setVolume(int32_t deckIndex, float volume) noexcept;
    void setPitch(int32_t deckIndex, float rate) noexcept;
    void setEq(int32_t deckIndex, float lowDb, float midDb, float highDb) noexcept;
    void setEq10Band(int32_t deckIndex, int32_t bandIndex, float gainDb) noexcept;
    void setEq10Enabled(int32_t deckIndex, bool enabled) noexcept;
    void setFilter(int32_t deckIndex, float amount) noexcept;
    void setStems(int32_t deckIndex, bool vocals, bool drums, bool bass, bool melody) noexcept;
    void setLoopRangeMs(int32_t deckIndex, double startMs, double endMs, bool enabled) noexcept;
    void clearLoop(int32_t deckIndex) noexcept;

    // Real-time FX chain & Tape Stop (lock-free atomics).
    void setFxExtra(int32_t deckIndex, int32_t kind, bool on) noexcept {
        if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setFxExtra(kind, on);
    }
    void setFxEcho(int32_t deckIndex, bool active) noexcept;
    void setFxReverb(int32_t deckIndex, bool active) noexcept;
    void setFxFlanger(int32_t deckIndex, bool active) noexcept;
    void setFxTapeStop(int32_t deckIndex, bool active) noexcept;
    void setFxWetDry(int32_t deckIndex, float wetDry) noexcept;
    void setFxParam(int32_t deckIndex, float param) noexcept;
    void setFxBeatDivision(int32_t deckIndex, int32_t divIndex) noexcept;
    void setFxBpm(int32_t deckIndex, float bpm) noexcept;

    // True Slip Mode (lock-free atomics).
    void setSlipEnabled(int32_t deckIndex, bool enabled) noexcept;
    void setSlipScratching(int32_t deckIndex, bool active) noexcept;
    void setSlipHotCueHeld(int32_t deckIndex, bool held, double targetMs) noexcept;

    // Vinyl Scratch Engine (Stage 3, lock-free atomics).
    void setScratchActive(int32_t deckIndex, bool active, int64_t eventUptimeNs) noexcept;
    void setScratchVelocity(int32_t deckIndex, float rate, int64_t eventUptimeNs) noexcept;
    void setOuterRingNudge(int32_t deckIndex, float rateDelta) noexcept;
    void triggerBackspin(int32_t deckIndex) noexcept;
    void triggerBrake(int32_t deckIndex) noexcept;
    void setScratchPattern(int32_t deckIndex, int32_t mode, float bpm) noexcept;

    // Polyphonic One-Shot Sampler (8 pads, routed into post-crossfader master mix).
    void loadSample(int32_t padIndex, std::vector<float>&& pcmStereo, int64_t frameCount, int32_t sampleRate);
    void triggerSamplePad(int32_t padIndex) noexcept;
    void setSamplerVolume(float volume) noexcept;
    uint32_t getActiveSamplerMask() const noexcept;

    void setKeyLock(int32_t deckIndex, bool enabled) noexcept;
    bool isKeyLockAvailable() const noexcept;

    void setCrossfader(float value) noexcept; // -1.0 (Deck A) to +1.0 (Deck B)
    void setMasterVolume(float volume) noexcept;

    // Lock-free master mix recording (SPSC ring buffer drained off audio thread).
    void setRecording(bool recording) noexcept;
    int32_t readRecordedSamples(float* outInterleaved, int32_t maxSamples) noexcept;
    void getRecordingTelemetry(float& outElapsedSec, float& outPeakDb, bool& outClipped) const noexcept;

    DeckTelemetry getDeckTelemetry(int32_t deckIndex) const noexcept;
    void getMasterPeaks(float& outL, float& outR) const noexcept;
    void getMasterMeters(float& outPeakL, float& outPeakR, float& outRmsL, float& outRmsR) const noexcept;
    void getMasterEnergyBands(float& outBassRms, float& outMidRms, float& outHighRms, float& outPeakL, float& outPeakR) const noexcept;
    void setSplitCueMode(bool enabled) noexcept;
    void setHeadphoneCue(int32_t deckIndex, bool enabled) noexcept;
    void setCueMasterMix(float mix) noexcept; // 0.0 = Cue only, 1.0 = Master only
    EngineInfo getEngineInfo() const noexcept;

    // oboe::AudioStreamDataCallback
    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* oboeStream,
        void* audioData,
        int32_t numFrames
    ) override;

    // oboe::AudioStreamErrorCallback
    void onErrorAfterClose(oboe::AudioStream* oboeStream, oboe::Result error) override;

private:
    // Progressive load: fixed-size buffer filled while it may already be playing.
    TrackBuffer* pending_[2] = {nullptr, nullptr};
    TrackBuffer* live_[2] = {nullptr, nullptr};
    size_t written_[2] = {0, 0};
    void publishLocked(int32_t deckIndex);

    static constexpr uint32_t kRecRingSize = 262144; // ~2.7s stereo float ring buffer (power of 2)

    struct RetiredBuffer {
        const TrackBuffer* buffer = nullptr;
        uint64_t retiredAtEpoch = 0;
    };

    bool openAndStartStreamLocked();
    void reapRetiredBuffersLocked(bool forceAll);

    static inline float softClip(float x) noexcept {
        constexpr float kThreshold = 0.85f;
        const float ax = std::fabs(x);
        if (ax <= kThreshold) {
            return x;
        }
        const float sign = (x >= 0.0f) ? 1.0f : -1.0f;
        const float excess = (ax - kThreshold) / (1.0f - kThreshold);
        const float compressed = kThreshold + (1.0f - kThreshold) * std::tanh(excess);
        return sign * compressed;
    }

    mutable std::mutex controlMutex_;
    std::array<std::mutex, kDeckCount> loadMutex_;
    std::shared_ptr<oboe::AudioStream> stream_;
    std::vector<RetiredBuffer> retiredBuffers_;

    std::array<Deck, kDeckCount> decks_;
    std::array<std::vector<float>, kDeckCount> stagingSamples_;
    std::array<int32_t, kDeckCount> stagingSampleRates_{48000, 48000};
    SamplePlayer samplePlayer_;

    std::atomic<float> crossfader_{0.0f};
    std::atomic<float> masterVolume_{0.85f};
    std::atomic<int32_t> engineSampleRate_{48000};

    std::atomic<bool> shuttingDown_{false};
    std::atomic<bool> streamRunning_{false};
    std::atomic<bool> inCallback_{false};
    std::atomic<uint64_t> callbackEpoch_{0};

    mutable std::atomic<float> masterPeakL_{0.0f};
    mutable std::atomic<float> masterPeakR_{0.0f};
    mutable std::atomic<float> masterRmsL_{0.0f};
    mutable std::atomic<float> masterRmsR_{0.0f};
    mutable std::atomic<float> bassRms_{0.0f};
    mutable std::atomic<float> midRms_{0.0f};
    mutable std::atomic<float> highRms_{0.0f};

    // Split-Audio Pre-Cueing Mode (Master Mono -> Left, Headphone Cue Mono -> Right).
    std::atomic<bool> splitCueMode_{false};
    std::atomic<float> cueMasterMix_{0.35f};

    // Lock-free SPSC recording ring buffer (audio thread writes, background thread reads).
    std::atomic<bool> isRecording_{false};
    std::atomic<uint32_t> recWriteIdx_{0};
    std::atomic<uint32_t> recReadIdx_{0};
    std::atomic<uint64_t> recFramesWritten_{0};
    mutable std::atomic<float> recPeakLinear_{0.0f};
    mutable std::atomic<bool> recClipWarning_{false};
    std::vector<float> recRingBuffer_;

    // Audio-thread-only preallocated scratch buffers (zero heap alloc in callback).
    std::array<float, kMaxBlockFrames> mixL_{};
    std::array<float, kMaxBlockFrames> mixR_{};
    std::array<float, kMaxBlockFrames> cueL_{};
    std::array<float, kMaxBlockFrames> cueR_{};
    float smoothedMasterVol_ = 0.85f;
    float energyLpState_ = 0.0f;
    float energyHpPrevIn_ = 0.0f;
    float energyHpState_ = 0.0f;
};

} // namespace decklab
