package com.suhub.app

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * File manager operations over the app's download folders: scanning, deleting, renaming and
 * moving. Handles MediaStore entries, the chosen SAF folder, the private app-storage folder
 * and legacy file paths.
 */
object FileOps {
    data class FileRef(val uri: String, val name: String, val sizeBytes: Long, val location: String)

    enum class Dest(val title: String) {
        MOVIES("Movies/Suhub"),
        MUSIC("Music/Suhub"),
        DOWNLOADS("Download/Suhub"),
        CHOSEN("Chosen folder")
    }

    sealed class MoveResult {
        data class Moved(val ref: FileRef) : MoveResult()
        object SameFolder : MoveResult()
        object Failed : MoveResult()
    }

    fun destinations(context: Context): List<Dest> =
        if (Prefs.downloadTree(context).isNotEmpty()) Dest.values().toList()
        else listOf(Dest.MOVIES, Dest.MUSIC, Dest.DOWNLOADS)

    fun delete(context: Context, uriStr: String): Boolean {
        if (uriStr.isBlank()) return false
        val local = Files.localFile(context, uriStr)
        if (local != null) {
            return try {
                local.delete()
            } catch (_: Throwable) {
                false
            }
        }
        if (uriStr.startsWith("/")) {
            return try {
                File(uriStr).delete()
            } catch (_: Throwable) {
                false
            }
        }
        if (!uriStr.startsWith("content://")) return false
        val uri = Uri.parse(uriStr)
        if (uriStr.startsWith("content://com.android.externalstorage.documents")) {
            return try {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            } catch (_: Throwable) {
                false
            }
        }
        return try {
            context.contentResolver.delete(uri, null, null) > 0
        } catch (_: Throwable) {
            false
        }
    }

    fun scan(context: Context): List<FileRef> {
        val app = context.applicationContext
        val tree = Prefs.downloadTree(app)
        if (tree.isNotEmpty()) {
            return Files.treeDocuments(app, Uri.parse(tree))
                .filter { !it.directory && !it.name.startsWith(".") }
                .map { FileRef(it.uri.toString(), it.name, it.sizeBytes, "Chosen folder") }
                .sortedBy { it.name.lowercase() }
        }
        if (Prefs.privateFolder(app)) {
            return scanPrivate(app)
        }
        return scanPublic(app)
    }

    private fun scanPrivate(context: Context): List<FileRef> {
        val dir = File(context.filesDir, "private_downloads")
        val out = ArrayList<FileRef>()
        try {
            dir.listFiles()?.forEach { f ->
                if (f.isFile && !f.name.startsWith(".")) {
                    val uri = try {
                        Files.contentUriForFile(context, f).toString()
                    } catch (_: Throwable) {
                        f.absolutePath
                    }
                    out.add(FileRef(uri, f.name, f.length(), "Private folder"))
                }
            }
        } catch (_: Throwable) {
        }
        return out.sortedBy { it.name.lowercase() }
    }

