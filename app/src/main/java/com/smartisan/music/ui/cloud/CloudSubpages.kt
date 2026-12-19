package com.smartisan.music.ui.cloud

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import kotlinx.coroutines.launch

internal val CloudPlaylistSquareCategories: List<String> =
    listOf(
        "推荐",
        "华语",
        "欧美",
        "日语",
        "韩语",
        "流行",
        "摇滚",
        "民谣",
        "电子",
        "说唱",
        "轻音乐",
        "爵士",
        "古典",
        "影视原声",
        "游戏",
        "动漫",
    )

@Composable
private fun CloudSubpageScaffold(
    title: String,
    onBack: () -> Unit,
    bottomContentPadding: Dp,
    content: LazyListScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        CloudTitleBar(title = title, onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
        }
    }
}

/**
 * Renders the shared loading / error / unavailable / empty states of a [CloudResourceUiState] page and
 * delegates the loaded content to [content]. Loaded data is kept visible while a refresh runs or fails.
 */
private fun <T> LazyListScope.cloudResourceStateItems(
    state: CloudResourceUiState<T>,
    loadingText: String,
    emptyTitle: String,
    emptyMessage: String,
    onRetry: () -> Unit,
    onLogin: (() -> Unit)? = null,
    emptyCheck: (T) -> Boolean,
    content: LazyListScope.(T) -> Unit,
) {
    val data = state.data
    when {
        data != null -> {
            if (state.refreshing) {
                item { CloudLoadingRow(loadingText) }
            }
            state.message?.let { message ->
                item { CloudNoticeBar(message = message, actionLabel = "重试", onAction = onRetry) }
            }
            if (emptyCheck(data)) {
                item { CloudStateCard(title = emptyTitle, message = emptyMessage, actionLabel = "刷新", onAction = onRetry) }
            } else {
                content(data)
            }
        }
        state.phase == CloudResourcePhase.Loading || state.phase == CloudResourcePhase.Idle ->
            item { CloudLoadingRow(loadingText) }
        state.phase == CloudResourcePhase.Unavailable ->
            item {
                CloudStateCard(
                    title = "功能暂未接入",
                    message = "该页面依赖的云音乐服务尚未接入或暂不可用，请稍后重试。",
                    actionLabel = "重试",
                    onAction = onRetry,
                )
            }
        else -> {
            item {
                CloudStateCard(
                    title = "加载失败",
                    message = state.message ?: "请检查网络后重试。",
                    actionLabel = "重试",
                    onAction = onRetry,
                )
            }
            if (onLogin != null && state.message?.contains("登录") == true) {
                item { CloudFillButton(label = "去登录", onClick = onLogin, modifier = Modifier.fillMaxWidth()) }
            }
        }
    }
}

private fun LazyListScope.cloudTrackItems(
    tracks: List<CloudTrack>,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    onTrackMore: ((CloudTrack) -> Unit)?,
    showIndex: Boolean = false,
) {
    itemsIndexed(tracks) { index, track ->
        CloudTrackRow(
            track = track,
            onClick = onTrackPlay?.let { play -> { play(track) } },
            onTrackMore = onTrackMore?.let { more -> { more(track) } },
            index = if (showIndex) index + 1 else null,
        )
    }
}

private fun LazyListScope.cloudCollectionItems(
    collections: List<CloudCollection>,
    onOpen: (CloudCollection) -> Unit,
) {
    items(collections) { collection ->
        CloudCollectionRow(collection = collection, onClick = { onOpen(collection) })
    }
}

@Composable
private fun CloudBannerCard(banner: CloudBanner, onClick: () -> Unit) {
    val targetLabel =
        when (banner.target) {
            CloudBannerTarget.Playlist -> "查看歌单"
            CloudBannerTarget.Album -> "查看专辑"
            CloudBannerTarget.Artist -> "查看歌手"
            null -> null
        }
    val clickable = targetLabel != null && banner.targetId != null
    Row(
        modifier =
            Modifier
                .width(250.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colorResource(R.color.surface_raised))
                .then(if (clickable) Modifier.cloudClickable(onClick = onClick) else Modifier)
                .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CloudArtworkPlaceholder(size = 40.dp)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = banner.title,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (targetLabel != null && clickable) {
                Spacer(Modifier.height(2.dp))
                BasicText(text = targetLabel, style = TextStyle(color = colorResource(R.color.playing_red), fontSize = 11.sp))
            }
        }
    }
}

