package com.suhub.app

import android.app.Application
import android.os.Process
import kotlin.system.exitProcess

class SuhubApp : Application() {
    override fun onCreate() {
        super.onCreate()
        installCrashLog()
        AppInfo.init(this)
        Restrict.init(this)
        Queues.initAll(this)
        Engine.prepare(this)
        ScheduleWork.arm(this)
        ScheduleWork.armCleanup(this)
        ScheduleWork.armAdLists(this)
        Thread {
            try {
                Files.cleanOldTemp(this)
            } catch (t: Throwable) {
                ErrorLog.record(this, "cleanup", t)
            }
            try {
                Trash.purge(this)
            } catch (t: Throwable) {
                ErrorLog.record(this, "trash", t)
            }
        }.start()
    }

    /** A crash goes into the error log first, then to the system handler as before. */
    private fun installCrashLog() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            ErrorLog.record(this, "crash", error)
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }
}
