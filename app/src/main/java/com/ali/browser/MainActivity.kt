package com.ali.browser

import android.app.PictureInPictureParams
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

private enum class ActiveOverlay {
    NONE, TOOLS_HUB, TABS, BOOKMARKS, HISTORY, DOWNLOADS, SETTINGS, READER,
    PRIVACY, PASSWORDS, EXTENSIONS, AI, SYNC, CLOUD_SYNC,
    OFFLINE_PAGES, READING_LIST, WEB_CLIPS, DEVTOOLS_MINI, SITE_DATA,
    USERSCRIPTS, RSS_READER, LINK_SANITIZER, WORKSPACES, COLLECTIONS,
    UA_SWITCHER, BROWSING_STATS, FOCUS_TIMER, PASSWORD_GEN, FULL_BACKUP,
    DEV_TOOLBOX, SCRATCHPAD, CLIPBOARD_HISTORY, NETWORK_DIAG, COOKIE_INSPECTOR,
    UNIT_CONVERTER, REGEX_TESTER, TURBO_DOWNLOADER, ADBLOCK_FILTERS,
    HTTP_LAB, MEDIA_EXTRACTOR, SECURITY_AUDIT, WEBSOCKET_LAB, DNS_LOOKUP,
    PAGE_ARCHIVE, DOM_VIEWER, PERF_BENCHMARK
}

class MainActivity : ComponentActivity() {

    private lateinit var db: BrowserDb
    private lateinit var tabManager: TabManager
    private lateinit var downloadEngine: DownloadEngine
    private lateinit var permStore: SitePermissionsStore
    private lateinit var passwordVault: PasswordVault
    private lateinit var ttsReader: TtsReader

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = BrowserDb(this)
        tabManager = TabManager(this, db)
        downloadEngine = DownloadEngine(this, db)
        permStore = SitePermissionsStore(this)
        passwordVault = PasswordVault(this)
        ttsReader = TtsReader(this)

        val runtime = GeckoEngine.getRuntime(this)
        runtime.autocompleteStorageDelegate = BrowserAutofillDelegate(passwordVault)

        GeckoEngine.updateContentBlocking(
            this,
            permStore.isAdTrackerBlockEnabled(),
            permStore.isBlockThirdPartyCookiesEnabled()
        )
        tabManager.loadSavedSession()

        val incomingUrl = intent?.dataString
        if (!incomingUrl.isNullOrBlank()) {
            tabManager.createTab(url = incomingUrl, makeActive = true)
        }

        setContent {
            AliBrowserApp(
                db = db,
                tabManager = tabManager,
                downloadEngine = downloadEngine,
                permStore = permStore,
                passwordVault = passwordVault,
                ttsReader = ttsReader,
                onEnterPip = { enterBrowserPip() },
                onFullScreenChanged = { isFs -> applyFullScreenMode(isFs) }
            )
        }
    }

    private fun applyFullScreenMode(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun enterBrowserPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            } catch (e: Exception) {
                Toast.makeText(this, "PiP unavailable: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "PiP requires Android 8.0+", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onPause() {
        super.onPause()
        tabManager.persistSession()
    }

    override fun onStop() {
        super.onStop()
        tabManager.persistSession()
    }

    override fun onDestroy() {
        DownloadForegroundService.stop(this)
        ttsReader.release()
        downloadEngine.release()
        super.onDestroy()
    }
}

private suspend fun extractReadableText(url: String): String = withContext(Dispatchers.IO) {
    try {
        val client = OkHttpClient()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Android) AliBrowser/1.2.0")
            .build()
        client.newCall(req).execute().use { resp ->
            val html = resp.body?.string().orEmpty()
            val cleaned = html
                .replace(Regex("(?is)<script.*?>.*?</script>"), " ")
                .replace(Regex("(?is)<style.*?>.*?</style>"), " ")
                .replace(Regex("(?is)<noscript.*?>.*?</noscript>"), " ")
                .replace(Regex("(?i)</(p|div|h1|h2|h3|h4|li|br)>"), "\n\n")
                .replace(Regex("<[^>]+>"), " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
            cleaned.lines()
                .map { it.trim().replace(Regex("\\s+"), " ") }
                .filter { it.length > 25 }
                .distinct()
                .joinToString("\n\n")
        }
    } catch (_: Exception) {
        ""
    }
}

