package com.smartisan.music.ui.cloud

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.ui.components.SmartisanTitleBar
import com.smartisan.music.ui.components.SmartisanTitleBarAction
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick

@Composable
internal fun Modifier.cloudClickable(
    enabled: Boolean = true,
    role: androidx.compose.ui.semantics.Role = androidx.compose.ui.semantics.Role.Button,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        role = role,
        onClick = smartisanClick(onClick),
    )
}

@Composable
internal fun CloudTitleBar(title: String, onBack: (() -> Unit)? = null) {
    SmartisanTitleBar(
        title = title,
        navigationIcon =
            if (onBack != null) {
                SmartisanTitleBarAction(
                    iconRes = R.drawable.standard_icon_back_selector,
                    contentDescription = "",
                    onClick = onBack,
                )
            } else {
                null
            },
    )
}

@Composable
internal fun CloudSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(modifier = modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 17.sp, fontWeight = FontWeight.Medium),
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
        if (actionLabel != null && onAction != null) {
            CloudTextButton(actionLabel, onAction)
        }
    }
}

@Composable
internal fun CloudTextButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    BasicText(
        text = label,
        modifier =
            modifier
                .clip(RoundedCornerShape(8.dp))
                .cloudClickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        style = TextStyle(color = colorResource(R.color.playing_red), fontSize = 13.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
internal fun CloudFillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier =
            modifier
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colorResource(R.color.playing_red))
                .alpha(if (enabled) 1f else 0.4f)
                .cloudClickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
}

@Composable
internal fun CloudSearchEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colorResource(R.color.surface_raised))
                .cloudClickable(onClick = onClick)
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painter = painterResource(R.drawable.search_bar_left_icon), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        BasicText(
            text = "搜索歌曲、歌手、歌单",
            style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 14.sp),
            maxLines = 1,
        )
    }
}

@Composable
internal fun CloudNoticeBar(message: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colorResource(R.color.surface_raised)).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = message,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 13.sp),
        )
        if (actionLabel != null && onAction != null) {
            CloudTextButton(actionLabel, onAction)
        }
    }
}

@Composable
internal fun CloudStateCard(title: String, message: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colorResource(R.color.surface_raised)).padding(16.dp)) {
        BasicText(text = title, style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 15.sp, fontWeight = FontWeight.Medium))
        Spacer(Modifier.height(6.dp))
        BasicText(text = message, style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 13.sp, lineHeight = 19.sp))
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(8.dp))
            CloudTextButton(actionLabel, onAction, Modifier.align(Alignment.End))
        }
    }
}

@Composable
internal fun CloudLoadingRow(text: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = colorResource(R.color.playing_red), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        BasicText(text = text, style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 13.sp))
    }
}

@Composable
internal fun CloudArtworkPlaceholder(modifier: Modifier = Modifier, size: Dp = 44.dp) {
    Box(
        modifier = modifier.size(size).clip(RoundedCornerShape(8.dp)).background(colorResource(R.color.surface_raised)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = rememberSmartisanDrawablePainter(R.drawable.tabbar_album_selector),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(0.55f),
            alpha = 0.35f,
        )
    }
}

@Composable
internal fun cloudArtistLine(track: CloudTrack): String {
    val unknown = androidx.compose.ui.res.stringResource(R.string.unknown_artist)
    return track.artists.filter { it.isNotBlank() }.joinToString(" / ").ifBlank { unknown }
}

@Composable
internal fun cloudTrackSubtitle(track: CloudTrack): String {
    val album = track.album?.takeIf { it.isNotBlank() }
    return if (album != null) "${cloudArtistLine(track)} · $album" else cloudArtistLine(track)
}

internal fun cloudCollectionSubtitle(collection: CloudCollection): String {
    val parts = listOfNotNull(
        collection.subtitle?.takeIf { it.isNotBlank() },
        collection.trackCount?.let { "$it 首" },
    )
    return parts.joinToString(" · ").ifBlank { collection.kind.label }
}

@Composable
internal fun CloudTrackRow(
    track: CloudTrack,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onTrackMore: (() -> Unit)? = null,
    index: Int? = null,
) {
    val clickModifier = if (onClick != null) Modifier.cloudClickable(onClick = onClick) else Modifier
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colorResource(R.color.surface_raised))
                .then(clickModifier)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            BasicText(
                text = index.toString(),
                modifier = Modifier.width(24.dp),
                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 13.sp, fontWeight = FontWeight.Medium),
            )
        }
        CloudArtworkPlaceholder(size = 40.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = track.title,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = cloudTrackSubtitle(track),
                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onTrackMore != null) {
            CloudTextButton(label = "更多", onClick = onTrackMore)
        }
    }
}

