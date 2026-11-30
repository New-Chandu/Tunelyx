package com.chandyou.tunelyx.ui.components

import android.annotation.SuppressLint
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chandyou.tunelyx.discord.DiscordSecureStore
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DiscordLoginWebViewDialog(
    onDismiss: () -> Unit,
    onTokenCaptured: (String) -> Unit
) {
    val colors = TunelyxTheme.colors
    var isPageLoading by remember { mutableStateOf(true) }
    var loadErrorMessage by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun wipeWebViewSession(view: WebView?, onCleared: (() -> Unit)? = null) {
        runCatching {
            val cookieManager = CookieManager.getInstance()
            WebStorage.getInstance().deleteAllData()
            view?.apply {
                clearHistory()
                clearCache(true)
            }
            cookieManager.removeAllCookies {
                cookieManager.flush()
                onCleared?.invoke()
            }
        }.onFailure {
            onCleared?.invoke()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val v = webViewRef
            wipeWebViewSession(v)
            runCatching { v?.destroy() }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bgBase)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = TunelyxIcons.Close,
                            contentDescription = "Close",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Discord Sign In",
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                }

                if (isPageLoading) {
                    CircularProgressIndicator(
                        color = colors.accentGreen,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            HorizontalDivider(
                color = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.10f else 0.12f),
                thickness = 0.6.dp
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AndroidView(
                    factory = { context ->
                        var capturedAlready = false
                        val mainHandler = Handler(Looper.getMainLooper())

                        fun checkLocalStorageToken(view: WebView) {
                            if (capturedAlready) return
                            val script = """
                                (function() {
                                    try {
                                        var iframe = document.createElement('iframe');
                                        iframe.style.display = 'none';
                                        document.body.appendChild(iframe);
                                        var t = iframe.contentWindow.localStorage.getItem('token');
                                        iframe.remove();
                                        if (!t && window.localStorage) {
                                            t = window.localStorage.getItem('token');
                                        }
                                        return t || '';
                                    } catch (e) {
                                        try { return window.localStorage ? (window.localStorage.getItem('token') || '') : ''; } catch (_) { return ''; }
                                    }
                                })();
                            """.trimIndent()
                            view.evaluateJavascript(script) { raw ->
                                if (capturedAlready || raw.isNullOrBlank()) return@evaluateJavascript
                                val cleaned = raw
                                    .trim()
                                    .removePrefix("\"")
                                    .removeSuffix("\"")
                                    .replace("\\\"", "")
                                    .trim()
                                if (DiscordSecureStore.isValidTokenFormat(cleaned)) {
                                    capturedAlready = true
                                    wipeWebViewSession(view)
                                    onTokenCaptured(cleaned)
                                }
                            }
                        }

                        val wv = WebView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.parseColor("#1E1F22"))

                            val baseUa = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull().orEmpty()
                            val cleanUa = baseUa.replace("; wv", "").replace("wv)", ")")

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                if (cleanUa.isNotBlank()) {
                                    userAgentString = cleanUa
                                }
                            }

                            CookieManager.getInstance().let { cm ->
                                cm.setAcceptCookie(true)
                                cm.setAcceptThirdPartyCookies(this, true)
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    isPageLoading = newProgress < 85
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val urlStr = request?.url?.toString() ?: return false
                                    if (view != null && (urlStr.contains("/channels") || urlStr.contains("/app"))) {
                                        mainHandler.postDelayed({ checkLocalStorageToken(view) }, 350L)
                                    }
                                    return false
                                }

                                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                    super.doUpdateVisitedHistory(view, url, isReload)
                                    if (view != null && url != null && (url.contains("/channels") || url.contains("/app"))) {
                                        checkLocalStorageToken(view)
                                        mainHandler.postDelayed({ checkLocalStorageToken(view) }, 500L)
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isPageLoading = false
                                    if (view != null && url != null && url.contains("discord.com") && !url.endsWith("/login")) {
                                        checkLocalStorageToken(view)
                                        mainHandler.postDelayed({ checkLocalStorageToken(view) }, 700L)
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        isPageLoading = false
                                        loadErrorMessage = error?.description?.toString()?.takeIf { it.isNotBlank() }
                                            ?: "Unable to load Discord sign-in page."
                                    }
                                }

                                override fun onReceivedSslError(
                                    view: WebView?,
                                    handler: SslErrorHandler?,
                                    error: SslError?
                                ) {
                                    handler?.cancel()
                                    isPageLoading = false
                                    loadErrorMessage = "Secure SSL connection error."
                                }
                            }
                        }

                        webViewRef = wv
                        wipeWebViewSession(wv) {
                            mainHandler.post {
                                loadErrorMessage = null
                                isPageLoading = true
                                wv.loadUrl("https://discord.com/login")
                            }
                        }
                        wv
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (loadErrorMessage != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.bgBase.copy(alpha = 0.94f))
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = loadErrorMessage!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                loadErrorMessage = null
                                isPageLoading = true
                                webViewRef?.loadUrl("https://discord.com/login")
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentGreen,
                                contentColor = colors.onAccent
                            )
                        ) {
                            Text("Retry", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
