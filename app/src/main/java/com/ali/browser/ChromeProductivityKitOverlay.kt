package com.ali.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

private enum class ProductivityKitTab(val fa: String, val en: String) {
    GPA("محاسبه معدل", "GPA Calc"),
    BREATH("تنفس و آرامش", "Breathing"),
    TIMER("تایمر سریع", "Quick Timer"),
    FA_NORM("اصلاح متن فارسی", "FA Normalizer"),
    COMPOUND("بهره مرکب", "Compound"),
    TEMPLATES("چک‌لیست آماده", "Templates")
}

private object ProductivityKitUtil {
    fun copy(context: Context, text: String, isPersian: Boolean) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ali_prod_kit", text))
        Toast.makeText(context, if (isPersian) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
    }

    fun normalizePersian(input: String, stripDiacritics: Boolean, removeEmptyLines: Boolean): String {
        var s = input
            .replace('ي', 'ی')
            .replace('ى', 'ی')
            .replace('ك', 'ک')
            .replace('ة', 'ه')
            .replace('ؤ', 'و')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('\u0640', ' ') // tatweel/kashida
        if (stripDiacritics) {
            s = s.replace(Regex("[\u064B-\u065F\u0670]"), "")
        }
        val lines = s.lines().map { it.replace(Regex("[ \\t]+"), " ").trim() }
        return if (removeEmptyLines) lines.filter { it.isNotEmpty() }.joinToString("\n")
        else lines.joinToString("\n")
    }
}

@Composable
fun ChromeProductivityKitOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(ProductivityKitTab.GPA) }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Checklist, contentDescription = null, tint = Color(0xFF00E5FF))
                    Text(
                        text = if (isPersian) "کیت بهره‌وری و دانشجویی (۶ ابزار)" else "Productivity Kit (6 Tools)",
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
                ProductivityKitTab.values().forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(if (isPersian) tab.fa else tab.en, fontSize = 12.sp) }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    ProductivityKitTab.GPA -> GpaCalculatorTool(isPersian)
                    ProductivityKitTab.BREATH -> BreathingExerciseTool(isPersian)
                    ProductivityKitTab.TIMER -> QuickCountdownTimerTool(isPersian)
                    ProductivityKitTab.FA_NORM -> PersianNormalizerTool(isPersian)
                    ProductivityKitTab.COMPOUND -> CompoundGrowthTool(isPersian)
                    ProductivityKitTab.TEMPLATES -> PresetChecklistsTool(isPersian)
                }
            }
        }
    }
}

/* 1. Weighted GPA / Average Calculator */
private data class CourseEntry(val name: String, val credits: Double, val grade: Double)

