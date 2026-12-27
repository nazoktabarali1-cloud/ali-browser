package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.*
import java.util.concurrent.TimeUnit

private enum class ProToolTab(val fa: String, val en: String) {
    READER("حالت مطالعه", "Reader"),
    PAGE_WEIGHT("وزن صفحه", "Page Weight"),
    URL_CLEANER("لینک تمیز", "URL Cleaner"),
    POMODORO("تایمر تمرکز", "Pomodoro"),
    TODO("چک‌لیست", "Checklist"),
    JALALI("تاریخ شمسی", "Jalali Date"),
    DIFF("مقایسه متن", "Line Diff"),
    BM_EXPORT("بکاپ بوکمارک", "BM Export")
}

private object ProToolboxEngine {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val trackingPrefixes = listOf("utm_", "fbclid", "gclid", "mc_", "igsh", "si", "ref_", "spm")

    fun normalizeUrl(raw: String): String {
        val t = raw.trim()
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
    }

    fun copy(context: Context, text: String, isPersian: Boolean) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ali_pro", text))
        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
    }

    fun cleanUrl(raw: String): Pair<String, List<String>> {
        val uri = runCatching { Uri.parse(normalizeUrl(raw)) }.getOrNull() ?: return raw to emptyList()
        val removed = mutableListOf<String>()
        val builder = uri.buildUpon().clearQuery()
        uri.queryParameterNames.forEach { key ->
            val low = key.lowercase()
            if (trackingPrefixes.any { low.startsWith(it) || low == it }) {
                removed.add(key)
            } else {
                uri.getQueryParameters(key).forEach { value ->
                    builder.appendQueryParameter(key, value)
                }
            }
        }
        return builder.build().toString() to removed
    }

    fun extractReadableArticle(html: String): Pair<String, List<String>> {
        val title = Regex("(?is)<title[^>]*>(.*?)</title>").find(html)?.groupValues?.get(1)
            ?.replace(Regex("<[^>]+>"), "")?.trim().orEmpty().ifBlank { "بدون عنوان" }
        val stripped = html
            .replace(Regex("(?is)<(script|style|noscript|nav|footer|header|aside|svg|iframe)[^>]*>.*?</\\1>"), " ")
        val blocks = Regex("(?is)<(?:p|h1|h2|h3|li)[^>]*>(.*?)</(?:p|h1|h2|h3|li)>")
            .findAll(stripped)
            .map { m ->
                m.groupValues[1]
                    .replace(Regex("<[^>]+>"), " ")
                    .replace("&nbsp;", " ")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
            .filter { it.length > 22 }
            .take(80)
            .toList()
        return title to blocks
    }

    // Pure Gregorian -> Jalali conversion
    fun gregorianToJalali(gy: Int, gm: Int, gd: Int): Triple<Int, Int, Int> {
        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + (365 * gy) + ((gy2 + 3) / 4) - ((gy2 + 99) / 100) + ((gy2 + 399) / 400) + gd + gdm[gm - 1]
        var jy = -1595 + (33 * (days / 12053))
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + (days / 31)
            jd = 1 + (days % 31)
        } else {
            jm = 7 + ((days - 186) / 30)
            jd = 1 + ((days - 186) % 30)
        }
        return Triple(jy, jm, jd)
    }

    // Pure Jalali -> Gregorian conversion
    fun jalaliToGregorian(jyInput: Int, jm: Int, jd: Int): Triple<Int, Int, Int> {
        val jy = jyInput + 1595
        var days = -355668 + (365 * jy) + ((jy / 33) * 8) + (((jy % 33) + 3) / 4) + jd +
            if (jm < 7) (jm - 1) * 31 else ((jm - 7) * 30) + 186
        var gy = 400 * (days / 146097)
        days %= 146097
        if (days > 36524) {
            gy += 100 * (--days / 36524)
            days %= 36524
            if (days >= 365) days++
        }
        gy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            gy += (days - 1) / 365
            days = (days - 1) % 365
        }
        var gd = days + 1
        val salA = intArrayOf(0, 31, if ((gy % 4 == 0 && gy % 100 != 0) || gy % 400 == 0) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        var gm = 1
        while (gm <= 12 && gd > salA[gm]) {
            gd -= salA[gm]
            gm++
        }
        return Triple(gy, gm, gd)
    }
}

