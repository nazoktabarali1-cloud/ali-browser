package com.ali.browser

import android.app.PictureInPictureParams
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebRequestError
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var geckoRuntime: GeckoRuntime
    private lateinit var db: BrowserDb
    private lateinit var tabManager: TabManager
    private lateinit var passwordVault: PasswordVault
    private lateinit var downloadEngine: DownloadEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        geckoRuntime = GeckoRuntime.create(this)
        BrowserWebExtensionBridge.installOrApplyBlocker(
            context = this,
            runtime = geckoRuntime,
            enabled = true
        )

        db = BrowserDb(this)
        tabManager = TabManager(this, db)
        passwordVault = PasswordVault(this)
        downloadEngine = DownloadEngine(this, db)

        val initialUrl = intent?.dataString?.takeIf { it.startsWith("http", true) }
        if (tabManager.tabs.isEmpty()) {
            tabManager.createTab(url = initialUrl ?: "", isIncognito = false)
        } else if (initialUrl != null) {
            tabManager.createTab(url = initialUrl, isIncognito = false)
        }

        setContent {
            val isPersian = true
            val colorScheme = darkColorScheme(
                primary = AliProTheme.Cyan,
                onPrimary = Color.Black,
                background = AliProTheme.Black,
                surface = AliProTheme.GlassBase,
                surfaceContainerHigh = AliProTheme.GlassElevated,
                onBackground = AliProTheme.TextPrimary,
                onSurface = AliProTheme.TextPrimary,
                onSurfaceVariant = AliProTheme.TextSecondary
            )

            CompositionLocalProvider(
                LocalLayoutDirection provides if (isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                MaterialTheme(colorScheme = colorScheme) {
                    AliBrowserRootScreen(
                        activity = this,
                        geckoRuntime = geckoRuntime,
                        db = db,
                        tabManager = tabManager,
                        passwordVault = passwordVault,
                        downloadEngine = downloadEngine,
                        isPersian = isPersian
                    )
                }
            }
        }
    }
}

private suspend fun fetchGoogleSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
    runCatching {
        val url = URL("https://suggestqueries.google.com/complete/search?client=firefox&hl=fa&q=${Uri.encode(query)}")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 4000
            setRequestProperty("User-Agent", "Mozilla/5.0")
        }
        try {
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONArray(text).optJSONArray(1) ?: return@runCatching emptyList()
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }.take(6)
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(emptyList())
}

