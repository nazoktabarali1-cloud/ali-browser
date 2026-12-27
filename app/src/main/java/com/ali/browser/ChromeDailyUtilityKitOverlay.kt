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
import kotlin.math.ceil

private enum class DailyUtilityTab(val fa: String, val en: String) {
    LINK_BUILDER("سازنده لینک", "Link Builder"),
    SPLIT_BILL("تقسیم دنگ", "Split Bill"),
    UTM("سازنده UTM", "UTM Builder"),
    CASE_STUDIO("تبدیل حروف", "Case Studio"),
    FUEL_CALC("هزینه سفر", "Trip Fuel"),
    TYPING("تست تایپ", "Typing Test")
}

private object DailyUtilityHelper {
    fun copy(context: Context, text: String, isPersian: Boolean) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ali_daily_kit", text))
        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
    }

    fun share(context: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, null)) }
    }

    fun toWords(input: String): List<String> {
        return input.replace(Regex("[_\\-]+"), " ")
            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
    }
}

@Composable
fun ChromeDailyUtilityKitOverlay(
    currentUrl: String,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(DailyUtilityTab.LINK_BUILDER) }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Handyman, contentDescription = null, tint = Color(0xFF00E5FF))
                    Text(
                        text = if (isPersian) "کیت کاربردی روزمره (۶ ابزار)" else "Daily Utility Kit (6 Tools)",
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
                DailyUtilityTab.values().forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(if (isPersian) tab.fa else tab.en, fontSize = 12.sp) }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    DailyUtilityTab.LINK_BUILDER -> SmartLinkBuilderTool(currentUrl, isPersian, onOpenUrl, onClose)
                    DailyUtilityTab.SPLIT_BILL -> SplitBillTool(isPersian)
                    DailyUtilityTab.UTM -> UtmBuilderTool(currentUrl, isPersian, onOpenUrl)
                    DailyUtilityTab.CASE_STUDIO -> CaseStudioTool(isPersian)
                    DailyUtilityTab.FUEL_CALC -> FuelTripTool(isPersian)
                    DailyUtilityTab.TYPING -> TypingSpeedTool(isPersian)
                }
            }
        }
    }
}

/* 1. Smart Link & QR Payload Builder */
@Composable
private fun SmartLinkBuilderTool(
    currentUrl: String,
    isPersian: Boolean,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf("wa") }
    var target by remember(currentUrl) { mutableStateOf("") }
    var message by remember { mutableStateOf(currentUrl) }

    val built = remember(mode, target, message) {
        val cleanPhone = target.filter { it.isDigit() }
        when (mode) {
            "wa" -> "https://wa.me/$cleanPhone?text=${Uri.encode(message)}"
            "tg" -> "https://t.me/${target.trim().removePrefix("@")}"
            "mail" -> "mailto:${target.trim()}?subject=${Uri.encode("Ali Browser")}&body=${Uri.encode(message)}"
            "wifi" -> "WIFI:T:WPA;S:${target.trim()};P:${message};;"
            else -> "https://api.qrserver.com/v1/create-qr-code/?size=360x360&data=${Uri.encode(message.ifBlank { target })}"
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("wa" to "WhatsApp", "tg" to "Telegram", "mail" to "Email", "wifi" to "Wi-Fi", "qr" to "QR Link").forEach { (id, label) ->
                FilterChip(selected = mode == id, onClick = { mode = id }, label = { Text(label, fontSize = 11.sp) })
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = target,
                onValueChange = { target = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = {
                    Text(
                        when (mode) {
                            "wa" -> "Phone (e.g. 98912...)"
                            "tg" -> "Username (@user)"
                            "mail" -> "Email Address"
                            "wifi" -> "Wi-Fi Name (SSID)"
                            else -> "Optional Label"
                        }
                    )
                }
            )
            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (mode == "wifi") "Wi-Fi Password" else "Text / URL") },
                minLines = 2
            )
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(built, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFF00E5FF))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(modifier = Modifier.weight(1f), onClick = { DailyUtilityHelper.copy(context, built, isPersian) }) {
                        Text(if (isPersian) "کپی" else "Copy")
                    }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { DailyUtilityHelper.share(context, built) }) {
                        Text(if (isPersian) "ارسال" else "Share")
                    }
                    if (built.startsWith("http")) {
                        OutlinedButton(onClick = { onOpenUrl(built); onClose() }) {
                            Text(if (isPersian) "باز کردن" else "Open")
                        }
                    }
                }
            }
        }
    }
}

