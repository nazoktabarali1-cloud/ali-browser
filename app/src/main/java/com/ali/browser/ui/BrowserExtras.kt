package com.ali.browser.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ali.browser.data.BrowserDb
import com.ali.browser.data.DownloadRecord
import com.ali.browser.data.DownloadStatus
import com.ali.browser.download.DownloadEngine
import com.ali.browser.engine.BrowserEngineConfig
import com.ali.browser.engine.DohMode
import com.ali.browser.engine.EngineColorScheme
import com.ali.browser.engine.EnginePrefs
import com.ali.browser.engine.GeckoEngine
import com.ali.browser.engine.ProxyMode
import com.ali.browser.engine.TrackingProtectionLevel
import kotlinx.coroutines.launch
import org.mozilla.geckoview.WebExtension
import java.util.Locale

@Composable
fun DownloadsOverlay(
    engine: DownloadEngine,
    isRtl: Boolean,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit
) {
    val state by engine.state.collectAsState()

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.98f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bi(isRtl, "دانلود منیجر", "Downloads"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.downloadDirectoryPath,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row {
                    TextButton(
                        onClick = {
                            val removed = engine.cleanIncompleteFiles()
                            onMessage(
                                bi(
                                    isRtl,
                                    "$removed فایل ناقص پاک‌سازی شد",
                                    "Cleaned $removed partial files"
                                )
                            )
                        }
                    ) {
                        Text(bi(isRtl, "پاک‌سازی ناقص", "Clean Partial"))
                    }
                    TextButton(onClick = onDismiss) {
                        Text(bi(isRtl, "بستن", "Close"))
                    }
                }
            }

            // کنترل سریع محدودیت سرعت
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val limits = listOf(
                    0L to bi(isRtl, "نامحدود", "Unlimited"),
                    512L * 1024L to "512 KB/s",
                    2L * 1024L * 1024L to "2 MB/s"
                )
                limits.forEach { (bytes, label) ->
                    val selected = state.speedLimitBytesPerSec == bytes
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { engine.setSpeedLimitBytesPerSec(bytes) }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (state.records.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = bi(isRtl, "هنوز دانلودی ثبت نشده است.", "No downloads yet."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.records, key = { it.id }) { rec ->
                        val metrics = state.metricsById[rec.id]
                        DownloadRecordCard(
                            record = rec,
                            speedBytesPerSec = metrics?.speedBytesPerSec ?: 0L,
                            etaSeconds = metrics?.etaSeconds,
                            isRtl = isRtl,
                            onPause = { engine.pauseDownload(rec.id) },
                            onResume = { engine.resumeDownload(rec.id) },
                            onCancel = { engine.cancelDownload(rec.id, deletePartialFile = true) },
                            onDelete = { engine.deleteDownloadRecord(rec.id, deleteFile = false) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadRecordCard(
    record: DownloadRecord,
    speedBytesPerSec: Long,
    etaSeconds: Long?,
    isRtl: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val hasTotal = record.totalBytes > 0L
    val progress = if (hasTotal) {
        (record.downloadedBytes.toFloat() / record.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = record.fileName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = statusLabel(record.status, isRtl),
                    style = MaterialTheme.typography.labelSmall,
                    color = when (record.status) {
                        DownloadStatus.COMPLETED -> Color(0xFF10B981)
                        DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                        DownloadStatus.RUNNING -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )

                val sizeText = if (hasTotal) {
                    "${formatSize(record.downloadedBytes)} / ${formatSize(record.totalBytes)}"
                } else {
                    formatSize(record.downloadedBytes)
                }
                Text(
                    text = sizeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (record.status == DownloadStatus.RUNNING) {
                if (hasTotal) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${formatSize(speedBytesPerSec)}/s",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (etaSeconds != null) {
                        Text(
                            text = bi(isRtl, "باقی‌مانده: ${etaSeconds}s", "ETA: ${etaSeconds}s"),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (record.errorMessage.isNotBlank()) {
                Text(
                    text = record.errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (record.sha256.isNotBlank() && record.status == DownloadStatus.COMPLETED) {
                Text(
                    text = "SHA-256: ${record.sha256.take(16)}...",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (record.status) {
                    DownloadStatus.RUNNING, DownloadStatus.QUEUED -> {
                        SmallActionChip(bi(isRtl, "توقف", "Pause"), onPause)
                        SmallActionChip(bi(isRtl, "لغو", "Cancel"), onCancel)
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                        SmallActionChip(bi(isRtl, "ادامه", "Resume"), onResume)
                        SmallActionChip(bi(isRtl, "حذف", "Delete"), onDelete)
                    }
                    DownloadStatus.COMPLETED -> {
                        SmallActionChip(bi(isRtl, "حذف از لیست", "Remove"), onDelete)
                    }
                }
            }
        }
    }
}

@Composable
fun BrowserSettingsAndExtensionsOverlay(
    db: BrowserDb,
    isRtl: Boolean,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var config by remember { mutableStateOf(EnginePrefs.load(context)) }
    var extensions by remember { mutableStateOf<List<WebExtension>>(emptyList()) }
    var loadingExtensions by remember { mutableStateOf(false) }
    var xpiInput by remember { mutableStateOf("") }
    var exportedBookmarksPreview by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loadingExtensions = true
        extensions = runCatching { GeckoEngine.listExtensions(context) }.getOrDefault(emptyList())
        loadingExtensions = false
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.98f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = bi(isRtl, "تنظیمات پیشرفته و افزونه‌ها", "Settings & Extensions"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onDismiss) {
                    Text(bi(isRtl, "بستن", "Close"))
                }
            }

            // امنیت و حریم خصوصی
            SettingsGroupCard(bi(isRtl, "امنیت و حریم خصوصی", "Privacy & Security")) {
                SettingsSwitch(
                    title = bi(isRtl, "حالت فقط HTTPS", "HTTPS-Only Mode"),
                    checked = config.httpsOnlyMode,
                    onCheckedChange = { config = config.copy(httpsOnlyMode = it) }
                )
                SettingsSwitch(
                    title = bi(isRtl, "محافظت در برابر فیشینگ و بدافزار", "Safe Browsing"),
                    checked = config.safeBrowsingEnabled,
                    onCheckedChange = { config = config.copy(safeBrowsingEnabled = it) }
                )
                SettingsSwitch(
                    title = bi(isRtl, "مسدودسازی کوکی شخص ثالث", "Block 3rd-Party Cookies"),
                    checked = config.blockThirdPartyCookies,
                    onCheckedChange = { config = config.copy(blockThirdPartyCookies = it) }
                )
                SettingsSwitch(
                    title = bi(isRtl, "مسدودسازی پاپ‌آپ‌ها", "Block Pop-ups"),
                    checked = config.blockPopups,
                    onCheckedChange = { config = config.copy(blockPopups = it) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrackingProtectionLevel.entries.forEach { lvl ->
                        val selected = config.trackingLevel == lvl
                        SmallActionChip(
                            label = lvl.name,
                            onClick = { config = config.copy(trackingLevel = lvl) },
                            selected = selected
                        )
                    }
                }
            }

            // DNS امن (DoH) و پروکسی داخلی (مثلاً 127.0.0.1:7890)
            SettingsGroupCard(bi(isRtl, "DNS امن (DoH) و پروکسی", "Secure DNS & Proxy")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DohMode.entries.forEach { mode ->
                        SmallActionChip(
                            label = mode.name,
                            onClick = { config = config.copy(dohMode = mode) },
                            selected = config.dohMode == mode
                        )
                    }
                }
                OutlinedTextField(
                    value = config.dohUrl,
                    onValueChange = { config = config.copy(dohUrl = it) },
                    singleLine = true,
                    label = { Text("DoH URI") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProxyMode.entries.forEach { pMode ->
                        SmallActionChip(
                            label = pMode.name,
                            onClick = { config = config.copy(proxyMode = pMode) },
                            selected = config.proxyMode == pMode
                        )
                    }
                }
                if (config.proxyMode != ProxyMode.NONE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = config.proxyHost,
                            onValueChange = { config = config.copy(proxyHost = it) },
                            singleLine = true,
                            label = { Text("Host") },
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = config.proxyPort.toString(),
                            onValueChange = { txt ->
                                val port = txt.toIntOrNull()?.coerceIn(1, 65535) ?: config.proxyPort
                                config = config.copy(proxyPort = port)
                            },
                            singleLine = true,
                            label = { Text("Port") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // عملکرد و ظاهر موتور
            SettingsGroupCard(bi(isRtl, "موتور و عملکرد", "Engine & Performance")) {
                SettingsSwitch(
                    title = bi(isRtl, "شتاب‌دهی سخت‌افزاری / WebGL", "Hardware Accel / WebGL"),
                    checked = config.hardwareAccelerationEnabled,
                    onCheckedChange = { config = config.copy(hardwareAccelerationEnabled = it) }
                )
                SettingsSwitch(
                    title = bi(isRtl, "پشتیبانی از JavaScript", "Enable JavaScript"),
                    checked = config.javaScriptEnabled,
                    onCheckedChange = { config = config.copy(javaScriptEnabled = it) }
                )
                SettingsSwitch(
                    title = bi(isRtl, "حالت دسکتاپ پیش‌فرض", "Desktop Mode by Default"),
                    checked = config.desktopModeByDefault,
                    onCheckedChange = { config = config.copy(desktopModeByDefault = it) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EngineColorScheme.entries.forEach { scheme ->
                        SmallActionChip(
                            label = scheme.name,
                            onClick = { config = config.copy(colorScheme = scheme) },
                            selected = config.colorScheme == scheme
                        )
                    }
                }
            }

            // مدیریت افزونه‌های واقعی GeckoView (.xpi)
            SettingsGroupCard(bi(isRtl, "افزونه‌های GeckoView", "GeckoView Extensions")) {
                OutlinedTextField(
                    value = xpiInput,
                    onValueChange = { xpiInput = it },
                    singleLine = true,
                    label = { Text(bi(isRtl, "آدرس یا مسیر فایل .xpi", "XPI URI / AMO URL")) },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val target = xpiInput.trim()
                        if (target.isBlank()) return@Button
                        scope.launch {
                            loadingExtensions = true
                            val installed = runCatching {
                                GeckoEngine.installExtension(context, target)
                            }.getOrNull()
                            extensions = runCatching {
                                GeckoEngine.listExtensions(context)
                            }.getOrDefault(emptyList())
                            loadingExtensions = false
                            if (installed != null) {
                                xpiInput = ""
                                onMessage(bi(isRtl, "افزونه نصب شد", "Extension installed"))
                            } else {
                                onMessage(bi(isRtl, "نصب افزونه ناموفق بود", "Extension install failed"))
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(bi(isRtl, "نصب افزونه", "Install Extension"))
                }

                if (loadingExtensions) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else if (extensions.isEmpty()) {
                    Text(
                        text = bi(isRtl, "افزونه‌ای نصب نشده است.", "No extensions installed."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    extensions.forEach { ext ->
                        val enabled = ext.metaData.enabled
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ext.metaData.name ?: ext.id,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = ext.metaData.version.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { next ->
                                    scope.launch {
                                        GeckoEngine.setExtensionEnabled(context, ext, next)
                                        extensions = GeckoEngine.listExtensions(context)
                                    }
                                }
                            )
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        GeckoEngine.uninstallExtension(context, ext)
                                        extensions = GeckoEngine.listExtensions(context)
                                    }
                                }
                            ) {
                                Text(bi(isRtl, "حذف", "Remove"), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // بوکمارک HTML و پاک‌سازی داده‌ها
            SettingsGroupCard(bi(isRtl, "داده‌ها و بوکمارک", "Data & Bookmarks")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallActionChip(
                        label = bi(isRtl, "خروجی HTML بوکمارک", "Export Bookmarks HTML"),
                        onClick = {
                            scope.launch {
                                exportedBookmarksPreview = db.exportBookmarksHtml()
                                onMessage(bi(isRtl, "خروجی HTML آماده شد", "Bookmarks HTML exported"))
                            }
                        }
                    )
                    SmallActionChip(
                        label = bi(isRtl, "پاک‌سازی کش و کوکی", "Clear Cache & Cookies"),
                        onClick = {
                            scope.launch {
                                GeckoEngine.clearBrowsingData(context)
                                onMessage(bi(isRtl, "داده‌های مرور پاک شدند", "Browsing data cleared"))
                            }
                        }
                    )
                }
                exportedBookmarksPreview?.let { html ->
                    Text(
                        text = html.take(400),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = {
                    val needsRestart = GeckoEngine.updateConfig(context, config)
                    onMessage(
                        if (needsRestart) {
                            bi(
                                isRtl,
                                "ذخیره شد؛ تغییرات شبکه/پروکسی در بازگشایی بعدی اعمال می‌شوند.",
                                "Saved; proxy/DNS changes apply on next restart."
                            )
                        } else {
                            bi(isRtl, "تنظیمات اعمال شد.", "Settings applied.")
                        }
                    )
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(bi(isRtl, "ذخیره و اعمال تنظیمات", "Save & Apply"))
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitch(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SmallActionChip(
    label: String,
    onClick: () -> Unit,
    selected: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
        },
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

private fun statusLabel(status: DownloadStatus, isRtl: Boolean): String = when (status) {
    DownloadStatus.QUEUED -> bi(isRtl, "در صف", "Queued")
    DownloadStatus.RUNNING -> bi(isRtl, "در حال دانلود", "Downloading")
    DownloadStatus.PAUSED -> bi(isRtl, "متوقف‌شده", "Paused")
    DownloadStatus.COMPLETED -> bi(isRtl, "تکمیل‌شده", "Completed")
    DownloadStatus.FAILED -> bi(isRtl, "ناموفق", "Failed")
    DownloadStatus.CANCELED -> bi(isRtl, "لغوشده", "Canceled")
}

private fun formatSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L).toDouble()
    return when {
        safe < 1024.0 -> String.format(Locale.US, "%.0f B", safe)
        safe < 1024.0 * 1024.0 -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
        safe < 1024.0 * 1024.0 * 1024.0 -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
    }
}

private fun bi(isRtl: Boolean, fa: String, en: String): String = if (isRtl) fa else en
