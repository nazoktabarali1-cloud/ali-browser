package com.ali.browser

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.mozilla.geckoview.GeckoSession

enum class AliV13Route {
    NONE,
    TOOLS_HUB,
    TAB_SWITCHER,
    TAB_GROUPS,
    POWER_SUITE,
    MEGA_LAB,
    ULTRA_LAB,
    PRO_TOOLBOX,
    SMART_KIT,
    DEV_FINANCE_KIT,
    DAILY_UTILITY_KIT,
    EXTRA_UTILITIES_KIT,
    PRODUCTIVITY_KIT,
    SSL_CHAIN,
    HAR_ANALYZER,
    LAN_SERVER,
    JS_CONSOLE,
    SMART_TEXT,
    SITE_NOTES,
    SESSION_SNAPSHOTS
}

class AliV13HubState(context: Context) {
    var activeRoute by mutableStateOf(AliV13Route.NONE)
    var showChromeMenu by mutableStateOf(false)
    var showVideoSpeedBar by mutableStateOf(false)
    var pendingSaveLogin by mutableStateOf<Triple<String, String, String>?>(null)

    val tabGroupsStore = TabGroupsStore(context)
    val siteNotesStore = PerSiteNotesStore(context)
    val sessionSnapshotStore = SessionSnapshotStore(context)

    fun open(route: AliV13Route) { activeRoute = route }
    fun close() { activeRoute = AliV13Route.NONE }
}

private data class HubShortcut(
    val route: AliV13Route,
    val titleFa: String,
    val titleEn: String,
    val icon: ImageVector,
    val tint: Color = AliProTheme.Cyan
)

