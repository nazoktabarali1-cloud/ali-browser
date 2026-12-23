package com.ali.browser

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

data class SnapshotTabItem(
    val title: String,
    val url: String
)

data class SessionSnapshot(
    val id: String,
    val name: String,
    val createdAt: Long,
    val tabs: List<SnapshotTabItem>
)

class SessionSnapshotStore(context: Context) {
    private val file = File(context.filesDir, "ali_session_snapshots.json")

    fun loadAll(): List<SessionSnapshot> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val tArr = o.optJSONArray("tabs") ?: JSONArray()
                val tabs = (0 until tArr.length()).mapNotNull { j ->
                    val t = tArr.optJSONObject(j) ?: return@mapNotNull null
                    val url = t.optString("url")
                    if (url.isBlank()) null else SnapshotTabItem(t.optString("title", url), url)
                }
                SessionSnapshot(
                    id = o.optString("id"),
                    name = o.optString("name", "Snapshot"),
                    createdAt = o.optLong("createdAt"),
                    tabs = tabs
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAll(list: List<SessionSnapshot>) {
        val arr = JSONArray()
        list.forEach { s ->
            val tArr = JSONArray()
            s.tabs.forEach { t ->
                tArr.put(JSONObject().put("title", t.title).put("url", t.url))
            }
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("createdAt", s.createdAt)
                    .put("tabs", tArr)
            )
        }
        file.writeText(arr.toString(), Charsets.UTF_8)
    }

    fun saveSnapshot(name: String, tabs: List<SnapshotTabItem>): Boolean {
        if (tabs.isEmpty()) return false
        val item = SessionSnapshot(
            id = "snap_${System.currentTimeMillis()}",
            name = name.trim().ifBlank { "Snapshot" },
            createdAt = System.currentTimeMillis(),
            tabs = tabs
        )
        saveAll((listOf(item) + loadAll()).take(25))
        return true
    }

    fun deleteSnapshot(id: String) {
        saveAll(loadAll().filterNot { it.id == id })
    }
}

@Composable
fun SessionSnapshotOverlay(
    store: SessionSnapshotStore,
    tabManager: TabManager,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var nameInput by remember { mutableStateOf("") }
    val snapshots = remember(tick) { store.loadAll() }
    val openTabs = tabManager.tabs.filter { it.url.isNotBlank() }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Save, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "اسنپ‌شات نشست تب‌ها" else "Session Snapshots",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, null) }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(if (isPersian) "نام اسنپ‌شات (مثلاً: قبل از پاک‌سازی)" else "Snapshot name") }
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = openTabs.isNotEmpty(),
                        onClick = {
                            val items = openTabs.map { SnapshotTabItem(it.title.ifBlank { it.url }, it.url) }
                            val label = nameInput.ifBlank {
                                if (isPersian) "نشست ${fmt.format(Date())}" else "Session ${fmt.format(Date())}"
                            }
                            if (store.saveSnapshot(label, items)) {
                                nameInput = ""
                                tick++
                                Toast.makeText(
                                    context,
                                    if (isPersian) "${items.size} تب ذخیره شد" else "Saved ${items.size} tabs",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    ) {
                        Text(
                            if (isPersian) "ذخیره ${openTabs.size} تب باز فعلی"
                            else "Save ${openTabs.size} Open Tabs"
                        )
                    }
                }
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(snapshots, key = { it.id }) { snap ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(snap.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(
                                        "${snap.tabs.size} ${if (isPersian) "تب" else "tabs"} • ${fmt.format(Date(snap.createdAt))}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = {
                                        snap.tabs.forEach { t ->
                                            tabManager.createTab(url = t.url, title = t.title, makeActive = false)
                                        }
                                        Toast.makeText(
                                            context,
                                            if (isPersian) "${snap.tabs.size} تب بازیابی شد" else "Restored ${snap.tabs.size} tabs",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        onClose()
                                    }) {
                                        Icon(Icons.Default.Restore, null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { store.deleteSnapshot(snap.id); tick++ }) {
                                        Icon(Icons.Default.Delete, null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            snap.tabs.take(3).forEach { t ->
                                Text(
                                    text = "• ${t.title}",
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
