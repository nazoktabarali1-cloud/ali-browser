package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.ceil

object SmartTextProcessor {
    private val faDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    private val enDigits = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9')

    fun toEnglishDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val idx = faDigits.indexOf(ch)
            sb.append(if (idx >= 0) enDigits[idx] else ch)
        }
        return sb.toString()
    }

    fun toPersianDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val idx = enDigits.indexOf(ch)
            sb.append(if (idx >= 0) faDigits[idx] else ch)
        }
        return sb.toString()
    }

    fun cleanWhitespace(input: String): String {
        return input.lines()
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    fun extractUrls(input: String): List<String> {
        val regex = Regex("""https?://[^\s"'<>]+""")
        return regex.findAll(input).map { it.value }.distinct().toList()
    }

    fun countWords(input: String): Int {
        return input.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }
}

@Composable
fun SmartTextToolsOverlay(
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var extractedLinks by remember { mutableStateOf<List<String>>(emptyList()) }

    val words = remember(text) { SmartTextProcessor.countWords(text) }
    val chars = text.length
    val readMinutes = remember(words) { if (words == 0) 0 else ceil(words / 200.0).toInt() }

    fun copyText(value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ali_text", value))
        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
    }

    fun pasteClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (clip.isNotBlank()) text = clip
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.TextFields, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "ابزار سریع متن و کلیپ‌بورد" else "Smart Text & Clipboard Tools",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, null) }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pasteClipboard() }) {
                    Text(if (isPersian) "چسباندن" else "Paste")
                }
                OutlinedButton(onClick = { copyText(text) }, enabled = text.isNotBlank()) {
                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPersian) "کپی" else "Copy")
                }
                OutlinedButton(
                    enabled = text.isNotBlank(),
                    onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        runCatching { context.startActivity(Intent.createChooser(intent, null)) }
                    }
                ) {
                    Icon(Icons.Default.Share, null, modifier = Modifier.size(16.dp))
                }
                TextButton(onClick = { text = ""; extractedLinks = emptyList() }) {
                    Text(if (isPersian) "پاک" else "Clear")
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                placeholder = { Text(if (isPersian) "متن یا لینک را اینجا وارد کنید..." else "Enter or paste text here...") }
            )

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Text(if (isPersian) "کلمات: $words" else "Words: $words", fontSize = 12.sp)
                    Text(if (isPersian) "حروف: $chars" else "Chars: $chars", fontSize = 12.sp)
                    Text(if (isPersian) "مطالعه: ~$readMinutes د" else "Read: ~$readMinutes min", fontSize = 12.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AssistChip(onClick = { text = SmartTextProcessor.toEnglishDigits(text) }, label = { Text("۱۲۳ → 123") })
                AssistChip(onClick = { text = SmartTextProcessor.toPersianDigits(text) }, label = { Text("123 → ۱۲۳") })
                AssistChip(onClick = { text = SmartTextProcessor.cleanWhitespace(text) }, label = { Text(if (isPersian) "مرتب‌سازی" else "Clean Spaces") })
                AssistChip(onClick = { text = runCatching { URLEncoder.encode(text, "UTF-8") }.getOrDefault(text) }, label = { Text("URL+") })
                AssistChip(onClick = { text = runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text) }, label = { Text("URL-") })
                AssistChip(onClick = { extractedLinks = SmartTextProcessor.extractUrls(text) }, label = { Text(if (isPersian) "استخراج لینک" else "Extract URLs") })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    enabled = text.isNotBlank(),
                    onClick = {
                        val target = "https://translate.google.com/?sl=auto&tl=fa&text=${Uri.encode(text.take(1500))}"
                        onOpenUrl(target)
                        onClose()
                    }
                ) { Text(if (isPersian) "ترجمه به فارسی" else "Translate to FA") }

                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    enabled = text.isNotBlank(),
                    onClick = {
                        onOpenUrl("https://www.google.com/search?q=${Uri.encode(text.take(300))}")
                        onClose()
                    }
                ) { Text(if (isPersian) "جستجو" else "Search") }
            }

            if (extractedLinks.isNotEmpty()) {
                Text(if (isPersian) "لینک‌های یافت‌شده (${extractedLinks.size})" else "Found Links (${extractedLinks.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                extractedLinks.forEach { link ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(link, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { onOpenUrl(link); onClose() }) {
                                Text(if (isPersian) "باز کردن" else "Open", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
