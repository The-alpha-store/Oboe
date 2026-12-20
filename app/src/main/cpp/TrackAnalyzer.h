#pragma once

#include <cstdint>

namespace decklab {

struct AnalysisResult {
    float bpm = 0.0f;            // Estimated BPM (65..185 range), 0 if undetermined
    float beatOffsetMs = 0.0f;   // First strong beatgrid phase offset in ms
    int32_t keyIndex = -1;       // 0..11 = Major (C..B), 12..23 = Minor (C..B), -1 = unknown
    float confidence = 0.0f;     // 0..1 normalized autocorrelation confidence
};

/**
 * Pure offline DSP analyzer — runs strictly on a background thread outside onAudioReady().
 * - BPM: Kick-band filtered onset energy flux + weighted autocorrelation + parabolic peak refinement.
 * - Beatgrid offset: Phase alignment maximizing onset impulses on estimated beat period.
 * - Musical Key: 48-note Goertzel chromagram (C2–B5) + Krumhansl-Schmuckler profile correlation.
 */
AnalysisResult analyzeTrackPcm(
    const float* interleavedStereoPcm,
    int64_t frameCount,
    int32_t sampleRate
);

} // namespace decklab
