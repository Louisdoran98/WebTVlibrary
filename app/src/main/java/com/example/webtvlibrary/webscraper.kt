package com.example.webtvlibrary

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLEncoder
import kotlin.coroutines.resume

data class VideoItem(
    val title: String,
    val pageUrl: String,
    val thumbnailUrl: String
)

data class ResolvedStream(
    val streamUrl: String,
    val referer: String
)

object WebScraper {
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private var appContext: Context? = null

    /**
     * Call WebScraper.init(applicationContext) in MainActivity.onCreate() so the headless WebView
     * can render JavaScript-heavy sites like cinejoy.pk.
     */
    fun init(context: Context) {
        appContext = context.applicationContext
    }

    suspend fun detectSearchTemplate(siteUrl: String): String = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(siteUrl)
        val uri = URI(normalized)
        val base = "${uri.scheme}://${uri.host}"

        if (uri.host?.contains("cinejoy", ignoreCase = true) == true) {
            return@withContext "$base/search?q={query}"
        }

        try {
            val doc = Jsoup.connect(normalized).userAgent(USER_AGENT).timeout(12000).get()
            val searchForm = doc.select("form").firstOrNull { form ->
                form.attr("role").equals("search", ignoreCase = true) ||
                    form.select("input[type=search], input[name~=(?i)^(q|s|query|search|keyword)$]").isNotEmpty()
            }

            if (searchForm != null) {
                val action = searchForm.absUrl("action").ifEmpty { normalized }
                val inputName = searchForm
                    .select("input[type=search], input[name~=(?i)^(q|s|query|search|keyword)$]")
                    .firstOrNull()?.attr("name") ?: "q"
                val sep = if (action.contains("?")) "&" else "?"
                return@withContext "$action$sep$inputName={query}"
            }
        } catch (_: Exception) { }

