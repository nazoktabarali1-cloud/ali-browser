package com.ali.browser.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

enum class DownloadStatus {
    QUEUED,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELED
}

data class BookmarkEntry(
    val id: Long = 0L,
    val title: String,
    val url: String,
    val folder: String = DEFAULT_FOLDER,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val DEFAULT_FOLDER = "General"
    }
}

data class HistoryEntry(
    val id: Long = 0L,
    val url: String,
    val title: String,
    val visitCount: Int = 1,
    val lastVisitedAt: Long = System.currentTimeMillis()
)

data class DownloadRecord(
    val id: Long = 0L,
    val url: String,
    val fileName: String,
    val filePath: String,
    val mimeType: String = "application/octet-stream",
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val sha256: String = "",
    val errorMessage: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

class BrowserDb private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE bookmarks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                folder TEXT NOT NULL DEFAULT '${BookmarkEntry.DEFAULT_FOLDER}',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_bookmarks_folder ON bookmarks(folder)")
        db.execSQL("CREATE UNIQUE INDEX idx_bookmarks_url_folder ON bookmarks(url, folder)")

        db.execSQL(
            """
            CREATE TABLE history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL UNIQUE,
                title TEXT NOT NULL,
                visit_count INTEGER NOT NULL DEFAULT 1,
                last_visited_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_history_visited ON history(last_visited_at DESC)")
        db.execSQL("CREATE INDEX idx_history_count ON history(visit_count DESC)")

        db.execSQL(
            """
            CREATE TABLE downloads (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL,
                file_name TEXT NOT NULL,
                file_path TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                total_bytes INTEGER NOT NULL DEFAULT -1,
                downloaded_bytes INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL,
                sha256 TEXT NOT NULL DEFAULT '',
                error_message TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_downloads_created ON downloads(created_at DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // برای مهاجرت‌های نسخه‌های بعدی محفوظ می‌ماند
    }

    // =========================================================================
    // 1. بوکمارک‌ها و پوشه‌ها (Bookmarks) + ایمپورت/اکسپورت HTML
    // =========================================================================

    suspend fun addOrUpdateBookmark(
        title: String,
        url: String,
        folder: String = BookmarkEntry.DEFAULT_FOLDER
    ): Long = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        val cleanTitle = title.trim().ifBlank { cleanUrl }
        val cleanFolder = folder.trim().ifBlank { BookmarkEntry.DEFAULT_FOLDER }

        val values = ContentValues().apply {
            put("title", cleanTitle)
            put("url", cleanUrl)
            put("folder", cleanFolder)
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict(
            "bookmarks",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    suspend fun updateBookmark(entry: BookmarkEntry): Boolean = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("title", entry.title.trim().ifBlank { entry.url })
            put("url", entry.url.trim())
            put("folder", entry.folder.trim().ifBlank { BookmarkEntry.DEFAULT_FOLDER })
        }
        writableDatabase.update("bookmarks", values, "id = ?", arrayOf(entry.id.toString())) > 0
    }

    suspend fun deleteBookmark(id: Long): Boolean = withContext(Dispatchers.IO) {
        writableDatabase.delete("bookmarks", "id = ?", arrayOf(id.toString())) > 0
    }

    suspend fun isBookmarked(url: String): Boolean = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT 1 FROM bookmarks WHERE url = ? LIMIT 1",
            arrayOf(url.trim())
        ).use { it.moveToFirst() }
    }

    suspend fun getBookmarks(folder: String? = null): List<BookmarkEntry> = withContext(Dispatchers.IO) {
        val sql = if (folder.isNullOrBlank()) {
            "SELECT id, title, url, folder, created_at FROM bookmarks ORDER BY created_at DESC"
        } else {
            "SELECT id, title, url, folder, created_at FROM bookmarks WHERE folder = ? ORDER BY created_at DESC"
        }
        val args = if (folder.isNullOrBlank()) null else arrayOf(folder.trim())
        readableDatabase.rawQuery(sql, args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(cursor.toBookmark())
                }
            }
        }
    }

    suspend fun getBookmarkFolders(): List<String> = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT DISTINCT folder FROM bookmarks ORDER BY folder COLLATE NOCASE ASC",
            null
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(cursor.getString(0))
                }
            }
        }
    }

    suspend fun searchBookmarks(query: String, limit: Int = 30): List<BookmarkEntry> =
        withContext(Dispatchers.IO) {
            val pattern = "%${query.trim()}%"
            readableDatabase.rawQuery(
                """
                SELECT id, title, url, folder, created_at
                FROM bookmarks
                WHERE title LIKE ? OR url LIKE ? OR folder LIKE ?
                ORDER BY created_at DESC
                LIMIT ?
                """.trimIndent(),
                arrayOf(pattern, pattern, pattern, limit.toString())
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(cursor.toBookmark())
                    }
                }
            }
        }

    /**
     * خروجی گرفتن از همه بوکمارک‌ها با فرمت استاندارد Netscape HTML
     * (قابل ایمپورت مستقیم در Google Chrome و Mozilla Firefox).
     */
    suspend fun exportBookmarksHtml(): String = withContext(Dispatchers.IO) {
        val all = getBookmarks(null)
        val grouped = all.groupBy { it.folder.ifBlank { BookmarkEntry.DEFAULT_FOLDER } }
        buildString {
            appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
            appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
            appendLine("<TITLE>Ali Browser Bookmarks</TITLE>")
            appendLine("<H1>Bookmarks</H1>")
            appendLine("<DL><p>")
            for ((folderName, items) in grouped) {
                appendLine("    <DT><H3>${escapeHtml(folderName)}</H3>")
                appendLine("    <DL><p>")
                for (item in items) {
                    val addDate = (item.createdAt / 1000L).coerceAtLeast(0L)
                    appendLine(
                        "        <DT><A HREF=\"${escapeHtml(item.url)}\" ADD_DATE=\"$addDate\">${escapeHtml(item.title)}</A>"
                    )
                }
                appendLine("    </DL><p>")
            }
            appendLine("</DL><p>")
        }
    }

    /**
     * وارد کردن بوکمارک‌ها از فایل HTML خروجی Chrome / Firefox.
     * @return تعداد بوکمارک‌های واردشده
     */
    suspend fun importBookmarksHtml(htmlContent: String): Int = withContext(Dispatchers.IO) {
        val folderRegex = Regex("""<H3[^>]*>(.*?)</H3>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val linkRegex = Regex(
            """<A\s+[^>]*HREF=["']([^"']+)["'][^>]*>(.*?)</A>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )

        var currentFolder = BookmarkEntry.DEFAULT_FOLDER
        var importedCount = 0
        val db = writableDatabase

        db.beginTransaction()
        try {
            htmlContent.lineSequence().forEach { line ->
                val folderMatch = folderRegex.find(line)
                if (folderMatch != null) {
                    val parsedFolder = unescapeHtml(folderMatch.groupValues[1]).trim()
                    if (parsedFolder.isNotEmpty()) {
                        currentFolder = parsedFolder
                    }
                }
                val linkMatch = linkRegex.find(line)
                if (linkMatch != null) {
                    val url = unescapeHtml(linkMatch.groupValues[1]).trim()
                    val title = unescapeHtml(linkMatch.groupValues[2]).trim().ifBlank { url }
                    if (url.startsWith("http://", ignoreCase = true) ||
                        url.startsWith("https://", ignoreCase = true)
                    ) {
                        val values = ContentValues().apply {
                            put("title", title)
                            put("url", url)
                            put("folder", currentFolder)
                            put("created_at", System.currentTimeMillis())
                        }
                        val rowId = db.insertWithOnConflict(
                            "bookmarks",
                            null,
                            values,
                            SQLiteDatabase.CONFLICT_IGNORE
                        )
                        if (rowId != -1L) importedCount++
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        importedCount
    }

    // =========================================================================
    // 2. تاریخچه مرورگر (History) + سایت‌های پرکاربرد
    // =========================================================================

    suspend fun recordVisit(url: String, title: String) = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl.startsWith("about:", ignoreCase = true)) return@withContext
        val cleanTitle = title.trim().ifBlank { cleanUrl }
        val now = System.currentTimeMillis()

        val db = writableDatabase
        db.beginTransaction()
        try {
            val existingCount = db.rawQuery(
                "SELECT visit_count FROM history WHERE url = ? LIMIT 1",
                arrayOf(cleanUrl)
            ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

            if (existingCount > 0) {
                val values = ContentValues().apply {
                    put("title", cleanTitle)
                    put("visit_count", existingCount + 1)
                    put("last_visited_at", now)
                }
                db.update("history", values, "url = ?", arrayOf(cleanUrl))
            } else {
                val values = ContentValues().apply {
                    put("url", cleanUrl)
                    put("title", cleanTitle)
                    put("visit_count", 1)
                    put("last_visited_at", now)
                }
                db.insert("history", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun getRecentHistory(limit: Int = 100): List<HistoryEntry> = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            """
            SELECT id, url, title, visit_count, last_visited_at
            FROM history
            ORDER BY last_visited_at DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toHistory())
            }
        }
    }

    suspend fun getTopSites(limit: Int = 8): List<HistoryEntry> = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            """
            SELECT id, url, title, visit_count, last_visited_at
            FROM history
            ORDER BY visit_count DESC, last_visited_at DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toHistory())
            }
        }
    }

    suspend fun searchHistory(query: String, limit: Int = 30): List<HistoryEntry> =
        withContext(Dispatchers.IO) {
            val pattern = "%${query.trim()}%"
            readableDatabase.rawQuery(
                """
                SELECT id, url, title, visit_count, last_visited_at
                FROM history
                WHERE title LIKE ? OR url LIKE ?
                ORDER BY visit_count DESC, last_visited_at DESC
                LIMIT ?
                """.trimIndent(),
                arrayOf(pattern, pattern, limit.toString())
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.toHistory())
                }
            }
        }

    suspend fun deleteHistoryItem(id: Long): Boolean = withContext(Dispatchers.IO) {
        writableDatabase.delete("history", "id = ?", arrayOf(id.toString())) > 0
    }

    /**
     * حذف تاریخچه از زمان مشخص تا الان (مثلاً ۱ ساعت اخیر، ۲۴ ساعت اخیر یا کل تاریخچه با 0L).
     */
    suspend fun deleteHistorySince(sinceTimestampMs: Long): Int = withContext(Dispatchers.IO) {
        if (sinceTimestampMs <= 0L) {
            writableDatabase.delete("history", null, null)
        } else {
            writableDatabase.delete(
                "history",
                "last_visited_at >= ?",
                arrayOf(sinceTimestampMs.toString())
            )
        }
    }

    // =========================================================================
    // 3. مدیریت رکوردهای دانلود منیجر (Downloads)
    // =========================================================================

    suspend fun insertDownload(record: DownloadRecord): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("url", record.url)
            put("file_name", record.fileName)
            put("file_path", record.filePath)
            put("mime_type", record.mimeType)
            put("total_bytes", record.totalBytes)
            put("downloaded_bytes", record.downloadedBytes)
            put("status", record.status.name)
            put("sha256", record.sha256)
            put("error_message", record.errorMessage)
            put("created_at", now)
            put("updated_at", now)
        }
        writableDatabase.insert("downloads", null, values)
    }

    suspend fun updateDownloadProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        status: DownloadStatus,
        errorMessage: String = "",
        sha256: String? = null
    ) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("downloaded_bytes", downloadedBytes)
            put("total_bytes", totalBytes)
            put("status", status.name)
            put("error_message", errorMessage)
            if (sha256 != null) put("sha256", sha256)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("downloads", values, "id = ?", arrayOf(id.toString()))
    }

    suspend fun getAllDownloads(): List<DownloadRecord> = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            """
            SELECT id, url, file_name, file_path, mime_type, total_bytes, downloaded_bytes,
                   status, sha256, error_message, created_at, updated_at
            FROM downloads
            ORDER BY created_at DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toDownload())
            }
        }
    }

    suspend fun findDownloadByUrl(url: String): DownloadRecord? = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            """
            SELECT id, url, file_name, file_path, mime_type, total_bytes, downloaded_bytes,
                   status, sha256, error_message, created_at, updated_at
            FROM downloads
            WHERE url = ?
            ORDER BY created_at DESC
            LIMIT 1
            """.trimIndent(),
            arrayOf(url.trim())
        ).use { c -> if (c.moveToFirst()) c.toDownload() else null }
    }

    suspend fun deleteDownload(id: Long): Boolean = withContext(Dispatchers.IO) {
        writableDatabase.delete("downloads", "id = ?", arrayOf(id.toString())) > 0
    }

    // =========================================================================
    // توابع کمکی تبدیل Cursor و HTML
    // =========================================================================

    private fun Cursor.toBookmark(): BookmarkEntry = BookmarkEntry(
        id = getLong(0),
        title = getString(1),
        url = getString(2),
        folder = getString(3),
        createdAt = getLong(4)
    )

    private fun Cursor.toHistory(): HistoryEntry = HistoryEntry(
        id = getLong(0),
        url = getString(1),
        title = getString(2),
        visitCount = getInt(3),
        lastVisitedAt = getLong(4)
    )

    private fun Cursor.toDownload(): DownloadRecord = DownloadRecord(
        id = getLong(0),
        url = getString(1),
        fileName = getString(2),
        filePath = getString(3),
        mimeType = getString(4),
        totalBytes = getLong(5),
        downloadedBytes = getLong(6),
        status = runCatching { DownloadStatus.valueOf(getString(7).uppercase(Locale.US)) }
            .getOrDefault(DownloadStatus.FAILED),
        sha256 = getString(8),
        errorMessage = getString(9),
        createdAt = getLong(10),
        updatedAt = getLong(11)
    )

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun unescapeHtml(text: String): String = text
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")

    companion object {
        private const val DB_NAME = "ali_browser.db"
        private const val DB_VERSION = 1

        @Volatile
        private var instance: BrowserDb? = null

        fun getInstance(context: Context): BrowserDb =
            instance ?: synchronized(this) {
                instance ?: BrowserDb(context).also { instance = it }
            }
    }
}
