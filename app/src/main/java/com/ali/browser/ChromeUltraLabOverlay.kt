package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

private enum class UltraLabTab(val fa: String, val en: String) {
    CIDR("محاسبه IP/CIDR", "IP / CIDR"),
    CRON("مفسر Cron", "Cron Parser"),
    HMAC_PW("رمز و HMAC", "HMAC & Pass"),
    MD_HTML("Markdown", "MD → HTML"),
    CSV_JSON("CSV → JSON", "CSV → JSON"),
    COLOR("رنگ و کنتراست", "Color WCAG"),
    TIME("تبدیل زمان", "Timestamp"),
    UUID("تولید UUID", "UUID / Token"),
    HTTP_REF("مرجع HTTP", "HTTP Codes"),
    DL_CALC("محاسبه دانلود", "DL Speed")
}

private object UltraLabEngine {
    val rng = SecureRandom()

    fun copy(context: Context, text: String, isPersian: Boolean) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ali_ultra", text))
        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
    }

    fun ipToLong(ip: String): Long? {
        val parts = ip.trim().split(".")
        if (parts.size != 4) return null
        var res = 0L
        for (p in parts) {
            val n = p.toIntOrNull() ?: return null
            if (n !in 0..255) return null
            res = (res shl 8) or n.toLong()
        }
        return res
    }

    fun longToIp(v: Long): String {
        return "${(v shr 24) and 255}.${(v shr 16) and 255}.${(v shr 8) and 255}.${v and 255}"
    }

    fun hmacHex(message: String, secret: String, algo: String): String {
        val mac = Mac.getInstance(algo)
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), algo))
        return mac.doFinal(message.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun parseHexColor(hex: String): Triple<Int, Int, Int>? {
        val clean = hex.trim().removePrefix("#")
        if (clean.length != 6) return null
        return runCatching {
            Triple(
                clean.substring(0, 2).toInt(16),
                clean.substring(2, 4).toInt(16),
                clean.substring(4, 6).toInt(16)
            )
        }.getOrNull()
    }

    fun luminance(r: Int, g: Int, b: Int): Double {
        fun ch(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(r) + 0.7152 * ch(g) + 0.0722 * ch(b)
    }

    fun contrastRatio(c1: Triple<Int, Int, Int>, c2: Triple<Int, Int, Int>): Double {
        val l1 = luminance(c1.first, c1.second, c1.third)
        val l2 = luminance(c2.first, c2.second, c2.third)
        val light = maxOf(l1, l2)
        val dark = minOf(l1, l2)
        return (light + 0.05) / (dark + 0.05)
    }

    fun matchesCronField(field: String, value: Int, min: Int, max: Int): Boolean {
        val f = field.trim()
        if (f == "*") return true
        return f.split(",").any { part ->
            when {
                part.startsWith("*/") -> {
                    val step = part.removePrefix("*/").toIntOrNull() ?: return@any false
                    step > 0 && (value - min) % step == 0
                }
                part.contains("-") -> {
                    val bounds = part.split("-")
                    val a = bounds.getOrNull(0)?.toIntOrNull() ?: return@any false
                    val b = bounds.getOrNull(1)?.toIntOrNull() ?: return@any false
                    value in a..b && value in min..max
                }
                else -> part.toIntOrNull() == value
            }
        }
    }

    fun nextCronRuns(expr: String, count: Int = 5): List<String> {
        val parts = expr.trim().split(Regex("\\s+"))
        if (parts.size != 5) return listOf("Cron must have 5 fields: min hour dom mon dow")
        val cal = Calendar.getInstance().apply {
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, 1)
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm (EEE)", Locale.getDefault())
        val out = mutableListOf<String>()
        var checked = 0
        while (out.size < count && checked < 60 * 24 * 365) {
            val min = cal.get(Calendar.MINUTE)
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val dom = cal.get(Calendar.DAY_OF_MONTH)
            val mon = cal.get(Calendar.MONTH) + 1
            val dow = cal.get(Calendar.DAY_OF_WEEK) - 1 // 0=Sun
            if (matchesCronField(parts[0], min, 0, 59) &&
                matchesCronField(parts[1], hour, 0, 23) &&
                matchesCronField(parts[2], dom, 1, 31) &&
                matchesCronField(parts[3], mon, 1, 12) &&
                matchesCronField(parts[4], dow, 0, 6)
            ) {
                out.add(fmt.format(cal.time))
            }
            cal.add(Calendar.MINUTE, 1)
            checked++
        }
        return if (out.isEmpty()) listOf("No matching runs found within 1 year") else out
    }

    fun markdownToHtml(md: String): String {
        return md.lines().joinToString("\n") { raw ->
            var line = raw
            line = line.replace(Regex("""\*\*(.+?)\*\*"""), "<strong>$1</strong>")
            line = line.replace(Regex("""\*(.+?)\*"""), "<em>$1</em>")
            line = line.replace(Regex("""`([^`]+)`"""), "<code>$1</code>")
            line = line.replace(Regex("""\[(.+?)]\((https?://[^\s)]+)\)"""), "<a href=\"$2\">$1</a>")
            when {
                line.startsWith("### ") -> "<h3>${line.removePrefix("### ")}</h3>"
                line.startsWith("## ") -> "<h2>${line.removePrefix("## ")}</h2>"
                line.startsWith("# ") -> "<h1>${line.removePrefix("# ")}</h1>"
                line.startsWith("- ") -> "<li>${line.removePrefix("- ")}</li>"
                line.isBlank() -> ""
                else -> "<p>$line</p>"
            }
        }
    }
}

@Composable
fun ChromeUltraLabOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(UltraLabTab.CIDR) }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Memory, contentDescription = null, tint = Color(0xFF00E5FF))
                    Text(
                        text = if (isPersian) "آزمایشگاه فوق‌حرفه‌ای (۱۰ ابزار)" else "Ultra Lab (10 Power Tools)",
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
                UltraLabTab.values().forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(if (isPersian) tab.fa else tab.en, fontSize = 12.sp) }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    UltraLabTab.CIDR -> CidrCalculatorTool(isPersian)
                    UltraLabTab.CRON -> CronParserTool(isPersian)
                    UltraLabTab.HMAC_PW -> HmacPasswordTool(isPersian)
                    UltraLabTab.MD_HTML -> MarkdownHtmlTool(isPersian)
                    UltraLabTab.CSV_JSON -> CsvJsonTool(isPersian)
                    UltraLabTab.COLOR -> ColorContrastTool(isPersian)
                    UltraLabTab.TIME -> TimestampTool(isPersian)
                    UltraLabTab.UUID -> UuidTokenTool(isPersian)
                    UltraLabTab.HTTP_REF -> HttpCodesRefTool(isPersian)
                    UltraLabTab.DL_CALC -> DownloadSpeedCalcTool(isPersian)
                }
            }
        }
    }
}

