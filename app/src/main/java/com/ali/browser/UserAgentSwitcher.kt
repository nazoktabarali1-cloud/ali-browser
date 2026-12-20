package com.ali.browser

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.mozilla.geckoview.GeckoSession

data class UserAgentPreset(
    val id: String,
    val labelFa: String,
    val labelEn: String,
    val value: String // empty string = engine default
)

class UserAgentStore(context: Context) {
    private val prefs = context.getSharedPreferences("ali_ua_prefs", Context.MODE_PRIVATE)

    companion object {
        val presets = listOf(
            UserAgentPreset("default", "پیش‌فرض مرورگر (Gecko)", "Default (Gecko)", ""),
            UserAgentPreset(
                "chrome_win",
                "Chrome (Windows 11)",
                "Chrome (Windows 11)",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            ),
            UserAgentPreset(
                "firefox_linux",
                "Firefox (Linux Desktop)",
                "Firefox (Linux Desktop)",
                "Mozilla/5.0 (X11; Linux x86_64; rv:132.0) Gecko/20100101 Firefox/132.0"
            ),
            UserAgentPreset(
                "safari_ios",
                "Safari (iPhone iOS 18)",
                "Safari (iPhone iOS 18)",
                "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"
            ),
            UserAgentPreset(
                "edge_win",
                "Edge (Windows 11)",
                "Edge (Windows 11)",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0"
            )
        )
    }

    fun getSelectedPresetId(): String = prefs.getString("preset_id", "default") ?: "default"
    fun getCustomUa(): String = prefs.getString("custom_ua", "") ?: ""

    fun getActiveUserAgent(): String? {
        val id = getSelectedPresetId()
        if (id == "custom") {
            return getCustomUa().trim().takeIf { it.isNotBlank() }
        }
        val preset = presets.firstOrNull { it.id == id }
        return preset?.value?.takeIf { it.isNotBlank() }
    }

    fun savePreset(id: String) {
        prefs.edit().putString("preset_id", id).apply()
    }

    fun saveCustomUa(ua: String) {
        prefs.edit()
            .putString("preset_id", "custom")
            .putString("custom_ua", ua.trim())
            .apply()
    }

    fun applyToSession(session: GeckoSession?, reload: Boolean = true) {
        if (session == null) return
        session.settings.userAgentOverride = getActiveUserAgent()
        if (reload) session.reload()
    }
}

@Composable
fun UserAgentSwitcherOverlay(
    store: UserAgentStore,
    activeSession: GeckoSession?,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var selectedId by remember { mutableStateOf(store.getSelectedPresetId()) }
    var customUa by remember { mutableStateOf(store.getCustomUa()) }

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
                        Icon(Icons.Default.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "تغییر User-Agent" else "User-Agent Switcher",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            items(UserAgentStore.presets, key = { it.id }) { preset ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedId = preset.id
                            store.savePreset(preset.id)
                            store.applyToSession(activeSession, reload = true)
                            Toast.makeText(
                                context,
                                if (isPersian) "User-Agent اعمال شد" else "User-Agent applied",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedId == preset.id, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (isPersian) preset.labelFa else preset.labelEn, fontWeight = FontWeight.Bold)
                            if (preset.value.isNotBlank()) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = preset.value,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isPersian) "User-Agent سفارشی" else "Custom User-Agent",
                            fontWeight = FontWeight.Bold
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = customUa,
                                onValueChange = { customUa = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("Mozilla/5.0 ...") },
                                minLines = 2,
                                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            )
                        }
                        Button(onClick = {
                            if (customUa.isNotBlank()) {
                                selectedId = "custom"
                                store.saveCustomUa(customUa)
                                store.applyToSession(activeSession, reload = true)
                                Toast.makeText(
                                    context,
                                    if (isPersian) "User-Agent سفارشی فعال شد" else "Custom User-Agent active",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }) {
                            Text(if (isPersian) "اعمال و رفرش تب" else "Apply & Reload Tab")
                        }
                    }
                }
            }
        }
    }
}
