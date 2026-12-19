package com.smartisan.music.ui.cloud

import android.content.Context

/** Persistence for the CloudMusic home preference. */
interface CloudHomePreferenceStore {
    fun read(): CloudHomePreference

    fun write(preference: CloudHomePreference)
}

/**
 * Lightweight UI preference store used until the cloud settings are moved into `data/settings`.
 * Only the home preference lives here; account, cookies and library caches stay in the data layer.
 */
internal class SharedPreferencesCloudHomePreferenceStore(context: Context) : CloudHomePreferenceStore {
    private val preferences =
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    override fun read(): CloudHomePreference {
        val stored = preferences.getString(HomePreferenceKey, null) ?: return CloudHomePreference.Mixed
        return CloudHomePreference.entries.firstOrNull { it.name == stored } ?: CloudHomePreference.Mixed
    }

    override fun write(preference: CloudHomePreference) {
        preferences.edit().putString(HomePreferenceKey, preference.name).apply()
    }

    private companion object {
        const val PreferencesName = "cloud_home_ui"
        const val HomePreferenceKey = "home_preference"
    }
}
