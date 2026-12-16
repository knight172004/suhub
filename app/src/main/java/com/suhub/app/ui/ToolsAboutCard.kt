package com.suhub.app.ui

import androidx.compose.runtime.Composable

@Composable
fun AboutCard() {
    SectionCard("About") {
        InfoLine("App", "Suhub")
        InfoLine("Version", "1.3.1")
        InfoLine("Engine", "yt-dlp + ffmpeg")
    }
}
