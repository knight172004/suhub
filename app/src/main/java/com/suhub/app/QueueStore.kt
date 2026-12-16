package com.suhub.app

import android.content.Context
import com.suhub.app.db.QueueRepository
import com.suhub.app.db.SuhubDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** The persisted queue as rows in the Room database, behind the same calls Queue already makes. */
object QueueStore {
    fun load(context: Context): QueueState {
        return try {
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { QueueRepository(SuhubDb.get(app)).load() }
        } catch (_: Throwable) {
            QueueState()
        }
    }

    fun save(context: Context, state: QueueState) {
        try {
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { QueueRepository(SuhubDb.get(app)).save(state) }
        } catch (_: Throwable) {
        }
    }
}
