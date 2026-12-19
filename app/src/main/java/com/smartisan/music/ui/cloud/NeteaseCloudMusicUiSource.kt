package com.smartisan.music.ui.cloud

import android.content.Context
import com.smartisan.music.data.netease.NeteaseHttpClient
import com.smartisan.music.data.netease.NeteaseRealIp
import com.smartisan.music.data.netease.NeteaseRepositoryProvider
import com.smartisan.music.data.netease.auth.NeteaseAuthRepository
import com.smartisan.music.data.netease.auth.NeteaseQrLoginController
import com.smartisan.music.data.netease.auth.NeteaseQrLoginState
import com.smartisan.music.data.netease.crypto.XeapiKeyManager
import com.smartisan.music.data.netease.model.NeteaseAlbumDetail
import com.smartisan.music.data.netease.model.NeteaseAlbumBrief
import com.smartisan.music.data.netease.model.NeteaseArtistBrief
import com.smartisan.music.data.netease.model.NeteaseArtistDetail
import com.smartisan.music.data.netease.model.NeteaseBanner
import com.smartisan.music.data.netease.model.NeteaseComment
import com.smartisan.music.data.netease.model.NeteaseCommentPage
import com.smartisan.music.data.netease.model.NeteaseMusicMemory
import com.smartisan.music.data.netease.model.NeteasePlaylistDetail
import com.smartisan.music.data.netease.model.NeteasePlaylistSummary
import com.smartisan.music.data.netease.model.NeteaseSongWiki
import com.smartisan.music.data.netease.model.NeteaseTrack
import com.smartisan.music.data.settings.NeteasePreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Adapter that connects the neutral CloudMusic UI port to the recovered NetEase repositories. */
internal class NeteaseCloudMusicUiSource private constructor(
    private val repository: com.smartisan.music.data.netease.NeteaseRepository,
    private val auth: NeteaseAuthRepository,
    private val qr: NeteaseQrLoginController,
    private val scope: CoroutineScope,
) : CloudMusicUiSource {
    /** Shared auth repository used by the WebView login path; QR/Cookie/WebView all write the same store. */
    internal val authRepository: NeteaseAuthRepository
        get() = auth
    private val _loginState = MutableStateFlow<CloudLoginUiState>(CloudLoginUiState.SignedOut)
    override val loginState: StateFlow<CloudLoginUiState> = _loginState.asStateFlow()

    init {
        scope.launch {
            auth.session.collect { session ->
                _loginState.value = session.profile?.let { CloudLoginUiState.SignedIn(it.toUi()) }
                    ?: CloudLoginUiState.SignedOut
            }
        }
        scope.launch {
            qr.state.collect { state ->
                _loginState.value = when (state) {
                    is NeteaseQrLoginState.WaitingScan -> CloudLoginUiState.QrReady(state.qrUrl, hint = "请使用网易云音乐扫码登录")
                    is NeteaseQrLoginState.WaitingConfirm -> CloudLoginUiState.QrReady(state.qrUrl, hint = "请在手机上确认登录")
                    is NeteaseQrLoginState.Success -> CloudLoginUiState.SignedIn(state.profile.toUi())
                    is NeteaseQrLoginState.Error -> CloudLoginUiState.Error(state.message)
                    NeteaseQrLoginState.Expired -> CloudLoginUiState.Error("二维码已过期，请重新获取")
                    NeteaseQrLoginState.Loading -> CloudLoginUiState.Loading
                    NeteaseQrLoginState.Idle -> _loginState.value
                }
            }
        }
    }

    override suspend fun loadHome(): CloudLoadResult<CloudHomeSnapshot> = runCatching {
        val feed = repository.homeFeed()
        val session = auth.currentSession()
        val library = if (session.isLoggedIn) runCatching { repository.userLibrary() }.getOrNull() else null
        val recentCollections = library?.let { lib ->
            (lib.createdPlaylists.map { it.toUi(CloudCollectionKind.Playlist) } +
                lib.subscribedPlaylists.map { it.toUi(CloudCollectionKind.Playlist) } +
                lib.savedAlbums.map { it.toUi() })
                .distinctBy { collection -> collection.kind to collection.id }
                .take(MaxRecentCollections)
        }.orEmpty()
        val profile = session.profile ?: library?.profile
        CloudHomeSnapshot(
            account = profile?.let { CloudAccountState.SignedIn(it.toUi()) } ?: CloudAccountState.SignedOut,
            recentTracks = library?.recentTracks.orEmpty().map { it.toUi() },
            recentCollections = recentCollections,
            dailyRecommendation = CloudDailyRecommendation(tracks = feed.dailySongs.map { it.toUi() }, summary = "根据你的口味推荐"),
            recommendedPlaylists = feed.recommendedPlaylists.map { it.toUi(CloudCollectionKind.Playlist) },
            exploreKeywords = listOf("新歌", "排行榜", "ACG", "纯音乐"),
        )
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "云音乐加载失败") })

    override suspend fun search(query: String): CloudLoadResult<CloudSearchResults> = runCatching {
        val result = repository.searchSongs(query)
        CloudSearchResults(
            tracks = result.songs.map { it.toUi() },
            playlists = result.playlists.map { it.toUi(CloudCollectionKind.Playlist) },
            albums = result.albums.map { it.toUi() },
        )
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "搜索失败") })

    override suspend fun loadCollection(kind: CloudCollectionKind, id: String): CloudLoadResult<CloudCollectionDetail> = runCatching {
        val numericId = id.toLongOrNull() ?: error("无效的云音乐内容 ID")
        when (kind) {
            CloudCollectionKind.Playlist -> repository.playlistDetail(numericId).toUiDetail()
            CloudCollectionKind.Album -> repository.albumDetail(numericId).toUiDetail()
        }
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "内容加载失败") })

    override suspend fun loadDiscover(forceRefresh: Boolean): CloudLoadResult<CloudDiscoverSnapshot> = runCatching {
        val feed = repository.homeFeed(forceRefresh)
        CloudDiscoverSnapshot(
            banners = feed.banners.mapNotNull { it.toUiBanner() },
            dailyTracks = feed.dailySongs.map { it.toUi() },
            recommendedPlaylists = feed.recommendedPlaylists.map { it.toUi(CloudCollectionKind.Playlist) },
            newAlbums = feed.newAlbums.map { it.toUi() },
            toplists = feed.toplists.map { it.toUiToplist() },
        )
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "发现内容加载失败") })

    override suspend fun loadChartsArtists(forceRefresh: Boolean): CloudLoadResult<CloudChartsArtistsSnapshot> = runCatching {
        val toplists = repository.toplists(forceRefresh)
        val artists = repository.hotArtists(limit = 30, forceRefresh = forceRefresh)
        CloudChartsArtistsSnapshot(
            toplists = toplists.map { it.toUiToplist() },
            artists = artists.map { it.toUiSummary() },
        )
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "榜单歌手加载失败") })

    override suspend fun loadArtist(artistId: String): CloudLoadResult<CloudArtistDetail> = runCatching {
        val numericId = artistId.toLongOrNull()?.takeIf { it > 0L } ?: error("无效的歌手 ID")
        repository.artistDetail(numericId).toUiArtist()
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "歌手加载失败") })

    override suspend fun loadPlaylistSquare(
        category: String,
        forceRefresh: Boolean,
    ): CloudLoadResult<CloudPlaylistSquareSnapshot> = runCatching {
        val cat = category.ifBlank { "推荐" }
        val playlists = repository.highQualityPlaylists(cat, limit = 20, forceRefresh = forceRefresh)
        CloudPlaylistSquareSnapshot(
            category = cat,
            playlists = playlists.map { it.toUi(CloudCollectionKind.Playlist) },
        )
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "歌单广场加载失败") })

    override suspend fun loadMyMusic(forceRefresh: Boolean): CloudLoadResult<CloudMyMusicSnapshot> = runCatching {
        if (!auth.currentSession().isLoggedIn) error("请先登录网易云音乐账号")
        val library = repository.userLibrary(forceRefresh)
        CloudMyMusicSnapshot(
            profile = library.profile.toUi(),
            createdPlaylists = library.createdPlaylists.map { it.toUi(CloudCollectionKind.Playlist) },
            subscribedPlaylists = library.subscribedPlaylists.map { it.toUi(CloudCollectionKind.Playlist) },
            savedAlbums = library.savedAlbums.map { it.toUi() },
            followedArtists = library.followedArtists.map { it.toUiSummary() },
            cloudTracks = library.cloudTracks.map { it.toUi() },
            recentTracks = library.recentTracks.map { it.toUi() },
            likedPlaylist = library.createdPlaylists
                .firstOrNull { it.specialType == 5 }
                ?.toUi(CloudCollectionKind.Playlist),
        )
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "我的音乐加载失败") })

    override suspend fun loadLikes(forceRefresh: Boolean): CloudLoadResult<CloudCollectionDetail> = runCatching {
        if (!auth.currentSession().isLoggedIn) error("请先登录网易云音乐账号")
        val liked = repository.likedPlaylist(forceRefresh) ?: error("还没有“我喜欢的歌曲”歌单")
        repository.playlistDetail(liked.id, forceRefresh).toUiDetail()
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "喜欢歌曲加载失败") })

    override suspend fun loadCloudDrive(forceRefresh: Boolean): CloudLoadResult<List<CloudTrack>> = runCatching {
        if (!auth.currentSession().isLoggedIn) error("请先登录网易云音乐账号")
        repository.userLibrary(forceRefresh).cloudTracks.map { it.toUi() }
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "云盘加载失败") })

    override suspend fun loadPlayRank(forceRefresh: Boolean): CloudLoadResult<List<CloudTrack>> = runCatching {
        if (!auth.currentSession().isLoggedIn) error("请先登录网易云音乐账号")
        repository.userLibrary(forceRefresh).recentTracks.map { it.toUi() }
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "听歌排行加载失败") })

    override suspend fun loadFm(forceRefresh: Boolean): CloudLoadResult<List<CloudTrack>> = runCatching {
        repository.personalFm().map { it.toUi() }
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "私人 FM 加载失败") })

    override suspend fun loadComments(
        songId: String,
        sort: CloudCommentSort,
        cursor: String?,
    ): CloudLoadResult<CloudCommentsPage> = runCatching {
        val numericId = songId.toLongOrNull()?.takeIf { it > 0L } ?: error("无效的歌曲 ID")
        val apiSort = when (sort) {
            CloudCommentSort.Recommend -> "recommend"
            CloudCommentSort.Hot -> "hot"
            CloudCommentSort.Latest -> "latest"
        }
        repository.comments(numericId, sort = apiSort, cursor = cursor).toUi()
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "评论加载失败") })

    override suspend fun loadSongWiki(songId: String): CloudLoadResult<CloudSongWiki> = runCatching {
        val numericId = songId.toLongOrNull()?.takeIf { it > 0L } ?: error("无效的歌曲 ID")
        repository.songWiki(numericId).toUi()
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "音乐百科加载失败") })

    override suspend fun loadMusicMemory(songId: String): CloudLoadResult<CloudMusicMemory> = runCatching {
        val numericId = songId.toLongOrNull()?.takeIf { it > 0L } ?: error("无效的歌曲 ID")
        // APK 将回忆坐标合并在 songWiki 的 musicMemory 中（无单独端点）；缺失时返回空数据而非伪造内容。
        val memory = repository.songWiki(numericId).musicMemory?.toUi() ?: CloudMusicMemory()
        memory
    }.fold({ CloudLoadResult.Success(it) }, { CloudLoadResult.Failure(it.message ?: "回忆坐标加载失败") })

    override fun requestLogin() {
        qr.start(scope)
    }

    override fun cancelLogin() {
        qr.cancel()
    }

    companion object {
        private const val MaxRecentCollections = 12

        @Volatile
        private var instance: NeteaseCloudMusicUiSource? = null

        /** Application-scoped singleton so login state and QR polling survive UI recompositions. */
        fun getInstance(context: Context): NeteaseCloudMusicUiSource {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: create(context.applicationContext).also { instance = it }
            }
        }

        private fun create(app: Context): NeteaseCloudMusicUiSource {
            val store = NeteasePreferencesStore(app)
            val client =
                NeteaseHttpClient(
                    cookieProvider = { store.currentSnapshot().cookies },
                    realIpProvider = {
                        val snapshot = store.currentSnapshot()
                        NeteaseRealIp.resolve(snapshot.useRealIp, snapshot.customRealIp)
                    },
                    xeapiKeyManager = XeapiKeyManager.create(app),
                )
            val auth = NeteaseAuthRepository(client, store)
            return NeteaseCloudMusicUiSource(
                repository = NeteaseRepositoryProvider.get(app),
                auth = auth,
                qr = NeteaseQrLoginController(auth),
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            )
        }
    }
}

