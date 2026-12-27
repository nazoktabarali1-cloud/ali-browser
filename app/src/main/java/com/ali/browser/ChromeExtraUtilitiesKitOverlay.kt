package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

private enum class ExtraKitTab(val fa: String, val en: String) {
    PERCENT("درصد و رشد", "% Change"),
    LIST_CLEAN("پاک‌ساز لیست", "List Cleaner"),
    MORSE("مورس و باینری", "Morse / Bin"),
    BMI("BMI و آب", "BMI & Water"),
    CLOCK("ساعت جهانی", "World Clock"),
    RANDOM("قرعه‌کشی", "Random")
}

private object ExtraKitHelper {
    val rng = SecureRandom()

    fun copy(context: Context, text: String, isPersian: Boolean) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ali_extra_kit", text))
        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
    }

    val morseMap = mapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".",
        'F' to "..-.", 'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---",
        'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.", 'O' to "---",
        'P' to ".--.", 'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-",
        'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-", 'Y' to "-.--",
        'Z' to "--..", '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--",
        '4' to "....-", '5' to ".....", '6' to "-....", '7' to "--...", '8' to "---..",
        '9' to "----.", ' ' to "/"
    )

    val reverseMorseMap = morseMap.entries.associate { (k, v) -> v to k }

    fun toMorse(input: String): String =
        input.uppercase().mapNotNull { morseMap[it] }.joinToString(" ")

    fun fromMorse(input: String): String =
        input.trim().split(Regex("\\s+")).mapNotNull { reverseMorseMap[it] }.joinToString("")

    fun toBinary(input: String): String =
        input.toByteArray(Charsets.UTF_8).joinToString(" ") { b ->
            Integer.toBinaryString(b.toInt() and 0xFF).padStart(8, '0')
        }

    fun fromBinary(input: String): String {
        val tokens = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val bytes = ByteArray(tokens.size) { i ->
            tokens[i].toInt(2).toByte()
        }
        return String(bytes, Charsets.UTF_8)
    }
}

@Composable
fun ChromeExtraUtilitiesKitOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(ExtraKitTab.PERCENT) }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Extension, contentDescription = null, tint = Color(0xFF00E5FF))
                    Text(
                        text = if (isPersian) "کیت ابزارهای تکمیلی (۶ ابزار)" else "Extra Utilities Kit (6 Tools)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF2F4F8)
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFFF2F4F8))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExtraKitTab.values().forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(if (isPersian) tab.fa else tab.en, fontSize = 12.sp) }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    ExtraKitTab.PERCENT -> PercentChangeTool(isPersian)
                    ExtraKitTab.LIST_CLEAN -> ListCleanerTool(isPersian)
                    ExtraKitTab.MORSE -> MorseBinaryTool(isPersian)
                    ExtraKitTab.BMI -> BmiWaterTool(isPersian)
                    ExtraKitTab.CLOCK -> WorldClockTool(isPersian)
                    ExtraKitTab.RANDOM -> RandomRaffleTool(isPersian)
                }
            }
        }
    }
}

/* 1. Percentage Change & Reverse Calculator */
@Composable
private fun PercentChangeTool(isPersian: Boolean) {
    var oldStr by remember { mutableStateOf("200") }
    var newStr by remember { mutableStateOf("250") }
    var rateStr by remember { mutableStateOf("10") }

    val oldVal = oldStr.toDoubleOrNull() ?: 0.0
    val newVal = newStr.toDoubleOrNull() ?: 0.0
    val rate = rateStr.toDoubleOrNull() ?: 0.0

    val diff = newVal - oldVal
    val pctChange = if (oldVal != 0.0) (diff / oldVal) * 100.0 else 0.0
    val reverseBeforeAdd = if (1.0 + rate / 100.0 != 0.0) newVal / (1.0 + rate / 100.0) else 0.0
    val reverseBeforeDisc = if (1.0 - rate / 100.0 != 0.0) newVal / (1.0 - rate / 100.0) else 0.0

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = oldStr, onValueChange = { oldStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "مقدار قبلی" else "Old Value") }, singleLine = true)
                OutlinedTextField(value = newStr, onValueChange = { newStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "مقدار جدید" else "New Value") }, singleLine = true)
            }
            OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (isPersian) "درصد معکوس (%)" else "Reverse Rate (%)") }, singleLine = true)
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExtraMetricRow(
                    if (isPersian) "اختلاف عددی" else "Difference",
                    String.format("%+,.2f", diff),
                    if (diff >= 0) Color(0xFF00E676) else Color(0xFFFF5252)
                )
                ExtraMetricRow(
                    if (isPersian) "درصد رشد / افت" else "% Change",
                    String.format("%+.2f%%", pctChange),
                    Color(0xFF00E5FF)
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                ExtraMetricRow(
                    if (isPersian) "مقدار قبل از +${rate}%" else "Before +${rate}%",
                    String.format("%,.2f", reverseBeforeAdd),
                    Color(0xFFFFB300)
                )
                ExtraMetricRow(
                    if (isPersian) "مقدار قبل از -${rate}%" else "Before -${rate}%",
                    String.format("%,.2f", reverseBeforeDisc),
                    Color(0xFFB388FF)
                )
            }
        }
    }
}

