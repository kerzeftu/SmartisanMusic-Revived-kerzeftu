package com.smartisan.music.ui.settings.cloud

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.smartisan.music.R
import com.smartisan.music.ui.components.SmartisanSwitch
import com.smartisan.music.ui.components.SmartisanTitleBar
import com.smartisan.music.ui.components.SmartisanTitleBarAction
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.rememberSmartisanSwitchState
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanPainterBackground
import com.smartisan.music.ui.components.smartisanShadowBackground
import com.smartisan.music.ui.components.smartisanStateColor
import com.smartisan.music.ui.components.smartisanTextSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val OnlineSectionTitle = "账号与在线音乐"
private const val AccountRowTitle = "网易云音乐账号"
private const val AudioQualityRowTitle = "在线播放音质"
private const val RealIpRowTitle = "国内 IP 伪装"
private const val ClearCacheRowTitle = "清理在线缓存"
private const val ClearCacheSuccessMessage = "已清理在线缓存"
private const val ClearCacheFailureMessage = "清理在线缓存失败，请重试"
private const val ClearCacheInProgressMessage = "正在清理…"
private const val SaveFailureMessage = "设置保存失败，请重试"

/**
 * Creates the production controller once per composition. Safe to call from
 * any settings entry point; the controller reads the shared
 * `netease_preferences` DataStore and `NeteaseCache`.
 */
@Composable
internal fun rememberNeteaseOnlineSettingsController(): NeteaseOnlineSettingsController {
    val context = LocalContext.current.applicationContext
    return remember(context) { NeteaseOnlineSettingsController.fromContext(context) }
}

/**
 * The APK's "账号与在线音乐" settings section: account row, online audio
 * quality row, domestic IP spoofing switch and clear-cache row in one group
 * (`Top`, `Middle`, `Middle`, `Bottom` shapes). Inline this section above the
 * playback section of the root settings page to match the APK, supplying
 * [onAccountClick] (login page) and [onAudioQualityClick] (quality picker).
 */
@Composable
internal fun NeteaseOnlineSettingsSection(
    controller: NeteaseOnlineSettingsController,
    onAccountClick: (() -> Unit)?,
    onAudioQualityClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState(initial = NeteaseOnlineSettingsState())
    val scope = rememberCoroutineScope()
    var clearing by remember { mutableStateOf(false) }
    var cacheFailed by remember { mutableStateOf<Boolean?>(null) }
    var saveFailed by remember { mutableStateOf(false) }

    Column(modifier) {
        OnlineSettingsSection(OnlineSectionTitle) {
            OnlineValueRow(
                title = AccountRowTitle,
                value = state.accountSummary,
                arrow = onAccountClick != null,
                shape = OnlineRowShape.Top,
                enabled = true,
                onClick = onAccountClick,
            )
            OnlineValueRow(
                title = AudioQualityRowTitle,
                value = state.audioQualitySummary,
                arrow = true,
                shape = OnlineRowShape.Middle,
                enabled = true,
                onClick = onAudioQualityClick,
            )
            OnlineSwitchRow(
                title = RealIpRowTitle,
                checked = state.useRealIp,
                shape = OnlineRowShape.Middle,
                onChange = { enabled ->
                    scope.launch {
                        val result = runCatching { controller.setRealIpEnabled(enabled) }
                        saveFailed = result.isFailure
                    }
                },
            )
            OnlineValueRow(
                title = ClearCacheRowTitle,
                value = if (clearing) ClearCacheInProgressMessage else "",
                arrow = false,
                shape = OnlineRowShape.Bottom,
                enabled = !clearing,
                onClick = {
                    if (!clearing) {
                        clearing = true
                        cacheFailed = null
                        scope.launch {
                            val result = try {
                                withContext(Dispatchers.IO) { controller.clearOnlineCache() }
                            } catch (_: Exception) {
                                NeteaseOnlineCacheClearResult(failedEntries = listOf("unknown"))
                            }
                            cacheFailed = !result.isSuccess
                            clearing = false
                        }
                    }
                },
            )
        }
        if (saveFailed) {
            OnlineStatusLine(SaveFailureMessage, isError = true)
        }
        cacheFailed?.let { failed ->
            OnlineStatusLine(
                if (failed) ClearCacheFailureMessage else ClearCacheSuccessMessage,
                isError = failed,
            )
        }
    }
}

/**
 * Self-contained "账号与在线音乐" settings page: renders the section inside a
 * scaffold with a back title bar and opens the 8-option quality picker
 * internally. Wire this as a settings secondary page (or any full-screen
 * destination) when the inline section is not used.
 */
