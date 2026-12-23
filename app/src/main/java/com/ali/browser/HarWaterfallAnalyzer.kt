package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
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
import java.util.concurrent.TimeUnit

data class HarRequestEntry(
    val id: String,
    val method: String,
    val url: String,
    val status: Int,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val startOffsetMs: Long,
    val responseHeaders: Map<String, String>
)

object HarCaptureEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun probePageResources(rawUrl: String): Result<List<HarRequestEntry>> = withContext(Dispatchers.IO) {
        val target = if (rawUrl.startsWith("http", true)) rawUrl.trim() else "https://${rawUrl.trim()}"
        try {
            val baseT0 = System.currentTimeMillis()
            val req = Request.Builder().url(target).header("User-Agent", "AliBrowser-HAR/1.0").build()
            val entries = mutableListOf<HarRequestEntry>()

            val html: String
            client.newCall(req).execute().use { resp ->
                val bodyBytes = resp.body?.bytes() ?: ByteArray(0)
                html = String(bodyBytes, Charsets.UTF_8)
                val headers = resp.headers.names().associateWith { resp.header(it).orEmpty() }
                entries.add(
                    HarRequestEntry(
                        id = "doc_0",
                        method = "GET",
                        url = target,
                        status = resp.code,
                        mimeType = resp.header("Content-Type").orEmpty().substringBefore(';'),
                        sizeBytes = bodyBytes.size.toLong(),
                        durationMs = (System.currentTimeMillis() - baseT0).coerceAtLeast(1L),
                        startOffsetMs = 0L,
                        responseHeaders = headers
                    )
                )
            }

            val assetRegex = Regex("""(?i)(?:src|href)=["']((?:https?://)[^"'#\s]+?\.(?:js|css|png|jpg|jpeg|webp|svg|woff2)(?:\?[^"']*)?)["']""")
            val assetUrls = assetRegex.findAll(html).map { it.groupValues[1] }.distinct().take(18).toList()

            assetUrls.forEachIndexed { idx, assetUrl ->
                val aStart = System.currentTimeMillis()
                try {
                    val aReq = Request.Builder().url(assetUrl).head().build()
                    client.newCall(aReq).execute().use { r ->
                        val len = r.header("Content-Length")?.toLongOrNull() ?: 0L
                        entries.add(
                            HarRequestEntry(
                                id = "res_${idx + 1}",
                                method = "HEAD",
                                url = assetUrl,
                                status = r.code,
                                mimeType = r.header("Content-Type").orEmpty().substringBefore(';'),
                                sizeBytes = len,
                                durationMs = (System.currentTimeMillis() - aStart).coerceAtLeast(1L),
                                startOffsetMs = (aStart - baseT0).coerceAtLeast(0L),
                                responseHeaders = r.headers.names().associateWith { r.header(it).orEmpty() }
                            )
                        )
                    }
                } catch (_: Exception) {
                }
            }
            Result.success(entries)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportHarJson(entries: List<HarRequestEntry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            val headersArr = JSONArray()
            e.responseHeaders.forEach { (k, v) ->
                headersArr.put(JSONObject().put("name", k).put("value", v))
            }
            arr.put(
                JSONObject()
                    .put("time", e.durationMs)
                    .put("request", JSONObject().put("method", e.method).put("url", e.url))
                    .put(
                        "response",
                        JSONObject()
                            .put("status", e.status)
                            .put("headers", headersArr)
                            .put("content", JSONObject().put("size", e.sizeBytes).put("mimeType", e.mimeType))
                    )
            )
        }
        return JSONObject()
            .put("log", JSONObject().put("version", "1.2").put("creator", JSONObject().put("name", "Ali Browser")).put("entries", arr))
            .toString(2)
    }
}

@Composable
fun HarWaterfallOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var urlInput by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://github.com" }) }
    var filterQuery by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<HarRequestEntry>>(emptyList()) }
    var errorMsg by remember { mutableStateOf("") }

    val filtered = remember(entries, filterQuery) {
        if (filterQuery.isBlank()) entries
        else entries.filter {
            it.url.contains(filterQuery, true) ||
                it.mimeType.contains(filterQuery, true) ||
                it.status.toString().contains(filterQuery)
        }
    }
    val totalWindowMs = remember(entries) {
        entries.maxOfOrNull { it.startOffsetMs + it.durationMs }?.coerceAtLeast(1L) ?: 1L
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Timeline, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "تحلیل‌گر شبکه و HAR Waterfall" else "HAR Waterfall Analyzer",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, null) }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("URL") }
                    )
                }
                Button(
                    enabled = !loading,
                    onClick = {
                        loading = true
                        errorMsg = ""
                        scope.launch {
                            HarCaptureEngine.probePageResources(urlInput)
                                .onSuccess { entries = it }
                                .onFailure { errorMsg = it.message ?: "Capture failed" }
                            loading = false
                        }
                    }
                ) { Text(if (isPersian) "اسکن" else "Capture") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text(if (isPersian) "فیلتر (js, css, 200, 404...)" else "Filter (js, css, 200, 404...)") }
                )
                OutlinedButton(
                    enabled = entries.isNotEmpty(),
                    onClick = {
                        val json = HarCaptureEngine.exportHarJson(entries)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("har", json))
                        Toast.makeText(context, if (isPersian) "خروجی HAR کپی شد" else "HAR JSON copied", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("HAR") }
            }

            if (errorMsg.isNotBlank()) Text(errorMsg, color = Color(0xFFFF5252), fontSize = 12.sp)
            if (entries.isNotEmpty()) {
                val totalBytes = entries.sumOf { it.sizeBytes }
                Text(
                    text = "${filtered.size}/${entries.size} requests • ${totalBytes / 1024} KB • ${totalWindowMs} ms",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.id }) { e ->
                    val statusColor = when (e.status) {
                        in 200..299 -> Color(0xFF00E676)
                        in 300..399 -> Color(0xFFFFB300)
                        else -> Color(0xFFFF5252)
                    }
                    val startFrac = (e.startOffsetMs.toFloat() / totalWindowMs.toFloat()).coerceIn(0f, 0.96f)
                    val widthFrac = (e.durationMs.toFloat() / totalWindowMs.toFloat()).coerceIn(0.04f, 1f - startFrac)

                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${e.method} ${e.status}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = statusColor)
                                    Text("${e.durationMs} ms • ${e.sizeBytes / 1024} KB", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }
                                Text(e.url, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(widthFrac)
                                            .offset(x = (startFrac * 240).dp)
                                            .background(statusColor)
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
