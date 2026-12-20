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
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

data class SecurityCheckItem(
    val title: String,
    val passed: Boolean,
    val detail: String
)

data class SecurityAuditReport(
    val score: Int,
    val grade: String,
    val tlsProtocol: String,
    val cipherSuite: String,
    val issuer: String,
    val validUntil: String,
    val daysRemaining: Long,
    val certSha256: String,
    val checks: List<SecurityCheckItem>
)

private object SecurityAuditor {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun audit(rawUrl: String): Result<SecurityAuditReport> = withContext(Dispatchers.IO) {
        val normalized = if (rawUrl.startsWith("http", ignoreCase = true)) rawUrl.trim() else "https://${rawUrl.trim()}"
        try {
            if (!normalized.startsWith("https://", ignoreCase = true)) {
                return@withContext Result.failure(IllegalArgumentException("Only HTTPS URLs support TLS certificate auditing"))
            }
            val req = Request.Builder().url(normalized).head().build()
            client.newCall(req).execute().use { resp ->
                val handshake = resp.handshake
                val protocol = handshake?.tlsVersion?.javaName ?: "Unknown"
                val cipher = handshake?.cipherSuite?.javaName ?: "Unknown"
                val cert = handshake?.peerCertificates?.firstOrNull() as? X509Certificate

                val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                val issuer = cert?.issuerX500Principal?.name ?: "Unknown"
                val notAfter = cert?.notAfter
                val validUntil = if (notAfter != null) fmt.format(notAfter) else "Unknown"
                val daysLeft = if (notAfter != null) {
                    TimeUnit.MILLISECONDS.toDays(notAfter.time - System.currentTimeMillis())
                } else 0L
                val sha256 = cert?.encoded?.let { bytes ->
                    MessageDigest.getInstance("SHA-256").digest(bytes)
                        .joinToString(":") { "%02X".format(it) }
                        .take(47) + "…"
                } ?: "N/A"

                val checks = mutableListOf<SecurityCheckItem>()
                var score = 0

                val modernTls = protocol == "TLSv1.3" || protocol == "TLSv1.2"
                checks.add(SecurityCheckItem("TLS Protocol", modernTls, protocol))
                if (modernTls) score += 25

                val certValid = daysLeft > 7
                checks.add(SecurityCheckItem("Certificate Validity", certValid, "$daysLeft days remaining"))
                if (certValid) score += 15

                val headerChecks = listOf(
                    Triple("Strict-Transport-Security", "HSTS", 15),
                    Triple("Content-Security-Policy", "CSP", 15),
                    Triple("X-Frame-Options", "Clickjacking Protection", 10),
                    Triple("X-Content-Type-Options", "MIME Sniffing Protection", 10),
                    Triple("Referrer-Policy", "Referrer Policy", 5),
                    Triple("Permissions-Policy", "Permissions Policy", 5)
                )

                headerChecks.forEach { (header, label, points) ->
                    val value = resp.header(header)
                    val ok = !value.isNullOrBlank()
                    if (ok) score += points
                    checks.add(SecurityCheckItem(label, ok, value ?: "Missing"))
                }

                val grade = when {
                    score >= 90 -> "A+"
                    score >= 80 -> "A"
                    score >= 65 -> "B"
                    score >= 50 -> "C"
                    score >= 35 -> "D"
                    else -> "F"
                }

                Result.success(
                    SecurityAuditReport(
                        score = score,
                        grade = grade,
                        tlsProtocol = protocol,
                        cipherSuite = cipher,
                        issuer = issuer,
                        validUntil = validUntil,
                        daysRemaining = daysLeft,
                        certSha256 = sha256,
                        checks = checks
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

@Composable
fun SecurityAuditOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var targetUrl by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://github.com" }) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<SecurityAuditReport?>(null) }

    fun runAudit() {
        isLoading = true
        errorMsg = ""
        scope.launch {
            val res = SecurityAuditor.audit(targetUrl)
            isLoading = false
            res.onSuccess { report = it }
                .onFailure {
                    report = null
                    errorMsg = it.message ?: "Audit failed"
                }
        }
    }

    LaunchedEffect(Unit) { runAudit() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "ممیزی امنیتی TLS و هدرها" else "Security & TLS Auditor",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = targetUrl,
                            onValueChange = { targetUrl = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("HTTPS URL") }
                        )
                    }
                    Button(onClick = { runAudit() }, enabled = !isLoading) {
                        Text(if (isPersian) "بررسی" else "Audit")
                    }
                }
            }

            if (isLoading) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (errorMsg.isNotBlank()) {
                item { Text(errorMsg, color = Color(0xFFFF5252), fontSize = 13.sp) }
            }

            report?.let { r ->
                val gradeColor = when {
                    r.score >= 80 -> Color(0xFF00E676)
                    r.score >= 55 -> Color(0xFFFFB300)
                    else -> Color(0xFFFF5252)
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Grade ${r.grade} (${r.score}/100)", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = gradeColor)
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text("${r.tlsProtocol} • ${r.cipherSuite}", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                Text("Issuer: ${r.issuer}", fontSize = 11.sp, maxLines = 2)
                                Text("Expires: ${r.validUntil} (${r.daysRemaining}d)", fontSize = 11.sp)
                                Text("SHA-256: ${r.certSha256}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                items(r.checks) { c ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                if (c.passed) Icons.Default.CheckCircle else Icons.Default.Cancel,
                                contentDescription = null,
                                tint = if (c.passed) Color(0xFF00E676) else Color(0xFFFF5252)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(c.detail, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
