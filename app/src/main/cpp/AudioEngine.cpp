#include "AudioEngine.h"
#include "TrackAnalyzer.h"

#include <cstring>
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>
#include <new>
#include <thread>

#include <android/log.h>

#define LOG_TAG "DeckLabAudio"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace decklab {

namespace {
constexpr float kHalfPi = 1.57079632679489661923f;
} // namespace

AudioEngine::AudioEngine() : recRingBuffer_(kRecRingSize, 0.0f) {}

AudioEngine::~AudioEngine() {
    shuttingDown_.store(true, std::memory_order_release);
    stop();
    std::lock_guard<std::mutex> lock(controlMutex_);
    for (int32_t i = 0; i < kDeckCount; ++i) {
        const TrackBuffer* old = decks_[i].swapTrack(nullptr);
        delete old;
        delete pending_[i];
        pending_[i] = nullptr;
        live_[i] = nullptr;
    }
    reapRetiredBuffersLocked(/*forceAll=*/true);
}

bool AudioEngine::start() {
    std::lock_guard<std::mutex> lock(controlMutex_);
    return openAndStartStreamLocked();
}

void AudioEngine::stop() {
    std::lock_guard<std::mutex> lock(controlMutex_);
    streamRunning_.store(false, std::memory_order_release);
    if (stream_) {
        stream_->requestStop();
        stream_->close();
        stream_.reset();
    }
}

bool AudioEngine::openAndStartStreamLocked() {
    if (stream_) {
        stream_->requestStop();
        stream_->close();
        stream_.reset();
    }

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setDataCallback(this)
        ->setErrorCallback(this);

    oboe::Result result = builder.openStream(stream_);
    if (result != oboe::Result::OK || !stream_) {
        LOGE("Failed to open Oboe stream: %s", oboe::convertToText(result));
        stream_.reset();
        streamRunning_.store(false, std::memory_order_release);
        return false;
    }

    // Tune buffer to 2x burst size for minimal glitch-free latency.
    const int32_t framesPerBurst = stream_->getFramesPerBurst();
    if (framesPerBurst > 0) {
        stream_->setBufferSizeInFrames(framesPerBurst * 2);
    }

    const int32_t sr = stream_->getSampleRate();
    if (sr > 0) {
        engineSampleRate_.store(sr, std::memory_order_release);
    }

    result = stream_->requestStart();
    if (result != oboe::Result::OK) {
        LOGE("Failed to start Oboe stream: %s", oboe::convertToText(result));
        stream_->close();
        stream_.reset();
        streamRunning_.store(false, std::memory_order_release);
        return false;
    }

    streamRunning_.store(true, std::memory_order_release);
    LOGI(
        "Oboe stream started: %d Hz, burst=%d, buffer=%d, api=%s, sharing=%s, perf=%s",
        stream_->getSampleRate(),
        stream_->getFramesPerBurst(),
        stream_->getBufferSizeInFrames(),
        oboe::convertToText(stream_->getAudioApi()),
        oboe::convertToText(stream_->getSharingMode()),
        oboe::convertToText(stream_->getPerformanceMode())
    );
    return true;
}

void AudioEngine::reapRetiredBuffersLocked(bool forceAll) {
    if (retiredBuffers_.empty()) {
        return;
    }
    if (forceAll || !streamRunning_.load(std::memory_order_acquire)) {
        for (const auto& entry : retiredBuffers_) {
            delete entry.buffer;
        }
        retiredBuffers_.clear();
        return;
    }

    const uint64_t currentEpoch = callbackEpoch_.load(std::memory_order_acquire);
    const bool busy = inCallback_.load(std::memory_order_acquire);
    auto it = retiredBuffers_.begin();
    while (it != retiredBuffers_.end()) {
        // Safe to delete once at least 2 full callbacks AND all lock-free analysis readers have completed.
        const bool analysisIdle = (it->buffer->analysisReaders.load(std::memory_order_acquire) == 0);
        if (!busy && analysisIdle && currentEpoch >= it->retiredAtEpoch + 2) {
            delete it->buffer;
            it = retiredBuffers_.erase(it);
        } else {
            ++it;
        }
    }
}

