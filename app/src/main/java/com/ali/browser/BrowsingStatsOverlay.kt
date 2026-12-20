package com.ali.browser

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun BrowsingStatsOverlay(
    db: BrowserDb,
    tabManager: TabManager,
    downloadEngine: DownloadEngine,
    offlineStore: OfflinePagesStore,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    val history = remember { db.getHistory(500) }
    val bookmarksCount = remember { db.getAllBookmarks().size }
    val offlineCount = remember { offlineStore.getAll().size }
    val downloadsCount = downloadEngine.items.size
    val completedDownloads = downloadEngine.items.count { it.status == DownloadStatus.COMPLETED }

    val totalTabs = tabManager.tabs.size
    val incognitoTabs = tabManager.tabs.count { it.isIncognito }
    val pinnedTabs = tabManager.tabs.count { it.isPinned }
    val sleepingTabs = tabManager.tabs.count { it.isSleeping }
    val mutedTabs = tabManager.tabs.count { it.isMuted }

    val topDomains = remember(history) {
        history.mapNotNull { h ->
            runCatching {
                Uri.parse(h.url).host?.lowercase()?.removePrefix("www.")
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(10)
    }

    val maxCount = topDomains.firstOrNull()?.value?.coerceAtLeast(1) ?: 1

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
                        Icon(Icons.Default.BarChart, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isPersian) "آمار و گزارش مرورگر" else "Browsing Insights",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isPersian) "وضعیت تب‌های باز" else "Open Tabs Breakdown",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isPersian) {
                                "کل: $totalTabs • ناشناس: $incognitoTabs • پین‌شده: $pinnedTabs\nخوابیده (صرفه‌جویی RAM): $sleepingTabs • بی‌صدا: $mutedTabs"
                            } else {
                                "Total: $totalTabs • Incognito: $incognitoTabs • Pinned: $pinnedTabs\nSleeping: $sleepingTabs • Muted: $mutedTabs"
                            },
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isPersian) "خلاصه‌ی کتابخانه و دانلودها" else "Library & Downloads",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isPersian) {
                                "بازدیدهای ثبت‌شده: ${history.size}\nبوکمارک‌ها: $bookmarksCount • صفحات آفلاین: $offlineCount\nدانلودها: $completedDownloads تکمیل‌شده از $downloadsCount"
                            } else {
                                "History entries: ${history.size}\nBookmarks: $bookmarksCount • Offline pages: $offlineCount\nDownloads: $completedDownloads completed of $downloadsCount"
                            },
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
            }

            item {
                Text(
                    text = if (isPersian) "پربازدیدترین دامنه‌ها" else "Top Visited Domains",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (topDomains.isEmpty()) {
                item {
                    Text(
                        text = if (isPersian) "هنوز تاریخچه‌ای ثبت نشده است." else "No browsing history recorded yet.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(topDomains, key = { it.key }) { (domain, count) ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(domain, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("$count", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    IconButton(
                                        onClick = {
                                            onOpenUrl("https://$domain")
                                            onClose()
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.OpenInNew, contentDescription = "Open", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            LinearProgressIndicator(
                                progress = { count.toFloat() / maxCount.toFloat() },
                                modifier = Modifier.fillMaxWidth().height(5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
