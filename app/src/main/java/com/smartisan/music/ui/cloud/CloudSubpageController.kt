package com.smartisan.music.ui.cloud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Owns the loading state of every CloudSubpage resource.
 *
 * The controller never fabricates successful data: data-layer failures surface as an error state,
 * and an unavailable source surfaces as an explicit "not connected" state. A previously loaded page
 * keeps its data when a later refresh fails.
 */
internal class CloudSubpageController(private val source: CloudSubpageUiSource) {
    private val _discover = MutableStateFlow(CloudResourceUiState<CloudDiscoverSnapshot>())
    val discover: StateFlow<CloudResourceUiState<CloudDiscoverSnapshot>> = _discover.asStateFlow()

    private val _chartsArtists = MutableStateFlow(CloudResourceUiState<CloudChartsArtistsSnapshot>())
    val chartsArtists: StateFlow<CloudResourceUiState<CloudChartsArtistsSnapshot>> =
        _chartsArtists.asStateFlow()

    private val _artist = MutableStateFlow(CloudResourceUiState<CloudArtistDetail>())
    val artist: StateFlow<CloudResourceUiState<CloudArtistDetail>> = _artist.asStateFlow()
    private var artistKey: String? = null

    private val _playlistSquare = MutableStateFlow(CloudResourceUiState<CloudPlaylistSquareSnapshot>())
    val playlistSquare: StateFlow<CloudResourceUiState<CloudPlaylistSquareSnapshot>> =
        _playlistSquare.asStateFlow()
    private var playlistSquareCategory: String? = null

    private val _myMusic = MutableStateFlow(CloudResourceUiState<CloudMyMusicSnapshot>())
    val myMusic: StateFlow<CloudResourceUiState<CloudMyMusicSnapshot>> = _myMusic.asStateFlow()

    private val _likes = MutableStateFlow(CloudResourceUiState<CloudCollectionDetail>())
    val likes: StateFlow<CloudResourceUiState<CloudCollectionDetail>> = _likes.asStateFlow()

    private val _cloudDrive = MutableStateFlow(CloudResourceUiState<List<CloudTrack>>())
    val cloudDrive: StateFlow<CloudResourceUiState<List<CloudTrack>>> = _cloudDrive.asStateFlow()

    private val _playRank = MutableStateFlow(CloudResourceUiState<List<CloudTrack>>())
    val playRank: StateFlow<CloudResourceUiState<List<CloudTrack>>> = _playRank.asStateFlow()

    private val _fm = MutableStateFlow(CloudResourceUiState<List<CloudTrack>>())
    val fm: StateFlow<CloudResourceUiState<List<CloudTrack>>> = _fm.asStateFlow()

    private val _comments = MutableStateFlow(CloudCommentsUiState())
    val comments: StateFlow<CloudCommentsUiState> = _comments.asStateFlow()

    private val _wiki = MutableStateFlow(CloudResourceUiState<CloudSongWiki>())
    val wiki: StateFlow<CloudResourceUiState<CloudSongWiki>> = _wiki.asStateFlow()
    private var wikiKey: String? = null

    private val _memory = MutableStateFlow(CloudResourceUiState<CloudMusicMemory>())
    val memory: StateFlow<CloudResourceUiState<CloudMusicMemory>> = _memory.asStateFlow()
    private var memoryKey: String? = null

    suspend fun loadDiscover(forceRefresh: Boolean = false) {
        load(_discover) { source.loadDiscover(forceRefresh) }
    }

    suspend fun loadChartsArtists(forceRefresh: Boolean = false) {
        load(_chartsArtists) { source.loadChartsArtists(forceRefresh) }
    }

    suspend fun loadArtist(artistId: String) {
        if (artistKey != artistId) {
            artistKey = artistId
            _artist.value = CloudResourceUiState()
        }
        load(_artist) { source.loadArtist(artistId) }
    }

    suspend fun loadPlaylistSquare(category: String, forceRefresh: Boolean = false) {
        if (playlistSquareCategory != category) {
            playlistSquareCategory = category
            _playlistSquare.value = CloudResourceUiState()
        }
        load(_playlistSquare) { source.loadPlaylistSquare(category, forceRefresh) }
    }

    suspend fun loadMyMusic(forceRefresh: Boolean = false) {
        load(_myMusic) { source.loadMyMusic(forceRefresh) }
    }

    suspend fun loadLikes(forceRefresh: Boolean = false) {
        load(_likes) { source.loadLikes(forceRefresh) }
    }

    suspend fun loadCloudDrive(forceRefresh: Boolean = false) {
        load(_cloudDrive) { source.loadCloudDrive(forceRefresh) }
    }

    suspend fun loadPlayRank(forceRefresh: Boolean = false) {
        load(_playRank) { source.loadPlayRank(forceRefresh) }
    }

    suspend fun loadFm(forceRefresh: Boolean = false) {
        load(_fm) { source.loadFm(forceRefresh) }
    }

