package com.smartisan.music.ui.settings.cloud

import android.content.Context
import com.smartisan.music.data.netease.cache.NeteaseCacheStore
import java.io.File

/**
 * Clears every on-disk store owned by online playback:
 * - API responses and lyrics through [NeteaseCacheStore.clearAll];
 * - cover artwork and cached audio directories, rooted at `cacheDir` with the
 *   APK directory names (`netease_artwork_cache`, `netease_audio_cache`), plus
 *   the APK lyrics directory name for completeness.
 *
 * The APK exposes no explicit public "clear artwork" call, so the directories
 * are removed directly. A store that cannot be cleared is reported in the
 * result instead of being counted as success.
 */
class NeteaseOnlineCacheCleaner(
    private val cacheStore: NeteaseCacheStore,
    private val directories: List<File>,
    private val deleteDirectory: (File) -> Boolean = { directory -> directory.deleteRecursively() },
) : NeteaseOnlineCacheClearer {

    override fun clear(): NeteaseOnlineCacheClearResult {
        val failed = mutableListOf<String>()
        try {
            cacheStore.clearAll()
        } catch (_: Exception) {
            failed += ApiAndLyricsEntry
        }
        directories.forEach { directory ->
            if (directory.exists()) {
                val deleted = try {
                    deleteDirectory(directory)
                } catch (_: Exception) {
                    false
                }
                if (!deleted) failed += directory.name
            }
        }
        return NeteaseOnlineCacheClearResult(failedEntries = failed.toList())
    }

    companion object {
        const val ArtworkCacheDir = "netease_artwork_cache"
        const val AudioCacheDir = "netease_audio_cache"
        const val LyricsCacheDir = "netease_lyrics_cache"
        internal const val ApiAndLyricsEntry = "api+lyrics"

        fun create(context: Context, cacheStore: NeteaseCacheStore): NeteaseOnlineCacheCleaner {
            val cacheDir = context.applicationContext.cacheDir
            return NeteaseOnlineCacheCleaner(
                cacheStore = cacheStore,
                directories = listOf(
                    File(cacheDir, ArtworkCacheDir),
                    File(cacheDir, AudioCacheDir),
                    File(cacheDir, LyricsCacheDir),
                ),
            )
        }
    }
}
