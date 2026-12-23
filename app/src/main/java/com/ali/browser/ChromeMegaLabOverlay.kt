package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

private enum class MegaLabTab(val fa: String, val en: String) {
    JSON_DIFF("JSON و Diff", "JSON & Diff"),
    CRYPTO("رمزنگاری AES", "AES Crypto"),
    HTTP_LAB("بازرس HTTP", "HTTP Lab"),
    JWT("رمزگشای JWT", "JWT Decoder"),
    EXTRACTOR("استخراج لینک", "Extractor"),
    LATENCY("تست پینگ", "Latency Lab"),
    REGEX("آزمایشگاه Regex", "Regex Studio"),
    DNS("استعلام DNS", "DNS / IP"),
    SEO("ممیزی سئو", "SEO Audit"),
    CODEC("مبدل کد", "Codec Lab")
}

private object MegaLabEngine {
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun shaDigest(text: String, algo: String): String {
        val bytes = MessageDigest.getInstance(algo).digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 65536, 256)
        val secret = factory.generateSecret(spec)
        return SecretKeySpec(secret.encoded, "AES")
    }

    fun aesEncrypt(plainText: String, passphrase: String): String {
        val rng = SecureRandom()
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val key = deriveAesKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(salt.size + iv.size + encrypted.size)
        System.arraycopy(salt, 0, packed, 0, salt.size)
        System.arraycopy(iv, 0, packed, salt.size, iv.size)
        System.arraycopy(encrypted, 0, packed, salt.size + iv.size, encrypted.size)
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    fun aesDecrypt(encoded: String, passphrase: String): String {
        val packed = Base64.decode(encoded.trim(), Base64.DEFAULT)
        require(packed.size > 28) { "Invalid ciphertext length" }
        val salt = packed.copyOfRange(0, 16)
        val iv = packed.copyOfRange(16, 28)
        val cipherBytes = packed.copyOfRange(28, packed.size)
        val key = deriveAesKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(cipherBytes)
        return String(plain, Charsets.UTF_8)
    }

    fun decodeBase64Url(segment: String): String {
        val padded = segment.replace('-', '+').replace('_', '/').let {
            it + "=".repeat((4 - it.length % 4) % 4)
        }
        return String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
    }

    fun copyToClipboard(context: Context, label: String, text: String, isPersian: Boolean) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
    }

    fun normalizeUrl(raw: String): String {
        val t = raw.trim()
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
    }

    fun extractHost(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("https://").removePrefix("http://")
            .substringBefore("/").substringBefore("?").substringBefore(":")
        return cleaned.trim()
    }
}

@Composable
fun ChromeMegaLabOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(MegaLabTab.JSON_DIFF) }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Science, contentDescription = null, tint = Color(0xFF00E5FF))
                    Text(
                        text = if (isPersian) "آزمایشگاه فوق‌پیشرفته (۱۰ ابزار)" else "Mega Lab (10 Power Tools)",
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
                MegaLabTab.values().forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(if (isPersian) tab.fa else tab.en, fontSize = 12.sp) }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    MegaLabTab.JSON_DIFF -> JsonDiffTool(isPersian)
                    MegaLabTab.CRYPTO -> AesCryptoTool(isPersian)
                    MegaLabTab.HTTP_LAB -> HttpInspectorTool(currentUrl, isPersian)
                    MegaLabTab.JWT -> JwtDecoderTool(isPersian)
                    MegaLabTab.EXTRACTOR -> LinkMediaExtractorTool(currentUrl, isPersian, onOpenUrl)
                    MegaLabTab.LATENCY -> LatencyProbeTool(currentUrl, isPersian)
                    MegaLabTab.REGEX -> RegexStudioTool(isPersian)
                    MegaLabTab.DNS -> DnsProbeTool(currentUrl, isPersian)
                    MegaLabTab.SEO -> SeoMetaAuditTool(currentUrl, isPersian)
                    MegaLabTab.CODEC -> CodecStudioTool(isPersian)
                }
            }
        }
    }
}

