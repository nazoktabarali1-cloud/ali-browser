package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.log2

private enum class PowerSuiteTab(val titleFa: String, val titleEn: String) {
    CHECKUP("بررسی رمزها", "Checkup"),
    OMNI("جستجوی کل", "Omni-Search"),
    BATCH_DL("دانلود دسته‌ای", "Batch DL"),
    STORAGE("حافظه و کش", "Storage"),
    PROFILES("پروفایل‌ها", "Profiles")
}

private data class PasswordAuditSummary(
    val total: Int,
    val weak: List<PasswordEntry>,
    val reused: List<PasswordEntry>,
    val score: Int
)

private object PowerSuiteLogic {
    private val commonPasswords = setOf(
        "123456", "12345678", "123456789", "password", "qwerty",
        "111111", "000000", "admin", "letmein", "welcome", "1234"
    )

    fun estimateEntropyBits(password: String): Double {
        if (password.isEmpty()) return 0.0
        var pool = 0
        if (password.any { it.isLowerCase() }) pool += 26
        if (password.any { it.isUpperCase() }) pool += 26
        if (password.any { it.isDigit() }) pool += 10
        if (password.any { !it.isLetterOrDigit() }) pool += 32
        if (pool == 0) pool = 26
        return password.length * log2(pool.toDouble())
    }

    fun auditPasswords(entries: List<PasswordEntry>): PasswordAuditSummary {
        if (entries.isEmpty()) return PasswordAuditSummary(0, emptyList(), emptyList(), 100)
        val counts = entries.groupingBy { it.password }.eachCount()
        val reused = entries.filter { (counts[it.password] ?: 0) > 1 }
        val weak = entries.filter {
            it.password.length < 8 ||
                it.password.lowercase() in commonPasswords ||
                estimateEntropyBits(it.password) < 42.0
        }
        val penalty = (weak.size * 12) + (reused.size * 8)
        val score = (100 - penalty).coerceIn(10, 100)
        return PasswordAuditSummary(
            total = entries.size,
            weak = weak,
            reused = reused,
            score = score
        )
    }

    fun extractUrlsFromText(text: String): List<String> {
        val regex = Regex("""https?://[^\s"'<>]+""")
        return regex.findAll(text).map { it.value.trimEnd('.', ',', ')', ']') }.distinct().toList()
    }

    fun dirSizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var total = 0L
        dir.listFiles()?.forEach { child ->
            total += if (child.isDirectory) dirSizeBytes(child) else child.length()
        }
        return total
    }

    fun formatSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L * 1024L -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> "${bytes / 1024L} KB"
            else -> "$bytes B"
        }
    }

    fun freeStorageBytes(): Long {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.availableBytes
        }.getOrDefault(0L)
    }
}

@Composable
fun ChromePowerSuiteOverlay(
    db: BrowserDb,
    tabManager: TabManager,
    passwordVault: PasswordVault,
    downloadEngine: DownloadEngine,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onSelectTab: (String) -> Unit,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(PowerSuiteTab.CHECKUP) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "مجموعه‌ی قدرتمند Ali Browser" else "Ali Browser Power Suite",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PowerSuiteTab.values().forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(if (isPersian) tab.titleFa else tab.titleEn, fontSize = 12.sp) }
                    )
                }
            }

            when (activeTab) {
                PowerSuiteTab.CHECKUP -> PasswordCheckupSection(
                    passwordVault = passwordVault,
                    isPersian = isPersian
                )

                PowerSuiteTab.OMNI -> OmniGlobalSearchSection(
                    db = db,
                    tabManager = tabManager,
                    passwordVault = passwordVault,
                    isPersian = isPersian,
                    onOpenUrl = { onOpenUrl(it); onClose() },
                    onSelectTab = { onSelectTab(it); onClose() }
                )

                PowerSuiteTab.BATCH_DL -> BatchDownloadSection(
                    downloadEngine = downloadEngine,
                    isPersian = isPersian
                )

                PowerSuiteTab.STORAGE -> StorageManagerSection(
                    isPersian = isPersian
                )

                PowerSuiteTab.PROFILES -> QuickProfilesSection(
                    isPersian = isPersian
                )
            }
        }
    }
}

