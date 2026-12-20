#pragma once

#include <cstdint>
#include <vector>

namespace decklab {

/**
 * Immutable interleaved stereo float PCM buffer decoded off the audio thread.
 * Swapped atomically via TrackBuffer* pointer; deleted only on the control thread
 * after an audio-callback quiescent epoch has passed.
 */
struct TrackBuffer {
    std::vector<float> samples; // Interleaved stereo: [L0, R0, L1, R1, ...]
    int64_t frameCount = 0;
    int32_t sampleRate = 48000;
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
};

} // namespace decklab
