package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Prefs
import com.suhub.app.SubtitleChoices
import com.suhub.app.Templates
import com.suhub.app.Tokens

@Composable
fun SettingsCard(themeMode: String, onThemeModeChange: (String) -> Unit) {
    val context = LocalContext.current
    var themeMenu by remember { mutableStateOf(false) }
    var embed by remember { mutableStateOf(Prefs.subtitleEmbed(context)) }
    var reduceMotion by remember { mutableStateOf(Prefs.reduceMotion(context)) }
    var subLangs by remember { mutableStateOf(Prefs.subtitleLangs(context)) }
    var subMenu by remember { mutableStateOf(false) }
    val offered by SubtitleChoices.languages.collectAsState()

    SectionCard("Settings") {
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.Row.dp)
                    .clickable { themeMenu = true }
            ) {
                Text("Theme", modifier = Modifier.weight(1f))
                Text(
                    text = ThemeMode.label(themeMode),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DropdownMenu(expanded = themeMenu, onDismissRequest = { themeMenu = false }) {
                ThemeMode.all.forEach { mode ->
                    DropdownMenuItem(
                        text = { Text(ThemeMode.label(mode)) },
                        onClick = {
                            themeMenu = false
                            onThemeModeChange(mode)
                        }
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp)
        ) {
            Text("Reduce motion", modifier = Modifier.weight(1f))
            Switch(
                checked = reduceMotion,
                onCheckedChange = {
                    reduceMotion = it
                    Prefs.setReduceMotion(context, it)
                }
            )
        }
        Text(
            text = "Turns off the app's animations. Off follows the phone's animation setting.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        SearchEnginePicker()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp)
        ) {
            Text("Embed subtitles", modifier = Modifier.weight(1f))
            Switch(
                checked = embed,
                onCheckedChange = {
                    embed = it
                    Prefs.setSubtitleEmbed(context, it)
                }
            )
        }
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.Row.dp)
                    .clickable { subMenu = true }
            ) {
                Text("Subtitle languages", modifier = Modifier.weight(1f))
                Text(
                    text = subtitleLabel(subLangs),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DropdownMenu(expanded = subMenu, onDismissRequest = { subMenu = false }) {
                DropdownMenuItem(
                    text = { Text("Off") },
                    onClick = {
                        subLangs = emptySet()
                        Prefs.setSubtitleLangs(context, emptySet())
                        subMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Auto") },
                    onClick = {
                        val next = if (subLangs.contains("auto")) emptySet() else setOf("auto")
                        subLangs = next
                        Prefs.setSubtitleLangs(context, next)
                        subMenu = false
                    }
                )
                offered.forEach { lang ->
                    DropdownMenuItem(
                        text = { Text(lang) },
                        onClick = {
                            val next = subLangs.toMutableSet()
                            if (lang in next) next.remove(lang) else next.add(lang)
                            subLangs = next
                            Prefs.setSubtitleLangs(context, next)
                            subMenu = false
                        }
                    )
                }
            }
        }
    }
}

private fun subtitleLabel(langs: Set<String>): String {
    if (langs.isEmpty()) return "Off"
    return langs.sorted().joinToString(", ")
}

@Composable
fun FilenameCard() {
    val context = LocalContext.current
    var pattern by rememberSaveable { mutableStateOf(Prefs.filenameTemplate(context)) }
    SectionCard("Filename") {
        OutlinedTextField(
            value = pattern,
            onValueChange = {
                pattern = it
                Prefs.setFilenameTemplate(context, Templates.normalize(it))
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(Tokens.Space8.dp))
        Text(
            text = "Example: " + Templates.preview(pattern),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(Tokens.Space4.dp))
        Text(
            text = Templates.VARIABLES.joinToString("  "),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(Tokens.Space8.dp))
        OutlinedButton(
            onClick = {
                pattern = Templates.DEFAULT
                Prefs.setFilenameTemplate(context, Templates.DEFAULT)
            },
            modifier = Modifier.height(Tokens.Button.dp)
        ) { Text("Reset") }
    }
}
