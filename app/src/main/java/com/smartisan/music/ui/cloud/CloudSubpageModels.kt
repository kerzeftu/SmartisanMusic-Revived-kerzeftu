package com.smartisan.music.ui.cloud

/**
 * UI-facing models for the CloudSubpage stack (discover, charts/artists, playlist square, FM, radio,
 * my music, cloud drive, likes, play rank, comments, song wiki and music memory).
 *
 * All values come from the data layer through [CloudSubpageUiSource]; nothing here is fabricated by the UI.
 */

enum class CloudBannerTarget {
    Playlist,
    Album,
    Artist,
}

data class CloudBanner(
    val id: String,
    val title: String,
    val coverUrl: String? = null,
    val target: CloudBannerTarget? = null,
    val targetId: String? = null,
)

data class CloudToplist(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val coverUrl: String? = null,
    val trackCount: Int? = null,
    val previewTracks: List<String> = emptyList(),
)

data class CloudDiscoverSnapshot(
    val banners: List<CloudBanner> = emptyList(),
    val dailyTracks: List<CloudTrack> = emptyList(),
    val recommendedPlaylists: List<CloudCollection> = emptyList(),
    val newAlbums: List<CloudCollection> = emptyList(),
    val toplists: List<CloudToplist> = emptyList(),
) {
    val isEmpty: Boolean
        get() =
            banners.isEmpty() &&
                dailyTracks.isEmpty() &&
                recommendedPlaylists.isEmpty() &&
                newAlbums.isEmpty() &&
                toplists.isEmpty()
}

data class CloudArtistSummary(
    val id: String,
    val name: String,
    val avatarUrl: String? = null,
)

data class CloudChartsArtistsSnapshot(
    val toplists: List<CloudToplist> = emptyList(),
    val artists: List<CloudArtistSummary> = emptyList(),
) {
    val isEmpty: Boolean
        get() = toplists.isEmpty() && artists.isEmpty()
}

data class CloudArtistDetail(
    val id: String,
    val name: String,
    val alias: List<String> = emptyList(),
    val briefDescription: String? = null,
    val musicCount: Int? = null,
    val albumCount: Int? = null,
    val fansCount: String? = null,
    val topSongs: List<CloudTrack> = emptyList(),
    val albums: List<CloudCollection> = emptyList(),
)

data class CloudPlaylistSquareSnapshot(
    val category: String,
    val playlists: List<CloudCollection> = emptyList(),
)

data class CloudMyMusicSnapshot(
    val profile: CloudUserProfile? = null,
    val createdPlaylists: List<CloudCollection> = emptyList(),
    val subscribedPlaylists: List<CloudCollection> = emptyList(),
    val savedAlbums: List<CloudCollection> = emptyList(),
    val followedArtists: List<CloudArtistSummary> = emptyList(),
    val cloudTracks: List<CloudTrack> = emptyList(),
    val recentTracks: List<CloudTrack> = emptyList(),
    val likedPlaylist: CloudCollection? = null,
) {
    val isEmpty: Boolean
        get() =
            createdPlaylists.isEmpty() &&
                subscribedPlaylists.isEmpty() &&
                savedAlbums.isEmpty() &&
                followedArtists.isEmpty() &&
                cloudTracks.isEmpty() &&
                recentTracks.isEmpty()
}

enum class CloudCommentSort(val label: String) {
    Recommend("推荐"),
    Hot("最热"),
    Latest("最新"),
}

data class CloudComment(
    val id: String,
    val nickname: String,
    val content: String,
    val timeText: String = "",
    val likedCount: Int = 0,
    val liked: Boolean = false,
    val replyCount: Int = 0,
    val replyToNickname: String? = null,
    val replyToContent: String? = null,
) {
    val initial: String
        get() = nickname.trim().firstOrNull()?.toString() ?: "评"
}

data class CloudCommentsPage(
    val totalCount: Int = 0,
    val hotComments: List<CloudComment> = emptyList(),
    val comments: List<CloudComment> = emptyList(),
    val hasMore: Boolean = false,
    val cursor: String = "",
)

data class CloudCreatorRole(
    val roleName: String,
    val artistNames: List<String> = emptyList(),
)

