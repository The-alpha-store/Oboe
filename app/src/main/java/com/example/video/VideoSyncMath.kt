package com.example.video

import kotlin.math.abs

/**
 * Action decided by [VideoSyncMath.evaluateSyncAction] to keep muted deck video in step
 * with the C++ Oboe audio deck (sole master clock).
 */
sealed class VideoSyncAction {
  data object None : VideoSyncAction()
  data object Play : VideoSyncAction()
  data object Pause : VideoSyncAction()
  data class SetRate(val rate: Float) : VideoSyncAction()
  data class Seek(val targetMs: Long, val precise: Boolean, val reason: String) : VideoSyncAction()
}

/**
 * Pure-Kotlin video-to-audio synchronization rules (zero Android dependencies for JVM testing).
 *
 * Targets <= 50 ms sync drift by correcting once drift exceeds [SYNC_DRIFT_THRESHOLD_MS] (40 ms),
 * while enforcing a cooldown during active playback so slow decoders drop frames instead of
 * stalling or starving the audio engine.
 */
object VideoSyncMath {
  const val SYNC_DRIFT_THRESHOLD_MS = 40L
  const val LARGE_JUMP_SEEK_MS = 280L
  const val SEEK_COOLDOWN_PLAYING_MS = 220L
  const val RATE_EPSILON = 0.01f
  const val MIN_RATE = 0.5f
  const val MAX_RATE = 2.0f

  /**
   * Computes the target video position corresponding to [audioPosMs], respecting active loop
   * bounds and clamping to [videoDurationMs] when known.
   */
  fun computeEffectiveTargetMs(
    audioPosMs: Long,
    videoDurationMs: Long,
    isLoopActive: Boolean,
    loopInMs: Long?,
    loopOutMs: Long?,
  ): Long {
    var target = audioPosMs.coerceAtLeast(0L)
    if (isLoopActive && loopInMs != null && loopOutMs != null && loopOutMs > loopInMs) {
      target = target.coerceIn(loopInMs.coerceAtLeast(0L), loopOutMs)
    }
    if (videoDurationMs > 0L) {
      target = target.coerceIn(0L, videoDurationMs)
    }
    return target
  }

  /**
   * Determines the highest-priority sync action required for the muted video player so it tracks
   * the C++ audio deck master clock across play, pause, cue, seek, loop, and tempo changes.
   */
  fun evaluateSyncAction(
    audioPosMs: Long,
    videoPosMs: Long,
    videoDurationMs: Long,
    audioPlaying: Boolean,
    videoPlaying: Boolean,
    audioRate: Float,
    lastAppliedRate: Float,
    isLoopActive: Boolean,
    loopInMs: Long?,
    loopOutMs: Long?,
    lastSeekElapsedMs: Long,
    nowElapsedMs: Long,
  ): VideoSyncAction {
    val targetMs = computeEffectiveTargetMs(audioPosMs, videoDurationMs, isLoopActive, loopInMs, loopOutMs)
    val clampedRate = audioRate.coerceIn(MIN_RATE, MAX_RATE)
    val driftMs = abs(videoPosMs - targetMs)

    // 1. Play/pause parity takes immediate priority.
    if (audioPlaying && !videoPlaying) {
      return if (driftMs > SYNC_DRIFT_THRESHOLD_MS) {
        VideoSyncAction.Seek(targetMs = targetMs, precise = false, reason = "pre_play_align")
      } else {
        VideoSyncAction.Play
      }
    }
    if (!audioPlaying && videoPlaying) {
      return VideoSyncAction.Pause
    }

    // 2. When paused (e.g. CUE or scrubbing), snap accurately once drift exceeds threshold.
    if (!audioPlaying) {
      return if (driftMs > SYNC_DRIFT_THRESHOLD_MS) {
        val elapsedSinceSeek = (nowElapsedMs - lastSeekElapsedMs).coerceAtLeast(0L)
        if (elapsedSinceSeek >= 80L) {
          VideoSyncAction.Seek(targetMs = targetMs, precise = true, reason = "paused_snap")
        } else {
          VideoSyncAction.None
        }
      } else {
        VideoSyncAction.None
      }
    }

    // 3. Keep playback speed matched to deck pitch/tempo fader + pitch bend.
    if (abs(clampedRate - lastAppliedRate) >= RATE_EPSILON) {
      return VideoSyncAction.SetRate(clampedRate)
    }

    // 4. Active playback drift correction — respect cooldown so slow decoders drop frames cleanly.
    val elapsedSinceSeek = (nowElapsedMs - lastSeekElapsedMs).coerceAtLeast(0L)
    if (driftMs >= LARGE_JUMP_SEEK_MS && elapsedSinceSeek >= 60L) {
      return VideoSyncAction.Seek(targetMs = targetMs, precise = false, reason = "jump_or_loop")
    }
    if (driftMs > SYNC_DRIFT_THRESHOLD_MS && elapsedSinceSeek >= SEEK_COOLDOWN_PLAYING_MS) {
      return VideoSyncAction.Seek(targetMs = targetMs, precise = false, reason = "drift_correct")
    }

    return VideoSyncAction.None
  }
}
