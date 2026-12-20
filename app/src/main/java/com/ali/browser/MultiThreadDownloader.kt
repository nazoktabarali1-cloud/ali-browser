package com.ali.browser

import android.content.Context
import android.os.Environment
import android.webkit.URLUtil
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlin.math.max

data class SegmentProgress(
    val index: Int,
    val startByte: Long,
    val endByte: Long,
    val downloaded: Long,
    val done: Boolean = false
)

data class TurboDownloadState(
    val id: String,
    val url: String,
    val fileName: String,
    val filePath: String,
    val totalBytes: Long,
    val supportsRanges: Boolean,
    val segments: List<SegmentProgress>,
    val speedBytesPerSec: Long,
    val isRunning: Boolean,
    val isCompleted: Boolean,
    val error: String = ""
)

class MultiThreadDownloaderEngine(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val jobs = mutableMapOf<String, Job>()
    val tasks = mutableStateListOf<TurboDownloadState>()

    private fun outputDir(): File {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun startTurboDownload(url: String, threads: Int = 4, customName: String = "") {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) return
        val threadCount = threads.coerceIn(1, 8)
        val id = "td_${System.currentTimeMillis()}"
        val fileName = customName.trim().ifBlank { URLUtil.guessFileName(cleanUrl, null, null) }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val file = File(outputDir(), fileName)

        val initial = TurboDownloadState(
            id = id,
            url = cleanUrl,
            fileName = fileName,
            filePath = file.absolutePath,
            totalBytes = 0L,
            supportsRanges = false,
            segments = emptyList(),
            speedBytesPerSec = 0L,
            isRunning = true,
            isCompleted = false
        )
        tasks.add(0, initial)

        jobs[id] = scope.launch {
            try {
                val (totalBytes, supportsRanges) = probeServer(cleanUrl)
                val effectiveThreads = if (supportsRanges && totalBytes > 256 * 1024L) threadCount else 1

                val segments = if (totalBytes > 0L && effectiveThreads > 1) {
                    val chunkSize = totalBytes / effectiveThreads
                    (0 until effectiveThreads).map { i ->
                        val start = i * chunkSize
                        val end = if (i == effectiveThreads - 1) totalBytes - 1L else (start + chunkSize - 1L)
                        SegmentProgress(i, start, end, 0L)
                    }
                } else {
                    listOf(SegmentProgress(0, 0L, max(0L, totalBytes - 1L), 0L))
                }

                updateTask(id) {
                    it.copy(totalBytes = totalBytes, supportsRanges = supportsRanges, segments = segments)
                }

                if (totalBytes > 0L) {
                    RandomAccessFile(file, "rw").use { it.setLength(totalBytes) }
                }

                val progressArray = LongArray(segments.size)
                val doneArray = BooleanArray(segments.size)

                val monitorJob = launch {
                    var lastSum = 0L
                    var lastTime = System.currentTimeMillis()
                    while (isActive) {
                        delay(400L)
                        val now = System.currentTimeMillis()
                        val sum = progressArray.sum()
                        val dt = max(1L, now - lastTime)
                        val speed = ((sum - lastSum) * 1000L) / dt
                        lastSum = sum
                        lastTime = now
                        updateTask(id) { t ->
                            t.copy(
                                speedBytesPerSec = max(0L, speed),
                                segments = t.segments.mapIndexed { idx, s ->
                                    s.copy(downloaded = progressArray[idx], done = doneArray[idx])
                                }
                            )
                        }
                    }
                }

                coroutineScope {
                    segments.forEachIndexed { idx, seg ->
                        launch(Dispatchers.IO) {
                            val reqBuilder = Request.Builder().url(cleanUrl)
                            if (supportsRanges && totalBytes > 0L && segments.size > 1) {
                                reqBuilder.header("Range", "bytes=${seg.startByte}-${seg.endByte}")
                            }
                            client.newCall(reqBuilder.build()).execute().use { resp ->
                                if (!resp.isSuccessful && resp.code != 206) {
                                    throw IllegalStateException("HTTP ${resp.code}")
                                }
                                val body = resp.body ?: throw IllegalStateException("Empty body")
                                RandomAccessFile(file, "rw").use { raf ->
                                    raf.seek(seg.startByte)
                                    val buffer = ByteArray(32 * 1024)
                                    val input = body.byteStream()
                                    var written = 0L
                                    while (isActive) {
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        raf.write(buffer, 0, read)
                                        written += read
                                        progressArray[idx] = written
                                    }
                                }
                                doneArray[idx] = true
                            }
                        }
                    }
                }

                monitorJob.cancel()
                updateTask(id) { t ->
                    t.copy(
                        totalBytes = max(t.totalBytes, file.length()),
                        speedBytesPerSec = 0L,
                        isRunning = false,
                        isCompleted = true,
                        segments = t.segments.mapIndexed { idx, s ->
                            s.copy(downloaded = progressArray[idx], done = true)
                        }
                    )
                }
            } catch (_: CancellationException) {
                updateTask(id) { it.copy(isRunning = false, speedBytesPerSec = 0L, error = "Canceled") }
            } catch (e: Exception) {
                updateTask(id) { it.copy(isRunning = false, speedBytesPerSec = 0L, error = e.message ?: "Error") }
            }
        }
    }

    private fun probeServer(url: String): Pair<Long, Boolean> {
        return try {
            val headReq = Request.Builder().url(url).head().build()
            client.newCall(headReq).execute().use { resp ->
                val len = resp.header("Content-Length")?.toLongOrNull() ?: 0L
                val acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                len to acceptRanges
            }
        } catch (_: Exception) {
            0L to false
        }
    }

    fun cancel(id: String) {
        jobs[id]?.cancel()
        jobs.remove(id)
    }

    fun remove(id: String) {
        cancel(id)
        tasks.removeAll { it.id == id }
    }

    private fun updateTask(id: String, transform: (TurboDownloadState) -> TurboDownloadState) {
        val idx = tasks.indexOfFirst { it.id == id }
        if (idx >= 0) tasks[idx] = transform(tasks[idx])
    }

    fun release() {
        scope.cancel()
    }
}

