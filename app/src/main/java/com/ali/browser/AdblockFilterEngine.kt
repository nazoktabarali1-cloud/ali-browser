package com.ali.browser

import android.content.Context
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class FilterListSubscription(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean,
    val ruleCount: Int = 0,
    val lastUpdated: Long = 0L
)

class AdblockFilterEngine(private val context: Context) {
    private val prefs = context.getSharedPreferences("ali_adblock_engine", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val blockedDomains = mutableSetOf<String>()

    private val defaultSubs = listOf(
        FilterListSubscription("fl_steven", "StevenBlack Hosts", "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts", true),
        FilterListSubscription("fl_adguard", "AdGuard Base Filter", "https://filters.adtidy.org/extension/chromium/filters/2.txt", false)
    )

    private fun listsDir(): File = File(context.filesDir, "adblock_lists").apply {
        if (!exists()) mkdirs()
    }

    fun getSubscriptions(): List<FilterListSubscription> {
        val raw = prefs.getString("subs_json", null) ?: return defaultSubs
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                FilterListSubscription(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    url = o.optString("url"),
                    enabled = o.optBoolean("enabled", true),
                    ruleCount = o.optInt("ruleCount", 0),
                    lastUpdated = o.optLong("lastUpdated", 0L)
                )
            }
        } catch (_: Exception) {
            defaultSubs
        }
    }

    private fun saveSubscriptions(items: List<FilterListSubscription>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("url", it.url)
                    .put("enabled", it.enabled)
                    .put("ruleCount", it.ruleCount)
                    .put("lastUpdated", it.lastUpdated)
            )
        }
        prefs.edit().putString("subs_json", arr.toString()).apply()
    }

    fun getCustomRules(): List<String> {
        val raw = prefs.getString("custom_rules", "") ?: ""
        return raw.lines().map { it.trim().lowercase() }.filter { it.isNotBlank() }
    }

    fun addCustomRule(domainOrPattern: String) {
        val clean = domainOrPattern.trim().lowercase().removePrefix("www.")
        if (clean.isBlank()) return
        val next = (getCustomRules() + clean).distinct()
        prefs.edit().putString("custom_rules", next.joinToString("\n")).apply()
        blockedDomains.add(clean)
    }

    fun removeCustomRule(rule: String) {
        val next = getCustomRules().filterNot { it == rule }
        prefs.edit().putString("custom_rules", next.joinToString("\n")).apply()
        blockedDomains.remove(rule)
    }

    fun getBlockedCount(): Int = prefs.getInt("blocked_hits", 0)

    fun isUrlBlocked(url: String): Boolean {
        val host = runCatching { Uri.parse(url).host?.lowercase()?.removePrefix("www.") }.getOrNull() ?: return false
        val matched = blockedDomains.contains(host) || getCustomRules().any { host == it || host.endsWith(".$it") }
        if (matched) {
            prefs.edit().putInt("blocked_hits", getBlockedCount() + 1).apply()
        }
        return matched
    }

    fun toggleSubscription(id: String) {
        saveSubscriptions(getSubscriptions().map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
    }

    fun addSubscription(name: String, url: String) {
        if (!url.startsWith("http", ignoreCase = true)) return
        val item = FilterListSubscription(
            id = "fl_${System.currentTimeMillis()}",
            name = name.trim().ifBlank { "Custom Filter" },
            url = url.trim(),
            enabled = true
        )
        saveSubscriptions(listOf(item) + getSubscriptions())
    }

    suspend fun updateSubscription(sub: FilterListSubscription): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(sub.url).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                val body = resp.body?.string().orEmpty()
                val parsedDomains = parseRules(body)
                File(listsDir(), "${sub.id}.txt").writeText(parsedDomains.joinToString("\n"))
                blockedDomains.addAll(parsedDomains)
                val updated = getSubscriptions().map {
                    if (it.id == sub.id) it.copy(ruleCount = parsedDomains.size, lastUpdated = System.currentTimeMillis())
                    else it
                }
                saveSubscriptions(updated)
                Result.success(parsedDomains.size)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseRules(raw: String): Set<String> {
        val set = HashSet<String>(4096)
        raw.lineSequence().forEach { line ->
            val l = line.trim().lowercase()
            if (l.isEmpty() || l.startsWith("#") || l.startsWith("!") || l.startsWith("[")) return@forEach
            when {
                l.startsWith("0.0.0.0 ") || l.startsWith("127.0.0.1 ") -> {
                    val domain = l.substringAfter(" ").substringBefore(" ").substringBefore("#").trim()
                    if (domain.contains(".") && domain != "localhost") set.add(domain)
                }
                l.startsWith("||") && l.contains("^") -> {
                    val domain = l.removePrefix("||").substringBefore("^").substringBefore("/")
                    if (domain.contains(".") && !domain.contains("*")) set.add(domain)
                }
            }
        }
        return set
    }
}

@Composable
fun AdblockFilterOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember { AdblockFilterEngine(context) }

    var tick by remember { mutableStateOf(0) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var customInput by remember { mutableStateOf("") }

    val subs = remember(tick) { engine.getSubscriptions() }
    val customRules = remember(tick) { engine.getCustomRules() }
    val totalRules = subs.filter { it.enabled }.sumOf { it.ruleCount } + customRules.size

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.GppGood, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "موتور فیلتر تبلیغات" else "Adblock Filter Engine",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (isPersian) "قوانین فعال: $totalRules • مسدودشده: ${engine.getBlockedCount()}"
                            else "Active rules: $totalRules • Blocked hits: ${engine.getBlockedCount()}",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isPersian) "پشتیبانی از لیست‌های Hosts و EasyList" else "Supports Hosts & EasyList filter formats",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(subs, key = { it.id }) { sub ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sub.name, fontWeight = FontWeight.Bold)
                            Text("${sub.ruleCount} rules", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (busyId == sub.id) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        } else {
                            IconButton(onClick = {
                                busyId = sub.id
                                scope.launch {
                                    val res = engine.updateSubscription(sub)
                                    busyId = null
                                    res.onSuccess { count ->
                                        tick++
                                        Toast.makeText(context, "$count rules synced", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }) { Icon(Icons.Default.Sync, contentDescription = "Update") }
                        }
                        Switch(checked = sub.enabled, onCheckedChange = { engine.toggleSubscription(sub.id); tick++ })
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (isPersian) "افزودن دامنه به لیست مسدود سفارشی" else "Custom Blocked Domain", fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                OutlinedTextField(
                                    value = customInput,
                                    onValueChange = { customInput = it },
                                    modifier = Modifier.weight(1f),
                                    placeholder = { Text("ads.example.com") },
                                    singleLine = true
                                )
                            }
                            Button(onClick = {
                                if (customInput.isNotBlank()) {
                                    engine.addCustomRule(customInput)
                                    customInput = ""
                                    tick++
                                }
                            }) { Text(if (isPersian) "افزودن" else "Add") }
                        }
                    }
                }
            }

            items(customRules, key = { "cr_$it" }) { rule ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(rule, fontSize = 13.sp)
                        IconButton(onClick = { engine.removeCustomRule(rule); tick++ }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