    suspend fun loadComments(songId: String, sort: CloudCommentSort) {
        _comments.value =
            CloudCommentsUiState(
                songId = songId,
                sort = sort,
                phase = CloudResourcePhase.Loading,
            )
        when (val result = safely { source.loadComments(songId, sort, cursor = null) }) {
            is CloudLoadResult.Success -> _comments.value = commentsFromPage(songId, sort, result.value)
            is CloudLoadResult.Stale ->
                _comments.value =
                    commentsFromPage(songId, sort, result.value).copy(message = result.message)
            is CloudLoadResult.Failure ->
                _comments.value =
                    _comments.value.copy(phase = CloudResourcePhase.Error, message = result.message)
            CloudLoadResult.Unavailable ->
                _comments.value =
                    _comments.value.copy(phase = CloudResourcePhase.Unavailable)
        }
    }

    suspend fun loadMoreComments() {
        val current = _comments.value
        val songId = current.songId ?: return
        if (current.loadingMore || !current.hasMore || current.phase != CloudResourcePhase.Success) return
        _comments.value = current.copy(loadingMore = true, message = null)
        when (val result = safely { source.loadComments(songId, current.sort, current.cursor.ifBlank { null }) }) {
            is CloudLoadResult.Success ->
                _comments.value = appendCommentsPage(current, result.value, null)
            is CloudLoadResult.Stale ->
                _comments.value = appendCommentsPage(current, result.value, result.message)
            is CloudLoadResult.Failure ->
                _comments.value = current.copy(loadingMore = false, message = result.message)
            CloudLoadResult.Unavailable ->
                _comments.value = current.copy(loadingMore = false, message = "云音乐评论服务尚未接入")
        }
    }

    fun clearComments() {
        _comments.value = CloudCommentsUiState()
    }

    suspend fun loadSongWiki(songId: String) {
        if (wikiKey != songId) {
            wikiKey = songId
            _wiki.value = CloudResourceUiState()
        }
        load(_wiki) { source.loadSongWiki(songId) }
    }

    suspend fun loadMusicMemory(songId: String) {
        if (memoryKey != songId) {
            memoryKey = songId
            _memory.value = CloudResourceUiState()
        }
        load(_memory) { source.loadMusicMemory(songId) }
    }

    private fun commentsFromPage(
        songId: String,
        sort: CloudCommentSort,
        page: CloudCommentsPage,
    ): CloudCommentsUiState {
        val showHot = sort != CloudCommentSort.Latest
        val hot = if (showHot) page.hotComments else emptyList()
        val hotIds = hot.map { it.id }.toSet()
        return CloudCommentsUiState(
            songId = songId,
            sort = sort,
            phase = CloudResourcePhase.Success,
            hotComments = hot,
            comments = page.comments.filterNot { it.id in hotIds },
            totalCount = page.totalCount,
            hasMore = page.hasMore,
            cursor = page.cursor,
            loadingMore = false,
        )
    }

    private fun appendCommentsPage(
        current: CloudCommentsUiState,
        page: CloudCommentsPage,
        message: String?,
    ): CloudCommentsUiState {
        val existing = current.comments.map { it.id }.toSet()
        val appended = page.comments.filterNot { it.id in existing }
        val cursorAdvanced = page.cursor.isNotBlank() && page.cursor != current.cursor
        return current.copy(
            comments = current.comments + appended,
            totalCount = maxOf(current.totalCount, page.totalCount),
            hasMore = page.hasMore && (appended.isNotEmpty() || cursorAdvanced),
            cursor = page.cursor.ifBlank { current.cursor },
            loadingMore = false,
            message = message,
        )
    }

    private suspend fun <T> load(
        state: MutableStateFlow<CloudResourceUiState<T>>,
        block: suspend () -> CloudLoadResult<T>,
    ) {
        val previous = state.value
        state.value =
            if (previous.data == null) {
                CloudResourceUiState(CloudResourcePhase.Loading)
            } else {
                previous.copy(refreshing = true, message = null)
            }
        val result = safely(block)
        state.value =
            when (result) {
                is CloudLoadResult.Success ->
                    CloudResourceUiState(CloudResourcePhase.Success, result.value)
                is CloudLoadResult.Stale ->
                    CloudResourceUiState(
                        phase = CloudResourcePhase.Success,
                        data = result.value,
                        message = result.message,
                    )
                is CloudLoadResult.Failure ->
                    if (previous.data == null) {
                        CloudResourceUiState(CloudResourcePhase.Error, message = result.message)
                    } else {
                        previous.copy(phase = CloudResourcePhase.Success, message = result.message, refreshing = false)
                    }
                CloudLoadResult.Unavailable ->
                    if (previous.data == null) {
                        CloudResourceUiState(CloudResourcePhase.Unavailable)
                    } else {
                        previous.copy(phase = CloudResourcePhase.Success, refreshing = false)
                    }
            }
    }

    private suspend fun <T> safely(block: suspend () -> CloudLoadResult<T>): CloudLoadResult<T> =
        try {
            block()
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            CloudLoadResult.Failure(error.message?.takeIf { it.isNotBlank() } ?: "云音乐服务暂时不可用，请稍后重试。")
        }
}
