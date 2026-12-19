package com.smartisan.music.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.smartisan.music.data.netease.auth.NeteaseSessionStore
import com.smartisan.music.data.netease.model.NeteaseAudioQuality
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private const val NeteasePreferencesStoreName = "netease_preferences"
private const val LocalSongMatchesLimit = 500

private val Context.neteasePreferencesDataStore by preferencesDataStore(
    name = NeteasePreferencesStoreName,
)

/**
 * Preferences persisted by the APK `fd3`/`rx2`:
 * `cookies`, `user_id`, `nickname`, `avatar_url`, `background_url`, `signature`,
 * `vip_type`, `audio_quality`, `use_real_ip`, `local_song_matches_json`.
 *
 * `custom_real_ip` is not present in the APK preference keys; it is kept as a
 * local extension so the UI-configured custom IP survives process restarts.
 *
 * Logout clears only the session keys (cookies + profile fields) and keeps
 * audio quality / real-IP / local-song-match preferences, mirroring `dq0`.
 */
class NeteasePreferencesStore(
    private val dataStore: DataStore<Preferences>,
) : NeteaseSessionStore {

    constructor(context: Context) : this(context.applicationContext.neteasePreferencesDataStore)

    val snapshot: Flow<NeteasePreferencesSnapshot> = dataStore.data
        .map { preferences -> preferences.toSnapshot() }
        .distinctUntilChanged()

    override val session: Flow<NeteasePreferencesSnapshot>
        get() = snapshot

    override suspend fun currentSnapshot(): NeteasePreferencesSnapshot = snapshot.first()

    override suspend fun saveCookies(cookies: String) {
        dataStore.edit { preferences ->
            preferences[NeteasePreferencesStoreKeys.Cookies] = cookies
        }
    }

    override suspend fun saveCookiesAndProfile(cookies: String, profile: NeteaseUserProfile) {
        dataStore.edit { preferences ->
            preferences[NeteasePreferencesStoreKeys.Cookies] = cookies
            preferences.writeProfile(profile)
        }
    }

    suspend fun saveProfile(profile: NeteaseUserProfile) {
        dataStore.edit { preferences ->
            preferences.writeProfile(profile)
        }
    }

    /** Clears cookies + persisted profile fields; other preferences are preserved. */
    override suspend fun clearSession() {
        dataStore.edit { preferences ->
            preferences.remove(NeteasePreferencesStoreKeys.Cookies)
            preferences.remove(NeteasePreferencesStoreKeys.UserId)
            preferences.remove(NeteasePreferencesStoreKeys.Nickname)
            preferences.remove(NeteasePreferencesStoreKeys.AvatarUrl)
            preferences.remove(NeteasePreferencesStoreKeys.BackgroundUrl)
            preferences.remove(NeteasePreferencesStoreKeys.Signature)
            preferences.remove(NeteasePreferencesStoreKeys.VipType)
        }
    }

    suspend fun saveAudioQuality(quality: NeteaseAudioQuality) {
        dataStore.edit { preferences ->
            preferences[NeteasePreferencesStoreKeys.AudioQuality] = quality.preferenceValue
        }
    }

    suspend fun saveUseRealIp(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[NeteasePreferencesStoreKeys.UseRealIp] = enabled
        }
    }

    suspend fun saveCustomRealIp(ip: String) {
        dataStore.edit { preferences ->
            preferences[NeteasePreferencesStoreKeys.CustomRealIp] = ip
        }
    }

    suspend fun saveLocalSongMatches(matches: Map<String, Long>) {
        dataStore.edit { preferences ->
            preferences[NeteasePreferencesStoreKeys.LocalSongMatches] = encodeLocalSongMatches(matches)
        }
    }

    /**
     * Adds one match and keeps at most [LocalSongMatchesLimit] entries, keeping
     * the most recently inserted keys. Blank keys and non-positive ids are
     * ignored.
     */
    suspend fun recordLocalSongMatch(key: String, songId: Long) {
        if (key.isBlank() || songId <= 0L) return
        dataStore.edit { preferences ->
            val matches = LinkedHashMap(parseLocalSongMatches(preferences[NeteasePreferencesStoreKeys.LocalSongMatches]))
            matches.remove(key)
            matches[key] = songId
            preferences[NeteasePreferencesStoreKeys.LocalSongMatches] = encodeLocalSongMatches(matches)
        }
    }

    private fun MutablePreferences.writeProfile(profile: NeteaseUserProfile) {
        this[NeteasePreferencesStoreKeys.UserId] = profile.userId
        this[NeteasePreferencesStoreKeys.Nickname] = profile.nickname
        this[NeteasePreferencesStoreKeys.AvatarUrl] = profile.avatarUrl
        this[NeteasePreferencesStoreKeys.BackgroundUrl] = profile.backgroundUrl
        this[NeteasePreferencesStoreKeys.Signature] = profile.signature
        this[NeteasePreferencesStoreKeys.VipType] = profile.vipType.toLong()
    }

}

