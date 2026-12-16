package com.suhub.app

import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Keeps audio playing in the background with a media session and notification controls. */
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = Playback.player(applicationContext)
        val session = MediaSession.Builder(applicationContext, player).build()
        mediaSession = session
        try {
            addSession(session)
        } catch (_: Throwable) {
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        val session = mediaSession
        mediaSession = null
        if (session != null) {
            try {
                removeSession(session)
            } catch (_: Throwable) {
            }
            try {
                session.release()
            } catch (_: Throwable) {
            }
        }
        super.onDestroy()
    }
}