/* 1. JSON Formatter & Line Diff */
@Composable
private fun JsonDiffTool(isPersian: Boolean) {
    val context = LocalContext.current
    var inputA by remember { mutableStateOf("{\"app\":\"Ali\",\"ver\":\"1.2\"}") }
    var inputB by remember { mutableStateOf("{\"app\":\"Ali\",\"ver\":\"1.3\",\"theme\":\"amoled\"}") }
    var output by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = inputA, onValueChange = { inputA = it }, modifier = Modifier.fillMaxWidth(), label = { Text("JSON / Text A") }, minLines = 3)
            OutlinedTextField(value = inputB, onValueChange = { inputB = it }, modifier = Modifier.fillMaxWidth(), label = { Text("JSON / Text B") }, minLines = 3)
        }
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = {
                output = runCatching {
                    val t = inputA.trim()
                    if (t.startsWith("[")) JSONArray(t).toString(2) else JSONObject(t).toString(2)
                }.getOrElse { "JSON Error: ${it.message}" }
            }) { Text("Format A") }
            OutlinedButton(onClick = {
                output = runCatching {
                    val t = inputA.trim()
                    if (t.startsWith("[")) JSONArray(t).toString() else JSONObject(t).toString()
                }.getOrElse { "JSON Error: ${it.message}" }
            }) { Text("Minify A") }
            OutlinedButton(onClick = {
                val linesA = inputA.lines()
                val linesB = inputB.lines()
                val maxLen = maxOf(linesA.size, linesB.size)
                val sb = StringBuilder()
                for (i in 0 until maxLen) {
                    val a = linesA.getOrNull(i)
                    val b = linesB.getOrNull(i)
                    when {
                        a == b -> sb.appendLine("  ${i + 1}: ${a.orEmpty()}")
                        else -> {
                            if (a != null) sb.appendLine("- ${i + 1}: $a")
                            if (b != null) sb.appendLine("+ ${i + 1}: $b")
                        }
                    }
                }
                output = sb.toString().trimEnd()
            }) { Text(if (isPersian) "مقایسه Diff" else "Diff A vs B") }
            OutlinedButton(onClick = { MegaLabEngine.copyToClipboard(context, "json", output, isPersian) }, enabled = output.isNotBlank()) {
                Text(if (isPersian) "کپی" else "Copy")
            }
        }
        if (output.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(output, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                }
            }
        }
    }
}

/* 2. AES-GCM 256-bit Crypto & Hash Lab */
@Composable
private fun AesCryptoTool(isPersian: Boolean) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Text / Ciphertext") }, minLines = 3)
            OutlinedTextField(value = passphrase, onValueChange = { passphrase = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Passphrase") }, singleLine = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(modifier = Modifier.weight(1f), enabled = text.isNotBlank() && passphrase.isNotBlank(), onClick = {
                result = runCatching { MegaLabEngine.aesEncrypt(text, passphrase) }.getOrElse { "Error: ${it.message}" }
            }) { Text("Encrypt AES") }
            OutlinedButton(modifier = Modifier.weight(1f), enabled = text.isNotBlank() && passphrase.isNotBlank(), onClick = {
                result = runCatching { MegaLabEngine.aesDecrypt(text, passphrase) }.getOrElse { "Decrypt Failed: ${it.message}" }
            }) { Text("Decrypt AES") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(onClick = { result = MegaLabEngine.shaDigest(text, "SHA-256") }, label = { Text("SHA-256") })
            AssistChip(onClick = { result = MegaLabEngine.shaDigest(text, "SHA-512") }, label = { Text("SHA-512") })
            AssistChip(onClick = { result = MegaLabEngine.shaDigest(text, "MD5") }, label = { Text("MD5") })
        }
        if (result.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(result, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                    TextButton(onClick = { MegaLabEngine.copyToClipboard(context, "crypto", result, isPersian) }) {
                        Text(if (isPersian) "کپی خروجی" else "Copy Result")
                    }
                }
            }
        }
    }
}

/* 3. HTTP Inspector */
@Composable
private fun HttpInspectorTool(currentUrl: String, isPersian: Boolean) {
    val scope = rememberCoroutineScope()
    var url by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://httpbin.org/get" }) }
    var method by remember { mutableStateOf("GET") }
    var body by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = url, onValueChange = { url = it }, modifier = Modifier.fillMaxWidth(), label = { Text("URL") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("GET", "HEAD", "POST").forEach { m ->
                    FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) })
                }
            }
            if (method == "POST") {
                OutlinedTextField(value = body, onValueChange = { body = it }, modifier = Modifier.fillMaxWidth(), label = { Text("JSON Body") }, minLines = 2)
            }
        }
        Button(enabled = !loading && url.isNotBlank(), onClick = {
            loading = true
            scope.launch {
                output = withContext(Dispatchers.IO) {
                    runCatching {
                        val t0 = System.currentTimeMillis()
                        val b = Request.Builder().url(MegaLabEngine.normalizeUrl(url))
                        when (method) {
                            "HEAD" -> b.head()
                            "POST" -> b.post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                            else -> b.get()
                        }
                        MegaLabEngine.httpClient.newCall(b.build()).execute().use { resp ->
                            val ms = System.currentTimeMillis() - t0
                            val tls = resp.handshake?.tlsVersion?.javaName ?: "N/A"
                            val hdrs = resp.headers.names().joinToString("\n") { "$it: ${resp.header(it)}" }
                            val snippet = if (method == "HEAD") "" else resp.body?.string().orEmpty().take(1500)
                            "HTTP ${resp.code} (${ms} ms) • TLS: $tls\n\n--- HEADERS ---\n$hdrs\n\n--- BODY ---\n$snippet"
                        }
                    }.getOrElse { "Request Error: ${it.message}" }
                }
                loading = false
            }
        }) { Text(if (loading) "..." else if (isPersian) "ارسال درخواست" else "Send Request") }
        if (output.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(output, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                }
            }
        }
    }
}

