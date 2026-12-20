package com.ali.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class BookmarkFolder(
    val id: Long,
    val name: String,
    val parentId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class BookmarkItem(
    val id: Long,
    val title: String,
    val url: String,
    val folderId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class HistoryItem(
    val id: Long,
    val title: String,
    val url: String,
    val visitCount: Int,
    val lastVisited: Long
)

data class TabGroupRecord(
    val id: Long,
    val name: String,
    val colorHex: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class SavedTabRecord(
    val id: String,
    val title: String,
    val url: String,
    val isIncognito: Boolean,
    val isPinned: Boolean,
    val isMuted: Boolean,
    val isSleeping: Boolean,
    val desktopMode: Boolean,
    val groupId: Long?,
    val sortOrder: Int,
    val thumbnailPath: String?
)

data class DownloadRecord(
    val id: Long,
    val url: String,
    val fileName: String,
    val filePath: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val status: String,
    val sha256: String,
    val createdAt: Long
)

class BrowserDb(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "ali_browser.db"
        const val DB_VERSION = 2

        const val TBL_FOLDERS = "bookmark_folders"
        const val TBL_BOOKMARKS = "bookmarks"
        const val TBL_HISTORY = "history"
        const val TBL_TAB_GROUPS = "tab_groups"
        const val TBL_SAVED_TABS = "saved_tabs"
        const val TBL_DOWNLOADS = "downloads"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_FOLDERS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                parent_id INTEGER,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_BOOKMARKS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                folder_id INTEGER,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_HISTORY (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL UNIQUE,
                visit_count INTEGER NOT NULL DEFAULT 1,
                last_visited INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_TAB_GROUPS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                color_hex TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_SAVED_TABS (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                is_incognito INTEGER NOT NULL DEFAULT 0,
                is_pinned INTEGER NOT NULL DEFAULT 0,
                is_muted INTEGER NOT NULL DEFAULT 0,
                is_sleeping INTEGER NOT NULL DEFAULT 0,
                desktop_mode INTEGER NOT NULL DEFAULT 0,
                group_id INTEGER,
                sort_order INTEGER NOT NULL DEFAULT 0,
                thumbnail_path TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_DOWNLOADS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL,
                file_name TEXT NOT NULL,
                file_path TEXT NOT NULL,
                total_bytes INTEGER NOT NULL DEFAULT 0,
                downloaded_bytes INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL,
                sha256 TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            onCreate(db)
            try {
                db.execSQL("ALTER TABLE $TBL_BOOKMARKS ADD COLUMN folder_id INTEGER")
            } catch (_: Exception) {
            }
        }
    }

    // ---------------- Bookmark Folders ----------------

    fun createFolder(name: String, parentId: Long? = null): Long {
        val cv = ContentValues().apply {
            put("name", name.trim())
            if (parentId != null) put("parent_id", parentId) else putNull("parent_id")
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert(TBL_FOLDERS, null, cv)
    }

    fun renameFolder(id: Long, newName: String) {
        val cv = ContentValues().apply { put("name", newName.trim()) }
        writableDatabase.update(TBL_FOLDERS, cv, "id=?", arrayOf(id.toString()))
    }

    fun deleteFolderRecursive(folderId: Long) {
        val db = writableDatabase
        val children = getFolders(folderId)
        children.forEach { deleteFolderRecursive(it.id) }
        db.delete(TBL_BOOKMARKS, "folder_id=?", arrayOf(folderId.toString()))
        db.delete(TBL_FOLDERS, "id=?", arrayOf(folderId.toString()))
    }

    fun getFolders(parentId: Long? = null): List<BookmarkFolder> {
        val list = mutableListOf<BookmarkFolder>()
        val selection = if (parentId == null) "parent_id IS NULL" else "parent_id=?"
        val args = if (parentId == null) null else arrayOf(parentId.toString())
        readableDatabase.query(TBL_FOLDERS, null, selection, args, null, null, "name COLLATE NOCASE ASC").use { c ->
            while (c.moveToNext()) {
                val pIdx = c.getColumnIndexOrThrow("parent_id")
                list.add(
                    BookmarkFolder(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        parentId = if (c.isNull(pIdx)) null else c.getLong(pIdx),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return list
    }

    fun getAllFolders(): List<BookmarkFolder> {
        val list = mutableListOf<BookmarkFolder>()
        readableDatabase.query(TBL_FOLDERS, null, null, null, null, null, "name COLLATE NOCASE ASC").use { c ->
            while (c.moveToNext()) {
                val pIdx = c.getColumnIndexOrThrow("parent_id")
                list.add(
                    BookmarkFolder(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        parentId = if (c.isNull(pIdx)) null else c.getLong(pIdx),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return list
    }

    // ---------------- Bookmarks ----------------

    fun addBookmark(title: String, url: String, folderId: Long? = null): Long {
        val cleanUrl = url.trim()
        val existing = getBookmarkByUrl(cleanUrl)
        if (existing != null) {
            updateBookmark(existing.id, title.ifBlank { existing.title }, cleanUrl, folderId ?: existing.folderId)
            return existing.id
        }
        val cv = ContentValues().apply {
            put("title", title.ifBlank { cleanUrl }.trim())
            put("url", cleanUrl)
            if (folderId != null) put("folder_id", folderId) else putNull("folder_id")
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert(TBL_BOOKMARKS, null, cv)
    }

    fun updateBookmark(id: Long, title: String, url: String, folderId: Long?) {
        val cv = ContentValues().apply {
            put("title", title.ifBlank { url }.trim())
            put("url", url.trim())
            if (folderId != null) put("folder_id", folderId) else putNull("folder_id")
        }
        writableDatabase.update(TBL_BOOKMARKS, cv, "id=?", arrayOf(id.toString()))
    }

    fun deleteBookmark(id: Long) {
        writableDatabase.delete(TBL_BOOKMARKS, "id=?", arrayOf(id.toString()))
    }

    fun deleteBookmarkByUrl(url: String) {
        writableDatabase.delete(TBL_BOOKMARKS, "url=?", arrayOf(url.trim()))
    }

    fun getBookmarkByUrl(url: String): BookmarkItem? {
        readableDatabase.query(TBL_BOOKMARKS, null, "url=?", arrayOf(url.trim()), null, null, null, "1").use { c ->
            if (c.moveToFirst()) return readBookmark(c)
        }
        return null
    }

    fun getBookmarksInFolder(folderId: Long?): List<BookmarkItem> {
        val list = mutableListOf<BookmarkItem>()
        val selection = if (folderId == null) "folder_id IS NULL" else "folder_id=?"
        val args = if (folderId == null) null else arrayOf(folderId.toString())
        readableDatabase.query(TBL_BOOKMARKS, null, selection, args, null, null, "created_at DESC").use { c ->
            while (c.moveToNext()) list.add(readBookmark(c))
        }
        return list
    }

    fun getAllBookmarks(): List<BookmarkItem> {
        val list = mutableListOf<BookmarkItem>()
        readableDatabase.query(TBL_BOOKMARKS, null, null, null, null, null, "created_at DESC").use { c ->
            while (c.moveToNext()) list.add(readBookmark(c))
        }
        return list
    }

    fun searchBookmarks(query: String): List<BookmarkItem> {
        val q = "%${query.trim()}%"
        val list = mutableListOf<BookmarkItem>()
        readableDatabase.query(
            TBL_BOOKMARKS, null,
            "title LIKE ? OR url LIKE ?",
            arrayOf(q, q),
            null, null, "created_at DESC"
        ).use { c ->
            while (c.moveToNext()) list.add(readBookmark(c))
        }
        return list
    }

    private fun readBookmark(c: android.database.Cursor): BookmarkItem {
        val fIdx = c.getColumnIndexOrThrow("folder_id")
        return BookmarkItem(
            id = c.getLong(c.getColumnIndexOrThrow("id")),
            title = c.getString(c.getColumnIndexOrThrow("title")),
            url = c.getString(c.getColumnIndexOrThrow("url")),
            folderId = if (c.isNull(fIdx)) null else c.getLong(fIdx),
            createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
        )
    }

    // ---------------- History ----------------

    fun recordHistory(title: String, url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl.startsWith("about:")) return
        val now = System.currentTimeMillis()
        val db = writableDatabase
        db.rawQuery("SELECT id, visit_count FROM $TBL_HISTORY WHERE url=?", arrayOf(cleanUrl)).use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(0)
                val count = c.getInt(1) + 1
                val cv = ContentValues().apply {
                    if (title.isNotBlank()) put("title", title.trim())
                    put("visit_count", count)
                    put("last_visited", now)
                }
                db.update(TBL_HISTORY, cv, "id=?", arrayOf(id.toString()))
                return
            }
        }
        val cv = ContentValues().apply {
            put("title", title.ifBlank { cleanUrl }.trim())
            put("url", cleanUrl)
            put("visit_count", 1)
            put("last_visited", now)
        }
        db.insert(TBL_HISTORY, null, cv)
    }

    fun getHistory(limit: Int = 500): List<HistoryItem> {
        val list = mutableListOf<HistoryItem>()
        readableDatabase.query(
            TBL_HISTORY, null, null, null, null, null,
            "last_visited DESC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) list.add(readHistory(c))
        }
        return list
    }

    fun searchHistory(query: String): List<HistoryItem> {
        val q = "%${query.trim()}%"
        val list = mutableListOf<HistoryItem>()
        readableDatabase.query(
            TBL_HISTORY, null,
            "title LIKE ? OR url LIKE ?",
            arrayOf(q, q),
            null, null, "last_visited DESC", "100"
        ).use { c ->
            while (c.moveToNext()) list.add(readHistory(c))
        }
        return list
    }

    fun deleteHistoryItem(id: Long) {
        writableDatabase.delete(TBL_HISTORY, "id=?", arrayOf(id.toString()))
    }

    fun clearHistorySince(sinceTimestampMs: Long) {
        if (sinceTimestampMs <= 0L) {
            writableDatabase.delete(TBL_HISTORY, null, null)
        } else {
            writableDatabase.delete(TBL_HISTORY, "last_visited >= ?", arrayOf(sinceTimestampMs.toString()))
        }
    }

    private fun readHistory(c: android.database.Cursor): HistoryItem = HistoryItem(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        title = c.getString(c.getColumnIndexOrThrow("title")),
        url = c.getString(c.getColumnIndexOrThrow("url")),
        visitCount = c.getInt(c.getColumnIndexOrThrow("visit_count")),
        lastVisited = c.getLong(c.getColumnIndexOrThrow("last_visited"))
    )

    // ---------------- Tab Groups ----------------

    fun createTabGroup(name: String, colorHex: String): Long {
        val cv = ContentValues().apply {
            put("name", name.trim())
            put("color_hex", colorHex)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert(TBL_TAB_GROUPS, null, cv)
    }

    fun updateTabGroup(id: Long, name: String, colorHex: String) {
        val cv = ContentValues().apply {
            put("name", name.trim())
            put("color_hex", colorHex)
        }
        writableDatabase.update(TBL_TAB_GROUPS, cv, "id=?", arrayOf(id.toString()))
    }

    fun deleteTabGroup(id: Long) {
        val db = writableDatabase
        val cv = ContentValues().apply { putNull("group_id") }
        db.update(TBL_SAVED_TABS, cv, "group_id=?", arrayOf(id.toString()))
        db.delete(TBL_TAB_GROUPS, "id=?", arrayOf(id.toString()))
    }

    fun getTabGroups(): List<TabGroupRecord> {
        val list = mutableListOf<TabGroupRecord>()
        readableDatabase.query(TBL_TAB_GROUPS, null, null, null, null, null, "created_at ASC").use { c ->
            while (c.moveToNext()) {
                list.add(
                    TabGroupRecord(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        colorHex = c.getString(c.getColumnIndexOrThrow("color_hex")),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return list
    }

    // ---------------- Saved Tabs (Auto Session Restore) ----------------

    fun replaceSavedTabs(tabs: List<SavedTabRecord>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TBL_SAVED_TABS, null, null)
            tabs.filter { !it.isIncognito }.forEachIndexed { idx, t ->
                val cv = ContentValues().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("url", t.url)
                    put("is_incognito", 0)
                    put("is_pinned", if (t.isPinned) 1 else 0)
                    put("is_muted", if (t.isMuted) 1 else 0)
                    put("is_sleeping", if (t.isSleeping) 1 else 0)
                    put("desktop_mode", if (t.desktopMode) 1 else 0)
                    if (t.groupId != null) put("group_id", t.groupId) else putNull("group_id")
                    put("sort_order", idx)
                    if (t.thumbnailPath != null) put("thumbnail_path", t.thumbnailPath) else putNull("thumbnail_path")
                }
                db.insert(TBL_SAVED_TABS, null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getSavedTabs(): List<SavedTabRecord> {
        val list = mutableListOf<SavedTabRecord>()
        readableDatabase.query(TBL_SAVED_TABS, null, null, null, null, null, "sort_order ASC").use { c ->
            while (c.moveToNext()) {
                val gIdx = c.getColumnIndexOrThrow("group_id")
                val thIdx = c.getColumnIndexOrThrow("thumbnail_path")
                list.add(
                    SavedTabRecord(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        title = c.getString(c.getColumnIndexOrThrow("title")),
                        url = c.getString(c.getColumnIndexOrThrow("url")),
                        isIncognito = c.getInt(c.getColumnIndexOrThrow("is_incognito")) == 1,
                        isPinned = c.getInt(c.getColumnIndexOrThrow("is_pinned")) == 1,
                        isMuted = c.getInt(c.getColumnIndexOrThrow("is_muted")) == 1,
                        isSleeping = c.getInt(c.getColumnIndexOrThrow("is_sleeping")) == 1,
                        desktopMode = c.getInt(c.getColumnIndexOrThrow("desktop_mode")) == 1,
                        groupId = if (c.isNull(gIdx)) null else c.getLong(gIdx),
                        sortOrder = c.getInt(c.getColumnIndexOrThrow("sort_order")),
                        thumbnailPath = if (c.isNull(thIdx)) null else c.getString(thIdx)
                    )
                )
            }
        }
        return list
    }

    // ---------------- Downloads ----------------

    fun getDownloads(): List<DownloadRecord> {
        val list = mutableListOf<DownloadRecord>()
        readableDatabase.query(TBL_DOWNLOADS, null, null, null, null, null, "created_at DESC").use { c ->
            while (c.moveToNext()) {
                list.add(
                    DownloadRecord(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        url = c.getString(c.getColumnIndexOrThrow("url")),
                        fileName = c.getString(c.getColumnIndexOrThrow("file_name")),
                        filePath = c.getString(c.getColumnIndexOrThrow("file_path")),
                        totalBytes = c.getLong(c.getColumnIndexOrThrow("total_bytes")),
                        downloadedBytes = c.getLong(c.getColumnIndexOrThrow("downloaded_bytes")),
                        status = c.getString(c.getColumnIndexOrThrow("status")),
                        sha256 = c.getString(c.getColumnIndexOrThrow("sha256")),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return list
    }

    fun addDownload(url: String, fileName: String, filePath: String, status: String = "Queued"): Long {
        val cv = ContentValues().apply {
            put("url", url)
            put("file_name", fileName)
            put("file_path", filePath)
            put("status", status)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert(TBL_DOWNLOADS, null, cv)
    }

    fun deleteDownload(id: Long) {
        writableDatabase.delete(TBL_DOWNLOADS, "id=?", arrayOf(id.toString()))
    }
}