private fun com.smartisan.music.data.netease.model.NeteaseUserProfile.toUi() = CloudUserProfile(userId.toString(), nickname, avatarUrl)
private fun NeteaseTrack.toUi() = CloudTrack(id.toString(), name, artists.map { it.name }, album.name, album.picUrl, durationMs)
private fun NeteasePlaylistSummary.toUi(kind: CloudCollectionKind) = CloudCollection(kind, id.toString(), name, creatorName.takeIf { it.isNotBlank() }, coverUrl, trackCount)
private fun NeteaseAlbumBrief.toUi() = CloudCollection(CloudCollectionKind.Album, id.toString(), name, artistName.takeIf { it.isNotBlank() }, picUrl, size)
private fun NeteasePlaylistDetail.toUiDetail() = CloudCollectionDetail(summary.toUi(CloudCollectionKind.Playlist), summary.description, tracks.map { it.toUi() }, summary.trackCount)
private fun NeteaseAlbumDetail.toUiDetail() = CloudCollectionDetail(album.toUi(), description, tracks.map { it.toUi() }, tracks.size)

private fun NeteaseArtistBrief.toUiSummary() =
    CloudArtistSummary(id.toString(), name, picUrl.takeIf { it.isNotBlank() })

private fun NeteaseArtistDetail.toUiArtist() = CloudArtistDetail(
    id = id.toString(),
    name = name,
    alias = alias.filter { it.isNotBlank() },
    briefDescription = briefDesc.takeIf { it.isNotBlank() },
    musicCount = musicSize.takeIf { it > 0 },
    albumCount = albumSize.takeIf { it > 0 },
    fansCount = fansCount.takeIf { it > 0L }?.let(::fanCountText),
    topSongs = topSongs.map { it.toUi() },
    albums = albums.map { it.toUi() },
)

