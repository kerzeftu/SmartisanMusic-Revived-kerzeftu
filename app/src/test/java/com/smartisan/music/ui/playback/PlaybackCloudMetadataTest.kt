package com.smartisan.music.ui.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.smartisan.music.data.settings.PlaybackLyricsFontSize
import com.smartisan.music.data.settings.PlaybackLyricsLineSpacing
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackCloudMetadataTest {

    private fun cloudMediaItem(
        mediaId: String,
        title: String = "晴天",
        artist: String = "周杰伦",
        album: String? = "叶惠美",
    ): MediaItem {
        val metadata =
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .build()
        return MediaItem.Builder().setMediaId(mediaId).setMediaMetadata(metadata).build()
    }

    @Test
    fun `netease song id resolves from extra media id and uri in priority order`() {
        assertEquals(
            7L,
            resolvePlaybackNeteaseSongId(
                mediaId = "netease:42",
                uriCandidates = listOf("netease://track/42"),
                extraSongId = 7L,
            ),
        )
        assertEquals(
            42L,
            resolvePlaybackNeteaseSongId(
                mediaId = "netease:42",
                uriCandidates = listOf("netease://track/99"),
                extraSongId = null,
            ),
        )
        assertEquals(
            99L,
            resolvePlaybackNeteaseSongId(
                mediaId = "local:1",
                uriCandidates = listOf("content://media/1", "netease://track/99?quality=hires"),
                extraSongId = null,
            ),
        )
        assertNull(resolvePlaybackNeteaseSongId("local:1", listOf("content://media/1"), null))
        assertNull(resolvePlaybackNeteaseSongId("netease:0", listOf("netease://track/0"), null))
        assertNull(resolvePlaybackNeteaseSongId("NETEASE:", listOf("netease://track/abc"), null))
    }

    @Test
    fun `netease song page url is the canonical share link`() {
        assertEquals("https://music.163.com/song?id=123456", neteaseSongPageUrl(123456L))
        assertEquals(
            "https://music.163.com/song?id=42",
            resolvePlaybackShareLinkForSong(
                songId = 42L,
                requestMediaUri = "https://example.com/stream.mp3",
                localMediaUri = "netease://track/42",
            ),
        )
        assertEquals(
            "https://example.com/song",
            resolvePlaybackShareLinkForSong(
                songId = null,
                requestMediaUri = "https://example.com/song",
                localMediaUri = "content://media/external/audio/media/1",
            ),
        )
    }

    @Test
    fun `cloud media item shares canonical song link and metadata text`() {
        val item = cloudMediaItem("netease:42")

        assertEquals("https://music.163.com/song?id=42", item.playbackShareLink())
        val shareText = item.toPlaybackShareText("未知歌曲", "未知歌手")
        assertEquals("晴天 - 周杰伦", shareText.subject)
        assertEquals("晴天\n周杰伦\n叶惠美\nhttps://music.163.com/song?id=42", shareText.body)
    }

    @Test
    fun `cloud media item falls back to text without a link when metadata is incomplete`() {
        val item = cloudMediaItem(mediaId = "cloud:legacy", title = "晴天", artist = "周杰伦", album = null)

        assertNull(item.playbackShareLink())
        val shareText = item.toPlaybackShareText("未知歌曲", "未知歌手")
        assertEquals("晴天 - 周杰伦", shareText.subject)
        assertEquals("晴天\n周杰伦", shareText.body)
    }

    @Test
    fun `parses cloud lrc lyrics into timed embedded lyrics`() {
        val lyrics = parsePlaybackLyricsText("[00:01.00]第一句\n[00:02.50]第二句")

        requireNotNull(lyrics)
        assertTrue(lyrics.isTimeSynced)
        assertEquals(listOf("第一句", "第二句"), lyrics.lines.map { it.text })
        assertEquals(listOf(1_000L, 2_500L), lyrics.lines.map { it.timestampMs })
    }

    @Test
    fun `parses plain cloud lyrics as static text`() {
        val lyrics = parsePlaybackLyricsText("第一段\n\n第二段")

        requireNotNull(lyrics)
        assertEquals(false, lyrics.isTimeSynced)
        assertEquals(listOf("第一段", "", "第二段"), lyrics.lines.map { it.text })
    }

    @Test
    fun `blank cloud lyrics stay absent so fallback copy is shown`() {
        assertNull(parsePlaybackLyricsText(null))
        assertNull(parsePlaybackLyricsText("   \n  "))
    }

    @Test
    fun `cloud lyrics loader requests the song id and parses its raw lrc`() = runBlocking {
        var requestedSongId: Long? = null
        val item = cloudMediaItem("netease:42")

        val lyrics =
            loadPlaybackCloudLyrics(item) { songId ->
                requestedSongId = songId
                "[00:03.00]云歌词"
            }

        assertEquals(42L, requestedSongId)
        assertEquals(listOf("云歌词"), lyrics?.lines?.map { it.text })
        assertEquals(listOf(3_000L), lyrics?.lines?.map { it.timestampMs })
    }

    @Test
    fun `cloud lyrics loader degrades to fallback when repository errors`() = runBlocking {
        val item = cloudMediaItem("netease:42")

        val lyrics =
            loadPlaybackCloudLyrics(item) {
                throw IOException("offline")
            }

        assertNull(lyrics)
    }

    @Test
    fun `cloud lyrics loader skips local media items`() = runBlocking {
        var called = false

        val lyrics =
            loadPlaybackCloudLyrics(cloudMediaItem("local:1")) {
                called = true
                "[00:01.00]local"
            }

        assertFalse(called)
        assertNull(lyrics)
    }

    @Test
    fun `lyrics copy options match persisted preference enums`() {
        assertEquals("歌词设置", PlaybackLyricsCopy.SettingsTitle)
        assertEquals("收起歌词设置", PlaybackLyricsCopy.SettingsExpandedTitle)
        assertEquals("字号", PlaybackLyricsCopy.FontSizeLabel)
        assertEquals("行距", PlaybackLyricsCopy.LineSpacingLabel)
        assertEquals(
            listOf("小", "标准", "大"),
            PlaybackLyricsCopy.fontSizeOptions.map { it.first },
        )
        assertEquals(
            PlaybackLyricsFontSize.entries,
            PlaybackLyricsCopy.fontSizeOptions.map { it.second },
        )
        assertEquals(
            listOf("紧凑", "标准", "宽松"),
            PlaybackLyricsCopy.lineSpacingOptions.map { it.first },
        )
        assertEquals(
            PlaybackLyricsLineSpacing.entries,
            PlaybackLyricsCopy.lineSpacingOptions.map { it.second },
        )
    }
}
