package com.example.audio

import kotlin.math.abs

/**
 * Result of offline C++ track analysis.
 */
data class TrackAnalysisResult(
  val bpm: Float?,
  val beatOffsetMs: Long,
  val camelotKey: String?,
  val confidence: Float,
  val energy: Float? = null,
  val introEndMs: Long? = null,
  val outroStartMs: Long? = null,
)

/**
 * Maps pitch-class major/minor indices (0..11 Major C..B, 12..23 Minor C..B)
 * to Camelot Wheel notation (1A..12B) and computes harmonic compatibility.
 */
object CamelotWheel {
  private val MAJOR_TO_CAMELOT =
    arrayOf("8B", "3B", "10B", "5B", "12B", "7B", "2B", "9B", "4B", "11B", "6B", "1B")

  private val MINOR_TO_CAMELOT =
    arrayOf("5A", "12A", "7A", "2A", "9A", "4A", "11A", "6A", "1A", "8A", "3A", "10A")

  val ALL_CAMELOT_KEYS: List<String> =
    (1..12).flatMap { listOf("${it}A", "${it}B") }

  fun fromKeyIndex(keyIndex: Int): String? {
    return when (keyIndex) {
      in 0..11 -> MAJOR_TO_CAMELOT[keyIndex]
      in 12..23 -> MINOR_TO_CAMELOT[keyIndex - 12]
      else -> null
    }
  }

  /**
   * Returns true if two Camelot keys mix harmonically:
   * same key, relative major/minor (e.g., 8A <-> 8B), or ±1 step around the wheel (12 <-> 1).
   */
  fun areCompatible(keyA: String?, keyB: String?): Boolean {
    if (keyA.isNullOrBlank() || keyB.isNullOrBlank()) return false
    if (keyA.length < 2 || keyB.length < 2) return false
    val numA = keyA.dropLast(1).toIntOrNull() ?: return false
    val modeA = keyA.last().uppercaseChar()
    val numB = keyB.dropLast(1).toIntOrNull() ?: return false
    val modeB = keyB.last().uppercaseChar()
    if (numA !in 1..12 || numB !in 1..12) return false

    if (numA == numB && modeA == modeB) return true
    if (numA == numB && modeA != modeB) return true
    val diff = abs(numA - numB)
    return modeA == modeB && (diff == 1 || diff == 11)
  }
}
