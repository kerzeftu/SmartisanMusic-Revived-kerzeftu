package com.smartisan.music.ui.cloud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * UI state holder for the CloudMusic destination.
 *
 * All network access goes through [CloudMusicUiSource]. Successful and cached results are normalized for
 * display here (recent content is ordered newest first); errors keep the previously loaded snapshot so a
 * refresh failure never turns the page into an empty library.
 */
class CloudMusicController(
    private val source: CloudMusicUiSource,
    private val preferenceStore: CloudHomePreferenceStore,
) {
    private val _homeState = MutableStateFlow(CloudHomeUiState())
    val homeState: StateFlow<CloudHomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(CloudSearchUiState())
    val searchState: StateFlow<CloudSearchUiState> = _searchState.asStateFlow()

    private val _collectionState = MutableStateFlow(CloudCollectionUiState())
    val collectionState: StateFlow<CloudCollectionUiState> = _collectionState.asStateFlow()

    private val _preference = MutableStateFlow(preferenceStore.read())
    val preference: StateFlow<CloudHomePreference> = _preference.asStateFlow()

    val loginState: StateFlow<CloudLoginUiState> = source.loginState

    suspend fun refreshHome() {
        _homeState.update { current ->
            current.copy(
                refreshing = true,
                notice = null,
                phase = if (current.snapshot == null) CloudHomePhase.Loading else current.phase,
            )
        }
        val previousSnapshot = _homeState.value.snapshot
        _homeState.value =
            when (val result = source.loadHome()) {
                is CloudLoadResult.Success ->
                    CloudHomeUiState(
                        phase = CloudHomePhase.Ready,
                        snapshot = result.value.sortedForHome(),
                    )

                is CloudLoadResult.Stale ->
                    CloudHomeUiState(
                        phase = CloudHomePhase.Offline,
                        snapshot = result.value.sortedForHome(),
                        notice = result.message?.let(::CloudUiNotice),
                    )

                is CloudLoadResult.Failure ->
                    CloudHomeUiState(
                        phase = CloudHomePhase.Error,
                        snapshot = previousSnapshot,
                        notice = CloudUiNotice(result.message, canRetry = true),
                    )

                CloudLoadResult.Unavailable ->
                    CloudHomeUiState(
                        phase = CloudHomePhase.Unavailable,
                         notice = CloudUiNotice("网易云音乐暂不可用", canRetry = true),
                        snapshot = previousSnapshot,
                    )
            }
    }

    suspend fun search(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            _searchState.value = CloudSearchUiState()
            return
        }
        _searchState.value = CloudSearchUiState(phase = CloudSearchPhase.Loading, query = query)
        _searchState.value =
            when (val result = source.search(query)) {
                is CloudLoadResult.Success ->
                    CloudSearchUiState(
                        phase = CloudSearchPhase.Success,
                        query = query,
                        results = result.value,
                    )

                is CloudLoadResult.Stale ->
                    CloudSearchUiState(
                        phase = CloudSearchPhase.Success,
                        query = query,
                        results = result.value,
                        message = result.message,
                    )

                is CloudLoadResult.Failure ->
                    CloudSearchUiState(
                        phase = CloudSearchPhase.Error,
                        query = query,
                        message = result.message,
                    )

                CloudLoadResult.Unavailable ->
                    CloudSearchUiState(
                        phase = CloudSearchPhase.Unavailable,
                        query = query,
                    )
            }
    }

    fun clearSearch() {
        _searchState.value = CloudSearchUiState()
    }

    suspend fun loadCollection(request: CloudCollectionRequest) {
        _collectionState.value =
            CloudCollectionUiState(
                phase = CloudCollectionPhase.Loading,
                request = request,
            )
        _collectionState.value =
            when (val result = source.loadCollection(request.kind, request.id)) {
                is CloudLoadResult.Success ->
                    CloudCollectionUiState(
                        phase = CloudCollectionPhase.Success,
                        request = request,
                        detail = result.value,
                    )

                is CloudLoadResult.Stale ->
                    CloudCollectionUiState(
                        phase = CloudCollectionPhase.Success,
                        request = request,
                        detail = result.value,
                        message = result.message,
                    )

                is CloudLoadResult.Failure ->
                    CloudCollectionUiState(
                        phase = CloudCollectionPhase.Error,
                        request = request,
                        message = result.message,
                    )

                CloudLoadResult.Unavailable ->
                    CloudCollectionUiState(
                        phase = CloudCollectionPhase.Unavailable,
                        request = request,
                    )
            }
    }

    fun clearCollection() {
        _collectionState.value = CloudCollectionUiState()
    }

    fun setHomePreference(preference: CloudHomePreference) {
        if (_preference.value == preference) {
            return
        }
        preferenceStore.write(preference)
        _preference.value = preference
    }

    fun requestLogin() {
        source.requestLogin()
    }

    fun cancelLogin() {
        source.cancelLogin()
    }

    private fun CloudHomeSnapshot.sortedForHome(): CloudHomeSnapshot {
        return copy(
            recentTracks =
                recentTracks.sortedWith(
                    compareByDescending<CloudTrack> { it.lastPlayedAtEpochMillis ?: Long.MIN_VALUE }
                ),
            recentCollections =
                recentCollections.sortedWith(
                    compareByDescending<CloudCollection> {
                        it.lastOpenedAtEpochMillis ?: Long.MIN_VALUE
                    }
                ),
        )
    }
}
