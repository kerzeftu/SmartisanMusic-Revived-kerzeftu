package com.smartisan.music.ui.components.cloud

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.ui.components.SmartisanTitleBar
import com.smartisan.music.ui.components.SmartisanTitleBarAction
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter

/**
 * Full-window comment sheet rendered inside the playback screen so the existing adjustResize
 * window keeps the input bar above the IME. All operations are delegated to the host callbacks.
 */
@Composable
internal fun CloudCommentsPanel(
    state: CloudCommentsUiState,
    onBack: () -> Unit,
    onSortSelected: (CloudCommentSort) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onLikeClick: (CloudCommentUi) -> Unit,
    onReplyClick: (CloudCommentUi) -> Unit,
    onDraftChange: (String) -> Unit,
    onCancelReply: () -> Unit,
    onSendClick: () -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val shieldInteraction = remember { MutableInteractionSource() }
    LaunchedEffect(state.replyTarget?.commentId) {
        if (state.replyTarget != null) {
            focusRequester.requestFocus()
        }
    }
    Column(
        modifier
            .fillMaxSize()
            .background(colorResource(R.color.page_background))
            .clickable(shieldInteraction, null, onClick = {})
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        SmartisanTitleBar(
            title = stringResource(R.string.playback_comments_title),
            navigationIcon =
                SmartisanTitleBarAction(
                    R.drawable.btn_current_playing_back_selector,
                    stringResource(R.string.back),
                    onBack,
                ),
            includeStatusBar = false,
            showShadow = false,
        )
        CloudCommentSortTabs(state.sort, state.displayCount, onSortSelected)
        if (state.notice != null && (state.phase != CloudCommentsPhase.Error || state.visibleComments.isNotEmpty())) {
            CloudCommentNoticeRow(state.notice, onDismissNotice)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val comments = state.visibleComments
            when {
                state.phase == CloudCommentsPhase.Loading && comments.isEmpty() -> {
                    CloudCommentLoadingState()
                }
                state.phase == CloudCommentsPhase.Error && comments.isEmpty() -> {
                    CloudCommentErrorState(
                        message = state.notice ?: stringResource(R.string.comment_load_failed),
                        onRetry = onRetry,
                    )
                }
                comments.isEmpty() -> {
                    CloudCommentEmptyState()
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
                    ) {
                        items(comments, key = { it.commentId }) { comment ->
                            CloudCommentRow(
                                comment = comment,
                                likeEnabled = comment.canLike && comment.commentId !in state.pendingLikes,
                                onLikeClick = onLikeClick,
                                onReplyClick = onReplyClick,
                            )
                            CloudCommentDivider()
                        }
                        if (state.canLoadMore || state.loadingMore) {
                            item(key = "cloud_comment_load_more") {
                                CloudCommentLoadMoreRow(
                                    loading = state.loadingMore,
                                    onLoadMore = onLoadMore,
                                )
                            }
                        }
                    }
                }
            }
        }
        CloudCommentInputBar(
            state = state,
            focusRequester = focusRequester,
            onDraftChange = onDraftChange,
            onCancelReply = onCancelReply,
            onSendClick = onSendClick,
        )
    }
}

