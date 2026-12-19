package com.suhub.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.Locale

object Files {
    private const val SUBDIR = "Suhub"
    private const val PRIVATE_DIR = "private_downloads"
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val LOG_MAX_AGE_MS = 7L * DAY_MS

    data class Saved(val uri: String, val path: String?, val size: Long, val name: String)

    data class TreeDoc(val name: String, val uri: Uri, val sizeBytes: Long, val directory: Boolean)

    data class CleanupStats(
        val tempBytes: Long,
        val orphanBytes: Long,
        val orphanCount: Int,
        val logBytes: Long,
        val logCount: Int
    )

    fun tempRoot(context: Context): File = File(context.filesDir, "downloads")

    fun human(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        return when {
            bytes < kb -> "$bytes B"
            bytes < kb * kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            bytes < kb * kb * kb -> String.format(Locale.US, "%.1f MB", bytes / (kb * kb))
            else -> String.format(Locale.US, "%.2f GB", bytes / (kb * kb * kb))
        }
    }

    fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "3gp" -> "video/3gpp"
            "mov" -> "video/quicktime"
            "ts" -> "video/mp2t"
            "zip" -> "application/zip"
            "pdf" -> "application/pdf"
            "apk" -> "application/vnd.android.package-archive"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "opus" -> "audio/opus"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            else -> "*/*"
        }
    }

    fun safeName(raw: String): String {
        var name = raw.replace('/', '_').replace('\u0000', '_').trim()
        if (name.isEmpty()) name = "suhub-" + System.currentTimeMillis()
        if (name.length > 120) {
            val dot = name.lastIndexOf('.')
            name = if (dot > 0 && name.length - dot <= 6) {
                name.substring(0, 100) + name.substring(dot)
            } else {
                name.substring(0, 110)
            }
        }
        return name
    }

    /** A content URI for a file in the app's private download folder, so other apps can open it. */
    fun contentUriForFile(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

    /** Maps a URI of the app's own private download provider back to its file, null otherwise. */
    fun localFile(context: Context, uriStr: String): File? {
        if (!uriStr.startsWith("content://")) return null
        val uri = Uri.parse(uriStr)
        if (uri.authority != context.packageName + ".fileprovider") return null
        val segs = uri.pathSegments
        if (segs.size < 2 || segs[0] != "private") return null
        val name = segs.drop(1).joinToString("/")
        if (name.contains("..")) return null
        return File(File(context.filesDir, PRIVATE_DIR), name)
    }

    /** Copies a finished temp file into the chosen folder, the private folder or Movies/Music/Suhub. */
    fun export(context: Context, src: File, name: String, audio: Boolean): Saved =
        exportInternal(context, src, name, if (audio) 1 else 0)

    /** Direct browser files: audio to Music/Suhub, video to Movies/Suhub, anything else to Download/Suhub. */
    fun exportDirect(context: Context, src: File, name: String): Saved {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        val kind = when (ext) {
            "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac" -> 1
            "mp4", "m4v", "webm", "mkv", "mov", "3gp", "ts" -> 0
            else -> 2
        }
        return exportInternal(context, src, name, kind)
    }

    private fun exportInternal(context: Context, src: File, name: String, kind: Int): Saved {
        val clean = safeName(name)
        val tree = Prefs.downloadTree(context)
        if (tree.isNotEmpty()) {
            val saved = try {
                exportTree(context, Uri.parse(tree), src, clean)
            } catch (_: Throwable) {
                null
            }
            if (saved != null) return saved
        }
        if (Prefs.privateFolder(context)) {
            return exportPrivate(context, src, clean)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            exportQ(context, src, clean, kind)
        } else {
            exportLegacy(src, clean, kind)
        }
    }

    private fun exportTree(context: Context, tree: Uri, src: File, name: String): Saved {
        val resolver = context.contentResolver
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
        val taken = treeDocuments(context, tree).map { it.name }.toSet()
        val target = uniqueName(taken, name)
        val docUri = DocumentsContract.createDocument(resolver, parent, mimeFor(target), target)
            ?: throw IOException("Could not create file in chosen folder")
        try {
            val out = resolver.openOutputStream(docUri) ?: throw IOException("Could not open chosen file")
            out.use { output ->
                src.inputStream().use { input -> input.copyTo(output, 128 * 1024) }
            }
            val savedName = queryDisplayName(context, docUri)?.ifBlank { target } ?: target
            return Saved(docUri.toString(), null, src.length(), savedName)
        } catch (t: Throwable) {
            try {
                DocumentsContract.deleteDocument(resolver, docUri)
            } catch (_: Throwable) {
            }
            throw t
        }
    }

    private fun exportPrivate(context: Context, src: File, name: String): Saved {
        val dir = File(context.filesDir, PRIVATE_DIR)
        if (!dir.exists()) dir.mkdirs()
        try {
            val marker = File(dir, ".nomedia")
            if (!marker.exists()) marker.createNewFile()
        } catch (_: Throwable) {
        }
        val taken = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
        val target = uniqueName(taken, name)
        val file = File(dir, target)
        src.copyTo(file, overwrite = true)
        val uri = try {
            contentUriForFile(context, file).toString()
        } catch (_: Throwable) {
            file.absolutePath
        }
        return Saved(uri, file.absolutePath, file.length(), target)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun exportQ(context: Context, src: File, name: String, kind: Int): Saved {
        val resolver = context.contentResolver
        val folder = when (kind) {
            1 -> Environment.DIRECTORY_MUSIC
            0 -> Environment.DIRECTORY_MOVIES
            else -> Environment.DIRECTORY_DOWNLOADS
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeFor(name))
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder + "/" + SUBDIR)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = when (kind) {
            1 -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            0 -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore insert failed")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("MediaStore open failed")
            out.use { output ->
                src.inputStream().use { input -> input.copyTo(output, 128 * 1024) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Throwable) {
            }
            throw t
        }
        return Saved(uri.toString(), null, src.length(), name)
    }

    @Suppress("DEPRECATION")
    private fun exportLegacy(src: File, name: String, kind: Int): Saved {
        val baseDir = Environment.getExternalStoragePublicDirectory(
            when (kind) {
                1 -> Environment.DIRECTORY_MUSIC
                0 -> Environment.DIRECTORY_MOVIES
                else -> Environment.DIRECTORY_DOWNLOADS
            }
        )
        val dir = File(baseDir, SUBDIR)
        if (!dir.exists()) dir.mkdirs()
        var target = File(dir, name)
        if (target.exists()) {
            val base = name.substringBeforeLast('.', name)
            val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
            var i = 1
            while (target.exists()) {
                target = File(dir, base + " (" + i + ")" + ext)
                i++
            }
        }
        src.copyTo(target, overwrite = true)
        return Saved("", target.absolutePath, target.length(), target.name)
    }

    fun uniqueName(taken: Set<String>, name: String): String {
        if (taken.none { it.equals(name, ignoreCase = true) }) return name
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.') && name.lastIndexOf('.') > 0) "." + name.substringAfterLast('.') else ""
        var i = 1
        while (true) {
            val candidate = "$base ($i)$ext"
            if (taken.none { it.equals(candidate, ignoreCase = true) }) return candidate
            i++
        }
    }

    /** Direct children of a persisted SAF tree folder. */
    fun treeDocuments(context: Context, tree: Uri): List<TreeDoc> {
        val resolver = context.contentResolver
        val treeId = try {
            DocumentsContract.getTreeDocumentId(tree)
        } catch (_: Throwable) {
            return emptyList()
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        val out = ArrayList<TreeDoc>()
        try {
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val size = if (c.isNull(2)) 0L else c.getLong(2)
                    val mime = if (c.isNull(3)) "" else c.getString(3).orEmpty()
                    out.add(
                        TreeDoc(
                            name = name,
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, id),
                            sizeBytes = size,
                            directory = mime == DocumentsContract.Document.MIME_TYPE_DIR
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun queryDisplayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (_: Throwable) {
        null
    }

    /** Persists the picked SAF tree permission and stores its URI as the download folder. */
    fun setDownloadTree(context: Context, uri: Uri): Boolean {
        val app = context.applicationContext
        return try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            app.contentResolver.takePersistableUriPermission(uri, flags)
            Prefs.setDownloadTree(app, uri.toString())
            Prefs.setPrivateMarkerCreated(app, false)
            if (Prefs.privateFolder(app)) syncPrivateMarker(app)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Drops the chosen folder and goes back to Movies/Suhub and Music/Suhub. */
    fun clearDownloadTree(context: Context) {
        val app = context.applicationContext
        val tree = Prefs.downloadTree(app)
        Prefs.setDownloadTree(app, "")
        if (tree.isNotEmpty()) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                app.contentResolver.releasePersistableUriPermission(Uri.parse(tree), flags)
            } catch (_: Throwable) {
            }
        }
        Prefs.setPrivateMarkerCreated(app, false)
        if (Prefs.privateFolder(app)) syncPrivateMarker(app)
    }

    fun treeLabel(context: Context): String {
        val tree = Prefs.downloadTree(context)
        if (tree.isEmpty()) return ""
        val id = try {
            DocumentsContract.getTreeDocumentId(Uri.parse(tree))
        } catch (_: Throwable) {
            ""
        }
        val afterColon = id.substringAfter(':', id).trim('/')
        val name = afterColon.substringAfterLast('/')
        return name.ifEmpty { id.ifEmpty { "Chosen folder" } }
    }

    /** Name of where downloads land, with no label prefix: the screens put their own label before it. */
    fun downloadFolderLabel(context: Context): String {
        if (Prefs.downloadTree(context).isNotEmpty()) return treeLabel(context).ifBlank { "Chosen folder" }
        if (Prefs.privateFolder(context)) return "Private folder (app storage)"
        return "Movies/Suhub, Music/Suhub"
    }

    /** Path of the volume downloads are written to, for the free-space read and pre-download check. */
    fun downloadVolumePath(context: Context): String {
        val tree = Prefs.downloadTree(context)
        if (tree.isNotEmpty()) {
            val id = try {
                DocumentsContract.getTreeDocumentId(Uri.parse(tree))
            } catch (_: Throwable) {
                ""
            }
            if (id.startsWith("raw:")) {
                val path = id.removePrefix("raw:")
                if (path.startsWith("/storage/")) {
                    val volume = path.removePrefix("/storage/").substringBefore('/')
                    if (volume.isNotEmpty()) return "/storage/$volume"
                }
                if (path.startsWith("/")) return path
            }
            return Environment.getExternalStorageDirectory().absolutePath
        }
        if (Prefs.privateFolder(context)) return context.filesDir.absolutePath
        return Environment.getExternalStorageDirectory().absolutePath
    }

    /**
     * Places or removes the .nomedia marker for the private folder option: inside the chosen
     * SAF folder when one is set, otherwise inside the app-storage private download folder.
     */
    fun syncPrivateMarker(context: Context): Boolean {
        val app = context.applicationContext
        val tree = Prefs.downloadTree(app)
        val want = Prefs.privateFolder(app)
        if (tree.isNotEmpty()) {
            val uri = Uri.parse(tree)
            val docs = treeDocuments(app, uri)
            val existing = docs.firstOrNull { it.name == ".nomedia" }
            return if (want) {
                if (existing != null) {
                    Prefs.setPrivateMarkerCreated(app, false)
                    true
                } else {
                    val created = createNoMediaDoc(app, uri)
                    if (created) Prefs.setPrivateMarkerCreated(app, true)
                    created
                }
            } else {
                if (existing != null && Prefs.privateMarkerCreated(app)) {
                    val removed = try {
                        DocumentsContract.deleteDocument(app.contentResolver, existing.uri)
                    } catch (_: Throwable) {
                        false
                    }
                    if (removed) Prefs.setPrivateMarkerCreated(app, false)
                    removed
                } else {
                    Prefs.setPrivateMarkerCreated(app, false)
                    true
                }
            }
        }
        Prefs.setPrivateMarkerCreated(app, false)
        if (!want) return true
        return try {
            val dir = File(app.filesDir, PRIVATE_DIR)
            if (!dir.exists()) dir.mkdirs()
            val marker = File(dir, ".nomedia")
            if (!marker.exists()) marker.createNewFile()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun createNoMediaDoc(context: Context, tree: Uri): Boolean {
        val resolver = context.contentResolver
        return try {
            val treeId = DocumentsContract.getTreeDocumentId(tree)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
            var doc = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", ".nomedia")
                ?: return false
            var name = queryDisplayName(context, doc)
            if (name != null && name != ".nomedia") {
                val renamed = try {
                    DocumentsContract.renameDocument(resolver, doc, ".nomedia")
                } catch (_: Throwable) {
                    null
                }
                if (renamed != null) {
                    doc = renamed
                    name = queryDisplayName(context, doc)
                }
            }
            name == ".nomedia"
        } catch (_: Throwable) {
            false
        }
    }

    fun open(context: Context, task: Task): Boolean {
        val uriStr = task.fileUri ?: return false
        val uri = Uri.parse(uriStr)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeFor(task.fileName.ifBlank { task.title }))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun share(context: Context, task: Task): Boolean {
        val uriStr = task.fileUri ?: return false
        val uri = Uri.parse(uriStr)
        val intent = Intent(Intent.ACTION_SEND)
            .setType(mimeFor(task.fileName.ifBlank { task.title }))
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun deleteFile(context: Context, task: Task): Boolean {
        val uriStr = task.fileUri ?: return true
        if (uriStr.isBlank()) return true
        return FileOps.delete(context, uriStr)
    }

    /** Free space on the volume the downloads actually go to. */
    fun freeBytes(context: Context): Long {
        val path = downloadVolumePath(context)
        return try {
            StatFs(path).availableBytes
        } catch (_: Throwable) {
            try {
                StatFs(context.filesDir.absolutePath).availableBytes
            } catch (_: Throwable) {
                0L
            }
        }
    }

    fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        try {
            dir.walkTopDown().forEach { f -> if (f.isFile) total += f.length() }
        } catch (_: Throwable) {
        }
        return total
    }

    fun appSize(context: Context): Long = dirSize(File(context.applicationInfo.dataDir))

    fun cacheSize(context: Context): Long = dirSize(context.cacheDir)

    fun tempSize(context: Context): Long = dirSize(tempRoot(context))

    /** Empties the app cache folder (thumbnails and other cached files) and returns the bytes freed. */
    fun clearCache(context: Context): Long {
        val dir = context.applicationContext.cacheDir
        val before = dirSize(dir)
        try {
            dir.listFiles()?.forEach { child ->
                try {
                    child.deleteRecursively()
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
        return before
    }

    /** Clears the temporary download folders and returns the bytes freed. */
    fun clearTemp(context: Context): Long {
        val dir = tempRoot(context)
        val before = dirSize(dir)
        try {
            dir.deleteRecursively()
        } catch (_: Throwable) {
        }
        try {
            dir.mkdirs()
        } catch (_: Throwable) {
        }
        return before
    }

    private fun oldLogFiles(context: Context): List<File> {
        val cutoff = System.currentTimeMillis() - LOG_MAX_AGE_MS
        val root = context.applicationContext.filesDir
        val out = ArrayList<File>()
        try {
            root.listFiles()?.forEach { f ->
                val isLog = (f.isFile && f.name.endsWith(".log", ignoreCase = true)) ||
                    (f.isDirectory && f.name.equals("logs", ignoreCase = true))
                if (isLog && f.lastModified() < cutoff) out.add(f)
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun cleanupStats(context: Context, activeIds: Set<String>): CleanupStats {
        val app = context.applicationContext
        val root = tempRoot(app)
        val children = try {
            root.listFiles()?.toList() ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        var orphanBytes = 0L
        var orphanCount = 0
        children.forEach { child ->
            if (child.name !in activeIds) {
                orphanCount++
                orphanBytes += dirSize(child)
            }
        }
        val logs = oldLogFiles(app)
        return CleanupStats(
            tempBytes = dirSize(root),
            orphanBytes = orphanBytes,
            orphanCount = orphanCount,
            logBytes = logs.sumOf { dirSize(it) },
            logCount = logs.size
        )
    }

    /** Removes temp folders not tied to an active task and old logs; returns bytes freed. */
    fun clean(context: Context, activeIds: Set<String>): Long {
        val app = context.applicationContext
        var freed = 0L
        val root = tempRoot(app)
        try {
            root.listFiles()?.toList()?.forEach { child ->
                if (child.name !in activeIds) {
                    val before = dirSize(child)
                    val removed = try {
                        child.deleteRecursively()
                    } catch (_: Throwable) {
                        false
                    }
                    if (removed) freed += before
                }
            }
        } catch (_: Throwable) {
        }
        oldLogFiles(app).forEach { f ->
            val before = dirSize(f)
            val removed = try {
                f.deleteRecursively()
            } catch (_: Throwable) {
                false
            }
            if (removed) freed += before
        }
        return freed
    }

    /** On app start, removes temp folders left behind for more than a day. */
    fun cleanOldTemp(context: Context) {
        val now = System.currentTimeMillis()
        val root = tempRoot(context.applicationContext)
        try {
            root.listFiles()?.forEach { child ->
                if (now - child.lastModified() > DAY_MS) {
                    try {
                        child.deleteRecursively()
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }
}
