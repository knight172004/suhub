package com.suhub.app.browser

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** Per-site browser switches. Location and camera/mic are denied for a site until turned on. */
data class SitePerm(
    val javaScript: Boolean = true,
    val images: Boolean = true,
    val location: Boolean = false,
    val media: Boolean = false,
    val detect: Boolean = true
)

object SitePerms {
    private const val FILE = "suhub_site_perms"
    private const val KEY = "sites"

    private fun clean(host: String): String = host.trim().lowercase(Locale.US).trimEnd('.')

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    @Synchronized
    private fun load(context: Context): JSONObject = try {
        JSONObject(prefs(context).getString(KEY, "{}") ?: "{}")
    } catch (_: Throwable) {
        JSONObject()
    }

    @Synchronized
    private fun save(context: Context, root: JSONObject) {
        try {
            prefs(context).edit().putString(KEY, root.toString()).apply()
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun get(context: Context, host: String): SitePerm {
        val key = clean(host)
        if (key.isEmpty()) return SitePerm()
        val o = load(context).optJSONObject(key) ?: return SitePerm()
        return SitePerm(
            javaScript = o.optBoolean("js", true),
            images = o.optBoolean("img", true),
            location = o.optBoolean("loc", false),
            media = o.optBoolean("media", false),
            detect = o.optBoolean("detect", true)
        )
    }

    @Synchronized
    fun set(context: Context, host: String, perm: SitePerm) {
        val key = clean(host)
        if (key.isEmpty()) return
        val root = load(context)
        val o = JSONObject()
        o.put("js", perm.javaScript)
        o.put("img", perm.images)
        o.put("loc", perm.location)
        o.put("media", perm.media)
        o.put("detect", perm.detect)
        root.put(key, o)
        save(context, root)
    }

    fun detect(context: Context, host: String): Boolean = get(context, host).detect

    fun setDetect(context: Context, host: String, value: Boolean) {
        update(context, host) { it.copy(detect = value) }
    }

    fun javaScript(context: Context, host: String): Boolean = get(context, host).javaScript

    fun images(context: Context, host: String): Boolean = get(context, host).images

    fun location(context: Context, host: String): Boolean = get(context, host).location

    fun media(context: Context, host: String): Boolean = get(context, host).media

    fun setJavaScript(context: Context, host: String, value: Boolean) {
        update(context, host) { it.copy(javaScript = value) }
    }

    fun setImages(context: Context, host: String, value: Boolean) {
        update(context, host) { it.copy(images = value) }
    }

    fun setLocation(context: Context, host: String, value: Boolean) {
        update(context, host) { it.copy(location = value) }
    }

    fun setMedia(context: Context, host: String, value: Boolean) {
        update(context, host) { it.copy(media = value) }
    }

    private fun update(context: Context, host: String, change: (SitePerm) -> SitePerm) {
        val key = clean(host)
        if (key.isEmpty()) return
        set(context, key, change(get(context, key)))
    }
}
