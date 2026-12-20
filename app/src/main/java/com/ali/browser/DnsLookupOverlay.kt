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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class DnsAnswerRecord(
    val name: String,
    val type: Int,
    val ttl: Int,
    val data: String
)

private object DohResolverClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun resolve(domain: String, recordType: String, useGoogle: Boolean): Result<Pair<List<DnsAnswerRecord>, String>> =
        withContext(Dispatchers.IO) {
            try {
                val cleanDomain = domain.trim()
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .substringBefore("/")
                    .substringBefore(":")
                if (cleanDomain.isBlank()) {
                    return@withContext Result.failure(IllegalArgumentException("Enter a valid domain"))
                }
                val encoded = URLEncoder.encode(cleanDomain, "UTF-8")
                val url = if (useGoogle) {
                    "https://dns.google/resolve?name=$encoded&type=$recordType"
                } else {
                    "https://cloudflare-dns.com/dns-query?name=$encoded&type=$recordType"
                }
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/dns-json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                    val body = resp.body?.string().orEmpty()
                    val root = JSONObject(body)
                    val arr = root.optJSONArray("Answer")
                    val list = mutableListOf<DnsAnswerRecord>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            list.add(
                                DnsAnswerRecord(
                                    name = o.optString("name"),
                                    type = o.optInt("type"),
                                    ttl = o.optInt("TTL"),
                                    data = o.optString("data")
                                )
                            )
                        }
                    }
                    Result.success(list to root.toString(2))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}

@Composable
fun DnsLookupOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val defaultDomain = remember(currentUrl) {
        currentUrl.removePrefix("https://").removePrefix("http://").substringBefore("/").ifBlank { "github.com" }
    }

    var domain by remember { mutableStateOf(defaultDomain) }
    var recordType by remember { mutableStateOf("A") }
    var useGoogle by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var records by remember { mutableStateOf<List<DnsAnswerRecord>>(emptyList()) }
    var rawJson by remember { mutableStateOf("") }

    val types = listOf("A", "AAAA", "MX", "TXT", "CNAME", "NS", "SOA")

    fun runQuery() {
        isLoading = true
        errorMsg = ""
        scope.launch {
            val res = DohResolverClient.resolve(domain, recordType, useGoogle)
            isLoading = false
            res.onSuccess { (list, raw) ->
                records = list
                rawJson = raw
            }.onFailure {
                records = emptyList()
                rawJson = ""
                errorMsg = it.message ?: "Lookup failed"
            }
        }
    }

    LaunchedEffect(Unit) { runQuery() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "مفسر رکوردهای DNS" else "DNS Record Lookup",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = domain,
                        onValueChange = { domain = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Domain") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)
                    )
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    types.forEach { t ->
                        FilterChip(selected = recordType == t, onClick = { recordType = t }, label = { Text(t) })
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = !useGoogle, onClick = { useGoogle = false }, label = { Text("Cloudflare DoH") })
                    FilterChip(selected = useGoogle, onClick = { useGoogle = true }, label = { Text("Google DoH") })
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { runQuery() }, enabled = !isLoading) {
                        Text(if (isPersian) "استعلام" else "Resolve")
                    }
                }
            }

            if (isLoading) {
                item { Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            } else if (errorMsg.isNotBlank()) {
                item { Text(errorMsg, color = Color(0xFFFF5252), fontSize = 12.sp) }
            } else if (records.isEmpty() && rawJson.isNotBlank()) {
                item { Text(if (isPersian) "رکوردی برای $recordType یافت نشد." else "No $recordType records found.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }

            items(records) { r ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(r.name, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            Text("TTL: ${r.ttl}s", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(r.data, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (rawJson.isNotBlank()) {
                item {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("dns_json", rawJson))
                            Toast.makeText(context, if (isPersian) "JSON کپی شد" else "Raw JSON copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPersian) "کپی خروجی خام JSON" else "Copy Raw JSON")
                    }
                }
            }
        }
    }
}
