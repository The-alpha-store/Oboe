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

  suspend fun scanAndSyncDeviceLibrary(context: Context): Int {
    val scanned = MediaStoreScanner.scanDeviceAudio(context)
    withContext(Dispatchers.IO) {
      if (scanned.isNotEmpty()) {
        val rowIds = dao.insertTracksIgnore(scanned)
        scanned.forEachIndexed { index, track ->
          if (rowIds[index] == -1L) {
            // Track already exists: refresh metadata while preserving BPM/Key/beatgrid analysis.
            dao.updateTrackMetadata(
              uri = track.uri,
              title = track.title,
              artist = track.artist,
              folder = track.folder,
              durationMs = track.durationMs,
            )
          }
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
        existing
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
