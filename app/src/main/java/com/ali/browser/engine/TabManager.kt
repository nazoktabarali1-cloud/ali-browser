package com.ali.browser.engine

import android.content.Context
import com.ali.browser.data.BrowserDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.WebResponse
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class TabGroup(
    val id: String = UUID.randomUUID().toString().substring(0, 8),
    val name: String,
    val colorHex: Long = 0xFF3B82F6L
)

data class BrowserTab(
    val id: String = UUID.randomUUID().toString().substring(0, 8),
    val url: String = NEW_TAB_URL,
    val title: String = "",
    val isPrivate: Boolean = false,
    val isPinned: Boolean = false,
    val isMuted: Boolean = false,
    val isSleeping: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecure: Boolean = false,
    val desktopMode: Boolean = false,
    val groupId: String? = null,
    val lastActiveAt: Long = System.currentTimeMillis()
) {
    val isNewTab: Boolean
        get() = url.isBlank() || url == NEW_TAB_URL

    companion object {
        const val NEW_TAB_URL = "about:newtab"
    }
}

data class ClosedTabSnapshot(
    val url: String,
    val title: String,
    val isPinned: Boolean,
    val groupId: String?,
    val closedAt: Long = System.currentTimeMillis()
)

data class TabManagerState(
    val tabs: List<BrowserTab> = emptyList(),
    val groups: List<TabGroup> = emptyList(),
    val activeTabId: String? = null,
    val splitTabId: String? = null,
    val closedTabs: List<ClosedTabSnapshot> = emptyList(),
    val isFullScreen: Boolean = false
) {
    val activeTab: BrowserTab?
        get() = tabs.firstOrNull { it.id == activeTabId }

    val splitTab: BrowserTab?
        get() = splitTabId?.let { id -> tabs.firstOrNull { it.id == id } }

    val isSplitScreen: Boolean
        get() = splitTabId != null && splitTabId != activeTabId && splitTab != null
}