void AudioEngine::loadTrack(
    int32_t deckIndex,
    std::vector<float>&& pcmStereo,
    int64_t frameCount,
    int32_t sampleRate
) {
    if (deckIndex < 0 || deckIndex >= kDeckCount || frameCount <= 0) {
        return;
    }

    auto* newBuffer = new TrackBuffer();
    newBuffer->samples = std::move(pcmStereo);
    newBuffer->frameCount.store(frameCount, std::memory_order_release);
    newBuffer->availableFrames.store(frameCount, std::memory_order_release);
    newBuffer->sampleRate = std::max(8000, sampleRate);

    std::lock_guard<std::mutex> lock(controlMutex_);
    reapRetiredBuffersLocked(/*forceAll=*/false);

    const TrackBuffer* oldBuffer = decks_[deckIndex].swapTrack(newBuffer);
    if (oldBuffer != nullptr) {
        const uint64_t epochAfterSwap = callbackEpoch_.load(std::memory_order_acquire);
        retiredBuffers_.push_back({oldBuffer, epochAfterSwap});
    }

    // Attempt a quick opportunistic reap if the audio stream isn't running or already advanced.
    if (!streamRunning_.load(std::memory_order_acquire)) {
        reapRetiredBuffersLocked(/*forceAll=*/true);
    }
}

bool AudioEngine::beginTrackLoad(int32_t deckIndex, int32_t sampleRate, int64_t estimatedFrames) {
    if (deckIndex < 0 || deckIndex >= kDeckCount) return false;
    // Lock ordering: always loadMutex_[deck] -> controlMutex_.
    std::lock_guard<std::mutex> loadLock(loadMutex_[deckIndex]);
    std::lock_guard<std::mutex> lock(controlMutex_);
    auto& buf = stagingSamples_[deckIndex];
    std::vector<float>().swap(buf); // Release previous staging allocation cleanly
    delete pending_[deckIndex];
    pending_[deckIndex] = nullptr;
    live_[deckIndex] = nullptr;
    written_[deckIndex] = 0;
    stagingSampleRates_[deckIndex] = std::max(8000, sampleRate);
    constexpr int64_t kMaxFrames = 48000LL * 60LL * 12LL;
    if (estimatedFrames > 0) {
        const int64_t frames = std::min<int64_t>(estimatedFrames, kMaxFrames);
        TrackBuffer* tb = nullptr;
        try {
            tb = new TrackBuffer();
            tb->samples.resize(static_cast<size_t>(frames * 2), 0.0f);
        } catch (const std::bad_alloc&) {
            delete tb;
            return false;
        }
        tb->frameCount.store(frames, std::memory_order_release);
        tb->availableFrames.store(0, std::memory_order_release);
        tb->sampleRate = stagingSampleRates_[deckIndex];
        pending_[deckIndex] = tb;
    }
    return true;
}

void AudioEngine::publishLocked(int32_t deckIndex) {
    TrackBuffer* tb = pending_[deckIndex];
    if (tb == nullptr) return;
    pending_[deckIndex] = nullptr;
    live_[deckIndex] = tb;
    reapRetiredBuffersLocked(false);
    const TrackBuffer* old = decks_[deckIndex].swapTrack(tb);
    if (old != nullptr) {
        retiredBuffers_.push_back({old, callbackEpoch_.load(std::memory_order_acquire)});
    }
    if (!streamRunning_.load(std::memory_order_acquire)) reapRetiredBuffersLocked(true);
}

bool AudioEngine::publishTrackLoad(int32_t deckIndex) {
    if (deckIndex < 0 || deckIndex >= kDeckCount) return false;
    std::lock_guard<std::mutex> loadLock(loadMutex_[deckIndex]);
    std::lock_guard<std::mutex> lock(controlMutex_);
    publishLocked(deckIndex);
    return live_[deckIndex] != nullptr;
}

