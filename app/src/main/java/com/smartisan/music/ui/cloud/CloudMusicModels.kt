package com.smartisan.music.ui.cloud

/**
 * UI-facing models for the CloudMusic destination.
 *
 * These types deliberately do not depend on the NetEase data layer. The data layer adapter is expected to map
 * its DTOs into these snapshots and return [CloudLoadResult] values, so the UI can always distinguish
 * "not loaded", "loaded but empty", "offline cache" and "service not connected" without inventing content.
 */
data class CloudUserProfile(
    val userId: String,
    val nickname: String,
    val avatarUrl: String? = null,
) {
    val initial: String
        get() = nickname.trim().firstOrNull()?.toString() ?: "云"
}

sealed interface CloudAccountState {
    data object SignedOut : CloudAccountState

    data class SignedIn(val profile: CloudUserProfile) : CloudAccountState
}

data class CloudTrack(
    val id: String,
    val title: String,
    val artists: List<String> = emptyList(),
    val album: String? = null,
    val coverUrl: String? = null,
    val durationMillis: Long? = null,
    val lastPlayedAtEpochMillis: Long? = null,
)

enum class CloudCollectionKind(val label: String) {
    Playlist("歌单"),
    Album("专辑"),
}

data class CloudCollection(
    val kind: CloudCollectionKind,
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val coverUrl: String? = null,
    val trackCount: Int? = null,
    val lastOpenedAtEpochMillis: Long? = null,
)

data class CloudDailyRecommendation(
    val dateLabel: String? = null,
    val tracks: List<CloudTrack> = emptyList(),
    val summary: String? = null,
)

data class CloudHomeSnapshot(
    val account: CloudAccountState = CloudAccountState.SignedOut,
    val recentTracks: List<CloudTrack> = emptyList(),
    val recentCollections: List<CloudCollection> = emptyList(),
    val dailyRecommendation: CloudDailyRecommendation? = null,
    val recommendedPlaylists: List<CloudCollection> = emptyList(),
    val exploreKeywords: List<String> = emptyList(),
)

data class CloudSearchResults(
    val tracks: List<CloudTrack> = emptyList(),
    val playlists: List<CloudCollection> = emptyList(),
    val albums: List<CloudCollection> = emptyList(),
) {
    val isEmpty: Boolean
        get() = tracks.isEmpty() && playlists.isEmpty() && albums.isEmpty()
}

data class CloudCollectionDetail(
    val collection: CloudCollection,
    val description: String? = null,
    val tracks: List<CloudTrack> = emptyList(),
    val totalTrackCount: Int? = null,
)

/**
 * Result contract of the UI adapter port.
 *
 * [Success] is authoritative fresh data. [Stale] carries cached content together with the fact that it may be
 * outdated. [Failure] is a recoverable request error and [Unavailable] means the data layer is not connected at
 * all; neither may be rendered as an empty library.
 */
sealed interface CloudLoadResult<out T> {
    data class Success<T>(val value: T) : CloudLoadResult<T>

    data class Stale<T>(val value: T, val message: String? = null) : CloudLoadResult<T>

    data class Failure(val message: String) : CloudLoadResult<Nothing>

    data object Unavailable : CloudLoadResult<Nothing>
}

enum class CloudHomePreference {
    MyContentOnly,
    Mixed,
    RecommendedFirst,
}

enum class CloudHomeSection {
    RecentTracks,
    DailyRecommendation,
    RecentCollections,
    Explore,
}

/** Section order of the neutral home. */
internal fun cloudHomeSections(preference: CloudHomePreference): List<CloudHomeSection> {
    return when (preference) {
        CloudHomePreference.MyContentOnly ->
            listOf(CloudHomeSection.RecentTracks, CloudHomeSection.RecentCollections)
        CloudHomePreference.Mixed ->
            listOf(
                CloudHomeSection.RecentTracks,
                CloudHomeSection.DailyRecommendation,
                CloudHomeSection.RecentCollections,
                CloudHomeSection.Explore,
            )
        CloudHomePreference.RecommendedFirst ->
            listOf(
                CloudHomeSection.DailyRecommendation,
                CloudHomeSection.RecentTracks,
                CloudHomeSection.RecentCollections,
                CloudHomeSection.Explore,
            )
    }
}

/** Group of the compact author-style entries on the cloud home. */
enum class CloudHomeEntryGroup(val label: String) {
    Discover("快捷入口"),
    Mine("我的"),
}

/** Stable identifiers of the cloud-home entries; each one maps to an existing real callback. */
enum class CloudHomeEntryId {
    DailyRecommendation,
    PlaylistSquare,
    Fm,
    ChartsArtists,
    Radio,
    DiscoverMusic,
    MyMusic,
    Likes,
    CloudDrive,
    PlayRank,
}

/** One compact entry row of the cloud home; [label] and [subtitle] carry the author-style wording. */
data class CloudHomeEntry(
    val id: CloudHomeEntryId,
    val group: CloudHomeEntryGroup,
    val label: String,
    val subtitle: String? = null,
)

/**
 * Entry order of the author-style cloud home: the discover group first, then the personal group.
 * Every existing entry callback appears exactly once and no entry invents new data.
 */
internal fun cloudHomeEntries(): List<CloudHomeEntry> =
    listOf(
        CloudHomeEntry(CloudHomeEntryId.MyMusic, CloudHomeEntryGroup.Discover, "我的云音乐"),
        CloudHomeEntry(CloudHomeEntryId.DailyRecommendation, CloudHomeEntryGroup.Discover, "每日歌曲推荐"),
        CloudHomeEntry(CloudHomeEntryId.Fm, CloudHomeEntryGroup.Discover, "私人 FM"),
        CloudHomeEntry(CloudHomeEntryId.PlaylistSquare, CloudHomeEntryGroup.Discover, "歌单广场"),
        CloudHomeEntry(CloudHomeEntryId.ChartsArtists, CloudHomeEntryGroup.Discover, "榜单与歌手"),
    )

