package com.smartisan.music.ui.cloud

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Integration seam between the CloudMusic UI and the NetEase data layer. Returns the
 * application-scoped adapter backed by the recovered NetEase repositories (login state,
 * home snapshot, search and playlist/album detail).
 */
internal fun createCloudMusicUiSource(context: Context): CloudMusicUiSource =
    NeteaseCloudMusicUiSource.getInstance(context)

@Composable
internal fun rememberCloudMusicUiSource(): CloudMusicUiSource {
    val context = LocalContext.current.applicationContext
    return remember(context) { createCloudMusicUiSource(context) }
}
