package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ceil

private enum class DevFinanceTab(val fa: String, val en: String) {
    MARGIN("سود و تخفیف", "Margin & VAT"),
    WORD_FREQ("تحلیل متن", "Word Freq"),
    BASE_CONV("مبنای اعداد", "Base Conv"),
    PASSPHRASE("رمز خوانا", "Passphrase"),
    DATE_DIFF("فاصله تاریخ", "Date Diff"),
    COUNTDOWN("شمارشگر", "Countdowns")
}

private object DevFinanceUtil {
    val rng = SecureRandom()

    fun copy(context: Context, text: String, isPersian: Boolean) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ali_df_kit", text))
        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
    }

    fun parseDate(raw: String): Date? {
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
            fmt.parse(raw.trim())
        }.getOrNull()
    }
}

@Composable
fun ChromeDevFinanceKitOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(DevFinanceTab.MARGIN) }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Insights, contentDescription = null, tint = Color(0xFF00E5FF))
                    Text(
                        text = if (isPersian) "کیت تحلیل و محاسبات (۶ ابزار)" else "Analytics & Calc Kit (6 Tools)",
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
                DevFinanceTab.values().forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(if (isPersian) tab.fa else tab.en, fontSize = 12.sp) }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    DevFinanceTab.MARGIN -> MarginDiscountTool(isPersian)
                    DevFinanceTab.WORD_FREQ -> WordFrequencyTool(isPersian)
                    DevFinanceTab.BASE_CONV -> BaseConverterTool(isPersian)
                    DevFinanceTab.PASSPHRASE -> PassphraseGeneratorTool(isPersian)
                    DevFinanceTab.DATE_DIFF -> DateDiffTool(isPersian)
                    DevFinanceTab.COUNTDOWN -> EventCountdownTool(isPersian)
                }
            }
        }
    }
}

/* 1. Margin, Discount & VAT Calculator */
@Composable
private fun MarginDiscountTool(isPersian: Boolean) {
    var costStr by remember { mutableStateOf("800000") }
    var sellStr by remember { mutableStateOf("1000000") }
    var discountStr by remember { mutableStateOf("10") }
    var vatStr by remember { mutableStateOf("9") }

    val cost = costStr.toDoubleOrNull() ?: 0.0
    val sell = sellStr.toDoubleOrNull() ?: 0.0
    val discount = (discountStr.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val vat = (vatStr.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)

    val afterDiscount = sell * (1.0 - discount / 100.0)
    val vatAmount = afterDiscount * (vat / 100.0)
    val finalPrice = afterDiscount + vatAmount
    val profit = afterDiscount - cost
    val marginPct = if (afterDiscount > 0.0) (profit / afterDiscount) * 100.0 else 0.0
    val markupPct = if (cost > 0.0) (profit / cost) * 100.0 else 0.0

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = costStr, onValueChange = { costStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "قیمت خرید" else "Cost") }, singleLine = true)
                OutlinedTextField(value = sellStr, onValueChange = { sellStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "قیمت فروش" else "Sell Price") }, singleLine = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = discountStr, onValueChange = { discountStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "تخفیف (%)" else "Discount (%)") }, singleLine = true)
                OutlinedTextField(value = vatStr, onValueChange = { vatStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "مالیات (%)" else "VAT (%)") }, singleLine = true)
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricRow(if (isPersian) "قیمت پس از تخفیف" else "After Discount", String.format("%,.0f", afterDiscount), Color.White)
                MetricRow(if (isPersian) "مبلغ مالیات" else "VAT Amount", String.format("%,.0f", vatAmount), Color(0xFFFFB300))
                MetricRow(if (isPersian) "قیمت نهایی پرداختی" else "Final Price", String.format("%,.0f", finalPrice), Color(0xFF00E5FF))
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                MetricRow(
                    if (isPersian) "سود خالص (بدون مالیات)" else "Net Profit",
                    String.format("%,.0f", profit),
                    if (profit >= 0) Color(0xFF00E676) else Color(0xFFFF5252)
                )
                MetricRow(if (isPersian) "حاشیه سود (Margin)" else "Margin %", String.format("%.2f%%", marginPct), Color(0xFF00E5FF))
                MetricRow(if (isPersian) "درصد افزایش (Markup)" else "Markup %", String.format("%.2f%%", markupPct), Color(0xFFB388FF))
            }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String, valueColor: Color) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = valueColor)
        }
    }
}

