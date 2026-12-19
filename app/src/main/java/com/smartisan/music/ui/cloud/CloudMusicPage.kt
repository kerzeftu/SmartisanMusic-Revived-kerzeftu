package com.smartisan.music.ui.cloud

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import kotlinx.coroutines.launch

/** In-page destinations of the CloudMusic tab; no new navigation destinations are added to the bottom bar. */
private sealed interface CloudPage {
    data object Home : CloudPage

    data class Search(val initialQuery: String? = null) : CloudPage

    data object Login : CloudPage

    data object Daily : CloudPage

    data class Collection(val kind: CloudCollectionKind, val id: String, val title: String) : CloudPage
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
    val preferenceStore = remember(context) { SharedPreferencesCloudHomePreferenceStore(context.applicationContext) }
    val controller = remember(source, preferenceStore) { CloudMusicController(source, preferenceStore) }
    val scope = rememberCoroutineScope()

    val homeState by controller.homeState.collectAsState()
    val searchState by controller.searchState.collectAsState()
    val collectionState by controller.collectionState.collectAsState()
    val preference by controller.preference.collectAsState()
    val loginState by controller.loginState.collectAsState()

    val stack = remember { mutableStateListOf<CloudPage>(CloudPage.Home) }
    val pop = { stack.removeAt(stack.lastIndex); Unit }
    val openSearch: (String?) -> Unit = { query ->
        stack.add(CloudPage.Search(query))
        Unit
    }
    val openLogin: () -> Unit = {
        stack.add(CloudPage.Login)
        Unit
    }
    val openDaily: () -> Unit = {
        stack.add(CloudPage.Daily)
        Unit
    }
    val openCollection: (CloudCollectionKind, String, String) -> Unit = { kind, id, title ->
        stack.add(CloudPage.Collection(kind, id, title))
        scope.launch { controller.loadCollection(CloudCollectionRequest(kind, id, title)) }
        Unit
    }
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
            CloudPage.Daily -> pop()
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
                    bottomContentPadding = bottomContentPadding,
                )
            CloudPage.Login ->
                CloudLoginScreen(
                    state = loginState,
                    fallbackProfile = displayProfile,
                    onRequestLogin = controller::requestLogin,
                    onCancelLogin = controller::cancelLogin,
                    onBack = pop,
                )
            CloudPage.Daily ->
                CloudDailyScreen(
                    daily = homeState.snapshot?.dailyRecommendation,
                    onTrackPlay = onTrackPlay,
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
            item { CloudHomePreferenceSelector(preference = preference, onPreferenceChange = onPreferenceChange) }

            val snapshot = state.snapshot
            when {
                state.phase == CloudHomePhase.Loading && snapshot == null ->
                    item { CloudLoadingRow("正在加载云音乐") }
                state.phase == CloudHomePhase.Unavailable && snapshot == null ->
                    item {
                        CloudStateCard(
                            title = "云音乐暂未接入",
                            message = state.notice?.message ?: "当前版本尚未连接网易云服务，本地音乐仍可正常使用。",
                            actionLabel = if (state.notice?.canRetry != false) "重试" else null,
                            onAction = onRefresh,
                        )
                    }
                state.phase == CloudHomePhase.Error && snapshot == null ->
                    item {
                        CloudStateCard(
                            title = "加载失败",
                            message = state.notice?.message ?: "请检查网络后重试。",
                            actionLabel = "重试",
                            onAction = onRefresh,
                        )
                    }
                snapshot != null -> {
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
                                    item { CloudStateCard("还没有最近播放", "登录云音乐并开始收听，记录会出现在这里。") }
                                } else {
                                    items(snapshot.recentTracks) { track ->
                                        CloudTrackRow(track, onClick = onTrackPlay?.let { play -> { play(track) } })
                                    }
                                }
                            }
                            CloudHomeSection.DailyRecommendation -> {
                                val daily = snapshot.dailyRecommendation
                                item {
                                    CloudSectionHeader(
                                        title = "每日推荐",
                                        subtitle = daily?.dateLabel,
                                        actionLabel = "查看全部",
                                        onAction = onOpenDaily,
                                    )
                                }
                                if (daily == null || daily.tracks.isEmpty()) {
                                    item { CloudStateCard("暂无每日推荐", "每日推荐随日期更新，稍后再来看看。") }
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
                                    item { CloudStateCard("还没有收藏内容", "登录云音乐后同步歌单与专辑。") }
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
                                item { CloudSectionHeader(title = "探索", subtitle = "推荐分类与歌单") }
                                if (snapshot.exploreKeywords.isEmpty() && snapshot.recommendedPlaylists.isEmpty()) {
                                    item { CloudStateCard("暂无探索内容", "接入云音乐后展示推荐分类。") }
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
                                    items(snapshot.recommendedPlaylists) { collection ->
                                        CloudCollectionRow(
                                            collection = collection,
                                            onClick = { onOpenCollection(collection.kind, collection.id, collection.title) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                else ->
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
private fun CloudSearchScreen(
    state: CloudSearchUiState,
    initialQuery: String?,
    onSearch: (String) -> Unit,
    onBack: () -> Unit,
    onOpenCollection: (CloudCollectionKind, String, String) -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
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
                            items(results.tracks) { track ->
                                CloudTrackRow(track, onClick = onTrackPlay?.let { play -> { play(track) } })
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
                    fallbackProfile?.let { CloudAccountRow(profile = it, onClick = {}) }
                }
                CloudLoginUiState.SignedOut -> {
                    CloudStateCard("扫码登录", "使用云音乐 App 扫描下方的二维码登录。")
                    CloudFillButton("获取登录二维码", onRequestLogin, modifier = Modifier.fillMaxWidth())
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
                    CloudAccountRow(profile = state.profile, onClick = {})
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
    onTrackPlay: ((CloudTrack) -> Unit)?,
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
                item { CloudStateCard("暂无每日推荐", "每日推荐随日期更新，稍后再来看看。") }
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
                items(daily.tracks) { track ->
                    CloudTrackRow(track, onClick = onTrackPlay?.let { play -> { play(track) } })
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
                            items(detail.tracks) { track ->
                                CloudTrackRow(track, onClick = onTrackPlay?.let { play -> { play(track) } })
                            }
                        }
                    }
                }
            }
        }
    }
}
