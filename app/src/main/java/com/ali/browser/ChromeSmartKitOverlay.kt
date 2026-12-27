package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow
import kotlin.math.sqrt

private enum class SmartKitTab(val fa: String, val en: String) {
    UNITS("تبدیل واحد", "Units"),
    CALC("ماشین‌حساب", "Calc"),
    STOPWATCH("کرنومتر", "Stopwatch"),
    NOTES("یادداشت سریع", "Scratchpad"),
    LOAN("محاسبه وام", "Loan Calc"),
    BANGS("میانبرها", "Shortcuts")
}

private object SmartKitUtil {
    fun copy(context: Context, text: String, isPersian: Boolean) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ali_smart", text))
        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun ChromeSmartKitOverlay(
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(SmartKitTab.UNITS) }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Widgets, contentDescription = null, tint = Color(0xFF00E5FF))
                    Text(
                        text = if (isPersian) "بسته‌ی ابزار هوشمند (۶ ابزار)" else "Smart Kit (6 Tools)",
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
                SmartKitTab.values().forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(if (isPersian) tab.fa else tab.en, fontSize = 12.sp) }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    SmartKitTab.UNITS -> UnitConverterTool(isPersian)
                    SmartKitTab.CALC -> QuickCalculatorTool(isPersian)
                    SmartKitTab.STOPWATCH -> StopwatchTool(isPersian)
                    SmartKitTab.NOTES -> QuickScratchpadTool(isPersian)
                    SmartKitTab.LOAN -> LoanCalculatorTool(isPersian)
                    SmartKitTab.BANGS -> CustomShortcutsTool(isPersian, onOpenUrl, onClose)
                }
            }
        }
    }
}

/* 1. Unit Converter */
@Composable
private fun UnitConverterTool(isPersian: Boolean) {
    var category by remember { mutableStateOf("length") }
    var valueInput by remember { mutableStateOf("10") }
    val num = valueInput.toDoubleOrNull() ?: 0.0

    val results = remember(category, num) {
        when (category) {
            "length" -> listOf(
                "Meter (m)" to String.format("%.4f", num),
                "Kilometer (km)" to String.format("%.6f", num / 1000.0),
                "Centimeter (cm)" to String.format("%.2f", num * 100.0),
                "Foot (ft)" to String.format("%.4f", num * 3.28084),
                "Mile (mi)" to String.format("%.6f", num / 1609.344)
            )
            "weight" -> listOf(
                "Kilogram (kg)" to String.format("%.4f", num),
                "Gram (g)" to String.format("%.2f", num * 1000.0),
                "Pound (lb)" to String.format("%.4f", num * 2.20462),
                "Ounce (oz)" to String.format("%.4f", num * 35.274)
            )
            "temp" -> listOf(
                "Celsius (°C)" to String.format("%.2f", num),
                "Fahrenheit (°F)" to String.format("%.2f", num * 9.0 / 5.0 + 32.0),
                "Kelvin (K)" to String.format("%.2f", num + 273.15)
            )
            "data" -> listOf(
                "MB" to String.format("%.4f", num),
                "KB" to String.format("%.2f", num * 1024.0),
                "GB" to String.format("%.6f", num / 1024.0),
                "TB" to String.format("%.8f", num / (1024.0 * 1024.0))
            )
            else -> listOf(
                "Mbps" to String.format("%.2f", num),
                "MB/s" to String.format("%.3f", num / 8.0),
                "KB/s" to String.format("%.1f", num * 125.0)
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("length" to "طول (m)", "weight" to "وزن (kg)", "temp" to "دما (°C)", "data" to "داده (MB)", "speed" to "سرعت (Mbps)").forEach { (id, label) ->
                FilterChip(selected = category == id, onClick = { category = id }, label = { Text(label, fontSize = 11.sp) })
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = valueInput, onValueChange = { valueInput = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (isPersian) "مقدار پایه" else "Base Value") }, singleLine = true)
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                results.forEach { (k, v) ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(k, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(v, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF00E5FF))
                        }
                    }
                }
            }
        }
    }
}

