package com.smartisan.music.ui.playback

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.settings.PlaybackLyricsFontSize
import com.smartisan.music.data.settings.PlaybackLyricsLineSpacing
import com.smartisan.music.playback.EmbeddedLyrics
import com.smartisan.music.playback.EmbeddedLyricsLine
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

// Reverse resources:
// - lrc_layout.xml: full-height ListView with 80dp vertical fading edges
// - lrc_item_layout.xml: text_size_lryric=15sp and lineSpacingExtra=6dp
// - values-xxhdpi-v4/dimens.xml: lrc_horizontal_padding=53.599976dp
private val PlaybackLyricsPrimaryStyle: TextStyle
    @Composable
    get() =
        TextStyle(
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = colorResource(R.color.panel_action_text),
            textAlign = TextAlign.Center,
        )
private val PlaybackLyricsSecondaryStyle: TextStyle
    @Composable
    get() =
        TextStyle(
            fontSize = 15.sp,
            color = colorResource(R.color.panel_item_text),
            textAlign = TextAlign.Center,
        )
private val PlaybackLyricsHorizontalPadding = 53.6.dp
private const val PlaybackLyricsSmoothScrollMaxLineJump = 4
private const val PlaybackLyricsManualScrollResumeDelayMillis = 2_800L
private const val PlaybackLyricsManualScrollMarkIntervalMillis = 220L

internal data class PlaybackLyricsPreferences(
    val fontSize: PlaybackLyricsFontSize = PlaybackLyricsFontSize.Standard,
    val lineSpacing: PlaybackLyricsLineSpacing = PlaybackLyricsLineSpacing.Standard,
    val onFontSizeChange: (PlaybackLyricsFontSize) -> Unit = {},
    val onLineSpacingChange: (PlaybackLyricsLineSpacing) -> Unit = {},
)

internal val LocalPlaybackLyricsPreferences = compositionLocalOf { PlaybackLyricsPreferences() }

private data class PlaybackLyricsLayoutMetrics(
    val fontSize: TextUnit,
    val lineSpacing: Dp,
    val rowHeight: Dp,
    val paragraphGap: Dp,
)

private fun PlaybackLyricsPreferences.layoutMetrics(): PlaybackLyricsLayoutMetrics {
    val (fontSizeValue, rowHeight, paragraphGap) =
        when (fontSize) {
            PlaybackLyricsFontSize.Small -> Triple(13f, 22.dp, 14.dp)
            PlaybackLyricsFontSize.Standard -> Triple(15f, 24.dp, 16.dp)
            PlaybackLyricsFontSize.Large -> Triple(19f, 30.dp, 20.dp)
        }
    return PlaybackLyricsLayoutMetrics(
        fontSize = fontSizeValue.sp,
        lineSpacing =
            when (lineSpacing) {
                PlaybackLyricsLineSpacing.Compact -> 2.dp
                PlaybackLyricsLineSpacing.Standard -> 4.dp
                PlaybackLyricsLineSpacing.Relaxed -> 8.dp
            },
        rowHeight = rowHeight,
        paragraphGap = paragraphGap,
    )
}

@Composable
internal fun PlaybackBottomControls(
    width: Dp,
    bottomInset: Dp,
    state: PlaybackScreenState,
    entranceTimeMillis: Float,
    onRepeatClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onVolumeChange: (Float) -> Unit,
) {
    val density = LocalDensity.current
    val bottomSpacing = playbackBottomControlsBottomSpacing(bottomInset)
    val volumeEntranceProgress =
        playbackEntranceProgress(
            timeMillis = entranceTimeMillis,
            delayMillis = PlaybackVolumeEntranceDelayMillis,
            durationMillis = PlaybackControlEntranceDurationMillis,
        )
    val controlEntranceOffsetPx =
        with(density) {
            PlaybackControlEntranceOffset.roundToPx().toFloat()
        }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier =
                Modifier.width(width).padding(bottom = PlaybackBottomControlsContentBottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PlaybackControlButtons(
                isPlaying = state.isPlaybackActive,
                repeatMode = state.repeatMode,
                shuffleEnabled = state.shuffleEnabled,
                controlWidth = width,
                entranceTimeMillis = entranceTimeMillis,
                onRepeatClick = onRepeatClick,
                onPreviousClick = onPreviousClick,
                onPlayPauseClick = onPlayPauseClick,
                onNextClick = onNextClick,
                onShuffleClick = onShuffleClick,
            )
            PlaybackVolumeBar(
                modifier =
                    Modifier.padding(top = PlaybackBottomControlsVolumeTopPadding).graphicsLayer {
                        translationY = (1f - volumeEntranceProgress) * controlEntranceOffsetPx
                    },
                width = width,
                value = state.volume.coerceIn(0f, 1f),
                onValueChange = onVolumeChange,
            )
        }
        Spacer(modifier = Modifier.height(bottomSpacing))
    }
}

