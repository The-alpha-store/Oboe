#pragma once

#include <algorithm>
#include <cmath>

namespace decklab {

/**
 * Stereo Direct Form II Transposed biquad filter (Robert Bristow-Johnson cookbook).
 * Zero allocations, branch-free sample processing, denormal-safe.
 */
class BiquadFilter {
public:
    void reset() noexcept {
        z1L_ = 0.0f;
        z2L_ = 0.0f;
        z1R_ = 0.0f;
        z2R_ = 0.0f;
    }

    void setBypass() noexcept {
        b0_ = 1.0f;
        b1_ = 0.0f;
        b2_ = 0.0f;
        a1_ = 0.0f;
        a2_ = 0.0f;
        bypassed_ = true;
    }

    void setLowShelf(float sampleRate, float freqHz, float q, float gainDb) noexcept {
        if (std::fabs(gainDb) < 0.05f) {
            setBypass();
            return;
        }
        const float sr = std::max(8000.0f, sampleRate);
        const float f = std::clamp(freqHz, 20.0f, sr * 0.45f);
        const float A = std::pow(10.0f, gainDb / 40.0f);
        const float w0 = kTwoPi * f / sr;
        const float cosW0 = std::cos(w0);
        const float sinW0 = std::sin(w0);
        const float alpha = sinW0 / (2.0f * std::max(0.1f, q));
        const float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;

        const float a0 = (A + 1.0f) + (A - 1.0f) * cosW0 + twoSqrtAAlpha;
        b0_ = (A * ((A + 1.0f) - (A - 1.0f) * cosW0 + twoSqrtAAlpha)) / a0;
        b1_ = (2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosW0)) / a0;
        b2_ = (A * ((A + 1.0f) - (A - 1.0f) * cosW0 - twoSqrtAAlpha)) / a0;
        a1_ = (-2.0f * ((A - 1.0f) + (A + 1.0f) * cosW0)) / a0;
        a2_ = ((A + 1.0f) + (A - 1.0f) * cosW0 - twoSqrtAAlpha) / a0;
        bypassed_ = false;
    }

    void setPeakingEQ(float sampleRate, float freqHz, float q, float gainDb) noexcept {
        if (std::fabs(gainDb) < 0.05f) {
            setBypass();
            return;
        }
        const float sr = std::max(8000.0f, sampleRate);
        const float f = std::clamp(freqHz, 20.0f, sr * 0.45f);
        const float A = std::pow(10.0f, gainDb / 40.0f);
        const float w0 = kTwoPi * f / sr;
        const float cosW0 = std::cos(w0);
        const float sinW0 = std::sin(w0);
        const float alpha = sinW0 / (2.0f * std::max(0.1f, q));

        const float a0 = 1.0f + alpha / A;
        b0_ = (1.0f + alpha * A) / a0;
        b1_ = (-2.0f * cosW0) / a0;
        b2_ = (1.0f - alpha * A) / a0;
        a1_ = (-2.0f * cosW0) / a0;
        a2_ = (1.0f - alpha / A) / a0;
        bypassed_ = false;
    }

    void setHighShelf(float sampleRate, float freqHz, float q, float gainDb) noexcept {
        if (std::fabs(gainDb) < 0.05f) {
            setBypass();
            return;
        }
        const float sr = std::max(8000.0f, sampleRate);
        const float f = std::clamp(freqHz, 20.0f, sr * 0.45f);
        const float A = std::pow(10.0f, gainDb / 40.0f);
        const float w0 = kTwoPi * f / sr;
        const float cosW0 = std::cos(w0);
        const float sinW0 = std::sin(w0);
        const float alpha = sinW0 / (2.0f * std::max(0.1f, q));
        const float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;

        const float a0 = (A + 1.0f) - (A - 1.0f) * cosW0 + twoSqrtAAlpha;
        b0_ = (A * ((A + 1.0f) + (A - 1.0f) * cosW0 + twoSqrtAAlpha)) / a0;
        b1_ = (-2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosW0)) / a0;
        b2_ = (A * ((A + 1.0f) + (A - 1.0f) * cosW0 - twoSqrtAAlpha)) / a0;
        a1_ = (2.0f * ((A - 1.0f) - (A + 1.0f) * cosW0)) / a0;
        a2_ = ((A + 1.0f) - (A - 1.0f) * cosW0 - twoSqrtAAlpha) / a0;
        bypassed_ = false;
    }

    void setLowPass(float sampleRate, float freqHz, float q) noexcept {
        const float sr = std::max(8000.0f, sampleRate);
        const float f = std::clamp(freqHz, 30.0f, sr * 0.46f);
        const float w0 = kTwoPi * f / sr;
        const float cosW0 = std::cos(w0);
        const float sinW0 = std::sin(w0);
        const float alpha = sinW0 / (2.0f * std::max(0.1f, q));

        const float a0 = 1.0f + alpha;
        b0_ = ((1.0f - cosW0) * 0.5f) / a0;
        b1_ = (1.0f - cosW0) / a0;
        b2_ = ((1.0f - cosW0) * 0.5f) / a0;
        a1_ = (-2.0f * cosW0) / a0;
        a2_ = (1.0f - alpha) / a0;
        bypassed_ = false;
    }

    void setHighPass(float sampleRate, float freqHz, float q) noexcept {
        const float sr = std::max(8000.0f, sampleRate);
        const float f = std::clamp(freqHz, 20.0f, sr * 0.46f);
        const float w0 = kTwoPi * f / sr;
        const float cosW0 = std::cos(w0);
        const float sinW0 = std::sin(w0);
        const float alpha = sinW0 / (2.0f * std::max(0.1f, q));

        const float a0 = 1.0f + alpha;
        b0_ = ((1.0f + cosW0) * 0.5f) / a0;
        b1_ = (-(1.0f + cosW0)) / a0;
        b2_ = ((1.0f + cosW0) * 0.5f) / a0;
        a1_ = (-2.0f * cosW0) / a0;
        a2_ = (1.0f - alpha) / a0;
        bypassed_ = false;
    }

    inline void processStereo(float& inOutL, float& inOutR) noexcept {
        if (bypassed_) {
            return;
        }
        const float outL = b0_ * inOutL + z1L_;
        z1L_ = b1_ * inOutL - a1_ * outL + z2L_;
        z2L_ = b2_ * inOutL - a2_ * outL;

        const float outR = b0_ * inOutR + z1R_;
        z1R_ = b1_ * inOutR - a1_ * outR + z2R_;
        z2R_ = b2_ * inOutR - a2_ * outR;

        // Flush tiny denormals to zero to avoid CPU penalties.
        if (std::fabs(z1L_) < 1e-20f) z1L_ = 0.0f;
        if (std::fabs(z2L_) < 1e-20f) z2L_ = 0.0f;
        if (std::fabs(z1R_) < 1e-20f) z1R_ = 0.0f;
        if (std::fabs(z2R_) < 1e-20f) z2R_ = 0.0f;

        inOutL = outL;
        inOutR = outR;
    }

    inline bool isBypassed() const noexcept { return bypassed_; }

private:
    static constexpr float kTwoPi = 6.28318530717958647692f;

    float b0_ = 1.0f;
    float b1_ = 0.0f;
    float b2_ = 0.0f;
    float a1_ = 0.0f;
    float a2_ = 0.0f;

    float z1L_ = 0.0f;
    float z2L_ = 0.0f;
    float z1R_ = 0.0f;
    float z2R_ = 0.0f;

    bool bypassed_ = true;
};

} // namespace decklab
