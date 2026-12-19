package com.suhub.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.suhub.app.ui.SuhubRoot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Queues.initAll(applicationContext)
        AppLock.init(applicationContext)
        resumeIfWaiting()
        askLegacyStoragePermission()
        handleIntent(intent)
        setContent { SuhubRoot() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        AppLock.onForeground(applicationContext)
    }

    override fun onStop() {
        super.onStop()
        AppLock.onBackground(applicationContext)
    }

    /** Reads an incoming share or view intent; safe to call again on a second share. */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        try {
            when (intent.action) {
                Intent.ACTION_VIEW -> {
                    val url = intent.data?.toString().orEmpty()
                    if (Urls.isUrl(url)) ShareHandoff.openInBrowser(url)
                }
                Intent.ACTION_SEND -> handleSend(intent)
            }
        } catch (t: Throwable) {
            ErrorLog.record(applicationContext, "share", t)
        }
    }

    private fun handleSend(intent: Intent) {
        val type = intent.type.orEmpty()
        val stream = streamOf(intent)
        if (stream != null) {
            lifecycleScope.launch {
                val app = applicationContext
                val name = withContext(Dispatchers.IO) { ShareIntake.displayName(app, stream) }
                val mime = if (type.isNotBlank()) {
                    type
                } else {
                    withContext(Dispatchers.IO) { ShareIntake.mimeOf(app, stream) }
                }
                if (ShareIntake.isTextFile(mime, name)) {
                    val head = withContext(Dispatchers.IO) { ShareIntake.readTextHead(app, stream) }
                    val links = ShareIntake.extractLinks(head)
                    if (links.isNotEmpty()) queueSharedLinks(links)
                } else {
                    val saved = withContext(Dispatchers.IO) { ShareFiles.copyIn(app, stream, name, mime) }
                    if (saved != null) {
                        ShareHandoff.offer(SharedItem.Notice("Saved " + saved.name))
                    }
                }
            }
            return
        }
        val text = textOf(intent)
        val link = ShareIntake.extractLink(text)
        if (link.isNotEmpty()) ShareHandoff.offer(SharedItem.Link(link))
    }

    private fun queueSharedLinks(links: List<String>) {
        val now = System.currentTimeMillis()
        val tasks = links.map { url ->
            Task(
                id = UUID.randomUUID().toString(),
                url = url,
                mode = Mode.VIDEO,
                createdAt = now
            )
        }
        val fresh = Duplicates.filterNew(Queue.snapshot().tasks, tasks)
        if (fresh.isEmpty()) {
            ShareHandoff.offer(SharedItem.Notice("Already in downloads"))
        } else {
            Queue.addAll(fresh)
            try {
                DownloadService.start(applicationContext)
            } catch (t: Throwable) {
                ErrorLog.record(applicationContext, "share", t)
            }
            ShareHandoff.offer(
                SharedItem.Notice(if (fresh.size > 1) "Added " + fresh.size + " links" else "Added to downloads")
            )
        }
    }

    /** Plain text, HTML part and clip text, read without trusting any of them. */
    private fun textOf(intent: Intent): String {
        val parts = ArrayList<String>()
        try {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let { if (it.isNotBlank()) parts.add(it) }
        } catch (_: Throwable) {
        }
        try {
            intent.getCharSequenceExtra("android.intent.extra.HTML_TEXT")?.toString()?.let {
                if (it.isNotBlank()) parts.add(it)
            }
        } catch (_: Throwable) {
        }
        if (parts.isEmpty()) {
            try {
                val clip = intent.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i).coerceToText(this)?.toString()?.let {
                            if (it.isNotBlank()) parts.add(it)
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return parts.joinToString(" ")
    }

    @Suppress("DEPRECATION")
    private fun streamOf(intent: Intent): Uri? {
        return try {
            val direct = intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            if (direct != null) return direct
            val clip = intent.clipData
            if (clip != null && clip.itemCount > 0) clip.getItemAt(0).uri else null
        } catch (_: Throwable) {
            try {
                val clip = intent.clipData
                if (clip != null && clip.itemCount > 0) clip.getItemAt(0).uri else null
            } catch (_: Throwable) {
                null
            }
        }
    }

    /** Waiting work left by a restart or a closed service picks up again when the app opens. */
    private fun resumeIfWaiting() {
        val statuses = Queues.tasks().map { it.status }
        if (BootDecision.resumeOnStart(statuses, Queue.isPaused() && BrowserQueue.isPaused())) {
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
