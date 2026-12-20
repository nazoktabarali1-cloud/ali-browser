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

data class ClipHistoryEntry(
    val id: String,
    val text: String,
    val isPinned: Boolean,
    val savedAt: Long
)

class ClipboardHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_clip_history", Context.MODE_PRIVATE)

    fun getAll(): List<ClipHistoryEntry> {
        val raw = prefs.getString("entries_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val txt = o.optString("text")
                if (txt.isBlank()) null
                else ClipHistoryEntry(
                    id = o.optString("id"),
                    text = txt,
                    isPinned = o.optBoolean("isPinned", false),
                    savedAt = o.optLong("savedAt", System.currentTimeMillis())
                )
            }.sortedWith(compareByDescending<ClipHistoryEntry> { it.isPinned }.thenByDescending { it.savedAt })
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(items: List<ClipHistoryEntry>) {
        val arr = JSONArray()
        items.take(80).forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("text", it.text)
                    .put("isPinned", it.isPinned)
                    .put("savedAt", it.savedAt)
            )
        }
        prefs.edit().putString("entries_json", arr.toString()).apply()
    }

    fun add(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val existing = getAll().filterNot { it.text == clean }
        val entry = ClipHistoryEntry(
            id = "ch_${System.currentTimeMillis()}",
            text = clean,
            isPinned = false,
            savedAt = System.currentTimeMillis()
        )
        save(listOf(entry) + existing)
    }

    fun togglePin(id: String) {
        save(getAll().map { if (it.id == id) it.copy(isPinned = !it.isPinned) else it })
    }

    fun delete(id: String) {
        save(getAll().filterNot { it.id == id })
    }

    fun clearUnpinned() {
        save(getAll().filter { it.isPinned })
    }
}

@Composable
fun ClipboardHistoryOverlay(
    store: ClipboardHistoryStore,
    isPersian: Boolean,
    onOpenIfUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var search by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    val items = remember(tick, search) {
        store.getAll().filter {
            search.isBlank() || it.text.contains(search, ignoreCase = true)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "تاریخچه کلیپ‌بورد (${items.size})" else "Clipboard History (${items.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    IconButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (clip.isNotBlank()) {
                            store.add(clip)
                            tick++
                            Toast.makeText(context, if (isPersian) "از کلیپ‌بورد اضافه شد" else "Captured from clipboard", Toast.LENGTH_SHORT).show()
                        }
                    }) { Icon(Icons.Default.Add, contentDescription = "Capture") }
                    IconButton(onClick = { store.clearUnpinned(); tick++ }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear")
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                placeholder = { Text(if (isPersian) "جستجو در موارد کپی‌شده..." else "Search clips...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp)
            )

            if (items.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (isPersian) "موردی ذخیره نشده است. دکمه + را برای ثبت از کلیپ‌بورد بزنید."
                        else "No clipboard entries yet. Tap + to capture.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items, key = { it.id }) { e ->
                        val isUrl = e.text.startsWith("http://", true) || e.text.startsWith("https://", true)
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(
                                    text = e.text,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 13.sp,
                                    modifier = Modifier.clickable {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("clip", e.text))
                                        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
                                    }
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(fmt.format(Date(e.savedAt)), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row {
                                        if (isUrl) {
                                            IconButton(onClick = { onOpenIfUrl(e.text); onClose() }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        IconButton(onClick = { store.togglePin(e.id); tick++ }, modifier = Modifier.size(30.dp)) {
                                            Icon(
                                                Icons.Default.PushPin,
                                                null,
                                                modifier = Modifier.size(16.dp),
                                                tint = if (e.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { store.delete(e.id); tick++ }, modifier = Modifier.size(30.dp)) {
                                            Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp), tint = Color(0xFFFF5252))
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