@Composable
private fun PasswordCheckupSection(
    passwordVault: PasswordVault,
    isPersian: Boolean
) {
    var tick by remember { mutableStateOf(0) }
    val entries = remember(tick) { runCatching { passwordVault.getAllEntries() }.getOrDefault(emptyList()) }
    val summary = remember(entries) { PowerSuiteLogic.auditPasswords(entries) }
    val scoreColor = when {
        summary.score >= 80 -> Color(0xFF00E676)
        summary.score >= 55 -> Color(0xFFFFB300)
        else -> Color(0xFFFF5252)
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isPersian) "امتیاز امنیت رمزها" else "Password Health Score",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${summary.score}/100",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = scoreColor
                        )
                    }
                    LinearProgressIndicator(
                        progress = { summary.score / 100f },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = scoreColor
                    )
                    Text(
                        text = if (isPersian) {
                            "کل رمزها: ${summary.total} • ضعیف: ${summary.weak.size} • تکراری: ${summary.reused.size}"
                        } else {
                            "Total: ${summary.total} • Weak: ${summary.weak.size} • Reused: ${summary.reused.size}"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = { tick++ }) {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPersian) "بررسی مجدد" else "Rescan")
                    }
                }
            }
        }

        if (summary.weak.isNotEmpty()) {
            item {
                Text(
                    if (isPersian) "رمزهای ضعیف (${summary.weak.size})" else "Weak Passwords (${summary.weak.size})",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFF5252),
                    fontSize = 13.sp
                )
            }
            items(summary.weak, key = { "w_${it.id}" }) { e ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(e.site, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(e.username.ifBlank { "-" }, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text("${e.password.length} ch", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }

        if (summary.reused.isNotEmpty()) {
            item {
                Text(
                    if (isPersian) "رمزهای تکراری (${summary.reused.size})" else "Reused Passwords (${summary.reused.size})",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFFB300),
                    fontSize = 13.sp
                )
            }
            items(summary.reused, key = { "r_${it.id}" }) { e ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ContentCopy, null, tint = Color(0xFFFFB300), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(e.site, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(e.username.ifBlank { "-" }, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        if (summary.weak.isEmpty() && summary.reused.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.VerifiedUser, null, tint = Color(0xFF00E676))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (isPersian) "همه‌ی رمزهای ذخیره‌شده وضعیت خوبی دارند."
                            else "All saved passwords look strong and unique."
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OmniGlobalSearchSection(
    db: BrowserDb,
    tabManager: TabManager,
    passwordVault: PasswordVault,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onSelectTab: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()

    val openTabs = remember(q, tabManager.tabs.size) {
        if (q.isBlank()) tabManager.tabs.take(5)
        else tabManager.tabs.filter { it.title.contains(q, true) || it.url.contains(q, true) }.take(8)
    }
    val bookmarks = remember(q) {
        if (q.isBlank()) db.getAllBookmarks().take(6) else db.searchBookmarks(q).take(8)
    }
    val history = remember(q) {
        if (q.isBlank()) emptyList() else db.searchHistory(q).take(10)
    }
    val logins = remember(q) {
        if (q.isBlank()) emptyList()
        else runCatching { passwordVault.getAllEntries().filter { it.site.contains(q, true) || it.username.contains(q, true) }.take(6) }.getOrDefault(emptyList())
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null) },
            placeholder = { Text(if (isPersian) "جستجو در تب‌ها، بوکمارک، تاریخچه و رمزها..." else "Search tabs, bookmarks, history & logins...") }
        )

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (openTabs.isNotEmpty()) {
                item { Text(if (isPersian) "تب‌های باز" else "Open Tabs", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                items(openTabs, key = { "ot_${it.id}" }) { t ->
                    ListItem(
                        headlineContent = { Text(t.title.ifBlank { t.url.ifBlank { "New Tab" } }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(t.url, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp) },
                        leadingContent = { Icon(Icons.Default.Tab, null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable { onSelectTab(t.id) }
                    )
                }
            }
            if (bookmarks.isNotEmpty()) {
                item { Text(if (isPersian) "بوکمارک‌ها" else "Bookmarks", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                items(bookmarks, key = { "bm_${it.id}" }) { b ->
                    ListItem(
                        headlineContent = { Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(b.url, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp) },
                        leadingContent = { Icon(Icons.Default.Bookmark, null) },
                        modifier = Modifier.clickable { onOpenUrl(b.url) }
                    )
                }
            }
            if (history.isNotEmpty()) {
                item { Text(if (isPersian) "تاریخچه" else "History", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                items(history, key = { "hi_${it.id}" }) { h ->
                    ListItem(
                        headlineContent = { Text(h.title.ifBlank { h.url }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(h.url, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp) },
                        leadingContent = { Icon(Icons.Default.History, null) },
                        modifier = Modifier.clickable { onOpenUrl(h.url) }
                    )
                }
            }
            if (logins.isNotEmpty()) {
                item { Text(if (isPersian) "حساب‌های ذخیره‌شده" else "Saved Logins", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                items(logins, key = { "pw_${it.id}" }) { p ->
                    ListItem(
                        headlineContent = { Text(p.site, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(p.username, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp) },
                        leadingContent = { Icon(Icons.Default.Key, null) },
                        modifier = Modifier.clickable {
                            val target = if (p.site.startsWith("http", true)) p.site else "https://${p.site}"
                            onOpenUrl(target)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchDownloadSection(
    downloadEngine: DownloadEngine,
    isPersian: Boolean
) {
    val context = LocalContext.current
    var rawText by remember { mutableStateOf("") }
    val detected = remember(rawText) { PowerSuiteLogic.extractUrlsFromText(rawText) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (isPersian) "دانلود دسته‌ای چند لینک" else "Batch URL Downloader",
                    fontWeight = FontWeight.Bold
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                        placeholder = { Text("https://example.com/file1.zip\nhttps://example.com/file2.mp4") }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (clip.isNotBlank()) rawText = clip
                    }) { Text(if (isPersian) "چسباندن" else "Paste") }

                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = detected.isNotEmpty(),
                        onClick = {
                            var queued = 0
                            detected.forEach { u ->
                                if (downloadEngine.enqueue(u)) queued++
                            }
                            Toast.makeText(
                                context,
                                if (isPersian) "$queued فایل به صف دانلود اضافه شد" else "Queued $queued downloads",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    ) {
                        Text(
                            if (isPersian) "ارسال ${detected.size} لینک به دانلود"
                            else "Queue ${detected.size} URLs"
                        )
                    }
                }
            }
        }

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(detected) { url ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = url,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageManagerSection(isPersian: Boolean) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    val cacheBytes = remember(tick) { PowerSuiteLogic.dirSizeBytes(context.cacheDir) }
    val filesBytes = remember(tick) { PowerSuiteLogic.dirSizeBytes(context.filesDir) }
    val dlBytes = remember(tick) {
        PowerSuiteLogic.dirSizeBytes(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS))
    }
    val freeBytes = remember(tick) { PowerSuiteLogic.freeStorageBytes() }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (isPersian) "وضعیت حافظه‌ی برنامه" else "App Storage Usage", fontWeight = FontWeight.Bold)
                StorageStatRow(if (isPersian) "حافظه پنهان (Cache)" else "Cache", PowerSuiteLogic.formatSize(cacheBytes))
                StorageStatRow(if (isPersian) "فایل‌های داخلی (Files)" else "Internal Files", PowerSuiteLogic.formatSize(filesBytes))
                StorageStatRow(if (isPersian) "پوشه دانلود برنامه" else "App Downloads", PowerSuiteLogic.formatSize(dlBytes))
                HorizontalDivider()
                StorageStatRow(if (isPersian) "فضای آزاد دستگاه" else "Device Free Space", PowerSuiteLogic.formatSize(freeBytes))
            }
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                runCatching { context.cacheDir.deleteRecursively(); context.cacheDir.mkdirs() }
                tick++
                Toast.makeText(
                    context,
                    if (isPersian) "کش برنامه پاک‌سازی شد" else "Cache cleared",
                    Toast.LENGTH_SHORT
                ).show()
            }
        ) {
            Icon(Icons.Default.CleaningServices, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (isPersian) "پاک‌سازی کامل Cache" else "Clear App Cache")
        }
    }
}

@Composable
private fun StorageStatRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun QuickProfilesSection(isPersian: Boolean) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ali_browser_profiles", Context.MODE_PRIVATE) }
    var selected by remember { mutableStateOf(prefs.getString("active_profile", "standard") ?: "standard") }

    val profiles = remember {
        listOf(
            Triple("standard", "عادی (Chrome-like)", "Balanced speed, tracking protection & media"),
            Triple("strict", "حریم خصوصی سخت‌گیر", "Aggressive tracker block + clean links"),
            Triple("lite", "سریع و کم‌مصرف", "Minimal background activity & fast tab sleep"),
            Triple("reading", "حالت مطالعه", "Distraction-free reading focus")
        )
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(profiles, key = { it.first }) { (id, titleFa, descEn) ->
            val active = selected == id
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        selected = id
                        prefs.edit().putString("active_profile", id).apply()
                        Toast.makeText(
                            context,
                            if (isPersian) "پروفایل «$titleFa» فعال شد" else "Profile '$id' activated",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (isPersian) titleFa else id.uppercase(), fontWeight = FontWeight.Bold)
                        Text(descEn, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (active) {
                        Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF00E676))
                    }
                }
            }
        }
    }
}
