package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object LinkSanitizer {

    private val trackingPrefixes = listOf("utm_", "mc_", "ga_", "_hs", "oly_")
    private val trackingExact = setOf(
        "fbclid", "gclid", "gclsrc", "dclid", "msclkid", "yclid",
        "twclid", "igshid", "igsh", "si", "ref", "ref_src", "spm",
        "vero_id", "wickedid", "mkt_tok"
    )

    fun clean(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) return trimmed
        return try {
            val uri = Uri.parse(trimmed)
            val names = uri.queryParameterNames
            if (names.isEmpty()) return trimmed

            val builder = uri.buildUpon().clearQuery()
            var removedAny = false
            names.forEach { key ->
                val lower = key.lowercase()
                val isTracker = lower in trackingExact || trackingPrefixes.any { lower.startsWith(it) }
                if (isTracker) {
                    removedAny = true
                } else {
                    uri.getQueryParameters(key).forEach { value ->
                        builder.appendQueryParameter(key, value)
                    }
                }
            }
            if (removedAny) builder.build().toString() else trimmed
        } catch (_: Exception) {
            trimmed
        }
    }

    fun countRemovedParams(rawUrl: String): Int {
        return try {
            val uri = Uri.parse(rawUrl.trim())
            uri.queryParameterNames.count { key ->
                val lower = key.lowercase()
                lower in trackingExact || trackingPrefixes.any { lower.startsWith(it) }
            }
        } catch (_: Exception) {
            0
        }
    }
}

@Composable
fun LinkSanitizerOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onOpenCleaned: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var inputUrl by remember(currentUrl) { mutableStateOf(currentUrl) }
    val cleanedUrl = remember(inputUrl) { LinkSanitizer.clean(inputUrl) }
    val removedCount = remember(inputUrl) { LinkSanitizer.countRemovedParams(inputUrl) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "پاک‌سازی لینک‌های ردیابی" else "Link Sanitizer",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = inputUrl,
                            onValueChange = { inputUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Original URL") },
                            minLines = 2
                        )
                    }

                    Text(
                        text = if (isPersian) "تعداد پارامترهای ردیابی حذف‌شده: $removedCount"
                        else "Tracking parameters stripped: $removedCount",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = cleanedUrl,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Clean URL") },
                            minLines = 2
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("clean_url", cleanedUrl))
                                Toast.makeText(context, if (isPersian) "لینک تمیز کپی شد" else "Clean link copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isPersian) "کپی لینک تمیز" else "Copy Clean")
                        }
                        OutlinedButton(
                            onClick = {
                                if (cleanedUrl.isNotBlank()) {
                                    onOpenCleaned(cleanedUrl)
                                    onClose()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isPersian) "باز کردن" else "Open")
                        }
                    }
                }
            }
        }
    }
}