bool AudioEngine::appendTrackChunk(int32_t deckIndex, const float* pcmInterleaved, int32_t floatCount) {
    if (deckIndex < 0 || deckIndex >= kDeckCount || !pcmInterleaved || floatCount <= 0) return false;
    // loadMutex_ prevents cancel/begin from freeing tb while we memcpy outside controlMutex_.
    std::lock_guard<std::mutex> loadLock(loadMutex_[deckIndex]);
    TrackBuffer* tb = nullptr;
    size_t writeOffset = 0;
    {
        std::lock_guard<std::mutex> lock(controlMutex_);
        tb = pending_[deckIndex] ? pending_[deckIndex] : live_[deckIndex];
        if (tb != nullptr) {
            writeOffset = written_[deckIndex];
        } else {
            auto& buf = stagingSamples_[deckIndex];
            constexpr size_t kHardLimitSamples = 48000ULL * 60ULL * 12ULL * 2ULL; // 12 min @ 48kHz stereo
            if (buf.size() + static_cast<size_t>(floatCount) > kHardLimitSamples) {
                return false;
            }
            try {
                buf.insert(buf.end(), pcmInterleaved, pcmInterleaved + floatCount);
                return true;
            } catch (const std::bad_alloc&) {
                LOGE("appendTrackChunk OOM on deck %d at %zu floats", deckIndex, buf.size());
                return false;
            }
        }
    }
    // Progressive preallocated buffer: copy outside controlMutex_ and publish frames atomically.
    const size_t room = (writeOffset < tb->samples.size()) ? (tb->samples.size() - writeOffset) : 0;
    const size_t n = std::min(room, static_cast<size_t>(floatCount));
    if (n == 0) return false;
    std::memcpy(tb->samples.data() + writeOffset, pcmInterleaved, n * sizeof(float));
    const size_t nextWritten = writeOffset + n;
    {
        std::lock_guard<std::mutex> lock(controlMutex_);
        written_[deckIndex] = nextWritten;
    }
    tb->availableFrames.store(static_cast<int64_t>(nextWritten / 2), std::memory_order_release);
    return true;
}

bool AudioEngine::analyzeStagingTrack(
    int32_t deckIndex,
    float& outBpm,
    float& outBeatOffsetMs,
    int32_t& outKeyIndex,
    float& outConfidence,
    float& outEnergy,
    float& outIntroEndMs,
    float& outOutroStartMs
) {
    outBpm = 0.0f;
    outBeatOffsetMs = 0.0f;
    outKeyIndex = -1;
    outConfidence = 0.0f;
    outEnergy = -1.0f;
    outIntroEndMs = -1.0f;
    outOutroStartMs = -1.0f;
    if (deckIndex < 0 || deckIndex >= kDeckCount) return false;
    const TrackBuffer* retained = nullptr;
    const float* data = nullptr;
    int64_t frameCount = 0;
    int32_t rate = 48000;
    {
        std::lock_guard<std::mutex> lock(controlMutex_);
        const TrackBuffer* tb = pending_[deckIndex] ? pending_[deckIndex] : live_[deckIndex];
        if (tb == nullptr) {
            tb = decks_[deckIndex].activeBuffer();
        }
        if (tb != nullptr) {
            tb->analysisReaders.fetch_add(1, std::memory_order_acq_rel);
            retained = tb;
            data = tb->samples.data();
            frameCount = std::min<int64_t>(
                tb->frameCount.load(std::memory_order_acquire),
                tb->availableFrames.load(std::memory_order_acquire)
            );
            rate = tb->sampleRate;
        } else {
            data = stagingSamples_[deckIndex].data();
            frameCount = static_cast<int64_t>(stagingSamples_[deckIndex].size() / 2);
            rate = stagingSampleRates_[deckIndex];
        }
    }
    if (frameCount <= 0 || data == nullptr) {
        if (retained != nullptr) {
            retained->analysisReaders.fetch_sub(1, std::memory_order_acq_rel);
        }
        return false;
    }
    // Runs completely outside controlMutex_; retained->analysisReaders prevents premature deletion.
    const AnalysisResult res = analyzeTrackPcm(data, frameCount, rate);
    if (retained != nullptr) {
        retained->analysisReaders.fetch_sub(1, std::memory_order_acq_rel);
    }
    outBpm = res.bpm;
    outBeatOffsetMs = res.beatOffsetMs;
    outKeyIndex = res.keyIndex;
    outConfidence = res.confidence;
    outEnergy = res.energy;
    outIntroEndMs = res.introEndMs;
    outOutroStartMs = res.outroStartMs;
    return true;
}

