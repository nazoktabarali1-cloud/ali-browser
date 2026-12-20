package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PrivacyAndPermissionsOverlay(
    store: SitePermissionsStore,
    currentUrl: String,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    var adBlock by remember { mutableStateOf(store.isAdTrackerBlockEnabled()) }
    var block3pCookies by remember { mutableStateOf(store.isBlockThirdPartyCookiesEnabled()) }
    var tick by remember { mutableStateOf(0) }
    val currentHost = remember(currentUrl) { store.extractHost(currentUrl) }
    val allRules = remember(tick) { store.getAllRules() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isPersian) "امنیت و مجوزهای سایت" else "Privacy & Site Permissions",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isPersian) "سپر حریم خصوصی (Gecko ContentBlocking)" else "Privacy Shield (ContentBlocking)",
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (isPersian) "مسدودکننده تبلیغات و ردیاب‌ها" else "Ad & Tracker Blocker")
                            Switch(
                                checked = adBlock,
                                onCheckedChange = {
                                    adBlock = it
                                    store.setAdTrackerBlockEnabled(it)
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (isPersian) "مسدودسازی کوکی‌های شخص ثالث" else "Block Third-Party Cookies")
                            Switch(
                                checked = block3pCookies,
                                onCheckedChange = {
                                    block3pCookies = it
                                    store.setBlockThirdPartyCookiesEnabled(it)
                                }
                            )
                        }
                    }
                }
            }

            if (currentHost.isNotBlank()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (isPersian) "مجوزهای سایت فعلی: $currentHost" else "Permissions for $currentHost",
                                fontWeight = FontWeight.Bold
                            )
                            SitePermType.entries.forEach { permType ->
                                val label = when (permType) {
                                    SitePermType.LOCATION -> if (isPersian) "موقعیت مکانی" else "Location"
                                    SitePermType.NOTIFICATIONS -> if (isPersian) "اعلان‌ها" else "Notifications"
                                    SitePermType.CAMERA -> if (isPersian) "دوربین" else "Camera"
                                    SitePermType.MICROPHONE -> if (isPersian) "میکروفون" else "Microphone"
                                }
                                val dec = remember(currentHost, permType, tick) {
                                    store.getDecision(currentUrl, permType)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(label, fontSize = 14.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        SitePermDecision.entries.forEach { option ->
                                            val optLabel = when (option) {
                                                SitePermDecision.ASK -> if (isPersian) "پرسش" else "Ask"
                                                SitePermDecision.ALLOW -> if (isPersian) "مجاز" else "Allow"
                                                SitePermDecision.DENY -> if (isPersian) "رد" else "Deny"
                                            }
                                            FilterChip(
                                                selected = dec == option,
                                                onClick = {
                                                    store.setDecision(currentHost, permType, option)
                                                    tick++
                                                },
                                                label = { Text(optLabel, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (allRules.isNotEmpty()) {
                item {
                    Text(
                        text = if (isPersian) "قوانین ذخیره‌شده سایت‌ها" else "Saved Site Rules",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(allRules, key = { "${it.host}_${it.type.name}" }) { r ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.host, fontWeight = FontWeight.Medium)
                                Text("${r.type.name} • ${r.decision.name}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = {
                                store.setDecision(r.host, r.type, SitePermDecision.ASK)
                                tick++
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Reset", tint = Color(0xFFEA4335))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PasswordVaultOverlay(
    vault: PasswordVault,
    currentHost: String,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    var visibleIds by remember { mutableStateOf(setOf<Long>()) }
    var editingEntry by remember { mutableStateOf<PasswordEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val importCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val csv = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                val count = vault.importFromCsv(csv)
                tick++
                Toast.makeText(
                    context,
                    if (isPersian) "$count رمز عبور با موفقیت وارد شد" else "Imported $count passwords",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Import error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val csv = vault.exportToCsv()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(
                    context,
                    if (isPersian) "فایل CSV رمزها ذخیره شد" else "Passwords CSV exported",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Export error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val entries = remember(searchQuery, tick) { vault.getAllEntries(searchQuery) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isPersian) "رمزهای عبور (AES-256)" else "Password Vault (AES-256)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    IconButton(onClick = {
                        importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                    }) {
                        Icon(Icons.Default.FileUpload, contentDescription = "Import CSV")
                    }
                    IconButton(onClick = {
                        exportCsvLauncher.launch("ali-browser-passwords.csv")
                    }) {
                        Icon(Icons.Default.FileDownload, contentDescription = "Export CSV")
                    }
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add Password")
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            }

            Text(
                text = if (isPersian) "پشتیبانی از وارد کردن فایل CSV خروجی Chrome / Edge / Firefox لپ‌تاپ"
                else "Supports importing Chrome / Edge / Firefox CSV from laptop",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                placeholder = { Text(if (isPersian) "جستجو در سایت یا نام کاربری..." else "Search site or username...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp)
            )

            if (entries.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(if (isPersian) "هنوز رمز عبوری ذخیره نشده است" else "No saved passwords yet")
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(entries, key = { it.id }) { e ->
                        val isShown = e.id in visibleIds
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(e.site, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(e.username, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = if (isShown) e.password else "••••••••••••",
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    IconButton(onClick = {
                                        visibleIds = if (isShown) visibleIds - e.id else visibleIds + e.id
                                    }) {
                                        Icon(if (isShown) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = "Toggle")
                                    }
                                    IconButton(onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("password", e.password))
                                        Toast.makeText(context, if (isPersian) "رمز کپی شد" else "Password copied", Toast.LENGTH_SHORT).show()
                                    }) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy")
                                    }
                                    IconButton(onClick = { editingEntry = e }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit")
                                    }
                                    IconButton(onClick = {
                                        vault.deleteEntry(e.id)
                                        tick++
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFEA4335))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog || editingEntry != null) {
        val editing = editingEntry
        var site by remember(editing) { mutableStateOf(editing?.site ?: currentHost) }
        var username by remember(editing) { mutableStateOf(editing?.username.orEmpty()) }
        var password by remember(editing) { mutableStateOf(editing?.password.orEmpty()) }
        var showPass by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false; editingEntry = null },
            title = {
                Text(if (editing != null) (if (isPersian) "ویرایش رمز عبور" else "Edit Password") else (if (isPersian) "افزودن رمز عبور" else "Add Password"))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = site, onValueChange = { site = it }, label = { Text(if (isPersian) "سایت" else "Site") }, singleLine = true)
                    OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text(if (isPersian) "نام کاربری / ایمیل" else "Username") }, singleLine = true)
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(if (isPersian) "رمز عبور" else "Password") },
                        singleLine = true,
                        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPass = !showPass }) {
                                Icon(if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                            }
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (site.isNotBlank() && password.isNotBlank()) {
                        if (editing != null) vault.updateEntry(editing.id, site, username, password)
                        else vault.saveEntry(site, username, password)
                        tick++
                        showAddDialog = false
                        editingEntry = null
                    }
                }) { Text(if (isPersian) "ذخیره" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false; editingEntry = null }) {
                    Text(if (isPersian) "انصراف" else "Cancel")
                }
            }
        )
    }
}

@Composable
fun ExtensionsManagerOverlay(
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var installed by remember { mutableStateOf<List<InstalledExtensionInfo>>(emptyList()) }
    var customXpiUrl by remember { mutableStateOf("") }
    var busyMessage by remember { mutableStateOf("") }

    fun reloadList() {
        ExtensionManager.listInstalled(context) { list ->
            installed = list
        }
    }

    LaunchedEffect(Unit) { reloadList() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isPersian) "افزونه‌ها (XPI / AMO)" else "Extensions (XPI / AMO)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
            }

            if (busyMessage.isNotBlank()) {
                item {
                    Text(busyMessage, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (isPersian) "نصب مستقیم فایل .xpi از لینک" else "Install .xpi from URL", fontWeight = FontWeight.Bold)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = customXpiUrl,
                                onValueChange = { customXpiUrl = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("https://addons.mozilla.org/.../latest.xpi") },
                                singleLine = true
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                if (customXpiUrl.isNotBlank()) {
                                    busyMessage = if (isPersian) "در حال نصب..." else "Installing..."
                                    ExtensionManager.installFromUrl(context, customXpiUrl) { ok, msg ->
                                        busyMessage = if (ok) "Installed: $msg" else "Error: $msg"
                                        if (ok) customXpiUrl = ""
                                        reloadList()
                                    }
                                }
                            }) {
                                Text(if (isPersian) "نصب" else "Install")
                            }
                            OutlinedButton(onClick = {
                                onOpenUrl("https://addons.mozilla.org/en-US/android/")
                                onClose()
                            }) {
                                Text(if (isPersian) "فروشگاه AMO" else "Open AMO Store")
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = if (isPersian) "افزونه‌های نصب‌شده (${installed.size})" else "Installed (${installed.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            if (installed.isEmpty()) {
                item {
                    Text(
                        text = if (isPersian) "افزونه‌ای نصب نشده است." else "No extensions installed.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(installed, key = { it.id }) { info ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Extension, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(info.name, fontWeight = FontWeight.SemiBold)
                                Text("v${info.version}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = info.enabled,
                                onCheckedChange = { next ->
                                    ExtensionManager.setEnabled(context, info, next) { reloadList() }
                                }
                            )
                            IconButton(onClick = {
                                ExtensionManager.uninstall(context, info) { reloadList() }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Uninstall", tint = Color(0xFFEA4335))
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = if (isPersian) "افزونه‌های پیشنهادی AMO" else "Featured AMO Add-ons",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(ExtensionManager.featuredAmoAddons, key = { it.id }) { addon ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(addon.name, fontWeight = FontWeight.Bold)
                            Text(if (isPersian) addon.summaryFa else addon.summaryEn, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = {
                            busyMessage = if (isPersian) "در حال نصب ${addon.name}..." else "Installing ${addon.name}..."
                            ExtensionManager.installFromUrl(context, addon.xpiUrl) { ok, msg ->
                                busyMessage = if (ok) "Installed: $msg" else "Error: $msg"
                                reloadList()
                            }
                        }) {
                            Text(if (isPersian) "نصب" else "Install")
                        }
                    }
                }
            }
        }
    }
}
