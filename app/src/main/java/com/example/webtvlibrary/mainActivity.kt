package com.example.webtvlibrary

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val SPORTS_BASE_URL = "https://reedstreams.pk/"

enum class AppSection {
    LAUNCHER,
    TV_FILM,
    SPORTS
}

data class ResolvedStream(
    val streamUrl: String,
    val referer: String,
    val origin: String = "",
    val progressKey: String,
    val title: String,
    val subtitle: String,
    val startPositionMs: Long
)

data class MediaItemCard(
    val id: String,
    val title: String,
    val posterUrl: String,
    val mediaType: String // "movie" or "series"
)

data class EpisodeItem(
    val season: Int,
    val episode: Int,
    val title: String,
    val thumbnail: String
)

data class WatchProgress(
    val id: String,
    val title: String,
    val posterUrl: String,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
)

data class StreamTarget(
    val item: MediaItemCard,
    val season: Int = 1,
    val episode: Int = 1,
    val episodeTitle: String = "",
    val resumePositionMs: Long = 0L
)

data class SportStreamItem(
    val id: String,
    val title: String,
    val category: String,
    val watchUrl: String,
    val iframeUrl: String = "",
    val posterUrl: String = "",
    val isLive: Boolean = true,
    val timeLabel: String = ""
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
                    WebTvRootApp()
                }
            }
        }
    }
}

@Composable
fun WebTvRootApp() {
    var currentSection by remember { mutableStateOf(AppSection.LAUNCHER) }

    when (currentSection) {
        AppSection.LAUNCHER -> {
            CategoryLauncherScreen(
                onSelectTvFilm = { currentSection = AppSection.TV_FILM },
                onSelectSports = { currentSection = AppSection.SPORTS }
            )
        }
        AppSection.TV_FILM -> {
            FastWebTvApp(
                onSwitchSection = { currentSection = AppSection.LAUNCHER }
            )
        }
        AppSection.SPORTS -> {
            SportsPortalScreen(
                onBackToLauncher = { currentSection = AppSection.LAUNCHER }
            )
        }
    }
}

@Composable
fun CategoryLauncherScreen(
    onSelectTvFilm: () -> Unit,
    onSelectSports: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D0F14))
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "WebTV Library",
            color = Color.White,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Choose a category to start watching",
            color = Color.Gray,
            fontSize = 16.sp
        )

        Spacer(modifier = Modifier.height(36.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally)
        ) {
            CategoryChoiceCard(
                title = "TV / Film",
                subtitle = "Movies, TV Series & Continue Watching",
                accentColor = Color(0xFF3B82F6),
                badge = "ON DEMAND",
                modifier = Modifier.weight(1f),
                onClick = onSelectTvFilm
            )

            CategoryChoiceCard(
                title = "Sports",
                subtitle = "Live Matches by Sport & 24/7 Channels",
                accentColor = Color(0xFF10B981),
                badge = "LIVE",
                modifier = Modifier.weight(1f),
                onClick = onSelectSports
            )
        }
    }
}