@Composable
private fun AliBrowserApp(
    db: BrowserDb,
    tabManager: TabManager,
    downloadEngine: DownloadEngine,
    permStore: SitePermissionsStore,
    passwordVault: PasswordVault,
    ttsReader: TtsReader,
    onEnterPip: () -> Unit,
    onFullScreenChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // v1.2.0 Stores
    val offlineStore = remember { OfflinePagesStore(context) }
    val pinManager = remember { PinLockManager(context) }
    val readingListStore = remember { ReadingListStore(context) }
    val webClipsStore = remember { WebClipsStore(context) }
    val userscriptsStore = remember { UserscriptsStore(context) }
    val rssFeedStore = remember { RssFeedStore(context) }
    val workspacesStore = remember { WorkspacesStore(context) }
    val collectionsStore = remember { CollectionsStore(context) }
    val uaStore = remember { UserAgentStore(context) }
    val clipboardHistoryStore = remember { ClipboardHistoryStore(context) }

    var prefs by remember { mutableStateOf(Phase1BrowserData.loadPrefs(context)) }
    var shortcuts by remember { mutableStateOf(Phase1BrowserData.loadShortcuts(context)) }
    var weather by remember { mutableStateOf(WeatherState()) }
    var activeOverlay by remember { mutableStateOf(ActiveOverlay.NONE) }
    var showMenu by remember { mutableStateOf(false) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var showOmnibox by remember { mutableStateOf(false) }
    var omniboxInput by remember { mutableStateOf("") }
    var webSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var bookmarkRefreshTick by remember { mutableStateOf(0) }
    var whitelistTick by remember { mutableStateOf(0) }
    var showAddShortcutDialog by remember { mutableStateOf(false) }
    var showFireConfirm by remember { mutableStateOf(false) }
    var showPinUnlockForPasswords by remember { mutableStateOf(false) }
    var showPinSetupDialog by remember { mutableStateOf(false) }

    var isFullScreen by remember { mutableStateOf(false) }
    var contextMenuPayload by remember { mutableStateOf<ContextMenuPayload?>(null) }

    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findCurrent by remember { mutableStateOf(0) }
    var findTotal by remember { mutableStateOf(0) }

    var readerLoading by remember { mutableStateOf(false) }
    var readerContent by remember { mutableStateOf("") }

    var activeGeckoView by remember { mutableStateOf<GeckoView?>(null) }

    val layoutDir = if (prefs.isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr
    val currentTab = tabManager.activeTab
    val quickBookmarks = remember(bookmarkRefreshTick) { db.getAllBookmarks().take(12) }
    val isCurrentBookmarked = remember(currentTab?.url, bookmarkRefreshTick) {
        val u = currentTab?.url.orEmpty()
        u.isNotBlank() && db.getBookmarkByUrl(u) != null
    }
    val isCurrentWhitelisted = remember(currentTab?.url, whitelistTick) {
        val u = currentTab?.url.orEmpty()
        u.isNotBlank() && permStore.isHostWhitelisted(u)
    }

    LaunchedEffect(Unit) {
        var wasRunning = false
        while (true) {
            val activeList = downloadEngine.items.filter { it.status == DownloadStatus.DOWNLOADING }
            if (activeList.isNotEmpty()) {
                val first = activeList.first()
                val pct = if (first.totalBytes > 0L) {
                    ((first.downloadedBytes * 100L) / first.totalBytes).toInt().coerceIn(0, 99)
                } else 0
                val title = if (activeList.size == 1) first.fileName
                else if (prefs.isPersian) "در حال دانلود ${activeList.size} فایل..."
                else "Downloading ${activeList.size} files..."
                val detail = "${formatBytes(first.downloadedBytes)} / ${if (first.totalBytes > 0) formatBytes(first.totalBytes) else "?"} • ${formatBytes(first.speedBytesPerSec)}/s"
                DownloadForegroundService.updateProgress(context, title, detail, pct)
                wasRunning = true
            } else if (wasRunning) {
                DownloadForegroundService.stop(context)
                wasRunning = false
            }
            delay(800L)
        }
    }

    fun updatePrefs(next: BrowserPrefs) {
        prefs = next
        Phase1BrowserData.savePrefs(context, next)
    }

    fun switchTabRelative(delta: Int) {
        if (tabManager.tabs.size <= 1) return
        val idx = tabManager.tabs.indexOfFirst { it.id == tabManager.activeTabId.value }
        if (idx < 0) return
        val nextIdx = (idx + delta + tabManager.tabs.size) % tabManager.tabs.size
        tabManager.selectTab(tabManager.tabs[nextIdx].id)
    }

    fun executeFireClean() {
        val allIds = tabManager.tabs.map { it.id }
        allIds.forEach { tabManager.closeTab(it) }
        tabManager.recentClosedTabs.clear()
        GeckoEngine.clearBrowserData(context, clearCache = true, clearCookies = true) {
            Toast.makeText(
                context,
                if (prefs.isPersian) "همه تب‌ها بسته و داده‌های موقت پاک شدند" else "All tabs closed & data cleared",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LaunchedEffect(prefs.autoSleepMinutes) {
        while (prefs.autoSleepMinutes > 0) {
            delay(60_000L)
            tabManager.autoSleepInactiveTabs(prefs.autoSleepMinutes)
        }
    }

    val downloadDirLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            updatePrefs(prefs.copy(downloadDirUri = uri.toString()))
            Toast.makeText(
                context,
                if (prefs.isPersian) "پوشه دانلود ذخیره شد" else "Download folder saved",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            try {
                val html = BookmarkHtmlCodec.exportToHtml(db)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(html.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(context, if (prefs.isPersian) "بوکمارک‌ها صادر شدند" else "Bookmarks exported", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val html = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val res = BookmarkHtmlCodec.importFromHtml(html, db)
                bookmarkRefreshTick++
                Toast.makeText(
                    context,
                    if (prefs.isPersian) "${res.bookmarksImported} بوکمارک وارد شد" else "Imported ${res.bookmarksImported} bookmarks",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Import failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(prefs.isPersian) {
        weather = Phase1BrowserData.fetchLiveWeather(prefs.isPersian)
    }

    LaunchedEffect(omniboxInput) {
        if (showOmnibox && omniboxInput.length >= 2 && !omniboxInput.startsWith("!")) {
            webSuggestions = Phase1BrowserData.fetchSearchSuggestions(omniboxInput)
        } else {
            webSuggestions = emptyList()
        }
    }

    fun navigateInTab(tabId: String, rawInput: String) {
        val bangTarget = CustomSearchEngines.resolveBangOrNull(rawInput)
        val target = when {
            bangTarget != null -> bangTarget
            rawInput.startsWith("view-source:", true) || rawInput.startsWith("file://", true) -> rawInput.trim()
            else -> Phase1BrowserData.buildTargetUrl(rawInput, prefs.searchEngineId)
        }
        if (target.isBlank()) return
        tabManager.updateTab(tabId) { it.copy(url = target, isSleeping = false) }
        val tab = tabManager.tabs.firstOrNull { it.id == tabId }
        val allowTp = permStore.isAdTrackerBlockEnabled() && !permStore.isHostWhitelisted(target)
        tab?.session?.settings?.useTrackingProtection = allowTp
        tab?.session?.loadUri(target)
        tabManager.persistSession()
    }

    fun runFind(query: String, backwards: Boolean) {
        val session = currentTab?.session ?: return
        if (query.isBlank()) {
            session.finder.clear()
            findCurrent = 0
            findTotal = 0
            return
        }
        val flags = if (backwards) GeckoSession.FINDER_FIND_BACKWARDS else 0
        session.finder.find(query, flags).accept(
            { res ->
                if (res != null) {
                    findCurrent = res.current
                    findTotal = res.total
                }
            },
            { _ -> }
        )
    }

    fun saveOrPrintPdf() {
        val session = currentTab?.session ?: return
        Toast.makeText(context, if (prefs.isPersian) "در حال تولید PDF..." else "Generating PDF...", Toast.LENGTH_SHORT).show()
        session.saveAsPdf().accept(
            { inputStream ->
                if (inputStream != null) {
                    try {
                        val outFile = File(context.cacheDir, "page_${System.currentTimeMillis()}.pdf")
                        FileOutputStream(outFile).use { fos -> inputStream.copyTo(fos) }
                        PdfPrintHelper.printPdfFile(context, outFile, currentTab.title.ifBlank { "Ali Browser Page" })
                    } catch (e: Exception) {
                        Toast.makeText(context, "PDF error: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            { err ->
                Toast.makeText(context, "PDF failed: ${err?.message}", Toast.LENGTH_SHORT).show()
            }
        )
    }

    BackHandler(
        enabled = isFullScreen || contextMenuPayload != null || activeOverlay != ActiveOverlay.NONE ||
            showOmnibox || showFindBar || (currentTab?.canGoBack == true)
    ) {
        when {
            isFullScreen -> {
                currentTab?.session?.exitFullScreen()
                isFullScreen = false
                onFullScreenChanged(false)
            }
            contextMenuPayload != null -> contextMenuPayload = null
            showOmnibox -> showOmnibox = false
            showFindBar -> {
                showFindBar = false
                currentTab?.session?.finder?.clear()
            }
            activeOverlay != ActiveOverlay.NONE -> activeOverlay = ActiveOverlay.NONE
            currentTab?.canGoBack == true -> currentTab.session?.goBack()
        }
    }

    val systemDark = isSystemInDarkTheme()
    val useDark = when {
        currentTab?.isIncognito == true -> true
        prefs.themeMode == 1 -> false
        prefs.themeMode == 2 -> true
        else -> systemDark
    }
    val accent = Phase1BrowserData.accentColors[prefs.accentIndex.coerceIn(0, Phase1BrowserData.accentColors.lastIndex)]
    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = accent.primary,
            onPrimary = Color(0xFF000000),
            primaryContainer = accent.primary.copy(alpha = 0.18f),
            onPrimaryContainer = accent.primary,
            secondary = accent.secondary,
            onSecondary = Color(0xFF000000),
            secondaryContainer = accent.primary.copy(alpha = 0.22f),
            onSecondaryContainer = accent.primary,
            background = Color(0xFF000000),
            onBackground = Color(0xFFF2F4F8),
            surface = Color(0xFF000000),
            onSurface = Color(0xFFF2F4F8),
            surfaceVariant = Color(0xFF0D1017),
            onSurfaceVariant = Color(0xFF9AA4B2),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF07090D),
            surfaceContainer = Color(0xFF0B0E14),
            surfaceContainerHigh = Color(0xFF111620),
            surfaceContainerHighest = Color(0xFF161D29),
            outline = accent.primary.copy(alpha = 0.38f),
            outlineVariant = Color(0xFF1B2230)
        )
    } else {
        lightColorScheme(
            primary = accent.primary,
            secondary = accent.secondary
        )
    }

    val browserToolbar: @Composable () -> Unit = {
        var totalDrag by remember { mutableStateOf(0f) }

        Surface(
            tonalElevation = 4.dp,
            color = if (currentTab?.isIncognito == true) Color(0xFF080A0F) else MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val p = currentTab?.progress ?: 0
                if (prefs.bottomAddressBar && p in 1..99) {
                    LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
                }

                if (showFindBar) {
                    FindInPageBar(
                        query = findQuery,
                        currentMatch = findCurrent,
                        totalMatches = findTotal,
                        isPersian = prefs.isPersian,
                        onQueryChange = { findQuery = it; runFind(it, backwards = false) },
                        onFindPrev = { runFind(findQuery, backwards = true) },
                        onFindNext = { runFind(findQuery, backwards = false) },
                        onClose = {
                            showFindBar = false
                            findQuery = ""
                            findCurrent = 0
                            findTotal = 0
                            currentTab?.session?.finder?.clear()
                        }
                    )
                }

                if (prefs.showQuickBookmarkBar && quickBookmarks.isNotEmpty() && !prefs.bottomAddressBar) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickBookmarks.forEach { bm ->
                            AssistChip(
                                onClick = { currentTab?.id?.let { navigateInTab(it, bm.url) } },
                                label = { Text(bm.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp) },
                                leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            currentTab?.id?.let { id ->
                                tabManager.updateTab(id) { it.copy(url = "", title = "New Tab", progress = 0) }
                                tabManager.persistSession()
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) { Icon(Icons.Default.Home, contentDescription = "Home") }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .padding(horizontal = 4.dp)
                            .pointerInput(tabManager.tabs.size, tabManager.activeTabId.value) {
                                detectHorizontalDragGestures(
                                    onDragStart = { totalDrag = 0f },
                                    onDragEnd = {
                                        if (totalDrag > 90f) switchTabRelative(-1)
                                        else if (totalDrag < -90f) switchTabRelative(1)
                                        totalDrag = 0f
                                    },
                                    onHorizontalDrag = { _, dragAmount ->
                                        totalDrag += dragAmount
                                    }
                                )
                            }
                            .clickable {
                                omniboxInput = currentTab?.url.orEmpty()
                                showOmnibox = true
                            },
                        shape = RoundedCornerShape(24.dp),
                        color = if (currentTab?.isIncognito == true) Color(0xFF151922) else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = when {
                                    currentTab?.url.isNullOrBlank() -> Icons.Default.Search
                                    currentTab?.isSecure == true -> Icons.Default.Lock
                                    else -> Icons.Default.Info
                                },
                                contentDescription = "Security",
                                tint = if (currentTab?.isSecure == true) Color(0xFF00E676) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp).clickable {
                                    if (!currentTab?.url.isNullOrBlank()) showSecurityDialog = true
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = currentTab?.url?.ifBlank {
                                        if (prefs.isPersian) "جستجو، آدرس یا !yt..." else "Search, URL or !yt..."
                                    } ?: "",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 13.sp,
                                    color = if (currentTab?.url.isNullOrBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (!currentTab?.url.isNullOrBlank()) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = "Reload",
                                    modifier = Modifier.size(18.dp).clickable { currentTab?.session?.reload() }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { showFireConfirm = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Default.LocalFireDepartment,
                            contentDescription = "Clear All",
                            tint = Color(0xFFFF6D00),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable {
                                currentTab?.let { t ->
                                    GeckoEngine.captureThumbnail(activeGeckoView) { bmp ->
                                        if (bmp != null) tabManager.saveThumbnail(t.id, bmp)
                                    }
                                }
                                activeOverlay = ActiveOverlay.TABS
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "${tabManager.tabs.size}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Box {
                        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "مرکز ابزارهای پیشرفته (۳۰+ ابزار)" else "Tools Hub (30+ Tools)", fontWeight = FontWeight.Bold) },
                                leadingIcon = { Icon(Icons.Default.Apps, null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = { showMenu = false; activeOverlay = ActiveOverlay.TOOLS_HUB }
                            )
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "همگام‌سازی ابری (Cloud Sync)" else "Cloud Sync") },
                                leadingIcon = { Icon(Icons.Default.CloudSync, null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = { showMenu = false; activeOverlay = ActiveOverlay.CLOUD_SYNC }
                            )
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "دستیار هوشمند AI و TTS" else "AI Assistant & TTS") },
                                leadingIcon = { Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = { showMenu = false; activeOverlay = ActiveOverlay.AI }
                            )
                            if (!currentTab?.url.isNullOrBlank()) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (isCurrentWhitelisted) {
                                                if (prefs.isPersian) "فعال‌سازی دوباره AdBlock این سایت" else "Enable AdBlock on this site"
                                            } else {
                                                if (prefs.isPersian) "توقف موقت AdBlock این سایت" else "Whitelist this site (Pause AdBlock)"
                                            }
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            if (isCurrentWhitelisted) Icons.Default.GppMaybe else Icons.Default.Shield,
                                            null,
                                            tint = if (isCurrentWhitelisted) Color(0xFFFFB300) else Color(0xFF00E676)
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        val next = !isCurrentWhitelisted
                                        permStore.setHostWhitelisted(currentTab?.url, next)
                                        whitelistTick++
                                        currentTab?.session?.settings?.useTrackingProtection =
                                            permStore.isAdTrackerBlockEnabled() && !next
                                        currentTab?.session?.reload()
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "تب جدید" else "New tab") },
                                leadingIcon = { Icon(Icons.Default.Add, null) },
                                onClick = { showMenu = false; tabManager.createTab(url = "", isIncognito = false, makeActive = true) }
                            )
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "تب ناشناس جدید" else "New incognito tab") },
                                leadingIcon = { Icon(Icons.Default.VisibilityOff, null) },
                                onClick = { showMenu = false; tabManager.createTab(url = "", isIncognito = true, makeActive = true) }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (isCurrentBookmarked) (if (prefs.isPersian) "حذف از بوکمارک" else "Remove bookmark")
                                        else (if (prefs.isPersian) "افزودن به بوکمارک" else "Add bookmark")
                                    )
                                },
                                leadingIcon = { Icon(if (isCurrentBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, null) },
                                onClick = {
                                    showMenu = false
                                    val t = currentTab
                                    if (t != null && t.url.isNotBlank()) {
                                        if (isCurrentBookmarked) db.deleteBookmarkByUrl(t.url)
                                        else db.addBookmark(t.title, t.url, null)
                                        bookmarkRefreshTick++
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "بوکمارک‌ها" else "Bookmarks") },
                                leadingIcon = { Icon(Icons.Default.Bookmarks, null) },
                                onClick = { showMenu = false; activeOverlay = ActiveOverlay.BOOKMARKS }
                            )
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "تاریخچه" else "History") },
                                leadingIcon = { Icon(Icons.Default.History, null) },
                                onClick = { showMenu = false; activeOverlay = ActiveOverlay.HISTORY }
                            )
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "دانلودها" else "Downloads") },
                                leadingIcon = { Icon(Icons.Default.Download, null) },
                                onClick = { showMenu = false; activeOverlay = ActiveOverlay.DOWNLOADS }
                            )
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "مدیریت رمزهای عبور" else "Passwords") },
                                leadingIcon = { Icon(Icons.Default.Key, null) },
                                onClick = {
                                    showMenu = false
                                    if (pinManager.isPinSet()) showPinUnlockForPasswords = true
                                    else activeOverlay = ActiveOverlay.PASSWORDS
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "افزونه‌ها (XPI / AMO)" else "Extensions") },
                                leadingIcon = { Icon(Icons.Default.Extension, null) },
                                onClick = { showMenu = false; activeOverlay = ActiveOverlay.EXTENSIONS }
                            )
                            if (!currentTab?.url.isNullOrBlank()) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (prefs.isPersian) "ذخیره‌ی صفحه آفلاین" else "Save Page Offline") },
                                    leadingIcon = { Icon(Icons.Default.OfflinePin, null) },
                                    onClick = {
                                        showMenu = false
                                        val u = currentTab?.url.orEmpty()
                                        val title = currentTab?.title.orEmpty()
                                        if (u.startsWith("http", true)) {
                                            scope.launch {
                                                val res = offlineStore.savePage(title, u)
                                                res.onSuccess {
                                                    Toast.makeText(context, if (prefs.isPersian) "صفحه آفلاین ذخیره شد" else "Saved offline", Toast.LENGTH_SHORT).show()
                                                }.onFailure { err ->
                                                    Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (prefs.isPersian) "جستجو در صفحه" else "Find in page") },
                                    leadingIcon = { Icon(Icons.Default.FindInPage, null) },
                                    onClick = { showMenu = false; showFindBar = true }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (prefs.isPersian) "حالت مطالعه" else "Reader Mode") },
                                    leadingIcon = { Icon(Icons.Default.MenuBook, null) },
                                    onClick = {
                                        showMenu = false
                                        val u = currentTab?.url.orEmpty()
                                        readerLoading = true
                                        activeOverlay = ActiveOverlay.READER
                                        scope.launch {
                                            readerContent = extractReadableText(u)
                                            readerLoading = false
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (prefs.isPersian) "چاپ / ذخیره PDF" else "Print / Save PDF") },
                                    leadingIcon = { Icon(Icons.Default.PictureAsPdf, null) },
                                    onClick = { showMenu = false; saveOrPrintPdf() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (prefs.isPersian) "کپی لینک تمیز (بدون ردیابی)" else "Copy Clean Link") },
                                    leadingIcon = { Icon(Icons.Default.CleaningServices, null) },
                                    onClick = {
                                        showMenu = false
                                        val clean = LinkSanitizer.clean(currentTab?.url.orEmpty())
                                        clipboardHistoryStore.add(clean)
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("url", clean))
                                        Toast.makeText(context, if (prefs.isPersian) "لینک تمیز کپی شد" else "Clean link copied", Toast.LENGTH_SHORT).show()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (prefs.isPersian) "تصویر در تصویر (PiP)" else "Picture-in-Picture") },
                                    leadingIcon = { Icon(Icons.Default.PictureInPictureAlt, null) },
                                    onClick = { showMenu = false; onEnterPip() }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (currentTab?.desktopMode == true) (if (prefs.isPersian) "حالت موبایل" else "Mobile site")
                                        else (if (prefs.isPersian) "حالت دسکتاپ" else "Desktop site")
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.DesktopWindows, null) },
                                onClick = { showMenu = false; currentTab?.id?.let { tabManager.toggleDesktopMode(it) } }
                            )
                            DropdownMenuItem(
                                text = { Text(if (prefs.isPersian) "تنظیمات" else "Settings") },
                                leadingIcon = { Icon(Icons.Default.Settings, null) },
                                onClick = { showMenu = false; activeOverlay = ActiveOverlay.SETTINGS }
                            )
                        }
                    }
                }

                if (prefs.showQuickBookmarkBar && quickBookmarks.isNotEmpty() && prefs.bottomAddressBar) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickBookmarks.forEach { bm ->
                            AssistChip(
                                onClick = { currentTab?.id?.let { navigateInTab(it, bm.url) } },
                                label = { Text(bm.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp) },
                                leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            )
                        }
                    }
                }

                if (!prefs.bottomAddressBar && p in 1..99) {
                    LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
                }
            }
        }
    }

    MaterialTheme(colorScheme = colorScheme) {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    if (!isFullScreen && !prefs.bottomAddressBar) {
                        browserToolbar()
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (tabManager.splitScreenEnabled.value && tabManager.secondaryTab != null && !isFullScreen) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    currentTab?.let { tab ->
                                        TabWebOrStartContent(
                                            tab = tab,
                                            db = db,
                                            tabManager = tabManager,
                                            downloadEngine = downloadEngine,
                                            permStore = permStore,
                                            uaStore = uaStore,
                                            prefs = prefs,
                                            shortcuts = shortcuts,
                                            weather = weather,
                                            onNavigate = { url -> navigateInTab(tab.id, url) },
                                            onAddShortcut = { showAddShortcutDialog = true },
                                            onGeckoViewReady = { activeGeckoView = it },
                                            onContextMenu = { contextMenuPayload = it },
                                            onFullScreen = { fs ->
                                                isFullScreen = fs
                                                onFullScreenChanged(fs)
                                            }
                                        )
                                    }
                                }
                                HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.primary)
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    tabManager.secondaryTab?.let { sec ->
                                        TabWebOrStartContent(
                                            tab = sec,
                                            db = db,
                                            tabManager = tabManager,
                                            downloadEngine = downloadEngine,
                                            permStore = permStore,
                                            uaStore = uaStore,
                                            prefs = prefs,
                                            shortcuts = shortcuts,
                                            weather = weather,
                                            onNavigate = { url -> navigateInTab(sec.id, url) },
                                            onAddShortcut = { showAddShortcutDialog = true },
                                            onGeckoViewReady = {},
                                            onContextMenu = { contextMenuPayload = it },
                                            onFullScreen = { fs ->
                                                isFullScreen = fs
                                                onFullScreenChanged(fs)
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            currentTab?.let { tab ->
                                TabWebOrStartContent(
                                    tab = tab,
                                    db = db,
                                    tabManager = tabManager,
                                    downloadEngine = downloadEngine,
                                    permStore = permStore,
                                    uaStore = uaStore,
                                    prefs = prefs,
                                    shortcuts = shortcuts,
                                    weather = weather,
                                    onNavigate = { url -> navigateInTab(tab.id, url) },
                                    onAddShortcut = { showAddShortcutDialog = true },
                                    onGeckoViewReady = { activeGeckoView = it },
                                    onContextMenu = { contextMenuPayload = it },
                                    onFullScreen = { fs ->
                                        isFullScreen = fs
                                        onFullScreenChanged(fs)
                                    }
                                )
                            }
                        }
                    }

                    if (!isFullScreen && prefs.bottomAddressBar) {
                        browserToolbar()
                    }
                }

                contextMenuPayload?.let { payload ->
                    BrowserContextMenuDialog(
                        payload = payload,
                        isPersian = prefs.isPersian,
                        onOpenNewTab = { url -> tabManager.createTab(url = url, isIncognito = false, makeActive = true) },
                        onOpenIncognito = { url -> tabManager.createTab(url = url, isIncognito = true, makeActive = true) },
                        onDownloadMedia = { url ->
                            if (downloadEngine.enqueue(url)) {
                                Toast.makeText(
                                    context,
                                    if (prefs.isPersian) "دانلود به صف اضافه شد" else "Download queued",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onDismiss = { contextMenuPayload = null }
                    )
                }

                if (showOmnibox) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { showOmnibox = false }) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    OutlinedTextField(
                                        value = omniboxInput,
                                        onValueChange = { omniboxInput = it },
                                        modifier = Modifier.weight(1f),
                                        placeholder = { Text(if (prefs.isPersian) "جستجو، آدرس یا !yt..." else "Search, URL or !yt...") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                        keyboardActions = KeyboardActions(onGo = {
                                            currentTab?.id?.let { navigateInTab(it, omniboxInput) }
                                            showOmnibox = false
                                        }),
                                        trailingIcon = {
                                            if (omniboxInput.isNotEmpty()) {
                                                IconButton(onClick = { omniboxInput = "" }) { Icon(Icons.Default.Clear, null) }
                                            }
                                        },
                                        shape = RoundedCornerShape(24.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Phase1BrowserData.searchEngines.forEach { engine ->
                                    FilterChip(
                                        selected = prefs.searchEngineId == engine.id,
                                        onClick = { updatePrefs(prefs.copy(searchEngineId = engine.id)) },
                                        label = { Text(engine.name) }
                                    )
                                }
                            }

                            if (omniboxInput.startsWith("!")) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CustomSearchEngines.defaultBangs.forEach { b ->
                                        AssistChip(
                                            onClick = { omniboxInput = "${b.prefix} " },
                                            label = { Text("${b.prefix} (${b.name})", fontSize = 11.sp) }
                                        )
                                    }
                                }
                            }

                            val matchingTabs = remember(omniboxInput, tabManager.tabs.size) {
                                if (omniboxInput.isBlank()) emptyList()
                                else tabManager.tabs.filter { it.title.contains(omniboxInput, true) || it.url.contains(omniboxInput, true) }.take(3)
                            }
                            val matchingBookmarks = remember(omniboxInput, bookmarkRefreshTick) {
                                if (omniboxInput.isBlank()) emptyList() else db.searchBookmarks(omniboxInput).take(3)
                            }
                            val matchingHistory = remember(omniboxInput) {
                                if (omniboxInput.isBlank()) emptyList() else db.searchHistory(omniboxInput).take(4)
                            }

                            LazyColumn(modifier = Modifier.weight(1f)) {
                                items(matchingTabs, key = { "st_${it.id}" }) { t ->
                                    ListItem(
                                        headlineContent = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        supportingContent = { Text(if (prefs.isPersian) "رفتن به این تب" else "Switch to tab", color = MaterialTheme.colorScheme.primary) },
                                        leadingContent = { Icon(Icons.Default.Tab, null, tint = MaterialTheme.colorScheme.primary) },
                                        modifier = Modifier.clickable { tabManager.selectTab(t.id); showOmnibox = false }
                                    )
                                }
                                items(matchingBookmarks, key = { "sb_${it.id}" }) { b ->
                                    ListItem(
                                        headlineContent = { Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        supportingContent = { Text(b.url, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        leadingContent = { Icon(Icons.Default.Bookmark, null) },
                                        modifier = Modifier.clickable { currentTab?.id?.let { navigateInTab(it, b.url) }; showOmnibox = false }
                                    )
                                }
                                items(matchingHistory, key = { "sh_${it.id}" }) { h ->
                                    ListItem(
                                        headlineContent = { Text(h.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        supportingContent = { Text(h.url, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        leadingContent = { Icon(Icons.Default.History, null) },
                                        modifier = Modifier.clickable { currentTab?.id?.let { navigateInTab(it, h.url) }; showOmnibox = false }
                                    )
                                }
                                items(webSuggestions, key = { "ws_$it" }) { s ->
                                    ListItem(
                                        headlineContent = { Text(s) },
                                        leadingContent = { Icon(Icons.Default.Search, null) },
                                        modifier = Modifier.clickable { currentTab?.id?.let { navigateInTab(it, s) }; showOmnibox = false }
                                    )
                                }
                            }
                        }
                    }
                }

                when (activeOverlay) {
                    ActiveOverlay.TOOLS_HUB -> ToolsHubOverlay(
                        isPersian = prefs.isPersian,
                        onSelect = { activeOverlay = it },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.TABS -> AdvancedTabManagerOverlay(
                        tabManager = tabManager,
                        isPersian = prefs.isPersian,
                        gridMode = prefs.gridTabView,
                        onToggleGridMode = { updatePrefs(prefs.copy(gridTabView = !prefs.gridTabView)) },
                        onClose = { activeOverlay = ActiveOverlay.NONE },
                        onOpenTab = { id -> tabManager.selectTab(id) }
                    )

                    ActiveOverlay.BOOKMARKS -> AdvancedBookmarksOverlay(
                        db = db,
                        isPersian = prefs.isPersian,
                        currentUrl = currentTab?.url.orEmpty(),
                        currentTitle = currentTab?.title.orEmpty(),
                        onOpenUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onExportHtml = { exportLauncher.launch("ali-browser-bookmarks.html") },
                        onImportHtml = { importLauncher.launch(arrayOf("text/html", "*/*")) },
                        onClose = { activeOverlay = ActiveOverlay.NONE },
                        refreshTick = bookmarkRefreshTick,
                        onChanged = { bookmarkRefreshTick++ }
                    )

                    ActiveOverlay.HISTORY -> AdvancedHistoryOverlay(
                        db = db,
                        isPersian = prefs.isPersian,
                        onOpenUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.DOWNLOADS -> AdvancedDownloadsOverlay(
                        engine = downloadEngine,
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.READER -> ReaderModeOverlay(
                        title = currentTab?.title.orEmpty(),
                        url = currentTab?.url.orEmpty(),
                        content = readerContent,
                        isLoading = readerLoading,
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.PRIVACY -> PrivacyAndPermissionsOverlay(
                        store = permStore,
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.PASSWORDS -> PasswordVaultOverlay(
                        vault = passwordVault,
                        currentHost = permStore.extractHost(currentTab?.url),
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.EXTENSIONS -> ExtensionsManagerOverlay(
                        isPersian = prefs.isPersian,
                        onOpenUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.AI -> AiAssistantOverlay(
                        currentUrl = currentTab?.url.orEmpty(),
                        currentTitle = currentTab?.title.orEmpty(),
                        ttsReader = ttsReader,
                        isPersian = prefs.isPersian,
                        extractText = { u -> extractReadableText(u) },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.SYNC -> SyncAndDiagnosticsOverlay(
                        db = db,
                        tabManager = tabManager,
                        downloadEngine = downloadEngine,
                        isPersian = prefs.isPersian,
                        onOpenUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onSettingsRestored = {
                            prefs = Phase1BrowserData.loadPrefs(context)
                            shortcuts = Phase1BrowserData.loadShortcuts(context)
                            bookmarkRefreshTick++
                        },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.CLOUD_SYNC -> CloudSyncOverlay(
                        db = db,
                        tabManager = tabManager,
                        isPersian = prefs.isPersian,
                        onMerged = {
                            prefs = Phase1BrowserData.loadPrefs(context)
                            bookmarkRefreshTick++
                        },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    // v1.2.0 Overlays
                    ActiveOverlay.OFFLINE_PAGES -> OfflinePagesOverlay(
                        store = offlineStore,
                        isPersian = prefs.isPersian,
                        onOpenOfflineUrl = { fileUrl, title ->
                            tabManager.createTab(url = fileUrl, title = title, makeActive = true)
                        },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.READING_LIST -> ReadingListOverlay(
                        store = readingListStore,
                        currentTitle = currentTab?.title.orEmpty(),
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onOpenUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.WEB_CLIPS -> WebClipsOverlay(
                        store = webClipsStore,
                        currentTitle = currentTab?.title.orEmpty(),
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onOpenUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.DEVTOOLS_MINI -> DevToolsMiniOverlay(
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onOpenUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.SITE_DATA -> SiteDataInspectorOverlay(
                        db = db,
                        permStore = permStore,
                        offlineStore = offlineStore,
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.USERSCRIPTS -> UserscriptsOverlay(
                        store = userscriptsStore,
                        isPersian = prefs.isPersian,
                        onRunScript = { js -> currentTab?.session?.loadUri(js) },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.RSS_READER -> RssFeedReaderOverlay(
                        store = rssFeedStore,
                        isPersian = prefs.isPersian,
                        onOpenUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.LINK_SANITIZER -> LinkSanitizerOverlay(
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onOpenCleaned = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.WORKSPACES -> WorkspacesOverlay(
                        store = workspacesStore,
                        tabManager = tabManager,
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.COLLECTIONS -> CollectionsOverlay(
                        store = collectionsStore,
                        tabManager = tabManager,
                        currentTitle = currentTab?.title.orEmpty(),
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onOpenUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.UA_SWITCHER -> UserAgentSwitcherOverlay(
                        store = uaStore,
                        activeSession = currentTab?.session,
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.BROWSING_STATS -> BrowsingStatsOverlay(
                        db = db,
                        tabManager = tabManager,
                        downloadEngine = downloadEngine,
                        offlineStore = offlineStore,
                        isPersian = prefs.isPersian,
                        onOpenUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.FOCUS_TIMER -> FocusTimerOverlay(
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.PASSWORD_GEN -> PasswordGeneratorOverlay(
                        vault = passwordVault,
                        currentHost = permStore.extractHost(currentTab?.url),
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.FULL_BACKUP -> FullBackupOverlay(
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.DEV_TOOLBOX -> DevToolboxOverlay(
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.SCRATCHPAD -> ScratchpadOverlay(
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.CLIPBOARD_HISTORY -> ClipboardHistoryOverlay(
                        store = clipboardHistoryStore,
                        isPersian = prefs.isPersian,
                        onOpenIfUrl = { url -> currentTab?.id?.let { navigateInTab(it, url) } },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.NETWORK_DIAG -> NetworkDiagnosticsOverlay(
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.COOKIE_INSPECTOR -> CookieInspectorOverlay(
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.UNIT_CONVERTER -> UnitConverterOverlay(
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.REGEX_TESTER -> RegexTesterOverlay(
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.TURBO_DOWNLOADER -> MultiThreadDownloaderOverlay(
                        isPersian = prefs.isPersian,
                        initialUrl = currentTab?.url?.takeIf { it.startsWith("http", true) }.orEmpty(),
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.ADBLOCK_FILTERS -> AdblockFilterOverlay(
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.HTTP_LAB -> HttpRequestLabOverlay(
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.MEDIA_EXTRACTOR -> MediaExtractorOverlay(
                        currentUrl = currentTab?.url.orEmpty(),
                        downloadEngine = downloadEngine,
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.SECURITY_AUDIT -> SecurityAuditOverlay(
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.WEBSOCKET_LAB -> WebSocketClientOverlay(
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.DNS_LOOKUP -> DnsLookupOverlay(
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.PAGE_ARCHIVE -> PageArchiveOverlay(
                        currentTitle = currentTab?.title.orEmpty(),
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onOpenArchive = { fileUrl, title ->
                            tabManager.createTab(url = fileUrl, title = title, makeActive = true)
                        },
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.DOM_VIEWER -> HtmlDomViewerOverlay(
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.PERF_BENCHMARK -> PerformanceBenchmarkOverlay(
                        currentUrl = currentTab?.url.orEmpty(),
                        isPersian = prefs.isPersian,
                        onClose = { activeOverlay = ActiveOverlay.NONE }
                    )

                    ActiveOverlay.SETTINGS -> {
                        var proxyInput by remember(prefs.proxyAddress) { mutableStateOf(prefs.proxyAddress) }
                        var dohInput by remember(prefs.dohUrl) { mutableStateOf(prefs.dohUrl) }

                        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(if (prefs.isPersian) "تنظیمات Ali Browser (v1.2.0)" else "Ali Browser Settings (v1.2.0)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        IconButton(onClick = { activeOverlay = ActiveOverlay.NONE }) { Icon(Icons.Default.Close, null) }
                                    }
                                }

                                item {
                                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(if (prefs.isPersian) "تم برنامه" else "App Theme", fontWeight = FontWeight.Bold)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                listOf(
                                                    0 to (if (prefs.isPersian) "سیستم" else "System"),
                                                    1 to (if (prefs.isPersian) "روشن" else "Light"),
                                                    2 to (if (prefs.isPersian) "مشکی خالص" else "AMOLED Dark")
                                                ).forEach { (mode, label) ->
                                                    FilterChip(
                                                        selected = prefs.themeMode == mode,
                                                        onClick = { updatePrefs(prefs.copy(themeMode = mode)) },
                                                        label = { Text(label) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                item {
                                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(if (prefs.isPersian) "رنگ تاکیدی (Accent Color)" else "Accent Color", fontWeight = FontWeight.Bold)
                                            Row(
                                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Phase1BrowserData.accentColors.forEach { opt ->
                                                    FilterChip(
                                                        selected = prefs.accentIndex == opt.id,
                                                        onClick = { updatePrefs(prefs.copy(accentIndex = opt.id)) },
                                                        label = { Text(if (prefs.isPersian) opt.nameFa else opt.nameEn) },
                                                        leadingIcon = {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(12.dp)
                                                                    .clip(CircleShape)
                                                                    .background(opt.primary)
                                                            )
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                item {
                                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(if (prefs.isPersian) "قفل امنیتی رمزها (PIN)" else "PIN Lock for Passwords", fontWeight = FontWeight.Bold)
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                TextButton(onClick = { showPinSetupDialog = true }) {
                                                    Text(if (pinManager.isPinSet()) (if (prefs.isPersian) "تغییر" else "Change") else (if (prefs.isPersian) "تنظیم" else "Set PIN"))
                                                }
                                                if (pinManager.isPinSet()) {
                                                    TextButton(onClick = {
                                                        pinManager.clearPin()
                                                        Toast.makeText(context, if (prefs.isPersian) "قفل PIN حذف شد" else "PIN removed", Toast.LENGTH_SHORT).show()
                                                    }) { Text(if (prefs.isPersian) "حذف" else "Remove", color = Color(0xFFFF5252)) }
                                                }
                                            }
                                        }
                                    }
                                }

                                item { SwitchRow(if (prefs.isPersian) "نوار آدرس در پایین صفحه (کار با یک دست)" else "Bottom Address Bar (One-hand)", prefs.bottomAddressBar) { updatePrefs(prefs.copy(bottomAddressBar = it)) } }
                                item { SwitchRow(if (prefs.isPersian) "زبان فارسی (RTL)" else "Persian Language (RTL)", prefs.isPersian) { updatePrefs(prefs.copy(isPersian = it)) } }
                                item { SwitchRow(if (prefs.isPersian) "نمایش نوار دسترسی سریع بوکمارک" else "Show Quick Bookmark Bar", prefs.showQuickBookmarkBar) { updatePrefs(prefs.copy(showQuickBookmarkBar = it)) } }

                                item {
                                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(if (prefs.isPersian) "شبکه، DoH و پروکسی" else "Network, DoH & Proxy", fontWeight = FontWeight.Bold)
                                            SwitchRow(if (prefs.isPersian) "فعال‌سازی DNS امن (DoH)" else "Enable Secure DNS (DoH)", prefs.dohEnabled) { updatePrefs(prefs.copy(dohEnabled = it)) }
                                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                                OutlinedTextField(
                                                    value = dohInput,
                                                    onValueChange = { dohInput = it },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    label = { Text("DoH URL") },
                                                    singleLine = true
                                                )
                                            }
                                            SwitchRow(if (prefs.isPersian) "فعال‌سازی پروکسی محلی" else "Enable Local Proxy", prefs.localProxyEnabled) { updatePrefs(prefs.copy(localProxyEnabled = it)) }
                                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                                OutlinedTextField(
                                                    value = proxyInput,
                                                    onValueChange = { proxyInput = it },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    label = { Text("Proxy (host:port)") },
                                                    singleLine = true
                                                )
                                            }
                                            Button(onClick = {
                                                updatePrefs(prefs.copy(proxyAddress = proxyInput.trim(), dohUrl = dohInput.trim()))
                                                Toast.makeText(context, if (prefs.isPersian) "تنظیمات شبکه ذخیره شد" else "Network settings saved", Toast.LENGTH_SHORT).show()
                                            }) {
                                                Text(if (prefs.isPersian) "ذخیره آدرس پروکسی و DoH" else "Save Proxy & DoH")
                                            }
                                        }
                                    }
                                }

                                item {
                                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(if (prefs.isPersian) "پوشه ذخیره‌سازی دانلودها (SAF)" else "Download Folder (SAF)", fontWeight = FontWeight.Bold)
                                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                                Text(
                                                    text = if (prefs.downloadDirUri.isBlank()) (if (prefs.isPersian) "پیش‌فرض برنامه (Downloads)" else "App Default (Downloads)")
                                                    else Uri.decode(prefs.downloadDirUri).substringAfterLast(':'),
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = { downloadDirLauncher.launch(null) }) {
                                                    Text(if (prefs.isPersian) "انتخاب پوشه" else "Choose Folder")
                                                }
                                                if (prefs.downloadDirUri.isNotBlank()) {
                                                    OutlinedButton(onClick = { updatePrefs(prefs.copy(downloadDirUri = "")) }) {
                                                        Text(if (prefs.isPersian) "پیش‌فرض" else "Default")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                item {
                                    Text(if (prefs.isPersian) "پس‌زمینه صفحه شروع:" else "Start Page Theme:", fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(6.dp))
                                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Phase1BrowserData.gradientThemes.forEach { t ->
                                            FilterChip(
                                                selected = prefs.themeIndex == t.id,
                                                onClick = { updatePrefs(prefs.copy(themeIndex = t.id)) },
                                                label = { Text(if (prefs.isPersian) t.nameFa else t.nameEn) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ActiveOverlay.NONE -> Unit
                }

                if (showPinUnlockForPasswords) {
                    PinLockGateDialog(
                        pinManager = pinManager,
                        isPersian = prefs.isPersian,
                        isSetupMode = false,
                        onSuccess = {
                            showPinUnlockForPasswords = false
                            activeOverlay = ActiveOverlay.PASSWORDS
                        },
                        onCancel = { showPinUnlockForPasswords = false }
                    )
                }

                if (showPinSetupDialog) {
                    PinLockGateDialog(
                        pinManager = pinManager,
                        isPersian = prefs.isPersian,
                        isSetupMode = true,
                        onSuccess = {
                            showPinSetupDialog = false
                            Toast.makeText(context, if (prefs.isPersian) "رمز امنیتی ذخیره شد" else "Security PIN saved", Toast.LENGTH_SHORT).show()
                        },
                        onCancel = { showPinSetupDialog = false }
                    )
                }

                if (showFireConfirm) {
                    AlertDialog(
                        onDismissRequest = { showFireConfirm = false },
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = Color(0xFFFF6D00))
                                Text(if (prefs.isPersian) "پاک‌سازی سریع" else "Quick Clear (Fire)")
                            }
                        },
                        text = {
                            Text(
                                if (prefs.isPersian) "همه تب‌های باز بسته می‌شوند و کش و کوکی‌ها پاک خواهند شد. ادامه می‌دهید؟"
                                else "All open tabs will be closed and cache & cookies cleared. Continue?"
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showFireConfirm = false
                                executeFireClean()
                            }) {
                                Text(if (prefs.isPersian) "پاک‌سازی" else "Clear All", color = Color(0xFFFF5252))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showFireConfirm = false }) {
                                Text(if (prefs.isPersian) "انصراف" else "Cancel")
                            }
                        }
                    )
                }

                if (showSecurityDialog && currentTab != null) {
                    AlertDialog(
                        onDismissRequest = { showSecurityDialog = false },
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (currentTab.isSecure) Icons.Default.Lock else Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = if (currentTab.isSecure) Color(0xFF00E676) else Color(0xFFEA4335)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(if (currentTab.isSecure) (if (prefs.isPersian) "اتصال امن HTTPS" else "Connection is secure") else (if (prefs.isPersian) "اتصال ناامن" else "Not secure"))
                            }
                        },
                        text = {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text("Host: ${currentTab.securityHost.ifBlank { currentTab.url }}\nIssuer: ${currentTab.securityIssuer.ifBlank { "N/A" }}")
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showSecurityDialog = false }) { Text(if (prefs.isPersian) "بستن" else "Close") }
                        }
                    )
                }

                if (showAddShortcutDialog) {
                    var sTitle by remember { mutableStateOf("") }
                    var sUrl by remember { mutableStateOf("https://") }
                    AlertDialog(
                        onDismissRequest = { showAddShortcutDialog = false },
                        title = { Text(if (prefs.isPersian) "افزودن میانبر" else "Add Shortcut") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = sTitle, onValueChange = { sTitle = it }, label = { Text(if (prefs.isPersian) "نام" else "Name") }, singleLine = true)
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    OutlinedTextField(value = sUrl, onValueChange = { sUrl = it }, label = { Text("URL") }, singleLine = true)
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                if (sTitle.isNotBlank() && sUrl.isNotBlank()) {
                                    val palette = listOf(0xFF00E5FF, 0xFF2979FF, 0xFF00E676, 0xFFFFB300, 0xFFFF5252, 0xFF24C1E0)
                                    val next = shortcuts + ShortcutItem(
                                        id = System.currentTimeMillis().toString(),
                                        title = sTitle.trim(),
                                        url = Phase1BrowserData.buildTargetUrl(sUrl, prefs.searchEngineId),
                                        colorHex = palette[shortcuts.size % palette.size]
                                    )
                                    shortcuts = next
                                    Phase1BrowserData.saveShortcuts(context, next)
                                    showAddShortcutDialog = false
                                }
                            }) { Text(if (prefs.isPersian) "افزودن" else "Add") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showAddShortcutDialog = false }) { Text(if (prefs.isPersian) "انصراف" else "Cancel") }
                        }
                    )
                }
            }
        }
    }
}

private data class HubToolItem(
    val titleFa: String,
    val titleEn: String,
    val icon: ImageVector,
    val target: ActiveOverlay
)

@Composable
private fun ToolsHubOverlay(
    isPersian: Boolean,
    onSelect: (ActiveOverlay) -> Unit,
    onClose: () -> Unit
) {
    val sections = remember {
        listOf(
            (if (isPersian) "مطالعه، یادداشت و سازمان‌دهی" else "Reading & Organization") to listOf(
                HubToolItem("صفحات آفلاین", "Offline Pages", Icons.Default.OfflinePin, ActiveOverlay.OFFLINE_PAGES),
                HubToolItem("آرشیو وب", "Web Archives", Icons.Default.Archive, ActiveOverlay.PAGE_ARCHIVE),
                HubToolItem("لیست مطالعه", "Reading List", Icons.Default.Bookmarks, ActiveOverlay.READING_LIST),
                HubToolItem("یادداشت‌های وب", "Web Notes", Icons.Default.NoteAlt, ActiveOverlay.WEB_CLIPS),
                HubToolItem("فضاهای کاری", "Workspaces", Icons.Default.Workspaces, ActiveOverlay.WORKSPACES),
                HubToolItem("مجموعه‌ها", "Collections", Icons.Default.CollectionsBookmark, ActiveOverlay.COLLECTIONS),
                HubToolItem("فیدخوان RSS", "RSS Reader", Icons.Default.RssFeed, ActiveOverlay.RSS_READER),
                HubToolItem("چرک‌نویس / TODO", "Scratchpad", Icons.Default.EditNote, ActiveOverlay.SCRATCHPAD),
                HubToolItem("تاریخچه کلیپ‌بورد", "Clipboard", Icons.Default.ContentPaste, ActiveOverlay.CLIPBOARD_HISTORY),
                HubToolItem("تایمر تمرکز", "Focus Timer", Icons.Default.Timer, ActiveOverlay.FOCUS_TIMER)
            ),
            (if (isPersian) "امنیت، حریم خصوصی و بکاپ" else "Security, Privacy & Backup") to listOf(
                HubToolItem("ممیزی TLS", "TLS Audit", Icons.Default.VerifiedUser, ActiveOverlay.SECURITY_AUDIT),
                HubToolItem("موتور AdBlock", "AdBlock Engine", Icons.Default.GppGood, ActiveOverlay.ADBLOCK_FILTERS),
                HubToolItem("مدیریت داده‌ها", "Site Data", Icons.Default.Storage, ActiveOverlay.SITE_DATA),
                HubToolItem("مجوزهای سایت", "Permissions", Icons.Default.Shield, ActiveOverlay.PRIVACY),
                HubToolItem("تولید رمز قوی", "Pass Generator", Icons.Default.Password, ActiveOverlay.PASSWORD_GEN),
                HubToolItem("پاک‌سازی لینک", "Link Sanitizer", Icons.Default.CleaningServices, ActiveOverlay.LINK_SANITIZER),
                HubToolItem("بازرس کوکی‌ها", "Cookies", Icons.Default.Cookie, ActiveOverlay.COOKIE_INSPECTOR),
                HubToolItem("بکاپ کامل JSON", "Full Backup", Icons.Default.Backup, ActiveOverlay.FULL_BACKUP),
                HubToolItem("همگام‌سازی E2EE", "E2EE Sync", Icons.Default.Sync, ActiveOverlay.SYNC)
            ),
            (if (isPersian) "دانلود، رسانه و آمار" else "Downloads, Media & Insights") to listOf(
                HubToolItem("دانلودر توربو", "Turbo DL", Icons.Default.Speed, ActiveOverlay.TURBO_DOWNLOADER),
                HubToolItem("استخراج ویدیو", "Media Sniffer", Icons.Default.VideoLibrary, ActiveOverlay.MEDIA_EXTRACTOR),
                HubToolItem("آمار وب‌گردی", "Browsing Stats", Icons.Default.BarChart, ActiveOverlay.BROWSING_STATS),
                HubToolItem("User-Agent", "User-Agent", Icons.Default.Devices, ActiveOverlay.UA_SWITCHER),
                HubToolItem("اسکریپت کاربری", "Userscripts", Icons.Default.Javascript, ActiveOverlay.USERSCRIPTS),
                HubToolItem("مبدل واحدها", "Unit Converter", Icons.Default.SwapHoriz, ActiveOverlay.UNIT_CONVERTER)
            ),
            (if (isPersian) "ابزارهای توسعه‌دهنده و شبکه" else "Developer & Network Lab") to listOf(
                HubToolItem("Mini DevTools", "Mini DevTools", Icons.Default.DeveloperMode, ActiveOverlay.DEVTOOLS_MINI),
                HubToolItem("درخت DOM", "DOM Explorer", Icons.Default.AccountTree, ActiveOverlay.DOM_VIEWER),
                HubToolItem("آزمایشگاه HTTP", "HTTP Lab", Icons.Default.Api, ActiveOverlay.HTTP_LAB),
                HubToolItem("کلاینت WebSocket", "WebSocket", Icons.Default.Hub, ActiveOverlay.WEBSOCKET_LAB),
                HubToolItem("مفسر DNS", "DNS Lookup", Icons.Default.Dns, ActiveOverlay.DNS_LOOKUP),
                HubToolItem("تست شبکه و IP", "Network Probe", Icons.Default.NetworkCheck, ActiveOverlay.NETWORK_DIAG),
                HubToolItem("بنچمارک عملکرد", "Perf Profiler", Icons.Default.Analytics, ActiveOverlay.PERF_BENCHMARK),
                HubToolItem("جعبه ابزار کد", "Dev Toolbox", Icons.Default.Build, ActiveOverlay.DEV_TOOLBOX),
                HubToolItem("تست Regex", "Regex Tester", Icons.Default.Code, ActiveOverlay.REGEX_TESTER)
            )
        )
    }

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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "مرکز ابزارهای Ali Browser" else "Ali Browser Tools Hub",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            sections.forEach { (sectionTitle, tools) ->
                item {
                    Text(
                        text = sectionTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                item {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 520.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        userScrollEnabled = false
                    ) {
                        items(tools) { tool ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(tool.target) },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(tool.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                                    Text(
                                        text = if (isPersian) tool.titleFa else tool.titleEn,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun TabWebOrStartContent(
    tab: BrowserTab,
    db: BrowserDb,
    tabManager: TabManager,
    downloadEngine: DownloadEngine,
    permStore: SitePermissionsStore,
    uaStore: UserAgentStore,
    prefs: BrowserPrefs,
    shortcuts: List<ShortcutItem>,
    weather: WeatherState,
    onNavigate: (String) -> Unit,
    onAddShortcut: () -> Unit,
    onGeckoViewReady: (GeckoView) -> Unit,
    onContextMenu: (ContextMenuPayload) -> Unit,
    onFullScreen: (Boolean) -> Unit
) {
    val context = LocalContext.current

    if (tab.url.isBlank()) {
        val theme = Phase1BrowserData.gradientThemes[prefs.themeIndex]
        var nowTime by remember { mutableStateOf("") }
        var nowDate by remember { mutableStateOf("") }

        LaunchedEffect(prefs.isPersian) {
            val tFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
            val dFmt = SimpleDateFormat("EEE, d MMM yyyy", if (prefs.isPersian) Locale("fa", "IR") else Locale.getDefault())
            while (true) {
                val d = Date()
                nowTime = tFmt.format(d)
                nowDate = dFmt.format(d)
                delay(15_000L)
            }
        }

        Box(
            modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(theme.colors)).padding(20.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(10.dp))
                Text(text = nowTime, color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Light)
                Text(text = nowDate, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))

                Surface(shape = RoundedCornerShape(20.dp), color = Color.White.copy(alpha = 0.14f)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Cloud, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(text = "${weather.city} • ${weather.tempC} ${weather.description}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Spacer(Modifier.height(22.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(shortcuts, key = { it.id }) { sc ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onNavigate(sc.url) }) {
                            Box(
                                modifier = Modifier.size(52.dp).clip(CircleShape).background(Color(sc.colorHex)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(sc.title.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(sc.title, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    item {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onAddShortcut() }) {
                            Box(
                                modifier = Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.Add, contentDescription = null, tint = Color.White) }
                            Spacer(Modifier.height(6.dp))
                            Text(if (prefs.isPersian) "افزودن" else "Add", color = Color.White, fontSize = 11.sp)
                        }
                    }
                }

                if (tabManager.recentClosedTabs.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (prefs.isPersian) "تب‌های اخیراً بسته‌شده" else "Recently closed tabs",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Start)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tabManager.recentClosedTabs.take(5).forEach { closed ->
                            AssistChip(
                                onClick = { tabManager.restoreClosedTabById(closed.id) },
                                label = { Text(closed.title.ifBlank { closed.url }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp) },
                                leadingIcon = { Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            )
                        }
                    }
                }
            }
        }
    } else {
        key(tab.id) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    GeckoView(ctx).also { gv ->
                        val runtime = GeckoEngine.getRuntime(ctx)
                        val session = tab.session ?: GeckoEngine.createSession(
                            isIncognito = tab.isIncognito,
                            desktopMode = tab.desktopMode
                        ).also { s ->
                            s.settings.useTrackingProtection =
                                permStore.isAdTrackerBlockEnabled() && !permStore.isHostWhitelisted(tab.url)
                            uaStore.getActiveUserAgent()?.let { s.settings.userAgentOverride = it }

                            s.mediaSessionDelegate = object : MediaSession.Delegate {
                                override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
                                    tabManager.updateTab(tab.id) { it.copy(mediaSession = mediaSession) }
                                    val muted = tabManager.tabs.firstOrNull { it.id == tab.id }?.isMuted == true
                                    mediaSession.muteAudio(muted)
                                }

                                override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                                    tabManager.updateTab(tab.id) { it.copy(mediaSession = null) }
                                }
                            }

                            s.permissionDelegate = object : GeckoSession.PermissionDelegate {
                                override fun onContentPermissionRequest(
                                    session: GeckoSession,
                                    perm: GeckoSession.PermissionDelegate.ContentPermission
                                ): GeckoResult<Int> {
                                    val mappedType = when (perm.permission) {
                                        GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> SitePermType.LOCATION
                                        GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> SitePermType.NOTIFICATIONS
                                        else -> null
                                    }
                                    val decision = if (mappedType != null) {
                                        permStore.getDecision(perm.uri, mappedType)
                                    } else SitePermDecision.ASK

                                    val result = when (decision) {
                                        SitePermDecision.ALLOW -> GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                        SitePermDecision.DENY -> GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                                        SitePermDecision.ASK -> GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                                    }
                                    return GeckoResult.fromValue(result)
                                }

                                override fun onMediaPermissionRequest(
                                    session: GeckoSession,
                                    uri: String,
                                    video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                                    audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                                    callback: GeckoSession.PermissionDelegate.MediaCallback
                                ) {
                                    val allowCam = !video.isNullOrEmpty() && permStore.getDecision(uri, SitePermType.CAMERA) == SitePermDecision.ALLOW
                                    val allowMic = !audio.isNullOrEmpty() && permStore.getDecision(uri, SitePermType.MICROPHONE) == SitePermDecision.ALLOW
                                    if (allowCam || allowMic) {
                                        callback.grant(
                                            if (allowCam) video?.firstOrNull() else null,
                                            if (allowMic) audio?.firstOrNull() else null
                                        )
                                    } else {
                                        callback.reject()
                                    }
                                }
                            }

                            s.navigationDelegate = object : GeckoSession.NavigationDelegate {
                                override fun onLocationChange(
                                    session: GeckoSession,
                                    url: String?,
                                    perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                                    hasUserGesture: Boolean
                                ) {
                                    if (!url.isNullOrBlank()) {
                                        tabManager.updateTab(tab.id) { it.copy(url = url) }
                                        session.settings.useTrackingProtection =
                                            permStore.isAdTrackerBlockEnabled() && !permStore.isHostWhitelisted(url)
                                        if (!tab.isIncognito && !url.startsWith("view-source:") && !url.startsWith("file://")) {
                                            db.recordHistory(tabManager.tabs.firstOrNull { it.id == tab.id }?.title.orEmpty(), url)
                                        }
                                        tabManager.persistSession()
                                    }
                                }

                                override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                                    tabManager.updateTab(tab.id) { it.copy(canGoBack = canGoBack) }
                                }

                                override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                                    tabManager.updateTab(tab.id) { it.copy(canGoForward = canGoForward) }
                                }
                            }

                            s.contentDelegate = object : GeckoSession.ContentDelegate {
                                override fun onTitleChange(session: GeckoSession, title: String?) {
                                    if (!title.isNullOrBlank()) {
                                        tabManager.updateTab(tab.id) { it.copy(title = title) }
                                        val curUrl = tabManager.tabs.firstOrNull { it.id == tab.id }?.url.orEmpty()
                                        if (!tab.isIncognito && curUrl.isNotBlank() && !curUrl.startsWith("view-source:") && !curUrl.startsWith("file://")) {
                                            db.recordHistory(title, curUrl)
                                        }
                                        tabManager.persistSession()
                                    }
                                }

                                override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                                    onFullScreen(fullScreen)
                                }

                                override fun onContextMenu(
                                    session: GeckoSession,
                                    screenX: Int,
                                    screenY: Int,
                                    element: GeckoSession.ContentDelegate.ContextElement
                                ) {
                                    val link = element.linkUri
                                    val media = element.srcUri
                                    if (!link.isNullOrBlank() || !media.isNullOrBlank()) {
                                        onContextMenu(
                                            ContextMenuPayload(
                                                linkUrl = link,
                                                mediaUrl = media,
                                                title = element.title ?: element.altText,
                                                isImage = element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE
                                            )
                                        )
                                    }
                                }

                                override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                                    val url = response.uri
                                    val ct = response.headers["Content-Type"]
                                    if (downloadEngine.enqueue(url, mimeType = ct)) {
                                        Toast.makeText(
                                            context,
                                            if (prefs.isPersian) "دانلود به صف اضافه شد" else "Download queued",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }

                            s.progressDelegate = object : GeckoSession.ProgressDelegate {
                                override fun onProgressChange(session: GeckoSession, progress: Int) {
                                    tabManager.updateTab(tab.id) { it.copy(progress = progress) }
                                    if (progress == 100) {
                                        GeckoEngine.captureThumbnail(gv) { bmp ->
                                            if (bmp != null) tabManager.saveThumbnail(tab.id, bmp)
                                        }
                                    }
                                }

                                override fun onSecurityChange(
                                    session: GeckoSession,
                                    securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
                                ) {
                                    tabManager.updateTab(tab.id) {
                                        it.copy(
                                            isSecure = securityInfo.isSecure,
                                            securityHost = securityInfo.host.orEmpty(),
                                            securityIssuer = securityInfo.certificate?.issuerDN?.name.orEmpty()
                                        )
                                    }
                                }
                            }

                            s.open(runtime)
                            tabManager.updateTab(tab.id) { it.copy(session = s) }
                            if (tab.url.isNotBlank()) s.loadUri(tab.url)
                        }
                        gv.setSession(session)
                        onGeckoViewReady(gv)
                    }
                },
                update = { gv ->
                    onGeckoViewReady(gv)
                    if (tab.session != null && gv.session != tab.session) {
                        gv.setSession(tab.session)
                    }
                }
            )
        }
    }
}
