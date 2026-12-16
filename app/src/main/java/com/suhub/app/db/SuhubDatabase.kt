package com.suhub.app.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** The app's one Room database: queue tasks, download history, browser data and playlists. */
@Database(
    entities = [
        QueueTaskEntity::class,
        KvEntity::class,
        DownloadHistoryEntity::class,
        BrowserHistoryEntity::class,
        BookmarkEntity::class,
        SiteEntity::class,
        SessionTabEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SuhubDatabase : RoomDatabase() {
    abstract fun queueDao(): QueueTaskDao
    abstract fun kvDao(): KvDao
    abstract fun historyDao(): DownloadHistoryDao
    abstract fun browserDao(): BrowserDao
    abstract fun playlistDao(): PlaylistDao
}

/** One database per process; the first open imports the old JSON stores before anything reads. */
object SuhubDb {
    const val NAME = "suhub.db"
    const val KEY_PAUSED = "queue_paused"

    @Volatile
    private var instance: SuhubDatabase? = null

    @Synchronized
    fun get(context: Context): SuhubDatabase {
        instance?.let { return it }
        val app = context.applicationContext
        FieldCryptoHolder.init(app)
        val db = open(app)
        try {
            runBlocking(Dispatchers.IO) { LegacyMigrator(app.filesDir, db).run() }
        } catch (_: Throwable) {
            // The old files stay where they are and the next open tries the import again.
        }
        instance = db
        return db
    }

    private fun open(app: Context): SuhubDatabase {
        val db = Room.databaseBuilder(app, SuhubDatabase::class.java, NAME)
            .fallbackToDestructiveMigration()
            .build()
        return try {
            runBlocking(Dispatchers.IO) { db.kvDao().get("opened") }
            db
        } catch (_: Throwable) {
            try {
                db.close()
            } catch (_: Throwable) {
            }
            try {
                app.deleteDatabase(NAME)
            } catch (_: Throwable) {
            }
            Room.databaseBuilder(app, SuhubDatabase::class.java, NAME)
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}
