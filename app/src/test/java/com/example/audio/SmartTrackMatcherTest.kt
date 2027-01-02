package com.example.audio

import com.example.data.TrackEntity
import com.example.data.TransitionFeedbackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartTrackMatcherTest {

  private val baseNowMs = 10_000_000_000L

  private fun ref(
    uri: String? = "ref_uri",
    artist: String? = "Ref Artist",
    bpm: Float? = 124f,
    key: String? = "8A",
    energy: Float? = 0.55f,
    genre: String? = "House",
  ) = ReferenceTrackSpec(
    uri = uri,
    artist = artist,
    bpm = bpm,
    musicalKey = key,
    energy = energy,
    genre = genre,
  )

  private fun candidate(
    uri: String,
    title: String = "Candidate $uri",
    artist: String = "Other Artist",
    durationMs: Long = 240_000L,
    bpm: Float? = 124f,
    key: String? = "8A",
    energy: Float? = 0.55f,
    genre: String? = "House",
    lastPlayedAtMs: Long = 0L,
  ) = TrackEntity(
    uri = uri,
    title = title,
    artist = artist,
    durationMs = durationMs,
    folder = "Music",
    bpm = bpm,
    musicalKey = key,
    energy = energy,
    genre = genre,
    lastPlayedAtMs = lastPlayedAtMs,
  )

  @Test
  fun perfectMatch_scores100AndIsCertain() {
    val result = SmartTrackMatcher.scoreCandidate(
      reference = ref(),
      candidate = candidate("c1"),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )
    assertEquals(100, result.score)
    assertFalse(result.isUncertain)
    assertEquals(100, result.knownWeight)
    assertTrue(result.reason.contains("same key"))
    assertTrue(result.reason.contains("same BPM"))
  }

  @Test
  fun tempoMatching_countsHalfAndDoubleTime() {
    val halfTime = SmartTrackMatcher.scoreCandidate(
      reference = ref(bpm = 128f),
      candidate = candidate("half", bpm = 64f),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )
    assertEquals(2.0f, halfTime.matchedBpmMultiplier, 0.001f)
    assertEquals(100, halfTime.score)
    assertTrue(halfTime.reason.contains("double-time"))

    val doubleTime = SmartTrackMatcher.scoreCandidate(
      reference = ref(bpm = 85f),
      candidate = candidate("dbl", bpm = 170f),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )
    assertEquals(0.5f, doubleTime.matchedBpmMultiplier, 0.001f)
    assertEquals(100, doubleTime.score)
    assertTrue(doubleTime.reason.contains("half-time"))
  }

  @Test
  fun missingValues_renormalizeOverKnownSignalsAndMarkUncertain() {
    val missingBpmAndEnergy = SmartTrackMatcher.scoreCandidate(
      reference = ref(key = "8A", bpm = 124f, energy = 0.6f, genre = "House"),
      candidate = candidate("c_miss", key = "8A", bpm = null, energy = null, genre = "House"),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )
    // Known weights: Key(35) + Genre(10) + Freshness(5) = 50, all earned => 100%, marked uncertain.
    assertEquals(50, missingBpmAndEnergy.knownWeight)
    assertEquals(100, missingBpmAndEnergy.score)
    assertTrue(missingBpmAndEnergy.isUncertain)
  }

  @Test
  fun energyGoal_favorsKeepBuildOrCool() {
    val reference = ref(energy = 0.50f)
    val sameE = candidate("same", energy = 0.50f)
    val higherE = candidate("high", energy = 0.68f)
    val lowerE = candidate("low", energy = 0.32f)

    val keepSame = SmartTrackMatcher.scoreCandidate(reference, sameE, EnergyGoal.KEEP, baseNowMs).score
    val keepHigh = SmartTrackMatcher.scoreCandidate(reference, higherE, EnergyGoal.KEEP, baseNowMs).score
    assertTrue("KEEP should prefer same energy ($keepSame > $keepHigh)", keepSame > keepHigh)

    val buildHigh = SmartTrackMatcher.scoreCandidate(reference, higherE, EnergyGoal.BUILD, baseNowMs).score
    val buildLow = SmartTrackMatcher.scoreCandidate(reference, lowerE, EnergyGoal.BUILD, baseNowMs).score
    assertTrue("BUILD should prefer higher energy ($buildHigh > $buildLow)", buildHigh > buildLow)

    val coolLow = SmartTrackMatcher.scoreCandidate(reference, lowerE, EnergyGoal.COOL, baseNowMs).score
    val coolHigh = SmartTrackMatcher.scoreCandidate(reference, higherE, EnergyGoal.COOL, baseNowMs).score
    assertTrue("COOL should prefer lower energy ($coolLow > $coolHigh)", coolLow > coolHigh)
  }

  @Test
  fun sameArtistPenalty_andFreshnessPenalty_lowerScore() {
    val freshOther = SmartTrackMatcher.scoreCandidate(
      reference = ref(artist = "DJ Alpha"),
      candidate = candidate("c1", artist = "DJ Beta", lastPlayedAtMs = 0L),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )
    val sameArtist = SmartTrackMatcher.scoreCandidate(
      reference = ref(artist = "DJ Alpha"),
      candidate = candidate("c2", artist = "DJ Alpha", lastPlayedAtMs = 0L),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )
    val recentlyPlayed = SmartTrackMatcher.scoreCandidate(
      reference = ref(artist = "DJ Alpha"),
      candidate = candidate("c3", artist = "DJ Beta", lastPlayedAtMs = baseNowMs - 5 * 60_000L),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )

    assertEquals(100, freshOther.score)
    assertTrue(sameArtist.score <= freshOther.score - 18)
    assertTrue(sameArtist.reason.contains("same artist"))
    assertTrue(recentlyPlayed.score < freshOther.score)
    assertTrue(recentlyPlayed.reason.contains("played recently"))
  }

  @Test
  fun learningFeedback_boostsMixedPairsAndPenalizesSkippedPairs() {
    val reference = ref(uri = "ref", key = "3A", bpm = 128f, energy = 0.7f)
    val cand = candidate("c1", key = "9A", bpm = 122f, energy = 0.5f, genre = "Tech")

    val neutral = SmartTrackMatcher.scoreCandidate(reference, cand, EnergyGoal.KEEP, baseNowMs, null)
    val boosted = SmartTrackMatcher.scoreCandidate(
      reference,
      cand,
      EnergyGoal.KEEP,
      baseNowMs,
      TransitionFeedbackEntity("ref", "c1", mixedCount = 2, skippedCount = 0),
    )
    val penalized = SmartTrackMatcher.scoreCandidate(
      reference,
      cand,
      EnergyGoal.KEEP,
      baseNowMs,
      TransitionFeedbackEntity("ref", "c1", mixedCount = 0, skippedCount = 2),
    )

    assertTrue("Mixed pair should score higher (${boosted.score} > ${neutral.score})", boosted.score > neutral.score)
    assertTrue(boosted.reason.contains("mixed before"))
    assertTrue("Skipped pair should score lower (${penalized.score} < ${neutral.score})", penalized.score < neutral.score)
    assertTrue(penalized.reason.contains("skipped before"))
  }

  @Test
  fun rankTopSuggestions_excludesLoadedAndDuplicatesAndCapsAt10() {
    val loaded = candidate("loaded_uri", title = "Already Playing", artist = "A1", durationMs = 200_000L)
    val loadedDupe = candidate("loaded_dupe_uri", title = "01 - Already Playing", artist = "A1", durationMs = 200_500L)
    val others = (1..15).map { i ->
      candidate("c_$i", title = "Track $i", artist = "Artist $i", bpm = 120f + i, key = if (i <= 5) "8A" else "2B")
    }
    val all = listOf(loaded, loadedDupe) + others
    val loadedDupKeys = setOf(LibrarySorter.duplicateGroupKey(loaded))

    val top = SmartTrackMatcher.rankTopSuggestions(
      reference = ref(uri = "loaded_uri", bpm = 124f, key = "8A"),
      tracks = all,
      loadedDeckUris = setOf("loaded_uri"),
      loadedDuplicateKeys = loadedDupKeys,
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
      limit = 10,
    )

    assertEquals(10, top.size)
    assertFalse(top.any { it.track.uri == "loaded_uri" || it.track.uri == "loaded_dupe_uri" })
    // Verify descending score order
    for (i in 0 until top.size - 1) {
      assertTrue(top[i].score >= top[i + 1].score)
    }
  }

  @Test
  fun missingGenreOnly_rescalesKnownWeightAndMarksUncertain() {
    val result = SmartTrackMatcher.scoreCandidate(
      reference = ref(genre = "House"),
      candidate = candidate("no_genre", genre = null),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )
    assertEquals(90, result.knownWeight)
    assertEquals(100, result.score)
    assertTrue(result.isUncertain)
  }

  @Test
  fun exactWeightBreakdown_matchesSpec35_30_20_10_5() {
    // Only key matches (clash on BPM/energy/genre, played just now -> freshness 0)
    val keyOnly = SmartTrackMatcher.scoreCandidate(
      reference = ref(key = "8A", bpm = 128f, energy = 0.9f, genre = "Techno"),
      candidate = candidate("k", key = "8A", bpm = 90f, energy = 0.1f, genre = "Jazz", lastPlayedAtMs = baseNowMs - 60_000L),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )
    // 35 key + 0 tempo + 0 energy + 2 diff-genre + 0 freshness = 37
    assertEquals(37, keyOnly.score)

    // Same key vs relative key vs adjacent key vs clash
    val same = SmartTrackMatcher.scoreCandidate(ref(key = "8A"), candidate("s", key = "8A"), EnergyGoal.KEEP, baseNowMs).score
    val rel = SmartTrackMatcher.scoreCandidate(ref(key = "8A"), candidate("r", key = "8B"), EnergyGoal.KEEP, baseNowMs).score
    val adj = SmartTrackMatcher.scoreCandidate(ref(key = "8A"), candidate("a", key = "9A"), EnergyGoal.KEEP, baseNowMs).score
    val clash = SmartTrackMatcher.scoreCandidate(ref(key = "8A"), candidate("c", key = "2B"), EnergyGoal.KEEP, baseNowMs).score
    assertEquals(100, same)
    assertEquals(96, rel)
    assertEquals(93, adj)
    assertEquals(65, clash)
  }

  @Test
  fun allMissingMetadata_rescalesFreshnessOnlyAndMarksUncertain() {
    val fresh = SmartTrackMatcher.scoreCandidate(
      reference = ref(bpm = null, key = null, energy = null, genre = null),
      candidate = candidate("empty_fresh", bpm = null, key = null, energy = null, genre = null, lastPlayedAtMs = 0L),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )
    val recent = SmartTrackMatcher.scoreCandidate(
      reference = ref(bpm = null, key = null, energy = null, genre = null),
      candidate = candidate("empty_recent", bpm = null, key = null, energy = null, genre = null, lastPlayedAtMs = baseNowMs - 60_000L),
      energyGoal = EnergyGoal.KEEP,
      nowMs = baseNowMs,
    )
    assertEquals(5, fresh.knownWeight)
    assertEquals(100, fresh.score)
    assertTrue(fresh.isUncertain)
    assertEquals(5, recent.knownWeight)
    assertEquals(0, recent.score)
    assertTrue(recent.isUncertain)
  }

  @Test
  fun computeMsToNextBar_alignsToBeatOffsetAndBarBoundary() {
    // 120 BPM => 500ms/beat, 2000ms/bar
    assertEquals(500L, SmartTrackMatcher.computeMsToNextBar(positionMs = 1500L, beatOffsetMs = 0L, effectiveBpm = 120f))
    // With 200ms beat offset, bar 2 is at 2200ms; at 2210ms we are within 40ms tolerance -> 0ms
    assertEquals(0L, SmartTrackMatcher.computeMsToNextBar(positionMs = 2210L, beatOffsetMs = 200L, effectiveBpm = 120f))
    // Just before bar boundary (within 40ms) -> start immediately
    assertEquals(0L, SmartTrackMatcher.computeMsToNextBar(positionMs = 1980L, beatOffsetMs = 0L, effectiveBpm = 120f))
    // Unknown BPM -> never block Auto Mix
    assertEquals(0L, SmartTrackMatcher.computeMsToNextBar(positionMs = 1200L, beatOffsetMs = 0L, effectiveBpm = null))
  }

  @Test
  fun computeTempoMatchRate_handlesNormalHalfAndDoubleTime() {
    assertEquals(1.03125f, SmartTrackMatcher.computeTempoMatchRate(132f, 128f, 1.0f)!!, 0.0001f)
    assertEquals(1.0f, SmartTrackMatcher.computeTempoMatchRate(128f, 64f, 2.0f)!!, 0.0001f)
    assertEquals(1.0f, SmartTrackMatcher.computeTempoMatchRate(85f, 170f, 0.5f)!!, 0.0001f)
    assertEquals(null, SmartTrackMatcher.computeTempoMatchRate(128f, null, 1.0f))
    assertEquals(null, SmartTrackMatcher.computeTempoMatchRate(null, 128f, 1.0f))
  }
}
