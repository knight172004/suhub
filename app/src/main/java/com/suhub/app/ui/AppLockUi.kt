package com.suhub.app.ui

import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.AppLock
import com.suhub.app.LockPin
import com.suhub.app.Prefs
import com.suhub.app.Tokens

@Composable
fun AppLockScreen() {
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val biometric = Prefs.appLockBiometric(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    Column(
        modifier = Modifier.fillMaxSize().padding(Tokens.Space20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "SUHUB",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(Tokens.Space8.dp))
        Text("Enter your PIN", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Tokens.Space16.dp))
        OutlinedTextField(
            value = pin,
            onValueChange = { raw ->
                pin = raw.filter { it.isDigit() }.take(LockPin.MAX_LENGTH)
                error = null
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            shape = RoundedCornerShape(Tokens.Radius16.dp)
        )
        Spacer(Modifier.height(Tokens.Space12.dp))
        Button(
            onClick = {
                if (AppLock.unlock(context, pin)) {
                    pin = ""
                    error = null
                } else {
                    pin = ""
                    error = "Wrong PIN"
                }
            },
            enabled = pin.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(Tokens.Button.dp),
            shape = RoundedCornerShape(Tokens.Radius16.dp)
        ) { Text("Unlock") }
        error?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        }
        if (biometric) {
            Spacer(Modifier.height(Tokens.Space12.dp))
            OutlinedButton(
                onClick = { showBiometric(context) },
                modifier = Modifier.fillMaxWidth().height(Tokens.Button.dp),
                shape = RoundedCornerShape(Tokens.Radius16.dp)
            ) { Text("Fingerprint") }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun showBiometric(context: Context) {
    try {
        val executor = context.mainExecutor
        val prompt = BiometricPrompt.Builder(context)
            .setTitle("Unlock Suhub")
            .setNegativeButton("Use PIN", executor) { _, _ -> }
            .build()
        prompt.authenticate(
            CancellationSignal(),
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    AppLock.unlockWithBiometric()
                }
            }
        )
    } catch (_: Throwable) {
    }
}
