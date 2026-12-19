package com.smartisan.music.ui.cloud

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Integration seam between the CloudMusic UI and the NetEase data layer.
 *
 * [createCloudMusicUiSource] currently returns [UnavailableCloudMusicUiSource] because the data layer has not
 * been wired into this package yet. At integration time it should return a [CloudMusicUiSource] backed by the
 * NetEase repositories (mapping login state, home snapshot, search, playlist/album detail). Keeping the factory
 * here lets the UI compile and display truthful "unavailable" states before that adapter exists.
 */
internal fun createCloudMusicUiSource(context: Context): CloudMusicUiSource =
    NeteaseCloudMusicUiSource.create(context)

@Composable
internal fun rememberCloudMusicUiSource(): CloudMusicUiSource {
    val context = LocalContext.current.applicationContext
    return remember(context) { createCloudMusicUiSource(context) }
}
