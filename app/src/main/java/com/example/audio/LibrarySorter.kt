package com.example.audio

import com.example.data.TrackEntity

enum class TrackSortField(val label: String) {
  TITLE("Title"),
  ARTIST("Artist"),
  BPM("BPM"),
  KEY("Key"),
  DURATION("Duration"),
  DATE_ADDED("Date Added"),
  MOST_PLAYED("Most Played"),
  RECENTLY_PLAYED("Recent"),
}

enum class SortDirection(val arrow: String) {
  ASC("↑"),
  DESC("↓");

  fun toggled(): SortDirection = if (this == ASC) DESC else ASC
}

data class SortPreference(
  val primary: TrackSortField = TrackSortField.TITLE,
  val primaryDirection: SortDirection = SortDirection.ASC,
  val secondary: TrackSortField? = null,
  val secondaryDirection: SortDirection = SortDirection.ASC,
  val groupDuplicates: Boolean = true,
)

/**
 * Canonical track representation plus any grouped duplicate copies (same song stored in multiple
 * folders/formats/track-number variants).
 */
data class TrackGroup(
  val primary: TrackEntity,
  val duplicates: List<TrackEntity> = emptyList(),
) {
  val totalCopies: Int get() = 1 + duplicates.size
}

/**
 * Fast, pure-Kotlin library normalizer, duplicate grouper, and multi-key sorter.
 * Designed to process 5,000+ tracks in a few milliseconds on Dispatchers.Default.
 */
object LibrarySorter {
  // Leading bracket/paren tags, symbols, or track numbers like "# ", "01 ", "01. ", "1 - ", "02_".
  private val LEADING_NOISE_REGEX =
    Regex("""^(\s*(\[[^\]]*]|\([^)]*\)|[#*_~\-–—.+:;|\\/]+|\d{1,3}(?=[.\-_\s)])))+\s*""")

  // Trailing copy/version tags stripped only for duplicate grouping (never for display).
  private val TRAILING_COPY_REGEX =
    Regex("""\s*(\(\s*(copy|\d+|hq|mp3|wav|m4a|flac|audio)\s*\)|\[\s*(copy|\d+|hq|mp3|wav|m4a|flac)\s*])\s*$""", RegexOption.IGNORE_CASE)

  private val MULTI_SPACE_REGEX = Regex("""\s+""")

  /**
   * Produces a clean lowercase sort key ignoring leading symbols (#, *, -, .) and track numbers
   * ("01", "1.", "02 -"). Falls back to raw lowercase if stripping would leave an empty string.
   */
  fun normalizeTitleForSort(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    var stripped = trimmed
    // Iterate briefly in case of stacked prefixes like "# 01 - Song".
    repeat(3) {
      val next = LEADING_NOISE_REGEX.replace(stripped, "")
      if (next == stripped) return@repeat
      stripped = next
    }
    val cleaned = MULTI_SPACE_REGEX.replace(stripped.trim(), " ").lowercase()
    return cleaned.ifEmpty { trimmed.lowercase() }
  }

  /**
   * Normalized artist string for sorting & duplicate detection.
   * Empty / "<unknown>" / "Unknown Artist" map to empty string so unknown artists sort last.
   */
  fun normalizeArtist(raw: String): String {
    val lower = raw.trim().lowercase()
    return if (lower.isEmpty() || lower == "<unknown>" || lower == "unknown artist" || lower == "local file") {
      ""
    } else {
      MULTI_SPACE_REGEX.replace(lower, " ")
    }
  }

  /**
   * Key used to group duplicate copies of the same song across folders or minor re-encodes.
   * Duration is bucketed to 3-second windows so VBR/padding differences still collapse together.
   */
  fun duplicateGroupKey(track: TrackEntity): String {
    var titleKey = normalizeTitleForSort(track.title)
    repeat(2) {
      val next = TRAILING_COPY_REGEX.replace(titleKey, "")
      if (next == titleKey) return@repeat
      titleKey = next
    }
    titleKey = titleKey.replace(Regex("""[^a-z0-9]+"""), " ").trim()
    val artistKey = normalizeArtist(track.artist).replace(Regex("""[^a-z0-9]+"""), " ").trim()
    val durBucket = if (track.durationMs > 0L) track.durationMs / 3000L else -1L
    return "$titleKey|$artistKey|$durBucket"
  }

  /**
   * Groups duplicate copies of a song, selecting the highest-value canonical copy first:
   * user-edited metadata > analyzed > most played > external_primary URI > shortest clean title.
   */
  fun groupDuplicates(tracks: List<TrackEntity>): List<TrackGroup> {
    if (tracks.isEmpty()) return emptyList()
    val buckets = LinkedHashMap<String, MutableList<TrackEntity>>(tracks.size)
    for (track in tracks) {
      val key = duplicateGroupKey(track)
      val list = buckets.getOrPut(key) { ArrayList(1) }
      list.add(track)
    }
    val groups = ArrayList<TrackGroup>(buckets.size)
    for (list in buckets.values) {
      if (list.size == 1) {
        groups.add(TrackGroup(primary = list[0], duplicates = emptyList()))
      } else {
        var bestIdx = 0
        var bestScore = canonicalScore(list[0])
        for (i in 1 until list.size) {
          val score = canonicalScore(list[i])
          if (score > bestScore) {
            bestScore = score
            bestIdx = i
          }
        }
        val primary = list[bestIdx]
        val dupes = ArrayList<TrackEntity>(list.size - 1)
        for (i in list.indices) {
          if (i != bestIdx) dupes.add(list[i])
        }
        groups.add(TrackGroup(primary = primary, duplicates = dupes))
      }
    }
    return groups
  }

