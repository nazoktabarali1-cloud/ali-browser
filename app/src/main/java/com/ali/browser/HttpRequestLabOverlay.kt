package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

private data class HttpLabResponse(
    val code: Int,
    val message: String,
    val latencyMs: Long,
    val sizeBytes: Long,
    val headersText: String,
    val bodyText: String
)

private object HttpLabClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun send(
        method: String,
        url: String,
        rawHeaders: String,
        rawBody: String
    ): Result<HttpLabResponse> = withContext(Dispatchers.IO) {
        try {
            val builder = Request.Builder().url(url.trim())
            rawHeaders.lines().forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val k = line.substring(0, idx).trim()
                    val v = line.substring(idx + 1).trim()
                    if (k.isNotBlank()) builder.header(k, v)
                }
            }

            val reqBody = when (method.uppercase()) {
                "POST", "PUT", "PATCH", "DELETE" -> {
                    val ct = rawHeaders.lines()
                        .firstOrNull { it.startsWith("Content-Type:", ignoreCase = true) }
                        ?.substringAfter(":")
                        ?.trim()
                        ?: "application/json; charset=utf-8"
                    rawBody.toRequestBody(ct.toMediaTypeOrNull())
                }
                else -> null
            }

            builder.method(method.uppercase(), reqBody)
            val start = System.currentTimeMillis()
            client.newCall(builder.build()).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - start
                val body = resp.body?.string().orEmpty()
                val headersStr = resp.headers.toMultimap().entries.joinToString("\n") { (k, vals) ->
                    "$k: ${vals.joinToString(", ")}"
                }
                Result.success(
                    HttpLabResponse(
                        code = resp.code,
                        message = resp.message,
                        latencyMs = elapsed,
                        sizeBytes = body.toByteArray(Charsets.UTF_8).size.toLong(),
                        headersText = headersStr,
                        bodyText = body.take(50_000)
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

@Composable
fun HttpRequestLabOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val methods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD")

    var method by remember { mutableStateOf("GET") }
    var url by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://httpbin.org/get" }) }
    var headers by remember { mutableStateOf("Accept: application/json\nUser-Agent: AliBrowser-Lab/1.2") }
    var body by remember { mutableStateOf("{\n  \"hello\": \"world\"\n}") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var response by remember { mutableStateOf<HttpLabResponse?>(null) }
    var respTab by remember { mutableStateOf(0) } // 0=Body, 1=Headers

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Api, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "آزمایشگاه HTTP / API" else "HTTP Request Lab",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    methods.forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) })
                    }
                }
            }

            item {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Endpoint URL") },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        )
                        OutlinedTextField(
                            value = headers,
                            onValueChange = { headers = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Headers (Key: Value)") },
                            minLines = 2,
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        )
                        if (method in listOf("POST", "PUT", "PATCH", "DELETE")) {
                            OutlinedTextField(
                                value = body,
                                onValueChange = { body = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Request Body") },
                                minLines = 3,
                                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            )
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        isLoading = true
                        errorMsg = ""
                        scope.launch {
                            val res = HttpLabClient.send(method, url, headers, body)
                            isLoading = false
                            res.onSuccess { response = it }
                                .onFailure { errorMsg = it.message ?: "Request failed" }
                        }
                    },
                    enabled = !isLoading && url.startsWith("http", ignoreCase = true),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isLoading) (if (isPersian) "در حال ارسال..." else "Sending...") else (if (isPersian) "ارسال درخواست" else "Send Request"))
                }
            }

            if (errorMsg.isNotBlank()) {
                item { Text(errorMsg, color = Color(0xFFFF5252), fontSize = 12.sp) }
            }

            response?.let { r ->
                item {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "HTTP ${r.code} ${r.message} • ${r.latencyMs}ms • ${formatBytes(r.sizeBytes)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (r.code in 200..299) Color(0xFF00E676) else Color(0xFFFFB300)
                                )
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("http_resp", if (respTab == 0) r.bodyText else r.headersText))
                                        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) { Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp)) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = respTab == 0, onClick = { respTab = 0 }, label = { Text("Body") })
                                FilterChip(selected = respTab == 1, onClick = { respTab = 1 }, label = { Text("Headers") })
                            }
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = if (respTab == 0) r.bodyText else r.headersText,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
