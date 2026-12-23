#pragma once

#include <array>
#include <atomic>
#include <cstdint>
#include <vector>

#include "TrackBuffer.h"

namespace decklab {

/**
 * Lightweight polyphonic 8-pad one-shot SamplePlayer for DeckLab.
 * - Pre-loads up to 8 stereo float PCM buffers in memory (ZERO disk I/O during playback).
 * - Synthesizes 4 clean procedural studio SFX on construction (Sub Drop, Riser, Kick, Clap).
 * - Zero heap allocations and ZERO locks inside processAdd().
 */
class SamplePlayer {
public:
    static constexpr int32_t kPadCount = 24;
    static constexpr int32_t kMaxVoices = 8;

    SamplePlayer();
    ~SamplePlayer();

    SamplePlayer(const SamplePlayer&) = delete;
    SamplePlayer& operator=(const SamplePlayer&) = delete;

    // Control thread only (serialized by AudioEngine::controlMutex_).
    const TrackBuffer* swapSample(int32_t padIndex, const TrackBuffer* newBuffer) noexcept;

    // Lock-free atomic trigger & volume setters (safe from UI thread).
    void triggerPad(int32_t padIndex) noexcept;
    void setVolume(float volume) noexcept;
    uint32_t getActivePadMask() const noexcept;

    // Audio thread only. Adds active sampler voices directly into post-crossfader master mix.
    void processAdd(float* mixL, float* mixR, int32_t numFrames, int32_t engineSampleRate) noexcept;

private:
    struct Voice {
        const TrackBuffer* buffer = nullptr;
        double positionFrames = 0.0;
        int32_t padIndex = -1;
        bool active = false;
    };

    void generateDefaultProceduralSamples() noexcept;

    std::array<std::atomic<const TrackBuffer*>, kPadCount> padBuffers_{};
    std::array<std::atomic<uint32_t>, kPadCount> pendingTriggers_{};
    std::atomic<float> volume_{0.85f};
    std::atomic<uint32_t> activePadMask_{0};

    // Audio-thread-only voice pool & smoothing.
    std::array<Voice, kMaxVoices> voices_{};
    std::array<uint32_t, kPadCount> consumedTriggers_{};
    float smoothedVolume_ = 0.85f;
};

} // namespace decklab
