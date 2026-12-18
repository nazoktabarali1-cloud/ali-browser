package com.ali.browser

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.ali.browser.data.BookmarkEntry
import com.ali.browser.data.BrowserDb
import com.ali.browser.data.DownloadStatus
import com.ali.browser.data.HistoryEntry
import com.ali.browser.download.DownloadEngine
import com.ali.browser.engine.BrowserTab
import com.ali.browser.engine.GeckoEngine
import com.ali.browser.engine.TabManager
import com.ali.browser.engine.TabManagerState
import com.ali.browser.ui.BrowserSettingsAndExtensionsOverlay
import com.ali.browser.ui.DownloadsOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class BrowserOverlay {
    NONE,
    TABS,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    SETTINGS,
    MENU
}

private enum class SearchEngine(val label: String, val queryUrl: String) {
    GOOGLE("Google", "https://www.google.com/search?q="),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q="),
    BING("Bing", "https://www.bing.com/search?q="),
    YANDEX("Yandex", "https://yandex.com/search/?text=")
}

class MainActivity : AppCompatActivity() {

    private lateinit var db: BrowserDb
    private lateinit var downloadEngine: DownloadEngine
    private lateinit var tabManager: TabManager

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var activeOverlay by mutableStateOf(BrowserOverlay.NONE)
    private var darkModeOverride by mutableStateOf<Boolean?>(null)
    private var isPersian by mutableStateOf(true)
    private var searchEngine by mutableStateOf(SearchEngine.GOOGLE)

    private val snackbarHostState = SnackbarHostState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        db = BrowserDb.getInstance(this)
        GeckoEngine.getRuntime(this)
        downloadEngine = DownloadEngine(context = this, db = db)

        tabManager = TabManager(
            context = this,
            db = db,
            onDownloadRequested = { url, fileName, mimeType ->
                if (url.isNotBlank()) {
                    downloadEngine.enqueueDownload(
                        url = url,
                        suggestedFileName = fileName,
                        mimeType = mimeType
                    )
                    showSnackbar(
                        if (isPersian) "دانلود «$fileName» به صف اضافه شد"
                        else "Queued download: $fileName"
                    )
                }
            }
        )

