package com.smartisan.music.data.netease.model

/**
 * 播放层可消费的歌词结果。`rawLyric` 为原始 LRC 文本（APK `Lx9.m(JSONObject)` 产出的
 * `EmbeddedLyrics` 的源数据），`translatedLyric` / `romanizedLyric` 为可选的翻译/罗马音 LRC。
 */
data class NeteaseLyrics(
    val songId: Long = 0L,
    val rawLyric: String = "",
    val translatedLyric: String? = null,
    val romanizedLyric: String? = null,
    val isPureMusic: Boolean = false,
    val fetchedAtMs: Long = 0L,
    val embeddedLyrics: NeteaseEmbeddedLyrics? = null,
)

/** APK `Lz61`：EmbeddedLyrics(lines, isTimeSynced)。 */
data class NeteaseEmbeddedLyrics(
    val lines: List<NeteaseEmbeddedLyricsLine> = emptyList(),
    val isTimeSynced: Boolean = false,
)

/** APK `Lb71`：EmbeddedLyricsLine(text, timestampMs, tokens, translation)。 */
data class NeteaseEmbeddedLyricsLine(
    val text: String = "",
    val timestampMs: Long? = null,
    val tokens: List<String> = emptyList(),
    val translation: String? = null,
)
