package com.psremote.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.psremote.psn.PsnAuth

/** Pulls the OAuth `code` out of the redirect address (pasted or intercepted). */
fun extractPsnCode(text: String): String? {
    val t = text.trim()
    if (!t.contains("code=")) return null
    return runCatching { Uri.parse(t).getQueryParameter("code") }.getOrNull()?.takeIf { it.isNotBlank() }
}

/**
 * Sony's own sign-in page. When it redirects back with `?code=…` we hand the code to the
 * view model, which swaps it for the account ID. Cookies are cleared afterwards so a friend
 * can sign in with their own account on the same phone.
 *
 * If the page misbehaves inside the app, "Use browser" opens it in the phone's browser and
 * the user pastes the final address back here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PsnLoginScreen(onCode: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var browserMode by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { CookieManager.getInstance().removeAllCookies(null) }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sign in to PSN") },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close") } },
                actions = {
                    TextButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PsnAuth.loginUrl)))
                        browserMode = true
                    }) { Text("Use browser") }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    CookieManager.getInstance().removeAllCookies(null)
                    WebView(ctx).apply {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        // Look like regular Chrome: Sony's sign-in treats embedded WebViews ("; wv") badly.
                        settings.userAgentString = settings.userAgentString
                            .replace("; wv", "")
                            .replace(Regex("Version/\\d+\\.\\d+ "), "")
                        webChromeClient = object : android.webkit.WebChromeClient() {
                            override fun onProgressChanged(view: WebView, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                handle(request.url)

                            @Deprecated("Deprecated in Java")
                            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                                handle(Uri.parse(url))

                            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                                if (url.startsWith(PsnAuth.REDIRECT_URI)) handle(Uri.parse(url))
                            }

                            private fun handle(uri: Uri): Boolean {
                                if (!uri.toString().startsWith(PsnAuth.REDIRECT_URI)) return false
                                val code = uri.getQueryParameter("code")
                                if (code != null) onCode(code) else onClose()
                                return true
                            }
                        }
                        loadUrl(PsnAuth.loginUrl)
                    }
                },
            )
            if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
        }
    }

    if (browserMode) {
        PasteRedirectDialog(onCode = onCode, onDismiss = { browserMode = false })
    }
}

@Composable
private fun PasteRedirectDialog(onCode: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val code = extractPsnCode(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Finish in your browser") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "1. Sign in on the page that just opened.\n" +
                        "2. You'll land on a mostly blank playstation.net page. Copy its full address from the address bar.\n" +
                        "3. Come back here and paste it below.",
                    fontSize = 14.sp,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Address (…redirect?code=…)") },
                    singleLine = true,
                )
                if (text.isNotBlank() && code == null) {
                    Text("That address doesn't contain a sign-in code.", color = RemoteColors.Danger, fontSize = 12.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = { code?.let(onCode) }, enabled = code != null) { Text("Continue") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