  private fun canonicalScore(t: TrackEntity): Long {
    var score = 0L
    if (t.bpmUserEdited) score += 100_000L
    if (t.keyUserEdited) score += 100_000L
    if (t.lastAnalyzedAt != null) score += 50_000L
    if (t.bpm != null) score += 10_000L
    if (t.musicalKey != null) score += 10_000L
    if (t.uri.contains("external_primary")) score += 1_000L
    score += t.playCount.coerceAtMost(999).toLong()
    // Slightly prefer cleaner titles without leading symbols/digits.
    if (normalizeTitleForSort(t.title) == t.title.trim().lowercase()) score += 100L
    return score
  }

  /**
   * Maps a Camelot key ("1A".."12B") into wheel order (0..23) for deterministic Key sorting.
   */
  fun camelotSortOrder(key: String?): Int? {
    if (key.isNullOrBlank() || key.length < 2) return null
    val num = key.dropLast(1).toIntOrNull() ?: return null
    val mode = key.last().uppercaseChar()
    if (num !in 1..12 || (mode != 'A' && mode != 'B')) return null
    return num * 2 + if (mode == 'A') 0 else 1
  }

  /**
   * Sorts [groups] by [pref.primary] then optional [pref.secondary], always placing unknown values
   * at the end regardless of ascending or descending direction.
   */
  fun sortGroups(groups: List<TrackGroup>, pref: SortPreference): List<TrackGroup> {
    if (groups.size <= 1) return groups
    // Precompute sort keys once per group (Schwartzian transform) to stay fast at 5,000+ songs.
    val primaryField = pref.primary
    val secondaryField = pref.secondary?.takeIf { it != primaryField }
    val needTitle = primaryField == TrackSortField.TITLE || secondaryField == TrackSortField.TITLE
    val needArtist = primaryField == TrackSortField.ARTIST || secondaryField == TrackSortField.ARTIST

    val keyed = ArrayList<KeyedGroup>(groups.size)
    for (g in groups) {
      val t = g.primary
      keyed.add(
        KeyedGroup(
          group = g,
          titleKey = if (needTitle) normalizeTitleForSort(t.title) else "",
          artistKey = if (needArtist) normalizeArtist(t.artist) else "",
          camelotKey = camelotSortOrder(t.musicalKey),
        )
      )
    }

    keyed.sortWith { a, b ->
      val c1 = compareByField(a, b, primaryField, pref.primaryDirection)
      if (c1 != 0) return@sortWith c1
      if (secondaryField != null) {
        val c2 = compareByField(a, b, secondaryField, pref.secondaryDirection)
        if (c2 != 0) return@sortWith c2
      }
      // Stable final tie-breaker on normalized title then URI.
      val tCmp = a.group.primary.title.compareTo(b.group.primary.title, ignoreCase = true)
      if (tCmp != 0) tCmp else a.group.primary.uri.compareTo(b.group.primary.uri)
    }

    val out = ArrayList<TrackGroup>(keyed.size)
    for (k in keyed) out.add(k.group)
    return out
  }

  private class KeyedGroup(
    val group: TrackGroup,
    val titleKey: String,
    val artistKey: String,
    val camelotKey: Int?,
  )

  private fun compareByField(
    a: KeyedGroup,
    b: KeyedGroup,
    field: TrackSortField,
    dir: SortDirection,
  ): Int {
    val ta = a.group.primary
    val tb = b.group.primary
    val mult = if (dir == SortDirection.ASC) 1 else -1

    return when (field) {
      TrackSortField.TITLE -> {
        compareNullableString(a.titleKey.ifEmpty { null }, b.titleKey.ifEmpty { null }, mult)
      }
      TrackSortField.ARTIST -> {
        compareNullableString(a.artistKey.ifEmpty { null }, b.artistKey.ifEmpty { null }, mult)
      }
      TrackSortField.BPM -> {
        compareNullableFloat(ta.bpm, tb.bpm, mult)
      }
      TrackSortField.KEY -> {
        compareNullableInt(a.camelotKey, b.camelotKey, mult)
      }
      TrackSortField.DURATION -> {
        compareNullableLong(
          ta.durationMs.takeIf { it > 0L },
          tb.durationMs.takeIf { it > 0L },
          mult,
        )
      }
      TrackSortField.DATE_ADDED -> {
        compareNullableLong(
          ta.dateAddedSec.takeIf { it > 0L },
          tb.dateAddedSec.takeIf { it > 0L },
          mult,
        )
      }
      TrackSortField.MOST_PLAYED -> {
        compareNullableInt(
          ta.playCount.takeIf { it > 0 },
          tb.playCount.takeIf { it > 0 },
          mult,
        )
      }
      TrackSortField.RECENTLY_PLAYED -> {
        compareNullableLong(
          ta.lastPlayedAtMs.takeIf { it > 0L },
          tb.lastPlayedAtMs.takeIf { it > 0L },
          mult,
        )
      }
    }
  }

  private fun compareNullableString(a: String?, b: String?, mult: Int): Int {
    if (a == null && b == null) return 0
    if (a == null) return 1
    if (b == null) return -1
    return a.compareTo(b) * mult
  }

  private fun compareNullableFloat(a: Float?, b: Float?, mult: Int): Int {
    if (a == null && b == null) return 0
    if (a == null) return 1
    if (b == null) return -1
    return a.compareTo(b) * mult
  }

  private fun compareNullableInt(a: Int?, b: Int?, mult: Int): Int {
    if (a == null && b == null) return 0
    if (a == null) return 1
    if (b == null) return -1
    return a.compareTo(b) * mult
  }

  private fun compareNullableLong(a: Long?, b: Long?, mult: Int): Int {
    if (a == null && b == null) return 0
    if (a == null) return 1
    if (b == null) return -1
    return a.compareTo(b) * mult
  }
}