/* 4. JWT Decoder */
@Composable
private fun JwtDecoderTool(isPersian: Boolean) {
    var token by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = token, onValueChange = { token = it }, modifier = Modifier.fillMaxWidth(), label = { Text("JWT Token") }, minLines = 3)
        }
        Button(onClick = {
            val parts = token.trim().split(".")
            output = if (parts.size != 3) {
                if (isPersian) "توکن JWT باید ۳ بخش جداشده با نقطه داشته باشد." else "JWT must have 3 dot-separated parts."
            } else {
                runCatching {
                    val h = JSONObject(MegaLabEngine.decodeBase64Url(parts[0])).toString(2)
                    val pObj = JSONObject(MegaLabEngine.decodeBase64Url(parts[1]))
                    val p = pObj.toString(2)
                    val expNote = if (pObj.has("exp")) {
                        val expMs = pObj.optLong("exp") * 1000L
                        val d = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(expMs))
                        val status = if (System.currentTimeMillis() > expMs) "EXPIRED" else "VALID"
                        "\nEXP: $d ($status)"
                    } else ""
                    "HEADER:\n$h\n\nPAYLOAD:\n$p$expNote"
                }.getOrElse { "Decode Error: ${it.message}" }
            }
        }) { Text(if (isPersian) "رمزگشایی JWT" else "Decode JWT") }
        if (output.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(output, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                }
            }
        }
    }
}

/* 5. Link & Media Extractor */
@Composable
private fun LinkMediaExtractorTool(currentUrl: String, isPersian: Boolean, onOpenUrl: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://example.com" }) }
    var loading by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(value = url, onValueChange = { url = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("URL") })
            }
            Button(enabled = !loading, onClick = {
                loading = true
                scope.launch {
                    items = withContext(Dispatchers.IO) {
                        runCatching {
                            val req = Request.Builder().url(MegaLabEngine.normalizeUrl(url)).build()
                            val html = MegaLabEngine.httpClient.newCall(req).execute().use { it.body?.string().orEmpty() }
                            val found = mutableListOf<Pair<String, String>>()
                            Regex("""href=["'](https?://[^"'#\s]+)["']""", RegexOption.IGNORE_CASE)
                                .findAll(html).map { it.groupValues[1] }.distinct().take(25)
                                .forEach { found.add("LINK" to it) }
                            Regex("""src=["'](https?://[^"'#\s]+\.(?:png|jpg|jpeg|webp|svg|mp4|mp3|webm))["']""", RegexOption.IGNORE_CASE)
                                .findAll(html).map { it.groupValues[1] }.distinct().take(20)
                                .forEach { found.add("MEDIA" to it) }
                            Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
                                .findAll(html).map { it.value }.distinct().take(10)
                                .forEach { found.add("EMAIL" to it) }
                            found
                        }.getOrDefault(emptyList())
                    }
                    loading = false
                }
            }) { Text(if (loading) "..." else if (isPersian) "اسکن" else "Extract") }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items) { (type, value) ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (type == "EMAIL") MegaLabEngine.copyToClipboard(context, "email", value, isPersian)
                        else onOpenUrl(value)
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(type, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(value, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/* 6. Ping & Latency Benchmark */
@Composable
private fun LatencyProbeTool(currentUrl: String, isPersian: Boolean) {
    val scope = rememberCoroutineScope()
    var url by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://www.google.com" }) }
    var loading by remember { mutableStateOf(false) }
    var samples by remember { mutableStateOf<List<Long>>(emptyList()) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(value = url, onValueChange = { url = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("Target URL") })
            }
            Button(enabled = !loading, onClick = {
                loading = true
                samples = emptyList()
                scope.launch {
                    val list = mutableListOf<Long>()
                    repeat(5) {
                        val ms = withContext(Dispatchers.IO) {
                            val t0 = System.currentTimeMillis()
                            runCatching {
                                val req = Request.Builder().url(MegaLabEngine.normalizeUrl(url)).head().build()
                                MegaLabEngine.httpClient.newCall(req).execute().use { }
                                (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                            }.getOrDefault(-1L)
                        }
                        list.add(ms)
                        samples = list.toList()
                    }
                    loading = false
                }
            }) { Text(if (loading) "..." else if (isPersian) "تست ۵ بار" else "Probe x5") }
        }

        val ok = samples.filter { it > 0 }
        if (ok.isNotEmpty()) {
            val min = ok.minOrNull() ?: 0L
            val max = ok.maxOrNull() ?: 1L
            val avg = ok.average().toLong()
            val jitter = max - min
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Text("Min: ${min}ms • Avg: ${avg}ms • Max: ${max}ms • Jitter: ${jitter}ms", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFF00E5FF), modifier = Modifier.padding(12.dp))
            }
            samples.forEachIndexed { i, ms ->
                val frac = if (ms > 0) (ms.toFloat() / max.toFloat()).coerceIn(0.08f, 1f) else 1f
                val col = if (ms > 0) Color(0xFF00E676) else Color(0xFFFF5252)
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Probe #${i + 1}", fontSize = 11.sp)
                            Text(if (ms > 0) "$ms ms" else "FAIL", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = col)
                        }
                        Box(modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.08f))) {
                            Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(frac).background(col))
                        }
                    }
                }
            }
        }
    }
}

