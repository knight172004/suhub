package com.suhub.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/** The battery-optimisation exemption that keeps background downloads alive, asked only from the setting. */
object BatteryOpt {
    fun ignoring(context: Context): Boolean {
        val app = context.applicationContext
        val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return try {
            pm.isIgnoringBatteryOptimizations(app.packageName)
        } catch (_: Throwable) {
            false
        }
    }

    /** Opens the system's one-tap request; falls back to the battery optimisation list. */
    fun request(context: Context): Boolean {
        val app = context.applicationContext
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:" + app.packageName)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            app.startActivity(direct)
            true
        } catch (_: Throwable) {
            try {
                app.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            } catch (_: Throwable) {
                false
            }
        }
    }
}
