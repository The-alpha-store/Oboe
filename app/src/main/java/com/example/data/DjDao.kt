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
    SET title = :title, artist = :artist, folder = :folder, durationMs = :durationMs
    WHERE uri = :uri
    """
  )
  suspend fun updateTrackMetadata(
    uri: String,
    title: String,
    artist: String,
    folder: String,
    durationMs: Long,
  )

  @Query(
    """
    UPDATE tracks
    SET bpm = :bpm, musicalKey = :musicalKey, beatOffsetMs = :beatOffsetMs, lastAnalyzedAt = :analyzedAt
    WHERE uri = :uri
    """
  )
  suspend fun updateTrackAnalysis(
    uri: String,
    bpm: Float?,
    musicalKey: String?,
    beatOffsetMs: Long,
    analyzedAt: Long,
  )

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
}
