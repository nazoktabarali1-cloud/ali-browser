package com.ali.browser

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

data class SiteStickyNote(
    val host: String,
    val content: String,
    val updatedAt: Long
)

class PerSiteNotesStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_per_site_notes", Context.MODE_PRIVATE)

    fun extractHost(urlOrHost: String): String {
        val raw = urlOrHost.trim()
        if (raw.isBlank()) return ""
        return runCatching {
            val normalized = if (raw.startsWith("http", true)) raw else "https://$raw"
            Uri.parse(normalized).host?.lowercase()?.removePrefix("www.").orEmpty()
                .ifBlank { raw.lowercase().removePrefix("www.") }
        }.getOrDefault(raw.lowercase().removePrefix("www."))
    }

    private fun readRoot(): JSONObject {
        val raw = prefs.getString("notes_map", "{}") ?: "{}"
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    fun getNote(urlOrHost: String): String {
        val host = extractHost(urlOrHost)
        if (host.isBlank()) return ""
        return readRoot().optJSONObject(host)?.optString("content").orEmpty()
    }

    fun saveNote(urlOrHost: String, content: String) {
        val host = extractHost(urlOrHost)
        if (host.isBlank()) return
        val root = readRoot()
        if (content.isBlank()) {
            root.remove(host)
        } else {
            root.put(
                host,
                JSONObject()
                    .put("content", content.trim())
                    .put("updatedAt", System.currentTimeMillis())
            )
        }
        prefs.edit().putString("notes_map", root.toString()).apply()
    }

    fun deleteNote(host: String) {
        val root = readRoot()
        root.remove(host)
        prefs.edit().putString("notes_map", root.toString()).apply()
    }

    fun getAll(): List<SiteStickyNote> {
        val root = readRoot()
        val list = mutableListOf<SiteStickyNote>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val h = keys.next()
            val obj = root.optJSONObject(h) ?: continue
            list.add(
                SiteStickyNote(
                    host = h,
                    content = obj.optString("content"),
                    updatedAt = obj.optLong("updatedAt")
                )
            )
        }
        return list.sortedByDescending { it.updatedAt }
    }
}

@Composable
fun PerSiteNotesOverlay(
    store: PerSiteNotesStore,
    currentUrl: String,
    isPersian: Boolean,
    onOpenHost: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var hostInput by remember(currentUrl) { mutableStateOf(store.extractHost(currentUrl)) }
    var noteInput by remember(hostInput, tick) { mutableStateOf(store.getNote(hostInput)) }
    val allNotes = remember(tick) { store.getAll() }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.NoteAlt, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "یادداشت اختصاصی هر سایت" else "Per-Site Sticky Notes",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, null) }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = { hostInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(if (isPersian) "دامنه (Host)" else "Domain (Host)") }
                        )
                    }
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                        label = { Text(if (isPersian) "یادداشت برای این سایت" else "Note for this site") }
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = hostInput.isNotBlank(),
                        onClick = {
                            store.saveNote(hostInput, noteInput)
                            tick++
                            Toast.makeText(
                                context,
                                if (isPersian) "یادداشت ذخیره شد" else "Note saved",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    ) { Text(if (isPersian) "ذخیره یادداشت" else "Save Note") }
                }
            }

            Text(
                text = if (isPersian) "همه‌ی یادداشت‌ها (${allNotes.size})" else "All Notes (${allNotes.size})",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(allNotes, key = { it.host }) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                hostInput = item.host
                                noteInput = item.content
                            },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = item.host,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { onOpenHost("https://${item.host}"); onClose() }
                                    )
                                }
                                IconButton(
                                    onClick = { store.deleteNote(item.host); tick++ },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Delete, null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                                }
                            }
                            Text(item.content, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(fmt.format(Date(item.updatedAt)), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
