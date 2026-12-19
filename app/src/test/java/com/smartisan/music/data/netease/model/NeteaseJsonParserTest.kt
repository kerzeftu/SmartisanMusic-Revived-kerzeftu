package com.smartisan.music.data.netease.model

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseJsonParserTest {

    @Test
    fun `parseTrack maps song fields privilege and wrapper shape`() {
        val root =
            JSONObject(
                """
                {
                  "result": {
                    "songCount": 42,
                    "songs": [
                      {"id": 101, "name": "晴天", "ar": [{"id": 7, "name": "周杰伦", "picUrl": "http://a/7.jpg"}],
                       "al": {"id": 8, "name": "叶惠美", "picUrl": "http://a/8.jpg"}, "dt": 269000, "fee": 1, "publishTime": 1059696000000}
                    ],
                    "privileges": [{"id": 101, "maxBrLevel": "lossless", "reason": "推荐"}]
                  }
                }
                """.trimIndent(),
            )
        val results = NeteaseJsonParser.parseSearchResults(root)
        assertEquals(42, results.songCount)
        assertEquals(1, results.songs.size)
        val track = results.songs.first()
        assertEquals(101L, track.id)
        assertEquals("晴天", track.name)
        assertEquals("周杰伦", track.artistName)
        assertEquals(7L, track.artists.first().id)
        assertEquals(8L, track.album.id)
        assertEquals("http://a/8.jpg", track.album.picUrl)
        assertEquals(269000L, track.durationMs)
        assertEquals(1, track.fee)
        assertEquals("lossless", track.maxBrLevel)
        assertEquals("推荐", track.recommendReason)
        assertEquals(1059696000000L, track.publishTime)
    }

    @Test
    fun `parseTrack unwraps simpleSong and joins artists`() {
        val track =
            NeteaseJsonParser.parseTrack(
                JSONObject(
                    """
                    {"id": 500, "simpleSong": {"id": 500, "name": "以父之名",
                      "ar": [{"id": 1, "name": "周杰伦"}, {"id": 2, "name": "方文山"}],
                      "al": {"id": 3, "name": "叶惠美"}, "dt": 228000, "fee": 0}}
                    """.trimIndent(),
                ),
            )
        assertEquals(500L, track.id)
        assertEquals("周杰伦 / 方文山", track.artistName)
        assertEquals(3L, track.album.id)
        assertEquals(0, track.fee)
    }

    @Test
    fun `parsePlaylistDetail reads grouped shape tracks privileges and trackIds`() {
        val root =
            JSONObject(
                """
                {
                  "playlist": {
                    "id": 9, "name": "我喜欢的音乐", "coverImgUrl": "http://c/9.jpg",
                    "playCount": 123, "trackCount": 2, "specialType": 5,
                    "creator": {"userId": 66, "nickname": "小周"},
                    "tracks": [{"id": 1, "name": "A"}, {"id": 2, "name": "B"}],
                    "trackIds": [{"id": 1}, {"id": 2}]
                  },
                  "privileges": [{"id": 1}, {"id": 2}]
                }
                """.trimIndent(),
            )
        val detail = NeteaseJsonParser.parsePlaylistDetail(root)
        assertEquals("我喜欢的音乐", detail.summary.name)
        assertEquals("http://c/9.jpg", detail.summary.coverUrl)
        assertEquals(123L, detail.summary.playCount)
        assertEquals(66L, detail.summary.creatorId)
        assertEquals("小周", detail.summary.creatorName)
        assertEquals(5, detail.summary.specialType)
        assertEquals(listOf(1L, 2L), detail.trackIds)
        assertEquals(listOf(1L, 2L), detail.tracks.map { it.id })
    }

    @Test
    fun `parseSearchResults reads grouped sub sections and counts`() {
        val root =
            JSONObject(
                """
                {
                  "result": {
                    "song": {"songs": [{"id": 11, "name": "S"}], "songCount": 3},
                    "playlist": {"playlists": [{"id": 21, "name": "P", "playcount": 55}], "playlistCount": 4},
                    "album": {"albums": [{"id": 31, "name": "AL", "artist": {"name": "A"}}], "albumCount": 5},
                    "artist": {"artists": [{"id": 41, "name": "AR"}], "artistCount": 6}
                  }
                }
                """.trimIndent(),
            )
        val results = NeteaseJsonParser.parseSearchResults(root)
        assertEquals(3, results.songCount)
        assertEquals(11L, results.songs.single().id)
        assertEquals(4, results.playlistCount)
        assertEquals(55L, results.playlists.single().playCount)
        assertEquals(5, results.albumCount)
        assertEquals("A", results.albums.single().artistName)
        assertEquals(6, results.artistCount)
        assertEquals("AR", results.artists.single().name)
    }

    @Test
    fun `parseBanners and hotSearch read APK keys`() {
        val banners =
            NeteaseJsonParser.parseBanners(
                JSONObject(
                    """{"banners":[{"bannerId":"b1","pic":"http://p/1.jpg","typeTitle":"新歌","targetId":7,"targetType":1,"url":"http://u"}]}""",
                ),
            )
        assertEquals(1, banners.size)
        assertEquals("b1", banners.single().bannerId)
        assertEquals("http://p/1.jpg", banners.single().picUrl)
        assertEquals(7L, banners.single().targetId)

        val hot =
            NeteaseJsonParser.parseHotSearch(
                JSONObject("""{"data":[{"searchWord":"晴天","score":99,"content":"周杰伦","iconUrl":"http://i"}]}"""),
            )
        assertEquals("晴天", hot.single().searchWord)
        assertEquals(99, hot.single().score)
    }

    @Test
    fun `parseLyrics reads lrc tlyric and pure music marker`() {
        val lyrics =
            NeteaseJsonParser.parseLyrics(
                42L,
                JSONObject(
                    """
                    {"lrc":{"lyric":"[00:01.00]第一句\n[00:02.50]第二句"},
                     "tlyric":{"lyric":"[00:01.00]First\n[00:02.50]Second"},
                     "nolyric":false}
                    """.trimIndent(),
                ),
                fetchedAtMs = 1234L,
            )
        assertEquals(42L, lyrics.songId)
        assertFalse(lyrics.isPureMusic)
        assertEquals("[00:01.00]第一句\n[00:02.50]第二句", lyrics.rawLyric)
        assertEquals("[00:01.00]First\n[00:02.50]Second", lyrics.translatedLyric)
        assertEquals(1234L, lyrics.fetchedAtMs)
        val embedded = lyrics.embeddedLyrics!!
        assertTrue(embedded.isTimeSynced)
        assertEquals(2, embedded.lines.size)
        assertEquals(1000L, embedded.lines[0].timestampMs)
        assertEquals("第一句", embedded.lines[0].text)
        assertEquals("First", embedded.lines[0].translation)
        assertEquals(2500L, embedded.lines[1].timestampMs)

        val pure =
            NeteaseJsonParser.parseLyrics(
                43L,
                JSONObject("""{"nolyric":true,"lrc":{"lyric":""}}"""),
                fetchedAtMs = 1L,
            )
        assertTrue(pure.isPureMusic)
        assertNull(pure.translatedLyric)
    }

    @Test
    fun `parseArtistDetail merges info top songs and albums`() {
        val detail =
            NeteaseJsonParser.parseArtistDetail(
                JSONObject(
                    """
                    {"data":{"artist":{"id": 5, "name": "周杰伦", "picUrl": "http://a/5.jpg", "alias": ["Jay"],
                              "musicSize": 100, "albumSize": 20, "fansCount": 999, "followed": true}},
                     "songs":[{"id": 1, "name": "晴天"}],
                     "hotAlbums":[{"id": 2, "name": "叶惠美"}],
                     "privileges":[{"id": 1}]}
                    """.trimIndent(),
                ),
            )
        assertEquals(5L, detail.id)
        assertEquals("周杰伦", detail.name)
        assertEquals(listOf("Jay"), detail.alias)
        assertEquals(999L, detail.fansCount)
        assertTrue(detail.followed)
        assertEquals(1, detail.topSongs.size)
        assertEquals(2L, detail.albums.single().id)
    }

    @Test
    fun `parseUserProfile falls back to default nickname`() {
        val profile = NeteaseJsonParser.parseUserProfile(JSONObject("""{"profile":{"userId":3,"avatarUrl":"http://av"}}"""))
        assertEquals(3L, profile.userId)
        assertEquals("云音乐用户", profile.nickname)
        assertEquals("http://av", profile.avatarUrl)
    }

}