/* 2. Quick Calculator */
@Composable
private fun QuickCalculatorTool(isPersian: Boolean) {
    val context = LocalContext.current
    var aInput by remember { mutableStateOf("100") }
    var bInput by remember { mutableStateOf("15") }
    var result by remember { mutableStateOf("") }
    val history = remember { mutableStateListOf<String>() }

    fun record(expr: String, value: Double) {
        val line = "$expr = ${String.format("%.4f", value).trimEnd('0').trimEnd('.')}"
        result = line
        history.add(0, line)
        if (history.size > 15) history.removeAt(history.lastIndex)
    }

    val a = aInput.toDoubleOrNull() ?: 0.0
    val b = bInput.toDoubleOrNull() ?: 0.0

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = aInput, onValueChange = { aInput = it }, modifier = Modifier.weight(1f), label = { Text("A") }, singleLine = true)
                OutlinedTextField(value = bInput, onValueChange = { bInput = it }, modifier = Modifier.weight(1f), label = { Text("B") }, singleLine = true)
            }
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(onClick = { record("$a + $b", a + b) }, label = { Text("A + B") })
            AssistChip(onClick = { record("$a - $b", a - b) }, label = { Text("A - B") })
            AssistChip(onClick = { record("$a × $b", a * b) }, label = { Text("A × B") })
            AssistChip(onClick = { if (b != 0.0) record("$a ÷ $b", a / b) }, label = { Text("A ÷ B") })
            AssistChip(onClick = { record("$b% of $a", a * b / 100.0) }, label = { Text("B% از A") })
            AssistChip(onClick = { record("$a - $b%", a - (a * b / 100.0)) }, label = { Text("تخفیف") })
            AssistChip(onClick = { record("$a ^ $b", a.pow(b)) }, label = { Text("A^B") })
            AssistChip(onClick = { if (a >= 0) record("√$a", sqrt(a)) }, label = { Text("√A") })
        }
        if (result.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth().clickable { SmartKitUtil.copy(context, result, isPersian) }, shape = RoundedCornerShape(12.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(result, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF00E5FF), modifier = Modifier.padding(14.dp))
                }
            }
        }
        history.forEach { h ->
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text("• $h", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/* 3. Stopwatch & Laps */
@Composable
private fun StopwatchTool(isPersian: Boolean) {
    var running by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableStateOf(0L) }
    val laps = remember { mutableStateListOf<Long>() }

    LaunchedEffect(running) {
        while (running) {
            delay(50L)
            elapsedMs += 50L
        }
    }

    fun fmt(ms: Long): String {
        val cs = (ms / 10L) % 100L
        val s = (ms / 1000L) % 60L
        val m = (ms / 60000L)
        return String.format("%02d:%02d.%02d", m, s, cs)
    }

    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(10.dp))
        Text(fmt(elapsedMs), fontSize = 52.sp, fontWeight = FontWeight.ExtraLight, fontFamily = FontFamily.Monospace, color = Color(0xFF00E5FF))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { running = !running }) {
                Text(if (running) (if (isPersian) "توقف" else "Stop") else (if (isPersian) "شروع" else "Start"))
            }
            OutlinedButton(enabled = running || elapsedMs > 0L, onClick = { laps.add(0, elapsedMs) }) {
                Text(if (isPersian) "ثبت دور" else "Lap")
            }
            OutlinedButton(onClick = { running = false; elapsedMs = 0L; laps.clear() }) {
                Text(if (isPersian) "صفر" else "Reset")
            }
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(laps.size) { idx ->
                val lapNum = laps.size - idx
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isPersian) "دور #$lapNum" else "Lap #$lapNum", fontSize = 12.sp)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(fmt(laps[idx]), fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Color(0xFF00E676))
                        }
                    }
                }
            }
        }
    }
}

