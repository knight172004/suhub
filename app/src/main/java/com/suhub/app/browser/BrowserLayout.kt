package com.suhub.app.browser

/**
 * Pure rules for the browser's editable layout: which bottom-toolbar buttons exist,
 * the overflow menu order and visibility, and the gesture actions. No Android types,
 * so the normalisation rules are unit-tested on the JVM.
 */
object BrowserLayout {
    /** Every button the bottom toolbar can show, in picker order. */
    val toolbarChoices = listOf(
        "apps", "home", "tabs", "search", "downloads", "menu", "back", "forward",
        "newtab", "refresh", "bookmarks", "history", "reader", "translate",
        "settings", "adblock"
    )

    /** What a fresh install shows: back, forward (reload while loading), home, tab count, menu. */
    val defaultToolbar = listOf("back", "forward", "home", "tabs", "menu")

    /** Every item the overflow menu can show, in default order. */
    val menuChoices = listOf(
        "reload", "newtab", "newprivate", "tabs", "undoclose", "pagevideo",
        "allmedia", "translate", "images", "screenshot", "clean", "onehand",
        "blockads", "blockscripts", "blockimages", "shield", "bookmarks",
        "history", "bookmark", "reader", "offline", "desktop", "detect",
        "detected", "media", "network", "pdf", "settings", "savedpages",
        "cookies", "adblock", "pick", "siteinfo", "customize", "closetab", "apps"
    )

    /** Gesture actions that can be assigned. */
    val gestureChoices = listOf("back", "forward", "tabs", "menu", "home", "refresh", "newtab", "none")

    val defaultLeftEdge = "back"
    val defaultRightEdge = "forward"
    val defaultLongPress = "tabs"

    val actionLabels = mapOf(
        "back" to "Back",
        "forward" to "Forward",
        "tabs" to "Tabs",
        "menu" to "Menu",
        "home" to "Home",
        "refresh" to "Refresh",
        "newtab" to "New tab",
        "none" to "None"
    )

    /** Keeps known ids once each, in the order given. */
    fun normalize(ids: List<String>, choices: List<String>): List<String> {
        val out = ArrayList<String>()
        for (raw in ids) {
            val id = raw.trim()
            if (id in choices && id !in out) out.add(id)
        }
        return out
    }

    /**
     * A stored order cleaned up against the known choices: unknown ids dropped, duplicates
     * dropped, and any choice that was never saved appended so a new version's items appear.
     */
    fun withDefaults(saved: List<String>, choices: List<String>, defaults: List<String>): List<String> {
        val out = normalize(saved, choices).toMutableList()
        for (id in defaults) if (id in choices && id !in out) out.add(id)
        for (id in choices) if (id !in out) out.add(id)
        return out
    }

    /** Moves one id by delta positions (negative up, positive down); out of range is a no-op. */
    fun move(ids: List<String>, id: String, delta: Int): List<String> {
        val list = ids.toMutableList()
        val index = list.indexOf(id)
        if (index < 0) return list
        val target = (index + delta).coerceIn(0, list.size - 1)
        if (target == index) return list
        list.removeAt(index)
        list.add(target, id)
        return list
    }

    /** Adds an id at the end when on, removes it when off. */
    fun toggle(ids: List<String>, id: String, on: Boolean): List<String> {
        val list = ids.toMutableList()
        if (on) {
            if (id !in list) list.add(id)
        } else {
            list.remove(id)
        }
        return list
    }

    /** Only the given ids, in the order they are listed. */
    fun minimal(ids: List<String>, hidden: Set<String>): Pair<List<String>, Set<String>> =
        ids.filter { it !in hidden } to hidden

    fun gestureAction(raw: String?, default: String): String {
        val id = raw?.trim().orEmpty()
        return if (id in gestureChoices) id else default
    }

    val toolbarLabels = mapOf(
        "apps" to "Back to app", "home" to "Home", "tabs" to "Tabs", "search" to "Search", "downloads" to "Downloads",
        "menu" to "Menu", "back" to "Back", "forward" to "Forward", "newtab" to "New tab",
        "refresh" to "Refresh", "bookmarks" to "Bookmarks", "history" to "History",
        "reader" to "Reader", "translate" to "Translate", "settings" to "Settings", "adblock" to "Ad blocker"
    )

    val menuLabels = mapOf(
        "reload" to "Reload / Stop", "newtab" to "New tab", "newprivate" to "New private tab",
        "tabs" to "Tabs", "undoclose" to "Undo close tab", "pagevideo" to "Download video from page",
        "allmedia" to "Download all detected media", "translate" to "Translate page",
        "images" to "Images on this page", "screenshot" to "Scrolling screenshot",
        "clean" to "Clean mode", "onehand" to "One-handed mode", "blockads" to "Block ads on site",
        "blockscripts" to "Block scripts on site", "blockimages" to "Block images everywhere",
        "shield" to "Shield on site", "bookmarks" to "Bookmarks", "history" to "History",
        "bookmark" to "Add / remove bookmark", "reader" to "Reader mode", "offline" to "Save page offline",
        "desktop" to "Desktop mode", "detect" to "Auto-detect media", "detected" to "Detected media",
        "media" to "Media on this page", "network" to "Network requests", "pdf" to "Open PDF file",
        "settings" to "Browser settings", "savedpages" to "Saved pages", "cookies" to "Cookies",
        "adblock" to "Ad blocker", "pick" to "Pick element to hide", "siteinfo" to "Site info",
        "customize" to "Customize browser", "closetab" to "Close tab", "apps" to "Suhub tabs"
    )

    fun toolbarLabel(id: String): String = toolbarLabels[id] ?: id
    fun menuLabel(id: String): String = menuLabels[id] ?: id
}