@Composable
private fun CloudCommentSortTabs(
    selected: CloudCommentSort,
    count: Int,
    onSortSelected: (CloudCommentSort) -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CloudCommentSort.entries.forEach { sort ->
            val isSelected = sort == selected
            val labelRes =
                when (sort) {
                    CloudCommentSort.Recommend -> R.string.comment_sort_recommend
                    CloudCommentSort.Hot -> R.string.comment_sort_hot
                    CloudCommentSort.Latest -> R.string.comment_sort_latest
                }
            Column(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .clickable(
                            remember { MutableInteractionSource() },
                            null,
                            onClick = { if (!isSelected) onSortSelected(sort) },
                        )
                        .padding(horizontal = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BasicText(
                    stringResource(labelRes),
                    style =
                        TextStyle(
                            color =
                                colorResource(
                                    if (isSelected) R.color.text_primary else R.color.text_tertiary
                                ),
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .width(20.dp)
                        .height(2.dp)
                        .background(
                            if (isSelected) colorResource(R.color.playing_red) else Color.Transparent
                        )
                )
            }
        }
        Spacer(Modifier.weight(1f))
        BasicText(
            stringResource(R.string.comment_count, count),
            style =
                TextStyle(
                    color = colorResource(R.color.text_tertiary),
                    fontSize = 12.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
    }
}

@Composable
private fun CloudCommentRow(
    comment: CloudCommentUi,
    likeEnabled: Boolean,
    onLikeClick: (CloudCommentUi) -> Unit,
    onReplyClick: (CloudCommentUi) -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colorResource(R.color.surface_raised)),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                comment.displayName.take(1),
                style =
                    TextStyle(
                        color = colorResource(R.color.text_tertiary),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    comment.displayName,
                    modifier = Modifier.weight(1f, fill = false),
                    style =
                        TextStyle(
                            color = colorResource(R.color.text_primary),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (comment.timeText.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    BasicText(
                        comment.timeText,
                        style =
                            TextStyle(
                                color = colorResource(R.color.text_tertiary),
                                fontSize = 11.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 1,
                    )
                }
            }
            if (comment.replyToNickname != null) {
                BasicText(
                    stringResource(
                        R.string.comment_reply_to,
                        comment.replyToNickname,
                    ),
                    modifier = Modifier.padding(top = 2.dp),
                    style =
                        TextStyle(
                            color = colorResource(R.color.text_tertiary),
                            fontSize = 11.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicText(
                comment.content,
                modifier = Modifier.padding(top = 4.dp),
                style =
                    TextStyle(
                        color = colorResource(R.color.text_primary),
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
            )
            if (comment.replyToNickname != null && comment.replyToContent != null) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colorResource(R.color.surface_raised))
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                ) {
                    BasicText(
                        stringResource(
                            R.string.comment_reply_hint,
                            comment.replyToNickname,
                            comment.replyToContent,
                        ),
                        style =
                            TextStyle(
                                color = colorResource(R.color.text_tertiary),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val likeInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(
                                likeInteraction,
                                null,
                                enabled = likeEnabled,
                                onClick = { onLikeClick(comment) },
                            )
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        rememberSmartisanDrawablePainter(
                            if (comment.liked) {
                                R.drawable.more_select_icon_favorite_cancel
                            } else {
                                R.drawable.more_select_icon_favorite_add
                            }
                        ),
                        contentDescription = stringResource(R.string.comment_like),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    BasicText(
                        if (comment.likedCount > 0) {
                            comment.likedCount.toString()
                        } else {
                            stringResource(R.string.comment_like)
                        },
                        style =
                            TextStyle(
                                color =
                                    colorResource(
                                        if (comment.liked) R.color.playing_red else R.color.text_tertiary
                                    ),
                                fontSize = 11.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(18.dp))
                val replyLabel = stringResource(R.string.comment_reply)
                BasicText(
                    buildString {
                        if (comment.replyCount > 0) {
                            append(comment.replyCount)
                            append(' ')
                        }
                        append(replyLabel)
                    },
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(
                                remember { MutableInteractionSource() },
                                null,
                                enabled = comment.canReply,
                                onClick = { onReplyClick(comment) },
                            )
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                    style =
                        TextStyle(
                            color = colorResource(R.color.panel_action_text),
                            fontSize = 11.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CloudCommentInputBar(
    state: CloudCommentsUiState,
    focusRequester: FocusRequester,
    onDraftChange: (String) -> Unit,
    onCancelReply: () -> Unit,
    onSendClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(colorResource(R.color.surface_raised))
    ) {
        CloudCommentDivider()
        state.replyTarget?.let { target ->
            Row(
                modifier =
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    stringResource(R.string.comment_reply_to, target.displayName),
                    modifier = Modifier.weight(1f),
                    style =
                        TextStyle(
                            color = colorResource(R.color.text_tertiary),
                            fontSize = 12.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    stringResource(R.string.comment_cancel_reply),
                    modifier =
                        Modifier
                            .clickable(
                                remember { MutableInteractionSource() },
                                null,
                                onClick = onCancelReply,
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    style =
                        TextStyle(
                            color = colorResource(R.color.panel_action_text),
                            fontSize = 12.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                )
            }
        }
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(19.dp))
                        .background(colorResource(R.color.page_background))
                        .padding(horizontal = 13.dp, vertical = 9.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (state.draft.isEmpty()) {
                    BasicText(
                        stringResource(R.string.comment_input_hint),
                        style =
                            TextStyle(
                                color = colorResource(R.color.text_tertiary),
                                fontSize = 14.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                    )
                }
                BasicTextField(
                    value = state.draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    enabled = !state.sending,
                    textStyle =
                        TextStyle(
                            color = colorResource(R.color.text_primary),
                            fontSize = 14.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    cursorBrush = SolidColor(colorResource(R.color.playing_red)),
                    maxLines = 4,
                )
            }
            Spacer(Modifier.width(8.dp))
            val canSend = state.canSend
            Box(
                modifier =
                    Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(19.dp))
                        .background(
                            if (canSend) colorResource(R.color.playing_red) else colorResource(R.color.divider_soft)
                        )
                        .clickable(
                            remember { MutableInteractionSource() },
                            null,
                            enabled = canSend,
                            onClick = onSendClick,
                        )
                        .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    stringResource(R.string.comment_send),
                    style =
                        TextStyle(
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                )
            }
        }
    }
}

@Composable
private fun CloudCommentNoticeRow(
    message: String,
    onDismiss: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(colorResource(R.color.surface_raised))
                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            message,
            modifier = Modifier.weight(1f),
            style =
                TextStyle(
                    color = colorResource(R.color.highlight_red),
                    fontSize = 12.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            stringResource(R.string.cancel),
            modifier =
                Modifier
                    .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            style =
                TextStyle(
                    color = colorResource(R.color.text_tertiary),
                    fontSize = 12.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
    }
}

@Composable
private fun CloudCommentLoadingState() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText(
            stringResource(R.string.comment_loading),
            style =
                TextStyle(
                    color = colorResource(R.color.text_tertiary),
                    fontSize = 13.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
    }
}

@Composable
private fun CloudCommentEmptyState() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText(
            stringResource(R.string.comment_empty),
            style =
                TextStyle(
                    color = colorResource(R.color.text_tertiary),
                    fontSize = 13.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
    }
}

@Composable
private fun CloudCommentErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(
                message,
                style =
                    TextStyle(
                        color = colorResource(R.color.text_tertiary),
                        fontSize = 13.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(colorResource(R.color.surface_raised))
                        .clickable(remember { MutableInteractionSource() }, null, onClick = onRetry)
                        .padding(horizontal = 18.dp, vertical = 7.dp),
            ) {
                BasicText(
                    stringResource(R.string.comment_retry),
                    style =
                        TextStyle(
                            color = colorResource(R.color.panel_action_text),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                )
            }
        }
    }
}

@Composable
private fun CloudCommentLoadMoreRow(
    loading: Boolean,
    onLoadMore: () -> Unit,
) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(
                    remember { MutableInteractionSource() },
                    null,
                    enabled = !loading,
                    onClick = onLoadMore,
                )
                .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            stringResource(if (loading) R.string.comment_loading else R.string.comment_load_more),
            style =
                TextStyle(
                    color = colorResource(R.color.panel_action_text),
                    fontSize = 13.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
    }
}

@Composable
private fun CloudCommentDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(colorResource(R.color.divider_soft))
    )
}