@Composable
internal fun CloudCollectionRow(collection: CloudCollection, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier =
            modifier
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
                text = collection.kind.label,
                style = TextStyle(color = colorResource(R.color.playing_red), fontSize = 11.sp),
                maxLines = 1,
            )
            BasicText(
                text = collection.title,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = cloudCollectionSubtitle(collection),
                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CloudTrackCard(
    track: CloudTrack,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val clickModifier = if (onClick != null) Modifier.cloudClickable(onClick = onClick) else Modifier
    Row(
        modifier =
            modifier
                .width(208.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colorResource(R.color.surface_raised))
                .then(clickModifier)
                .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CloudArtworkPlaceholder(size = 40.dp)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = track.title,
                style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 13.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = cloudArtistLine(track),
                style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CloudKeywordChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    BasicText(
        text = label,
        modifier =
            modifier
                .clip(RoundedCornerShape(16.dp))
                .background(colorResource(R.color.surface_raised))
                .cloudClickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 13.sp),
        maxLines = 1,
    )
}

internal fun cloudHomePreferenceLabel(preference: CloudHomePreference): String =
    when (preference) {
        CloudHomePreference.MyContentOnly -> "只看我的内容"
        CloudHomePreference.Mixed -> "混合"
        CloudHomePreference.RecommendedFirst -> "推荐优先"
    }

@Composable
internal fun CloudHomePreferenceSelector(preference: CloudHomePreference, onPreferenceChange: (CloudHomePreference) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        BasicText(
            text = "首页内容",
            style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp),
        )
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CloudHomePreference.entries.forEach { option ->
                val selected = option == preference
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colorResource(if (selected) R.color.playing_red else R.color.surface_raised))
                            .selectable(
                                selected = selected,
                                interactionSource = interaction,
                                indication = null,
                                enabled = true,
                                role = androidx.compose.ui.semantics.Role.RadioButton,
                                onClick = smartisanClick { onPreferenceChange(option) },
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = cloudHomePreferenceLabel(option),
                        style =
                            TextStyle(
                                color = if (selected) Color.White else colorResource(R.color.text_primary),
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            ),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CloudAccountAvatar(initial: String, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(colorResource(R.color.surface_raised)),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text = initial, style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp, fontWeight = FontWeight.Medium))
    }
}

internal data class CloudEntryItem(
    val label: String,
    val subtitle: String,
    val onClick: () -> Unit,
)

@Composable
internal fun CloudEntryTile(
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .heightIn(min = 62.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colorResource(R.color.surface_raised))
                .cloudClickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = subtitle,
            style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 11.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Entry grid of the cloud home. [entries] keeps the APK entry order; incomplete rows keep equal tile
 * widths so the layout stays aligned.
 */
@Composable
internal fun CloudEntryGrid(
    entries: List<CloudEntryItem>,
    modifier: Modifier = Modifier,
    columns: Int = 3,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.chunked(columns).forEach { rowEntries ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowEntries.forEach { entry ->
                    CloudEntryTile(
                        label = entry.label,
                        subtitle = entry.subtitle,
                        onClick = entry.onClick,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - rowEntries.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun CloudAccountRow(profile: CloudUserProfile?, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val clickModifier = if (onClick != null) Modifier.cloudClickable(onClick = onClick) else Modifier
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colorResource(R.color.surface_raised))
                .then(clickModifier)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (profile != null) {
            CloudAccountAvatar(profile.initial)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                BasicText(text = profile.nickname, style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(text = "已登录云音乐", style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp), maxLines = 1)
            }
            if (onClick != null) {
                BasicText(text = "账号", style = TextStyle(color = colorResource(R.color.playing_red), fontSize = 13.sp))
            }
        } else {
            CloudAccountAvatar("云")
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                BasicText(text = "登录云音乐", style = TextStyle(color = colorResource(R.color.text_primary), fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                BasicText(text = "同步歌单、每日推荐与搜索", style = TextStyle(color = colorResource(R.color.text_tertiary), fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