@Composable
private fun CloudToplistRow(toplist: CloudToplist, onClick: () -> Unit) {
    val subtitle =
        listOfNotNull(
            toplist.subtitle?.takeIf { it.isNotBlank() },
            toplist.trackCount?.let { "$it 首" },
            toplist.previewTracks.takeIf { it.isNotEmpty() }?.joinToString(" / "),
        ).joinToString(" · ").ifBlank { "榜单歌单" }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colorResource(R.color.surface_raised))
                .cloudClickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CloudArtworkPlaceholder(size = 44.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = toplist.title,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = subtitle,
                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CloudArtistRow(artist: CloudArtistSummary, onClick: () -> Unit) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colorResource(R.color.surface_raised))
                .cloudClickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CloudAccountAvatar(initial = artist.name.trim().firstOrNull()?.toString() ?: "歌", size = 40.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = artist.name,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = "查看歌曲与专辑",
                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CloudCategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    BasicText(
        text = label,
        modifier =
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(colorResource(if (selected) R.color.playing_red else R.color.surface_raised))
                .cloudClickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        style =
            TextStyle(
                color = if (selected) Color.White else colorResource(R.color.text_primary),
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            ),
        maxLines = 1,
    )
}

@Composable
private fun CloudInfoRow(label: String, value: String) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colorResource(R.color.surface_raised))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (label.isNotBlank()) {
            BasicText(
                text = label,
                modifier = Modifier.width(76.dp),
                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
            )
        }
        BasicText(
            text = value,
            modifier = Modifier.weight(1f),
            style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 13.sp, lineHeight = 18.sp),
        )
    }
}

@Composable
private fun CloudActionRow(label: String, subtitle: String? = null, onClick: (() -> Unit)?) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colorResource(R.color.surface_raised))
                .then(if (onClick != null) Modifier.cloudClickable(onClick = onClick) else Modifier)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = label,
                style = TextStyle(
                    color = colorResource(if (onClick != null) R.color.text_primary else R.color.text_tertiary),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = subtitle,
                    style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onClick != null) {
            BasicText(
                text = "›",
                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 18.sp),
            )
        }
    }
}

@Composable
private fun CloudCollectionHeader(detail: CloudCollectionDetail) {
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
            text =
                listOfNotNull(
                    cloudCollectionSubtitle(detail.collection),
                    detail.totalTrackCount?.let { "共 $it 首" },
                ).joinToString(" · "),
            style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!detail.description.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = detail.description,
                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 13.sp, lineHeight = 19.sp),
            )
        }
    }
}

