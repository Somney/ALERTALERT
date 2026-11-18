@file:OptIn(ExperimentalMaterial3Api::class)

package com.alertalert.ps5.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.alertalert.ps5.data.CustomUrl
import com.alertalert.ps5.data.SettingsStore
import com.alertalert.ps5.net.WebViewCookieJar
import com.alertalert.ps5.sources.ProductPageSource

/**
 * In-app browser. Shares cookies with the background checker, so solving a bot check or picking
 * a Walmart store here fixes the checker too. "Watch this page" adds the current product page.
 */
class BrowserActivity : ComponentActivity() {

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val start = intent.getStringExtra(EXTRA_URL) ?: "https://www.google.ca"
        setContent {
            AppTheme {
                var current by remember { mutableStateOf(start) }
                var title by remember { mutableStateOf("") }
                var web by remember { mutableStateOf<WebView?>(null) }
                BackHandler { if (web?.canGoBack() == true) web?.goBack() else finish() }
                Scaffold(
                    topBar = {
                        TopAppBar(
                            navigationIcon = {
                                IconButton(onClick = { finish() }) { Icon(Icons.Default.Close, contentDescription = "Close") }
                            },
                            title = {
                                Column {
                                    Text(title.ifEmpty { ProductPageSource.retailerFor(current) }, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                    Text(current, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            },
                            actions = {
                                Button(onClick = { watch(this@BrowserActivity, current) }, modifier = Modifier.padding(end = 8.dp)) {
                                    Text("Watch this page")
                                }
                            },
                        )
                    },
                ) { pad ->
                    AndroidView(
                        modifier = Modifier.fillMaxSize().padding(pad),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                        current = url
                                    }

                                    override fun onPageFinished(view: WebView, url: String) {
                                        current = url
                                        title = view.title.orEmpty()
                                        WebViewCookieJar.flush()
                                    }
                                }
                                loadUrl(start)
                                web = this
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        WebViewCookieJar.flush()
    }

    companion object {
        const val EXTRA_URL = "url"

        fun open(context: Context, url: String) {
            context.startActivity(Intent(context, BrowserActivity::class.java).putExtra(EXTRA_URL, url))
        }

        fun watch(context: Context, url: String) {
            val store = SettingsStore(context)
            val clean = url.trim()
            store.update { s ->
                if (s.customUrls.any { it.url == clean }) s else s.copy(customUrls = s.customUrls + CustomUrl(clean))
            }
            Toast.makeText(context, "Watching ${ProductPageSource.retailerFor(clean)} page", Toast.LENGTH_SHORT).show()
        }
    }
}
