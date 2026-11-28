package com.example.webtvlibrary

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.*
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                WebTvApp()
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun WebTvApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("webtv_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    var siteUrl by remember { mutableStateOf(prefs.getString("saved_url", "") ?: "") }
    var searchTemplate by remember { mutableStateOf(prefs.getString("search_template", "") ?: "") }
    var searchQuery by remember { mutableStateOf("") }
    var videos by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Enter a video website URL above to load its library.") }
    var activeStream by remember { mutableStateOf<ResolvedStream?>(null) }

    fun loadWebsite(urlInput: String) {
        if (urlInput.isBlank()) return
        scope.launch {
            isLoading = true
            statusText = "Connecting & detecting site search engine..."
            try {
                val normalized = WebScraper.normalizeUrl(urlInput)
                siteUrl = normalized
                val detectedSearch = WebScraper.detectSearchTemplate(normalized)
                searchTemplate = detectedSearch

                prefs.edit()
                    .putString("saved_url", normalized)
                    .putString("search_template", detectedSearch)
                    .apply()

                val items = WebScraper.fetchVideoGrid(normalized)
                videos = items
                statusText = if (items.isEmpty()) {
                    "No videos detected on landing page. Try searching above."
                } else {
                    "Loaded ${items.size} videos • Search ready"
                }
            } catch (e: Exception) {
                statusText = "Error loading site: ${e.localizedMessage}"
            } finally {
                isLoading = false
            }
        }
    }

    fun runWebsiteSearch(query: String) {
        if (query.isBlank() || searchTemplate.isBlank()) return
        scope.launch {
            isLoading = true
            statusText = "Searching website for \"$query\"..."
            try {
                val items = WebScraper.searchSite(searchTemplate, query)
                videos = items
                statusText = "Found ${items.size} results for \"$query\""
            } catch (e: Exception) {
                statusText = "Search failed: ${e.localizedMessage}"
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (siteUrl.isNotBlank()) loadWebsite(siteUrl)
    }

    // Fullscreen player view when a video stream is resolved
    activeStream?.let { stream ->
        VideoPlayerScreen(stream = stream, onBack = { activeStream = null })
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F1115))
            .padding(horizontal = 36.dp, vertical = 24.dp)
    ) {
        // Top Control Bar: Website URL Input + Live Website Search Input
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = siteUrl,
                onValueChange = { siteUrl = it },
                label = { Text("Website URL") },
                singleLine = true,
                modifier = Modifier.weight(1.2f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.LightGray
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { loadWebsite(siteUrl) })
            )

            Button(onClick = { loadWebsite(siteUrl) }) {
                Text("Load Site")
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Search Website Videos") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.LightGray
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runWebsiteSearch(searchQuery) })
            )

            Button(onClick = { runWebsiteSearch(searchQuery) }) {
                Text("Search")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = statusText, color = Color(0xFF9CA3AF))
            if (isLoading) {
                Spacer(modifier = Modifier.width(12.dp))
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // TV Video Library Grid (D-Pad Focusable Cards)
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(videos) { video ->
                Card(
                    onClick = {
                        scope.launch {
                            isLoading = true
                            statusText = "Extracting video stream for ${video.title}..."
                            val stream = WebScraper.resolvePlayableStream(video.pageUrl)
                            isLoading = false
                            if (stream != null) {
                                activeStream = stream
                            } else {
                                Toast.makeText(
                                    context,
                                    "Could not find a direct video stream on this page.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        AsyncImage(
                            model = video.thumbnailUrl,
                            contentDescription = video.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .background(Color(0xFF1E222B))
                        )
                        Text(
                            text = video.title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}
