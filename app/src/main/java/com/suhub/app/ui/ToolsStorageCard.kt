package com.suhub.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Files
import com.suhub.app.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StorageCard() {
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    var appSize by remember { mutableStateOf(0L) }
    var cacheSize by remember { mutableStateOf(0L) }
    var tempSize by remember { mutableStateOf(0L) }
    var clearedNote by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refresh) {
        val app = context.applicationContext
        val sizes = withContext(Dispatchers.IO) {
            Triple(Files.appSize(app), Files.cacheSize(app), Files.tempSize(app))
        }
        appSize = sizes.first
        cacheSize = sizes.second
        tempSize = sizes.third
    }

    SectionCard("Storage") {
        InfoLine("App size", Files.human(appSize))
        InfoLine("Cache size", Files.human(cacheSize))
        InfoLine("Temp files", Files.human(tempSize))
        Spacer(Modifier.height(Tokens.Space8.dp))
        Button(
            onClick = {
                val freed = Files.clearTemp(context.applicationContext)
                clearedNote = "Cleared " + Files.human(freed)
                refresh += 1
            },
            modifier = Modifier.height(Tokens.Button.dp)
        ) { Text("Clear temp") }
        clearedNote?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}
