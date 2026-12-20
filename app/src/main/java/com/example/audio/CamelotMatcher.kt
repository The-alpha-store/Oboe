package com.example.audio

import kotlin.math.abs

enum class CamelotMatchType(val badge: String?) {
  EXACT("EXACT"),
  RELATIVE("REL"),
  ADJACENT("±1"),
  NONE(null);

  val isCompatible: Boolean get() = this != NONE
}

/**
 * Harmonic key & tempo matcher using Camelot Wheel notation (1A..12B).
 * Compatible transitions against a reference deck:
 * - Exact match (same number + mode, e.g., 8A -> 8A)
 * - Relative major/minor (same number, A <-> B, e.g., 8A -> 8B)
 * - Adjacent step around the wheel (±1, wrapping 12 <-> 1, same mode)
 */
object CamelotMatcher {
  const val DEFAULT_BPM_TOLERANCE = 0.08f // ±8%

  fun matchKeys(referenceKey: String?, candidateKey: String?): CamelotMatchType {
    val ref = parseKey(referenceKey) ?: return CamelotMatchType.NONE
    val cand = parseKey(candidateKey) ?: return CamelotMatchType.NONE
    return when {
      ref.first == cand.first && ref.second == cand.second -> CamelotMatchType.EXACT
      ref.first == cand.first && ref.second != cand.second -> CamelotMatchType.RELATIVE
      ref.second == cand.second && isAdjacent(ref.first, cand.first) -> CamelotMatchType.ADJACENT
      else -> CamelotMatchType.NONE
    }
  }

  fun isBpmCompatible(
    referenceBpm: Float?,
    candidateBpm: Float?,
    toleranceFraction: Float = DEFAULT_BPM_TOLERANCE,
  ): Boolean {
    if (referenceBpm == null || candidateBpm == null || referenceBpm <= 0f || candidateBpm <= 0f) {
      return false
    }
    val ratioDiff = abs(candidateBpm - referenceBpm) / referenceBpm
    return ratioDiff <= toleranceFraction
  }

  fun isFullMatch(
    referenceKey: String?,
    referenceBpm: Float?,
    candidateKey: String?,
    candidateBpm: Float?,
    toleranceFraction: Float = DEFAULT_BPM_TOLERANCE,
  ): Boolean {
    val keyOk = matchKeys(referenceKey, candidateKey).isCompatible
    val bpmOk = isBpmCompatible(referenceBpm, candidateBpm, toleranceFraction)
    return keyOk && bpmOk
  }

  private fun parseKey(raw: String?): Pair<Int, Char>? {
    if (raw.isNullOrBlank() || raw.length < 2) return null
    val num = raw.dropLast(1).toIntOrNull() ?: return null
    val mode = raw.last().uppercaseChar()
    if (num !in 1..12 || (mode != 'A' && mode != 'B')) return null
    return num to mode
  }

  private fun isAdjacent(a: Int, b: Int): Boolean {
    val diff = abs(a - b)
    return diff == 1 || diff == 11
  }
}