int64_t AudioEngine::finishTrackLoad(int32_t deckIndex) {
    if (deckIndex < 0 || deckIndex >= kDeckCount) return 0;
    std::lock_guard<std::mutex> loadLock(loadMutex_[deckIndex]);
    std::lock_guard<std::mutex> lock(controlMutex_);
    if (pending_[deckIndex] != nullptr || live_[deckIndex] != nullptr) {
        TrackBuffer* tb = pending_[deckIndex] ? pending_[deckIndex] : live_[deckIndex];
        const int64_t actualFrames = std::min<int64_t>(
            static_cast<int64_t>(tb->samples.size() / 2),
            static_cast<int64_t>(written_[deckIndex] / 2)
        );
        tb->frameCount.store(actualFrames, std::memory_order_release);
        tb->availableFrames.store(actualFrames, std::memory_order_release);
        if (pending_[deckIndex] != nullptr) {
            publishLocked(deckIndex);
        } else {
            // Already playing live — update final duration/length atomically without interrupting playback.
            decks_[deckIndex].updateTotalFrames(actualFrames);
        }
        live_[deckIndex] = nullptr;
        return actualFrames;
    }
    auto& buf = stagingSamples_[deckIndex];
    const int64_t frameCount = static_cast<int64_t>(buf.size() / 2);
    if (frameCount <= 0) {
        std::vector<float>().swap(buf);
        return 0;
    }
    auto* newBuffer = new TrackBuffer();
    newBuffer->samples = std::move(buf);
    std::vector<float>().swap(buf);
    newBuffer->frameCount.store(frameCount, std::memory_order_release);
    newBuffer->availableFrames.store(frameCount, std::memory_order_release);
    newBuffer->sampleRate = stagingSampleRates_[deckIndex];

    reapRetiredBuffersLocked(/*forceAll=*/false);
    const TrackBuffer* oldBuffer = decks_[deckIndex].swapTrack(newBuffer);
    if (oldBuffer != nullptr) {
        const uint64_t epochAfterSwap = callbackEpoch_.load(std::memory_order_acquire);
        retiredBuffers_.push_back({oldBuffer, epochAfterSwap});
    }
    if (!streamRunning_.load(std::memory_order_acquire)) {
        reapRetiredBuffersLocked(/*forceAll=*/true);
    }
    return frameCount;
}

void AudioEngine::cancelTrackLoad(int32_t deckIndex) {
    if (deckIndex < 0 || deckIndex >= kDeckCount) return;
    std::lock_guard<std::mutex> loadLock(loadMutex_[deckIndex]);
    std::lock_guard<std::mutex> lock(controlMutex_);
    std::vector<float>().swap(stagingSamples_[deckIndex]);
    delete pending_[deckIndex];
    pending_[deckIndex] = nullptr;
    if (live_[deckIndex] != nullptr) {
        // Retire the incomplete live buffer safely so the deck isn't stranded on a 3s stub.
        const TrackBuffer* active = decks_[deckIndex].activeBuffer();
        if (active == live_[deckIndex]) {
            const TrackBuffer* oldBuffer = decks_[deckIndex].swapTrack(nullptr);
            if (oldBuffer != nullptr) {
                retiredBuffers_.push_back({oldBuffer, callbackEpoch_.load(std::memory_order_acquire)});
            }
            reapRetiredBuffersLocked(/*forceAll=*/!streamRunning_.load(std::memory_order_acquire));
        }
        live_[deckIndex] = nullptr;
    }
    written_[deckIndex] = 0;
}

void AudioEngine::unloadTrack(int32_t deckIndex) {
    if (deckIndex < 0 || deckIndex >= kDeckCount) {
        return;
    }
    std::lock_guard<std::mutex> lock(controlMutex_);
    live_[deckIndex] = nullptr;
    const TrackBuffer* oldBuffer = decks_[deckIndex].swapTrack(nullptr);
    if (oldBuffer != nullptr) {
        const uint64_t epochAfterSwap = callbackEpoch_.load(std::memory_order_acquire);
        retiredBuffers_.push_back({oldBuffer, epochAfterSwap});
    }
    reapRetiredBuffersLocked(/*forceAll=*/!streamRunning_.load(std::memory_order_acquire));
}

void AudioEngine::setPlaying(int32_t deckIndex, bool playing) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setPlaying(playing);
    }
}

void AudioEngine::cue(int32_t deckIndex) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].cue();
    }
}

void AudioEngine::seekFraction(int32_t deckIndex, float fraction) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].seekFraction(fraction);
    }
}

void AudioEngine::seekPositionMs(int32_t deckIndex, double positionMs) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].seekPositionMs(positionMs);
    }
}

void AudioEngine::nudgeMs(int32_t deckIndex, double deltaMs) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].nudgeMs(deltaMs);
    }
}

void AudioEngine::setGain(int32_t deckIndex, float gain) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setGain(gain);
    }
}

void AudioEngine::setVolume(int32_t deckIndex, float volume) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setVolume(volume);
    }
}

void AudioEngine::setPitch(int32_t deckIndex, float rate) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setPitch(rate);
    }
}

void AudioEngine::setEq(int32_t deckIndex, float lowDb, float midDb, float highDb) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setEq(lowDb, midDb, highDb);
    }
}

void AudioEngine::setEq10Band(int32_t deckIndex, int32_t bandIndex, float gainDb) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setEq10Band(bandIndex, gainDb);
    }
}

