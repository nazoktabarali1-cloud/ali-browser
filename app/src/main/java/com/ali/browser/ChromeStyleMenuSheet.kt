package com.ali.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class ChromeMenuCallbacks(
    val onForward: () -> Unit,
    val onToggleBookmark: () -> Unit,
    val onDownloadPage: () -> Unit,
    val onSiteInfo: () -> Unit,
    val onReload: () -> Unit,
    val onNewTab: () -> Unit,
    val onNewIncognito: () -> Unit,
    val onOpenHistory: () -> Unit,
    val onOpenDownloads: () -> Unit,
    val onOpenBookmarks: () -> Unit,
    val onOpenPasswords: () -> Unit,
    val onOpenRecentTabs: () -> Unit,
    val onShare: () -> Unit,
    val onFindInPage: () -> Unit,
    val onToggleDesktop: () -> Unit,
    val onOpenToolsHub: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onDismiss: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChromeStyleMenuSheet(
    isPersian: Boolean,
    canGoForward: Boolean,
    isBookmarked: Boolean,
    isDesktopMode: Boolean,
    callbacks: ChromeMenuCallbacks
) {
    ModalBottomSheet(
        onDismissRequest = callbacks.onDismiss,
        containerColor = Color(0xFF0E1117),
        contentColor = Color(0xFFF2F4F8),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            // Top Chrome-style quick action icon row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { callbacks.onForward(); callbacks.onDismiss() },
                    enabled = canGoForward
                ) {
                    Icon(Icons.Default.ArrowForward, contentDescription = "Forward")
                }
                IconButton(onClick = { callbacks.onToggleBookmark(); callbacks.onDismiss() }) {
                    Icon(
                        if (isBookmarked) Icons.Default.Star else Icons.Default.StarOutline,
                        contentDescription = "Bookmark",
                        tint = if (isBookmarked) Color(0xFF00E5FF) else Color.White
                    )
                }
                IconButton(onClick = { callbacks.onDownloadPage(); callbacks.onDismiss() }) {
                    Icon(Icons.Default.Download, contentDescription = "Download")
                }
                IconButton(onClick = { callbacks.onSiteInfo(); callbacks.onDismiss() }) {
                    Icon(Icons.Default.Info, contentDescription = "Site Info")
                }
                IconButton(onClick = { callbacks.onReload(); callbacks.onDismiss() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reload")
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 6.dp))

            ChromeMenuRow(
                icon = Icons.Default.AddBox,
                label = if (isPersian) "تب جدید" else "New tab",
                onClick = { callbacks.onNewTab(); callbacks.onDismiss() }
            )
            ChromeMenuRow(
                icon = Icons.Default.VisibilityOff,
                label = if (isPersian) "تب ناشناس جدید" else "New Incognito tab",
                onClick = { callbacks.onNewIncognito(); callbacks.onDismiss() }
            )

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 6.dp))

            ChromeMenuRow(
                icon = Icons.Default.History,
                label = if (isPersian) "تاریخچه" else "History",
                onClick = { callbacks.onOpenHistory(); callbacks.onDismiss() }
            )
            ChromeMenuRow(
                icon = Icons.Default.DownloadForOffline,
                label = if (isPersian) "دانلودها" else "Downloads",
                onClick = { callbacks.onOpenDownloads(); callbacks.onDismiss() }
            )
            ChromeMenuRow(
                icon = Icons.Default.Bookmarks,
                label = if (isPersian) "بوکمارک‌ها" else "Bookmarks",
                onClick = { callbacks.onOpenBookmarks(); callbacks.onDismiss() }
            )
            ChromeMenuRow(
                icon = Icons.Default.Restore,
                label = if (isPersian) "تب‌های اخیر" else "Recent tabs",
                onClick = { callbacks.onOpenRecentTabs(); callbacks.onDismiss() }
            )
            ChromeMenuRow(
                icon = Icons.Default.Key,
                label = if (isPersian) "مدیریت رمزها" else "Passwords",
                onClick = { callbacks.onOpenPasswords(); callbacks.onDismiss() }
            )

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 6.dp))

            ChromeMenuRow(
                icon = Icons.Default.Share,
                label = if (isPersian) "اشتراک‌گذاری" else "Share...",
                onClick = { callbacks.onShare(); callbacks.onDismiss() }
            )
            ChromeMenuRow(
                icon = Icons.Default.FindInPage,
                label = if (isPersian) "جستجو در صفحه" else "Find in page",
                onClick = { callbacks.onFindInPage(); callbacks.onDismiss() }
            )
            ChromeMenuRow(
                icon = Icons.Default.DesktopWindows,
                label = if (isPersian) "نسخه دسکتاپ" else "Desktop site",
                trailing = {
                    Checkbox(
                        checked = isDesktopMode,
                        onCheckedChange = { callbacks.onToggleDesktop(); callbacks.onDismiss() }
                    )
                },
                onClick = { callbacks.onToggleDesktop(); callbacks.onDismiss() }
            )

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 6.dp))

            ChromeMenuRow(
                icon = Icons.Default.Apps,
                label = if (isPersian) "مرکز ابزارهای Ali Browser" else "Tools Hub",
                iconTint = Color(0xFF00E5FF),
                onClick = { callbacks.onOpenToolsHub(); callbacks.onDismiss() }
            )
            ChromeMenuRow(
                icon = Icons.Default.Settings,
                label = if (isPersian) "تنظیمات" else "Settings",
                onClick = { callbacks.onOpenSettings(); callbacks.onDismiss() }
            )
        }
    }
}

@Composable
private fun ChromeMenuRow(
    icon: ImageVector,
    label: String,
    iconTint: Color = Color(0xFFDDE3EE),
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}