private fun NeteaseCommentPage.toUi() = CloudCommentsPage(
    totalCount = totalCount,
    hotComments = hotComments.map { it.toUi() },
    comments = comments.map { it.toUi() },
    hasMore = hasMore,
    cursor = cursor,
)

private fun NeteaseComment.toUi() = CloudComment(
    id = commentId.toString(),
    nickname = nickname,
    content = content,
    timeText = timeStr,
    likedCount = likedCount,
    liked = liked,
    replyCount = replyCount,
    replyToNickname = beRepliedNickname.takeIf { it.isNotBlank() },
    replyToContent = beRepliedContent.takeIf { it.isNotBlank() },
)

private fun NeteaseSongWiki.toUi() = CloudSongWiki(
    songId = songId.toString(),
    style = style.takeIf { it.isNotBlank() },
    albumName = albumName.takeIf { it.isNotBlank() },
    language = language.takeIf { it.isNotBlank() },
    publishDate = publishDate.takeIf { it.isNotBlank() },
    bpm = bpm.takeIf { it.isNotBlank() },
    entertainment = entertainment.takeIf { it.isNotBlank() },
    awards = awards.filter { it.isNotBlank() },
    awardTotal = awardTotal,
    creatorsSummary = creatorsSummary.takeIf { it.isNotBlank() },
    creatorRoles = creatorRoles.map { role ->
        CloudCreatorRole(role.roleName, role.artistNames.filter { it.isNotBlank() })
    },
    hasMusicMemory = musicMemory?.toUi()?.isEmpty == false,
)