void AudioEngine::setEq10Enabled(int32_t deckIndex, bool enabled) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setEq10Enabled(enabled);
    }
}

void AudioEngine::setFilter(int32_t deckIndex, float amount) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setFilter(amount);
    }
}

void AudioEngine::setStems(int32_t deckIndex, bool vocals, bool drums, bool bass, bool melody) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setStems(vocals, drums, bass, melody);
    }
}

void AudioEngine::setLoopRangeMs(int32_t deckIndex, double startMs, double endMs, bool enabled) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setLoopRangeMs(startMs, endMs, enabled);
    }
}

void AudioEngine::clearLoop(int32_t deckIndex) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].clearLoop();
    }
}

void AudioEngine::setFxEcho(int32_t deckIndex, bool active) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setFxEcho(active);
}

void AudioEngine::setFxReverb(int32_t deckIndex, bool active) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setFxReverb(active);
}

void AudioEngine::setFxFlanger(int32_t deckIndex, bool active) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setFxFlanger(active);
}

void AudioEngine::setFxTapeStop(int32_t deckIndex, bool active) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setFxTapeStop(active);
}

void AudioEngine::setFxWetDry(int32_t deckIndex, float wetDry) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setFxWetDry(wetDry);
}

void AudioEngine::setFxParam(int32_t deckIndex, float param) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setFxParam(param);
}

void AudioEngine::setFxBeatDivision(int32_t deckIndex, int32_t divIndex) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setFxBeatDivision(divIndex);
}

void AudioEngine::setFxBpm(int32_t deckIndex, float bpm) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setFxBpm(bpm);
}

void AudioEngine::setSlipEnabled(int32_t deckIndex, bool enabled) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setSlipEnabled(enabled);
}

void AudioEngine::setSlipScratching(int32_t deckIndex, bool active) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setSlipScratching(active);
}

void AudioEngine::setSlipHotCueHeld(int32_t deckIndex, bool held, double targetMs) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setSlipHotCueHeld(held, targetMs);
}

void AudioEngine::setScratchActive(int32_t deckIndex, bool active, int64_t eventUptimeNs) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setScratchActive(active, eventUptimeNs);
}

void AudioEngine::setScratchVelocity(int32_t deckIndex, float rate, int64_t eventUptimeNs) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setScratchVelocity(rate, eventUptimeNs);
}

void AudioEngine::setOuterRingNudge(int32_t deckIndex, float rateDelta) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setOuterRingNudge(rateDelta);
}

void AudioEngine::triggerBackspin(int32_t deckIndex) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].triggerBackspin();
}

void AudioEngine::triggerBrake(int32_t deckIndex) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].triggerBrake();
}

void AudioEngine::setScratchPattern(int32_t deckIndex, int32_t mode, float bpm) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) decks_[deckIndex].setScratchPattern(mode, bpm);
}

void AudioEngine::loadSample(
    int32_t padIndex,
    std::vector<float>&& pcmStereo,
    int64_t frameCount,
    int32_t sampleRate
) {
    if (padIndex < 0 || padIndex >= SamplePlayer::kPadCount || frameCount <= 0) return;

    auto* newBuffer = new TrackBuffer();
    newBuffer->samples = std::move(pcmStereo);
    newBuffer->frameCount.store(frameCount, std::memory_order_release);
    newBuffer->availableFrames.store(frameCount, std::memory_order_release);
    newBuffer->sampleRate = std::max(8000, sampleRate);

    std::lock_guard<std::mutex> lock(controlMutex_);
    reapRetiredBuffersLocked(/*forceAll=*/false);

    const TrackBuffer* oldBuffer = samplePlayer_.swapSample(padIndex, newBuffer);
    if (oldBuffer != nullptr) {
        const uint64_t epochAfterSwap = callbackEpoch_.load(std::memory_order_acquire);
        retiredBuffers_.push_back({oldBuffer, epochAfterSwap});
    }
    if (!streamRunning_.load(std::memory_order_acquire)) {
        reapRetiredBuffersLocked(/*forceAll=*/true);
    }
}

void AudioEngine::triggerSamplePad(int32_t padIndex) noexcept {
    samplePlayer_.triggerPad(padIndex);
}

void AudioEngine::setSamplerVolume(float volume) noexcept {
    samplePlayer_.setVolume(volume);
}

uint32_t AudioEngine::getActiveSamplerMask() const noexcept {
    return samplePlayer_.getActivePadMask();
}

void AudioEngine::setKeyLock(int32_t deckIndex, bool enabled) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setKeyLock(enabled);
    }
}

