package com.example.audio

import com.example.data.TrackEntity
import com.example.data.TransitionFeedbackEntity
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

enum class EnergyGoal(val label: String) {
  KEEP("Keep"),
  BUILD("Build Up"),
  COOL("Cool Down"),
}

data class ReferenceTrackSpec(
  val uri: String?,
  val artist: String?,
  val bpm: Float?,
  val musicalKey: String?,
  val energy: Float?,
  val genre: String?,
  val duplicateKey: String? = null,
)

data class ScoredTrackMatch(
  val track: TrackEntity,
  val score: Int,                 // 0..100
  val isUncertain: Boolean,       // True when key/BPM/energy is missing so score uses fewer signals
  val knownWeight: Int,           // Out of 100 max weight
  val reason: String,             // Concise human-readable explanation, e.g. "same key, +2 BPM, more energy"
  val matchedBpmMultiplier: Float,// 1.0f, 0.5f, or 2.0f
  val learningDelta: Int,         // Positive if mixed before, negative if skipped before
)

/**
 * Pure-Kotlin 0–100 DJ track recommendation engine.
 * Weights: Key 35 | Tempo 30 | Energy 20 | Genre 10 | Not played recently 5.
 * - Counts half-time and double-time tempo matches.
 * - Renormalizes over known signals when metadata is missing and flags [ScoredTrackMatch.isUncertain].
 * - Never suggests songs already loaded on either deck (or their duplicate copies).
 * - Penalizes repeating the same artist back-to-back.
 * - Learns from user-mixed pairs (+) and skipped suggestions (−).
 */
object SmartTrackMatcher {
  const val WEIGHT_KEY = 35f
  const val WEIGHT_TEMPO = 30f
  const val WEIGHT_ENERGY = 20f
  const val WEIGHT_GENRE = 10f
  const val WEIGHT_FRESHNESS = 5f

  private const val ARTIST_REPEAT_PENALTY = 18f
  private const val RECENT_30M_MS = 30L * 60L * 1000L
  private const val RECENT_2H_MS = 2L * 60L * 60L * 1000L

