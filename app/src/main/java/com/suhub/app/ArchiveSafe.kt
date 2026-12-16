package com.suhub.app

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

data class ExtractResult(val files: Int, val bytes: Long, val skipped: Int, val error: String?)

/** Zip extraction rules: entry names cannot escape the destination and total size is capped. */
object ArchiveSafe {
    const val MAX_BYTES = 2L * 1024L * 1024L * 1024L
    const val MAX_ENTRIES = 4000

    /** A zip entry name made relative, or null when it is unsafe to extract. */
    fun normalize(name: String): String? {
        val raw = name.replace('\\', '/').trim()
        if (raw.isEmpty() || raw.contains('\u0000')) return null
        if (raw.startsWith("/")) return null
        if (raw.length >= 2 && raw[1] == ':') return null
        val parts = raw.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        if (parts.any { it == ".." || it == "." }) return null
        if (parts[0].contains(':')) return null
        return parts.joinToString("/")
    }

    /** The target file under root, or null when the cleaned path would leave root. */
    fun resolve(root: File, name: String): File? {
        val clean = normalize(name) ?: return null
        return try {
            val rootCanonical = root.canonicalFile
            val target = File(rootCanonical, clean).canonicalFile
            val prefix = rootCanonical.path + File.separator
            if (target.path.startsWith(prefix)) target else null
        } catch (_: Throwable) {
            null
        }
    }

    fun extract(
        zip: InputStream,
        dest: File,
        maxBytes: Long = MAX_BYTES,
        onProgress: (Long) -> Unit = {}
    ): ExtractResult {
        var files = 0
        var bytes = 0L
        var skipped = 0
        if (!dest.exists()) dest.mkdirs()
        return try {
            ZipInputStream(zip).use { zis ->
                var count = 0
                while (true) {
                    val entry = zis.nextEntry ?: break
                    count++
                    if (count > MAX_ENTRIES) {
                        return ExtractResult(files, bytes, skipped, "Archive has too many entries")
                    }
                    if (entry.isDirectory) continue
                    val target = resolve(dest, entry.name)
                    if (target == null) {
                        skipped++
                        continue
                    }
                    target.parentFile?.mkdirs()
                    target.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            bytes += n
                            if (bytes > maxBytes) {
                                try {
                                    target.delete()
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
            ExtractResult(files, bytes, skipped, null)
        } catch (t: Throwable) {
            ExtractResult(files, bytes, skipped, t.message ?: "Could not read archive")
        }
    }
}
