package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.suhub.app.AppSettings
import com.suhub.app.Engine
import com.suhub.app.EngineNote
import com.suhub.app.EngineSettings
import com.suhub.app.EngineState
import com.suhub.app.Prefs
import com.suhub.app.R
import com.suhub.app.SubtitleChoices
import com.suhub.app.Templates
import com.suhub.app.Tokens
import com.suhub.app.browser.SearchEngine
import java.util.Locale

private const val ISSUE_SUHUB = "https://github.com/knight172004/suhub/issues"
private const val ISSUE_YTDLP = "https://github.com/yt-dlp/yt-dlp/issues"

/**
 * The settings screen: troubleshooting links, the yt-dlp update row with its channel dialog,
 * cookies, the restrict file names switch and the general app settings. Follows the phone
 * language for its text and direction (Arabic reads right to left, English left to right).
 */
@Composable
fun SettingsScreen(
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    onOpenBrowser: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val rtl = useArabicLayout()
    var restricted by remember { mutableStateOf(AppSettings.restrictFilenames(context)) }

    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Tokens.Space20.dp, end = Tokens.Space8.dp, top = Tokens.Space16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_title),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = if (rtl) Icons.Filled.ArrowForward else Icons.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Tokens.Space20.dp)
                ) {
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    TroubleshootingCard(onOpenBrowser)
                    SettingsSectionLabel(stringResource(R.string.section_update))
                    EngineUpdateCard()
                    SettingsSectionLabel(stringResource(R.string.section_network))
                    CookiesCard()
                    SettingsSectionLabel(stringResource(R.string.section_download_manager))
                    RestrictNamesCard(restricted, onRestrictChange = {
                        restricted = it
                        AppSettings.setRestrictFilenames(context, it)
                    })
                    SettingsSectionLabel(stringResource(R.string.section_general))
                    GeneralSettingsCard(themeMode, onThemeModeChange)
                    SettingsSectionLabel(stringResource(R.string.section_filename))
                    FilenameCard(restricted)
                    Spacer(Modifier.height(Tokens.Space24.dp))
                }
            }
        }
    }
}

/** True when the phone language is Arabic, so the settings screen reads right to left. */
@Composable
private fun useArabicLayout(): Boolean {
    val config = LocalConfiguration.current
    val locales = config.locales
    val language = if (locales.isEmpty) Locale.getDefault().language else locales[0].language
    return language == "ar"
}

@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Tokens.Space4.dp, bottom = Tokens.Space8.dp)
    )
}

@Composable
private fun SettingsCardContent(content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Tokens.Space16.dp),
            content = content
        )
    }
    Spacer(Modifier.height(Tokens.Space20.dp))
}

@Composable
private fun TroubleshootingCard(onOpenBrowser: (String) -> Unit) {
    SettingsCardContent {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Tokens.Icon24.dp)
        )
        Spacer(Modifier.height(Tokens.Space12.dp))
        Text(
            text = stringResource(R.string.troubleshooting_body),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 22.sp
        )
        Spacer(Modifier.height(Tokens.Space8.dp))
        TrackerLink(stringResource(R.string.issue_suhub), ISSUE_SUHUB, onOpenBrowser)
        TrackerLink(stringResource(R.string.issue_ytdlp), ISSUE_YTDLP, onOpenBrowser)
    }
}

@Composable
private fun TrackerLink(label: String, url: String, onOpenBrowser: (String) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(Tokens.Row.dp)
            .clickable { onOpenBrowser(url) }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f)
        )
        Icon(
            painter = painterResource(R.drawable.ic_open_in_new_24),
            contentDescription = stringResource(R.string.open_link),
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(Tokens.Icon20.dp)
        )
    }
}

