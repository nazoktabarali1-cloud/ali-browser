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
import okhttp3.*
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

data class WsLogEntry(
    val id: String,
    val direction: String, // SENT, RECV, SYS, ERR
    val message: String,
    val time: String
)

@Composable
fun WebSocketClientOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val client = remember {
        OkHttpClient.Builder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    var wsUrl by remember { mutableStateOf("wss://echo.websocket.events") }
    var messageInput by remember { mutableStateOf("{\"ping\": true}") }
    var isConnected by remember { mutableStateOf(false) }
    var isConnecting by remember { mutableStateOf(false) }
    var activeSocket by remember { mutableStateOf<WebSocket?>(null) }
    val logs = remember { mutableStateListOf<WsLogEntry>() }

    fun appendLog(dir: String, text: String) {
        logs.add(
            0,
            WsLogEntry(
                id = "${System.nanoTime()}",
                direction = dir,
                message = text,
                time = timeFmt.format(Date())
            )
        )
        if (logs.size > 200) logs.removeAt(logs.lastIndex)
    }

    fun disconnect() {
        activeSocket?.close(1000, "User closed")
        activeSocket = null
        isConnected = false
        isConnecting = false
    }

    fun connect() {
        disconnect()
        val target = wsUrl.trim()
        if (!target.startsWith("ws://", true) && !target.startsWith("wss://", true)) {
            appendLog("ERR", "URL must start with ws:// or wss://")
            return
        }
        isConnecting = true
        appendLog("SYS", "Connecting to $target ...")
        val req = Request.Builder().url(target).build()
        activeSocket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isConnecting = false
                isConnected = true
                appendLog("SYS", "Connected (HTTP ${response.code})")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                appendLog("RECV", text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                appendLog("SYS", "Closing ($code): $reason")
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isConnected = false
                isConnecting = false
                appendLog("SYS", "Disconnected ($code)")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isConnected = false
                isConnecting = false
                appendLog("ERR", t.message ?: "Connection failed")
            }
        })
    }

    DisposableEffect(Unit) {
        onDispose { disconnect() }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "کلاینت زنده‌ی WebSocket" else "WebSocket Lab",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    IconButton(onClick = { logs.clear() }) { Icon(Icons.Default.DeleteSweep, contentDescription = "Clear") }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = wsUrl,
                            onValueChange = { wsUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("WebSocket URL (ws:// / wss://)") },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { if (isConnected || isConnecting) disconnect() else connect() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isConnected) Color(0xFFFF5252) else MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                when {
                                    isConnected -> if (isPersian) "قطع اتصال" else "Disconnect"
                                    isConnecting -> if (isPersian) "در حال اتصال..." else "Connecting..."
                                    else -> if (isPersian) "اتصال" else "Connect"
                                }
                            )
                        }
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = messageInput,
                            onValueChange = { messageInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Payload") },
                            minLines = 2,
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val ok = activeSocket?.send(messageInput) == true
                            if (ok) appendLog("SENT", messageInput)
                            else appendLog("ERR", "Not connected")
                        },
                        enabled = isConnected && messageInput.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPersian) "ارسال پیام" else "Send Frame")
                    }
                }
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(logs, key = { it.id }) { entry ->
                    val badgeColor = when (entry.direction) {
                        "SENT" -> MaterialTheme.colorScheme.primary
                        "RECV" -> Color(0xFF00E676)
                        "ERR" -> Color(0xFFFF5252)
                        else -> Color(0xFFFFB300)
                    }
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(entry.direction, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = badgeColor)
                                Text(entry.time, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(entry.message, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }
}
