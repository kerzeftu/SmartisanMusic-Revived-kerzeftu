package com.smartisan.music.ui.playback

import com.smartisan.music.data.settings.PlaybackLyricsFontSize
import com.smartisan.music.data.settings.PlaybackLyricsLineSpacing

/**
 * Single source of truth for the lyrics settings overlay copy so the bar, the persisted
 * preference values and the UI tests cannot drift apart.
 */
internal object PlaybackLyricsCopy {
    const val SettingsTitle = "歌词设置"
    const val SettingsExpandedTitle = "收起歌词设置"
    const val FontSizeLabel = "字号"
    const val LineSpacingLabel = "行距"

    val fontSizeOptions: List<Pair<String, PlaybackLyricsFontSize>> =
        PlaybackLyricsFontSize.entries.map { option -> fontSizeOptionLabel(option) to option }

    val lineSpacingOptions: List<Pair<String, PlaybackLyricsLineSpacing>> =
        PlaybackLyricsLineSpacing.entries.map { option -> lineSpacingOptionLabel(option) to option }

    fun fontSizeOptionLabel(option: PlaybackLyricsFontSize): String {
        return when (option) {
            PlaybackLyricsFontSize.Small -> "小"
            PlaybackLyricsFontSize.Standard -> "标准"
            PlaybackLyricsFontSize.Large -> "大"
        }
    }

    fun lineSpacingOptionLabel(option: PlaybackLyricsLineSpacing): String {
        return when (option) {
            PlaybackLyricsLineSpacing.Compact -> "紧凑"
            PlaybackLyricsLineSpacing.Standard -> "标准"
            PlaybackLyricsLineSpacing.Relaxed -> "宽松"
        }
    }
}