internal object NeteasePreferencesStoreKeys {
    val Cookies = stringPreferencesKey("cookies")
    val UserId = longPreferencesKey("user_id")
    val Nickname = stringPreferencesKey("nickname")
    val AvatarUrl = stringPreferencesKey("avatar_url")
    val BackgroundUrl = stringPreferencesKey("background_url")
    val Signature = stringPreferencesKey("signature")
    val VipType = longPreferencesKey("vip_type")
    val AudioQuality = stringPreferencesKey("audio_quality")
    val UseRealIp = booleanPreferencesKey("use_real_ip")
    val CustomRealIp = stringPreferencesKey("custom_real_ip")
    val LocalSongMatches = stringPreferencesKey("local_song_matches_json")
}

/** Mirrors APK snapshot defaults (`uc3`): ExHigh, real IP on, empty session. */
internal fun Preferences.toSnapshot(): NeteasePreferencesSnapshot {
    val userId = this[NeteasePreferencesStoreKeys.UserId]
    val profile = if (userId != null && userId > 0L) {
        NeteaseUserProfile(
            userId = userId,
            nickname = this[NeteasePreferencesStoreKeys.Nickname].orEmpty(),
            avatarUrl = this[NeteasePreferencesStoreKeys.AvatarUrl].orEmpty(),
            backgroundUrl = this[NeteasePreferencesStoreKeys.BackgroundUrl].orEmpty(),
            signature = this[NeteasePreferencesStoreKeys.Signature].orEmpty(),
            vipType = (this[NeteasePreferencesStoreKeys.VipType] ?: 0L).toInt(),
        )
    } else {
        null
    }
    return NeteasePreferencesSnapshot(
        cookies = this[NeteasePreferencesStoreKeys.Cookies].orEmpty(),
        profile = profile,
        audioQuality = NeteaseAudioQuality.fromPreference(this[NeteasePreferencesStoreKeys.AudioQuality]),
        useRealIp = this[NeteasePreferencesStoreKeys.UseRealIp] ?: true,
        customRealIp = this[NeteasePreferencesStoreKeys.CustomRealIp].orEmpty(),
        localSongMatches = parseLocalSongMatches(this[NeteasePreferencesStoreKeys.LocalSongMatches]),
    )
}

/**
 * APK `fd3.m3465a`: parse a JSON object String -> Long, dropping blank keys and
 * values <= 0; malformed JSON yields an empty map.
 */
internal fun parseLocalSongMatches(json: String?): Map<String, Long> {
    if (json.isNullOrBlank()) return emptyMap()
    val objectValue = try {
        JSONObject(json)
    } catch (_: Throwable) {
        return emptyMap()
    }
    val matches = LinkedHashMap<String, Long>()
    val keys = objectValue.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        val songId = objectValue.optLong(key, 0L)
        if (key.isNotBlank() && songId > 0L) {
            matches[key] = songId
        }
    }
    return matches
}

/** APK `xx3`: serialize non-blank keys with ids > 0, capped at 500 entries. */
internal fun encodeLocalSongMatches(matches: Map<String, Long>): String {
    val valid = matches.entries
        .filter { (key, songId) -> key.isNotBlank() && songId > 0L }
        .takeLast(LocalSongMatchesLimit)
    val objectValue = JSONObject()
    valid.forEach { (key, songId) -> objectValue.put(key, songId) }
    return objectValue.toString()
}
