package com.ali.browser

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SyncAndDiagnosticsOverlay(
    db: BrowserDb,
    tabManager: TabManager,
    downloadEngine: DownloadEngine,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onSettingsRestored: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var snapshot by remember { mutableStateOf(ResourceMonitor.sample(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            snapshot = ResourceMonitor.sample(context)
            delay(1500L)
        }
    }

    var passphrase by remember { mutableStateOf("") }
    var syncStatus by remember { mutableStateOf("") }

    val exportE2eeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            val res = E2eeSyncManager.exportEncryptedBackup(context, db, tabManager, passphrase)
            res.onSuccess { encryptedJson ->
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(encryptedJson.toByteArray(Charsets.UTF_8))
                    }
                    syncStatus = if (isPersian) "فایل پشتیبان رمزنگاری‌شده با موفقیت ذخیره شد."
                    else "Encrypted E2EE backup saved."
                } catch (e: Exception) {
                    syncStatus = "Write error: ${e.message}"
                }
            }.onFailure { err ->
                syncStatus = "Error: ${err.message}"
            }
        }
    }

    val importE2eeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val res = E2eeSyncManager.importEncryptedBackup(context, db, tabManager, raw, passphrase)
                res.onSuccess { sum ->
                    syncStatus = if (isPersian) {
                        "بازیابی انجام شد: ${sum.bookmarksRestored} بوکمارک، ${sum.foldersRestored} پوشه، ${sum.historyRestored} تاریخچه، ${sum.tabsRestored} تب"
                    } else {
                        "Restored: ${sum.bookmarksRestored} bookmarks, ${sum.foldersRestored} folders, ${sum.historyRestored} history, ${sum.tabsRestored} tabs"
                    }
                    onSettingsRestored()
                }.onFailure { err ->
                    syncStatus = if (isPersian) "رمز عبور اشتباه یا فایل نامعتبر: ${err.message}"
                    else "Wrong passphrase or invalid file: ${err.message}"
                }
            } catch (e: Exception) {
                syncStatus = "Read error: ${e.message}"
            }
        }
    }

    var checkingUpdate by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
    var updateError by remember { mutableStateOf("") }
    var showResetConfirm by remember { mutableStateOf(false) }

    val activeTabs = tabManager.tabs.count { !it.isSleeping }
    val sleepingTabs = tabManager.tabs.count { it.isSleeping }
    val heapRatio = if (snapshot.appHeapMaxMb > 0f) (snapshot.appHeapUsedMb / snapshot.appHeapMaxMb).coerceIn(0f, 1f) else 0f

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
                    Text(
                        text = if (isPersian) "همگام‌سازی E2EE و مانیتور منابع" else "E2EE Sync & System Monitor",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = if (isPersian) "مصرف لحظه‌ای حافظه و شبکه" else "Live RAM & Network Monitor",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (isPersian) {
                                "حافظه برنامه (Heap): %.1f / %.1f MB".format(snapshot.appHeapUsedMb, snapshot.appHeapMaxMb)
                            } else {
                                "App Heap: %.1f / %.1f MB".format(snapshot.appHeapUsedMb, snapshot.appHeapMaxMb)
                            },
                            fontSize = 13.sp
                        )
                        LinearProgressIndicator(progress = { heapRatio }, modifier = Modifier.fillMaxWidth().height(6.dp))
                        Text(
                            text = if (isPersian) {
                                "رم آزاد دستگاه: ${snapshot.deviceAvailRamMb} MB از ${snapshot.deviceTotalRamMb} MB"
                            } else {
                                "Device Available RAM: ${snapshot.deviceAvailRamMb} / ${snapshot.deviceTotalRamMb} MB"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (isPersian) {
                                "تب‌های فعال: $activeTabs • تب‌های خوابیده: $sleepingTabs"
                            } else {
                                "Active tabs: $activeTabs • Sleeping tabs: $sleepingTabs"
                            },
                            fontSize = 12.sp
                        )
                        HorizontalDivider()
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "↓ ${formatBytes(snapshot.rxTotalBytes)} (${formatBytes(snapshot.rxSpeedBytesPerSec)}/s)",
                                fontSize = 12.sp,
                                color = Color(0xFF34A853)
                            )
                            Text(
                                text = "↑ ${formatBytes(snapshot.txTotalBytes)} (${formatBytes(snapshot.txSpeedBytesPerSec)}/s)",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Button(
                            onClick = {
                                val slept = ResourceMonitor.requestMemoryCleanup(tabManager)
                                snapshot = ResourceMonitor.sample(context)
                                Toast.makeText(
                                    context,
                                    if (isPersian) "$slept تب غیرفعال خوابانده شد و حافظه آزادسازی شد"
                                    else "Slept $slept inactive tabs & requested memory cleanup",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (isPersian) "خواباندن تب‌های پس‌زمینه و آزادسازی RAM" else "Sleep Inactive Tabs & Free RAM")
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.EnhancedEncryption, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = if (isPersian) "پشتیبان‌گیری / همگام‌سازی رمزنگاری‌شده E2EE" else "Encrypted E2EE Backup / Sync",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (isPersian) "بوکمارک‌ها، پوشه‌ها، تاریخچه، تنظیمات، میانبرها و تب‌های باز با AES-256-GCM رمزنگاری می‌شوند."
                            else "Bookmarks, folders, history, settings, shortcuts, and tabs are encrypted with AES-256-GCM.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = passphrase,
                                onValueChange = { passphrase = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(if (isPersian) "رمز عبور رمزنگاری (حداقل ۴ کاراکتر)" else "Encryption Passphrase (min 4 chars)") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation()
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (passphrase.length < 4) {
                                        syncStatus = if (isPersian) "رمز عبور باید حداقل ۴ کاراکتر باشد" else "Passphrase must be at least 4 characters"
                                    } else {
                                        exportE2eeLauncher.launch("ali-browser-backup.alie2ee")
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPersian) "خروجی E2EE" else "Export E2EE")
                            }
                            OutlinedButton(
                                onClick = {
                                    if (passphrase.length < 4) {
                                        syncStatus = if (isPersian) "ابتدا رمز عبور فایل را وارد کنید" else "Enter the backup passphrase first"
                                    } else {
                                        importE2eeLauncher.launch(arrayOf("*/*"))
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPersian) "بازیابی E2EE" else "Import E2EE")
                            }
                        }
                        if (syncStatus.isNotBlank()) {
                            Text(syncStatus, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = if (isPersian) "بررسی آپدیت خودکار (GitHub Releases)" else "Auto Update Check (GitHub Releases)",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (isPersian) "نسخه فعلی: v${UpdateChecker.CURRENT_VERSION}" else "Current version: v${UpdateChecker.CURRENT_VERSION}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                checkingUpdate = true
                                updateError = ""
                                scope.launch {
                                    val res = UpdateChecker.checkLatestRelease()
                                    checkingUpdate = false
                                    res.onSuccess { info -> updateInfo = info }
                                        .onFailure { err -> updateError = err.message ?: "Error" }
                                }
                            },
                            enabled = !checkingUpdate,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (checkingUpdate) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (isPersian) "بررسی نسخه جدید" else "Check for Updates")
                        }

                        if (updateError.isNotBlank()) {
                            Text(updateError, fontSize = 12.sp, color = Color(0xFFEA4335))
                        }

                        updateInfo?.let { info ->
                            HorizontalDivider()
                            Text(
                                text = if (info.isUpdateAvailable) {
                                    if (isPersian) "نسخه جدید موجود است: ${info.latestTag}" else "New update available: ${info.latestTag}"
                                } else {
                                    if (isPersian) "مرورگر شما به‌روز است (${info.latestTag})." else "You are up to date (${info.latestTag})."
                                },
                                fontWeight = FontWeight.SemiBold,
                                color = if (info.isUpdateAvailable) Color(0xFF34A853) else MaterialTheme.colorScheme.onSurface
                            )
                            if (info.releaseNotes.isNotBlank()) {
                                Text(info.releaseNotes.take(400), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (info.apkDownloadUrl != null && info.isUpdateAvailable) {
                                    Button(onClick = {
                                        downloadEngine.enqueue(info.apkDownloadUrl, suggestedName = "ali-browser-${info.latestTag}.apk")
                                        Toast.makeText(
                                            context,
                                            if (isPersian) "دانلود APK به صف اضافه شد" else "APK queued for download",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }) {
                                        Text(if (isPersian) "دانلود APK" else "Download APK")
                                    }
                                }
                                OutlinedButton(onClick = {
                                    onOpenUrl(info.htmlUrl)
                                    onClose()
                                }) {
                                    Text(if (isPersian) "صفحه انتشار" else "View Release")
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { showResetConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEA4335))
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isPersian) "بازنشانی تنظیمات پیش‌فرض" else "Reset Default Settings")
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(if (isPersian) "بازنشانی تنظیمات" else "Reset Settings") },
            text = {
                Text(
                    if (isPersian) "تنظیمات ظاهری و جستجو به حالت پیش‌فرض بازمی‌گردند (بوکمارک‌ها و تاریخچه حفظ می‌شوند)."
                    else "UI and search preferences will reset to defaults (bookmarks and history are preserved)."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Phase1BrowserData.savePrefs(context, BrowserPrefs())
                    onSettingsRestored()
                    showResetConfirm = false
                    Toast.makeText(context, if (isPersian) "تنظیمات بازنشانی شد" else "Settings reset", Toast.LENGTH_SHORT).show()
                }) { Text(if (isPersian) "بازنشانی" else "Reset", color = Color(0xFFEA4335)) }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }
}
