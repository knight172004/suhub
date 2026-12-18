package com.suhub.app.browser

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream

/** Saves a scrolling screenshot as a PNG in Pictures/Suhub. */
object ScreenshotSaver {

    fun save(context: Context, bitmap: Bitmap, baseName: String): String? {
        val safe = baseName.trim().lowercase()
            .replace(Regex("[^a-z0-9._-]+"), "-")
            .trim('-')
            .ifBlank { "screenshot" }
            .take(48)
        val name = safe + "-" + System.currentTimeMillis() + ".png"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Suhub")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                var ok = false
                resolver.openOutputStream(uri)?.use { out ->
                    ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                if (!ok) {
                    try {
                        resolver.delete(uri, null, null)
                    } catch (_: Throwable) {
                    }
                    return null
                }
                "Pictures/Suhub/$name"
            } else {
                saveLegacy(context, bitmap, name)
            }
        } catch (_: Throwable) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(context: Context, bitmap: Bitmap, name: String): String? {
        val dir = try {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Suhub")
        } catch (_: Throwable) {
            null
        }
        if (dir != null) {
            try {
                if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("no dir")
                val file = File(dir, name)
                FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
                return "Pictures/Suhub/$name"
            } catch (_: Throwable) {
            }
        }
        val fallback = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
        val dir2 = File(fallback, "Suhub")
        if (!dir2.exists()) dir2.mkdirs()
        val file = File(dir2, name)
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        return file.absolutePath
    }
}
