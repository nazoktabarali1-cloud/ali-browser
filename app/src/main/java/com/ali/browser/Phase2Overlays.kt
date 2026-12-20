package com.ali.browser

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.*

private fun parseColorSafe(hex: String): Color = try {
    Color(AndroidColor.parseColor(hex))
} catch (_: Exception) {
    Color(0xFF4285F4)
}

@Composable
fun AdvancedTabManagerOverlay(
    tabManager: TabManager,
    isPersian: Boolean,
    gridMode: Boolean,
    onToggleGridMode: () -> Unit,
    onClose: () -> Unit,
    onOpenTab: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedGroupFilter by remember { mutableStateOf<Long?>(null) } // null = all
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var groupMenuTab by remember { mutableStateOf<BrowserTab?>(null) }

    val filteredTabs = tabManager.tabs.filter { tab ->
        val matchesGroup = selectedGroupFilter == null || tab.groupId == selectedGroupFilter
        val matchesQuery = searchQuery.isBlank() ||
            tab.title.contains(searchQuery, ignoreCase = true) ||
            tab.url.contains(searchQuery, ignoreCase = true)
        matchesGroup && matchesQuery
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isPersian) "تب‌های باز (${tabManager.tabs.size})" else "Open Tabs (${tabManager.tabs.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    IconButton(onClick = { showCreateGroupDialog = true }) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "New Group")
                    }
                    IconButton(onClick = onToggleGridMode) {
                        Icon(
                            if (gridMode) Icons.Default.ViewAgenda else Icons.Default.GridView,
                            contentDescription = "Toggle View"
                        )
                    }
                    if (tabManager.canRestoreClosedTab()) {
                        IconButton(onClick = { tabManager.restoreLastClosedTab() }) {
                            Icon(Icons.Default.Restore, contentDescription = "Restore Tab")
                        }
                    }
                    IconButton(onClick = {
                        tabManager.createTab(url = "", isIncognito = false, groupId = selectedGroupFilter, makeActive = true)
                        onClose()
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "New Tab")
                    }
                    IconButton(onClick = {
                        tabManager.createTab(url = "", isIncognito = true, makeActive = true)
                        onClose()
                    }) {
                        Icon(Icons.Default.VisibilityOff, contentDescription = "New Incognito")
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                placeholder = { Text(if (isPersian) "جستجو میان تب‌های باز..." else "Search open tabs...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = null)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp)
            )

            // Tab Groups filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedGroupFilter == null,
                    onClick = { selectedGroupFilter = null },
                    label = { Text(if (isPersian) "همه" else "All") }
                )
                tabManager.tabGroups.forEach { group ->
                    val gColor = parseColorSafe(group.colorHex)
                    FilterChip(
                        selected = selectedGroupFilter == group.id,
                        onClick = { selectedGroupFilter = if (selectedGroupFilter == group.id) null else group.id },
                        label = { Text(group.name) },
                        leadingIcon = {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(gColor))
                        },
                        trailingIcon = {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Delete group",
                                modifier = Modifier.size(14.dp).clickable {
                                    tabManager.deleteGroup(group.id)
                                    if (selectedGroupFilter == group.id) selectedGroupFilter = null
                                }
                            )
                        }
                    )
                }
            }

            if (gridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredTabs, key = { it.id }) { tab ->
                        TabCard(
                            tab = tab,
                            isActive = tab.id == tabManager.activeTabId.value,
                            group = tabManager.tabGroups.firstOrNull { it.id == tab.groupId },
                            thumbnail = tabManager.thumbnails[tab.id],
                            isPersian = isPersian,
                            compact = false,
                            onSelect = {
                                onOpenTab(tab.id)
                                onClose()
                            },
                            onClose = { tabManager.closeTab(tab.id) },
                            onPin = { tabManager.togglePin(tab.id) },
                            onMute = { tabManager.toggleMute(tab.id) },
                            onDuplicate = { tabManager.duplicateTab(tab.id) },
                            onSleep = { tabManager.toggleSleep(tab.id) },
                            onAssignGroup = { groupMenuTab = tab },
                            onSplit = {
                                tabManager.toggleSplitScreen(tab.id)
                                onClose()
                            }
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredTabs, key = { it.id }) { tab ->
                        TabCard(
                            tab = tab,
                            isActive = tab.id == tabManager.activeTabId.value,
                            group = tabManager.tabGroups.firstOrNull { it.id == tab.groupId },
                            thumbnail = tabManager.thumbnails[tab.id],
                            isPersian = isPersian,
                            compact = true,
                            onSelect = {
                                onOpenTab(tab.id)
                                onClose()
                            },
                            onClose = { tabManager.closeTab(tab.id) },
                            onPin = { tabManager.togglePin(tab.id) },
                            onMute = { tabManager.toggleMute(tab.id) },
                            onDuplicate = { tabManager.duplicateTab(tab.id) },
                            onSleep = { tabManager.toggleSleep(tab.id) },
                            onAssignGroup = { groupMenuTab = tab },
                            onSplit = {
                                tabManager.toggleSplitScreen(tab.id)
                                onClose()
                            }
                        )
                    }
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        var name by remember { mutableStateOf("") }
        var colorHex by remember { mutableStateOf(Phase1BrowserData.groupColorOptions.first()) }
        AlertDialog(
            onDismissRequest = { showCreateGroupDialog = false },
            title = { Text(if (isPersian) "ساخت گروه تب جدید" else "New Tab Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (isPersian) "نام گروه" else "Group name") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Phase1BrowserData.groupColorOptions.forEach { hex ->
                            val selected = hex == colorHex
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(parseColorSafe(hex))
                                    .border(
                                        width = if (selected) 3.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { colorHex = hex }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        tabManager.createGroup(name, colorHex)
                        showCreateGroupDialog = false
                    }
                }) { Text(if (isPersian) "ایجاد" else "Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateGroupDialog = false }) {
                    Text(if (isPersian) "انصراف" else "Cancel")
                }
            }
        )
    }

    groupMenuTab?.let { target ->
        AlertDialog(
            onDismissRequest = { groupMenuTab = null },
            title = { Text(if (isPersian) "انتخاب گروه برای تب" else "Assign Tab Group") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            tabManager.assignTabToGroup(target.id, null)
                            groupMenuTab = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isPersian) "بدون گروه" else "No group")
                    }
                    tabManager.tabGroups.forEach { g ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    tabManager.assignTabToGroup(target.id, g.id)
                                    groupMenuTab = null
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(parseColorSafe(g.colorHex)))
                            Spacer(Modifier.width(10.dp))
                            Text(g.name)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { groupMenuTab = null }) {
                    Text(if (isPersian) "بستن" else "Close")
                }
            }
        )
    }
}

