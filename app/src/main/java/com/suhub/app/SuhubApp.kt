package com.suhub.app

import android.app.Application

class SuhubApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Queue.init(this)
        Engine.prepare(this)
        ScheduleAlarm.arm(this)
    }
}
