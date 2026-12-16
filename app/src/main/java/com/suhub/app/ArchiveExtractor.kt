package com.suhub.app

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.util.zip.ZipInputStream

/** Writes a zip into a folder the user picked through SAF, with the same safety rules. */
object ArchiveExtractor {
    fun extract(
        context: Context,
        zipUri: Uri,
        tree: Uri,
        maxBytes: Long = ArchiveSafe.MAX_BYTES,
        onProgress: (Long) -> Unit = {}
    ): ExtractResult {
        val resolver = context.contentResolver
        val treeId = try {
            DocumentsContract.getTreeDocumentId(tree)
        } catch (_: Throwable) {
            return ExtractResult(0, 0, 0, "Chosen folder is not available")
        }
        val dirCache = HashMap<String, String>()
        dirCache[""] = treeId
        fun ensureDir(path: String): String? {
            dirCache[path]?.let { return it }
            val parentPath = path.substringBeforeLast('/', "")
            val name = path.substringAfterLast('/')
            val parentId = ensureDir(parentPath) ?: return null
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, parentId)
            val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
            try {
                resolver.query(
                    kids,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME
                    ),
                    null,
                    null,
                    null
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0)
                        val dn = c.getString(1)
                        if (dn == name) {
                            dirCache[path] = id
                            return id
                        }
                    }
                }
            } catch (_: Throwable) {
            }
            val created = try {
                DocumentsContract.createDocument(
                    resolver,
                    parentUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    name
                )
            } catch (_: Throwable) {
                null
            } ?: return null
            val id = DocumentsContract.getDocumentId(created)
            dirCache[path] = id
            return id
        }
        var files = 0
        var bytes = 0L
        var skipped = 0
        return try {
            val input = resolver.openInputStream(zipUri)
                ?: return ExtractResult(0, 0, 0, "Could not open the archive")
            input.use { raw ->
                ZipInputStream(raw).use { zis ->
                    var count = 0
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        count++
                        if (count > ArchiveSafe.MAX_ENTRIES) {
                            return ExtractResult(files, bytes, skipped, "Archive has too many entries")
                        }
                        if (entry.isDirectory) continue
                        val clean = ArchiveSafe.normalize(entry.name)
                        if (clean == null) {
                            skipped++
                            continue
                        }
                        val parentPath = clean.substringBeforeLast('/', "")
                        val fileName = clean.substringAfterLast('/')
                        val parentId = ensureDir(parentPath)
                        if (parentId == null) {
                            skipped++
                            continue
                        }
                        val parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, parentId)
                        val doc = try {
                            DocumentsContract.createDocument(resolver, parentUri, Files.mimeFor(fileName), fileName)
                        } catch (_: Throwable) {
                            null
                        }
                        if (doc == null) {
                            skipped++
                            continue
                        }
                        resolver.openOutputStream(doc)?.use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = zis.read(buf)
                                if (n <= 0) break
                                bytes += n
                                if (bytes > maxBytes) {
                                    try {
                                        out.close()
                                        DocumentsContract.deleteDocument(resolver, doc)
                                    } catch (_: Throwable) {
                                    }
                                    return ExtractResult(files, bytes, skipped, "Archive is larger than the limit")
                                }
                                out.write(buf, 0, n)
                            }
                        }
                        files++
                        onProgress(bytes)
                    }
                }
            }
            ExtractResult(files, bytes, skipped, null)
        } catch (t: Throwable) {
            ExtractResult(files, bytes, skipped, t.message ?: "Could not read archive")
        }
    }
}
