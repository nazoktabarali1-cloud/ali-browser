package com.ali.browser

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ChromeStyleTabSwitcher(
    tabs: List<BrowserTab>,
    activeTabId: String?,
    thumbnails: Map<String, Bitmap>,
    isPersian: Boolean,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (incognito: Boolean) -> Unit,
    onOpenGroups: () -> Unit,
    onCloseAllInCurrentMode: (incognito: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var modeIndex by remember { mutableStateOf(0) } // 0 = Regular, 1 = Incognito
    val isIncognitoView = modeIndex == 1
    val visibleTabs = remember(tabs, modeIndex) {
        tabs.filter { it.isIncognito == isIncognitoView }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Chrome-style top bar with segmented switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = { onNewTab(isIncognitoView); onDismiss() }) {
                    Icon(Icons.Default.Add, contentDescription = "New tab", tint = Color.White)
                }

                // Regular / Incognito / Groups pill bar
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF141821)
                ) {
                    Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = { modeIndex = 0 },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (modeIndex == 0) Color(0xFF00E5FF).copy(alpha = 0.22f) else Color.Transparent)
                        ) {
                            Text(
                                text = "${tabs.count { !it.isIncognito }}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (modeIndex == 0) Color(0xFF00E5FF) else Color.White
                            )
                        }
                        IconButton(
                            onClick = { modeIndex = 1 },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (modeIndex == 1) Color(0xFFB388FF).copy(alpha = 0.24f) else Color.Transparent)
                        ) {
                            Icon(
                                Icons.Default.VisibilityOff,
                                contentDescription = "Incognito",
                                modifier = Modifier.size(18.dp),
                                tint = if (modeIndex == 1) Color(0xFFB388FF) else Color.White
                            )
                        }
                        IconButton(
                            onClick = onOpenGroups,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Default.Tab, contentDescription = "Groups", modifier = Modifier.size(18.dp), tint = Color.White)
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onCloseAllInCurrentMode(isIncognitoView) }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Close all", tint = Color(0xFFFF6E6E))
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
            }

            if (visibleTabs.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            if (isIncognitoView) Icons.Default.VisibilityOff else Icons.Default.Tab,
                            contentDescription = null,
                            tint = Color.Gray,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = if (isIncognitoView) {
                                if (isPersian) "تب ناشناسی باز نیست" else "No Incognito tabs"
                            } else {
                                if (isPersian) "تب بازی وجود ندارد" else "No open tabs"
                            },
                            color = Color.Gray,
                            fontSize = 14.sp
                        )
                        Button(onClick = { onNewTab(isIncognitoView); onDismiss() }) {
                            Text(if (isPersian) "ساخت تب جدید" else "New tab")
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(visibleTabs, key = { it.id }) { tab ->
                        val isActive = tab.id == activeTabId
                        val bmp = thumbnails[tab.id]
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                                .clickable { onSelectTab(tab.id); onDismiss() },
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(
                                width = if (isActive) 2.dp else 1.dp,
                                color = if (isActive) {
                                    if (isIncognitoView) Color(0xFFB388FF) else Color(0xFF00E5FF)
                                } else Color.White.copy(alpha = 0.1f)
                            ),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF10141D))
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (tab.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Public,
                                        contentDescription = null,
                                        tint = if (tab.isIncognito) Color(0xFFB388FF) else Color(0xFF00E5FF),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = tab.title.ifBlank { tab.url.ifBlank { if (isPersian) "تب جدید" else "New Tab" } },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onCloseTab(tab.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Close tab", modifier = Modifier.size(15.dp))
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 6.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF07090D)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = tab.url.ifBlank { "Ali Browser" },
                                            fontSize = 11.sp,
                                            color = Color.Gray,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(10.dp)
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
}
