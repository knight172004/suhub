package com.suhub.app

import android.content.Context
import com.suhub.app.db.QueueRepository
import com.suhub.app.db.SuhubDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors

/** The persisted queue as rows in the Room database, behind the same calls Queue already makes. */
object QueueStore {
    private val writer = Executors.newSingleThreadExecutor { r ->
        Thread(r, "suhub-queue-store").apply { isDaemon = true }
    }

    fun load(context: Context, lane: Lane = Lane.APP): QueueState {
        return try {
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { QueueRepository(SuhubDb.get(app)).load(lane) }
        } catch (_: Throwable) {
            QueueState()
        }
    }

    /** Saved in order on one background thread so a queue tap never blocks the UI thread. */
    fun save(context: Context, state: QueueState, lane: Lane = Lane.APP) {
        val app = context.applicationContext
        writer.execute {
            try {
                runBlocking(Dispatchers.IO) { QueueRepository(SuhubDb.get(app)).save(state, lane) }
            } catch (_: Throwable) {
            }
        }
    }
}
