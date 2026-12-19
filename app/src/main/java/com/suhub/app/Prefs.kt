package com.suhub.app

import android.content.Context
import com.suhub.app.browser.BrowserLayout
import com.suhub.app.browser.GuardMode
import com.suhub.app.browser.SearchEngine
import com.suhub.app.ui.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object Prefs {
    private const val NAME = "suhub"
    private const val KEY_LIGHT = "light_theme"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_SEARCH = "search_engine"
    private const val KEY_SHIELD_OFF = "shield_disabled_hosts"
    private const val KEY_SPEED_LIMIT = "speed_limit_kbps"
    private const val KEY_FRAGMENTS = "concurrent_fragments"
    private const val KEY_WIFI_ONLY = "wifi_only"
    private const val KEY_TEMPLATE = "filename_template"
    private const val KEY_SUB_LANGS = "subtitle_langs"
    private const val KEY_SUB_EMBED = "subtitle_embed"
    private const val KEY_AUDIO_CONTAINER = "audio_container"
    private const val KEY_SCHEDULE = "scheduled_start_minutes"
    private const val KEY_DOWNLOAD_TREE = "download_tree_uri"
    private const val KEY_PRIVATE_FOLDER = "private_downloads"
    private const val KEY_PRIVATE_MARKER = "private_marker_created"
    private const val KEY_UA_CUSTOM = "ua_custom"
    private const val KEY_DESKTOP = "desktop_mode"
    private const val KEY_FP_NOISE = "fingerprint_noise"
    private const val KEY_DETECT = "browser_detect"
    private const val KEY_EQ_ENABLED = "equalizer_enabled"
    private const val KEY_EQ_PRESET = "equalizer_preset"
    private const val KEY_LOCK_ENABLED = "app_lock_enabled"
    private const val KEY_LOCK_SALT = "app_lock_salt"
    private const val KEY_LOCK_HASH = "app_lock_hash"
    private const val KEY_LOCK_TIMEOUT = "app_lock_timeout_sec"
    private const val KEY_LOCK_BIOMETRIC = "app_lock_biometric"
    private const val KEY_NOTIF_ASKED = "notif_asked"
    private const val KEY_RELIABLE_BG = "reliable_background"
    private const val KEY_REDUCE_MOTION = "reduce_motion"
    private const val KEY_PRIVACY_AUTO_CLEAN = "privacy_auto_clean"
    private const val KEY_GUARD_MODE = "guard_mode"
    private const val KEY_TABS_MODE = "tabs_mode"
    private const val KEY_TAB_BAR = "tab_bar_pos"
    private const val KEY_TRANSLATE_LANG = "translate_lang"
    private const val KEY_IMAGES_BLOCKED = "images_blocked_all"
    private const val KEY_TOOLBAR = "browser_toolbar"
    private const val KEY_TOOLBAR_POS = "browser_toolbar_pos"
    private const val KEY_MENU_ORDER = "browser_menu_order"
    private const val KEY_MENU_HIDDEN = "browser_menu_hidden"
    private const val KEY_ADDRESS_POS = "browser_address_pos"
    private const val KEY_SEARCH_BAR = "browser_search_bar"
    private const val KEY_SEARCH_BAR_POS = "browser_search_bar_pos"
    private const val KEY_SEARCH_SUGGEST = "browser_search_suggest"
    private const val KEY_GESTURE_LEFT = "browser_gesture_left"
    private const val KEY_GESTURE_RIGHT = "browser_gesture_right"
    private const val KEY_GESTURE_LONG = "browser_gesture_long"
    private const val KEY_BROWSER_ENGINE = "browser_engine"

    private fun store(context: Context) =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun lightTheme(context: Context): Boolean = store(context).getBoolean(KEY_LIGHT, false)

    fun setLightTheme(context: Context, light: Boolean) {
        setThemeMode(context, if (light) ThemeMode.LIGHT else ThemeMode.DARK)
    }

    /** One of dark, black, light or wallpaper; old installs follow the old light switch. */
    fun themeMode(context: Context): String {
        val stored = store(context).getString(KEY_THEME, null)
        if (stored != null && stored in ThemeMode.all) return stored
        return if (lightTheme(context)) ThemeMode.LIGHT else ThemeMode.DARK
    }

    fun setThemeMode(context: Context, mode: String) {
        val clean = if (mode in ThemeMode.all) mode else ThemeMode.DARK
        store(context).edit()
            .putString(KEY_THEME, clean)
            .putBoolean(KEY_LIGHT, clean == ThemeMode.LIGHT)
            .apply()
    }

    fun searchEngine(context: Context): SearchEngine =
        SearchEngine.fromName(store(context).getString(KEY_SEARCH, null))

    fun setSearchEngine(context: Context, engine: SearchEngine) {
        store(context).edit().putString(KEY_SEARCH, engine.name).apply()
    }

    fun shieldDisabled(context: Context): Set<String> =
        store(context).getStringSet(KEY_SHIELD_OFF, emptySet())?.toSet() ?: emptySet()

    fun setShieldDisabled(context: Context, host: String, disabled: Boolean) {
        val clean = host.trim().lowercase()
        if (clean.isEmpty()) return
        val current = shieldDisabled(context).toMutableSet()
        if (disabled) current.add(clean) else current.remove(clean)
        store(context).edit().putStringSet(KEY_SHIELD_OFF, current).apply()
    }

    fun isShieldOn(context: Context, host: String): Boolean {
        val clean = host.trim().lowercase()
        return clean.isEmpty() || clean !in shieldDisabled(context)
    }

    fun speedLimitKbps(context: Context): Int = store(context).getInt(KEY_SPEED_LIMIT, 0)

    fun setSpeedLimitKbps(context: Context, kbps: Int) {
        store(context).edit().putInt(KEY_SPEED_LIMIT, kbps.coerceAtLeast(0)).apply()
    }

    fun fragments(context: Context): Int =
        Fragments.normalize(store(context).getInt(KEY_FRAGMENTS, Fragments.DEFAULT))

    fun setFragments(context: Context, count: Int) {
        store(context).edit().putInt(KEY_FRAGMENTS, Fragments.normalize(count)).apply()
    }

    fun wifiOnly(context: Context): Boolean = store(context).getBoolean(KEY_WIFI_ONLY, false)

    fun setWifiOnly(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_WIFI_ONLY, value).apply()
    }

    fun filenameTemplate(context: Context): String =
        Templates.normalize(store(context).getString(KEY_TEMPLATE, Templates.DEFAULT))

    fun setFilenameTemplate(context: Context, pattern: String) {
        store(context).edit().putString(KEY_TEMPLATE, Templates.normalize(pattern)).apply()
    }

    fun subtitleLangs(context: Context): Set<String> =
        store(context).getStringSet(KEY_SUB_LANGS, emptySet())?.toSet() ?: emptySet()

    fun setSubtitleLangs(context: Context, langs: Set<String>) {
        store(context).edit().putStringSet(KEY_SUB_LANGS, langs.toSet()).apply()
    }

    fun subtitleEmbed(context: Context): Boolean = store(context).getBoolean(KEY_SUB_EMBED, true)

    fun setSubtitleEmbed(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_SUB_EMBED, value).apply()
    }

    fun audioContainer(context: Context): String =
        store(context).getString(KEY_AUDIO_CONTAINER, "mp3")?.ifBlank { "mp3" } ?: "mp3"

    fun setAudioContainer(context: Context, container: String) {
        store(context).edit().putString(KEY_AUDIO_CONTAINER, container).apply()
    }

    /** Minutes after midnight the queue should start on its own, or -1 when the schedule is off. */
    fun scheduleMinutes(context: Context): Int = store(context).getInt(KEY_SCHEDULE, ScheduleTime.OFF)

    fun scheduleEnabled(context: Context): Boolean = scheduleMinutes(context) >= 0

    fun setScheduleMinutes(context: Context, minutes: Int) {
        val clean = if (minutes < 0) ScheduleTime.OFF else minutes % 1440
        store(context).edit().putInt(KEY_SCHEDULE, clean).apply()
    }

    /** The persisted SAF tree URI for the chosen download folder, empty for the default folders. */
    fun downloadTree(context: Context): String {
        val raw = store(context).getString(KEY_DOWNLOAD_TREE, null)?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        return Vault.unseal(raw) ?: ""
    }

    fun setDownloadTree(context: Context, uri: String) {
        val clean = uri.trim()
        if (clean.isEmpty()) {
            store(context).edit().putString(KEY_DOWNLOAD_TREE, "").apply()
            return
        }
        val stored = Vault.seal(clean) ?: return
        store(context).edit().putString(KEY_DOWNLOAD_TREE, stored).apply()
    }

    fun privateFolder(context: Context): Boolean = store(context).getBoolean(KEY_PRIVATE_FOLDER, false)

    fun setPrivateFolder(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_PRIVATE_FOLDER, value).apply()
    }

    fun privateMarkerCreated(context: Context): Boolean =
        store(context).getBoolean(KEY_PRIVATE_MARKER, false)

    fun setPrivateMarkerCreated(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_PRIVATE_MARKER, value).apply()
    }

    /** Custom browser user agent; blank means the WebView default. */
    fun customUserAgent(context: Context): String =
        store(context).getString(KEY_UA_CUSTOM, "")?.trim().orEmpty()

    fun setCustomUserAgent(context: Context, value: String) {
        store(context).edit().putString(KEY_UA_CUSTOM, value.trim()).apply()
    }

    fun desktopMode(context: Context): Boolean = store(context).getBoolean(KEY_DESKTOP, false)

    fun setDesktopMode(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_DESKTOP, value).apply()
    }

    fun fingerprintNoise(context: Context): Boolean = store(context).getBoolean(KEY_FP_NOISE, false)

    fun setFingerprintNoise(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_FP_NOISE, value).apply()
    }

    fun browserDetect(context: Context): Boolean = store(context).getBoolean(KEY_DETECT, true)

    /** Which engine a browser download uses: auto, suhub or ytdlp. */
    fun browserEngine(context: Context): String {
        val raw = store(context).getString(KEY_BROWSER_ENGINE, "auto") ?: "auto"
        return if (raw == "suhub" || raw == "ytdlp") raw else "auto"
    }

    fun setBrowserEngine(context: Context, value: String) {
        val clean = if (value == "suhub" || value == "ytdlp") value else "auto"
        store(context).edit().putString(KEY_BROWSER_ENGINE, clean).apply()
    }

    fun setBrowserDetect(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_DETECT, value).apply()
    }

    fun guardMode(context: Context): GuardMode {
        val raw = store(context).getString(KEY_GUARD_MODE, GuardMode.ASK.name) ?: GuardMode.ASK.name
        return try {
            GuardMode.valueOf(raw)
        } catch (_: Throwable) {
            GuardMode.ASK
        }
    }

    fun setGuardMode(context: Context, mode: GuardMode) {
        store(context).edit().putString(KEY_GUARD_MODE, mode.name).apply()
    }

    /** Tab manager layout: "list" or "grid". */
    fun tabViewMode(context: Context): String {
        val raw = store(context).getString(KEY_TABS_MODE, "list") ?: "list"
        return if (raw == "grid") "grid" else "list"
    }

    fun setTabViewMode(context: Context, mode: String) {
        store(context).edit().putString(KEY_TABS_MODE, if (mode == "grid") "grid" else "list").apply()
    }

    /** The tab strip: "off", "top" or "bottom". */
    fun tabBarPos(context: Context): String {
        val raw = store(context).getString(KEY_TAB_BAR, "off") ?: "off"
        return if (raw == "top" || raw == "bottom") raw else "off"
    }

    fun setTabBarPos(context: Context, pos: String) {
        val clean = if (pos == "top" || pos == "bottom") pos else "off"
        store(context).edit().putString(KEY_TAB_BAR, clean).apply()
    }

    fun translateLang(context: Context): String {
        val raw = store(context).getString(KEY_TRANSLATE_LANG, "en") ?: "en"
        return if (raw.isBlank()) "en" else raw
    }

    fun setTranslateLang(context: Context, lang: String) {
        store(context).edit().putString(KEY_TRANSLATE_LANG, lang.trim()).apply()
    }

    /** Blocks images on every site; per-site image switches still apply on top. */
    fun imagesBlockedAll(context: Context): Boolean = store(context).getBoolean(KEY_IMAGES_BLOCKED, false)

    fun setImagesBlockedAll(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_IMAGES_BLOCKED, value).apply()
    }

    private fun csv(raw: String?): List<String> =
        raw?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    /** Bottom browser toolbar buttons in order; all choices are always tracked so new ones appear once enabled. */
    fun browserToolbarAll(context: Context): List<String> =
        BrowserLayout.withDefaults(
            csv(store(context).getString(KEY_TOOLBAR, null)),
            BrowserLayout.toolbarChoices,
            BrowserLayout.defaultToolbar
        )

    /** The buttons actually shown in the bottom toolbar, in order. */
    fun browserToolbar(context: Context): List<String> {
        val enabled = store(context).getString(KEY_TOOLBAR, null)?.let { csv(it) } ?: return BrowserLayout.defaultToolbar
        val clean = BrowserLayout.normalize(enabled, BrowserLayout.toolbarChoices)
        // The 3.0 default duplicated the top bar; move it to the minimal 3.1.1 bar once.
        val oldDefault = listOf("home", "tabs", "search", "downloads", "menu")
        val olderDefault = listOf("apps", "home", "downloads")
        if (clean == oldDefault || clean == olderDefault) return BrowserLayout.defaultToolbar
        return clean
    }

    fun setBrowserToolbar(context: Context, ids: List<String>) {
        store(context).edit().putString(KEY_TOOLBAR, ids.joinToString(",")).apply()
    }

    /** Bottom toolbar: "bottom" or "off". */
    fun browserToolbarPos(context: Context): String {
        val raw = store(context).getString(KEY_TOOLBAR_POS, "bottom") ?: "bottom"
        return if (raw == "off") "off" else "bottom"
    }

    fun setBrowserToolbarPos(context: Context, pos: String) {
        store(context).edit().putString(KEY_TOOLBAR_POS, if (pos == "off") "off" else "bottom").apply()
    }

    fun browserMenuOrder(context: Context): List<String> =
        BrowserLayout.withDefaults(csv(store(context).getString(KEY_MENU_ORDER, null)), BrowserLayout.menuChoices, BrowserLayout.menuChoices)

    fun setBrowserMenuOrder(context: Context, ids: List<String>) {
        store(context).edit().putString(KEY_MENU_ORDER, ids.joinToString(",")).apply()
    }

    fun browserMenuHidden(context: Context): Set<String> =
        csv(store(context).getString(KEY_MENU_HIDDEN, null)).toSet()

    fun setBrowserMenuHidden(context: Context, ids: Set<String>) {
        store(context).edit().putString(KEY_MENU_HIDDEN, ids.joinToString(",")).apply()
    }

    /** "top" or "bottom". */
    fun addressBarPos(context: Context): String {
        val raw = store(context).getString(KEY_ADDRESS_POS, "top") ?: "top"
        return if (raw == "bottom") "bottom" else "top"
    }

    fun setAddressBarPos(context: Context, pos: String) {
        store(context).edit().putString(KEY_ADDRESS_POS, if (pos == "bottom") "bottom" else "top").apply()
    }

    fun searchBarVisible(context: Context): Boolean = store(context).getBoolean(KEY_SEARCH_BAR, true)

    fun setSearchBarVisible(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_SEARCH_BAR, value).apply()
    }

    /** Start page search field: "top" or "bottom". */
    fun searchBarPos(context: Context): String {
        val raw = store(context).getString(KEY_SEARCH_BAR_POS, "top") ?: "top"
        return if (raw == "bottom") "bottom" else "top"
    }

    fun setSearchBarPos(context: Context, pos: String) {
        store(context).edit().putString(KEY_SEARCH_BAR_POS, if (pos == "bottom") "bottom" else "top").apply()
    }

    fun searchSuggestions(context: Context): Boolean = store(context).getBoolean(KEY_SEARCH_SUGGEST, false)

    fun setSearchSuggestions(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_SEARCH_SUGGEST, value).apply()
    }

    fun gestureLeftEdge(context: Context): String =
        BrowserLayout.gestureAction(store(context).getString(KEY_GESTURE_LEFT, null), BrowserLayout.defaultLeftEdge)

    fun setGestureLeftEdge(context: Context, action: String) {
        store(context).edit().putString(KEY_GESTURE_LEFT, BrowserLayout.gestureAction(action, BrowserLayout.defaultLeftEdge)).apply()
    }

    fun gestureRightEdge(context: Context): String =
        BrowserLayout.gestureAction(store(context).getString(KEY_GESTURE_RIGHT, null), BrowserLayout.defaultRightEdge)

    fun setGestureRightEdge(context: Context, action: String) {
        store(context).edit().putString(KEY_GESTURE_RIGHT, BrowserLayout.gestureAction(action, BrowserLayout.defaultRightEdge)).apply()
    }

    fun gestureLongPress(context: Context): String =
        BrowserLayout.gestureAction(store(context).getString(KEY_GESTURE_LONG, null), BrowserLayout.defaultLongPress)

    fun setGestureLongPress(context: Context, action: String) {
        store(context).edit().putString(KEY_GESTURE_LONG, BrowserLayout.gestureAction(action, BrowserLayout.defaultLongPress)).apply()
    }

    fun equalizerEnabled(context: Context): Boolean =
        store(context).getBoolean(KEY_EQ_ENABLED, false)

    fun setEqualizerEnabled(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_EQ_ENABLED, value).apply()
    }

    fun equalizerPreset(context: Context): Int = store(context).getInt(KEY_EQ_PRESET, 0)

    fun setEqualizerPreset(context: Context, preset: Int) {
        store(context).edit().putInt(KEY_EQ_PRESET, preset.coerceAtLeast(0)).apply()
    }

    fun appLockEnabled(context: Context): Boolean = store(context).getBoolean(KEY_LOCK_ENABLED, false)

    fun setAppLockEnabled(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_LOCK_ENABLED, value).apply()
    }

    fun appLockSalt(context: Context): String = store(context).getString(KEY_LOCK_SALT, "").orEmpty()

    fun appLockHash(context: Context): String = store(context).getString(KEY_LOCK_HASH, "").orEmpty()

    fun setAppLockPin(context: Context, salt: String, hash: String) {
        store(context).edit().putString(KEY_LOCK_SALT, salt).putString(KEY_LOCK_HASH, hash).apply()
    }

    fun appLockTimeoutSec(context: Context): Int = store(context).getInt(KEY_LOCK_TIMEOUT, 60).coerceAtLeast(0)

    fun setAppLockTimeoutSec(context: Context, value: Int) {
        store(context).edit().putInt(KEY_LOCK_TIMEOUT, value.coerceAtLeast(0)).apply()
    }

    fun appLockBiometric(context: Context): Boolean = store(context).getBoolean(KEY_LOCK_BIOMETRIC, false)

    fun setAppLockBiometric(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_LOCK_BIOMETRIC, value).apply()
    }

    /** Set once the notification permission ask has been shown, answered or dismissed. */
    fun notifAsked(context: Context): Boolean = store(context).getBoolean(KEY_NOTIF_ASKED, false)

    fun setNotifAsked(context: Context) {
        store(context).edit().putBoolean(KEY_NOTIF_ASKED, true).apply()
    }

    /** Turns the app's animations off regardless of the phone's setting. Off by default. */
    fun reduceMotion(context: Context): Boolean = store(context).getBoolean(KEY_REDUCE_MOTION, false)

    fun setReduceMotion(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_REDUCE_MOTION, value).apply()
    }

    /** Daily wipe of private browser data with the cleanup job. Off by default. */
    fun privacyAutoClean(context: Context): Boolean = store(context).getBoolean(KEY_PRIVACY_AUTO_CLEAN, false)

    fun setPrivacyAutoClean(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_PRIVACY_AUTO_CLEAN, value).apply()
    }

    /** The switch that asks for the battery-optimisation exemption and lets boot resume downloads. */
    fun reliableBackground(context: Context): Boolean = store(context).getBoolean(KEY_RELIABLE_BG, false)

    fun setReliableBackground(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_RELIABLE_BG, value).apply()
    }

    fun snapshot(context: Context): BackupCodec.Settings = BackupCodec.Settings(
        lightTheme = lightTheme(context),
        searchEngine = searchEngine(context).name,
        shieldDisabled = shieldDisabled(context).sorted(),
        speedLimitKbps = speedLimitKbps(context),
        fragments = fragments(context),
        wifiOnly = wifiOnly(context),
        filenameTemplate = filenameTemplate(context),
        subtitleLangs = subtitleLangs(context).sorted(),
        subtitleEmbed = subtitleEmbed(context),
        audioContainer = audioContainer(context),
        scheduleMinutes = scheduleMinutes(context),
        privateFolder = privateFolder(context)
    )

    fun applyBackup(context: Context, settings: BackupCodec.Settings) {
        val app = context.applicationContext
        store(app).edit()
            .putBoolean(KEY_LIGHT, settings.lightTheme)
            .putString(KEY_THEME, if (settings.lightTheme) ThemeMode.LIGHT else ThemeMode.DARK)
            .putString(KEY_SEARCH, SearchEngine.fromName(settings.searchEngine).name)
            .putStringSet(KEY_SHIELD_OFF, settings.shieldDisabled.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet())
            .putInt(KEY_SPEED_LIMIT, settings.speedLimitKbps.coerceAtLeast(0))
            .putInt(KEY_FRAGMENTS, Fragments.normalize(settings.fragments))
            .putBoolean(KEY_WIFI_ONLY, settings.wifiOnly)
            .putString(KEY_TEMPLATE, Templates.normalize(settings.filenameTemplate))
            .putStringSet(KEY_SUB_LANGS, settings.subtitleLangs.toSet())
            .putBoolean(KEY_SUB_EMBED, settings.subtitleEmbed)
            .putString(KEY_AUDIO_CONTAINER, if (settings.audioContainer in setOf("m4a", "mp3", "opus", "flac")) settings.audioContainer else "mp3")
            .putInt(KEY_SCHEDULE, if (settings.scheduleMinutes < 0) ScheduleTime.OFF else settings.scheduleMinutes % 1440)
            .putBoolean(KEY_PRIVATE_FOLDER, settings.privateFolder)
            .apply()
        try {
            ScheduleWork.arm(app)
        } catch (_: Throwable) {
        }
        try {
            Files.syncPrivateMarker(app)
        } catch (_: Throwable) {
        }
    }
}

/** Subtitle languages the last previewed video offers, so the settings picker can list them. */
object SubtitleChoices {
    private val _languages = MutableStateFlow<List<String>>(emptyList())
    val languages: StateFlow<List<String>> = _languages

    fun update(langs: List<String>) {
        _languages.value = langs.distinct().sorted()
    }
}
