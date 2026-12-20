package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

data class WebClipItem(
    val id: String,
    val title: String,
    val content: String,
    val sourceUrl: String,
    val createdAt: Long
)

class WebClipsStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_web_clips", Context.MODE_PRIVATE)

    fun getAll(): List<WebClipItem> {
        val raw = prefs.getString("clips_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                WebClipItem(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    content = o.optString("content"),
                    sourceUrl = o.optString("sourceUrl"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(items: List<WebClipItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().apply {
                    put("id", it.id)
                    put("title", it.title)
                    put("content", it.content)
                    put("sourceUrl", it.sourceUrl)
                    put("createdAt", it.createdAt)
                }
            )
        }
        prefs.edit().putString("clips_json", arr.toString()).apply()
    }

    fun add(title: String, content: String, sourceUrl: String) {
        if (content.isBlank() && title.isBlank()) return
        val item = WebClipItem(
            id = "clip_${System.currentTimeMillis()}",
            title = title.trim().ifBlank { "Web Note" },
            content = content.trim(),
            sourceUrl = sourceUrl.trim(),
            createdAt = System.currentTimeMillis()
        )
        save(listOf(item) + getAll())
    }

    fun delete(id: String) {
        save(getAll().filterNot { it.id == id })
    }
}

@Composable
fun WebClipsOverlay(
    store: WebClipsStore,
    currentTitle: String,
    currentUrl: String,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val items = remember(tick, searchQuery) {
        store.getAll().filter {
            searchQuery.isBlank() ||
                it.title.contains(searchQuery, ignoreCase = true) ||
                it.content.contains(searchQuery, ignoreCase = true) ||
                it.sourceUrl.contains(searchQuery, ignoreCase = true)
        }
    }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.NoteAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "یادداشت‌های وب (${items.size})" else "Web Notes (${items.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add note")
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                placeholder = { Text(if (isPersian) "جستجو در یادداشت‌ها..." else "Search web notes...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp)
            )

            if (items.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (isPersian) "هنوز یادداشتی ثبت نشده است." else "No web notes saved yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items, key = { it.id }) { clip ->
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(clip.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (clip.content.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(clip.content, fontSize = 13.sp, lineHeight = 19.sp)
                                }
                                if (clip.sourceUrl.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = clip.sourceUrl,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable {
                                            onOpenUrl(clip.sourceUrl)
                                            onClose()
                                        }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = fmt.format(Date(clip.createdAt)),
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row {
                                        IconButton(onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("clip", clip.content.ifBlank { clip.sourceUrl }))
                                            Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
                                        }) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { store.delete(clip.id); tick++ }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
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

    if (showAddDialog) {
        var title by remember { mutableStateOf(currentTitle) }
        var body by remember { mutableStateOf("") }
        var url by remember { mutableStateOf(currentUrl) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (isPersian) "یادداشت جدید" else "New Web Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(if (isPersian) "عنوان" else "Title") }, singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text(if (isPersian) "متن یادداشت" else "Note text") }, minLines = 3)
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text(if (isPersian) "لینک صفحه (اختیاری)" else "Source URL (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    store.add(title, body, url)
                    tick++
                    showAddDialog = false
                }) { Text(if (isPersian) "ذخیره" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }
}