    private fun scanPublic(context: Context): List<FileRef> {
        val out = ArrayList<FileRef>()
        val names = listOf(Environment.DIRECTORY_MOVIES, Environment.DIRECTORY_MUSIC, Environment.DIRECTORY_DOWNLOADS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Files.getContentUri("external")
            val paths = names.map { "$it/Suhub/" }
            val placeholders = paths.joinToString(",") { "?" }
            try {
                resolver.query(
                    collection,
                    arrayOf(
                        MediaStore.MediaColumns._ID,
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.SIZE,
                        MediaStore.MediaColumns.RELATIVE_PATH
                    ),
                    MediaStore.MediaColumns.RELATIVE_PATH + " IN (" + placeholders + ")",
                    paths.toTypedArray(),
                    null
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val name = c.getString(1) ?: continue
                        val size = if (c.isNull(2)) 0L else c.getLong(2)
                        val rel = if (c.isNull(3)) "" else c.getString(3).orEmpty()
                        val base = when {
                            rel.startsWith(Environment.DIRECTORY_MUSIC) -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                            rel.startsWith(Environment.DIRECTORY_MOVIES) -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
                        }
                        val uri = ContentUris.withAppendedId(base, id)
                        val location = when {
                            rel.startsWith(Environment.DIRECTORY_MUSIC) -> "Music/Suhub"
                            rel.startsWith(Environment.DIRECTORY_MOVIES) -> "Movies/Suhub"
                            else -> "Download/Suhub"
                        }
                        out.add(FileRef(uri.toString(), name, size, location))
                    }
                }
            } catch (_: Throwable) {
            }
        } else {
            @Suppress("DEPRECATION")
            names.forEach { dirName ->
                val dir = File(Environment.getExternalStoragePublicDirectory(dirName), "Suhub")
                val location = when (dirName) {
                    Environment.DIRECTORY_MUSIC -> "Music/Suhub"
                    Environment.DIRECTORY_MOVIES -> "Movies/Suhub"
                    else -> "Download/Suhub"
                }
                try {
                    dir.listFiles()?.forEach { f ->
                        if (f.isFile && !f.name.startsWith(".")) {
                            out.add(FileRef(f.absolutePath, f.name, f.length(), location))
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }
        return out.sortedBy { it.name.lowercase() }
    }

    fun rename(context: Context, ref: FileRef, raw: String): FileRef? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val ext = ref.name.substringAfterLast('.', "")
        var target = Files.safeName(trimmed)
        if (ext.isNotEmpty() && !target.contains('.')) target = "$target.$ext"
        val local = Files.localFile(context, ref.uri)
        if (local != null || ref.uri.startsWith("/")) {
            val old = local ?: File(ref.uri)
            if (!old.isFile) return null
            val parent = old.parentFile ?: return null
            val taken = parent.listFiles()
                ?.filter { it.absolutePath != old.absolutePath }
                ?.map { it.name }
                ?.toSet()
                ?: emptySet()
            val finalName = Files.uniqueName(taken, target)
            val dest = File(parent, finalName)
            if (!old.renameTo(dest)) return null
            val newUri = if (local != null) {
                try {
                    Files.contentUriForFile(context, dest).toString()
                } catch (_: Throwable) {
                    dest.absolutePath
                }
            } else {
                dest.absolutePath
            }
            return FileRef(newUri, dest.name, dest.length(), ref.location)
        }
        if (ref.uri.startsWith("content://com.android.externalstorage.documents")) {
            val newUri = try {
                DocumentsContract.renameDocument(context.contentResolver, Uri.parse(ref.uri), target)
            } catch (_: Throwable) {
                null
            } ?: return null
            val name = Files.queryDisplayName(context, newUri)?.ifBlank { target } ?: target
            return FileRef(newUri.toString(), name, ref.sizeBytes, ref.location)
        }
        if (!ref.uri.startsWith("content://")) return null
        val uri = Uri.parse(ref.uri)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, target)
            put(MediaStore.MediaColumns.MIME_TYPE, Files.mimeFor(target))
        }
        val changed = try {
            context.contentResolver.update(uri, values, null, null)
        } catch (_: Throwable) {
            try {
                context.contentResolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, target) },
                    null,
                    null
                )
            } catch (_: Throwable) {
                0
            }
        }
        if (changed <= 0) return null
        return FileRef(ref.uri, target, ref.sizeBytes, ref.location)
    }

    private fun locationOf(context: Context, ref: FileRef): String {
        if (ref.location.isNotBlank()) return ref.location
        if (Files.localFile(context, ref.uri) != null) return "Private folder"
        if (ref.uri.startsWith("content://com.android.externalstorage.documents")) return "Chosen folder"
        if (ref.uri.startsWith("content://media/")) {
            try {
                context.contentResolver.query(
                    Uri.parse(ref.uri),
                    arrayOf(MediaStore.MediaColumns.RELATIVE_PATH),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val rel = c.getString(0) ?: ""
                        return when {
                            rel.startsWith(Environment.DIRECTORY_MUSIC) -> "Music/Suhub"
                            rel.startsWith(Environment.DIRECTORY_MOVIES) -> "Movies/Suhub"
                            rel.startsWith(Environment.DIRECTORY_DOWNLOADS) -> "Download/Suhub"
                            else -> ""
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        if (ref.uri.startsWith("/")) {
            val path = ref.uri
            return when {
                path.contains("/Music/") -> "Music/Suhub"
                path.contains("/Movies/") -> "Movies/Suhub"
                path.contains("/Download/") -> "Download/Suhub"
                else -> ""
            }
        }
        return ""
    }

    fun move(context: Context, ref: FileRef, dest: Dest): MoveResult {
        val app = context.applicationContext
        if (locationOf(context, ref) == dest.title) return MoveResult.SameFolder
        val target: FileRef? = when (dest) {
            Dest.CHOSEN -> {
                val tree = Prefs.downloadTree(app)
                if (tree.isEmpty()) null else copyToTree(app, Uri.parse(tree), ref)
            }
            Dest.MOVIES -> copyToPublic(app, ref, 0)
            Dest.MUSIC -> copyToPublic(app, ref, 1)
            Dest.DOWNLOADS -> copyToPublic(app, ref, 2)
        }
        if (target == null) return MoveResult.Failed
        val removed = delete(context, ref.uri)
        if (!removed) {
            delete(context, target.uri)
            return MoveResult.Failed
        }
        return MoveResult.Moved(target)
    }

    private fun copyToTree(context: Context, tree: Uri, ref: FileRef): FileRef? {
        val resolver = context.contentResolver
        var docUri: Uri? = null
        return try {
            val treeId = DocumentsContract.getTreeDocumentId(tree)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
            val taken = Files.treeDocuments(context, tree).map { it.name }.toSet()
            val name = Files.uniqueName(taken, ref.name)
            val created = DocumentsContract.createDocument(resolver, parent, Files.mimeFor(name), name)
                ?: return null
            docUri = created
            val input = openInput(context, ref.uri) ?: throw IOException("Cannot read source")
            var written = 0L
            input.use { src ->
                val out = resolver.openOutputStream(created) ?: throw IOException("Cannot open destination")
                out.use { dst -> written = copyStream(src, dst) }
            }
            val savedName = Files.queryDisplayName(context, created)?.ifBlank { name } ?: name
            FileRef(created.toString(), savedName, written, "Chosen folder")
        } catch (_: Throwable) {
            val created = docUri
            if (created != null) {
                try {
                    DocumentsContract.deleteDocument(resolver, created)
                } catch (_: Throwable) {
                }
            }
            null
        }
    }

    private fun copyToPublic(context: Context, ref: FileRef, kind: Int): FileRef? {
        val location = when (kind) {
            1 -> "Music/Suhub"
            0 -> "Movies/Suhub"
            else -> "Download/Suhub"
        }
        val folder = when (kind) {
            1 -> Environment.DIRECTORY_MUSIC
            0 -> Environment.DIRECTORY_MOVIES
            else -> Environment.DIRECTORY_DOWNLOADS
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, ref.name)
                put(MediaStore.MediaColumns.MIME_TYPE, Files.mimeFor(ref.name))
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder + "/Suhub")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = when (kind) {
                1 -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                0 -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }
            val uri = resolver.insert(collection, values) ?: return null
            return try {
                val input = openInput(context, ref.uri) ?: throw IOException("Cannot read source")
                var written = 0L
                input.use { src ->
                    val out = resolver.openOutputStream(uri) ?: throw IOException("Cannot open destination")
                    out.use { dst -> written = copyStream(src, dst) }
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                FileRef(uri.toString(), ref.name, written, location)
            } catch (_: Throwable) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Throwable) {
                }
                null
            }
        }
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(folder), "Suhub")
        if (!dir.exists() && !dir.mkdirs()) return null
        val taken = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
        val name = Files.uniqueName(taken, ref.name)
        val dest = File(dir, name)
        return try {
            val input = openInput(context, ref.uri) ?: throw IOException("Cannot read source")
            var written = 0L
            input.use { src ->
                FileOutputStream(dest).use { dst -> written = copyStream(src, dst) }
            }
            FileRef(dest.absolutePath, name, written, location)
        } catch (_: Throwable) {
            try {
                dest.delete()
            } catch (_: Throwable) {
            }
            null
        }
    }

    private fun openInput(context: Context, uriStr: String): InputStream? = try {
        val local = Files.localFile(context, uriStr)
        when {
            local != null -> local.inputStream()
            uriStr.startsWith("/") -> File(uriStr).inputStream()
            uriStr.startsWith("content://") -> context.contentResolver.openInputStream(Uri.parse(uriStr))
            else -> null
        }
    } catch (_: Throwable) {
        null
    }

    private fun copyStream(input: InputStream, output: OutputStream): Long {
        val buf = ByteArray(128 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            output.write(buf, 0, read)
            total += read
        }
        return total
    }
    fun privateDir(context: Context): File = File(context.applicationContext.filesDir, "private_downloads")

    fun scanPrivateFolder(context: Context): List<FileRef> {
        val dir = privateDir(context)
        val out = ArrayList<FileRef>()
        try {
            dir.listFiles()?.forEach { f ->
                if (f.isFile && !f.name.startsWith(".")) {
                    val uri = try {
                        Files.contentUriForFile(context, f).toString()
                    } catch (_: Throwable) {
                        f.absolutePath
                    }
                    out.add(FileRef(uri, f.name, f.length(), "Private folder"))
                }
            }
        } catch (_: Throwable) {
        }
        return out.sortedBy { it.name.lowercase() }
    }

    fun moveToPrivate(context: Context, ref: FileRef): FileRef? {
        val app = context.applicationContext
        val dir = privateDir(app)
        if (!dir.exists()) dir.mkdirs()
        try {
            val marker = File(dir, ".nomedia")
            if (!marker.exists()) marker.createNewFile()
        } catch (_: Throwable) {
        }
        val taken = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
        val name = Files.uniqueName(taken, ref.name)
        val dest = File(dir, name)
        val copied = try {
            val input = openInput(app, ref.uri) ?: return null
            input.use { src ->
                FileOutputStream(dest).use { dst -> copyStream(src, dst) }
            }
            true
        } catch (_: Throwable) {
            try {
                dest.delete()
            } catch (_: Throwable) {
            }
            false
        }
        if (!copied) return null
        delete(app, ref.uri)
        val uri = try {
            Files.contentUriForFile(app, dest).toString()
        } catch (_: Throwable) {
            dest.absolutePath
        }
        return FileRef(uri, name, dest.length(), "Private folder")
    }

}