/* 1. IP & CIDR Subnet Calculator */
@Composable
private fun CidrCalculatorTool(isPersian: Boolean) {
    var cidr by remember { mutableStateOf("192.168.1.10/24") }
    val info = remember(cidr) {
        val parts = cidr.trim().split("/")
        val ipLong = UltraLabEngine.ipToLong(parts.getOrNull(0).orEmpty())
        val prefix = parts.getOrNull(1)?.toIntOrNull()
        if (ipLong == null || prefix == null || prefix !in 0..32) {
            null
        } else {
            val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
            val network = ipLong and mask
            val broadcast = network or (mask.inv() and 0xFFFFFFFFL)
            val total = 1L shl (32 - prefix)
            val usable = if (prefix >= 31) total else (total - 2).coerceAtLeast(0)
            val first = if (prefix >= 31) network else network + 1
            val last = if (prefix >= 31) broadcast else broadcast - 1
            listOf(
                "Network" to UltraLabEngine.longToIp(network),
                "Netmask" to UltraLabEngine.longToIp(mask),
                "Broadcast" to UltraLabEngine.longToIp(broadcast),
                "First Usable" to UltraLabEngine.longToIp(first),
                "Last Usable" to UltraLabEngine.longToIp(last),
                "Total / Usable" to "$total / $usable"
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = cidr, onValueChange = { cidr = it }, modifier = Modifier.fillMaxWidth(), label = { Text("IPv4 / CIDR") }, singleLine = true)
        }
        if (info == null) {
            Text(if (isPersian) "فرمت صحیح نیست (مثال: 192.168.1.10/24)" else "Invalid CIDR (e.g. 192.168.1.10/24)", color = Color(0xFFFF5252), fontSize = 12.sp)
        } else {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    info.forEach { (k, v) ->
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

/* 2. Cron Expression Parser */
@Composable
private fun CronParserTool(isPersian: Boolean) {
    var expr by remember { mutableStateOf("*/15 * * * *") }
    val runs = remember(expr) { UltraLabEngine.nextCronRuns(expr, 5) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = expr, onValueChange = { expr = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Cron (min hour dom mon dow)") }, singleLine = true)
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("*/5 * * * *", "0 * * * *", "0 9 * * *", "0 0 * * 1").forEach { preset ->
                AssistChip(onClick = { expr = preset }, label = { Text(preset, fontSize = 11.sp) })
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (isPersian) "۵ زمان اجرای بعدی:" else "Next 5 runs:", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                runs.forEach { r ->
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text("• $r", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

/* 3. HMAC Signer & Secure Password Generator */
@Composable
private fun HmacPasswordTool(isPersian: Boolean) {
    val context = LocalContext.current
    var pwLen by remember { mutableStateOf(20f) }
    var useSymbols by remember { mutableStateOf(true) }
    var generated by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("payload") }
    var secret by remember { mutableStateOf("my-secret") }
    var sig by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (isPersian) "تولید رمز عبور (${pwLen.toInt()} کاراکتر)" else "Password Generator (${pwLen.toInt()} ch)", fontWeight = FontWeight.Bold)
                Slider(value = pwLen, onValueChange = { pwLen = it }, valueRange = 8f..48f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = useSymbols, onClick = { useSymbols = !useSymbols }, label = { Text("!@#") })
                    Button(modifier = Modifier.weight(1f), onClick = {
                        val base = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
                        val pool = if (useSymbols) base + "!@#$%^&*()-_=+?" else base
                        generated = (1..pwLen.toInt()).map { pool[UltraLabEngine.rng.nextInt(pool.length)] }.joinToString("")
                    }) { Text(if (isPersian) "ساخت رمز" else "Generate") }
                }
                if (generated.isNotBlank()) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(generated, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color(0xFF00E5FF))
                    }
                    TextButton(onClick = { UltraLabEngine.copy(context, generated, isPersian) }) { Text(if (isPersian) "کپی رمز" else "Copy") }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("HMAC Signer", fontWeight = FontWeight.Bold)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(value = msg, onValueChange = { msg = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Message") }, singleLine = true)
                    OutlinedTextField(value = secret, onValueChange = { secret = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Secret") }, singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(modifier = Modifier.weight(1f), onClick = { sig = UltraLabEngine.hmacHex(msg, secret, "HmacSHA256") }) { Text("HMAC-256") }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { sig = UltraLabEngine.hmacHex(msg, secret, "HmacSHA512") }) { Text("HMAC-512") }
                }
                if (sig.isNotBlank()) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(sig, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                    }
                    TextButton(onClick = { UltraLabEngine.copy(context, sig, isPersian) }) { Text(if (isPersian) "کپی امضا" else "Copy") }
                }
            }
        }
    }
}

/* 4. Markdown to HTML */
@Composable
private fun MarkdownHtmlTool(isPersian: Boolean) {
    val context = LocalContext.current
    var md by remember { mutableStateOf("# Ali Browser\n**Fast** and *clean* with `AMOLED`.\n- Item 1\n- [GitHub](https://github.com)") }
    val html = remember(md) { UltraLabEngine.markdownToHtml(md) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = md, onValueChange = { md = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Markdown") }, minLines = 4)
        }
        Button(onClick = { UltraLabEngine.copy(context, html, isPersian) }) {
            Text(if (isPersian) "کپی خروجی HTML" else "Copy HTML")
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(html, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
            }
        }
    }
}

/* 5. CSV / TSV to JSON */
@Composable
private fun CsvJsonTool(isPersian: Boolean) {
    val context = LocalContext.current
    var csv by remember { mutableStateOf("name,role,score\nAli,Dev,99\nSara,PM,95") }
    var jsonOut by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = csv, onValueChange = { csv = it }, modifier = Modifier.fillMaxWidth(), label = { Text("CSV / TSV Input") }, minLines = 4)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(modifier = Modifier.weight(1f), onClick = {
                val lines = csv.lines().map { it.trim() }.filter { it.isNotEmpty() }
                if (lines.size < 2) {
                    jsonOut = "Need header row + at least 1 data row"
                } else {
                    val delim = if (lines.first().contains('\t')) '\t' else ','
                    val headers = lines.first().split(delim).map { it.trim() }
                    val arr = JSONArray()
                    for (i in 1 until lines.size) {
                        val cols = lines[i].split(delim)
                        val obj = JSONObject()
                        headers.forEachIndexed { idx, h -> obj.put(h, cols.getOrNull(idx)?.trim().orEmpty()) }
                        arr.put(obj)
                    }
                    jsonOut = arr.toString(2)
                }
            }) { Text(if (isPersian) "تبدیل به JSON" else "Convert") }
            OutlinedButton(enabled = jsonOut.isNotBlank(), onClick = { UltraLabEngine.copy(context, jsonOut, isPersian) }) {
                Text(if (isPersian) "کپی" else "Copy")
            }
        }
        if (jsonOut.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(jsonOut, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                }
            }
        }
    }
}

/* 6. Color & WCAG Contrast Checker */
@Composable
private fun ColorContrastTool(isPersian: Boolean) {
    var fg by remember { mutableStateOf("#00E5FF") }
    var bg by remember { mutableStateOf("#000000") }
    val c1 = remember(fg) { UltraLabEngine.parseHexColor(fg) }
    val c2 = remember(bg) { UltraLabEngine.parseHexColor(bg) }
    val ratio = remember(c1, c2) { if (c1 != null && c2 != null) UltraLabEngine.contrastRatio(c1, c2) else null }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = fg, onValueChange = { fg = it }, modifier = Modifier.weight(1f), label = { Text("Text Hex") }, singleLine = true)
                OutlinedTextField(value = bg, onValueChange = { bg = it }, modifier = Modifier.weight(1f), label = { Text("BG Hex") }, singleLine = true)
            }
        }
        if (c1 != null && c2 != null && ratio != null) {
            val fgColor = Color(c1.first, c1.second, c1.third)
            val bgColor = Color(c2.first, c2.second, c2.third)
            Box(
                modifier = Modifier.fillMaxWidth().height(84.dp).background(bgColor, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("Ali Browser Preview", color = fgColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(String.format("Contrast Ratio: %.2f : 1", ratio), fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                    Text("WCAG AA (Normal 4.5:1): ${if (ratio >= 4.5) "PASS ✓" else "FAIL ✕"}", fontSize = 12.sp)
                    Text("WCAG AAA (Normal 7.0:1): ${if (ratio >= 7.0) "PASS ✓" else "FAIL ✕"}", fontSize = 12.sp)
                    Text("RGB FG: (${c1.first}, ${c1.second}, ${c1.third}) • RGB BG: (${c2.first}, ${c2.second}, ${c2.third})", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        } else {
            Text(if (isPersian) "کد رنگ هگز ۶ رقمی معتبر وارد کنید." else "Enter valid 6-digit hex colors.", color = Color(0xFFFF5252), fontSize = 12.sp)
        }
    }
}

/* 7. Unix Timestamp & Date Converter */
@Composable
private fun TimestampTool(isPersian: Boolean) {
    val context = LocalContext.current
    var epochInput by remember { mutableStateOf((System.currentTimeMillis() / 1000L).toString()) }
    val fmtUtc = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") } }
    val fmtLoc = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }

    val parsedMs = remember(epochInput) {
        val raw = epochInput.trim().toLongOrNull() ?: return@remember null
        if (epochInput.trim().length <= 10) raw * 1000L else raw
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = epochInput, onValueChange = { epochInput = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Unix Epoch (sec or ms)") }, singleLine = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { epochInput = (System.currentTimeMillis() / 1000L).toString() }) {
                Text(if (isPersian) "الان (ثانیه)" else "Now (sec)")
            }
            OutlinedButton(onClick = { epochInput = System.currentTimeMillis().toString() }) {
                Text(if (isPersian) "الان (ms)" else "Now (ms)")
            }
            OutlinedButton(onClick = { UltraLabEngine.copy(context, epochInput, isPersian) }) {
                Text(if (isPersian) "کپی" else "Copy")
            }
        }
        parsedMs?.let { ms ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Local: ${fmtLoc.format(Date(ms))}", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        Text("UTC:   ${fmtUtc.format(Date(ms))}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color(0xFF00E5FF))
                    }
                }
            }
        }
    }
}

