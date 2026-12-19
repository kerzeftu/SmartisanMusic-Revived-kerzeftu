package com.smartisan.music.ui.cloud

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.ui.cloud.login.NeteaseWebViewLoginScreen
import kotlinx.coroutines.launch

/** In-page destinations of the CloudMusic tab; no new navigation destinations are added to the bottom bar. */
private sealed interface CloudPage {
    data object Home : CloudPage

    data class Search(val initialQuery: String? = null) : CloudPage

    data object Login : CloudPage

    data object WebLogin : CloudPage

    data object Daily : CloudPage

    data class Collection(val kind: CloudCollectionKind, val id: String, val title: String) : CloudPage

    data object Discover : CloudPage

    data object PlaylistSquare : CloudPage

    data object ChartsArtists : CloudPage

    data class Artist(val id: String, val name: String) : CloudPage

    data object MyMusic : CloudPage

    data object Likes : CloudPage

    data object CloudDrive : CloudPage

    data object PlayRank : CloudPage

    data object Fm : CloudPage

    data object Radio : CloudPage

    data class TrackActions(val track: CloudTrack) : CloudPage

    data class Comments(val songId: String, val songTitle: String) : CloudPage

    data class Wiki(val songId: String, val songTitle: String) : CloudPage

    data class Memory(val songId: String, val songTitle: String) : CloudPage
}

/**
 * Root of the CloudMusic destination (neutral home, search, QR login, daily recommendation, collection detail).
 * It owns the scroll/subpage stack so the bottom bar only needs a single destination entry.
 */
