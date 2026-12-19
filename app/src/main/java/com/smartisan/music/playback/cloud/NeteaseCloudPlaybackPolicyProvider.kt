package com.smartisan.music.playback.cloud

import android.content.Context
import com.smartisan.music.data.netease.NeteaseRepositoryProvider
import com.smartisan.music.data.settings.NeteasePreferencesStore

/**
 * Application-wide cloud playback policy. The policy wraps the singleton
 * [com.smartisan.music.data.netease.NeteaseRepository] and reads the same
 * `netease_preferences` DataStore used by the online settings page, so a
 * quality / real-IP change applies to the next [NeteaseCloudPlaybackPolicy.resolve].
 */
object NeteaseCloudPlaybackPolicyProvider {
    @Volatile
    private var instance: NeteaseCloudPlaybackPolicy? = null

    fun get(context: Context): NeteaseCloudPlaybackPolicy {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: create(context.applicationContext).also { policy -> instance = policy }
        }
    }

    private fun create(context: Context): NeteaseCloudPlaybackPolicy {
        val store = NeteasePreferencesStore(context)
        return NeteaseCloudPlaybackPolicy(
            repository = NeteaseRepositoryProvider.get(context),
            session = NeteaseCloudPlaybackSession {
                store.currentSnapshot().toCloudPlaybackSnapshot()
            },
        )
    }

    /** Test seam: replace the singleton with a policy backed by fake collaborators. */
    fun installForTests(policy: NeteaseCloudPlaybackPolicy) {
        instance = policy
    }

    fun resetForTests() {
        instance = null
    }
}
