package com.smartisan.music.data.netease

import android.content.Context
import com.smartisan.music.data.netease.cache.NeteaseArtworkStore
import com.smartisan.music.data.netease.cache.NeteaseCache
import com.smartisan.music.data.netease.cache.NeteaseCacheStore
import com.smartisan.music.data.netease.crypto.XeapiKeyManager
import com.smartisan.music.data.netease.model.NeteaseAlbumBrief
import com.smartisan.music.data.netease.model.NeteaseAlbumDetail
import com.smartisan.music.data.netease.model.NeteaseArtistBrief
import com.smartisan.music.data.netease.model.NeteaseArtistDetail
import com.smartisan.music.data.netease.model.NeteaseAudioQuality
import com.smartisan.music.data.netease.model.NeteaseBanner
import com.smartisan.music.data.netease.model.NeteaseComment
import com.smartisan.music.data.netease.model.NeteaseCommentPage
import com.smartisan.music.data.netease.model.NeteaseFloorCommentPage
import com.smartisan.music.data.netease.model.NeteaseHomeFeed
import com.smartisan.music.data.netease.model.NeteaseHotSearchItem
import com.smartisan.music.data.netease.model.NeteaseJsonParser
import com.smartisan.music.data.netease.model.NeteaseLyrics
import com.smartisan.music.data.netease.model.NeteasePlaybackUrlInfo
import com.smartisan.music.data.netease.model.NeteasePlaylistDetail
import com.smartisan.music.data.netease.model.NeteasePlaylistSummary
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseSearchResults
import com.smartisan.music.data.netease.model.NeteaseSongWiki
import com.smartisan.music.data.netease.model.NeteaseTrack
import com.smartisan.music.data.netease.model.NeteaseUserLibrary
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import com.smartisan.music.data.settings.NeteasePreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/** Transport seam over T02's [NeteaseHttpClient]; keeps the data layer testable on plain JVM. */
fun interface NeteaseHttpTransport {
    suspend fun post(path: String, body: JSONObject): NeteaseTransportResponse
}

data class NeteaseTransportResponse(
    val code: Int,
    val body: JSONObject,
)

/** Provides the current account/preferences snapshot (T02's NeteasePreferencesStore in the app). */
fun interface NeteaseSessionProvider {
    suspend fun current(): NeteasePreferencesSnapshot
}

/** Public lyrics entry consumed by playback (T05). */
interface NeteaseLyricsSource {
    suspend fun lyrics(songId: Long, forceRefresh: Boolean = false): NeteaseLyrics
}

class NeteaseApiException(
    val apiCode: Int,
    message: String,
) : IOException(message)

/**
 * Recovered NetEase repository covering recommendation, search, playlist/album/artist detail,
 * lyrics and playback URL against the endpoints captured from the APK's `Lsf3`.
 */
