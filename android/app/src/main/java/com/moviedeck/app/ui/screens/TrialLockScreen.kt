package com.moviedeck.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.moviedeck.app.ui.theme.LocalDeckPalette
import com.moviedeck.app.ui.theme.tvFocused

/**
 * Shown once the 6-hour test-drive window is over and the app hasn't been
 * unlocked. The entered code is validated remotely (hashed against the
 * owner's codes.txt); a valid code permanently unlocks this device.
 */
@Composable
fun TrialLockScreen(
    onUnlockAttempt: suspend (code: String) -> Boolean
) {
    val palette = LocalDeckPalette.current
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("🍿", fontSize = 52.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            "Test drive over",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Thanks for trying MovieDeck! Your free 6 hours are done.\n" +
                "Get an unlock code from the person who shared the app and enter it below.",
            color = palette.textSecondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))

        OutlinedTextField(
            value = code,
            onValueChange = { code = it.uppercase(); error = null },
            label = { Text("Unlock code") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier
                .widthIn(max = 340.dp)
                .fillMaxWidth()
                .tvFocused(RoundedCornerShape(12.dp)),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.border,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                cursorColor = palette.accent,
                focusedLabelColor = palette.accent,
                unfocusedLabelColor = palette.textMuted
            )
        )

        error?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = palette.recordRose, fontSize = 12.5.sp)
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                if (checking) return@Button
                checking = true
                scope.launch {
                    val ok = runCatching { onUnlockAttempt(code) }.getOrDefault(false)
                    checking = false
                    if (!ok) error = "That code isn't valid right now — check it and try again."
                }
            },
            enabled = !checking,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .tvFocused(RoundedCornerShape(10.dp))
                .widthIn(max = 340.dp)
                .fillMaxWidth()
                .border(0.dp, Color.Transparent),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = Color.White
            )
        ) {
            if (checking) {
                CircularProgressIndicator(
                    modifier = Modifier.height(18.dp).widthIn(max = 18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
            } else {
                Text("🎟️ Unlock the full app", fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "Codes are verified online and unlock this device forever.",
            color = palette.textMuted,
            fontSize = 11.sp,
            textAlign = TextAlign.Center
        )
    }
}
