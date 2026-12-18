package com.ali.browser.download

import android.content.Context
import android.os.Environment
import com.ali.browser.data.BrowserDb
import com.ali.browser.data.DownloadRecord
import com.ali.browser.data.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class DownloadLiveMetrics(
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long? = null
)

data class DownloadManagerUiState(
    val records: List<DownloadRecord> = emptyList(),
    val metricsById: Map<Long, DownloadLiveMetrics> = emptyMap(),
    val maxConcurrentDownloads: Int = 3,
    val speedLimitBytesPerSec: Long = 0L, // 0 = نامحدود
    val autoRetryCount: Int = 2,
    val downloadDirectoryPath: String = ""
)

class DownloadEngine(
    context: Context,
    private val db: BrowserDb = BrowserDb.getInstance(context),
    private val client: OkHttpClient = defaultHttpClient()
) {
    private val appCtx = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val jobs = ConcurrentHashMap<Long, Job>()
    private val manualPauseIds = ConcurrentHashMap.newKeySet<Long>()
    private val manualCancelIds = ConcurrentHashMap.newKeySet<Long>()

    private var concurrencySemaphore = Semaphore(DEFAULT_MAX_CONCURRENT)

    private val _state = MutableStateFlow(
        DownloadManagerUiState(
            downloadDirectoryPath = resolveDefaultDownloadDir(appCtx).absolutePath
        )
    )
    val state: StateFlow<DownloadManagerUiState> = _state.asStateFlow()

    init {
        refreshFromDb()
    }

    fun refreshFromDb() {
        scope.launch {
            val records = db.getAllDownloads()
            _state.update { current ->
                val validIds = records.map { it.id }.toSet()
                current.copy(
                    records = records,
                    metricsById = current.metricsById.filterKeys { it in validIds }
                )
            }
        }
    }

    fun setMaxConcurrentDownloads(maxConcurrent: Int) {
        val clamped = maxConcurrent.coerceIn(1, 6)
        concurrencySemaphore = Semaphore(clamped)
        _state.update { it.copy(maxConcurrentDownloads = clamped) }
    }

    fun setSpeedLimitBytesPerSec(bytesPerSec: Long) {
        _state.update { it.copy(speedLimitBytesPerSec = bytesPerSec.coerceAtLeast(0L)) }
    }

    fun setDownloadDirectory(path: String) {
        val dir = File(path.trim()).takeIf { it.isNotBlank() } ?: resolveDefaultDownloadDir(appCtx)
        if (!dir.exists()) dir.mkdirs()
        _state.update { it.copy(downloadDirectoryPath = dir.absolutePath) }
    }

    suspend fun findDuplicateByUrl(url: String): DownloadRecord? = db.findDownloadByUrl(url)

    /**
     * شروع یا افزودن دانلود جدید به صف.
     * اگر allowDuplicate=false باشد و رکورد قبلی وجود داشته باشد، همان را برمی‌گرداند.
     */
    fun enqueueDownload(
        url: String,
        suggestedFileName: String = "",
        mimeType: String = "application/octet-stream",
        expectedSha256: String = "",
        allowDuplicate: Boolean = true,
        highPriority: Boolean = false
    ): Job = scope.launch {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            return@launch
        }

        if (!allowDuplicate) {
            val existing = db.findDownloadByUrl(cleanUrl)
            if (existing != null && existing.status == DownloadStatus.COMPLETED) {
                return@launch
            }
        }

        val targetDir = File(_state.value.downloadDirectoryPath).apply { mkdirs() }
        val baseName = sanitizeFileName(
            suggestedFileName.ifBlank { extractFileNameFromUrl(cleanUrl) }
        )
        val uniqueFile = resolveUniqueFile(targetDir, baseName)

        val id = db.insertDownload(
            DownloadRecord(
                url = cleanUrl,
                fileName = uniqueFile.name,
                filePath = uniqueFile.absolutePath,
                mimeType = mimeType.ifBlank { "application/octet-stream" },
                status = DownloadStatus.QUEUED,
                sha256 = expectedSha256.trim().lowercase(Locale.US)
            )
        )
        refreshFromDb()
        startWorker(id = id, expectedSha256 = expectedSha256, highPriority = highPriority)
    }

    fun pauseDownload(id: Long) {
        manualPauseIds.add(id)
        jobs.remove(id)?.cancel()
        scope.launch {
            val record = db.getAllDownloads().firstOrNull { it.id == id } ?: return@launch
            val currentBytes = File(record.filePath).takeIf { it.exists() }?.length()
                ?: record.downloadedBytes
            db.updateDownloadProgress(
                id = id,
                downloadedBytes = currentBytes,
                totalBytes = record.totalBytes,
                status = DownloadStatus.PAUSED
            )
            clearMetric(id)
            refreshFromDb()
        }
    }

    fun resumeDownload(id: Long, highPriority: Boolean = true) {
        manualPauseIds.remove(id)
        manualCancelIds.remove(id)
        scope.launch {
            val record = db.getAllDownloads().firstOrNull { it.id == id } ?: return@launch
            if (record.status == DownloadStatus.COMPLETED) return@launch
            db.updateDownloadProgress(
                id = id,
                downloadedBytes = record.downloadedBytes,
                totalBytes = record.totalBytes,
                status = DownloadStatus.QUEUED,
                errorMessage = ""
            )
            refreshFromDb()
            startWorker(id = id, expectedSha256 = record.sha256, highPriority = highPriority)
        }
    }

    fun cancelDownload(id: Long, deletePartialFile: Boolean = true) {
        manualCancelIds.add(id)
        manualPauseIds.remove(id)
        jobs.remove(id)?.cancel()
        scope.launch {
            val record = db.getAllDownloads().firstOrNull { it.id == id }
            if (record != null && deletePartialFile) {
                runCatching { File(record.filePath).delete() }
            }
            db.updateDownloadProgress(
                id = id,
                downloadedBytes = if (deletePartialFile) 0L else (record?.downloadedBytes ?: 0L),
                totalBytes = record?.totalBytes ?: -1L,
                status = DownloadStatus.CANCELED
            )
            clearMetric(id)
            refreshFromDb()
        }
    }

    fun deleteDownloadRecord(id: Long, deleteFile: Boolean = false) {
        jobs.remove(id)?.cancel()
        scope.launch {
            val record = db.getAllDownloads().firstOrNull { it.id == id }
            if (record != null && deleteFile) {
                runCatching { File(record.filePath).delete() }
            }
            db.deleteDownload(id)
            clearMetric(id)
            refreshFromDb()
        }
    }

    fun cleanIncompleteFiles(): Int {
        val current = _state.value.records
        var cleaned = 0
        current.forEach { rec ->
            if (rec.status != DownloadStatus.COMPLETED) {
                val file = File(rec.filePath)
                if (file.exists() && file.delete()) {
                    cleaned++
                }
            }
        }
        return cleaned
    }

    fun release() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        scope.cancel()
    }

    // -------------------------------------------------------------------------
    // اجرای واقعی دانلود در صف با پشتیبانی از Range Resume و محدودیت سرعت
    // -------------------------------------------------------------------------

    private fun startWorker(id: Long, expectedSha256: String, highPriority: Boolean) {
        jobs[id]?.cancel()
        val job = scope.launch {
            if (!highPriority) {
                delay(150L)
            }
            concurrencySemaphore.withPermit {
                executeDownloadWithRetry(id, expectedSha256)
            }
        }
        jobs[id] = job
    }

    private suspend fun executeDownloadWithRetry(id: Long, expectedSha256: String) {
        val maxRetries = _state.value.autoRetryCount.coerceAtLeast(0)
        var attempt = 0

        while (true) {
            if (manualCancelIds.contains(id) || manualPauseIds.contains(id)) return

            val record = db.getAllDownloads().firstOrNull { it.id == id } ?: return
            val targetFile = File(record.filePath)
            targetFile.parentFile?.mkdirs()

            val existingBytes = if (targetFile.exists()) targetFile.length() else 0L
            db.updateDownloadProgress(
                id = id,
                downloadedBytes = existingBytes,
                totalBytes = record.totalBytes,
                status = DownloadStatus.RUNNING,
                errorMessage = ""
            )
            refreshFromDb()

            try {
                val result = streamDownload(
                    id = id,
                    url = record.url,
                    targetFile = targetFile,
                    existingBytes = existingBytes,
                    previousTotalBytes = record.totalBytes
                )

                if (manualPauseIds.contains(id) || manualCancelIds.contains(id)) return

                val computedHash = computeSha256(targetFile)
                val expected = expectedSha256.trim().lowercase(Locale.US)
                if (expected.isNotEmpty() && !computedHash.equals(expected, ignoreCase = true)) {
                    throw IOException("SHA-256 mismatch (expected $expected, got $computedHash)")
                }

                db.updateDownloadProgress(
                    id = id,
                    downloadedBytes = targetFile.length(),
                    totalBytes = result.totalBytes.takeIf { it > 0L } ?: targetFile.length(),
                    status = DownloadStatus.COMPLETED,
                    errorMessage = "",
                    sha256 = computedHash
                )
                clearMetric(id)
                refreshFromDb()
                return
            } catch (e: Exception) {
                if (manualPauseIds.contains(id) || manualCancelIds.contains(id)) return

                attempt++
                if (attempt <= maxRetries) {
                    val backoffMs = (attempt * 1500L).coerceAtMost(6000L)
                    db.updateDownloadProgress(
                        id = id,
                        downloadedBytes = targetFile.takeIf { it.exists() }?.length() ?: existingBytes,
                        totalBytes = record.totalBytes,
                        status = DownloadStatus.QUEUED,
                        errorMessage = "Retry $attempt/$maxRetries: ${e.message.orEmpty().take(120)}"
                    )
                    refreshFromDb()
                    delay(backoffMs)
                } else {
                    db.updateDownloadProgress(
                        id = id,
                        downloadedBytes = targetFile.takeIf { it.exists() }?.length() ?: existingBytes,
                        totalBytes = record.totalBytes,
                        status = DownloadStatus.FAILED,
                        errorMessage = (e.message ?: "Download failed").take(180)
                    )
                    clearMetric(id)
                    refreshFromDb()
                    return
                }
            }
        }
    }

    private data class StreamResult(val totalBytes: Long)

    private fun streamDownload(
        id: Long,
        url: String,
        targetFile: File,
        existingBytes: Long,
        previousTotalBytes: Long
    ): StreamResult {
        val reqBuilder = Request.Builder().url(url)
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                throw IOException("HTTP ${response.code}")
            }

            val isResume = response.code == 206 && existingBytes > 0L
            val appendMode = isResume
            val body = response.body ?: throw IOException("Empty response body")
            val contentLength = body.contentLength()
            val totalBytes = when {
                isResume && contentLength > 0L -> existingBytes + contentLength
                contentLength > 0L -> contentLength
                else -> previousTotalBytes
            }

            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var totalWritten = if (appendMode) existingBytes else 0L
            var windowBytes = 0L
            var windowStartMs = System.currentTimeMillis()
            var lastUiUpdateMs = windowStartMs

            FileOutputStream(targetFile, appendMode).use { out ->
                body.byteStream().use { input: InputStream ->
                    while (true) {
                        if (manualPauseIds.contains(id) || manualCancelIds.contains(id)) {
                            throw IOException("Interrupted by user")
                        }

                        val read = input.read(buffer)
                        if (read == -1) break

                        out.write(buffer, 0, read)
                        totalWritten += read
                        windowBytes += read

                        val now = System.currentTimeMillis()
                        val elapsedWindowMs = (now - windowStartMs).coerceAtLeast(1L)

                        // اعمال محدودیت سرعت در صورت فعال بودن
                        val speedLimit = _state.value.speedLimitBytesPerSec
                        if (speedLimit > 0L && elapsedWindowMs < 1000L) {
                            val expectedMs = (windowBytes * 1000L) / speedLimit
                            if (expectedMs > elapsedWindowMs) {
                                Thread.sleep((expectedMs - elapsedWindowMs).coerceAtMost(250L))
                            }
                        }

                        if (now - lastUiUpdateMs >= 500L) {
                            val speed = (windowBytes * 1000L) / elapsedWindowMs
                            val eta = if (totalBytes > totalWritten && speed > 0L) {
                                (totalBytes - totalWritten) / speed
                            } else {
                                null
                            }
                            updateMetric(id, DownloadLiveMetrics(speed, eta))
                            scope.launch {
                                db.updateDownloadProgress(
                                    id = id,
                                    downloadedBytes = totalWritten,
                                    totalBytes = totalBytes,
                                    status = DownloadStatus.RUNNING
                                )
                                refreshFromDb()
                            }
                            windowBytes = 0L
                            windowStartMs = now
                            lastUiUpdateMs = now
                        }
                    }
                }
                out.flush()
            }

            return StreamResult(totalBytes = totalBytes)
        }
    }

    private fun updateMetric(id: Long, metrics: DownloadLiveMetrics) {
        _state.update { current ->
            current.copy(metricsById = current.metricsById + (id to metrics))
        }
    }

    private fun clearMetric(id: Long) {
        _state.update { current ->
            current.copy(metricsById = current.metricsById - id)
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { inp ->
            val buf = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val n = inp.read(buf)
                if (n == -1) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { "download.bin" }

    private fun extractFileNameFromUrl(url: String): String {
        val clean = url.substringBefore("?").substringAfterLast("/").trim()
        return if (clean.isNotEmpty() && clean.length <= 140) clean else "download.bin"
    }

    private fun resolveUniqueFile(dir: File, baseName: String): File {
        var candidate = File(dir, baseName)
        if (!candidate.exists()) return candidate

        val dotIdx = baseName.lastIndexOf('.')
        val stem = if (dotIdx > 0) baseName.substring(0, dotIdx) else baseName
        val ext = if (dotIdx > 0) baseName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$stem ($counter)$ext")
            counter++
        }
        return candidate
    }

    companion object {
        private const val DEFAULT_MAX_CONCURRENT = 3
        private const val DEFAULT_BUFFER_SIZE = 16 * 1024

        fun resolveDefaultDownloadDir(context: Context): File {
            val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val target = File(publicDownloads, "AliBrowser")
            return if (runCatching { target.mkdirs() || target.exists() }.getOrDefault(false)) {
                target
            } else {
                File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "downloads")
                    .apply { mkdirs() }
            }
        }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