@Composable
private fun GpaCalculatorTool(isPersian: Boolean) {
    var nameInput by remember { mutableStateOf("") }
    var creditInput by remember { mutableStateOf("3") }
    var gradeInput by remember { mutableStateOf("18") }
    val courses = remember {
        mutableStateListOf(
            CourseEntry(if (isPersian) "مدیریت مالی" else "Financial Mgmt", 3.0, 18.0),
            CourseEntry(if (isPersian) "زبان تخصصی" else "English", 2.0, 17.5)
        )
    }

    val totalCredits = courses.sumOf { it.credits }
    val weightedSum = courses.sumOf { it.credits * it.grade }
    val gpa = if (totalCredits > 0.0) weightedSum / totalCredits else 0.0

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(if (isPersian) "معدل کل (وزن‌دار)" else "Weighted GPA", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(String.format("%.2f", gpa), fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF00E5FF))
                }
                Text(
                    if (isPersian) "مجموع واحد: ${String.format("%.1f", totalCredits)}" else "Credits: ${String.format("%.1f", totalCredits)}",
                    fontSize = 12.sp,
                    color = Color(0xFF00E676)
                )
            }
        }

        OutlinedTextField(
            value = nameInput,
            onValueChange = { nameInput = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(if (isPersian) "نام درس" else "Course Name") }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(value = creditInput, onValueChange = { creditInput = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text(if (isPersian) "واحد" else "Credits") })
                OutlinedTextField(value = gradeInput, onValueChange = { gradeInput = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text(if (isPersian) "نمره" else "Grade") })
            }
            Button(onClick = {
                val c = creditInput.toDoubleOrNull() ?: 0.0
                val g = gradeInput.toDoubleOrNull() ?: 0.0
                if (c > 0.0 && g >= 0.0) {
                    val label = nameInput.trim().ifBlank { if (isPersian) "درس ${courses.size + 1}" else "Course ${courses.size + 1}" }
                    courses.add(0, CourseEntry(label, c, g))
                    nameInput = ""
                }
            }) { Text(if (isPersian) "افزودن" else "Add") }
        }

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(courses) { idx, item ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                if (isPersian) "${item.credits} واحد • نمره ${item.grade}" else "${item.credits} cr • grade ${item.grade}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { courses.removeAt(idx) }) {
                            Icon(Icons.Default.Delete, null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

/* 2. Breathing Exercise (Box & 4-7-8) */
@Composable
private fun BreathingExerciseTool(isPersian: Boolean) {
    var mode by remember { mutableStateOf(0) } // 0 = Box (4-4-4-4), 1 = 4-7-8
    var running by remember { mutableStateOf(false) }
    var phaseIdx by remember { mutableStateOf(0) }
    var secLeft by remember { mutableStateOf(4) }

    val phases = remember(mode, isPersian) {
        if (mode == 0) {
            listOf(
                (if (isPersian) "دم" else "Inhale") to 4,
                (if (isPersian) "نگه‌دار" else "Hold") to 4,
                (if (isPersian) "بازدم" else "Exhale") to 4,
                (if (isPersian) "نگه‌دار" else "Hold") to 4
            )
        } else {
            listOf(
                (if (isPersian) "دم" else "Inhale") to 4,
                (if (isPersian) "نگه‌دار" else "Hold") to 7,
                (if (isPersian) "بازدم" else "Exhale") to 8
            )
        }
    }

    LaunchedEffect(running, mode) {
        if (!running) return@LaunchedEffect
        phaseIdx = 0
        secLeft = phases[0].second
        while (running) {
            delay(1000L)
            if (secLeft > 1) {
                secLeft--
            } else {
                phaseIdx = (phaseIdx + 1) % phases.size
                secLeft = phases[phaseIdx].second
            }
        }
    }

    val currentPhase = phases.getOrElse(phaseIdx) { phases.first() }
    val progress = 1f - ((secLeft - 1).toFloat() / currentPhase.second.coerceAtLeast(1).toFloat())

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0; running = false; phaseIdx = 0; secLeft = 4 }, label = { Text("Box 4-4-4-4") })
            FilterChip(selected = mode == 1, onClick = { mode = 1; running = false; phaseIdx = 0; secLeft = 4 }, label = { Text("4-7-8") })
        }
        Spacer(Modifier.height(24.dp))
        Text(currentPhase.first, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
        Spacer(Modifier.height(8.dp))
        Text("$secLeft", fontSize = 64.sp, fontWeight = FontWeight.ExtraLight, fontFamily = FontFamily.Monospace, color = Color.White)
        Spacer(Modifier.height(14.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(0.75f).height(8.dp),
            color = Color(0xFF00E5FF)
        )
        Spacer(Modifier.height(22.dp))
        Button(onClick = { running = !running }) {
            Text(if (running) (if (isPersian) "توقف" else "Stop") else (if (isPersian) "شروع تمرین" else "Start"))
        }
    }
}

/* 3. Quick Countdown Timer */
@Composable
private fun QuickCountdownTimerTool(isPersian: Boolean) {
    var totalSeconds by remember { mutableStateOf(5 * 60) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(running) {
        while (running && totalSeconds > 0) {
            delay(1000L)
            totalSeconds--
        }
        if (totalSeconds == 0) running = false
    }

    val mm = totalSeconds / 60
    val ss = totalSeconds % 60

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = String.format("%02d:%02d", mm, ss),
            fontSize = 60.sp,
            fontWeight = FontWeight.ExtraLight,
            fontFamily = FontFamily.Monospace,
            color = if (totalSeconds == 0) Color(0xFFFF5252) else Color(0xFF00E5FF)
        )
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 3, 5, 10, 15, 30).forEach { mins ->
                AssistChip(
                    onClick = { running = false; totalSeconds = mins * 60 },
                    label = { Text("${mins}m") }
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(enabled = totalSeconds > 0, onClick = { running = !running }) {
                Text(if (running) (if (isPersian) "توقف" else "Pause") else (if (isPersian) "شروع" else "Start"))
            }
            OutlinedButton(onClick = { running = false; totalSeconds = 5 * 60 }) {
                Text(if (isPersian) "بازنشانی" else "Reset")
            }
        }
    }
}