@Composable
internal fun CloudDiscoverScreen(
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onOpenCollection: (CloudCollectionKind, String, String) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onOpenDaily: () -> Unit,
    onOpenTrackActions: (CloudTrack) -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    bottomContentPadding: Dp,
) {
    val state by controller.discover.collectAsState()
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = {
        scope.launch { controller.loadDiscover(forceRefresh = true) }
        Unit
    }
    LaunchedEffect(Unit) { controller.loadDiscover() }
    CloudSubpageScaffold(title = "发现音乐", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载发现内容",
            emptyTitle = "暂无推荐内容",
            emptyMessage = "稍后再来看看，或刷新重试。",
            onRetry = retry,
            emptyCheck = { it.isEmpty },
        ) { snapshot ->
            if (snapshot.banners.isNotEmpty()) {
                item { CloudSectionHeader(title = "推荐焦点") }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(snapshot.banners) { banner ->
                            CloudBannerCard(
                                banner = banner,
                                onClick = {
                                    val id = banner.targetId
                                    val target = banner.target
                                    if (id != null && target != null) {
                                        when (target) {
                                            CloudBannerTarget.Playlist ->
                                                onOpenCollection(CloudCollectionKind.Playlist, id, banner.title)
                                            CloudBannerTarget.Album ->
                                                onOpenCollection(CloudCollectionKind.Album, id, banner.title)
                                            CloudBannerTarget.Artist -> onOpenArtist(id, banner.title)
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
            if (snapshot.dailyTracks.isNotEmpty()) {
                item {
                    CloudSectionHeader(
                        title = "每日歌曲",
                        subtitle = "根据你的口味推荐",
                        actionLabel = "查看全部",
                        onAction = onOpenDaily,
                    )
                }
                cloudTrackItems(snapshot.dailyTracks.take(6), onTrackPlay, onOpenTrackActions)
            }
            if (snapshot.recommendedPlaylists.isNotEmpty()) {
                item { CloudSectionHeader(title = "推荐歌单", subtitle = "${snapshot.recommendedPlaylists.size} 个") }
                cloudCollectionItems(snapshot.recommendedPlaylists) { collection ->
                    onOpenCollection(CloudCollectionKind.Playlist, collection.id, collection.title)
                }
            }
            if (snapshot.newAlbums.isNotEmpty()) {
                item { CloudSectionHeader(title = "新碟上架", subtitle = "${snapshot.newAlbums.size} 张") }
                cloudCollectionItems(snapshot.newAlbums) { collection ->
                    onOpenCollection(collection.kind, collection.id, collection.title)
                }
            }
            if (snapshot.toplists.isNotEmpty()) {
                item { CloudSectionHeader(title = "排行榜", subtitle = "${snapshot.toplists.size} 个榜单") }
                items(snapshot.toplists) { toplist ->
                    CloudToplistRow(toplist) {
                        onOpenCollection(CloudCollectionKind.Playlist, toplist.id, toplist.title)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CloudPlaylistSquareScreen(
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onOpenCollection: (CloudCollectionKind, String, String) -> Unit,
    bottomContentPadding: Dp,
) {
    val state by controller.playlistSquare.collectAsState()
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable { mutableStateOf(CloudPlaylistSquareCategories.first()) }
    val retry: () -> Unit = {
        scope.launch { controller.loadPlaylistSquare(selected, forceRefresh = true) }
        Unit
    }
    LaunchedEffect(selected) { controller.loadPlaylistSquare(selected) }
    CloudSubpageScaffold(title = "歌单广场", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CloudPlaylistSquareCategories) { category ->
                    CloudCategoryChip(
                        label = category,
                        selected = category == selected,
                        onClick = {
                            if (category != selected) {
                                selected = category
                            }
                        },
                    )
                }
            }
        }
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载歌单",
            emptyTitle = "暂无歌单",
            emptyMessage = "“$selected”分类暂时没有可显示的歌单。",
            onRetry = retry,
            emptyCheck = { it.playlists.isEmpty() },
        ) { snapshot ->
            cloudCollectionItems(snapshot.playlists) { collection ->
                onOpenCollection(CloudCollectionKind.Playlist, collection.id, collection.title)
            }
        }
    }
}

@Composable
internal fun CloudChartsArtistsScreen(
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onOpenCollection: (CloudCollectionKind, String, String) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    bottomContentPadding: Dp,
) {
    val state by controller.chartsArtists.collectAsState()
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = {
        scope.launch { controller.loadChartsArtists(forceRefresh = true) }
        Unit
    }
    LaunchedEffect(Unit) { controller.loadChartsArtists() }
    CloudSubpageScaffold(title = "榜单歌手", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载榜单与歌手",
            emptyTitle = "暂无榜单与歌手",
            emptyMessage = "稍后再来看看，或刷新重试。",
            onRetry = retry,
            emptyCheck = { it.isEmpty },
        ) { snapshot ->
            if (snapshot.toplists.isNotEmpty()) {
                item { CloudSectionHeader(title = "排行榜", subtitle = "官方榜单") }
                items(snapshot.toplists) { toplist ->
                    CloudToplistRow(toplist) {
                        onOpenCollection(CloudCollectionKind.Playlist, toplist.id, toplist.title)
                    }
                }
            }
            if (snapshot.artists.isNotEmpty()) {
                item { CloudSectionHeader(title = "热门歌手", subtitle = "${snapshot.artists.size} 位") }
                items(snapshot.artists) { artist ->
                    CloudArtistRow(artist) { onOpenArtist(artist.id, artist.name) }
                }
            }
        }
    }
}

@Composable
internal fun CloudArtistScreen(
    artistId: String,
    fallbackName: String,
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onOpenCollection: (CloudCollectionKind, String, String) -> Unit,
    onOpenTrackActions: (CloudTrack) -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    bottomContentPadding: Dp,
) {
    val state by controller.artist.collectAsState()
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = {
        scope.launch { controller.loadArtist(artistId) }
        Unit
    }
    LaunchedEffect(artistId) { controller.loadArtist(artistId) }
    CloudSubpageScaffold(
        title = state.data?.name ?: fallbackName,
        onBack = onBack,
        bottomContentPadding = bottomContentPadding,
    ) {
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载歌手",
            emptyTitle = "暂无歌手信息",
            emptyMessage = "这个歌手暂时没有可显示的内容。",
            onRetry = retry,
            emptyCheck = { artist ->
                artist.topSongs.isEmpty() && artist.albums.isEmpty() && artist.briefDescription.isNullOrBlank()
            },
        ) { artist ->
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CloudAccountAvatar(
                        initial = artist.name.trim().firstOrNull()?.toString() ?: "歌",
                        size = 56.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = artist.name,
                            style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 18.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (artist.alias.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            BasicText(
                                text = artist.alias.joinToString(" / "),
                                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val stats =
                            listOfNotNull(
                                artist.musicCount?.let { "单曲 $it" },
                                artist.albumCount?.let { "专辑 $it" },
                                artist.fansCount?.let { "粉丝 $it" },
                            ).joinToString(" · ")
                        if (stats.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            BasicText(
                                text = stats,
                                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            artist.briefDescription?.takeIf { it.isNotBlank() }?.let { description ->
                item { CloudStateCard(title = "歌手简介", message = description) }
            }
            if (artist.topSongs.isNotEmpty()) {
                item { CloudSectionHeader(title = "热门歌曲", subtitle = "${artist.topSongs.size} 首") }
                cloudTrackItems(artist.topSongs, onTrackPlay, onOpenTrackActions)
            }
            if (artist.albums.isNotEmpty()) {
                item { CloudSectionHeader(title = "专辑", subtitle = "${artist.albums.size} 张") }
                cloudCollectionItems(artist.albums) { collection ->
                    onOpenCollection(CloudCollectionKind.Album, collection.id, collection.title)
                }
            }
        }
    }
}

@Composable
internal fun CloudMyMusicScreen(
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onOpenCollection: (CloudCollectionKind, String, String) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onOpenLikes: () -> Unit,
    onOpenCloudDrive: () -> Unit,
    onOpenPlayRank: () -> Unit,
    onOpenTrackActions: (CloudTrack) -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    bottomContentPadding: Dp,
) {
    val state by controller.myMusic.collectAsState()
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = {
        scope.launch { controller.loadMyMusic(forceRefresh = true) }
        Unit
    }
    LaunchedEffect(Unit) { controller.loadMyMusic() }
    CloudSubpageScaffold(title = "我的云音乐", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载我的音乐",
            emptyTitle = "资料库暂无内容",
            emptyMessage = "登录后同步的歌单、专辑与歌曲会出现在这里。",
            onRetry = retry,
            onLogin = onLogin,
            emptyCheck = { it.isEmpty && it.profile == null },
        ) { library ->
            library.profile?.let { profile ->
                item { CloudAccountRow(profile = profile) }
            }
            item {
                CloudSectionHeader(title = "快捷入口")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CloudKeywordChip(label = "喜欢歌曲", onClick = onOpenLikes)
                    CloudKeywordChip(label = "云盘", onClick = onOpenCloudDrive)
                    CloudKeywordChip(label = "听歌排行", onClick = onOpenPlayRank)
                }
            }
            if (library.isEmpty) {
                item { CloudStateCard(title = "资料库暂无内容", message = "登录后同步的歌单、专辑与歌曲会出现在这里。") }
            }
            val liked = library.likedPlaylist
            if (liked != null) {
                item { CloudSectionHeader(title = "我喜欢的音乐") }
                cloudCollectionItems(listOf(liked)) { collection ->
                    onOpenCollection(CloudCollectionKind.Playlist, collection.id, collection.title)
                }
            }
            val created = library.createdPlaylists.filterNot { liked != null && it.kind == liked.kind && it.id == liked.id }
            if (created.isNotEmpty()) {
                item { CloudSectionHeader(title = "创建的歌单", subtitle = "${created.size} 个") }
                cloudCollectionItems(created) { collection ->
                    onOpenCollection(CloudCollectionKind.Playlist, collection.id, collection.title)
                }
            }
            if (library.subscribedPlaylists.isNotEmpty()) {
                item { CloudSectionHeader(title = "收藏的歌单", subtitle = "${library.subscribedPlaylists.size} 个") }
                cloudCollectionItems(library.subscribedPlaylists) { collection ->
                    onOpenCollection(CloudCollectionKind.Playlist, collection.id, collection.title)
                }
            }
            if (library.savedAlbums.isNotEmpty()) {
                item { CloudSectionHeader(title = "收藏的专辑", subtitle = "${library.savedAlbums.size} 张") }
                cloudCollectionItems(library.savedAlbums) { collection ->
                    onOpenCollection(CloudCollectionKind.Album, collection.id, collection.title)
                }
            }
            if (library.followedArtists.isNotEmpty()) {
                item { CloudSectionHeader(title = "关注的歌手", subtitle = "${library.followedArtists.size} 位") }
                items(library.followedArtists) { artist ->
                    CloudArtistRow(artist) { onOpenArtist(artist.id, artist.name) }
                }
            }
            if (library.cloudTracks.isNotEmpty()) {
                item {
                    CloudSectionHeader(
                        title = "云盘歌曲",
                        subtitle = "${library.cloudTracks.size} 首",
                        actionLabel = "查看全部",
                        onAction = onOpenCloudDrive,
                    )
                }
                cloudTrackItems(library.cloudTracks.take(5), onTrackPlay, onOpenTrackActions)
            }
            if (library.recentTracks.isNotEmpty()) {
                item {
                    CloudSectionHeader(
                        title = "最近播放",
                        subtitle = "最近收听",
                        actionLabel = "听歌排行",
                        onAction = onOpenPlayRank,
                    )
                }
                cloudTrackItems(library.recentTracks.take(10), onTrackPlay, onOpenTrackActions)
            }
        }
    }
}

@Composable
internal fun CloudLikesScreen(
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onOpenTrackActions: (CloudTrack) -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    bottomContentPadding: Dp,
) {
    val state by controller.likes.collectAsState()
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = {
        scope.launch { controller.loadLikes(forceRefresh = true) }
        Unit
    }
    LaunchedEffect(Unit) { controller.loadLikes() }
    CloudSubpageScaffold(
        title = state.data?.collection?.title ?: "喜欢歌曲",
        onBack = onBack,
        bottomContentPadding = bottomContentPadding,
    ) {
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载喜欢歌曲",
            emptyTitle = "还没有喜欢的歌曲",
            emptyMessage = "在网易云音乐中红心收藏的歌曲会出现在这里。",
            onRetry = retry,
            onLogin = onLogin,
            emptyCheck = { it.tracks.isEmpty() },
        ) { detail ->
            item { CloudCollectionHeader(detail) }
            cloudTrackItems(detail.tracks, onTrackPlay, onOpenTrackActions)
        }
    }
}

@Composable
internal fun CloudCloudDriveScreen(
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onOpenTrackActions: (CloudTrack) -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    bottomContentPadding: Dp,
) {
    val state by controller.cloudDrive.collectAsState()
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = {
        scope.launch { controller.loadCloudDrive(forceRefresh = true) }
        Unit
    }
    LaunchedEffect(Unit) { controller.loadCloudDrive() }
    CloudSubpageScaffold(title = "云盘", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载云盘",
            emptyTitle = "云盘暂无歌曲",
            emptyMessage = "上传到网易云音乐云盘的歌曲会出现在这里。",
            onRetry = retry,
            onLogin = onLogin,
            emptyCheck = { it.isEmpty() },
        ) { tracks ->
            item { CloudSectionHeader(title = "云盘歌曲", subtitle = "${tracks.size} 首") }
            cloudTrackItems(tracks, onTrackPlay, onOpenTrackActions)
        }
    }
}

@Composable
internal fun CloudPlayRankScreen(
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onOpenTrackActions: (CloudTrack) -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    bottomContentPadding: Dp,
) {
    val state by controller.playRank.collectAsState()
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = {
        scope.launch { controller.loadPlayRank(forceRefresh = true) }
        Unit
    }
    LaunchedEffect(Unit) { controller.loadPlayRank() }
    CloudSubpageScaffold(title = "听歌排行", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载听歌排行",
            emptyTitle = "暂无听歌记录",
            emptyMessage = "登录云音乐并收听歌曲后，这里会出现你的听歌排行。",
            onRetry = retry,
            onLogin = onLogin,
            emptyCheck = { it.isEmpty() },
        ) { tracks ->
            item { CloudSectionHeader(title = "听歌排行", subtitle = "按最近播放记录排序") }
            cloudTrackItems(tracks, onTrackPlay, onOpenTrackActions, showIndex = true)
        }
    }
}

@Composable
internal fun CloudFmScreen(
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onOpenTrackActions: (CloudTrack) -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    bottomContentPadding: Dp,
) {
    val state by controller.fm.collectAsState()
    val scope = rememberCoroutineScope()
    val refresh: () -> Unit = {
        scope.launch { controller.loadFm(forceRefresh = true) }
        Unit
    }
    LaunchedEffect(Unit) { controller.loadFm() }
    CloudSubpageScaffold(title = "私人漫游", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        item {
            CloudSectionHeader(
                title = "为你漫游",
                subtitle = "根据你的口味推荐",
                actionLabel = "换一批",
                onAction = refresh,
            )
        }
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载漫游歌曲",
            emptyTitle = "暂时没有漫游歌曲",
            emptyMessage = "稍后再试，或点击“换一批”。",
            onRetry = refresh,
            emptyCheck = { it.isEmpty() },
        ) { tracks ->
            cloudTrackItems(tracks, onTrackPlay, onOpenTrackActions)
        }
    }
}

@Composable
internal fun CloudRadioScreen(
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onOpenTrackActions: (CloudTrack) -> Unit,
    onTrackPlay: ((CloudTrack) -> Unit)?,
    bottomContentPadding: Dp,
) {
    val state by controller.fm.collectAsState()
    val scope = rememberCoroutineScope()
    val refresh: () -> Unit = {
        scope.launch { controller.loadFm(forceRefresh = true) }
        Unit
    }
    LaunchedEffect(Unit) { controller.loadFm() }
    CloudSubpageScaffold(title = "电台", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        item {
            CloudNoticeBar(
                message = "当前版本仅提供私人 FM / 漫游电台（/weapi/v1/radio/get），暂不支持电台分类列表。",
            )
        }
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载电台歌曲",
            emptyTitle = "暂无电台歌曲",
            emptyMessage = "稍后再试，或点击“换一批”。",
            onRetry = refresh,
            emptyCheck = { it.isEmpty() },
        ) { tracks ->
            item {
                CloudSectionHeader(
                    title = "私人 FM",
                    subtitle = "根据你的口味推荐",
                    actionLabel = "换一批",
                    onAction = refresh,
                )
            }
            cloudTrackItems(tracks, onTrackPlay, onOpenTrackActions)
        }
    }
}

@Composable
internal fun CloudTrackActionsScreen(
    track: CloudTrack,
    onBack: () -> Unit,
    onPlay: (() -> Unit)?,
    onComments: () -> Unit,
    onWiki: () -> Unit,
    onMemory: () -> Unit,
    bottomContentPadding: Dp,
) {
    CloudSubpageScaffold(title = "歌曲操作", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        item { CloudTrackRow(track = track) }
        item { CloudSectionHeader(title = "操作") }
        if (onPlay != null) {
            item { CloudActionRow(label = "播放", subtitle = "立即播放这首歌曲", onClick = onPlay) }
        }
        item { CloudActionRow(label = "评论", subtitle = "查看网易云音乐评论", onClick = onComments) }
        item { CloudActionRow(label = "音乐百科", subtitle = "查看歌曲百科信息", onClick = onWiki) }
        item { CloudActionRow(label = "回忆坐标", subtitle = "查看这首歌与你的回忆数据", onClick = onMemory) }
    }
}

@Composable
private fun commentSortLabel(sort: CloudCommentSort): String =
    stringResource(
        when (sort) {
            CloudCommentSort.Recommend -> R.string.comment_sort_recommend
            CloudCommentSort.Hot -> R.string.comment_sort_hot
            CloudCommentSort.Latest -> R.string.comment_sort_latest
        },
    )

@Composable
private fun CloudCommentRow(comment: CloudComment) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colorResource(R.color.surface_raised))
                .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        CloudAccountAvatar(initial = comment.initial, size = 32.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = comment.nickname,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (comment.timeText.isNotBlank()) {
                    BasicText(
                        text = comment.timeText,
                        style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 11.sp),
                        maxLines = 1,
                    )
                }
            }
            val replyTo = comment.replyToNickname?.takeIf { it.isNotBlank() }
            if (replyTo != null) {
                Spacer(Modifier.height(2.dp))
                val replyContent = comment.replyToContent?.takeIf { it.isNotBlank() }
                BasicText(
                    text = "回复 @$replyTo" + (replyContent?.let { "：$it" } ?: ""),
                    style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = comment.content,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp, lineHeight = 20.sp),
            )
            val footer =
                listOfNotNull(
                    comment.likedCount.takeIf { it > 0 }?.let { "赞 $it" },
                    comment.replyCount.takeIf { it > 0 }?.let { "回复 $it" },
                ).joinToString(" · ")
            if (footer.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                BasicText(text = footer, style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 11.sp))
            }
        }
    }
}

