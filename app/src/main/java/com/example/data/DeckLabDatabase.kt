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
    HotCueEntity::class,
    LoopEntity::class,
    SamplerPadEntity::class,
    StemCacheEntity::class,
    SessionHistoryEntity::class,
  ],
  version = 3,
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

    fun getInstance(context: Context): DeckLabDatabase {
      return INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                DeckLabDatabase::class.java,
                "decklab_library.db",
              )
              .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
              .build()
              .also { INSTANCE = it }
        }
    }
  }
}
