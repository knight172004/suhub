package com.suhub.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Prefs
import com.suhub.app.Tokens

private data class TabItem(val label: String, val icon: ImageVector)

private val Tabs = listOf(
    TabItem("Home", Icons.Filled.Home),
    TabItem("Downloads", Icons.Filled.List),
    TabItem("Browser", Icons.Filled.Search),
    TabItem("Tools", Icons.Filled.Build)
)

@Composable
fun SuhubRoot() {
    val context = LocalContext.current
    var light by remember { mutableStateOf(Prefs.lightTheme(context)) }
    var tabIndex by rememberSaveable { mutableStateOf(0) }

    SuhubTheme(light = light) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                SuhubBottomBar(selected = tabIndex, onSelect = { tabIndex = it })
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tabIndex) {
                    0 -> HomeScreen()
                    1 -> DownloadsScreen()
                    2 -> PlaceholderScreen("Browser", "The browser arrives in a later stage.")
                    else -> ToolsScreen(
                        light = light,
                        onLightChange = {
                            light = it
                            Prefs.setLightTheme(context, it)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SuhubBottomBar(selected: Int, onSelect: (Int) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(Tokens.NavBar.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Tabs.forEachIndexed { index, tab ->
                val active = index == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(selected = active, onClick = { onSelect(index) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Tokens.Icon24.dp)
                    )
                    Spacer(Modifier.height(Tokens.Space4.dp))
                    Text(
                        text = tab.label,
                        fontSize = 12.sp,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}