        "$base/?s={query}"
    }

    suspend fun searchSite(searchTemplate: String, query: String): List<VideoItem> {
        val encoded = withContext(Dispatchers.IO) { URLEncoder.encode(query.trim(), "UTF-8") }
        val targetUrl = searchTemplate.replace("{query}", encoded)
        return fetchVideoGrid(targetUrl)
    }

    suspend fun fetchVideoGrid(pageUrl: String): List<VideoItem> {
        val normalized = normalizeUrl(pageUrl)

        // 1. Try fast static Jsoup fetch first
        val staticItems = withContext(Dispatchers.IO) {
            try {
                val doc = Jsoup.connect(normalized).userAgent(USER_AGENT).timeout(10000).get()
                parseHtmlToItems(doc.html(), normalized)
            } catch (_: Exception) {
                emptyList()
            }
        }
        if (staticItems.isNotEmpty()) return staticItems

        // 2. Fallback to headless WebView for JavaScript-rendered SPAs (like cinejoy.pk)
        val ctx = appContext ?: return emptyList()
        val renderedHtml = fetchRenderedHtmlWithWebView(ctx, normalized) ?: return emptyList()
        return withContext(Dispatchers.Default) {
            parseHtmlToItems(renderedHtml, normalized)
        }
    }

    private fun parseHtmlToItems(html: String, baseUrl: String): List<VideoItem> {
        val doc = Jsoup.parse(html, baseUrl)
        val results = mutableListOf<VideoItem>()
        val seenUrls = mutableSetOf<String>()

        doc.select("a[href]").forEach { anchor ->
            val href = anchor.absUrl("href")
            if (href.isEmpty() || href == baseUrl || href.contains("#") || !seenUrls.add(href)) return@forEach

            val img = anchor.selectFirst("img") ?: anchor.parent()?.selectFirst("img")
            val thumb = img?.absUrl("data-src")?.ifEmpty {
                img.absUrl("data-lazy-src").ifEmpty { img.absUrl("src") }
            }.orEmpty()

            val title = anchor.attr("title")
                .ifEmpty { anchor.attr("aria-label") }
                .ifEmpty { img?.attr("alt").orEmpty() }
                .ifEmpty { anchor.text() }
                .trim()

            if (title.length >= 2 && (thumb.isNotEmpty() || href.contains("/watch/") || href.contains("/movie/") || href.contains("/tv/"))) {
                results.add(VideoItem(title, href, thumb))
            }
        }

        return results.take(60)
    }

    suspend fun resolvePlayableStream(videoPageUrl: String): ResolvedStream? {
        if (videoPageUrl.matches(Regex(".*\\.(m3u8|mpd|mp4)(\\?.*)?$", RegexOption.IGNORE_CASE))) {
            return ResolvedStream(videoPageUrl, videoPageUrl)
        }

        // 1. Try fast static Jsoup scan
        val staticStream = withContext(Dispatchers.IO) {
            try {
                val doc = Jsoup.connect(videoPageUrl).userAgent(USER_AGENT).timeout(10000).get()
                doc.select("video[src], video source[src]").firstOrNull()?.absUrl("src")?.let {
                    if (it.isNotEmpty()) return@withContext ResolvedStream(it, videoPageUrl)
                }
                val streamRegex = Regex("""https?://[^\s"'<>\\]+\.(?:m3u8|mpd|mp4)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
                val match = streamRegex.find(doc.html())?.value?.replace("\\/", "/")
                if (match != null) return@withContext ResolvedStream(match, videoPageUrl)
                null
            } catch (_: Exception) {
                null
            }
        }
        if (staticStream != null) return staticStream

        // 2. Intercept live network requests in headless WebView for JS-injected players
        val ctx = appContext ?: return null
        return interceptStreamWithWebView(ctx, videoPageUrl)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun fetchRenderedHtmlWithWebView(context: Context, targetUrl: String): String? {
        return withTimeoutOrNull(18000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val webView = WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = USER_AGENT
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.blockNetworkImage = true
                    }

                    val mainHandler = Handler(Looper.getMainLooper())
                    var finished = false

                    fun complete(html: String?) {
                        if (!finished && cont.isActive) {
                            finished = true
                            webView.stopLoading()
                            webView.destroy()
                            cont.resume(html)
                        }
                    }

                    webView.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            // Wait 2.5s after initial load so SvelteKit/SPA hydrates movie cards
                            mainHandler.postDelayed({
                                if (!finished && cont.isActive) {
                                    webView.evaluateJavascript("document.documentElement.outerHTML") { raw ->
                                        val unescaped = try {
                                            JSONArray("[$raw]").getString(0)
                                        } catch (_: Exception) {
                                            raw
                                        }
                                        complete(unescaped)
                                    }
                                }
                            }, 2500L)
                        }
                    }

                    cont.invokeOnCancellation {
                        mainHandler.post {
                            webView.stopLoading()
                            webView.destroy()
                        }
                    }

                    webView.loadUrl(targetUrl)
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun interceptStreamWithWebView(context: Context, targetUrl: String): ResolvedStream? {
        return withTimeoutOrNull(22000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val webView = WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.userAgentString = USER_AGENT
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.blockNetworkImage = true
                    }

                    val mainHandler = Handler(Looper.getMainLooper())
                    var finished = false

                    fun complete(stream: ResolvedStream?) {
                        if (!finished && cont.isActive) {
                            finished = true
                            mainHandler.post {
                                webView.stopLoading()
                                webView.destroy()
                            }
                            cont.resume(stream)
                        }
                    }

                    webView.webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (reqUrl.matches(Regex(".*\\.(m3u8|mpd|mp4)(\\?.*)?$", RegexOption.IGNORE_CASE)) ||
                                reqUrl.contains("/master.m3u8", ignoreCase = true) ||
                                reqUrl.contains("/playlist.m3u8", ignoreCase = true)
                            ) {
                                val referer = request?.requestHeaders?.get("Referer") ?: targetUrl
                                complete(ResolvedStream(reqUrl, referer))
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            // Auto-click play buttons inside the page/iframes to trigger stream request
                            mainHandler.postDelayed({
                                if (!finished && cont.isActive) {
                                    webView.evaluateJavascript(
                                        """
                                        (function() {
                                            var btn = document.querySelector('button[aria-label*="Play" i], .play-btn, .vjs-big-play-button, video');
                                            if (btn) btn.click();
                                        })();
                                        """.trimIndent(),
                                        null
                                    )
                                }
                            }, 2000L)
                        }
                    }

                    webView.webChromeClient = WebChromeClient()

                    cont.invokeOnCancellation {
                        mainHandler.post {
                            webView.stopLoading()
                            webView.destroy()
                        }
                    }

                    webView.loadUrl(targetUrl)
                }
            }
        }
    }

    fun normalizeUrl(input: String): String {
        val trimmed = input.trim()
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }
}
