package com.smartisan.music.ui.playback

import com.smartisan.music.data.settings.AudioFxPreset
import com.smartisan.music.data.settings.PlaybackLyricsFontSize
import com.smartisan.music.data.settings.PlaybackLyricsLineSpacing
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.playback.EmbeddedLyrics
import com.smartisan.music.playback.EmbeddedLyricsLine
import com.smartisan.music.playback.EmbeddedLyricsToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackLyricsRenderModelTest {

    private val fallbackLines = listOf(
        "歌曲名",
        "歌手名",
        "轻触“歌词遮罩”切换播放页",
        "轻触“歌词遮罩”切换歌词页",
        "更多提示",
    )

    @Test
    fun `keeps synced lyrics inactive before first timestamp`() {
        val model = buildPlaybackLyricsRenderModel(
            lyrics = EmbeddedLyrics(
                lines = listOf(
                    EmbeddedLyricsLine(text = "第一句", timestampMs = 1_000L),
                    EmbeddedLyricsLine(text = "第二句", timestampMs = 2_000L),
                ),
                isTimeSynced = true,
            ),
            fallbackLines = fallbackLines,
            currentPositionMs = 500L,
        )

        assertEquals(PlaybackLyricsMode.Timed, model.mode)
        assertEquals(0, model.focusIndex)
        assertEquals(0, model.alphaAnchorIndex)
        assertNull(model.highlightedIndex)
    }

    @Test
    fun `keeps all static lyrics lines reachable`() {
        val model = buildPlaybackLyricsRenderModel(
            lyrics = EmbeddedLyrics(
                lines = (1..20).map { index ->
                    EmbeddedLyricsLine(text = "第$index 行")
                },
                isTimeSynced = false,
            ),
            fallbackLines = fallbackLines,
            currentPositionMs = 0L,
        )

        assertEquals(PlaybackLyricsMode.Static, model.mode)
        assertEquals(20, model.lines.size)
        assertEquals("第20 行", model.lines.last().text)
        assertNull(model.highlightedIndex)
    }

    @Test
    fun `centers fallback lyrics on the third line`() {
        val model = buildPlaybackLyricsRenderModel(
            lyrics = null,
            fallbackLines = fallbackLines,
            currentPositionMs = 0L,
        )

        assertEquals(PlaybackLyricsMode.Fallback, model.mode)
        assertEquals(2, model.focusIndex)
        assertEquals(2, model.alphaAnchorIndex)
        assertEquals(2, model.highlightedIndex)
    }

    @Test
    fun `marks active word token on highlighted timed line`() {
        val model = buildPlaybackLyricsRenderModel(
            lyrics = EmbeddedLyrics(
                lines = listOf(
                    EmbeddedLyricsLine(
                        text = "After You",
                        timestampMs = 0L,
                        tokens = listOf(
                            EmbeddedLyricsToken(text = "After", timestampMs = 0L, endTimestampMs = 280L),
                            EmbeddedLyricsToken(text = " ", timestampMs = 280L, endTimestampMs = 560L),
                            EmbeddedLyricsToken(text = "You", timestampMs = 560L, endTimestampMs = 900L),
                        ),
                    ),
                ),
                isTimeSynced = true,
            ),
            fallbackLines = fallbackLines,
            currentPositionMs = 600L,
        )

        assertEquals(0, model.highlightedIndex)
        assertEquals(2, model.lines.single().activeTokenIndex)
        assertEquals(listOf(true, true, true), model.lines.single().tokens.map { it.active })
    }

    @Test
    fun `lyrics font size preference provides at least three persistent options`() {
        val options = PlaybackLyricsFontSize.entries

        assertTrue(options.size >= 3)
        assertEquals(listOf("small", "standard", "large"), options.map { it.preferenceValue })
        assertEquals(PlaybackLyricsFontSize.Standard, PlaybackLyricsFontSize.fromPreference(null))
        assertEquals(PlaybackLyricsFontSize.Small, PlaybackLyricsFontSize.fromPreference("small"))
        assertEquals(PlaybackLyricsFontSize.Large, PlaybackLyricsFontSize.fromPreference("large"))
        assertEquals(PlaybackLyricsFontSize.Standard, PlaybackLyricsFontSize.fromPreference("huge"))
    }

    @Test
    fun `lyrics line spacing preference round trips and defaults to standard`() {
        assertEquals(
            PlaybackLyricsLineSpacing.Standard,
            PlaybackLyricsLineSpacing.fromPreference(null),
        )
        PlaybackLyricsLineSpacing.entries.forEach { option ->
            assertEquals(option, PlaybackLyricsLineSpacing.fromPreference(option.preferenceValue))
        }
    }

    @Test
    fun `lyrics preferences default to standard without changing playback settings defaults`() {
        val settings = PlaybackSettings()

        assertEquals(PlaybackLyricsFontSize.Standard, settings.lyricsFontSize)
        assertEquals(PlaybackLyricsLineSpacing.Standard, settings.lyricsLineSpacing)
        assertTrue(settings.scratchEnabled)
        assertFalse(settings.hidePlayerAxisEnabled)
        assertFalse(settings.popcornSoundEnabled)
        assertEquals(AudioFxPreset.Original, settings.audioFxPreset)
    }
}
