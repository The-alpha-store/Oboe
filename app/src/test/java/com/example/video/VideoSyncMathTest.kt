package com.example.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSyncMathTest {

  @Test
  fun computeEffectiveTargetMs_respectsLoopBoundsAndDuration() {
    assertEquals(
      12_000L,
      VideoSyncMath.computeEffectiveTargetMs(
        audioPosMs = 15_500L,
        videoDurationMs = 60_000L,
        isLoopActive = true,
        loopInMs = 8_000L,
        loopOutMs = 12_000L,
      ),
    )
    assertEquals(
      8_000L,
      VideoSyncMath.computeEffectiveTargetMs(
        audioPosMs = 4_000L,
        videoDurationMs = 60_000L,
        isLoopActive = true,
        loopInMs = 8_000L,
        loopOutMs = 12_000L,
      ),
    )
    assertEquals(
      30_000L,
      VideoSyncMath.computeEffectiveTargetMs(
        audioPosMs = 45_000L,
        videoDurationMs = 30_000L,
        isLoopActive = false,
        loopInMs = null,
        loopOutMs = null,
      ),
    )
  }

  @Test
  fun evaluateSyncAction_handlesPlayPauseParity() {
    val startAction = VideoSyncMath.evaluateSyncAction(
      audioPosMs = 10_000L,
      videoPosMs = 9_990L,
      videoDurationMs = 60_000L,
      audioPlaying = true,
      videoPlaying = false,
      audioRate = 1.0f,
      lastAppliedRate = 1.0f,
      isLoopActive = false,
      loopInMs = null,
      loopOutMs = null,
      lastSeekElapsedMs = 0L,
      nowElapsedMs = 1_000L,
    )
    assertEquals(VideoSyncAction.Play, startAction)

    val alignThenPlay = VideoSyncMath.evaluateSyncAction(
      audioPosMs = 10_000L,
      videoPosMs = 9_200L,
      videoDurationMs = 60_000L,
      audioPlaying = true,
      videoPlaying = false,
      audioRate = 1.0f,
      lastAppliedRate = 1.0f,
      isLoopActive = false,
      loopInMs = null,
      loopOutMs = null,
      lastSeekElapsedMs = 0L,
      nowElapsedMs = 1_000L,
    )
    assertTrue(alignThenPlay is VideoSyncAction.Seek)
    assertEquals(10_000L, (alignThenPlay as VideoSyncAction.Seek).targetMs)

    val pauseAction = VideoSyncMath.evaluateSyncAction(
      audioPosMs = 10_000L,
      videoPosMs = 10_000L,
      videoDurationMs = 60_000L,
      audioPlaying = false,
      videoPlaying = true,
      audioRate = 1.0f,
      lastAppliedRate = 1.0f,
      isLoopActive = false,
      loopInMs = null,
      loopOutMs = null,
      lastSeekElapsedMs = 0L,
      nowElapsedMs = 1_000L,
    )
    assertEquals(VideoSyncAction.Pause, pauseAction)
  }

  @Test
  fun evaluateSyncAction_tracksTempoAndDropsFramesWithinCooldown() {
    val rateAction = VideoSyncMath.evaluateSyncAction(
      audioPosMs = 10_000L,
      videoPosMs = 10_005L,
      videoDurationMs = 60_000L,
      audioPlaying = true,
      videoPlaying = true,
      audioRate = 1.08f,
      lastAppliedRate = 1.0f,
      isLoopActive = false,
      loopInMs = null,
      loopOutMs = null,
      lastSeekElapsedMs = 0L,
      nowElapsedMs = 1_000L,
    )
    assertEquals(VideoSyncAction.SetRate(1.08f), rateAction)

    // Small drift within 40 ms -> None (smooth playback)
    val inSync = VideoSyncMath.evaluateSyncAction(
      audioPosMs = 10_000L,
      videoPosMs = 10_030L,
      videoDurationMs = 60_000L,
      audioPlaying = true,
      videoPlaying = true,
      audioRate = 1.0f,
      lastAppliedRate = 1.0f,
      isLoopActive = false,
      loopInMs = null,
      loopOutMs = null,
      lastSeekElapsedMs = 0L,
      nowElapsedMs = 1_000L,
    )
    assertEquals(VideoSyncAction.None, inSync)

    // Drift > 40 ms but inside cooldown -> None (avoid decoder thrashing)
    val cooledDown = VideoSyncMath.evaluateSyncAction(
      audioPosMs = 10_000L,
      videoPosMs = 10_080L,
      videoDurationMs = 60_000L,
      audioPlaying = true,
      videoPlaying = true,
      audioRate = 1.0f,
      lastAppliedRate = 1.0f,
      isLoopActive = false,
      loopInMs = null,
      loopOutMs = null,
      lastSeekElapsedMs = 900L,
      nowElapsedMs = 1_000L,
    )
    assertEquals(VideoSyncAction.None, cooledDown)

    // Drift > 40 ms after cooldown -> non-blocking drift correction seek
    val corrected = VideoSyncMath.evaluateSyncAction(
      audioPosMs = 10_000L,
      videoPosMs = 10_085L,
      videoDurationMs = 60_000L,
      audioPlaying = true,
      videoPlaying = true,
      audioRate = 1.0f,
      lastAppliedRate = 1.0f,
      isLoopActive = false,
      loopInMs = null,
      loopOutMs = null,
      lastSeekElapsedMs = 700L,
      nowElapsedMs = 1_000L,
    )
    assertTrue(corrected is VideoSyncAction.Seek)
    assertEquals("drift_correct", (corrected as VideoSyncAction.Seek).reason)
  }

  @Test
  fun evaluateSyncAction_cueJumpSnapsPreciselyWhenPaused() {
    val cueSnap = VideoSyncMath.evaluateSyncAction(
      audioPosMs = 0L,
      videoPosMs = 18_400L,
      videoDurationMs = 60_000L,
      audioPlaying = false,
      videoPlaying = false,
      audioRate = 1.0f,
      lastAppliedRate = 1.0f,
      isLoopActive = false,
      loopInMs = null,
      loopOutMs = null,
      lastSeekElapsedMs = 0L,
      nowElapsedMs = 1_000L,
    )
    assertTrue(cueSnap is VideoSyncAction.Seek)
    val seek = cueSnap as VideoSyncAction.Seek
    assertEquals(0L, seek.targetMs)
    assertTrue(seek.precise)
  }
}
