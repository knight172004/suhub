package com.suhub.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Tokens

@Composable
fun ToolsScreen(themeMode: String, onThemeModeChange: (String) -> Unit, onOpenBrowser: (String) -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Tokens.Space20.dp)
    ) {
        Spacer(Modifier.height(Tokens.Space20.dp))
        Text(text = "Tools", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(Tokens.Space16.dp))
        ToolsCentreCard(onOpenBrowser = onOpenBrowser)
        AdBlockerCard()
        EngineCard()
        StorageCard()
        FileToolsCard()
        BackupCard()
        DownloadToolsCard()
        FilenameCard()
        HistoryCard()
        PrivacyCard()
        SettingsCard(themeMode, onThemeModeChange)
        ErrorLogCard()
        AboutCard()
        Spacer(Modifier.height(Tokens.Space8.dp))
    }
}

@Composable
internal fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Tokens.Space8.dp))
        Card(
            shape = RoundedCornerShape(Tokens.Radius20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(Tokens.Space16.dp),
                content = content
            )
        }
        Spacer(Modifier.height(Tokens.Space16.dp))
    }
}

@Composable
internal fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp)) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