private fun playbackBottomControlsBottomSpacing(bottomInset: Dp): Dp {
    return (PlaybackBottomControlsBottomSpacing + bottomInset).coerceAtLeast(
        PlaybackBottomControlsMinimumBottomSpacing
    )
}

@Composable
internal fun PlaybackLyricsOverlay(
    mediaId: String?,
    lyrics: EmbeddedLyrics?,
    fallbackLines: List<String>,
    currentPositionMs: Long,
    modifier: Modifier = Modifier,
) {
    val lyricsPreferences = LocalPlaybackLyricsPreferences.current
    val layoutMetrics = lyricsPreferences.layoutMetrics()
    val lyricsTimingKey = if (lyrics?.isTimeSynced == true) currentPositionMs else Long.MIN_VALUE
    val renderModel =
        remember(lyrics, fallbackLines, lyricsTimingKey) {
            buildPlaybackLyricsRenderModel(
                lyrics = lyrics,
                fallbackLines = fallbackLines,
                currentPositionMs = currentPositionMs,
            )
        }

    key(mediaId, lyrics, fallbackLines) {
        val listState = rememberLazyListState()
        val autoFollowState = remember { PlaybackLyricsAutoFollowState() }
        val manualScrollConnection =
            remember(renderModel.mode, autoFollowState) {
                object : NestedScrollConnection {
                    override fun onPreScroll(
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        if (
                            renderModel.mode == PlaybackLyricsMode.Timed &&
                                source == NestedScrollSource.UserInput &&
                                available.y != 0f
                        ) {
                            autoFollowState.suspendForManualScroll()
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (renderModel.mode == PlaybackLyricsMode.Timed && available.y != 0f) {
                            autoFollowState.suspendForManualScroll()
                        }
                        return Velocity.Zero
                    }
                }
            }

        BoxWithConstraints(modifier = modifier) {
            val centerPadding =
                remember(maxHeight, renderModel, layoutMetrics) {
                    val focusRowHeight =
                        renderModel.lines.getOrNull(renderModel.focusIndex)
                            ?.rowHeight(layoutMetrics)
                            ?: layoutMetrics.rowHeight
                    ((maxHeight - focusRowHeight) / 2f).coerceAtLeast(0.dp)
                }
            val visualCenterIndex by
                remember(listState, renderModel) {
                    derivedStateOf {
                        if (
                            renderModel.mode != PlaybackLyricsMode.Static &&
                                !autoFollowState.suspended
                        ) {
                            renderModel.alphaAnchorIndex
                        } else {
                            listState.centeredVisibleItemIndex(renderModel.alphaAnchorIndex)
                        }
                    }
                }

            LaunchedEffect(
                autoFollowState.suspended,
                autoFollowState.manualScrollGeneration,
                renderModel.mode,
            ) {
                if (autoFollowState.suspended && renderModel.mode == PlaybackLyricsMode.Timed) {
                    snapshotFlow { listState.isScrollInProgress }
                        .filter { scrolling -> !scrolling }
                        .first()
                    delay(PlaybackLyricsManualScrollResumeDelayMillis)
                    autoFollowState.resume()
                }
            }

            LaunchedEffect(
                renderModel.focusIndex,
                renderModel.mode,
                autoFollowState.suspended,
            ) {
                when (renderModel.mode) {
                    PlaybackLyricsMode.Timed -> {
                        if (autoFollowState.suspended) return@LaunchedEffect
                        if (autoFollowState.shouldAnimateTo(renderModel.focusIndex)) {
                            listState.animateScrollToItem(index = renderModel.focusIndex)
                        } else {
                            listState.scrollToItem(index = renderModel.focusIndex)
                        }
                    }
                    PlaybackLyricsMode.Fallback -> {
                        autoFollowState.resetFocusTracking()
                        listState.scrollToItem(index = renderModel.focusIndex)
                    }
                    PlaybackLyricsMode.Static -> {
                        autoFollowState.resetFocusTracking()
                    }
                }
            }

            Box(modifier = Modifier.matchParentSize().clip(CircleShape)) {
                Image(
                    painter = painterResource(R.drawable.mask_playing_lyric),
                    contentDescription = stringResource(R.string.lyrics),
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.matchParentSize(),
                )
            }
            LazyColumn(
                modifier =
                    Modifier.fillMaxSize()
                        .nestedScroll(manualScrollConnection)
                        .padding(horizontal = PlaybackLyricsHorizontalPadding),
                state = listState,
                userScrollEnabled = renderModel.mode != PlaybackLyricsMode.Fallback,
                contentPadding = PaddingValues(vertical = centerPadding),
                verticalArrangement = Arrangement.spacedBy(layoutMetrics.lineSpacing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                itemsIndexed(
                    items = renderModel.lines,
                    key = { index, line -> "${renderModel.mode}-$index-${line.text}" },
                ) { index, line ->
                    val highlighted = renderModel.highlightedIndex == index
                    val style =
                        if (highlighted) {
                            PlaybackLyricsPrimaryStyle
                        } else {
                            PlaybackLyricsSecondaryStyle
                        }
                    Box(
                        modifier = Modifier.fillMaxWidth().height(line.rowHeight(layoutMetrics)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (line.text.isNotBlank()) {
                            PlaybackLyricsLineText(
                                line = line,
                                style =
                                    style.copy(
                                        fontSize = layoutMetrics.fontSize,
                                        color =
                                            style.color.copy(
                                                alpha =
                                                    alphaForDistance(abs(index - visualCenterIndex))
                                            ),
                                    ),
                                highlighted = highlighted,
                            )
                        }
                    }
                }
            }
            PlaybackLyricsSettingsBar(
                preferences = lyricsPreferences,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp),
            )
        }
    }
}

@Composable
private fun PlaybackLyricsSettingsBar(
    preferences: PlaybackLyricsPreferences,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(14.dp))
                .background(colorResource(R.color.surface_raised).copy(alpha = 0.92f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = if (expanded) "收起歌词设置" else "歌词设置",
            color = colorResource(R.color.panel_action_text),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
        )
        if (expanded) {
            PlaybackLyricsOptionRow(
                label = "字号",
                options =
                    listOf(
                        "小" to PlaybackLyricsFontSize.Small,
                        "标准" to PlaybackLyricsFontSize.Standard,
                        "大" to PlaybackLyricsFontSize.Large,
                    ),
                selected = preferences.fontSize,
                onSelected = preferences.onFontSizeChange,
            )
            PlaybackLyricsOptionRow(
                label = "行距",
                options =
                    listOf(
                        "紧凑" to PlaybackLyricsLineSpacing.Compact,
                        "标准" to PlaybackLyricsLineSpacing.Standard,
                        "宽松" to PlaybackLyricsLineSpacing.Relaxed,
                    ),
                selected = preferences.lineSpacing,
                onSelected = preferences.onLineSpacingChange,
            )
        }
    }
}

@Composable
private fun <T> PlaybackLyricsOptionRow(
    label: String,
    options: List<Pair<String, T>>,
    selected: T,
    onSelected: (T) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            color = colorResource(R.color.playing_time_text),
            fontSize = 11.sp,
            modifier = Modifier.padding(end = 4.dp),
        )
        options.forEach { (optionLabel, optionValue) ->
            val isSelected = optionValue == selected
            Text(
                text = optionLabel,
                color =
                    colorResource(
                        if (isSelected) R.color.panel_action_text else R.color.panel_item_text
                    ),
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelected(optionValue) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun PlaybackLyricsLineText(
    line: PlaybackLyricsLineRenderModel,
    style: TextStyle,
    highlighted: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val text =
            if (highlighted && line.tokens.isNotEmpty()) {
                line.toAnnotatedString(
                    activeColor = PlaybackLyricsPrimaryStyle.color.copy(alpha = style.color.alpha),
                    pendingColor =
                        PlaybackLyricsSecondaryStyle.color.copy(alpha = style.color.alpha),
                )
            } else {
                AnnotatedString(line.text)
            }
        Text(
            text = text,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun PlaybackLyricsLineRenderModel.rowHeight(
    metrics: PlaybackLyricsLayoutMetrics,
): Dp {
    return when {
        text.isBlank() -> metrics.paragraphGap
        else -> metrics.rowHeight
    }
}

private fun PlaybackLyricsLineRenderModel.toAnnotatedString(
    activeColor: Color,
    pendingColor: Color,
): AnnotatedString = buildAnnotatedString {
    tokens.forEach { token ->
        withStyle(SpanStyle(color = if (token.active) activeColor else pendingColor)) {
            append(token.text)
        }
    }
}

internal enum class PlaybackLyricsMode {
    Timed,
    Static,
    Fallback,
}

internal data class PlaybackLyricsRenderModel(
    val mode: PlaybackLyricsMode,
    val lines: List<PlaybackLyricsLineRenderModel>,
    val focusIndex: Int,
    val alphaAnchorIndex: Int,
    val highlightedIndex: Int?,
)

internal data class PlaybackLyricsLineRenderModel(
    val text: String,
    val tokens: List<PlaybackLyricsTokenRenderModel> = emptyList(),
    val activeTokenIndex: Int? = null,
)

internal data class PlaybackLyricsTokenRenderModel(
    val text: String,
    val active: Boolean,
)

private class PlaybackLyricsAutoFollowState {
    var suspended by mutableStateOf(false)
        private set

    var manualScrollGeneration by mutableIntStateOf(0)
        private set

    private var lastManualScrollMarkMillis = 0L
    private var lastFocusIndex: Int? = null

    fun suspendForManualScroll() {
        val now = SystemClock.uptimeMillis()
        if (now - lastManualScrollMarkMillis >= PlaybackLyricsManualScrollMarkIntervalMillis) {
            manualScrollGeneration += 1
            lastManualScrollMarkMillis = now
        }
        suspended = true
    }

    fun resume() {
        suspended = false
    }

    fun resetFocusTracking() {
        lastFocusIndex = null
    }

    fun shouldAnimateTo(focusIndex: Int): Boolean {
        val previousIndex = lastFocusIndex
        lastFocusIndex = focusIndex
        return previousIndex != null &&
            abs(focusIndex - previousIndex) <= PlaybackLyricsSmoothScrollMaxLineJump
    }
}

internal fun buildPlaybackLyricsRenderModel(
    lyrics: EmbeddedLyrics?,
    fallbackLines: List<String>,
    currentPositionMs: Long,
): PlaybackLyricsRenderModel {
    if (lyrics == null || lyrics.lines.isEmpty()) {
        return buildFallbackPlaybackLyricsRenderModel(fallbackLines)
    }

    return if (lyrics.isTimeSynced) {
        buildTimedPlaybackLyricsRenderModel(lyrics, currentPositionMs)
    } else {
        buildStaticPlaybackLyricsRenderModel(lyrics)
    }
}

private fun buildFallbackPlaybackLyricsRenderModel(
    fallbackLines: List<String>
): PlaybackLyricsRenderModel {
    val focusIndex = fallbackLines.lastIndex.coerceAtLeast(0).coerceAtMost(2)
    return PlaybackLyricsRenderModel(
        mode = PlaybackLyricsMode.Fallback,
        lines = fallbackLines.map { line -> PlaybackLyricsLineRenderModel(text = line) },
        focusIndex = focusIndex,
        alphaAnchorIndex = focusIndex,
        highlightedIndex = focusIndex,
    )
}

private fun buildTimedPlaybackLyricsRenderModel(
    lyrics: EmbeddedLyrics,
    currentPositionMs: Long,
): PlaybackLyricsRenderModel {
    val activeIndex =
        lyrics.lines.indexOfLast { (it.timestampMs ?: Long.MAX_VALUE) <= currentPositionMs }
    val focusIndex = activeIndex.takeIf { it >= 0 } ?: 0
    return PlaybackLyricsRenderModel(
        mode = PlaybackLyricsMode.Timed,
        lines =
            lyrics.lines.mapIndexed { index, line ->
                line.toRenderModel(
                    currentPositionMs = currentPositionMs,
                    includeTokenProgress = index == activeIndex,
                )
            },
        focusIndex = focusIndex,
        alphaAnchorIndex = focusIndex,
        highlightedIndex = activeIndex.takeIf { it >= 0 },
    )
}

private fun buildStaticPlaybackLyricsRenderModel(
    lyrics: EmbeddedLyrics
): PlaybackLyricsRenderModel =
    PlaybackLyricsRenderModel(
        mode = PlaybackLyricsMode.Static,
        lines =
            lyrics.lines.map { line ->
                line.toRenderModel(currentPositionMs = 0L, includeTokenProgress = false)
            },
        focusIndex = 0,
        alphaAnchorIndex = 0,
        highlightedIndex = null,
    )

private fun EmbeddedLyricsLine.toRenderModel(
    currentPositionMs: Long,
    includeTokenProgress: Boolean,
): PlaybackLyricsLineRenderModel {
    val activeTokenIndex =
        if (includeTokenProgress && tokens.isNotEmpty()) {
            tokens
                .indexOfLast { token -> token.timestampMs <= currentPositionMs }
                .takeIf { index -> index >= 0 }
        } else {
            null
        }
    return PlaybackLyricsLineRenderModel(
        text = text,
        tokens =
            tokens.mapIndexed { index, token ->
                PlaybackLyricsTokenRenderModel(
                    text = token.text,
                    active = activeTokenIndex != null && index <= activeTokenIndex,
                )
            },
        activeTokenIndex = activeTokenIndex,
    )
}

private fun alphaForDistance(distance: Int): Float =
    when (distance) {
        0 -> 1f
        1 -> 0.84f
        2 -> 0.68f
        3 -> 0.52f
        4 -> 0.36f
        else -> 0.2f
    }

private fun LazyListState.centeredVisibleItemIndex(fallbackIndex: Int): Int {
    val layoutInfo = layoutInfo
    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) {
        return fallbackIndex
    }
    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    return visibleItems
        .minByOrNull { item ->
            abs((item.offset + (item.size / 2)) - viewportCenter)
        }
        ?.index ?: fallbackIndex
}
