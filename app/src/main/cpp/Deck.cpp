#include "Deck.h"

#include <algorithm>
#include <cmath>

namespace decklab {

const TrackBuffer* Deck::swapTrack(const TrackBuffer* newBuffer) noexcept {
    playing_.store(false, std::memory_order_release);
    playheadFrames_.store(0.0, std::memory_order_release);
    ghostPlayheadFrames_.store(0.0, std::memory_order_release);
    slipActive_.store(false, std::memory_order_release);
    slipScratching_.store(false, std::memory_order_release);
    slipHotCueHeld_.store(false, std::memory_order_release);
    slipLoopActive_.store(false, std::memory_order_release);
    slipWasPlayingBeforeAction_.store(false, std::memory_order_release);
    tapeStopActive_.store(false, std::memory_order_release);
    tapeStopPausedDeck_.store(false, std::memory_order_release);
    loopEnabled_.store(false, std::memory_order_release);
    loopStartFrames_.store(0.0, std::memory_order_release);
    loopEndFrames_.store(0.0, std::memory_order_release);
    resetFiltersFlag_.store(true, std::memory_order_release);

    if (newBuffer != nullptr) {
        totalFrames_.store(newBuffer->frameCount, std::memory_order_release);
        trackSampleRate_.store(
            std::max(8000, newBuffer->sampleRate),
            std::memory_order_release
        );
    } else {
        totalFrames_.store(0, std::memory_order_release);
        trackSampleRate_.store(48000, std::memory_order_release);
    }

    return activeBuffer_.exchange(newBuffer, std::memory_order_acq_rel);
}

void Deck::setPlaying(bool playing) noexcept {
    const TrackBuffer* buf = activeBuffer_.load(std::memory_order_acquire);
    const int64_t avail = (buf != nullptr)
        ? std::min<int64_t>(buf->frameCount, buf->availableFrames.load(std::memory_order_acquire))
        : 0;
    if (buf == nullptr || avail <= 1) {
        playing_.store(false, std::memory_order_release);
        return;
    }
    if (playing) {
        const double pos = playheadFrames_.load(std::memory_order_relaxed);
        if (pos >= static_cast<double>(avail - 1)) {
            playheadFrames_.store(0.0, std::memory_order_relaxed);
            ghostPlayheadFrames_.store(0.0, std::memory_order_relaxed);
            resetFiltersFlag_.store(true, std::memory_order_release);
        }
        tapeStopPausedDeck_.store(false, std::memory_order_release);
    }
    playing_.store(playing, std::memory_order_release);
}

void Deck::cue() noexcept {
    playing_.store(false, std::memory_order_release);
    playheadFrames_.store(0.0, std::memory_order_release);
    ghostPlayheadFrames_.store(0.0, std::memory_order_release);
    slipActive_.store(false, std::memory_order_release);
    slipScratching_.store(false, std::memory_order_release);
    slipHotCueHeld_.store(false, std::memory_order_release);
    slipLoopActive_.store(false, std::memory_order_release);
    tapeStopActive_.store(false, std::memory_order_release);
    tapeStopPausedDeck_.store(false, std::memory_order_release);
    resetFiltersFlag_.store(true, std::memory_order_release);
}

void Deck::seekFraction(float fraction) noexcept {
    const TrackBuffer* buf = activeBuffer_.load(std::memory_order_acquire);
    const int64_t total = totalFrames_.load(std::memory_order_acquire);
    if (total <= 1) return;
    const int64_t avail = (buf != nullptr)
        ? std::min<int64_t>(total, buf->availableFrames.load(std::memory_order_acquire))
        : total;
    if (avail <= 1) return;
    const float clamped = std::clamp(fraction, 0.0f, 1.0f);
    const double target = std::min(
        static_cast<double>(clamped) * static_cast<double>(total - 1),
        static_cast<double>(avail - 1)
    );
    playheadFrames_.store(target, std::memory_order_release);
    if (!slipActive_.load(std::memory_order_acquire)) {
        ghostPlayheadFrames_.store(target, std::memory_order_release);
    }
    resetFiltersFlag_.store(true, std::memory_order_release);
}

void Deck::seekPositionMs(double positionMs) noexcept {
    const TrackBuffer* buf = activeBuffer_.load(std::memory_order_acquire);
    const int64_t total = totalFrames_.load(std::memory_order_acquire);
    if (total <= 1) return;
    const int64_t avail = (buf != nullptr)
        ? std::min<int64_t>(total, buf->availableFrames.load(std::memory_order_acquire))
        : total;
    if (avail <= 1) return;
    const int32_t sr = std::max(8000, trackSampleRate_.load(std::memory_order_acquire));
    const double targetFrame = (std::max(0.0, positionMs) / 1000.0) * static_cast<double>(sr);
    const double clamped = std::clamp(targetFrame, 0.0, static_cast<double>(avail - 1));
    playheadFrames_.store(clamped, std::memory_order_release);
    if (!slipActive_.load(std::memory_order_acquire)) {
        ghostPlayheadFrames_.store(clamped, std::memory_order_release);
    }
    resetFiltersFlag_.store(true, std::memory_order_release);
}

void Deck::nudgeMs(double deltaMs) noexcept {
    const TrackBuffer* buf = activeBuffer_.load(std::memory_order_acquire);
    const int64_t total = totalFrames_.load(std::memory_order_acquire);
    if (total <= 1) return;
    const int64_t avail = (buf != nullptr)
        ? std::min<int64_t>(total, buf->availableFrames.load(std::memory_order_acquire))
        : total;
    if (avail <= 1) return;
    const int32_t sr = std::max(8000, trackSampleRate_.load(std::memory_order_acquire));
    const double current = playheadFrames_.load(std::memory_order_relaxed);
    const double deltaFrames = (deltaMs / 1000.0) * static_cast<double>(sr);
    const double clamped = std::clamp(current + deltaFrames, 0.0, static_cast<double>(avail - 1));
    playheadFrames_.store(clamped, std::memory_order_release);
    if (!slipActive_.load(std::memory_order_acquire)) {
        ghostPlayheadFrames_.store(clamped, std::memory_order_release);
    }
}

void Deck::setGain(float gain) noexcept {
    gain_.store(std::clamp(gain, 0.0f, 2.0f), std::memory_order_relaxed);
}

void Deck::setVolume(float volume) noexcept {
    volume_.store(std::clamp(volume, 0.0f, 1.5f), std::memory_order_relaxed);
}

void Deck::setPitch(float rate) noexcept {
    playbackRate_.store(std::clamp(rate, 0.5f, 2.0f), std::memory_order_relaxed);
}

void Deck::setEq(float lowDb, float midDb, float highDb) noexcept {
    eqLowDb_.store(std::clamp(lowDb, -24.0f, 6.0f), std::memory_order_relaxed);
    eqMidDb_.store(std::clamp(midDb, -24.0f, 6.0f), std::memory_order_relaxed);
    eqHighDb_.store(std::clamp(highDb, -24.0f, 6.0f), std::memory_order_relaxed);
}

void Deck::setEq10Band(int32_t bandIndex, float gainDb) noexcept {
    if (bandIndex >= 0 && bandIndex < kEq10BandCount) {
        eq10Db_[bandIndex].store(std::clamp(gainDb, -12.0f, 12.0f), std::memory_order_relaxed);
    }
}

void Deck::setEq10Enabled(bool enabled) noexcept {
    eq10Enabled_.store(enabled, std::memory_order_relaxed);
}

void Deck::setFilter(float amount) noexcept {
    filterKnob_.store(std::clamp(amount, -1.0f, 1.0f), std::memory_order_relaxed);
}

void Deck::setStems(bool vocals, bool drums, bool bass, bool melody) noexcept {
    stemVocals_.store(vocals, std::memory_order_relaxed);
    stemDrums_.store(drums, std::memory_order_relaxed);
    stemBass_.store(bass, std::memory_order_relaxed);
    stemMelody_.store(melody, std::memory_order_relaxed);
}

void Deck::setFxParam(float param) noexcept {
    const float clamped = std::clamp(param, 0.0f, 1.0f);
    fxParamCopy_.store(clamped, std::memory_order_relaxed);
    fx_.setParam(clamped);
}

void Deck::setFxTapeStop(bool active) noexcept {
    const bool prev = tapeStopActive_.exchange(active, std::memory_order_acq_rel);
    if (!active && prev) {
        // Releasing tape stop: if tape stop was the reason we paused, resume playback smoothly.
        if (tapeStopPausedDeck_.exchange(false, std::memory_order_acq_rel)) {
            const TrackBuffer* buf = activeBuffer_.load(std::memory_order_acquire);
            if (buf != nullptr && buf->frameCount > 1) {
                playing_.store(true, std::memory_order_release);
            }
        }
    }
}

void Deck::beginSlipIfNeeded() noexcept {
    if (!slipEnabled_.load(std::memory_order_acquire)) return;
    if (!slipActive_.load(std::memory_order_acquire)) {
        const double current = playheadFrames_.load(std::memory_order_relaxed);
        ghostPlayheadFrames_.store(current, std::memory_order_release);
        slipWasPlayingBeforeAction_.store(
            playing_.load(std::memory_order_acquire),
            std::memory_order_release
        );
        slipActive_.store(true, std::memory_order_release);
    }
}

void Deck::tryExitSlipAndSnap() noexcept {
    const bool anyHeld =
        slipScratching_.load(std::memory_order_acquire) ||
        slipHotCueHeld_.load(std::memory_order_acquire) ||
        slipLoopActive_.load(std::memory_order_acquire);
    if (!anyHeld && slipActive_.exchange(false, std::memory_order_acq_rel)) {
        const int64_t frames = totalFrames_.load(std::memory_order_acquire);
        const double maxF = (frames > 1) ? static_cast<double>(frames - 1) : 0.0;
        const double ghost = std::clamp(ghostPlayheadFrames_.load(std::memory_order_acquire), 0.0, maxF);
        playheadFrames_.store(ghost, std::memory_order_release);
        resetFiltersFlag_.store(true, std::memory_order_release);
    }
}

void Deck::setSlipEnabled(bool enabled) noexcept {
    slipEnabled_.store(enabled, std::memory_order_release);
    if (!enabled) {
        slipActive_.store(false, std::memory_order_release);
        slipScratching_.store(false, std::memory_order_release);
        slipHotCueHeld_.store(false, std::memory_order_release);
        slipLoopActive_.store(false, std::memory_order_release);
        ghostPlayheadFrames_.store(playheadFrames_.load(std::memory_order_relaxed), std::memory_order_release);
    }
}

void Deck::setSlipScratching(bool active) noexcept {
    if (active) {
        if (slipEnabled_.load(std::memory_order_acquire)) {
            beginSlipIfNeeded();
            slipScratching_.store(true, std::memory_order_release);
        }
    } else {
        slipScratching_.store(false, std::memory_order_release);
        tryExitSlipAndSnap();
    }
}

void Deck::setSlipHotCueHeld(bool held, double targetMs) noexcept {
    if (held) {
        if (slipEnabled_.load(std::memory_order_acquire)) {
            beginSlipIfNeeded();
            slipHotCueHeld_.store(true, std::memory_order_release);
        }
        seekPositionMs(targetMs);
    } else {
        slipHotCueHeld_.store(false, std::memory_order_release);
        tryExitSlipAndSnap();
    }
}

void Deck::setLoopRangeMs(double startMs, double endMs, bool enabled) noexcept {
    const int64_t frames = totalFrames_.load(std::memory_order_acquire);
    if (frames <= 1 || !enabled || endMs <= startMs + 20.0) {
        clearLoop();
        return;
    }
    const int32_t sr = std::max(8000, trackSampleRate_.load(std::memory_order_acquire));
    const double maxF = static_cast<double>(frames - 1);
    const double startF = std::clamp((std::max(0.0, startMs) / 1000.0) * sr, 0.0, maxF);
    const double endF = std::clamp((endMs / 1000.0) * sr, startF + 64.0, maxF);
    if (endF <= startF + 32.0) {
        clearLoop();
        return;
    }
    if (slipEnabled_.load(std::memory_order_acquire)) {
        beginSlipIfNeeded();
        slipLoopActive_.store(true, std::memory_order_release);
    }
    loopStartFrames_.store(startF, std::memory_order_release);
    loopEndFrames_.store(endF, std::memory_order_release);
    loopEnabled_.store(true, std::memory_order_release);
}

void Deck::clearLoop() noexcept {
    loopEnabled_.store(false, std::memory_order_release);
    slipLoopActive_.store(false, std::memory_order_release);
    tryExitSlipAndSnap();
}

void Deck::setKeyLock(bool enabled) noexcept {
    keyLockEnabled_.store(enabled && timeStretcher_.isAvailable(), std::memory_order_relaxed);
}

void Deck::updateDspIfNeeded(float sampleRate) noexcept {
    const bool srChanged = std::fabs(sampleRate - cachedSampleRate_) > 0.5f;
    const float lowDb = eqLowDb_.load(std::memory_order_relaxed);
    const float midDb = eqMidDb_.load(std::memory_order_relaxed);
    const float highDb = eqHighDb_.load(std::memory_order_relaxed);
    const float filterKnob = filterKnob_.load(std::memory_order_relaxed);

    if (srChanged || std::fabs(lowDb - cachedLowDb_) > 0.02f) {
        lowShelf_.setLowShelf(sampleRate, 250.0f, 0.707f, lowDb);
        cachedLowDb_ = lowDb;
    }
    if (srChanged || std::fabs(midDb - cachedMidDb_) > 0.02f) {
        midPeak_.setPeakingEQ(sampleRate, 1000.0f, 0.90f, midDb);
        cachedMidDb_ = midDb;
    }
    if (srChanged || std::fabs(highDb - cachedHighDb_) > 0.02f) {
        highShelf_.setHighShelf(sampleRate, 4000.0f, 0.707f, highDb);
        cachedHighDb_ = highDb;
    }
    static constexpr float kEq10Freqs[kEq10BandCount] = {
        31.0f, 63.0f, 125.0f, 250.0f, 500.0f, 1000.0f, 2000.0f, 4000.0f, 8000.0f, 16000.0f
    };
    const bool eq10On = eq10Enabled_.load(std::memory_order_relaxed);
    const bool eq10ModeChanged = (eq10On != cachedEq10Enabled_);
    for (int32_t b = 0; b < kEq10BandCount; ++b) {
        const float db = eq10On ? eq10Db_[b].load(std::memory_order_relaxed) : 0.0f;
        if (srChanged || eq10ModeChanged || std::fabs(db - cachedEq10Db_[b]) > 0.03f) {
            if (!eq10On || std::fabs(db) < 0.05f) {
                eq10Bands_[b].setBypass();
            } else if (b == 0) {
                eq10Bands_[b].setLowShelf(sampleRate, kEq10Freqs[b], 0.8f, db);
            } else if (b == kEq10BandCount - 1) {
                eq10Bands_[b].setHighShelf(sampleRate, kEq10Freqs[b], 0.8f, db);
            } else {
                eq10Bands_[b].setPeakingEQ(sampleRate, kEq10Freqs[b], 1.41f, db);
            }
            cachedEq10Db_[b] = db;
        }
    }
    cachedEq10Enabled_ = eq10On;
    if (srChanged || std::fabs(filterKnob - cachedFilterKnob_) > 0.002f) {
        constexpr float kDeadzone = 0.025f;
        if (std::fabs(filterKnob) <= kDeadzone) {
            djFilter_.setBypass();
        } else if (filterKnob < 0.0f) {
            const float norm = (-filterKnob - kDeadzone) / (1.0f - kDeadzone);
            const float cutoff = 18000.0f * std::pow(120.0f / 18000.0f, norm);
            const float q = 0.85f + 1.15f * norm;
            djFilter_.setLowPass(sampleRate, cutoff, q);
        } else {
            const float norm = (filterKnob - kDeadzone) / (1.0f - kDeadzone);
            const float cutoff = 30.0f * std::pow(6500.0f / 30.0f, norm);
            const float q = 0.85f + 1.15f * norm;
            djFilter_.setHighPass(sampleRate, cutoff, q);
        }
        cachedFilterKnob_ = filterKnob;
    }

    const bool vocalsOn = stemVocals_.load(std::memory_order_relaxed);
    const bool drumsOn = stemDrums_.load(std::memory_order_relaxed);
    const bool bassOn = stemBass_.load(std::memory_order_relaxed);
    const bool melodyOn = stemMelody_.load(std::memory_order_relaxed);
    const uint8_t stemMask =
        (vocalsOn ? 1 : 0) |
        (drumsOn ? 2 : 0) |
        (bassOn ? 4 : 0) |
        (melodyOn ? 8 : 0);

    if (srChanged || stemMask != cachedStemMask_) {
        if (!bassOn) stemBassCut_.setHighPass(sampleRate, 180.0f, 0.707f);
        else stemBassCut_.setBypass();

        if (!vocalsOn) stemVocalCut_.setPeakingEQ(sampleRate, 1450.0f, 0.85f, -24.0f);
        else stemVocalCut_.setBypass();

        if (!drumsOn) stemDrumsCut_.setPeakingEQ(sampleRate, 125.0f, 1.4f, -18.0f);
        else stemDrumsCut_.setBypass();

        if (!melodyOn) stemMelodyCut_.setHighShelf(sampleRate, 3200.0f, 0.707f, -22.0f);
        else stemMelodyCut_.setBypass();

        cachedStemMask_ = stemMask;
    }

    if (srChanged) {
        timeStretcher_.prepare(static_cast<int32_t>(sampleRate), 2);
    }
    cachedSampleRate_ = sampleRate;
}

void Deck::processAdd(
    float* mixL,
    float* mixR,
    float* cueL,
    float* cueR,
    int32_t numFrames,
    int32_t engineSampleRate,
    float targetCrossfaderGain
) noexcept {
    if (resetFiltersFlag_.exchange(false, std::memory_order_acq_rel)) {
        lowShelf_.reset();
        midPeak_.reset();
        highShelf_.reset();
        for (int32_t b = 0; b < kEq10BandCount; ++b) {
            eq10Bands_[b].reset();
        }
        djFilter_.reset();
        stemBassCut_.reset();
        stemVocalCut_.reset();
        stemDrumsCut_.reset();
        stemMelodyCut_.reset();
        timeStretcher_.reset();
    }

    const float sr = static_cast<float>(std::max(8000, engineSampleRate));
    updateDspIfNeeded(sr);

    const TrackBuffer* buffer = activeBuffer_.load(std::memory_order_acquire);
    const bool isPlaying = playing_.load(std::memory_order_acquire);
    const bool slipActive = slipActive_.load(std::memory_order_acquire);
    const bool slipWasPlaying = slipWasPlayingBeforeAction_.load(std::memory_order_relaxed);
    const bool slipScratching = slipScratching_.load(std::memory_order_acquire);

    const float targetGain = gain_.load(std::memory_order_relaxed);
    const float targetVol = volume_.load(std::memory_order_relaxed);
    const float targetRate = playbackRate_.load(std::memory_order_relaxed);
    const bool cueOn = headphoneCue_.load(std::memory_order_relaxed);
    const bool tapeStopOn = tapeStopActive_.load(std::memory_order_relaxed);
    const float stopDurationSec = 0.3f + fxParamCopy_.load(std::memory_order_relaxed) * 1.2f;

    // Even when audio output is paused (e.g., while scratching in Slip Mode), keep ghost playhead moving!
    if (buffer != nullptr && buffer->frameCount > 1 && !isPlaying && slipActive && slipWasPlaying && slipScratching) {
        const double srRatio = static_cast<double>(buffer->sampleRate) / static_cast<double>(sr);
        const double maxIndex = static_cast<double>(buffer->frameCount - 1);
        double ghost = ghostPlayheadFrames_.load(std::memory_order_relaxed);
        ghost = std::min(maxIndex, ghost + static_cast<double>(targetRate) * srRatio * numFrames);
        ghostPlayheadFrames_.store(ghost, std::memory_order_release);
    }

    // Drain FX wet tail naturally when deck is paused or stopped.
    const int64_t available = (buffer != nullptr)
        ? std::min<int64_t>(buffer->frameCount, buffer->availableFrames.load(std::memory_order_acquire))
        : 0;
    const bool stillDecoding = (buffer != nullptr && available < buffer->frameCount);
    if (buffer == nullptr || !isPlaying || available <= 1) {
        smoothedGain_ = targetGain;
        smoothedVolume_ = targetVol;
        smoothedRate_ = targetRate;
        smoothedCrossfaderGain_ = targetCrossfaderGain;

        if (!tapeStopOn) {
            tapeStopMult_ = std::min(1.0f, tapeStopMult_ + static_cast<float>(numFrames) / (sr * 0.25f));
        }

        if (fx_.hasActiveOrTail()) {
            constexpr float kSmoothCoeff = 0.0045f;
            float localPeakL = 0.0f;
            float localPeakR = 0.0f;
            float sumSqL = 0.0f;
            float sumSqR = 0.0f;
            for (int32_t i = 0; i < numFrames; ++i) {
                smoothedCrossfaderGain_ += (targetCrossfaderGain - smoothedCrossfaderGain_) * kSmoothCoeff;
                float tL = 0.0f;
                float tR = 0.0f;
                fx_.processStereo(tL, tR, sr);
                const float deckL = tL * smoothedVolume_;
                const float deckR = tR * smoothedVolume_;
                localPeakL = std::max(localPeakL, std::fabs(deckL));
                localPeakR = std::max(localPeakR, std::fabs(deckR));
                sumSqL += deckL * deckL;
                sumSqR += deckR * deckR;
                mixL[i] += deckL * smoothedCrossfaderGain_;
                mixR[i] += deckR * smoothedCrossfaderGain_;
            }
            float prevL = peakL_.load(std::memory_order_relaxed);
            while (localPeakL > prevL && !peakL_.compare_exchange_weak(prevL, localPeakL, std::memory_order_relaxed)) {}
            float prevR = peakR_.load(std::memory_order_relaxed);
            while (localPeakR > prevR && !peakR_.compare_exchange_weak(prevR, localPeakR, std::memory_order_relaxed)) {}
            if (numFrames > 0) {
                const float invN = 1.0f / static_cast<float>(numFrames);
                rmsL_.store(std::sqrt(sumSqL * invN), std::memory_order_relaxed);
                rmsR_.store(std::sqrt(sumSqR * invN), std::memory_order_relaxed);
            }
        }
        return;
    }

    const float* pcm = buffer->samples.data();
    const int64_t maxIndex = available - 1;
    const double srRatio = static_cast<double>(buffer->sampleRate) / static_cast<double>(sr);

    const bool loopActive = loopEnabled_.load(std::memory_order_acquire);
    const double loopStart = loopStartFrames_.load(std::memory_order_acquire);
    const double loopEnd = loopEndFrames_.load(std::memory_order_acquire);
    const double loopLength = loopEnd - loopStart;

    double pos = playheadFrames_.load(std::memory_order_relaxed);
    double ghost = slipActive ? ghostPlayheadFrames_.load(std::memory_order_relaxed) : pos;

    float localPeakL = 0.0f;
    float localPeakR = 0.0f;
    float sumSqL = 0.0f;
    float sumSqR = 0.0f;
    int32_t processedFrames = 0;

    constexpr float kSmoothCoeff = 0.0045f;
    const float rampDownStep = 1.0f / std::max(1.0f, sr * stopDurationSec);
    const float rampUpStep = 1.0f / std::max(1.0f, sr * std::max(0.20f, stopDurationSec * 0.45f));

    if (tapeStopOn && !prevTapeStopActive_) {
        tapeStopPausedDeck_.store(false, std::memory_order_relaxed);
    }
    prevTapeStopActive_ = tapeStopOn;

    for (int32_t i = 0; i < numFrames; ++i) {
        smoothedGain_ += (targetGain - smoothedGain_) * kSmoothCoeff;
        smoothedVolume_ += (targetVol - smoothedVolume_) * kSmoothCoeff;
        smoothedRate_ += (targetRate - smoothedRate_) * kSmoothCoeff;
        smoothedCrossfaderGain_ += (targetCrossfaderGain - smoothedCrossfaderGain_) * kSmoothCoeff;

        // Tape Stop smooth velocity ramp.
        if (tapeStopOn) {
            tapeStopMult_ = std::max(0.0f, tapeStopMult_ - rampDownStep);
            if (tapeStopMult_ <= 0.0005f) {
                tapeStopMult_ = 0.0f;
                tapeStopPausedDeck_.store(true, std::memory_order_release);
                playing_.store(false, std::memory_order_release);
                break;
            }
        } else if (tapeStopMult_ < 1.0f) {
            tapeStopMult_ = std::min(1.0f, tapeStopMult_ + rampUpStep);
        }

        // Seamless phase-preserving loop wrap.
        if (loopActive && loopLength > 32.0 && pos >= loopEnd) {
            const double excess = std::fmod(pos - loopStart, loopLength);
            pos = loopStart + std::max(0.0, excess);
        }

        if (pos >= static_cast<double>(maxIndex)) {
            pos = static_cast<double>(maxIndex);
            if (!stillDecoding) {
                playing_.store(false, std::memory_order_release);
            }
            break;
        }

        const int64_t idx0 = static_cast<int64_t>(pos);
        const int64_t idx1 = (idx0 < maxIndex) ? (idx0 + 1) : maxIndex;
        const float frac = static_cast<float>(pos - static_cast<double>(idx0));

        const int64_t base0 = idx0 * 2;
        const int64_t base1 = idx1 * 2;
        float sampleL = (pcm[base0] + (pcm[base1] - pcm[base0]) * frac) * smoothedGain_;
        float sampleR = (pcm[base0 + 1] + (pcm[base1 + 1] - pcm[base0 + 1]) * frac) * smoothedGain_;

        // Stem EQ approximations (no-op when all 4 stems enabled).
        stemBassCut_.processStereo(sampleL, sampleR);
        stemVocalCut_.processStereo(sampleL, sampleR);
        stemDrumsCut_.processStereo(sampleL, sampleR);
        stemMelodyCut_.processStereo(sampleL, sampleR);

        // 3-band EQ -> Optional 10-band Graphic EQ -> Resonant DJ filter -> Real-time FX chain.
        lowShelf_.processStereo(sampleL, sampleR);
        midPeak_.processStereo(sampleL, sampleR);
        highShelf_.processStereo(sampleL, sampleR);
        if (cachedEq10Enabled_) {
            for (int32_t b = 0; b < kEq10BandCount; ++b) {
                eq10Bands_[b].processStereo(sampleL, sampleR);
            }
        }
        djFilter_.processStereo(sampleL, sampleR);
        fx_.processStereo(sampleL, sampleR, sr);

        // Smooth fade-out right as tape stop reaches zero to avoid DC click.
        const float tapeFade = (tapeStopMult_ < 0.08f) ? (tapeStopMult_ / 0.08f) : 1.0f;
        const float deckL = sampleL * smoothedVolume_ * tapeFade;
        const float deckR = sampleR * smoothedVolume_ * tapeFade;

        const float absL = std::fabs(deckL);
        const float absR = std::fabs(deckR);
        if (absL > localPeakL) localPeakL = absL;
        if (absR > localPeakR) localPeakR = absR;
        sumSqL += deckL * deckL;
        sumSqR += deckR * deckR;
        ++processedFrames;

        mixL[i] += deckL * smoothedCrossfaderGain_;
        mixR[i] += deckR * smoothedCrossfaderGain_;
        if (cueOn && cueL != nullptr && cueR != nullptr) {
            cueL[i] += deckL;
            cueR[i] += deckR;
        }

        const double step = static_cast<double>(smoothedRate_ * tapeStopMult_) * srRatio;
        pos += step;
        if (slipActive && slipWasPlaying) {
            ghost = std::min(static_cast<double>(maxIndex), ghost + static_cast<double>(smoothedRate_) * srRatio);
        } else {
            ghost = pos;
        }
    }

    playheadFrames_.store(pos, std::memory_order_release);
    ghostPlayheadFrames_.store(ghost, std::memory_order_release);

    float prevL = peakL_.load(std::memory_order_relaxed);
    while (localPeakL > prevL &&
           !peakL_.compare_exchange_weak(prevL, localPeakL, std::memory_order_relaxed)) {}

    float prevR = peakR_.load(std::memory_order_relaxed);
    while (localPeakR > prevR &&
           !peakR_.compare_exchange_weak(prevR, localPeakR, std::memory_order_relaxed)) {}

    if (processedFrames > 0) {
        const float invN = 1.0f / static_cast<float>(processedFrames);
        rmsL_.store(std::sqrt(sumSqL * invN), std::memory_order_relaxed);
        rmsR_.store(std::sqrt(sumSqR * invN), std::memory_order_relaxed);
    }
}

DeckTelemetry Deck::getTelemetryAndDecayPeaks() const noexcept {
    DeckTelemetry t;
    const int64_t total = totalFrames_.load(std::memory_order_acquire);
    const int32_t sr = std::max(8000, trackSampleRate_.load(std::memory_order_acquire));
    const double pos = playheadFrames_.load(std::memory_order_relaxed);
    const double ghost = ghostPlayheadFrames_.load(std::memory_order_relaxed);
    const bool slipAct = slipActive_.load(std::memory_order_acquire);

    if (total > 1) {
        const double maxF = static_cast<double>(total - 1);
        t.durationSeconds = static_cast<float>(static_cast<double>(total) / static_cast<double>(sr));
        t.positionSeconds = static_cast<float>(std::clamp(pos, 0.0, static_cast<double>(total)) / static_cast<double>(sr));
        t.progressFraction = static_cast<float>(std::clamp(pos / maxF, 0.0, 1.0));
        t.ghostProgressFraction = static_cast<float>(std::clamp(ghost / maxF, 0.0, 1.0));
        t.slipDiverged = (slipAct && std::fabs(ghost - pos) > static_cast<double>(sr) * 0.03) ? 1.0f : 0.0f;
    }

    t.isPlaying = playing_.load(std::memory_order_acquire) ? 1.0f : 0.0f;

    const float pL = peakL_.exchange(0.0f, std::memory_order_relaxed);
    const float pR = peakR_.exchange(0.0f, std::memory_order_relaxed);
    const float rL = rmsL_.exchange(0.0f, std::memory_order_relaxed);
    const float rR = rmsR_.exchange(0.0f, std::memory_order_relaxed);
    t.peakL = std::clamp(pL, 0.0f, 1.25f);
    t.peakR = std::clamp(pR, 0.0f, 1.25f);
    t.rmsL = std::clamp(rL, 0.0f, 1.25f);
    t.rmsR = std::clamp(rR, 0.0f, 1.25f);
    return t;
}

} // namespace decklab
