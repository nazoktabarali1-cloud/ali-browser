package com.ali.browser

import android.content.Context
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

data class WorkspaceTabEntry(
    val title: String,
    val url: String
)

data class BrowserWorkspace(
    val id: String,
    val name: String,
    val tabs: List<WorkspaceTabEntry>,
    val updatedAt: Long
)

class WorkspacesStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_workspaces", Context.MODE_PRIVATE)

    fun getAll(): List<BrowserWorkspace> {
        val raw = prefs.getString("ws_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val tabsArr = o.optJSONArray("tabs") ?: JSONArray()
                val tabs = (0 until tabsArr.length()).mapNotNull { j ->
                    val t = tabsArr.optJSONObject(j) ?: return@mapNotNull null
                    val url = t.optString("url")
                    if (url.isBlank()) null else WorkspaceTabEntry(t.optString("title", url), url)
                }
                BrowserWorkspace(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    tabs = tabs,
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            }.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(items: List<BrowserWorkspace>) {
        val arr = JSONArray()
        items.forEach { ws ->
            val tArr = JSONArray()
            ws.tabs.forEach { t ->
                tArr.put(JSONObject().put("title", t.title).put("url", t.url))
            }
            arr.put(
                JSONObject()
                    .put("id", ws.id)
                    .put("name", ws.name)
                    .put("tabs", tArr)
                    .put("updatedAt", ws.updatedAt)
            )
        }
        prefs.edit().putString("ws_json", arr.toString()).apply()
    }

    fun saveCurrentSession(name: String, openTabs: List<BrowserTab>) {
        val entries = openTabs
            .filter { !it.isIncognito && it.url.isNotBlank() }
            .map { WorkspaceTabEntry(it.title.ifBlank { it.url }, it.url) }
        if (entries.isEmpty()) return
        val ws = BrowserWorkspace(
            id = "ws_${System.currentTimeMillis()}",
            name = name.trim().ifBlank { "Workspace" },
            tabs = entries,
            updatedAt = System.currentTimeMillis()
        )
        save(listOf(ws) + getAll())
    }

    fun delete(id: String) {
        save(getAll().filterNot { it.id == id })
    }
}

@Composable
fun WorkspacesOverlay(
    store: WorkspacesStore,
    tabManager: TabManager,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    var tick by remember { mutableStateOf(0) }
    var showSaveDialog by remember { mutableStateOf(false) }
    val workspaces = remember(tick) { store.getAll() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Workspaces, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "فضاهای کاری (${workspaces.size})" else "Workspaces (${workspaces.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    IconButton(onClick = { showSaveDialog = true }) {
                        Icon(Icons.Default.Save, contentDescription = "Save current tabs")
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            if (workspaces.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (isPersian) "هنوز فضای کاری ذخیره نشده است. با آیکون ذخیره، تب‌های باز فعلی را ثبت کنید."
                        else "No workspaces saved yet. Tap Save to snapshot your open tabs.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(workspaces, key = { it.id }) { ws ->
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(ws.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    text = if (isPersian) "${ws.tabs.size} تب ذخیره‌شده" else "${ws.tabs.size} saved tabs",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(onClick = {
                                        ws.tabs.forEachIndexed { idx, t ->
                                            tabManager.createTab(
                                                url = t.url,
                                                title = t.title,
                                                makeActive = idx == 0
                                            )
                                        }
                                        onClose()
                                    }) {
                                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (isPersian) "باز کردن همه" else "Open All")
                                    }
                                    IconButton(onClick = {
                                        store.delete(ws.id)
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

    if (showSaveDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(if (isPersian) "ذخیره تب‌های فعلی در Workspace" else "Save Open Tabs as Workspace") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isPersian) "نام فضا (مثلاً: پروژه / شخصی)" else "Workspace name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    store.saveCurrentSession(name, tabManager.tabs.toList())
                    tick++
                    showSaveDialog = false
                }) { Text(if (isPersian) "ذخیره" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }
}
