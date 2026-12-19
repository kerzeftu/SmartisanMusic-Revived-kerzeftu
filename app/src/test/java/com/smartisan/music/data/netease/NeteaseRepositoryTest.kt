package com.smartisan.music.data.netease

import com.smartisan.music.data.netease.cache.NeteaseCacheStore
import com.smartisan.music.data.netease.model.NeteaseAlbumBrief
import com.smartisan.music.data.netease.model.NeteaseArtistBrief
import com.smartisan.music.data.netease.model.NeteaseAudioQuality
import com.smartisan.music.data.netease.model.NeteaseLyrics
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseTrack
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class NeteaseRepositoryTest {

    private class InMemoryCache : NeteaseCacheStore {
        val json = HashMap<String, JSONObject>()
        val lyrics = HashMap<Long, NeteaseLyrics>()
        var putJsonCount = 0

        override fun getJson(key: String): JSONObject? = json[key]
        override fun putJson(key: String, value: JSONObject, ttlMs: Long) {
            json[key] = value
            putJsonCount++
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

    private fun loggedIn(quality: NeteaseAudioQuality = NeteaseAudioQuality.Lossless) =
        NeteaseSessionProvider {
            NeteasePreferencesSnapshot(
                cookies = "MUSIC_U=test",
                profile = NeteaseUserProfile(userId = 1L, nickname = "测试用户"),
                audioQuality = quality,
            )
        }

    private fun repository(
        transport: NeteaseHttpTransport,
        cache: InMemoryCache = InMemoryCache(),
        session: NeteaseSessionProvider = loggedIn(),
    ) = NeteaseRepository(
        transport = transport,
        cache = cache,
        sessionProvider = session,
        clock = { 1_000_000L },
        elapsedClock = { 555L },
    )

    @Test
    fun `lyrics are cached and forceRefresh refetches with APK request body`() = runBlocking {
        var calls = 0
        val transport = FakeTransport { path, _ ->
            calls++
            val text = if (calls == 1) "[00:01.00]第一句" else "[00:01.00]新歌词"
            NeteaseTransportResponse(200, JSONObject().put("lrc", JSONObject().put("lyric", text)))
        }
        val cache = InMemoryCache()
        val repository = repository(transport, cache)

        val first = repository.lyrics(42L)
        assertEquals("[00:01.00]第一句", first.rawLyric)
        assertEquals("/eapi/song/lyric/v1", transport.paths.single())
        val body = transport.bodies.single()
        assertEquals(42L, body.getLong("id"))
        assertEquals(false, body.getBoolean("cp"))
        assertEquals(0, body.getInt("lv"))
        assertEquals(0, body.getInt("yrv"))
        assertEquals(1_000_000L, first.fetchedAtMs)

        val cached = repository.lyrics(42L)
        assertEquals("[00:01.00]第一句", cached.rawLyric)
        assertEquals(1, transport.paths.size)

        val refreshed = repository.lyrics(42L, forceRefresh = true)
        assertEquals("[00:01.00]新歌词", refreshed.rawLyric)
        assertEquals(2, transport.paths.size)
        assertEquals(refreshed.rawLyric, cache.lyrics[42L]!!.rawLyric)
    }

    @Test
    fun `lyrics fall back to cached copy when network fails`() = runBlocking {
        val cached = InMemoryCache().apply {
            putLyrics(NeteaseLyrics(songId = 7L, rawLyric = "[00:00.00]旧缓存", fetchedAtMs = 5L))
        }
        var fail = false
        val transport = FakeTransport { _, _ ->
            if (fail) throw IOException("offline")
            NeteaseTransportResponse(200, JSONObject().put("lrc", JSONObject().put("lyric", "[00:00.00]新")))
        }
        val repository = repository(transport, cached)
        assertEquals("[00:00.00]旧缓存", repository.lyrics(7L).rawLyric)
        assertEquals(0, transport.paths.size)
        fail = true
        assertEquals("[00:00.00]旧缓存", repository.lyrics(7L, forceRefresh = true).rawLyric)
    }

    @Test
    fun `lyrics error without cache is not faked`() = runBlocking {
        val transport = FakeTransport { _, _ ->
            NeteaseTransportResponse(400, JSONObject().put("message", "需要登录"))
        }
        val repository = repository(transport)
        try {
            repository.lyrics(9L)
            fail("expected NeteaseApiException")
        } catch (error: NeteaseApiException) {
            assertEquals(400, error.apiCode)
            assertEquals("需要登录", error.message)
        }
        assertTrue(InMemoryCache().lyrics.isEmpty())
    }

    @Test
    fun `playback url posts APK body uses session quality and parses info`() = runBlocking {
        val transport = FakeTransport { _, _ ->
            NeteaseTransportResponse(
                200,
                JSONObject(
                    """
                    {"code":200,"data":[{"id":88,"url":"http://m/88.mp3","br":999000,"level":"lossless",
                     "freeTrialInfo":null}]}
                    """.trimIndent(),
                ),
            )
        }
        val cache = InMemoryCache()
        val repository = repository(transport, cache, loggedIn(NeteaseAudioQuality.Lossless))

        val info = repository.playbackUrl(88L)
        assertEquals("/eapi/song/enhance/player/url/v1", transport.paths.single())
        val body = transport.bodies.single()
        assertEquals("[88]", body.getString("ids"))
        assertEquals("lossless", body.getString("level"))
        assertEquals("flac", body.getString("encodeType"))
        assertEquals(88L, info.songId)
        assertEquals("http://m/88.mp3", info.url)
        assertEquals("lossless", info.level)
        assertEquals(999000L, info.bitrate)
        assertFalse(info.isFreeTrial)
        assertEquals(555L, info.fetchedAtElapsedMs)

        repository.playbackUrl(88L)
        assertEquals(1, transport.paths.size)

        repository.playbackUrl(88L, NeteaseAudioQuality.Standard)
        assertEquals(2, transport.paths.size)
        assertEquals("standard", transport.bodies.last().getString("level"))
    }

    @Test
    fun `playback url with empty url throws API error and caches nothing`() = runBlocking {
        val transport = FakeTransport { _, _ ->
            NeteaseTransportResponse(200, JSONObject("""{"code":200,"data":[{"id":88,"url":null}]}"""))
        }
        val cache = InMemoryCache()
        val repository = repository(transport, cache)
        try {
            repository.playbackUrl(88L)
            fail("expected NeteaseApiException")
        } catch (error: NeteaseApiException) {
            assertTrue(error.message!!.contains("暂无可用播放源"))
        }
        assertEquals(0, cache.putJsonCount)
    }

    @Test
    fun `search posts params and parses results then caches`() = runBlocking {
        val transport = FakeTransport { _, _ ->
            NeteaseTransportResponse(
                200,
                JSONObject(
                    """{"result":{"songCount":1,"songs":[{"id":5,"name":"晴天","ar":[{"id":2,"name":"周杰伦"}]}],"privileges":[{"id":5,"maxBrLevel":"hires"}]}}""",
                ),
            )
        }
        val repository = repository(transport)
        val results = repository.searchSongs("  晴天 ", offset = 10, limit = 20)
        val body = transport.bodies.single()
        assertEquals("/eapi/cloudsearch/pc", transport.paths.single())
        assertEquals("晴天", body.getString("s"))
        assertEquals(1, body.getInt("type"))
        assertEquals(10, body.getInt("offset"))
        assertEquals(20, body.getInt("limit"))
        assertEquals(1, results.songCount)
        assertEquals("hires", results.songs.single().maxBrLevel)
        assertNotNull(results.songs.single().album)

        repository.searchSongs("晴天", offset = 10, limit = 20)
        assertEquals(1, transport.paths.size)

        assertEquals(0, repository.searchSongs("   ").songCount)
        assertEquals(1, transport.paths.size)
    }

    @Test
    fun `playlist detail fills missing tracks through song detail`() = runBlocking {
        val transport = FakeTransport { path, _ ->
            when (path) {
                "/eapi/v6/playlist/detail" -> NeteaseTransportResponse(
                    200,
                    JSONObject(
                        """{"playlist":{"id":3,"name":"歌单","trackCount":2,"trackIds":[{"id":11},{"id":12}],"tracks":[]}}""",
                    ),
                )
                "/eapi/v3/song/detail" -> NeteaseTransportResponse(
                    200,
                    JSONObject(
                        """{"songs":[{"id":12,"name":"B"},{"id":11,"name":"A"}],"privileges":[{"id":11},{"id":12}]}""",
                    ),
                )
                else -> NeteaseTransportResponse(404, JSONObject())
            }
        }
        val repository = repository(transport)
        val detail = repository.playlistDetail(3L)
        assertEquals(listOf("/eapi/v6/playlist/detail", "/eapi/v3/song/detail"), transport.paths)
        val songBody = transport.bodies[1]
        assertEquals("""[{"id":11},{"id":12}]""", songBody.getString("c"))
        assertEquals(listOf(11L, 12L), detail.tracks.map { it.id })
        assertEquals("A", detail.tracks.first().name)
    }

    @Test
    fun `home feed degrades failed sections but rethrows when all fail`() = runBlocking {
        val partial = FakeTransport { path, _ ->
            if (path == "/api/v2/banner/get") {
                NeteaseTransportResponse(200, JSONObject("""{"banners":[{"bannerId":"1","pic":"http://p"}]}"""))
            } else {
                NeteaseTransportResponse(500, JSONObject().put("message", "boom"))
            }
        }
        val feed = repository(partial).homeFeed(forceRefresh = true)
        assertEquals(1, feed.banners.size)
        assertTrue(feed.dailySongs.isEmpty())
        assertTrue(feed.recommendedPlaylists.isEmpty())

        val allFail = FakeTransport { _, _ -> NeteaseTransportResponse(500, JSONObject().put("message", "all down")) }
        try {
            repository(allFail).homeFeed()
            fail("expected NeteaseApiException")
        } catch (error: NeteaseApiException) {
            assertEquals(500, error.apiCode)
        }
    }

    @Test
    fun `user library requires login`() = runBlocking {
        val transport = FakeTransport { _, _ -> NeteaseTransportResponse(200, JSONObject()) }
        val repository = repository(
            transport,
            session = NeteaseSessionProvider { NeteasePreferencesSnapshot() },
        )
        try {
            repository.userLibrary()
            fail("expected NeteaseApiException")
        } catch (error: NeteaseApiException) {
            assertEquals(NeteaseRepository.ERROR_NOT_LOGGED_IN, error.apiCode)
        }
        assertTrue(transport.paths.isEmpty())
    }

    @Test
    fun `user playlists sends uid and liked playlist picks specialType 5`() = runBlocking {
        val transport = FakeTransport { path, _ ->
            when (path) {
                "/eapi/user/playlist" -> NeteaseTransportResponse(
                    200,
                    JSONObject(
                        """{"playlist":[{"id":1,"name":"普通","creator":{"userId":1},"specialType":0},
                           {"id":2,"name":"喜欢","creator":{"userId":1},"specialType":5}]}""",
                    ),
                )
                "/eapi/v6/playlist/detail" -> NeteaseTransportResponse(
                    200,
                    JSONObject("""{"playlist":{"id":2,"name":"喜欢","specialType":5,"tracks":[]}}"""),
                )
                else -> NeteaseTransportResponse(404, JSONObject())
            }
        }
        val repository = repository(transport)
        val liked = repository.likedPlaylist()
        assertEquals(2L, liked!!.id)
        val firstBody = transport.bodies.first()
        assertEquals("/eapi/user/playlist", transport.paths.first())
        assertEquals(1L, firstBody.getLong("uid"))
        assertEquals(1000, firstBody.getInt("limit"))
    }

    @Test
    fun `mapper matches APK media id extras and badge rules`() {
        val track = NeteaseTrack(
            id = 123L,
            name = "晴天",
            artists = listOf(NeteaseArtistBrief(id = 7L, name = "周杰伦")),
            album = NeteaseAlbumBrief(id = 8L, name = "叶惠美", picUrl = " http://c/8.jpg "),
            durationMs = 269000L,
            fee = 1,
            maxBrLevel = "lossless",
            recommendReason = "推荐",
        )
        assertEquals("netease:123", NeteaseMediaMapper.mediaId(123L))
        assertEquals("netease://track/", NeteaseMediaMapper.MEDIA_URI_PREFIX)
        assertEquals("com.smartisan.music.extra.NETEASE_SONG_ID", NeteaseMediaMapper.EXTRA_NETEASE_SONG_ID)
        assertEquals("com.smartisan.music.extra.NETEASE_FEE", NeteaseMediaMapper.EXTRA_NETEASE_FEE)
        assertEquals("com.smartisan.music.extra.AUDIO_QUALITY_BADGE", NeteaseMediaMapper.EXTRA_AUDIO_QUALITY_BADGE)
        assertEquals("flac", NeteaseMediaMapper.qualityBadge(track))
        val vip = track.copy(maxBrLevel = "standard", fee = 1)
        assertEquals("vip", NeteaseMediaMapper.qualityBadge(vip))
        assertNull(NeteaseMediaMapper.qualityBadge(track.copy(maxBrLevel = "standard", fee = 0)))
        assertTrue(NeteaseMediaMapper.isFlacLevel("HiRes"))
        assertTrue(NeteaseMediaMapper.isFlacLevel("sky"))
        assertFalse(NeteaseMediaMapper.isFlacLevel("standard"))

        val values = NeteaseMediaMapper.extrasValues(track)
        assertEquals(123L, values[NeteaseMediaMapper.EXTRA_NETEASE_SONG_ID])
        assertEquals(8L, values[NeteaseMediaMapper.EXTRA_NETEASE_ALBUM_ID])
        assertEquals(7L, values[NeteaseMediaMapper.EXTRA_NETEASE_ARTIST_ID])
        assertEquals("http://c/8.jpg", values[NeteaseMediaMapper.EXTRA_NETEASE_COVER_URL])
        assertEquals(1, values[NeteaseMediaMapper.EXTRA_NETEASE_FEE])
        assertEquals("推荐", values[NeteaseMediaMapper.EXTRA_NETEASE_REASON])
        assertEquals("flac", values[NeteaseMediaMapper.EXTRA_AUDIO_QUALITY_BADGE])

        val minimal = NeteaseTrack(id = 5L, name = "x", fee = 0, maxBrLevel = "standard")
        val minimalValues = NeteaseMediaMapper.extrasValues(minimal)
        assertEquals(setOf(NeteaseMediaMapper.EXTRA_NETEASE_SONG_ID, NeteaseMediaMapper.EXTRA_NETEASE_FEE), minimalValues.keys)
    }
}
