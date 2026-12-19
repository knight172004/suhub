package com.suhub.app

/**
 * The Back decision for the app shell. Back always closes what is open on the current screen
 * first, then walks the visited tab history, then returns to the Home tab, and only on the
 * Home root with nothing open does it leave the app.
 */
object BackNav {
    enum class Action { CLOSE_OVERLAY, CLOSE_PLAYER, BACK_TAB, GO_HOME, EXIT }

    fun decide(overlayOpen: Boolean, playerOpen: Boolean, tab: Int, tabHistory: List<Int>): Action {
        if (overlayOpen) return Action.CLOSE_OVERLAY
        if (playerOpen) return Action.CLOSE_PLAYER
        if (tabHistory.isNotEmpty()) return Action.BACK_TAB
        if (tab != 0) return Action.GO_HOME
        return Action.EXIT
    }

    /** Records the tab being left, without stacking the same tab twice. */
    fun pushTab(history: List<Int>, from: Int): List<Int> {
        val cleaned = history.filter { it != from }
        return (cleaned + from).takeLast(20)
    }

    /** The previous tab to return to and the history without it. */
    fun popTab(history: List<Int>): Pair<List<Int>, Int?> =
        if (history.isEmpty()) history to null else history.dropLast(1) to history.last()
}