bool AudioEngine::isKeyLockAvailable() const noexcept {
    return decks_[0].isKeyLockAvailable();
}

void AudioEngine::setCrossfader(float value) noexcept {
    crossfader_.store(std::clamp(value, -1.0f, 1.0f), std::memory_order_relaxed);
}

void AudioEngine::setMasterVolume(float volume) noexcept {
    masterVolume_.store(std::clamp(volume, 0.0f, 1.5f), std::memory_order_relaxed);
}

void AudioEngine::setRecording(bool recording) noexcept {
    if (recording) {
        recReadIdx_.store(0, std::memory_order_relaxed);
        recWriteIdx_.store(0, std::memory_order_release);
        recFramesWritten_.store(0, std::memory_order_relaxed);
        recPeakLinear_.store(0.0f, std::memory_order_relaxed);
        recClipWarning_.store(false, std::memory_order_relaxed);
    }
    isRecording_.store(recording, std::memory_order_release);
}

int32_t AudioEngine::readRecordedSamples(float* outInterleaved, int32_t maxSamples) noexcept {
    if (!outInterleaved || maxSamples <= 0) return 0;
    const uint32_t r = recReadIdx_.load(std::memory_order_relaxed);
    const uint32_t w = recWriteIdx_.load(std::memory_order_acquire);
    const uint32_t available = w - r;
    const uint32_t toRead = std::min(available, static_cast<uint32_t>(maxSamples));
    for (uint32_t i = 0; i < toRead; ++i) {
        outInterleaved[i] = recRingBuffer_[(r + i) & (kRecRingSize - 1)];
    }
    recReadIdx_.store(r + toRead, std::memory_order_release);
    return static_cast<int32_t>(toRead);
}

void AudioEngine::getRecordingTelemetry(
    float& outElapsedSec,
    float& outPeakDb,
    bool& outClipped
) const noexcept {
    const int32_t sr = std::max(8000, engineSampleRate_.load(std::memory_order_acquire));
    const uint64_t frames = recFramesWritten_.load(std::memory_order_relaxed);
    outElapsedSec = static_cast<float>(static_cast<double>(frames) / static_cast<double>(sr));

    const float lin = recPeakLinear_.exchange(0.0f, std::memory_order_relaxed);
    outPeakDb = (lin > 1e-5f) ? (20.0f * std::log10(lin)) : -96.0f;
    outClipped = recClipWarning_.exchange(false, std::memory_order_relaxed);
}

DeckTelemetry AudioEngine::getDeckTelemetry(int32_t deckIndex) const noexcept {
    if (deckIndex < 0 || deckIndex >= kDeckCount) {
        return {};
    }
    return decks_[deckIndex].getTelemetryAndDecayPeaks();
}

void AudioEngine::getMasterPeaks(float& outL, float& outR) const noexcept {
    outL = std::clamp(masterPeakL_.exchange(0.0f, std::memory_order_relaxed), 0.0f, 1.25f);
    outR = std::clamp(masterPeakR_.exchange(0.0f, std::memory_order_relaxed), 0.0f, 1.25f);
}

void AudioEngine::getMasterMeters(
    float& outPeakL,
    float& outPeakR,
    float& outRmsL,
    float& outRmsR
) const noexcept {
    outPeakL = std::clamp(masterPeakL_.exchange(0.0f, std::memory_order_relaxed), 0.0f, 1.25f);
    outPeakR = std::clamp(masterPeakR_.exchange(0.0f, std::memory_order_relaxed), 0.0f, 1.25f);
    outRmsL = std::clamp(masterRmsL_.exchange(0.0f, std::memory_order_relaxed), 0.0f, 1.25f);
    outRmsR = std::clamp(masterRmsR_.exchange(0.0f, std::memory_order_relaxed), 0.0f, 1.25f);
}

void AudioEngine::getMasterEnergyBands(
    float& outBassRms,
    float& outMidRms,
    float& outHighRms,
    float& outPeakL,
    float& outPeakR
) const noexcept {
    outBassRms = std::clamp(bassRms_.load(std::memory_order_relaxed), 0.0f, 1.25f);
    outMidRms = std::clamp(midRms_.load(std::memory_order_relaxed), 0.0f, 1.25f);
    outHighRms = std::clamp(highRms_.load(std::memory_order_relaxed), 0.0f, 1.25f);
    outPeakL = std::clamp(masterPeakL_.load(std::memory_order_relaxed), 0.0f, 1.25f);
    outPeakR = std::clamp(masterPeakR_.load(std::memory_order_relaxed), 0.0f, 1.25f);
}