/* 2. Split Bill Calculator */
@Composable
private fun SplitBillTool(isPersian: Boolean) {
    val context = LocalContext.current
    var totalStr by remember { mutableStateOf("1200000") }
    var peopleStr by remember { mutableStateOf("4") }
    var tipStr by remember { mutableStateOf("10") }

    val total = totalStr.toDoubleOrNull() ?: 0.0
    val people = (peopleStr.toIntOrNull() ?: 1).coerceAtLeast(1)
    val tipPct = (tipStr.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val tipAmount = total * (tipPct / 100.0)
    val grandTotal = total + tipAmount
    val perPerson = grandTotal / people

    val report = if (isPersian) {
        "مبلغ کل: ${String.format("%,.0f", total)}\nانعام/مالیات (${tipPct}%): ${String.format("%,.0f", tipAmount)}\nجمع نهایی: ${String.format("%,.0f", grandTotal)}\nسهم هر نفر ($people نفر): ${String.format("%,.0f", perPerson)}"
    } else {
        "Subtotal: ${String.format("%,.0f", total)}\nTip/Tax (${tipPct}%): ${String.format("%,.0f", tipAmount)}\nTotal: ${String.format("%,.0f", grandTotal)}\nPer person ($people): ${String.format("%,.0f", perPerson)}"
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = totalStr, onValueChange = { totalStr = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (isPersian) "مبلغ صورتحساب" else "Bill Total") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = peopleStr, onValueChange = { peopleStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "تعداد نفرات" else "People") }, singleLine = true)
                OutlinedTextField(value = tipStr, onValueChange = { tipStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "انعام / مالیات (%)" else "Tip / Tax (%)") }, singleLine = true)
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(report, fontSize = 13.sp, lineHeight = 22.sp, color = Color(0xFF00E5FF))
                Button(modifier = Modifier.fillMaxWidth(), onClick = { DailyUtilityHelper.copy(context, report, isPersian) }) {
                    Text(if (isPersian) "کپی گزارش تقسیم دنگ" else "Copy Summary")
                }
            }
        }
    }
}

/* 3. UTM Campaign Link Builder */
@Composable
private fun UtmBuilderTool(currentUrl: String, isPersian: Boolean, onOpenUrl: (String) -> Unit) {
    val context = LocalContext.current
    var baseUrl by remember(currentUrl) { mutableStateOf(currentUrl.ifBlank { "https://example.com" }) }
    var source by remember { mutableStateOf("telegram") }
    var medium by remember { mutableStateOf("social") }
    var campaign by remember { mutableStateOf("launch") }

    val built = remember(baseUrl, source, medium, campaign) {
        val raw = if (baseUrl.startsWith("http", true)) baseUrl.trim() else "https://${baseUrl.trim()}"
        runCatching {
            val b = Uri.parse(raw).buildUpon()
            if (source.isNotBlank()) b.appendQueryParameter("utm_source", source.trim())
            if (medium.isNotBlank()) b.appendQueryParameter("utm_medium", medium.trim())
            if (campaign.isNotBlank()) b.appendQueryParameter("utm_campaign", campaign.trim())
            b.build().toString()
        }.getOrDefault(raw)
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Base URL") }, singleLine = true)
            OutlinedTextField(value = source, onValueChange = { source = it }, modifier = Modifier.fillMaxWidth(), label = { Text("utm_source") }, singleLine = true)
            OutlinedTextField(value = medium, onValueChange = { medium = it }, modifier = Modifier.fillMaxWidth(), label = { Text("utm_medium") }, singleLine = true)
            OutlinedTextField(value = campaign, onValueChange = { campaign = it }, modifier = Modifier.fillMaxWidth(), label = { Text("utm_campaign") }, singleLine = true)
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(built, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFF00E5FF))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(modifier = Modifier.weight(1f), onClick = { DailyUtilityHelper.copy(context, built, isPersian) }) {
                        Text(if (isPersian) "کپی لینک" else "Copy URL")
                    }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { onOpenUrl(built) }) {
                        Text(if (isPersian) "باز کردن" else "Open")
                    }
                }
            }
        }
    }
}