/* 7. Regex Studio */
@Composable
private fun RegexStudioTool(isPersian: Boolean) {
    var pattern by remember { mutableStateOf("""https?://[^\s]+""") }
    var text by remember { mutableStateOf("Test https://github.com and https://google.com") }
    var replacement by remember { mutableStateOf("[LINK]") }
    var ignoreCase by remember { mutableStateOf(true) }

    val eval = remember(pattern, text, ignoreCase, replacement) {
        runCatching {
            val opts = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            val rx = Regex(pattern, opts)
            val matches = rx.findAll(text).map { it.value }.toList()
            val replaced = rx.replace(text, replacement)
            Triple(matches, replaced, "")
        }.getOrElse { Triple(emptyList(), "", it.message ?: "Invalid regex") }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = pattern, onValueChange = { pattern = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Pattern") }, singleLine = true)
            OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Sample Text") }, minLines = 3)
            OutlinedTextField(value = replacement, onValueChange = { replacement = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Replacement") }, singleLine = true)
        }
        FilterChip(selected = ignoreCase, onClick = { ignoreCase = !ignoreCase }, label = { Text("Ignore Case (i)") })
        if (eval.third.isNotBlank()) {
            Text(eval.third, color = Color(0xFFFF5252), fontSize = 12.sp)
        } else {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (isPersian) "تطابق‌ها: ${eval.first.size}" else "Matches: ${eval.first.size}", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(eval.first.joinToString("\n").ifBlank { "(none)" }, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("Replaced:\n${eval.second}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/* 8. DNS & IP Probe (Local + DoH) */
@Composable
private fun DnsProbeTool(currentUrl: String, isPersian: Boolean) {
    val scope = rememberCoroutineScope()
    var domain by remember(currentUrl) { mutableStateOf(MegaLabEngine.extractHost(currentUrl).ifBlank { "github.com" }) }
    var rType by remember { mutableStateOf("A") }
    var output by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = domain, onValueChange = { domain = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Domain") }, singleLine = true)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("A", "AAAA", "MX", "TXT", "CNAME", "NS").forEach { t ->
                    FilterChip(selected = rType == t, onClick = { rType = t }, label = { Text(t) })
                }
            }
        }
        Button(enabled = !loading && domain.isNotBlank(), onClick = {
            loading = true
            scope.launch {
                output = withContext(Dispatchers.IO) {
                    val host = MegaLabEngine.extractHost(domain)
                    val localIps = runCatching {
                        InetAddress.getAllByName(host).joinToString(", ") { it.hostAddress.orEmpty() }
                    }.getOrDefault("Unavailable")
                    val doh = runCatching {
                        val req = Request.Builder()
                            .url("https://cloudflare-dns.com/dns-query?name=${URLEncoder.encode(host, "UTF-8")}&type=$rType")
                            .header("Accept", "application/dns-json")
                            .build()
                        MegaLabEngine.httpClient.newCall(req).execute().use { resp ->
                            val json = JSONObject(resp.body?.string().orEmpty())
                            val ans = json.optJSONArray("Answer") ?: return@use "No records"
                            (0 until ans.length()).joinToString("\n") { i ->
                                val o = ans.getJSONObject(i)
                                "${o.optString("name")}  TTL=${o.optInt("TTL")}  ${o.optString("data")}"
                            }
                        }
                    }.getOrElse { "DoH Error: ${it.message}" }
                    "System IPs: $localIps\n\nDoH ($rType):\n$doh"
                }
                loading = false
            }
        }) { Text(if (loading) "..." else if (isPersian) "استعلام DNS" else "Lookup DNS") }
        if (output.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(output, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                }
            }
        }
    }
}

/* 9. SEO & Meta Auditor */
@Composable
private fun SeoMetaAuditTool(currentUrl: String, isPersian: Boolean) {
    val scope = rememberCoroutineScope()
    var url by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://github.com" }) }
    var loading by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(value = url, onValueChange = { url = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("URL") })
            }
            Button(enabled = !loading, onClick = {
                loading = true
                scope.launch {
                    report = withContext(Dispatchers.IO) {
                        runCatching {
                            val req = Request.Builder().url(MegaLabEngine.normalizeUrl(url)).build()
                            val html = MegaLabEngine.httpClient.newCall(req).execute().use { it.body?.string().orEmpty() }
                            val title = Regex("(?is)<title[^>]*>(.*?)</title>").find(html)?.groupValues?.get(1)?.trim().orEmpty()
                            val desc = Regex("""(?is)<meta[^>]*name=["']description["'][^>]*content=["'](.*?)["']""").find(html)?.groupValues?.get(1)?.trim().orEmpty()
                            val ogTitle = Regex("""(?is)<meta[^>]*property=["']og:title["'][^>]*content=["'](.*?)["']""").find(html)?.groupValues?.get(1)?.trim().orEmpty()
                            val canonical = Regex("""(?is)<link[^>]*rel=["']canonical["'][^>]*href=["'](.*?)["']""").find(html)?.groupValues?.get(1)?.trim().orEmpty()
                            val h1 = Regex("(?i)<h1\\b").findAll(html).count()
                            val h2 = Regex("(?i)<h2\\b").findAll(html).count()
                            val h3 = Regex("(?i)<h3\\b").findAll(html).count()
                            val plainWords = html.replace(Regex("(?is)<script.*?>.*?</script>|<style.*?>.*?</style>|<[^>]+>"), " ")
                                .trim().split(Regex("\\s+")).count { it.isNotBlank() }
                            "Title (${title.length} ch): $title\n\nMeta Description (${desc.length} ch): ${desc.ifBlank { "Missing" }}\n\nOG Title: ${ogTitle.ifBlank { "Missing" }}\nCanonical: ${canonical.ifBlank { "Missing" }}\n\nHeadings: H1=$h1 | H2=$h2 | H3=$h3\nEstimated Words: $plainWords"
                        }.getOrElse { "Audit Error: ${it.message}" }
                    }
                    loading = false
                }
            }) { Text(if (loading) "..." else if (isPersian) "ممیزی" else "Audit") }
        }
        if (report.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Text(report, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(12.dp))
            }
        }
    }
}

