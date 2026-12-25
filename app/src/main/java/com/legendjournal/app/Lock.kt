package com.legendjournal.app

import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** The PIN is kept only as a salted hash on this phone. It is not part of backups. */
object Pin {
    private fun prefs(c: Context) = c.getSharedPreferences("lock", Context.MODE_PRIVATE)
    private fun hash(pin: String, salt: ByteArray) = Base64.encodeToString(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 100_000, 256)).encoded,
        Base64.NO_WRAP)

    fun isSet(c: Context) = prefs(c).contains("hash")
    fun set(c: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(c).edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP)).putString("hash", hash(pin, salt)).apply()
    }
    fun matches(c: Context, pin: String) =
        hash(pin, Base64.decode(prefs(c).getString("salt", ""), Base64.NO_WRAP)) == prefs(c).getString("hash", "")
    fun remove(c: Context) = prefs(c).edit().clear().apply()
}

private fun fingerprint(context: Context, onSuccess: () -> Unit) {
    if (Build.VERSION.SDK_INT < 28) return
    BiometricPrompt.Builder(context).setTitle("Unlock Legend Journal")
        .setNegativeButton("Use PIN", context.mainExecutor) { _, _ -> }
        .build()
        .authenticate(CancellationSignal(), context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onSuccess()
        })
}

@Composable fun PinField(value: String, label: String, onChange: (String) -> Unit) =
    OutlinedTextField(value, { onChange(it.filter(Char::isDigit).take(8)) }, label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))

@Composable fun LockScreen(onUnlock: () -> Unit) {
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false,
        dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Legend Journal is locked", style = MaterialTheme.typography.titleLarge)
                PinField(pin, "PIN") { pin = it; wrong = false }
                if (wrong) Text("That PIN did not match.")
                BigButton("Unlock", Modifier.fillMaxWidth()) { if (Pin.matches(context, pin)) onUnlock() else wrong = true }
                if (Build.VERSION.SDK_INT >= 28) BigButton("Use fingerprint", Modifier.fillMaxWidth()) { fingerprint(context, onUnlock) }
            }
        }
    }
}

@Composable fun LockSettings() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(Pin.isSet(context)) }
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    Text("App lock", style = MaterialTheme.typography.titleLarge)
    if (on) {
        PinField(pin, "Current PIN") { pin = it }
        BigButton("Turn off lock", Modifier.fillMaxWidth()) { if (Pin.matches(context, pin)) { Pin.remove(context); on = false; pin = "" } }
    } else {
        PinField(pin, "New PIN (4 to 8 numbers)") { pin = it }
        PinField(again, "Type it again") { again = it }
        BigButton("Turn on lock", Modifier.fillMaxWidth()) {
            if (pin.length >= 4 && pin == again) { Pin.set(context, pin); on = true; pin = ""; again = "" }
        }
    }
}
