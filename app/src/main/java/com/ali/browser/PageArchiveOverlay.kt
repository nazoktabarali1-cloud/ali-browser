package com.ali.browser

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

data class WebArchiveSnapshot(
    val id: String,
    val title: String,
    val originalUrl: String,
    val filePath: String,
    val sizeBytes: Long,
    val sha256: String,
    val savedAt: Long
)

class PageArchiveStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("ali_web_archives", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun dir(): File = File(context.filesDir, "web_archives").apply {
        if (!exists()) mkdirs()
    }

    fun getAll(): List<WebArchiveSnapshot> {
        val raw = prefs.getString("archives_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val path = o.optString("filePath")
                if (!File(path).exists()) return@mapNotNull null
                WebArchiveSnapshot(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    originalUrl = o.optString("originalUrl"),
                    filePath = path,
                    sizeBytes = o.optLong("sizeBytes"),
                    sha256 = o.optString("sha256"),
                    savedAt = o.optLong("savedAt")
                )
            }.sortedByDescending { it.savedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveList(items: List<WebArchiveSnapshot>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("originalUrl", it.originalUrl)
                    .put("filePath", it.filePath)
                    .put("sizeBytes", it.sizeBytes)
                    .put("sha256", it.sha256)
                    .put("savedAt", it.savedAt)
            )
        }
        prefs.edit().putString("archives_json", arr.toString()).apply()
    }

    suspend fun archivePage(title: String, url: String): Result<WebArchiveSnapshot> = withContext(Dispatchers.IO) {
        if (!url.startsWith("http", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Only http/https URLs can be archived"))
        }
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android) AliBrowser-Archive/1.2.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                val rawHtml = resp.body?.string().orEmpty()
                // Strip heavy tracking scripts for clean offline reading
                val stripped = rawHtml.replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
                val archiveHeader = """
                    <!-- Archived by Ali Browser v1.2.0 | Source: $url -->
                    <style>body{background:#0b0e14;color:#e8edf5;font-family:sans-serif;line-height:1.6;padding:16px;}a{color:#00e5ff;}img{max-width:100%;height:auto;}</style>
                """.trimIndent()
                val finalDoc = if (stripped.contains("<head", ignoreCase = true)) {
                    stripped.replaceFirst(Regex("(?i)<head[^>]*>"), "$0$archiveHeader<base href=\"$url\">")
                } else {
                    "<html><head><meta charset=\"utf-8\">$archiveHeader</head><body>$stripped</body></html>"
                }

                val bytes = finalDoc.toByteArray(Charsets.UTF_8)
                val sha = MessageDigest.getInstance("SHA-256").digest(bytes)
                    .joinToString("") { "%02x".format(it) }.take(16)
                val id = "arc_${System.currentTimeMillis()}"
                val outFile = File(dir(), "$id.html")
                outFile.writeBytes(bytes)

                val snap = WebArchiveSnapshot(
                    id = id,
                    title = title.ifBlank { url },
                    originalUrl = url,
                    filePath = outFile.absolutePath,
                    sizeBytes = outFile.length(),
                    sha256 = sha,
                    savedAt = System.currentTimeMillis()
                )
                saveList(listOf(snap) + getAll())
                Result.success(snap)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun delete(id: String) {
        val current = getAll()
        current.firstOrNull { it.id == id }?.let { runCatching { File(it.filePath).delete() } }
        saveList(current.filterNot { it.id == id })
    }
}

@Composable
fun PageArchiveOverlay(
    currentTitle: String,
    currentUrl: String,
    isPersian: Boolean,
    onOpenArchive: (String, String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { PageArchiveStore(context) }

    var tick by remember { mutableStateOf(0) }
    var isBusy by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    val items = remember(tick, search) {
        store.getAll().filter {
            search.isBlank() || it.title.contains(search, true) || it.originalUrl.contains(search, true)
        }
    }
    val totalSize = remember(items) { items.sumOf { it.sizeBytes } }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "آرشیو وب (${items.size})" else "Web Archives (${items.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isPersian) "حجم کل: ${formatBytes(totalSize)}" else "Total size: ${formatBytes(totalSize)}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Button(
                        onClick = {
                            if (currentUrl.startsWith("http", true)) {
                                isBusy = true
                                scope.launch {
                                    val res = store.archivePage(currentTitle, currentUrl)
                                    isBusy = false
                                    res.onSuccess {
                                        tick++
                                        Toast.makeText(context, if (isPersian) "صفحه آرشیو شد" else "Page archived", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        enabled = !isBusy && currentUrl.startsWith("http", true)
                    ) {
                        Text(if (isBusy) (if (isPersian) "در حال آرشیو..." else "Archiving...") else (if (isPersian) "آرشیو صفحه فعلی" else "Archive Current"))
                    }
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(if (isPersian) "جستجو در آرشیو..." else "Search archives...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp)
            )

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { snap ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onOpenArchive("file://${snap.filePath}", snap.title)
                                onClose()
                            },
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(snap.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${formatBytes(snap.sizeBytes)} • ${fmt.format(Date(snap.savedAt))}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "SHA-256: ${snap.sha256}…",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = { store.delete(snap.id); tick++ }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF5252))
                            }
                        }
                    }
                }
            }
        }
    }
}