@Composable
private fun EngineUpdateCard() {
    val context = LocalContext.current
    val engineState by Engine.state.collectAsState()
    val version by Engine.version.collectAsState()
    val updating by Engine.updating.collectAsState()
    val note by Engine.note.collectAsState()
    var dialog by remember { mutableStateOf(false) }

    val state = engineState
    val versionText = when {
        !version.isNullOrBlank() -> version.orEmpty()
        state is EngineState.Preparing -> stringResource(R.string.engine_version_preparing)
        state is EngineState.Failed -> stringResource(R.string.engine_version_failed, state.message)
        else -> stringResource(R.string.engine_version_unknown)
    }
    val noteText = when (val n = note) {
        is EngineNote.UpToDate -> stringResource(R.string.engine_up_to_date)
        is EngineNote.Updated -> stringResource(
            R.string.engine_updated_to,
            n.version?.takeIf { it.isNotBlank() } ?: stringResource(R.string.engine_latest)
        )
        is EngineNote.Failed -> stringResource(R.string.engine_update_failed, n.message)
        null -> null
    }

    SettingsCardContent {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(
                onClick = {
                    if (state is EngineState.Ready) Engine.update(context) else Engine.retry(context)
                },
                enabled = !updating && state !is EngineState.Preparing
            ) {
                if (updating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(Tokens.Icon20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.refresh_engine)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { dialog = true }
            ) {
                Text(
                    text = stringResource(R.string.engine_update_title),
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = versionText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { dialog = true }) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.update_channel)
                )
            }
        }
        if (noteText != null) {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(
                text = noteText,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
        }
    }
    if (dialog) EngineUpdateDialog(onDismiss = { dialog = false })
}

@Composable
private fun EngineUpdateDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var channel by remember { mutableStateOf(AppSettings.engineChannel(context)) }
    var interval by remember { mutableStateOf(AppSettings.engineAutoUpdate(context)) }
    var intervalMenu by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Tokens.Space20.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(
                    text = stringResource(R.string.section_update),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(Tokens.Space16.dp))
                SettingsSectionLabel(stringResource(R.string.update_channel))
                ChannelRow(
                    name = "yt-dlp",
                    badge = stringResource(R.string.channel_stable),
                    selected = channel == EngineSettings.STABLE,
                    onSelect = { channel = EngineSettings.STABLE }
                )
                ChannelRow(
                    name = "yt-dlp-nightly-builds",
                    badge = stringResource(R.string.channel_nightly),
                    selected = channel == EngineSettings.NIGHTLY,
                    onSelect = { channel = EngineSettings.NIGHTLY }
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                SettingsSectionLabel(stringResource(R.string.additional_settings))
                Box {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Tokens.Row.dp)
                            .clickable { intervalMenu = true }
                    ) {
                        Text(
                            text = stringResource(R.string.auto_update),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = intervalLabel(interval),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(Tokens.Space4.dp))
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    DropdownMenu(expanded = intervalMenu, onDismissRequest = { intervalMenu = false }) {
                        EngineSettings.intervals.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(intervalLabel(item)) },
                                onClick = {
                                    interval = item
                                    intervalMenu = false
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Tokens.Space12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = {
                        AppSettings.setEngineChannel(context, channel)
                        AppSettings.setEngineAutoUpdate(context, interval)
                        onDismiss()
                    }) { Text(stringResource(R.string.ok)) }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(name: String, badge: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(Tokens.Row.dp)
            .clickable(onClick = onSelect)
    ) {
        Text(text = name, modifier = Modifier.weight(1f))
        Surface(
            shape = RoundedCornerShape(Tokens.Radius12.dp),
            color = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ) {
            Text(
                text = badge,
                fontSize = 12.sp,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(horizontal = Tokens.Space8.dp, vertical = 2.dp)
            )
        }
        Spacer(Modifier.width(Tokens.Space12.dp))
        RadioButton(selected = selected, onClick = onSelect)
    }
}

@Composable
private fun intervalLabel(value: String): String = when (value) {
    EngineSettings.AUTO_OFF -> stringResource(R.string.interval_off)
    EngineSettings.AUTO_DAILY -> stringResource(R.string.interval_daily)
    EngineSettings.AUTO_MONTHLY -> stringResource(R.string.interval_monthly)
    else -> stringResource(R.string.interval_weekly)
}

