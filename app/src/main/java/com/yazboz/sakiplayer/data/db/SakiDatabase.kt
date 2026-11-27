package com.yazboz.sakiplayer.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FavoriteEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        HistoryEntity::class,
        PlayEventEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class SakiDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playlistTrackDao(): PlaylistTrackDao
    abstract fun historyDao(): HistoryDao
    abstract fun playEventDao(): PlayEventDao

    companion object {
        /**
         * v1 -> v2: play_events tablosu (istatistik). Kullanıcı verisi korunur;
         * mevcut history kayıtları başlangıç verisi olarak taşınır (her şarkı
         * için son çalma zamanı tek bir dinleme olayı sayılır).
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `play_events` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`trackId` INTEGER NOT NULL, " +
                        "`playedAt` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_play_events_trackId` ON `play_events` (`trackId`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_play_events_playedAt` ON `play_events` (`playedAt`)",
                )
                db.execSQL(
                    "INSERT INTO play_events (trackId, playedAt) " +
                        "SELECT trackId, lastPlayedAt FROM history",
                )
            }
        }

        /**
         * v2 -> v3: çalma listesi sırası. `position` eklenir ve mevcut kayıtlar
         * eklenme zamanına göre 0..n-1 olarak numaralandırılır; böylece kullanıcı
         * listeleri eski sırasıyla görünmeye devam eder.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `playlist_tracks` " +
                        "ADD COLUMN `position` INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "UPDATE `playlist_tracks` SET `position` = (" +
                        "SELECT COUNT(*) FROM `playlist_tracks` AS p " +
                        "WHERE p.`playlistId` = `playlist_tracks`.`playlistId` AND (" +
                        "p.`addedAt` < `playlist_tracks`.`addedAt` OR (" +
                        "p.`addedAt` = `playlist_tracks`.`addedAt` AND " +
                        "p.`trackId` < `playlist_tracks`.`trackId`)))",
                )
            }
        }

        fun build(context: Context): SakiDatabase =
            Room.databaseBuilder(context, SakiDatabase::class.java, "saki.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
