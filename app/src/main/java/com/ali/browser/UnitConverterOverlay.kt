package com.ali.browser

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun UnitConverterOverlay(
    isPersian: Boolean,
    onClose: () -> Unit
) {
    var category by remember { mutableStateOf(0) } // 0=Data, 1=Length, 2=Weight, 3=Temp
    var inputStr by remember { mutableStateOf("1") }
    var fromIdx by remember { mutableStateOf(0) }

    val value = inputStr.toDoubleOrNull() ?: 0.0

    val outputs: List<Pair<String, String>> = remember(category, value, fromIdx) {
        when (category) {
            0 -> {
                val units = listOf("MB", "GB", "KB", "TB")
                val factors = listOf(1024.0 * 1024.0, 1024.0 * 1024.0 * 1024.0, 1024.0, 1024.0 * 1024.0 * 1024.0 * 1024.0)
                val baseBytes = value * factors[fromIdx.coerceIn(0, units.lastIndex)]
                units.mapIndexed { i, u -> u to "%.4f".format(baseBytes / factors[i]) }
            }
            1 -> {
                val units = listOf("m", "km", "cm", "inch")
                val factors = listOf(1.0, 1000.0, 0.01, 0.0254)
                val baseM = value * factors[fromIdx.coerceIn(0, units.lastIndex)]
                units.mapIndexed { i, u -> u to "%.4f".format(baseM / factors[i]) }
            }
            2 -> {
                val units = listOf("kg", "g", "lb", "oz")
                val factors = listOf(1.0, 0.001, 0.453592, 0.0283495)
                val baseKg = value * factors[fromIdx.coerceIn(0, units.lastIndex)]
                units.mapIndexed { i, u -> u to "%.4f".format(baseKg / factors[i]) }
            }
            else -> {
                val units = listOf("°C", "°F", "K")
                val c = when (fromIdx.coerceIn(0, 2)) {
                    1 -> (value - 32.0) * 5.0 / 9.0
                    2 -> value - 273.15
                    else -> value
                }
                listOf(
                    "°C" to "%.2f".format(c),
                    "°F" to "%.2f".format(c * 9.0 / 5.0 + 32.0),
                    "K" to "%.2f".format(c + 273.15)
                )
            }
        }
    }

    val currentUnitLabels = when (category) {
        0 -> listOf("MB", "GB", "KB", "TB")
        1 -> listOf("m", "km", "cm", "inch")
        2 -> listOf("kg", "g", "lb", "oz")
        else -> listOf("°C", "°F", "K")
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isPersian) "مبدل سریع واحدها" else "Unit Converter",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    0 to (if (isPersian) "داده" else "Data"),
                    1 to (if (isPersian) "طول" else "Length"),
                    2 to (if (isPersian) "وزن" else "Weight"),
                    3 to (if (isPersian) "دما" else "Temp")
                ).forEach { (idx, label) ->
                    FilterChip(
                        selected = category == idx,
                        onClick = { category = idx; fromIdx = 0 },
                        label = { Text(label) }
                    )
                }
            }

            OutlinedTextField(
                value = inputStr,
                onValueChange = { inputStr = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (isPersian) "مقدار ورودی" else "Input Value") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )

            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                currentUnitLabels.forEachIndexed { i, u ->
                    FilterChip(selected = fromIdx == i, onClick = { fromIdx = i }, label = { Text(u) })
                }
            }

            outputs.forEach { (unit, formatted) ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(unit, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 15.sp)
                        Text(formatted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