  fun scoreCandidate(
    reference: ReferenceTrackSpec,
    candidate: TrackEntity,
    energyGoal: EnergyGoal,
    nowMs: Long = System.currentTimeMillis(),
    feedback: TransitionFeedbackEntity? = null,
  ): ScoredTrackMatch {
    var earned = 0f
    var knownWeight = 0f
    val reasons = ArrayList<String>(4)

    // 1. Key (35 pts)
    val refKey = parseCamelot(reference.musicalKey)
    val candKey = parseCamelot(candidate.musicalKey)
    if (refKey != null && candKey != null) {
      knownWeight += WEIGHT_KEY
      val wheelDiff = circularWheelDist(refKey.first, candKey.first)
      val sameMode = refKey.second == candKey.second
      when {
        wheelDiff == 0 && sameMode -> {
          earned += WEIGHT_KEY
          reasons.add("same key")
        }
        wheelDiff == 0 && !sameMode -> {
          earned += 31f
          reasons.add("relative key")
        }
        wheelDiff == 1 && sameMode -> {
          earned += 28f
          reasons.add(if (isEnergyStepUp(refKey.first, candKey.first)) "+1 key" else "-1 key")
        }
        wheelDiff == 1 && !sameMode -> {
          earned += 18f
          reasons.add("adj. mode")
        }
        wheelDiff == 2 && sameMode -> {
          earned += 11f
          reasons.add("±2 key")
        }
        else -> {
          // 0 pts
        }
      }
    }

    // 2. Tempo (30 pts) — supports exact, half-time, and double-time matches
    var matchedMult = 1.0f
    val refBpm = reference.bpm?.takeIf { it > 0f }
    val candBpm = candidate.bpm?.takeIf { it > 0f }
    if (refBpm != null && candBpm != null) {
      knownWeight += WEIGHT_TEMPO
      val best = pickBestTempoMultiplier(refBpm, candBpm)
      matchedMult = best.first
      val effCand = candBpm * matchedMult
      val diffBpm = effCand - refBpm
      val pct = abs(diffBpm) / refBpm
      val pts =
        when {
          pct <= 0.015f -> WEIGHT_TEMPO
          pct <= 0.04f -> WEIGHT_TEMPO - ((pct - 0.015f) / 0.025f) * 5f
          pct <= 0.08f -> 25f - ((pct - 0.04f) / 0.04f) * 9f
          pct <= 0.14f -> 16f - ((pct - 0.08f) / 0.06f) * 10f
          else -> 0f
        }.coerceIn(0f, WEIGHT_TEMPO)
      earned += pts
      val roundedDelta = diffBpm.roundToInt()
      val multPrefix =
        when (matchedMult) {
          0.5f -> "half-time "
          2.0f -> "double-time "
          else -> ""
        }
      if (pts >= 10f || matchedMult != 1.0f) {
        val deltaText =
          when {
            roundedDelta == 0 -> "${multPrefix}same BPM"
            roundedDelta > 0 -> "${multPrefix}+${roundedDelta} BPM"
            else -> "${multPrefix}${roundedDelta} BPM"
          }
        reasons.add(deltaText)
      }
    }

    // 3. Energy (20 pts)
    val refEnergy = reference.energy?.takeIf { it in 0f..1f }
    val candEnergy = candidate.energy?.takeIf { it in 0f..1f }
    if (refEnergy != null && candEnergy != null) {
      knownWeight += WEIGHT_ENERGY
      val delta = candEnergy - refEnergy
      val pts =
        when (energyGoal) {
          EnergyGoal.KEEP -> {
            (WEIGHT_ENERGY * (1f - abs(delta) / 0.40f)).coerceIn(0f, WEIGHT_ENERGY)
          }
          EnergyGoal.BUILD -> {
            when {
              delta in 0.05f..0.28f -> WEIGHT_ENERGY
              delta in 0.0f..0.05f -> 15f + (delta / 0.05f) * 5f
              delta in 0.28f..0.50f -> 20f - ((delta - 0.28f) / 0.22f) * 10f
              else -> (WEIGHT_ENERGY * (1f - abs(delta - 0.15f) / 0.65f)).coerceIn(0f, 12f)
            }
          }
          EnergyGoal.COOL -> {
            when {
              delta in -0.28f..-0.05f -> WEIGHT_ENERGY
              delta in -0.05f..0.0f -> 15f + (-delta / 0.05f) * 5f
              delta in -0.50f..-0.28f -> 20f - ((-delta - 0.28f) / 0.22f) * 10f
              else -> (WEIGHT_ENERGY * (1f - abs(delta + 0.15f) / 0.65f)).coerceIn(0f, 12f)
            }
          }
        }
      earned += pts
      when {
        delta >= 0.06f -> reasons.add("more energy")
        delta <= -0.06f -> reasons.add("less energy")
        else -> reasons.add("same energy")
      }
    }

    // 4. Genre (10 pts)
    val refGenre = normalizeGenre(reference.genre)
    val candGenre = normalizeGenre(candidate.genre)
    if (refGenre != null && candGenre != null) {
      knownWeight += WEIGHT_GENRE
      if (refGenre == candGenre || refGenre.contains(candGenre) || candGenre.contains(refGenre)) {
        earned += WEIGHT_GENRE
        reasons.add("same genre")
      } else {
        earned += 2f
      }
    }

    // 5. Not played recently (5 pts — always known)
    knownWeight += WEIGHT_FRESHNESS
    val ageMs = if (candidate.lastPlayedAtMs > 0L) (nowMs - candidate.lastPlayedAtMs).coerceAtLeast(0L) else Long.MAX_VALUE
    val freshPts =
      when {
        candidate.lastPlayedAtMs <= 0L -> WEIGHT_FRESHNESS
        ageMs >= RECENT_2H_MS -> 4f
        ageMs >= RECENT_30M_MS -> 2f
        else -> 0f
      }
    earned += freshPts
    if (candidate.lastPlayedAtMs > 0L && ageMs < RECENT_30M_MS) {
      reasons.add("played recently")
    }

    val baseScore = if (knownWeight > 0f) (earned / knownWeight) * 100f else 0f

    // Avoid repeating same artist back-to-back
    val refArtistNorm = LibrarySorter.normalizeArtist(reference.artist.orEmpty())
    val candArtistNorm = LibrarySorter.normalizeArtist(candidate.artist)
    val isSameArtist = refArtistNorm.isNotEmpty() && refArtistNorm == candArtistNorm
    val artistPenalty = if (isSameArtist) ARTIST_REPEAT_PENALTY else 0f
    if (isSameArtist) {
      reasons.add("same artist")
    }

    // Learning bonus / penalty from past transitions & skips
    val mixedBonus = if (feedback != null && feedback.mixedCount > 0) min(18, feedback.mixedCount * 6) else 0
    val skipPenalty = if (feedback != null && feedback.skippedCount > 0) min(18, feedback.skippedCount * 5) else 0
    val learningDelta = mixedBonus - skipPenalty
    if (mixedBonus > 0) reasons.add("mixed before")
    if (skipPenalty > 0 && mixedBonus == 0) reasons.add("skipped before")

    val finalScore = (baseScore - artistPenalty + learningDelta).roundToInt().coerceIn(0, 100)
    // Mark uncertain whenever any scoring signal is missing so the score had to be rescaled.
    val isUncertain = knownWeight < 100f

    val reasonStr =
      if (reasons.isNotEmpty()) {
        val core = reasons.filterNot {
          it == "same artist" || it == "played recently" || it == "mixed before" || it == "skipped before"
        }.take(3)
        val notes = reasons.filter {
          it == "same artist" || it == "played recently" || it == "mixed before" || it == "skipped before"
        }
        (core + notes).joinToString(", ")
      } else if (isUncertain) {
        "limited track info"
      } else {
        "alternate vibe"
      }

    return ScoredTrackMatch(
      track = candidate,
      score = finalScore,
      isUncertain = isUncertain,
      knownWeight = knownWeight.roundToInt(),
      reason = reasonStr,
      matchedBpmMultiplier = matchedMult,
      learningDelta = learningDelta,
    )
  }

