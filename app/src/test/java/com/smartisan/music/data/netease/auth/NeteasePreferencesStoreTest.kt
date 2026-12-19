package com.smartisan.music.data.netease.auth

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.smartisan.music.data.netease.model.NeteaseAudioQuality
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import com.smartisan.music.data.settings.NeteasePreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class NeteasePreferencesStoreTest {

    private fun withStore(block: suspend (scope: CoroutineScope, store: NeteasePreferencesStore) -> Unit) {
        val dir = Files.createTempDirectory("netease-store-test").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "netease.preferences_pb") },
            )
            val store = NeteasePreferencesStore(dataStore)
            runBlocking { block(scope, store) }
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }

    @Test
    fun defaultsMatchRecoveredApkValues() = withStore { _, store ->
        val snapshot = store.currentSnapshot()

        assertEquals("", snapshot.cookies)
        assertNull(snapshot.profile)
        assertEquals(NeteaseAudioQuality.ExHigh, snapshot.audioQuality)
        assertTrue(snapshot.useRealIp)
        assertEquals("", snapshot.customRealIp)
        assertTrue(snapshot.localSongMatches.isEmpty())
        assertFalse(snapshot.isLoggedIn)
    }

    @Test
    fun sessionRoundTripAndLogoutPreserveOtherPreferences() = withStore { _, store ->
        val profile = NeteaseUserProfile(
            userId = 123L,
            nickname = "测试用户",
            avatarUrl = "https://p1.music.126.net/a.jpg",
            backgroundUrl = "",
            signature = "签名",
            vipType = 11,
        )
        store.saveCookiesAndProfile("MUSIC_U=abc; __csrf=xyz", profile)
        store.saveAudioQuality(NeteaseAudioQuality.Lossless)
        store.saveUseRealIp(false)
        store.saveCustomRealIp("203.0.113.8")
        store.saveLocalSongMatches(mapOf("song-key" to 456L))

        val saved = store.currentSnapshot()
        assertEquals("MUSIC_U=abc; __csrf=xyz", saved.cookies)
        assertEquals(profile, saved.profile)
        assertTrue(saved.isLoggedIn)
        assertEquals(NeteaseAudioQuality.Lossless, saved.audioQuality)
        assertFalse(saved.useRealIp)
        assertEquals("203.0.113.8", saved.customRealIp)
        assertEquals(mapOf("song-key" to 456L), saved.localSongMatches)

        store.saveCookies("MUSIC_U=only")
        assertEquals("MUSIC_U=only", store.currentSnapshot().cookies)
        assertEquals(profile, store.currentSnapshot().profile)

        store.clearSession()
        val cleared = store.currentSnapshot()
        assertEquals("", cleared.cookies)
        assertNull(cleared.profile)
        assertFalse(cleared.isLoggedIn)
        assertEquals(NeteaseAudioQuality.Lossless, cleared.audioQuality)
        assertFalse(cleared.useRealIp)
        assertEquals("203.0.113.8", cleared.customRealIp)
        assertEquals(mapOf("song-key" to 456L), cleared.localSongMatches)
    }

    @Test
    fun localSongMatchesKeepLast500AndIgnoreInvalidRecordings() = withStore { _, store ->
        val bulk = (0 until 600).associate { index -> "k$index" to index.toLong() + 1 }
        store.saveLocalSongMatches(bulk)

        val saved = store.currentSnapshot().localSongMatches
        assertEquals(500, saved.size)
        assertFalse(saved.containsKey("k0"))
        assertFalse(saved.containsKey("k99"))
        assertTrue(saved.containsKey("k100"))
        assertEquals(101L, saved["k100"])
        assertEquals(600L, saved["k599"])

        store.recordLocalSongMatch("", 1L)
        store.recordLocalSongMatch("blank-no-id", 0L)
        assertEquals(500, store.currentSnapshot().localSongMatches.size)

        store.recordLocalSongMatch("k100", 999L)
        val updated = store.currentSnapshot().localSongMatches
        assertEquals(500, updated.size)
        assertEquals(999L, updated["k100"])
        assertEquals(600L, updated["k599"])
    }
}
