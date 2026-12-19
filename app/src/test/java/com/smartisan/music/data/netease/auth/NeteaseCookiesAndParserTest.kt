package com.smartisan.music.data.netease.auth

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NeteaseCookiesAndParserTest {

    @Test
    fun normalizeInputWrapsBareValueAndKeepsMultilinePairs() {
        assertEquals("", NeteaseCookies.normalizeInput("   "))
        assertEquals("MUSIC_U=abc123", NeteaseCookies.normalizeInput("  abc123 "))
        assertEquals(
            "MUSIC_U=abc; __csrf=tok; os=pc",
            NeteaseCookies.normalizeInput(" MUSIC_U=abc ; __csrf=tok\nos=pc\nignore "),
        )
    }

    @Test
    fun mergeUpdatesExistingAndIgnoresMaxAgeZero() {
        val merged = NeteaseCookies.merge(
            existing = "MUSIC_U=old; __csrf=abc",
            setCookieHeaders = listOf(
                "MUSIC_U=new; Path=/; HttpOnly",
                "NMTID=gone; Max-Age=0; Path=/",
                "os=pc; Path=/",
                "malformed",
            ),
        )

        assertEquals("MUSIC_U=new; __csrf=abc; os=pc", merged)
    }

    @Test
    fun mergeHandlesEmptyExistingCookies() {
        assertEquals(
            "MUSIC_U=qr-token",
            NeteaseCookies.merge("", listOf("MUSIC_U=qr-token; Path=/")),
        )
    }

    @Test
    fun parserPrefersProfileAndNormalizesUrls() {
        val profile = NeteaseAccountParser.parse(JSONObject(accountJson()))

        requireNotNull(profile)
        assertEquals(42L, profile.userId)
        assertEquals("听歌的人", profile.nickname)
        assertEquals("https://p1.music.126.net/a.jpg", profile.avatarUrl)
        assertEquals("", profile.backgroundUrl)
        assertEquals("签名", profile.signature)
        assertEquals(11, profile.vipType)
    }

    @Test
    fun parserFallsBackToAccountWhenProfileIsMissing() {
        val body = JSONObject(
            """{"code":200,"account":{"id":7,"userName":"手机号用户","vipType":3}}""",
        )

        val profile = NeteaseAccountParser.parse(body)

        requireNotNull(profile)
        assertEquals(7L, profile.userId)
        assertEquals("手机号用户", profile.nickname)
        assertEquals("", profile.avatarUrl)
        assertEquals(3, profile.vipType)
    }

    @Test
    fun parserUsesDefaultNicknameAndRejectsMissingUserId() {
        val defaulted = NeteaseAccountParser.parse(
            JSONObject("""{"profile":{"userId":8,"nickname":"","avatarUrl":"null"}}"""),
        )
        requireNotNull(defaulted)
        assertEquals(NeteaseAccountParser.DEFAULT_NICKNAME, defaulted.nickname)
        assertEquals("", defaulted.avatarUrl)

        assertNull(NeteaseAccountParser.parse(JSONObject("""{"code":200}""")))
        assertNull(NeteaseAccountParser.parse(JSONObject("""{"profile":{"userId":0}}""")))
    }
}
