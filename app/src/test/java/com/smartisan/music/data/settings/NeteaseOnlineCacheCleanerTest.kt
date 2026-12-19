package com.smartisan.music.data.settings

import com.smartisan.music.data.netease.cache.NeteaseCacheStore
import com.smartisan.music.data.netease.model.NeteaseLyrics
import com.smartisan.music.ui.settings.cloud.NeteaseOnlineCacheCleaner
import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NeteaseOnlineCacheCleanerTest {

    private class InMemoryCache : NeteaseCacheStore {
        val json = HashMap<String, JSONObject>()
        val lyrics = HashMap<Long, NeteaseLyrics>()
        var clearAllCalls = 0
        var clearAllError: RuntimeException? = null

        override fun getJson(key: String): JSONObject? = json[key]
        override fun putJson(key: String, value: JSONObject, ttlMs: Long) { json[key] = value }
        override fun removeJson(key: String) { json.remove(key) }
        override fun getLyrics(songId: Long): NeteaseLyrics? = lyrics[songId]
        override fun putLyrics(lyrics: NeteaseLyrics) { this.lyrics[lyrics.songId] = lyrics }
        override fun removeLyrics(songId: Long) { lyrics.remove(songId) }
        override fun clearApiCache() { json.clear() }
        override fun clearAll() {
            clearAllCalls++
            clearAllError?.let { throw it }
            json.clear()
            lyrics.clear()
        }
    }

    private lateinit var root: File
    private lateinit var artworkDir: File
    private lateinit var audioDir: File
    private lateinit var lyricsDir: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("netease-cache-cleaner-test").toFile()
        artworkDir = File(root, NeteaseOnlineCacheCleaner.ArtworkCacheDir)
        audioDir = File(root, NeteaseOnlineCacheCleaner.AudioCacheDir)
        lyricsDir = File(root, NeteaseOnlineCacheCleaner.LyricsCacheDir)
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun cacheDirWithFile(directory: File): File {
        directory.mkdirs()
        val file = File(directory, "nested/entry.bin")
        file.parentFile?.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3, 4))
        return directory
    }

    private fun cleaner(
        cache: InMemoryCache = InMemoryCache(),
        deleteDirectory: (File) -> Boolean = { it.deleteRecursively() },
    ) = NeteaseOnlineCacheCleaner(
        cacheStore = cache,
        directories = listOf(artworkDir, audioDir, lyricsDir),
        deleteDirectory = deleteDirectory,
    )

    @Test
    fun `clear removes artwork audio and lyrics directories and clears api and lyrics store`() {
        cacheDirWithFile(artworkDir)
        cacheDirWithFile(audioDir)
        cacheDirWithFile(lyricsDir)
        val cache = InMemoryCache()

        val result = cleaner(cache).clear()

        assertTrue(result.isSuccess)
        assertTrue(result.failedEntries.isEmpty())
        assertEquals(1, cache.clearAllCalls)
        assertFalse(artworkDir.exists())
        assertFalse(audioDir.exists())
        assertFalse(lyricsDir.exists())
    }

    @Test
    fun `clear is idempotent when cache directories are missing`() {
        val cache = InMemoryCache()
        var deleteCalls = 0

        val result = cleaner(cache, deleteDirectory = { deleteCalls++; it.deleteRecursively() }).clear()

        assertTrue(result.isSuccess)
        assertEquals(1, cache.clearAllCalls)
        assertEquals(0, deleteCalls)
    }

    @Test
    fun `clear reports a directory that cannot be removed without skipping the others`() {
        cacheDirWithFile(artworkDir)
        cacheDirWithFile(audioDir)
        cacheDirWithFile(lyricsDir)
        val cache = InMemoryCache()

        val result = cleaner(
            cache,
            deleteDirectory = { directory ->
                if (directory.name == NeteaseOnlineCacheCleaner.ArtworkCacheDir) {
                    false
                } else {
                    directory.deleteRecursively()
                }
            },
        ).clear()

        assertFalse(result.isSuccess)
        assertEquals(listOf(NeteaseOnlineCacheCleaner.ArtworkCacheDir), result.failedEntries)
        assertEquals(1, cache.clearAllCalls)
        assertTrue(artworkDir.exists())
        assertFalse(audioDir.exists())
        assertFalse(lyricsDir.exists())
    }

    @Test
    fun `clear counts a throwing delete as a failed directory`() {
        cacheDirWithFile(audioDir)

        val result = cleaner(
            deleteDirectory = { throw SecurityException("denied") },
        ).clear()

        assertFalse(result.isSuccess)
        assertEquals(listOf(NeteaseOnlineCacheCleaner.AudioCacheDir), result.failedEntries)
        assertTrue(audioDir.exists())
    }

    @Test
    fun `clear reports a throwing cache store as api failure`() {
        val cache = InMemoryCache().apply { clearAllError = IllegalStateException("prefs broken") }

        val result = cleaner(cache).clear()

        assertFalse(result.isSuccess)
        assertEquals(listOf("api+lyrics"), result.failedEntries)
        assertEquals(1, cache.clearAllCalls)
    }

    @Test
    fun `clear reports both cache store and directory failures together`() {
        cacheDirWithFile(artworkDir)
        cacheDirWithFile(audioDir)
        val cache = InMemoryCache().apply { clearAllError = RuntimeException("prefs broken") }

        val result = cleaner(
            cache,
            deleteDirectory = { directory ->
                if (directory.name == NeteaseOnlineCacheCleaner.ArtworkCacheDir) false
                else directory.deleteRecursively()
            },
        ).clear()

        assertFalse(result.isSuccess)
        assertEquals(listOf("api+lyrics", NeteaseOnlineCacheCleaner.ArtworkCacheDir), result.failedEntries)
        assertTrue(artworkDir.exists())
        assertFalse(audioDir.exists())
    }

    @Test
    fun `directory names match the APK cache directories`() {
        assertEquals("netease_artwork_cache", NeteaseOnlineCacheCleaner.ArtworkCacheDir)
        assertEquals("netease_audio_cache", NeteaseOnlineCacheCleaner.AudioCacheDir)
        assertEquals("netease_lyrics_cache", NeteaseOnlineCacheCleaner.LyricsCacheDir)
    }
}
