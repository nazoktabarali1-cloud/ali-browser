package com.ali.browser

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun CloudSyncOverlay(
    db: BrowserDb,
    tabManager: TabManager,
    isPersian: Boolean,
    onMerged: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val syncManager = remember { CloudSyncManager(context) }

    var cfg by remember { mutableStateOf(syncManager.loadConfig()) }
    var serverUrl by remember { mutableStateOf(cfg.serverUrl) }
    var appName by remember { mutableStateOf(cfg.appName) }
    var userId by remember { mutableStateOf(cfg.userId) }
    var apiKey by remember { mutableStateOf(cfg.apiKey) }
    var isBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val lastSyncText = if (cfg.lastSyncAt > 0L) {
        fmt.format(Date(cfg.lastSyncAt))
    } else {
        if (isPersian) "هنوز همگام‌سازی نشده" else "Never synced"
    }

    fun currentConfig() = CloudSyncConfig(
        serverUrl = serverUrl.trim().trimEnd('/'),
        appName = appName.trim().lowercase().ifBlank { "browser" },
        userId = userId.trim().ifBlank { "ali" },
        apiKey = apiKey.trim(),
        lastSyncAt = cfg.lastSyncAt
    )

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "همگام‌سازی ابری (Cloud Sync)" else "Cloud Sync",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (isPersian) "آخرین همگام‌سازی: $lastSyncText" else "Last sync: $lastSyncText",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )

                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = serverUrl,
                                onValueChange = { serverUrl = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Server Base URL") },
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = appName,
                                onValueChange = { appName = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("App Name (browser / office / vpn / weather)") },
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = userId,
                                onValueChange = { userId = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("User ID") },
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = apiKey,
                                onValueChange = { apiKey = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("API Key (optional)") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    isBusy = true
                                    isError = false
                                    statusMessage = if (isPersian) "در حال آپلود روی سرور..." else "Uploading to cloud..."
                                    val c = currentConfig()
                                    scope.launch {
                                        val now = System.currentTimeMillis()
                                        val prefs = Phase1BrowserData.loadPrefs(context)
                                        val stateObj = JSONObject().apply {
                                            put("type", "browser_state")
                                            put("updatedAt", now)
                                            put("settings", JSONObject().apply {
                                                put("theme", if (prefs.themeMode == 1) "light" else "dark")
                                                put("lang", if (prefs.isPersian) "fa" else "en")
                                                put("searchEngine", prefs.searchEngineId)
                                                put("accentIndex", prefs.accentIndex)
                                            })
                                            put("bookmarks", JSONArray().apply {
                                                db.getAllBookmarks().forEach { b ->
                                                    put(JSONObject().put("title", b.title).put("url", b.url))
                                                }
                                            })
                                            put("history", JSONArray().apply {
                                                db.getHistory(200).forEach { h ->
                                                    put(JSONObject().put("title", h.title).put("url", h.url))
                                                }
                                            })
                                            put("tabs", JSONArray().apply {
                                                tabManager.tabs.filter { !it.isIncognito && it.url.isNotBlank() }.forEach { t ->
                                                    put(JSONObject()
                                                        .put("title", t.title)
                                                        .put("url", t.url)
                                                        .put("pinned", t.isPinned)
                                                        .put("muted", t.isMuted))
                                                }
                                            })
                                        }
                                        val res = syncManager.push(JSONArray().put(stateObj), c)
                                        isBusy = false
                                        res.onSuccess { ts ->
                                            cfg = c.copy(lastSyncAt = ts)
                                            isError = false
                                            statusMessage = if (isPersian) "آپلود با موفقیت انجام شد." else "Upload succeeded."
                                        }.onFailure { err ->
                                            isError = true
                                            statusMessage = (if (isPersian) "خطا: " else "Error: ") + (err.message ?: "Unknown")
                                        }
                                    }
                                },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPersian) "آپلود (Push)" else "Push")
                            }

                            OutlinedButton(
                                onClick = {
                                    isBusy = true
                                    isError = false
                                    statusMessage = if (isPersian) "در حال دریافت از سرور..." else "Pulling from cloud..."
                                    val c = currentConfig()
                                    scope.launch {
                                        val res = syncManager.pull(c)
                                        isBusy = false
                                        res.onSuccess { root ->
                                            val raw = root.opt(c.appName) ?: root.opt("data")
                                            val record = when (raw) {
                                                is JSONArray -> (0 until raw.length())
                                                    .mapNotNull { raw.optJSONObject(it) }
                                                    .firstOrNull { it.optString("type") == "browser_state" }
                                                    ?: raw.optJSONObject(0)
                                                is JSONObject -> raw
                                                else -> null
                                            }
                                            if (record == null) {
                                                isError = false
                                                statusMessage = if (isPersian) "داده‌ای روی سرور یافت نشد." else "No data found on server."
                                            } else {
                                                var bmAdded = 0
                                                record.optJSONArray("bookmarks")?.let { arr ->
                                                    for (i in 0 until arr.length()) {
                                                        val b = arr.optJSONObject(i) ?: continue
                                                        val url = b.optString("url")
                                                        if (url.isNotBlank()) {
                                                            db.addBookmark(b.optString("title", url), url, null)
                                                            bmAdded++
                                                        }
                                                    }
                                                }
                                                var tabAdded = 0
                                                record.optJSONArray("tabs")?.let { arr ->
                                                    for (i in 0 until arr.length()) {
                                                        val t = arr.optJSONObject(i) ?: continue
                                                        val url = t.optString("url")
                                                        if (url.isNotBlank() && tabManager.tabs.none { it.url == url }) {
                                                            tabManager.createTab(url = url, title = t.optString("title", url), makeActive = false)
                                                            tabAdded++
                                                        }
                                                    }
                                                }
                                                record.optJSONObject("settings")?.let { s ->
                                                    val cur = Phase1BrowserData.loadPrefs(context)
                                                    val next = cur.copy(
                                                        isPersian = s.optString("lang", if (cur.isPersian) "fa" else "en") == "fa",
                                                        searchEngineId = s.optString("searchEngine", cur.searchEngineId),
                                                        accentIndex = s.optInt("accentIndex", cur.accentIndex).coerceIn(0, Phase1BrowserData.accentColors.lastIndex)
                                                    )
                                                    Phase1BrowserData.savePrefs(context, next)
                                                }
                                                cfg = syncManager.loadConfig()
                                                onMerged()
                                                isError = false
                                                statusMessage = if (isPersian) "دریافت شد: $bmAdded بوکمارک، $tabAdded تب"
                                                else "Merged: $bmAdded bookmarks, $tabAdded tabs"
                                            }
                                        }.onFailure { err ->
                                            isError = true
                                            statusMessage = (if (isPersian) "خطا: " else "Error: ") + (err.message ?: "Unknown")
                                        }
                                    }
                                },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPersian) "دریافت (Pull)" else "Pull")
                            }
                        }

                        if (isBusy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (statusMessage.isNotBlank()) {
                            Text(
                                text = statusMessage,
                                fontSize = 12.sp,
                                color = if (isError) Color(0xFFFF5252) else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