@Composable
fun ChromeProToolboxOverlay(
    currentUrl: String,
    db: BrowserDb,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(ProToolTab.READER) }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Build, contentDescription = null, tint = Color(0xFF00E5FF))
                    Text(
                        text = if (isPersian) "جعبه‌ابزار حرفه‌ای (۸ ابزار)" else "Pro Toolbox (8 Tools)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF2F4F8)
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFFF2F4F8))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ProToolTab.values().forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(if (isPersian) tab.fa else tab.en, fontSize = 12.sp) }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    ProToolTab.READER -> ReaderModeSection(currentUrl, isPersian)
                    ProToolTab.PAGE_WEIGHT -> PageWeightSection(currentUrl, isPersian)
                    ProToolTab.URL_CLEANER -> UrlCleanerSection(currentUrl, isPersian, onOpenUrl)
                    ProToolTab.POMODORO -> PomodoroSection(isPersian)
                    ProToolTab.TODO -> QuickChecklistSection(isPersian)
                    ProToolTab.JALALI -> JalaliConverterSection(isPersian)
                    ProToolTab.DIFF -> LineDiffSection(isPersian)
                    ProToolTab.BM_EXPORT -> BookmarkExportSection(db, isPersian)
                }
            }
        }
    }
}

/* 1. Reader Mode */
@Composable
private fun ReaderModeSection(currentUrl: String, isPersian: Boolean) {
    val scope = rememberCoroutineScope()
    var url by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://fa.wikipedia.org" }) }
    var loading by remember { mutableStateOf(false) }
    var fontSize by remember { mutableStateOf(15f) }
    var themeMode by remember { mutableStateOf(0) } // 0=AMOLED, 1=Sepia, 2=Dark
    var title by remember { mutableStateOf("") }
    var paragraphs by remember { mutableStateOf<List<String>>(emptyList()) }
    var err by remember { mutableStateOf("") }

    val bg = when (themeMode) {
        1 -> Color(0xFFF4ECD8)
        2 -> Color(0xFF141821)
        else -> Color(0xFF000000)
    }
    val fg = if (themeMode == 1) Color(0xFF3B2F2F) else Color(0xFFEAEFF7)

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(value = url, onValueChange = { url = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("Article URL") })
            }
            Button(enabled = !loading, onClick = {
                loading = true
                err = ""
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val req = Request.Builder().url(ProToolboxEngine.normalizeUrl(url)).header("User-Agent", "Mozilla/5.0").build()
                            val html = ProToolboxEngine.client.newCall(req).execute().use { it.body?.string().orEmpty() }
                            ProToolboxEngine.extractReadableArticle(html)
                        }
                    }.onSuccess { (t, ps) ->
                        title = t
                        paragraphs = ps
                    }.onFailure {
                        err = it.message ?: "Failed"
                    }
                    loading = false
                }
            }) { Text(if (loading) "..." else if (isPersian) "خواندن" else "Read") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("AMOLED", "سپیا", "تیره").forEachIndexed { idx, label ->
                FilterChip(selected = themeMode == idx, onClick = { themeMode = idx }, label = { Text(label, fontSize = 11.sp) })
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { fontSize = (fontSize - 1f).coerceAtLeast(11f) }, modifier = Modifier.size(30.dp)) {
                Text("A-", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { fontSize = (fontSize + 1f).coerceAtMost(24f) }, modifier = Modifier.size(30.dp)) {
                Text("A+", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold)
            }
        }

        if (err.isNotBlank()) Text(err, color = Color(0xFFFF5252), fontSize = 12.sp)

        Surface(modifier = Modifier.weight(1f).fillMaxWidth(), color = bg, shape = RoundedCornerShape(14.dp)) {
            LazyColumn(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (title.isNotBlank()) {
                    item {
                        Text(title, color = fg, fontSize = (fontSize + 4).sp, fontWeight = FontWeight.Bold, lineHeight = (fontSize + 10).sp)
                    }
                }
                items(paragraphs) { p ->
                    Text(p, color = fg, fontSize = fontSize.sp, lineHeight = (fontSize * 1.75f).sp)
                }
            }
        }
    }
}

