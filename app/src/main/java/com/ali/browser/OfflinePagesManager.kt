package com.ali.browser

import android.content.Context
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

data class OfflinePageItem(
    val id: String,
    val title: String,
    val originalUrl: String,
    val filePath: String,
    val sizeBytes: Long,
    val savedAt: Long
)

class OfflinePagesStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("ali_offline_pages", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun pagesDir(): File = File(context.filesDir, "offline_pages").apply {
        if (!exists()) mkdirs()
    }

    fun getAll(): List<OfflinePageItem> {
        val raw = prefs.getString("items_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val path = o.optString("filePath")
                if (!File(path).exists()) return@mapNotNull null
                OfflinePageItem(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    originalUrl = o.optString("originalUrl"),
                    filePath = path,
                    sizeBytes = o.optLong("sizeBytes"),
                    savedAt = o.optLong("savedAt")
                )
            }.sortedByDescending { it.savedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveList(items: List<OfflinePageItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().apply {
                    put("id", it.id)
                    put("title", it.title)
                    put("originalUrl", it.originalUrl)
                    put("filePath", it.filePath)
                    put("sizeBytes", it.sizeBytes)
                    put("savedAt", it.savedAt)
                }
            )
        }
        prefs.edit().putString("items_json", arr.toString()).apply()
    }

    suspend fun savePage(title: String, url: String): Result<OfflinePageItem> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android) AliBrowser/1.2.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                }
                val html = resp.body?.string().orEmpty()
                if (html.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Empty page"))
                }
                val id = "op_${System.currentTimeMillis()}"
                val file = File(pagesDir(), "$id.html")
                val injected = if (html.contains("<head", ignoreCase = true)) {
                    html.replaceFirst(
                        Regex("(?i)<head[^>]*>"),
                        "$0<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><base href=\"$url\">"
                    )
                } else {
                    html
                }
                file.writeText(injected, Charsets.UTF_8)

                val item = OfflinePageItem(
                    id = id,
                    title = title.ifBlank { url },
                    originalUrl = url,
                    filePath = file.absolutePath,
                    sizeBytes = file.length(),
                    savedAt = System.currentTimeMillis()
                )
                saveList(listOf(item) + getAll())
                Result.success(item)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun delete(id: String) {
        val current = getAll()
        val target = current.firstOrNull { it.id == id }
        if (target != null) {
            runCatching { File(target.filePath).delete() }
        }
        saveList(current.filterNot { it.id == id })
    }
}

@Composable
fun OfflinePagesOverlay(
    store: OfflinePagesStore,
    isPersian: Boolean,
    onOpenOfflineUrl: (String, String) -> Unit,
    onClose: () -> Unit
) {
    var tick by remember { mutableStateOf(0) }
    val items = remember(tick) { store.getAll() }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.OfflinePin, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "صفحات آفلاین (${items.size})" else "Offline Pages (${items.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            if (items.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (isPersian) "صفحه‌ای برای مطالعه آفلاین ذخیره نشده است." else "No offline pages saved yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items, key = { it.id }) { p ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenOfflineUrl("file://${p.filePath}", p.title)
                                    onClose()
                                },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "${formatBytes(p.sizeBytes)} • ${fmt.format(Date(p.savedAt))}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    store.delete(p.id)
                                    tick++
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF5252))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