@Composable
fun CategoryChoiceCard(
    title: String,
    subtitle: String,
    accentColor: Color,
    badge: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .height(210.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (isFocused) Color(0xFF1E2636) else Color(0xFF161B26))
            .border(
                BorderStroke(
                    width = if (isFocused) 3.dp else 1.dp,
                    color = if (isFocused) accentColor else Color(0xFF283042)
                ),
                shape = RoundedCornerShape(16.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = badge,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .background(accentColor, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )

        Column {
            Text(
                text = title,
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = Color.LightGray,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
fun SportsPortalScreen(
    onBackToLauncher: () -> Unit
) {
    var allStreams by remember { mutableStateOf<List<SportStreamItem>>(emptyList()) }
    var selectedCategory by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var serverCandidates by remember { mutableStateOf<List<SportStreamItem>>(emptyList()) }
    var activeServerIdx by remember { mutableIntStateOf(0) }
    var serverTabOffset by remember { mutableIntStateOf(0) }
    var isExtracting by remember { mutableStateOf(false) }
    var activeSportStream by remember { mutableStateOf<ResolvedStream?>(null) }
    var fallbackWebEvent by remember { mutableStateOf<SportStreamItem?>(null) }
    var reloadTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadTrigger, isLoading) {
        if (isLoading) {
            delay(15_000)
            if (isLoading && allStreams.isEmpty()) {
                errorMsg = "Could not load matches from reedstreams.pk. Check internet/DNS or tap Retry."
                isLoading = false
            }
        }
    }

    val currentEvent = serverCandidates.getOrNull(activeServerIdx)
    val serverLabel = if (serverCandidates.size > 1) {
        "Switch Server (${activeServerIdx + 1}/${serverCandidates.size})"
    } else {
        "Switch Server (${serverTabOffset + 1})"
    }

    fun switchToNextSportServer() {
        if (serverCandidates.size > 1) {
            activeServerIdx = (activeServerIdx + 1) % serverCandidates.size
            serverTabOffset = 0
        } else {
            serverTabOffset += 1
        }
        activeSportStream = null
        fallbackWebEvent = null
        isExtracting = true
    }

    // 1. Primary Built-In Player (VideoPlayerScreen / ExoPlayer)
    val currentStream = activeSportStream
    if (currentStream != null) {
        VideoPlayerScreen(
            stream = currentStream,
            serverButtonLabel = serverLabel,
            onSwitchServer = { switchToNextSportServer() },
            onPlaybackError = {
                activeSportStream = null
                if (currentEvent != null) {
                    fallbackWebEvent = currentEvent
                }
            },
            onProgressUpdate = { _, _ -> },
            onBack = {
                activeSportStream = null
                isExtracting = false
                serverCandidates = emptyList()
                serverTabOffset = 0
            }
        )
        return
    }

    // 2. Clean WebView Fallback Player (if stream uses binary MSE/WASM with no standalone URL)
    val webEvent = fallbackWebEvent
    if (webEvent != null) {
        SportWebFallbackPlayer(
            event = webEvent,
            serverTabOffset = serverTabOffset,
            serverButtonLabel = serverLabel,
            onSwitchServer = { switchToNextSportServer() },
            onBack = {
                fallbackWebEvent = null
                isExtracting = false
                serverCandidates = emptyList()
                serverTabOffset = 0
            }
        )
        return
    }

    // 3. Background Stream Extractor
    if (isExtracting && currentEvent != null) {
        BackHandler {
            isExtracting = false
            serverCandidates = emptyList()
            serverTabOffset = 0
        }

        SportStreamExtractorOverlay(
            event = currentEvent,
            serverTabOffset = serverTabOffset,
            serverLabel = serverLabel,
            onSwitchServer = { switchToNextSportServer() },
            onStreamResolved = { stream ->
                isExtracting = false
                activeSportStream = stream
            },
            onUseVideoOnlyFallback = {
                isExtracting = false
                fallbackWebEvent = currentEvent
            },
            onCancel = {
                isExtracting = false
                serverCandidates = emptyList()
                serverTabOffset = 0
            }
        )
        return
    }

    BackHandler { onBackToLauncher() }

    val categories = remember(allStreams) {
        val cats = allStreams.map { it.category }.distinct()
        listOf("All") + cats
    }

    val filteredStreams = remember(allStreams, selectedCategory, searchQuery) {
        allStreams.filter { item ->
            val matchesCat = selectedCategory == "All" || item.category.equals(selectedCategory, ignoreCase = true)
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery.trim(), ignoreCase = true) ||
                item.category.contains(searchQuery.trim(), ignoreCase = true)
            matchesCat && matchesQuery
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        key(reloadTrigger) {
            Box(
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0.01f)
            ) {
                ReedStreamsDirectoryScraper(
                    onMatchesLoaded = { scraped ->
                        if (scraped.isNotEmpty()) {
                            allStreams = scraped
                            errorMsg = null
                            isLoading = false
                        }
                    }
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0D0F14))
                .padding(horizontal = 32.dp, vertical = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onBackToLauncher,
                        border = BorderStroke(1.dp, Color(0xFF374151)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("‹ Categories", color = Color.White, fontSize = 13.sp)
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Live Sports",
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Select a sport below, then click any match to watch",
                            color = Color(0xFF6EE7B7),
                            fontSize = 12.sp
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search team or event...", color = Color.Gray) },
                        singleLine = true,
                        modifier = Modifier.width(250.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF10B981),
                            unfocusedBorderColor = Color.DarkGray
                        )
                    )

                    OutlinedButton(
                        onClick = {
                            allStreams = emptyList()
                            isLoading = true
                            errorMsg = null
                            reloadTrigger++
                        },
                        border = BorderStroke(1.dp, Color(0xFF10B981))
                    ) {
                        Text("Refresh", color = Color.White, fontSize = 13.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (categories.size > 1) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(categories) { cat ->
                        val isSelected = cat == selectedCategory
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedCategory = cat },
                            label = {
                                Text(
                                    text = cat,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF10B981),
                                containerColor = Color(0xFF1C202B)
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            when {
                isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Color(0xFF10B981))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Loading live sports schedule from reedstreams.pk...", color = Color.White, fontSize = 16.sp)
                        }
                    }
                }
                errorMsg != null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.widthIn(max = 520.dp)
                        ) {
                            Text(
                                text = errorMsg ?: "Unable to load sports",
                                color = Color(0xFFF87171),
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    isLoading = true
                                    errorMsg = null
                                    reloadTrigger++
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                            ) {
                                Text("Retry", color = Color.White)
                            }
                        }
                    }
                }
                filteredStreams.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No matches found in \"$selectedCategory\".",
                            color = Color.LightGray,
                            fontSize = 16.sp
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filteredStreams, key = { it.id }) { event ->
                            var isFocused by remember { mutableStateOf(false) }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isFocused) Color(0xFF1E2D2B) else Color(0xFF161B26))
                                    .border(
                                        BorderStroke(
                                            width = if (isFocused) 3.dp else 1.dp,
                                            color = if (isFocused) Color(0xFF10B981) else Color(0xFF232A3B)
                                        ),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .onFocusChanged { isFocused = it.isFocused }
                                    .focusable()
                                    .clickable {
                                        val candidates = buildSportServerCandidates(event, allStreams)
                                        serverCandidates = candidates
                                        activeServerIdx = 0
                                        serverTabOffset = 0
                                        isExtracting = true
                                    }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (event.posterUrl.isNotEmpty()) {
                                        AsyncImage(
                                            model = event.posterUrl,
                                            contentDescription = event.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .width(96.dp)
                                                .height(58.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(0xFF0D0F14))
                                        )
                                        Spacer(modifier = Modifier.width(14.dp))
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = event.category.uppercase(),
                                                color = Color(0xFF6EE7B7),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (event.timeLabel.isNotEmpty()) {
                                                Text(
                                                    text = "  •  ${event.timeLabel}",
                                                    color = if (event.isLive) Color(0xFFF87171) else Color.Gray,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (event.isLive) FontWeight.Bold else FontWeight.Normal
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = event.title,
                                            color = Color.White,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(16.dp))

                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = if (isFocused) Color(0xFF10B981) else Color(0xFF1F2937),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "WATCH ▸",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReedStreamsDirectoryScraper(
    onMatchesLoaded: (List<SportStreamItem>) -> Unit
) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    setSupportMultipleWindows(false)
                    javaScriptCanOpenWindowsAutomatically = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    userAgentString =
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                }

                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onMatchesJson(jsonStr: String) {
                            post {
                                try {
                                    val arr = JSONArray(jsonStr)
                                    val list = mutableListOf<SportStreamItem>()
                                    val seenUrls = mutableSetOf<String>()
                                    for (i in 0 until arr.length()) {
                                        val o = arr.getJSONObject(i)
                                        val title = o.optString("title", "").trim()
                                        val url = o.optString("url", "").trim()
                                        val cat = o.optString("category", "Live Sports").trim().ifEmpty { "Live Sports" }
                                        val poster = o.optString("poster", "").trim()
                                        val time = o.optString("time", "").trim()

                                        if (title.length >= 2 && url.startsWith("http") && seenUrls.add(url)) {
                                            list.add(
                                                SportStreamItem(
                                                    id = "reed_$i",
                                                    title = title,
                                                    category = cat,
                                                    watchUrl = url,
                                                    posterUrl = poster,
                                                    isLive = time.contains("live", ignoreCase = true) || time.isEmpty(),
                                                    timeLabel = time.ifEmpty { "LIVE" }
                                                )
                                            )
                                        }
                                    }
                                    if (list.isNotEmpty()) {
                                        onMatchesLoaded(list)
                                    }
                                } catch (_: Exception) {
                                }
                            }
                        }
                    },
                    "ReedBridge"
                )

                webChromeClient = object : WebChromeClient() {
                    override fun onCreateWindow(
                        view: WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: android.os.Message?
                    ): Boolean = false
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val nextUrl = request?.url?.toString()?.lowercase() ?: return true
                        val isAllowed = nextUrl.contains("reedstreams.") || nextUrl.contains("ddos-guard")
                        return !isAllowed
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        val scrapeJs = """
                            (function() {
                                function inferSport(text, rawCat) {
                                    if (rawCat && rawCat.length > 1 && rawCat.length < 32) return rawCat;
                                    var low = text.toLowerCase();
                                    if (low.includes('darts') || low.includes('pdc') || low.includes('premier league darts') || low.includes('littler') || low.includes('humphries')) return 'Darts';
                                    if (low.includes('ufc') || low.includes('mma') || low.includes('fight night')) return 'UFC / MMA';
                                    if (low.includes('boxing') || low.includes('heavyweight')) return 'Boxing';
                                    if (low.includes('nba') || low.includes('basketball') || low.includes('euroleague')) return 'Basketball';
                                    if (low.includes('nfl') || low.includes('touchdown')) return 'NFL';
                                    if (low.includes('f1') || low.includes('formula 1') || low.includes('grand prix') || low.includes('motogp')) return 'Motorsport';
                                    if (low.includes('cricket') || low.includes('t20') || low.includes('ipl') || low.includes('odi')) return 'Cricket';
                                    if (low.includes('tennis') || low.includes('atp') || low.includes('wta')) return 'Tennis';
                                    if (low.includes('nhl') || low.includes('hockey')) return 'Hockey';
                                    if (low.includes('sky sports') || low.includes('tnt sports') || low.includes('espn') || low.includes('dazn') || low.includes('bein')) return '24/7 Channels';
                                    return 'Football';
                                }

                                function scan() {
                                    var out = [];
                                    var nodes = document.querySelectorAll('a[href], [data-href], [onclick]');
                                    nodes.forEach(function(el) {
                                        var href = el.href || el.getAttribute('data-href') || '';
                                        if (!href && el.getAttribute('onclick')) {
                                            var m = el.getAttribute('onclick').match(/['"](https?:\/\/[^'"]+|\/[^'"]+)['"]/);
                                            if (m) href = new URL(m[1], window.location.origin).href;
                                        }
                                        if (!href || !href.startsWith('http')) return;
                                        if (!href.includes('reedstreams.')) return;
                                        var cleanHref = href.replace(/\/$/, '');
                                        if (cleanHref === window.location.origin) return;

                                        var text = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
                                        if (text.length < 3 || text.length > 140) return;
                                        var lowText = text.toLowerCase();
                                        if (['home', 'login', 'register', 'discord', 'telegram', 'privacy', 'dmca', 'contact', 'terms', 'schedule'].includes(lowText)) return;

                                        var img = el.querySelector('img');
                                        var poster = img ? (img.src || img.getAttribute('data-src') || '') : '';

                                        var timeEl = el.querySelector('.time, .date, time, .status, .badge');
                                        var timeTxt = timeEl ? (timeEl.innerText || '').trim() : '';

                                        var rawCat = '';
                                        var section = el.closest('section, .category, .league, .sport-group, div');
                                        if (section) {
                                            var h = section.querySelector('h1, h2, h3, h4, .section-title, .category-title');
                                            if (h && h.innerText) rawCat = h.innerText.trim();
                                        }

                                        out.push({
                                            title: text,
                                            url: href,
                                            category: inferSport(text + ' ' + href, rawCat),
                                            poster: poster,
                                            time: timeTxt
                                        });
                                    });

                                    if (out.length > 0 && window.ReedBridge) {
                                        window.ReedBridge.onMatchesJson(JSON.stringify(out));
                                    }
                                }

                                scan();
                                setTimeout(scan, 1500);
                                setTimeout(scan, 3500);
                                setTimeout(scan, 6500);
                            })();
                        """.trimIndent()
                        view?.evaluateJavascript(scrapeJs, null)
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val lower = request?.url?.toString()?.lowercase() ?: return null
                        val isAd = lower.contains("google-analytics") ||
                            lower.contains("doubleclick") ||
                            lower.contains("googlesyndication") ||
                            lower.contains("popads") ||
                            lower.contains("popcash") ||
                            lower.contains("adsterra") ||
                            lower.contains("propellerads") ||
                            lower.contains("exoclick") ||
                            lower.contains("yandex")
                        return if (isAd) {
                            WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                        } else {
                            null
                        }
                    }
                }

                loadUrl(SPORTS_BASE_URL)
            }
        }
    )
}

