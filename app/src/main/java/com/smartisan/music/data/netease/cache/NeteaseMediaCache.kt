package com.smartisan.music.data.netease.cache

import android.content.Context
import java.io.File

/** Store abstraction for remote artwork bytes so tests can swap an in-memory fake. */
interface NeteaseArtworkStore {
    fun get(url: String): ByteArray?
    fun put(url: String, bytes: ByteArray)
    fun remove(url: String)
    fun clear()
}

/**
 * Artwork disk cache under `cacheDir/netease_artwork_cache` (APK directory name).
 * Bounded at [DEFAULT_MAX_BYTES] with an LRU eviction and [DEFAULT_MAX_AGE_MS]
 * expiry so the settings screen's cache cleaner can reclaim it safely.
 */
class NeteaseArtworkCache(
    directory: File,
    maxBytes: Long = DEFAULT_MAX_BYTES,
    maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
    clock: () -> Long = System::currentTimeMillis,
) : NeteaseArtworkStore {
    constructor(
        context: Context,
        maxBytes: Long = DEFAULT_MAX_BYTES,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
        clock: () -> Long = System::currentTimeMillis,
    ) : this(File(context.applicationContext.cacheDir, DIRECTORY_NAME), maxBytes, maxAgeMs, clock)

    private val disk = NeteaseDiskCache(directory, maxBytes, maxAgeMs, clock)

    val directory: File get() = disk.directory

    override fun get(url: String): ByteArray? = disk.get(url.trim())

    override fun put(url: String, bytes: ByteArray) = disk.put(url.trim(), bytes)

    override fun remove(url: String) = disk.remove(url.trim())

    override fun clear() = disk.clear()

    fun trim() = disk.trim()

    fun sizeBytes(): Long = disk.sizeBytes()

    companion object {
        const val DIRECTORY_NAME = "netease_artwork_cache"
        const val DEFAULT_MAX_BYTES: Long = 80L * 1024L * 1024L
        const val DEFAULT_MAX_AGE_MS: Long = 30L * 24L * 60L * 60L * 1000L
    }
}

/**
 * Audio disk cache under `cacheDir/netease_audio_cache` (APK directory name).
 * Settings' cache cleaner may also delete the directory directly; every method
 * tolerates a missing directory.
 */
class NeteaseAudioCache(
    directory: File,
    maxBytes: Long = DEFAULT_MAX_BYTES,
    maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
    clock: () -> Long = System::currentTimeMillis,
) {
    constructor(
        context: Context,
        maxBytes: Long = DEFAULT_MAX_BYTES,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
        clock: () -> Long = System::currentTimeMillis,
    ) : this(File(context.applicationContext.cacheDir, DIRECTORY_NAME), maxBytes, maxAgeMs, clock)

    private val disk = NeteaseDiskCache(directory, maxBytes, maxAgeMs, clock)

    val directory: File get() = disk.directory

    fun get(url: String): ByteArray? = disk.get(url.trim())

    fun put(url: String, bytes: ByteArray) = disk.put(url.trim(), bytes)

    fun remove(url: String) = disk.remove(url.trim())

    fun clear() = disk.clear()

    fun trim() = disk.trim()

    fun sizeBytes(): Long = disk.sizeBytes()

    companion object {
        const val DIRECTORY_NAME = "netease_audio_cache"
        const val DEFAULT_MAX_BYTES: Long = 256L * 1024L * 1024L
        const val DEFAULT_MAX_AGE_MS: Long = 7L * 24L * 60L * 60L * 1000L
    }
}
