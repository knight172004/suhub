package com.suhub.app

import android.content.Context
import com.suhub.app.db.QueueRepository
import com.suhub.app.db.SuhubDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** The persisted queue as rows in the Room database, behind the same calls Queue already makes. */
object QueueStore {
    fun load(context: Context, lane: Lane = Lane.APP): QueueState {
        return try {
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { QueueRepository(SuhubDb.get(app)).load(lane) }
        } catch (_: Throwable) {
            QueueState()
        }
    }

    fun save(context: Context, state: QueueState, lane: Lane = Lane.APP) {
        try {
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { QueueRepository(SuhubDb.get(app)).save(state, lane) }
        } catch (_: Throwable) {
        }
    }
}
