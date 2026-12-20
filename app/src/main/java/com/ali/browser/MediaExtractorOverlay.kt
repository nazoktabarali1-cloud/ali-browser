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
import java.util.concurrent.TimeUnit

data class ExtractedMediaItem(
    val url: String,
    val type: String,
    val label: String
)

private object MediaSnifferClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val mediaRegex = Regex(
        """https?://[^\s"'<>\\]+?\.(?:mp4|webm|mkv|m3u8|mp3|m4a|wav|ogg)(?:\?[^\s"'<>\\]*)?""",
        RegexOption.IGNORE_CASE
    )

    suspend fun scanPage(url: String): Result<List<ExtractedMediaItem>> = withContext(Dispatchers.IO) {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            return@withContext Result.failure(IllegalArgumentException("Only http/https pages are supported"))
        }
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android) AliBrowser/1.2.0")
                .build()
            client.newCall(req).execute().use { resp ->
                val html = resp.body?.string().orEmpty()
                val found = mediaRegex.findAll(html)
                    .map { it.value.replace("\\/", "/") }
                    .distinct()
                    .take(60)
                    .map { mediaUrl ->
                        val ext = mediaUrl.substringBefore("?").substringAfterLast('.').uppercase()
                        val fileName = mediaUrl.substringBefore("?").substringAfterLast('/').ifBlank { ext }
                        ExtractedMediaItem(mediaUrl, ext, fileName)
                    }
                    .toList()
                Result.success(found)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

@Composable
fun MediaExtractorOverlay(
    currentUrl: String,
    downloadEngine: DownloadEngine,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var targetUrl by remember(currentUrl) { mutableStateOf(currentUrl) }
    var items by remember { mutableStateOf<List<ExtractedMediaItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }

    fun scan() {
        if (targetUrl.isBlank()) return
        isLoading = true
        errorMsg = ""
        scope.launch {
            val res = MediaSnifferClient.scanPage(targetUrl.trim())
            isLoading = false
            res.onSuccess { items = it }
                .onFailure {
                    items = emptyList()
                    errorMsg = it.message ?: "Scan failed"
                }
        }
    }

    LaunchedEffect(Unit) {
        if (targetUrl.startsWith("http", ignoreCase = true)) scan()
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "استخراج ویدیو و صوت (${items.size})" else "Media Extractor (${items.size})",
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
                        label = { Text("Page URL") }
                    )
                }
                Button(onClick = { scan() }, enabled = !isLoading) {
                    Text(if (isPersian) "اسکن" else "Scan")
                }
            }

            when {
                isLoading -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                errorMsg.isNotBlank() -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(errorMsg, color = Color(0xFFFF5252), fontSize = 13.sp)
                }
                items.isEmpty() -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (isPersian) "لینک مستقیم MP4 / M3U8 / MP3 در سورس این صفحه پیدا نشد."
                        else "No direct MP4 / M3U8 / MP3 links found in page source.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
                else -> LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items, key = { it.url }) { m ->
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.label, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(m.type, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("media_url", m.url))
                                    Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
                                }) { Icon(Icons.Default.ContentCopy, null) }
                                IconButton(onClick = {
                                    if (downloadEngine.enqueue(m.url, suggestedName = m.label)) {
                                        Toast.makeText(
                                            context,
                                            if (isPersian) "به صف دانلود اضافه شد" else "Added to downloads",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }) { Icon(Icons.Default.Download, null, tint = MaterialTheme.colorScheme.primary) }
                            }
                        }
                    }
                }
            }
        }
    }
}