class TabManager(
    context: Context,
    private val db: BrowserDb = BrowserDb.getInstance(context),
    private val onDownloadRequested: ((url: String, fileName: String, mimeType: String) -> Unit)? = null
) {
    private val appCtx = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val sessions = ConcurrentHashMap<String, GeckoSession>()
    private val mediaSessions = ConcurrentHashMap<String, MediaSession>()

    private val _state = MutableStateFlow(TabManagerState())
    val state: StateFlow<TabManagerState> = _state.asStateFlow()

    init {
        restoreSavedTabs()
        if (_state.value.tabs.isEmpty()) {
            createTab(url = BrowserTab.NEW_TAB_URL, select = true)
        }
    }

    // =========================================================================
    // دسترسی به GeckoSession هر تب (بیدار کردن خودکار در صورت خواب بودن)
    // =========================================================================

    fun getOrCreateSession(tabId: String): GeckoSession? {
        val tab = _state.value.tabs.firstOrNull { it.id == tabId } ?: return null
        val existing = sessions[tabId]
        if (existing != null && existing.isOpen) {
            return existing
        }

        val session = GeckoEngine.createSession(
            context = appCtx,
            isPrivate = tab.isPrivate,
            desktopMode = tab.desktopMode
        )
        attachDelegates(tabId, session)
        sessions[tabId] = session

        if (tab.isSleeping) {
            updateTab(tabId) { it.copy(isSleeping = false) }
        }
        if (!tab.isNewTab) {
            session.loadUri(tab.url)
        }
        return session
    }

    // =========================================================================
    // عملیات اصلی تب‌ها: ساخت، انتخاب، بستن، تکثیر، سنجاق، بی‌صدا، خواباندن
    // =========================================================================

    fun createTab(
        url: String = BrowserTab.NEW_TAB_URL,
        isPrivate: Boolean = false,
        select: Boolean = true,
        groupId: String? = null,
        desktopMode: Boolean = GeckoEngine.currentConfig().desktopModeByDefault
    ): BrowserTab {
        val cleanUrl = url.trim().ifBlank { BrowserTab.NEW_TAB_URL }
        val newTab = BrowserTab(
            url = cleanUrl,
            isPrivate = isPrivate,
            desktopMode = desktopMode,
            groupId = groupId
        )

        _state.update { current ->
            val updatedTabs = current.tabs + newTab
            current.copy(
                tabs = updatedTabs,
                activeTabId = if (select) newTab.id else (current.activeTabId ?: newTab.id)
            )
        }

        if (select || !newTab.isNewTab) {
            getOrCreateSession(newTab.id)
        }
        if (select) {
            updateSessionActiveStates()
        }
        persistTabsAsync()
        return newTab
    }

    fun selectTab(tabId: String) {
        val target = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        _state.update { current ->
            val nextSplit = if (current.splitTabId == tabId) current.activeTabId else current.splitTabId
            current.copy(
                activeTabId = tabId,
                splitTabId = if (nextSplit == tabId) null else nextSplit,
                tabs = current.tabs.map {
                    if (it.id == tabId) it.copy(lastActiveAt = System.currentTimeMillis()) else it
                }
            )
        }
        if (!target.isNewTab || target.isSleeping) {
            getOrCreateSession(tabId)
        }
        updateSessionActiveStates()
        persistTabsAsync()
    }

    fun closeTab(tabId: String) {
        val current = _state.value
        val target = current.tabs.firstOrNull { it.id == tabId } ?: return

        closeSessionOnly(tabId)

        val remaining = current.tabs.filterNot { it.id == tabId }
        val nextClosed = if (!target.isPrivate && !target.isNewTab) {
            (listOf(
                ClosedTabSnapshot(
                    url = target.url,
                    title = target.title,
                    isPinned = target.isPinned,
                    groupId = target.groupId
                )
            ) + current.closedTabs).take(MAX_CLOSED_HISTORY)
        } else {
            current.closedTabs
        }

        val nextActiveId = when {
            remaining.isEmpty() -> null
            current.activeTabId == tabId -> {
                val oldIdx = current.tabs.indexOfFirst { it.id == tabId }.coerceAtLeast(0)
                remaining.getOrNull(oldIdx.coerceAtMost(remaining.lastIndex))?.id
            }
            else -> current.activeTabId
        }
        val nextSplitId = if (current.splitTabId == tabId || current.splitTabId == nextActiveId) {
            null
        } else {
            current.splitTabId
        }

        _state.value = current.copy(
            tabs = remaining,
            activeTabId = nextActiveId,
            splitTabId = nextSplitId,
            closedTabs = nextClosed
        )

        if (remaining.isEmpty()) {
            createTab(url = BrowserTab.NEW_TAB_URL, select = true)
        } else {
            updateSessionActiveStates()
            persistTabsAsync()
        }
    }

    fun restoreLastClosedTab(): BrowserTab? {
        val current = _state.value
        val snapshot = current.closedTabs.firstOrNull() ?: return null
        _state.update { it.copy(closedTabs = it.closedTabs.drop(1)) }
        val validGroup = snapshot.groupId?.takeIf { gid -> current.groups.any { it.id == gid } }
        val restored = createTab(
            url = snapshot.url,
            isPrivate = false,
            select = true,
            groupId = validGroup
        )
        if (snapshot.isPinned) {
            togglePinTab(restored.id)
        }
        return restored
    }

    fun duplicateTab(tabId: String): BrowserTab? {
        val source = _state.value.tabs.firstOrNull { it.id == tabId } ?: return null
        return createTab(
            url = source.url,
            isPrivate = source.isPrivate,
            select = true,
            groupId = source.groupId,
            desktopMode = source.desktopMode
        )
    }

    fun togglePinTab(tabId: String) {
        _state.update { current ->
            val updated = current.tabs.map { tab ->
                if (tab.id == tabId) tab.copy(isPinned = !tab.isPinned) else tab
            }.sortedByDescending { it.isPinned }
            current.copy(tabs = updated)
        }
        persistTabsAsync()
    }

    fun toggleMuteTab(tabId: String) {
        val target = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        val nextMuted = !target.isMuted
        updateTab(tabId) { it.copy(isMuted = nextMuted) }
        runCatching { mediaSessions[tabId]?.muteAudio(nextMuted) }
    }

    fun toggleDesktopMode(tabId: String) {
        val target = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        val nextDesktop = !target.desktopMode
        updateTab(tabId) { it.copy(desktopMode = nextDesktop) }

        val session = sessions[tabId] ?: return
        session.settings.userAgentMode = if (nextDesktop) {
            GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        }
        session.settings.viewportMode = if (nextDesktop) {
            GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        }
        if (!target.isNewTab) {
            session.reload()
        }
    }

    fun moveTab(fromIndex: Int, toIndex: Int) {
        _state.update { current ->
            val list = current.tabs.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices) return@update current
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            current.copy(tabs = list)
        }
        persistTabsAsync()
    }

    /**
     * خواباندن تب‌های غیرفعال برای آزادسازی واقعی RAM (بستن GeckoSession تب‌های پس‌زمینه).
     * تب فعال، تب Split Screen و تب‌های سنجاق‌شده خوابانده نمی‌شوند.
     */
    fun sleepInactiveTabs(idleThresholdMs: Long = 0L): Int {
        val now = System.currentTimeMillis()
        val current = _state.value
        var sleptCount = 0

        current.tabs.forEach { tab ->
            val isVisible = tab.id == current.activeTabId || tab.id == current.splitTabId
            val isIdle = (now - tab.lastActiveAt) >= idleThresholdMs
            if (!isVisible && !tab.isPinned && !tab.isSleeping && isIdle && sessions.containsKey(tab.id)) {
                closeSessionOnly(tab.id)
                updateTab(tab.id) { it.copy(isSleeping = true, isLoading = false, progress = 0) }
                sleptCount++
            }
        }
        return sleptCount
    }

    fun closeAllPrivateTabs() {
        val privateIds = _state.value.tabs.filter { it.isPrivate }.map { it.id }
        privateIds.forEach { closeTab(it) }
    }

    // =========================================================================
    // حالت Split Screen (مشاهده هم‌زمان دو تب)
    // =========================================================================

    fun openInSplitScreen(tabId: String) {
        val current = _state.value
        if (current.activeTabId == tabId) return
        if (current.tabs.none { it.id == tabId }) return

        _state.update { it.copy(splitTabId = tabId) }
        getOrCreateSession(tabId)
        updateSessionActiveStates()
    }

    fun closeSplitScreen() {
        _state.update { it.copy(splitTabId = null) }
        updateSessionActiveStates()
    }

    // =========================================================================
    // گروه‌بندی تب‌ها (نام و رنگ اختصاصی)
    // =========================================================================

    fun createGroup(name: String, colorHex: Long = 0xFF3B82F6L): TabGroup {
        val group = TabGroup(
            name = name.trim().ifBlank { "Group" },
            colorHex = colorHex
        )
        _state.update { it.copy(groups = it.groups + group) }
        persistTabsAsync()
        return group
    }

    fun assignTabToGroup(tabId: String, groupId: String?) {
        updateTab(tabId) { it.copy(groupId = groupId) }
        persistTabsAsync()
    }

    fun deleteGroup(groupId: String) {
        _state.update { current ->
            current.copy(
                groups = current.groups.filterNot { it.id == groupId },
                tabs = current.tabs.map { tab ->
                    if (tab.groupId == groupId) tab.copy(groupId = null) else tab
                }
            )
        }
        persistTabsAsync()
    }

    // =========================================================================
    // ناوبری داخل تب فعال یا مشخص‌شده
    // =========================================================================

    fun loadUrl(tabId: String, url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        updateTab(tabId) { it.copy(url = clean, isLoading = true, progress = 5) }
        val session = getOrCreateSession(tabId)
        session?.loadUri(clean)
        persistTabsAsync()
    }

    fun goBack(tabId: String? = _state.value.activeTabId): Boolean {
        val id = tabId ?: return false
        val tab = _state.value.tabs.firstOrNull { it.id == id } ?: return false
        if (!tab.canGoBack) return false
        sessions[id]?.goBack()
        return true
    }

    fun goForward(tabId: String? = _state.value.activeTabId): Boolean {
        val id = tabId ?: return false
        val tab = _state.value.tabs.firstOrNull { it.id == id } ?: return false
        if (!tab.canGoForward) return false
        sessions[id]?.goForward()
        return true
    }

    fun reload(tabId: String? = _state.value.activeTabId) {
        val id = tabId ?: return
        val tab = _state.value.tabs.firstOrNull { it.id == id } ?: return
        if (tab.isNewTab) return
        val session = getOrCreateSession(id)
        session?.reload()
    }

    fun stopLoading(tabId: String? = _state.value.activeTabId) {
        val id = tabId ?: return
        sessions[id]?.stop()
        updateTab(id) { it.copy(isLoading = false) }
    }

    fun searchOpenTabs(query: String): List<BrowserTab> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return _state.value.tabs
        return _state.value.tabs.filter { tab ->
            tab.title.lowercase().contains(q) || tab.url.lowercase().contains(q)
        }
    }

    fun releaseAll() {
        persistTabsSync()
        sessions.keys.toList().forEach { closeSessionOnly(it) }
        scope.cancel()
    }

    // =========================================================================
    // اتصال Delegateهای GeckoSession
    // =========================================================================

    private fun attachDelegates(tabId: String, session: GeckoSession) {
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                val safeTitle = title?.trim().orEmpty()
                updateTab(tabId) { it.copy(title = safeTitle) }
                val tab = _state.value.tabs.firstOrNull { it.id == tabId }
                if (tab != null && !tab.isPrivate && !tab.isNewTab && safeTitle.isNotEmpty()) {
                    scope.launch { db.recordVisit(tab.url, safeTitle) }
                }
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                _state.update { it.copy(isFullScreen = fullScreen) }
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val uri = response.uri
                val mime = response.headers["Content-Type"] ?: "application/octet-stream"
                val disposition = response.headers["Content-Disposition"].orEmpty()
                val fileName = extractFileName(uri, disposition)
                onDownloadRequested?.invoke(uri, fileName, mime)
            }
        }

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                val safeUrl = url?.trim().orEmpty()
                if (safeUrl.isEmpty() || safeUrl == "about:blank") return
                updateTab(tabId) { it.copy(url = safeUrl) }
                val tab = _state.value.tabs.firstOrNull { it.id == tabId }
                if (tab != null && !tab.isPrivate) {
                    scope.launch { db.recordVisit(safeUrl, tab.title.ifBlank { safeUrl }) }
                }
                persistTabsAsync()
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                updateTab(tabId) { it.copy(canGoBack = canGoBack) }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                updateTab(tabId) { it.copy(canGoForward = canGoForward) }
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                val parent = _state.value.tabs.firstOrNull { it.id == tabId }
                val childTab = createTab(
                    url = uri.ifBlank { BrowserTab.NEW_TAB_URL },
                    isPrivate = parent?.isPrivate ?: false,
                    select = true,
                    groupId = parent?.groupId
                )
                val childSession = getOrCreateSession(childTab.id)
                return GeckoResult.fromValue(childSession)
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                if (url.isNotBlank() && url != "about:blank") {
                    updateTab(tabId) { it.copy(url = url, isLoading = true, progress = 10) }
                }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                updateTab(tabId) { it.copy(isLoading = false, progress = if (success) 100 else 0) }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                updateTab(tabId) {
                    it.copy(
                        progress = progress.coerceIn(0, 100),
                        isLoading = progress in 1..99
                    )
                }
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
            ) {
                updateTab(tabId) { it.copy(isSecure = securityInfo.isSecure) }
            }
        }

        session.mediaSessionDelegate = object : MediaSession.Delegate {
            override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
                mediaSessions[tabId] = mediaSession
                val isMuted = _state.value.tabs.firstOrNull { it.id == tabId }?.isMuted ?: false
                if (isMuted) {
                    runCatching { mediaSession.muteAudio(true) }
                }
            }

            override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                mediaSessions.remove(tabId)
            }
        }
    }

    // =========================================================================
    // توابع داخلی ذخیره/بازیابی و مدیریت وضعیت نشست‌ها
    // =========================================================================

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _state.update { current ->
            current.copy(
                tabs = current.tabs.map { tab ->
                    if (tab.id == tabId) transform(tab) else tab
                }
            )
        }
    }

    private fun closeSessionOnly(tabId: String) {
        mediaSessions.remove(tabId)
        val session = sessions.remove(tabId) ?: return
        runCatching {
            if (session.isOpen) session.close()
        }
    }

    private fun updateSessionActiveStates() {
        val current = _state.value
        sessions.forEach { (id, session) ->
            val visible = id == current.activeTabId || id == current.splitTabId
            runCatching {
                session.setActive(visible)
                session.setFocused(id == current.activeTabId)
            }
        }
    }

    private fun persistTabsAsync() {
        scope.launch(Dispatchers.IO) {
            persistTabsSync()
        }
    }

    private fun persistTabsSync() {
        val current = _state.value
        val root = JSONObject()

        val groupsArr = JSONArray()
        current.groups.forEach { g ->
            groupsArr.put(
                JSONObject().apply {
                    put("id", g.id)
                    put("name", g.name)
                    put("color", g.colorHex)
                }
            )
        }
        root.put("groups", groupsArr)

        val tabsArr = JSONArray()
        current.tabs.filterNot { it.isPrivate }.forEach { t ->
            tabsArr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("url", t.url)
                    put("title", t.title)
                    put("pinned", t.isPinned)
                    put("desktop", t.desktopMode)
                    put("group_id", t.groupId ?: "")
                }
            )
        }
        root.put("tabs", tabsArr)
        root.put("active_id", current.activeTabId.orEmpty())

        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAVED_STATE, root.toString())
            .apply()
    }

    private fun restoreSavedTabs() {
        val raw = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SAVED_STATE, null)
            ?: return

        runCatching {
            val root = JSONObject(raw)
            val groups = buildList {
                val arr = root.optJSONArray("groups") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        TabGroup(
                            id = obj.optString("id"),
                            name = obj.optString("name", "Group"),
                            colorHex = obj.optLong("color", 0xFF3B82F6L)
                        )
                    )
                }
            }
            val tabs = buildList {
                val arr = root.optJSONArray("tabs") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { UUID.randomUUID().toString().substring(0, 8) }
                    add(
                        BrowserTab(
                            id = id,
                            url = obj.optString("url", BrowserTab.NEW_TAB_URL),
                            title = obj.optString("title", ""),
                            isPinned = obj.optBoolean("pinned", false),
                            desktopMode = obj.optBoolean("desktop", false),
                            groupId = obj.optString("group_id").takeIf { it.isNotBlank() },
                            // تب‌های بازیابی‌شده ابتدا در حالت خواب هستند تا رم مصرف نشود
                            isSleeping = true
                        )
                    )
                }
            }
            val savedActive = root.optString("active_id")
            val activeId = tabs.firstOrNull { it.id == savedActive }?.id ?: tabs.firstOrNull()?.id

            _state.value = TabManagerState(
                tabs = tabs,
                groups = groups,
                activeTabId = activeId
            )
        }
    }

    private fun extractFileName(url: String, contentDisposition: String): String {
        val cdMatch = Regex("""filename\*?=([^;]+)""", RegexOption.IGNORE_CASE)
            .find(contentDisposition)?.groupValues?.getOrNull(1)
            ?.trim()?.removePrefix("UTF-8''")?.trim('"', '\'')
        if (!cdMatch.isNullOrBlank()) return cdMatch

        val pathPart = url.substringBefore("?").substringAfterLast("/").trim()
        return if (pathPart.contains(".") && pathPart.length in 3..120) {
            pathPart
        } else {
            "download_${System.currentTimeMillis()}.bin"
        }
    }

    companion object {
        private const val PREFS_NAME = "ali_browser_tabs_state"
        private const val KEY_SAVED_STATE = "saved_tabs_json"
        private const val MAX_CLOSED_HISTORY = 25
    }
}