        handleIncomingIntent(intent)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    activeOverlay != BrowserOverlay.NONE -> activeOverlay = BrowserOverlay.NONE
                    tabManager.goBack() -> Unit
                    else -> finish()
                }
            }
        })

        setContent {
            val useDark = darkModeOverride ?: isSystemInDarkTheme()
            val colorScheme = if (useDark) {
                darkColorScheme(
                    primary = Color(0xFF60A5FA),
                    background = Color(0xFF0B1220),
                    surface = Color(0xFF111A2E),
                    surfaceVariant = Color(0xFF1B2740)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF2563EB),
                    background = Color(0xFFF3F6FB),
                    surface = Color(0xFFFFFFFF),
                    surfaceVariant = Color(0xFFE8EEF7)
                )
            }

            CompositionLocalProvider(
                LocalLayoutDirection provides if (isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                MaterialTheme(colorScheme = colorScheme) {
                    AliBrowserRoot(
                        tabManager = tabManager,
                        downloadEngine = downloadEngine,
                        db = db,
                        snackbarHostState = snackbarHostState,
                        activeOverlay = activeOverlay,
                        onOverlayChange = { activeOverlay = it },
                        onShowMessage = ::showSnackbar,
                        isPersian = isPersian,
                        onToggleLanguage = { isPersian = !isPersian },
                        isDark = useDark,
                        onToggleTheme = { darkModeOverride = !useDark },
                        searchEngine = searchEngine,
                        onSearchEngineChange = { searchEngine = it }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
        if (::tabManager.isInitialized) {
            tabManager.releaseAll()
        }
        if (::downloadEngine.isInitialized) {
            downloadEngine.release()
        }
    }

    private fun showSnackbar(message: String) {
        if (message.isBlank()) return
        uiScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.dataString?.trim().orEmpty()
            if (uri.startsWith("http://", ignoreCase = true) ||
                uri.startsWith("https://", ignoreCase = true)
            ) {
                tabManager.createTab(url = uri, select = true)
            }
        }
    }
}

@Composable
private fun AliBrowserRoot(
    tabManager: TabManager,
    downloadEngine: DownloadEngine,
    db: BrowserDb,
    snackbarHostState: SnackbarHostState,
    activeOverlay: BrowserOverlay,
    onOverlayChange: (BrowserOverlay) -> Unit,
    onShowMessage: (String) -> Unit,
    isPersian: Boolean,
    onToggleLanguage: () -> Unit,
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    searchEngine: SearchEngine,
    onSearchEngineChange: (SearchEngine) -> Unit
) {
    val tabState by tabManager.state.collectAsState()
    val downloadState by downloadEngine.state.collectAsState()
    val activeTab = tabState.activeTab
    val splitTab = tabState.splitTab
    val scope = rememberCoroutineScope()

    var isCurrentBookmarked by remember { mutableStateOf(false) }

    LaunchedEffect(activeTab?.url) {
        val url = activeTab?.url.orEmpty()
        isCurrentBookmarked = if (url.isNotBlank() && !url.startsWith("about:")) {
            db.isBookmarked(url)
        } else {
            false
        }
    }

    fun navigateInput(rawInput: String) {
        val targetId = activeTab?.id ?: return
        val resolved = resolveOmniboxInput(rawInput, searchEngine)
        if (resolved.isNotBlank()) {
            tabManager.loadUrl(targetId, resolved)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (!tabState.isFullScreen) {
                OmniboxTopBar(
                    tab = activeTab,
                    isBookmarked = isCurrentBookmarked,
                    isRtl = isPersian,
                    onSubmit = ::navigateInput,
                    onReloadOrStop = {
                        if (activeTab?.isLoading == true) tabManager.stopLoading() else tabManager.reload()
                    },
                    onToggleBookmark = {
                        val tab = activeTab ?: return@OmniboxTopBar
                        if (tab.isNewTab) return@OmniboxTopBar
                        scope.launch {
                            if (isCurrentBookmarked) {
                                val existing = db.searchBookmarks(tab.url, 5)
                                    .firstOrNull { it.url == tab.url }
                                if (existing != null) db.deleteBookmark(existing.id)
                                isCurrentBookmarked = false
                                onShowMessage(
                                    bi(isPersian, "از بوکمارک‌ها حذف شد", "Removed from bookmarks")
                                )
                            } else {
                                db.addOrUpdateBookmark(tab.title.ifBlank { tab.url }, tab.url)
                                isCurrentBookmarked = true
                                onShowMessage(
                                    bi(isPersian, "در بوکمارک‌ها ذخیره شد", "Saved to bookmarks")
                                )
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (!tabState.isFullScreen) {
                val activeDownloadCount = downloadState.records.count {
                    it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED
                }
                BrowserBottomToolbar(
                    tab = activeTab,
                    tabCount = tabState.tabs.size,
                    activeDownloadCount = activeDownloadCount,
                    isRtl = isPersian,
                    onBack = { tabManager.goBack() },
                    onForward = { tabManager.goForward() },
                    onNewTab = { tabManager.createTab(BrowserTab.NEW_TAB_URL, select = true) },
                    onOpenTabs = {
                        onOverlayChange(
                            if (activeOverlay == BrowserOverlay.TABS) BrowserOverlay.NONE else BrowserOverlay.TABS
                        )
                    },
                    onOpenDownloads = {
                        onOverlayChange(
                            if (activeOverlay == BrowserOverlay.DOWNLOADS) BrowserOverlay.NONE else BrowserOverlay.DOWNLOADS
                        )
                    },
                    onOpenMenu = {
                        onOverlayChange(
                            if (activeOverlay == BrowserOverlay.MENU) BrowserOverlay.NONE else BrowserOverlay.MENU
                        )
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (activeTab == null || activeTab.isNewTab) {
                        NewTabStartPage(
                            db = db,
                            tabState = tabState,
                            isRtl = isPersian,
                            searchEngine = searchEngine,
                            onSearch = ::navigateInput,
                            onOpenUrl = { url -> activeTab?.let { tabManager.loadUrl(it.id, url) } },
                            onRestoreClosed = { tabManager.restoreLastClosedTab() }
                        )
                    } else {
                        val session = remember(activeTab.id, activeTab.isSleeping) {
                            tabManager.getOrCreateSession(activeTab.id)
                        }
                        if (session != null) {
                            GeckoSessionHost(
                                session = session,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                if (tabState.isSplitScreen && splitTab != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = splitTab.title.ifBlank { splitTab.url },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = bi(isPersian, "بستن دوتایی ✕", "Close Split ✕"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable { tabManager.closeSplitScreen() }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        val splitSession = remember(splitTab.id, splitTab.isSleeping) {
                            tabManager.getOrCreateSession(splitTab.id)
                        }
                        if (splitSession != null) {
                            GeckoSessionHost(
                                session = splitSession,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }

            when (activeOverlay) {
                BrowserOverlay.TABS -> {
                    TabsSwitcherOverlay(
                        state = tabState,
                        isRtl = isPersian,
                        onDismiss = { onOverlayChange(BrowserOverlay.NONE) },
                        onSelectTab = {
                            tabManager.selectTab(it.id)
                            onOverlayChange(BrowserOverlay.NONE)
                        },
                        onCloseTab = { tabManager.closeTab(it.id) },
                        onNewTab = { isPrivate ->
                            tabManager.createTab(isPrivate = isPrivate, select = true)
                            onOverlayChange(BrowserOverlay.NONE)
                        },
                        onPinTab = { tabManager.togglePinTab(it.id) },
                        onMuteTab = { tabManager.toggleMuteTab(it.id) },
                        onDuplicateTab = { tabManager.duplicateTab(it.id) },
                        onSplitTab = {
                            tabManager.openInSplitScreen(it.id)
                            onOverlayChange(BrowserOverlay.NONE)
                        },
                        onRestoreClosed = {
                            tabManager.restoreLastClosedTab()
                            onOverlayChange(BrowserOverlay.NONE)
                        },
                        onSleepInactive = {
                            val count = tabManager.sleepInactiveTabs(0L)
                            onShowMessage(
                                bi(
                                    isPersian,
                                    "$count تب غیرفعال برای آزادسازی رم خوابانده شد",
                                    "Slept $count inactive tabs to free RAM"
                                )
                            )
                        }
                    )
                }

                BrowserOverlay.BOOKMARKS -> {
                    BookmarksOverlay(
                        db = db,
                        isRtl = isPersian,
                        onDismiss = { onOverlayChange(BrowserOverlay.NONE) },
                        onOpenUrl = { url ->
                            activeTab?.let { tabManager.loadUrl(it.id, url) }
                            onOverlayChange(BrowserOverlay.NONE)
                        }
                    )
                }

                BrowserOverlay.HISTORY -> {
                    HistoryOverlay(
                        db = db,
                        isRtl = isPersian,
                        onDismiss = { onOverlayChange(BrowserOverlay.NONE) },
                        onOpenUrl = { url ->
                            activeTab?.let { tabManager.loadUrl(it.id, url) }
                            onOverlayChange(BrowserOverlay.NONE)
                        }
                    )
                }

                BrowserOverlay.DOWNLOADS -> {
                    DownloadsOverlay(
                        engine = downloadEngine,
                        isRtl = isPersian,
                        onDismiss = { onOverlayChange(BrowserOverlay.NONE) },
                        onMessage = onShowMessage
                    )
                }

                BrowserOverlay.SETTINGS -> {
                    BrowserSettingsAndExtensionsOverlay(
                        db = db,
                        isRtl = isPersian,
                        onDismiss = { onOverlayChange(BrowserOverlay.NONE) },
                        onMessage = onShowMessage
                    )
                }

                BrowserOverlay.MENU -> {
                    BrowserMenuDialog(
                        activeTab = activeTab,
                        isRtl = isPersian,
                        isDark = isDark,
                        searchEngine = searchEngine,
                        onDismiss = { onOverlayChange(BrowserOverlay.NONE) },
                        onOpenBookmarks = { onOverlayChange(BrowserOverlay.BOOKMARKS) },
                        onOpenHistory = { onOverlayChange(BrowserOverlay.HISTORY) },
                        onOpenDownloads = { onOverlayChange(BrowserOverlay.DOWNLOADS) },
                        onOpenSettings = { onOverlayChange(BrowserOverlay.SETTINGS) },
                        onToggleDesktop = {
                            activeTab?.let { tabManager.toggleDesktopMode(it.id) }
                            onOverlayChange(BrowserOverlay.NONE)
                        },
                        onToggleTheme = onToggleTheme,
                        onToggleLanguage = onToggleLanguage,
                        onCycleSearchEngine = {
                            val entries = SearchEngine.entries
                            val next = entries[(searchEngine.ordinal + 1) % entries.size]
                            onSearchEngineChange(next)
                        },
                        onNewPrivateTab = {
                            tabManager.createTab(isPrivate = true, select = true)
                            onOverlayChange(BrowserOverlay.NONE)
                        }
                    )
                }

                BrowserOverlay.NONE -> Unit
            }
        }
    }
}

@Composable
private fun GeckoSessionHost(
    session: GeckoSession,
    modifier: Modifier = Modifier
) {
    var viewRef by remember { mutableStateOf<GeckoView?>(null) }

    DisposableEffect(session) {
        onDispose {
            viewRef?.let { gv ->
                if (gv.session === session) {
                    runCatching { gv.releaseSession() }
                }
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            GeckoView(ctx).apply {
                viewRef = this
                setSession(session)
            }
        },
        update = { gv ->
            viewRef = gv
            if (gv.session !== session) {
                if (gv.session != null) {
                    runCatching { gv.releaseSession() }
                }
                gv.setSession(session)
            }
        }
    )
}

@Composable
private fun OmniboxTopBar(
    tab: BrowserTab?,
    isBookmarked: Boolean,
    isRtl: Boolean,
    onSubmit: (String) -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleBookmark: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    var inputText by remember(tab?.id, tab?.url) {
        mutableStateOf(if (tab == null || tab.isNewTab) "" else tab.url)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = if (tab?.isPrivate == true) {
                        Color(0xFF4C1D95).copy(alpha = 0.25f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    },
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when {
                                tab?.isPrivate == true -> "🕵️"
                                tab?.isSecure == true -> "🔒"
                                tab?.isNewTab == false -> "🌐"
                                else -> "🔍"
                            },
                            fontSize = 14.sp
                        )

                        Box(modifier = Modifier.weight(1f)) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = bi(isRtl, "جستجو یا وارد کردن آدرس سایت...", "Search or enter URL..."),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(
                                    onGo = {
                                        focusManager.clearFocus()
                                        onSubmit(inputText)
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (tab != null && !tab.isNewTab) {
                            Text(
                                text = if (isBookmarked) "★" else "☆",
                                fontSize = 17.sp,
                                color = if (isBookmarked) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clickable(onClick = onToggleBookmark)
                                    .padding(horizontal = 2.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .clickable(onClick = onReloadOrStop)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (tab?.isLoading == true) "✕" else "↻",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (tab?.isLoading == true) {
                LinearProgressIndicator(
                    progress = { (tab.progress / 100f).coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent
                )
            }
        }
    }
}

@Composable
private fun BrowserBottomToolbar(
    tab: BrowserTab?,
    tabCount: Int,
    activeDownloadCount: Int,
    isRtl: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onNewTab: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenMenu: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ToolbarIconButton(
                label = if (isRtl) "→" else "←",
                enabled = tab?.canGoBack == true,
                onClick = onBack
            )
            ToolbarIconButton(
                label = if (isRtl) "←" else "→",
                enabled = tab?.canGoForward == true,
                onClick = onForward
            )
            ToolbarIconButton(
                label = "＋",
                enabled = true,
                onClick = onNewTab
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                modifier = Modifier
                    .size(width = 38.dp, height = 34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenTabs)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = tabCount.coerceAtMost(99).toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (activeDownloadCount > 0) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    Color.Transparent
                },
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenDownloads)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (activeDownloadCount > 0) "⬇ $activeDownloadCount" else "⬇",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (activeDownloadCount > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }
            ToolbarIconButton(
                label = "⋮",
                enabled = true,
                onClick = onOpenMenu
            )
        }
    }
}

@Composable
private fun ToolbarIconButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            }
        )
    }
}

@Composable
private fun NewTabStartPage(
    db: BrowserDb,
    tabState: TabManagerState,
    isRtl: Boolean,
    searchEngine: SearchEngine,
    onSearch: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onRestoreClosed: () -> Unit
) {
    var topSites by remember { mutableStateOf<List<HistoryEntry>>(emptyList()) }
    var searchInput by remember { mutableStateOf("") }
    var timeText by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        topSites = db.getTopSites(8)
        while (true) {
            val now = Date()
            timeText = SimpleDateFormat("HH:mm", Locale.US).format(now)
            dateText = SimpleDateFormat("EEE, dd MMM yyyy", Locale.US).format(now)
            delay(15_000L)
        }
    }

    val quickLinks = remember {
        listOf(
            "Google" to "https://www.google.com",
            "GitHub" to "https://github.com",
            "Wikipedia" to "https://www.wikipedia.org",
            "YouTube" to "https://m.youtube.com"
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = timeText.ifBlank { "Ali Browser" },
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Ali Browser · GeckoView v0.2.0",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(text = "🔍", fontSize = 16.sp)
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchInput.isEmpty()) {
                            Text(
                                text = bi(
                                    isRtl,
                                    "جستجو در ${searchEngine.label} یا وارد کردن آدرس...",
                                    "Search ${searchEngine.label} or enter URL..."
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1
                            )
                        }
                        BasicTextField(
                            value = searchInput,
                            onValueChange = { searchInput = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearch(searchInput) }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        item {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(quickLinks) { (name, url) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenUrl(url) }
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        if (tabState.closedTabs.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onRestoreClosed)
                ) {
                    Text(
                        text = bi(
                            isRtl,
                            "↩ بازیابی آخرین تب بسته‌شده: ${tabState.closedTabs.first().title.ifBlank { tabState.closedTabs.first().url }}",
                            "↩ Reopen closed tab: ${tabState.closedTabs.first().title.ifBlank { tabState.closedTabs.first().url }}"
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    )
                }
            }
        }

        if (topSites.isNotEmpty()) {
            item {
                Text(
                    text = bi(isRtl, "سایت‌های پرکاربرد", "Most Visited"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            items(topSites, key = { it.id }) { site ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenUrl(site.url) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    )
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(
                            text = site.title.ifBlank { site.url },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = site.url,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabsSwitcherOverlay(
    state: TabManagerState,
    isRtl: Boolean,
    onDismiss: () -> Unit,
    onSelectTab: (BrowserTab) -> Unit,
    onCloseTab: (BrowserTab) -> Unit,
    onNewTab: (isPrivate: Boolean) -> Unit,
    onPinTab: (BrowserTab) -> Unit,
    onMuteTab: (BrowserTab) -> Unit,
    onDuplicateTab: (BrowserTab) -> Unit,
    onSplitTab: (BrowserTab) -> Unit,
    onRestoreClosed: () -> Unit,
    onSleepInactive: () -> Unit
) {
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
                Text(
                    text = bi(isRtl, "تب‌های باز (${state.tabs.size})", "Open Tabs (${state.tabs.size})"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onDismiss) {
                    Text(bi(isRtl, "بستن", "Close"))
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Button(onClick = { onNewTab(false) }, shape = RoundedCornerShape(12.dp)) {
                        Text(bi(isRtl, "+ تب جدید", "+ New Tab"))
                    }
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF6D28D9).copy(alpha = 0.2f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onNewTab(true) }
                    ) {
                        Text(
                            text = bi(isRtl, "🕵️ ناشناس", "🕵️ Private"),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
                if (state.closedTabs.isNotEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onRestoreClosed)
                        ) {
                            Text(
                                text = bi(isRtl, "↩ بازیابی", "↩ Reopen"),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onSleepInactive)
                    ) {
                        Text(
                            text = bi(isRtl, "💤 آزادسازی رم", "💤 Sleep Tabs"),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.tabs, key = { it.id }) { tab ->
                    val isSelected = tab.id == state.activeTabId
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectTab(tab) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            }
                        ),
                        border = BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = buildString {
                                        if (tab.isPinned) append("📌 ")
                                        if (tab.isPrivate) append("🕵️ ")
                                        if (tab.isSleeping) append("💤 ")
                                        append(tab.title.ifBlank { if (tab.isNewTab) bi(isRtl, "تب جدید", "New Tab") else tab.url })
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "✕",
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .clickable { onCloseTab(tab) }
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }

                            if (!tab.isNewTab) {
                                Text(
                                    text = tab.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MiniChip(if (tab.isPinned) bi(isRtl, "برداشتن سنجاق", "Unpin") else bi(isRtl, "سنجاق", "Pin")) {
                                    onPinTab(tab)
                                }
                                MiniChip(if (tab.isMuted) bi(isRtl, "باصدا", "Unmute") else bi(isRtl, "بی‌صدا", "Mute")) {
                                    onMuteTab(tab)
                                }
                                MiniChip(bi(isRtl, "تکثیر", "Duplicate")) { onDuplicateTab(tab) }
                                if (!isSelected) {
                                    MiniChip(bi(isRtl, "Split", "Split")) { onSplitTab(tab) }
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
private fun BookmarksOverlay(
    db: BrowserDb,
    isRtl: Boolean,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var itemsList by remember { mutableStateOf<List<BookmarkEntry>>(emptyList()) }

    LaunchedEffect(Unit) {
        itemsList = db.getBookmarks()
    }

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
                Text(
                    text = bi(isRtl, "بوکمارک‌ها", "Bookmarks"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onDismiss) { Text(bi(isRtl, "بستن", "Close")) }
            }

            if (itemsList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = bi(isRtl, "هنوز بوکمارکی ذخیره نشده است.", "No bookmarks saved yet."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(itemsList, key = { it.id }) { bm ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenUrl(bm.url) },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bm.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = bm.url,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "🗑",
                                    modifier = Modifier
                                        .clickable {
                                            scope.launch {
                                                db.deleteBookmark(bm.id)
                                                itemsList = db.getBookmarks()
                                            }
                                        }
                                        .padding(6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryOverlay(
    db: BrowserDb,
    isRtl: Boolean,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var historyList by remember { mutableStateOf<List<HistoryEntry>>(emptyList()) }

    LaunchedEffect(Unit) {
        historyList = db.getRecentHistory(150)
    }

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
                Text(
                    text = bi(isRtl, "تاریخچه مرور", "History"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    if (historyList.isNotEmpty()) {
                        TextButton(onClick = {
                            scope.launch {
                                db.deleteHistorySince(0L)
                                historyList = emptyList()
                            }
                        }) {
                            Text(
                                text = bi(isRtl, "پاک کردن همه", "Clear All"),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    TextButton(onClick = onDismiss) { Text(bi(isRtl, "بستن", "Close")) }
                }
            }

            if (historyList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = bi(isRtl, "تاریخچه خالی است.", "History is empty."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(historyList, key = { it.id }) { item ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenUrl(item.url) },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.url,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "✕",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .clickable {
                                            scope.launch {
                                                db.deleteHistoryItem(item.id)
                                                historyList = db.getRecentHistory(150)
                                            }
                                        }
                                        .padding(6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserMenuDialog(
    activeTab: BrowserTab?,
    isRtl: Boolean,
    isDark: Boolean,
    searchEngine: SearchEngine,
    onDismiss: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDesktop: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onCycleSearchEngine: () -> Unit,
    onNewPrivateTab: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = "Ali Browser",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuActionRow(bi(isRtl, "🕵️ تب ناشناس جدید", "🕵️ New Private Tab"), onNewPrivateTab)
                MenuActionRow(bi(isRtl, "⬇ دانلود منیجر", "⬇ Downloads"), onOpenDownloads)
                MenuActionRow(bi(isRtl, "★ بوکمارک‌ها", "★ Bookmarks"), onOpenBookmarks)
                MenuActionRow(bi(isRtl, "🕘 تاریخچه مرور", "🕘 History"), onOpenHistory)
                MenuActionRow(bi(isRtl, "⚙ تنظیمات و افزونه‌ها", "⚙ Settings & Extensions"), onOpenSettings)
                MenuActionRow(
                    if (activeTab?.desktopMode == true) {
                        bi(isRtl, "📱 بازگشت به حالت موبایل", "📱 Switch to Mobile Site")
                    } else {
                        bi(isRtl, "🖥 نمایش نسخه دسکتاپ", "🖥 Request Desktop Site")
                    },
                    onToggleDesktop
                )
                MenuActionRow(
                    bi(isRtl, "🔎 موتور جستجو: ${searchEngine.label}", "🔎 Search Engine: ${searchEngine.label}"),
                    onCycleSearchEngine
                )
                MenuActionRow(
                    if (isDark) bi(isRtl, "☀️ تغییر به تم روشن", "☀️ Switch to Light Theme")
                    else bi(isRtl, "🌙 تغییر به تم تیره", "🌙 Switch to Dark Theme"),
                    onToggleTheme
                )
                MenuActionRow(
                    if (isRtl) "🌐 Language: English (LTR)" else "🌐 زبان: فارسی (RTL)",
                    onToggleLanguage
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(bi(isRtl, "بستن", "Close"))
            }
        }
    )
}

@Composable
private fun MenuActionRow(label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
        )
    }
}

@Composable
private fun MiniChip(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

private fun resolveOmniboxInput(raw: String, engine: SearchEngine): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("about:", ignoreCase = true)
    ) {
        return trimmed
    }
    val looksLikeDomain = !trimmed.contains(" ") && trimmed.contains(".") && !trimmed.startsWith(".")
    if (looksLikeDomain) {
        return "https://$trimmed"
    }
    return engine.queryUrl + URLEncoder.encode(trimmed, "UTF-8")
}

private fun bi(isRtl: Boolean, fa: String, en: String): String = if (isRtl) fa else en
