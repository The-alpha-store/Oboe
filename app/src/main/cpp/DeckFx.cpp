#include "DeckFx.h"

#include <algorithm>
#include <cmath>

namespace decklab {

namespace {
constexpr float kTwoPi = 6.28318530717958647692f;
constexpr float kBeatMultipliers[4] = {0.25f, 0.50f, 0.75f, 1.00f};

// Classic Freeverb/Schroeder prime lengths (48 kHz friendly) with 23-sample stereo spread.
constexpr int32_t kCombLengths[4] = {1213, 1361, 1499, 1619};
constexpr int32_t kAllPassLengths[2] = {557, 441};
constexpr int32_t kStereoSpread = 23;
} // namespace

DeckFx::DeckFx()
    : echoBuf_(static_cast<size_t>(kMaxDelayFrames) * 2, 0.0f),
      flangeBufL_(static_cast<size_t>(kMaxFlangeFrames), 0.0f),
      flangeBufR_(static_cast<size_t>(kMaxFlangeFrames), 0.0f) {
    for (int i = 0; i < 4; ++i) {
        combL_[i].init(kCombLengths[i]);
        combR_[i].init(kCombLengths[i] + kStereoSpread);
    }
    for (int i = 0; i < 2; ++i) {
        allPassL_[i].init(kAllPassLengths[i]);
        allPassR_[i].init(kAllPassLengths[i] + kStereoSpread);
    }
}

void DeckFx::reset() noexcept {
    std::fill(echoBuf_.begin(), echoBuf_.end(), 0.0f);
    echoWriteIdx_ = 0;
    echoSendEnv_ = 0.0f;
    echoTailEnergy_ = 0.0f;

    for (auto& c : combL_) c.clear();
    for (auto& c : combR_) c.clear();
    for (auto& a : allPassL_) a.clear();
    for (auto& a : allPassR_) a.clear();
    reverbSendEnv_ = 0.0f;
    reverbTailEnergy_ = 0.0f;

    std::fill(flangeBufL_.begin(), flangeBufL_.end(), 0.0f);
    std::fill(flangeBufR_.begin(), flangeBufR_.end(), 0.0f);
    flangeWriteIdx_ = 0;
    lfoPhase_ = 0.0f;
    flangeWetEnv_ = 0.0f;
}

void DeckFx::setWetDry(float wetDry) noexcept {
    wetDry_.store(std::clamp(wetDry, 0.0f, 1.0f), std::memory_order_relaxed);
}

void DeckFx::setParam(float param) noexcept {
    param_.store(std::clamp(param, 0.0f, 1.0f), std::memory_order_relaxed);
}

void DeckFx::setBeatDivision(int32_t divIndex) noexcept {
    beatDivIndex_.store(std::clamp(divIndex, 0, 3), std::memory_order_relaxed);
}

void DeckFx::setBpm(float bpm) noexcept {
    if (std::isfinite(bpm) && bpm >= 50.0f && bpm <= 240.0f) {
        bpm_.store(bpm, std::memory_order_relaxed);
    }
}

bool DeckFx::hasActiveOrTail() const noexcept {
    return crush_.load(std::memory_order_relaxed) || gate_.load(std::memory_order_relaxed) ||
           echoActive_.load(std::memory_order_relaxed) ||
           reverbActive_.load(std::memory_order_relaxed) ||
           flangerActive_.load(std::memory_order_relaxed) ||
           echoTailEnergy_ > 1e-4f ||
           reverbTailEnergy_ > 1e-4f ||
           flangeWetEnv_ > 1e-3f;
}

void DeckFx::processStereo(float& left, float& right, float sampleRate) noexcept {
    const bool echoOn = echoActive_.load(std::memory_order_relaxed);
    const bool revOn = reverbActive_.load(std::memory_order_relaxed);
    const bool flgOn = flangerActive_.load(std::memory_order_relaxed);

    const bool crushOn = crush_.load(std::memory_order_relaxed);
    const bool gateOn = gate_.load(std::memory_order_relaxed);
    if (!crushOn && !gateOn && !echoOn && !revOn && !flgOn &&
        echoTailEnergy_ <= 1e-4f && reverbTailEnergy_ <= 1e-4f && flangeWetEnv_ <= 1e-3f) {
        return;
    }

    const float targetWet = wetDry_.load(std::memory_order_relaxed);
    const float targetParam = param_.load(std::memory_order_relaxed);
    smoothedWet_ += (targetWet - smoothedWet_) * 0.005f;
    smoothedParam_ += (targetParam - smoothedParam_) * 0.005f;

    const float bpm = bpm_.load(std::memory_order_relaxed);
    const int32_t divIdx = beatDivIndex_.load(std::memory_order_relaxed);
    const float beatMult = kBeatMultipliers[std::clamp(divIdx, 0, 3)];

    float dryL = left;
    float dryR = right;

    // 1. BPM-Synced Flanger (series modulation before echo/reverb)
    flangeWetEnv_ += ((flgOn ? 1.0f : 0.0f) - flangeWetEnv_) * 0.004f;
    if (flangeWetEnv_ > 1e-3f) {
        const float lfoRateHz = std::clamp(bpm / 60.0f / 2.0f, 0.08f, 3.0f);
        lfoPhase_ += (kTwoPi * lfoRateHz) / sampleRate;
        if (lfoPhase_ >= kTwoPi) lfoPhase_ -= kTwoPi;

        const float lfoL = 0.5f + 0.5f * std::sin(lfoPhase_);
        const float lfoR = 0.5f + 0.5f * std::sin(lfoPhase_ + 0.9f); // gentle stereo spread

        const float minDelay = sampleRate * 0.0008f; // 0.8 ms
        const float maxDepth = sampleRate * (0.0018f + smoothedParam_ * 0.0055f);
        const float dL = minDelay + lfoL * maxDepth;
        const float dR = minDelay + lfoR * maxDepth;

        auto readInterp = [](const std::vector<float>& buf, int32_t wIdx, float delay) noexcept -> float {
            float readPos = static_cast<float>(wIdx) - delay;
            while (readPos < 0.0f) readPos += static_cast<float>(kMaxFlangeFrames);
            const int32_t i0 = static_cast<int32_t>(readPos) % kMaxFlangeFrames;
            const int32_t i1 = (i0 + 1) % kMaxFlangeFrames;
            const float frac = readPos - std::floor(readPos);
            return buf[i0] + (buf[i1] - buf[i0]) * frac;
        };

        const float tapL = readInterp(flangeBufL_, flangeWriteIdx_, dL);
        const float tapR = readInterp(flangeBufR_, flangeWriteIdx_, dR);
        const float fb = 0.15f + smoothedParam_ * 0.60f;

        flangeBufL_[flangeWriteIdx_] = std::clamp(dryL + tapL * fb, -2.0f, 2.0f);
        flangeBufR_[flangeWriteIdx_] = std::clamp(dryR + tapR * fb, -2.0f, 2.0f);
        if (++flangeWriteIdx_ >= kMaxFlangeFrames) flangeWriteIdx_ = 0;

        const float flgMix = smoothedWet_ * flangeWetEnv_;
        dryL = dryL * (1.0f - flgMix * 0.5f) + tapL * flgMix * 0.65f;
        dryR = dryR * (1.0f - flgMix * 0.5f) + tapR * flgMix * 0.65f;
    }

    // 2. Beat-Synced Stereo Echo / Delay with smooth tail-out
    echoSendEnv_ += ((echoOn ? 1.0f : 0.0f) - echoSendEnv_) * 0.008f;
    if (echoOn || echoTailEnergy_ > 1e-4f || echoSendEnv_ > 1e-3f) {
        const float targetDelay =
            std::clamp((60.0f / bpm) * beatMult * sampleRate, 128.0f, static_cast<float>(kMaxDelayFrames - 2));
        smoothedDelayFrames_ += (targetDelay - smoothedDelayFrames_) * 0.0015f;

        float readPos = static_cast<float>(echoWriteIdx_) - smoothedDelayFrames_;
        while (readPos < 0.0f) readPos += static_cast<float>(kMaxDelayFrames);
        const int32_t i0 = static_cast<int32_t>(readPos) % kMaxDelayFrames;
        const int32_t i1 = (i0 + 1) % kMaxDelayFrames;
        const float frac = readPos - std::floor(readPos);

        const float delL = echoBuf_[i0 * 2] + (echoBuf_[i1 * 2] - echoBuf_[i0 * 2]) * frac;
        const float delR = echoBuf_[i0 * 2 + 1] + (echoBuf_[i1 * 2 + 1] - echoBuf_[i0 * 2 + 1]) * frac;

        const float fb = echoOn ? (0.18f + smoothedParam_ * 0.64f) : (0.18f + smoothedParam_ * 0.52f);
        // Gentle ping-pong warmth across L/R
        const float nextL = std::clamp(dryL * echoSendEnv_ + (delL * 0.85f + delR * 0.15f) * fb, -2.0f, 2.0f);
        const float nextR = std::clamp(dryR * echoSendEnv_ + (delR * 0.85f + delL * 0.15f) * fb, -2.0f, 2.0f);

        echoBuf_[echoWriteIdx_ * 2] = nextL;
        echoBuf_[echoWriteIdx_ * 2 + 1] = nextR;
        if (++echoWriteIdx_ >= kMaxDelayFrames) echoWriteIdx_ = 0;

        const float peak = std::max(std::fabs(delL), std::fabs(delR));
        echoTailEnergy_ = echoTailEnergy_ * 0.9992f + peak * 0.004f;

        const float echoWet = smoothedWet_ * (echoOn ? 1.0f : 0.85f);
        dryL += delL * echoWet;
        dryR += delR * echoWet;
    }

    // 3. Lightweight Schroeder / Freeverb Stereo Reverb with room size & damping
    reverbSendEnv_ += ((revOn ? 1.0f : 0.0f) - reverbSendEnv_) * 0.006f;
    if (revOn || reverbTailEnergy_ > 1e-4f || reverbSendEnv_ > 1e-3f) {
        const float roomFeedback = 0.68f + smoothedParam_ * 0.24f;
        const float damp1 = 0.18f + (1.0f - smoothedParam_) * 0.42f;
        const float damp2 = 1.0f - damp1;
        const float revIn = (dryL + dryR) * 0.25f * reverbSendEnv_;

        float accL = 0.0f;
        float accR = 0.0f;
        for (int i = 0; i < 4; ++i) {
            accL += combL_[i].process(revIn, roomFeedback, damp1, damp2);
            accR += combR_[i].process(revIn, roomFeedback, damp1, damp2);
        }
        for (int i = 0; i < 2; ++i) {
            accL = allPassL_[i].process(accL);
            accR = allPassR_[i].process(accR);
        }

        const float peak = std::max(std::fabs(accL), std::fabs(accR));
        reverbTailEnergy_ = reverbTailEnergy_ * 0.9990f + peak * 0.005f;

        const float revMix = smoothedWet_ * 0.82f;
        dryL = dryL * (1.0f - revMix * 0.35f) + accL * revMix;
        dryR = dryR * (1.0f - revMix * 0.35f) + accR * revMix;
    }

    if (crushOn) {
        if (crushCount_++ % 6 == 0) {
            heldL_ = std::floor(dryL * 32.0f) / 32.0f;
            heldR_ = std::floor(dryR * 32.0f) / 32.0f;
        }
        dryL = heldL_;
        dryR = heldR_;
    }
    if (gateOn) {
        gatePhase_ += bpm / 60.0f * 2.0f / sampleRate;
        if (gatePhase_ >= 1.0f) gatePhase_ -= 1.0f;
    }
    gateGain_ += (((gateOn && gatePhase_ > 0.5f) ? 0.0f : 1.0f) - gateGain_) * 0.01f;
    left = dryL * gateGain_;
    right = dryR * gateGain_;
}

} // namespace decklab
