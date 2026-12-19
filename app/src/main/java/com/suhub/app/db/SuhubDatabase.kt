package com.suhub.app.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 3,
    exportSchema = false
)
abstract class SuhubDatabase : RoomDatabase() {
    companion object {
        /** Adds the sealed host-scoped session headers column without touching existing rows. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE queue_tasks ADD COLUMN authHeaders TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Adds the lane column; every row that already exists belongs to the app lane. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE queue_tasks ADD COLUMN lane TEXT NOT NULL DEFAULT 'app'")
            }
        }
    }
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
    const val KEY_PAUSED_BROWSER = "browser_queue_paused"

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

    private fun builder(app: Context): SuhubDatabase = Room.databaseBuilder(app, SuhubDatabase::class.java, NAME)
        .addMigrations(SuhubDatabase.MIGRATION_1_2, SuhubDatabase.MIGRATION_2_3)
        .fallbackToDestructiveMigration()
        .build()

    private fun open(app: Context): SuhubDatabase {
        val db = builder(app)
        return try {
            runBlocking(Dispatchers.IO) { db.kvDao().get("opened") }
            db
        } catch (_: Throwable) {
            try {
                db.close()
            } catch (_: Throwable) {
            }
            try {
                val dbFile = app.getDatabasePath(NAME)
                if (dbFile.exists()) {
                    dbFile.renameTo(java.io.File(dbFile.parentFile, NAME + ".broken-" + System.currentTimeMillis()))
                }
            } catch (_: Throwable) {
            }
            builder(app)
        }
    }
}
