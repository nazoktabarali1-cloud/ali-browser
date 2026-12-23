package com.ali.browser

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Security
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
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

data class CertChainNode(
    val index: Int,
    val subject: String,
    val issuer: String,
    val validFrom: String,
    val validUntil: String,
    val daysRemaining: Long,
    val keyAlgorithm: String,
    val sigAlgorithm: String,
    val serialHex: String,
    val sha256: String,
    val sha1: String,
    val sans: List<String>
)

data class CertChainResult(
    val tlsVersion: String,
    val cipherSuite: String,
    val protocol: String,
    val chain: List<CertChainNode>
)

object SslCertChainAnalyzer {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun digestHex(bytes: ByteArray, algo: String): String {
        return MessageDigest.getInstance(algo).digest(bytes)
            .joinToString(":") { "%02X".format(it) }
    }

    private fun extractKeyInfo(cert: X509Certificate): String {
        val pk = cert.publicKey
        return when (pk) {
            is RSAPublicKey -> "RSA ${pk.modulus.bitLength()} bit"
            is ECPublicKey -> "EC ${pk.params.order.bitLength()} bit"
            else -> pk.algorithm
        }
    }

    suspend fun inspect(rawUrl: String): Result<CertChainResult> = withContext(Dispatchers.IO) {
        val normalized = if (rawUrl.startsWith("http", true)) rawUrl.trim() else "https://${rawUrl.trim()}"
        if (!normalized.startsWith("https://", true)) {
            return@withContext Result.failure(IllegalArgumentException("Only HTTPS URLs have a certificate chain"))
        }
        try {
            val req = Request.Builder().url(normalized).head().build()
            client.newCall(req).execute().use { resp ->
                val hs = resp.handshake ?: return@withContext Result.failure(IllegalStateException("No TLS handshake"))
                val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                val nodes = hs.peerCertificates.mapIndexedNotNull { idx, cert ->
                    val x = cert as? X509Certificate ?: return@mapIndexedNotNull null
                    val daysLeft = TimeUnit.MILLISECONDS.toDays(x.notAfter.time - System.currentTimeMillis())
                    val sans = runCatching {
                        x.subjectAlternativeNames?.mapNotNull { it.getOrNull(1)?.toString() }.orEmpty()
                    }.getOrDefault(emptyList())
                    CertChainNode(
                        index = idx,
                        subject = x.subjectX500Principal.name,
                        issuer = x.issuerX500Principal.name,
                        validFrom = fmt.format(x.notBefore),
                        validUntil = fmt.format(x.notAfter),
                        daysRemaining = daysLeft,
                        keyAlgorithm = extractKeyInfo(x),
                        sigAlgorithm = x.sigAlgName,
                        serialHex = x.serialNumber.toString(16).uppercase(),
                        sha256 = digestHex(x.encoded, "SHA-256"),
                        sha1 = digestHex(x.encoded, "SHA-1"),
                        sans = sans.take(16)
                    )
                }
                Result.success(
                    CertChainResult(
                        tlsVersion = hs.tlsVersion.javaName,
                        cipherSuite = hs.cipherSuite.javaName,
                        protocol = resp.protocol.toString(),
                        chain = nodes
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

@Composable
fun SslCertChainOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var urlInput by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://github.com" }) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<CertChainResult?>(null) }

    fun runInspect() {
        loading = true
        errorMsg = ""
        scope.launch {
            SslCertChainAnalyzer.inspect(urlInput)
                .onSuccess { result = it }
                .onFailure {
                    result = null
                    errorMsg = it.message ?: "Inspection failed"
                }
            loading = false
        }
    }

    LaunchedEffect(Unit) { runInspect() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Security, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "زنجیره گواهی SSL / X.509" else "SSL / X.509 Chain Inspector",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, null) }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("HTTPS URL") }
                        )
                    }
                    Button(onClick = { runInspect() }, enabled = !loading) {
                        Text(if (isPersian) "بررسی" else "Inspect")
                    }
                }
            }

            if (loading) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (errorMsg.isNotBlank()) {
                item { Text(errorMsg, color = Color(0xFFFF5252), fontSize = 13.sp) }
            }

            result?.let { r ->
                item {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${r.tlsVersion} •${r.protocol.uppercase()}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text("Cipher: ${r.cipherSuite}", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                Text("Chain length: ${r.chain.size} certificates", fontSize = 11.sp)
                            }
                        }
                    }
                }

                itemsIndexed(r.chain) { idx, node ->
                    val statusColor = if (node.daysRemaining > 14) Color(0xFF00E676) else Color(0xFFFF5252)
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (idx == 0) "Leaf Certificate (#0)" else "CA / Intermediate (#$idx)",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 13.sp
                                )
                                Text("Subject: ${node.subject}", fontSize = 11.sp)
                                Text("Issuer: ${node.issuer}", fontSize = 11.sp)
                                Text("Validity: ${node.validFrom} → ${node.validUntil} (${node.daysRemaining}d)", fontSize = 11.sp, color = statusColor)
                                Text("Key: ${node.keyAlgorithm} • Sig: ${node.sigAlgorithm}", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                Text("Serial: ${node.serialHex}", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                Text("SHA-256: ${node.sha256}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("SHA-1: ${node.sha1}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (node.sans.isNotEmpty()) {
                                    Text("SANs: ${node.sans.joinToString(", ")}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
