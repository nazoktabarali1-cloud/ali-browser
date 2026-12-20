package com.ali.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.MediaSession
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Tab",
    val url: String = "",
    val isIncognito: Boolean = false,
    val isPinned: Boolean = false,
    val isMuted: Boolean = false,
    val isSleeping: Boolean = false,
    val desktopMode: Boolean = false,
    val groupId: Long? = null,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecure: Boolean = false,
    val securityHost: String = "",
    val securityIssuer: String = "",
    val thumbnailPath: String? = null,
    val session: GeckoSession? = null,
    val mediaSession: MediaSession? = null
)

class TabManager(
    private val context: Context,
    private val db: BrowserDb
) {
    val tabs = mutableStateListOf<BrowserTab>()
    val tabGroups = mutableStateListOf<TabGroupRecord>()
    val thumbnails = mutableStateMapOf<String, Bitmap>()
    val recentClosedTabs = mutableStateListOf<BrowserTab>()

    private val lastActiveAt = mutableMapOf<String, Long>()

    val activeTabId = mutableStateOf<String?>(null)
    val secondaryTabId = mutableStateOf<String?>(null)
    val splitScreenEnabled = mutableStateOf(false)

    private val thumbDir: File by lazy {
        File(context.filesDir, "tab_thumbs").apply { if (!exists()) mkdirs() }
    }

    val activeTab: BrowserTab?
        get() = tabs.firstOrNull { it.id == activeTabId.value } ?: tabs.firstOrNull()

    val secondaryTab: BrowserTab?
        get() = tabs.firstOrNull { it.id == secondaryTabId.value }

    fun loadSavedSession() {
        tabGroups.clear()
        tabGroups.addAll(db.getTabGroups())

        val now = System.currentTimeMillis()
        val saved = db.getSavedTabs()
        tabs.clear()
        lastActiveAt.clear()
        if (saved.isNotEmpty()) {
            saved.forEach { rec ->
                val tab = BrowserTab(
                    id = rec.id,
                    title = rec.title,
                    url = rec.url,
                    isIncognito = false,
                    isPinned = rec.isPinned,
                    isMuted = rec.isMuted,
                    isSleeping = rec.isSleeping,
                    desktopMode = rec.desktopMode,
                    groupId = rec.groupId,
                    thumbnailPath = rec.thumbnailPath
                )
                tabs.add(tab)
                lastActiveAt[tab.id] = now
                rec.thumbnailPath?.let { path ->
                    val f = File(path)
                    if (f.exists()) {
                        BitmapFactory.decodeFile(path)?.let { bmp ->
                            thumbnails[tab.id] = bmp
                        }
                    }
                }
            }
            activeTabId.value = tabs.firstOrNull()?.id
        } else {
            createTab(url = "", isIncognito = false, makeActive = true)
        }
    }

    fun persistSession() {
        val records = tabs.mapIndexed { index, t ->
            SavedTabRecord(
                id = t.id,
                title = t.title,
                url = t.url,
                isIncognito = t.isIncognito,
                isPinned = t.isPinned,
                isMuted = t.isMuted,
                isSleeping = t.isSleeping,
                desktopMode = t.desktopMode,
                groupId = t.groupId,
                sortOrder = index,
                thumbnailPath = t.thumbnailPath
            )
        }
        db.replaceSavedTabs(records)
    }

    fun createTab(
        url: String = "",
        title: String = "New Tab",
        isIncognito: Boolean = false,
        desktopMode: Boolean = false,
        groupId: Long? = null,
        makeActive: Boolean = true
    ): BrowserTab {
        val tab = BrowserTab(
            id = UUID.randomUUID().toString(),
            title = title,
            url = url,
            isIncognito = isIncognito,
            desktopMode = desktopMode,
            groupId = groupId
        )
        tabs.add(tab)
        lastActiveAt[tab.id] = System.currentTimeMillis()
        if (makeActive) activeTabId.value = tab.id
        persistSession()
        return tab
    }

    fun selectTab(tabId: String) {
        val idx = tabs.indexOfFirst { it.id == tabId }
        if (idx >= 0) {
            if (tabs[idx].isSleeping) {
                tabs[idx] = tabs[idx].copy(isSleeping = false)
            }
            lastActiveAt[tabId] = System.currentTimeMillis()
            activeTabId.value = tabId
            persistSession()
        }
    }

    fun autoSleepInactiveTabs(minutes: Int): Int {
        if (minutes <= 0) return 0
        val thresholdMs = minutes * 60_000L
        val now = System.currentTimeMillis()
        val activeId = activeTabId.value
        val secId = if (splitScreenEnabled.value) secondaryTabId.value else null
        var count = 0
        tabs.forEach { tab ->
            if (!tab.isSleeping && !tab.isPinned && tab.id != activeId && tab.id != secId && tab.session != null) {
                val last = lastActiveAt[tab.id] ?: now
                if (now - last >= thresholdMs) {
                    tab.session.close()
                    updateTab(tab.id) { it.copy(isSleeping = true, session = null, mediaSession = null) }
                    count++
                }
            }
        }
        if (count > 0) persistSession()
        return count
    }

    fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        val idx = tabs.indexOfFirst { it.id == tabId }
        if (idx >= 0) {
            tabs[idx] = transform(tabs[idx])
        }
    }

    fun saveThumbnail(tabId: String, bitmap: Bitmap) {
        thumbnails[tabId] = bitmap
        val outFile = File(thumbDir, "$tabId.jpg")
        try {
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 78, fos)
            }
            updateTab(tabId) { it.copy(thumbnailPath = outFile.absolutePath) }
            persistSession()
        } catch (_: Exception) {
        }
    }

    fun closeTab(tabId: String) {
        val idx = tabs.indexOfFirst { it.id == tabId }
        if (idx < 0) return
        val removed = tabs.removeAt(idx)
        lastActiveAt.remove(tabId)
        removed.session?.close()
        if (!removed.isIncognito && removed.url.isNotBlank()) {
            recentClosedTabs.add(0, removed.copy(session = null, mediaSession = null))
            if (recentClosedTabs.size > 15) recentClosedTabs.removeAt(recentClosedTabs.lastIndex)
        }
        if (secondaryTabId.value == tabId) {
            secondaryTabId.value = null
            splitScreenEnabled.value = false
        }
        if (tabs.isEmpty()) {
            createTab(url = "", isIncognito = false, makeActive = true)
        } else if (activeTabId.value == tabId) {
            val nextIdx = (idx - 1).coerceAtLeast(0)
            activeTabId.value = tabs[nextIdx].id
        }
        persistSession()
    }

    fun restoreLastClosedTab(): Boolean {
        if (recentClosedTabs.isEmpty()) return false
        val last = recentClosedTabs.removeAt(0)
        val restored = last.copy(id = UUID.randomUUID().toString(), session = null, mediaSession = null, isSleeping = false)
        tabs.add(restored)
        lastActiveAt[restored.id] = System.currentTimeMillis()
        activeTabId.value = restored.id
        persistSession()
        return true
    }

    fun restoreClosedTabById(tabId: String) {
        val idx = recentClosedTabs.indexOfFirst { it.id == tabId }
        if (idx < 0) return
        val item = recentClosedTabs.removeAt(idx)
        val restored = item.copy(id = UUID.randomUUID().toString(), session = null, mediaSession = null, isSleeping = false)
        tabs.add(restored)
        lastActiveAt[restored.id] = System.currentTimeMillis()
        activeTabId.value = restored.id
        persistSession()
    }

    fun canRestoreClosedTab(): Boolean = recentClosedTabs.isNotEmpty()

    fun duplicateTab(tabId: String) {
        val src = tabs.firstOrNull { it.id == tabId } ?: return
        createTab(
            url = src.url,
            title = src.title,
            isIncognito = src.isIncognito,
            desktopMode = src.desktopMode,
            groupId = src.groupId,
            makeActive = true
        )
    }

    fun togglePin(tabId: String) {
        updateTab(tabId) { it.copy(isPinned = !it.isPinned) }
        val sorted = tabs.sortedByDescending { it.isPinned }
        tabs.clear()
        tabs.addAll(sorted)
        persistSession()
    }

    fun toggleMute(tabId: String) {
        updateTab(tabId) { tab ->
            val next = !tab.isMuted
            tab.mediaSession?.muteAudio(next)
            tab.copy(isMuted = next)
        }
        persistSession()
    }

    fun toggleSleep(tabId: String) {
        updateTab(tabId) { tab ->
            val next = !tab.isSleeping
            if (next && tab.id != activeTabId.value) {
                tab.session?.close()
                tab.copy(isSleeping = true, session = null, mediaSession = null)
            } else {
                lastActiveAt[tab.id] = System.currentTimeMillis()
                tab.copy(isSleeping = false)
            }
        }
        persistSession()
    }

    fun toggleDesktopMode(tabId: String) {
        updateTab(tabId) { tab ->
            val next = !tab.desktopMode
            tab.session?.settings?.userAgentMode = if (next) {
                org.mozilla.geckoview.GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                org.mozilla.geckoview.GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            }
            tab.session?.reload()
            tab.copy(desktopMode = next)
        }
        persistSession()
    }

    fun assignTabToGroup(tabId: String, groupId: Long?) {
        updateTab(tabId) { it.copy(groupId = groupId) }
        persistSession()
    }

    fun createGroup(name: String, colorHex: String): TabGroupRecord {
        val id = db.createTabGroup(name, colorHex)
        val group = TabGroupRecord(id = id, name = name.trim(), colorHex = colorHex)
        tabGroups.add(group)
        return group
    }

    fun updateGroup(id: Long, name: String, colorHex: String) {
        db.updateTabGroup(id, name, colorHex)
        val idx = tabGroups.indexOfFirst { it.id == id }
        if (idx >= 0) tabGroups[idx] = tabGroups[idx].copy(name = name.trim(), colorHex = colorHex)
    }

    fun deleteGroup(id: Long) {
        db.deleteTabGroup(id)
        tabGroups.removeAll { it.id == id }
        for (i in tabs.indices) {
            if (tabs[i].groupId == id) tabs[i] = tabs[i].copy(groupId = null)
        }
        persistSession()
    }

    fun toggleSplitScreen(targetTabId: String? = null) {
        if (splitScreenEnabled.value && targetTabId == null) {
            splitScreenEnabled.value = false
            secondaryTabId.value = null
            return
        }
        val second = targetTabId ?: tabs.firstOrNull { it.id != activeTabId.value }?.id
            ?: createTab(url = "", isIncognito = false, makeActive = false).id
        secondaryTabId.value = second
        splitScreenEnabled.value = true
    }

    fun closeAllIncognito() {
        val toRemove = tabs.filter { it.isIncognito }.map { it.id }
        toRemove.forEach { closeTab(it) }
    }
}
