#include "TrackAnalyzer.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <vector>

namespace decklab {

namespace {

constexpr double kPi = 3.14159265358979323846;

// Krumhansl-Schmuckler key profiles (C, C#, D, D#, E, F, F#, G, G#, A, A#, B)
constexpr std::array<float, 12> kMajorProfile = {
    6.35f, 2.23f, 3.48f, 2.33f, 4.38f, 4.09f,
    2.52f, 5.19f, 2.39f, 3.66f, 2.29f, 2.88f
};

constexpr std::array<float, 12> kMinorProfile = {
    6.33f, 2.68f, 3.52f, 5.38f, 2.60f, 3.53f,
    2.54f, 4.75f, 3.98f, 2.69f, 3.34f, 3.17f
};

float computePearsonCorrelation(const std::array<float, 12>& x, const std::array<float, 12>& profile, int shift) {
    float meanX = 0.0f;
    float meanY = 0.0f;
    for (int i = 0; i < 12; ++i) {
        meanX += x[(i + shift) % 12];
        meanY += profile[i];
    }
    meanX /= 12.0f;
    meanY /= 12.0f;

    float num = 0.0f;
    float denX = 0.0f;
    float denY = 0.0f;
    for (int i = 0; i < 12; ++i) {
        const float dx = x[(i + shift) % 12] - meanX;
        const float dy = profile[i] - meanY;
        num += dx * dy;
        denX += dx * dx;
        denY += dy * dy;
    }
    const float denom = std::sqrt(denX * denY);
    return (denom > 1e-9f) ? (num / denom) : 0.0f;
}

float goertzelMagnitudeSq(const float* samples, int32_t count, float targetFreqHz, float sampleRate) {
    const float k = (count * targetFreqHz) / sampleRate;
    const float omega = (2.0f * static_cast<float>(kPi) * k) / static_cast<float>(count);
    const float coeff = 2.0f * std::cos(omega);
    float s1 = 0.0f;
    float s2 = 0.0f;
    for (int32_t i = 0; i < count; ++i) {
        const float s0 = samples[i] + coeff * s1 - s2;
        s2 = s1;
        s1 = s0;
    }
    return s1 * s1 + s2 * s2 - coeff * s1 * s2;
}

void estimateBpmAndOffset(
    const float* mono,
    int64_t totalSamples,
    int32_t sampleRate,
    AnalysisResult& out
) {
    // Analyze up to 60 seconds from the body of the track for speed and accuracy.
    const int64_t maxAnalyzeSamples = static_cast<int64_t>(sampleRate) * 60;
    int64_t startSample = 0;
    if (totalSamples > static_cast<int64_t>(sampleRate) * 40) {
        startSample = std::min(static_cast<int64_t>(sampleRate) * 10, totalSamples / 6);
    }
    const int64_t count = std::min(maxAnalyzeSamples, totalSamples - startSample);
    if (count < sampleRate * 2) {
        return;
    }

    const int32_t hopSize = std::max(128, sampleRate / 100); // ~10 ms envelope resolution
    const int64_t envLen = count / hopSize;
    if (envLen < 128) {
        return;
    }

    // One-pole low-pass filter (~200 Hz) to emphasize kick/percussive bass energy.
    const float lpAlpha = std::clamp(2.0f * static_cast<float>(kPi) * 200.0f / static_cast<float>(sampleRate), 0.01f, 0.5f);
    float lpState = 0.0f;

    std::vector<float> energy(static_cast<size_t>(envLen), 0.0f);
    for (int64_t frame = 0; frame < envLen; ++frame) {
        const int64_t base = startSample + frame * hopSize;
        float sumSqLow = 0.0f;
        float sumSqFull = 0.0f;
        for (int32_t i = 0; i < hopSize; ++i) {
            const float x = mono[base + i];
            lpState += lpAlpha * (x - lpState);
            sumSqLow += lpState * lpState;
            sumSqFull += x * x;
        }
        // Blend kick-focused energy with broadband energy.
        energy[static_cast<size_t>(frame)] =
            std::sqrt((0.72f * sumSqLow + 0.28f * sumSqFull) / static_cast<float>(hopSize));
    }

    // Half-wave rectified onset flux (positive energy jumps only).
    std::vector<float> onset(static_cast<size_t>(envLen), 0.0f);
    float onsetMean = 0.0f;
    for (int64_t i = 1; i < envLen; ++i) {
        const float diff = energy[static_cast<size_t>(i)] - energy[static_cast<size_t>(i - 1)];
        const float val = (diff > 0.0f) ? diff : 0.0f;
        onset[static_cast<size_t>(i)] = val;
        onsetMean += val;
    }
    onsetMean /= static_cast<float>(envLen);

    float onsetVar = 0.0f;
    for (int64_t i = 0; i < envLen; ++i) {
        const float centered = onset[static_cast<size_t>(i)] - onsetMean;
        onsetVar += centered * centered;
    }
    const float onsetStd = std::sqrt(onsetVar / static_cast<float>(envLen));
    if (onsetStd < 1e-6f) {
        return;
    }

    // Subtract mean & normalize onset envelope.
    for (int64_t i = 0; i < envLen; ++i) {
        onset[static_cast<size_t>(i)] = (onset[static_cast<size_t>(i)] - onsetMean) / onsetStd;
    }

    const float envRate = static_cast<float>(sampleRate) / static_cast<float>(hopSize);
    constexpr float kMinBpm = 65.0f;
    constexpr float kMaxBpm = 185.0f;
    const int32_t minLag = std::max(8, static_cast<int32_t>(std::floor((60.0f * envRate) / kMaxBpm)));
    const int32_t maxLag = std::min(
        static_cast<int32_t>(envLen / 2),
        static_cast<int32_t>(std::ceil((60.0f * envRate) / kMinBpm))
    );
    if (maxLag <= minLag + 2) {
        return;
    }

    // Autocorrelation with gentle perceptual Gaussian prior centered around 124 BPM.
    std::vector<float> corr(static_cast<size_t>(maxLag + 1), 0.0f);
    int32_t bestLag = minLag;
    float bestWeighted = -1e9f;
    float rawPeak = 0.0f;

    for (int32_t lag = minLag; lag <= maxLag; ++lag) {
        double sum = 0.0;
        const int64_t pairs = envLen - lag;
        for (int64_t i = 0; i < pairs; ++i) {
            sum += static_cast<double>(onset[static_cast<size_t>(i)]) *
                   static_cast<double>(onset[static_cast<size_t>(i + lag)]);
        }
        const float r = static_cast<float>(sum / static_cast<double>(pairs));
        corr[static_cast<size_t>(lag)] = r;

        const float bpmAtLag = (60.0f * envRate) / static_cast<float>(lag);
        const float logDist = std::log2(bpmAtLag / 124.0f);
        const float prior = std::exp(-(logDist * logDist) / (2.0f * 0.55f * 0.55f));
        const float weighted = r * prior;

        if (weighted > bestWeighted) {
            bestWeighted = weighted;
            bestLag = lag;
            rawPeak = r;
        }
    }

    // Parabolic interpolation for fractional lag accuracy.
    float refinedLag = static_cast<float>(bestLag);
    if (bestLag > minLag && bestLag < maxLag) {
        const float y0 = corr[static_cast<size_t>(bestLag - 1)];
        const float y1 = corr[static_cast<size_t>(bestLag)];
        const float y2 = corr[static_cast<size_t>(bestLag + 1)];
        const float denom = y0 - 2.0f * y1 + y2;
        if (std::fabs(denom) > 1e-6f) {
            const float delta = 0.5f * (y0 - y2) / denom;
            refinedLag = static_cast<float>(bestLag) + std::clamp(delta, -0.5f, 0.5f);
        }
    }

    float bpm = (60.0f * envRate) / refinedLag;
    while (bpm < 70.0f) bpm *= 2.0f;
    while (bpm > 180.0f) bpm *= 0.5f;

    out.bpm = std::round(bpm * 10.0f) / 10.0f;
    out.confidence = std::clamp(rawPeak, 0.0f, 1.0f);

    // Estimate first beatgrid phase offset over one beat period.
    const float beatFrames = (60.0f * envRate) / out.bpm;
    const int32_t periodBins = std::max(1, static_cast<int32_t>(std::round(beatFrames)));
    int32_t bestPhase = 0;
    float bestPhaseScore = -1e9f;
    for (int32_t phase = 0; phase < periodBins; ++phase) {
        float score = 0.0f;
        int32_t hits = 0;
        for (float p = static_cast<float>(phase); p < static_cast<float>(envLen); p += beatFrames) {
            const int64_t idx = static_cast<int64_t>(p);
            if (idx >= 0 && idx < envLen) {
                score += onset[static_cast<size_t>(idx)];
                ++hits;
            }
        }
        if (hits > 0 && (score / hits) > bestPhaseScore) {
            bestPhaseScore = score / hits;
            bestPhase = phase;
        }
    }

    const double absoluteStartSec = static_cast<double>(startSample) / static_cast<double>(sampleRate);
    const double phaseSec = static_cast<double>(bestPhase) / static_cast<double>(envRate);
    const double beatPeriodSec = 60.0 / static_cast<double>(out.bpm);
    double gridOriginSec = std::fmod(absoluteStartSec + phaseSec, beatPeriodSec);
    if (gridOriginSec < 0.0) gridOriginSec += beatPeriodSec;
    out.beatOffsetMs = static_cast<float>(gridOriginSec * 1000.0);
}

void estimateKey(
    const float* mono,
    int64_t totalSamples,
    int32_t sampleRate,
    AnalysisResult& out
) {
    // Use ~24 evenly spaced windows across the middle of the track for fast Goertzel chroma binning.
    constexpr int32_t kWindowCount = 24;
    const int32_t winSize = std::min(4096, std::max(1024, sampleRate / 11));
    if (totalSamples < winSize * 2) {
        return;
    }

    // Precompute exact equal-tempered frequencies for C2..B5 (4 octaves x 12 semitones = 48 notes).
    std::array<float, 48> noteFreqs{};
    for (int i = 0; i < 48; ++i) {
        const int midiNote = 36 + i; // C2 = MIDI 36
        noteFreqs[static_cast<size_t>(i)] =
            440.0f * std::pow(2.0f, static_cast<float>(midiNote - 69) / 12.0f);
    }

    const int64_t regionStart = (totalSamples > winSize * 8) ? (totalSamples / 8) : 0;
    const int64_t regionEnd = (totalSamples > winSize * 8) ? (totalSamples * 7 / 8) : totalSamples;
    const int64_t span = std::max<int64_t>(winSize, regionEnd - regionStart - winSize);

    std::vector<float> windowed(static_cast<size_t>(winSize), 0.0f);
    std::vector<float> hann(static_cast<size_t>(winSize), 0.0f);
    for (int32_t i = 0; i < winSize; ++i) {
        hann[static_cast<size_t>(i)] =
            0.5f * (1.0f - std::cos((2.0f * static_cast<float>(kPi) * i) / static_cast<float>(winSize - 1)));
    }

    std::array<float, 12> chroma{};
    for (int32_t w = 0; w < kWindowCount; ++w) {
        const int64_t pos = regionStart + (span * w) / std::max(1, kWindowCount - 1);
        for (int32_t i = 0; i < winSize; ++i) {
            windowed[static_cast<size_t>(i)] = mono[pos + i] * hann[static_cast<size_t>(i)];
        }
        for (int note = 0; note < 48; ++note) {
            const float freq = noteFreqs[static_cast<size_t>(note)];
            if (freq >= sampleRate * 0.45f) continue;
            const float magSq = goertzelMagnitudeSq(windowed.data(), winSize, freq, static_cast<float>(sampleRate));
            chroma[static_cast<size_t>(note % 12)] += std::sqrt(std::max(0.0f, magSq));
        }
    }

    float maxChroma = 0.0f;
    for (float c : chroma) {
        if (c > maxChroma) maxChroma = c;
    }
    if (maxChroma <= 1e-6f) {
        return;
    }
    for (float& c : chroma) {
        c /= maxChroma;
    }

    // Match against all 24 Krumhansl-Schmuckler major (0..11) and minor (12..23) profiles.
    int32_t bestKey = -1;
    float bestCorr = -1e9f;
    for (int shift = 0; shift < 12; ++shift) {
        const float maj = computePearsonCorrelation(chroma, kMajorProfile, shift);
        if (maj > bestCorr) {
            bestCorr = maj;
            bestKey = shift; // 0..11 = C..B Major
        }
        const float min = computePearsonCorrelation(chroma, kMinorProfile, shift);
        if (min > bestCorr) {
            bestCorr = min;
            bestKey = 12 + shift; // 12..23 = C..B Minor
        }
    }

    out.keyIndex = bestKey;
}

} // namespace

AnalysisResult analyzeTrackPcm(
    const float* interleavedStereoPcm,
    int64_t frameCount,
    int32_t sampleRate
) {
    AnalysisResult result;
    if (!interleavedStereoPcm || frameCount <= 0 || sampleRate < 8000) {
        return result;
    }

    // Downsample ratio if needed? Keep native rate for accurate Goertzel & onset math,
    // just convert stereo interleaved PCM to mono once on the background thread.
    std::vector<float> mono(static_cast<size_t>(frameCount));
    for (int64_t i = 0; i < frameCount; ++i) {
        const int64_t base = i * 2;
        mono[static_cast<size_t>(i)] =
            0.5f * (interleavedStereoPcm[base] + interleavedStereoPcm[base + 1]);
    }

    estimateBpmAndOffset(mono.data(), frameCount, sampleRate, result);
    estimateKey(mono.data(), frameCount, sampleRate, result);
    return result;
}

} // namespace decklab
