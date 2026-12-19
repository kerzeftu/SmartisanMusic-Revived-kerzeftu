package com.smartisan.music.data.netease.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewLoginTest {

    @Test
    fun hasSessionCookieRequiresMusicUMarker() {
        assertFalse(NeteaseWebViewLogin.hasSessionCookie(null))
        assertFalse(NeteaseWebViewLogin.hasSessionCookie(""))
        assertFalse(NeteaseWebViewLogin.hasSessionCookie("   "))
        assertFalse(NeteaseWebViewLogin.hasSessionCookie("__csrf=only"))
        assertTrue(NeteaseWebViewLogin.hasSessionCookie("MUSIC_U=token"))
        assertTrue(NeteaseWebViewLogin.hasSessionCookie("MUSIC_U=token; __csrf=csrf"))
        // The APK checks the marker by substring, so an empty value still triggers verification.
        assertTrue(NeteaseWebViewLogin.hasSessionCookie("MUSIC_U="))
    }

    @Test
    fun resolveCookiePrefersMusicOrigin() {
        val requested = mutableListOf<String>()
        val cookie = NeteaseWebViewLogin.resolveCookie(
            fetch = { url ->
                requested += url
                if (url == NeteaseWebViewLogin.COOKIE_ORIGIN) "MUSIC_U=origin" else "MUSIC_U=page"
            },
            pageUrl = "https://music.163.com/m/login",
        )

        assertEquals("MUSIC_U=origin", cookie)
        assertEquals(listOf(NeteaseWebViewLogin.COOKIE_ORIGIN), requested)
    }

    @Test
    fun resolveCookieFallsBackToLoadedPageWhenOriginIsEmpty() {
        val requested = mutableListOf<String>()
        val cookie = NeteaseWebViewLogin.resolveCookie(
            fetch = { url ->
                requested += url
                if (url == NeteaseWebViewLogin.COOKIE_ORIGIN) null else "MUSIC_U=page"
            },
            pageUrl = "https://music.163.com/m/login",
        )

        assertEquals("MUSIC_U=page", cookie)
        assertEquals(
            listOf(NeteaseWebViewLogin.COOKIE_ORIGIN, "https://music.163.com/m/login"),
            requested,
        )
    }

    @Test
    fun resolveCookieSkipsPageLookupWithoutPageUrl() {
        val requested = mutableListOf<String>()
        val cookie = NeteaseWebViewLogin.resolveCookie(
            fetch = { url ->
                requested += url
                null
            },
            pageUrl = null,
        )

        assertNull(cookie)
        assertEquals(listOf(NeteaseWebViewLogin.COOKIE_ORIGIN), requested)
    }

    @Test
    fun resolveCookieTreatsBlankOriginAsMissing() {
        val cookie = NeteaseWebViewLogin.resolveCookie(
            fetch = { url ->
                if (url == NeteaseWebViewLogin.COOKIE_ORIGIN) "  " else "MUSIC_U=page"
            },
            pageUrl = "https://music.163.com/m/login",
        )

        assertEquals("MUSIC_U=page", cookie)
    }
}
