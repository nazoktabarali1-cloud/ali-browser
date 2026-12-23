package com.ali.browser

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import org.mozilla.geckoview.GeckoSession

object QuickFillInjector {
    fun buildInjectScript(username: String, password: String): String {
        val uJson = JSONObject.quote(username)
        val pJson = JSONObject.quote(password)
        val js = """
            (function() {
              const pw = document.querySelector('input[type="password"]');
              if (!pw) return;
              const setVal = (el, val) => {
                el.focus();
                const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')?.set;
                if (setter) setter.call(el, val); else el.value = val;
                el.dispatchEvent(new Event('input', { bubbles: true }));
                el.dispatchEvent(new Event('change', { bubbles: true }));
              };
              setVal(pw, $pJson);
              const form = pw.closest('form') || document;
              const u = form.querySelector('input[type="email"], input[name*="user" i], input[name*="email" i], input[name*="login" i], input[type="text"]');
              if (u) setVal(u, $uJson);
            })();
        """.trimIndent()
        return "javascript:${Uri.encode(js)}"
    }

    fun injectIntoSession(session: GeckoSession?, entry: PasswordEntry) {
        if (session == null) return
        session.loadUri(buildInjectScript(entry.username, entry.password))
    }
}

@Composable
fun QuickFillBanner(
    currentUrl: String,
    vault: PasswordVault,
    session: GeckoSession?,
    isPersian: Boolean
) {
    val context = LocalContext.current
    val matches = remember(currentUrl) {
        if (currentUrl.startsWith("http", true)) vault.findMatchingForUrl(currentUrl) else emptyList()
    }
    if (matches.isEmpty()) return
    val first = matches.first()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 4.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = first.username.ifBlank { if (isPersian) "رمز ذخیره‌شده" else "Saved login" },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isPersian) "برای پر کردن مستقیم لمس کنید" else "Tap to fill credentials",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = {
                    QuickFillInjector.injectIntoSession(session, first)
                    Toast.makeText(
                        context,
                        if (isPersian) "نام کاربری و رمز جایگذاری شد" else "Credentials filled",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(if (isPersian) "پر کردن" else "Fill", fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun SavePasswordPromptDialog(
    initialSite: String,
    initialUser: String,
    initialPass: String,
    vault: PasswordVault,
    isPersian: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var site by remember { mutableStateOf(initialSite) }
    var user by remember { mutableStateOf(initialUser) }
    var pass by remember { mutableStateOf(initialPass) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Save, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(if (isPersian) "ذخیره‌ی رمز عبور؟" else "Save Password?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = site, onValueChange = { site = it }, label = { Text(if (isPersian) "سایت" else "Site") }, singleLine = true)
                OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text(if (isPersian) "نام کاربری" else "Username") }, singleLine = true)
                OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text(if (isPersian) "رمز عبور" else "Password") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (site.isNotBlank() && pass.isNotBlank()) {
                    vault.upsertLogin(site, user, pass)
                    Toast.makeText(context, if (isPersian) "رمز ذخیره شد" else "Password saved", Toast.LENGTH_SHORT).show()
                }
                onDismiss()
            }) { Text(if (isPersian) "ذخیره" else "Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (isPersian) "الان نه" else "Not now") }
        }
    )
}
