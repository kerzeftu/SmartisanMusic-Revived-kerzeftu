package com.smartisan.music.ui.cloud

import android.content.Context
import com.smartisan.music.data.netease.NeteaseHttpClient
import com.smartisan.music.data.netease.NeteaseRepositoryProvider
import com.smartisan.music.data.netease.auth.NeteaseAuthRepository
import com.smartisan.music.data.netease.auth.NeteaseQrLoginController
import com.smartisan.music.data.netease.auth.NeteaseQrLoginState
import com.smartisan.music.data.netease.model.NeteaseAlbumDetail
import com.smartisan.music.data.netease.model.NeteaseAlbumBrief
import com.smartisan.music.data.netease.model.NeteasePlaylistDetail
import com.smartisan.music.data.netease.model.NeteasePlaylistSummary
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
            val client = NeteaseHttpClient(cookieProvider = { store.currentSnapshot().cookies })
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
