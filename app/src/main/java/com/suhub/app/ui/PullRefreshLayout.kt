package com.suhub.app.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

/**
 * Chrome-style pull to refresh for the browser page: only starts at the very top of the page,
 * pulls past the threshold and refreshes on release, and never steals a normal scroll.
 */
class PullRefreshLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : SwipeRefreshLayout(context, attrs) {
    var onRefreshAction: (() -> Unit)? = null

    init {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        setOnRefreshListener { onRefreshAction?.invoke() }
        setColorSchemeColors(0xFF2BE0DC.toInt())
        setProgressBackgroundColorSchemeColor(0xFF152126.toInt())
    }

    override fun canChildScrollUp(): Boolean {
        val web = findWebView(this)
        if (web != null) return web.scrollY > 0 || web.canScrollVertically(-1)
        return super.canChildScrollUp()
    }

    private fun findWebView(view: View?): WebView? {
        if (view == null) return null
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findWebView(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }
}
