#pragma once

#include <atomic>
#include <cstdint>
#include <vector>

namespace decklab {

/**
 * Interleaved stereo float PCM buffer decoded off the audio thread.
 * Swapped atomically via TrackBuffer* pointer; deleted only on the control thread
 * after an audio-callback quiescent epoch and all analysis readers have finished.
 *
 * For progressive loads, availableFrames advances monotonically with release/acquire
 * ordering as chunks are appended, so the audio thread never reads uninitialized memory.
 */
struct TrackBuffer {
    std::vector<float> samples; // Interleaved stereo: [L0, R0, L1, R1, ...]
    std::atomic<int64_t> frameCount{0};
    std::atomic<int64_t> availableFrames{0};
    int32_t sampleRate = 48000;
    mutable std::atomic<int32_t> analysisReaders{0};
};

struct DeckTelemetry {
    float progressFraction = 0.0f;
    float positionSeconds = 0.0f;
    float durationSeconds = 0.0f;
    float isPlaying = 0.0f;
    float peakL = 0.0f;
    float peakR = 0.0f;
    float rmsL = 0.0f;
    float rmsR = 0.0f;
    float ghostProgressFraction = 0.0f;
    float slipDiverged = 0.0f;
    float platterAngleDeg = 0.0f;
    float touchToSoundMs = -1.0f;
    float scratchActionMode = 0.0f;
    float scratchHeldSilent = 0.0f;
};

} // namespace decklab