@Composable
fun CloudMusicPage(
    modifier: Modifier = Modifier,
    onRootBack: (() -> Unit)? = null,
    bottomContentPadding: Dp = 0.dp,
    onTrackPlay: ((CloudTrack) -> Unit)? = null,
) {
    val context = LocalContext.current
    val source = rememberCloudMusicUiSource()
    val authRepository = (source as? NeteaseCloudMusicUiSource)?.authRepository
    val preferenceStore = remember(context) { SharedPreferencesCloudHomePreferenceStore(context.applicationContext) }
    val controller = remember(source, preferenceStore) { CloudMusicController(source, preferenceStore) }
    val subpageController = remember(source) { CloudSubpageController(source) }
    val scope = rememberCoroutineScope()

    val homeState by controller.homeState.collectAsState()
    val searchState by controller.searchState.collectAsState()
    val collectionState by controller.collectionState.collectAsState()
    val preference by controller.preference.collectAsState()
    val loginState by controller.loginState.collectAsState()

    val stack = remember { mutableStateListOf<CloudPage>(CloudPage.Home) }
    val pop = { stack.removeAt(stack.lastIndex); Unit }
    val push: (CloudPage) -> Unit = { page ->
        stack.add(page)
        Unit
    }
    val openSearch: (String?) -> Unit = { query -> push(CloudPage.Search(query)) }
    val openLogin: () -> Unit = { push(CloudPage.Login) }
    val openWebLogin: (() -> Unit)? =
        authRepository?.let {
            {
                push(CloudPage.WebLogin)
                Unit
            }
        }
    val openDaily: () -> Unit = { push(CloudPage.Daily) }
    val openCollection: (CloudCollectionKind, String, String) -> Unit = { kind, id, title ->
        push(CloudPage.Collection(kind, id, title))
        scope.launch { controller.loadCollection(CloudCollectionRequest(kind, id, title)) }
        Unit
    }
    val openDiscover: () -> Unit = { push(CloudPage.Discover) }
    val openPlaylistSquare: () -> Unit = { push(CloudPage.PlaylistSquare) }
    val openChartsArtists: () -> Unit = { push(CloudPage.ChartsArtists) }
    val openArtist: (String, String) -> Unit = { id, name -> push(CloudPage.Artist(id, name)) }
    val openMyMusic: () -> Unit = { push(CloudPage.MyMusic) }
    val openLikes: () -> Unit = { push(CloudPage.Likes) }
    val openCloudDrive: () -> Unit = { push(CloudPage.CloudDrive) }
    val openPlayRank: () -> Unit = { push(CloudPage.PlayRank) }
    val openFm: () -> Unit = { push(CloudPage.Fm) }
    val openRadio: () -> Unit = { push(CloudPage.Radio) }
    val openTrackActions: (CloudTrack) -> Unit = { track -> push(CloudPage.TrackActions(track)) }
    val openComments: (String, String) -> Unit = { id, title -> push(CloudPage.Comments(id, title)) }
    val openWiki: (String, String) -> Unit = { id, title -> push(CloudPage.Wiki(id, title)) }
    val openMemory: (String, String) -> Unit = { id, title -> push(CloudPage.Memory(id, title)) }
    val runSearch: (String) -> Unit = { query ->
        scope.launch { controller.search(query) }
        Unit
    }

    LaunchedEffect(controller) { controller.refreshHome() }
    var wasSignedIn by remember { mutableStateOf(false) }
    LaunchedEffect(loginState) {
        val signedIn = loginState is CloudLoginUiState.SignedIn
        if (signedIn && !wasSignedIn) {
            controller.refreshHome()
        }
        wasSignedIn = signedIn
    }

    val current = stack.last()
    BackHandler(enabled = stack.size > 1 || onRootBack != null) {
        when (current) {
            CloudPage.Home -> onRootBack?.invoke()
            is CloudPage.Search -> {
                controller.clearSearch()
                pop()
            }
            is CloudPage.Collection -> {
                controller.clearCollection()
                pop()
            }
            CloudPage.Login -> {
                controller.cancelLogin()
                pop()
            }
            is CloudPage.Comments -> {
                subpageController.clearComments()
                pop()
            }
            else -> pop()
        }
    }

    val snapshotProfile =
        homeState.snapshot?.account?.let { account ->
            if (account is CloudAccountState.SignedIn) account.profile else null
        }
    val displayProfile =
        snapshotProfile ?: (loginState as? CloudLoginUiState.SignedIn)?.profile

    Box(modifier = modifier.fillMaxSize().background(colorResource(R.color.page_background))) {
        when (val page = current) {
            CloudPage.Home ->
                CloudHomeScreen(
                    state = homeState,
                    preference = preference,
                    profile = displayProfile,
                    onSearch = { openSearch(null) },
                    onLogin = openLogin,
                    onRefresh = { scope.launch { controller.refreshHome() } },
                    onPreferenceChange = controller::setHomePreference,
                    onOpenCollection = { kind, id, title -> openCollection(kind, id, title) },
                    onOpenDaily = openDaily,
                    onOpenKeyword = { keyword -> openSearch(keyword) },
                    onOpenDiscover = openDiscover,
                    onOpenPlaylistSquare = openPlaylistSquare,
                    onOpenFm = openFm,
                    onOpenChartsArtists = openChartsArtists,
                    onOpenMyMusic = openMyMusic,
                    onOpenRadio = openRadio,
                    onOpenCloudDrive = openCloudDrive,
                    onOpenLikes = openLikes,
                    onOpenPlayRank = openPlayRank,
                    onOpenTrackActions = openTrackActions,
                    bottomContentPadding = bottomContentPadding,
                    onTrackPlay = onTrackPlay,
                    onRootBack = onRootBack,
                )
            is CloudPage.Search ->
                CloudSearchScreen(
                    state = searchState,
                    initialQuery = page.initialQuery,
                    onSearch = runSearch,
                    onBack = pop,
                    onOpenCollection = { kind, id, title -> openCollection(kind, id, title) },
                    onTrackPlay = onTrackPlay,
                    onOpenTrackActions = openTrackActions,
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.Login ->
                CloudLoginScreen(
                    state = loginState,
                    fallbackProfile = displayProfile,
                    onRequestLogin = controller::requestLogin,
                    onCancelLogin = controller::cancelLogin,
                    onWebLogin = openWebLogin,
                    onBack = pop,
                )
            CloudPage.WebLogin -> {
                if (authRepository != null) {
                    NeteaseWebViewLoginScreen(
                        auth = authRepository,
                        onBack = pop,
                        onSuccess = {
                            scope.launch { controller.refreshHome() }
                            pop()
                        },
                    )
                } else {
                    CloudStateCard(
                        title = "云音乐暂未接入",
                        message = "网页登录服务尚未接入，完成接入后即可使用账号登录。",
                        actionLabel = "返回",
                        onAction = pop,
                    )
                }
            }
            CloudPage.Daily ->
                CloudDailyScreen(
                    daily = homeState.snapshot?.dailyRecommendation,
                    profile = displayProfile,
                    onLogin = openLogin,
                    onTrackPlay = onTrackPlay,
                    onOpenTrackActions = openTrackActions,
                    onBack = pop,
                    bottomContentPadding = bottomContentPadding,
                )
            is CloudPage.Collection ->
                CloudCollectionScreen(
                    state = collectionState,
                    fallbackTitle = page.title,
                    onRetry = {
                        val request = collectionState.request
                        if (request != null) {
                            scope.launch { controller.loadCollection(request) }
                        } else {
                            scope.launch {
                                controller.loadCollection(
                                    CloudCollectionRequest(page.kind, page.id, page.title)
                                )
                            }
                        }
                    },
                    onTrackPlay = onTrackPlay,
                    onOpenTrackActions = openTrackActions,
                    onBack = pop,
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.Discover ->
                CloudDiscoverScreen(
                    controller = subpageController,
                    onBack = pop,
                    onOpenCollection = openCollection,
                    onOpenArtist = openArtist,
                    onOpenDaily = openDaily,
                    onOpenTrackActions = openTrackActions,
                    onTrackPlay = onTrackPlay,
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.PlaylistSquare ->
                CloudPlaylistSquareScreen(
                    controller = subpageController,
                    onBack = pop,
                    onOpenCollection = openCollection,
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.ChartsArtists ->
                CloudChartsArtistsScreen(
                    controller = subpageController,
                    onBack = pop,
                    onOpenCollection = openCollection,
                    onOpenArtist = openArtist,
                    bottomContentPadding = bottomContentPadding,
                )
            is CloudPage.Artist ->
                CloudArtistScreen(
                    artistId = page.id,
                    fallbackName = page.name,
                    controller = subpageController,
                    onBack = pop,
                    onOpenCollection = openCollection,
                    onOpenTrackActions = openTrackActions,
                    onTrackPlay = onTrackPlay,
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.MyMusic ->
                CloudMyMusicScreen(
                    controller = subpageController,
                    onBack = pop,
                    onLogin = openLogin,
                    onOpenCollection = openCollection,
                    onOpenArtist = openArtist,
                    onOpenLikes = openLikes,
                    onOpenCloudDrive = openCloudDrive,
                    onOpenPlayRank = openPlayRank,
                    onOpenTrackActions = openTrackActions,
                    onTrackPlay = onTrackPlay,
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.Likes ->
                CloudLikesScreen(
                    controller = subpageController,
                    onBack = pop,
                    onLogin = openLogin,
                    onOpenTrackActions = openTrackActions,
                    onTrackPlay = onTrackPlay,
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.CloudDrive ->
                CloudCloudDriveScreen(
                    controller = subpageController,
                    onBack = pop,
                    onLogin = openLogin,
                    onOpenTrackActions = openTrackActions,
                    onTrackPlay = onTrackPlay,
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.PlayRank ->
                CloudPlayRankScreen(
                    controller = subpageController,
                    onBack = pop,
                    onLogin = openLogin,
                    onOpenTrackActions = openTrackActions,
                    onTrackPlay = onTrackPlay,
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.Fm ->
                CloudFmScreen(
                    controller = subpageController,
                    onBack = pop,
                    onOpenTrackActions = openTrackActions,
                    onTrackPlay = onTrackPlay,
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.Radio ->
                CloudRadioScreen(
                    controller = subpageController,
                    onBack = pop,
                    onOpenTrackActions = openTrackActions,
                    onTrackPlay = onTrackPlay,
                    bottomContentPadding = bottomContentPadding,
                )
            is CloudPage.TrackActions ->
                CloudTrackActionsScreen(
                    track = page.track,
                    onBack = pop,
                    onPlay = onTrackPlay?.let { play -> { play(page.track); pop() } },
                    onComments = { openComments(page.track.id, page.track.title) },
                    onWiki = { openWiki(page.track.id, page.track.title) },
                    onMemory = { openMemory(page.track.id, page.track.title) },
                    bottomContentPadding = bottomContentPadding,
                )
            is CloudPage.Comments ->
                CloudCommentsScreen(
                    songId = page.songId,
                    songTitle = page.songTitle,
                    controller = subpageController,
                    onBack = pop,
                    bottomContentPadding = bottomContentPadding,
                )
            is CloudPage.Wiki ->
                CloudWikiScreen(
                    songId = page.songId,
                    songTitle = page.songTitle,
                    controller = subpageController,
                    onBack = pop,
                    onOpenMemory = { openMemory(page.songId, page.songTitle) },
                    bottomContentPadding = bottomContentPadding,
                )
            is CloudPage.Memory ->
                CloudMemoryScreen(
                    songId = page.songId,
                    songTitle = page.songTitle,
                    controller = subpageController,
                    onBack = pop,
                    bottomContentPadding = bottomContentPadding,
                )
        }
    }
}

@Composable
private fun CloudHomeScreen(
    state: CloudHomeUiState,
    preference: CloudHomePreference,
    profile: CloudUserProfile?,
    onSearch: () -> Unit,
    onLogin: () -> Unit,
    onRefresh: () -> Unit,
    onPreferenceChange: (CloudHomePreference) -> Unit,
    onOpenCollection: (CloudCollectionKind, String, String) -> Unit,
    onOpenDaily: () -> Unit,
    onOpenKeyword: (String) -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenPlaylistSquare: () -> Unit,
    onOpenFm: () -> Unit,
    onOpenChartsArtists: () -> Unit,
    onOpenMyMusic: () -> Unit,
    onOpenRadio: () -> Unit,
    onOpenCloudDrive: () -> Unit,
    onOpenLikes: () -> Unit,
    onOpenPlayRank: () -> Unit,
    onOpenTrackActions: (CloudTrack) -> Unit,
    bottomContentPadding: Dp,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    onRootBack: (() -> Unit)?,
) {
    val listState = rememberLazyListState()
    Column(modifier = Modifier.fillMaxSize()) {
        CloudTitleBar(title = "云音乐", onBack = onRootBack)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }
            item { CloudSearchEntry(onClick = onSearch) }
            item { CloudAccountRow(profile = profile, onClick = onLogin) }

            val entries = cloudHomeEntries()
            item(key = "home_entry_group_quick_nav") {
                CloudEntryGroup(
                    entries =
                        entries.map { entry ->
                            CloudEntryItem(
                                label = entry.label,
                                subtitle = entry.subtitle.orEmpty(),
                                onClick =
                                    when (entry.id) {
                                        CloudHomeEntryId.DailyRecommendation -> onOpenDaily
                                        CloudHomeEntryId.PlaylistSquare -> onOpenPlaylistSquare
                                        CloudHomeEntryId.Fm -> onOpenFm
                                        CloudHomeEntryId.ChartsArtists -> onOpenChartsArtists
                                        CloudHomeEntryId.Radio -> onOpenRadio
                                        CloudHomeEntryId.DiscoverMusic -> onOpenDiscover
                                        CloudHomeEntryId.MyMusic -> onOpenMyMusic
                                        CloudHomeEntryId.Likes -> onOpenLikes
                                        CloudHomeEntryId.CloudDrive -> onOpenCloudDrive
                                        CloudHomeEntryId.PlayRank -> onOpenPlayRank
                                    },
                            )
                        },
                )
            }
            item { CloudHomePreferenceSelector(preference = preference, onPreferenceChange = onPreferenceChange) }

            val snapshot = state.snapshot
            when (cloudHomeContentMode(state)) {
                CloudHomeContentMode.Loading ->
                    item { CloudLoadingRow("正在加载云音乐") }
                CloudHomeContentMode.Unavailable ->
                    item {
                        CloudStateCard(
                            title = "云音乐暂未接入",
                            message = state.notice?.message ?: "当前版本尚未连接网易云服务，本地音乐仍可正常使用。",
                            actionLabel = if (state.notice?.canRetry != false) "重试" else null,
                            onAction = onRefresh,
                        )
                    }
                CloudHomeContentMode.Error ->
                    item {
                        CloudStateCard(
                            title = "加载失败",
                            message = state.notice?.message ?: "请检查网络后重试。",
                            actionLabel = "重试",
                            onAction = onRefresh,
                        )
                    }
                CloudHomeContentMode.Content -> if (snapshot != null) {
                    if (state.refreshing) item { CloudLoadingRow("正在刷新云音乐") }
                    state.notice?.let { notice ->
                        item {
                            CloudNoticeBar(
                                message = notice.message,
                                actionLabel = if (notice.canRetry) "重试" else null,
                                onAction = if (notice.canRetry) onRefresh else null,
                            )
                        }
                    }
                    if (state.phase == CloudHomePhase.Unavailable) {
                        item { CloudNoticeBar(message = "云音乐服务暂未接入，以下为缓存或本地内容。") }
                    }
                    cloudHomeSections(preference).forEach { section ->
                        when (section) {
                            CloudHomeSection.RecentTracks -> {
                                item { CloudSectionHeader(title = "最近播放", subtitle = "按最近播放时间排序") }
                                if (snapshot.recentTracks.isEmpty()) {
                                    item {
                                        if (profile == null) {
                                            CloudStateCard(
                                                title = "登录后同步最近播放",
                                                message = "登录云音乐并开始收听，记录会出现在这里。",
                                                actionLabel = "去登录",
                                                onAction = onLogin,
                                            )
                                        } else {
                                            CloudStateCard("还没有最近播放", "开始收听云音乐后，记录会出现在这里。")
                                        }
                                    }
                                } else {
                                    items(snapshot.recentTracks) { track ->
                                        CloudTrackRow(
                                            track,
                                            onClick = onTrackPlay?.let { play -> { play(track) } },
                                            onTrackMore = { onOpenTrackActions(track) },
                                        )
                                    }
                                }
                            }
                            CloudHomeSection.DailyRecommendation -> {
                                val daily = snapshot.dailyRecommendation
                                item {
                                    CloudSectionHeader(
                                        title = "每日歌曲推荐",
                                        subtitle = daily?.dateLabel,
                                        actionLabel = "查看全部",
                                        onAction = onOpenDaily,
                                    )
                                }
                                if (daily == null || daily.tracks.isEmpty()) {
                                    item {
                                        if (profile == null) {
                                            CloudStateCard(
                                                title = "登录后查看每日推荐",
                                                message = "每日推荐根据你的音乐口味生成，登录云音乐账号后即可查看。",
                                                actionLabel = "去登录",
                                                onAction = onLogin,
                                            )
                                        } else {
                                            CloudStateCard("暂无每日推荐", "每日推荐随日期更新，稍后再来看看。")
                                        }
                                    }
                                } else {
                                    item {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(daily.tracks) { track ->
                                                CloudTrackCard(
                                                    track,
                                                    onClick = onTrackPlay?.let { play -> { play(track) } },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            CloudHomeSection.RecentCollections -> {
                                item { CloudSectionHeader(title = "我的歌单与专辑", subtitle = "最近打开") }
                                if (snapshot.recentCollections.isEmpty()) {
                                    item {
                                        if (profile == null) {
                                            CloudStateCard(
                                                title = "登录后同步我的歌单",
                                                message = "登录云音乐后同步歌单与专辑。",
                                                actionLabel = "去登录",
                                                onAction = onLogin,
                                            )
                                        } else {
                                            CloudStateCard("还没有收藏内容", "打开歌单或专辑后会出现在这里。")
                                        }
                                    }
                                } else {
                                    item {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(snapshot.recentCollections) { collection ->
                                                CloudCollectionRow(
                                                    collection = collection,
                                                    modifier = Modifier.width(240.dp),
                                                    onClick = { onOpenCollection(collection.kind, collection.id, collection.title) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            CloudHomeSection.Explore -> {
                                item { CloudSectionHeader(title = "推荐歌单", subtitle = "分类与推荐") }
                                if (snapshot.exploreKeywords.isEmpty() && snapshot.recommendedPlaylists.isEmpty()) {
                                    item {
                                        if (profile == null) {
                                            CloudStateCard(
                                                title = "登录后查看推荐",
                                                message = "登录云音乐后同步推荐歌单与分类。",
                                                actionLabel = "去登录",
                                                onAction = onLogin,
                                            )
                                        } else {
                                            CloudStateCard("暂无推荐内容", "稍后再来看看推荐歌单与分类。")
                                        }
                                    }
                                } else {
                                    if (snapshot.exploreKeywords.isNotEmpty()) {
                                        item {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(snapshot.exploreKeywords) { keyword ->
                                                    CloudKeywordChip(keyword, onClick = { onOpenKeyword(keyword) })
                                                }
                                            }
                                        }
                                    }
                                    if (snapshot.recommendedPlaylists.isNotEmpty()) {
                                        item {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(snapshot.recommendedPlaylists) { collection ->
                                                    CloudCollectionRow(
                                                        collection = collection,
                                                        modifier = Modifier.width(240.dp),
                                                        onClick = {
                                                            onOpenCollection(collection.kind, collection.id, collection.title)
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                CloudHomeContentMode.Empty ->
                    item {
                        CloudStateCard(
                            title = "暂无内容",
                            message = "登录云音乐后查看推荐与最近播放。",
                            actionLabel = "重试",
                            onAction = onRefresh,
                        )
                    }
            }
        }
    }
}

@Composable
private fun CloudHomeEntryGroupHeader(label: String) {
    BasicText(
        text = label,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp, start = 2.dp),
        style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
private fun CloudSearchScreen(
    state: CloudSearchUiState,
    initialQuery: String?,
    onSearch: (String) -> Unit,
    onBack: () -> Unit,
    onOpenCollection: (CloudCollectionKind, String, String) -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    onOpenTrackActions: (CloudTrack) -> Unit,
    bottomContentPadding: Dp,
) {
    var query by remember(initialQuery) { mutableStateOf(initialQuery.orEmpty()) }
    LaunchedEffect(initialQuery) {
        if (!initialQuery.isNullOrBlank()) {
            onSearch(initialQuery)
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        CloudTitleBar(title = "搜索", onBack = onBack)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colorResource(R.color.surface_raised))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    BasicText(
                        text = "搜索歌曲、歌手、歌单",
                        style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 14.sp),
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp),
                    cursorBrush = SolidColor(colorResource(R.color.playing_red)),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(8.dp))
            CloudFillButton(
                label = "搜索",
                onClick = { if (query.isNotBlank()) onSearch(query) },
                enabled = query.isNotBlank(),
                modifier = Modifier.height(42.dp),
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (state.phase) {
                CloudSearchPhase.Idle ->
                    item { CloudStateCard("搜索云音乐", "输入歌曲、歌手、歌单名称开始搜索。") }
                CloudSearchPhase.Loading -> item { CloudLoadingRow("正在搜索") }
                CloudSearchPhase.Error, CloudSearchPhase.Unavailable -> {
                    val isError = state.phase == CloudSearchPhase.Error
                    item {
                        CloudStateCard(
                            title = if (isError) "搜索失败" else "搜索暂不可用",
                            message = state.message ?: if (isError) "请稍后重试。" else "云音乐服务尚未接入，完成接入后即可搜索。",
                            actionLabel = "重试",
                            onAction = { onSearch(state.query.ifBlank { query }) },
                        )
                    }
                }
                CloudSearchPhase.Success -> {
                    val results = state.results
                    state.message?.let { message ->
                        item {
                            CloudNoticeBar(
                                message = message,
                                actionLabel = "重试",
                                onAction = { onSearch(state.query.ifBlank { query }) },
                            )
                        }
                    }
                    if (results == null || results.isEmpty) {
                        item { CloudStateCard("没有找到结果", "换个关键词试试。", actionLabel = "重试", onAction = { onSearch(state.query.ifBlank { query }) }) }
                    } else {
                        if (results.tracks.isNotEmpty()) {
                            item { CloudSectionHeader(title = "歌曲", subtitle = "${results.tracks.size} 首") }
                            itemsIndexed(results.tracks) { index, track ->
                                CloudTrackRow(
                                    track,
                                    index = index + 1,
                                    onClick = onTrackPlay?.let { play -> { play(track) } },
                                    onTrackMore = { onOpenTrackActions(track) },
                                )
                            }
                        }
                        if (results.playlists.isNotEmpty()) {
                            item { CloudSectionHeader(title = "歌单", subtitle = "${results.playlists.size} 个") }
                            items(results.playlists) { collection ->
                                CloudCollectionRow(collection) {
                                    onOpenCollection(collection.kind, collection.id, collection.title)
                                }
                            }
                        }
                        if (results.albums.isNotEmpty()) {
                            item { CloudSectionHeader(title = "专辑", subtitle = "${results.albums.size} 张") }
                            items(results.albums) { collection ->
                                CloudCollectionRow(collection) {
                                    onOpenCollection(collection.kind, collection.id, collection.title)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudLoginScreen(
    state: CloudLoginUiState,
    fallbackProfile: CloudUserProfile?,
    onRequestLogin: () -> Unit,
    onCancelLogin: () -> Unit,
    onWebLogin: (() -> Unit)?,
    onBack: () -> Unit,
) {
    DisposableEffect(Unit) {
        onDispose { onCancelLogin() }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        CloudTitleBar(title = "登录云音乐", onBack = onBack)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state) {
                CloudLoginUiState.Unavailable -> {
                    CloudStateCard(
                        title = "云音乐暂未接入",
                        message = "登录服务尚未接入，完成接入后即可扫码登录。",
                        actionLabel = "返回",
                        onAction = onBack,
                    )
                    fallbackProfile?.let { CloudAccountRow(profile = it) }
                }
                CloudLoginUiState.SignedOut -> {
                    CloudStateCard("扫码登录", "使用云音乐 App 扫描下方的二维码登录。")
                    CloudFillButton("获取登录二维码", onRequestLogin, modifier = Modifier.fillMaxWidth())
                    if (onWebLogin != null) {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CloudTextButton("使用网页登录", onWebLogin)
                        }
                    }
                }
                CloudLoginUiState.Loading -> {
                    CloudLoadingRow("正在获取登录二维码")
                    CloudFillButton("请稍候", onClick = {}, modifier = Modifier.fillMaxWidth(), enabled = false)
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CloudTextButton("取消", onCancelLogin)
                    }
                }
                is CloudLoginUiState.QrReady -> {
                    val bitmap =
                        remember(state) {
                            state.imagePng?.let { bytes ->
                                runCatching {
                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                }.getOrNull()
                            }
                        }
                    Box(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colorResource(R.color.surface_raised)).padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = "登录二维码",
                                modifier = Modifier.size(220.dp),
                                contentScale = ContentScale.Fit,
                            )
                        } else {
                            val matrix = remember(state.content) { CloudQrEncoder.encode(state.content) }
                            if (matrix != null) {
                                CloudQrCode(
                                    matrix = matrix,
                                    contentDescription = "登录二维码",
                                    modifier = Modifier.size(220.dp).clip(RoundedCornerShape(8.dp)),
                                )
                            } else {
                                BasicText(
                                    text = "二维码内容过长，无法生成",
                                    style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 13.sp),
                                )
                            }
                        }
                    }
                    BasicText(
                        text = state.hint ?: "打开云音乐 App，扫一扫登录",
                        modifier = Modifier.fillMaxWidth(),
                        style = TextStyle(
                            color = colorResource(R.color.text_primary),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        ),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        CloudTextButton("刷新二维码", onRequestLogin)
                        CloudTextButton("取消登录", onCancelLogin)
                    }
                }
                is CloudLoginUiState.SignedIn -> {
                    CloudAccountRow(profile = state.profile)
                    CloudStateCard("已登录云音乐", "当前账号：${state.profile.nickname}")
                }
                is CloudLoginUiState.Error -> {
                    CloudStateCard(
                        title = "登录失败",
                        message = state.message,
                        actionLabel = "重新获取二维码",
                        onAction = onRequestLogin,
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudDailyScreen(
    daily: CloudDailyRecommendation?,
    profile: CloudUserProfile?,
    onLogin: () -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    onOpenTrackActions: (CloudTrack) -> Unit,
    onBack: () -> Unit,
    bottomContentPadding: Dp,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        CloudTitleBar(title = "每日推荐", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (daily == null || daily.tracks.isEmpty()) {
                if (profile == null) {
                    item {
                        CloudStateCard(
                            title = "登录后查看每日推荐",
                            message = "每日推荐根据你的音乐口味生成，登录网易云音乐账号后即可查看。",
                            actionLabel = "去登录",
                            onAction = onLogin,
                        )
                    }
                } else {
                    item { CloudStateCard("暂无每日推荐", "每日推荐随日期更新，稍后再来看看。") }
                }
            } else {
                item {
                    Column {
                        BasicText(
                            text = daily.dateLabel ?: "今日推荐",
                            style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                        )
                        if (!daily.summary.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            BasicText(
                                text = daily.summary,
                                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp),
                            )
                        }
                    }
                }
                itemsIndexed(daily.tracks) { index, track ->
                    CloudTrackRow(
                        track,
                        index = index + 1,
                        onClick = onTrackPlay?.let { play -> { play(track) } },
                        onTrackMore = { onOpenTrackActions(track) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudCollectionScreen(
    state: CloudCollectionUiState,
    fallbackTitle: String,
    onRetry: () -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    onOpenTrackActions: (CloudTrack) -> Unit,
    onBack: () -> Unit,
    bottomContentPadding: Dp,
) {
    val title = state.detail?.collection?.title ?: state.request?.fallbackTitle ?: fallbackTitle
    Column(modifier = Modifier.fillMaxSize()) {
        CloudTitleBar(title = title, onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (state.phase) {
                CloudCollectionPhase.Idle, CloudCollectionPhase.Loading ->
                    item { CloudLoadingRow("正在加载内容") }
                CloudCollectionPhase.Unavailable ->
                    item {
                        CloudStateCard(
                            title = "内容暂不可用",
                            message = state.message ?: "云音乐服务尚未接入，完成接入后可查看歌单与专辑。",
                            actionLabel = "重试",
                            onAction = onRetry,
                        )
                    }
                CloudCollectionPhase.Error ->
                    item {
                        CloudStateCard(
                            title = "加载失败",
                            message = state.message ?: "请稍后重试。",
                            actionLabel = "重试",
                            onAction = onRetry,
                        )
                    }
                CloudCollectionPhase.Success -> {
                    val detail = state.detail
                    if (detail == null) {
                        item {
                            CloudStateCard(
                                title = "暂无内容",
                                message = state.message ?: "内容为空。",
                                actionLabel = "重试",
                                onAction = onRetry,
                            )
                        }
                    } else {
                        state.message?.let { message ->
                            item { CloudNoticeBar(message = message, actionLabel = "重试", onAction = onRetry) }
                        }
                        item {
                            Column {
                                BasicText(
                                    text = detail.collection.kind.label,
                                    style = TextStyle(color = colorResource(R.color.playing_red), fontSize = 12.sp),
                                )
                                Spacer(Modifier.height(4.dp))
                                BasicText(
                                    text = detail.collection.title,
                                    style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 20.sp, fontWeight = FontWeight.Medium),
                                )
                                Spacer(Modifier.height(4.dp))
                                BasicText(
                                    text = listOfNotNull(
                                        cloudCollectionSubtitle(detail.collection),
                                        detail.totalTrackCount?.let { "共 $it 首" },
                                    ).joinToString(" · "),
                                    style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!detail.description.isNullOrBlank()) {
                            item {
                                BasicText(
                                    text = detail.description,
                                    style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 13.sp, lineHeight = 19.sp),
                                )
                            }
                        }
                        if (detail.tracks.isEmpty()) {
                            item { CloudStateCard("暂无歌曲", "这个内容暂时没有可显示的歌曲。") }
                        } else {
                            itemsIndexed(detail.tracks) { index, track ->
                                CloudTrackRow(
                                    track,
                                    index = index + 1,
                                    onClick = onTrackPlay?.let { play -> { play(track) } },
                                    onTrackMore = { onOpenTrackActions(track) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
