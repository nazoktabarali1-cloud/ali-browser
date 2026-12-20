package com.ali.browser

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
import java.util.concurrent.TimeUnit

data class EndpointPingResult(
    val name: String,
    val url: String,
    val ok: Boolean,
    val code: Int,
    val latencyMs: Long
)

private object NetworkProbeClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .build()

    suspend fun fetchPublicIp(): String = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url("https://api.ipify.org").build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string()?.trim().orEmpty() else "Unavailable"
            }
        } catch (_: Exception) {
            "Unavailable"
        }
    }

    suspend fun pingUrl(name: String, url: String): EndpointPingResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                val ms = System.currentTimeMillis() - start
                EndpointPingResult(name, url, resp.code in 200..499, resp.code, ms)
            }
        } catch (_: Exception) {
            EndpointPingResult(name, url, false, 0, System.currentTimeMillis() - start)
        }
    }
}

@Composable
fun NetworkDiagnosticsOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var publicIp by remember { mutableStateOf("--") }
    var isRunning by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<EndpointPingResult>>(emptyList()) }
    var customHost by remember { mutableStateOf("https://www.google.com") }

    val targets = remember {
        listOf(
            "Cloudflare DoH" to "https://cloudflare-dns.com/dns-query?name=example.com&type=A",
            "Google DoH" to "https://dns.google/resolve?name=example.com&type=A",
            "Quad9 DNS" to "https://dns.quad9.net:5053/dns-query",
            "GitHub" to "https://github.com"
        )
    }

    fun runAll() {
        isRunning = true
        results = emptyList()
        scope.launch {
            publicIp = NetworkProbeClient.fetchPublicIp()
            val list = mutableListOf<EndpointPingResult>()
            targets.forEach { (name, url) ->
                list.add(NetworkProbeClient.pingUrl(name, url))
                results = list.toList()
            }
            if (customHost.startsWith("http", ignoreCase = true)) {
                list.add(NetworkProbeClient.pingUrl("Custom", customHost.trim()))
                results = list.toList()
            }
            isRunning = false
        }
    }

    LaunchedEffect(Unit) { runAll() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "تست شبکه و DoH" else "Network & DoH Probe",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isPersian) "IP عمومی فعلی" else "Current Public IP",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(publicIp, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                            OutlinedTextField(
                                value = customHost,
                                onValueChange = { customHost = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Custom URL to ping") },
                                singleLine = true
                            )
                        }
                        Button(onClick = { runAll() }, enabled = !isRunning, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isRunning) (if (isPersian) "در حال تست..." else "Testing...") else (if (isPersian) "اجرای تست" else "Run Diagnostics"))
                        }
                    }
                }
            }

            items(results, key = { it.name + it.url }) { res ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(res.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                text = if (res.ok) "HTTP ${res.code}" else "Failed / Timeout",
                                fontSize = 11.sp,
                                color = if (res.ok) Color(0xFF00E676) else Color(0xFFFF5252)
                            )
                        }
                        Text(
                            text = "${res.latencyMs} ms",
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = when {
                                !res.ok -> Color(0xFFFF5252)
                                res.latencyMs < 350 -> Color(0xFF00E676)
                                else -> Color(0xFFFFB300)
                            }
                        )
                    }
                }
            }
        }
    }
}
