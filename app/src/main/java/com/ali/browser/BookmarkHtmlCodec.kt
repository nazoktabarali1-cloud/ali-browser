package com.ali.browser

import java.util.ArrayDeque

object BookmarkHtmlCodec {

    fun exportToHtml(db: BrowserDb): String {
        val allFolders = db.getAllFolders()
        val allBookmarks = db.getAllBookmarks()
        val foldersByParent = allFolders.groupBy { it.parentId }
        val bookmarksByFolder = allBookmarks.groupBy { it.folderId }

        val sb = StringBuilder()
        sb.appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        sb.appendLine("<!-- This is an automatically generated file. It will be read and overwritten. DO NOT EDIT! -->")
        sb.appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        sb.appendLine("<TITLE>Bookmarks</TITLE>")
        sb.appendLine("<H1>Bookmarks</H1>")
        sb.appendLine("<DL><p>")

        fun writeLevel(parentId: Long?, indent: String) {
            foldersByParent[parentId].orEmpty().forEach { folder ->
                val ts = (folder.createdAt / 1000L).toString()
                sb.appendLine("$indent<DT><H3 ADD_DATE=\"$ts\">${escapeHtml(folder.name)}</H3>")
                sb.appendLine("$indent<DL><p>")
                writeLevel(folder.id, "$indent    ")
                sb.appendLine("$indent</DL><p>")
            }
            bookmarksByFolder[parentId].orEmpty().forEach { bm ->
                val ts = (bm.createdAt / 1000L).toString()
                sb.appendLine("$indent<DT><A HREF=\"${escapeHtml(bm.url)}\" ADD_DATE=\"$ts\">${escapeHtml(bm.title)}</A>")
            }
        }

        writeLevel(null, "    ")
        sb.appendLine("</DL><p>")
        return sb.toString()
    }

    data class ImportResult(val foldersCreated: Int, val bookmarksImported: Int)

    fun importFromHtml(html: String, db: BrowserDb): ImportResult {
        var foldersCreated = 0
        var bookmarksImported = 0

        val folderStack = ArrayDeque<Long?>()
        folderStack.push(null)
        var pendingFolderName: String? = null

        val h3Regex = Regex("""<H3[^>]*>(.*?)</H3>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val aRegex = Regex("""<A[^>]*HREF="([^"]+)"[^>]*>(.*?)</A>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val dlOpenRegex = Regex("""<DL[^>]*>""", RegexOption.IGNORE_CASE)
        val dlCloseRegex = Regex("""</DL>""", RegexOption.IGNORE_CASE)

        val existingFolders = mutableMapOf<Pair<Long?, String>, Long>()
        db.getAllFolders().forEach { f ->
            existingFolders[f.parentId to f.name.lowercase()] = f.id
        }

        html.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            val h3Match = h3Regex.find(line)
            if (h3Match != null) {
                pendingFolderName = unescapeHtml(h3Match.groupValues[1].trim())
            }

            if (dlOpenRegex.containsMatchIn(line)) {
                val pName = pendingFolderName
                if (!pName.isNullOrBlank()) {
                    val parentId = folderStack.peek()
                    val key = parentId to pName.lowercase()
                    val folderId = existingFolders[key] ?: db.createFolder(pName, parentId).also {
                        existingFolders[key] = it
                        foldersCreated++
                    }
                    folderStack.push(folderId)
                    pendingFolderName = null
                } else {
                    folderStack.push(folderStack.peek())
                }
            }

            val aMatch = aRegex.find(line)
            if (aMatch != null) {
                val url = unescapeHtml(aMatch.groupValues[1].trim())
                val title = unescapeHtml(aMatch.groupValues[2].trim()).ifBlank { url }
                if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                    db.addBookmark(title = title, url = url, folderId = folderStack.peek())
                    bookmarksImported++
                }
            }

            if (dlCloseRegex.containsMatchIn(line) && folderStack.size > 1) {
                folderStack.pop()
            }
        }

        return ImportResult(foldersCreated, bookmarksImported)
    }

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
}
