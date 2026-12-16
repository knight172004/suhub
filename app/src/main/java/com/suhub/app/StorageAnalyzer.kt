package com.suhub.app

import android.content.Context
import java.io.File

/** Folder tree of downloads and app storage, plus the largest files so they can be deleted. */
object StorageAnalyzer {
    data class FolderRow(val name: String, val path: String, val sizeBytes: Long, val depth: Int, val isDir: Boolean)
    data class BigFile(val name: String, val path: String, val uri: String, val sizeBytes: Long, val location: String)
    data class Report(val folders: List<FolderRow>, val files: List<BigFile>, val totalBytes: Long)

    fun scan(context: Context): Report {
        val app = context.applicationContext
        val folders = ArrayList<FolderRow>()
        val allFiles = ArrayList<BigFile>()
        var total = 0L
        val roots = listOf(
            "App files" to app.filesDir,
            "Cache" to app.cacheDir,
            "Code cache" to app.codeCacheDir
        )
        roots.forEach { (label, dir) ->
            if (dir == null || !dir.exists()) return@forEach
            val size = Files.dirSize(dir)
            total += size
            folders.add(FolderRow(label, dir.absolutePath, size, 0, true))
            try {
                dir.listFiles()?.sortedByDescending { Files.dirSize(it) }?.take(25)?.forEach { child ->
                    val childSize = if (child.isDirectory) Files.dirSize(child) else child.length()
                    folders.add(FolderRow(child.name, child.absolutePath, childSize, 1, child.isDirectory))
                    if (child.isDirectory) {
                        try {
                            child.listFiles()?.sortedByDescending { it.length() }?.take(12)?.forEach { sub ->
                                val subSize = if (sub.isDirectory) Files.dirSize(sub) else sub.length()
                                folders.add(FolderRow(sub.name, sub.absolutePath, subSize, 2, sub.isDirectory))
                            }
                        } catch (_: Throwable) {
                        }
                    }
                }
            } catch (_: Throwable) {
            }
            try {
                dir.walkTopDown().forEach { f ->
                    if (f.isFile && f.length() > 64 * 1024) {
                        allFiles.add(BigFile(f.name, f.absolutePath, "", f.length(), label))
                    }
                }
            } catch (_: Throwable) {
            }
        }
        try {
            val downloaded = FileOps.scan(app)
            downloaded.forEach { ref ->
                allFiles.add(BigFile(ref.name, "", ref.uri, ref.sizeBytes, ref.location))
            }
            downloaded.groupBy { it.location }.forEach { (loc, refs) ->
                folders.add(FolderRow(loc, "", refs.sumOf { it.sizeBytes }, 0, true))
            }
        } catch (_: Throwable) {
        }
        val sorted = allFiles.sortedByDescending { it.sizeBytes }.take(25)
        return Report(folders.take(80), sorted, total)
    }

    fun deleteFile(context: Context, file: BigFile): Boolean {
        if (file.uri.isNotEmpty()) return FileOps.delete(context, file.uri)
        if (file.path.isEmpty()) return false
        return try {
            val f = File(file.path)
            if (f.isDirectory) f.deleteRecursively() else f.delete()
        } catch (_: Throwable) {
            false
        }
    }
}
