package com.smartisan.music.data.netease

import com.smartisan.music.data.netease.cache.NeteaseArtworkCache
import com.smartisan.music.data.netease.cache.NeteaseArtworkStore
import com.smartisan.music.data.netease.cache.NeteaseAudioCache
import com.smartisan.music.data.netease.cache.NeteaseCacheStore
import com.smartisan.music.data.netease.cache.NeteaseDiskCache
import com.smartisan.music.data.netease.model.NeteaseLyrics
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class NeteaseCloudDataTest {

    private class InMemoryCache : NeteaseCacheStore {
        val json = HashMap<String, JSONObject>()
        val lyrics = HashMap<Long, NeteaseLyrics>()
        override fun getJson(key: String): JSONObject? = json[key]
        override fun putJson(key: String, value: JSONObject, ttlMs: Long) { json[key] = value }
        override fun removeJson(key: String) { json.remove(key) }
        override fun getLyrics(songId: Long): NeteaseLyrics? = lyrics[songId]
        override fun putLyrics(lyrics: NeteaseLyrics) { this.lyrics[lyrics.songId] = lyrics }
        override fun removeLyrics(songId: Long) { lyrics.remove(songId) }
        override fun clearApiCache() { json.clear() }
        override fun clearAll() { json.clear(); lyrics.clear() }
    }

    private class FakeArtworkStore : NeteaseArtworkStore {
        val data = HashMap<String, ByteArray>()
        override fun get(url: String): ByteArray? = data[url]
        override fun put(url: String, bytes: ByteArray) { data[url] = bytes }
        override fun remove(url: String) { data.remove(url) }
        override fun clear() = data.clear()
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

    private fun loggedIn() = NeteaseSessionProvider {
        NeteasePreferencesSnapshot(
            cookies = "MUSIC_U=test",
            profile = NeteaseUserProfile(userId = 1L, nickname = "测试用户"),
        )
    }

    private fun loggedOut() = NeteaseSessionProvider { NeteasePreferencesSnapshot() }

    private fun repository(
        transport: NeteaseHttpTransport,
        cache: InMemoryCache = InMemoryCache(),
        session: NeteaseSessionProvider = loggedIn(),
        artworkStore: NeteaseArtworkStore? = null,
    ) = NeteaseRepository(
        transport = transport,
        cache = cache,
        sessionProvider = session,
        clock = { 1_000_000L },
        elapsedClock = { 555L },
        artworkStore = artworkStore,
    )

    private fun commentJson(
        id: Long,
        content: String,
        liked: Boolean = false,
        replyCount: Int = 0,
        showFloorReplyCount: Int? = null,
    ): JSONObject = JSONObject()
        .put("commentId", id)
        .put("content", content)
        .put("liked", liked)
        .put("likedCount", 7)
        .put("time", 1_600_000_000_000L)
        .put("replyCount", replyCount)
        .put("user", JSONObject().put("userId", 3L).put("nickname", "云村甲").put("avatarUrl", "https://a/u.jpg"))
        .put("beReplied", JSONArray().put(
            JSONObject()
                .put("user", JSONObject().put("nickname", "云村乙"))
                .put("content", "被回复内容"),
        ))
        .apply { if (showFloorReplyCount != null) put("showFloorComment", JSONObject().put("replyCount", showFloorReplyCount)) }

    private fun trackJson(id: Long, name: String): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("dt", 180_000L)
        .put("ar", JSONArray().put(JSONObject().put("id", 9L).put("name", "歌手")))
        .put("al", JSONObject().put("id", 10L).put("name", "专辑").put("picUrl", "https://a/cover.jpg"))

    @Test
    fun `comments page merges hot comments from eapi and pages hot cursor`() = runBlocking {
        val cache = InMemoryCache()
        val transport = FakeTransport { path, _ ->
            when (path) {
                "/eapi/v1/resource/comments/R_SO_4_9" -> NeteaseTransportResponse(
                    200,
                    JSONObject()
                        .put("total", 1)
                        .put("hotComments", JSONArray().put(commentJson(101, "热评"))),
                )
                "/weapi/v2/resource/comments" -> NeteaseTransportResponse(
                    200,
                    JSONObject().put(
                        "data",
                        JSONObject()
                            .put("comments", JSONArray().put(commentJson(102, "普通评论", liked = true, replyCount = 2, showFloorReplyCount = 4)))
                            .put("totalCount", 30)
                            .put("hasMore", true)
                            .put("cursor", "normalHot#2"),
                    ),
                )
                else -> error("unexpected path $path")
            }
        }
        val repository = repository(transport, cache, artworkStore = FakeArtworkStore())

        val page = repository.comments(9L)
        assertEquals(30, page.totalCount)
        assertTrue(page.hasMore)
        assertEquals("normalHot#2", page.cursor)
        assertEquals(1, page.hotComments.size)
        assertEquals(101L, page.hotComments.single().commentId)
        val comment = page.comments.single()
        assertEquals(102L, comment.commentId)
        assertEquals("云村甲", comment.nickname)
        assertEquals(2, comment.replyCount)
        assertEquals("云村乙", comment.beRepliedNickname)
        assertEquals("被回复内容", comment.beRepliedContent)
        assertTrue(comment.liked)
        assertTrue(comment.timeStr.isNotBlank())

        val weapiBody = transport.bodies[1]
        assertEquals("R_SO_4_9", weapiBody.getString("threadId"))
        assertEquals(1, weapiBody.getInt("pageNo"))
        assertEquals(20, weapiBody.getInt("pageSize"))
        assertEquals("normalHot#0", weapiBody.getString("cursor"))
        assertEquals(2, weapiBody.getInt("sortType"))
        assertTrue(weapiBody.getBoolean("showInner"))
        val eapiBody = transport.bodies[0]
        assertEquals("R_SO_4_9", eapiBody.getString("threadId"))
        assertEquals("9", eapiBody.getString("rid"))
        assertEquals(0, eapiBody.getInt("offset"))

        val page2 = repository.comments(9L, sort = "latest", cursor = "2", limit = 10, pageNo = 2)
        assertEquals(3, transport.paths.size) // page 1: eapi + weapi; page 2: weapi only (no eapi call)
        val latestBody = transport.bodies.last()
        assertEquals(2, latestBody.getInt("pageNo"))
        assertEquals(10, latestBody.getInt("pageSize"))
        assertEquals(3, latestBody.getInt("sortType"))
        assertEquals("2", latestBody.getString("cursor"))
        assertEquals(30, page2.totalCount)
    }

    @Test
    fun `comment writes use recovered xeapi endpoints and validate input`() = runBlocking {
        val transport = FakeTransport { path, _ ->
            when (path) {
                "/xeapi/resource/comments/add", "/xeapi/v1/resource/comments/reply" ->
                    NeteaseTransportResponse(200, JSONObject().put("comment", commentJson(201, "新评论")))
                else -> NeteaseTransportResponse(200, JSONObject())
            }
        }
        val repository = repository(transport)

        val added = repository.postComment(9L, "  新评论  ")
        assertNotNull(added)
        assertEquals(201L, added!!.commentId)
        val addBody = transport.bodies[0]
        assertEquals("/xeapi/resource/comments/add", transport.paths[0])
        assertEquals("R_SO_4_9", addBody.getString("threadId"))
        assertEquals("新评论", addBody.getString("content"))
        assertEquals("0", addBody.getString("resourceType"))
        assertEquals("-1", addBody.getString("expressionPicId"))
        assertEquals("-1", addBody.getString("bubbleId"))
        assertFalse(addBody.has("commentId"))

        repository.postComment(9L, "回复", replyToCommentId = 55L)
        val replyBody = transport.bodies[1]
        assertEquals("/xeapi/v1/resource/comments/reply", transport.paths[1])
        assertEquals(55L, replyBody.getLong("commentId"))
        assertEquals("回复", replyBody.getString("content"))

        repository.deleteComment(9L, 201L)
        assertEquals("/xeapi/resource/comments/delete", transport.paths[2])
        assertEquals("R_SO_4_9", transport.bodies[2].getString("threadId"))
        assertEquals(201L, transport.bodies[2].getLong("commentId"))

        repository.likeComment(9L, 201L, true)
        assertEquals("/weapi/v1/comment/like", transport.paths[3])
        assertEquals("R_SO_4_9", transport.bodies[3].getString("threadId"))
        assertEquals(201L, transport.bodies[3].getLong("commentId"))
        repository.likeComment(9L, 201L, false)
        assertEquals("/weapi/v1/comment/unlike", transport.paths[4])

        try {
            repository.postComment(9L, "   ")
            fail("blank comment should fail")
        } catch (error: NeteaseApiException) {
            assertEquals(-1, error.apiCode)
            assertEquals("评论内容不能为空", error.message)
        }
        try {
            repository(transport, session = loggedOut()).likeComment(9L, 201L, true)
            fail("liking a comment requires login")
        } catch (error: NeteaseApiException) {
            assertEquals(-2, error.apiCode)
        }
    }

    @Test
    fun `floor comments parse owner and replies`() = runBlocking {
        val transport = FakeTransport { path, _ ->
            assertEquals("/weapi/resource/comment/floor/get", path)
            NeteaseTransportResponse(
                200,
                JSONObject().put(
                    "data",
                    JSONObject()
                        .put("ownerComment", commentJson(300, "父评论"))
                        .put("comments", JSONArray().put(commentJson(301, "楼中楼")))
                        .put("totalCount", 1)
                        .put("hasMore", false),
                ),
            )
        }
        val repository = repository(transport, artworkStore = FakeArtworkStore())
        val page = repository.commentReplies(9L, 300L, timeMs = 1234L, limit = 15)
        assertEquals(300L, page.parentComment.commentId)
        assertEquals(301L, page.comments.single().commentId)
        assertEquals(1, page.totalCount)
        assertFalse(page.hasMore)
        val body = transport.bodies.single()
        assertEquals(300L, body.getLong("parentCommentId"))
        assertEquals("R_SO_4_9", body.getString("threadId"))
        assertEquals(1234L, body.getLong("time"))
        assertEquals(15, body.getInt("limit"))
    }

    @Test
    fun `song likes query the full list and toggle with trackId`() = runBlocking {
        val transport = FakeTransport { path, _ ->
            when (path) {
                "/eapi/song/like/get" -> NeteaseTransportResponse(200, JSONObject().put("ids", JSONArray(listOf(11L, 12L))))
                "/eapi/song/like" -> NeteaseTransportResponse(200, JSONObject())
                else -> error("unexpected path $path")
            }
        }
        val cache = InMemoryCache()
        val repository = repository(transport, cache)

        val ids = repository.likedSongIds()
        assertEquals(setOf(11L, 12L), ids)
        assertEquals("/eapi/song/like/get", transport.paths.single())
        assertEquals(1L, transport.bodies.single().getLong("uid"))
        assertTrue(repository.isSongLiked(11L))
        assertEquals(1, transport.paths.size) // cached

        repository.likeSong(13L, true)
        assertEquals("/eapi/song/like", transport.paths[1])
        assertEquals(13L, transport.bodies[1].getLong("trackId"))
        assertTrue(transport.bodies[1].getBoolean("like"))
        assertTrue(repository.isSongLiked(13L))
        assertEquals(2, transport.paths.size) // cache updated in place

        repository.likeSong(11L, false)
        assertFalse(repository.isSongLiked(11L))
        assertFalse(transport.bodies[2].getBoolean("like"))
    }

    @Test
    fun `playlist mutations match apk request shapes`() = runBlocking {
        val transport = FakeTransport { path, _ ->
            when (path) {
                "/eapi/playlist/create" -> NeteaseTransportResponse(
                    200,
                    JSONObject().put(
                        "playlist",
                        JSONObject().put("id", 77L).put("name", "我的歌单").put("coverImgUrl", "https://a/p.jpg"),
                    ),
                )
                else -> NeteaseTransportResponse(200, JSONObject())
            }
        }
        val cache = InMemoryCache()
        val repository = repository(transport, cache)

        val created = repository.createPlaylist("  我的歌单 ")
        assertEquals(77L, created.id)
        assertEquals("我的歌单", created.name)
        assertEquals("/eapi/playlist/create", transport.paths[0])
        val createBody = transport.bodies[0]
        assertEquals("我的歌单", createBody.getString("name"))
        assertEquals(0, createBody.getInt("privacy"))
        assertEquals("NORMAL", createBody.getString("type"))

        repository.subscribePlaylist(77L, true)
        assertEquals("/eapi/playlist/subscribe", transport.paths[1])
        assertEquals(77L, transport.bodies[1].getLong("id"))
        repository.subscribePlaylist(77L, false)
        assertEquals("/eapi/playlist/unsubscribe", transport.paths[2])

        repository.editPlaylistTracks(77L, listOf(2L, 0L, 2L, 3L), add = true)
        assertEquals("/eapi/playlist/manipulate/tracks", transport.paths[3])
        val addBody = transport.bodies[3]
        assertEquals("add", addBody.getString("op"))
        assertEquals(77L, addBody.getLong("pid"))
        assertEquals("[2,3]", addBody.getString("trackIds"))
        assertEquals("true", addBody.getString("imme"))
        repository.editPlaylistTracks(77L, listOf(2L), add = false)
        assertEquals("del", transport.bodies[4].getString("op"))

        try {
            repository.createPlaylist(" ")
            fail("blank playlist name should fail")
        } catch (error: NeteaseApiException) {
            assertEquals(-1, error.apiCode)
            assertEquals("歌单名称不能为空", error.message)
        }
        try {
            repository.editPlaylistTracks(77L, emptyList(), add = true)
            fail("empty track list should fail")
        } catch (error: NeteaseApiException) {
            assertEquals(-1, error.apiCode)
        }
    }

    @Test
    fun `personal fm intelligence mode and cloud records map to repository models`() = runBlocking {
        val transport = FakeTransport { path, _ ->
            when (path) {
                "/weapi/v1/radio/get" -> NeteaseTransportResponse(
                    200,
                    JSONObject().put("data", JSONArray().put(trackJson(5L, "私人FM"))),
                )
                "/eapi/user/playlist" -> NeteaseTransportResponse(
                    200,
                    JSONObject().put(
                        "playlist",
                        JSONArray().put(
                            JSONObject()
                                .put("id", 88L)
                                .put("name", "我喜欢的音乐")
                                .put("specialType", 5)
                                .put("trackCount", 1)
                                .put("creator", JSONObject().put("userId", 1L).put("nickname", "测试用户")),
                        ),
                    ),
                )
                "/eapi/v6/playlist/detail" -> NeteaseTransportResponse(
                    200,
                    JSONObject().put(
                        "playlist",
                        JSONObject()
                            .put("id", 88L)
                            .put("name", "我喜欢的音乐")
                            .put("specialType", 5)
                            .put("trackCount", 1)
                            .put("trackIds", JSONArray().put(JSONObject().put("id", 5L)))
                            .put("tracks", JSONArray().put(trackJson(5L, "喜欢"))),
                    ),
                )
                "/eapi/playmode/intelligence/list" -> NeteaseTransportResponse(
                    200,
                    JSONObject().put("data", JSONArray().put(JSONObject().put("songInfo", trackJson(6L, "心动")))),
                )
                "/weapi/v1/cloud/get" -> NeteaseTransportResponse(
                    200,
                    JSONObject().put("data", JSONArray().put(trackJson(7L, "云盘歌"))),
                )
                "/weapi/v1/play/record" -> NeteaseTransportResponse(
                    200,
                    JSONObject()
                        .put("allData", JSONArray().put(JSONObject().put("playCount", 3).put("song", trackJson(8L, "最近播放"))))
                        .put("weekData", JSONArray().put(JSONObject().put("song", trackJson(99L, "周数据")))),
                )
                else -> error("unexpected path $path")
            }
        }
        val repository = repository(transport)

        val fm = repository.personalFm()
        assertEquals(5L, fm.single().id)
        assertEquals("私人FM", fm.single().name)

        val intelligence = repository.intelligenceMode()
        assertEquals(6L, intelligence.single().id)
        val intelligenceBody = transport.bodies.last()
        assertEquals("5", intelligenceBody.getString("songId"))
        assertEquals("88", intelligenceBody.getString("playlistId"))
        assertEquals("fromPlayOne", intelligenceBody.getString("type"))
        assertEquals(5L, intelligenceBody.getLong("startMusicId"))
        assertEquals(30, intelligenceBody.getInt("count"))
        assertEquals(1, repository.intelligenceMode().size) // cached

        val cloud = repository.cloudTracks(limit = 50, offset = 20)
        assertEquals(7L, cloud.single().id)
        val cloudBody = transport.bodies.last()
        assertEquals(50, cloudBody.getInt("limit"))
        assertEquals(20, cloudBody.getInt("offset"))

        val records = repository.recentPlayRecords()
        assertEquals(8L, records.single().id) // allData wins over weekData
    }

    @Test
    fun `song wiki merges basic blocks, memory and creators`() = runBlocking {
        val transport = FakeTransport { path, _ ->
            when (path) {
                "/eapi/v3/song/detail" -> NeteaseTransportResponse(
                    200,
                    JSONObject().put(
                        "songs",
                        JSONArray().put(
                            JSONObject()
                                .put("id", 9L)
                                .put("al", JSONObject().put("name", "专辑名"))
                                .put("publishTime", 0L),
                        ),
                    ),
                )
                "/weapi/song/play/about/block/page" -> NeteaseTransportResponse(
                    200,
                    JSONObject().put(
                        "data",
                        JSONObject().put(
                            "blocks",
                            JSONArray()
                                .put(
                                    JSONObject()
                                        .put("code", "SONG_PLAY_ABOUT_SONG_BASIC")
                                        .put(
                                            "creatives",
                                            JSONArray()
                                                .put(
                                                    JSONObject()
                                                        .put("creativeType", "songTag")
                                                        .put(
                                                            "resources",
                                                            JSONArray().put(
                                                                JSONObject().put(
                                                                    "uiElement",
                                                                    JSONObject().put("mainTitle", JSONObject().put("title", "流行")),
                                                                ),
                                                            ),
                                                        ),
                                                )
                                                .put(
                                                    JSONObject()
                                                        .put("creativeType", "entertainment")
                                                        .put(
                                                            "resources",
                                                            JSONArray().put(
                                                                JSONObject().put(
                                                                    "uiElement",
                                                                    JSONObject().put("mainTitle", JSONObject().put("title", "电影主题曲")),
                                                                ),
                                                            ),
                                                        ),
                                                )
                                                .put(
                                                    JSONObject()
                                                        .put("creativeType", "bpm")
                                                        .put(
                                                            "uiElement",
                                                            JSONObject().put("buttons", JSONArray().put(JSONObject().put("text", "120"))),
                                                        ),
                                                )
                                                .put(
                                                    JSONObject()
                                                        .put("creativeType", "language")
                                                        .put(
                                                            "uiElement",
                                                            JSONObject().put("buttons", JSONArray().put(JSONObject().put("text", "国语"))),
                                                        ),
                                                )
                                                .put(
                                                    JSONObject()
                                                        .put("creativeType", "songAward")
                                                        .put(
                                                            "resources",
                                                            JSONArray().put(
                                                                JSONObject().put(
                                                                    "uiElement",
                                                                    JSONObject().put("mainTitle", JSONObject().put("title", "年度金曲")),
                                                                ),
                                                            ),
                                                        )
                                                        .put(
                                                            "uiElement",
                                                            JSONObject().put("buttons", JSONArray().put(JSONObject().put("text", "共 3 项"))),
                                                        ),
                                                ),
                                        ),
                                )
                                .put(
                                    JSONObject()
                                        .put("code", "SONG_PLAY_ABOUT_MUSIC_MEMORY")
                                        .put(
                                            "creatives",
                                            JSONArray().put(
                                                JSONObject().put(
                                                    "resources",
                                                    JSONArray()
                                                        .put(
                                                            JSONObject()
                                                                .put("resourceType", "FIRST_LISTEN")
                                                                .put(
                                                                    "resourceExt",
                                                                    JSONObject().put(
                                                                        "musicFirstListenDto",
                                                                        JSONObject()
                                                                            .put("date", "2020-05-01")
                                                                            .put("season", "春")
                                                                            .put("period", "青春"),
                                                                    ),
                                                                ),
                                                        )
                                                        .put(
                                                            JSONObject()
                                                                .put("resourceType", "TOTAL_PLAY")
                                                                .put(
                                                                    "resourceExt",
                                                                    JSONObject().put(
                                                                        "musicTotalPlayDto",
                                                                        JSONObject()
                                                                            .put("playCount", 12)
                                                                            .put("text", "播放 12 次"),
                                                                    ),
                                                                ),
                                                        ),
                                                ),
                                            ),
                                        ),
                                ),
                        ),
                    ),
                )
                "/weapi/song/creators" -> NeteaseTransportResponse(
                    200,
                    JSONObject().put(
                        "data",
                        JSONObject().put(
                            "songCreatorsRoleVos",
                            JSONArray().put(
                                JSONObject()
                                    .put("roleName", "作词")
                                    .put(
                                        "creatorMetaVOS",
                                        JSONArray().put(JSONObject().put("artistName", "甲")),
                                    ),
                            ),
                        ),
                    ),
                )
                else -> error("unexpected path $path")
            }
        }
        val repository = repository(transport)
        val wiki = repository.songWiki(9L)
        assertEquals("专辑名", wiki.albumName)
        assertEquals("", wiki.publishDate)
        assertEquals("流行", wiki.style)
        assertEquals("电影主题曲", wiki.entertainment)
        assertEquals("120", wiki.bpm)
        assertEquals("国语", wiki.language)
        assertEquals(listOf("年度金曲"), wiki.awards)
        assertEquals(3, wiki.awardTotal)
        assertEquals("甲", wiki.creatorsSummary)
        assertEquals("作词", wiki.creatorRoles.single().roleName)
        val memory = wiki.musicMemory
        assertNotNull(memory)
        assertEquals("2020-05-01", memory!!.firstListenDate)
        assertEquals("春", memory.season)
        assertEquals("青春", memory.period)
        assertEquals(12, memory.playCount)
        assertEquals("播放 12 次", memory.playCountText)

        val blockBody = transport.bodies[1]
        assertEquals(9L, blockBody.getLong("songId"))
        val creatorsBody = transport.bodies[2]
        assertEquals(9L, creatorsBody.getLong("songId"))
        val detailBody = transport.bodies[0]
        assertEquals("[{\"id\":9}]", detailBody.getString("c"))
    }

    @Test
    fun `artwork serves cached bytes and blank url returns null`() = runBlocking {
        val store = FakeArtworkStore()
        store.data["https://a/cover.jpg"] = byteArrayOf(1, 2, 3)
        val transport = FakeTransport { _, _ -> error("transport must not be used") }
        val repository = repository(transport, artworkStore = store)
        assertArrayEquals(byteArrayOf(1, 2, 3), repository.artwork("https://a/cover.jpg"))
        assertNull(repository.artwork("   "))
        assertTrue(transport.paths.isEmpty())

        // Network failure (unparseable URL avoids any socket) falls back to cached bytes.
        store.data["bad url"] = byteArrayOf(4, 5)
        assertArrayEquals(byteArrayOf(4, 5), repository.artwork("bad url", forceRefresh = true))
    }

    @Test
    fun `artwork download failure without cache propagates IOException`() = runBlocking {
        val repository = repository(FakeTransport { _, _ -> error("unused") }, artworkStore = FakeArtworkStore())
        try {
            repository.artwork("bad url", forceRefresh = true)
            fail("invalid url must fail")
        } catch (_: IOException) {
            // expected error state
        }
    }

    @Test
    fun `disk caches bound size expire entries and clear files`() {
        val root = Files.createTempDirectory("netease-cache-test").toFile()
        try {
            var now = 1_000L
            val cache = NeteaseDiskCache(File(root, "lru"), maxBytes = 10L, clock = { now })
            cache.put("a", ByteArray(4) { 1 })
            now = 2_000L
            cache.put("b", ByteArray(6) { 2 })
            now = 2_500L
            assertArrayEquals(ByteArray(4) { 1 }, cache.get("a")) // refreshes a as most recently used
            now = 3_000L
            cache.put("c", ByteArray(4) { 3 })
            assertTrue(cache.sizeBytes() <= 10L)
            assertNotNull(cache.get("a"))
            assertNull(cache.get("b")) // least recently used entry evicted
            assertNotNull(cache.get("c"))
            cache.clear()
            assertEquals(0L, cache.sizeBytes())

            var ttlNow = 1_000L
            val ttlCache = NeteaseDiskCache(File(root, "ttl"), maxBytes = 1024L, maxAgeMs = 100L, clock = { ttlNow })
            ttlCache.put("x", byteArrayOf(9))
            assertNotNull(ttlCache.get("x"))
            ttlNow = 1_200L
            assertNull(ttlCache.get("x"))
            assertEquals(0L, ttlCache.sizeBytes())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `media caches expose apk directory names and roundtrip bytes`() {
        val root = Files.createTempDirectory("netease-media-test").toFile()
        try {
            val artwork = NeteaseArtworkCache(File(root, "art"))
            artwork.put("https://a/1.jpg", byteArrayOf(4, 5))
            assertArrayEquals(byteArrayOf(4, 5), artwork.get("https://a/1.jpg"))
            artwork.clear()
            assertNull(artwork.get("https://a/1.jpg"))

            val audio = NeteaseAudioCache(File(root, "audio"))
            audio.put("https://a/1.mp3", byteArrayOf(6, 7))
            assertArrayEquals(byteArrayOf(6, 7), audio.get("https://a/1.mp3"))
            assertTrue(audio.sizeBytes() == 2L)
            audio.clear()
            assertNull(audio.get("https://a/1.mp3"))
        } finally {
            root.deleteRecursively()
        }
        assertEquals("netease_artwork_cache", NeteaseArtworkCache.DIRECTORY_NAME)
        assertEquals("netease_audio_cache", NeteaseAudioCache.DIRECTORY_NAME)
        assertEquals(80L * 1024 * 1024, NeteaseArtworkCache.DEFAULT_MAX_BYTES)
        assertEquals(256L * 1024 * 1024, NeteaseAudioCache.DEFAULT_MAX_BYTES)
    }
}
