package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class ContextMenuPayload(
    val linkUrl: String? = null,
    val mediaUrl: String? = null,
    val title: String? = null,
    val isImage: Boolean = false
)

@Composable
fun BrowserContextMenuDialog(
    payload: ContextMenuPayload,
    isPersian: Boolean,
    onOpenNewTab: (String) -> Unit,
    onOpenIncognito: (String) -> Unit,
    onDownloadMedia: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val primaryUrl = payload.linkUrl?.takeIf { it.isNotBlank() }
        ?: payload.mediaUrl?.takeIf { it.isNotBlank() }
        ?: return

    fun copyText(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(
            context,
            if (isPersian) "کپی شد" else "Copied",
            Toast.LENGTH_SHORT
        ).show()
    }

    fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, "Share"))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!payload.title.isNullOrBlank()) {
                    Text(
                        text = payload.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = primaryUrl,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (!payload.linkUrl.isNullOrBlank()) {
                    ContextMenuRow(
                        icon = Icons.Default.Tab,
                        label = if (isPersian) "باز کردن لینک در تب جدید" else "Open link in new tab"
                    ) {
                        onOpenNewTab(payload.linkUrl)
                        onDismiss()
                    }
                    ContextMenuRow(
                        icon = Icons.Default.VisibilityOff,
                        label = if (isPersian) "باز کردن در تب ناشناس" else "Open in incognito tab"
                    ) {
                        onOpenIncognito(payload.linkUrl)
                        onDismiss()
                    }
                    ContextMenuRow(
                        icon = Icons.Default.ContentCopy,
                        label = if (isPersian) "کپی آدرس لینک" else "Copy link address"
                    ) {
                        copyText("link", payload.linkUrl)
                        onDismiss()
                    }
                    ContextMenuRow(
                        icon = Icons.Default.Share,
                        label = if (isPersian) "اشتراک‌گذاری لینک" else "Share link"
                    ) {
                        shareText(payload.linkUrl)
                        onDismiss()
                    }
                }

                if (!payload.mediaUrl.isNullOrBlank()) {
                    if (!payload.linkUrl.isNullOrBlank()) HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    ContextMenuRow(
                        icon = Icons.Default.Download,
                        label = if (payload.isImage) {
                            if (isPersian) "دانلود تصویر" else "Download image"
                        } else {
                            if (isPersian) "دانلود فایل رسانه" else "Download media"
                        }
                    ) {
                        onDownloadMedia(payload.mediaUrl)
                        onDismiss()
                    }
                    ContextMenuRow(
                        icon = Icons.Default.OpenInNew,
                        label = if (isPersian) "باز کردن تصویر/رسانه در تب جدید" else "Open media in new tab"
                    ) {
                        onOpenNewTab(payload.mediaUrl)
                        onDismiss()
                    }
                    ContextMenuRow(
                        icon = Icons.Default.Link,
                        label = if (isPersian) "کپی آدرس تصویر/رسانه" else "Copy media URL"
                    ) {
                        copyText("media", payload.mediaUrl)
                        onDismiss()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isPersian) "بستن" else "Close")
            }
        }
    )
}

@Composable
private fun ContextMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(text = label, fontSize = 14.sp)
    }
}