  /**
   * Ranks the whole library against [reference] and returns the top [limit] unique song suggestions.
   * Excludes any track loaded on a deck (or its duplicate copy).
   */
  fun rankTopSuggestions(
    reference: ReferenceTrackSpec,
    tracks: List<TrackEntity>,
    loadedDeckUris: Set<String>,
    loadedDuplicateKeys: Set<String>,
    energyGoal: EnergyGoal,
    feedbackByPair: Map<Pair<String, String>, TransitionFeedbackEntity> = emptyMap(),
    nowMs: Long = System.currentTimeMillis(),
    limit: Int = 10,
  ): List<ScoredTrackMatch> {
    if (tracks.isEmpty()) return emptyList()
    val refUri = reference.uri
    // Deduplicate candidates first so the top 10 never shows duplicate copies of the same song.
    val groups = LibrarySorter.groupDuplicates(tracks)
    val scored = ArrayList<ScoredTrackMatch>(groups.size)
    for (g in groups) {
      val cand = g.primary
      if (cand.uri in loadedDeckUris) continue
      val dupKey = LibrarySorter.duplicateGroupKey(cand)
      if (dupKey in loadedDuplicateKeys) continue
      val fb = if (refUri != null) feedbackByPair[refUri to cand.uri] else null
      scored.add(scoreCandidate(reference, cand, energyGoal, nowMs, fb))
    }
    scored.sortWith(
      compareByDescending<ScoredTrackMatch> { it.score }
        .thenBy { if (it.isUncertain) 1 else 0 }
        .thenBy { it.track.title.lowercase() }
    )
    return if (scored.size > limit) scored.subList(0, limit) else scored
  }

  private fun pickBestTempoMultiplier(refBpm: Float, candBpm: Float): Pair<Float, Float> {
    val candidates = floatArrayOf(1.0f, 0.5f, 2.0f)
    var bestMult = 1.0f
    var bestDiff = abs(candBpm - refBpm)
    for (m in candidates) {
      val d = abs(candBpm * m - refBpm)
      if (d < bestDiff - 0.01f) {
        bestDiff = d
        bestMult = m
      }
    }
    return bestMult to bestDiff
  }

  private fun parseCamelot(raw: String?): Pair<Int, Char>? {
    if (raw.isNullOrBlank() || raw.length < 2) return null
    val num = raw.dropLast(1).toIntOrNull() ?: return null
    val mode = raw.last().uppercaseChar()
    if (num !in 1..12 || (mode != 'A' && mode != 'B')) return null
    return num to mode
  }

  private fun circularWheelDist(a: Int, b: Int): Int {
    val d = abs(a - b)
    return min(d, 12 - d)
  }

  private fun isEnergyStepUp(from: Int, to: Int): Boolean =
    to == (from % 12) + 1

  private fun normalizeGenre(raw: String?): String? {
    val cleaned = raw?.trim()?.lowercase()?.takeIf {
      it.isNotEmpty() && it != "<unknown>" && it != "unknown"
    }
    return cleaned
  }

  /**
   * Computes milliseconds until the next 4-beat bar boundary relative to [beatOffsetMs].
   * Returns 0 when already within [onBeatToleranceMs] of a bar downbeat or when BPM is invalid.
   */
  fun computeMsToNextBar(
    positionMs: Long,
    beatOffsetMs: Long,
    effectiveBpm: Float?,
    onBeatToleranceMs: Long = 40L,
  ): Long {
    val bpm = effectiveBpm?.takeIf { it > 0f } ?: return 0L
    val barMs = (60_000.0 / bpm.toDouble()) * 4.0
    val relMs = (positionMs - beatOffsetMs).toDouble()
    val mod = relMs % barMs
    val phaseInBar = if (mod < 0.0) mod + barMs else mod
    if (phaseInBar <= onBeatToleranceMs.toDouble() || (barMs - phaseInBar) <= onBeatToleranceMs.toDouble()) {
      return 0L
    }
    return (barMs - phaseInBar).toLong().coerceAtLeast(0L)
  }

  /**
   * Computes deck pitch rate so [candidateBpm] (honoring half/double-time [matchedMultiplier])
   * matches [targetEffectiveBpm], clamped to the engine's safe range (0.5x..2.0x).
   */
  fun computeTempoMatchRate(
    targetEffectiveBpm: Float?,
    candidateBpm: Float?,
    matchedMultiplier: Float,
  ): Float? {
    val target = targetEffectiveBpm?.takeIf { it > 0f } ?: return null
    val cand = candidateBpm?.takeIf { it > 0f } ?: return null
    val mult = matchedMultiplier.takeIf { it > 0f } ?: 1.0f
    return (target / (cand * mult)).coerceIn(0.5f, 2.0f)
  }
}
