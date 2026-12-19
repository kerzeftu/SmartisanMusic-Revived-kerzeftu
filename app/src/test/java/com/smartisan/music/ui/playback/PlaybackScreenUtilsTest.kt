package com.smartisan.music.ui.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackScreenUtilsTest {

    @Test
    fun `format playback time matches the player labels`() {
        assertEquals("0:00", formatPlaybackTime(-1L))
        assertEquals("1:05", formatPlaybackTime(65_000L))
        assertEquals("1:01:05", formatPlaybackTime(3_665_000L))
    }

    @Test
    fun `fraction from position clamps to valid range`() {
        assertEquals(0f, fractionFromPosition(positionX = -12f, trackWidthPx = 120), 0.0001f)
        assertEquals(0.5f, fractionFromPosition(positionX = 60f, trackWidthPx = 120), 0.0001f)
        assertEquals(1f, fractionFromPosition(positionX = 132f, trackWidthPx = 120), 0.0001f)
    }

    @Test
    fun `share text contains title artist album and available link`() {
        val shareText =
            buildPlaybackShareText(
                title = " 夜曲 ",
                artist = " 周杰伦 ",
                albumTitle = " 十一月的萧邦 ",
                link = " https://music.163.com/song?id=1 ",
            )

        assertEquals("夜曲 - 周杰伦", shareText.subject)
        assertEquals(
            "夜曲\n周杰伦\n十一月的萧邦\nhttps://music.163.com/song?id=1",
            shareText.body,
        )
    }

    @Test
    fun `share text omits missing album and link`() {
        val shareText =
            buildPlaybackShareText(
                title = "晴天",
                artist = "周杰伦",
                albumTitle = "   ",
                link = null,
            )

        assertEquals("晴天 - 周杰伦", shareText.subject)
        assertEquals("晴天\n周杰伦", shareText.body)
    }

    @Test
    fun `share link prefers request media uri and only accepts http links`() {
        assertEquals(
            "https://music.163.com/song?id=42",
            resolvePlaybackShareLink(
                requestMediaUri = " https://music.163.com/song?id=42 ",
                localMediaUri = "content://media/external/audio/media/1",
                additionalCandidates =
                    listOf(
                        "content://media/external/audio/media/2",
                        "http://example.com/song",
                    ),
            ),
        )
        assertEquals(
            "http://example.com/song",
            resolvePlaybackShareLink(
                requestMediaUri = null,
                localMediaUri = "content://media/external/audio/media/1",
                additionalCandidates = listOf("web link", "http://example.com/song"),
            ),
        )
        assertNull(
            resolvePlaybackShareLink(
                requestMediaUri = null,
                localMediaUri = "content://media/external/audio/media/1",
            )
        )
    }
}
