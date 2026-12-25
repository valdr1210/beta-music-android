package com.mmsalww.dev.betamusic.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mmsalww.dev.betamusic.ui.i18n.UiStrings

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginDialog(
    strings: UiStrings,
    onDismiss: () -> Unit,
    onSignedIn: (String) -> Unit,
) {
    var readyCookie by remember { mutableStateOf<String?>(null) }
    var didFinishSignIn by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = strings.close)
                        }
                        Text(
                            text = strings.signInTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    val cookie = readyCookie
                    if (cookie != null) {
                        FilledTonalButton(
                            onClick = {
                                if (!didFinishSignIn) {
                                    didFinishSignIn = true
                                    onSignedIn(cookie)
                                }
                            },
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            Text(strings.done)
                        }
                    }
                }

                AndroidView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val uri = request?.url ?: return true
                                    val scheme = uri.scheme?.lowercase(java.util.Locale.ROOT)
                                    val host = uri.host?.lowercase(java.util.Locale.ROOT).orEmpty()
                                    if (scheme != "https") return true
                                    val allowed = host == "music.youtube.com" ||
                                        host == "accounts.google.com" ||
                                        host == "myaccount.google.com" ||
                                        host == "consent.youtube.com" ||
                                        host.endsWith(".google.com") ||
                                        host.endsWith(".youtube.com") ||
                                        host.endsWith(".gstatic.com")
                                    return !allowed
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
                                    val cookieNames = cookie.split(';').mapNotNull { part ->
                                        val eq = part.indexOf('=')
                                        if (eq > 0) part.substring(0, eq).trim() else null
                                    }.toSet()
                                    val hasAuth = "SAPISID" in cookieNames || "__Secure-3PAPISID" in cookieNames
                                    val parsed = runCatching { android.net.Uri.parse(url.orEmpty()) }.getOrNull()
                                    val isHttps = parsed?.scheme?.equals("https", ignoreCase = true) == true
                                    val host = parsed?.host?.lowercase(java.util.Locale.ROOT)
                                    if (hasAuth && isHttps && host == "music.youtube.com" && !didFinishSignIn) {
                                        didFinishSignIn = true
                                        readyCookie = cookie
                                        CookieManager.getInstance().flush()
                                        onSignedIn(cookie)
                                    } else if (hasAuth) {
                                        readyCookie = cookie
                                    }
                                }
                            }

                            loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com")
                        }
                    },
                    onRelease = { view ->
                        view.stopLoading()
                        view.destroy()
                        if (webViewRef === view) webViewRef = null
                    },
                )
            }
        }
    }
}
