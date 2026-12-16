package com.suhub.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.suhub.app.ui.SuhubRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Queue.init(applicationContext)
        AppLock.init(applicationContext)
        resumeIfWaiting()
        askLegacyStoragePermission()
        setContent { SuhubRoot() }
    }

    override fun onStart() {
        super.onStart()
        AppLock.onForeground(applicationContext)
    }

    override fun onStop() {
        super.onStop()
        AppLock.onBackground(applicationContext)
    }

    /** Waiting work left by a restart or a closed service picks up again when the app opens. */
    private fun resumeIfWaiting() {
        val statuses = Queue.snapshot().tasks.map { it.status }
        if (BootDecision.resumeOnStart(statuses, Queue.isPaused())) {
            try {
                DownloadService.start(applicationContext)
            } catch (t: Throwable) {
                ErrorLog.record(applicationContext, "start", t)
            }
        }
    }

    private fun askLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
        }
    }
}