@Composable
internal fun NeteaseOnlineSettingsRoute(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    controller: NeteaseOnlineSettingsController = rememberNeteaseOnlineSettingsController(),
    onAccountClick: (() -> Unit)? = null,
) {
    var showQualityPicker by remember { mutableStateOf(false) }
    BackHandler(enabled = active && showQualityPicker) { showQualityPicker = false }
    if (showQualityPicker) {
        NeteaseAudioQualityPage(
            active = active,
            controller = controller,
            onClose = { showQualityPicker = false },
            modifier = modifier,
        )
    } else {
        OnlineSettingsScaffold(active, OnlineSectionTitle, onClose, modifier) {
            NeteaseOnlineSettingsSection(
                controller = controller,
                onAccountClick = onAccountClick,
                onAudioQualityClick = { showQualityPicker = true },
            )
        }
    }
}

/**
 * Quality picker page mirroring the APK's 8 quality options (title + bitrate
 * summary, radio indicator on the selected entry). Selection persists through
 * the controller; a failed save is shown inline and leaves the old value.
 */
@Composable
internal fun NeteaseAudioQualityPage(
    active: Boolean,
    controller: NeteaseOnlineSettingsController,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState(initial = NeteaseOnlineSettingsState())
    val scope = rememberCoroutineScope()
    var saveFailed by remember { mutableStateOf(false) }
    OnlineSettingsScaffold(active, AudioQualityRowTitle, onClose, modifier) {
        Spacer(Modifier.height(dimensionResource(R.dimen.list_item_vertical_gap)))
        Column(Modifier.selectableGroup()) {
            NeteaseAudioQualityOptions.forEachIndexed { index, option ->
                val source = remember { MutableInteractionSource() }
                val pressed by source.collectSmartisanPressedAsState()
                val selected = option.quality == state.audioQuality
                OnlineSettingsRow(
                    title = option.title,
                    summary = option.summary,
                    shape = OnlineRowShape.at(index, NeteaseAudioQualityOptions.size),
                    enabled = true,
                    source = source,
                    modifier = Modifier.selectable(
                        selected = selected,
                        interactionSource = source,
                        indication = null,
                        role = Role.RadioButton,
                        onClick = smartisanClick {
                            saveFailed = false
                            if (!selected) {
                                scope.launch {
                                    val result = runCatching {
                                        controller.selectAudioQuality(option.quality)
                                    }
                                    saveFailed = result.isFailure
                                }
                            }
                        },
                    ),
                    titleAccessoryGap = 10.dp,
                ) {
                    Box(
                        Modifier.padding(end = 6.dp)
                            .size(28.dp)
                    ) {
                        if (selected) {
                            Image(
                                rememberSmartisanDrawablePainter(
                                    R.drawable.selector_radio_choice,
                                    pressed = pressed,
                                ),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Inside,
                            )
                        }
                    }
                }
            }
        }
        if (saveFailed) {
            OnlineStatusLine(SaveFailureMessage, isError = true)
        }
        Spacer(Modifier.height(dimensionResource(R.dimen.list_item_vertical_gap)))
    }
}

@Composable
private fun OnlineSettingsScaffold(
    active: Boolean,
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    Column(modifier.fillMaxSize().background(colorResource(R.color.page_background))) {
        if (active) {
            val back = SmartisanTitleBarAction(
                iconRes = R.drawable.standard_icon_back_selector,
                contentDescription = stringResource(R.string.back),
                onClick = onClose,
            )
            SmartisanTitleBar(title, navigationIcon = back)
            Column(
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .smartisanPainterBackground(
                        rememberSmartisanDrawablePainter(R.drawable.account_background)
                    )
                    .verticalScroll(scroll)
                    .padding(horizontal = dimensionResource(R.dimen.list_item_left_right_margin)),
                content = content,
            )
        }
    }
}

@Composable
private fun OnlineSettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    OnlineSettingsGap()
    BasicText(
        title,
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 7.dp),
        style = onlineSettingsTextStyle(summary = true).copy(fontWeight = FontWeight.Bold),
    )
    Column(Modifier.fillMaxWidth(), content = content)
}

@Composable
private fun OnlineSettingsGap() {
    Spacer(Modifier.height(dimensionResource(R.dimen.list_item_vertical_gap)))
}

@Composable
private fun OnlineStatusLine(text: String, isError: Boolean) {
    BasicText(
        text,
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp),
        style = onlineSettingsTextStyle(summary = true).copy(
            color = if (isError) colorResource(R.color.playing_red)
            else smartisanStateColor(R.color.blue_btn_text_color_selector),
            textAlign = TextAlign.Center,
        ),
    )
}