class NeteaseRepository(
    private val transport: NeteaseHttpTransport,
    private val cache: NeteaseCacheStore,
    private val sessionProvider: NeteaseSessionProvider = NeteaseSessionProvider { NeteasePreferencesSnapshot() },
    private val clock: () -> Long = System::currentTimeMillis,
    private val elapsedClock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val artworkStore: NeteaseArtworkStore? = null,
) : NeteaseLyricsSource {

    // ---------------------------------------------------------------------------------------
    // Lyrics
    // ---------------------------------------------------------------------------------------

    /**
     * `/eapi/song/lyric/v1` (APK `Lqe3`, request keys id/cp/lv/kv/tv/rv/yv/ytv/yrv).
     * Cache first, network next; a network failure falls back to a cached copy if one exists.
     */
    override suspend fun lyrics(songId: Long, forceRefresh: Boolean): NeteaseLyrics {
        require(songId > 0L) { "songId must be positive" }
        val cached = cache.getLyrics(songId)
        if (!forceRefresh && cached != null) return cached
        return try {
            val body = JSONObject()
                .put("id", songId)
                .put("cp", false)
                .put("lv", 0)
                .put("kv", 0)
                .put("tv", 0)
                .put("rv", 0)
                .put("yv", 0)
                .put("ytv", 0)
                .put("yrv", 0)
            val root = fetchBody("/eapi/song/lyric/v1", body)
            val parsed = NeteaseJsonParser.parseLyrics(songId, root, clock())
            cache.putLyrics(parsed)
            parsed
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            if (cached != null) cached else throw error
        }
    }

    // ---------------------------------------------------------------------------------------
    // Playback URL
    // ---------------------------------------------------------------------------------------

    /**
     * `/eapi/song/enhance/player/url/v1` (APK `Lsf3.M`): ids=[id], level=<quality>, encodeType="flac".
     * A null/empty URL is reported as an API error, matching the APK's user-facing message.
     */
    suspend fun playbackUrl(
        songId: Long,
        quality: NeteaseAudioQuality? = null,
        forceRefresh: Boolean = false,
    ): NeteasePlaybackUrlInfo {
        require(songId > 0L) { "songId must be positive" }
        val audioQuality = quality ?: sessionProvider.current().audioQuality
        val key = "playback:$songId:${audioQuality.preferenceValue}"
        if (!forceRefresh) {
            cache.getJson(key)?.let { cached ->
                runCatching { parsePlaybackUrl(cached, songId, audioQuality) }
                    .onSuccess { return it }
                    .onFailure { cache.removeJson(key) }
            }
        }
        val root = fetchBody(
            "/eapi/song/enhance/player/url/v1",
            JSONObject()
                .put("ids", "[$songId]")
                .put("level", audioQuality.apiValue)
                .put("encodeType", "flac"),
        )
        // Parse before caching so an unusable (empty) URL is never stored as a successful result.
        val info = parsePlaybackUrl(root, songId, audioQuality)
        cache.putJson(key, root, PLAYBACK_URL_TTL_MS)
        return info
    }

    private fun parsePlaybackUrl(
        root: JSONObject,
        songId: Long,
        audioQuality: NeteaseAudioQuality,
    ): NeteasePlaybackUrlInfo {
        val data = root.optJSONArray("data") ?: JSONArray()
        val item = data.optJSONObject(0) ?: JSONObject()
        val url = item.optString("url", "").trim()
        if (url.isEmpty() || url == "null") {
            throw NeteaseApiException(
                root.optInt("code", 200),
                "当前歌曲暂无可用播放源（可能受版权或会员限制）",
            )
        }
        return NeteasePlaybackUrlInfo(
            songId = item.optLong("id", songId).takeIf { it > 0L } ?: songId,
            url = url,
            level = item.optString("level", audioQuality.apiValue),
            bitrate = item.optLong("br", 0L),
            isFreeTrial = item.has("freeTrialInfo") && !item.isNull("freeTrialInfo"),
            fetchedAtElapsedMs = elapsedClock(),
        )
    }

    // ---------------------------------------------------------------------------------------
    // Search / detail
    // ---------------------------------------------------------------------------------------

    /**
     * `/eapi/cloudsearch/pc` (APK `Lsf3.O`): body s/type/limit/offset. Robustly reads both the
     * flat (`result.songs`) and grouped (`result.song.songs`) response shapes.
     */
    suspend fun searchSongs(
        query: String,
        offset: Int = 0,
        limit: Int = 30,
        type: Int = DEFAULT_SEARCH_TYPE,
        forceRefresh: Boolean = false,
    ): NeteaseSearchResults {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return NeteaseSearchResults()
        val safeOffset = offset.coerceAtLeast(0)
        val safeLimit = limit.coerceIn(1, 100)
        val key = "search:$type:$safeOffset:$safeLimit:$trimmed"
        return loadCached(key, SEARCH_TTL_MS, forceRefresh, fetch = {
            fetchBody(
                "/eapi/cloudsearch/pc",
                JSONObject()
                    .put("s", trimmed)
                    .put("type", type)
                    .put("limit", safeLimit)
                    .put("offset", safeOffset),
            )
        }, NeteaseJsonParser::parseSearchResults)
    }

    /** `/eapi/v6/playlist/detail` (APK `Lsf3.w`, body id/n=100000/s=8). */
    suspend fun playlistDetail(
        playlistId: Long,
        forceRefresh: Boolean = false,
    ): NeteasePlaylistDetail {
        require(playlistId > 0L) { "playlistId must be positive" }
        val detail = loadCached("playlist:$playlistId", PLAYLIST_TTL_MS, forceRefresh, fetch = {
            fetchBody(
                "/eapi/v6/playlist/detail",
                JSONObject()
                    .put("id", playlistId)
                    .put("n", 100000)
                    .put("s", 8),
            )
        }, NeteaseJsonParser::parsePlaylistDetail)
        if (detail.tracks.size >= detail.trackIds.size || detail.trackIds.isEmpty()) {
            return detail
        }
        val fetched = songDetail(detail.trackIds, forceRefresh)
        val byId = fetched.associateBy { it.id }
        val existing = detail.tracks.associateBy { it.id }
        val merged = detail.trackIds.mapNotNull { id -> byId[id] ?: existing[id] }
        return if (merged.isEmpty()) detail else detail.copy(tracks = merged)
    }

    /** `/eapi/v3/song/detail` (APK `Lsf3.y`, body c=[{"id":...}]). */
    suspend fun songDetail(
        ids: List<Long>,
        forceRefresh: Boolean = false,
    ): List<NeteaseTrack> {
        val clean = ids.filter { it > 0L }.distinct()
        if (clean.isEmpty()) return emptyList()
        val key = "songs:${clean.joinToString(",")}"
        return loadCached(key, DETAIL_TTL_MS, forceRefresh, fetch = {
            val c = JSONArray()
            clean.forEach { c.put(JSONObject().put("id", it)) }
            fetchBody("/eapi/v3/song/detail", JSONObject().put("c", c.toString()))
        }) { root ->
            NeteaseJsonParser.parseTracks(root.optJSONArray("songs"), root.optJSONArray("privileges"))
        }
    }

    /** `/weapi/v1/album/{id}` (APK `Lsf3.j`). */
    suspend fun albumDetail(
        albumId: Long,
        forceRefresh: Boolean = false,
    ): NeteaseAlbumDetail {
        require(albumId > 0L) { "albumId must be positive" }
        return loadCached("album:$albumId", DETAIL_TTL_MS, forceRefresh, fetch = {
            fetchBody("/weapi/v1/album/$albumId", JSONObject())
        }, NeteaseJsonParser::parseAlbumDetail)
    }

    /** Artist info + top songs + hot albums (APK `Lae3`/`Lbe3`). */
    suspend fun artistDetail(
        artistId: Long,
        forceRefresh: Boolean = false,
    ): NeteaseArtistDetail {
        require(artistId > 0L) { "artistId must be positive" }
        return loadCached("artist:$artistId", DETAIL_TTL_MS, forceRefresh, fetch = {
            val info = fetchBody(
                "/eapi/artist/head/info/get",
                JSONObject().put("artistId", artistId),
            )
            val top = runCatching {
                fetchBody(
                    "/weapi/artist/top/song",
                    JSONObject().put("id", artistId).put("limit", 50).put("offset", 0).put("total", true),
                )
            }.getOrNull()
            val albums = runCatching {
                fetchBody(
                    "/weapi/artist/albums/$artistId",
                    JSONObject().put("limit", 50).put("offset", 0).put("total", true),
                )
            }.getOrNull()
            val merged = JSONObject()
                .put("data", info.optJSONObject("data") ?: info)
                .put("songs", top?.optJSONArray("songs") ?: JSONArray())
                .put("hotAlbums", albums?.optJSONArray("hotAlbums") ?: albums?.optJSONArray("albums") ?: JSONArray())
            if (top?.has("privileges") == true) merged.put("privileges", top.optJSONArray("privileges"))
            merged
        }, NeteaseJsonParser::parseArtistDetail)
    }

    // ---------------------------------------------------------------------------------------
    // Home / discovery
    // ---------------------------------------------------------------------------------------

    /** `/api/v2/banner/get` (APK `Lsf3.e`, body clientType=android). */
    suspend fun banners(forceRefresh: Boolean = false): List<NeteaseBanner> =
        loadCached("banners", HOME_TTL_MS, forceRefresh, fetch = {
            fetchBody("/api/v2/banner/get", JSONObject().put("clientType", "android"))
        }, NeteaseJsonParser::parseBanners)

    /** `/eapi/v3/discovery/recommend/songs` (APK `Lsf3.m`, data.dailySongs + privileges). */
    suspend fun recommendSongs(forceRefresh: Boolean = false): List<NeteaseTrack> =
        loadCached("recommend:songs", RECOMMEND_TTL_MS, forceRefresh, fetch = {
            fetchBody("/eapi/v3/discovery/recommend/songs", JSONObject())
        }) { root ->
            val data = root.optJSONObject("data") ?: JSONObject()
            val songs = data.optJSONArray("dailySongs") ?: root.optJSONArray("dailySongs")
            val privileges = data.optJSONArray("privileges") ?: root.optJSONArray("privileges")
            NeteaseJsonParser.parseTracks(songs, privileges)
        }

    /** `/eapi/personalized/playlist` (APK `Lsf3.i`, body limit, response result[]). */
    suspend fun recommendedPlaylists(
        limit: Int = 6,
        forceRefresh: Boolean = false,
    ): List<NeteasePlaylistSummary> {
        val safeLimit = limit.coerceIn(1, 30)
        return loadCached("recommended:playlists:$safeLimit", RECOMMEND_TTL_MS, forceRefresh, fetch = {
            fetchBody("/eapi/personalized/playlist", JSONObject().put("limit", safeLimit))
        }) { root ->
            NeteaseJsonParser.parsePlaylistArray(root.optJSONArray("result"))
        }
    }

    /** `/eapi/toplist/detail` (APK `Lsf3.A`, response list[]). */
    suspend fun toplists(forceRefresh: Boolean = false): List<NeteasePlaylistSummary> =
        loadCached("toplists", HOME_TTL_MS, forceRefresh, fetch = {
            fetchBody("/eapi/toplist/detail", JSONObject())
        }) { root ->
            NeteaseJsonParser.parsePlaylistArray(root.optJSONArray("list"))
        }

    /** `/weapi/album/new` (APK `Lsf3.g`, body area=ALL/limit/offset). */
    suspend fun newAlbums(
        limit: Int = 10,
        forceRefresh: Boolean = false,
    ): List<NeteaseAlbumBrief> {
        val safeLimit = limit.coerceIn(1, 50)
        return loadCached("albums:new:$safeLimit", HOME_TTL_MS, forceRefresh, fetch = {
            fetchBody(
                "/weapi/album/new",
                JSONObject().put("area", "ALL").put("limit", safeLimit).put("offset", 0),
            )
        }) { root ->
            NeteaseJsonParser.parseAlbumArray(root.optJSONArray("albums"))
        }
    }

    /** `/weapi/top/artists` (APK `Lsf3.r`, body type/total/offset/limit). */
    suspend fun hotArtists(
        limit: Int = 30,
        forceRefresh: Boolean = false,
    ): List<NeteaseArtistBrief> {
        val safeLimit = limit.coerceIn(1, 100)
        return loadCached("artists:top:$safeLimit", HOME_TTL_MS, forceRefresh, fetch = {
            fetchBody(
                "/weapi/top/artists",
                JSONObject().put("type", 1).put("total", true).put("offset", 0).put("limit", safeLimit),
            )
        }) { root ->
            NeteaseJsonParser.parseArtistArray(root.optJSONArray("artists"))
        }
    }

    /** `/eapi/hotsearchlist/get` (APK `Lsf3.t`). */
    suspend fun hotSearch(forceRefresh: Boolean = false): List<NeteaseHotSearchItem> =
        loadCached("hotsearch", HOME_TTL_MS, forceRefresh, fetch = {
            fetchBody("/eapi/hotsearchlist/get", JSONObject())
        }, NeteaseJsonParser::parseHotSearch)

    /** `/eapi/playlist/highquality/list` (APK `Lsf3.p`: cat/limit/lasttime). */
    suspend fun highQualityPlaylists(
        category: String = "推荐",
        limit: Int = 20,
        forceRefresh: Boolean = false,
    ): List<NeteasePlaylistSummary> {
        val safeLimit = limit.coerceIn(1, 50)
        val cat = category.ifBlank { "推荐" }
        return loadCached("highquality:$cat:$safeLimit", HOME_TTL_MS, forceRefresh, fetch = {
            fetchBody(
                "/eapi/playlist/highquality/list",
                JSONObject().put("cat", cat).put("limit", safeLimit).put("lasttime", 0),
            )
        }) { root ->
            NeteaseJsonParser.parsePlaylistArray(root.optJSONArray("playlists"))
        }
    }

    // ---------------------------------------------------------------------------------------
    // Account library
    // ---------------------------------------------------------------------------------------

    /** `/eapi/user/playlist` (APK `Lsf3.f`, body uid/limit/offset/includeTop). */
    suspend fun userPlaylists(forceRefresh: Boolean = false): List<NeteasePlaylistSummary> {
        val snapshot = requireLoggedIn()
        val uid = snapshot.profile!!.userId
        return loadCached("user:playlists:$uid", PLAYLIST_TTL_MS, forceRefresh, fetch = {
            fetchBody(
                "/eapi/user/playlist",
                JSONObject()
                    .put("uid", uid)
                    .put("limit", 1000)
                    .put("offset", 0)
                    .put("includeTop", true),
            )
        }) { root ->
            NeteaseJsonParser.parsePlaylistArray(root.optJSONArray("playlist"))
        }
    }

    /** Liked playlist (`specialType == 5`, APK `Lsf3.u` flow: user playlists -> detail). */
    suspend fun likedPlaylist(forceRefresh: Boolean = false): NeteasePlaylistSummary? {
        val snapshot = sessionProvider.current()
        if (!snapshot.isLoggedIn) return null
        val playlists = userPlaylists(forceRefresh)
        val liked = playlists.firstOrNull { it.specialType == 5 } ?: return null
        return runCatching { playlistDetail(liked.id, forceRefresh).summary }.getOrDefault(liked)
    }

    /**
     * Aggregated home feed (APK `Lme3` fields: banners, likedPlaylist, recentCoverUrl, dailySongs,
     * recommendedPlaylists, toplists, newAlbums, hotArtists). Individual section failures degrade
     * to empty, but if every section fails the first error is rethrown.
     */
    suspend fun homeFeed(forceRefresh: Boolean = false): NeteaseHomeFeed {
        var succeeded = 0
        val errors = ArrayList<Exception>()
        suspend fun <T> section(fallback: T, block: suspend () -> T): T {
            return try {
                val value = block()
                succeeded++
                value
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                errors += error
                fallback
            }
        }
        val banners = section(emptyList<NeteaseBanner>()) { banners(forceRefresh) }
        val daily = section(emptyList<NeteaseTrack>()) { recommendSongs(forceRefresh) }
        val recommended = section(emptyList<NeteasePlaylistSummary>()) { recommendedPlaylists(6, forceRefresh) }
        val top = section(emptyList<NeteasePlaylistSummary>()) { toplists(forceRefresh) }
        val albums = section(emptyList<NeteaseAlbumBrief>()) { newAlbums(10, forceRefresh) }
        val artists = section(emptyList<NeteaseArtistBrief>()) { hotArtists(30, forceRefresh) }
        if (succeeded == 0 && errors.isNotEmpty()) throw errors.first()
        val snapshot = sessionProvider.current()
        val liked = if (snapshot.isLoggedIn) {
            try {
                likedPlaylist(forceRefresh)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val cover = liked?.coverUrl ?: daily.firstOrNull()?.album?.picUrl.orEmpty()
        return NeteaseHomeFeed(
            banners = banners,
            likedPlaylist = liked,
            recentCoverUrl = cover,
            dailySongs = daily,
            recommendedPlaylists = recommended,
            toplists = top,
            newAlbums = albums,
            hotArtists = artists,
        )
    }

    /** User library (APK `Lsf3.B` / `Laf3`): profile, playlists, saved albums/artists, cloud, recent. */
    suspend fun userLibrary(forceRefresh: Boolean = false): NeteaseUserLibrary {
        val snapshot = requireLoggedIn()
        val profile = snapshot.profile!!
        val playlists = userPlaylists(forceRefresh)
        val created = playlists.filter { it.creatorId == profile.userId }
        val subscribed = playlists.filter { it.creatorId != profile.userId }
        val savedAlbums = runCatching {
            loadCached("user:albums:${profile.userId}", PLAYLIST_TTL_MS, forceRefresh, fetch = {
                fetchBody(
                    "/eapi/album/sublist",
                    JSONObject().put("limit", 100).put("offset", 0).put("total", true),
                )
            }) { root ->
                val dataArray = root.optJSONArray("data")
                val albums = root.optJSONArray("albums")
                    ?: dataArray
                    ?: root.optJSONObject("data")?.optJSONArray("albums")
                NeteaseJsonParser.parseAlbumArray(albums)
            }
        }.getOrDefault(emptyList())
        val followedArtists = runCatching {
            loadCached("user:artists:${profile.userId}", PLAYLIST_TTL_MS, forceRefresh, fetch = {
                fetchBody(
                    "/eapi/artist/sublist",
                    JSONObject().put("limit", 100).put("offset", 0).put("total", true),
                )
            }) { root ->
                val dataArray = root.optJSONArray("data")
                val artists = root.optJSONArray("artists")
                    ?: dataArray
                    ?: root.optJSONObject("data")?.optJSONArray("artists")
                NeteaseJsonParser.parseArtistArray(artists)
            }
        }.getOrDefault(emptyList())
        val cloudTracks = runCatching {
            loadCached("user:cloud:${profile.userId}", PLAYLIST_TTL_MS, forceRefresh, fetch = {
                fetchBody(
                    "/weapi/v1/cloud/get",
                    JSONObject().put("limit", 100).put("offset", 0),
                )
            }) { root ->
                val data = root.optJSONArray("data") ?: root.optJSONArray("songs") ?: JSONArray()
                NeteaseJsonParser.parseTrackArray(data)
            }
        }.getOrDefault(emptyList())
        val recentTracks = runCatching {
            loadCached("user:recent:${profile.userId}", RECENT_TTL_MS, forceRefresh, fetch = {
                fetchBody(
                    "/weapi/v1/play/record",
                    JSONObject().put("uid", profile.userId).put("type", 0),
                )
            }) { root ->
                val records = root.optJSONArray("allData") ?: root.optJSONArray("weekData")
                NeteaseJsonParser.parseTrackArray(records)
            }
        }.getOrDefault(emptyList())
        return NeteaseUserLibrary(
            profile = profile,
            createdPlaylists = created,
            subscribedPlaylists = subscribed,
            savedAlbums = savedAlbums,
            followedArtists = followedArtists,
            cloudTracks = cloudTracks,
            recentTracks = recentTracks,
        )
    }

    // ---------------------------------------------------------------------------------------
    // Likes
    // ---------------------------------------------------------------------------------------

    /**
     * `/eapi/song/like/get` (APK `Lsf3.R`): the APK sends only `uid` and receives the full
     * liked-song id list in `ids`. Cached for [LIKE_TTL_MS] and updated after a like toggle.
     */
    suspend fun likedSongIds(forceRefresh: Boolean = false): Set<Long> {
        val snapshot = requireLoggedIn()
        val uid = snapshot.profile!!.userId
        val key = likeIdsCacheKey(uid)
        if (!forceRefresh) {
            cache.getJson(key)?.let { cached -> return parseLikedIds(cached) }
        }
        val root = fetchBody("/eapi/song/like/get", JSONObject().put("uid", uid))
        cache.putJson(key, root, LIKE_TTL_MS)
        return parseLikedIds(root)
    }

    suspend fun isSongLiked(songId: Long, forceRefresh: Boolean = false): Boolean {
        require(songId > 0L) { "songId must be positive" }
        return songId in likedSongIds(forceRefresh)
    }

    /** `/eapi/song/like` (APK `Lsf3.S`): body `trackId` + `like`. Requires login. */
    suspend fun likeSong(songId: Long, liked: Boolean) {
        require(songId > 0L) { "songId must be positive" }
        requireLoggedIn()
        fetchBody(
            "/eapi/song/like",
            JSONObject().put("trackId", songId).put("like", liked),
        )
        val uid = sessionProvider.current().profile?.userId ?: return
        val key = likeIdsCacheKey(uid)
        val cached = cache.getJson(key) ?: return
        val ids = parseLikedIds(cached).toMutableSet()
        if (liked) ids += songId else ids -= songId
        cache.putJson(key, JSONObject().put("ids", JSONArray(ids.toList())), LIKE_TTL_MS)
    }

    private fun parseLikedIds(root: JSONObject): Set<Long> {
        val array = root.optJSONArray("ids") ?: return emptySet()
        val result = LinkedHashSet<Long>()
        for (i in 0 until array.length()) {
            val songId = array.optLong(i, 0L)
            if (songId > 0L) result += songId
        }
        return result
    }

    private fun likeIdsCacheKey(uid: Long): String = "song:like:ids:$uid"

    // ---------------------------------------------------------------------------------------
    // Playlist mutations (APK `Lsf3.Q`, `Lsf3.G`, `Lsf3.c`)
    // ---------------------------------------------------------------------------------------

    /** `/eapi/playlist/create` (APK `Lsf3.c`: name/privacy=0/type=NORMAL). */
    suspend fun createPlaylist(name: String): NeteasePlaylistSummary {
        requireLoggedIn()
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            throw NeteaseApiException(ERROR_INVALID_ARGUMENT, "歌单名称不能为空")
        }
        val root = fetchBody(
            "/eapi/playlist/create",
            JSONObject().put("name", trimmed).put("privacy", 0).put("type", "NORMAL"),
        )
        val playlist = root.optJSONObject("playlist") ?: root.optJSONObject("data") ?: root
        val summary = NeteaseJsonParser.parsePlaylistSummary(playlist)
        if (summary.id <= 0L) {
            throw NeteaseApiException(root.optInt("code", 200), "创建歌单失败（返回数据不完整）")
        }
        sessionProvider.current().profile?.let { cache.removeJson("user:playlists:${it.userId}") }
        return summary
    }

    /** `/eapi/playlist/{subscribe|unsubscribe}` (APK `Lsf3.Q`, body id). */
    suspend fun subscribePlaylist(playlistId: Long, subscribe: Boolean) {
        require(playlistId > 0L) { "playlistId must be positive" }
        requireLoggedIn()
        val path = if (subscribe) "/eapi/playlist/subscribe" else "/eapi/playlist/unsubscribe"
        fetchBody(path, JSONObject().put("id", playlistId))
        invalidatePlaylistCaches(playlistId)
    }

    /**
     * `/eapi/playlist/manipulate/tracks` (APK `Lsf3.G`): body op=add|del, pid, trackIds as
     * the literal string `[1,2,3]` and imme="true". Non-positive ids are dropped.
     */
    suspend fun editPlaylistTracks(playlistId: Long, trackIds: List<Long>, add: Boolean) {
        require(playlistId > 0L) { "playlistId must be positive" }
        requireLoggedIn()
        val clean = trackIds.filter { it > 0L }.distinct()
        if (clean.isEmpty()) {
            throw NeteaseApiException(
                ERROR_INVALID_ARGUMENT,
                if (add) "请选择要添加的歌曲" else "请选择要移除的歌曲",
            )
        }
        fetchBody(
            "/eapi/playlist/manipulate/tracks",
            JSONObject()
                .put("op", if (add) "add" else "del")
                .put("pid", playlistId)
                .put("trackIds", clean.joinToString(separator = ",", prefix = "[", postfix = "]"))
                .put("imme", "true"),
        )
        invalidatePlaylistCaches(playlistId)
    }

    private suspend fun invalidatePlaylistCaches(playlistId: Long) {
        cache.removeJson("playlist:$playlistId")
        sessionProvider.current().profile?.let { cache.removeJson("user:playlists:${it.userId}") }
    }

    // ---------------------------------------------------------------------------------------
    // Comments (APK `Lsf3.l`, `Lsf3.n`, `Lsf3.a`, `Lsf3.d`, `Lsf3.C`)
    // ---------------------------------------------------------------------------------------

    /**
     * `/weapi/v2/resource/comments` (APK `Lsf3.l`) merged with the page-1
     * `/eapi/v1/resource/comments/{threadId}` response that supplies `hotComments`.
     *
     * [sort]: "hot" (sortType 2, cursor `normalHot#(pageNo-1)*2`), "latest"/"new"
     * (sortType 3, cursor `(pageNo-1)*2`) or "recommend" (sortType 99, opaque cursor).
     * [cursor] is the value previously returned in [NeteaseCommentPage.cursor]; when
     * [pageNo] is omitted it is derived from numeric cursors (1-based).
     */
    suspend fun comments(
        songId: Long,
        sort: String = SORT_HOT,
        cursor: String? = null,
        limit: Int = 20,
        pageNo: Int? = null,
    ): NeteaseCommentPage {
        require(songId > 0L) { "songId must be positive" }
        val safeLimit = limit.coerceIn(1, 100)
        val resolvedSort = normalizeCommentSort(sort)
        val sortType = when (resolvedSort) {
            SORT_RECOMMEND -> 99
            SORT_HOT -> 2
            else -> 3
        }
        val threadId = "R_SO_4_$songId"
        val effectiveCursor = cursor?.trim().orEmpty()
        val resolvedPageNo = pageNo?.coerceAtLeast(1)
            ?: commentPageNoFromCursor(effectiveCursor)
        val eapiRoot = if (resolvedPageNo == 1) {
            try {
                fetchBody(
                    "/eapi/v1/resource/comments/$threadId",
                    JSONObject()
                        .put("threadId", threadId)
                        .put("rid", songId.toString())
                        .put("limit", safeLimit)
                        .put("offset", 0)
                        .put("beforeTime", 0),
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val cursorRequest = when (resolvedSort) {
            SORT_RECOMMEND -> if (resolvedPageNo <= 1) "0" else effectiveCursor.ifBlank { "0" }
            SORT_HOT -> if (resolvedPageNo <= 1) {
                "normalHot#0"
            } else if (effectiveCursor.startsWith("normalHot#")) {
                effectiveCursor
            } else {
                "normalHot#${(resolvedPageNo - 1) * 2}"
            }
            else -> if (resolvedPageNo <= 1) "0" else {
                if (effectiveCursor.isNotEmpty() && effectiveCursor != "0") effectiveCursor
                else ((resolvedPageNo - 1) * 2).toString()
            }
        }
        val root = fetchBody(
            "/weapi/v2/resource/comments",
            JSONObject()
                .put("threadId", threadId)
                .put("pageNo", resolvedPageNo)
                .put("pageSize", safeLimit)
                .put("cursor", cursorRequest)
                .put("sortType", sortType)
                .put("showInner", true),
        )
        return NeteaseJsonParser.parseCommentPage(root, eapiRoot)
    }

    /** `/weapi/resource/comment/floor/get` (APK `Lsf3.n`: parentCommentId/threadId/time/limit). */
    suspend fun commentReplies(
        songId: Long,
        parentCommentId: Long,
        timeMs: Long = 0L,
        limit: Int = 20,
    ): NeteaseFloorCommentPage {
        require(songId > 0L) { "songId must be positive" }
        require(parentCommentId > 0L) { "parentCommentId must be positive" }
        val root = fetchBody(
            "/weapi/resource/comment/floor/get",
            JSONObject()
                .put("parentCommentId", parentCommentId)
                .put("threadId", "R_SO_4_$songId")
                .put("time", timeMs.coerceAtLeast(0L))
                .put("limit", limit.coerceIn(1, 100)),
        )
        return NeteaseJsonParser.parseFloorCommentPage(root)
    }

    /** `/weapi/v1/comment/{like|unlike}` (APK `Lsf3.C`): body threadId + commentId. */
    suspend fun likeComment(songId: Long, commentId: Long, liked: Boolean) {
        require(songId > 0L) { "songId must be positive" }
        require(commentId > 0L) { "commentId must be positive" }
        requireLoggedIn()
        val path = if (liked) "/weapi/v1/comment/like" else "/weapi/v1/comment/unlike"
        fetchBody(
            path,
            JSONObject()
                .put("threadId", "R_SO_4_$songId")
                .put("commentId", commentId),
        )
    }

    /**
     * Add a comment or reply (APK `Lsf3.a`). Reply uses `/xeapi/v1/resource/comments/reply`
     * with `commentId`; top-level comments use `/xeapi/resource/comments/add` with
     * `expressionPicId`/`bubbleId` "-1". Returns the parsed `comment` object when present.
     */
    suspend fun postComment(
        songId: Long,
        content: String,
        replyToCommentId: Long? = null,
    ): NeteaseComment? {
        require(songId > 0L) { "songId must be positive" }
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            throw NeteaseApiException(ERROR_INVALID_ARGUMENT, "评论内容不能为空")
        }
        requireLoggedIn()
        val threadId = "R_SO_4_$songId"
        val body = JSONObject()
            .put("threadId", threadId)
            .put("content", trimmed)
            .put("resourceType", "0")
        val path: String
        if (replyToCommentId != null && replyToCommentId > 0L) {
            path = "/xeapi/v1/resource/comments/reply"
            body.put("commentId", replyToCommentId)
        } else {
            path = "/xeapi/resource/comments/add"
            body.put("expressionPicId", "-1")
            body.put("bubbleId", "-1")
        }
        val root = fetchBody(path, body)
        return root.optJSONObject("comment")?.let(NeteaseJsonParser::parseComment)
    }

    /** `/xeapi/resource/comments/delete` (APK `Lsf3.d`). */
    suspend fun deleteComment(songId: Long, commentId: Long) {
        require(songId > 0L) { "songId must be positive" }
        require(commentId > 0L) { "commentId must be positive" }
        requireLoggedIn()
        fetchBody(
            "/xeapi/resource/comments/delete",
            JSONObject()
                .put("threadId", "R_SO_4_$songId")
                .put("commentId", commentId),
        )
    }

    private fun normalizeCommentSort(sort: String): String = when (sort.trim().lowercase(Locale.ROOT)) {
        "", "hot" -> SORT_HOT
        "latest", "new", "time" -> SORT_LATEST
        "recommend" -> SORT_RECOMMEND
        else -> SORT_HOT
    }

    private fun commentPageNoFromCursor(cursor: String): Int {
        if (cursor.isBlank()) return 1
        val numeric = cursor.removePrefix("normalHot#").trim().toLongOrNull() ?: return 1
        return (numeric / 2L + 1L).toInt().coerceAtLeast(1)
    }

    // ---------------------------------------------------------------------------------------
    // Private FM / intelligence mode / cloud / listening records
    // ---------------------------------------------------------------------------------------

    /** `/weapi/v1/radio/get` (APK `Lsf3.v`): personal FM queue; items are `data[]` tracks. */
    suspend fun personalFm(): List<NeteaseTrack> {
        val root = fetchBody("/weapi/v1/radio/get", JSONObject())
        return NeteaseJsonParser.parseTrackArray(root.optJSONArray("data") ?: JSONArray())
    }

    /**
     * `/eapi/playmode/intelligence/list` (APK `Lsf3.o`): "fromPlayOne" start from the first
     * track of the liked playlist. Cached per user for [RECOMMEND_TTL_MS].
     */
    suspend fun intelligenceMode(forceRefresh: Boolean = false): List<NeteaseTrack> {
        val snapshot = requireLoggedIn()
        val uid = snapshot.profile!!.userId
        val cacheKey = "fm:intelligence:$uid"
        if (!forceRefresh) {
            cache.getJson(cacheKey)?.let { cached ->
                val tracks = parseIntelligenceTracks(cached)
                if (tracks.isNotEmpty()) return tracks
            }
        }
        val playlists = userPlaylists(forceRefresh)
        val liked = playlists.firstOrNull { it.specialType == SPECIAL_TYPE_LIKED }
            ?: userPlaylists(forceRefresh).firstOrNull { it.specialType == SPECIAL_TYPE_LIKED }
        val likedId = liked?.id ?: 0L
        if (likedId <= 0L) {
            throw NeteaseApiException(ERROR_NOT_LOGGED_IN, "未找到可用的喜欢歌单")
        }
        val detail = try {
            playlistDetail(likedId, forceRefresh)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
        val startSongId = detail?.tracks?.firstOrNull()?.id
            ?: detail?.trackIds?.firstOrNull()
            ?: 0L
        if (startSongId <= 0L) {
            throw NeteaseApiException(ERROR_INVALID_ARGUMENT, "歌单中暂无歌曲")
        }
        val root = fetchBody(
            "/eapi/playmode/intelligence/list",
            JSONObject()
                .put("songId", startSongId.toString())
                .put("playlistId", likedId.toString())
                .put("type", "fromPlayOne")
                .put("startMusicId", startSongId)
                .put("count", 30),
        )
        val tracks = parseIntelligenceTracks(root)
        if (tracks.isEmpty()) {
            throw NeteaseApiException(ERROR_INVALID_ARGUMENT, "未获取到心动模式推荐曲目")
        }
        cache.putJson(cacheKey, root, RECOMMEND_TTL_MS)
        return tracks
    }

    private fun parseIntelligenceTracks(root: JSONObject): List<NeteaseTrack> {
        val data = root.optJSONArray("data") ?: return emptyList()
        val result = ArrayList<NeteaseTrack>(data.length())
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val song = item.optJSONObject("songInfo") ?: item.optJSONObject("song") ?: item
            val track = NeteaseJsonParser.parseTrack(song)
            if (track.id > 0L) result += track
        }
        return result
    }

    /** `/weapi/v1/cloud/get` (APK user cloud): paged user cloud-disk tracks. */
    suspend fun cloudTracks(
        limit: Int = 100,
        offset: Int = 0,
        forceRefresh: Boolean = false,
    ): List<NeteaseTrack> {
        val snapshot = requireLoggedIn()
        val uid = snapshot.profile!!.userId
        val safeLimit = limit.coerceIn(1, 1000)
        val safeOffset = offset.coerceAtLeast(0)
        return loadCached(
            "user:cloud:$uid:$safeLimit:$safeOffset",
            PLAYLIST_TTL_MS,
            forceRefresh,
            fetch = {
                fetchBody(
                    "/weapi/v1/cloud/get",
                    JSONObject().put("limit", safeLimit).put("offset", safeOffset),
                )
            },
        ) { root ->
            val data = root.optJSONArray("data")
                ?: root.optJSONArray("songs")
                ?: root.optJSONObject("data")?.optJSONArray("songs")
                ?: JSONArray()
            NeteaseJsonParser.parseTrackArray(data)
        }
    }

    /** `/weapi/v1/play/record` (APK `Lsf3.x`: uid/type=0, reads `allData` first). */
    suspend fun recentPlayRecords(forceRefresh: Boolean = false): List<NeteaseTrack> {
        val snapshot = requireLoggedIn()
        val uid = snapshot.profile!!.userId
        return loadCached(
            "user:recent:$uid",
            RECENT_TTL_MS,
            forceRefresh,
            fetch = {
                fetchBody(
                    "/weapi/v1/play/record",
                    JSONObject().put("uid", uid).put("type", 0),
                )
            },
        ) { root ->
            val records = root.optJSONArray("allData") ?: root.optJSONArray("weekData") ?: JSONArray()
            NeteaseJsonParser.parseTrackArray(records)
        }
    }

    // ---------------------------------------------------------------------------------------
    // Song wiki / music memory / artwork
    // ---------------------------------------------------------------------------------------

    /**
     * APK `Lsf3.z` / `Lwe3`: `/eapi/v3/song/detail` + `/weapi/song/play/about/block/page` +
     * `/weapi/song/creators`, merged into [NeteaseSongWiki] (music memory included).
     */
    suspend fun songWiki(songId: Long, forceRefresh: Boolean = false): NeteaseSongWiki {
        require(songId > 0L) { "songId must be positive" }
        return loadCached(
            "song:wiki:$songId",
            DETAIL_TTL_MS,
            forceRefresh,
            fetch = {
                val detail = fetchBody(
                    "/eapi/v3/song/detail",
                    JSONObject().put(
                        "c",
                        JSONArray().put(JSONObject().put("id", songId)).toString(),
                    ),
                )
                val blocks = fetchBody(
                    "/weapi/song/play/about/block/page",
                    JSONObject().put("songId", songId),
                )
                val creators = fetchBody(
                    "/weapi/song/creators",
                    JSONObject().put("songId", songId),
                )
                JSONObject()
                    .put("detail", detail)
                    .put("blocks", blocks)
                    .put("creators", creators)
            },
        ) { root ->
            NeteaseJsonParser.parseSongWiki(
                songId,
                root.optJSONObject("detail") ?: JSONObject(),
                root.optJSONObject("blocks") ?: JSONObject(),
                root.optJSONObject("creators") ?: JSONObject(),
            )
        }
    }

    /**
     * Download remote artwork bytes (cover images) through the bounded artwork cache.
     *
     * A blank URL yields `null`; cached bytes are returned unless [forceRefresh] is set.
     * On network failure a cached copy is returned if present, otherwise the [IOException]
     * propagates so callers can show an error state.
     */
    suspend fun artwork(url: String, forceRefresh: Boolean = false): ByteArray? {
        val key = url.trim()
        if (key.isEmpty()) return null
        val store = artworkStore
        if (!forceRefresh) {
            store?.get(key)?.let { return it }
        }
        return try {
            val bytes = withContext(Dispatchers.IO) { downloadArtwork(key) }
            store?.put(key, bytes)
            bytes
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: IOException) {
            val cached = store?.get(key)
            if (cached != null) cached else throw error
        } catch (error: Exception) {
            val cached = store?.get(key)
            if (cached != null) cached else throw IOException(error.message ?: "封面图片下载失败", error)
        }
    }

    private fun downloadArtwork(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) smartisan-music")
            connection.connect()
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IOException("封面下载失败（HTTP $status）")
            }
            val bytes = connection.inputStream.use { it.readBytes() }
            if (bytes.isEmpty()) throw IOException("封面图片为空")
            bytes
        } finally {
            connection.disconnect()
        }
    }

    // ---------------------------------------------------------------------------------------
    // Shared plumbing
    // ---------------------------------------------------------------------------------------

    private suspend fun requireLoggedIn(): NeteasePreferencesSnapshot {
        val snapshot = sessionProvider.current()
        if (!snapshot.isLoggedIn) {
            throw NeteaseApiException(ERROR_NOT_LOGGED_IN, "请先登录网易云音乐账号")
        }
        return snapshot
    }

    private suspend fun fetchBody(path: String, body: JSONObject): JSONObject {
        val response = try {
            transport.post(path, body)
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException(error.message ?: "网易云接口网络请求失败", error)
        }
        if (response.code != 200) {
            val message = response.body.optString("message").ifBlank {
                response.body.optString("msg")
            }.ifBlank {
                "网易云接口请求失败（code=${response.code}）"
            }
            throw NeteaseApiException(response.code, message)
        }
        return response.body
    }

    private suspend fun <T> loadCached(
        key: String,
        ttlMs: Long,
        forceRefresh: Boolean,
        fetch: suspend () -> JSONObject,
        parse: (JSONObject) -> T,
    ): T {
        if (!forceRefresh) {
            cache.getJson(key)?.let { cached ->
                return parse(cached)
            }
        }
        val body = fetch()
        cache.putJson(key, body, ttlMs)
        return parse(body)
    }

    companion object {
        const val DEFAULT_SEARCH_TYPE = 1
        const val ERROR_NOT_LOGGED_IN = -2
        const val ERROR_INVALID_ARGUMENT = -1
        const val SORT_HOT = "hot"
        const val SORT_LATEST = "latest"
        const val SORT_RECOMMEND = "recommend"
        private const val SPECIAL_TYPE_LIKED = 5
        const val LIKE_TTL_MS = 10 * 60_000L
        const val SEARCH_TTL_MS = 5 * 60_000L
        const val PLAYLIST_TTL_MS = 30 * 60_000L
        const val DETAIL_TTL_MS = 6 * 60 * 60_000L
        const val HOME_TTL_MS = 15 * 60_000L
        const val RECOMMEND_TTL_MS = 30 * 60_000L
        const val RECENT_TTL_MS = 5 * 60_000L
        const val PLAYBACK_URL_TTL_MS = 10 * 60_000L
    }
}

