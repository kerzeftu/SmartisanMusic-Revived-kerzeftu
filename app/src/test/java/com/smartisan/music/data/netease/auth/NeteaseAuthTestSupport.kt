package com.smartisan.music.data.netease.auth

import com.smartisan.music.data.netease.NeteaseHttpClient
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.mockwebserver.MockWebServer

internal class InMemorySessionStore(
    initial: NeteasePreferencesSnapshot = NeteasePreferencesSnapshot(),
) : NeteaseSessionStore {
    private val state = MutableStateFlow(initial)

    override val session: Flow<NeteasePreferencesSnapshot> = state

    override suspend fun currentSnapshot(): NeteasePreferencesSnapshot = state.value

    override suspend fun saveCookies(cookies: String) {
        state.value = state.value.copy(cookies = cookies)
    }

    override suspend fun saveCookiesAndProfile(cookies: String, profile: NeteaseUserProfile) {
        state.value = state.value.copy(cookies = cookies, profile = profile)
    }

    override suspend fun clearSession() {
        state.value = state.value.copy(cookies = "", profile = null)
    }

    fun value(): NeteasePreferencesSnapshot = state.value
}

internal fun mockClient(
    server: MockWebServer,
    store: InMemorySessionStore,
    osVersion: String = "14",
    deviceModel: String = "Pixel 8",
    clock: () -> Long = { 1_700_000_000_000L },
): NeteaseHttpClient {
    val base = server.url("/").toString().trimEnd('/')
    return NeteaseHttpClient(
        cookieProvider = { store.currentSnapshot().cookies },
        baseUrl = base,
        eapiBaseUrl = base,
        xeapiBaseUrl = base,
        osVersion = osVersion,
        deviceModel = deviceModel,
        deviceIdProvider = { "device-123" },
        clock = clock,
        requestIdSuffixGenerator = { 4321 },
    )
}

internal fun accountJson(
    userId: Long = 42L,
    nickname: String = "听歌的人",
    avatar: String = "http://p1.music.126.net/a.jpg",
): String = """
    {
      "code": 200,
      "profile": {
        "userId": $userId,
        "nickname": "$nickname",
        "avatarUrl": "$avatar",
        "backgroundUrl": "null",
        "signature": "签名",
        "vipType": 11
      },
      "account": {"id": 99, "userName": "ignored"}
    }
""".trimIndent()