/* 4. Persian Text Normalizer */
@Composable
private fun PersianNormalizerTool(isPersian: Boolean) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var stripDiacritics by remember { mutableStateOf(true) }
    var removeEmptyLines by remember { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
            placeholder = { Text(if (isPersian) "متن عربی/فارسی را برای یکدست‌سازی اینجا بگذارید..." else "Paste Persian/Arabic text to normalize...") }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = stripDiacritics, onClick = { stripDiacritics = !stripDiacritics }, label = { Text(if (isPersian) "حذف اعراب" else "No Diacritics") })
            FilterChip(selected = removeEmptyLines, onClick = { removeEmptyLines = !removeEmptyLines }, label = { Text(if (isPersian) "حذف خط خالی" else "No Blank Lines") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(modifier = Modifier.weight(1f), enabled = text.isNotBlank(), onClick = {
                text = ProductivityKitUtil.normalizePersian(text, stripDiacritics, removeEmptyLines)
            }) { Text(if (isPersian) "اصلاح متن" else "Normalize") }
            OutlinedButton(modifier = Modifier.weight(1f), enabled = text.isNotBlank(), onClick = {
                ProductivityKitUtil.copy(context, text, isPersian)
            }) { Text(if (isPersian) "کپی" else "Copy") }
        }
    }
}

/* 5. Compound Growth Calculator */
@Composable
private fun CompoundGrowthTool(isPersian: Boolean) {
    var initStr by remember { mutableStateOf("50000000") }
    var monthlyStr by remember { mutableStateOf("5000000") }
    var rateStr by remember { mutableStateOf("25") }
    var yearsStr by remember { mutableStateOf("5") }

    val init = initStr.toDoubleOrNull() ?: 0.0
    val monthly = monthlyStr.toDoubleOrNull() ?: 0.0
    val annualRate = (rateStr.toDoubleOrNull() ?: 0.0) / 100.0
    val years = (yearsStr.toIntOrNull() ?: 1).coerceIn(1, 50)

    val months = years * 12
    val monthlyRate = annualRate / 12.0
    var balance = init
    repeat(months) {
        balance = (balance + monthly) * (1.0 + monthlyRate)
    }
    val contributed = init + (monthly * months)
    val profit = balance - contributed

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = initStr, onValueChange = { initStr = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text(if (isPersian) "سرمایه اولیه" else "Initial") })
                OutlinedTextField(value = monthlyStr, onValueChange = { monthlyStr = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text(if (isPersian) "واریز ماهانه" else "Monthly") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text(if (isPersian) "سود سالانه (%)" else "Annual %") })
                OutlinedTextField(value = yearsStr, onValueChange = { yearsStr = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text(if (isPersian) "مدت (سال)" else "Years") })
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (isPersian) "کل واریزی" else "Contributed", fontSize = 13.sp)
                    Text(String.format("%,.0f", contributed), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (isPersian) "سود ترکیبی" else "Total Gain", fontSize = 13.sp)
                    Text(String.format("%,.0f", profit), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Color(0xFF00E676))
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (isPersian) "ارزش نهایی" else "Final Value", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(String.format("%,.0f", balance), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                }
            }
        }
    }
}

/* 6. Preset Checklists */
@Composable
private fun PresetChecklistsTool(isPersian: Boolean) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ali_preset_checklists", Context.MODE_PRIVATE) }
    var selectedPack by remember { mutableStateOf("presentation") }

    val defaultPacks = remember {
        mapOf(
            "presentation" to listOf("مرور اسلایدها", "چک کردن فونت و PDF", "شارژ گوشی/لپ‌تاپ", "تمرین تایم ارائه"),
            "exam" to listOf("کارت ورود به جلسه", "خودکار و ماشین‌حساب", "مرور فرمول‌ها", "خواب کافی شب قبل"),
            "travel" to listOf("مدارک شناسایی", "شارژر و پاوربانک", "داروهای ضروری", "بررسی آب‌وهوا")
        )
    }

    val stateMap = remember(selectedPack) {
        val saved = prefs.getString("pack_$selectedPack", null)
        val list = mutableStateListOf<Pair<String, Boolean>>()
        if (saved != null) {
            runCatching {
                val arr = JSONArray(saved)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(o.optString("t") to o.optBoolean("d"))
                }
            }
        }
        if (list.isEmpty()) {
            defaultPacks[selectedPack].orEmpty().forEach { list.add(it to false) }
        }
        list
    }

    fun persist() {
        val arr = JSONArray()
        stateMap.forEach { (t, d) -> arr.put(JSONObject().put("t", t).put("d", d)) }
        prefs.edit().putString("pack_$selectedPack", arr.toString()).apply()
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("presentation" to "ارائه", "exam" to "امتحان", "travel" to "سفر").forEach { (id, label) ->
                FilterChip(selected = selectedPack == id, onClick = { selectedPack = id }, label = { Text(label) })
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                for (i in stateMap.indices) stateMap[i] = stateMap[i].first to false
                persist()
            }) { Text(if (isPersian) "بازنشانی" else "Reset") }
        }

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(stateMap) { idx, (label, done) ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = done, onCheckedChange = {
                            stateMap[idx] = label to it
                            persist()
                        })
                        Text(
                            text = label,
                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                            color = if (done) Color.Gray else Color.White,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
