package com.veritas.musicplayer.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import java.io.File

@Database(
    entities = [
        AlbumEntity::class,
        SongEntity::class,
        ArtistEntity::class,
        GenreEntity::class,
        SongArtistCrossRef::class,
        SongGenreCrossRef::class,
        ListenEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        QueueItemEntity::class,
        PlaybackStateEntity::class,
        EqPresetEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun albumDao(): AlbumDao
    abstract fun artistDao(): ArtistDao
    abstract fun genreDao(): GenreDao
    abstract fun listenDao(): ListenDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun queueDao(): QueueDao
    abstract fun eqPresetDao(): EqPresetDao
    abstract fun exportDao(): ExportDao
    abstract fun statsDao(): StatsDao

    companion object {
        const val DB_NAME = "music_player.db"
        const val BACKUP_DB_NAME = "music_player_pre_migration.db"

        /**
         * Ordered list of schema migrations.
         * Never use fallbackToDestructiveMigration().
         */
        val MIGRATIONS: Array<Migration> = emptyArray()

        fun build(context: Context): MusicDatabase {
            backupIfMigrationNeeded(context)
            return Room.databaseBuilder(
                context.applicationContext,
                MusicDatabase::class.java,
                DB_NAME,
            )
                .addMigrations(*MIGRATIONS)
                .build()
        }

        /**
         * Copies the database file once before a schema migration (Section 5.1.7).
         * Only the latest pre-migration copy is kept.
         */
        internal fun backupIfMigrationNeeded(
            context: Context,
            targetVersion: Int = 1,
        ) {
            val dbFile = context.getDatabasePath(DB_NAME)
            if (!dbFile.exists() || targetVersion <= 1) return
            val backupFile = File(dbFile.parentFile, BACKUP_DB_NAME)
            dbFile.copyTo(backupFile, overwrite = true)
            // Also copy WAL/SHM if present? Better: checkpoint before backup or copy main db.
        }

        fun preMigrationBackupFile(context: Context): File =
            File(context.getDatabasePath(DB_NAME).parentFile, BACKUP_DB_NAME)
    }
}
