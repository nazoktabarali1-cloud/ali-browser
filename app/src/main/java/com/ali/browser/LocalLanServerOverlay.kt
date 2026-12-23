package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.WifiTethering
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
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

object LocalLanHttpServer {
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    @Volatile var isRunning: Boolean = false
        private set

    fun getLocalIpAddress(): String {
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
            "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    fun start(rootDir: File, port: Int, onLog: (String) -> Unit): Result<Int> {
        if (isRunning) return Result.success(port)
        return try {
            val ss = ServerSocket(port)
            serverSocket = ss
            isRunning = true
            val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            onLog("[${fmt.format(Date())}] Server started on :$port (${rootDir.name})")
            pool.execute {
                while (isRunning && !ss.isClosed) {
                    try {
                        val sock = ss.accept()
                        pool.execute {
                            sock.use { client ->
                                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                                val reqLine = reader.readLine().orEmpty()
                                val rawPath = reqLine.split(" ").getOrNull(1)?.substringBefore("?") ?: "/"
                                val decoded = URLDecoder.decode(rawPath, "UTF-8").removePrefix("/")
                                val out = client.getOutputStream()
                                val target = if (decoded.isBlank()) rootDir else File(rootDir, decoded).canonicalFile

                                onLog("[${fmt.format(Date())}] ${client.inetAddress.hostAddress} -> /$decoded")

                                if (!target.path.startsWith(rootDir.canonicalPath) || !target.exists()) {
                                    val msg = "<h1>404 Not Found</h1>".toByteArray()
                                    out.write("HTTP/1.1 404 Not Found\r\nContent-Type: text/html\r\nContent-Length: ${msg.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                    out.write(msg)
                                } else if (target.isDirectory) {
                                    val items = target.listFiles().orEmpty().sortedBy { it.name.lowercase() }
                                    val links = items.joinToString("") { f ->
                                        val rel = f.relativeTo(rootDir).path.replace(File.separatorChar, '/')
                                        val sizeLabel = if (f.isDirectory) "DIR" else "${f.length() / 1024} KB"
                                        "<li><a href='/$rel' style='color:#00E5FF;text-decoration:none'>${f.name}</a> <small style='color:#888'>($sizeLabel)</small></li>"
                                    }
                                    val html = "<html><head><meta charset='utf-8'><title>Ali Browser Share</title></head><body style='background:#000;color:#eee;font-family:sans-serif;padding:24px'><h2 style='color:#00E5FF'>Ali Browser Local Share</h2><ul>$links</ul></body></html>".toByteArray()
                                    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                    out.write(html)
                                } else {
                                    val header = "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Disposition: attachment; filename=\"${target.name}\"\r\nContent-Length: ${target.length()}\r\nConnection: close\r\n\r\n"
                                    out.write(header.toByteArray())
                                    target.inputStream().use { it.copyTo(out) }
                                }
                                out.flush()
                            }
                        }
                    } catch (_: Exception) {
                        if (!isRunning) break
                    }
                }
            }
            Result.success(port)
        } catch (e: Exception) {
            isRunning = false
            Result.failure(e)
        }
    }

    fun stop(onLog: (String) -> Unit) {
        isRunning = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        onLog("[${fmt.format(Date())}] Server stopped.")
    }
}

@Composable
fun LocalLanServerOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var portInput by remember { mutableStateOf("8088") }
    var running by remember { mutableStateOf(LocalLanHttpServer.isRunning) }
    val logs = remember { mutableStateListOf<String>() }
    val ip = remember { LocalLanHttpServer.getLocalIpAddress() }
    val rootDir = remember {
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
    }
    val serverUrl = "http://$ip:${portInput.toIntOrNull() ?: 8088}/"

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.WifiTethering, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "سرور اشتراک‌گذاری محلی (LAN)" else "Local LAN File Server",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, null) }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isPersian) "پوشه‌ی اشتراک: ${rootDir.name}" else "Shared folder: ${rootDir.absolutePath}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = portInput,
                                onValueChange = { if (it.all(Char::isDigit)) portInput = it },
                                modifier = Modifier.width(120.dp),
                                singleLine = true,
                                label = { Text("Port") }
                            )
                            Button(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (running) {
                                        LocalLanHttpServer.stop { logs.add(0, it) }
                                        running = false
                                    } else {
                                        val port = portInput.toIntOrNull()?.coerceIn(1025, 65530) ?: 8088
                                        LocalLanHttpServer.start(rootDir, port) { logs.add(0, it) }
                                            .onSuccess { running = true }
                                            .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() }
                                    }
                                }
                            ) {
                                Text(if (running) (if (isPersian) "توقف سرور" else "Stop Server") else (if (isPersian) "شروع سرور" else "Start Server"))
                            }
                        }
                        if (running) {
                            TextButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("url", serverUrl))
                                Toast.makeText(context, if (isPersian) "آدرس کپی شد" else "URL copied", Toast.LENGTH_SHORT).show()
                            }) {
                                Text(serverUrl, color = Color(0xFF00E676), fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }

            Text(if (isPersian) "لاگ دسترسی‌ها" else "Access Log", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(logs) { line ->
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(line, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