/* 2. Page Weight Analyzer */
@Composable
private fun PageWeightSection(currentUrl: String, isPersian: Boolean) {
    val scope = rememberCoroutineScope()
    var url by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://github.com" }) }
    var loading by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(value = url, onValueChange = { url = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("URL") })
            }
            Button(enabled = !loading, onClick = {
                loading = true
                scope.launch {
                    stats = withContext(Dispatchers.IO) {
                        runCatching {
                            val t0 = System.currentTimeMillis()
                            val req = Request.Builder().url(ProToolboxEngine.normalizeUrl(url)).build()
                            ProToolboxEngine.client.newCall(req).execute().use { resp ->
                                val bytes = resp.body?.bytes() ?: ByteArray(0)
                                val html = String(bytes, Charsets.UTF_8)
                                val ms = System.currentTimeMillis() - t0
                                listOf(
                                    "HTTP Status" to resp.code.toString(),
                                    "Response Time" to "$ms ms",
                                    "HTML Size" to "${bytes.size / 1024} KB",
                                    "Scripts (<script>)" to Regex("(?i)<script\\b").findAll(html).count().toString(),
                                    "Stylesheets (CSS)" to Regex("(?i)rel=[\"']stylesheet[\"']").findAll(html).count().toString(),
                                    "Images (<img>)" to Regex("(?i)<img\\b").findAll(html).count().toString(),
                                    "Links (<a>)" to Regex("(?i)<a\\b").findAll(html).count().toString(),
                                    "Forms (<form>)" to Regex("(?i)<form\\b").findAll(html).count().toString()
                                )
                            }
                        }.getOrElse { listOf("Error" to (it.message ?: "Failed")) }
                    }
                    loading = false
                }
            }) { Text(if (loading) "..." else if (isPersian) "آنالیز" else "Analyze") }
        }
        if (stats.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    stats.forEach { (k, v) ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(k, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(v, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF00E5FF))
                            }
                        }
                    }
                }
            }
        }
    }
}

/* 3. URL Cleaner */
@Composable
private fun UrlCleanerSection(currentUrl: String, isPersian: Boolean, onOpenUrl: (String) -> Unit) {
    val context = LocalContext.current
    var raw by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://example.com/item?id=42&utm_source=tg&fbclid=123" }) }
    val (cleaned, removed) = remember(raw) { ProToolboxEngine.cleanUrl(raw) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = raw, onValueChange = { raw = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Dirty URL") }, minLines = 2)
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isPersian) "ردیاب‌های حذف‌شده: ${removed.size}" else "Removed trackers: ${removed.size}",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF00E676),
                    fontSize = 12.sp
                )
                if (removed.isNotEmpty()) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(removed.joinToString(", "), fontSize = 11.sp, color = Color(0xFFFFB300), fontFamily = FontFamily.Monospace)
                    }
                }
                HorizontalDivider()
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(cleaned, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = Color(0xFF00E5FF))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(modifier = Modifier.weight(1f), onClick = { ProToolboxEngine.copy(context, cleaned, isPersian) }) {
                        Text(if (isPersian) "کپی لینک تمیز" else "Copy Clean")
                    }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { onOpenUrl(cleaned) }) {
                        Text(if (isPersian) "باز کردن" else "Open")
                    }
                }
            }
        }
    }
}

