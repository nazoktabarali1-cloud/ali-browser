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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

data class CollectionEntry(
    val id: String,
    val title: String,
    val url: String
)

data class BrowserCollection(
    val id: String,
    val name: String,
    val items: List<CollectionEntry>,
    val updatedAt: Long
)

class CollectionsStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_collections", Context.MODE_PRIVATE)

    fun getAll(): List<BrowserCollection> {
        val raw = prefs.getString("col_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val itemsArr = o.optJSONArray("items") ?: JSONArray()
                val entries = (0 until itemsArr.length()).mapNotNull { j ->
                    val e = itemsArr.optJSONObject(j) ?: return@mapNotNull null
                    val url = e.optString("url")
                    if (url.isBlank()) null
                    else CollectionEntry(
                        id = e.optString("id", "ce_${i}_${j}"),
                        title = e.optString("title").ifBlank { url },
                        url = url
                    )
                }
                BrowserCollection(
                    id = o.optString("id"),
                    name = o.optString("name").ifBlank { "Collection" },
                    items = entries,
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            }.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(collections: List<BrowserCollection>) {
        val arr = JSONArray()
        collections.forEach { c ->
            val itemsArr = JSONArray()
            c.items.forEach { e ->
                itemsArr.put(
                    JSONObject()
                        .put("id", e.id)
                        .put("title", e.title)
                        .put("url", e.url)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("items", itemsArr)
                    .put("updatedAt", c.updatedAt)
            )
        }
        prefs.edit().putString("col_json", arr.toString()).apply()
    }

    fun createCollection(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val newCol = BrowserCollection(
            id = "col_${System.currentTimeMillis()}",
            name = clean,
            items = emptyList(),
            updatedAt = System.currentTimeMillis()
        )
        save(listOf(newCol) + getAll())
    }

    fun deleteCollection(id: String) {
        save(getAll().filterNot { it.id == id })
    }

    fun addItem(collectionId: String, title: String, url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val updated = getAll().map { col ->
            if (col.id != collectionId) col
            else {
                if (col.items.any { it.url.equals(cleanUrl, ignoreCase = true) }) col
                else col.copy(
                    items = listOf(
                        CollectionEntry(
                            id = "ce_${System.currentTimeMillis()}",
                            title = title.trim().ifBlank { cleanUrl },
                            url = cleanUrl
                        )
                    ) + col.items,
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
        save(updated)
    }

    fun removeItem(collectionId: String, entryId: String) {
        val updated = getAll().map { col ->
            if (col.id != collectionId) col
            else col.copy(
                items = col.items.filterNot { it.id == entryId },
                updatedAt = System.currentTimeMillis()
            )
        }
        save(updated)
    }
}

@Composable
fun CollectionsOverlay(
    store: CollectionsStore,
    tabManager: TabManager,
    currentTitle: String,
    currentUrl: String,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    var tick by remember { mutableStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var addTargetColId by remember { mutableStateOf<String?>(null) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    val collections = remember(tick) { store.getAll() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.CollectionsBookmark, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "مجموعه‌ها (${collections.size})" else "Collections (${collections.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "New collection")
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            if (collections.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (isPersian) "هنوز مجموعه‌ای نساخته‌اید. با آیکون پوشه جدید شروع کنید."
                        else "No collections yet. Tap the folder icon to create one.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(collections, key = { it.id }) { col ->
                        val isExpanded = expandedId == col.id
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { expandedId = if (isExpanded) null else col.id },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(col.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text(
                                            text = if (isPersian) "${col.items.size} لینک" else "${col.items.size} items",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Row {
                                        IconButton(onClick = { addTargetColId = col.id }) {
                                            Icon(Icons.Default.AddLink, contentDescription = "Add link")
                                        }
                                        if (col.items.isNotEmpty()) {
                                            IconButton(onClick = {
                                                col.items.forEachIndexed { idx, e ->
                                                    tabManager.createTab(url = e.url, title = e.title, makeActive = idx == 0)
                                                }
                                                onClose()
                                            }) {
                                                Icon(Icons.Default.OpenInNew, contentDescription = "Open all")
                                            }
                                        }
                                        IconButton(onClick = {
                                            store.deleteCollection(col.id)
                                            tick++
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF5252))
                                        }
                                    }
                                }

                                if (isExpanded) {
                                    if (col.items.isEmpty()) {
                                        Text(
                                            text = if (isPersian) "این مجموعه خالی است." else "This collection is empty.",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 6.dp)
                                        )
                                    } else {
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                        col.items.forEach { entry ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        onOpenUrl(entry.url)
                                                        onClose()
                                                    }
                                                    .padding(vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                                        Text(entry.url, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                                IconButton(
                                                    onClick = {
                                                        store.removeItem(col.id, entry.id)
                                                        tick++
                                                    },
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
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
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(if (isPersian) "ساخت مجموعه جدید" else "New Collection") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isPersian) "نام مجموعه" else "Collection name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        store.createCollection(name)
                        tick++
                        showCreateDialog = false
                    }
                }) { Text(if (isPersian) "ساخت" else "Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }

    addTargetColId?.let { targetId ->
        var title by remember { mutableStateOf(currentTitle) }
        var url by remember { mutableStateOf(currentUrl.ifBlank { "https://" }) }
        AlertDialog(
            onDismissRequest = { addTargetColId = null },
            title = { Text(if (isPersian) "افزودن لینک به مجموعه" else "Add Link to Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(if (isPersian) "عنوان" else "Title") }, singleLine = true)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("URL") }, singleLine = true)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (url.isNotBlank()) {
                        store.addItem(targetId, title, url)
                        expandedId = targetId
                        tick++
                        addTargetColId = null
                    }
                }) { Text(if (isPersian) "افزودن" else "Add") }
            },
            dismissButton = {
                TextButton(onClick = { addTargetColId = null }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }
}
