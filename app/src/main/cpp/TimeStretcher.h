#pragma once

#include <cstdint>

namespace decklab {

/**
 * Clean real-time Time-Stretcher / Key-Lock (Master Tempo) interface.
 *
 * Integration Guide for SoundTouch C++:
 * 1. Add SoundTouch source (e.g., third_party/soundtouch) in CMakeLists.txt
 *    and define target_compile_definitions(decklab_audio PRIVATE DECKLAB_USE_SOUNDTOUCH=1).
 * 2. Include <SoundTouch.h> in the concrete SoundTouchTimeStretcher implementation below.
 * 3. Pre-allocate internal FIFO buffers in prepare() — NEVER allocate inside process().
 *
 * When SoundTouch is not compiled in, PassThroughTimeStretcher safely reports
 * isAvailable() == false so pitch continues working cleanly via varispeed resampling.
 */
class TimeStretcher {
public:
    virtual ~TimeStretcher() = default;

    virtual void prepare(int32_t sampleRate, int32_t channels) noexcept = 0;
    virtual void reset() noexcept = 0;
    virtual void setTempo(float tempo) noexcept = 0;
    virtual void setPitchSemiTones(float semiTones) noexcept = 0;
    virtual bool isAvailable() const noexcept = 0;

    // Intended for future SoundTouch block processing on preallocated buffers.
    virtual void processInPlace(float* /*left*/, float* /*right*/, int32_t /*numFrames*/) noexcept {}
};

class PassThroughTimeStretcher final : public TimeStretcher {
public:
    void prepare(int32_t /*sampleRate*/, int32_t /*channels*/) noexcept override {}
    void reset() noexcept override {}
    void setTempo(float /*tempo*/) noexcept override {}
    void setPitchSemiTones(float /*semiTones*/) noexcept override {}
    bool isAvailable() const noexcept override {
#ifdef DECKLAB_USE_SOUNDTOUCH
        return true;
#else
        return false;
#endif
    }
};

} // namespace decklab
