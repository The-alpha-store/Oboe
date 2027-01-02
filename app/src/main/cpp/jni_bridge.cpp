#include <jni.h>

#include <cstdint>
#include <vector>

#include "AudioEngine.h"
#include "TrackAnalyzer.h"

namespace {
inline decklab::AudioEngine* fromHandle(jlong handle) noexcept {
    return reinterpret_cast<decklab::AudioEngine*>(handle);
}
} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_audio_NativeAudioEngine_nativeCreate(JNIEnv* /*env*/, jobject /*thiz*/) {
    auto* engine = new decklab::AudioEngine();
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeDestroy(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    delete fromHandle(handle);
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_NativeAudioEngine_nativeStart(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* engine = fromHandle(handle);
    if (!engine) return JNI_FALSE;
    return engine->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeStop(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* engine = fromHandle(handle);
    if (engine) engine->stop();
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeLoadTrack(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jfloatArray pcmStereoArray,
    jlong frameCount,
    jint sampleRate
) {
    auto* engine = fromHandle(handle);
    if (!engine || !pcmStereoArray || frameCount <= 0) return;

    const jsize expectedLen = env->GetArrayLength(pcmStereoArray);
    const jsize requiredLen = static_cast<jsize>(frameCount * 2);
    if (expectedLen < requiredLen) return;

    std::vector<float> samples(static_cast<size_t>(requiredLen));
    env->GetFloatArrayRegion(pcmStereoArray, 0, requiredLen, samples.data());

    engine->loadTrack(deckIndex, std::move(samples), frameCount, sampleRate);
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_NativeAudioEngine_nativeBeginTrackLoad(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jint sampleRate,
    jlong estimatedFrames
) {
    auto* engine = fromHandle(handle);
    if (!engine) return JNI_FALSE;
    return engine->beginTrackLoad(deckIndex, sampleRate, estimatedFrames) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_NativeAudioEngine_nativeAppendTrackChunk(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jfloatArray chunkArray,
    jint floatCount
) {
    auto* engine = fromHandle(handle);
    if (!engine || !chunkArray || floatCount <= 0) return JNI_FALSE;
    const jsize arrLen = env->GetArrayLength(chunkArray);
    const jint safeCount = (floatCount < arrLen) ? floatCount : arrLen;
    jfloat* ptr = env->GetFloatArrayElements(chunkArray, nullptr);
    if (!ptr) return JNI_FALSE;
    const bool ok = engine->appendTrackChunk(deckIndex, ptr, safeCount);
    env->ReleaseFloatArrayElements(chunkArray, ptr, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeAnalyzeStagingTrack(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jfloatArray outArray
) {
    auto* engine = fromHandle(handle);
    if (!engine || !outArray) return;
    const jsize outLen = env->GetArrayLength(outArray);
    if (outLen < 4) return;
    float bpm = 0.0f;
    float beatOffsetMs = 0.0f;
    int32_t keyIndex = -1;
    float confidence = 0.0f;
    float energy = -1.0f;
    float introEndMs = -1.0f;
    float outroStartMs = -1.0f;
    if (engine->analyzeStagingTrack(deckIndex, bpm, beatOffsetMs, keyIndex, confidence, energy, introEndMs, outroStartMs)) {
        jfloat data[7] = {
            bpm, beatOffsetMs, static_cast<jfloat>(keyIndex), confidence,
            energy, introEndMs, outroStartMs
        };
        env->SetFloatArrayRegion(outArray, 0, outLen >= 7 ? 7 : 4, data);
    }
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_NativeAudioEngine_nativePublishTrackLoad(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex) {
    auto* engine = fromHandle(handle);
    return (engine && engine->publishTrackLoad(deckIndex)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetFxExtra(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jint kind, jboolean on) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setFxExtra(deckIndex, kind, on == JNI_TRUE);
}

JNIEXPORT jlong JNICALL
Java_com_example_audio_NativeAudioEngine_nativeFinishTrackLoad(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex
) {
    auto* engine = fromHandle(handle);
    if (!engine) return 0;
    return static_cast<jlong>(engine->finishTrackLoad(deckIndex));
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeCancelTrackLoad(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->cancelTrackLoad(deckIndex);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeUnloadTrack(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->unloadTrack(deckIndex);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetPlaying(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jboolean playing
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setPlaying(deckIndex, playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeCue(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->cue(deckIndex);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSeekFraction(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jfloat fraction
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->seekFraction(deckIndex, fraction);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetVolume(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jfloat volume
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setVolume(deckIndex, volume);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetPitch(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jfloat rate
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setPitch(deckIndex, rate);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetEq(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jfloat lowDb,
    jfloat midDb,
    jfloat highDb
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setEq(deckIndex, lowDb, midDb, highDb);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetEq10Band(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jint bandIndex,
    jfloat gainDb
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setEq10Band(deckIndex, bandIndex, gainDb);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetEq10Enabled(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jboolean enabled
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setEq10Enabled(deckIndex, enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetFilter(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jfloat amount
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setFilter(deckIndex, amount);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetCrossfader(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jfloat value
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setCrossfader(value);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetMasterVolume(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jfloat volume
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setMasterVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeGetDeckTelemetry(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jfloatArray outArray
) {
    auto* engine = fromHandle(handle);
    const jsize arrLen = env->GetArrayLength(outArray);
    if (!engine || !outArray || arrLen < 10) return;

    const decklab::DeckTelemetry t = engine->getDeckTelemetry(deckIndex);
    jfloat data[14] = {
        t.progressFraction,
        t.positionSeconds,
        t.durationSeconds,
        t.isPlaying,
        t.peakL,
        t.peakR,
        t.rmsL,
        t.rmsR,
        t.ghostProgressFraction,
        t.slipDiverged,
        t.platterAngleDeg,
        t.touchToSoundMs,
        t.scratchActionMode,
        t.scratchHeldSilent
    };
    env->SetFloatArrayRegion(outArray, 0, arrLen >= 14 ? 14 : 10, data);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeGetMasterPeaks(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jfloatArray outArray
) {
    auto* engine = fromHandle(handle);
    if (!engine || !outArray || env->GetArrayLength(outArray) < 2) return;

    float peakL = 0.0f;
    float peakR = 0.0f;
    engine->getMasterPeaks(peakL, peakR);
    jfloat data[2] = {peakL, peakR};
    env->SetFloatArrayRegion(outArray, 0, 2, data);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeGetMasterMeters(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jfloatArray outArray
) {
    auto* engine = fromHandle(handle);
    if (!engine || !outArray || env->GetArrayLength(outArray) < 4) return;

    float peakL = 0.0f;
    float peakR = 0.0f;
    float rmsL = 0.0f;
    float rmsR = 0.0f;
    engine->getMasterMeters(peakL, peakR, rmsL, rmsR);
    jfloat data[4] = {peakL, peakR, rmsL, rmsR};
    env->SetFloatArrayRegion(outArray, 0, 4, data);
}

JNIEXPORT jintArray JNICALL
Java_com_example_audio_NativeAudioEngine_nativeGetEngineInfo(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle
) {
    auto* engine = fromHandle(handle);
    jintArray result = env->NewIntArray(6);
    if (!result) return nullptr;

    jint data[6] = {48000, 0, 0, 0, 0, 0};
    if (engine) {
        const decklab::EngineInfo info = engine->getEngineInfo();
        data[0] = info.sampleRate;
        data[1] = info.framesPerBurst;
        data[2] = info.bufferSizeFrames;
        data[3] = info.isLowLatency;
        data[4] = info.isAAudio;
        data[5] = info.isExclusive;
    }
    env->SetIntArrayRegion(result, 0, 6, data);
    return result;
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSeekPositionMs(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jdouble positionMs
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->seekPositionMs(deckIndex, positionMs);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetLoopRangeMs(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jdouble startMs,
    jdouble endMs,
    jboolean enabled
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setLoopRangeMs(deckIndex, startMs, endMs, enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeClearLoop(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->clearLoop(deckIndex);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetKeyLock(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jboolean enabled
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setKeyLock(deckIndex, enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_NativeAudioEngine_nativeIsKeyLockAvailable(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle
) {
    auto* engine = fromHandle(handle);
    if (!engine) return JNI_FALSE;
    return engine->isKeyLockAvailable() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeAnalyzeTrack(
    JNIEnv* env,
    jobject /*thiz*/,
    jfloatArray pcmStereoArray,
    jlong frameCount,
    jint sampleRate,
    jfloatArray outArray
) {
    const jsize outLen = outArray ? env->GetArrayLength(outArray) : 0;
    if (!pcmStereoArray || !outArray || frameCount <= 0 || outLen < 4) {
        return;
    }
    const jsize requiredSamples = static_cast<jsize>(frameCount * 2);
    if (env->GetArrayLength(pcmStereoArray) < requiredSamples) {
        return;
    }

    jfloat* pcmPtr = env->GetFloatArrayElements(pcmStereoArray, nullptr);
    if (!pcmPtr) {
        return;
    }
    const decklab::AnalysisResult res =
        decklab::analyzeTrackPcm(pcmPtr, frameCount, sampleRate);
    env->ReleaseFloatArrayElements(pcmStereoArray, pcmPtr, JNI_ABORT);

    jfloat data[7] = {
        res.bpm,
        res.beatOffsetMs,
        static_cast<jfloat>(res.keyIndex),
        res.confidence,
        res.energy,
        res.introEndMs,
        res.outroStartMs
    };
    env->SetFloatArrayRegion(outArray, 0, outLen >= 7 ? 7 : 4, data);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeNudgeMs(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jdouble deltaMs
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->nudgeMs(deckIndex, deltaMs);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetGain(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jfloat gain
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setGain(deckIndex, gain);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetStems(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint deckIndex,
    jboolean vocals,
    jboolean drums,
    jboolean bass,
    jboolean melody
) {
    auto* engine = fromHandle(handle);
    if (engine) {
        engine->setStems(
            deckIndex,
            vocals == JNI_TRUE,
            drums == JNI_TRUE,
            bass == JNI_TRUE,
            melody == JNI_TRUE
        );
    }
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetRecording(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jboolean recording
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setRecording(recording == JNI_TRUE);
}

JNIEXPORT jint JNICALL
Java_com_example_audio_NativeAudioEngine_nativeReadRecordedSamples(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jfloatArray outArray
) {
    auto* engine = fromHandle(handle);
    if (!engine || !outArray) return 0;
    const jsize maxSamples = env->GetArrayLength(outArray);
    if (maxSamples <= 0) return 0;

    jfloat* ptr = env->GetFloatArrayElements(outArray, nullptr);
    if (!ptr) return 0;
    const jint readCount = engine->readRecordedSamples(ptr, maxSamples);
    env->ReleaseFloatArrayElements(outArray, ptr, 0);
    return readCount;
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeGetRecordingTelemetry(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jfloatArray outArray
) {
    auto* engine = fromHandle(handle);
    if (!engine || !outArray || env->GetArrayLength(outArray) < 3) return;

    float elapsedSec = 0.0f;
    float peakDb = -96.0f;
    bool clipped = false;
    engine->getRecordingTelemetry(elapsedSec, peakDb, clipped);
    jfloat data[3] = {elapsedSec, peakDb, clipped ? 1.0f : 0.0f};
    env->SetFloatArrayRegion(outArray, 0, 3, data);
}

// ---- Phase 4B: Per-Deck FX Chain ----

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetFxEcho(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jboolean active
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setFxEcho(deckIndex, active == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetFxReverb(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jboolean active
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setFxReverb(deckIndex, active == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetFxFlanger(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jboolean active
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setFxFlanger(deckIndex, active == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetFxTapeStop(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jboolean active
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setFxTapeStop(deckIndex, active == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetFxWetDry(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jfloat wetDry
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setFxWetDry(deckIndex, wetDry);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetFxParam(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jfloat param
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setFxParam(deckIndex, param);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetFxBeatDivision(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jint divIndex
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setFxBeatDivision(deckIndex, divIndex);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetFxBpm(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jfloat bpm
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setFxBpm(deckIndex, bpm);
}

// ---- Phase 4B: True Slip Mode ----

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetSlipEnabled(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jboolean enabled
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setSlipEnabled(deckIndex, enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetSlipScratching(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jboolean active
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setSlipScratching(deckIndex, active == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetSlipHotCueHeld(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jboolean held, jdouble targetMs
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setSlipHotCueHeld(deckIndex, held == JNI_TRUE, targetMs);
}

// ---- Stage 3: Vinyl Scratch Engine ----

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetScratchActive(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jboolean active, jlong eventUptimeNs
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setScratchActive(deckIndex, active == JNI_TRUE, static_cast<int64_t>(eventUptimeNs));
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetScratchVelocity(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jfloat rate, jlong eventUptimeNs
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setScratchVelocity(deckIndex, rate, static_cast<int64_t>(eventUptimeNs));
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetOuterRingNudge(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jfloat rateDelta
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setOuterRingNudge(deckIndex, rateDelta);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeTriggerBackspin(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->triggerBackspin(deckIndex);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeTriggerBrake(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->triggerBrake(deckIndex);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetScratchPattern(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jint mode, jfloat bpm
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setScratchPattern(deckIndex, mode, bpm);
}

// ---- Phase 4B: One-Shot Polyphonic Sampler ----

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeLoadSample(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jint padIndex,
    jfloatArray pcmStereoArray,
    jlong frameCount,
    jint sampleRate
) {
    auto* engine = fromHandle(handle);
    if (!engine || !pcmStereoArray || frameCount <= 0) return;

    const jsize expectedLen = env->GetArrayLength(pcmStereoArray);
    const jsize requiredLen = static_cast<jsize>(frameCount * 2);
    if (expectedLen < requiredLen) return;

    std::vector<float> samples(static_cast<size_t>(requiredLen));
    env->GetFloatArrayRegion(pcmStereoArray, 0, requiredLen, samples.data());
    engine->loadSample(padIndex, std::move(samples), frameCount, sampleRate);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeTriggerSamplePad(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint padIndex
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->triggerSamplePad(padIndex);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetSamplerVolume(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jfloat volume
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setSamplerVolume(volume);
}

JNIEXPORT jint JNICALL
Java_com_example_audio_NativeAudioEngine_nativeGetActiveSamplerMask(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle
) {
    auto* engine = fromHandle(handle);
    return engine ? static_cast<jint>(engine->getActiveSamplerMask()) : 0;
}

// ---- Phase 5: Energy Bands & Split-Audio Pre-Cueing ----

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeGetMasterEnergyBands(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jfloatArray outArray
) {
    auto* engine = fromHandle(handle);
    if (!engine || !outArray || env->GetArrayLength(outArray) < 5) return;
    float bass = 0.0f, mid = 0.0f, high = 0.0f, pL = 0.0f, pR = 0.0f;
    engine->getMasterEnergyBands(bass, mid, high, pL, pR);
    jfloat data[5] = {bass, mid, high, pL, pR};
    env->SetFloatArrayRegion(outArray, 0, 5, data);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetSplitCueMode(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jboolean enabled
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setSplitCueMode(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetHeadphoneCue(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint deckIndex, jboolean enabled
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setHeadphoneCue(deckIndex, enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_audio_NativeAudioEngine_nativeSetCueMasterMix(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jfloat mix
) {
    auto* engine = fromHandle(handle);
    if (engine) engine->setCueMasterMix(mix);
}

} // extern "C"
