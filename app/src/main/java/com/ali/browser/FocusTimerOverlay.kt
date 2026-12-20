package com.ali.browser

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun FocusTimerOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    var focusMinutes by remember { mutableStateOf(25) }
    var breakMinutes by remember { mutableStateOf(5) }
    var isBreak by remember { mutableStateOf(false) }
    var isRunning by remember { mutableStateOf(false) }
    var completedSessions by remember { mutableStateOf(0) }
    var secondsLeft by remember { mutableStateOf(25 * 60) }

    LaunchedEffect(isRunning, isBreak) {
        while (isRunning && secondsLeft > 0) {
            delay(1000L)
            secondsLeft--
        }
        if (isRunning && secondsLeft == 0) {
            isRunning = false
            if (!isBreak) {
                completedSessions++
                isBreak = true
                secondsLeft = breakMinutes * 60
            } else {
                isBreak = false
                secondsLeft = focusMinutes * 60
            }
        }
    }

    val mins = secondsLeft / 60
    val secs = secondsLeft % 60
    val totalSeconds = ((if (isBreak) breakMinutes else focusMinutes) * 60).coerceAtLeast(1)
    val progress = 1f - (secondsLeft.toFloat() / totalSeconds.toFloat())

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "تایمر تمرکز و مطالعه" else "Focus Timer",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            Spacer(Modifier.height(12.dp))

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = if (isBreak) {
                            if (isPersian) "زمان استراحت" else "Break Time"
                        } else {
                            if (isPersian) "زمان تمرکز" else "Focus Time"
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isBreak) Color(0xFF00E676) else MaterialTheme.colorScheme.primary
                    )

                    Text(
                        text = "%02d:%02d".format(mins, secs),
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Light
                    )

                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { isRunning = !isRunning }) {
                            Icon(if (isRunning) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (isRunning) (if (isPersian) "توقف" else "Pause")
                                else (if (isPersian) "شروع" else "Start")
                            )
                        }
                        OutlinedButton(onClick = {
                            isRunning = false
                            secondsLeft = (if (isBreak) breakMinutes else focusMinutes) * 60
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (isPersian) "ریست" else "Reset")
                        }
                    }

                    Text(
                        text = if (isPersian) "جلسات تکمیل‌شده: $completedSessions" else "Completed sessions: $completedSessions",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (isPersian) "زمان‌بندی آماده" else "Presets", fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Triple(15, 3, "15 / 3"),
                            Triple(25, 5, "25 / 5"),
                            Triple(50, 10, "50 / 10")
                        ).forEach { (f, b, label) ->
                            FilterChip(
                                selected = focusMinutes == f && breakMinutes == b,
                                onClick = {
                                    isRunning = false
                                    isBreak = false
                                    focusMinutes = f
                                    breakMinutes = b
                                    secondsLeft = f * 60
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }
    }
}
