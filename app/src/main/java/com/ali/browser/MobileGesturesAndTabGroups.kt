package com.ali.browser

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

data class AndroidTabGroup(
    val id: String,
    val name: String,
    val colorHex: Long,
    val tabIds: List<String>
)

class TabGroupsStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_tab_groups", Context.MODE_PRIVATE)

    fun getAll(): List<AndroidTabGroup> {
        val raw = prefs.getString("groups_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val tArr = o.optJSONArray("tabIds") ?: JSONArray()
                val ids = (0 until tArr.length()).map { j -> tArr.optString(j) }
                AndroidTabGroup(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    colorHex = o.optLong("colorHex", 0xFF00E5FF),
                    tabIds = ids
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(groups: List<AndroidTabGroup>) {
        val arr = JSONArray()
        groups.forEach { g ->
            val tArr = JSONArray()
            g.tabIds.forEach { tArr.put(it) }
            arr.put(
                JSONObject()
                    .put("id", g.id)
                    .put("name", g.name)
                    .put("colorHex", g.colorHex)
                    .put("tabIds", tArr)
            )
        }
        prefs.edit().putString("groups_json", arr.toString()).apply()
    }

    fun createGroup(name: String, colorHex: Long) {
        val clean = name.trim()
        if (clean.isBlank()) return
        save(listOf(AndroidTabGroup("tg_${System.currentTimeMillis()}", clean, colorHex, emptyList())) + getAll())
    }

    fun assignTab(groupId: String, tabId: String) {
        val next = getAll().map { g ->
            val cleaned = g.tabIds.filterNot { it == tabId }
            if (g.id == groupId) g.copy(tabIds = cleaned + tabId) else g.copy(tabIds = cleaned)
        }
        save(next)
    }

    fun deleteGroup(groupId: String) {
        save(getAll().filterNot { it.id == groupId })
    }
}

/**
 * Lightweight pull-to-refresh gesture strip placed right below the toolbar.
 */
@Composable
fun PullToRefreshStrip(
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dragSum by remember { mutableStateOf(0f) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragSum = 0f },
                    onDragEnd = {
                        if (dragSum > 70f) onRefresh()
                        dragSum = 0f
                    },
                    onVerticalDrag = { _, delta -> if (delta > 0) dragSum += delta }
                )
            }
    )
}

@Composable
fun TabGroupsOverlay(
    store: TabGroupsStore,
    tabManager: TabManager,
    isPersian: Boolean,
    onSelectTab: (String) -> Unit,
    onClose: () -> Unit
) {
    var tick by remember { mutableStateOf(0) }
    var nameInput by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(0xFF00E5FFL) }
    val palette = listOf(0xFF00E5FFL, 0xFF2979FFL, 0xFF00E676L, 0xFFFFB300L, 0xFFFF5252L, 0xFFB388FFL)
    val groups = remember(tick) { store.getAll() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Tab, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "گروه‌های تب (${groups.size})" else "Tab Groups (${groups.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (isPersian) "نام گروه (مثلاً: پروژه / تحقیق)" else "Group name") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        palette.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(if (selectedColor == hex) 28.dp else 22.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .clickable { selectedColor = hex }
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = {
                            if (nameInput.isNotBlank()) {
                                store.createGroup(nameInput, selectedColor)
                                nameInput = ""
                                tick++
                            }
                        }) { Text(if (isPersian) "ساخت گروه" else "Create") }
                    }
                }
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups, key = { it.id }) { g ->
                    val gTabs = tabManager.tabs.filter { it.id in g.tabIds }
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(Color(g.colorHex)))
                                    Text("${g.name} (${gTabs.size})", fontWeight = FontWeight.Bold)
                                }
                                Row {
                                    TextButton(onClick = {
                                        tabManager.activeTabId.value?.let { store.assignTab(g.id, it); tick++ }
                                    }) { Text(if (isPersian) "+ تب فعلی" else "+ Current") }
                                    IconButton(onClick = { store.deleteGroup(g.id); tick++ }) {
                                        Icon(Icons.Default.Delete, null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            gTabs.forEach { t ->
                                Text(
                                    text = "• ${t.title.ifBlank { t.url }}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectTab(t.id); onClose() }
                                        .padding(vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
