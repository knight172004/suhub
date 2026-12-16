package com.suhub.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Engine
import com.suhub.app.EngineState
import com.suhub.app.Tokens

@Composable
fun EngineCard() {
    val context = LocalContext.current
    val engineState by Engine.state.collectAsState()
    val version by Engine.version.collectAsState()
    val updating by Engine.updating.collectAsState()
    val note by Engine.updateNote.collectAsState()

    SectionCard("Engine") {
        val stateText = when (val s = engineState) {
            is EngineState.Ready -> "Ready"
            is EngineState.Preparing -> "Preparing..."
            is EngineState.Failed -> "Failed: " + s.message
            is EngineState.Idle -> "Not started"
        }
        InfoLine("Status", stateText)
        InfoLine("yt-dlp", version ?: "Not ready")
        if (engineState is EngineState.Failed) {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Button(
                onClick = { Engine.retry(context) },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Retry") }
        }
        Spacer(Modifier.height(Tokens.Space12.dp))
        Button(
            onClick = { Engine.update(context) },
            enabled = engineState is EngineState.Ready && !updating,
            modifier = Modifier.height(Tokens.Button.dp)
        ) { Text(if (updating) "Updating..." else "Update engine") }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}
