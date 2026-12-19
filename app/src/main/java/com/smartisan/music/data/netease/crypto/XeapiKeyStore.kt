package com.smartisan.music.data.netease.crypto

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private const val XEAPI_KEY_STORE_NAME = "netease_xeapi_keys"

private val Context.xeapiKeyDataStore by preferencesDataStore(name = XEAPI_KEY_STORE_NAME)

/**
 * Persistence boundary for the XEAPI key pair registered through the
 * `.../security/key/get` endpoint. Mirrors the APK's `p000.c06` DataStore
 * entries `version`, `public_key`, `sk`.
 */
interface XeapiKeyStore {
    suspend fun load(): XeapiKeyState?

    suspend fun save(state: XeapiKeyState)
}

class DataStoreXeapiKeyStore(
    private val dataStore: DataStore<Preferences>,
) : XeapiKeyStore {

    constructor(context: Context) : this(context.applicationContext.xeapiKeyDataStore)

    override suspend fun load(): XeapiKeyState? {
        val preferences = dataStore.data.first()
        val publicKey = preferences[XeapiKeyStoreKeys.PublicKey]
        val sk = preferences[XeapiKeyStoreKeys.Sk]
        if (publicKey.isNullOrEmpty() || sk.isNullOrEmpty()) return null
        return XeapiKeyState(
            version = preferences[XeapiKeyStoreKeys.Version].orEmpty(),
            publicKey = publicKey,
            sk = sk,
        )
    }

    override suspend fun save(state: XeapiKeyState) {
        dataStore.edit { preferences ->
            preferences[XeapiKeyStoreKeys.Version] = state.version
            preferences[XeapiKeyStoreKeys.PublicKey] = state.publicKey
            preferences[XeapiKeyStoreKeys.Sk] = state.sk
        }
    }
}

internal object XeapiKeyStoreKeys {
    val Version = stringPreferencesKey("version")
    val PublicKey = stringPreferencesKey("public_key")
    val Sk = stringPreferencesKey("sk")
}