/* 4. Pomodoro Focus Timer */
@Composable
private fun PomodoroSection(isPersian: Boolean) {
    var totalSeconds by remember { mutableStateOf(25 * 60) }
    var running by remember { mutableStateOf(false) }
    var isBreak by remember { mutableStateOf(false) }

    LaunchedEffect(running) {
        while (running && totalSeconds > 0) {
            delay(1000L)
            totalSeconds--
        }
        if (totalSeconds == 0) running = false
    }

    val mm = totalSeconds / 60
    val ss = totalSeconds % 60

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (isBreak) (if (isPersian) "زمان استراحت" else "Break Time") else (if (isPersian) "زمان تمرکز" else "Focus Time"),
            color = if (isBreak) Color(0xFF00E676) else Color(0xFF00E5FF),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = String.format("%02d:%02d", mm, ss),
            fontSize = 62.sp,
            fontWeight = FontWeight.ExtraLight,
            fontFamily = FontFamily.Monospace,
            color = Color.White
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { running = !running }) {
                Text(if (running) (if (isPersian) "توقف" else "Pause") else (if (isPersian) "شروع" else "Start"))
            }
            OutlinedButton(onClick = {
                running = false
                isBreak = false
                totalSeconds = 25 * 60
            }) { Text("25:00") }
            OutlinedButton(onClick = {
                running = false
                isBreak = true
                totalSeconds = 5 * 60
            }) { Text("05:00") }
        }
    }
}