@Composable
private fun CookiesCard() {
    SettingsCardContent {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(
                painter = painterResource(R.drawable.ic_cookie_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Tokens.Icon24.dp)
            )
            Spacer(Modifier.width(Tokens.Space12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.cookies_title),
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.cookies_note),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun RestrictNamesCard(restricted: Boolean, onRestrictChange: (Boolean) -> Unit) {
    SettingsCardContent {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(
                painter = painterResource(R.drawable.ic_spellcheck_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Tokens.Icon24.dp)
            )
            Spacer(Modifier.width(Tokens.Space12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.restrict_filenames),
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.restrict_filenames_note),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
            Spacer(Modifier.width(Tokens.Space12.dp))
            Switch(checked = restricted, onCheckedChange = onRestrictChange)
        }
    }
}

@Composable
private fun GeneralSettingsCard(themeMode: String, onThemeModeChange: (String) -> Unit) {
    val context = LocalContext.current
    var themeMenu by remember { mutableStateOf(false) }
    var embed by remember { mutableStateOf(Prefs.subtitleEmbed(context)) }
    var reduceMotion by remember { mutableStateOf(Prefs.reduceMotion(context)) }
    var subLangs by remember { mutableStateOf(Prefs.subtitleLangs(context)) }
    var subMenu by remember { mutableStateOf(false) }
    var engine by remember { mutableStateOf(Prefs.searchEngine(context)) }
    var engineMenu by remember { mutableStateOf(false) }
    val offered by SubtitleChoices.languages.collectAsState()

    SettingsCardContent {
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.Row.dp)
                    .clickable { themeMenu = true }
            ) {
                Text(stringResource(R.string.theme), modifier = Modifier.weight(1f))
                Text(
                    text = themeLabel(themeMode),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DropdownMenu(expanded = themeMenu, onDismissRequest = { themeMenu = false }) {
                ThemeMode.all.forEach { mode ->
                    DropdownMenuItem(
                        text = { Text(themeLabel(mode)) },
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
            modifier = Modifier
                .fillMaxWidth()
                .height(Tokens.Row.dp)
        ) {
            Text(stringResource(R.string.reduce_motion), modifier = Modifier.weight(1f))
            Switch(
                checked = reduceMotion,
                onCheckedChange = {
                    reduceMotion = it
                    Prefs.setReduceMotion(context, it)
                }
            )
        }
        Text(
            text = stringResource(R.string.reduce_motion_note),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.Row.dp)
                    .clickable { engineMenu = true }
            ) {
                Text(stringResource(R.string.search_engine), modifier = Modifier.weight(1f))
                Text(text = engine.label, color = MaterialTheme.colorScheme.primary)
            }
            DropdownMenu(expanded = engineMenu, onDismissRequest = { engineMenu = false }) {
                SearchEngine.values().forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.label) },
                        onClick = {
                            Prefs.setSearchEngine(context, item)
                            engine = item
                            engineMenu = false
                        }
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(Tokens.Row.dp)
        ) {
            Text(stringResource(R.string.embed_subtitles), modifier = Modifier.weight(1f))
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
                Text(stringResource(R.string.subtitle_languages), modifier = Modifier.weight(1f))
                Text(
                    text = subtitleLabel(subLangs),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DropdownMenu(expanded = subMenu, onDismissRequest = { subMenu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.subtitle_off)) },
                    onClick = {
                        subLangs = emptySet()
                        Prefs.setSubtitleLangs(context, emptySet())
                        subMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.subtitle_auto)) },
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

@Composable
private fun themeLabel(mode: String): String = when (mode) {
    ThemeMode.BLACK -> stringResource(R.string.theme_black)
    ThemeMode.LIGHT -> stringResource(R.string.theme_light)
    ThemeMode.WALLPAPER -> stringResource(R.string.theme_wallpaper)
    else -> stringResource(R.string.theme_dark)
}

@Composable
private fun subtitleLabel(langs: Set<String>): String {
    if (langs.isEmpty()) return stringResource(R.string.subtitle_off)
    val auto = stringResource(R.string.subtitle_auto)
    return langs.sorted().joinToString(", ") { if (it == "auto") auto else it }
}

@Composable
private fun FilenameCard(restricted: Boolean) {
    val context = LocalContext.current
    var pattern by rememberSaveable { mutableStateOf(Prefs.filenameTemplate(context)) }
    SettingsCardContent {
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
            text = stringResource(
                R.string.filename_example,
                Templates.preview(pattern, restricted = restricted)
            ),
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
        ) { Text(stringResource(R.string.reset)) }
    }
}
