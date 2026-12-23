#pragma once

#include <array>
#include <atomic>
#include <cstdint>
#include <vector>

namespace decklab {

/**
 * Pre-allocated, lock-free real-time FX processor per deck.
 * Includes:
 * - Beat-synced Stereo Echo / Delay with smooth tail-out
 * - Lightweight Schroeder / Freeverb stereo reverb with room size & damping
 * - BPM-synced stereo Flanger with feedback
 *
 * ZERO heap allocations and ZERO locks inside processStereo().
 */
class DeckFx {
public:
    static constexpr int32_t kMaxDelayFrames = 96000;   // 2.0s @ 48 kHz
    static constexpr int32_t kMaxFlangeFrames = 2048;   // ~42ms @ 48 kHz

    DeckFx();

    void reset() noexcept;

    // Lock-free atomic setters (safe from UI / control threads).
    void setEchoActive(bool active) noexcept { echoActive_.store(active, std::memory_order_relaxed); }
    void setReverbActive(bool active) noexcept { reverbActive_.store(active, std::memory_order_relaxed); }
    void setFlangerActive(bool active) noexcept { flangerActive_.store(active, std::memory_order_relaxed); }
    void setExtra(int32_t kind, bool on) noexcept { (kind == 0 ? crush_ : gate_).store(on, std::memory_order_relaxed); }
    void setWetDry(float wetDry) noexcept;
    void setParam(float param) noexcept;
    void setBeatDivision(int32_t divIndex) noexcept; // 0=1/4, 1=1/2, 2=3/4, 3=1 beat
    void setBpm(float bpm) noexcept;

    bool hasActiveOrTail() const noexcept;

    // Real-time audio thread only. Processes stereo sample pair in-place.
    void processStereo(float& left, float& right, float sampleRate) noexcept;

private:
    struct CombFilter {
        std::vector<float> buf;
        int32_t idx = 0;
        float filterStore = 0.0f;

        void init(int32_t size) {
            buf.assign(static_cast<size_t>(size), 0.0f);
            idx = 0;
            filterStore = 0.0f;
        }
        void clear() noexcept {
            std::fill(buf.begin(), buf.end(), 0.0f);
            idx = 0;
            filterStore = 0.0f;
        }
        inline float process(float input, float feedback, float damp1, float damp2) noexcept {
            const float out = buf[idx];
            filterStore = out * damp2 + filterStore * damp1;
            buf[idx] = input + filterStore * feedback;
            if (++idx >= static_cast<int32_t>(buf.size())) idx = 0;
            return out;
        }
    };

    struct AllPassFilter {
        std::vector<float> buf;
        int32_t idx = 0;

        void init(int32_t size) {
            buf.assign(static_cast<size_t>(size), 0.0f);
            idx = 0;
        }
        void clear() noexcept {
            std::fill(buf.begin(), buf.end(), 0.0f);
            idx = 0;
        }
        inline float process(float input) noexcept {
            const float bufOut = buf[idx];
            const float out = -input + bufOut;
            buf[idx] = input + bufOut * 0.5f;
            if (++idx >= static_cast<int32_t>(buf.size())) idx = 0;
            return out;
        }
    };

    // Atomic control parameters.
    std::atomic<bool> echoActive_{false};
    std::atomic<bool> reverbActive_{false};
    std::atomic<bool> flangerActive_{false};
    std::atomic<float> wetDry_{0.45f};
    std::atomic<float> param_{0.50f};
    std::atomic<int32_t> beatDivIndex_{1}; // default 1/2 beat
    std::atomic<float> bpm_{124.0f};

    std::atomic<bool> crush_{false};
    std::atomic<bool> gate_{false};
    int32_t crushCount_ = 0;
    float heldL_ = 0.0f, heldR_ = 0.0f, gatePhase_ = 0.0f, gateGain_ = 1.0f;

    // Smoothed audio-thread state.
    float smoothedWet_ = 0.45f;
    float smoothedParam_ = 0.50f;
    float smoothedDelayFrames_ = 12000.0f;

    // Echo / Delay ring buffer (interleaved stereo pre-allocated once).
    std::vector<float> echoBuf_;
    int32_t echoWriteIdx_ = 0;
    float echoSendEnv_ = 0.0f;
    float echoTailEnergy_ = 0.0f;

    // Freeverb / Schroeder reverb state (pre-allocated once).
    std::array<CombFilter, 4> combL_;
    std::array<CombFilter, 4> combR_;
    std::array<AllPassFilter, 2> allPassL_;
    std::array<AllPassFilter, 2> allPassR_;
    float reverbSendEnv_ = 0.0f;
    float reverbTailEnergy_ = 0.0f;

    // Flanger modulated delay line (pre-allocated once).
    std::vector<float> flangeBufL_;
    std::vector<float> flangeBufR_;
    int32_t flangeWriteIdx_ = 0;
    float lfoPhase_ = 0.0f;
    float flangeWetEnv_ = 0.0f;
};

} // namespace decklab
