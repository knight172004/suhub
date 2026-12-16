package com.suhub.app.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.suhub.app.Tokens

@Composable
fun SettingsCard(light: Boolean, onLightChange: (Boolean) -> Unit) {
    SectionCard("Settings") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp)
        ) {
            Text("Light theme", modifier = Modifier.weight(1f))
            Switch(checked = light, onCheckedChange = onLightChange)
        }
        SearchEnginePicker()
    }
}
