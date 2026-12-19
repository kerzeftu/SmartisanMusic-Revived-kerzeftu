package com.smartisan.music.data.netease.auth

import com.smartisan.music.data.netease.model.NeteaseAudioQuality
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class NeteaseAuthRepositoryTest {

    private fun withRepository(
        initial: NeteasePreferencesSnapshot = NeteasePreferencesSnapshot(),
        block: suspend (MockWebServer, InMemorySessionStore, NeteaseAuthRepository) -> Unit,
    ) = runBlocking {
        val server = MockWebServer()
        server.start()
        val store = InMemorySessionStore(initial)
        val client = mockClient(server, store)
        try {
            block(server, store, NeteaseAuthRepository(client, store))
        } finally {
            client.close()
            server.shutdown()
        }
    }

    @Test
    fun requestQrKeyAndPollStates() = withRepository { server, _, repository ->
        server.enqueue(MockResponse().setBody("""{"code":200,"unikey":"  key-1  "}"""))
        server.enqueue(MockResponse().setBody("""{"code":801}"""))
        server.enqueue(MockResponse().setBody("""{"code":802}"""))
        server.enqueue(MockResponse().setBody("""{"code":800}"""))
        server.enqueue(MockResponse().setBody("""{"code":502,"message":"系统繁忙"}"""))
        server.enqueue(MockResponse().setBody("""{"code":999}"""))

        val unikey = repository.requestQrKey()
        assertEquals("key-1", unikey)
        server.takeRequest()
        assertEquals(
            NeteaseQrPollResult.WaitingScan("https://music.163.com/login?codekey=key-1", "key-1"),
            repository.pollQrLogin(unikey),
        )
        assertEquals(
            NeteaseQrPollResult.WaitingConfirm("https://music.163.com/login?codekey=key-1", "key-1"),
            repository.pollQrLogin(unikey),
        )
        assertEquals(NeteaseQrPollResult.Expired, repository.pollQrLogin(unikey))
        assertEquals(NeteaseQrPollResult.Error("系统繁忙"), repository.pollQrLogin(unikey))
        assertEquals(NeteaseQrPollResult.Error("状态码 999"), repository.pollQrLogin(unikey))
    }

    @Test
    fun requestQrKeyFailureUsesRecoveredMessage() = withRepository { server, _, repository ->
        server.enqueue(MockResponse().setBody("""{"code":400,"unikey":""}"""))

        try {
            repository.requestQrKey()
            fail("expected NeteaseAuthException")
        } catch (expected: NeteaseAuthException) {
            assertEquals("二维码获取失败 (400)", expected.message)
        }
    }

    @Test
    fun loginWithCookiesNormalizesSavesAndFetchesProfile() = withRepository { server, store, repository ->
        server.enqueue(MockResponse().setBody(accountJson()))

        val profile = repository.loginWithCookies("  MUSIC_U=abc ; __csrf=xyz  ")

        assertEquals(42L, profile.userId)
        assertEquals("听歌的人", profile.nickname)
        assertEquals("MUSIC_U=abc; __csrf=xyz", store.value().cookies)
        assertEquals(profile, store.value().profile)
        val recorded = server.takeRequest()
        assertEquals("/eapi/nuser/account/get", recorded.path)
        assertTrue(recorded.getHeader("Cookie")!!.startsWith("MUSIC_U=abc; __csrf=xyz; os=android;"))
    }

    @Test
    fun loginWithCookiesRejectsBlankAndInvalidCredentials() = withRepository { server, store, repository ->
        try {
            repository.loginWithCookies("   ")
            fail("expected NeteaseAuthException")
        } catch (expected: NeteaseAuthException) {
            assertEquals("Cookie 不能为空", expected.message)
        }

        server.enqueue(MockResponse().setBody("""{"code":200,"account":{"id":0}}"""))
        try {
            repository.loginWithCookies("raw-token")
            fail("expected NeteaseAuthException")
        } catch (expected: NeteaseAuthException) {
            assertEquals("登录凭据无效或已过期", expected.message)
        }
        // APK stores the normalized cookies before fetching account.
        assertEquals("MUSIC_U=raw-token", store.value().cookies)
        assertNull(store.value().profile)
    }

    @Test
    fun poll803MergesSetCookiesAndLogsIn() = withRepository { server, store, repository ->
        server.enqueue(
            MockResponse()
                .addHeader("Set-Cookie", "MUSIC_U=qr-token; Path=/; HttpOnly")
                .setBody("""{"code":803}"""),
        )
        server.enqueue(MockResponse().setBody(accountJson(userId = 77L, nickname = "扫码用户")))

        val result = repository.pollQrLogin("key-9")

        assertTrue(result is NeteaseQrPollResult.Success)
        val profile = (result as NeteaseQrPollResult.Success).profile
        assertEquals(77L, profile.userId)
        assertEquals("扫码用户", profile.nickname)
        assertEquals("MUSIC_U=qr-token", store.value().cookies)
        assertEquals(profile, store.value().profile)
        assertEquals("/weapi/login/qrcode/client/login", server.takeRequest().path)
        assertEquals("/eapi/nuser/account/get", server.takeRequest().path)
    }

    @Test
    fun refreshMergesRotatedCookiesAndUpdatesProfile() = withRepository(
        initial = NeteasePreferencesSnapshot(
            cookies = "MUSIC_U=old; __csrf=old-csrf",
            profile = NeteaseUserProfile(userId = 1L, nickname = "旧用户"),
            audioQuality = NeteaseAudioQuality.Lossless,
            useRealIp = false,
            customRealIp = "203.0.113.9",
        ),
    ) { server, store, repository ->
        server.enqueue(
            MockResponse()
                .addHeader("Set-Cookie", "MUSIC_U=rotated; Path=/")
                .setBody("""{"code":200}"""),
        )
        server.enqueue(MockResponse().setBody(accountJson(userId = 42L, nickname = "刷新用户")))

        val profile = repository.refreshSession()

        assertEquals(42L, profile.userId)
        assertEquals("MUSIC_U=rotated; __csrf=old-csrf", store.value().cookies)
        assertEquals(profile, store.value().profile)
        assertEquals(NeteaseAudioQuality.Lossless, store.value().audioQuality)
        assertEquals("203.0.113.9", store.value().customRealIp)
        assertEquals("/weapi/login/token/refresh", server.takeRequest().path)
        val account = server.takeRequest()
        assertEquals("/eapi/nuser/account/get", account.path)
        assertTrue(account.getHeader("Cookie")!!.startsWith("MUSIC_U=rotated; __csrf=old-csrf; os=android;"))
    }

    @Test
    fun refreshRequiresCookiesAndRejectsExpiredSession() = withRepository { server, _, repository ->
        try {
            repository.refreshSession()
            fail("expected NeteaseAuthException")
        } catch (expected: NeteaseAuthException) {
            assertEquals("当前未登录", expected.message)
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun refreshWithoutSetCookieKeepsCookiesAndFailsOnMissingProfile() = withRepository(
        initial = NeteasePreferencesSnapshot(cookies = "MUSIC_U=still", profile = NeteaseUserProfile(userId = 3L)),
    ) { server, store, repository ->
        server.enqueue(MockResponse().setBody("""{"code":200}"""))
        server.enqueue(MockResponse().setBody("""{"code":301}"""))

        try {
            repository.refreshSession()
            fail("expected NeteaseAuthException")
        } catch (expected: NeteaseAuthException) {
            assertEquals("会话已失效，请重新登录", expected.message)
        }
        assertEquals("MUSIC_U=still", store.value().cookies)
        assertNotNull(server.takeRequest())
        assertNotNull(server.takeRequest())
    }

    @Test
    fun logoutClearsSessionAndPreservesOtherPreferences() = withRepository(
        initial = NeteasePreferencesSnapshot(
            cookies = "MUSIC_U=abc",
            profile = NeteaseUserProfile(userId = 5L, nickname = "用户"),
            audioQuality = NeteaseAudioQuality.HiRes,
            useRealIp = false,
            customRealIp = "198.51.100.4",
            localSongMatches = mapOf("local-1" to 9L),
        ),
    ) { _, store, repository ->
        repository.logout()

        val snapshot = store.value()
        assertEquals("", snapshot.cookies)
        assertNull(snapshot.profile)
        assertEquals(NeteaseAudioQuality.HiRes, snapshot.audioQuality)
        assertEquals(false, snapshot.useRealIp)
        assertEquals("198.51.100.4", snapshot.customRealIp)
        assertEquals(mapOf("local-1" to 9L), snapshot.localSongMatches)
    }
}
