package com.smartisan.music.data.settings

import com.smartisan.music.data.netease.model.NeteaseAudioQuality
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import com.smartisan.music.ui.settings.cloud.NeteaseAudioQualityOptions
import com.smartisan.music.ui.settings.cloud.NeteaseOnlineCacheClearResult
import com.smartisan.music.ui.settings.cloud.NeteaseOnlineCacheClearer
import com.smartisan.music.ui.settings.cloud.NeteaseOnlineSettingsController
import com.smartisan.music.ui.settings.cloud.NeteaseOnlineSettingsSource
import com.smartisan.music.ui.settings.cloud.NeteaseOnlineSettingsState
import com.smartisan.music.ui.settings.cloud.toNeteaseOnlineSettingsState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseOnlineSettingsControllerTest {

    private class FakeSource(
        initial: NeteasePreferencesSnapshot = NeteasePreferencesSnapshot(),
    ) : NeteaseOnlineSettingsSource {
        val mutable = MutableStateFlow(initial)
        val audioQualitySaves = ArrayList<NeteaseAudioQuality>()
        val realIpSaves = ArrayList<Boolean>()
        val customIpSaves = ArrayList<String>()
        var saveError: RuntimeException? = null

        override val snapshot: Flow<NeteasePreferencesSnapshot>
            get() = mutable

        override suspend fun saveAudioQuality(quality: NeteaseAudioQuality) {
            saveError?.let { throw it }
            audioQualitySaves += quality
            mutable.value = mutable.value.copy(audioQuality = quality)
        }

        override suspend fun saveUseRealIp(enabled: Boolean) {
            saveError?.let { throw it }
            realIpSaves += enabled
            mutable.value = mutable.value.copy(useRealIp = enabled)
        }

        override suspend fun saveCustomRealIp(ip: String) {
            saveError?.let { throw it }
            customIpSaves += ip
            mutable.value = mutable.value.copy(customRealIp = ip)
        }
    }

    private class FakeClearer(
        var result: NeteaseOnlineCacheClearResult = NeteaseOnlineCacheClearResult(),
    ) : NeteaseOnlineCacheClearer {
        var calls = 0
        override fun clear(): NeteaseOnlineCacheClearResult {
            calls++
            return result
        }
    }

    private fun buildController(
        source: FakeSource = FakeSource(),
        clearer: FakeClearer = FakeClearer(),
    ) = NeteaseOnlineSettingsController(source, clearer)

    @Test
    fun `default state matches the preference store defaults`() = runBlocking {
        val state = buildController().state.first()

        assertEquals(NeteasePreferencesSnapshot().toNeteaseOnlineSettingsState(), state)
        assertFalse(state.isLoggedIn)
        assertEquals("未登录", state.accountSummary)
        assertEquals(NeteaseAudioQuality.ExHigh, state.audioQuality)
        assertEquals("极高 (320K)", state.audioQualitySummary)
        assertTrue(state.useRealIp)
        assertEquals("", state.customRealIp)
    }

    @Test
    fun `logged in snapshot maps nickname quality and real ip fields`() = runBlocking {
        val snapshot = NeteasePreferencesSnapshot(
            cookies = "MUSIC_U=test",
            profile = NeteaseUserProfile(userId = 1L, nickname = "听友"),
            audioQuality = NeteaseAudioQuality.Lossless,
            useRealIp = false,
            customRealIp = "203.0.113.8",
        )
        val state = buildController(FakeSource(snapshot)).state.first()

        assertTrue(state.isLoggedIn)
        assertEquals("听友", state.nickname)
        assertEquals("听友", state.accountSummary)
        assertEquals(NeteaseAudioQuality.Lossless, state.audioQuality)
        assertEquals("无损 (FLAC)", state.audioQualitySummary)
        assertFalse(state.useRealIp)
        assertEquals("203.0.113.8", state.customRealIp)
    }

    @Test
    fun `account summary falls back to not logged in without a profile`() = runBlocking {
        val snapshot = NeteasePreferencesSnapshot(cookies = "MUSIC_U=test")
        val state = buildController(FakeSource(snapshot)).state.first()

        assertFalse(state.isLoggedIn)
        assertEquals("未登录", state.accountSummary)
    }

    @Test
    fun `quality options mirror the APK labels in enum order`() {
        assertEquals(NeteaseAudioQuality.entries, NeteaseAudioQualityOptions.map { it.quality })
        assertEquals(8, NeteaseAudioQualityOptions.size)

        val byQuality = NeteaseAudioQualityOptions.associateBy { it.quality }
        assertEquals("标准 (128K)", byQuality.getValue(NeteaseAudioQuality.Standard).title)
        assertEquals("MP3 · 128kbps", byQuality.getValue(NeteaseAudioQuality.Standard).summary)
        assertEquals("较高 (192K)", byQuality.getValue(NeteaseAudioQuality.Higher).title)
        assertEquals("极高 (320K)", byQuality.getValue(NeteaseAudioQuality.ExHigh).title)
        assertEquals("无损 (FLAC)", byQuality.getValue(NeteaseAudioQuality.Lossless).title)
        assertEquals("FLAC · 约 1000kbps", byQuality.getValue(NeteaseAudioQuality.Lossless).summary)
        assertEquals("Hi-Res", byQuality.getValue(NeteaseAudioQuality.HiRes).title)
        assertEquals("高清环绕声", byQuality.getValue(NeteaseAudioQuality.JyEffect).title)
        assertEquals("沉浸环绕声", byQuality.getValue(NeteaseAudioQuality.Sky).title)
        assertEquals("超清母带", byQuality.getValue(NeteaseAudioQuality.JyMaster).title)
        assertEquals("FLAC · 24bit/192kHz", byQuality.getValue(NeteaseAudioQuality.JyMaster).summary)
    }

    @Test
    fun `selectAudioQuality persists through the source and updates state`() = runBlocking {
        val source = FakeSource()
        val controller = buildController(source)

        controller.selectAudioQuality(NeteaseAudioQuality.JyMaster)

        assertEquals(listOf(NeteaseAudioQuality.JyMaster), source.audioQualitySaves)
        val state = controller.state.first()
        assertEquals(NeteaseAudioQuality.JyMaster, state.audioQuality)
        assertEquals("超清母带", state.audioQualitySummary)
    }

    @Test
    fun `setRealIpEnabled persists through the source and updates state`() = runBlocking {
        val source = FakeSource()
        val controller = buildController(source)

        controller.setRealIpEnabled(false)

        assertEquals(listOf(false), source.realIpSaves)
        assertFalse(controller.state.first().useRealIp)

        controller.setRealIpEnabled(true)

        assertEquals(listOf(false, true), source.realIpSaves)
        assertTrue(controller.state.first().useRealIp)
    }

    @Test
    fun `failed save propagates and leaves the state unchanged`() = runBlocking {
        val source = FakeSource()
        source.saveError = IllegalStateException("disk full")
        val controller = buildController(source)

        val qualityError = runCatching {
            controller.selectAudioQuality(NeteaseAudioQuality.Sky)
        }.exceptionOrNull()
        val realIpError = runCatching { controller.setRealIpEnabled(false) }.exceptionOrNull()

        assertTrue(qualityError is IllegalStateException)
        assertTrue(realIpError is IllegalStateException)
        assertTrue(source.audioQualitySaves.isEmpty())
        assertTrue(source.realIpSaves.isEmpty())
        val state = controller.state.first()
        assertEquals(NeteaseAudioQuality.ExHigh, state.audioQuality)
        assertTrue(state.useRealIp)
    }

    @Test
    fun `clearOnlineCache delegates to the clearer`() = runBlocking {
        val clearer = FakeClearer(NeteaseOnlineCacheClearResult())
        val controller = buildController(clearer = clearer)

        val result = controller.clearOnlineCache()

        assertEquals(1, clearer.calls)
        assertEquals(NeteaseOnlineCacheClearResult(), result)
        assertTrue(result.isSuccess)
    }

    @Test
    fun `partial cache clear is reported as failure`() = runBlocking {
        val failure = NeteaseOnlineCacheClearResult(failedEntries = listOf("netease_audio_cache"))
        val clearer = FakeClearer(failure)
        val controller = buildController(clearer = clearer)

        val result = controller.clearOnlineCache()

        assertSame(failure, result)
        assertFalse(result.isSuccess)
        assertEquals(listOf("netease_audio_cache"), result.failedEntries)
    }

    @Test
    fun `state keeps custom ip and distinguishes empty from default state`() = runBlocking {
        val snapshot = NeteasePreferencesSnapshot(customRealIp = "198.51.100.7")
        val state = buildController(FakeSource(snapshot)).state.first()

        assertEquals(
            NeteaseOnlineSettingsState(
                isLoggedIn = false,
                nickname = "",
                audioQuality = NeteaseAudioQuality.ExHigh,
                useRealIp = true,
                customRealIp = "198.51.100.7",
            ),
            state,
        )
    }
}
