package com.smartisan.music.data.netease.model

import org.json.JSONObject

/**
 * 网易云音乐领域模型。字段与类型按 APK 类 `Lnb3`…`Lzf3` / `Lrb3` / `Lnc3` / `Lb71` / `Lz61`
 * 的构造器、字段 descriptor 与 toString 恢复（见 .harness/runs/T03/model_dump）。
 */
enum class NeteaseAudioQuality(val preferenceValue: String) {
    Standard("standard"),
    Higher("higher"),
    ExHigh("exhigh"),
    Lossless("lossless"),
    HiRes("hires"),
    JyEffect("jyeffect"),
    Sky("sky"),
    JyMaster("jymaster");

    /** APK 中 `Lrb3.c` 即请求接口使用的音质字符串。 */
    val apiValue: String get() = preferenceValue

    companion object {
        fun fromPreference(value: String?): NeteaseAudioQuality {
            val normalized = value?.trim()?.lowercase()
            return entries.firstOrNull { it.preferenceValue == normalized } ?: ExHigh
        }
    }
}

data class NeteaseAlbumBrief(
    val id: Long = 0L,
    val name: String = "",
    val picUrl: String = "",
    val artistName: String = "",
    val publishTime: Long = 0L,
    val size: Int = 0,
)

data class NeteaseArtistBrief(
    val id: Long = 0L,
    val name: String = "",
    val picUrl: String = "",
)

data class NeteaseTrack(
    val id: Long = 0L,
    val name: String = "",
    val artists: List<NeteaseArtistBrief> = emptyList(),
    val album: NeteaseAlbumBrief = NeteaseAlbumBrief(),
    val durationMs: Long = 0L,
    val fee: Int = 0,
    val maxBrLevel: String = "",
    val publishTime: Long = 0L,
    val recommendReason: String = "",
) {
    /** APK `Lxf3.a()`：艺人名以 " / " 拼接。 */
    val artistName: String get() = artists.joinToString(" / ") { it.name }
}

data class NeteasePlaylistSummary(
    val id: Long = 0L,
    val name: String = "",
    val coverUrl: String = "",
    val playCount: Long = 0L,
    val trackCount: Int = 0,
    val creatorId: Long = 0L,
    val creatorName: String = "",
    val description: String = "",
    val subscribed: Boolean = false,
    val specialType: Int = 0,
    val updateFrequency: String = "",
    val previewTracks: List<NeteaseTrack> = emptyList(),
)

data class NeteasePlaylistDetail(
    val summary: NeteasePlaylistSummary = NeteasePlaylistSummary(),
    val tracks: List<NeteaseTrack> = emptyList(),
    val trackIds: List<Long> = emptyList(),
)

data class NeteaseAlbumDetail(
    val album: NeteaseAlbumBrief = NeteaseAlbumBrief(),
    val description: String = "",
    val tracks: List<NeteaseTrack> = emptyList(),
)

data class NeteaseArtistDetail(
    val id: Long = 0L,
    val name: String = "",
    val coverUrl: String = "",
    val avatarUrl: String = "",
    val briefDesc: String = "",
    val alias: List<String> = emptyList(),
    val musicSize: Int = 0,
    val albumSize: Int = 0,
    val fansCount: Long = 0L,
    val followed: Boolean = false,
    val topSongs: List<NeteaseTrack> = emptyList(),
    val albums: List<NeteaseAlbumBrief> = emptyList(),
)

data class NeteaseBanner(
    val bannerId: String = "",
    val picUrl: String = "",
    val typeTitle: String = "",
    val targetId: Long = 0L,
    val targetType: Int = 0,
    val url: String = "",
)

data class NeteaseHotSearchItem(
    val searchWord: String = "",
    val score: Int = 0,
    val content: String = "",
    val iconUrl: String = "",
)

data class NeteaseComment(
    val commentId: Long = 0L,
    val userId: Long = 0L,
    val nickname: String = "",
    val avatarUrl: String = "",
    val content: String = "",
    val timeMs: Long = 0L,
    val timeStr: String = "",
    val likedCount: Int = 0,
    val liked: Boolean = false,
    val replyCount: Int = 0,
    val parentCommentId: Long = 0L,
    val beRepliedNickname: String = "",
    val beRepliedContent: String = "",
)