/* 10. Codec Studio (Base64 / URL / Hex / HTML Escape) */
@Composable
private fun CodecStudioTool(isPersian: Boolean) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Input") }, minLines = 3)
        }
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(onClick = { output = Base64.encodeToString(input.toByteArray(Charsets.UTF_8), Base64.NO_WRAP) }, label = { Text("B64+") })
            AssistChip(onClick = {
                output = runCatching { String(Base64.decode(input.trim(), Base64.DEFAULT), Charsets.UTF_8) }.getOrElse { "Invalid Base64" }
            }, label = { Text("B64-") })
            AssistChip(onClick = { output = runCatching { URLEncoder.encode(input, "UTF-8") }.getOrDefault(input) }, label = { Text("URL+") })
            AssistChip(onClick = { output = runCatching { URLDecoder.decode(input, "UTF-8") }.getOrDefault(input) }, label = { Text("URL-") })
            AssistChip(onClick = {
                output = input.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) }
            }, label = { Text("Hex+") })
            AssistChip(onClick = {
                output = runCatching {
                    val clean = input.replace(" ", "").trim()
                    val bytes = ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
                    String(bytes, Charsets.UTF_8)
                }.getOrElse { "Invalid Hex" }
            }, label = { Text("Hex-") })
            AssistChip(onClick = {
                output = input.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
            }, label = { Text("HTML Esc") })
        }
        if (output.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(output, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                    TextButton(onClick = { MegaLabEngine.copyToClipboard(context, "codec", output, isPersian) }) {
                        Text(if (isPersian) "کپی" else "Copy")
                    }
                }
            }
        }
    }
}