/** Entries of one group in author order; unknown groups simply yield an empty list. */
internal fun cloudHomeEntriesFor(group: CloudHomeEntryGroup): List<CloudHomeEntry> =
    cloudHomeEntries().filter { it.group == group }

enum class CloudHomePhase {
    Loading,
    Ready,
    Offline,
    Error,
    Unavailable,
}

data class CloudUiNotice(
    val message: String,
    val canRetry: Boolean = true,
)

data class CloudHomeUiState(
    val phase: CloudHomePhase = CloudHomePhase.Loading,
    val snapshot: CloudHomeSnapshot? = null,
    val notice: CloudUiNotice? = null,
    val refreshing: Boolean = false,
)

/** Which content block the cloud home renders below its compact entries. */
enum class CloudHomeContentMode {
    Loading,
    Unavailable,
    Error,
    Content,
    Empty,
}

/**
 * Maps the home state to its content block with the original rendering precedence:
 * a phase-only state applies only without a snapshot; any snapshot renders content.
 */
internal fun cloudHomeContentMode(state: CloudHomeUiState): CloudHomeContentMode =
    when {
        state.phase == CloudHomePhase.Loading && state.snapshot == null -> CloudHomeContentMode.Loading
        state.phase == CloudHomePhase.Unavailable && state.snapshot == null -> CloudHomeContentMode.Unavailable
        state.phase == CloudHomePhase.Error && state.snapshot == null -> CloudHomeContentMode.Error
        state.snapshot != null -> CloudHomeContentMode.Content
        else -> CloudHomeContentMode.Empty
    }

enum class CloudSearchPhase {
    Idle,
    Loading,
    Success,
    Error,
    Unavailable,
}

data class CloudSearchUiState(
    val phase: CloudSearchPhase = CloudSearchPhase.Idle,
    val query: String = "",
    val results: CloudSearchResults? = null,
    val message: String? = null,
)

data class CloudCollectionRequest(
    val kind: CloudCollectionKind,
    val id: String,
    val fallbackTitle: String? = null,
)

enum class CloudCollectionPhase {
    Idle,
    Loading,
    Success,
    Error,
    Unavailable,
}

data class CloudCollectionUiState(
    val phase: CloudCollectionPhase = CloudCollectionPhase.Idle,
    val request: CloudCollectionRequest? = null,
    val detail: CloudCollectionDetail? = null,
    val message: String? = null,
)

sealed interface CloudLoginUiState {
    /** No login adapter is installed; no QR code may be fabricated. */
    data object Unavailable : CloudLoginUiState

    data object SignedOut : CloudLoginUiState

    data object Loading : CloudLoginUiState

    /**
     * [content] is the QR login URL. [imagePng] is optional: when the adapter can render the QR code it may
     * provide PNG bytes; otherwise the UI renders the QR from [content] itself.
     */
    data class QrReady(
        val content: String,
        val imagePng: ByteArray? = null,
        val hint: String? = null,
    ) : CloudLoginUiState

    data class SignedIn(val profile: CloudUserProfile) : CloudLoginUiState

    data class Error(val message: String) : CloudLoginUiState
}

/**
 * UI adapter port implemented by the cloud data layer integration.
 *
 * Interface assumptions for the integration (to be mapped from NeteaseAuthRepository/NeteaseQrLoginController
 * and the NetEase library repository):
 * - [loadHome] returns the account/session view, recent tracks sorted by the data layer (the controller also
 *   sorts defensively), recently opened playlists/albums, daily recommendations, recommended playlists and
 *   explore keywords. Network errors are [CloudLoadResult.Failure], offline cache is [CloudLoadResult.Stale],
 *   and "repository not installed" is [CloudLoadResult.Unavailable].
 * - [search] must not fabricate results; an empty [CloudSearchResults] is a valid "no matches" answer.
 * - [loadCollection] loads playlist or album detail for the given kind/id.
 * - [requestLogin]/[cancelLogin] drive the QR login controller; [loginState] is pushed by its StateFlow.
 * - Implementations must not call Android UI APIs from suspending functions; they should switch to IO as needed.
 */
interface CloudMusicUiSource : CloudSubpageUiSource {
    val loginState: kotlinx.coroutines.flow.StateFlow<CloudLoginUiState>

    suspend fun loadHome(): CloudLoadResult<CloudHomeSnapshot>

    suspend fun search(query: String): CloudLoadResult<CloudSearchResults>

    suspend fun loadCollection(kind: CloudCollectionKind, id: String): CloudLoadResult<CloudCollectionDetail>

    fun requestLogin()

    fun cancelLogin()
}

/** Default port: the data layer is not connected yet, so every request reports Unavailable. */
internal object UnavailableCloudMusicUiSource : CloudMusicUiSource {
    override val loginState: kotlinx.coroutines.flow.StateFlow<CloudLoginUiState> =
        kotlinx.coroutines.flow.MutableStateFlow(CloudLoginUiState.Unavailable)

    override suspend fun loadHome(): CloudLoadResult<CloudHomeSnapshot> = CloudLoadResult.Unavailable

    override suspend fun search(query: String): CloudLoadResult<CloudSearchResults> =
        CloudLoadResult.Unavailable

    override suspend fun loadCollection(
        kind: CloudCollectionKind,
        id: String,
    ): CloudLoadResult<CloudCollectionDetail> = CloudLoadResult.Unavailable

    override fun requestLogin() = Unit

    override fun cancelLogin() = Unit
}
