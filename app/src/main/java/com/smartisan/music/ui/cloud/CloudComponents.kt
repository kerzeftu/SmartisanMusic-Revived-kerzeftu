package com.smartisan.music.ui.cloud

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.ui.components.SmartisanTitleBar
import com.smartisan.music.ui.components.SmartisanTitleBarAction
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanPainterBackground
import com.smartisan.music.ui.components.smartisanPressedTextColor
import com.smartisan.music.ui.components.smartisanShadowBackground
import com.smartisan.music.ui.components.smartisanStateColor
import com.smartisan.music.ui.components.smartisanTextSize

@Composable
internal fun Modifier.cloudClickable(
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClick: () -> Unit,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
): Modifier {
    return clickable(
        interactionSource = interactionSource,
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
                    contentDescription = stringResource(R.string.back),
                    onClick = onBack,
                )
            } else {
                null
            },
    )
}

/** Hairline matching the author's list dividers; [startInset] aligns it with list text. */
@Composable
internal fun CloudDivider(modifier: Modifier = Modifier, startInset: Dp = 0.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = startInset)
            .height(dimensionResource(R.dimen.listview_dividerHeight))
            .background(colorResource(R.color.listview_divider_color))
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
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style =
                    TextStyle(
                        color = colorResource(R.color.text_primary),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = subtitle,
                    style =
                        TextStyle(
                            color = colorResource(R.color.text_tertiary),
                            fontSize = 13.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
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
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    BasicText(
        text = label,
        modifier =
            modifier
                .clip(RoundedCornerShape(4.dp))
                .cloudClickable(interactionSource = interaction, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        style =
            TextStyle(
                color = smartisanStateColor(R.color.red_btn_text_color_selector, pressed = pressed),
                fontSize = smartisanTextSize(R.dimen.settings_item_tips_text_size),
                fontWeight = FontWeight.Medium,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
    )
}

@Composable
internal fun CloudFillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    Box(
        modifier =
            modifier
                .heightIn(min = 38.dp)
                .smartisanPainterBackground(
                    rememberSmartisanDrawablePainter(
                        R.drawable.btn_red_bg_selector,
                        enabled = enabled,
                        pressed = pressed,
                    )
                )
                .alpha(if (enabled) 1f else 0.45f)
                .cloudClickable(enabled = enabled, interactionSource = interaction, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style =
                TextStyle(
                    color =
                        smartisanStateColor(
                            R.color.red_btn_text_color_selector,
                            enabled = enabled,
                            pressed = pressed,
                        ),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
    }
}

@Composable
internal fun CloudSearchEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(32.dp)
                .smartisanPainterBackground(rememberSmartisanDrawablePainter(R.drawable.search_field))
                .cloudClickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Image(
            painter = painterResource(R.drawable.search_bar_left_icon),
            contentDescription = null,
            modifier = Modifier.padding(start = 6.dp).width(24.dp).height(30.dp),
        )
        BasicText(
            text = "搜索歌曲、歌手、歌单",
            modifier = Modifier.padding(start = 36.dp, end = 12.dp),
            style =
                TextStyle(
                    color = colorResource(R.color.text_tertiary),
                    fontSize = 14.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun CloudNoticeBar(message: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(colorResource(R.color.surface_raised_soft))
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = message,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            style =
                TextStyle(
                    color = colorResource(R.color.setting_item_summary_text_color),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
        if (actionLabel != null && onAction != null) {
            CloudTextButton(actionLabel, onAction)
        }
    }
}

@Composable
internal fun CloudStateCard(title: String, message: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(colorResource(R.color.surface_raised_soft))
                .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        BasicText(
            text = title,
            style =
                TextStyle(
                    color = colorResource(R.color.text_primary),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
        Spacer(Modifier.height(5.dp))
        BasicText(
            text = message,
            style =
                TextStyle(
                    color = colorResource(R.color.setting_item_summary_text_color),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            CloudTextButton(actionLabel, onAction, Modifier.align(Alignment.End))
        }
    }
}

@Composable
internal fun CloudLoadingRow(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colorResource(R.color.playing_red), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        BasicText(
            text = text,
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
internal fun CloudArtworkPlaceholder(modifier: Modifier = Modifier, size: Dp = 48.dp) {
    Image(
        painter = rememberSmartisanDrawablePainter(R.drawable.noalbumcover_120),
        contentDescription = null,
        modifier = modifier.size(size).clip(RoundedCornerShape(2.dp)),
        contentScale = ContentScale.Crop,
    )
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
    showDivider: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    val clickModifier = if (onClick != null) Modifier.cloudClickable(interactionSource = interaction, onClick = onClick) else Modifier
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = dimensionResource(R.dimen.list_item_min_height))
                    .smartisanPainterBackground(
                        rememberSmartisanDrawablePainter(R.drawable.listview_selector, pressed = pressed)
                    )
                    .then(clickModifier)
                    .padding(start = dimensionResource(R.dimen.common_padding_left), end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (index != null) {
                BasicText(
                    text = index.toString(),
                    modifier = Modifier.width(22.dp),
                    style =
                        TextStyle(
                            color = colorResource(R.color.song_index_text_color),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                )
            }
            CloudArtworkPlaceholder(size = dimensionResource(R.dimen.listview_item_image_width))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp, horizontal = 0.dp)) {
                BasicText(
                    text = track.title,
                    style =
                        TextStyle(
                            color = smartisanPressedTextColor(colorResource(R.color.setting_item_text_color), pressed),
                            fontSize = smartisanTextSize(R.dimen.text_size_large),
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = cloudTrackSubtitle(track),
                    style =
                        TextStyle(
                            color = smartisanPressedTextColor(colorResource(R.color.list_text_color_small), pressed),
                            fontSize = smartisanTextSize(R.dimen.text_size_micro),
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onTrackMore != null) {
                val moreInteraction = remember { MutableInteractionSource() }
                val morePressed by moreInteraction.collectSmartisanPressedAsState()
                Image(
                    painter =
                        rememberSmartisanDrawablePainter(
                            R.drawable.btn_more_selector,
                            pressed = pressed || morePressed,
                        ),
                    contentDescription = stringResource(R.string.tab_more),
                    modifier =
                        Modifier.padding(horizontal = 4.dp)
                            .clickable(
                                interactionSource = moreInteraction,
                                indication = null,
                                role = Role.Button,
                                onClick = smartisanClick(onTrackMore),
                            ),
                )
            }
        }
        if (showDivider) {
            val inset =
                if (index != null) 58.dp else dimensionResource(R.dimen.common_padding_left) + dimensionResource(R.dimen.listview_item_image_width)
            CloudDivider(startInset = inset)
        }
    }
}

@Composable
internal fun CloudCollectionRow(collection: CloudCollection, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = dimensionResource(R.dimen.list_item_min_height))
                .smartisanPainterBackground(
                    rememberSmartisanDrawablePainter(R.drawable.listview_selector, pressed = pressed)
                )
                .cloudClickable(interactionSource = interaction, onClick = onClick)
                .padding(start = dimensionResource(R.dimen.common_padding_left), end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CloudArtworkPlaceholder(size = dimensionResource(R.dimen.listview_item_image_width))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp, top = 6.dp, bottom = 6.dp)) {
            BasicText(
                text = collection.title,
                style =
                    TextStyle(
                        color = smartisanPressedTextColor(colorResource(R.color.setting_item_text_color), pressed),
                        fontSize = smartisanTextSize(R.dimen.text_size_large),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = cloudCollectionSecondaryLine(collection),
                style =
                    TextStyle(
                        color = smartisanPressedTextColor(colorResource(R.color.list_text_color_small), pressed),
                        fontSize = smartisanTextSize(R.dimen.text_size_micro),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Image(
            painter = rememberSmartisanDrawablePainter(R.drawable.selector_list_content_item_arrow, pressed = pressed),
            contentDescription = null,
            contentScale = ContentScale.Inside,
        )
    }
}

private fun cloudCollectionSecondaryLine(collection: CloudCollection): String {
    val details = cloudCollectionSubtitle(collection)
    return if (details == collection.kind.label) details else "${collection.kind.label} · $details"
}

@Composable
internal fun CloudTrackCard(
    track: CloudTrack,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    val clickModifier = if (onClick != null) Modifier.cloudClickable(interactionSource = interaction, onClick = onClick) else Modifier
    Row(
        modifier =
            modifier
                .width(208.dp)
                .clip(RoundedCornerShape(4.dp))
                .smartisanPainterBackground(
                    rememberSmartisanDrawablePainter(R.drawable.listview_selector, pressed = pressed)
                )
                .then(clickModifier)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CloudArtworkPlaceholder(size = dimensionResource(R.dimen.listview_item_image_width))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = track.title,
                style =
                    TextStyle(
                        color = smartisanPressedTextColor(colorResource(R.color.setting_item_text_color), pressed),
                        fontSize = smartisanTextSize(R.dimen.text_size_small),
                        fontWeight = FontWeight.Medium,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = cloudArtistLine(track),
                style =
                    TextStyle(
                        color = smartisanPressedTextColor(colorResource(R.color.list_text_color_small), pressed),
                        fontSize = smartisanTextSize(R.dimen.text_size_micro),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CloudKeywordChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    Box(
        modifier =
            modifier
                .height(30.dp)
                .defaultMinSize(minWidth = 48.dp)
                .smartisanPainterBackground(
                    rememberSmartisanDrawablePainter(
                        if (pressed) R.drawable.search_badge_grey_p else R.drawable.search_badge_grey
                    )
                )
                .cloudClickable(interactionSource = interaction, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp),
            style =
                TextStyle(
                    color = colorResource(R.color.text_tertiary),
                    fontSize = smartisanTextSize(R.dimen.settings_item_tips_text_size),
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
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
            style =
                TextStyle(
                    color = colorResource(R.color.text_tertiary),
                    fontSize = 12.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
        Spacer(Modifier.height(6.dp))
        val options = CloudHomePreference.entries
        Row(modifier = Modifier.fillMaxWidth().height(36.dp).selectableGroup()) {
            options.forEachIndexed { index, option ->
                val selected = option == preference
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectSmartisanPressedAsState()
                val selectorRes =
                    when (index) {
                        0 -> R.drawable.selector_small_btn_filter_left
                        options.lastIndex -> R.drawable.selector_small_btn_filter_right
                        else -> R.drawable.selector_small_btn_filter_middle
                    }
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .smartisanPainterBackground(
                                rememberSmartisanDrawablePainter(
                                    selectorRes,
                                    pressed = pressed,
                                    activated = selected,
                                )
                            )
                            .semantics { this.selected = selected }
                            .selectable(
                                selected = selected,
                                interactionSource = interaction,
                                indication = null,
                                enabled = true,
                                role = Role.RadioButton,
                                onClick = smartisanClick { onPreferenceChange(option) },
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = cloudHomePreferenceLabel(option),
                        style =
                            TextStyle(
                                color =
                                    smartisanStateColor(
                                        R.color.filter_button_text_color,
                                        pressed = pressed,
                                        activated = selected,
                                    ),
                                fontSize = smartisanTextSize(R.dimen.text_size_small),
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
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
    @DrawableRes val iconRes: Int? = null,
)

@Composable
internal fun CloudEntryTile(
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    Column(
        modifier =
            modifier
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(4.dp))
                .smartisanPainterBackground(
                    rememberSmartisanDrawablePainter(R.drawable.listview_selector, pressed = pressed)
                )
                .cloudClickable(interactionSource = interaction, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        BasicText(
            text = label,
            style =
                TextStyle(
                    color = smartisanPressedTextColor(colorResource(R.color.setting_item_text_color), pressed),
                    fontSize = smartisanTextSize(R.dimen.text_size_large),
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = subtitle,
            style =
                TextStyle(
                    color = smartisanPressedTextColor(colorResource(R.color.list_text_color_small), pressed),
                    fontSize = smartisanTextSize(R.dimen.text_size_micro),
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Row position inside a grouped entry list; matches the author's grouped list backgrounds. */
internal enum class CloudEntryRowPosition(val background: Int, val shadow: Int) {
    Single(R.drawable.group_list_item_bg_single, R.drawable.list_content_item_single_shadow),
    Top(R.drawable.group_list_item_bg_top, R.drawable.list_content_item_top_shadow),
    Middle(R.drawable.group_list_item_bg_mid, R.drawable.list_content_item_middle_shadow),
    Bottom(R.drawable.group_list_item_bg_bottom, R.drawable.list_content_item_bottom_shadow);

    companion object {
        fun at(index: Int, count: Int): CloudEntryRowPosition =
            when {
                count <= 1 -> Single
                index == 0 -> Top
                index == count - 1 -> Bottom
                else -> Middle
            }
    }
}

/** Compact author-style entrance row: 60dp grouped list row with optional 36dp icon and chevron. */
@Composable
internal fun CloudEntryRow(
    entry: CloudEntryItem,
    modifier: Modifier = Modifier,
    position: CloudEntryRowPosition = CloudEntryRowPosition.Single,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = dimensionResource(R.dimen.list_item_min_height))
                .smartisanShadowBackground(
                    position.background,
                    position.shadow,
                    pressed = pressed,
                    focused = focused,
                )
                .clickable(interaction, null, role = Role.Button, onClick = smartisanClick(entry.onClick))
                .padding(
                    start =
                        if (entry.iconRes != null) 0.dp
                        else dimensionResource(R.dimen.settings_row_content_margin_start),
                    end = dimensionResource(R.dimen.listview_items_margin_right),
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (entry.iconRes != null) {
            Box(
                modifier = Modifier.size(dimensionResource(R.dimen.left_icon_area_width)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = rememberSmartisanDrawablePainter(entry.iconRes, pressed = pressed, focused = focused),
                    contentDescription = null,
                    modifier = Modifier.sizeIn(maxWidth = 36.dp, maxHeight = 36.dp),
                )
            }
        }
        Column(
            modifier =
                Modifier.weight(1f)
                    .padding(end = dimensionResource(R.dimen.settings_row_title_accessory_gap))
        ) {
            BasicText(
                text = entry.label,
                style =
                    TextStyle(
                        color =
                            smartisanStateColor(
                                R.color.setting_item_text_colorlist,
                                pressed = pressed,
                                focused = focused,
                            ),
                        fontSize = smartisanTextSize(R.dimen.primary_text_size),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.subtitle.isNotBlank()) {
                BasicText(
                    text = entry.subtitle,
                    modifier = Modifier.padding(top = 1.dp),
                    style =
                        TextStyle(
                            color =
                                smartisanStateColor(
                                    R.color.setting_item_summary_text_colorlist,
                                    pressed = pressed,
                                    focused = focused,
                                ),
                            fontSize = smartisanTextSize(R.dimen.text_size_small),
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Image(
            painter =
                rememberSmartisanDrawablePainter(
                    R.drawable.selector_list_content_item_arrow,
                    pressed = pressed,
                    focused = focused,
                ),
            contentDescription = null,
            contentScale = ContentScale.Inside,
        )
    }
}

/** Compact grouped entrance rows in the author's order; replaces a grid of large option cards. */
@Composable
internal fun CloudEntryGroup(entries: List<CloudEntryItem>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        entries.forEachIndexed { index, entry ->
            CloudEntryRow(entry = entry, position = CloudEntryRowPosition.at(index, entries.size))
        }
    }
}

/**
 * Legacy home entry API kept for existing call sites. Entries now render as the author's compact
 * grouped rows; [columns] is retained only for source compatibility.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun CloudEntryGrid(
    entries: List<CloudEntryItem>,
    modifier: Modifier = Modifier,
    columns: Int = 3,
) {
    CloudEntryGroup(entries, modifier)
}

@Composable
internal fun CloudAccountRow(profile: CloudUserProfile?, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val clickModifier =
        if (onClick != null) {
            Modifier.clickable(interaction, null, role = Role.Button, onClick = smartisanClick(onClick))
        } else {
            Modifier
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = dimensionResource(R.dimen.list_item_min_height))
                .smartisanShadowBackground(
                    R.drawable.group_list_item_bg_single,
                    R.drawable.list_content_item_single_shadow,
                    pressed = pressed,
                    focused = focused,
                )
                .then(clickModifier)
                .padding(
                    start = dimensionResource(R.dimen.settings_row_content_margin_start),
                    end = dimensionResource(R.dimen.listview_items_margin_right),
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CloudAccountAvatar(if (profile != null) profile.initial else "云", size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(
            modifier =
                Modifier.weight(1f)
                    .padding(end = dimensionResource(R.dimen.settings_row_title_accessory_gap))
        ) {
            if (profile != null) {
                BasicText(
                    text = profile.nickname,
                    style =
                        TextStyle(
                            color =
                                smartisanStateColor(
                                    R.color.setting_item_text_colorlist,
                                    pressed = pressed,
                                    focused = focused,
                                ),
                            fontSize = smartisanTextSize(R.dimen.text_size_large),
                            fontWeight = FontWeight.Medium,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = "已登录云音乐",
                    style =
                        TextStyle(
                            color =
                                smartisanStateColor(
                                    R.color.setting_item_summary_text_colorlist,
                                    pressed = pressed,
                                    focused = focused,
                                ),
                            fontSize = smartisanTextSize(R.dimen.text_size_small),
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            } else {
                BasicText(
                    text = "登录云音乐",
                    style =
                        TextStyle(
                            color =
                                smartisanStateColor(
                                    R.color.setting_item_text_colorlist,
                                    pressed = pressed,
                                    focused = focused,
                                ),
                            fontSize = smartisanTextSize(R.dimen.text_size_large),
                            fontWeight = FontWeight.Medium,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
                BasicText(
                    text = "同步歌单、每日推荐与搜索",
                    style =
                        TextStyle(
                            color =
                                smartisanStateColor(
                                    R.color.setting_item_summary_text_colorlist,
                                    pressed = pressed,
                                    focused = focused,
                                ),
                            fontSize = smartisanTextSize(R.dimen.text_size_small),
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onClick != null) {
            Image(
                painter =
                    rememberSmartisanDrawablePainter(
                        R.drawable.selector_list_content_item_arrow,
                        pressed = pressed,
                        focused = focused,
                    ),
                contentDescription = null,
                contentScale = ContentScale.Inside,
            )
        }
    }
}
