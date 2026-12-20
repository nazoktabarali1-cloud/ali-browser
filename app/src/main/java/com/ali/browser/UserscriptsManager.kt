package com.ali.browser

import android.content.Context
import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

data class UserscriptItem(
    val id: String,
    val name: String,
    val description: String,
    val code: String,
    val enabled: Boolean
)

class UserscriptsStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_userscripts", Context.MODE_PRIVATE)

    private val defaultScripts = listOf(
        UserscriptItem(
            id = "builtin_dark",
            name = "Force Dark Mode (CSS)",
            description = "تیره کردن اجباری صفحات روشن با فیلتر CSS",
            code = "javascript:(function(){var s=document.createElement('style');s.innerHTML='html{filter:invert(0.92) hue-rotate(180deg)!important;background:#000!important;}img,video,picture{filter:invert(1) hue-rotate(180deg)!important;}';document.head.appendChild(s);})();",
            enabled = true
        ),
        UserscriptItem(
            id = "builtin_speed_15",
            name = "Video Speed 1.5x",
            description = "تنظیم سرعت پخش تمام ویدیوهای صفحه روی 1.5x",
            code = "javascript:(function(){document.querySelectorAll('video').forEach(v=>v.playbackRate=1.5);})();",
            enabled = true
        ),
        UserscriptItem(
            id = "builtin_speed_20",
            name = "Video Speed 2.0x",
            description = "تنظیم سرعت پخش تمام ویدیوهای صفحه روی 2.0x",
            code = "javascript:(function(){document.querySelectorAll('video').forEach(v=>v.playbackRate=2.0);})();",
            enabled = true
        ),
        UserscriptItem(
            id = "builtin_unlock_copy",
            name = "Unlock Text Selection & Copy",
            description = "باز کردن قفل انتخاب متن و راست‌کلیک در سایت‌های محدودشده",
            code = "javascript:(function(){var s=document.createElement('style');s.innerHTML='*{user-select:text!important;-webkit-user-select:text!important;}';document.head.appendChild(s);document.oncopy=null;document.oncontextmenu=null;})();",
            enabled = true
        ),
        UserscriptItem(
            id = "builtin_kill_overlays",
            name = "Remove Fixed Popups",
            description = "حذف بنرها و پاپ‌آپ‌های ثابت مزاحم",
            code = "javascript:(function(){document.querySelectorAll('*').forEach(el=>{var st=getComputedStyle(el);if((st.position==='fixed'||st.position==='sticky')&&el.innerHeight>150){el.remove();}});})();",
            enabled = true
        )
    )

    fun getAll(): List<UserscriptItem> {
        val raw = prefs.getString("scripts_json", null) ?: return defaultScripts
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                UserscriptItem(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    description = o.optString("description"),
                    code = o.optString("code"),
                    enabled = o.optBoolean("enabled", true)
                )
            }
        } catch (_: Exception) {
            defaultScripts
        }
    }

    private fun save(items: List<UserscriptItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().apply {
                    put("id", it.id)
                    put("name", it.name)
                    put("description", it.description)
                    put("code", it.code)
                    put("enabled", it.enabled)
                }
            )
        }
        prefs.edit().putString("scripts_json", arr.toString()).apply()
    }

    fun add(name: String, description: String, code: String) {
        val cleanCode = code.trim().let { if (it.startsWith("javascript:", true)) it else "javascript:$it" }
        val item = UserscriptItem(
            id = "us_${System.currentTimeMillis()}",
            name = name.trim().ifBlank { "Custom Script" },
            description = description.trim(),
            code = cleanCode,
            enabled = true
        )
        save(listOf(item) + getAll())
    }

    fun toggle(id: String) {
        save(getAll().map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
    }

    fun delete(id: String) {
        save(getAll().filterNot { it.id == id })
    }
}

@Composable
fun UserscriptsOverlay(
    store: UserscriptsStore,
    isPersian: Boolean,
    onRunScript: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }

    val scripts = remember(tick) { store.getAll() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Javascript, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "اسکریپت‌های کاربری (${scripts.size})" else "Userscripts (${scripts.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add script")
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(scripts, key = { it.id }) { s ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(s.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Switch(
                                    checked = s.enabled,
                                    onCheckedChange = {
                                        store.toggle(s.id)
                                        tick++
                                    }
                                )
                            }
                            if (s.description.isNotBlank()) {
                                Text(s.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = {
                                        onRunScript(s.code)
                                        Toast.makeText(
                                            context,
                                            if (isPersian) "اسکریپت روی صفحه اجرا شد" else "Script executed",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        onClose()
                                    },
                                    enabled = s.enabled
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isPersian) "اجرا روی صفحه" else "Run on Page")
                                }
                                if (!s.id.startsWith("builtin_")) {
                                    IconButton(onClick = {
                                        store.delete(s.id)
                                        tick++
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF5252))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var code by remember { mutableStateOf("javascript:(function(){\n  \n})();") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (isPersian) "افزودن اسکریپت کاربری" else "New Userscript") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(if (isPersian) "نام" else "Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text(if (isPersian) "توضیح کوتاه" else "Description") }, singleLine = true)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it },
                            label = { Text("JavaScript Code") },
                            minLines = 4,
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank() && code.isNotBlank()) {
                        store.add(name, desc, code)
                        tick++
                        showAddDialog = false
                    }
                }) { Text(if (isPersian) "ذخیره" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }
}
