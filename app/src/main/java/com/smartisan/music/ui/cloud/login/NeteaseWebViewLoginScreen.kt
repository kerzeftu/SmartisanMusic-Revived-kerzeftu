package com.smartisan.music.ui.cloud.login

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.smartisan.music.data.netease.auth.NeteaseAuthRepository
import com.smartisan.music.data.netease.auth.NeteaseWebViewLogin
import com.smartisan.music.data.netease.auth.NeteaseWebViewLoginController
import com.smartisan.music.data.netease.auth.NeteaseWebViewLoginState
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import com.smartisan.music.ui.cloud.CloudFillButton
import com.smartisan.music.ui.cloud.CloudLoadingRow
import com.smartisan.music.ui.cloud.CloudNoticeBar
import com.smartisan.music.ui.cloud.CloudStateCard
import com.smartisan.music.ui.cloud.CloudTextButton
import com.smartisan.music.ui.cloud.CloudTitleBar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * WebView login screen recovered from the APK (`Lu6.b` tag 6 + `Llc3` WebViewClient):
 * loads `https://music.163.com/m/login` with an app WebView, captures `MUSIC_U=` cookies from the
 * page callbacks, then lets [NeteaseWebViewLoginController] validate the account through the shared
 * [NeteaseAuthRepository]/`NeteaseSessionStore` (same storage as QR and cookie login).
 */
@Composable
internal fun NeteaseWebViewLoginScreen(
    auth: NeteaseAuthRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSuccess: (NeteaseUserProfile) -> Unit = {},
) {
    val controller = remember(auth) { NeteaseWebViewLoginController(auth) }
    val scope = rememberCoroutineScope()
    val state by controller.state.collectAsState()
    DisposableEffect(controller) {
        onDispose { controller.reset() }
    }

    Column(modifier = modifier.fillMaxSize()) {
        CloudTitleBar(title = "网页登录", onBack = onBack)
        val current = state
        when (current) {
            NeteaseWebViewLoginState.Idle, NeteaseWebViewLoginState.Verifying -> {
                if (current is NeteaseWebViewLoginState.Verifying) {
                    CloudLoadingRow(NeteaseWebViewLogin.MESSAGE_VERIFYING)
                } else {
                    CloudNoticeBar(
                        message = "使用网易云音乐账号登录，登录成功后会校验账号并保存会话",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                LoginWebView(
                    controller = controller,
                    scope = scope,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
            is NeteaseWebViewLoginState.Error -> {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CloudStateCard(title = "登录失败", message = current.message)
                    CloudFillButton(
                        label = "重新登录",
                        onClick = { controller.reset() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CloudTextButton("返回", onBack)
                    }
                }
            }
            is NeteaseWebViewLoginState.Success -> {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CloudStateCard(title = "已登录云音乐", message = "当前账号：${current.profile.nickname}")
                    CloudFillButton(
                        label = "完成",
                        onClick = { onSuccess(current.profile) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CloudTextButton(
                            label = "退出登录",
                            onClick = { scope.launch { controller.logout() } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginWebView(
    controller: NeteaseWebViewLoginController,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            try {
                createLoginWebView(context, controller, scope)
            } catch (error: Throwable) {
                controller.onWebViewFailure(error.message)
                View(context)
            }
        },
        onRelease = { webView ->
            if (webView is WebView) {
                webView.stopLoading()
                webView.destroy()
            }
        },
    )
}

@SuppressLint("SetJavaScriptEnabled")
private fun createLoginWebView(
    context: Context,
    controller: NeteaseWebViewLoginController,
    scope: CoroutineScope,
): WebView {
    val webView = WebView(context)
    webView.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )
    webView.settings.javaScriptEnabled = true
    webView.settings.domStorageEnabled = true
    webView.settings.userAgentString = NeteaseWebViewLogin.USER_AGENT
    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(webView, true)
    webView.webViewClient = object : WebViewClient() {
        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            captureLoginCookies(cookieManager, url, controller, scope)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            captureLoginCookies(cookieManager, url, controller, scope)
        }
    }
    webView.clearCache(true)
    webView.clearHistory()
    WebStorage.getInstance().deleteAllData()
    cookieManager.removeAllCookies {
        cookieManager.flush()
        webView.loadUrl(NeteaseWebViewLogin.LOGIN_URL)
    }
    return webView
}

private fun captureLoginCookies(
    cookieManager: CookieManager,
    url: String?,
    controller: NeteaseWebViewLoginController,
    scope: CoroutineScope,
) {
    val cookies = NeteaseWebViewLogin.resolveCookie(
        fetch = { site -> cookieManager.getCookie(site) },
        pageUrl = url,
    )
    if (cookies != null) controller.onPageCookies(scope, cookies)
}
