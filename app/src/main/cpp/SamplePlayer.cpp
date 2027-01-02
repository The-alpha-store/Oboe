#include "SamplePlayer.h"

#include <algorithm>
#include <cmath>
#include <random>

namespace decklab {

namespace {
constexpr float kTwoPi = 6.28318530717958647692f;
constexpr int32_t kDefaultSr = 48000;

TrackBuffer* makeSubDrop() {
    constexpr int64_t frames = static_cast<int64_t>(kDefaultSr * 1.35f);
    auto* buf = new TrackBuffer();
    buf->sampleRate = kDefaultSr;
    buf->frameCount.store(frames, std::memory_order_release);
    buf->samples.resize(static_cast<size_t>(frames) * 2);

    double phase = 0.0;
    for (int64_t i = 0; i < frames; ++i) {
        const float t = static_cast<float>(i) / static_cast<float>(kDefaultSr);
        const float norm = static_cast<float>(i) / static_cast<float>(frames);
        const float freq = 26.0f + 115.0f * std::exp(-t * 3.8f);
        phase += (static_cast<double>(kTwoPi) * freq) / kDefaultSr;
        const float attack = std::min(1.0f, t / 0.008f);
        const float decay = std::pow(1.0f - norm, 1.35f);
        const float raw = std::sin(static_cast<float>(phase)) * 0.92f +
                          std::sin(static_cast<float>(phase * 2.0)) * 0.14f;
        const float val = std::tanh(raw * 1.25f) * attack * decay * 0.9f;
        buf->samples[static_cast<size_t>(i) * 2] = val;
        buf->samples[static_cast<size_t>(i) * 2 + 1] = val;
    }
    return buf;
}

TrackBuffer* makeNoiseRiser() {
    constexpr int64_t frames = static_cast<int64_t>(kDefaultSr * 1.60f);
    auto* buf = new TrackBuffer();
    buf->sampleRate = kDefaultSr;
    buf->frameCount.store(frames, std::memory_order_release);
    buf->samples.resize(static_cast<size_t>(frames) * 2);

    std::mt19937 rng(0xD3C41ABu);
    std::uniform_real_distribution<float> dist(-1.0f, 1.0f);

    float lpL = 0.0f;
    float lpR = 0.0f;
    float hpL = 0.0f;
    float hpR = 0.0f;
    for (int64_t i = 0; i < frames; ++i) {
        const float norm = static_cast<float>(i) / static_cast<float>(frames);
        const float nL = dist(rng);
        const float nR = dist(rng);

        // Sweeping filter cutoff rising from ~220 Hz to ~7 kHz.
        const float cutoffHz = 220.0f * std::pow(32.0f, norm);
        const float alpha = std::clamp(kTwoPi * cutoffHz / kDefaultSr, 0.01f, 0.92f);
        lpL += alpha * (nL - lpL);
        lpR += alpha * (nR - lpR);
        hpL += 0.03f * (lpL - hpL);
        hpR += 0.03f * (lpR - hpR);

        const float env = std::pow(norm, 1.9f) * (norm > 0.96f ? (1.0f - norm) / 0.04f : 1.0f);
        buf->samples[static_cast<size_t>(i) * 2] = (lpL - hpL) * env * 0.85f;
        buf->samples[static_cast<size_t>(i) * 2 + 1] = (lpR - hpR) * env * 0.85f;
    }
    return buf;
}

TrackBuffer* makeCrispKick() {
    constexpr int64_t frames = static_cast<int64_t>(kDefaultSr * 0.36f);
    auto* buf = new TrackBuffer();
    buf->sampleRate = kDefaultSr;
    buf->frameCount.store(frames, std::memory_order_release);
    buf->samples.resize(static_cast<size_t>(frames) * 2);

    std::mt19937 rng(0x12349876u);
    std::uniform_real_distribution<float> dist(-1.0f, 1.0f);

    double phase = 0.0;
    for (int64_t i = 0; i < frames; ++i) {
        const float t = static_cast<float>(i) / static_cast<float>(kDefaultSr);
        const float freq = 46.0f + 135.0f * std::exp(-t * 36.0f);
        phase += (static_cast<double>(kTwoPi) * freq) / kDefaultSr;

        const float bodyEnv = std::exp(-t * 9.5f);
        const float clickEnv = std::exp(-t * 160.0f);
        const float body = std::sin(static_cast<float>(phase)) * bodyEnv;
        const float click = dist(rng) * clickEnv * 0.28f;
        const float val = std::tanh((body + click) * 1.45f) * 0.92f;
        buf->samples[static_cast<size_t>(i) * 2] = val;
        buf->samples[static_cast<size_t>(i) * 2 + 1] = val;
    }
    return buf;
}

TrackBuffer* makeClapSnare() {
    constexpr int64_t frames = static_cast<int64_t>(kDefaultSr * 0.28f);
    auto* buf = new TrackBuffer();
    buf->sampleRate = kDefaultSr;
    buf->frameCount.store(frames, std::memory_order_release);
    buf->samples.resize(static_cast<size_t>(frames) * 2);

    std::mt19937 rng(0xC1A95A1Eu);
    std::uniform_real_distribution<float> dist(-1.0f, 1.0f);

    float prevL = 0.0f;
    float prevR = 0.0f;
    double bodyPhase = 0.0;
    for (int64_t i = 0; i < frames; ++i) {
        const float t = static_cast<float>(i) / static_cast<float>(kDefaultSr);
        // Classic 3-burst micro-clap transient envelope + tight snare tail.
        float clapEnv = std::exp(-t * 14.5f) * 0.72f;
        if (t < 0.012f) clapEnv += 0.65f * std::exp(-t * 280.0f);
        else if (t < 0.024f) clapEnv += 0.58f * std::exp(-(t - 0.012f) * 280.0f);
        else if (t < 0.036f) clapEnv += 0.52f * std::exp(-(t - 0.024f) * 240.0f);

        const float nL = dist(rng);
        const float nR = dist(rng);
        // Crisp high-mid emphasis.
        const float filtL = nL - prevL * 0.55f;
        const float filtR = nR - prevR * 0.55f;
        prevL = nL;
        prevR = nR;

        bodyPhase += (static_cast<double>(kTwoPi) * 195.0) / kDefaultSr;
        const float body = std::sin(static_cast<float>(bodyPhase)) * std::exp(-t * 32.0f) * 0.35f;

        const float valL = std::tanh((filtL * clapEnv + body) * 1.15f) * 0.85f;
        const float valR = std::tanh((filtR * clapEnv + body) * 1.15f) * 0.85f;
        buf->samples[static_cast<size_t>(i) * 2] = valL;
        buf->samples[static_cast<size_t>(i) * 2 + 1] = valR;
    }
    return buf;
}
} // namespace

SamplePlayer::SamplePlayer() {
    for (int32_t i = 0; i < kPadCount; ++i) {
        padBuffers_[i].store(nullptr, std::memory_order_relaxed);
        pendingTriggers_[i].store(0, std::memory_order_relaxed);
        consumedTriggers_[i] = 0;
    }
    generateDefaultProceduralSamples();
}

SamplePlayer::~SamplePlayer() {
    for (int32_t i = 0; i < kPadCount; ++i) {
        const TrackBuffer* buf = padBuffers_[i].exchange(nullptr, std::memory_order_acq_rel);
        delete buf;
    }
}

void SamplePlayer::generateDefaultProceduralSamples() noexcept {
    padBuffers_[0].store(makeSubDrop(), std::memory_order_release);
    padBuffers_[1].store(makeNoiseRiser(), std::memory_order_release);
    padBuffers_[2].store(makeCrispKick(), std::memory_order_release);
    padBuffers_[3].store(makeClapSnare(), std::memory_order_release);
}

const TrackBuffer* SamplePlayer::swapSample(int32_t padIndex, const TrackBuffer* newBuffer) noexcept {
    if (padIndex < 0 || padIndex >= kPadCount) return nullptr;
    return padBuffers_[padIndex].exchange(newBuffer, std::memory_order_acq_rel);
}

void SamplePlayer::triggerPad(int32_t padIndex) noexcept {
    if (padIndex < 0 || padIndex >= kPadCount) return;
    pendingTriggers_[padIndex].fetch_add(1, std::memory_order_release);
}

void SamplePlayer::setVolume(float volume) noexcept {
    volume_.store(std::clamp(volume, 0.0f, 1.5f), std::memory_order_relaxed);
}

uint32_t SamplePlayer::getActivePadMask() const noexcept {
    return activePadMask_.load(std::memory_order_relaxed);
}

void SamplePlayer::processAdd(
    float* mixL,
    float* mixR,
    int32_t numFrames,
    int32_t engineSampleRate
) noexcept {
    // Harvest pending pad triggers into the fixed polyphonic voice pool.
    for (int32_t p = 0; p < kPadCount; ++p) {
        const uint32_t pending = pendingTriggers_[p].load(std::memory_order_acquire);
        if (pending != consumedTriggers_[p]) {
            consumedTriggers_[p] = pending;
            const TrackBuffer* buf = padBuffers_[p].load(std::memory_order_acquire);
            if (buf != nullptr && buf->frameCount.load(std::memory_order_acquire) > 1) {
                // Prefer reusing an inactive slot; otherwise retrigger oldest voice.
                int32_t chosen = 0;
                double maxPos = -1.0;
                for (int32_t v = 0; v < kMaxVoices; ++v) {
                    if (!voices_[v].active) {
                        chosen = v;
                        break;
                    }
                    if (voices_[v].positionFrames > maxPos) {
                        maxPos = voices_[v].positionFrames;
                        chosen = v;
                    }
                }
                voices_[chosen].buffer = buf;
                voices_[chosen].positionFrames = 0.0;
                voices_[chosen].padIndex = p;
                voices_[chosen].active = true;
            }
        }
    }

    // Verify if any voice holds a retired buffer pointer replaced since trigger.
    uint32_t mask = 0;
    bool anyActive = false;
    for (int32_t v = 0; v < kMaxVoices; ++v) {
        if (!voices_[v].active) continue;
        const int32_t p = voices_[v].padIndex;
        if (p < 0 || p >= kPadCount ||
            voices_[v].buffer != padBuffers_[p].load(std::memory_order_acquire)) {
            voices_[v].active = false;
            voices_[v].buffer = nullptr;
            continue;
        }
        anyActive = true;
        mask |= (1u << p);
    }

    const float targetVol = volume_.load(std::memory_order_relaxed);
    if (!anyActive) {
        smoothedVolume_ = targetVol;
        activePadMask_.store(0, std::memory_order_relaxed);
        return;
    }

    const double sr = static_cast<double>(std::max(8000, engineSampleRate));
    constexpr float kSmoothCoeff = 0.0045f;

    for (int32_t i = 0; i < numFrames; ++i) {
        smoothedVolume_ += (targetVol - smoothedVolume_) * kSmoothCoeff;
        float sumL = 0.0f;
        float sumR = 0.0f;

        for (int32_t v = 0; v < kMaxVoices; ++v) {
            auto& voice = voices_[v];
            if (!voice.active || voice.buffer == nullptr) continue;

            const TrackBuffer* buf = voice.buffer;
            const int64_t maxIndex = buf->frameCount.load(std::memory_order_acquire) - 1;
            if (voice.positionFrames >= static_cast<double>(maxIndex)) {
                voice.active = false;
                voice.buffer = nullptr;
                continue;
            }

            const int64_t idx0 = static_cast<int64_t>(voice.positionFrames);
            const int64_t idx1 = (idx0 < maxIndex) ? (idx0 + 1) : maxIndex;
            const float frac = static_cast<float>(voice.positionFrames - static_cast<double>(idx0));
            const int64_t b0 = idx0 * 2;
            const int64_t b1 = idx1 * 2;
            const float* pcm = buf->samples.data();

            sumL += pcm[b0] + (pcm[b1] - pcm[b0]) * frac;
            sumR += pcm[b0 + 1] + (pcm[b1 + 1] - pcm[b0 + 1]) * frac;

            const double ratio = static_cast<double>(buf->sampleRate) / sr;
            voice.positionFrames += ratio;
        }

        mixL[i] += sumL * smoothedVolume_;
        mixR[i] += sumR * smoothedVolume_;
    }

    // Recompute mask after block completes.
    mask = 0;
    for (int32_t v = 0; v < kMaxVoices; ++v) {
        if (voices_[v].active && voices_[v].padIndex >= 0) {
            mask |= (1u << voices_[v].padIndex);
        }
    }
    activePadMask_.store(mask, std::memory_order_relaxed);
}

} // namespace decklab