@Composable
private fun AliBrowserRootScreen(
    activity: ComponentActivity,
    geckoRuntime: GeckoRuntime,
    db: BrowserDb,
    tabManager: TabManager,
    passwordVault: PasswordVault,
    downloadEngine: DownloadEngine,
    isPersian: Boolean
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val omniboxFocusRequester = remember { FocusRequester() }
    val hubState = remember { AliV13HubState(context) }

    val activeTabId = tabManager.activeTabId.value
    val activeTab = tabManager.tabs.find { it.id == activeTabId } ?: tabManager.tabs.firstOrNull()
    val isIncognito = activeTab?.isIncognito == true

    // Fallback session ensures GeckoView always has a valid GeckoSession even if TabManager didn't attach one
    val fallbackSession = remember(activeTabId) { GeckoSession() }
    val activeSession: GeckoSession = activeTab?.session ?: fallbackSession

    var currentUrl by remember(activeTabId) { mutableStateOf(activeTab?.url.orEmpty()) }
    var currentTitle by remember(activeTabId) { mutableStateOf(activeTab?.title.orEmpty()) }
    var omniboxText by remember(activeTabId, currentUrl) { mutableStateOf(currentUrl) }
    var showOmniboxOverlay by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }
    var isDesktopMode by remember { mutableStateOf(false) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var loadErrorText by remember { mutableStateOf("") }
    var isBookmarked by remember(currentUrl) {
        mutableStateOf(
            currentUrl.isNotBlank() && runCatching {
                db.getAllBookmarks().any { it.url == currentUrl }
            }.getOrDefault(false)
        )
    }

    val thumbnails = remember { mutableStateMapOf<String, Bitmap>() }

    val displayHost = remember(currentUrl) {
        if (currentUrl.isBlank()) ""
        else runCatching { Uri.parse(currentUrl).host?.removePrefix("www.") ?: currentUrl }.getOrDefault(currentUrl)
    }

    fun resolveInputUrl(raw: String): String {
        val text = raw.trim()
        if (text.isBlank()) return ""
        return when {
            text.startsWith("!yt ", true) -> "https://www.youtube.com/results?search_query=${Uri.encode(text.drop(4))}"
            text.startsWith("!gh ", true) -> "https://github.com/search?q=${Uri.encode(text.drop(4))}"
            text.startsWith("!fa ", true) -> "https://fa.wikipedia.org/wiki/Special:Search?search=${Uri.encode(text.drop(4))}"
            text.startsWith("!tr ", true) -> "https://translate.google.com/?sl=auto&tl=fa&text=${Uri.encode(text.drop(4))}"
            text.startsWith("http://", true) || text.startsWith("https://", true) -> text
            !text.contains(" ") && text.contains(".") -> "https://$text"
            else -> "https://www.google.com/search?q=${Uri.encode(text)}"
        }
    }

    fun ensureSessionOpen(session: GeckoSession) {
        if (!session.isOpen) {
            try {
                session.open(geckoRuntime)
            } catch (e: Exception) {
                Toast.makeText(context, "Session open error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
        runCatching { session.setActive(true) }
    }

    fun navigateTo(raw: String) {
        val target = resolveInputUrl(raw)
        if (target.isBlank()) return
        focusManager.clearFocus()
        showOmniboxOverlay = false
        suggestions = emptyList()
        loadErrorText = ""
        ensureSessionOpen(activeSession)
        currentUrl = target
        omniboxText = target
        activeSession.loadUri(target)
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) navigateTo(spoken)
    }

    fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (isPersian) "fa-IR" else Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, if (isPersian) "صحبت کنید..." else "Speak to search...")
        }
        runCatching { voiceLauncher.launch(intent) }
    }

    // Live Google + local search suggestions
    LaunchedEffect(omniboxText, showOmniboxOverlay) {
        val q = omniboxText.trim()
        if (!showOmniboxOverlay || q.isEmpty() || q.startsWith("http://", true) || q.startsWith("https://", true)) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(220)
        val localMatches = runCatching {
            val bm = db.searchBookmarks(q).map { it.title.ifBlank { it.url } }
            val hi = db.searchHistory(q).map { it.title.ifBlank { it.url } }
            (bm + hi).distinct().take(3)
        }.getOrDefault(emptyList())
        val remote = fetchGoogleSuggestions(q)
        suggestions = (localMatches + remote).distinct().take(7)
    }

    LaunchedEffect(showOmniboxOverlay) {
        if (showOmniboxOverlay) {
            delay(80)
            runCatching { omniboxFocusRequester.requestFocus() }
        }
    }

    // Attach GeckoSession listeners
    DisposableEffect(activeSession) {
        ensureSessionOpen(activeSession)
        activeSession.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(s: GeckoSession, url: String) {
                currentUrl = url
                omniboxText = url
                loadErrorText = ""
                progress = 10
            }

            override fun onPageStop(s: GeckoSession, success: Boolean) {
                progress = 0
            }

            override fun onProgressChange(s: GeckoSession, p: Int) {
                progress = if (p in 1..99) p else 0
            }
        }

        activeSession.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(s: GeckoSession, title: String?) {
                currentTitle = title.orEmpty()
            }
        }

        activeSession.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(s: GeckoSession, value: Boolean) {
                canGoBack = value
            }

            override fun onCanGoForward(s: GeckoSession, value: Boolean) {
                canGoForward = value
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String>? {
                loadErrorText = "Error (${error.code}): ${uri.orEmpty()}"
                Toast.makeText(context, loadErrorText, Toast.LENGTH_LONG).show()
                return null
            }
        }
        onDispose { }
    }

    BackHandler(enabled = hubState.activeRoute != AliV13Route.NONE || showOmniboxOverlay || showFindBar || canGoBack) {
        when {
            hubState.activeRoute != AliV13Route.NONE -> hubState.close()
            showOmniboxOverlay -> {
                showOmniboxOverlay = false
                suggestions = emptyList()
                focusManager.clearFocus()
            }
            showFindBar -> {
                showFindBar = false
                findQuery = ""
                activeSession.finder.clear()
            }
            canGoBack -> activeSession.goBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AliProTheme.Black)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Optional Find-in-page bar
            if (showFindBar) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AliProTheme.GlassElevated)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = findQuery,
                        onValueChange = {
                            findQuery = it
                            if (it.isNotBlank()) activeSession.finder.find(it, 0)
                            else activeSession.finder.clear()
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text(if (isPersian) "جستجو در صفحه..." else "Find in page...") }
                    )
                    IconButton(onClick = {
                        if (findQuery.isNotBlank()) activeSession.finder.find(findQuery, GeckoSession.FINDER_FIND_BACKWARDS)
                    }) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Prev") }
                    IconButton(onClick = {
                        if (findQuery.isNotBlank()) activeSession.finder.find(findQuery, 0)
                    }) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next") }
                    IconButton(onClick = {
                        showFindBar = false
                        findQuery = ""
                        activeSession.finder.clear()
                    }) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            // Pull-to-refresh strip
            PullToRefreshStrip(onRefresh = { activeSession.reload() })

            // QuickFill password banner
            QuickFillBanner(
                currentUrl = currentUrl,
                vault = passwordVault,
                session = activeSession,
                isPersian = isPersian
            )

            // Video speed + PiP quick bar
            if (hubState.showVideoSpeedBar) {
                VideoSpeedQuickBar(
                    session = activeSession,
                    onEnterPip = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            runCatching {
                                val params = PictureInPictureParams.Builder()
                                    .setAspectRatio(Rational(16, 9))
                                    .build()
                                activity.enterPictureInPictureMode(params)
                            }
                        }
                    }
                )
            }

            if (loadErrorText.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF3A1218)
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = loadErrorText,
                            color = Color(0xFFFF8A80),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Main Web Content + Pro Start Page
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        GeckoView(ctx).apply {
                            setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW)
                            coverUntilFirstPaint(android.graphics.Color.BLACK)
                            ensureSessionOpen(activeSession)
                            setSession(activeSession)
                        }
                    },
                    update = { view ->
                        if (view.session != activeSession) {
                            ensureSessionOpen(activeSession)
                            view.setSession(activeSession)
                        }
                    }
                )

                if (currentUrl.isBlank()) {
                    AliProStartPage(
                        isPersian = isPersian,
                        isIncognito = isIncognito,
                        onSearchTap = {
                            omniboxText = ""
                            showOmniboxOverlay = true
                        },
                        onVoiceTap = { startVoiceSearch() },
                        onOpenUrl = { navigateTo(it) },
                        onOpenIncognito = { tabManager.createTab(url = "", isIncognito = true) },
                        onOpenBookmarks = { hubState.open(AliV13Route.POWER_SUITE) },
                        onOpenSnapshots = { hubState.open(AliV13Route.SESSION_SNAPSHOTS) },
                        onOpenToolsHub = { hubState.open(AliV13Route.TOOLS_HUB) }
                    )
                }
            }

            // Floating AMOLED glass bottom address bar (thumb-friendly)
            AliProFloatingBottomBar(
                displayHost = displayHost,
                isSecure = currentUrl.startsWith("https://", true),
                isIncognito = isIncognito,
                tabCount = tabManager.tabs.size,
                progress = progress,
                onUrlTap = {
                    omniboxText = currentUrl
                    showOmniboxOverlay = true
                },
                onReload = {
                    if (currentUrl.isBlank()) hubState.open(AliV13Route.TOOLS_HUB)
                    else activeSession.reload()
                },
                onOpenTabs = { hubState.open(AliV13Route.TAB_SWITCHER) },
                onOpenMenu = { hubState.showChromeMenu = true }
            )
        }

        // Fullscreen Omnibox Search Overlay with Chrome Current Page Row & Live Suggestions
        if (showOmniboxOverlay) {
            Surface(modifier = Modifier.fillMaxSize(), color = AliProTheme.Black) {
                Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AliGlassIconButton(
                            icon = Icons.Default.ArrowForward,
                            contentDescription = "Back",
                            size = 38.dp,
                            onClick = {
                                showOmniboxOverlay = false
                                suggestions = emptyList()
                                focusManager.clearFocus()
                            }
                        )
                        AliGlassContainer(
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(23.dp),
                            highlighted = true
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    BasicTextField(
                                        value = omniboxText,
                                        onValueChange = { omniboxText = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = AliProTheme.TextPrimary, fontSize = 14.sp),
                                        cursorBrush = SolidColor(AliProTheme.Cyan),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                        keyboardActions = KeyboardActions(onGo = { navigateTo(omniboxText) }),
                                        modifier = Modifier.weight(1f).focusRequester(omniboxFocusRequester),
                                        decorationBox = { inner ->
                                            if (omniboxText.isEmpty()) {
                                                Text(
                                                    text = if (isPersian) "جستجو یا آدرس سایت..." else "Search or type URL...",
                                                    color = AliProTheme.TextSecondary,
                                                    fontSize = 14.sp
                                                )
                                            }
                                            inner()
                                        }
                                    )
                                }
                                if (omniboxText.isNotEmpty()) {
                                    IconButton(
                                        onClick = { omniboxText = ""; suggestions = emptyList() },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = AliProTheme.TextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                } else {
                                    VoiceSearchIconButton(isPersian = isPersian) { spoken ->
                                        navigateTo(spoken)
                                    }
                                }
                            }
                        }
                    }

                    if (currentUrl.isNotBlank()) {
                        ChromeCurrentPageActionRow(
                            title = currentTitle,
                            url = currentUrl,
                            isPersian = isPersian,
                            onEditUrl = { omniboxText = currentUrl }
                        )
                    }

                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        items(suggestions) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { navigateTo(item) }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, tint = AliProTheme.Cyan, modifier = Modifier.size(18.dp))
                                Text(
                                    text = item,
                                    color = AliProTheme.TextPrimary,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { omniboxText = item },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.NorthWest, contentDescription = "Fill", tint = AliProTheme.TextSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                        }
                    }
                }
            }
        }

        // All connected v1.3 modules & Chrome-style overlays
        AliV13OverlayHost(
            hubState = hubState,
            db = db,
            tabManager = tabManager,
            passwordVault = passwordVault,
            downloadEngine = downloadEngine,
            activeSession = activeSession,
            currentUrl = currentUrl,
            currentTitle = currentTitle,
            thumbnails = thumbnails,
            isPersian = isPersian,
            canGoForward = canGoForward,
            isBookmarked = isBookmarked,
            isDesktopMode = isDesktopMode,
            onOpenUrl = { navigateTo(it) },
            onSelectTab = { id ->
                tabManager.selectTab(id)
                val t = tabManager.tabs.find { it.id == id }
                currentUrl = t?.url.orEmpty()
                omniboxText = currentUrl
                currentTitle = t?.title.orEmpty()
                t?.session?.let { ensureSessionOpen(it) }
            },
            onCloseTab = { tabManager.closeTab(it) },
            onNewTab = { incognito -> tabManager.createTab(url = "", isIncognito = incognito) },
            onCloseAllTabs = { incognito ->
                tabManager.tabs.filter { it.isIncognito == incognito }.forEach { tabManager.closeTab(it.id) }
            },
            onForward = { activeSession.goForward() },
            onToggleBookmark = {
                if (currentUrl.isNotBlank()) {
                    runCatching {
                        if (isBookmarked) {
                            db.getAllBookmarks().find { it.url == currentUrl }?.let { db.deleteBookmark(it.id) }
                            isBookmarked = false
                            Toast.makeText(context, if (isPersian) "بوکمارک حذف شد" else "Bookmark removed", Toast.LENGTH_SHORT).show()
                        } else {
                            db.addBookmark(currentTitle.ifBlank { currentUrl }, currentUrl)
                            isBookmarked = true
                            Toast.makeText(context, if (isPersian) "به بوکمارک اضافه شد" else "Bookmarked", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onDownloadPage = {
                if (currentUrl.startsWith("http", true)) {
                    downloadEngine.enqueue(currentUrl)
                    Toast.makeText(context, if (isPersian) "در صف دانلود قرار گرفت" else "Added to downloads", Toast.LENGTH_SHORT).show()
                }
            },
            onReload = { activeSession.reload() },
            onOpenHistory = { hubState.open(AliV13Route.POWER_SUITE) },
            onOpenDownloads = { hubState.open(AliV13Route.POWER_SUITE) },
            onOpenBookmarks = { hubState.open(AliV13Route.POWER_SUITE) },
            onOpenPasswords = { hubState.open(AliV13Route.POWER_SUITE) },
            onShare = {
                if (currentUrl.isNotBlank()) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, currentUrl)
                    }
                    runCatching { context.startActivity(Intent.createChooser(shareIntent, null)) }
                }
            },
            onFindInPage = { showFindBar = true },
            onToggleDesktop = {
                isDesktopMode = !isDesktopMode
                activeSession.settings.userAgentMode = if (isDesktopMode) {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                }
                activeSession.reload()
            },
            onOpenSettings = { hubState.open(AliV13Route.TOOLS_HUB) }
        )
    }
}
