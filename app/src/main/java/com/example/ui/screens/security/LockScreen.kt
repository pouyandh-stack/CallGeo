package com.example.ui.screens.security

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.security.SecurityManager
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralRed
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyCard
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NeonCyan
import kotlinx.coroutines.delay

@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var useTwoFactorMode by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var active2FACode by remember { mutableStateOf(SecurityManager.getActiveTwoFactorCode()) }
    var remainingSec by remember { mutableIntStateOf(SecurityManager.getRemainingTotpSeconds()) }

    LaunchedEffect(Unit) {
        while (true) {
            active2FACode = SecurityManager.getActiveTwoFactorCode()
            remainingSec = SecurityManager.getRemainingTotpSeconds()
            delay(1000)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightNavy)
            .padding(24.dp)
            .testTag("app_lock_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(NeonCyan.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(44.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "احراز هویت امن CallGeo",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = if (useTwoFactorMode) "کد ۶ رقمی احراز هویت دومرحله‌ای (TOTP) را وارد کنید" else "پین امنیتی ۴ رقمی خود را وارد نمایید (پیش‌فرض: 1234)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (useTwoFactorMode) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(NavyCard)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "کد TOTP فعال: $active2FACode (${remainingSec}s)",
                        color = AmberWarning,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // PIN Dots Indicator (LTR)
            val maxDigits = if (useTwoFactorMode) 6 else 4
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0 until maxDigits) {
                        val isFilled = i < enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(if (isFilled) NeonCyan else Color(0xFF1E293B))
                                .border(1.5.dp, if (isFilled) NeonCyan else NavyCardBorder, CircleShape)
                        )
                    }
                }
            }

            errorMessage?.let { error ->
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = error,
                    color = CoralRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Keypad strictly LTR: 1 2 3 / 4 5 6 / 7 8 9
            val pinKeys = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("bio", "0", "del")
            )

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(
                    modifier = Modifier.fillMaxWidth(0.85f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    for (row in pinKeys) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            for (digit in row) {
                                when (digit) {
                                    "bio" -> {
                                        Box(
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(CircleShape)
                                                .background(EmeraldGreen.copy(alpha = 0.2f))
                                                .clickable {
                                                    val act = context as? FragmentActivity
                                                    if (act != null && SecurityManager.canUseBiometrics(context)) {
                                                        SecurityManager.promptBiometricUnlock(
                                                            activity = act,
                                                            onSuccess = onUnlocked,
                                                            onError = { msg -> errorMessage = msg }
                                                        )
                                                    } else {
                                                        errorMessage = "حسگر اثر انگشت در این دستگاه تنظیم نشده است؛ از پین یا کد 2FA استفاده کنید."
                                                    }
                                                }
                                                .testTag("biometric_unlock_button"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Fingerprint,
                                                contentDescription = "احراز هویت بیومتریک",
                                                tint = EmeraldGreen,
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }
                                    }
                                    "del" -> {
                                        Box(
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(CircleShape)
                                                .background(NavyCard)
                                                .clickable {
                                                    if (enteredPin.isNotEmpty()) {
                                                        enteredPin = enteredPin.dropLast(1)
                                                        errorMessage = null
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Backspace,
                                                contentDescription = "پاک کردن",
                                                tint = CoralRed,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }
                                    else -> {
                                        Box(
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(CircleShape)
                                                .background(NavyCard)
                                                .border(1.dp, NavyCardBorder, CircleShape)
                                                .clickable {
                                                    if (enteredPin.length < maxDigits) {
                                                        val newPin = enteredPin + digit
                                                        enteredPin = newPin
                                                        errorMessage = null

                                                        if (newPin.length == maxDigits) {
                                                            val valid = if (useTwoFactorMode) {
                                                                SecurityManager.verifyTwoFactorCode(newPin)
                                                            } else {
                                                                SecurityManager.verifyPin(newPin)
                                                            }

                                                            if (valid) {
                                                                SecurityManager.unlockApp()
                                                                onUnlocked()
                                                            } else {
                                                                errorMessage = if (useTwoFactorMode) "کد 2FA نادرست است" else "پین وارد شده اشتباه است"
                                                                enteredPin = ""
                                                            }
                                                        }
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = digit,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                fontSize = 22.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            TextButton(
                onClick = {
                    useTwoFactorMode = !useTwoFactorMode
                    enteredPin = ""
                    errorMessage = null
                }
            ) {
                Icon(
                    imageVector = if (useTwoFactorMode) Icons.Default.Lock else Icons.Default.VpnKey,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (useTwoFactorMode) "ورود با رمز عبور ۴ رقمی (PIN)" else "احراز هویت دو مرحله‌ای (2FA TOTP)",
                    color = NeonCyan,
                    fontSize = 12.sp
                )
            }
        }
    }
}
