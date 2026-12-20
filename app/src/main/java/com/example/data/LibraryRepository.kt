package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Single source of truth coordinating MediaStore scans and Room offline persistence.
 * Keeps previously computed BPM, musicalKey, beatOffsetMs, hot cues, and loops intact.
 */
class LibraryRepository(private val dao: DjDao) {
  val allTracks: Flow<List<TrackEntity>> = dao.observeAllTracks()

  private fun dedupKey(track: TrackEntity): String =
    "${track.title.trim().lowercase()}|${track.artist.trim().lowercase()}|${track.durationMs / 1000L}"

  suspend fun deduplicateTracks(): Int =
    withContext(Dispatchers.IO) {
      val all = dao.getAllTracksOnce()
      if (all.size <= 1) return@withContext 0
      val groups = all.groupBy { dedupKey(it) }
      val toDelete = ArrayList<String>()
      for ((_, list) in groups) {
        if (list.size <= 1) continue
        // Keep analyzed tracks first, then prefer external_primary URIs, else first entry.
        val keeper =
          list.maxWithOrNull(
            compareBy<TrackEntity>(
              { if (it.lastAnalyzedAt != null) 1 else 0 },
              { if (it.uri.contains("external_primary")) 1 else 0 },
              { it.uri.length },
            )
          ) ?: list.first()
        for (item in list) {
          if (item.uri != keeper.uri) {
            toDelete.add(item.uri)
          }
        }
      }
      if (toDelete.isNotEmpty()) {
        // Delete in safe SQLite parameter chunks (<= 500 per query).
        toDelete.chunked(500).forEach { chunk ->
          dao.deleteTracksByUris(chunk)
        }
      }
      toDelete.size
    }

  suspend fun scanAndSyncDeviceLibrary(context: Context): Int {
    val scanned = MediaStoreScanner.scanDeviceAudio(context)
    withContext(Dispatchers.IO) {
      deduplicateTracks()
      if (scanned.isNotEmpty()) {
        val existingByKey = dao.getAllTracksOnce().associateBy { dedupKey(it) }.toMutableMap()
        val toInsert = ArrayList<TrackEntity>()
        for (track in scanned) {
          val key = dedupKey(track)
          val existing = existingByKey[key]
          if (existing == null) {
            toInsert.add(track)
            existingByKey[key] = track
          } else {
            // Refresh metadata on existing canonical URI without inserting a duplicate.
            dao.updateTrackMetadata(
              uri = existing.uri,
              title = track.title,
              artist = track.artist,
              folder = track.folder,
              durationMs = track.durationMs,
            )
          }
        }
        if (toInsert.isNotEmpty()) {
          dao.insertTracksIgnore(toInsert)
        }
      }
    }
    return scanned.size
  }

  suspend fun ensureTrackRecord(
    uri: String,
    title: String,
    durationMs: Long,
    artist: String = "Local File",
    folder: String = "Files",
  ): TrackEntity {
    return withContext(Dispatchers.IO) {
      val existing = dao.getTrackByUri(uri)
      if (existing != null) {
        if ((existing.title == "Loading…" && title != "Loading…") ||
          (existing.durationMs == 0L && durationMs > 0L)
        ) {
          dao.updateTrackMetadata(
            uri = uri,
            title = if (title != "Loading…") title else existing.title,
            artist = if (existing.artist == "Local File" && artist != "Local File") artist else existing.artist,
            folder = existing.folder,
            durationMs = if (durationMs > 0L) durationMs else existing.durationMs,
          )
          dao.getTrackByUri(uri) ?: existing
        } else {
          existing
        }
      } else {
        val created =
          TrackEntity(
            uri = uri,
            title = title,
            artist = artist,
            folder = folder,
            durationMs = durationMs,
          )
        dao.insertTrackIgnore(created)
        dao.getTrackByUri(uri) ?: created
      }
    }
  }

  suspend fun saveAnalysis(
    uri: String,
    bpm: Float?,
    musicalKey: String?,
    beatOffsetMs: Long,
  ) {
    withContext(Dispatchers.IO) {
      dao.updateTrackAnalysis(
        uri = uri,
        bpm = bpm,
        musicalKey = musicalKey,
        beatOffsetMs = beatOffsetMs,
        analyzedAt = System.currentTimeMillis(),
      )
    }
  }

  suspend fun getHotCues(trackUri: String): List<HotCueEntity> =
    withContext(Dispatchers.IO) { dao.getHotCuesForTrack(trackUri) }

  suspend fun setHotCue(
    trackUri: String,
    slotIndex: Int,
    positionMs: Long,
    colorHex: String,
  ): List<HotCueEntity> =
    withContext(Dispatchers.IO) {
      dao.upsertHotCue(
        HotCueEntity(
          trackUri = trackUri,
          slotIndex = slotIndex,
          positionMs = positionMs,
          label = "C$slotIndex",
          colorHex = colorHex,
        )
      )
      dao.getHotCuesForTrack(trackUri)
    }

  suspend fun clearHotCue(trackUri: String, slotIndex: Int): List<HotCueEntity> =
    withContext(Dispatchers.IO) {
      dao.deleteHotCue(trackUri, slotIndex)
      dao.getHotCuesForTrack(trackUri)
    }

  suspend fun getSavedLoop(trackUri: String): LoopEntity? =
    withContext(Dispatchers.IO) { dao.getLoopForTrack(trackUri) }

  suspend fun saveLoop(loop: LoopEntity) {
    withContext(Dispatchers.IO) { dao.upsertLoop(loop) }
  }

  suspend fun clearSavedLoop(trackUri: String) {
    withContext(Dispatchers.IO) { dao.deleteLoopForTrack(trackUri) }
  }

  val samplerPads: Flow<List<SamplerPadEntity>> = dao.observeSamplerPads()

  suspend fun getSamplerPads(): List<SamplerPadEntity> =
    withContext(Dispatchers.IO) { dao.getSamplerPads() }

  suspend fun saveSamplerPad(pad: SamplerPadEntity) {
    withContext(Dispatchers.IO) { dao.upsertSamplerPad(pad) }
  }

  suspend fun deleteSamplerPad(padIndex: Int) {
    withContext(Dispatchers.IO) { dao.deleteSamplerPad(padIndex) }
  }

  // ---- Phase 5: 4-Stem Cache & Session History ----

  suspend fun getStemCache(trackUri: String): StemCacheEntity? =
    withContext(Dispatchers.IO) { dao.getStemCache(trackUri) }

  suspend fun saveStemCache(cache: StemCacheEntity) {
    withContext(Dispatchers.IO) { dao.upsertStemCache(cache) }
  }

  val sessionHistory: Flow<List<SessionHistoryEntity>> = dao.observeSessionHistory()

  suspend fun logSessionPlay(entry: SessionHistoryEntity) {
    withContext(Dispatchers.IO) { dao.insertSessionHistory(entry) }
  }

  suspend fun clearSessionHistory() {
    withContext(Dispatchers.IO) { dao.clearSessionHistory() }
  }
}
