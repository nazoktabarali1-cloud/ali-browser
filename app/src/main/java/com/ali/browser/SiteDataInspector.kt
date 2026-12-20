package com.ali.browser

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SiteDataInspectorOverlay(
    db: BrowserDb,
    permStore: SitePermissionsStore,
    offlineStore: OfflinePagesStore,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }

    val whitelisted = remember(tick) { permStore.getWhitelistedHosts().sorted() }
    val permRules = remember(tick) { permStore.getAllRules() }
    val historyCount = remember(tick) { db.getHistory(500).size }
    val bookmarkCount = remember(tick) { db.getAllBookmarks().size }
    val offlineCount = remember(tick) { offlineStore.getAll().size }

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
                        Icon(Icons.Default.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "مدیریت داده‌های سایت" else "Site Data Inspector",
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
                        Text(if (isPersian) "خلاصه داده‌های ذخیره‌شده" else "Stored Data Overview", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (isPersian) {
                                "بوکمارک‌ها: $bookmarkCount • تاریخچه: $historyCount • صفحات آفلاین: $offlineCount"
                            } else {
                                "Bookmarks: $bookmarkCount • History: $historyCount • Offline pages: $offlineCount"
                            },
                            fontSize = 13.sp
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    GeckoEngine.clearBrowserData(context, clearCache = true, clearCookies = false) {
                                        Toast.makeText(context, if (isPersian) "کش پاک شد" else "Cache cleared", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (isPersian) "پاک کردن کش" else "Clear Cache")
                            }
                            OutlinedButton(
                                onClick = {
                                    GeckoEngine.clearBrowserData(context, clearCache = false, clearCookies = true) {
                                        Toast.makeText(context, if (isPersian) "کوکی‌ها پاک شدند" else "Cookies cleared", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (isPersian) "پاک کردن کوکی" else "Clear Cookies")
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = if (isPersian) "لیست استثنای AdBlock (${whitelisted.size})" else "AdBlock Whitelist (${whitelisted.size})",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (whitelisted.isEmpty()) {
                item {
                    Text(
                        text = if (isPersian) "هیچ سایتی در لیست مجاز نیست." else "No whitelisted sites.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(whitelisted, key = { "wl_$it" }) { host ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(host, fontWeight = FontWeight.Medium)
                            IconButton(onClick = {
                                permStore.setHostWhitelisted(host, false)
                                tick++
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove", tint = Color(0xFFFF5252))
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = if (isPersian) "مجوزهای ذخیره‌شده سایت‌ها (${permRules.size})" else "Site Permission Rules (${permRules.size})",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (permRules.isEmpty()) {
                item {
                    Text(
                        text = if (isPersian) "هیچ مجوز سفارشی ثبت نشده است." else "No custom site permissions.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(permRules, key = { "${it.host}_${it.type.name}" }) { r ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(r.host, fontWeight = FontWeight.Medium)
                                Text("${r.type.name} • ${r.decision.name}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = {
                                permStore.setDecision(r.host, r.type, SitePermDecision.ASK)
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
