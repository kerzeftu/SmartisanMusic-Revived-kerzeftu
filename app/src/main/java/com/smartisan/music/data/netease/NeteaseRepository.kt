package com.smartisan.music.data.netease

import android.content.Context
import com.smartisan.music.data.netease.cache.NeteaseCache
import com.smartisan.music.data.netease.cache.NeteaseCacheStore
import com.smartisan.music.data.netease.model.NeteaseAlbumBrief
import com.smartisan.music.data.netease.model.NeteaseAlbumDetail
import com.smartisan.music.data.netease.model.NeteaseArtistBrief
import com.smartisan.music.data.netease.model.NeteaseArtistDetail
import com.smartisan.music.data.netease.model.NeteaseAudioQuality
import com.smartisan.music.data.netease.model.NeteaseBanner
import com.smartisan.music.data.netease.model.NeteaseHomeFeed
import com.smartisan.music.data.netease.model.NeteaseHotSearchItem
import com.smartisan.music.data.netease.model.NeteaseJsonParser
import com.smartisan.music.data.netease.model.NeteaseLyrics
import com.smartisan.music.data.netease.model.NeteasePlaybackUrlInfo
import com.smartisan.music.data.netease.model.NeteasePlaylistDetail
import com.smartisan.music.data.netease.model.NeteasePlaylistSummary
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseSearchResults
import com.smartisan.music.data.netease.model.NeteaseTrack
import com.smartisan.music.data.netease.model.NeteaseUserLibrary
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import com.smartisan.music.data.settings.NeteasePreferencesStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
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
                val week = root.optJSONArray("weekData") ?: root.optJSONArray("allData")
                NeteaseJsonParser.parseTrackArray(week)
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
                    if (snapshot.useRealIp) snapshot.customRealIp.takeIf { it.isNotBlank() } else null
                },
            )
            val repository = NeteaseRepository(
                transport = transport,
                cache = NeteaseCache(appContext),
                sessionProvider = sessionProvider,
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