@Composable
private fun OnlineValueRow(
    title: String,
    value: String,
    arrow: Boolean,
    shape: OnlineRowShape,
    enabled: Boolean,
    onClick: (() -> Unit)?,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectSmartisanPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val clickModifier =
        if (onClick != null) {
            Modifier.clickable(source, null, onClick = smartisanClick(onClick))
        } else {
            Modifier
        }
    OnlineSettingsRow(
        title,
        null,
        shape,
        enabled,
        source,
        clickModifier,
    ) {
        if (value.isNotEmpty()) {
            BasicText(
                value,
                Modifier.padding(end = if (arrow) 2.dp else 10.dp),
                style =
                    onlineSettingsTextStyle(summary = true)
                        .copy(
                            color =
                                smartisanStateColor(
                                    R.color.blue_btn_text_color_selector,
                                    enabled = enabled,
                                    pressed = pressed,
                                    focused = focused,
                                )
                        ),
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
        if (arrow) {
            Image(
                rememberSmartisanDrawablePainter(
                    R.drawable.selector_list_content_item_arrow,
                    enabled = enabled,
                    pressed = pressed,
                    focused = focused,
                ),
                contentDescription = null,
                modifier = Modifier.alpha(if (enabled) 1f else 0.62f),
                contentScale = ContentScale.Inside,
            )
        }
    }
}

@Composable
private fun OnlineSwitchRow(
    title: String,
    checked: Boolean,
    shape: OnlineRowShape,
    onChange: (Boolean) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val switchState = rememberSmartisanSwitchState(checked, enabled = true, onCheckedChange = onChange)
    OnlineSettingsRow(
        title,
        null,
        shape,
        true,
        source,
        Modifier.toggleable(
            value = checked,
            interactionSource = source,
            indication = null,
            enabled = true,
            role = Role.Switch,
            onValueChange = { switchState.toggle() },
        ),
    ) {
        SmartisanSwitch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.clearAndSetSemantics {},
            enabled = true,
            state = switchState,
        )
    }
}

@Composable
private fun OnlineSettingsRow(
    title: String,
    summary: String?,
    shape: OnlineRowShape,
    enabled: Boolean,
    source: MutableInteractionSource,
    modifier: Modifier,
    titleAlpha: Float = if (enabled) 1f else 0.62f,
    titleAccessoryGap: Dp? = null,
    accessory: @Composable RowScope.() -> Unit,
) {
    val pressed by source.collectSmartisanPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val localeDirection = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier.fillMaxWidth()
                .height(dimensionResource(R.dimen.list_item_min_height))
                .smartisanShadowBackground(
                    shape.background,
                    shape.shadow,
                    enabled,
                    pressed,
                    focused = focused,
                )
                .then(modifier)
                .padding(
                    start = dimensionResource(R.dimen.settings_row_content_margin_start),
                    end = dimensionResource(R.dimen.settings_row_accessory_margin_end),
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f)
                    .padding(
                        end =
                            titleAccessoryGap
                                ?: dimensionResource(R.dimen.settings_row_title_accessory_gap)
                    )
                    .alpha(titleAlpha)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides localeDirection) {
                    BasicText(
                        title,
                        Modifier.fillMaxWidth(),
                        style =
                            onlineSettingsTextStyle()
                                .copy(
                                    color =
                                        smartisanStateColor(
                                            R.color.setting_item_text_colorlist,
                                            enabled,
                                            pressed,
                                            focused = focused,
                                        )
                                ),
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (summary != null) {
                        BasicText(
                            summary,
                            Modifier.fillMaxWidth(),
                            style =
                                onlineSettingsTextStyle(summary = true)
                                    .copy(
                                        color =
                                            smartisanStateColor(
                                                R.color.setting_item_summary_text_colorlist,
                                                enabled,
                                                pressed,
                                                focused = focused,
                                            )
                                    ),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            accessory()
        }
    }
}

@Composable
private fun onlineSettingsTextStyle(summary: Boolean = false) =
    TextStyle(
        fontSize =
            smartisanTextSize(
                if (summary) R.dimen.settings_item_tips_text_size else R.dimen.primary_text_size
            ),
        color =
            colorResource(
                if (summary) R.color.setting_item_summary_text_color
                else R.color.setting_item_text_color
            ),
        platformStyle = PlatformTextStyle(includeFontPadding = true),
    )

private enum class OnlineRowShape(val background: Int, val shadow: Int) {
    Single(R.drawable.group_list_item_bg_single, R.drawable.list_content_item_single_shadow),
    Top(R.drawable.group_list_item_bg_top, R.drawable.list_content_item_top_shadow),
    Middle(R.drawable.group_list_item_bg_mid, R.drawable.list_content_item_middle_shadow),
    Bottom(R.drawable.group_list_item_bg_bottom, R.drawable.list_content_item_bottom_shadow);

    companion object {
        fun at(index: Int, count: Int) =
            when {
                count == 1 -> Single
                index == 0 -> Top
                index == count - 1 -> Bottom
                else -> Middle
            }
    }
}