/**
 * Application-wide singleton. Wires T02's [NeteaseHttpClient] (Cookie/real-IP from
 * [NeteasePreferencesStore]) to the cache and repository. UI/playback call [get] with a Context.
 */
object NeteaseRepositoryProvider {
    @Volatile
    private var instance: NeteaseRepository? = null

    fun get(context: Context): NeteaseRepository {
        instance?.let { return it }
        synchronized(this) {
            instance?.let { return it }
            val appContext = context.applicationContext
            val store = NeteasePreferencesStore(appContext)
            val sessionProvider = NeteaseSessionProvider { store.currentSnapshot() }
            lateinit var client: NeteaseHttpClient
            val transport = NeteaseHttpTransport { path, body ->
                val response = client.post(path, body)
                NeteaseTransportResponse(response.code, response.body)
            }
            client = NeteaseHttpClient(
                cookieProvider = { sessionProvider.current().cookies },
                realIpProvider = {
                    val snapshot = sessionProvider.current()
                    NeteaseRealIp.resolve(snapshot.useRealIp, snapshot.customRealIp)
                },
                xeapiKeyManager = XeapiKeyManager.create(appContext),
            )
            val cache = NeteaseCache(appContext)
            val repository = NeteaseRepository(
                transport = transport,
                cache = cache,
                sessionProvider = sessionProvider,
                artworkStore = cache.artworkCache,
            )
            instance = repository
            return repository
        }
    }

    /** Test seam: replace the singleton with a repository backed by a fake transport/cache. */
    fun installForTests(repository: NeteaseRepository) {
        instance = repository
    }

    fun resetForTests() {
        instance = null
    }
}
