package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "tracks")
data class TrackEntity(
  @PrimaryKey val uri: String,
  val title: String,
  val artist: String,
  val folder: String,
  val durationMs: Long,
  val bpm: Float? = null,
  val musicalKey: String? = null, // Camelot Wheel notation, e.g. "8A", "11B"
  val beatOffsetMs: Long = 0L,    // Saved beatgrid offset
  val lastAnalyzedAt: Long? = null,
  val genre: String? = null,
  val dateAddedSec: Long = 0L,
  val energy: Float? = null,      // 0f..1f perceptual track energy (null = unknown)
  val introEndMs: Long? = null,   // Detected end of intro section in ms
  val outroStartMs: Long? = null, // Detected start of outro section in ms
  val playCount: Int = 0,
  val lastPlayedAtMs: Long = 0L,
  val bpmUserEdited: Boolean = false,
  val keyUserEdited: Boolean = false,
  val isFavorite: Boolean = false,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val name: String,
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "playlist_tracks",
  primaryKeys = ["playlistId", "trackUri"],
  foreignKeys = [
    ForeignKey(
      entity = PlaylistEntity::class,
      parentColumns = ["id"],
      childColumns = ["playlistId"],
      onDelete = ForeignKey.CASCADE,
    ),
    ForeignKey(
      entity = TrackEntity::class,
      parentColumns = ["uri"],
      childColumns = ["trackUri"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [
    Index(value = ["playlistId"]),
    Index(value = ["trackUri"]),
  ],
)
data class PlaylistTrackEntity(
  val playlistId: Long,
  val trackUri: String,
  val position: Int = 0,
  val addedAtMs: Long = System.currentTimeMillis(),
)

data class PlaylistTrackCount(
  val playlistId: Long,
  val trackCount: Int,
)

@Entity(
  tableName = "queue_items",
  foreignKeys = [
    ForeignKey(
      entity = TrackEntity::class,
      parentColumns = ["uri"],
      childColumns = ["trackUri"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [
    Index(value = ["trackUri"]),
    Index(value = ["position"]),
  ],
)
data class QueueItemEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val trackUri: String,
  val position: Int = 0,
  val addedAtMs: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "transition_feedback",
  primaryKeys = ["fromUri", "toUri"],
  indices = [Index(value = ["fromUri"])],
)
data class TransitionFeedbackEntity(
  val fromUri: String,
  val toUri: String,
  val mixedCount: Int = 0,
  val skippedCount: Int = 0,
  val lastUpdatedMs: Long = 0L,
)

@Entity(
  tableName = "hot_cues",
  foreignKeys = [
    ForeignKey(
      entity = TrackEntity::class,
      parentColumns = ["uri"],
      childColumns = ["trackUri"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [
    Index(value = ["trackUri", "slotIndex"], unique = true),
    Index(value = ["trackUri"]),
  ],
)
data class HotCueEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val trackUri: String,
  val slotIndex: Int, // 1..4
  val positionMs: Long,
  val label: String,
  val colorHex: String,
)

@Entity(
  tableName = "saved_loops",
  foreignKeys = [
    ForeignKey(
      entity = TrackEntity::class,
      parentColumns = ["uri"],
      childColumns = ["trackUri"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [
    Index(value = ["trackUri"], unique = true),
  ],
)
data class LoopEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val trackUri: String,
  val inPositionMs: Long,
  val outPositionMs: Long,
  val beatLength: Int? = null, // 1, 2, 4, 8 or null for manual IN/OUT
  val label: String,
)

@Entity(tableName = "sampler_pads")
data class SamplerPadEntity(
  @PrimaryKey val padIndex: Int, // 0..7
  val label: String,
  val localFilePath: String,     // Copied into app-internal filesDir/sampler/
  val colorHex: String,
  val isCustom: Boolean = true,
)

@Entity(tableName = "stem_cache")
data class StemCacheEntity(
  @PrimaryKey val trackUri: String,
  val vocalsPath: String,
  val drumsPath: String,
  val bassPath: String,
  val melodyPath: String,
  val modelName: String,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "session_history")
data class SessionHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val trackUri: String,
  val title: String,
  val artist: String,
  val deckLabel: String,
  val bpm: Float? = null,
  val musicalKey: String? = null,
  val playedAtMs: Long = System.currentTimeMillis(),
)
