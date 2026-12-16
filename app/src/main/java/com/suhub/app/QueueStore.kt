package com.suhub.app

import android.content.Context
import java.io.File

object QueueStore {
    private const val FILE = "queue.json"

    fun load(context: Context): QueueState {
        val file = File(context.applicationContext.filesDir, FILE)
        return try {
            if (file.isFile) QueueCodec.decode(Vault.readText(file)) else QueueState()
        } catch (_: Throwable) {
            QueueState()
        }
    }

    fun save(context: Context, state: QueueState) {
        try {
            val file = File(context.applicationContext.filesDir, FILE)
            val tmp = File(file.parentFile, FILE + ".tmp")
            Vault.writeText(tmp, QueueCodec.encode(state))
            if (!tmp.renameTo(file)) {
                Vault.writeText(file, QueueCodec.encode(state))
                tmp.delete()
            }
        } catch (_: Throwable) {
        }
    }
}
