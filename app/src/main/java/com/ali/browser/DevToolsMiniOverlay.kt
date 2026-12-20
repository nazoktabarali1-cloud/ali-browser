package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class PageInspectionResult(
    val statusCode: Int,
    val statusMessage: String,
    val loadTimeMs: Long,
    val contentLengthBytes: Long,
    val headers: List<Pair<String, String>>,
    val htmlSource: String,
    val linksCount: Int,
    val imagesCount: Int,
    val scriptsCount: Int,
    val metaTags: List<String>,
    val extractedLinks: List<String>
)

object PageInspectorClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun inspect(url: String): Result<PageInspectionResult> = withContext(Dispatchers.IO) {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            return@withContext Result.failure(IllegalArgumentException("Only http/https URLs can be inspected"))
        }
        try {
            val start = System.currentTimeMillis()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android) AliBrowser/1.2.0")
                .build()
            client.newCall(req).execute().use { resp ->
                val html = resp.body?.string().orEmpty()
                val elapsed = System.currentTimeMillis() - start
                val headerList = resp.headers.toMultimap().flatMap { (k, vals) ->
                    vals.map { v -> k to v }
                }

                val linkRegex = Regex("""href=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
                val imgRegex = Regex("""<img\b""", RegexOption.IGNORE_CASE)
                val scriptRegex = Regex("""<script\b""", RegexOption.IGNORE_CASE)
                val metaRegex = Regex("""<meta\s+[^>]+>""", RegexOption.IGNORE_CASE)

                val links = linkRegex.findAll(html).map { it.groupValues[1] }.distinct().take(120).toList()
                val imgCount = imgRegex.findAll(html).count()
                val scriptCount = scriptRegex.findAll(html).count()
                val metas = metaRegex.findAll(html).map { it.value.take(180) }.take(20).toList()

                Result.success(
                    PageInspectionResult(
                        statusCode = resp.code,
                        statusMessage = resp.message,
                        loadTimeMs = elapsed,
                        contentLengthBytes = html.toByteArray(Charsets.UTF_8).size.toLong(),
                        headers = headerList,
                        htmlSource = html.take(60_000),
                        linksCount = links.size,
                        imagesCount = imgCount,
                        scriptsCount = scriptCount,
                        metaTags = metas,
                        extractedLinks = links
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

@Composable
fun DevToolsMiniOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(0) } // 0=Overview, 1=Headers, 2=Source, 3=Links
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<PageInspectionResult?>(null) }
    var sourceFilter by remember { mutableStateOf("") }

    fun runInspect() {
        if (currentUrl.isBlank()) return
        isLoading = true
        errorMsg = ""
        scope.launch {
            val res = PageInspectorClient.inspect(currentUrl)
            isLoading = false
            res.onSuccess { result = it }
                .onFailure { errorMsg = it.message ?: "Inspection failed" }
        }
    }

    LaunchedEffect(currentUrl) { runInspect() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.DeveloperMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "DevTools مینی و بازرس" else "Mini DevTools",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    IconButton(onClick = { runInspect() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    0 to (if (isPersian) "نمای کلی" else "Overview"),
                    1 to (if (isPersian) "هدرها" else "Headers"),
                    2 to (if (isPersian) "سورس HTML" else "Source"),
                    3 to (if (isPersian) "لینک‌ها" else "Links")
                ).forEach { (idx, label) ->
                    FilterChip(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        label = { Text(label) }
                    )
                }
            }

            if (isLoading) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (errorMsg.isNotBlank()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(errorMsg, color = Color(0xFFFF5252), fontSize = 13.sp)
                }
            } else {
                val data = result
                if (data == null) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(if (isPersian) "آدرس http/https معتبری باز نیست." else "Open an http/https page to inspect.")
                    }
                } else {
                    when (selectedTab) {
                        0 -> LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "HTTP ${data.statusCode} ${data.statusMessage}",
                                            fontWeight = FontWeight.Bold,
                                            color = if (data.statusCode in 200..299) Color(0xFF00E676) else Color(0xFFFFB300)
                                        )
                                        Text("Latency: ${data.loadTimeMs} ms", fontSize = 13.sp)
                                        Text("Payload: ${formatBytes(data.contentLengthBytes)}", fontSize = 13.sp)
                                        Text("Links: ${data.linksCount} • Images: ${data.imagesCount} • Scripts: ${data.scriptsCount}", fontSize = 13.sp)
                                    }
                                }
                            }
                            if (data.metaTags.isNotEmpty()) {
                                item {
                                    Text(
                                        text = if (isPersian) "تگ‌های Meta (${data.metaTags.size})" else "Meta Tags (${data.metaTags.size})",
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                items(data.metaTags) { tag ->
                                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                            Text(
                                                text = tag,
                                                modifier = Modifier.padding(10.dp),
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        1 -> LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(data.headers) { (k, v) ->
                                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(k, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                            Text(v, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                        }
                                    }
                                }
                            }
                        }

                        2 -> Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = sourceFilter,
                                    onValueChange = { sourceFilter = it },
                                    modifier = Modifier.weight(1f),
                                    placeholder = { Text(if (isPersian) "فیلتر در سورس..." else "Filter source lines...") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(20.dp)
                                )
                                IconButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("html", data.htmlSource))
                                    Toast.makeText(context, if (isPersian) "سورس کپی شد" else "Source copied", Toast.LENGTH_SHORT).show()
                                }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy Source")
                                }
                            }
                            val filteredLines = remember(data.htmlSource, sourceFilter) {
                                val lines = data.htmlSource.lines()
                                if (sourceFilter.isBlank()) lines.take(400)
                                else lines.filter { it.contains(sourceFilter, ignoreCase = true) }.take(400)
                            }
                            LazyColumn(modifier = Modifier.weight(1f)) {
                                items(filteredLines) { line ->
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(
                                            text = line,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        3 -> LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(data.extractedLinks) { link ->
                                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                            Text(
                                                text = link,
                                                modifier = Modifier.weight(1f),
                                                fontSize = 11.sp,
                                                maxLines = 2,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        IconButton(onClick = {
                                            onOpenUrl(link)
                                            onClose()
                                        }) {
                                            Icon(Icons.Default.OpenInNew, contentDescription = "Open", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
