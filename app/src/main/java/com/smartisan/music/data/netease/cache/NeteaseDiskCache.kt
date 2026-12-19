package com.smartisan.music.data.netease.cache

import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Bounded, best-effort disk cache used by the online artwork/audio caches.
 *
 * Files are keyed by the SHA-256 of the URL and evicted least-recently-used
 * (lastModified is refreshed on every read) until the total size fits
 * [maxBytes]. A non-positive [maxAgeMs] disables TTL checks. Every operation is
 * failure tolerant so a corrupt or unwritable cache directory never turns into
 * a playback error.
 */
class NeteaseDiskCache(
    val directory: File,
    val maxBytes: Long = DEFAULT_MAX_BYTES,
    val maxAgeMs: Long = 0L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    init {
        require(maxBytes > 0L) { "maxBytes must be positive" }
    }

    fun get(key: String): ByteArray? {
        if (key.isBlank()) return null
        val file = fileFor(key)
        if (!file.isFile) return null
        val now = clock()
        if (maxAgeMs > 0L && now - file.lastModified() > maxAgeMs) {
            runCatching { file.delete() }
            return null
        }
        return runCatching {
            val bytes = file.readBytes()
            if (bytes.isEmpty()) {
                file.delete()
                null
            } else {
                file.setLastModified(now)
                bytes
            }
        }.getOrNull()
    }

    fun put(key: String, bytes: ByteArray) {
        if (key.isBlank() || bytes.isEmpty()) return
        if (bytes.size.toLong() > maxBytes) {
            remove(key)
            return
        }
        runCatching {
            if (!directory.exists()) directory.mkdirs()
            val target = fileFor(key)
            val temp = File(directory, target.name + ".tmp")
            temp.writeBytes(bytes)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                target.writeBytes(bytes)
                temp.delete()
            }
            target.setLastModified(clock())
            trim()
        }
    }

    fun remove(key: String) {
        if (key.isBlank()) return
        runCatching { fileFor(key).delete() }
    }

    /** Deletes every file owned by this cache. The directory itself is kept. */
    fun clear() {
        runCatching {
            directory.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    /** Evicts oldest files until [sizeBytes] is within [maxBytes]. */
    fun trim() {
        runCatching {
            val files = directory.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
            var total = files.sumOf { it.length() }
            for (file in files) {
                if (total <= maxBytes) break
                val length = file.length()
                if (file.delete()) total -= length
            }
        }
    }

    fun sizeBytes(): Long = runCatching {
        directory.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    }.getOrDefault(0L)

    private fun fileFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { String.format(Locale.US, "%02x", it) }
        return File(directory, name)
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 32L * 1024L * 1024L
    }
}
