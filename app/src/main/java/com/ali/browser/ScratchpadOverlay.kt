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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

data class ScratchTask(
    val id: String,
    val text: String,
    val done: Boolean
)

private class ScratchpadStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_scratchpad", Context.MODE_PRIVATE)

    fun loadNote(): String = prefs.getString("note_text", "") ?: ""
    fun saveNote(text: String) {
        prefs.edit().putString("note_text", text).apply()
    }

    fun loadTasks(): List<ScratchTask> {
        val raw = prefs.getString("tasks_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                ScratchTask(
                    id = o.optString("id"),
                    text = o.optString("text"),
                    done = o.optBoolean("done", false)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveTasks(items: List<ScratchTask>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().put("id", it.id).put("text", it.text).put("done", it.done))
        }
        prefs.edit().putString("tasks_json", arr.toString()).apply()
    }
}

@Composable
fun ScratchpadOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { ScratchpadStore(context) }

    var noteText by remember { mutableStateOf(store.loadNote()) }
    var tasks by remember { mutableStateOf(store.loadTasks()) }
    var newTaskInput by remember { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "چرک‌نویس و چک‌لیست" else "Scratchpad & Tasks",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = {
                        noteText = it
                        store.saveNote(it)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                    label = { Text(if (isPersian) "یادداشت آزاد (ذخیره‌ی خودکار)" else "Quick note (auto-saved)") },
                    shape = RoundedCornerShape(14.dp)
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newTaskInput,
                        onValueChange = { newTaskInput = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(if (isPersian) "کار جدید..." else "New task...") },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp)
                    )
                    IconButton(onClick = {
                        val clean = newTaskInput.trim()
                        if (clean.isNotBlank()) {
                            val updated = listOf(
                                ScratchTask("st_${System.currentTimeMillis()}", clean, false)
                            ) + tasks
                            tasks = updated
                            store.saveTasks(updated)
                            newTaskInput = ""
                        }
                    }) {
                        Icon(Icons.Default.AddCircle, contentDescription = "Add task", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            items(tasks, key = { it.id }) { task ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = task.done,
                            onCheckedChange = { checked ->
                                val updated = tasks.map {
                                    if (it.id == task.id) it.copy(done = checked) else it
                                }
                                tasks = updated
                                store.saveTasks(updated)
                            }
                        )
                        Text(
                            text = task.text,
                            modifier = Modifier.weight(1f),
                            fontSize = 14.sp,
                            textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None
                        )
                        IconButton(onClick = {
                            val updated = tasks.filterNot { it.id == task.id }
                            tasks = updated
                            store.saveTasks(updated)
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
