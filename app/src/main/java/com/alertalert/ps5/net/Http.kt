package com.alertalert.ps5.net

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class HttpResult(val code: Int, val body: String, val finalUrl: String)

/** Abstraction so the sources can be unit-tested with recorded responses. */
fun interface Fetcher {
    suspend fun get(url: String, headers: Map<String, String>): HttpResult
}

/**
 * OkHttp client that shares cookies with the in-app browser (WebView). When a retailer shows a
 * "are you a robot" page, or you pick a Walmart pickup store in the in-app browser, the background
 * checker reuses those cookies.
 */
class AndroidFetcher(context: Context) : Fetcher {

    val userAgent: String = runCatching { WebSettings.getDefaultUserAgent(context) }
        .getOrDefault(FALLBACK_UA)

    private val client = OkHttpClient.Builder()
        .cookieJar(WebViewCookieJar)
        .followRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun get(url: String, headers: Map<String, String>): HttpResult =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url)
                .header("User-Agent", userAgent)
                .header("Accept-Language", "en-CA,en;q=0.9")
                .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .build()
            client.newCall(req).execute().use { resp ->
                HttpResult(resp.code, resp.body?.string().orEmpty(), resp.request.url.toString())
            }
        }

    companion object {
        const val FALLBACK_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/130.0.0.0 Mobile Safari/537.36"
    }
}

object WebViewCookieJar : CookieJar {
    private fun manager(): CookieManager? = runCatching { CookieManager.getInstance() }.getOrNull()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val cm = manager() ?: return
        cookies.forEach { runCatching { cm.setCookie(url.toString(), it.toString()) } }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val raw = manager()?.let { runCatching { it.getCookie(url.toString()) }.getOrNull() } ?: return emptyList()
        return raw.split(";").mapNotNull { Cookie.parse(url, it.trim()) }
    }

    fun flush() {
        manager()?.flush()
    }
}