@Composable
private fun TabCard(
    tab: BrowserTab,
    isActive: Boolean,
    group: TabGroupRecord?,
    thumbnail: android.graphics.Bitmap?,
    isPersian: Boolean,
    compact: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onPin: () -> Unit,
    onMute: () -> Unit,
    onDuplicate: () -> Unit,
    onSleep: () -> Unit,
    onAssignGroup: () -> Unit,
    onSplit: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val borderColor = when {
        isActive -> MaterialTheme.colorScheme.primary
        group != null -> parseColorSafe(group.colorHex)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(if (isActive || group != null) 2.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable { onSelect() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (tab.isIncognito) Color(0xFF23252B) else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color.DarkGray),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbnail != null) {
                        Image(
                            bitmap = thumbnail.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            if (tab.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Public,
                            contentDescription = null,
                            tint = Color.White
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tab.title.ifBlank { if (isPersian) "تب جدید" else "New Tab" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                        color = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = tab.url.ifBlank { "ali://newtab" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 11.sp,
                            color = if (tab.isIncognito) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = null, tint = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface)
                    }
                    TabActionsDropdown(menuExpanded, { menuExpanded = false }, tab, isPersian, onPin, onMute, onDuplicate, onSleep, onAssignGroup, onSplit)
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface)
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (tab.isPinned) Icon(Icons.Default.PushPin, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    if (tab.isSleeping) Icon(Icons.Default.Bedtime, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.Gray)
                    if (tab.isMuted) Icon(Icons.Default.VolumeOff, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFFEA4335))
                    Text(
                        text = tab.title.ifBlank { if (isPersian) "تب جدید" else "New Tab" },
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                    Box {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp).clickable { menuExpanded = true },
                            tint = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                        TabActionsDropdown(menuExpanded, { menuExpanded = false }, tab, isPersian, onPin, onMute, onDuplicate, onSleep, onAssignGroup, onSplit)
                    }
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Default.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp).clickable { onClose() },
                        tint = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
                Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp).background(if (tab.isIncognito) Color(0xFF17181C) else Color(0xFFE9EDF2)),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbnail != null) {
                        Image(
                            bitmap = thumbnail.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            if (tab.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Language,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = Color.Gray
                        )
                    }
                    if (group != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(parseColorSafe(group.colorHex))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(group.name, color = Color.White, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabActionsDropdown(
    expanded: Boolean,
    onDismiss: () -> Unit,
    tab: BrowserTab,
    isPersian: Boolean,
    onPin: () -> Unit,
    onMute: () -> Unit,
    onDuplicate: () -> Unit,
    onSleep: () -> Unit,
    onAssignGroup: () -> Unit,
    onSplit: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text(if (isPersian) "تخصیص به گروه" else "Assign to group") }, onClick = { onDismiss(); onAssignGroup() })
        DropdownMenuItem(text = { Text(if (tab.isPinned) (if (isPersian) "برداشتن پین" else "Unpin") else (if (isPersian) "پین کردن" else "Pin")) }, onClick = { onDismiss(); onPin() })
        DropdownMenuItem(text = { Text(if (tab.isMuted) (if (isPersian) "وصل صدا" else "Unmute") else (if (isPersian) "بی‌صدا کردن" else "Mute")) }, onClick = { onDismiss(); onMute() })
        DropdownMenuItem(text = { Text(if (isPersian) "کپی تب (Duplicate)" else "Duplicate") }, onClick = { onDismiss(); onDuplicate() })
        DropdownMenuItem(text = { Text(if (tab.isSleeping) (if (isPersian) "بیدار کردن" else "Wake up") else (if (isPersian) "خواباندن تب" else "Sleep tab")) }, onClick = { onDismiss(); onSleep() })
        DropdownMenuItem(text = { Text(if (isPersian) "باز کردن در Split Screen" else "Open in Split Screen") }, onClick = { onDismiss(); onSplit() })
    }
}

@Composable
fun AdvancedBookmarksOverlay(
    db: BrowserDb,
    isPersian: Boolean,
    currentUrl: String,
    currentTitle: String,
    onOpenUrl: (String) -> Unit,
    onExportHtml: () -> Unit,
    onImportHtml: () -> Unit,
    onClose: () -> Unit,
    refreshTick: Int,
    onChanged: () -> Unit
) {
    var folderStack by remember { mutableStateOf(listOf<BookmarkFolder?>()) }
    val currentFolderId = folderStack.lastOrNull()?.id
    var searchQuery by remember { mutableStateOf("") }
    var tick by remember(refreshTick) { mutableStateOf(0) }

    var showAddFolderDialog by remember { mutableStateOf(false) }
    var editingBookmark by remember { mutableStateOf<BookmarkItem?>(null) }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }

    val folders = remember(currentFolderId, tick, refreshTick) { db.getFolders(currentFolderId) }
    val bookmarks = remember(currentFolderId, searchQuery, tick, refreshTick) {
        if (searchQuery.isNotBlank()) db.searchBookmarks(searchQuery)
        else db.getBookmarksInFolder(currentFolderId)
    }
    val allFolders = remember(tick, refreshTick) { db.getAllFolders() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (folderStack.isNotEmpty()) {
                        IconButton(onClick = { folderStack = folderStack.dropLast(1) }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Text(
                        text = folderStack.lastOrNull()?.name ?: if (isPersian) "بوکمارک‌ها" else "Bookmarks",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row {
                    IconButton(onClick = { showAddFolderDialog = true }) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder")
                    }
                    IconButton(onClick = { showAddBookmarkDialog = true }) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = "Add Bookmark")
                    }
                    IconButton(onClick = onImportHtml) {
                        Icon(Icons.Default.FileUpload, contentDescription = "Import HTML")
                    }
                    IconButton(onClick = onExportHtml) {
                        Icon(Icons.Default.FileDownload, contentDescription = "Export HTML")
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                placeholder = { Text(if (isPersian) "جستجوی سریع بوکمارک..." else "Search bookmarks...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp)
            )

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (searchQuery.isBlank()) {
                    items(folders, key = { "f_${it.id}" }) { folder ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { folderStack = folderStack + folder },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFFFBBC04))
                                Spacer(Modifier.width(12.dp))
                                Text(folder.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                IconButton(onClick = {
                                    db.deleteFolderRecursive(folder.id)
                                    tick++
                                    onChanged()
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEA4335))
                                }
                            }
                        }
                    }
                }

                items(bookmarks, key = { "b_${it.id}" }) { bm ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable {
                            onOpenUrl(bm.url)
                            onClose()
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Bookmark, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(bm.url, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            IconButton(onClick = { editingBookmark = bm }) {
                                Icon(Icons.Default.Edit, contentDescription = null)
                            }
                            IconButton(onClick = {
                                db.deleteBookmark(bm.id)
                                tick++
                                onChanged()
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEA4335))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddFolderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddFolderDialog = false },
            title = { Text(if (isPersian) "پوشه جدید" else "New Folder") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isPersian) "نام پوشه" else "Folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        db.createFolder(name, currentFolderId)
                        tick++
                        onChanged()
                        showAddFolderDialog = false
                    }
                }) { Text(if (isPersian) "ایجاد" else "Create") }
            },
            dismissButton = {
                TextButton(onClick = { showAddFolderDialog = false }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }

    if (showAddBookmarkDialog || editingBookmark != null) {
        val editing = editingBookmark
        var title by remember(editing) { mutableStateOf(editing?.title ?: currentTitle) }
        var url by remember(editing) { mutableStateOf(editing?.url ?: currentUrl) }
        var selectedFolderId by remember(editing) { mutableStateOf(editing?.folderId ?: currentFolderId) }

        AlertDialog(
            onDismissRequest = {
                showAddBookmarkDialog = false
                editingBookmark = null
            },
            title = {
                Text(if (editing != null) (if (isPersian) "ویرایش بوکمارک" else "Edit Bookmark") else (if (isPersian) "افزودن بوکمارک" else "Add Bookmark"))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(if (isPersian) "عنوان" else "Title") }, singleLine = true)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("URL") }, singleLine = true)
                    }
                    Text(if (isPersian) "پوشه:" else "Folder:", fontWeight = FontWeight.Medium, fontSize = 12.sp)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedFolderId == null,
                            onClick = { selectedFolderId = null },
                            label = { Text(if (isPersian) "اصلی" else "Root") }
                        )
                        allFolders.forEach { f ->
                            FilterChip(
                                selected = selectedFolderId == f.id,
                                onClick = { selectedFolderId = f.id },
                                label = { Text(f.name) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (url.isNotBlank()) {
                        if (editing != null) db.updateBookmark(editing.id, title, url, selectedFolderId)
                        else db.addBookmark(title, url, selectedFolderId)
                        tick++
                        onChanged()
                        showAddBookmarkDialog = false
                        editingBookmark = null
                    }
                }) { Text(if (isPersian) "ذخیره" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddBookmarkDialog = false
                    editingBookmark = null
                }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }
}

