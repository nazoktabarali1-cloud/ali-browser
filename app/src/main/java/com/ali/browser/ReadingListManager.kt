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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

data class ReadingListItem(
    val id: String,
    val title: String,
    val url: String,
    val isRead: Boolean,
    val addedAt: Long
)

class ReadingListStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_reading_list", Context.MODE_PRIVATE)

    fun getAll(): List<ReadingListItem> {
        val raw = prefs.getString("items_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url")
                if (url.isBlank()) return@mapNotNull null
                ReadingListItem(
                    id = o.optString("id"),
                    title = o.optString("title").ifBlank { url },
                    url = url,
                    isRead = o.optBoolean("isRead", false),
                    addedAt = o.optLong("addedAt", System.currentTimeMillis())
                )
            }.sortedWith(compareBy<ReadingListItem> { it.isRead }.thenByDescending { it.addedAt })
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(items: List<ReadingListItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().apply {
                    put("id", it.id)
                    put("title", it.title)
                    put("url", it.url)
                    put("isRead", it.isRead)
                    put("addedAt", it.addedAt)
                }
            )
        }
        prefs.edit().putString("items_json", arr.toString()).apply()
    }

    fun add(title: String, url: String): Boolean {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return false
        val current = getAll()
        if (current.any { it.url.equals(cleanUrl, ignoreCase = true) }) return false
        val item = ReadingListItem(
            id = "rl_${System.currentTimeMillis()}",
            title = title.ifBlank { cleanUrl }.trim(),
            url = cleanUrl,
            isRead = false,
            addedAt = System.currentTimeMillis()
        )
        save(listOf(item) + current)
        return true
    }

    fun toggleRead(id: String) {
        val updated = getAll().map {
            if (it.id == id) it.copy(isRead = !it.isRead) else it
        }
        save(updated)
    }

    fun delete(id: String) {
        save(getAll().filterNot { it.id == id })
    }

    fun clearRead() {
        save(getAll().filterNot { it.isRead })
    }
}

@Composable
fun ReadingListOverlay(
    store: ReadingListStore,
    currentTitle: String,
    currentUrl: String,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    var tick by remember { mutableStateOf(0) }
    var filterMode by remember { mutableStateOf(0) } // 0=All, 1=Unread, 2=Read
    var searchQuery by remember { mutableStateOf("") }

    val allItems = remember(tick) { store.getAll() }
    val filtered = remember(allItems, filterMode, searchQuery) {
        allItems.filter { item ->
            val matchFilter = when (filterMode) {
                1 -> !item.isRead
                2 -> item.isRead
                else -> true
            }
            val matchQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.url.contains(searchQuery, ignoreCase = true)
            matchFilter && matchQuery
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
                    Icon(Icons.Default.Bookmarks, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "لیست مطالعه (${allItems.count { !it.isRead }})" else "Reading List (${allItems.count { !it.isRead }})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    if (allItems.any { it.isRead }) {
                        IconButton(onClick = { store.clearRead(); tick++ }) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear read")
                        }
                    }
                    if (currentUrl.isNotBlank()) {
                        IconButton(onClick = { store.add(currentTitle, currentUrl); tick++ }) {
                            Icon(Icons.Default.PlaylistAdd, contentDescription = "Add current page")
                        }
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                placeholder = { Text(if (isPersian) "جستجو در لیست مطالعه..." else "Search reading list...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    0 to (if (isPersian) "همه" else "All"),
                    1 to (if (isPersian) "خوانده‌نشده" else "Unread"),
                    2 to (if (isPersian) "خوانده‌شده" else "Read")
                ).forEach { (id, label) ->
                    FilterChip(
                        selected = filterMode == id,
                        onClick = { filterMode = id },
                        label = { Text(label) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (isPersian) "موردی در لیست مطالعه وجود ندارد." else "No items in reading list.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.id }) { item ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenUrl(item.url)
                                    onClose()
                                },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { store.toggleRead(item.id); tick++ },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        if (item.isRead) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = "Toggle read",
                                        tint = if (item.isRead) Color(0xFF00E676) else MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = FontWeight.SemiBold,
                                        textDecoration = if (item.isRead) TextDecoration.LineThrough else TextDecoration.None
                                    )
                                    Text(
                                        text = "${item.url}\n${fmt.format(Date(item.addedAt))}",
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { store.delete(item.id); tick++ }) {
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
