package com.ali.browser

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.max

enum class DownloadStatus {
    QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELED
}

enum class DownloadCategory {
    ALL, DOCUMENTS, MEDIA, ARCHIVES, APPS, OTHER
}

data class ActiveDownloadItem(
    val id: Long,
    val url: String,
    val fileName: String,
    val filePath: String,
    val category: DownloadCategory,
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val sha256: String = "",
    val errorMessage: String = "",
    val retries: Int = 0
)

class DownloadEngine(
    private val context: Context,
    private val db: BrowserDb
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val jobs = mutableMapOf<Long, Job>()

    val items = mutableStateListOf<ActiveDownloadItem>()
    val speedLimitKbPerSec = mutableStateOf(0) // 0 = unlimited
    val maxRetries = 3

    init {
        loadFromDb()
    }

    private fun downloadDir(): File {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun copyToSafFolderIfConfigured(localFile: File, displayName: String): String? {
        val uriStr = Phase1BrowserData.loadPrefs(context).downloadDirUri
        if (uriStr.isBlank()) return null
        return try {
            val treeUri = Uri.parse(uriStr)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
            )
            val ext = displayName.substringAfterLast('.', "").lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mime,
                displayName
            ) ?: return null

            context.contentResolver.openOutputStream(createdUri)?.use { out ->
                FileInputStream(localFile).use { input ->
                    input.copyTo(out)
                }
            } ?: return null

            createdUri.toString()
        } catch (_: Exception) {
            null
        }
    }

    fun detectCategory(fileName: String): DownloadCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt", "pptx", "csv", "epub" -> DownloadCategory.DOCUMENTS
            "mp4", "mkv", "avi", "webm", "mp3", "m4a", "wav", "flac", "jpg", "jpeg", "png", "webp", "gif" -> DownloadCategory.MEDIA
            "zip", "rar", "7z", "tar", "gz" -> DownloadCategory.ARCHIVES
            "apk", "xapk", "xpi" -> DownloadCategory.APPS
            else -> DownloadCategory.OTHER
        }
    }

    fun loadFromDb() {
        val records = db.getDownloads()
        items.clear()
        records.forEach { r ->
            val st = when (r.status) {
                "COMPLETED" -> DownloadStatus.COMPLETED
                "PAUSED" -> DownloadStatus.PAUSED
                "FAILED" -> DownloadStatus.FAILED
                "CANCELED" -> DownloadStatus.CANCELED
                "DOWNLOADING" -> DownloadStatus.PAUSED
                else -> DownloadStatus.QUEUED
            }
            items.add(
                ActiveDownloadItem(
                    id = r.id,
                    url = r.url,
                    fileName = r.fileName,
                    filePath = r.filePath,
                    category = detectCategory(r.fileName),
                    totalBytes = r.totalBytes,
                    downloadedBytes = r.downloadedBytes,
                    status = st,
                    sha256 = r.sha256
                )
            )
        }
    }

    private fun makeUniqueFileName(rawName: String): String {
        val safe = rawName.ifBlank { "download_${System.currentTimeMillis()}" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val dir = downloadDir()
        var candidate = safe
        var counter = 1
        val dot = safe.lastIndexOf('.')
        val base = if (dot > 0) safe.substring(0, dot) else safe
        val ext = if (dot > 0) safe.substring(dot) else ""
        while (File(dir, candidate).exists() && items.any { it.fileName == candidate && it.status == DownloadStatus.COMPLETED }) {
            candidate = "${base}_($counter)$ext"
            counter++
        }
        return candidate
    }

    fun enqueue(url: String, suggestedName: String? = null, mimeType: String? = null): Boolean {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) return false

        val guessed = suggestedName?.takeIf { it.isNotBlank() }
            ?: URLUtil.guessFileName(cleanUrl, null, mimeType)
        val fileName = makeUniqueFileName(guessed)
        val targetFile = File(downloadDir(), fileName)

        val id = db.addDownload(cleanUrl, fileName, targetFile.absolutePath, "QUEUED")
        val item = ActiveDownloadItem(
            id = id,
            url = cleanUrl,
            fileName = fileName,
            filePath = targetFile.absolutePath,
            category = detectCategory(fileName),
            status = DownloadStatus.QUEUED
        )
        items.add(0, item)
        startDownload(id)
        return true
    }

    fun startDownload(id: Long) {
        val existingJob = jobs[id]
        if (existingJob?.isActive == true) return
        val item = items.firstOrNull { it.id == id } ?: return
        if (item.status == DownloadStatus.COMPLETED) return

        updateItem(id) { it.copy(status = DownloadStatus.DOWNLOADING, errorMessage = "") }
        persistItem(id)

        val job = scope.launch {
            runDownloadLoop(id)
        }
        jobs[id] = job
    }

    private suspend fun runDownloadLoop(id: Long) {
        var current = items.firstOrNull { it.id == id } ?: return
        val file = File(current.filePath)
        var attempt = current.retries

        while (attempt <= maxRetries) {
            try {
                val existingLen = if (file.exists()) file.length() else 0L
                val reqBuilder = Request.Builder().url(current.url)
                if (existingLen > 0L) {
                    reqBuilder.header("Range", "bytes=$existingLen-")
                }

                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty body")
                    val isResume = resp.code == 206 && existingLen > 0L
                    val contentLength = body.contentLength()
                    val total = when {
                        isResume && contentLength > 0L -> existingLen + contentLength
                        contentLength > 0L -> contentLength
                        else -> current.totalBytes
                    }

                    var downloaded = if (isResume) existingLen else 0L
                    val raf = RandomAccessFile(file, "rw")
                    try {
                        raf.seek(downloaded)
                        val buffer = ByteArray(16 * 1024)
                        val input = body.byteStream()
                        var lastTick = System.currentTimeMillis()
                        var bytesSinceTick = 0L

                        while (currentCoroutineContext().isActive) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            raf.write(buffer, 0, read)
                            downloaded += read
                            bytesSinceTick += read

                            val limitKb = speedLimitKbPerSec.value
                            if (limitKb > 0) {
                                val expectedMs = (read * 1000L) / (limitKb * 1024L)
                                if (expectedMs > 0) delay(expectedMs)
                            }

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastTick
                            if (elapsed >= 350L) {
                                val speed = (bytesSinceTick * 1000L) / max(elapsed, 1L)
                                updateItem(id) {
                                    it.copy(
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                        speedBytesPerSec = speed,
                                        status = DownloadStatus.DOWNLOADING
                                    )
                                }
                                lastTick = now
                                bytesSinceTick = 0L
                            }
                        }
                    } finally {
                        raf.close()
                    }

                    if (!currentCoroutineContext().isActive) {
                        return
                    }

                    val hash = computeSha256(file)
                    val safUri = copyToSafFolderIfConfigured(file, current.fileName)
                    val finalPath = safUri ?: file.absolutePath

                    updateItem(id) {
                        it.copy(
                            filePath = finalPath,
                            downloadedBytes = file.length(),
                            totalBytes = max(total, file.length()),
                            speedBytesPerSec = 0L,
                            status = DownloadStatus.COMPLETED,
                            sha256 = hash
                        )
                    }
                    persistItem(id)
                    return
                }
            } catch (_: CancellationException) {
                return
            } catch (e: Exception) {
                attempt++
                if (attempt > maxRetries) {
                    updateItem(id) {
                        it.copy(
                            status = DownloadStatus.FAILED,
                            speedBytesPerSec = 0L,
                            errorMessage = e.message ?: "Error",
                            retries = attempt
                        )
                    }
                    persistItem(id)
                    return
                }
                delay(1200L * attempt)
                current = items.firstOrNull { it.id == id } ?: return
            }
        }
    }

    fun pause(id: Long) {
        jobs[id]?.cancel()
        jobs.remove(id)
        updateItem(id) { it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L) }
        persistItem(id)
    }

    fun cancel(id: Long) {
        jobs[id]?.cancel()
        jobs.remove(id)
        val item = items.firstOrNull { it.id == id } ?: return
        try {
            if (!item.filePath.startsWith("content://")) File(item.filePath).delete()
        } catch (_: Exception) {
        }
        updateItem(id) { it.copy(status = DownloadStatus.CANCELED, speedBytesPerSec = 0L, downloadedBytes = 0L) }
        persistItem(id)
    }

    fun remove(id: Long, deleteFile: Boolean = true) {
        jobs[id]?.cancel()
        jobs.remove(id)
        val item = items.firstOrNull { it.id == id }
        if (deleteFile && item != null) {
            try {
                if (!item.filePath.startsWith("content://")) File(item.filePath).delete()
            } catch (_: Exception) {
            }
        }
        db.deleteDownload(id)
        items.removeAll { it.id == id }
    }

    fun clearIncomplete() {
        val toRemove = items.filter {
            it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED
        }.map { it.id }
        toRemove.forEach { remove(it, deleteFile = true) }
    }

    private fun updateItem(id: Long, transform: (ActiveDownloadItem) -> ActiveDownloadItem) {
        val idx = items.indexOfFirst { it.id == id }
        if (idx >= 0) items[idx] = transform(items[idx])
    }

    private fun persistItem(id: Long) {
        val item = items.firstOrNull { it.id == id } ?: return
        val cv = android.content.ContentValues().apply {
            put("file_path", item.filePath)
            put("total_bytes", item.totalBytes)
            put("downloaded_bytes", item.downloadedBytes)
            put("status", item.status.name)
            put("sha256", item.sha256)
        }
        db.writableDatabase.update(BrowserDb.TBL_DOWNLOADS, cv, "id=?", arrayOf(id.toString()))
    }

    private fun computeSha256(file: File): String {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(8192)
                while (true) {
                    val r = fis.read(buf)
                    if (r <= 0) break
                    md.update(buf, 0, r)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }.take(16) + "…"
        } catch (_: Exception) {
            ""
        }
    }

    fun release() {
        scope.cancel()
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unitIdx = 0
    while (value >= 1024.0 && unitIdx < units.lastIndex) {
        value /= 1024.0
        unitIdx++
    }
    return "%.1f %s".format(value, units[unitIdx])
}

fun formatEta(total: Long, downloaded: Long, speed: Long): String {
    if (total <= 0L || speed <= 0L || downloaded >= total) return "--"
    val sec = (total - downloaded) / speed
    return when {
        sec < 60 -> "${sec}s"
        sec < 3600 -> "${sec / 60}m ${sec % 60}s"
        else -> "${sec / 3600}h ${(sec % 3600) / 60}m"
    }
}
