package com.smartisan.music.data.netease.auth

/**
 * Cookie helpers recovered from the APK:
 * - `sf3.m8647H` normalizes user-supplied cookies (bare value becomes `MUSIC_U=...`).
 * - `pz1.m7607t` merges `Set-Cookie` response headers into the stored cookie string.
 */
object NeteaseCookies {

    fun normalizeInput(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (!trimmed.contains("=")) return "MUSIC_U=" + trimmed
        return trimmed.split(';', '\n')
            .map { it.trim() }
            .filter { it.contains('=') }
            .joinToString("; ")
    }

    fun merge(existing: String, setCookieHeaders: List<String>): String {
        val cookies = LinkedHashMap<String, String>()
        existing.split(';')
            .map { it.trim() }
            .filter { it.contains('=') }
            .forEach { pair ->
                val key = pair.substringBefore('=').trim()
                val value = pair.substringAfter('=').trim()
                cookies[key] = value
            }
        setCookieHeaders.forEach { header ->
            val segments = header.split(';').map { it.trim() }
            val first = segments.firstOrNull() ?: return@forEach
            if (!first.contains('=')) return@forEach
            val key = first.substringBefore('=').trim()
            val value = first.substringAfter('=').trim()
            val maxAgeZero = segments.drop(1).any { it == "Max-Age=0" }
            if (key.isNotEmpty() && value.isNotEmpty() && !maxAgeZero) {
                cookies[key] = value
            }
        }
        return cookies.entries.joinToString("; ") { (key, value) -> "$key=$value" }
    }
}
