package com.ali.browser

import android.content.Context
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

@Composable
fun FindInPageBar(
    query: String,
    currentMatch: Int,
    totalMatches: Int,
    isPersian: Boolean,
    onQueryChange: (String) -> Unit,
    onFindPrev: () -> Unit,
    onFindNext: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 4.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (isPersian) "جستجو در صفحه..." else "Find in page...") },
                singleLine = true,
                shape = RoundedCornerShape(20.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (query.isBlank()) "" else "$currentMatch/$totalMatches",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(onClick = onFindPrev) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous")
            }
            IconButton(onClick = onFindNext) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next")
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Close")
            }
        }
    }
}

@Composable
fun ReaderModeOverlay(
    title: String,
    url: String,
    content: String,
    isLoading: Boolean,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    var fontSizeSp by remember { mutableStateOf(18) }
    var themeMode by remember { mutableStateOf(0) } // 0=light, 1=sepia, 2=dark

    val bgColor = when (themeMode) {
        1 -> Color(0xFFF6EFE0)
        2 -> Color(0xFF16181D)
        else -> Color(0xFFFAFAFA)
    }
    val fgColor = when (themeMode) {
        1 -> Color(0xFF3E3022)
        2 -> Color(0xFFE6E8EC)
        else -> Color(0xFF1F2328)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = bgColor) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isPersian) "حالت مطالعه" else "Reader Mode",
                    color = fgColor,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { fontSizeSp = (fontSizeSp - 2).coerceAtLeast(13) }) {
                        Text("A-", color = fgColor, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { fontSizeSp = (fontSizeSp + 2).coerceAtMost(28) }) {
                        Text("A+", color = fgColor, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { themeMode = (themeMode + 1) % 3 }) {
                        Icon(Icons.Default.Palette, contentDescription = "Theme", tint = fgColor)
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = fgColor)
                    }
                }
            }
            HorizontalDivider(color = fgColor.copy(alpha = 0.15f))

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    Text(
                        text = title.ifBlank { if (isPersian) "مقاله" else "Article" },
                        color = fgColor,
                        fontSize = (fontSizeSp + 6).sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = (fontSizeSp + 12).sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = url,
                        color = fgColor.copy(alpha = 0.6f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = content.ifBlank {
                            if (isPersian) "محتوای متنی قابل استخراج برای این صفحه پیدا نشد."
                            else "No readable article text found on this page."
                        },
                        color = fgColor,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp + 10).sp
                    )
                }
            }
        }
    }
}

