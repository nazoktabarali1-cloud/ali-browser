package com.ali.browser

import android.app.PictureInPictureParams
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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

private val AmoledBlack = Color(0xFF000000)
private val GlassSurface = Color(0xFF0E131D)
private val AliCyan = Color(0xFF00E5FF)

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
                primary = AliCyan,
                onPrimary = Color.Black,
                background = AmoledBlack,
                surface = GlassSurface,
                surfaceContainerHigh = Color(0xFF141B29),
                onBackground = Color(0xFFF2F4F8),
                onSurface = Color(0xFFF2F4F8),
                onSurfaceVariant = Color(0xFF9AA4B2)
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
    val hubState = remember { AliV13HubState(context) }

    val activeTabId = tabManager.activeTabId.value
    val activeTab = tabManager.tabs.find { it.id == activeTabId } ?: tabManager.tabs.firstOrNull()

    // Fallback session ensures GeckoView always has a valid GeckoSession even if TabManager didn't attach one
    val fallbackSession = remember(activeTabId) { GeckoSession() }
    val activeSession: GeckoSession = activeTab?.session ?: fallbackSession

    var currentUrl by remember(activeTabId) { mutableStateOf(activeTab?.url.orEmpty()) }
    var currentTitle by remember(activeTabId) { mutableStateOf(activeTab?.title.orEmpty()) }
    var omniboxText by remember(activeTabId, currentUrl) { mutableStateOf(currentUrl) }
    var isOmniboxFocused by remember { mutableStateOf(false) }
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

    // Fetch live search suggestions when typing in omnibox
    LaunchedEffect(omniboxText, isOmniboxFocused) {
        val q = omniboxText.trim()
        if (!isOmniboxFocused || q.isEmpty() || q.startsWith("http://", true) || q.startsWith("https://", true)) {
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
        isOmniboxFocused = false
        suggestions = emptyList()
        loadErrorText = ""
        ensureSessionOpen(activeSession)
        currentUrl = target
        omniboxText = target
        activeSession.loadUri(target)
    }

    // Attach GeckoSession listeners to the active session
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

    BackHandler(enabled = hubState.activeRoute != AliV13Route.NONE || showFindBar || isOmniboxFocused || canGoBack) {
        when {
            hubState.activeRoute != AliV13Route.NONE -> hubState.close()
            showFindBar -> {
                showFindBar = false
                findQuery = ""
                activeSession.finder.clear()
            }
            isOmniboxFocused -> {
                focusManager.clearFocus()
                isOmniboxFocused = false
                suggestions = emptyList()
            }
            canGoBack -> activeSession.goBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Chrome-style AMOLED glass toolbar
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = GlassSurface
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = {
                                currentUrl = ""
                                omniboxText = ""
                                loadErrorText = ""
                                suggestions = emptyList()
                                focusManager.clearFocus()
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Home, contentDescription = "Home", tint = Color.White, modifier = Modifier.size(20.dp))
                        }

                        // Pill Omnibox
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFF1A2233))
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (currentUrl.startsWith("https://", true)) Icons.Default.Lock else Icons.Default.Search,
                                contentDescription = null,
                                tint = if (currentUrl.startsWith("https://", true)) AliCyan else Color(0xFF9AA4B2),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                BasicTextField(
                                    value = omniboxText,
                                    onValueChange = { omniboxText = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                                    cursorBrush = SolidColor(AliCyan),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(onGo = { navigateTo(omniboxText) }),
                                    modifier = Modifier
                                        .weight(1f)
                                        .onFocusChanged { isOmniboxFocused = it.isFocused },
                                    decorationBox = { inner ->
                                        if (omniboxText.isEmpty()) {
                                            Text(
                                                text = if (isPersian) "جستجو یا آدرس سایت..." else "Search or type URL...",
                                                color = Color(0xFF7B8594),
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        inner()
                                    }
                                )
                            }
                            if (isOmniboxFocused && omniboxText.isNotEmpty()) {
                                IconButton(
                                    onClick = { omniboxText = ""; suggestions = emptyList() },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color(0xFF9AA4B2), modifier = Modifier.size(16.dp))
                                }
                            } else {
                                VoiceSearchIconButton(isPersian = isPersian) { spoken ->
                                    navigateTo(spoken)
                                }
                            }
                        }

                        // Tab count button -> opens ChromeStyleTabSwitcher
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable { hubState.open(AliV13Route.TAB_SWITCHER) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${tabManager.tabs.size}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (activeTab?.isIncognito == true) Color(0xFFB388FF) else AliCyan
                            )
                        }

                        // 3-dot Menu -> opens ChromeStyleMenuSheet
                        IconButton(
                            onClick = { hubState.showChromeMenu = true },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = Color.White)
                        }
                    }

                    if (progress in 1..99) {
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = AliCyan,
                            trackColor = Color.Transparent
                        )
                    }
                }
            }

            // Live Search Suggestions Dropdown
            if (isOmniboxFocused && suggestions.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF0E1420),
                    tonalElevation = 8.dp
                ) {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                        items(suggestions) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { navigateTo(item) }
                                    .padding(horizontal = 16.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, tint = AliCyan, modifier = Modifier.size(16.dp))
                                Text(
                                    text = item,
                                    color = Color(0xFFF2F4F8),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { omniboxText = item },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.NorthWest, contentDescription = "Fill", tint = Color(0xFF9AA4B2), modifier = Modifier.size(15.dp))
                                }
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                        }
                    }
                }
            }

            // Optional Find-in-page bar
            if (showFindBar) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF141A26))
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

            // Main Web Content / Start Page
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
                    StartPageView(
                        isPersian = isPersian,
                        onOpenUrl = { navigateTo(it) },
                        onOpenHub = { hubState.open(AliV13Route.TOOLS_HUB) }
                    )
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

@Composable
private fun StartPageView(
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onOpenHub: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Ali Browser",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = AliCyan
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (isPersian) "نسخه‌ی ۱.۳ • AMOLED Glass Edition" else "v1.3 • AMOLED Glass Edition",
            fontSize = 13.sp,
            color = Color(0xFF9AA4B2)
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                "Google" to "https://www.google.com",
                "GitHub" to "https://github.com",
                "YouTube" to "https://www.youtube.com"
            ).forEach { (label, url) ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = GlassSurface,
                    modifier = Modifier.clickable { onOpenUrl(url) }
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        OutlinedButton(onClick = onOpenHub, shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isPersian) "باز کردن مرکز ابزارها" else "Open Tools Hub")
        }
    }
}
