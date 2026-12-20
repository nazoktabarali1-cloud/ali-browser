package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

data class DomNodeSummary(
    val id: Int,
    val tag: String,
    val depth: Int,
    val attributes: String,
    val isClosing: Boolean
)

private object DomTreeParser {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val tagRegex = Regex("""<(/?)([a-zA-Z][a-zA-Z0-9-]*)([^>]*)>""")
    private val voidTags = setOf("meta", "link", "img", "br", "hr", "input", "source", "area", "base", "col", "embed", "param", "track", "wbr")

    suspend fun fetchAndParse(url: String): Result<List<DomNodeSummary>> = withContext(Dispatchers.IO) {
        if (!url.startsWith("http", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Only http/https URLs are supported"))
        }
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android) AliBrowser/1.2.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                val html = resp.body?.string().orEmpty().take(120_000)
                val nodes = mutableListOf<DomNodeSummary>()
                var depth = 0
                var counter = 0
                tagRegex.findAll(html).forEach { m ->
                    if (counter >= 500) return@forEach
                    val closing = m.groupValues[1] == "/"
                    val tag = m.groupValues[2].lowercase()
                    val attrs = m.groupValues[3].trim().take(140)
                    val selfClosing = attrs.endsWith("/") || tag in voidTags
                    if (closing) {
                        depth = (depth - 1).coerceAtLeast(0)
                    } else {
                        nodes.add(DomNodeSummary(counter++, tag, depth.coerceAtMost(10), attrs, false))
                        if (!selfClosing) depth++
                    }
                }
                Result.success(nodes)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

@Composable
fun HtmlDomViewerOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var targetUrl by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://example.com" }) }
    var tagFilter by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var nodes by remember { mutableStateOf<List<DomNodeSummary>>(emptyList()) }

    fun loadDom() {
        isLoading = true
        errorMsg = ""
        scope.launch {
            val res = DomTreeParser.fetchAndParse(targetUrl.trim())
            isLoading = false
            res.onSuccess { nodes = it }
                .onFailure {
                    nodes = emptyList()
                    errorMsg = it.message ?: "Parse failed"
                }
        }
    }

    LaunchedEffect(Unit) {
        if (targetUrl.startsWith("http", true)) loadDom()
    }

    val filtered = remember(nodes, tagFilter) {
        val q = tagFilter.trim().lowercase()
        if (q.isBlank()) nodes
        else nodes.filter { it.tag.contains(q) || it.attributes.lowercase().contains(q) }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.AccountTree, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "مرورگر درخت DOM (${filtered.size})" else "DOM Explorer (${filtered.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = targetUrl,
                        onValueChange = { targetUrl = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("URL") }
                    )
                }
                Button(onClick = { loadDom() }, enabled = !isLoading) {
                    Text(if (isPersian) "تحلیل" else "Parse")
                }
            }

            OutlinedTextField(
                value = tagFilter,
                onValueChange = { tagFilter = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(if (isPersian) "فیلتر تگ یا صفت (مثلاً img, href, div)..." else "Filter tag or attribute...") },
                leadingIcon = { Icon(Icons.Default.FilterList, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(20.dp)
            )

            when {
                isLoading -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                errorMsg.isNotBlank() -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(errorMsg, color = Color(0xFFFF5252)) }
                else -> LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(filtered, key = { it.id }) { node ->
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = (8 + node.depth * 10).dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "<${node.tag}${if (node.attributes.isNotBlank()) " ${node.attributes}" else ""}>",
                                        modifier = Modifier.weight(1f),
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (node.tag in listOf("script", "style", "meta")) Color(0xFFFFB300) else MaterialTheme.colorScheme.primary,
                                        maxLines = 2
                                    )
                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("dom", "<${node.tag} ${node.attributes}>"))
                                            Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) { Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(14.dp)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