@Composable
private fun ExtraMetricRow(label: String, value: String, color: Color) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = color)
        }
    }
}

/* 2. List Cleaner & Formatter */
@Composable
private fun ListCleanerTool(isPersian: Boolean) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("banana\napple\napple\norange\ncherry") }
    var prefix by remember { mutableStateOf("- ") }
    val lineCount = remember(text) { text.lines().count { it.isNotBlank() } }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
            label = { Text(if (isPersian) "لیست ($lineCount خط)" else "List ($lineCount lines)") }
        )
        OutlinedTextField(
            value = prefix,
            onValueChange = { prefix = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(if (isPersian) "پیشوند دلخواه" else "Prefix") }
        )
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(onClick = {
                text = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
            }, label = { Text(if (isPersian) "حذف تکراری" else "Dedupe") })
            AssistChip(onClick = {
                text = text.lines().filter { it.isNotBlank() }.sortedBy { it.lowercase() }.joinToString("\n")
            }, label = { Text("A → Z") })
            AssistChip(onClick = {
                text = text.lines().filter { it.isNotBlank() }.sortedByDescending { it.lowercase() }.joinToString("\n")
            }, label = { Text("Z → A") })
            AssistChip(onClick = {
                text = text.lines().filter { it.isNotBlank() }.sortedBy { it.length }.joinToString("\n")
            }, label = { Text(if (isPersian) "بر اساس طول" else "By Len") })
            AssistChip(onClick = {
                text = text.lines().filter { it.isNotBlank() }.mapIndexed { i, l -> "${i + 1}. $l" }.joinToString("\n")
            }, label = { Text("1. 2. 3.") })
            AssistChip(onClick = {
                text = text.lines().filter { it.isNotBlank() }.joinToString("\n") { "$prefix$it" }
            }, label = { Text(if (isPersian) "افزودن پیشوند" else "Add Prefix") })
            AssistChip(onClick = {
                text = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
            }, label = { Text("CSV ,") })
        }
        Button(modifier = Modifier.fillMaxWidth(), enabled = text.isNotBlank(), onClick = {
            ExtraKitHelper.copy(context, text, isPersian)
        }) { Text(if (isPersian) "کپی خروجی" else "Copy Output") }
    }
}

/* 3. Morse & Binary Converter */
@Composable
private fun MorseBinaryTool(isPersian: Boolean) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("ALI BROWSER") }
    var output by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                label = { Text("Input (Text / Morse / Binary)") }
            )
        }
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { output = ExtraKitHelper.toMorse(input) }) { Text("→ Morse") }
            OutlinedButton(onClick = { output = ExtraKitHelper.fromMorse(input) }) { Text("Morse →") }
            OutlinedButton(onClick = { output = ExtraKitHelper.toBinary(input) }) { Text("→ Binary") }
            OutlinedButton(onClick = {
                output = runCatching { ExtraKitHelper.fromBinary(input) }.getOrElse { "Invalid binary" }
            }) { Text("Binary →") }
        }
        if (output.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(output, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color(0xFF00E5FF))
                    }
                    TextButton(onClick = { ExtraKitHelper.copy(context, output, isPersian) }) {
                        Text(if (isPersian) "کپی" else "Copy")
                    }
                }
            }
        }
    }
}

