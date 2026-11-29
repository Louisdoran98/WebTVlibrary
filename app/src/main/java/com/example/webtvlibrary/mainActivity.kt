package com.example.webtvlibrary

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ResolvedStream(
    val streamUrl: String,
    val referer: String
)

data class MediaItemCard(
    val id: String,
    val title: String,
    val posterUrl: String,
    val mediaType: String // "movie" or "series"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0D0F14)
                ) {
                    FastWebTvApp()
                }
            }
        }
    }
}

@Composable
fun FastWebTvApp() {
    var activeStream by remember { mutableStateOf<ResolvedStream?>(null) }
    var resolvingItem by remember { mutableStateOf<MediaItemCard?>(null) }
    var resolvedWatchUrl by remember { mutableStateOf<String?>(null) }
    var resolverStatus by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }

    var popularMovies by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var featuredMovies by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var popularTv by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var searchMovies by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var searchTv by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var isCatalogLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val moviesDeferred = async {
                runCatching {
                    fetchCinemetaCatalog("https://v3-cinemeta.strem.io/catalog/movie/top.json", "movie")
                }.getOrDefault(emptyList())
            }
            val topRatedDeferred = async {
                runCatching {
                    fetchCinemetaCatalog("https://v3-cinemeta.strem.io/catalog/movie/imdbRating.json", "movie")
                }.getOrDefault(emptyList())
            }
            val tvDeferred = async {
                runCatching {
                    fetchCinemetaCatalog("https://v3-cinemeta.strem.io/catalog/series/top.json", "series")
                }.getOrDefault(emptyList())
            }

            popularMovies = moviesDeferred.await()
            featuredMovies = topRatedDeferred.await()
            popularTv = tvDeferred.await()

            if (popularMovies.isEmpty() && featuredMovies.isEmpty() && popularTv.isEmpty()) {
                errorMessage = "No titles loaded. Check internet connection."
            }
        }
        isCatalogLoading = false
    }

    // Step 1 when user clicks a poster: Convert IMDb ID (tt...) to numeric TMDB ID for cinejoy.pk
    LaunchedEffect(resolvingItem) {
        val target = resolvingItem ?: return@LaunchedEffect
        resolvedWatchUrl = null
        resolverStatus = "Looking up ${target.title}..."

        val tmdbId = withContext(Dispatchers.IO) {
            convertImdbToTmdbId(target.id, target.mediaType)
        }

        if (tmdbId == null) {
            resolverStatus = "Could not find stream ID for ${target.title}"
            delay(2000)
            resolvingItem = null
            return@LaunchedEffect
        }

        resolverStatus = "Extracting stream for ${target.title}..."
        resolvedWatchUrl = if (target.mediaType == "series") {
            "https://cinejoy.pk/watch/tv/$tmdbId/1/1"
        } else {
            "https://cinejoy.pk/watch/movie/$tmdbId"
        }

        // Safety timeout after 20 seconds so it never hangs forever
        delay(20_000)
        if (resolvingItem == target && activeStream == null) {
            resolverStatus = "No playable stream responded for ${target.title}"
            delay(2000)
            resolvingItem = null
            resolvedWatchUrl = null
        }
    }

    val currentStream = activeStream
    if (currentStream != null) {
        VideoPlayerScreen(
            stream = currentStream,
            onBack = {
                activeStream = null
                resolvingItem = null
                resolvedWatchUrl = null
            }
        )
        return
    }

    if (resolvingItem != null) {
        BackHandler {
            resolvingItem = null
            resolvedWatchUrl = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "WebTV Library",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { query ->
                        searchQuery = query
                        scope.launch(Dispatchers.IO) {
                            val trimmed = query.trim()
                            if (trimmed.length >= 2) {
                                delay(300) // Debounce typing
                                if (searchQuery.trim() != trimmed) return@launch
                                val encoded = URLEncoder.encode(trimmed, "UTF-8")

                                val mDeferred = async {
                                    runCatching {
                                        fetchCinemetaCatalog(
                                            "https://v3-cinemeta.strem.io/catalog/movie/top/search=$encoded.json",
                                            "movie"
                                        )
                                    }.getOrDefault(emptyList())
                                }
                                val tvDeferred = async {
                                    runCatching {
                                        fetchCinemetaCatalog(
                                            "https://v3-cinemeta.strem.io/catalog/series/top/search=$encoded.json",
                                            "series"
                                        )
                                    }.getOrDefault(emptyList())
                                }

                                searchMovies = mDeferred.await()
                                searchTv = tvDeferred.await()
                            } else {
                                searchMovies = emptyList()
                                searchTv = emptyList()
                            }
                        }
                    },
                    placeholder = { Text("Search movies & TV...", color = Color.Gray) },
                    singleLine = true,
                    modifier = Modifier.width(340.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF3B82F6),
                        unfocusedBorderColor = Color.DarkGray
                    )
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            when {
                isCatalogLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF3B82F6))
                    }
                }
                errorMessage != null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = errorMessage ?: "Failed to load catalog",
                            color = Color(0xFFF87171),
                            fontSize = 18.sp
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (searchMovies.isNotEmpty()) {
                            item {
                                MediaRow(title = "Movie Search Results", items = searchMovies) { selected ->
                                    resolvingItem = selected
                                }
                            }
                        }
                        if (searchTv.isNotEmpty()) {
                            item {
                                MediaRow(title = "TV Show Search Results", items = searchTv) { selected ->
                                    resolvingItem = selected
                                }
                            }
                        }
                        if (popularMovies.isNotEmpty()) {
                            item {
                                MediaRow(title = "Popular Movies", items = popularMovies) { selected ->
                                    resolvingItem = selected
                                }
                            }
                        }
                        if (featuredMovies.isNotEmpty()) {
                            item {
                                MediaRow(title = "Top Rated Movies", items = featuredMovies) { selected ->
                                    resolvingItem = selected
                                }
                            }
                        }
                        if (popularTv.isNotEmpty()) {
                            item {
                                MediaRow(title = "Popular TV Shows", items = popularTv) { selected ->
                                    resolvingItem = selected
                                }
                            }
                        }
                    }
                }
            }
        }

        // Stream Sniffer Overlay + Full-Sized Hidden WebView so player iframes initialize properly
        val target = resolvingItem
        if (target != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xE6000000)),
                contentAlignment = Alignment.Center
            ) {
                val watchUrl = resolvedWatchUrl
                if (watchUrl != null) {
                    HeadlessStreamSniffer(
                        targetUrl = watchUrl,
                        onStreamFound = { stream ->
                            resolvingItem = null
                            resolvedWatchUrl = null
                            activeStream = stream
                        }
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFF3B82F6))
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = resolverStatus,
                        color = Color.White,
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Press Back to cancel",
                        color = Color.Gray,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
fun MediaRow(
    title: String,
    items: List<MediaItemCard>,
    onSelect: (MediaItemCard) -> Unit
) {
    Column {
        Text(
            text = title,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(items) { item ->
                var isFocused by remember { mutableStateOf(false) }

                Column(
                    modifier = Modifier
                        .width(140.dp)
                        .onFocusChanged { isFocused = it.isFocused }
                        .focusable()
                        .clickable { onSelect(item) }
                ) {
                    Box(
                        modifier = Modifier
                            .height(205.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                BorderStroke(
                                    width = if (isFocused) 3.dp else 0.dp,
                                    color = if (isFocused) Color(0xFF3B82F6) else Color.Transparent
                                ),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .background(Color(0xFF1C202B))
                    ) {
                        if (item.posterUrl.isNotEmpty()) {
                            AsyncImage(
                                model = item.posterUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Text(
                            text = if (item.mediaType == "series") "TV" else "MOVIE",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .background(Color(0xB3000000), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.title,
                        color = if (isFocused) Color.White else Color.LightGray,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HeadlessStreamSniffer(
    targetUrl: String,
    onStreamFound: (ResolvedStream) -> Unit
) {
    var captured by remember { mutableStateOf(false) }

    AndroidView(
        modifier = Modifier
            .fillMaxSize()
            .alpha(0.01f),
        factory = { context ->
            WebView(context).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = false
                    blockNetworkImage = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    userAgentString =
                        "Mozilla/5.0 (Linux; Android 14; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                }

                webChromeClient = WebChromeClient()

                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val url = request?.url?.toString() ?: return null
                        val lower = url.lowercase()

                        // Only block images and known ad domains (keep JS/CSS intact so players load)
                        val isJunk = lower.endsWith(".png") || lower.endsWith(".jpg") ||
                            lower.endsWith(".jpeg") || lower.endsWith(".webp") ||
                            lower.endsWith(".gif") || lower.endsWith(".svg") ||
                            lower.contains("google-analytics") || lower.contains("doubleclick") ||
                            lower.contains("googlesyndication") || lower.contains("popads") ||
                            lower.contains("adsterra")

                        if (isJunk) {
                            return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                        }

                        val isStream = (lower.contains(".m3u8") || lower.contains(".mp4")) &&
                            !lower.endsWith(".js")

                        if (isStream && !captured) {
                            captured = true
                            val referer = request.requestHeaders["Referer"] ?: targetUrl
                            post {
                                stopLoading()
                                destroy()
                                onStreamFound(ResolvedStream(streamUrl = url, referer = referer))
                            }
                        }

                        return super.shouldInterceptRequest(view, request)
                    }
                }

                loadUrl(targetUrl)
            }
        }
    )
}

private fun convertImdbToTmdbId(rawId: String, mediaType: String): String? {
    if (!rawId.startsWith("tt")) return rawId
    // Wikidata property P345 = IMDb ID, P4947 = TMDB movie ID, P4983 = TMDB TV series ID
    val tmdbProp = if (mediaType == "series") "wdt:P4983" else "wdt:P4947"
    val sparql = "SELECT ?tmdb WHERE { ?item wdt:P345 \"$rawId\" . ?item $tmdbProp ?tmdb . } LIMIT 1"
    val queryUrl = "https://query.wikidata.org/sparql?format=json&query=" + URLEncoder.encode(sparql, "UTF-8")

    val connection = (URL(queryUrl).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 8000
        setRequestProperty("Accept", "application/sparql-results+json")
        setRequestProperty("User-Agent", "WebTVLibrary/1.0")
    }

    return try {
        val text = connection.inputStream.bufferedReader().use { it.readText() }
        val bindings = JSONObject(text)
            .getJSONObject("results")
            .getJSONArray("bindings")
        if (bindings.length() > 0) {
            bindings.getJSONObject(0).getJSONObject("tmdb").getString("value")
        } else {
            null
        }
    } catch (_: Exception) {
        null
    } finally {
        connection.disconnect()
    }
}

private fun fetchCinemetaCatalog(endpoint: String, defaultType: String): List<MediaItemCard> {
    val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 8000
        setRequestProperty("User-Agent", "Mozilla/5.0")
    }
    return try {
        val response = connection.inputStream.bufferedReader().use { it.readText() }
        val metas = JSONObject(response).getJSONArray("metas")
        val list = mutableListOf<MediaItemCard>()
        for (i in 0 until minOf(metas.length(), 25)) {
            val obj = metas.getJSONObject(i)
            val id = obj.optString("id", "")
            val title = obj.optString("name", "")
            val poster = obj.optString("poster", "")
            val type = obj.optString("type", defaultType)
            if (id.isNotEmpty() && title.isNotEmpty()) {
                list.add(
                    MediaItemCard(
                        id = id,
                        title = title,
                        posterUrl = poster,
                        mediaType = type
                    )
                )
            }
        }
        list
    } finally {
        connection.disconnect()
    }
}
