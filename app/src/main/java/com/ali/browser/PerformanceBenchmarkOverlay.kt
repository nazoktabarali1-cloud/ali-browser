package com.ali.browser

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
import kotlin.math.max

data class BenchmarkRunResult(
    val runIndex: Int,
    val statusCode: Int,
    val ttfbMs: Long,
    val totalMs: Long,
    val sizeBytes: Long,
    val throughputKbPerSec: Long
)

private object PerfProfilerClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun runOnce(runIndex: Int, url: String): Result<BenchmarkRunResult> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(url)
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "Mozilla/5.0 (Android) AliBrowser-Bench/1.2.0")
                .build()
            val start = System.currentTimeMillis()
            client.newCall(req).execute().use { resp ->
                val ttfb = System.currentTimeMillis() - start
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                val total = System.currentTimeMillis() - start
                val throughput = (bytes.size.toLong() * 1000L) / max(1L, total) / 1024L
                Result.success(
                    BenchmarkRunResult(
                        runIndex = runIndex,
                        statusCode = resp.code,
                        ttfbMs = ttfb,
                        totalMs = total,
                        sizeBytes = bytes.size.toLong(),
                        throughputKbPerSec = throughput
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

@Composable
fun PerformanceBenchmarkOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var targetUrl by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://www.google.com" }) }
    var runsCount by remember { mutableStateOf(3) }
    var isRunning by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<BenchmarkRunResult>>(emptyList()) }

    fun executeBenchmark() {
        val url = targetUrl.trim()
        if (!url.startsWith("http", ignoreCase = true)) {
            errorMsg = "URL must start with http/https"
            return
        }
        isRunning = true
        errorMsg = ""
        results = emptyList()
        scope.launch {
            val acc = mutableListOf<BenchmarkRunResult>()
            for (i in 1..runsCount) {
                val res = PerfProfilerClient.runOnce(i, url)
                res.onSuccess {
                    acc.add(it)
                    results = acc.toList()
                }.onFailure {
                    errorMsg = it.message ?: "Run #$i failed"
                }
            }
            isRunning = false
        }
    }

    val avgTtfb = if (results.isNotEmpty()) results.map { it.ttfbMs }.average().toLong() else 0L
    val avgTotal = if (results.isNotEmpty()) results.map { it.totalMs }.average().toLong() else 0L
    val avgSpeed = if (results.isNotEmpty()) results.map { it.throughputKbPerSec }.average().toLong() else 0L
    val maxTotal = results.maxOfOrNull { it.totalMs }?.coerceAtLeast(1L) ?: 1L

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Analytics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "بنچمارک و پروفایلر عملکرد" else "Performance Profiler",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = targetUrl,
                                onValueChange = { targetUrl = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Target URL") },
                                singleLine = true,
                                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (isPersian) "تعداد اجرا:" else "Runs:", fontSize = 12.sp)
                            listOf(1, 3, 5).forEach { n ->
                                FilterChip(selected = runsCount == n, onClick = { runsCount = n }, label = { Text("$n") })
                            }
                        }
                        Button(onClick = { executeBenchmark() }, enabled = !isRunning, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isRunning) (if (isPersian) "در حال اندازه‌گیری..." else "Profiling...") else (if (isPersian) "شروع بنچمارک" else "Start Benchmark"))
                        }
                    }
                }
            }

            if (errorMsg.isNotBlank()) {
                item { Text(errorMsg, color = Color(0xFFFF5252), fontSize = 12.sp) }
            }

            if (results.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isPersian) "میانگین (${results.size} اجرا)" else "Average (${results.size} runs)",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text("TTFB: ${avgTtfb}ms • Total: ${avgTotal}ms • Throughput: ${avgSpeed} KB/s", fontSize = 13.sp)
                        }
                    }
                }
            }

            items(results, key = { it.runIndex }) { r ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Run #${r.runIndex} (HTTP ${r.statusCode})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${r.totalMs} ms", fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Text("TTFB: ${r.ttfbMs}ms • Size: ${formatBytes(r.sizeBytes)} • ${r.throughputKbPerSec} KB/s", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LinearProgressIndicator(
                            progress = { (r.totalMs.toFloat() / maxTotal.toFloat()).coerceIn(0.05f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(5.dp)
                        )
                    }
                }
            }
        }
    }
}
