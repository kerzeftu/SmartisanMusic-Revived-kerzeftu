package com.smartisan.music.data.settings

import com.smartisan.music.data.netease.NeteaseApiException
import com.smartisan.music.data.netease.NeteaseHttpTransport
import com.smartisan.music.data.netease.NeteaseRepository
import com.smartisan.music.data.netease.NeteaseSessionProvider
import com.smartisan.music.data.netease.NeteaseTransportResponse
import com.smartisan.music.data.netease.cache.NeteaseCacheStore
import com.smartisan.music.data.netease.model.NeteaseAudioQuality
import com.smartisan.music.data.netease.model.NeteaseLyrics
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import com.smartisan.music.playback.cloud.NeteaseCloudPlaybackPolicy
import com.smartisan.music.playback.cloud.NeteaseCloudPlaybackSession
import com.smartisan.music.playback.cloud.toCloudPlaybackSnapshot
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseCloudPlaybackPolicyTest {

    private class InMemoryCache : NeteaseCacheStore {
        val json = HashMap<String, JSONObject>()
        val lyrics = HashMap<Long, NeteaseLyrics>()

        override fun getJson(key: String): JSONObject? = json[key]
        override fun putJson(key: String, value: JSONObject, ttlMs: Long) {
            json[key] = value
        }
        override fun removeJson(key: String) { json.remove(key) }
        override fun getLyrics(songId: Long): NeteaseLyrics? = lyrics[songId]
        override fun putLyrics(lyrics: NeteaseLyrics) { this.lyrics[lyrics.songId] = lyrics }
        override fun removeLyrics(songId: Long) { lyrics.remove(songId) }
        override fun clearApiCache() { json.clear() }
        override fun clearAll() { json.clear(); lyrics.clear() }
    }

    private class FakeTransport(
        private val handler: suspend (String, JSONObject) -> NeteaseTransportResponse,
    ) : NeteaseHttpTransport {
        val paths = ArrayList<String>()
        val bodies = ArrayList<JSONObject>()
        override suspend fun post(path: String, body: JSONObject): NeteaseTransportResponse {
            paths += path
            bodies += JSONObject(body.toString())
            return handler(path, body)
        }
    }

    private fun buildPolicy(
        transport: NeteaseHttpTransport,
        snapshot: NeteasePreferencesSnapshot,
    ): NeteaseCloudPlaybackPolicy {
        val session = NeteaseSessionProvider { snapshot }
        val repository = NeteaseRepository(
            transport = transport,
            cache = InMemoryCache(),
            sessionProvider = session,
            clock = { 1_000_000L },
            elapsedClock = { 555L },
        )
        return NeteaseCloudPlaybackPolicy(
            repository = repository,
            session = NeteaseCloudPlaybackSession { session.current().toCloudPlaybackSnapshot() },
        )
    }

    private fun successBody(
        songId: Long,
        url: String,
        level: String,
        bitrate: Long = 320_000L,
        freeTrial: Boolean = false,
    ): JSONObject {
        val item = JSONObject()
            .put("id", songId)
            .put("url", url)
            .put("level", level)
            .put("br", bitrate)
        if (freeTrial) {
            item.put("freeTrialInfo", JSONObject().put("start", 0).put("end", 30))
        }
        return JSONObject()
            .put("code", 200)
            .put("data", JSONArray().put(item))
    }

    private fun emptyPlaybackBody(songId: Long): JSONObject =
        JSONObject()
            .put("code", 200)
            .put(
                "data",
                JSONArray().put(
                    JSONObject()
                        .put("id", songId)
                        .put("url", "")
                        .put("code", 404)
                )
            )

    @Test
    fun `resolve uses the snapshot audio quality and returns the real ip snapshot`() = runBlocking {
        val snapshot = NeteasePreferencesSnapshot(
            cookies = "MUSIC_U=test",
            profile = NeteaseUserProfile(userId = 1L, nickname = "测试用户"),
            audioQuality = NeteaseAudioQuality.Lossless,
            useRealIp = false,
            customRealIp = "203.0.113.8",
        )
        val transport = FakeTransport { _, _ ->
            NeteaseTransportResponse(
                200,
                successBody(
                    songId = SONG_ID,
                    url = "https://m10.music.126.net/a.flac",
                    level = "lossless",
                    bitrate = 999_000L,
                    freeTrial = true,
                ),
            )
        }
        val resolution = buildPolicy(transport, snapshot).resolve(SONG_ID)

        assertEquals("/eapi/song/enhance/player/url/v1", transport.paths.single())
        assertEquals("[$SONG_ID]", transport.bodies.single().getString("ids"))
        assertEquals("lossless", transport.bodies.single().getString("level"))
        assertEquals("flac", transport.bodies.single().getString("encodeType"))
        assertEquals("https://m10.music.126.net/a.flac", resolution.url)
        assertEquals(NeteaseAudioQuality.Lossless, resolution.requestedQuality)
        assertEquals(NeteaseAudioQuality.Lossless, resolution.actualQuality)
        assertFalse(resolution.qualityFallback)
        assertEquals("lossless", resolution.level)
        assertEquals(999_000L, resolution.bitrate)
        assertTrue(resolution.isFreeTrial)
        assertEquals(snapshot.toCloudPlaybackSnapshot(), resolution.snapshot)
        assertEquals(false, resolution.snapshot.useRealIp)
        assertEquals("203.0.113.8", resolution.snapshot.customRealIp)
    }

    @Test
    fun `resolve falls back from unavailable requested quality to exhigh first`() = runBlocking {
        val transport = FakeTransport { _, body ->
            val level = body.getString("level")
            if (level == "hires") {
                NeteaseTransportResponse(200, emptyPlaybackBody(SONG_ID))
            } else {
                NeteaseTransportResponse(
                    200,
                    successBody(SONG_ID, "https://m10.music.126.net/b.mp3", level = level),
                )
            }
        }
        val policy = buildPolicy(transport, NeteasePreferencesSnapshot(audioQuality = NeteaseAudioQuality.Standard))
        val resolution = policy.resolve(SONG_ID, quality = NeteaseAudioQuality.HiRes)

        assertEquals(listOf("hires", "exhigh"), transport.bodies.map { it.getString("level") })
        assertEquals(NeteaseAudioQuality.HiRes, resolution.requestedQuality)
        assertEquals(NeteaseAudioQuality.ExHigh, resolution.actualQuality)
        assertEquals("exhigh", resolution.level)
        assertEquals("https://m10.music.126.net/b.mp3", resolution.url)
        assertTrue(resolution.qualityFallback)
        // Snapshot quality (Standard) is irrelevant once an explicit override is given.
        assertEquals("hires", transport.bodies.first().getString("level"))
    }

    @Test
    fun `resolve without override starts from the snapshot quality`() = runBlocking {
        val transport = FakeTransport { _, body ->
            val level = body.getString("level")
            if (level == "standard") {
                NeteaseTransportResponse(200, emptyPlaybackBody(SONG_ID))
            } else {
                NeteaseTransportResponse(
                    200,
                    successBody(SONG_ID, "https://m10.music.126.net/c.mp3", level = level),
                )
            }
        }
        val policy = buildPolicy(transport, NeteasePreferencesSnapshot(audioQuality = NeteaseAudioQuality.Standard))
        val resolution = policy.resolve(SONG_ID)

        assertEquals(listOf("standard", "exhigh"), transport.bodies.map { it.getString("level") })
        assertEquals(NeteaseAudioQuality.Standard, resolution.requestedQuality)
        assertEquals(NeteaseAudioQuality.ExHigh, resolution.actualQuality)
        assertTrue(resolution.qualityFallback)
    }

    @Test
    fun `fallback chain mirrors the APK without duplicate levels`() {
        assertEquals(
            listOf(NeteaseAudioQuality.HiRes, NeteaseAudioQuality.ExHigh, NeteaseAudioQuality.Standard),
            NeteaseCloudPlaybackPolicy.fallbackChain(NeteaseAudioQuality.HiRes),
        )
        assertEquals(
            listOf(NeteaseAudioQuality.ExHigh, NeteaseAudioQuality.Standard),
            NeteaseCloudPlaybackPolicy.fallbackChain(NeteaseAudioQuality.ExHigh),
        )
        assertEquals(
            listOf(NeteaseAudioQuality.Standard, NeteaseAudioQuality.ExHigh),
            NeteaseCloudPlaybackPolicy.fallbackChain(NeteaseAudioQuality.Standard),
        )
    }

    @Test
    fun `parseQuality maps response levels and ignores unknown values`() {
        assertEquals(NeteaseAudioQuality.Lossless, NeteaseCloudPlaybackPolicy.parseQuality("lossless"))
        assertEquals(NeteaseAudioQuality.ExHigh, NeteaseCloudPlaybackPolicy.parseQuality(" EXHIGH "))
        assertEquals(NeteaseAudioQuality.JyMaster, NeteaseCloudPlaybackPolicy.parseQuality("jymaster"))
        assertNull(NeteaseCloudPlaybackPolicy.parseQuality(""))
        assertNull(NeteaseCloudPlaybackPolicy.parseQuality("unknown"))
    }

    @Test
    fun `resolve throws the APK message after the whole fallback chain fails`() = runBlocking {
        val transport = FakeTransport { _, _ ->
            NeteaseTransportResponse(200, emptyPlaybackBody(SONG_ID))
        }
        val policy = buildPolicy(transport, NeteasePreferencesSnapshot(audioQuality = NeteaseAudioQuality.ExHigh))

        val error = runCatching { policy.resolve(SONG_ID, quality = NeteaseAudioQuality.Lossless) }.exceptionOrNull()

        assertEquals(listOf("lossless", "exhigh", "standard"), transport.bodies.map { it.getString("level") })
        assertTrue(error is NeteaseApiException)
        val apiError = error as NeteaseApiException
        assertEquals(200, apiError.apiCode)
        assertEquals("当前歌曲暂无可用播放源（可能受版权或会员限制）", apiError.message)
    }

    @Test
    fun `resolve does not fall back on transport failures`() = runBlocking {
        var calls = 0
        val transport = FakeTransport { _, _ ->
            calls++
            throw IOException("offline")
        }
        val policy = buildPolicy(transport, NeteasePreferencesSnapshot(audioQuality = NeteaseAudioQuality.Lossless))

        val error = runCatching { policy.resolve(SONG_ID) }.exceptionOrNull()

        assertTrue(error is IOException)
        assertFalse(error is NeteaseApiException)
        assertEquals(1, calls)
    }

    @Test
    fun `forceRefresh bypasses the repository cache while normal resolves reuse it`() = runBlocking {
        var calls = 0
        val transport = FakeTransport { _, _ ->
            calls++
            NeteaseTransportResponse(
                200,
                successBody(SONG_ID, "https://m10.music.126.net/d.mp3", level = "exhigh"),
            )
        }
        val policy = buildPolicy(transport, NeteasePreferencesSnapshot())

        policy.resolve(SONG_ID)
        policy.resolve(SONG_ID)
        assertEquals(1, calls)
        policy.resolve(SONG_ID, forceRefresh = true)
        assertEquals(2, calls)
    }

    @Test
    fun `snapshot exposes the session values used by playback`() = runBlocking {
        val snapshot = NeteasePreferencesSnapshot(
            audioQuality = NeteaseAudioQuality.Sky,
            useRealIp = true,
            customRealIp = "198.51.100.7",
        )
        val policy = buildPolicy(FakeTransport { _, _ -> throw AssertionError("no request expected") }, snapshot)

        assertEquals(
            snapshot.toCloudPlaybackSnapshot(),
            policy.snapshot(),
        )
    }

    private companion object {
        const val SONG_ID = 123456L
    }
}