@Composable
fun AliV13OverlayHost(
    hubState: AliV13HubState,
    db: BrowserDb,
    tabManager: TabManager,
    passwordVault: PasswordVault,
    downloadEngine: DownloadEngine,
    activeSession: GeckoSession?,
    currentUrl: String,
    currentTitle: String,
    thumbnails: Map<String, Bitmap>,
    isPersian: Boolean,
    canGoForward: Boolean,
    isBookmarked: Boolean,
    isDesktopMode: Boolean,
    onOpenUrl: (String) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onCloseAllTabs: (Boolean) -> Unit,
    onForward: () -> Unit,
    onToggleBookmark: () -> Unit,
    onDownloadPage: () -> Unit,
    onReload: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenPasswords: () -> Unit,
    onShare: () -> Unit,
    onFindInPage: () -> Unit,
    onToggleDesktop: () -> Unit,
    onOpenSettings: () -> Unit
) {
    // 1. Chrome-style 3-dot Menu Sheet
    if (hubState.showChromeMenu) {
        ChromeStyleMenuSheet(
            isPersian = isPersian,
            canGoForward = canGoForward,
            isBookmarked = isBookmarked,
            isDesktopMode = isDesktopMode,
            callbacks = ChromeMenuCallbacks(
                onForward = onForward,
                onToggleBookmark = onToggleBookmark,
                onDownloadPage = onDownloadPage,
                onSiteInfo = { hubState.open(AliV13Route.SSL_CHAIN) },
                onReload = onReload,
                onNewTab = { onNewTab(false) },
                onNewIncognito = { onNewTab(true) },
                onOpenHistory = onOpenHistory,
                onOpenDownloads = onOpenDownloads,
                onOpenBookmarks = onOpenBookmarks,
                onOpenPasswords = onOpenPasswords,
                onOpenRecentTabs = { hubState.open(AliV13Route.SESSION_SNAPSHOTS) },
                onShare = onShare,
                onFindInPage = onFindInPage,
                onToggleDesktop = onToggleDesktop,
                onOpenToolsHub = { hubState.open(AliV13Route.TOOLS_HUB) },
                onOpenSettings = onOpenSettings,
                onDismiss = { hubState.showChromeMenu = false }
            )
        )
    }

    // 2. Save Password Prompt Dialog
    hubState.pendingSaveLogin?.let { (site, user, pass) ->
        SavePasswordPromptDialog(
            initialSite = site,
            initialUser = user,
            initialPass = pass,
            vault = passwordVault,
            isPersian = isPersian,
            onDismiss = { hubState.pendingSaveLogin = null }
        )
    }

    // 3. Fullscreen Connected Module Overlays
    when (hubState.activeRoute) {
        AliV13Route.NONE -> Unit

        AliV13Route.TOOLS_HUB -> AliV13ToolsHubScreen(
            isPersian = isPersian,
            onSelectRoute = { hubState.open(it) },
            onToggleVideoBar = {
                hubState.showVideoSpeedBar = !hubState.showVideoSpeedBar
                hubState.close()
            },
            onClose = { hubState.close() }
        )

        AliV13Route.TAB_SWITCHER -> ChromeStyleTabSwitcher(
            tabs = tabManager.tabs,
            activeTabId = tabManager.activeTabId.value,
            thumbnails = thumbnails,
            isPersian = isPersian,
            onSelectTab = onSelectTab,
            onCloseTab = onCloseTab,
            onNewTab = onNewTab,
            onOpenGroups = { hubState.open(AliV13Route.TAB_GROUPS) },
            onCloseAllInCurrentMode = onCloseAllTabs,
            onDismiss = { hubState.close() }
        )

        AliV13Route.TAB_GROUPS -> TabGroupsOverlay(
            store = hubState.tabGroupsStore,
            tabManager = tabManager,
            isPersian = isPersian,
            onSelectTab = onSelectTab,
            onClose = { hubState.close() }
        )

        AliV13Route.POWER_SUITE -> ChromePowerSuiteOverlay(
            db = db,
            tabManager = tabManager,
            passwordVault = passwordVault,
            downloadEngine = downloadEngine,
            isPersian = isPersian,
            onOpenUrl = onOpenUrl,
            onSelectTab = onSelectTab,
            onClose = { hubState.close() }
        )

        AliV13Route.MEGA_LAB -> ChromeMegaLabOverlay(
            currentUrl = currentUrl,
            isPersian = isPersian,
            onOpenUrl = onOpenUrl,
            onClose = { hubState.close() }
        )

        AliV13Route.ULTRA_LAB -> ChromeUltraLabOverlay(
            isPersian = isPersian,
            onClose = { hubState.close() }
        )

        AliV13Route.PRO_TOOLBOX -> ChromeProToolboxOverlay(
            currentUrl = currentUrl,
            db = db,
            isPersian = isPersian,
            onOpenUrl = onOpenUrl,
            onClose = { hubState.close() }
        )

        AliV13Route.SMART_KIT -> ChromeSmartKitOverlay(
            isPersian = isPersian,
            onOpenUrl = onOpenUrl,
            onClose = { hubState.close() }
        )

        AliV13Route.DEV_FINANCE_KIT -> ChromeDevFinanceKitOverlay(
            isPersian = isPersian,
            onClose = { hubState.close() }
        )

        AliV13Route.DAILY_UTILITY_KIT -> ChromeDailyUtilityKitOverlay(
            currentUrl = currentUrl,
            isPersian = isPersian,
            onOpenUrl = onOpenUrl,
            onClose = { hubState.close() }
        )

        AliV13Route.EXTRA_UTILITIES_KIT -> ChromeExtraUtilitiesKitOverlay(
            isPersian = isPersian,
            onClose = { hubState.close() }
        )

        AliV13Route.PRODUCTIVITY_KIT -> ChromeProductivityKitOverlay(
            isPersian = isPersian,
            onClose = { hubState.close() }
        )

        AliV13Route.SSL_CHAIN -> SslCertChainOverlay(
            currentUrl = currentUrl,
            isPersian = isPersian,
            onClose = { hubState.close() }
        )

        AliV13Route.HAR_ANALYZER -> HarWaterfallOverlay(
            currentUrl = currentUrl,
            isPersian = isPersian,
            onClose = { hubState.close() }
        )

        AliV13Route.LAN_SERVER -> LocalLanServerOverlay(
            isPersian = isPersian,
            onClose = { hubState.close() }
        )

        AliV13Route.JS_CONSOLE -> JsConsoleStorageLabOverlay(
            session = activeSession,
            isPersian = isPersian,
            onClose = { hubState.close() }
        )

        AliV13Route.SMART_TEXT -> SmartTextToolsOverlay(
            isPersian = isPersian,
            onOpenUrl = onOpenUrl,
            onClose = { hubState.close() }
        )

        AliV13Route.SITE_NOTES -> PerSiteNotesOverlay(
            store = hubState.siteNotesStore,
            currentUrl = currentUrl,
            isPersian = isPersian,
            onOpenHost = onOpenUrl,
            onClose = { hubState.close() }
        )

        AliV13Route.SESSION_SNAPSHOTS -> SessionSnapshotOverlay(
            store = hubState.sessionSnapshotStore,
            tabManager = tabManager,
            isPersian = isPersian,
            onClose = { hubState.close() }
        )
    }
}