@Composable
fun AdvancedDownloadsOverlay(
    engine: DownloadEngine,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf(DownloadCategory.ALL) }
    var showAddUrlDialog by remember { mutableStateOf(false) }
    var showSpeedLimitDialog by remember { mutableStateOf(false) }

    val filtered = engine.items.filter {
        selectedCategory == DownloadCategory.ALL || it.category == selectedCategory
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isPersian) "دانلود منیجر (${engine.items.size})" else "Downloads (${engine.items.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    IconButton(onClick = { showAddUrlDialog = true }) {
                        Icon(Icons.Default.AddLink, contentDescription = "Add Download URL")
                    }
                    IconButton(onClick = { showSpeedLimitDialog = true }) {
                        Icon(Icons.Default.Speed, contentDescription = "Speed Limit")
                    }
                    IconButton(onClick = { engine.clearIncomplete() }) {
                        Icon(Icons.Default.CleaningServices, contentDescription = "Clear Incomplete")
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            }

            if (engine.speedLimitKbPerSec.value > 0) {
                Text(
                    text = if (isPersian) "محدودیت سرعت فعال: ${engine.speedLimitKbPerSec.value} KB/s"
                    else "Speed limit: ${engine.speedLimitKbPerSec.value} KB/s",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DownloadCategory.entries.forEach { cat ->
                    val label = when (cat) {
                        DownloadCategory.ALL -> if (isPersian) "همه" else "All"
                        DownloadCategory.DOCUMENTS -> if (isPersian) "اسناد" else "Docs"
                        DownloadCategory.MEDIA -> if (isPersian) "رسانه" else "Media"
                        DownloadCategory.ARCHIVES -> if (isPersian) "فشرده" else "Archives"
                        DownloadCategory.APPS -> if (isPersian) "اپ/افزونه" else "Apps"
                        DownloadCategory.OTHER -> if (isPersian) "سایر" else "Other"
                    }
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(label) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(if (isPersian) "دانلودی در این دسته وجود ندارد" else "No downloads in this category")
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.id }) { d ->
                        val progress = if (d.totalBytes > 0L) {
                            (d.downloadedBytes.toFloat() / d.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.InsertDriveFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(8.dp))
                                    Text(d.fileName, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                    Text(d.status.name, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                }
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { if (d.status == DownloadStatus.COMPLETED) 1f else progress },
                                    modifier = Modifier.fillMaxWidth().height(4.dp)
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${formatBytes(d.downloadedBytes)} / ${if (d.totalBytes > 0) formatBytes(d.totalBytes) else "?"}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (d.status == DownloadStatus.DOWNLOADING) {
                                        Text(
                                            text = "${formatBytes(d.speedBytesPerSec)}/s • ETA ${formatEta(d.totalBytes, d.downloadedBytes, d.speedBytesPerSec)}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else if (d.sha256.isNotBlank()) {
                                        Text(
                                            text = "SHA256: ${d.sha256}",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (d.errorMessage.isNotBlank()) {
                                    Text(d.errorMessage, fontSize = 11.sp, color = Color(0xFFEA4335))
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    when (d.status) {
                                        DownloadStatus.DOWNLOADING -> {
                                            TextButton(onClick = { engine.pause(d.id) }) {
                                                Text(if (isPersian) "مکث" else "Pause")
                                            }
                                            TextButton(onClick = { engine.cancel(d.id) }) {
                                                Text(if (isPersian) "لغو" else "Cancel")
                                            }
                                        }
                                        DownloadStatus.PAUSED, DownloadStatus.FAILED, DownloadStatus.QUEUED -> {
                                            TextButton(onClick = { engine.startDownload(d.id) }) {
                                                Text(if (isPersian) "ادامه" else "Resume")
                                            }
                                            TextButton(onClick = { engine.cancel(d.id) }) {
                                                Text(if (isPersian) "لغو" else "Cancel")
                                            }
                                        }
                                        else -> Unit
                                    }
                                    IconButton(onClick = { engine.remove(d.id, deleteFile = true) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddUrlDialog) {
        var urlInput by remember { mutableStateOf("https://") }
        AlertDialog(
            onDismissRequest = { showAddUrlDialog = false },
            title = { Text(if (isPersian) "افزودن لینک دانلود" else "Add Download URL") },
            text = {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("URL") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    engine.enqueue(urlInput)
                    showAddUrlDialog = false
                }) { Text(if (isPersian) "شروع دانلود" else "Download") }
            },
            dismissButton = {
                TextButton(onClick = { showAddUrlDialog = false }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }

    if (showSpeedLimitDialog) {
        AlertDialog(
            onDismissRequest = { showSpeedLimitDialog = false },
            title = { Text(if (isPersian) "محدودیت سرعت دانلود" else "Download Speed Limit") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0, 256, 512, 1024, 2048).forEach { kb ->
                        OutlinedButton(
                            onClick = {
                                engine.speedLimitKbPerSec.value = kb
                                showSpeedLimitDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (kb == 0) (if (isPersian) "نامحدود" else "Unlimited") else "$kb KB/s")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedLimitDialog = false }) { Text(if (isPersian) "بستن" else "Close") }
            }
        )
    }
}

object PdfPrintHelper {
    fun printPdfFile(context: Context, pdfFile: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: android.os.Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(jobName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination?.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }
}