data class NeteaseCommentPage(
    val totalCount: Int = 0,
    val hotComments: List<NeteaseComment> = emptyList(),
    val comments: List<NeteaseComment> = emptyList(),
    val hasMore: Boolean = false,
    val cursor: String = "",
)

data class NeteaseFloorCommentPage(
    val parentComment: NeteaseComment = NeteaseComment(),
    val comments: List<NeteaseComment> = emptyList(),
    val totalCount: Int = 0,
    val hasMore: Boolean = false,
)

data class NeteaseCreatorRole(
    val roleName: String = "",
    val artistNames: List<String> = emptyList(),
)

data class NeteaseMusicMemory(
    val firstListenDate: String = "",
    val season: String = "",
    val period: String = "",
    val playCount: Int = 0,
    val playCountText: String = "",
)

data class NeteaseSongWiki(
    val songId: Long = 0L,
    val style: String = "",
    val albumName: String = "",
    val language: String = "",
    val publishDate: String = "",
    val bpm: String = "",
    val entertainment: String = "",
    val awards: List<String> = emptyList(),
    val awardTotal: Int = 0,
    val creatorsSummary: String = "",
    val creatorRoles: List<NeteaseCreatorRole> = emptyList(),
    val musicMemory: NeteaseMusicMemory? = null,
)

data class NeteasePlaybackUrlInfo(
    val songId: Long = 0L,
    val url: String = "",
    val level: String = "",
    val bitrate: Long = 0L,
    val isFreeTrial: Boolean = false,
    val fetchedAtElapsedMs: Long = 0L,
)

data class NeteaseHomeFeed(
    val banners: List<NeteaseBanner> = emptyList(),
    val likedPlaylist: NeteasePlaylistSummary? = null,
    val recentCoverUrl: String = "",
    val dailySongs: List<NeteaseTrack> = emptyList(),
    val recommendedPlaylists: List<NeteasePlaylistSummary> = emptyList(),
    val toplists: List<NeteasePlaylistSummary> = emptyList(),
    val newAlbums: List<NeteaseAlbumBrief> = emptyList(),
    val hotArtists: List<NeteaseArtistBrief> = emptyList(),
)

data class NeteaseSearchResults(
    val songs: List<NeteaseTrack> = emptyList(),
    val songCount: Int = 0,
    val playlists: List<NeteasePlaylistSummary> = emptyList(),
    val playlistCount: Int = 0,
    val albums: List<NeteaseAlbumBrief> = emptyList(),
    val albumCount: Int = 0,
    val artists: List<NeteaseArtistBrief> = emptyList(),
    val artistCount: Int = 0,
)

data class NeteaseUserProfile(
    val userId: Long = 0L,
    val nickname: String = "",
    val avatarUrl: String = "",
    val backgroundUrl: String = "",
    val signature: String = "",
    val vipType: Int = 0,
)

data class NeteaseUserLibrary(
    val profile: NeteaseUserProfile = NeteaseUserProfile(),
    val createdPlaylists: List<NeteasePlaylistSummary> = emptyList(),
    val subscribedPlaylists: List<NeteasePlaylistSummary> = emptyList(),
    val savedAlbums: List<NeteaseAlbumBrief> = emptyList(),
    val followedArtists: List<NeteaseArtistBrief> = emptyList(),
    val cloudTracks: List<NeteaseTrack> = emptyList(),
    val recentTracks: List<NeteaseTrack> = emptyList(),
)

data class NeteaseToplistTrackPreview(
    val title: String = "",
    val artist: String = "",
)

data class NeteasePreferencesSnapshot(
    val cookies: String = "",
    val profile: NeteaseUserProfile? = null,
    val audioQuality: NeteaseAudioQuality = NeteaseAudioQuality.ExHigh,
    val useRealIp: Boolean = true,
    val customRealIp: String = "",
    val localSongMatches: Map<String, Long> = emptyMap(),
) {
    val isLoggedIn: Boolean
        get() = cookies.isNotEmpty() && profile != null && profile.userId > 0L
}

/** APK `Lfc3`（HTTP 头对象在共享网络层由 T02 的 `NeteaseResponse` 承载）。 */
data class NeteaseHttpResponse(
    val code: Int = 0,
    val json: JSONObject = JSONObject(),
    val headers: Map<String, List<String>> = emptyMap(),
)
