package com.example.webtvlibrary

import android.annotation.SuppressLint
import android.os.Bundle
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URL

// Paste your free TMDB v3 API key here
private const val TMDB_API_KEY = "YOUR_TMDB_API_KEY_HERE"

data class ResolvedStream(
    val streamUrl: String,
    val referer: String
)

data class MediaItemCard(
    val id: Int,
    val title: String,
    val posterPath: String,
    val mediaType: String // "movie" or "tv"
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
    var searchQuery by remember { mutableStateOf("") }

    var trendingMovies by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var popularMovies by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var popularTv by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var searchResults by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var isCatalogLoading by remember { mutableStateOf(true) }

    val scope = rememberCoroutineScope()

    // Fetch lightweight JSON catalog on launch
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            trendingMovies = fetchTmdbList("https://api.themoviedb.org/3/trending/movie/week?api_key=$TMDB_API_KEY", "movie")
            popularMovies = fetchTmdbList("https://api.themoviedb.org/3/movie/popular?api_key=$TMDB_API_KEY", "movie")
            popularTv = fetchTmdbList("https://api.themoviedb.org/3/tv/popular?api_key=$TMDB_API_KEY", "tv")
        }
        isCatalogLoading = false
    }

    // Fullscreen ExoPlayer when stream is ready
    val currentStream = activeStream
    if (currentStream != null) {
        VideoPlayerScreen(
            stream = currentStream,
            onBack = {
                activeStream = null
                resolvingItem = null
            }
        )
        return
    }

    // Cancel stream resolving on Back press
    if (resolvingItem != null) {
        BackHandler { resolvingItem = null }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 20.dp)
        ) {
            // Top Header + Search Bar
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
                            if (query.length >= 2) {
                                val encoded = java.net.URLEncoder.encode(query, "UTF-8")
                                searchResults = fetchTmdbList(
                                    "https://api.themoviedb.org/3/search/multi?api_key=$TMDB_API_KEY&query=$encoded",
                                    "movie"
                                )
                            } else {
                                searchResults = emptyList()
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

            if (isCatalogLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF3B82F6))
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (searchResults.isNotEmpty()) {
                        item {
                            MediaRow(title = "Search Results", items = searchResults) { selected ->
                                resolvingItem = selected
                            }
                        }
                    }
                    item {
                        MediaRow(title = "Trending Movies", items = trendingMovies) { selected ->
                            resolvingItem = selected
                        }
                    }
                    item {
                        MediaRow(title = "Popular Movies", items = popularMovies) { selected ->
                            resolvingItem = selected
                        }
                    }
                    item {
                        MediaRow(title = "Popular TV Shows", items = popularTv) { selected ->
                            resolvingItem = selected
                        }
                    }
                }
            }
        }

        // Headless Background Stream Extractor Overlay
        val target = resolvingItem
        if (target != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFF3B82F6))
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Extracting stream for ${target.title}...",
                        color = Color.White,
                        fontSize = 18.sp
                    )
                    Text(
                        text = "Press Back to cancel",
                        color = Color.Gray,
                        fontSize = 14.sp
                    )
                }

                // 0dp Headless WebView that blocks images/CSS/ads for ultra-fast sniffing
                HeadlessStreamSniffer(
                    targetUrl = if (target.mediaType == "tv") {
                        "https://cinejoy.pk/watch/tv/${target.id}/1/1"
                    } else {
                        "https://cinejoy.pk/watch/movie/${target.id}"
                    },
                    onStreamFound = { stream ->
                        resolvingItem = null
                        activeStream = stream
                    }
                )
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
                        if (item.posterPath.isNotEmpty()) {
                            AsyncImage(
                                model = "https://image.tmdb.org/t/p/w342${item.posterPath}",
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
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
        modifier = Modifier.size(0.dp),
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

                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val url = request?.url?.toString() ?: return null
                        val lower = url.lowercase()

                        // Block heavy assets, fonts, CSS, and ad/tracker domains
                        val isJunk = lower.endsWith(".png") || lower.endsWith(".jpg") ||
                            lower.endsWith(".jpeg") || lower.endsWith(".webp") ||
                            lower.endsWith(".gif") || lower.endsWith(".svg") ||
                            lower.endsWith(".css") || lower.endsWith(".woff2") ||
                            lower.contains("google-analytics") || lower.contains("doubleclick") ||
                            lower.contains("googlesyndication") || lower.contains("popads") ||
                            lower.contains("adsterra")

                        if (isJunk) {
                            return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                        }

                        // Capture playable video stream immediately
                        val isStream = (lower.contains(".m3u8") || lower.contains(".mp4")) &&
                            !lower.endsWith(".js")

                        if (isStream && !captured) {
                            captured = true
                            val referer = request.requestHeaders["Referer"] ?: "https://cinejoy.pk/"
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

private fun fetchTmdbList(endpoint: String, defaultType: String): List<MediaItemCard> {
    return try {
        val response = URL(endpoint).readText()
        val results = JSONObject(response).getJSONArray("results")
        val list = mutableListOf<MediaItemCard>()
        for (i in 0 until results.length()) {
            val obj = results.getJSONObject(i)
            val mediaType = obj.optString("media_type", defaultType)
            if (mediaType != "movie" && mediaType != "tv") continue
            val title = obj.optString("title").ifEmpty { obj.optString("name") }
            val poster = obj.optString("poster_path", "")
            if (title.isNotEmpty() && poster != "null") {
                list.add(
                    MediaItemCard(
                        id = obj.getInt("id"),
                        title = title,
                        posterPath = poster,
                        mediaType = mediaType
                    )
                )
            }
        }
        list
    } catch (_: Exception) {
        emptyList()
    }
}