void AudioEngine::setSplitCueMode(bool enabled) noexcept {
    splitCueMode_.store(enabled, std::memory_order_relaxed);
}

void AudioEngine::setHeadphoneCue(int32_t deckIndex, bool enabled) noexcept {
    if (deckIndex >= 0 && deckIndex < kDeckCount) {
        decks_[deckIndex].setHeadphoneCue(enabled);
    }
}

void AudioEngine::setCueMasterMix(float mix) noexcept {
    cueMasterMix_.store(std::clamp(mix, 0.0f, 1.0f), std::memory_order_relaxed);
}

EngineInfo AudioEngine::getEngineInfo() const noexcept {
    std::lock_guard<std::mutex> lock(controlMutex_);
    EngineInfo info;
    if (!stream_) {
        info.sampleRate = engineSampleRate_.load(std::memory_order_acquire);
        return info;
    }
    info.sampleRate = stream_->getSampleRate();
    info.framesPerBurst = stream_->getFramesPerBurst();
    info.bufferSizeFrames = stream_->getBufferSizeInFrames();
    info.isLowLatency = (stream_->getPerformanceMode() == oboe::PerformanceMode::LowLatency) ? 1 : 0;
    info.isAAudio = (stream_->getAudioApi() == oboe::AudioApi::AAudio) ? 1 : 0;
    info.isExclusive = (stream_->getSharingMode() == oboe::SharingMode::Exclusive) ? 1 : 0;
    return info;
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
    oboe::AudioStream* oboeStream,
    void* audioData,
    int32_t numFrames
) {
    // STRICT REAL-TIME SECTION: ZERO locks, ZERO heap allocations, ZERO syscalls.
    inCallback_.store(true, std::memory_order_release);

    auto* out = static_cast<float*>(audioData);
    const int32_t sr = oboeStream->getSampleRate();

    // Equal-power crossfader law: cos^2 + sin^2 = 1.0 across the full travel.
    const float xf = crossfader_.load(std::memory_order_relaxed);
    const float t = (xf + 1.0f) * 0.5f;
    const float gainA = std::cos(t * kHalfPi);
    const float gainB = std::sin(t * kHalfPi);
    const float targetMaster = masterVolume_.load(std::memory_order_relaxed);

    float blockPeakL = 0.0f;
    float blockPeakR = 0.0f;
    float blockSumSqL = 0.0f;
    float blockSumSqR = 0.0f;
    float blockBassSq = 0.0f;
    float blockMidSq = 0.0f;
    float blockHighSq = 0.0f;
    constexpr float kSmoothCoeff = 0.0045f;
    const bool recording = isRecording_.load(std::memory_order_acquire);
    const bool splitCue = splitCueMode_.load(std::memory_order_relaxed);
    const float cueBlend = cueMasterMix_.load(std::memory_order_relaxed);
    const float lpAlpha = std::clamp(6.2831853f * 180.0f / static_cast<float>(std::max(8000, sr)), 0.005f, 0.2f);
    uint32_t wIdx = recWriteIdx_.load(std::memory_order_relaxed);
    const uint32_t rIdx = recReadIdx_.load(std::memory_order_acquire);

    int32_t offset = 0;
    while (offset < numFrames) {
        const int32_t chunk = std::min(numFrames - offset, kMaxBlockFrames);

        std::memset(mixL_.data(), 0, static_cast<size_t>(chunk) * sizeof(float));
        std::memset(mixR_.data(), 0, static_cast<size_t>(chunk) * sizeof(float));
        if (splitCue) {
            std::memset(cueL_.data(), 0, static_cast<size_t>(chunk) * sizeof(float));
            std::memset(cueR_.data(), 0, static_cast<size_t>(chunk) * sizeof(float));
        }

        float* cL = splitCue ? cueL_.data() : nullptr;
        float* cR = splitCue ? cueR_.data() : nullptr;
        decks_[0].processAdd(mixL_.data(), mixR_.data(), cL, cR, chunk, sr, gainA);
        decks_[1].processAdd(mixL_.data(), mixR_.data(), cL, cR, chunk, sr, gainB);
        // Route polyphonic one-shot sampler directly into post-crossfader master mix (recorded by Phase 4A).
        samplePlayer_.processAdd(mixL_.data(), mixR_.data(), chunk, sr);

        for (int32_t i = 0; i < chunk; ++i) {
            smoothedMasterVol_ += (targetMaster - smoothedMasterVol_) * kSmoothCoeff;

            const float masterL = softClip(mixL_[i] * smoothedMasterVol_);
            const float masterR = softClip(mixR_[i] * smoothedMasterVol_);

            float outL = masterL;
            float outR = masterR;
            if (splitCue) {
                const float masterMono = (masterL + masterR) * 0.5f;
                const float cueMono = (cueL_[i] + cueR_[i]) * 0.5f * smoothedMasterVol_;
                outL = masterMono;
                outR = softClip(cueMono * (1.0f - cueBlend) + masterMono * cueBlend);
            }

            const int32_t outIdx = (offset + i) * 2;
            out[outIdx] = outL;
            out[outIdx + 1] = outR;

            if (recording) {
                const uint32_t space = kRecRingSize - (wIdx - rIdx);
                if (space >= 2) {
                    // Always record true stereo master mix even if split-cue headphone monitor is active.
                    recRingBuffer_[wIdx & (kRecRingSize - 1)] = masterL;
                    recRingBuffer_[(wIdx + 1) & (kRecRingSize - 1)] = masterR;
                    wIdx += 2;
                }
            }

            const float mono = (masterL + masterR) * 0.5f;
            energyLpState_ += lpAlpha * (mono - energyLpState_);
            const float hpOut = 0.85f * (energyHpState_ + mono - energyHpPrevIn_);
            energyHpPrevIn_ = mono;
            energyHpState_ = hpOut;
            const float midVal = mono - energyLpState_ - hpOut * 0.45f;
            blockBassSq += energyLpState_ * energyLpState_;
            blockMidSq += midVal * midVal;
            blockHighSq += hpOut * hpOut;

            const float absL = std::fabs(masterL);
            const float absR = std::fabs(masterR);
            if (absL > blockPeakL) blockPeakL = absL;
            if (absR > blockPeakR) blockPeakR = absR;
            blockSumSqL += masterL * masterL;
            blockSumSqR += masterR * masterR;
        }

        offset += chunk;
    }

    if (numFrames > 0) {
        const float invN = 1.0f / static_cast<float>(numFrames);
        bassRms_.store(std::sqrt(blockBassSq * invN), std::memory_order_relaxed);
        midRms_.store(std::sqrt(blockMidSq * invN), std::memory_order_relaxed);
        highRms_.store(std::sqrt(blockHighSq * invN), std::memory_order_relaxed);
    }

    if (recording) {
        recWriteIdx_.store(wIdx, std::memory_order_release);
        recFramesWritten_.fetch_add(static_cast<uint64_t>(numFrames), std::memory_order_relaxed);
        const float recBlockPeak = std::max(blockPeakL, blockPeakR);
        float prevRecPeak = recPeakLinear_.load(std::memory_order_relaxed);
        while (recBlockPeak > prevRecPeak &&
               !recPeakLinear_.compare_exchange_weak(prevRecPeak, recBlockPeak, std::memory_order_relaxed)) {}
        if (recBlockPeak >= 0.985f) {
            recClipWarning_.store(true, std::memory_order_relaxed);
        }
    }

    float prevL = masterPeakL_.load(std::memory_order_relaxed);
    while (blockPeakL > prevL &&
           !masterPeakL_.compare_exchange_weak(prevL, blockPeakL, std::memory_order_relaxed)) {}

    float prevR = masterPeakR_.load(std::memory_order_relaxed);
    while (blockPeakR > prevR &&
           !masterPeakR_.compare_exchange_weak(prevR, blockPeakR, std::memory_order_relaxed)) {}

    if (numFrames > 0) {
        const float invN = 1.0f / static_cast<float>(numFrames);
        masterRmsL_.store(std::sqrt(blockSumSqL * invN), std::memory_order_relaxed);
        masterRmsR_.store(std::sqrt(blockSumSqR * invN), std::memory_order_relaxed);
    }

    inCallback_.store(false, std::memory_order_release);
    callbackEpoch_.fetch_add(1, std::memory_order_release);

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* /*oboeStream*/, oboe::Result error) {
    LOGI("Oboe stream closed (%s), attempting restart...", oboe::convertToText(error));
    streamRunning_.store(false, std::memory_order_release);
    if (shuttingDown_.load(std::memory_order_acquire)) {
        return;
    }
    if (error == oboe::Result::ErrorDisconnected || error == oboe::Result::ErrorInternal) {
        std::this_thread::sleep_for(std::chrono::milliseconds(50));
        if (!shuttingDown_.load(std::memory_order_acquire)) {
            start();
        }
    }
}

} // namespace decklab
