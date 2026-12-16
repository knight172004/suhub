package com.suhub.app

import android.content.Context
import android.provider.Settings

/** Whether the app's animations may run: the Reduce motion switch is off and the phone allows animations. */
object Motion {
    /** Pure half so the rule can be tested without Android. */
    fun allowed(reduceMotion: Boolean, systemAnimations: Boolean): Boolean = !reduceMotion && systemAnimations

    fun systemAnimations(context: Context): Boolean {
        return try {
            val resolver = context.applicationContext.contentResolver
            val animator = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            val transition = Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
            val window = Settings.Global.getFloat(resolver, Settings.Global.WINDOW_ANIMATION_SCALE, 1f)
            animator > 0f && transition > 0f && window > 0f
        } catch (_: Throwable) {
            true
        }
    }

    fun enabled(context: Context): Boolean =
        allowed(Prefs.reduceMotion(context), systemAnimations(context))
}