@Composable
fun MultiThreadDownloaderOverlay(
    isPersian: Boolean,
    initialUrl: String = "",
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val engine = remember { MultiThreadDownloaderEngine(context) }
    var urlInput by remember(initialUrl) { mutableStateOf(initialUrl) }
    var threadCount by remember { mutableStateOf(4) }

    DisposableEffect(Unit) {
        onDispose { engine.release() }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "دانلودر چندرشته‌ای (Turbo)" else "Turbo Multi-Thread Downloader",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Direct File URL") },
                            singleLine = true
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isPersian) "تعداد رشته‌ها:" else "Threads:",
                            fontSize = 12.sp
                        )
                        listOf(2, 4, 6, 8).forEach { n ->
                            FilterChip(
                                selected = threadCount == n,
                                onClick = { threadCount = n },
                                label = { Text("${n}x") }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            if (urlInput.startsWith("http", ignoreCase = true)) {
                                engine.startTurboDownload(urlInput, threads = threadCount)
                                urlInput = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPersian) "شروع دانلود موازی" else "Start Parallel Download")
                    }
                }
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(engine.tasks, key = { it.id }) { t ->
                    val totalDownloaded = t.segments.sumOf { it.downloaded }
                    val overall = if (t.totalBytes > 0L) (totalDownloaded.toFloat() / t.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(t.fileName, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                                if (t.isRunning) {
                                    IconButton(onClick = { engine.cancel(t.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Default.Stop, null, tint = Color(0xFFFFB300))
                                    }
                                } else {
                                    IconButton(onClick = { engine.remove(t.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Default.Delete, null, tint = Color(0xFFFF5252))
                                    }
                                }
                            }
                            Text(
                                text = "${formatBytes(totalDownloaded)} / ${if (t.totalBytes > 0) formatBytes(t.totalBytes) else "?"} • ${formatBytes(t.speedBytesPerSec)}/s • ETA: ${formatEta(t.totalBytes, totalDownloaded, t.speedBytesPerSec)}",
                                fontSize = 11.sp,
                                color = if (t.isCompleted) Color(0xFF00E676) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LinearProgressIndicator(progress = { if (t.isCompleted) 1f else overall }, modifier = Modifier.fillMaxWidth().height(5.dp))
                            if (t.segments.size > 1) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    t.segments.forEach { seg ->
                                        val segTotal = max(1L, seg.endByte - seg.startByte + 1L)
                                        val segPct = (seg.downloaded.toFloat() / segTotal.toFloat()).coerceIn(0f, 1f)
                                        LinearProgressIndicator(
                                            progress = { if (seg.done) 1f else segPct },
                                            modifier = Modifier.weight(1f).height(4.dp)
                                        )
                                    }
                                }
                            }
                            if (t.error.isNotBlank()) {
                                Text(t.error, fontSize = 11.sp, color = Color(0xFFFF5252))
                            }
                        }
                    }
                }
            }
        }
    }
}