private fun NeteaseMusicMemory.toUi() = CloudMusicMemory(
    firstListenDate = firstListenDate.takeIf { it.isNotBlank() },
    season = season.takeIf { it.isNotBlank() },
    period = period.takeIf { it.isNotBlank() },
    playCount = playCount.takeIf { it > 0 },
    playCountText = playCountText.takeIf { it.isNotBlank() },
)

private fun fanCountText(count: Long): String {
    return when {
        count >= 100_000_000L -> "${formatCount(count, 100_000_000L)}亿"
        count >= 10_000L -> "${formatCount(count, 10_000L)}万"
        else -> count.toString()
    }
}

private fun formatCount(count: Long, unit: Long): String {
    val tenths = count * 10 / unit
    return if (tenths % 10 == 0L) (tenths / 10).toString() else "${tenths / 10}.${tenths % 10}"
}

private fun NeteasePlaylistSummary.toUiToplist() = CloudToplist(
    id = id.toString(),
    title = name,
    subtitle = creatorName.takeIf { it.isNotBlank() },
    coverUrl = coverUrl.takeIf { it.isNotBlank() },
    trackCount = trackCount.takeIf { it > 0 },
    previewTracks = previewTracks.map { it.name }.filter { it.isNotBlank() }.take(3),
)

private fun NeteaseBanner.toUiBanner(): CloudBanner? {
    val target = when (targetType) {
        10 -> CloudBannerTarget.Album
        1000 -> CloudBannerTarget.Playlist
        1002 -> CloudBannerTarget.Artist
        else -> null
    }
    val id = targetId.takeIf { it > 0L }?.toString()
    if (target == null && bannerId.isBlank() && picUrl.isBlank() && typeTitle.isBlank()) return null
    return CloudBanner(
        id = bannerId.ifBlank { id ?: picUrl },
        title = typeTitle.takeIf { it.isNotBlank() } ?: "云音乐推荐",
        coverUrl = picUrl.takeIf { it.isNotBlank() },
        target = target?.takeIf { id != null },
        targetId = id,
    )
}