data class CloudSongWiki(
    val songId: String,
    val style: String? = null,
    val albumName: String? = null,
    val language: String? = null,
    val publishDate: String? = null,
    val bpm: String? = null,
    val entertainment: String? = null,
    val awards: List<String> = emptyList(),
    val awardTotal: Int = 0,
    val creatorsSummary: String? = null,
    val creatorRoles: List<CloudCreatorRole> = emptyList(),
    val hasMusicMemory: Boolean = false,
) {
    val isEmpty: Boolean
        get() =
            style.isNullOrBlank() &&
                albumName.isNullOrBlank() &&
                language.isNullOrBlank() &&
                publishDate.isNullOrBlank() &&
                bpm.isNullOrBlank() &&
                entertainment.isNullOrBlank() &&
                awards.isEmpty() &&
                creatorsSummary.isNullOrBlank() &&
                creatorRoles.isEmpty()
}

data class CloudMusicMemory(
    val firstListenDate: String? = null,
    val season: String? = null,
    val period: String? = null,
    val playCount: Int? = null,
    val playCountText: String? = null,
) {
    val isEmpty: Boolean
        get() =
            firstListenDate.isNullOrBlank() &&
                season.isNullOrBlank() &&
                period.isNullOrBlank() &&
                (playCount ?: 0) <= 0 &&
                playCountText.isNullOrBlank()
}

enum class CloudResourcePhase {
    Idle,
    Loading,
    Success,
    Error,
    Unavailable,
}

/**
 * Generic page state for a single cloud resource.
 *
 * [data] is preserved across a failed refresh so a transient error never empties a loaded page;
 * [refreshing] tells the UI to show a progress row while stale-but-valid content stays visible.
 */
data class CloudResourceUiState<T>(
    val phase: CloudResourcePhase = CloudResourcePhase.Idle,
    val data: T? = null,
    val message: String? = null,
    val refreshing: Boolean = false,
)

data class CloudCommentsUiState(
    val songId: String? = null,
    val sort: CloudCommentSort = CloudCommentSort.Recommend,
    val phase: CloudResourcePhase = CloudResourcePhase.Idle,
    val hotComments: List<CloudComment> = emptyList(),
    val comments: List<CloudComment> = emptyList(),
    val totalCount: Int = 0,
    val hasMore: Boolean = false,
    val cursor: String = "",
    val loadingMore: Boolean = false,
    val message: String? = null,
) {
    val isEmpty: Boolean
        get() = hotComments.isEmpty() && comments.isEmpty()

    val canShowHot: Boolean
        get() = sort != CloudCommentSort.Latest
}

/**
 * Data port for the CloudSubpage stack. Every method has an explicit "not connected" default so the
 * UI can compile and render honest states even before the corresponding data-layer capability exists.
 */
interface CloudSubpageUiSource {
    suspend fun loadDiscover(forceRefresh: Boolean = false): CloudLoadResult<CloudDiscoverSnapshot> =
        CloudLoadResult.Unavailable

    suspend fun loadChartsArtists(forceRefresh: Boolean = false): CloudLoadResult<CloudChartsArtistsSnapshot> =
        CloudLoadResult.Unavailable

    suspend fun loadArtist(artistId: String): CloudLoadResult<CloudArtistDetail> =
        CloudLoadResult.Unavailable

    suspend fun loadPlaylistSquare(
        category: String,
        forceRefresh: Boolean = false,
    ): CloudLoadResult<CloudPlaylistSquareSnapshot> = CloudLoadResult.Unavailable

    suspend fun loadMyMusic(forceRefresh: Boolean = false): CloudLoadResult<CloudMyMusicSnapshot> =
        CloudLoadResult.Unavailable

    suspend fun loadLikes(forceRefresh: Boolean = false): CloudLoadResult<CloudCollectionDetail> =
        CloudLoadResult.Unavailable

    suspend fun loadCloudDrive(forceRefresh: Boolean = false): CloudLoadResult<List<CloudTrack>> =
        CloudLoadResult.Unavailable

    suspend fun loadPlayRank(forceRefresh: Boolean = false): CloudLoadResult<List<CloudTrack>> =
        CloudLoadResult.Unavailable

    suspend fun loadFm(forceRefresh: Boolean = false): CloudLoadResult<List<CloudTrack>> =
        CloudLoadResult.Unavailable

    suspend fun loadComments(
        songId: String,
        sort: CloudCommentSort,
        cursor: String? = null,
    ): CloudLoadResult<CloudCommentsPage> = CloudLoadResult.Unavailable

    suspend fun loadSongWiki(songId: String): CloudLoadResult<CloudSongWiki> =
        CloudLoadResult.Unavailable

    suspend fun loadMusicMemory(songId: String): CloudLoadResult<CloudMusicMemory> =
        CloudLoadResult.Unavailable
}