/* 4. Case Studio & Line Sorter */
@Composable
private fun CaseStudioTool(isPersian: Boolean) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp),
            placeholder = { Text(if (isPersian) "متن خود را اینجا وارد کنید..." else "Enter text here...") }
        )
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(onClick = { text = text.uppercase() }, label = { Text("UPPER") })
            AssistChip(onClick = { text = text.lowercase() }, label = { Text("lower") })
            AssistChip(onClick = {
                text = DailyUtilityHelper.toWords(text).joinToString(" ") { w ->
                    w.lowercase().replaceFirstChar { it.uppercase() }
                }
            }, label = { Text("Title Case") })
            AssistChip(onClick = {
                val words = DailyUtilityHelper.toWords(text)
                text = words.mapIndexed { idx, w ->
                    if (idx == 0) w.lowercase() else w.lowercase().replaceFirstChar { it.uppercase() }
                }.joinToString("")
            }, label = { Text("camelCase") })
            AssistChip(onClick = {
                text = DailyUtilityHelper.toWords(text).joinToString("_") { it.lowercase() }
            }, label = { Text("snake_case") })
            AssistChip(onClick = {
                text = DailyUtilityHelper.toWords(text).joinToString("-") { it.lowercase() }
            }, label = { Text("kebab-case") })
            AssistChip(onClick = {
                text = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
            }, label = { Text(if (isPersian) "حذف تکراری" else "Dedupe") })
            AssistChip(onClick = {
                text = text.lines().filter { it.isNotBlank() }.sorted().joinToString("\n")
            }, label = { Text(if (isPersian) "مرتب‌سازی" else "Sort A-Z") })
        }
        Button(modifier = Modifier.fillMaxWidth(), enabled = text.isNotBlank(), onClick = {
            DailyUtilityHelper.copy(context, text, isPersian)
        }) { Text(if (isPersian) "کپی خروجی" else "Copy Result") }
    }
}

/* 5. Fuel & Trip Cost Calculator */
@Composable
private fun FuelTripTool(isPersian: Boolean) {
    var distStr by remember { mutableStateOf("250") }
    var consStr by remember { mutableStateOf("7.5") }
    var priceStr by remember { mutableStateOf("3000") }
    var passengersStr by remember { mutableStateOf("2") }

    val dist = distStr.toDoubleOrNull() ?: 0.0
    val cons = consStr.toDoubleOrNull() ?: 0.0
    val price = priceStr.toDoubleOrNull() ?: 0.0
    val passengers = (passengersStr.toIntOrNull() ?: 1).coerceAtLeast(1)

    val litersNeeded = (dist / 100.0) * cons
    val totalCost = litersNeeded * price
    val perPerson = totalCost / passengers

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = distStr, onValueChange = { distStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "مسافت (km)" else "Distance (km)") }, singleLine = true)
                OutlinedTextField(value = consStr, onValueChange = { consStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "مصرف (L/100km)" else "L/100km") }, singleLine = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = priceStr, onValueChange = { priceStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "قیمت هر لیتر" else "Price / Liter") }, singleLine = true)
                OutlinedTextField(value = passengersStr, onValueChange = { passengersStr = it }, modifier = Modifier.weight(1f), label = { Text(if (isPersian) "تعداد سرنشین" else "Passengers") }, singleLine = true)
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (isPersian) "سوخت مورد نیاز" else "Fuel Needed", fontSize = 13.sp)
                    Text(String.format("%.2f L", litersNeeded), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF00E5FF))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (isPersian) "هزینه‌ی کل سوخت" else "Total Fuel Cost", fontSize = 13.sp)
                    Text(String.format("%,.0f", totalCost), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFFFFB300))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (isPersian) "سهم هر نفر" else "Cost per Person", fontSize = 13.sp)
                    Text(String.format("%,.0f", perPerson), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF00E676))
                }
            }
        }
    }
}

/* 6. Typing Speed & Accuracy Test */
@Composable
private fun TypingSpeedTool(isPersian: Boolean) {
    val sample = remember { "fast secure mobile browser with pure black amoled design" }
    var typed by remember { mutableStateOf("") }
    var startMs by remember { mutableStateOf<Long?>(null) }
    var endMs by remember { mutableStateOf<Long?>(null) }

    val correctChars = remember(typed) {
        typed.indices.count { i -> i < sample.length && typed[i] == sample[i] }
    }
    val accuracy = remember(typed, correctChars) {
        if (typed.isEmpty()) 100.0 else (correctChars.toDouble() / typed.length.toDouble()) * 100.0
    }
    val wpm = remember(typed, startMs, endMs) {
        val s = startMs ?: return@remember 0
        val e = endMs ?: System.currentTimeMillis()
        val minutes = ((e - s).coerceAtLeast(500L)) / 60000.0
        ceil((typed.length / 5.0) / minutes).toInt()
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(sample, fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = Color(0xFF00E5FF), modifier = Modifier.padding(14.dp))
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = typed,
                onValueChange = { next ->
                    if (startMs == null && next.isNotEmpty()) startMs = System.currentTimeMillis()
                    typed = next
                    if (next == sample) endMs = System.currentTimeMillis()
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (isPersian) "متن بالا را تایپ کنید" else "Type the text above") },
                minLines = 2
            )
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceAround) {
                Text("WPM: $wpm", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontFamily = FontFamily.Monospace)
                Text(String.format("Accuracy: %.1f%%", accuracy), fontWeight = FontWeight.Bold, color = Color(0xFF00E676), fontFamily = FontFamily.Monospace)
            }
        }
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = { typed = ""; startMs = null; endMs = null }
        ) { Text(if (isPersian) "شروع مجدد" else "Reset") }
    }
}
