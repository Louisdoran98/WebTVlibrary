package com.example.webtvlibrary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLEncoder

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

    /**
     * Automatically detects the website's search URL template (e.g., https://site.com/?s={query})
     */
    suspend fun detectSearchTemplate(siteUrl: String): String = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(siteUrl)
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

        val uri = URI(normalized)
        "${uri.scheme}://${uri.host}/?s={query}"
    }

    /**
     * Executes a live search using the website's own search URL template
     */
    suspend fun searchSite(searchTemplate: String, query: String): List<VideoItem> {
        val encoded = withContext(Dispatchers.IO) { URLEncoder.encode(query.trim(), "UTF-8") }
        val targetUrl = searchTemplate.replace("{query}", encoded)
        return fetchVideoGrid(targetUrl)
    }

    /**
     * Scrapes video cards (links + thumbnails + titles) from any landing or search page
     */
    suspend fun fetchVideoGrid(pageUrl: String): List<VideoItem> = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(pageUrl)
        val doc = Jsoup.connect(normalized).userAgent(USER_AGENT).timeout(15000).get()
        val results = mutableListOf<VideoItem>()
        val seenUrls = mutableSetOf<String>()

        // 1. Check for RSS/Atom feed items first if URL is a feed
        doc.select("item, entry").forEach { entry ->
            val title = entry.selectFirst("title")?.text()?.trim().orEmpty()
            val link = entry.selectFirst("link")?.text()?.ifEmpty {
                entry.selectFirst("link")?.attr("href")
            }?.trim().orEmpty()
            val thumb = entry.selectFirst("media|thumbnail, media|content, enclosure")
                ?.attr("url").orEmpty()

            if (title.isNotEmpty() && link.isNotEmpty() && seenUrls.add(link)) {
                results.add(VideoItem(title, link, thumb))
            }
        }
        if (results.isNotEmpty()) return@withContext results

        // 2. Scan HTML anchor tags containing images (standard video card layout)
        doc.select("a[href]").forEach { anchor ->
            val href = anchor.absUrl("href")
            if (href.isEmpty() || href == normalized || href.contains("#") || !seenUrls.add(href)) return@forEach

            val img = anchor.selectFirst("img") ?: anchor.parent()?.selectFirst("img")
            val thumb = img?.absUrl("data-src")?.ifEmpty {
                img.absUrl("data-lazy-src").ifEmpty { img.absUrl("src") }
            }.orEmpty()

            val title = anchor.attr("title")
                .ifEmpty { img?.attr("alt").orEmpty() }
                .ifEmpty { anchor.text() }
                .trim()

            if (title.length >= 4 && thumb.isNotEmpty()) {
                results.add(VideoItem(title, href, thumb))
            }
        }

        results.take(60)
    }

    /**
     * Opens a selected video page and extracts a playable .m3u8, .mpd, or .mp4 stream
     */
    suspend fun resolvePlayableStream(videoPageUrl: String): ResolvedStream? = withContext(Dispatchers.IO) {
        if (videoPageUrl.matches(Regex(".*\\.(m3u8|mpd|mp4)(\\?.*)?$", RegexOption.IGNORE_CASE))) {
            return@withContext ResolvedStream(videoPageUrl, videoPageUrl)
        }

        val doc = Jsoup.connect(videoPageUrl).userAgent(USER_AGENT).timeout(15000).get()

        // 1. Direct <video> or <source> tag
        doc.select("video[src], video source[src]").firstOrNull()?.absUrl("src")?.let {
            if (it.isNotEmpty()) return@withContext ResolvedStream(it, videoPageUrl)
        }

        // 2. OpenGraph video meta tag
        doc.selectFirst("meta[property=og:video], meta[property=og:video:url]")?.attr("content")?.let {
            if (it.matches(Regex(".*\\.(m3u8|mpd|mp4)(\\?.*)?$", RegexOption.IGNORE_CASE))) {
                return@withContext ResolvedStream(it, videoPageUrl)
            }
        }

        // 3. Regex scan raw HTML/scripts for HLS (.m3u8) or MP4 stream URLs
        val html = doc.html()
        val streamRegex = Regex("""https?://[^\s"'<>\\]+\.(?:m3u8|mpd|mp4)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
        val match = streamRegex.find(html)?.value?.replace("\\/", "/")
        if (match != null) {
            return@withContext ResolvedStream(match, videoPageUrl)
        }

        // 4. Follow embedded iframe player one level deep
        val iframeSrc = doc.selectFirst("iframe[src]")?.absUrl("src")
        if (!iframeSrc.isNullOrEmpty() && iframeSrc != videoPageUrl) {
            return@withContext resolvePlayableStream(iframeSrc)
        }

        null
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