/* 2. Word Frequency Analyzer */
@Composable
private fun WordFrequencyTool(isPersian: Boolean) {
    var text by remember { mutableStateOf("") }
    val analysis = remember(text) {
        val tokens = text.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]+"""), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
        val sentences = text.split(Regex("""[.!?؟]+""")).count { it.isNotBlank() }
        val avgLen = if (tokens.isEmpty()) 0.0 else tokens.map { it.length }.average()
        val readMin = if (tokens.isEmpty()) 0 else ceil(tokens.size / 180.0).toInt()
        val speakMin = if (tokens.isEmpty()) 0 else ceil(tokens.size / 130.0).toInt()
        val top = tokens.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(12)
        Triple(Triple(tokens.size, sentences, avgLen), Pair(readMin, speakMin), top)
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
            placeholder = { Text(if (isPersian) "متن مقاله یا سخنرانی را اینجا قرار دهید..." else "Paste text to analyze...") }
        )
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (isPersian) "کلمات: ${analysis.first.first} • جملات: ${analysis.first.second} • میانگین طول: ${String.format("%.1f", analysis.first.third)}"
                    else "Words: ${analysis.first.first} • Sentences: ${analysis.first.second} • Avg Len: ${String.format("%.1f", analysis.first.third)}",
                    fontSize = 12.sp,
                    color = Color(0xFF00E5FF)
                )
                Text(
                    if (isPersian) "زمان مطالعه: ~${analysis.second.first} د • سخنرانی: ~${analysis.second.second} د"
                    else "Read: ~${analysis.second.first}m • Speak: ~${analysis.second.second}m",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(analysis.third, key = { it.key }) { (word, count) ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(word, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("${count}×", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = Color(0xFF00E676), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/* 3. Number Base Converter */
@Composable
private fun BaseConverterTool(isPersian: Boolean) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("255") }
    var base by remember { mutableStateOf(10) }

    val parsed = remember(input, base) {
        input.trim().removePrefix("0x").removePrefix("0X").removePrefix("0b").removePrefix("0B").toLongOrNull(base)
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(2 to "BIN", 8 to "OCT", 10 to "DEC", 16 to "HEX").forEach { (b, label) ->
                FilterChip(selected = base == b, onClick = { base = b }, label = { Text(label) })
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Input (Base $base)") }, singleLine = true)
        }
        if (parsed == null) {
            Text(if (isPersian) "عدد برای مبنای انتخاب‌شده معتبر نیست." else "Invalid number for base $base.", color = Color(0xFFFF5252), fontSize = 12.sp)
        } else {
            val rows = listOf(
                "DEC (10)" to parsed.toString(10),
                "HEX (16)" to parsed.toString(16).uppercase(),
                "BIN (2)" to parsed.toString(2),
                "OCT (8)" to parsed.toString(8)
            )
            rows.forEach { (label, value) ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF00E5FF))
                            }
                        }
                        TextButton(onClick = { DevFinanceUtil.copy(context, value, isPersian) }) {
                            Text(if (isPersian) "کپی" else "Copy", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

/* 4. Passphrase Generator */
@Composable
private fun PassphraseGeneratorTool(isPersian: Boolean) {
    val context = LocalContext.current
    val words = remember {
        listOf(
            "solar", "river", "cedar", "cloud", "amber", "pulse", "frost", "orbit",
            "pixel", "stone", "nova", "delta", "tiger", "maple", "spark", "horizon",
            "harbor", "cobalt", "matrix", "shadow", "signal", "falcon", "breeze", "quartz",
            "vector", "summit", "cipher", "prism", "atlas", "beacon", "velvet", "chrono"
        )
    }
    var count by remember { mutableStateOf(4f) }
    var sep by remember { mutableStateOf("-") }
    var addNum by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf("") }

    fun generate() {
        val picked = (1..count.toInt()).map { words[DevFinanceUtil.rng.nextInt(words.size)] }.toMutableList()
        val tail = if (addNum) sep + (100 + DevFinanceUtil.rng.nextInt(900)) else ""
        result = picked.joinToString(sep) + tail
    }

    LaunchedEffect(Unit) { generate() }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (isPersian) "تعداد کلمات: ${count.toInt()}" else "Word count: ${count.toInt()}", fontWeight = FontWeight.Bold)
        Slider(value = count, onValueChange = { count = it }, valueRange = 3f..7f, steps = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("-" to "-", "_" to "_", "." to ".", " " to "Space").forEach { (s, label) ->
                FilterChip(selected = sep == s, onClick = { sep = s }, label = { Text(label) })
            }
            FilterChip(selected = addNum, onClick = { addNum = !addNum }, label = { Text("+123") })
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = result,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFF00E5FF),
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(modifier = Modifier.weight(1f), onClick = { generate() }) {
                Text(if (isPersian) "تولید جدید" else "Regenerate")
            }
            OutlinedButton(modifier = Modifier.weight(1f), onClick = { DevFinanceUtil.copy(context, result, isPersian) }) {
                Text(if (isPersian) "کپی رمز" else "Copy")
            }
        }
    }
}

/* 5. Date Difference Calculator */
@Composable
private fun DateDiffTool(isPersian: Boolean) {
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var d1Str by remember { mutableStateOf(today) }
    var d2Str by remember { mutableStateOf("2027-01-01") }

    val diffInfo = remember(d1Str, d2Str) {
        val d1 = DevFinanceUtil.parseDate(d1Str)
        val d2 = DevFinanceUtil.parseDate(d2Str)
        if (d1 == null || d2 == null) null
        else {
            val ms = abs(d2.time - d1.time)
            val days = TimeUnit.MILLISECONDS.toDays(ms)
            val weeks = days / 7
            val remDays = days % 7
            val monthsApprox = days / 30.4375
            val hours = TimeUnit.MILLISECONDS.toHours(ms)
            listOf(
                (if (isPersian) "تعداد روز" else "Days") to "$days",
                (if (isPersian) "هفته و روز" else "Weeks + Days") to "${weeks}w ${remDays}d",
                (if (isPersian) "ماه (تقریبی)" else "Months (approx)") to String.format("%.1f", monthsApprox),
                (if (isPersian) "تعداد ساعت" else "Hours") to String.format("%,d", hours)
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = d1Str, onValueChange = { d1Str = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Start Date (YYYY-MM-DD)") }, singleLine = true)
            OutlinedTextField(value = d2Str, onValueChange = { d2Str = it }, modifier = Modifier.fillMaxWidth(), label = { Text("End Date (YYYY-MM-DD)") }, singleLine = true)
        }
        if (diffInfo == null) {
            Text(if (isPersian) "فرمت تاریخ را به شکل YYYY-MM-DD وارد کنید." else "Use YYYY-MM-DD format.", color = Color(0xFFFF5252), fontSize = 12.sp)
        } else {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    diffInfo.forEach { (k, v) -> MetricRow(k, v, Color(0xFF00E5FF)) }
                }
            }
        }
    }
}

/* 6. Event Countdowns */
@Composable
private fun EventCountdownTool(isPersian: Boolean) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ali_event_countdowns", Context.MODE_PRIVATE) }
    var titleInput by remember { mutableStateOf("") }
    var dateInput by remember { mutableStateOf("2027-03-21") }
    val events = remember {
        mutableStateListOf<Pair<String, String>>().apply {
            val raw = prefs.getString("events_json", "[]") ?: "[]"
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(o.optString("title") to o.optString("date"))
                }
            }
        }
    }

    fun persist() {
        val arr = JSONArray()
        events.forEach { (t, d) -> arr.put(JSONObject().put("title", t).put("date", d)) }
        prefs.edit().putString("events_json", arr.toString()).apply()
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = titleInput, onValueChange = { titleInput = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(if (isPersian) "عنوان رویداد" else "Event Title") })
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = dateInput, onValueChange = { dateInput = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Date (YYYY-MM-DD)") })
        }
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = titleInput.isNotBlank() && DevFinanceUtil.parseDate(dateInput) != null,
            onClick = {
                events.add(0, titleInput.trim() to dateInput.trim())
                titleInput = ""
                persist()
            }
        ) { Text(if (isPersian) "افزودن شمارشگر" else "Add Countdown") }

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(events.size) { idx ->
                val (title, dateStr) = events[idx]
                val target = DevFinanceUtil.parseDate(dateStr)
                val daysLeft = target?.let {
                    TimeUnit.MILLISECONDS.toDays(it.time - System.currentTimeMillis())
                } ?: 0L
                val statusColor = when {
                    daysLeft > 7 -> Color(0xFF00E676)
                    daysLeft >= 0 -> Color(0xFFFFB300)
                    else -> Color(0xFFFF5252)
                }
                val label = when {
                    daysLeft > 0 -> if (isPersian) "$daysLeft روز مانده" else "$daysLeft days left"
                    daysLeft == 0L -> if (isPersian) "امروز" else "Today"
                    else -> if (isPersian) "${abs(daysLeft)} روز گذشته" else "${abs(daysLeft)} days ago"
                }

                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(dateStr, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = statusColor)
                        IconButton(onClick = { events.removeAt(idx); persist() }) {
                            Icon(Icons.Default.Delete, null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