/* 5. Persistent Quick Checklist */
@Composable
private fun QuickChecklistSection(isPersian: Boolean) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ali_pro_checklist", Context.MODE_PRIVATE) }
    var input by remember { mutableStateOf("") }
    val itemsState = remember {
        mutableStateListOf<Pair<String, Boolean>>().apply {
            val raw = prefs.getString("tasks_json", "[]") ?: "[]"
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(o.optString("text") to o.optBoolean("done"))
                }
            }
        }
    }

    fun persist() {
        val arr = JSONArray()
        itemsState.forEach { (t, d) -> arr.put(JSONObject().put("text", t).put("done", d)) }
        prefs.edit().putString("tasks_json", arr.toString()).apply()
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text(if (isPersian) "کار جدید..." else "New task...") }
            )
            Button(onClick = {
                val t = input.trim()
                if (t.isNotBlank()) {
                    itemsState.add(0, t to false)
                    input = ""
                    persist()
                }
            }) { Text(if (isPersian) "افزودن" else "Add") }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(itemsState.size) { idx ->
                val (text, done) = itemsState[idx]
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = done, onCheckedChange = {
                            itemsState[idx] = text to it
                            persist()
                        })
                        Text(
                            text = text,
                            modifier = Modifier.weight(1f),
                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                            color = if (done) Color.Gray else Color.White
                        )
                        IconButton(onClick = { itemsState.removeAt(idx); persist() }) {
                            Icon(Icons.Default.Delete, null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

/* 6. Jalali <-> Gregorian Date Converter */
@Composable
private fun JalaliConverterSection(isPersian: Boolean) {
    val cal = remember { Calendar.getInstance() }
    val todayJ = remember {
        ProToolboxEngine.gregorianToJalali(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }
    var gInput by remember { mutableStateOf(String.format("%04d-%02d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))) }
    var jInput by remember { mutableStateOf(String.format("%04d-%02d-%02d", todayJ.first, todayJ.second, todayJ.third)) }
    var out by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (isPersian) "امروز (شمسی): ${todayJ.first}/${todayJ.second}/${todayJ.third}" else "Today (Jalali): ${todayJ.first}/${todayJ.second}/${todayJ.third}", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = gInput, onValueChange = { gInput = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Gregorian (YYYY-MM-DD)") }, singleLine = true)
            Button(modifier = Modifier.fillMaxWidth(), onClick = {
                val p = gInput.trim().split("-").mapNotNull { it.toIntOrNull() }
                out = if (p.size == 3) {
                    val j = ProToolboxEngine.gregorianToJalali(p[0], p[1], p[2])
                    String.format("Jalali: %04d-%02d-%02d", j.first, j.second, j.third)
                } else "Invalid format"
            }) { Text(if (isPersian) "تبدیل میلادی به شمسی" else "Gregorian → Jalali") }

            OutlinedTextField(value = jInput, onValueChange = { jInput = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Jalali (YYYY-MM-DD)") }, singleLine = true)
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                val p = jInput.trim().split("-").mapNotNull { it.toIntOrNull() }
                out = if (p.size == 3) {
                    val g = ProToolboxEngine.jalaliToGregorian(p[0], p[1], p[2])
                    String.format("Gregorian: %04d-%02d-%02d", g.first, g.second, g.third)
                } else "Invalid format"
            }) { Text(if (isPersian) "تبدیل شمسی به میلادی" else "Jalali → Gregorian") }
        }
        if (out.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(out, fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = Color(0xFF00E676), modifier = Modifier.padding(14.dp))
                }
            }
        }
    }
}

/* 7. Color-highlighted Line Diff */
@Composable
private fun LineDiffSection(isPersian: Boolean) {
    var textA by remember { mutableStateOf("line 1\nline 2\nline 3") }
    var textB by remember { mutableStateOf("line 1\nline TWO\nline 3\nline 4") }
    val diffLines = remember(textA, textB) {
        val a = textA.lines()
        val b = textB.lines()
        val max = maxOf(a.size, b.size)
        val out = mutableListOf<Pair<Char, String>>()
        for (i in 0 until max) {
            val la = a.getOrNull(i)
            val lb = b.getOrNull(i)
            if (la == lb) out.add(' ' to "${i + 1}: ${la.orEmpty()}")
            else {
                if (la != null) out.add('-' to "${i + 1}: $la")
                if (lb != null) out.add('+' to "${i + 1}: $lb")
            }
        }
        out
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = textA, onValueChange = { textA = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Original (A)") }, minLines = 3)
            OutlinedTextField(value = textB, onValueChange = { textB = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Modified (B)") }, minLines = 3)
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    diffLines.forEach { (kind, line) ->
                        val color = when (kind) {
                            '+' -> Color(0xFF00E676)
                            '-' -> Color(0xFFFF5252)
                            else -> Color(0xFF9AA4B2)
                        }
                        val bg = when (kind) {
                            '+' -> Color(0x2200E676)
                            '-' -> Color(0x22FF5252)
                            else -> Color.Transparent
                        }
                        Text(
                            text = "$kind $line",
                            color = color,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }
    }
}

/* 8. Bookmark JSON Export */
@Composable
private fun BookmarkExportSection(db: BrowserDb, isPersian: Boolean) {
    val context = LocalContext.current
    val jsonText = remember {
        runCatching {
            val arr = JSONArray()
            db.getAllBookmarks().forEach { bm ->
                arr.put(JSONObject().put("id", bm.id).put("title", bm.title).put("url", bm.url))
            }
            JSONObject().put("app", "Ali Browser").put("count", arr.length()).put("bookmarks", arr).toString(2)
        }.getOrElse { "{}" }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(modifier = Modifier.weight(1f), onClick = { ProToolboxEngine.copy(context, jsonText, isPersian) }) {
                Text(if (isPersian) "کپی JSON" else "Copy JSON")
            }
            OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, jsonText)
                }
                runCatching { context.startActivity(Intent.createChooser(intent, null)) }
            }) {
                Text(if (isPersian) "اشتراک‌گذاری" else "Share")
            }
        }
        Card(modifier = Modifier.weight(1f).fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = jsonText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp)
                )
            }
        }
    }
}