/* 4. BMI & Daily Hydration Estimator */
@Composable
private fun BmiWaterTool(isPersian: Boolean) {
    var weightStr by remember { mutableStateOf("75") }
    var heightStr by remember { mutableStateOf("178") }

    val w = weightStr.toDoubleOrNull() ?: 0.0
    val hCm = heightStr.toDoubleOrNull() ?: 0.0
    val hM = hCm / 100.0
    val bmi = if (w > 0 && hM > 0) w / (hM * hM) else 0.0
    val minNormal = if (hM > 0) 18.5 * hM * hM else 0.0
    val maxNormal = if (hM > 0) 24.9 * hM * hM else 0.0
    val waterLiters = if (w > 0) w * 0.033 else 0.0

    val category = when {
        bmi <= 0 -> "-"
        bmi < 18.5 -> if (isPersian) "کمبود وزن" else "Underweight"
        bmi < 25.0 -> if (isPersian) "نرمال" else "Normal"
        bmi < 30.0 -> if (isPersian) "اضافه‌وزن" else "Overweight"
        else -> if (isPersian) "چاقی" else "Obese"
    }
    val statusColor = when {
        bmi in 18.5..24.9 -> Color(0xFF00E676)
        bmi in 25.0..29.9 -> Color(0xFFFFB300)
        bmi > 0 -> Color(0xFFFF5252)
        else -> Color.Gray
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = weightStr, onValueChange = { weightStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "وزن (kg)" else "Weight (kg)") }, singleLine = true)
                OutlinedTextField(value = heightStr, onValueChange = { heightStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "قد (cm)" else "Height (cm)") }, singleLine = true)
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExtraMetricRow("BMI", String.format("%.1f (%s)", bmi, category), statusColor)
                ExtraMetricRow(
                    if (isPersian) "بازه وزن نرمال" else "Normal Range",
                    String.format("%.1f – %.1f kg", minNormal, maxNormal),
                    Color(0xFF00E5FF)
                )
                ExtraMetricRow(
                    if (isPersian) "آب روزانه (تقریبی)" else "Est. Daily Water",
                    String.format("%.2f L", waterLiters),
                    Color(0xFF42A5F5)
                )
            }
        }
    }
}

/* 5. Live World Clock */
@Composable
private fun WorldClockTool(isPersian: Boolean) {
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val zones = remember {
        listOf(
            "تهران" to "Asia/Tehran",
            "UTC" to "UTC",
            "دبی" to "Asia/Dubai",
            "استانبول" to "Europe/Istanbul",
            "لندن" to "Europe/London",
            "نیویورک" to "America/New_York",
            "توکیو" to "Asia/Tokyo"
        )
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        zones.forEach { (city, tzId) ->
            val fmt = SimpleDateFormat("HH:mm:ss  •  yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone(tzId)
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (isPersian) city else tzId.substringAfter('/'), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(fmt.format(Date(nowMs)), fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color(0xFF00E5FF))
                    }
                }
            }
        }
    }
}

/* 6. Random Number, Dice, Coin & Raffle Picker */
@Composable
private fun RandomRaffleTool(isPersian: Boolean) {
    var minStr by remember { mutableStateOf("1") }
    var maxStr by remember { mutableStateOf("100") }
    var namesInput by remember { mutableStateOf("علی\nسارا\nرضا\nمریم") }
    var resultText by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = minStr, onValueChange = { minStr = it }, modifier = Modifier.weight(1f), label = { Text("Min") }, singleLine = true)
                OutlinedTextField(value = maxStr, onValueChange = { maxStr = it }, modifier = Modifier.weight(1f), label = { Text("Max") }, singleLine = true)
            }
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = {
                val a = minStr.toIntOrNull() ?: 1
                val b = maxStr.toIntOrNull() ?: 100
                val lo = minOf(a, b)
                val hi = maxOf(a, b)
                val pick = lo + ExtraKitHelper.rng.nextInt((hi - lo + 1).coerceAtLeast(1))
                resultText = pick.toString()
            }) { Text(if (isPersian) "عدد تصادفی" else "Random #") }
            OutlinedButton(onClick = {
                resultText = "🎲 ${1 + ExtraKitHelper.rng.nextInt(6)}"
            }) { Text(if (isPersian) "تاس" else "Dice") }
            OutlinedButton(onClick = {
                resultText = if (ExtraKitHelper.rng.nextBoolean()) {
                    if (isPersian) "🪙 شیر" else "🪙 Heads"
                } else {
                    if (isPersian) "🪙 خط" else "🪙 Tails"
                }
            }) { Text(if (isPersian) "سکه" else "Coin") }
        }
        OutlinedTextField(
            value = namesInput,
            onValueChange = { namesInput = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
            label = { Text(if (isPersian) "اسامی قرعه‌کشی (هر خط یک نام)" else "Raffle entries (one per line)") }
        )
        Button(modifier = Modifier.fillMaxWidth(), onClick = {
            val list = namesInput.lines().map { it.trim() }.filter { it.isNotEmpty() }
            resultText = if (list.isEmpty()) "-" else list[ExtraKitHelper.rng.nextInt(list.size)]
        }) { Text(if (isPersian) "انتخاب برنده" else "Pick Winner") }

        if (resultText.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    Text(resultText, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                }
            }
        }
    }
}