/* 8. Batch UUID / Token Generator */
@Composable
private fun UuidTokenTool(isPersian: Boolean) {
    val context = LocalContext.current
    var out by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { out = (1..5).joinToString("\n") { UUID.randomUUID().toString() } }) { Text("5x UUID v4") }
            OutlinedButton(onClick = {
                out = (1..3).joinToString("\n") {
                    val b = ByteArray(24).also { UltraLabEngine.rng.nextBytes(it) }
                    android.util.Base64.encodeToString(b, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
                }
            }) { Text("3x API Token") }
            OutlinedButton(onClick = {
                val b = ByteArray(32).also { UltraLabEngine.rng.nextBytes(it) }
                out = b.joinToString("") { "%02x".format(it) }
            }) { Text("256-bit Hex") }
        }
        if (out.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(out, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                    TextButton(onClick = { UltraLabEngine.copy(context, out, isPersian) }) {
                        Text(if (isPersian) "کپی همه" else "Copy All")
                    }
                }
            }
        }
    }
}

/* 9. HTTP Status & Security Headers Reference */
@Composable
private fun HttpCodesRefTool(isPersian: Boolean) {
    var query by remember { mutableStateOf("") }
    val codes = remember {
        listOf(
            "200 OK" to "Request succeeded.",
            "201 Created" to "Resource created successfully.",
            "204 No Content" to "Succeeded with no response body.",
            "301 Moved Permanently" to "URL permanently redirected.",
            "302 Found" to "Temporary redirect.",
            "304 Not Modified" to "Cached version is still valid.",
            "400 Bad Request" to "Malformed syntax or invalid parameters.",
            "401 Unauthorized" to "Authentication required or invalid token.",
            "403 Forbidden" to "Server understood request but refused it.",
            "404 Not Found" to "Requested resource does not exist.",
            "429 Too Many Requests" to "Rate limit exceeded.",
            "500 Internal Server Error" to "Unexpected server error.",
            "502 Bad Gateway" to "Invalid response from upstream server.",
            "503 Service Unavailable" to "Server temporarily overloaded or down.",
            "HSTS" to "Forces HTTPS connections in browsers.",
            "CSP" to "Restricts allowed scripts/sources to stop XSS.",
            "CORS" to "Controls cross-origin resource access."
        )
    }
    val filtered = remember(query) {
        if (query.isBlank()) codes
        else codes.filter { it.first.contains(query, true) || it.second.contains(query, true) }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(if (isPersian) "جستجو (404, 502, CSP...)" else "Search (404, 502, CSP...)") }
        )
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filtered) { (code, desc) ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(code, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 12.sp)
                            Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/* 10. Download Time & Size Calculator */
@Composable
private fun DownloadSpeedCalcTool(isPersian: Boolean) {
    var sizeGb by remember { mutableStateOf("2.5") }
    var speedMbps by remember { mutableStateOf("40") }

    val resultText = remember(sizeGb, speedMbps) {
        val gb = sizeGb.toDoubleOrNull() ?: 0.0
        val mbps = speedMbps.toDoubleOrNull() ?: 0.0
        if (gb <= 0.0 || mbps <= 0.0) {
            null
        } else {
            val totalMb = gb * 1024.0
            val mbPerSec = mbps / 8.0
            val secs = (totalMb / mbPerSec).toLong()
            val h = secs / 3600
            val m = (secs % 3600) / 60
            val s = secs % 60
            String.format("Speed: %.2f MB/s • Size: %.0f MB\nETA: %02dh %02dm %02ds", mbPerSec, totalMb, h, m, s)
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = sizeGb, onValueChange = { sizeGb = it }, modifier = Modifier.fillMaxWidth(), label = { Text("File Size (GB)") }, singleLine = true)
            OutlinedTextField(value = speedMbps, onValueChange = { speedMbps = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Speed (Mbps)") }, singleLine = true)
        }
        resultText?.let {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(it, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color(0xFF00E5FF), modifier = Modifier.padding(14.dp))
                }
            }
        }
    }
}