private fun buildSportServerCandidates(
    selected: SportStreamItem,
    allStreams: List<SportStreamItem>
): List<SportStreamItem> {
    val list = mutableListOf(selected)
    val keywords = selected.title
        .lowercase()
        .split(" ", "vs", "v", "-", "|", "(", ")")
        .filter { it.length >= 4 }
        .toSet()

    allStreams.forEach { other ->
        if (other.id != selected.id && other.watchUrl != selected.watchUrl) {
            val otherLower = other.title.lowercase()
            if (keywords.any { kw -> otherLower.contains(kw) }) {
                list.add(other)
            }
        }
    }
    return list
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SportStreamExtractorOverlay(
    event: SportStreamItem,
    serverTabOffset: Int,
    serverLabel: String,
    onSwitchServer: () -> Unit,
    onStreamResolved: (ResolvedStream) -> Unit,
    onUseVideoOnlyFallback: () -> Unit,
    onCancel: () -> Unit
) {
    var captured by remember(event, serverTabOffset) { mutableStateOf(false) }
    var statusText by remember(event, serverTabOffset) {
        mutableStateOf("Connecting to stream for ${event.title}...")
    }

    val targetUrl = remember(event) {
        event.watchUrl.ifEmpty { event.iframeUrl }
    }

    LaunchedEffect(event, serverTabOffset) {
        delay(5_000)
        if (!captured) {
            statusText = "Checking Admin / stream servers..."
        }
        delay(6_000)
        if (!captured) {
            captured = true
            onUseVideoOnlyFallback()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D0F14)),
        contentAlignment = Alignment.Center
    ) {
        key(targetUrl, serverTabOffset) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.01f)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                setSupportMultipleWindows(false)
                                javaScriptCanOpenWindowsAutomatically = false
                                mediaPlaybackRequiresUserGesture = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                userAgentString =
                                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                            }

                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onUrlCaptured(streamUrl: String, pageOrigin: String) {
                                        if (!captured && streamUrl.startsWith("http")) {
                                            captured = true
                                            post {
                                                stopLoading()
                                                onStreamResolved(
                                                    ResolvedStream(
                                                        streamUrl = streamUrl,
                                                        referer = targetUrl,
                                                        origin = pageOrigin,
                                                        progressKey = "sport_${event.id}",
                                                        title = event.title,
                                                        subtitle = event.category,
                                                        startPositionMs = 0L
                                                    )
                                                )
                                            }
                                        }
                                    }
                                },
                                "StreamHook"
                            )

                            webChromeClient = WebChromeClient()

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    val hookJs = """
                                        (function() {
                                            try {
                                                Object.defineProperty(window, 'frameElement', { get: function() { return null; } });
                                            } catch(e) {}

                                            function checkAndReport(u) {
                                                if (!u || typeof u !== 'string') return;
                                                var low = u.toLowerCase();
                                                if ((low.includes('.m3u8') || low.includes('.mp4') || low.includes('/playlist/') || low.includes('/manifest/')) && !low.endsWith('.ts') && !low.endsWith('.js')) {
                                                    var fullUrl = new URL(u, window.location.href).href;
                                                    if (window.StreamHook) {
                                                        window.StreamHook.onUrlCaptured(fullUrl, window.location.origin);
                                                    }
                                                }
                                            }

                                            var origFetch = window.fetch;
                                            window.fetch = function(input, init) {
                                                var reqUrl = (typeof input === 'string') ? input : (input && input.url);
                                                checkAndReport(reqUrl);
                                                return origFetch.apply(this, arguments);
                                            };

                                            var origOpen = XMLHttpRequest.prototype.open;
                                            XMLHttpRequest.prototype.open = function(method, url) {
                                                checkAndReport(url);
                                                return origOpen.apply(this, arguments);
                                            };
                                        })();
                                    """.trimIndent()
                                    view?.evaluateJavascript(hookJs, null)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val triggerPlayJs = """
                                        (function() {
                                            document.querySelectorAll('iframe[sandbox]').forEach(function(ifr) {
                                                ifr.removeAttribute('sandbox');
                                                ifr.src = ifr.src;
                                            });

                                            // Target Reedstreams server buttons ("Admin 1", "Admin 2", "Server", "HD", etc.)
                                            var offset = $serverTabOffset;
                                            if (offset > 0) {
                                                var serverBtns = Array.from(document.querySelectorAll('button, a, li, [role="tab"]')).filter(function(el) {
                                                    var txt = (el.innerText || '').trim().toLowerCase();
                                                    return (txt.includes('admin') || txt.includes('server') || txt.includes('stream') || txt.includes('hd') || txt.includes('link') || /^s\d+$/.test(txt)) && txt.length < 28;
                                                });
                                                if (serverBtns.length > 1) {
                                                    serverBtns[offset % serverBtns.length].click();
                                                }
                                            }

                                            function clickPlay() {
                                                document.querySelectorAll('video').forEach(function(v) {
                                                    if (v.src && v.src.startsWith('http') && window.StreamHook) {
                                                        window.StreamHook.onUrlCaptured(v.src, window.location.origin);
                                                    }
                                                    v.muted = true;
                                                    v.play().catch(function(){});
                                                });
                                                document.querySelectorAll('button, .play-btn, .vjs-big-play-button, [aria-label*="Play"]').forEach(function(b) {
                                                    b.click();
                                                });
                                            }
                                            clickPlay();
                                            setTimeout(clickPlay, 1500);
                                            setTimeout(clickPlay, 3500);
                                        })();
                                    """.trimIndent()
                                    view?.evaluateJavascript(triggerPlayJs, null)
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val url = request?.url?.toString() ?: return null
                                    val lower = url.lowercase()

                                    val isAd = lower.contains("google-analytics") ||
                                        lower.contains("doubleclick") ||
                                        lower.contains("googlesyndication") ||
                                        lower.contains("popads") ||
                                        lower.contains("popcash") ||
                                        lower.contains("adsterra") ||
                                        lower.contains("propellerads") ||
                                        lower.contains("exoclick") ||
                                        lower.contains("yandex") ||
                                        lower.contains("histats")

                                    if (isAd) {
                                        return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                                    }

                                    val isStaticAsset = lower.endsWith(".js") ||
                                        lower.endsWith(".css") ||
                                        lower.endsWith(".png") ||
                                        lower.endsWith(".jpg") ||
                                        lower.endsWith(".webp") ||
                                        lower.endsWith(".svg") ||
                                        lower.endsWith(".vtt") ||
                                        lower.endsWith(".srt") ||
                                        lower.endsWith(".ts")

                                    val isStream = !isStaticAsset && (
                                        lower.contains(".m3u8") ||
                                        lower.contains(".mp4") ||
                                        lower.contains("m3u8") ||
                                        lower.contains("/playlist/") ||
                                        lower.contains("/manifest/")
                                    )

                                    if (isStream && !captured) {
                                        captured = true
                                        val headers = request.requestHeaders ?: emptyMap()
                                        val referer = headers["Referer"] ?: headers["referer"] ?: targetUrl
                                        val origin = headers["Origin"] ?: headers["origin"] ?: ""

                                        post {
                                            stopLoading()
                                            onStreamResolved(
                                                ResolvedStream(
                                                    streamUrl = url,
                                                    referer = referer,
                                                    origin = origin,
                                                    progressKey = "sport_${event.id}",
                                                    title = event.title,
                                                    subtitle = event.category,
                                                    startPositionMs = 0L
                                                )
                                            )
                                        }
                                    }

                                    return null
                                }
                            }

                            loadUrl(targetUrl, mapOf("Referer" to SPORTS_BASE_URL))
                        }
                    }
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            CircularProgressIndicator(color = Color(0xFF10B981))
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = event.title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = statusText,
                color = Color(0xFF6EE7B7),
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = {
                        captured = true
                        onSwitchServer()
                    },
                    border = BorderStroke(1.dp, Color(0xFFF59E0B))
                ) {
                    Text(serverLabel, color = Color.White)
                }
                OutlinedButton(
                    onClick = onCancel,
                    border = BorderStroke(1.dp, Color(0xFF374151))
                ) {
                    Text("Cancel", color = Color.LightGray)
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SportWebFallbackPlayer(
    event: SportStreamItem,
    serverTabOffset: Int = 0,
    serverButtonLabel: String,
    onSwitchServer: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var controlsVisible by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var customVideoView by remember { mutableStateOf<android.view.View?>(null) }

    val targetUrl = remember(event) { event.watchUrl.ifEmpty { event.iframeUrl } }

    DisposableEffect(context) {
        val activity = context as? Activity
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(controlsVisible) {
        if (controlsVisible) {
            delay(4_000)
            controlsVisible = false
        }
    }

    BackHandler {
        if (customVideoView != null) {
            customVideoView = null
        } else {
            onBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        key(targetUrl, serverTabOffset, reloadNonce) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    object : WebView(ctx) {
                        override fun onTouchEvent(ev: MotionEvent?): Boolean {
                            if (ev?.action == MotionEvent.ACTION_UP) {
                                controlsVisible = !controlsVisible
                            }
                            return super.onTouchEvent(ev)
                        }

                        override fun dispatchKeyEvent(keyEvent: KeyEvent?): Boolean {
                            if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_UP) {
                                if (keyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                                    keyEvent.keyCode == KeyEvent.KEYCODE_MENU
                                ) {
                                    controlsVisible = !controlsVisible
                                    return true
                                }
                                if (keyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                    keyEvent.keyCode == KeyEvent.KEYCODE_ENTER
                                ) {
                                    val cx = width / 2f
                                    val cy = height / 2f
                                    val downTime = SystemClock.uptimeMillis()
                                    val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, cx, cy, 0)
                                    val up = MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_UP, cx, cy, 0)
                                    dispatchTouchEvent(down)
                                    dispatchTouchEvent(up)
                                    down.recycle()
                                    up.recycle()
                                    return true
                                }
                            }
                            return super.dispatchKeyEvent(keyEvent)
                        }
                    }.apply {
                        webViewRef = this
                        setBackgroundColor(android.graphics.Color.BLACK)
                        keepScreenOn = true
                        isFocusable = true
                        isFocusableInTouchMode = true
                        requestFocus()

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            setSupportMultipleWindows(false)
                            javaScriptCanOpenWindowsAutomatically = false
                            mediaPlaybackRequiresUserGesture = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                            userAgentString =
                                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: android.os.Message?
                            ): Boolean = false

                            override fun onShowCustomView(view: android.view.View?, callback: CustomViewCallback?) {
                                customVideoView = view
                            }

                            override fun onHideCustomView() {
                                customVideoView = null
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                view?.evaluateJavascript(
                                    """
                                    try {
                                        Object.defineProperty(window, 'frameElement', { get: function() { return null; } });
                                    } catch(e) {}
                                    """.trimIndent(),
                                    null
                                )
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val nextUrl = request?.url?.toString() ?: return true
                                val lower = nextUrl.lowercase()
                                val isAllowed = lower.contains("reedstreams.") ||
                                    lower.contains("ddos-guard") ||
                                    lower.contains("embed") ||
                                    lower.contains("player") ||
                                    lower.contains("stream")
                                return !isAllowed
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                view?.evaluateJavascript(
                                    """
                                    (function() {
                                        if (!document.getElementById('clean-sport-fallback')) {
                                            var s = document.createElement('style');
                                            s.id = 'clean-sport-fallback';
                                            s.innerHTML = 'header, nav, footer, .navbar, .chat, #chat, .sidebar, .ads, ins, [class*="login"], [class*="register"] { display: none !important; } body, html { background: #000 !important; margin: 0 !important; padding: 0 !important; }';
                                            document.head.appendChild(s);
                                        }

                                        var offset = $serverTabOffset;
                                        if (offset > 0) {
                                            var serverBtns = Array.from(document.querySelectorAll('button, a, li, [role="tab"]')).filter(function(el) {
                                                var txt = (el.innerText || '').trim().toLowerCase();
                                                return (txt.includes('admin') || txt.includes('server') || txt.includes('stream') || txt.includes('hd') || txt.includes('link') || /^s\d+$/.test(txt)) && txt.length < 28;
                                            });
                                            if (serverBtns.length > 1) {
                                                serverBtns[offset % serverBtns.length].click();
                                            }
                                        }

                                        function adjustIframes() {
                                            document.querySelectorAll('iframe').forEach(function(ifr) {
                                                if (ifr.hasAttribute('sandbox')) {
                                                    ifr.removeAttribute('sandbox');
                                                    ifr.src = ifr.src;
                                                }
                                                ifr.style.width = '100%';
                                                ifr.style.minHeight = '85vh';
                                                ifr.style.border = 'none';
                                            });
                                        }

                                        function kickStart() {
                                            adjustIframes();
                                            document.querySelectorAll('video').forEach(function(v) {
                                                v.setAttribute('controls', 'true');
                                                v.setAttribute('playsinline', 'true');
                                                v.muted = false;
                                                v.play().catch(function(){});
                                            });
                                            document.querySelectorAll('button, .play-btn, .vjs-big-play-button, [aria-label*="Play"]').forEach(function(b) {
                                                b.click();
                                            });
                                        }
                                        kickStart();
                                        setTimeout(kickStart, 1500);
                                        setTimeout(kickStart, 3500);
                                        setTimeout(kickStart, 6000);
                                    })();
                                    """.trimIndent(),
                                    null
                                )
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val url = request?.url?.toString() ?: return null
                                val lower = url.lowercase()

                                val isAd = lower.contains("google-analytics") ||
                                    lower.contains("doubleclick") ||
                                    lower.contains("googlesyndication") ||
                                    lower.contains("popads") ||
                                    lower.contains("popcash") ||
                                    lower.contains("adsterra") ||
                                    lower.contains("propellerads") ||
                                    lower.contains("exoclick") ||
                                    lower.contains("yandex") ||
                                    lower.contains("histats")

                                if (isAd) {
                                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                                }
                                return null
                            }
                        }
                        loadUrl(targetUrl, mapOf("Referer" to SPORTS_BASE_URL))
                    }
                }
            )
        }

        val fsView = customVideoView
        if (fsView != null) {
            AndroidView(
                factory = { fsView },
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xB3000000))
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = onBack,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFF4B5563)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0xCC111827),
                            contentColor = Color.White
                        )
                    ) {
                        Text("‹ Back", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = event.title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onSwitchServer,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0xCC111827),
                            contentColor = Color.White
                        )
                    ) {
                        Text(serverButtonLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = {
                            webViewRef?.evaluateJavascript(
                                "document.querySelectorAll('video').forEach(v => v.paused ? v.play() : v.pause());",
                                null
                            )
                        },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFF10B981)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0xCC111827),
                            contentColor = Color.White
                        )
                    ) {
                        Text("Play / Pause", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(targetUrl)
                                )
                                context.startActivity(intent)
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFF3B82F6)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0xCC111827),
                            contentColor = Color.White
                        )
                    ) {
                        Text("Browser", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = { reloadNonce++ },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFF4B5563)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0xCC111827),
                            contentColor = Color.LightGray
                        )
                    ) {
                        Text("Reload", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun FastWebTvApp(
    onSwitchSection: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeStream by remember { mutableStateOf<ResolvedStream?>(null) }
    var selectedSeries by remember { mutableStateOf<MediaItemCard?>(null) }
    var activeSeriesEpisodes by remember { mutableStateOf<List<EpisodeItem>>(emptyList()) }
    var streamTarget by remember { mutableStateOf<StreamTarget?>(null) }
    var candidateWatchUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var activeUrlIndex by remember { mutableIntStateOf(0) }
    var lookupStatus by remember { mutableStateOf("") }
    var revealWebPlayer by remember { mutableStateOf(false) }
    var initialServerJump by remember { mutableIntStateOf(0) }

    var searchQuery by remember { mutableStateOf("") }
    var popularMovies by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var featuredMovies by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var popularTv by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var searchMovies by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var searchTv by remember { mutableStateOf<List<MediaItemCard>>(emptyList()) }
    var continueWatching by remember { mutableStateOf<List<WatchProgress>>(emptyList()) }

    var isCatalogLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun refreshContinueWatching() {
        continueWatching = WatchHistoryStore.getAll(context)
    }

    LaunchedEffect(Unit) {
        refreshContinueWatching()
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

    LaunchedEffect(streamTarget) {
        val target = streamTarget ?: return@LaunchedEffect
        candidateWatchUrls = emptyList()
        activeUrlIndex = 0
        revealWebPlayer = false
        initialServerJump = 0
        lookupStatus = "Finding stream ID for ${target.item.title}..."

        if (target.item.mediaType == "series" && activeSeriesEpisodes.isEmpty()) {
            activeSeriesEpisodes = withContext(Dispatchers.IO) {
                fetchSeriesEpisodes(target.item.id)
            }
        }

        val tmdbId = withContext(Dispatchers.IO) {
            resolveTmdbIdFast(target.item.id, target.item.mediaType)
        }

        if (tmdbId == null) {
            lookupStatus = "Could not match ${target.item.title} to stream catalog."
            delay(2000)
            streamTarget = null
            return@LaunchedEffect
        }

        val urls = if (target.item.mediaType == "series") {
            listOf(
                "https://cinejoy.pk/watch/tv/$tmdbId/${target.season}/${target.episode}",
                "https://cinejoy.pk/watch/tv/$tmdbId?season=${target.season}&episode=${target.episode}"
            )
        } else {
            listOf("https://cinejoy.pk/watch/movie/$tmdbId")
        }

        candidateWatchUrls = urls
        lookupStatus = "Connecting to stream server..."

        if (urls.size > 1) {
            delay(13_000)
            if (streamTarget == target && activeStream == null && activeUrlIndex == 0) {
                lookupStatus = "Trying alternate episode route..."
                activeUrlIndex = 1
            }
        }
    }

    val currentStream = activeStream
    if (currentStream != null) {
        val target = streamTarget
        val nextEpInfo = remember(target, activeSeriesEpisodes) {
            if (target == null || target.item.mediaType != "series") {
                null
            } else {
                findNextEpisode(activeSeriesEpisodes, target.season, target.episode)
            }
        }

        VideoPlayerScreen(
            stream = currentStream,
            nextEpisodeLabel = nextEpInfo?.let { (s, e) -> "Next: S$s E$e  ▸" },
            onNextEpisode = nextEpInfo?.let { (nextSeason, nextEpisode) ->
                {
                    val currentTarget = streamTarget
                    if (currentTarget != null) {
                        activeStream = null
                        streamTarget = StreamTarget(
                            item = currentTarget.item,
                            season = nextSeason,
                            episode = nextEpisode,
                            resumePositionMs = 0L
                        )
                    }
                }
            },
            serverButtonLabel = "Switch Server",
            onSwitchServer = {
                activeStream = null
                initialServerJump += 1
                revealWebPlayer = true
            },
            onProgressUpdate = { posMs, durMs ->
                val t = streamTarget ?: return@VideoPlayerScreen
                WatchHistoryStore.save(
                    context = context,
                    progress = WatchProgress(
                        id = t.item.id,
                        title = t.item.title,
                        posterUrl = t.item.posterUrl,
                        mediaType = t.item.mediaType,
                        season = t.season,
                        episode = t.episode,
                        positionMs = posMs,
                        durationMs = durMs,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            },
            onBack = {
                activeStream = null
                streamTarget = null
                candidateWatchUrls = emptyList()
                revealWebPlayer = false
                refreshContinueWatching()
            }
        )
        return
    }

    val activeTarget = streamTarget
    if (activeTarget != null) {
        BackHandler {
            if (revealWebPlayer) {
                revealWebPlayer = false
            } else {
                streamTarget = null
                candidateWatchUrls = emptyList()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0D0F14))
        ) {
            val urlToLoad = candidateWatchUrls.getOrNull(activeUrlIndex)

            if (urlToLoad != null) {
                key(urlToLoad, initialServerJump) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(if (revealWebPlayer) 1f else 0.01f)
                    ) {
                        InteractiveStreamSniffer(
                            targetUrl = urlToLoad,
                            initialServerOffset = initialServerJump,
                            showDebugBar = revealWebPlayer,
                            onStatusUpdate = { status -> lookupStatus = status },
                            onStreamFound = { streamUrl, referer, origin ->
                                val savedPos = WatchHistoryStore.getForId(context, activeTarget.item.id)?.positionMs
                                    ?: activeTarget.resumePositionMs
                                val pKey = if (activeTarget.item.mediaType == "series") {
                                    "${activeTarget.item.id}_s${activeTarget.season}_e${activeTarget.episode}"
                                } else {
                                    activeTarget.item.id
                                }
                                val sub = if (activeTarget.item.mediaType == "series") {
                                    "Season ${activeTarget.season} • Episode ${activeTarget.episode}"
                                } else {
                                    "Movie"
                                }
                                activeStream = ResolvedStream(
                                    streamUrl = streamUrl,
                                    referer = referer,
                                    origin = origin,
                                    progressKey = pKey,
                                    title = activeTarget.item.title,
                                    subtitle = sub,
                                    startPositionMs = savedPos
                                )
                            }
                        )
                    }
                }
            }

            if (!revealWebPlayer) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0D0F14)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(32.dp)
                    ) {
                        if (activeTarget.item.posterUrl.isNotEmpty()) {
                            AsyncImage(
                                model = activeTarget.item.posterUrl,
                                contentDescription = activeTarget.item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(130.dp)
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                        }

                        CircularProgressIndicator(color = Color(0xFF3B82F6))
                        Spacer(modifier = Modifier.height(16.dp))

                        val heading = if (activeTarget.item.mediaType == "series") {
                            "${activeTarget.item.title} • S${activeTarget.season} E${activeTarget.episode}"
                        } else {
                            activeTarget.item.title
                        }
                        Text(
                            text = heading,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = lookupStatus,
                            color = Color(0xFF93C5FD),
                            fontSize = 14.sp
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (urlToLoad != null) {
                                OutlinedButton(
                                    onClick = { revealWebPlayer = true },
                                    border = BorderStroke(1.dp, Color(0xFF374151))
                                ) {
                                    Text("Switch Server", color = Color.LightGray)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    streamTarget = null
                                    candidateWatchUrls = emptyList()
                                },
                                border = BorderStroke(1.dp, Color(0xFF374151))
                            ) {
                                Text("Cancel", color = Color.LightGray)
                            }
                        }
                    }
                }
            } else {
                Button(
                    onClick = { revealWebPlayer = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC1F2937)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    Text("Hide Server View", color = Color.White)
                }
            }
        }
        return
    }

    val series = selectedSeries
    if (series != null) {
        BackHandler { selectedSeries = null }
        SeriesDetailScreen(
            series = series,
            savedProgress = WatchHistoryStore.getForId(context, series.id),
            onEpisodesLoaded = { loaded -> activeSeriesEpisodes = loaded },
            onBack = { selectedSeries = null },
            onPlayEpisode = { season, episode, epTitle, resumeMs ->
                streamTarget = StreamTarget(
                    item = series,
                    season = season,
                    episode = episode,
                    episodeTitle = epTitle,
                    resumePositionMs = resumeMs
                )
            }
        )
        return
    }

    BackHandler { onSwitchSection() }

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
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onSwitchSection,
                    border = BorderStroke(1.dp, Color(0xFF374151)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("‹ Categories", color = Color.White, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = "TV / Film",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { query ->
                    searchQuery = query
                    scope.launch(Dispatchers.IO) {
                        val trimmed = query.trim()
                        if (trimmed.length >= 2) {
                            delay(300)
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
                modifier = Modifier.width(300.dp),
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
                    if (continueWatching.isNotEmpty() && searchQuery.isBlank()) {
                        item {
                            ContinueWatchingRow(
                                items = continueWatching,
                                onResume = { prog ->
                                    activeSeriesEpisodes = emptyList()
                                    val card = MediaItemCard(
                                        id = prog.id,
                                        title = prog.title,
                                        posterUrl = prog.posterUrl,
                                        mediaType = prog.mediaType
                                    )
                                    streamTarget = StreamTarget(
                                        item = card,
                                        season = prog.season,
                                        episode = prog.episode,
                                        resumePositionMs = prog.positionMs
                                    )
                                }
                            )
                        }
                    }
                    if (searchMovies.isNotEmpty()) {
                        item {
                            MediaRow(title = "Movie Search Results", items = searchMovies) { selected ->
                                val saved = WatchHistoryStore.getForId(context, selected.id)
                                streamTarget = StreamTarget(
                                    item = selected,
                                    resumePositionMs = saved?.positionMs ?: 0L
                                )
                            }
                        }
                    }
                    if (searchTv.isNotEmpty()) {
                        item {
                            MediaRow(title = "TV Show Search Results", items = searchTv) { selected ->
                                activeSeriesEpisodes = emptyList()
                                selectedSeries = selected
                            }
                        }
                    }
                    if (popularMovies.isNotEmpty()) {
                        item {
                            MediaRow(title = "Popular Movies", items = popularMovies) { selected ->
                                val saved = WatchHistoryStore.getForId(context, selected.id)
                                streamTarget = StreamTarget(
                                    item = selected,
                                    resumePositionMs = saved?.positionMs ?: 0L
                                )
                            }
                        }
                    }
                    if (featuredMovies.isNotEmpty()) {
                        item {
                            MediaRow(title = "Top Rated Movies", items = featuredMovies) { selected ->
                                val saved = WatchHistoryStore.getForId(context, selected.id)
                                streamTarget = StreamTarget(
                                    item = selected,
                                    resumePositionMs = saved?.positionMs ?: 0L
                                )
                            }
                        }
                    }
                    if (popularTv.isNotEmpty()) {
                        item {
                            MediaRow(title = "Popular TV Shows", items = popularTv) { selected ->
                                activeSeriesEpisodes = emptyList()
                                selectedSeries = selected
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun findNextEpisode(
    episodes: List<EpisodeItem>,
    currentSeason: Int,
    currentEpisode: Int
): Pair<Int, Int> {
    if (episodes.isEmpty()) {
        return currentSeason to (currentEpisode + 1)
    }
    val nextInSeason = episodes
        .filter { it.season == currentSeason && it.episode > currentEpisode }
        .minByOrNull { it.episode }
    if (nextInSeason != null) {
        return nextInSeason.season to nextInSeason.episode
    }
    val nextSeasonFirst = episodes
        .filter { it.season > currentSeason }
        .sortedWith(compareBy({ it.season }, { it.episode }))
        .firstOrNull()
    return if (nextSeasonFirst != null) {
        nextSeasonFirst.season to nextSeasonFirst.episode
    } else {
        currentSeason to (currentEpisode + 1)
    }
}

@Composable
fun SeriesDetailScreen(
    series: MediaItemCard,
    savedProgress: WatchProgress?,
    onEpisodesLoaded: (List<EpisodeItem>) -> Unit,
    onBack: () -> Unit,
    onPlayEpisode: (season: Int, episode: Int, title: String, resumeMs: Long) -> Unit
) {
    var episodes by remember { mutableStateOf<List<EpisodeItem>>(emptyList()) }
    var selectedSeason by remember { mutableIntStateOf(savedProgress?.season ?: 1) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(series.id) {
        val fetched = withContext(Dispatchers.IO) {
            fetchSeriesEpisodes(series.id)
        }
        episodes = fetched
        onEpisodesLoaded(fetched)
        val availableSeasons = fetched.map { it.season }.distinct().sorted()
        if (availableSeasons.isNotEmpty() && selectedSeason !in availableSeasons) {
            selectedSeason = availableSeasons.first()
        }
        isLoading = false
    }

    val seasons = remember(episodes) {
        episodes.map { it.season }.distinct().sorted()
    }
    val seasonEpisodes = remember(episodes, selectedSeason) {
        episodes.filter { it.season == selectedSeason }.sortedBy { it.episode }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D0F14))
            .padding(horizontal = 32.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                if (series.posterUrl.isNotEmpty()) {
                    AsyncImage(
                        model = series.posterUrl,
                        contentDescription = series.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(70.dp)
                            .height(100.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                }
                Column {
                    Text(
                        text = series.title,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (savedProgress != null) {
                            Button(
                                onClick = {
                                    onPlayEpisode(
                                        savedProgress.season,
                                        savedProgress.episode,
                                        "",
                                        savedProgress.positionMs
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                            ) {
                                Text(
                                    text = "Resume S${savedProgress.season} E${savedProgress.episode}",
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        OutlinedButton(onClick = onBack) {
                            Text("Back to Browse", color = Color.White)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color(0xFF3B82F6))
            }
        } else if (seasons.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Button(
                    onClick = { onPlayEpisode(1, 1, "Episode 1", 0L) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                ) {
                    Text("Play Season 1 Episode 1", color = Color.White)
                }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(seasons) { seasonNum ->
                    val isSelected = seasonNum == selectedSeason
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedSeason = seasonNum },
                        label = {
                            Text(
                                text = "Season $seasonNum",
                                color = Color.White,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF3B82F6),
                            containerColor = Color(0xFF1C202B)
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(seasonEpisodes) { ep ->
                    var isFocused by remember { mutableStateOf(false) }
                    val isSavedEp = savedProgress?.season == ep.season && savedProgress.episode == ep.episode

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isFocused) Color(0xFF252D3D) else Color(0xFF161B26))
                            .border(
                                BorderStroke(
                                    width = if (isFocused) 2.dp else 0.dp,
                                    color = if (isFocused) Color(0xFF3B82F6) else Color.Transparent
                                ),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .onFocusChanged { isFocused = it.isFocused }
                            .focusable()
                            .clickable {
                                onPlayEpisode(
                                    ep.season,
                                    ep.episode,
                                    ep.title,
                                    if (isSavedEp) savedProgress?.positionMs ?: 0L else 0L
                                )
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "E${ep.episode} • ${ep.title.ifEmpty { "Episode ${ep.episode}" }}",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (isSavedEp && savedProgress != null && savedProgress.durationMs > 0L) {
                                val pct = ((savedProgress.positionMs * 100) / savedProgress.durationMs).coerceIn(1, 99)
                                Text(
                                    text = "In progress ($pct% watched)",
                                    color = Color(0xFF60A5FA),
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Text(
                            text = "PLAY",
                            color = Color(0xFF93C5FD),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ContinueWatchingRow(
    items: List<WatchProgress>,
    onResume: (WatchProgress) -> Unit
) {
    Column {
        Text(
            text = "Continue Watching",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(items) { item ->
                var isFocused by remember { mutableStateOf(false) }
                val progressFraction = if (item.durationMs > 0L) {
                    (item.positionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0.05f, 0.95f)
                } else {
                    0.2f
                }

                Column(
                    modifier = Modifier
                        .width(140.dp)
                        .onFocusChanged { isFocused = it.isFocused }
                        .focusable()
                        .clickable { onResume(item) }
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
                            text = if (item.mediaType == "series") "S${item.season} E${item.episode}" else "RESUME",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .background(Color(0xCC1D4ED8), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(5.dp)
                                .background(Color(0x80000000))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progressFraction)
                                    .fillMaxHeight()
                                    .background(Color(0xFF3B82F6))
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
fun InteractiveStreamSniffer(
    targetUrl: String,
    initialServerOffset: Int = 0,
    showDebugBar: Boolean = false,
    onStatusUpdate: (String) -> Unit = {},
    onStreamFound: (streamUrl: String, referer: String, origin: String) -> Unit
) {
    var captured by remember { mutableStateOf(false) }
    var lastUrlSeen by remember { mutableStateOf("Loading page...") }
    var webViewInstance by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(targetUrl, initialServerOffset) {
        var serverIndex = 1 + initialServerOffset
        if (initialServerOffset > 0) {
            delay(2_500)
            val wv = webViewInstance
            if (wv != null && !captured) {
                onStatusUpdate("Switching to server ${serverIndex}...")
                val jumpJs = """
                    (function() {
                        var candidates = Array.from(document.querySelectorAll('button, a, li, div[role="tab"]')).filter(function(el) {
                            var txt = (el.innerText || '').trim().toLowerCase();
                            return (txt.includes('server') || txt.includes('vidsrc') || txt.includes('embed') || txt.includes('player') || /^s\d+$/.test(txt)) && txt.length < 30;
                        });
                        if (candidates.length > 1) {
                            var target = candidates[$initialServerOffset % candidates.length];
                            target.click();
                        }
                    })();
                """.trimIndent()
                wv.evaluateJavascript(jumpJs, null)
            }
        }

        while (!captured) {
            delay(5_000)
            if (captured) break
            val wv = webViewInstance ?: continue

            val clickPlayJs = """
                (function() {
                    var btns = document.querySelectorAll('button, [role="button"], .play-btn, .vjs-big-play-button');
                    for (var i = 0; i < btns.length; i++) {
                        var t = (btns[i].innerText || btns[i].getAttribute('aria-label') || '').toLowerCase();
                        if (t.includes('play') || btns[i].className.toString().toLowerCase().includes('play')) {
                            btns[i].click();
                        }
                    }
                })();
            """.trimIndent()
            wv.evaluateJavascript(clickPlayJs, null)

            delay(3_000)
            if (captured) break

            onStatusUpdate("Trying server ${serverIndex + 1}...")
            val switchServerJs = """
                (function() {
                    var candidates = Array.from(document.querySelectorAll('button, a, li, div[role="tab"]')).filter(function(el) {
                        var txt = (el.innerText || '').trim().toLowerCase();
                        return (txt.includes('server') || txt.includes('vidsrc') || txt.includes('embed') || txt.includes('player') || /^s\d+$/.test(txt)) && txt.length < 30;
                    });
                    if (candidates.length > 1) {
                        var target = candidates[$serverIndex % candidates.length];
                        target.click();
                        return target.innerText;
                    }
                    return '';
                })();
            """.trimIndent()
            wv.evaluateJavascript(switchServerJs, null)
            serverIndex++
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (showDebugBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1F2937))
                    .padding(horizontal = 24.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Pick a server tab below or wait for auto-capture • $lastUrlSeen",
                    color = Color(0xFF9CA3AF),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Reload",
                    color = Color(0xFF60A5FA),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .focusable()
                        .clickable {
                            captured = false
                            lastUrlSeen = "Reloading..."
                            webViewInstance?.reload()
                        }
                        .padding(4.dp)
                )
            }
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    webViewInstance = this
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    isFocusable = true
                    isFocusableInTouchMode = true
                    requestFocus()

                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        setSupportMultipleWindows(false)
                        javaScriptCanOpenWindowsAutomatically = false
                        mediaPlaybackRequiresUserGesture = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: android.os.Message?
                        ): Boolean = false
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val nextUrl = request?.url?.toString() ?: return false
                            val isAllowed = nextUrl.contains("cinejoy.pk") ||
                                nextUrl.contains("vidsrc") ||
                                nextUrl.contains("embed") ||
                                nextUrl.contains("player")
                            return !isAllowed
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val url = request?.url?.toString() ?: return null
                            val lower = url.lowercase()

                            val isAd = lower.contains("google-analytics") ||
                                lower.contains("doubleclick") ||
                                lower.contains("googlesyndication") ||
                                lower.contains("popads") ||
                                lower.contains("popcash") ||
                                lower.contains("adsterra") ||
                                lower.contains("propellerads") ||
                                lower.contains("exoclick") ||
                                lower.contains("yandex")

                            if (isAd) {
                                return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                            }

                            if (!lower.endsWith(".js") && !lower.endsWith(".css") &&
                                !lower.endsWith(".png") && !lower.endsWith(".jpg") &&
                                !lower.endsWith(".woff2")
                            ) {
                                post { lastUrlSeen = url }
                            }

                            val isStaticAsset = lower.endsWith(".js") ||
                                lower.endsWith(".css") ||
                                lower.endsWith(".png") ||
                                lower.endsWith(".jpg") ||
                                lower.endsWith(".webp") ||
                                lower.endsWith(".svg") ||
                                lower.endsWith(".vtt") ||
                                lower.endsWith(".srt") ||
                                lower.endsWith(".ts")

                            val isStream = !isStaticAsset && (
                                lower.contains(".m3u8") ||
                                lower.contains(".mp4") ||
                                lower.contains("m3u8") ||
                                lower.contains("/master.txt") ||
                                lower.contains("/playlist/") ||
                                lower.contains("/manifest/")
                            )

                            if (isStream && !captured) {
                                captured = true
                                val headers = request.requestHeaders ?: emptyMap()
                                val referer = headers["Referer"] ?: headers["referer"] ?: targetUrl
                                val origin = headers["Origin"] ?: headers["origin"] ?: ""
                                post {
                                    stopLoading()
                                    onStreamFound(url, referer, origin)
                                }
                            }

                            return null
                        }
                    }

                    loadUrl(targetUrl)
                }
            }
        )
    }
}

object WatchHistoryStore {
    private const val PREF_NAME = "webtv_watch_history"
    private const val KEY_LIST = "items_json"

    fun save(context: Context, progress: WatchProgress) {
        if (progress.durationMs > 0L) {
            val pct = (progress.positionMs * 100) / progress.durationMs
            if (pct >= 92L) {
                remove(context, progress.id)
                return
            }
        }
        if (progress.positionMs < 10_000L) return

        val current = getAll(context).filterNot { it.id == progress.id }.toMutableList()
        current.add(0, progress)
        writeAll(context, current.take(20))
    }

    fun remove(context: Context, id: String) {
        val updated = getAll(context).filterNot { it.id == id }
        writeAll(context, updated)
    }

    fun getForId(context: Context, id: String): WatchProgress? {
        return getAll(context).firstOrNull { it.id == id }
    }

    fun getAll(context: Context): List<WatchProgress> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LIST, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<WatchProgress>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    WatchProgress(
                        id = o.getString("id"),
                        title = o.getString("title"),
                        posterUrl = o.optString("posterUrl", ""),
                        mediaType = o.optString("mediaType", "movie"),
                        season = o.optInt("season", 1),
                        episode = o.optInt("episode", 1),
                        positionMs = o.optLong("positionMs", 0L),
                        durationMs = o.optLong("durationMs", 0L),
                        updatedAt = o.optLong("updatedAt", 0L)
                    )
                )
            }
            list.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeAll(context: Context, items: List<WatchProgress>) {
        val arr = JSONArray()
        items.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("title", p.title)
                    put("posterUrl", p.posterUrl)
                    put("mediaType", p.mediaType)
                    put("season", p.season)
                    put("episode", p.episode)
                    put("positionMs", p.positionMs)
                    put("durationMs", p.durationMs)
                    put("updatedAt", p.updatedAt)
                }
            )
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, arr.toString())
            .apply()
    }
}

private fun resolveTmdbIdFast(rawId: String, mediaType: String): String? {
    if (!rawId.startsWith("tt")) return rawId

    val cinemetaType = if (mediaType == "series") "series" else "movie"
    val cinemetaUrl = "https://v3-cinemeta.strem.io/meta/$cinemetaType/$rawId.json"
    val conn = (URL(cinemetaUrl).openConnection() as HttpURLConnection).apply {
        connectTimeout = 5000
        readTimeout = 5000
        setRequestProperty("User-Agent", "Mozilla/5.0")
    }
    try {
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        val meta = JSONObject(text).optJSONObject("meta")
        val moviedbId = meta?.optString("moviedb_id", "")?.trim().orEmpty()
        if (moviedbId.isNotEmpty() && moviedbId != "null") {
            return moviedbId
        }
    } catch (_: Exception) {
    } finally {
        conn.disconnect()
    }

    val tmdbProp = if (mediaType == "series") "wdt:P4983" else "wdt:P4947"
    val sparql = "SELECT ?tmdb WHERE { ?item wdt:P345 \"$rawId\" . ?item $tmdbProp ?tmdb . } LIMIT 1"
    val queryUrl = "https://query.wikidata.org/sparql?format=json&query=" + URLEncoder.encode(sparql, "UTF-8")

    val wikiConn = (URL(queryUrl).openConnection() as HttpURLConnection).apply {
        connectTimeout = 6000
        readTimeout = 6000
        setRequestProperty("Accept", "application/sparql-results+json")
        setRequestProperty("User-Agent", "WebTVLibrary/1.0")
    }

    return try {
        val text = wikiConn.inputStream.bufferedReader().use { it.readText() }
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
        wikiConn.disconnect()
    }
}

private fun fetchSeriesEpisodes(imdbId: String): List<EpisodeItem> {
    val endpoint = "https://v3-cinemeta.strem.io/meta/series/$imdbId.json"
    val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 8000
        setRequestProperty("User-Agent", "Mozilla/5.0")
    }
    return try {
        val text = connection.inputStream.bufferedReader().use { it.readText() }
        val videos = JSONObject(text).getJSONObject("meta").optJSONArray("videos") ?: return emptyList()
        val list = mutableListOf<EpisodeItem>()
        for (i in 0 until videos.length()) {
            val v = videos.getJSONObject(i)
            val season = v.optInt("season", 0)
            val episode = v.optInt("episode", 0)
            if (season > 0 && episode > 0) {
                list.add(
                    EpisodeItem(
                        season = season,
                        episode = episode,
                        title = v.optString("title", v.optString("name", "Episode $episode")),
                        thumbnail = v.optString("thumbnail", "")
                    )
                )
            }
        }
        list
    } catch (_: Exception) {
        emptyList()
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
