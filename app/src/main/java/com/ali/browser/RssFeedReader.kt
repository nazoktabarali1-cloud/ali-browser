package com.ali.browser

import android.content.Context
import android.util.Xml
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.concurrent.TimeUnit

data class RssFeedSource(
    val id: String,
    val name: String,
    val url: String
)

data class RssArticleItem(
    val title: String,
    val link: String,
    val summary: String,
    val pubDate: String,
    val sourceName: String
)

class RssFeedStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_rss_feeds", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val defaultSources = listOf(
        RssFeedSource("def_1", "TechCrunch", "https://techcrunch.com/feed/"),
        RssFeedSource("def_2", "Hacker News", "https://hnrss.org/frontpage"),
        RssFeedSource("def_3", "Android Dev", "https://android-developers.googleblog.com/atom.xml")
    )

    fun getSources(): List<RssFeedSource> {
        val raw = prefs.getString("sources_json", null) ?: return defaultSources
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url")
                if (url.isBlank()) return@mapNotNull null
                RssFeedSource(
                    id = o.optString("id"),
                    name = o.optString("name").ifBlank { url },
                    url = url
                )
            }
        } catch (_: Exception) {
            defaultSources
        }
    }

    private fun saveSources(items: List<RssFeedSource>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().apply {
                    put("id", it.id)
                    put("name", it.name)
                    put("url", it.url)
                }
            )
        }
        prefs.edit().putString("sources_json", arr.toString()).apply()
    }

    fun addSource(name: String, url: String) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http", ignoreCase = true)) return
        val current = getSources()
        if (current.any { it.url.equals(cleanUrl, ignoreCase = true) }) return
        val item = RssFeedSource(
            id = "rss_${System.currentTimeMillis()}",
            name = name.trim().ifBlank { cleanUrl.substringAfter("://").substringBefore("/") },
            url = cleanUrl
        )
        saveSources(listOf(item) + current)
    }

    fun deleteSource(id: String) {
        saveSources(getSources().filterNot { it.id == id })
    }

    suspend fun fetchArticles(source: RssFeedSource): Result<List<RssArticleItem>> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(source.url)
                .header("User-Agent", "Mozilla/5.0 (Android) AliBrowser/1.2.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                }
                val xml = resp.body?.string().orEmpty()
                if (xml.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Empty feed"))
                }
                Result.success(parseFeedXml(xml, source.name))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseFeedXml(xml: String, sourceName: String): List<RssArticleItem> {
        val list = mutableListOf<RssArticleItem>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))

        var insideItem = false
        var title = ""
        var link = ""
        var summary = ""
        var pubDate = ""
        var currentTag = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && list.size < 40) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.lowercase()
                    currentTag = name
                    if (name == "item" || name == "entry") {
                        insideItem = true
                        title = ""
                        link = ""
                        summary = ""
                        pubDate = ""
                    } else if (insideItem && name == "link") {
                        val href = parser.getAttributeValue(null, "href")
                        if (!href.isNullOrBlank()) link = href
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideItem) {
                        val txt = parser.text.orEmpty().trim()
                        if (txt.isNotEmpty()) {
                            when (currentTag) {
                                "title" -> if (title.isBlank()) title = txt
                                "link" -> if (link.isBlank()) link = txt
                                "description", "summary", "content" -> if (summary.isBlank()) {
                                    summary = txt.replace(Regex("<[^>]+>"), " ")
                                        .replace(Regex("\\s+"), " ")
                                        .trim()
                                        .take(180)
                                }
                                "pubdate", "updated", "published" -> if (pubDate.isBlank()) pubDate = txt.take(25)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name.lowercase()
                    if (name == "item" || name == "entry") {
                        insideItem = false
                        if (title.isNotBlank() && link.isNotBlank()) {
                            list.add(
                                RssArticleItem(
                                    title = title,
                                    link = link,
                                    summary = summary,
                                    pubDate = pubDate,
                                    sourceName = sourceName
                                )
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return list
    }
}

@Composable
fun RssFeedReaderOverlay(
    store: RssFeedStore,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }
    val sources = remember(tick) { store.getSources() }
    var selectedSourceId by remember { mutableStateOf(sources.firstOrNull()?.id.orEmpty()) }
    var articles by remember { mutableStateOf<List<RssArticleItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val selectedSource = sources.firstOrNull { it.id == selectedSourceId } ?: sources.firstOrNull()

    fun loadSelected() {
        val src = selectedSource ?: return
        isLoading = true
        errorMsg = ""
        scope.launch {
            val res = store.fetchArticles(src)
            isLoading = false
            res.onSuccess { articles = it }
                .onFailure {
                    articles = emptyList()
                    errorMsg = it.message ?: "Failed to load feed"
                }
        }
    }

    LaunchedEffect(selectedSource?.id) { loadSelected() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.RssFeed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "فیدخوان RSS" else "RSS Reader",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add feed")
                    }
                    IconButton(onClick = { loadSelected() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sources.forEach { src ->
                    FilterChip(
                        selected = src.id == selectedSource?.id,
                        onClick = { selectedSourceId = src.id },
                        label = { Text(src.name) },
                        trailingIcon = if (sources.size > 1) {
                            {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remove",
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable {
                                            store.deleteSource(src.id)
                                            tick++
                                        }
                                )
                            }
                        } else null
                    )
                }
            }

            when {
                isLoading -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                errorMsg.isNotBlank() -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(errorMsg, color = Color(0xFFFF5252), fontSize = 13.sp)
                }
                articles.isEmpty() -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(if (isPersian) "مطلبی یافت نشد." else "No articles found.")
                }
                else -> LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(articles, key = { it.link }) { item ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenUrl(item.link)
                                    onClose()
                                },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(item.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (item.summary.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = item.summary,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (item.pubDate.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(item.pubDate, fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("https://") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (isPersian) "افزودن فید RSS / Atom" else "Add RSS / Atom Feed") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(if (isPersian) "نام" else "Name") }, singleLine = true)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Feed URL") }, singleLine = true)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (url.startsWith("http", ignoreCase = true)) {
                        store.addSource(name, url)
                        tick++
                        showAddDialog = false
                    }
                }) { Text(if (isPersian) "افزودن" else "Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }
}
