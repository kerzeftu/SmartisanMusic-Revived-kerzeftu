package com.smartisan.music.data.netease.model

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * JSON mapping recovered from the APK's `Lx9` (NeteaseParser) methods `i..r`, cross-checked
 * against the field names of the recovered model classes. All methods are total: missing or
 * malformed fields fall back to the model defaults instead of throwing.
 */
object NeteaseJsonParser {
    private const val PURE_MUSIC_MARKER = "纯音乐，请欣赏"
    private const val DEFAULT_NICKNAME = "云音乐用户"

    fun parseAlbum(json: JSONObject): NeteaseAlbumBrief {
        val artistsJson = json.optJSONArray("artists") ?: json.optJSONArray("ar")
        val artistNames = artistsJson?.let { array ->
            buildList {
                for (i in 0 until array.length()) {
                    val artist = array.optJSONObject(i) ?: continue
                    artist.optString("name").takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        } ?: artistNameFromSingle(json.opt("artist"))
        val cover = firstNonBlank(
            json.optString("picUrl"),
            json.optString("blurPicUrl"),
            json.optString("coverImgUrl"),
            json.optString("img1v1Url"),
        )
        return NeteaseAlbumBrief(
            id = json.optLong("id", 0L),
            name = json.optString("name", ""),
            picUrl = cover,
            artistName = artistNames.joinToString(" / "),
            publishTime = json.optLong("publishTime", 0L),
            size = json.optInt("size", 0),
        )
    }

    fun parseArtist(json: JSONObject): NeteaseArtistBrief {
        val cover = firstNonBlank(
            json.optString("picUrl"),
            json.optString("img1v1Url"),
            json.optString("avatar"),
            json.optString("cover"),
        )
        return NeteaseArtistBrief(
            id = json.optLong("id", 0L),
            name = json.optString("name", ""),
            picUrl = cover,
        )
    }

    /**
     * APK `Lx9.p(JSONObject, JSONObject)`: search/detail song object plus its privilege object.
     * `Lx9.q(JSONArray, JSONArray)` iterates a song array and pairs each element with the
     * matching privilege (some payloads wrap the song as `{id, simpleSong}`).
     */
    fun parseTrack(json: JSONObject, privilege: JSONObject = JSONObject()): NeteaseTrack {
        val song = json.optJSONObject("simpleSong") ?: json.optJSONObject("song") ?: json
        val effectivePrivilege = privilege.takeIf { it.length() > 0 }
            ?: song.optJSONObject("privilege")
            ?: json.optJSONObject("privilege")
            ?: JSONObject()
        val artistsJson = song.optJSONArray("ar") ?: song.optJSONArray("artists")
        val artists = if (artistsJson != null) {
            buildList {
                for (i in 0 until artistsJson.length()) {
                    artistsJson.optJSONObject(i)?.let { add(parseArtist(it)) }
                }
            }
        } else {
            singleArtist(song.opt("artist"))
        }
        val albumJson = song.optJSONObject("al") ?: song.optJSONObject("album")
        val album = albumJson?.let(::parseAlbum) ?: NeteaseAlbumBrief()
        val id = firstPositive(song.optLong("id", 0L), song.optLong("songId", 0L), json.optLong("id", 0L))
        val name = firstNonBlank(song.optString("name"), song.optString("songName"))
        val duration = firstPositiveLong(song.optLong("dt", 0L), song.optLong("duration", 0L))
        val maxBrLevel = firstNonBlank(
            effectivePrivilege.optString("maxBrLevel"),
            effectivePrivilege.optString("playMaxBrLevel"),
            song.optString("maxBrLevel"),
        )
        val reason = firstNonBlank(
            effectivePrivilege.optString("reason"),
            effectivePrivilege.optString("alg"),
            song.optString("reason"),
        )
        val publishTime = firstPositiveLong(
            song.optLong("publishTime", 0L),
            album.publishTime,
        )
        return NeteaseTrack(
            id = id,
            name = name,
            artists = artists,
            album = album,
            durationMs = duration,
            fee = if (song.has("fee")) song.optInt("fee", 0) else effectivePrivilege.optInt("fee", 0),
            maxBrLevel = maxBrLevel,
            publishTime = publishTime,
            recommendReason = reason,
        )
    }

    fun parseTracks(songs: JSONArray?, privileges: JSONArray? = null): List<NeteaseTrack> {
        if (songs == null) return emptyList()
        val byId = HashMap<Long, JSONObject>()
        if (privileges != null) {
            for (i in 0 until privileges.length()) {
                val privilege = privileges.optJSONObject(i) ?: continue
                val id = privilege.optLong("id", 0L)
                if (id > 0L) byId[id] = privilege
            }
        }
        return buildList {
            for (i in 0 until songs.length()) {
                val item = songs.optJSONObject(i) ?: continue
                val song = item.optJSONObject("simpleSong") ?: item.optJSONObject("song") ?: item
                val id = firstPositive(song.optLong("id", 0L), song.optLong("songId", 0L), item.optLong("id", 0L))
                val privilege = byId[id]
                    ?: privileges?.optJSONObject(i)
                    ?: song.optJSONObject("privilege")
                    ?: JSONObject()
                add(parseTrack(item, privilege))
            }
        }
    }

    fun parsePlaylistSummary(json: JSONObject): NeteasePlaylistSummary {
        val creator = json.optJSONObject("creator")
        val previewSource = json.optJSONArray("tracks")
        val preview = if (previewSource != null) {
            parseTracks(previewSource, null).take(3)
        } else {
            emptyList()
        }
        val cover = firstNonBlank(json.optString("coverImgUrl"), json.optString("picUrl"), json.optString("cover"))
        val playCount = when {
            json.has("playCount") -> json.optLong("playCount", 0L)
            else -> json.optLong("playcount", 0L)
        }
        val creatorId = firstPositive(
            json.optLong("userId", 0L),
            creator?.optLong("userId", 0L) ?: 0L,
            creator?.optLong("id", 0L) ?: 0L,
        )
        val creatorName = firstNonBlank(json.optString("nickname"), creator?.optString("nickname") ?: "")
        return NeteasePlaylistSummary(
            id = json.optLong("id", 0L),
            name = json.optString("name", ""),
            coverUrl = cover,
            playCount = playCount,
            trackCount = json.optInt("trackCount", 0),
            creatorId = creatorId,
            creatorName = creatorName,
            description = json.optString("description", ""),
            subscribed = json.optBoolean("subscribed", false),
            specialType = json.optInt("specialType", 0),
            updateFrequency = json.optString("updateFrequency", ""),
            previewTracks = preview,
        )
    }

    fun parsePlaylistDetail(root: JSONObject): NeteasePlaylistDetail {
        val playlist = root.optJSONObject("playlist") ?: root
        val privileges = root.optJSONArray("privileges") ?: playlist.optJSONArray("privileges")
        val tracks = parseTracks(playlist.optJSONArray("tracks"), privileges)
        val trackIds = buildList {
            val ids = playlist.optJSONArray("trackIds") ?: JSONArray()
            for (i in 0 until ids.length()) {
                val item = ids.optJSONObject(i) ?: continue
                val id = item.optLong("id", 0L)
                if (id > 0L) add(id)
            }
        }
        return NeteasePlaylistDetail(
            summary = parsePlaylistSummary(playlist),
            tracks = tracks,
            trackIds = trackIds,
        )
    }

    fun parseAlbumDetail(root: JSONObject): NeteaseAlbumDetail {
        val album = root.optJSONObject("album") ?: root
        val privileges = root.optJSONArray("privileges")
        val songs = root.optJSONArray("songs") ?: album.optJSONArray("songs")
        return NeteaseAlbumDetail(
            album = parseAlbum(album),
            description = firstNonBlank(album.optString("description"), root.optString("description")),
            tracks = parseTracks(songs, privileges),
        )
    }

    fun parseArtistDetail(root: JSONObject): NeteaseArtistDetail {
        val data = root.optJSONObject("data") ?: root
        val artist = data.optJSONObject("artist") ?: data.optJSONObject("info") ?: data
        val alias = artist.optJSONArray("alias")?.let { array ->
            buildList {
                for (i in 0 until array.length()) {
                    array.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        } ?: emptyList()
        val hotSongs = firstArray(root.optJSONArray("songs"), root.optJSONArray("hotSongs"), data.optJSONArray("hotSongs"), data.optJSONArray("songs"))
        val albumsArray = firstArray(root.optJSONArray("hotAlbums"), data.optJSONArray("hotAlbums"), artist.optJSONArray("hotAlbums"))
        val albums = buildList {
            if (albumsArray != null) {
                for (i in 0 until albumsArray.length()) {
                    albumsArray.optJSONObject(i)?.let { add(parseAlbum(it)) }
                }
            }
        }
        val fans = firstPositiveLong(
            artist.optLong("fansCount", 0L),
            artist.optLong("fansCnt", 0L),
            data.optLong("fansCount", 0L),
            data.optLong("fans", 0L),
            root.optLong("fans", 0L),
        )
        return NeteaseArtistDetail(
            id = firstPositive(artist.optLong("id", 0L), data.optLong("id", 0L)),
            name = firstNonBlank(artist.optString("name"), data.optString("name")),
            coverUrl = firstNonBlank(artist.optString("cover"), artist.optString("picUrl"), artist.optString("img1v1Url")),
            avatarUrl = firstNonBlank(artist.optString("avatar"), artist.optString("img1v1Url"), artist.optString("picUrl")),
            briefDesc = firstNonBlank(artist.optString("briefDesc"), data.optString("briefDesc")),
            alias = alias,
            musicSize = artist.optInt("musicSize", 0),
            albumSize = artist.optInt("albumSize", 0),
            fansCount = fans,
            followed = artist.optBoolean("followed", false) || artist.optBoolean("isFollow", false) || data.optBoolean("isFollow", false),
            topSongs = parseTracks(hotSongs, root.optJSONArray("privileges") ?: data.optJSONArray("privileges")),
            albums = albums,
        )
    }

    fun parseSearchResults(root: JSONObject): NeteaseSearchResults {
        val result = root.optJSONObject("result") ?: root
        val songSection = result.optJSONObject("song")
        val playlistSection = result.optJSONObject("playlist")
        val albumSection = result.optJSONObject("album")
        val artistSection = result.optJSONObject("artist")
        val songsArray = result.optJSONArray("songs") ?: songSection?.optJSONArray("songs")
        val privileges = result.optJSONArray("privileges") ?: songSection?.optJSONArray("privileges")
        val playlistsArray = result.optJSONArray("playlists") ?: playlistSection?.optJSONArray("playlists")
        val albumsArray = result.optJSONArray("albums") ?: albumSection?.optJSONArray("albums")
        val artistsArray = result.optJSONArray("artists") ?: artistSection?.optJSONArray("artists")
        return NeteaseSearchResults(
            songs = parseTracks(songsArray, privileges),
            songCount = firstInt(
                result.optInt("songCount", 0),
                songSection?.optInt("songCount", 0) ?: 0,
            ),
            playlists = parsePlaylistArray(playlistsArray),
            playlistCount = firstInt(
                result.optInt("playlistCount", 0),
                playlistSection?.optInt("playlistCount", 0) ?: 0,
            ),
            albums = parseAlbumArray(albumsArray),
            albumCount = firstInt(
                result.optInt("albumCount", 0),
                albumSection?.optInt("albumCount", 0) ?: 0,
            ),
            artists = parseArtistArray(artistsArray),
            artistCount = firstInt(
                result.optInt("artistCount", 0),
                artistSection?.optInt("artistCount", 0) ?: 0,
            ),
        )
    }

    fun parsePlaylistArray(array: JSONArray?): List<NeteasePlaylistSummary> = buildList {
        if (array != null) {
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { add(parsePlaylistSummary(it)) }
            }
        }
    }

    fun parseAlbumArray(array: JSONArray?): List<NeteaseAlbumBrief> = buildList {
        if (array != null) {
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { add(parseAlbum(it)) }
            }
        }
    }

    fun parseArtistArray(array: JSONArray?): List<NeteaseArtistBrief> = buildList {
        if (array != null) {
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { add(parseArtist(it)) }
            }
        }
    }

    fun parseTrackArray(array: JSONArray?): List<NeteaseTrack> = parseTracks(array, null)

    fun parseBanners(root: JSONObject): List<NeteaseBanner> {
        val array = root.optJSONArray("banners") ?: return emptyList()
        return buildList {
            val banners = array
            for (i in 0 until banners.length()) {
                val item = banners.optJSONObject(i) ?: continue
                val pic = firstNonBlank(item.optString("pic"), item.optString("picUrl"), item.optString("imageUrl"))
                add(
                    NeteaseBanner(
                        bannerId = item.optString("bannerId", item.optString("id", "")),
                        picUrl = pic,
                        typeTitle = item.optString("typeTitle", ""),
                        targetId = item.optLong("targetId", 0L),
                        targetType = item.optInt("targetType", 0),
                        url = item.optString("url", ""),
                    ),
                )
            }
        }
    }

    fun parseHotSearch(root: JSONObject): List<NeteaseHotSearchItem> {
        val array = root.optJSONArray("data") ?: root.optJSONArray("result") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(
                    NeteaseHotSearchItem(
                        searchWord = item.optString("searchWord", ""),
                        score = item.optInt("score", 0),
                        content = item.optString("content", ""),
                        iconUrl = item.optString("iconUrl", ""),
                    ),
                )
            }
        }
    }

    fun parseUserProfile(root: JSONObject): NeteaseUserProfile {
        val profile = root.optJSONObject("profile") ?: root
        val nickname = firstNonBlank(profile.optString("nickname"), profile.optString("userName"), DEFAULT_NICKNAME)
        val userId = firstPositive(profile.optLong("userId", 0L), profile.optLong("id", 0L))
        return NeteaseUserProfile(
            userId = userId,
            nickname = nickname,
            avatarUrl = profile.optString("avatarUrl", ""),
            backgroundUrl = profile.optString("backgroundUrl", ""),
            signature = profile.optString("signature", ""),
            vipType = profile.optInt("vipType", 0),
        )
    }

    /**
     * APK `Lx9.k(JSONObject)`: one comment object. The APK reads `commentId` first and treats
     * non-positive ids as invalid, then flattens the first `beReplied` entry and falls back to
     * `showFloorComment.replyCount` when the top-level `replyCount` is absent/zero.
     */
    fun parseComment(json: JSONObject?): NeteaseComment? {
        val obj = json ?: return null
        val commentId = obj.optLong("commentId", 0L)
        if (commentId <= 0L) return null
        val user = obj.optJSONObject("user")
        val nickname = firstNonBlank(user?.optString("nickname").orEmpty(), DEFAULT_NICKNAME)
        val timeMs = obj.optLong("time", 0L)
        val rawTimeStr = obj.optString("timeStr", "")
        val timeStr = if (rawTimeStr.isNotBlank()) rawTimeStr else if (timeMs > 0L) formatDate(timeMs) else ""
        val replied = obj.optJSONArray("beReplied")?.optJSONObject(0)
        val replyCount = obj.optInt("replyCount", 0).takeIf { it > 0 }
            ?: obj.optJSONObject("showFloorComment")?.optInt("replyCount", 0)
            ?: 0
        return NeteaseComment(
            commentId = commentId,
            userId = user?.optLong("userId", 0L) ?: 0L,
            nickname = nickname,
            avatarUrl = user?.optString("avatarUrl", "").orEmpty(),
            content = obj.optString("content", ""),
            timeMs = timeMs,
            timeStr = timeStr,
            likedCount = obj.optInt("likedCount", 0),
            liked = obj.optBoolean("liked", false),
            replyCount = replyCount,
            parentCommentId = obj.optLong("parentCommentId", 0L),
            beRepliedNickname = replied?.optJSONObject("user")?.optString("nickname", "").orEmpty(),
            beRepliedContent = replied?.optString("content", "").orEmpty(),
        )
    }

    /** APK `Lx9.l(JSONArray)`: maps every valid comment object, dropping null entries. */
    fun parseComments(array: JSONArray?): List<NeteaseComment> {
        if (array == null) return emptyList()
        val result = ArrayList<NeteaseComment>(array.length())
        for (i in 0 until array.length()) {
            parseComment(array.optJSONObject(i))?.let(result::add)
        }
        return result
    }

    /** APK `Lx9.h(JSONArray)`: list of `uiElement.mainTitle.title` strings. */
    fun parseResourceTitles(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val result = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val title = item.optJSONObject("uiElement")
                ?.optJSONObject("mainTitle")
                ?.optString("title", "")
                .orEmpty()
            if (title.isNotBlank()) result += title
        }
        return result
    }

    /**
     * Comment page assembled from `/weapi/v2/resource/comments` (`Lee3`) plus the optional
     * page-1 `/eapi/v1/resource/comments/{threadId}` (`Lde3`) response, mirroring `Lsf3.l`.
     */
    fun parseCommentPage(root: JSONObject, eapiRoot: JSONObject? = null): NeteaseCommentPage {
        val data = root.optJSONObject("data")
        val comments = parseComments(data?.optJSONArray("comments") ?: eapiRoot?.optJSONArray("comments"))
        val hotComments = parseComments(eapiRoot?.optJSONArray("hotComments")).take(10)
        val total = data?.optInt("totalCount", 0)?.takeIf { it > 0 }
            ?: eapiRoot?.optInt("total", 0)?.takeIf { it > 0 }
            ?: comments.size
        val hasMore = if (data != null && data.has("hasMore")) {
            data.optBoolean("hasMore", false)
        } else {
            eapiRoot?.optBoolean("more", false) ?: false
        }
        val cursor = data?.optString("cursor", "").orEmpty().ifBlank { "0" }
        return NeteaseCommentPage(
            totalCount = total,
            hotComments = hotComments,
            comments = comments,
            hasMore = hasMore,
            cursor = cursor,
        )
    }

    /** APK `Lsf3.n`: `/weapi/resource/comment/floor/get` payload. */
    fun parseFloorCommentPage(root: JSONObject): NeteaseFloorCommentPage {
        val data = root.optJSONObject("data") ?: root
        val owner = parseComment(data.optJSONObject("ownerComment")) ?: NeteaseComment()
        val comments = parseComments(data.optJSONArray("comments"))
        val total = data.optInt("totalCount", 0).takeIf { it > 0 } ?: comments.size
        val hasMore = if (data.has("hasMore")) {
            data.optBoolean("hasMore", false)
        } else {
            data.optBoolean("more", false)
        }
        return NeteaseFloorCommentPage(
            parentComment = owner,
            comments = comments,
            totalCount = total,
            hasMore = hasMore,
        )
    }

    /**
     * APK `Lwe3` (song wiki): merges `/eapi/v3/song/detail` (album + publish date),
     * `/weapi/song/play/about/block/page` (style/language/bpm/entertainment/awards/memory)
     * and `/weapi/song/creators` (creator roles).
     */
    fun parseSongWiki(
        songId: Long,
        detailRoot: JSONObject,
        blockRoot: JSONObject,
        creatorsRoot: JSONObject,
    ): NeteaseSongWiki {
        val song = detailRoot.optJSONArray("songs")?.optJSONObject(0)
        val albumName = song?.optJSONObject("al")?.optString("name", "").orEmpty()
        val publishTime = song?.optLong("publishTime", 0L) ?: 0L
        val publishDate = if (publishTime > 0L) formatDate(publishTime) else ""

        var style = ""
        var language = ""
        var bpm = ""
        var entertainment = ""
        val awards = ArrayList<String>()
        var awardTotal = 0
        var memory: NeteaseMusicMemory? = null

        val blocks = (blockRoot.optJSONObject("data") ?: blockRoot).optJSONArray("blocks")
        if (blocks != null) {
            for (i in 0 until blocks.length()) {
                val block = blocks.optJSONObject(i) ?: continue
                when (block.optString("code", "")) {
                    BLOCK_SONG_BASIC -> {
                        val creatives = block.optJSONArray("creatives") ?: continue
                        for (c in 0 until creatives.length()) {
                            val creative = creatives.optJSONObject(c) ?: continue
                            val type = creative.optString("creativeType", "")
                            when (type) {
                                "entertainment" -> entertainment =
                                    parseResourceTitles(creative.optJSONArray("resources")).joinToString(" / ")
                                "songAward" -> {
                                    parseResourceTitles(creative.optJSONArray("resources")).forEach {
                                        if (it.isNotBlank()) awards += it
                                    }
                                    awardTotal = creativeButtonText(creative).filter { it.isDigit() }
                                        .toIntOrNull() ?: 0
                                }
                                "bpm" -> bpm = creativeButtonText(creative)
                                "language" -> language = creativeButtonText(creative)
                                "songTag" -> style =
                                    parseResourceTitles(creative.optJSONArray("resources")).joinToString(" / ")
                            }
                        }
                    }
                    BLOCK_MUSIC_MEMORY -> {
                        val creatives = block.optJSONArray("creatives") ?: continue
                        var firstDate = ""
                        var season = ""
                        var period = ""
                        var playCount = 0
                        var playText = ""
                        for (c in 0 until creatives.length()) {
                            val resources = creatives.optJSONObject(c)?.optJSONArray("resources") ?: continue
                            for (r in 0 until resources.length()) {
                                val resource = resources.optJSONObject(r) ?: continue
                                val ext = resource.optJSONObject("resourceExt") ?: continue
                                when (resource.optString("resourceType", "")) {
                                    "FIRST_LISTEN" -> {
                                        val dto = ext.optJSONObject("musicFirstListenDto") ?: continue
                                        firstDate = firstNonBlank(dto.optString("date", ""), firstDate)
                                        season = firstNonBlank(dto.optString("season", ""), season)
                                        period = firstNonBlank(dto.optString("period", ""), period)
                                    }
                                    "TOTAL_PLAY" -> {
                                        val dto = ext.optJSONObject("musicTotalPlayDto") ?: continue
                                        playCount = dto.optInt("playCount", 0).coerceAtLeast(0)
                                        playText = firstNonBlank(
                                            dto.optString("playCountText", ""),
                                            dto.optString("text", ""),
                                            playText,
                                        )
                                    }
                                }
                            }
                        }
                        if (firstDate.isNotBlank() || season.isNotBlank() || period.isNotBlank() ||
                            playCount > 0 || playText.isNotBlank()
                        ) {
                            memory = NeteaseMusicMemory(
                                firstListenDate = firstDate,
                                season = season,
                                period = period,
                                playCount = playCount,
                                playCountText = playText,
                            )
                        }
                    }
                }
            }
        }

        val creatorsData = creatorsRoot.optJSONObject("data") ?: creatorsRoot
        val roleArray = creatorsData.optJSONArray("songCreatorsRoleVos")
        val roles = ArrayList<NeteaseCreatorRole>()
        if (roleArray != null) {
            for (i in 0 until roleArray.length()) {
                val role = roleArray.optJSONObject(i) ?: continue
                val roleName = role.optString("roleName", "")
                val metas = role.optJSONArray("creatorMetaVOS")
                val names = ArrayList<String>()
                if (metas != null) {
                    for (m in 0 until metas.length()) {
                        val name = metas.optJSONObject(m)?.optString("artistName", "").orEmpty()
                        if (name.isNotBlank()) names += name
                    }
                }
                if (roleName.isNotBlank() && names.isNotEmpty()) {
                    roles += NeteaseCreatorRole(roleName = roleName, artistNames = names)
                }
            }
        }
        val creatorsSummary = roles.flatMap { it.artistNames }.distinct().joinToString(" / ")

        return NeteaseSongWiki(
            songId = songId,
            style = style,
            albumName = albumName,
            language = language,
            publishDate = publishDate,
            bpm = bpm,
            entertainment = entertainment,
            awards = awards,
            awardTotal = awardTotal,
            creatorsSummary = creatorsSummary,
            creatorRoles = roles,
            musicMemory = memory,
        )
    }

    /** APK `Lx9.m(JSONObject)` parsing of `/eapi/song/lyric/v1`. */
    fun parseLyrics(songId: Long, root: JSONObject, fetchedAtMs: Long): NeteaseLyrics {
        val lrc = root.optJSONObject("lrc")
        val raw = lrc?.optString("lyric", "")?.takeIf { it.isNotBlank() }
            ?: root.optString("lyric", "")
        val translated = firstNonBlank(
            root.optJSONObject("tlyric")?.optString("lyric", "") ?: "",
            root.optJSONObject("ytlrc")?.optString("lyric", "") ?: "",
        ).takeIf { it.isNotBlank() }
        val romanized = firstNonBlank(
            root.optJSONObject("romalrc")?.optString("lyric", "") ?: "",
            root.optJSONObject("ytlrc")?.optString("lyric", "") ?: "",
        ).takeIf { it.isNotBlank() }
        val isPureMusic = root.optBoolean("nolyric", false) ||
            root.optBoolean("pureMusic", false) ||
            raw.contains(PURE_MUSIC_MARKER)
        val embedded = parseEmbeddedLyrics(raw, translated)
        return NeteaseLyrics(
            songId = songId,
            rawLyric = raw,
            translatedLyric = translated,
            romanizedLyric = romanized,
            isPureMusic = isPureMusic,
            fetchedAtMs = fetchedAtMs,
            embeddedLyrics = embedded,
        )
    }

    /** Minimal LRC parser producing the APK's `EmbeddedLyrics` shape: text, timestamp, translation. */
    fun parseEmbeddedLyrics(raw: String, translated: String? = null): NeteaseEmbeddedLyrics {
        if (raw.isBlank()) return NeteaseEmbeddedLyrics()
        val translations = LinkedHashMap<Long, String>()
        if (!translated.isNullOrBlank()) {
            for (line in translated.lineSequence()) {
                val parsed = splitLrcLine(line) ?: continue
                for (timestamp in parsed.second) translations[timestamp] = parsed.first
            }
        }
        val lines = ArrayList<NeteaseEmbeddedLyricsLine>()
        var timeSynced = false
        for (line in raw.lineSequence()) {
            val parsed = splitLrcLine(line)
            if (parsed == null) {
                val text = line.trim()
                if (text.isNotEmpty()) {
                    lines += NeteaseEmbeddedLyricsLine(text = text)
                }
                continue
            }
            val (text, timestamps) = parsed
            if (timestamps.isEmpty()) continue
            timeSynced = true
            for (timestamp in timestamps) {
                lines += NeteaseEmbeddedLyricsLine(
                    text = text,
                    timestampMs = timestamp,
                    translation = translations[timestamp],
                )
            }
        }
        return NeteaseEmbeddedLyrics(lines = lines, isTimeSynced = timeSynced)
    }

    /** Returns (text, timestamps) for a timestamped LRC line, or null when it has no timestamp tag. */
    private fun splitLrcLine(line: String): Pair<String, List<Long>>? {
        val timestamps = ArrayList<Long>()
        var index = 0
        var cursor = 0
        val regex = Regex("^\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
        while (true) {
            val match = regex.find(line.substring(cursor)) ?: break
            if (match.range.first != 0) break
            val minutes = match.groupValues[1].toLongOrNull() ?: 0L
            val seconds = match.groupValues[2].toLongOrNull() ?: 0L
            val fraction = match.groupValues[3]
            val millis = when (fraction.length) {
                0 -> 0L
                1 -> (fraction.toLongOrNull() ?: 0L) * 100L
                2 -> (fraction.toLongOrNull() ?: 0L) * 10L
                else -> fraction.take(3).toLongOrNull() ?: 0L
            }
            timestamps += (minutes * 60L + seconds) * 1000L + millis
            cursor += match.value.length
            index++
        }
        if (timestamps.isEmpty()) return null
        return line.substring(cursor).trim() to timestamps
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key, "").takeIf { it.isNotEmpty() } else null

    private fun formatDate(timeMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(timeMs))

    private fun creativeButtonText(creative: JSONObject): String =
        creative.optJSONObject("uiElement")
            ?.optJSONArray("buttons")
            ?.optJSONObject(0)
            ?.optString("text", "")
            .orEmpty()

    private fun firstArray(vararg arrays: JSONArray?): JSONArray? = arrays.firstOrNull { it != null }

    private fun firstNonBlank(vararg values: String): String = values.firstOrNull { it.isNotBlank() } ?: ""

    private fun firstPositive(vararg values: Long): Long = values.firstOrNull { it > 0L } ?: 0L

    private fun firstPositiveLong(vararg values: Long): Long = values.firstOrNull { it > 0L } ?: 0L

    private fun firstInt(vararg values: Int): Int = values.firstOrNull { it > 0 } ?: 0

    private fun artistNameFromSingle(value: Any?): List<String> = when (value) {
        is JSONObject -> listOfNotNull(value.optString("name").takeIf { it.isNotBlank() })
        is JSONArray -> buildList {
            for (i in 0 until value.length()) {
                value.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
            }
        }
        is String -> listOfNotNull(value.takeIf { it.isNotBlank() })
        else -> emptyList()
    }

    private fun singleArtist(value: Any?): List<NeteaseArtistBrief> = when (value) {
        is JSONObject -> listOf(parseArtist(value))
        is JSONArray -> buildList {
            for (i in 0 until value.length()) {
                value.optJSONObject(i)?.let { add(parseArtist(it)) }
            }
        }
        is String -> if (value.isNotBlank()) listOf(NeteaseArtistBrief(name = value)) else emptyList()
        else -> emptyList()
    }

    @Suppress("unused")
    private fun qualityBadge(maxBrLevel: String, fee: Int): String? {
        val normalized = maxBrLevel.lowercase(Locale.ROOT)
        return when {
            normalized in FLAC_BADGE_LEVELS -> "flac"
            fee == 1 -> "vip"
            else -> null
        }
    }

    /** APK `xf3.j`: the lowercase `maxBrLevel` values that show the FLAC quality badge. */
    val FLAC_BADGE_LEVELS: Set<String> = setOf("lossless", "hires", "jyeffect", "sky", "jymaster")

    private const val BLOCK_SONG_BASIC = "SONG_PLAY_ABOUT_SONG_BASIC"
    private const val BLOCK_MUSIC_MEMORY = "SONG_PLAY_ABOUT_MUSIC_MEMORY"
}
