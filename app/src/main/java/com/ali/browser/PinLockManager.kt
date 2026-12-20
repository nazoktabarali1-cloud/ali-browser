package com.ali.browser

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.security.MessageDigest

class PinLockManager(context: Context) {
    private val prefs = context.getSharedPreferences("ali_pin_lock", Context.MODE_PRIVATE)

    fun isPinSet(): Boolean = !prefs.getString("pin_hash", null).isNullOrBlank()

    private fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun setPin(pin: String) {
        if (pin.length < 4) return
        prefs.edit().putString("pin_hash", hashPin(pin)).apply()
    }

    fun clearPin() {
        prefs.edit().remove("pin_hash").apply()
    }

    fun verify(pin: String): Boolean {
        val saved = prefs.getString("pin_hash", null) ?: return true
        return saved == hashPin(pin)
    }
}

@Composable
fun PinLockGateDialog(
    pinManager: PinLockManager,
    isPersian: Boolean,
    isSetupMode: Boolean = false,
    onSuccess: () -> Unit,
    onCancel: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onCancel,
        shape = RoundedCornerShape(18.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = if (isSetupMode) {
                        if (isPersian) "تنظیم رمز امنیتی (PIN)" else "Set Security PIN"
                    } else {
                        if (isPersian) "ورود رمز امنیتی" else "Enter Security PIN"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 8) input = it; errorMsg = "" },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    label = { Text(if (isPersian) "رمز ۴ تا ۸ رقمی" else "4-8 digit PIN") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg.isNotBlank()) {
                    Text(errorMsg, fontSize = 12.sp, color = Color(0xFFFF5252))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (isSetupMode) {
                    if (input.length < 4) {
                        errorMsg = if (isPersian) "حداقل ۴ رقم وارد کنید" else "Enter at least 4 digits"
                    } else {
                        pinManager.setPin(input)
                        onSuccess()
                    }
                } else {
                    if (pinManager.verify(input)) {
                        onSuccess()
                    } else {
                        errorMsg = if (isPersian) "رمز اشتباه است" else "Incorrect PIN"
                    }
                }
            }) {
                Text(if (isPersian) "تأیید" else "Confirm")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(if (isPersian) "انصراف" else "Cancel")
            }
        }
    )
}
