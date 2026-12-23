package com.ali.browser

import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.mozilla.geckoview.GeckoSession
import java.util.*

@Composable
fun VoiceSearchIconButton(
    isPersian: Boolean,
    onResult: (String) -> Unit
) {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) onResult(spoken)
    }

    IconButton(
        onClick = {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (isPersian) "fa-IR" else Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PROMPT, if (isPersian) "صحبت کنید..." else "Speak to search...")
            }
            runCatching { launcher.launch(intent) }
        },
        modifier = Modifier.size(32.dp)
    ) {
        Icon(Icons.Default.Mic, contentDescription = "Voice search", modifier = Modifier.size(18.dp))
    }
}

@Composable
fun VideoSpeedQuickBar(
    session: GeckoSession?,
    onEnterPip: () -> Unit
) {
    var speed by remember { mutableStateOf(1f) }
    val speeds = listOf(1f, 1.25f, 1.5f, 2f)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            speeds.forEach { s ->
                FilterChip(
                    selected = speed == s,
                    onClick = {
                        speed = s
                        val js = "document.querySelectorAll('video').forEach(v=>v.playbackRate=$s);"
                        session?.loadUri("javascript:${Uri.encode(js)}")
                    },
                    label = { Text("${s}x", fontSize = 11.sp) }
                )
            }
            IconButton(onClick = onEnterPip, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.PictureInPictureAlt, contentDescription = "PiP", modifier = Modifier.size(18.dp))
            }
        }
    }
}
