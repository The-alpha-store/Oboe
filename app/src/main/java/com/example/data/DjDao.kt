package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DjDao {
  @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
  fun observeAllTracks(): Flow<List<TrackEntity>>

  @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
  suspend fun getAllTracksOnce(): List<TrackEntity>

  @Query("SELECT * FROM tracks WHERE lastAnalyzedAt IS NULL ORDER BY dateAddedSec DESC LIMIT :limit")
  suspend fun getUnanalyzedTracks(limit: Int): List<TrackEntity>

  @Query("SELECT COUNT(*) FROM tracks WHERE lastAnalyzedAt IS NOT NULL")
  fun observeAnalyzedCount(): Flow<Int>

  @Query("DELETE FROM tracks WHERE uri IN (:uris)")
  suspend fun deleteTracksByUris(uris: List<String>)

  @Query("SELECT * FROM tracks WHERE uri = :uri LIMIT 1")
  suspend fun getTrackByUri(uri: String): TrackEntity?

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertTrackIgnore(track: TrackEntity): Long

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertTracksIgnore(tracks: List<TrackEntity>): List<Long>

  @Query(
    """
    UPDATE tracks
    SET title = :title,
        artist = :artist,
        folder = :folder,
        durationMs = :durationMs,
        genre = COALESCE(:genre, genre),
        dateAddedSec = CASE WHEN :dateAddedSec > 0 THEN :dateAddedSec ELSE dateAddedSec END
    WHERE uri = :uri
    """
  )
  suspend fun updateTrackMetadata(
    uri: String,
    title: String,
    artist: String,
    folder: String,
    durationMs: Long,
    genre: String? = null,
    dateAddedSec: Long = 0L,
  )

  /**
   * Saves automated DSP analysis WITHOUT ever overwriting user-edited BPM or Key.
   */
  @Query(
    """
    UPDATE tracks
    SET bpm = CASE WHEN bpmUserEdited = 1 THEN bpm ELSE :bpm END,
        musicalKey = CASE WHEN keyUserEdited = 1 THEN musicalKey ELSE :musicalKey END,
        beatOffsetMs = CASE WHEN bpmUserEdited = 1 THEN beatOffsetMs ELSE :beatOffsetMs END,
        energy = :energy,
        introEndMs = :introEndMs,
        outroStartMs = :outroStartMs,
        lastAnalyzedAt = :analyzedAt
    WHERE uri = :uri
    """
  )
  suspend fun updateTrackAnalysisSafe(
    uri: String,
    bpm: Float?,
    musicalKey: String?,
    beatOffsetMs: Long,
    energy: Float?,
    introEndMs: Long?,
    outroStartMs: Long?,
    analyzedAt: Long,
  )

  @Query("UPDATE tracks SET bpm = :bpm, bpmUserEdited = 1 WHERE uri = :uri")
  suspend fun updateUserBpm(uri: String, bpm: Float?)

  @Query("UPDATE tracks SET musicalKey = :musicalKey, keyUserEdited = 1 WHERE uri = :uri")
  suspend fun updateUserKey(uri: String, musicalKey: String?)

  @Query(
    """
    UPDATE tracks
    SET playCount = playCount + 1, lastPlayedAtMs = :playedAtMs
    WHERE uri = :uri
    """
  )
  suspend fun recordTrackPlayed(uri: String, playedAtMs: Long)

  // ---- Transition learning feedback ----

  @Query("SELECT * FROM transition_feedback")
  fun observeAllTransitionFeedback(): Flow<List<TransitionFeedbackEntity>>

  @Query("SELECT * FROM transition_feedback WHERE fromUri = :fromUri AND toUri = :toUri LIMIT 1")
  suspend fun getTransitionFeedback(fromUri: String, toUri: String): TransitionFeedbackEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertTransitionFeedback(feedback: TransitionFeedbackEntity)

  @Query("SELECT * FROM hot_cues WHERE trackUri = :trackUri ORDER BY slotIndex ASC")
  fun observeHotCuesForTrack(trackUri: String): Flow<List<HotCueEntity>>

  @Query("SELECT * FROM hot_cues WHERE trackUri = :trackUri ORDER BY slotIndex ASC")
  suspend fun getHotCuesForTrack(trackUri: String): List<HotCueEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertHotCue(cue: HotCueEntity)

  @Query("DELETE FROM hot_cues WHERE trackUri = :trackUri AND slotIndex = :slotIndex")
  suspend fun deleteHotCue(trackUri: String, slotIndex: Int)

  @Query("SELECT * FROM saved_loops WHERE trackUri = :trackUri LIMIT 1")
  suspend fun getLoopForTrack(trackUri: String): LoopEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertLoop(loop: LoopEntity)

  @Query("DELETE FROM saved_loops WHERE trackUri = :trackUri")
  suspend fun deleteLoopForTrack(trackUri: String)

  @Query("SELECT * FROM sampler_pads ORDER BY padIndex ASC")
  fun observeSamplerPads(): Flow<List<SamplerPadEntity>>

  @Query("SELECT * FROM sampler_pads ORDER BY padIndex ASC")
  suspend fun getSamplerPads(): List<SamplerPadEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSamplerPad(pad: SamplerPadEntity)

  @Query("DELETE FROM sampler_pads WHERE padIndex = :padIndex")
  suspend fun deleteSamplerPad(padIndex: Int)

  @Query("SELECT * FROM stem_cache WHERE trackUri = :trackUri LIMIT 1")
  suspend fun getStemCache(trackUri: String): StemCacheEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertStemCache(cache: StemCacheEntity)

  @Query("SELECT * FROM session_history ORDER BY playedAtMs DESC LIMIT 100")
  fun observeSessionHistory(): Flow<List<SessionHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSessionHistory(entry: SessionHistoryEntity)

  @Query("DELETE FROM session_history")
  suspend fun clearSessionHistory()

  // ---- Stage 5: Favourites ----

  @Query("UPDATE tracks SET isFavorite = :isFavorite WHERE uri = :uri")
  suspend fun setTrackFavorite(uri: String, isFavorite: Boolean)

  // ---- Stage 5: Playlists ----

  @Query("SELECT * FROM playlists ORDER BY createdAtMs DESC")
  fun observePlaylists(): Flow<List<PlaylistEntity>>

  @Query("SELECT playlistId, COUNT(*) AS trackCount FROM playlist_tracks GROUP BY playlistId")
  fun observePlaylistTrackCounts(): Flow<List<PlaylistTrackCount>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPlaylist(playlist: PlaylistEntity): Long

  @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
  suspend fun renamePlaylist(playlistId: Long, name: String)

  @Query("DELETE FROM playlists WHERE id = :playlistId")
  suspend fun deletePlaylist(playlistId: Long)

  @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
  suspend fun nextPlaylistPosition(playlistId: Long): Int

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertPlaylistTrack(entry: PlaylistTrackEntity): Long

  @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackUri = :trackUri")
  suspend fun removeTrackFromPlaylist(playlistId: Long, trackUri: String)

  @Query(
    """
    SELECT t.* FROM tracks t
    INNER JOIN playlist_tracks pt ON t.uri = pt.trackUri
    WHERE pt.playlistId = :playlistId
    ORDER BY pt.position ASC, pt.addedAtMs ASC
    """
  )
  fun observeTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

  @Query("SELECT trackUri FROM playlist_tracks WHERE playlistId = :playlistId")
  suspend fun getTrackUrisForPlaylist(playlistId: Long): List<String>

  // ---- Stage 5: Next-Up Queue ----

  @Query("SELECT * FROM queue_items ORDER BY position ASC, addedAtMs ASC, id ASC")
  fun observeQueueItems(): Flow<List<QueueItemEntity>>

  @Query("SELECT * FROM queue_items ORDER BY position ASC, addedAtMs ASC, id ASC")
  suspend fun getQueueItemsOnce(): List<QueueItemEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertQueueItem(item: QueueItemEntity): Long

  @Query("UPDATE queue_items SET position = :position WHERE id = :id")
  suspend fun updateQueueItemPosition(id: Long, position: Int)

  @Query("DELETE FROM queue_items WHERE id = :id")
  suspend fun deleteQueueItem(id: Long)

  @Query("DELETE FROM queue_items")
  suspend fun clearQueue()
}
