package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import org.json.JSONArray
import org.json.JSONObject

object FullBackupCodec {
    private val storeNames = listOf(
        "ali_reading_list" to "items_json",
        "ali_web_clips" to "clips_json",
        "ali_collections" to "col_json",
        "ali_workspaces" to "ws_json",
        "ali_rss_feeds" to "sources_json",
        "ali_userscripts" to "scripts_json"
    )

    fun exportAll(context: Context): String {
        val root = JSONObject()
        root.put("version", "1.2.0")
        root.put("exportedAt", System.currentTimeMillis())
        val storesObj = JSONObject()
        storeNames.forEach { (prefName, key) ->
            val raw = context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
                .getString(key, null)
            if (!raw.isNullOrBlank()) {
                storesObj.put(prefName, JSONArray(raw))
            }
        }
        root.put("stores", storesObj)
        return root.toString(2)
    }

    fun importAll(context: Context, jsonText: String): Result<Int> {
        return try {
            val root = JSONObject(jsonText.trim())
            val storesObj = root.optJSONObject("stores")
                ?: return Result.failure(IllegalArgumentException("Missing 'stores' object"))
            var restoredCount = 0
            storeNames.forEach { (prefName, key) ->
                val arr = storesObj.optJSONArray(prefName)
                if (arr != null) {
                    context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
                        .edit()
                        .putString(key, arr.toString())
                        .apply()
                    restoredCount++
                }
            }
            Result.success(restoredCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

@Composable
fun FullBackupOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var jsonBuffer by remember { mutableStateOf("") }
    var statusMsg by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "بکاپ و بازیابی کامل (JSON)" else "Full Backup (JSON)",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (isPersian) "شامل لیست مطالعه، یادداشت‌های وب، مجموعه‌ها، فضاهای کاری، RSS و اسکریپت‌ها"
                            else "Includes Reading List, Web Notes, Collections, Workspaces, RSS & Userscripts",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    jsonBuffer = FullBackupCodec.exportAll(context)
                                    isError = false
                                    statusMsg = if (isPersian) "فایل بکاپ آماده شد." else "Backup generated."
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (isPersian) "تولید بکاپ" else "Export")
                            }
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("ali_backup", jsonBuffer))
                                    Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
                                },
                                enabled = jsonBuffer.isNotBlank(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (isPersian) "کپی JSON" else "Copy")
                            }
                        }

                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = jsonBuffer,
                                onValueChange = { jsonBuffer = it },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
                                placeholder = { Text("{ \"stores\": { ... } }") },
                                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            )
                        }

                        Button(
                            onClick = {
                                val res = FullBackupCodec.importAll(context, jsonBuffer)
                                res.onSuccess { count ->
                                    isError = false
                                    statusMsg = if (isPersian) "$count بخش با موفقیت بازیابی شد."
                                    else "Restored $count sections."
                                }.onFailure { err ->
                                    isError = true
                                    statusMsg = err.message ?: "Invalid JSON"
                                }
                            },
                            enabled = jsonBuffer.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isPersian) "بازیابی از JSON بالا" else "Restore from JSON")
                        }

                        if (statusMsg.isNotBlank()) {
                            Text(
                                text = statusMsg,
                                fontSize = 12.sp,
                                color = if (isError) Color(0xFFFF5252) else Color(0xFF00E676)
                            )
                        }
                    }
                }
            }
        }
    }
}
