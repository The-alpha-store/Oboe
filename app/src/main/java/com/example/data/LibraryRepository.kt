package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Single source of truth coordinating MediaStore scans and Room offline persistence.
 * Keeps user-edited BPM/Key, automated analysis, energy/intro/outro, play stats,
 * transition learning feedback, hot cues, and loops intact.
 */
class LibraryRepository(private val dao: DjDao) {
  val allTracks: Flow<List<TrackEntity>> = dao.observeAllTracks()
  val analyzedCount: Flow<Int> = dao.observeAnalyzedCount()
  val transitionFeedback: Flow<List<TransitionFeedbackEntity>> = dao.observeAllTransitionFeedback()

  /**
   * Syncs MediaStore audio files into Room without deleting duplicate copies (duplicates are
   * grouped cleanly in the UI so no local file reference is lost) and without overwriting any
   * user-edited BPM/Key or prior analysis.
   */
  suspend fun scanAndSyncDeviceLibrary(context: Context): Int {
    val scanned = MediaStoreScanner.scanDeviceAudio(context)
    withContext(Dispatchers.IO) {
      if (scanned.isNotEmpty()) {
        val existingByUri = dao.getAllTracksOnce().associateBy { it.uri }
        val toInsert = ArrayList<TrackEntity>()
        for (track in scanned) {
          val existing = existingByUri[track.uri]
          if (existing == null) {
            toInsert.add(track)
          } else {
            val metadataChanged =
              existing.title != track.title ||
                existing.artist != track.artist ||
                existing.folder != track.folder ||
                existing.durationMs != track.durationMs ||
                (existing.genre == null && track.genre != null) ||
                (existing.dateAddedSec == 0L && track.dateAddedSec > 0L)
            if (metadataChanged) {
              dao.updateTrackMetadata(
                uri = existing.uri,
                title = track.title,
                artist = track.artist,
                folder = track.folder,
                durationMs = track.durationMs,
                genre = track.genre,
                dateAddedSec = track.dateAddedSec,
              )
            }
          }
        }
        if (toInsert.isNotEmpty()) {
          toInsert.chunked(500).forEach { chunk ->
            dao.insertTracksIgnore(chunk)
          }
        }
      }
    }
    return scanned.size
  }

  suspend fun getUnanalyzedTracks(limit: Int = 500): List<TrackEntity> =
    withContext(Dispatchers.IO) { dao.getUnanalyzedTracks(limit) }