@Composable
private fun AliV13ToolsHubScreen(
    isPersian: Boolean,
    onSelectRoute: (AliV13Route) -> Unit,
    onToggleVideoBar: () -> Unit,
    onClose: () -> Unit
) {
    val shortcuts = remember {
        listOf(
            HubShortcut(AliV13Route.POWER_SUITE, "پاور سوئیت (۵)", "Power Suite (5)", Icons.Default.AutoAwesome),
            HubShortcut(AliV13Route.MEGA_LAB, "مگا لب (۱۰)", "Mega Lab (10)", Icons.Default.Science),
            HubShortcut(AliV13Route.ULTRA_LAB, "اولترا لب (۱۰)", "Ultra Lab (10)", Icons.Default.Memory),
            HubShortcut(AliV13Route.PRO_TOOLBOX, "جعبه‌ابزار حرفه‌ای (۸)", "Pro Toolbox (8)", Icons.Default.Build, AliProTheme.Emerald),
            HubShortcut(AliV13Route.SMART_KIT, "ابزار هوشمند (۶)", "Smart Kit (6)", Icons.Default.Widgets),
            HubShortcut(AliV13Route.DEV_FINANCE_KIT, "تحلیل و محاسبات (۶)", "Analytics & Calc (6)", Icons.Default.Insights, AliProTheme.Violet),
            HubShortcut(AliV13Route.DAILY_UTILITY_KIT, "کاربردی روزمره (۶)", "Daily Utility (6)", Icons.Default.Handyman, AliProTheme.Amber),
            HubShortcut(AliV13Route.EXTRA_UTILITIES_KIT, "تکمیلی (۶)", "Extra Utilities (6)", Icons.Default.Extension),
            HubShortcut(AliV13Route.PRODUCTIVITY_KIT, "بهره‌وری و دانشجویی (۶)", "Productivity (6)", Icons.Default.Checklist, AliProTheme.Emerald),
            HubShortcut(AliV13Route.TAB_GROUPS, "گروه‌های تب", "Tab Groups", Icons.Default.Tab),
            HubShortcut(AliV13Route.SESSION_SNAPSHOTS, "اسنپ‌شات نشست", "Snapshots", Icons.Default.Restore, AliProTheme.Amber),
            HubShortcut(AliV13Route.SSL_CHAIN, "زنجیره SSL", "SSL Chain", Icons.Default.Security, AliProTheme.Emerald),
            HubShortcut(AliV13Route.HAR_ANALYZER, "تحلیل HAR", "HAR Waterfall", Icons.Default.Timeline),
            HubShortcut(AliV13Route.LAN_SERVER, "سرور LAN", "LAN Server", Icons.Default.WifiTethering, AliProTheme.Amber),
            HubShortcut(AliV13Route.JS_CONSOLE, "کنسول JS", "JS Console", Icons.Default.Terminal),
            HubShortcut(AliV13Route.SMART_TEXT, "ابزار متن", "Smart Text", Icons.Default.TextFields),
            HubShortcut(AliV13Route.SITE_NOTES, "یادداشت سایت", "Site Notes", Icons.Default.NoteAlt, AliProTheme.Violet)
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = AliProTheme.Black) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isPersian) "مرکز ابزارهای Ali Browser v1.3" else "Ali Browser v1.3 Hub",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = AliProTheme.TextPrimary
                )
                AliGlassIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "Close",
                    size = 36.dp,
                    onClick = onClose
                )
            }

            AliGlassContainer(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                highlighted = true,
                onClick = onToggleVideoBar
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Speed, contentDescription = null, tint = AliProTheme.Cyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isPersian) "نمایش / مخفی کردن نوار سرعت ویدیو و PiP" else "Toggle Video Speed & PiP Bar",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = AliProTheme.TextPrimary
                    )
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(shortcuts, key = { it.route.name }) { item ->
                    AliGlassContainer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp),
                        shape = RoundedCornerShape(18.dp),
                        onClick = { onSelectRoute(item.route) }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(10.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(item.icon, contentDescription = null, tint = item.tint, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (isPersian) item.titleFa else item.titleEn,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                color = AliProTheme.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}
