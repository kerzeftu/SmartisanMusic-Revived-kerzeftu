package com.smartisan.music.data.netease.auth

import com.smartisan.music.data.netease.model.NeteaseUserProfile
import org.json.JSONObject

/**
 * Account payload parser recovered from APK `C0932x9.m10349r`:
 * `/eapi/nuser/account/get` returns `profile` and/or `account`.
 * A valid userId (> 0) from `profile.userId`, else `account.id`, is required.
 */
object NeteaseAccountParser {

    const val DEFAULT_NICKNAME = "云音乐用户"

    fun parse(body: JSONObject): NeteaseUserProfile? {
        val profile = body.optJSONObject("profile")
        val account = body.optJSONObject("account")
        val userId = profile?.optLong("userId", 0L)?.takeIf { it > 0L }
            ?: account?.optLong("id", 0L)?.takeIf { it > 0L }
            ?: return null

        val nickname = stringValue(profile, "nickname")?.takeIf { it.isNotBlank() }
            ?: stringValue(account, "userName")?.takeIf { it.isNotBlank() }
            ?: DEFAULT_NICKNAME
        val vipType = if (profile != null) {
            profile.optInt("vipType", 0)
        } else {
            account?.optInt("vipType", 0) ?: 0
        }
        return NeteaseUserProfile(
            userId = userId,
            nickname = nickname,
            avatarUrl = normalizeUrl(stringValue(profile, "avatarUrl") ?: ""),
            backgroundUrl = normalizeUrl(stringValue(profile, "backgroundUrl") ?: ""),
            signature = stringValue(profile, "signature") ?: "",
            vipType = vipType,
        )
    }

    private fun stringValue(source: JSONObject?, key: String): String? {
        if (source == null || source.isNull(key)) return null
        return source.optString(key, "").takeUnless { it == "null" }
    }

    /** `rz1.m8493k`: "null" -> "", http:// -> https://. */
    internal fun normalizeUrl(value: String): String {
        if (value == "null") return ""
        return if (value.startsWith("http://")) {
            "https://" + value.removePrefix("http://")
        } else {
            value
        }
    }
}