  suspend fun getTrackByUri(uri: String): TrackEntity? =
    withContext(Dispatchers.IO) { dao.getTrackByUri(uri) }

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
            dateAddedSec = System.currentTimeMillis() / 1000L,
          )
        dao.insertTrackIgnore(created)
        dao.getTrackByUri(uri) ?: created
      }
    }
  }

  /**
   * Persists automated DSP analysis results. Respects bpmUserEdited and keyUserEdited flags
   * in SQL so user edits are NEVER overwritten.
   */
  suspend fun saveAnalysis(
    uri: String,
    bpm: Float?,
    musicalKey: String?,
    beatOffsetMs: Long,
    energy: Float? = null,
    introEndMs: Long? = null,
    outroStartMs: Long? = null,
  ) {
    withContext(Dispatchers.IO) {
      dao.updateTrackAnalysisSafe(
        uri = uri,
        bpm = bpm,
        musicalKey = musicalKey,
        beatOffsetMs = beatOffsetMs,
        energy = energy,
        introEndMs = introEndMs,
        outroStartMs = outroStartMs,
        analyzedAt = System.currentTimeMillis(),
      )
    }
  }

  suspend fun saveUserBpm(uri: String, bpm: Float?) {
    withContext(Dispatchers.IO) { dao.updateUserBpm(uri, bpm) }
  }

  suspend fun saveUserKey(uri: String, musicalKey: String?) {
    withContext(Dispatchers.IO) { dao.updateUserKey(uri, musicalKey) }
  }

  suspend fun recordTrackPlayed(uri: String, playedAtMs: Long = System.currentTimeMillis()) {
    withContext(Dispatchers.IO) { dao.recordTrackPlayed(uri, playedAtMs) }
  }

  suspend fun recordTransitionMixed(fromUri: String, toUri: String) {
    if (fromUri == toUri || fromUri.isBlank() || toUri.isBlank()) return
    withContext(Dispatchers.IO) {
      val prev = dao.getTransitionFeedback(fromUri, toUri)
      dao.upsertTransitionFeedback(
        TransitionFeedbackEntity(
          fromUri = fromUri,
          toUri = toUri,
          mixedCount = (prev?.mixedCount ?: 0) + 1,
          skippedCount = prev?.skippedCount ?: 0,
          lastUpdatedMs = System.currentTimeMillis(),
        )
      )
    }
  }

  suspend fun recordTransitionSkipped(fromUri: String, toUri: String) {
    if (fromUri == toUri || fromUri.isBlank() || toUri.isBlank()) return
    withContext(Dispatchers.IO) {
      val prev = dao.getTransitionFeedback(fromUri, toUri)
      dao.upsertTransitionFeedback(
        TransitionFeedbackEntity(
          fromUri = fromUri,
          toUri = toUri,
          mixedCount = prev?.mixedCount ?: 0,
          skippedCount = (prev?.skippedCount ?: 0) + 1,
          lastUpdatedMs = System.currentTimeMillis(),
        )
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

  // ---- Stage 5: Favourites, Playlists & Next-Up Queue ----

  suspend fun setTrackFavorite(uri: String, isFavorite: Boolean) {
    withContext(Dispatchers.IO) { dao.setTrackFavorite(uri, isFavorite) }
  }

  val playlists: Flow<List<PlaylistEntity>> = dao.observePlaylists()
  val playlistTrackCounts: Flow<List<PlaylistTrackCount>> = dao.observePlaylistTrackCounts()

  fun observeTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>> =
    dao.observeTracksForPlaylist(playlistId)

  suspend fun createPlaylist(name: String): Long? {
    val clean = name.trim()
    if (clean.isEmpty()) return null
    return withContext(Dispatchers.IO) { dao.insertPlaylist(PlaylistEntity(name = clean)) }
  }

  suspend fun renamePlaylist(playlistId: Long, newName: String) {
    val clean = newName.trim()
    if (clean.isEmpty()) return
    withContext(Dispatchers.IO) { dao.renamePlaylist(playlistId, clean) }
  }

  suspend fun deletePlaylist(playlistId: Long) {
    withContext(Dispatchers.IO) { dao.deletePlaylist(playlistId) }
  }

  suspend fun addTrackToPlaylist(playlistId: Long, trackUri: String): Boolean =
    withContext(Dispatchers.IO) {
      val pos = dao.nextPlaylistPosition(playlistId)
      dao.insertPlaylistTrack(PlaylistTrackEntity(playlistId = playlistId, trackUri = trackUri, position = pos)) != -1L
    }

  suspend fun removeTrackFromPlaylist(playlistId: Long, trackUri: String) {
    withContext(Dispatchers.IO) { dao.removeTrackFromPlaylist(playlistId, trackUri) }
  }

  val queueItems: Flow<List<QueueItemEntity>> = dao.observeQueueItems()

  suspend fun enqueueTrack(trackUri: String) {
    withContext(Dispatchers.IO) {
      val current = dao.getQueueItemsOnce()
      val nextPos = (current.maxOfOrNull { it.position } ?: -1) + 1
      dao.insertQueueItem(QueueItemEntity(trackUri = trackUri, position = nextPos))
    }
  }

  suspend fun enqueueTrackNext(trackUri: String) {
    withContext(Dispatchers.IO) {
      val current = dao.getQueueItemsOnce()
      val minPos = current.minOfOrNull { it.position } ?: 0
      dao.insertQueueItem(QueueItemEntity(trackUri = trackUri, position = minPos - 1))
    }
  }

  suspend fun removeQueueItem(id: Long) {
    withContext(Dispatchers.IO) { dao.deleteQueueItem(id) }
  }

  suspend fun moveQueueItem(id: Long, moveUp: Boolean) {
    withContext(Dispatchers.IO) {
      val items = dao.getQueueItemsOnce().toMutableList()
      val idx = items.indexOfFirst { it.id == id }
      if (idx == -1) return@withContext
      val swapIdx = if (moveUp) idx - 1 else idx + 1
      if (swapIdx !in items.indices) return@withContext
      val tmp = items[idx]
      items[idx] = items[swapIdx]
      items[swapIdx] = tmp
      items.forEachIndexed { i, item ->
        if (item.position != i) {
          dao.updateQueueItemPosition(item.id, i)
        }
      }
    }
  }

  suspend fun clearQueue() {
    withContext(Dispatchers.IO) { dao.clearQueue() }
  }
}
