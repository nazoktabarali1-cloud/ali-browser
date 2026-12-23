package com.ali.browser

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.mozilla.geckoview.GeckoSession

private data class JsSnippet(val label: String, val code: String)

@Composable
fun JsConsoleStorageLabOverlay(
    session: GeckoSession?,
    isPersian: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var command by remember { mutableStateOf("document.title") }
    val history = remember { mutableStateListOf<String>() }

    val snippets = remember {
        listOf(
            JsSnippet("Dump localStorage", "alert(JSON.stringify(localStorage, null, 2));"),
            JsSnippet("Dump sessionStorage", "alert(JSON.stringify(sessionStorage, null, 2));"),
            JsSnippet("Clear Storage", "localStorage.clear();sessionStorage.clear();alert('Cleared');"),
            JsSnippet("Unlock Copy", "document.querySelectorAll('*').forEach(e=>{e.style.userSelect='text';});document.oncopy=null;document.oncontextmenu=null;"),
            JsSnippet("Force Dark", "const s=document.createElement('style');s.innerHTML='html{filter:invert(.92) hue-rotate(180deg)!important;background:#000!important;}img,video{filter:invert(1) hue-rotate(180deg)!important;}';document.head.appendChild(s);"),
            JsSnippet("Count Links", "alert('Links: '+document.querySelectorAll('a[href]').length+' | Forms: '+document.forms.length);")
        )
    }

    fun executeJs(raw: String) {
        val code = raw.trim()
        if (code.isBlank() || session == null) return
        session.loadUri("javascript:${Uri.encode("(function(){try{$code}catch(e){alert('JS Error: '+e.message);}})();")}")
        history.add(0, code)
        if (history.size > 40) history.removeAt(history.lastIndex)
        Toast.makeText(context, if (isPersian) "اسکریپت روی تب فعال اجرا شد" else "Executed on active tab", Toast.LENGTH_SHORT).show()
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Terminal, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "کنسول JS و مدیریت Storage" else "JS Console & Storage Lab",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, null) }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                snippets.forEach { s ->
                    AssistChip(onClick = { command = s.code; executeJs(s.code) }, label = { Text(s.label, fontSize = 11.sp) })
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    label = { Text("JavaScript") }
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    enabled = session != null,
                    onClick = { executeJs(command) }
                ) { Text(if (isPersian) "اجرا روی تب فعلی" else "Run on Active Tab") }
                OutlinedButton(onClick = { command = "" }) {
                    Text(if (isPersian) "پاک کردن" else "Clear")
                }
            }

            Text(if (isPersian) "تاریخچه دستورات" else "Command History", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(history) { item ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(item, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                                TextButton(onClick = { command = item; executeJs(item) }) {
                                    Text(if (isPersian) "اجرا" else "Run", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
