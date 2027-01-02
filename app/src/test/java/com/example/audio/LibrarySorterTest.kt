package com.example.audio

import com.example.data.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySorterTest {

  private fun track(
    uri: String,
    title: String,
    artist: String = "Artist",
    durationMs: Long = 210_000L,
    bpm: Float? = null,
    key: String? = null,
    dateAddedSec: Long = 0L,
    playCount: Int = 0,
    lastPlayedAtMs: Long = 0L,
    bpmUserEdited: Boolean = false,
    keyUserEdited: Boolean = false,
    lastAnalyzedAt: Long? = null,
  ) = TrackEntity(
    uri = uri,
    title = title,
    artist = artist,
    durationMs = durationMs,
    folder = "Music",
    bpm = bpm,
    musicalKey = key,
    dateAddedSec = dateAddedSec,
    playCount = playCount,
    lastPlayedAtMs = lastPlayedAtMs,
    bpmUserEdited = bpmUserEdited,
    keyUserEdited = keyUserEdited,
    lastAnalyzedAt = lastAnalyzedAt,
  )

  @Test
  fun normalizeTitle_stripsLeadingSymbolsAndNumbers() {
    assertEquals("song alpha", LibrarySorter.normalizeTitleForSort("# 01 - Song Alpha"))
    assertEquals("alpha", LibrarySorter.normalizeTitleForSort("[HQ] 02. Alpha"))
    assertEquals("beta", LibrarySorter.normalizeTitleForSort("03_Beta"))
    assertEquals("gamma", LibrarySorter.normalizeTitleForSort("#Gamma"))
    assertEquals("delta", LibrarySorter.normalizeTitleForSort("(2025) 12 - Delta"))
    assertEquals("###", LibrarySorter.normalizeTitleForSort("###"))
  }

  @Test
  fun sortGroups_primaryAndSecondary_keyThenBpm() {
    val groups = listOf(
      TrackGroup(track("u1", "Slow 8A", bpm = 128f, key = "8A")),
      TrackGroup(track("u2", "Fast 8A", bpm = 120f, key = "8A")),
      TrackGroup(track("u3", "Unknown Key", bpm = 110f, key = null)),
      TrackGroup(track("u4", "Track 7B", bpm = 125f, key = "7B")),
      TrackGroup(track("u5", "No BPM 8A", bpm = null, key = "8A")),
    )

    val sortedAsc = LibrarySorter.sortGroups(
      groups,
      SortPreference(
        primary = TrackSortField.KEY,
        primaryDirection = SortDirection.ASC,
        secondary = TrackSortField.BPM,
        secondaryDirection = SortDirection.ASC,
      ),
    )
    assertEquals(listOf("u4", "u2", "u1", "u5", "u3"), sortedAsc.map { it.primary.uri })

    // Descending still keeps unknown keys and unknown BPMs at the end.
    val sortedDesc = LibrarySorter.sortGroups(
      groups,
      SortPreference(
        primary = TrackSortField.KEY,
        primaryDirection = SortDirection.DESC,
        secondary = TrackSortField.BPM,
        secondaryDirection = SortDirection.DESC,
      ),
    )
    assertEquals(listOf("u1", "u2", "u5", "u4", "u3"), sortedDesc.map { it.primary.uri })
  }

  @Test
  fun sortGroups_dateAddedMostPlayedRecentlyPlayed() {
    val groups = listOf(
      TrackGroup(track("a", "A", dateAddedSec = 100L, playCount = 5, lastPlayedAtMs = 1_000L)),
      TrackGroup(track("b", "B", dateAddedSec = 300L, playCount = 1, lastPlayedAtMs = 5_000L)),
      TrackGroup(track("c", "C", dateAddedSec = 0L, playCount = 0, lastPlayedAtMs = 0L)),
      TrackGroup(track("d", "D", dateAddedSec = 200L, playCount = 12, lastPlayedAtMs = 3_000L)),
    )

    assertEquals(
      listOf("b", "d", "a", "c"),
      LibrarySorter.sortGroups(groups, SortPreference(TrackSortField.DATE_ADDED, SortDirection.DESC))
        .map { it.primary.uri },
    )
    assertEquals(
      listOf("d", "a", "b", "c"),
      LibrarySorter.sortGroups(groups, SortPreference(TrackSortField.MOST_PLAYED, SortDirection.DESC))
        .map { it.primary.uri },
    )
    assertEquals(
      listOf("b", "d", "a", "c"),
      LibrarySorter.sortGroups(groups, SortPreference(TrackSortField.RECENTLY_PLAYED, SortDirection.DESC))
        .map { it.primary.uri },
    )
  }

  @Test
  fun sortGroups_titleIgnoresLeadingTrackNumbersAndSymbols() {
    val groups = listOf(
      TrackGroup(track("1", "09 - Zebra")),
      TrackGroup(track("2", "# 02 Apple")),
      TrackGroup(track("3", "[Mix] 01 Mango")),
    )
    val sorted = LibrarySorter.sortGroups(groups, SortPreference(TrackSortField.TITLE, SortDirection.ASC))
    assertEquals(listOf("2", "3", "1"), sorted.map { it.primary.uri })
  }

  @Test
  fun groupDuplicates_prefersUserEditedAndPreservesCopies() {
    val raw = listOf(
      track("content://media/external/audio/media/1", "01 - Sunrise (copy)", "DJ Nova", 240_500L),
      track(
        "content://media/external_primary/audio/media/2",
        "Sunrise",
        "DJ Nova",
        241_000L,
        bpm = 124f,
        key = "8A",
        bpmUserEdited = true,
      ),
      track("content://media/external/audio/media/3", "Other Track", "Someone Else", 200_000L),
    )

    val groups = LibrarySorter.groupDuplicates(raw)
    assertEquals(2, groups.size)

    val sunriseGroup = groups.first { it.primary.title.contains("Sunrise") }
    assertEquals("content://media/external_primary/audio/media/2", sunriseGroup.primary.uri)
    assertEquals(1, sunriseGroup.duplicates.size)
    assertEquals(2, sunriseGroup.totalCopies)
  }

  @Test
  fun performance_sorts5000TracksQuickly() {
    val keys = CamelotWheel.ALL_CAMELOT_KEYS
    val tracks = (0 until 5000).map { i ->
      track(
        uri = "u_$i",
        title = "${(i % 20).toString().padStart(2, '0')} - Song ${(i * 37) % 5000}",
        artist = "Artist ${i % 120}",
        durationMs = 180_000L + (i % 180) * 1000L,
        bpm = if (i % 10 == 0) null else 90f + (i % 60),
        key = if (i % 12 == 0) null else keys[i % keys.size],
        dateAddedSec = i.toLong(),
        playCount = i % 25,
      )
    }

    val startNs = System.nanoTime()
    val grouped = LibrarySorter.groupDuplicates(tracks)
    val sorted = LibrarySorter.sortGroups(
      grouped,
      SortPreference(
        primary = TrackSortField.KEY,
        primaryDirection = SortDirection.ASC,
        secondary = TrackSortField.BPM,
        secondaryDirection = SortDirection.ASC,
      ),
    )
    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

    assertTrue("Expected non-empty sorted output", sorted.isNotEmpty())
    assertTrue("Expected 5,000-track group+sort < 1500ms, got ${elapsedMs}ms", elapsedMs < 1500L)
  }
}