@Composable
fun AdvancedHistoryOverlay(
    db: BrowserDb,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    var showClearDialog by remember { mutableStateOf(false) }

    val items = remember(searchQuery, tick) {
        if (searchQuery.isNotBlank()) db.searchHistory(searchQuery) else db.getHistory(500)
    }

    val grouped = remember(items, isPersian) {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startOfToday = cal.timeInMillis
        val startOfYesterday = startOfToday - 86_400_000L
        val startOfWeek = now - 7L * 86_400_000L

        val labels = if (isPersian) listOf("امروز", "دیروز", "هفته اخیر", "قدیمی‌تر")
        else listOf("Today", "Yesterday", "Last 7 Days", "Older")

        val map = linkedMapOf<String, MutableList<HistoryItem>>()
        labels.forEach { map[it] = mutableListOf() }
        items.forEach { h ->
            val key = when {
                h.lastVisited >= startOfToday -> labels[0]
                h.lastVisited >= startOfYesterday -> labels[1]
                h.lastVisited >= startOfWeek -> labels[2]
                else -> labels[3]
            }
            map[key]?.add(h)
        }
        map.filterValues { it.isNotEmpty() }
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isPersian) "تاریخچه مرور" else "History",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    IconButton(onClick = { showClearDialog = true }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear History")
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                placeholder = { Text(if (isPersian) "جستجو در تاریخچه..." else "Search history...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp)
            )

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                grouped.forEach { (section, list) ->
                    item(key = "hdr_$section") {
                        Text(
                            text = section,
                            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(list, key = { it.id }) { h ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable {
                                onOpenUrl(h.url)
                                onClose()
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(h.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(h.url, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        text = if (isPersian) "${h.visitCount} بازدید • ${timeFmt.format(Date(h.lastVisited))}"
                                        else "${h.visitCount} visits • ${timeFmt.format(Date(h.lastVisited))}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(onClick = {
                                    db.deleteHistoryItem(h.id)
                                    tick++
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        val now = System.currentTimeMillis()
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(if (isPersian) "پاک کردن تاریخچه" else "Clear History") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val ranges = listOf(
                        (if (isPersian) "۱ ساعت اخیر" else "Last hour") to (now - 3_600_000L),
                        (if (isPersian) "۲۴ ساعت اخیر" else "Last 24 hours") to (now - 86_400_000L),
                        (if (isPersian) "۷ روز اخیر" else "Last 7 days") to (now - 7L * 86_400_000L),
                        (if (isPersian) "همه تاریخچه" else "All time") to 0L
                    )
                    ranges.forEach { (label, since) ->
                        OutlinedButton(
                            onClick = {
                                db.clearHistorySince(since)
                                tick++
                                showClearDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(if (isPersian) "بستن" else "Close")
                }
            }
        )
    }
}
