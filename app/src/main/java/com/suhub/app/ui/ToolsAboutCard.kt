package com.suhub.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.suhub.app.AppInfo
import com.suhub.app.Tokens

@Composable
fun AboutCard() {
    val context = LocalContext.current
    val version = AppInfo.versionName(context)
    SectionCard("About") {
        InfoLine("App", "Suhub")
        if (version.isNotBlank()) InfoLine("Version", version)
        InfoLine("Engine", "yt-dlp + ffmpeg")
        InfoLine("Developer", "Fares Hablas")
        Spacer(Modifier.height(Tokens.Space4.dp))
        Text(
            text = "Developed by Fares Hablas",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
