package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest

@Composable
fun DevToolboxOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(0) } // 0=URL, 1=Base64, 2=SHA-256, 3=JSON Format
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }

    fun transform(encode: Boolean) {
        output = try {
            when (mode) {
                0 -> if (encode) URLEncoder.encode(input, "UTF-8") else URLDecoder.decode(input, "UTF-8")
                1 -> if (encode) {
                    Base64.encodeToString(input.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                } else {
                    String(Base64.decode(input.trim(), Base64.DEFAULT), Charsets.UTF_8)
                }
                2 -> {
                    val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
                    bytes.joinToString("") { "%02x".format(it) }
                }
                else -> {
                    val trimmed = input.trim()
                    if (trimmed.startsWith("[")) JSONArray(trimmed).toString(2)
                    else JSONObject(trimmed).toString(2)
                }
            }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "جعبه ابزار برنامه‌نویس" else "Dev Toolbox",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("URL", "Base64", "SHA-256", "JSON").forEachIndexed { idx, label ->
                    FilterChip(
                        selected = mode == idx,
                        onClick = { mode = idx; output = "" },
                        label = { Text(label) }
                    )
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    label = { Text("Input") },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { transform(encode = true) }, modifier = Modifier.weight(1f)) {
                    Text(
                        when (mode) {
                            2 -> "Hash"
                            3 -> "Format"
                            else -> "Encode"
                        }
                    )
                }
                if (mode == 0 || mode == 1) {
                    OutlinedButton(onClick = { transform(encode = false) }, modifier = Modifier.weight(1f)) {
                        Text("Decode")
                    }
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = output,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                    label = { Text("Output") },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                )
            }

            OutlinedButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("dev_output", output))
                    Toast.makeText(context, if (isPersian) "خروجی کپی شد" else "Output copied", Toast.LENGTH_SHORT).show()
                },
                enabled = output.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isPersian) "کپی خروجی" else "Copy Output")
            }
        }
    }
}
