package com.smartisan.music.data.netease.crypto

/**
 * Cached XEAPI key material from the APK's `p000.d06` (stored in DataStore as
 * `version`, `public_key`, `sk`). [publicKey] and [sk] are non-empty for a
 * usable state.
 */
data class XeapiKeyState(
    val version: String,
    val publicKey: String,
    val sk: String,
)

/**
 * Raw registration payload (`d06` before validation): `sk` is nullable because
 * the server may omit it when only rotating the version/public key.
 */
data class XeapiKeyRegistration(
    val version: String,
    val publicKey: String,
    val sk: String?,
)

/** XEAPI form fields (`B`, `S`, `R`) produced by [XeapiCrypto.encrypt]. */
data class XeapiEncryptedRequest(
    val B: String,
    val S: String,
    val R: String,
) {
    fun toFormMap(): Map<String, String> = linkedMapOf(
        "B" to B,
        "S" to S,
        "R" to R,
    )
}
