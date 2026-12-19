package com.smartisan.music.data.netease.cache

import android.content.Context
import com.smartisan.music.data.netease.model.NeteaseLyrics
import org.json.JSONObject

interface NeteaseCacheStore {
    fun getJson(key: String): JSONObject?
    fun putJson(key: String, value: JSONObject, ttlMs: Long)
    fun removeJson(key: String)
    fun getLyrics(songId: Long): NeteaseLyrics?
    fun putLyrics(lyrics: NeteaseLyrics)
    fun removeLyrics(songId: Long)
    fun clearApiCache()
    fun clearAll()
}

/**
 * Persistent cache for the recovered NetEase data layer.
 *
 * Two stores are used, matching the APK's separation between response data and lyrics:
 * - `netease_api_cache_v1`: JSON payloads (album/playlist/song/search/...) with a per-entry expiry.
 * - `netease_lyrics_cache`: raw/translated/romanized lyrics keyed by song id. This is the single
 *   lyrics store (T05/UI must not create a second one).
 * - `cacheDir/netease_artwork_cache` and `cacheDir/netease_audio_cache`: bounded disk caches
 *   owned here and cleared by [clearAll] together with the JSON/lyrics stores.
 */
class NeteaseCache(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
) : NeteaseCacheStore {
    private val appContext = context.applicationContext
    private val apiPreferences =
        appContext.getSharedPreferences(API_PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val lyricsPreferences =
        appContext.getSharedPreferences(LYRICS_PREFERENCES_NAME, Context.MODE_PRIVATE)

    /** Remote artwork bytes; bounded at 80 MB / 30 days with LRU eviction. */
    val artworkCache = NeteaseArtworkCache(appContext, clock = clock)

    /** Audio disk cache; bounded at 256 MB / 7 days with LRU eviction. */
    val audioCache = NeteaseAudioCache(appContext, clock = clock)

    override fun getJson(key: String): JSONObject? {
        val raw = apiPreferences.getString(key, null) ?: return null
        return runCatching {
            val wrapper = JSONObject(raw)
            val expiresAt = wrapper.optLong(KEY_EXPIRES_AT, 0L)
            val payload = wrapper.optJSONObject(KEY_PAYLOAD)
            if (payload == null || (expiresAt > 0L && clock() >= expiresAt)) {
                apiPreferences.edit().remove(key).apply()
                null
            } else {
                payload
            }
        }.getOrNull()
    }

    override fun putJson(key: String, value: JSONObject, ttlMs: Long) {
        val wrapper = JSONObject()
            .put(KEY_EXPIRES_AT, if (ttlMs > 0L) clock() + ttlMs else 0L)
            .put(KEY_PAYLOAD, value)
        apiPreferences.edit().putString(key, wrapper.toString()).apply()
    }

    override fun removeJson(key: String) {
        apiPreferences.edit().remove(key).apply()
    }

    override fun getLyrics(songId: Long): NeteaseLyrics? {
        val raw = lyricsPreferences.getString(lyricsKey(songId), null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            NeteaseLyrics(
                songId = songId,
                rawLyric = json.optString(KEY_RAW_LYRIC, ""),
                translatedLyric = json.optStringOrNull(KEY_TRANSLATED_LYRIC),
                romanizedLyric = json.optStringOrNull(KEY_ROMANIZED_LYRIC),
                isPureMusic = json.optBoolean(KEY_IS_PURE_MUSIC, false),
                fetchedAtMs = json.optLong(KEY_FETCHED_AT, 0L),
            )
        }.getOrNull()
    }

    override fun putLyrics(lyrics: NeteaseLyrics) {
        val json = JSONObject()
            .put(KEY_RAW_LYRIC, lyrics.rawLyric)
            .put(KEY_TRANSLATED_LYRIC, lyrics.translatedLyric ?: "")
            .put(KEY_ROMANIZED_LYRIC, lyrics.romanizedLyric ?: "")
            .put(KEY_IS_PURE_MUSIC, lyrics.isPureMusic)
            .put(KEY_FETCHED_AT, lyrics.fetchedAtMs)
        lyricsPreferences.edit().putString(lyricsKey(lyrics.songId), json.toString()).apply()
    }

    override fun removeLyrics(songId: Long) {
        lyricsPreferences.edit().remove(lyricsKey(songId)).apply()
    }

    override fun clearApiCache() {
        apiPreferences.edit().clear().apply()
    }

    override fun clearAll() {
        apiPreferences.edit().clear().apply()
        lyricsPreferences.edit().clear().apply()
        artworkCache.clear()
        audioCache.clear()
    }

    private fun lyricsKey(songId: Long): String = songId.toString()

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key, "").takeIf { it.isNotEmpty() } else null

    companion object {
        const val API_PREFERENCES_NAME = "netease_api_cache_v1"
        const val LYRICS_PREFERENCES_NAME = "netease_lyrics_cache"
        private const val KEY_EXPIRES_AT = "expiresAt"
        private const val KEY_PAYLOAD = "payload"
        private const val KEY_RAW_LYRIC = "rawLyric"
        private const val KEY_TRANSLATED_LYRIC = "translatedLyric"
        private const val KEY_ROMANIZED_LYRIC = "romanizedLyric"
        private const val KEY_IS_PURE_MUSIC = "isPureMusic"
        private const val KEY_FETCHED_AT = "fetchedAtMs"
    }
}
