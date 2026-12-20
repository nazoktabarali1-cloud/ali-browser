package com.ali.browser

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun AiAssistantOverlay(
    currentUrl: String,
    currentTitle: String,
    ttsReader: TtsReader,
    isPersian: Boolean,
    extractText: suspend (String) -> String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var config by remember { mutableStateOf(AiAssistantClient.loadConfig(context)) }
    var showConfigDialog by remember { mutableStateOf(false) }
    var messages by remember { mutableStateOf(listOf<AiChatMessage>()) }
    var inputText by remember { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var cachedPageText by remember(currentUrl) { mutableStateOf("") }

    suspend fun ensurePageText(): String {
        if (cachedPageText.isNotBlank()) return cachedPageText
        if (currentUrl.isBlank()) return ""
        val extracted = extractText(currentUrl).take(12_000)
        cachedPageText = extracted
        return extracted
    }

    fun sendToAi(displayLabel: String, systemPrompt: String, buildUserPrompt: suspend () -> String) {
        if (isBusy) return
        if (config.apiKey.isBlank()) {
            showConfigDialog = true
            Toast.makeText(
                context,
                if (isPersian) "ابتدا کلید API را وارد کنید" else "Please set your API key first",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        messages = messages + AiChatMessage(isUser = true, text = displayLabel)
        isBusy = true
        scope.launch {
            val prompt = buildUserPrompt()
            val result = AiAssistantClient.ask(config, systemPrompt, prompt)
            isBusy = false
            result.onSuccess { reply ->
                messages = messages + AiChatMessage(isUser = false, text = reply)
            }.onFailure { err ->
                messages = messages + AiChatMessage(
                    isUser = false,
                    text = (if (isPersian) "خطا: " else "Error: ") + (err.message ?: "Unknown")
                )
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isPersian) "دستیار هوشمند و TTS" else "AI Assistant & TTS",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    if (ttsReader.isSpeaking.value) {
                        IconButton(onClick = { ttsReader.stop() }) {
                            Icon(Icons.Default.StopCircle, contentDescription = "Stop TTS", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    IconButton(onClick = { showConfigDialog = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "API Settings")
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = {
                        sendToAi(
                            displayLabel = if (isPersian) "خلاصه صفحه فعلی" else "Summarize current page",
                            systemPrompt = if (isPersian) "تو دستیار خلاصه‌سازی مرورگر هستی. متن صفحه را کوتاه، دقیق و با بولت‌پوینت فارسی خلاصه کن."
                            else "You are a browser assistant. Summarize the page concisely with bullet points."
                        ) {
                            val t = ensurePageText()
                            "Title: $currentTitle\nURL: $currentUrl\n\nContent:\n$t"
                        }
                    },
                    label = { Text(if (isPersian) "خلاصه صفحه" else "Summarize") },
                    leadingIcon = { Icon(Icons.Default.Summarize, null, modifier = Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = {
                        sendToAi(
                            displayLabel = if (isPersian) "ترجمه صفحه به فارسی" else "Translate page to Persian",
                            systemPrompt = "متن زیر را با لحن طبیعی و دقیق به فارسی ترجمه کن."
                        ) {
                            ensurePageText().take(8_000)
                        }
                    },
                    label = { Text(if (isPersian) "ترجمه به فارسی" else "To Persian") },
                    leadingIcon = { Icon(Icons.Default.Translate, null, modifier = Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = {
                        sendToAi(
                            displayLabel = if (isPersian) "ترجمه صفحه به انگلیسی" else "Translate page to English",
                            systemPrompt = "Translate the following webpage text clearly into English."
                        ) {
                            ensurePageText().take(8_000)
                        }
                    },
                    label = { Text(if (isPersian) "ترجمه به انگلیسی" else "To English") },
                    leadingIcon = { Icon(Icons.Default.GTranslate, null, modifier = Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = {
                        scope.launch {
                            val text = ensurePageText()
                            if (text.isNotBlank()) {
                                ttsReader.speak(text.take(6_000))
                            } else {
                                Toast.makeText(
                                    context,
                                    if (isPersian) "متنی برای خواندن پیدا نشد" else "No readable text found",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    label = { Text(if (isPersian) "خواندن صفحه (TTS)" else "Read Aloud") },
                    leadingIcon = { Icon(Icons.Default.VolumeUp, null, modifier = Modifier.size(16.dp)) }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isPersian) "سرعت خوانش:" else "TTS speed:",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                listOf(0.8f, 1.0f, 1.25f, 1.5f).forEach { r ->
                    FilterChip(
                        selected = kotlin.math.abs(ttsReader.speechRate.value - r) < 0.05f,
                        onClick = { ttsReader.setRate(r) },
                        label = { Text("${r}x", fontSize = 11.sp) }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isPersian) "سؤالی درباره این صفحه بپرس یا از دکمه‌های سریع بالا استفاده کن."
                                else "Ask anything about this page or tap a quick action above.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
                items(messages, key = { it.id }) { msg ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (msg.isUser) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(msg.text, fontSize = 14.sp, lineHeight = 20.sp)
                            if (!msg.isUser) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    IconButton(
                                        onClick = { ttsReader.speak(msg.text) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.VolumeUp, contentDescription = "Speak", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (isBusy) {
                    item {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(if (isPersian) "در حال پردازش..." else "Thinking...", fontSize = 12.sp)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(if (isPersian) "سؤال درباره این صفحه..." else "Ask about this page...") },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp)
                )
                Spacer(Modifier.width(6.dp))
                FilledIconButton(
                    onClick = {
                        val q = inputText.trim()
                        if (q.isNotEmpty()) {
                            inputText = ""
                            sendToAi(
                                displayLabel = q,
                                systemPrompt = if (isPersian) "تو دستیار مرورگر Ali Browser هستی. بر اساس محتوای صفحه و دانش عمومی دقیق پاسخ بده."
                                else "You are the Ali Browser AI assistant. Answer clearly using the page context when relevant."
                            ) {
                                val t = ensurePageText().take(8_000)
                                if (t.isNotBlank()) "Page: $currentTitle ($currentUrl)\n\n$t\n\nQuestion: $q" else q
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.Send, contentDescription = "Send")
                }
            }
        }
    }

    if (showConfigDialog) {
        var baseUrl by remember { mutableStateOf(config.apiBaseUrl) }
        var apiKey by remember { mutableStateOf(config.apiKey) }
        var model by remember { mutableStateOf(config.model) }

        AlertDialog(
            onDismissRequest = { showConfigDialog = false },
            title = { Text(if (isPersian) "تنظیمات API هوش مصنوعی" else "AI API Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Endpoint URL") }, singleLine = true)
                        OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Model") }, singleLine = true)
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("API Key") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation()
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val next = AiConfig(baseUrl, apiKey, model)
                    config = next
                    AiAssistantClient.saveConfig(context, next)
                    showConfigDialog = false
                }) { Text(if (isPersian) "ذخیره" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = { showConfigDialog = false }) { Text(if (isPersian) "انصراف" else "Cancel") }
            }
        )
    }
}