@Composable
internal fun CloudCommentsScreen(
    songId: String,
    songTitle: String,
    controller: CloudSubpageController,
    onBack: () -> Unit,
    bottomContentPadding: Dp,
) {
    val state by controller.comments.collectAsState()
    val scope = rememberCoroutineScope()
    val reload: (CloudCommentSort) -> Unit = { sort ->
        scope.launch { controller.loadComments(songId, sort) }
        Unit
    }
    LaunchedEffect(songId) { controller.loadComments(songId, CloudCommentSort.Recommend) }
    CloudSubpageScaffold(title = "评论", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        item {
            BasicText(
                text = songTitle,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 16.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CloudCommentSort.entries.forEach { option ->
                    CloudCategoryChip(
                        label = commentSortLabel(option),
                        selected = option == state.sort,
                        onClick = {
                            if (option != state.sort || state.phase == CloudResourcePhase.Error) {
                                reload(option)
                            }
                        },
                    )
                }
            }
        }
        when (state.phase) {
            CloudResourcePhase.Idle, CloudResourcePhase.Loading ->
                item { CloudLoadingRow("正在加载评论") }
            CloudResourcePhase.Unavailable ->
                item {
                    CloudStateCard(
                        title = "功能暂未接入",
                        message = "云音乐评论服务尚未接入或暂不可用，请稍后重试。",
                        actionLabel = "重试",
                        onAction = { reload(state.sort) },
                    )
                }
            CloudResourcePhase.Error ->
                item {
                    CloudStateCard(
                        title = "加载失败",
                        message = state.message ?: "请检查网络后重试。",
                        actionLabel = "重试",
                        onAction = { reload(state.sort) },
                    )
                }
            CloudResourcePhase.Success -> {
                state.message?.let { message ->
                    item { CloudNoticeBar(message = message, actionLabel = "重试", onAction = { reload(state.sort) }) }
                }
                if (state.isEmpty) {
                    item { CloudStateCard(title = "暂无评论", message = "这首歌还没有评论。") }
                } else {
                    if (state.canShowHot && state.hotComments.isNotEmpty()) {
                        item { CloudSectionHeader(title = "热门评论", subtitle = "${state.hotComments.size} 条") }
                        items(state.hotComments) { comment -> CloudCommentRow(comment) }
                    }
                    if (state.comments.isNotEmpty()) {
                        item {
                            CloudSectionHeader(
                                title = "全部评论",
                                subtitle = if (state.totalCount > 0) "共 ${state.totalCount} 条" else null,
                            )
                        }
                        items(state.comments) { comment -> CloudCommentRow(comment) }
                    }
                    if (state.hasMore) {
                        item {
                            if (state.loadingMore) {
                                CloudLoadingRow("正在加载评论")
                            } else {
                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    CloudTextButton(label = "加载更多", onClick = {
                                        scope.launch { controller.loadMoreComments() }
                                        Unit
                                    })
                                }
                            }
                        }
                    } else if (state.comments.isNotEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                BasicText(
                                    text = "没有更多评论了",
                                    modifier = Modifier.padding(8.dp),
                                    style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CloudWikiScreen(
    songId: String,
    songTitle: String,
    controller: CloudSubpageController,
    onBack: () -> Unit,
    onOpenMemory: () -> Unit,
    bottomContentPadding: Dp,
) {
    val state by controller.wiki.collectAsState()
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = {
        scope.launch { controller.loadSongWiki(songId) }
        Unit
    }
    LaunchedEffect(songId) { controller.loadSongWiki(songId) }
    CloudSubpageScaffold(title = "音乐百科", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        item {
            BasicText(
                text = songTitle,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 16.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载音乐百科",
            emptyTitle = "暂无音乐百科",
            emptyMessage = "这首歌暂时没有可显示的音乐百科信息。",
            onRetry = retry,
            emptyCheck = { it.isEmpty },
        ) { wiki ->
            val rows =
                listOfNotNull(
                    wiki.style?.takeIf { it.isNotBlank() }?.let { "风格" to it },
                    wiki.language?.takeIf { it.isNotBlank() }?.let { "语言" to it },
                    wiki.albumName?.takeIf { it.isNotBlank() }?.let { "专辑" to it },
                    wiki.publishDate?.takeIf { it.isNotBlank() }?.let { "发行时间" to it },
                    wiki.bpm?.takeIf { it.isNotBlank() }?.let { "BPM" to it },
                    wiki.entertainment?.takeIf { it.isNotBlank() }?.let { "娱乐" to it },
                )
            if (rows.isNotEmpty()) {
                item { CloudSectionHeader(title = "歌曲信息") }
                items(rows) { row -> CloudInfoRow(label = row.first, value = row.second) }
            }
            wiki.creatorsSummary?.takeIf { it.isNotBlank() }?.let { summary ->
                item { CloudStateCard(title = "创作团队", message = summary) }
            }
            if (wiki.creatorRoles.isNotEmpty()) {
                item { CloudSectionHeader(title = "创作名单") }
                items(wiki.creatorRoles) { role ->
                    CloudInfoRow(label = role.roleName, value = role.artistNames.joinToString(" / ").ifBlank { "-" })
                }
            }
            if (wiki.awards.isNotEmpty()) {
                val subtitle = wiki.awardTotal.takeIf { it > 0 }?.let { "共 $it 项" }
                item { CloudSectionHeader(title = "获奖记录", subtitle = subtitle) }
                items(wiki.awards) { award -> CloudInfoRow(label = "获奖", value = award) }
            }
            if (wiki.hasMusicMemory) {
                item {
                    CloudFillButton(
                        label = "查看回忆坐标",
                        onClick = onOpenMemory,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun CloudMemoryScreen(
    songId: String,
    songTitle: String,
    controller: CloudSubpageController,
    onBack: () -> Unit,
    bottomContentPadding: Dp,
) {
    val state by controller.memory.collectAsState()
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = {
        scope.launch { controller.loadMusicMemory(songId) }
        Unit
    }
    LaunchedEffect(songId) { controller.loadMusicMemory(songId) }
    CloudSubpageScaffold(title = "回忆坐标", onBack = onBack, bottomContentPadding = bottomContentPadding) {
        item {
            BasicText(
                text = songTitle,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 16.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        cloudResourceStateItems(
            state = state,
            loadingText = "正在加载回忆坐标",
            emptyTitle = "暂无回忆坐标",
            emptyMessage = "这首歌暂时没有可显示的回忆数据。",
            onRetry = retry,
            emptyCheck = { it.isEmpty },
        ) { memory ->
            memory.firstListenDate?.takeIf { it.isNotBlank() }?.let { value ->
                item { CloudInfoRow(label = "初次聆听", value = value) }
            }
            memory.season?.takeIf { it.isNotBlank() }?.let { value ->
                item { CloudInfoRow(label = "相遇季节", value = value) }
            }
            memory.period?.takeIf { it.isNotBlank() }?.let { value ->
                item { CloudInfoRow(label = "相伴时段", value = value) }
            }
            val playCountText = memory.playCountText?.takeIf { it.isNotBlank() }
                ?: memory.playCount?.takeIf { it > 0 }?.let { "$it 次" }
            playCountText?.let { value ->
                item { CloudInfoRow(label = "播放次数", value = value) }
            }
        }
    }
}