/* 4. Quick Scratchpad */
@Composable
private fun QuickScratchpadTool(isPersian: Boolean) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ali_smart_scratchpad", Context.MODE_PRIVATE) }
    var text by remember { mutableStateOf(prefs.getString("note_body", "").orEmpty()) }
    val words = remember(text) { text.trim().split(Regex("\\s+")).count { it.isNotBlank() } }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                prefs.edit().putString("note_body", it).apply()
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            placeholder = { Text(if (isPersian) "یادداشت خودکار ذخیره می‌شود..." else "Notes auto-save here...") }
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (isPersian) "کلمات: $words | حروف: ${text.length}" else "Words: $words | Chars: ${text.length}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { SmartKitUtil.copy(context, text, isPersian) }, enabled = text.isNotBlank()) {
                    Text(if (isPersian) "کپی" else "Copy")
                }
                OutlinedButton(enabled = text.isNotBlank(), onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    runCatching { context.startActivity(Intent.createChooser(intent, null)) }
                }) { Text(if (isPersian) "ارسال" else "Share") }
            }
        }
    }
}

/* 5. Loan / EMI Calculator */
@Composable
private fun LoanCalculatorTool(isPersian: Boolean) {
    var principalStr by remember { mutableStateOf("100000000") }
    var rateStr by remember { mutableStateOf("23") }
    var monthsStr by remember { mutableStateOf("36") }

    val calc = remember(principalStr, rateStr, monthsStr) {
        val p = principalStr.toDoubleOrNull() ?: 0.0
        val annual = rateStr.toDoubleOrNull() ?: 0.0
        val n = monthsStr.toIntOrNull() ?: 0
        if (p <= 0 || n <= 0) null
        else {
            val r = (annual / 100.0) / 12.0
            val emi = if (r == 0.0) p / n else p * r * (1 + r).pow(n) / ((1 + r).pow(n) - 1)
            val total = emi * n
            val interest = total - p
            Triple(emi, interest, total)
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = principalStr, onValueChange = { principalStr = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (isPersian) "مبلغ وام" else "Principal") }, singleLine = true)
            OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (isPersian) "نرخ سود سالانه (%)" else "Annual Rate (%)") }, singleLine = true)
            OutlinedTextField(value = monthsStr, onValueChange = { monthsStr = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (isPersian) "مدت بازپرداخت (ماه)" else "Months") }, singleLine = true)
        }
        calc?.let { (emi, interest, total) ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isPersian) "قسط ماهانه" else "Monthly Payment", fontSize = 13.sp)
                        Text(String.format("%,.0f", emi), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF00E5FF))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isPersian) "کل سود پرداختی" else "Total Interest", fontSize = 13.sp)
                        Text(String.format("%,.0f", interest), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFFFFB300))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isPersian) "جمع کل بازپرداخت" else "Total Payable", fontSize = 13.sp)
                        Text(String.format("%,.0f", total), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF00E676))
                    }
                }
            }
        }
    }
}

/* 6. Custom Shortcuts / Bangs */
@Composable
private fun CustomShortcutsTool(
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ali_custom_shortcuts", Context.MODE_PRIVATE) }
    var nameInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("https://") }
    val itemsState = remember {
        mutableStateListOf<Pair<String, String>>().apply {
            val raw = prefs.getString("links_json", "[]") ?: "[]"
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(o.optString("name") to o.optString("url"))
                }
            }
            if (isEmpty()) {
                add("Google" to "https://www.google.com")
                add("GitHub" to "https://github.com")
                add("Translate" to "https://translate.google.com")
                add("Wikipedia FA" to "https://fa.wikipedia.org")
            }
        }
    }

    fun persist() {
        val arr = JSONArray()
        itemsState.forEach { (n, u) -> arr.put(JSONObject().put("name", n).put("url", u)) }
        prefs.edit().putString("links_json", arr.toString()).apply()
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(if (isPersian) "عنوان میانبر" else "Shortcut Name") })
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = urlInput, onValueChange = { urlInput = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("URL") })
        }
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = nameInput.isNotBlank() && urlInput.startsWith("http", true),
            onClick = {
                itemsState.add(0, nameInput.trim() to urlInput.trim())
                nameInput = ""
                urlInput = "https://"
                persist()
            }
        ) { Text(if (isPersian) "ذخیره میانبر" else "Add Shortcut") }

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(itemsState.size) { idx ->
                val (name, url) = itemsState[idx]
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenUrl(url); onClose() },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(url, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = { itemsState.removeAt(idx); persist() }) {
                            Icon(Icons.Default.Delete, null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
