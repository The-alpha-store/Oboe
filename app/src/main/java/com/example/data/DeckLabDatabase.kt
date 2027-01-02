package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    TrackEntity::class,
    PlaylistEntity::class,
    PlaylistTrackEntity::class,
    QueueItemEntity::class,
    TransitionFeedbackEntity::class,
    HotCueEntity::class,
    LoopEntity::class,
    SamplerPadEntity::class,
    StemCacheEntity::class,
    SessionHistoryEntity::class,
  ],
  version = 5,
  exportSchema = false,
)
abstract class DeckLabDatabase : RoomDatabase() {
  abstract fun djDao(): DjDao

  companion object {
    @Volatile private var INSTANCE: DeckLabDatabase? = null

    private val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sampler_pads` (
              `padIndex` INTEGER NOT NULL,
              `label` TEXT NOT NULL,
              `localFilePath` TEXT NOT NULL,
              `colorHex` TEXT NOT NULL,
              `isCustom` INTEGER NOT NULL,
              PRIMARY KEY(`padIndex`)
            )
            """.trimIndent()
          )
        }
      }

    private val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `stem_cache` (
              `trackUri` TEXT NOT NULL,
              `vocalsPath` TEXT NOT NULL,
              `drumsPath` TEXT NOT NULL,
              `bassPath` TEXT NOT NULL,
              `melodyPath` TEXT NOT NULL,
              `modelName` TEXT NOT NULL,
              `createdAt` INTEGER NOT NULL,
              PRIMARY KEY(`trackUri`)
            )
            """.trimIndent()
          )
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `session_history` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `trackUri` TEXT NOT NULL,
              `title` TEXT NOT NULL,
              `artist` TEXT NOT NULL,
              `deckLabel` TEXT NOT NULL,
              `bpm` REAL,
              `musicalKey` TEXT,
              `playedAtMs` INTEGER NOT NULL
            )
            """.trimIndent()
          )
        }
      }

    private val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE `tracks` ADD COLUMN `genre` TEXT")
          db.execSQL("ALTER TABLE `tracks` ADD COLUMN `dateAddedSec` INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE `tracks` ADD COLUMN `energy` REAL")
          db.execSQL("ALTER TABLE `tracks` ADD COLUMN `introEndMs` INTEGER")
          db.execSQL("ALTER TABLE `tracks` ADD COLUMN `outroStartMs` INTEGER")
          db.execSQL("ALTER TABLE `tracks` ADD COLUMN `playCount` INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE `tracks` ADD COLUMN `lastPlayedAtMs` INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE `tracks` ADD COLUMN `bpmUserEdited` INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE `tracks` ADD COLUMN `keyUserEdited` INTEGER NOT NULL DEFAULT 0")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `transition_feedback` (
              `fromUri` TEXT NOT NULL,
              `toUri` TEXT NOT NULL,
              `mixedCount` INTEGER NOT NULL DEFAULT 0,
              `skippedCount` INTEGER NOT NULL DEFAULT 0,
              `lastUpdatedMs` INTEGER NOT NULL DEFAULT 0,
              PRIMARY KEY(`fromUri`, `toUri`)
            )
            """.trimIndent()
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_transition_feedback_fromUri` ON `transition_feedback` (`fromUri`)"
          )
        }
      }

    private val MIGRATION_4_5 =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE `tracks` ADD COLUMN `isFavorite` INTEGER NOT NULL DEFAULT 0")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `playlists` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `name` TEXT NOT NULL,
              `createdAtMs` INTEGER NOT NULL
            )
            """.trimIndent()
          )
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `playlist_tracks` (
              `playlistId` INTEGER NOT NULL,
              `trackUri` TEXT NOT NULL,
              `position` INTEGER NOT NULL DEFAULT 0,
              `addedAtMs` INTEGER NOT NULL DEFAULT 0,
              PRIMARY KEY(`playlistId`, `trackUri`),
              FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
              FOREIGN KEY(`trackUri`) REFERENCES `tracks`(`uri`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_tracks_playlistId` ON `playlist_tracks` (`playlistId`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_tracks_trackUri` ON `playlist_tracks` (`trackUri`)")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `queue_items` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `trackUri` TEXT NOT NULL,
              `position` INTEGER NOT NULL DEFAULT 0,
              `addedAtMs` INTEGER NOT NULL DEFAULT 0,
              FOREIGN KEY(`trackUri`) REFERENCES `tracks`(`uri`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_queue_items_trackUri` ON `queue_items` (`trackUri`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_queue_items_position` ON `queue_items` (`position`)")
        }
      }

    fun getInstance(context: Context): DeckLabDatabase {
      return INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                DeckLabDatabase::class.java,
                "decklab_library.db",
              )
              .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
              .build()
              .also { INSTANCE = it }
        }
    }
  }
}
