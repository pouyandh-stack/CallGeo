package com.example.ui.screens.webadmin

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.ShareLocation
import androidx.compose.material.icons.filled.SupervisorAccount
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CallDatabase
import com.example.data.model.UserRole
import com.example.data.model.WebAdminUser
import com.example.security.SecurityManager
import com.example.ui.MainViewModel
import com.example.ui.screens.dialer.MyPhoneBeaconDialog
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralRed
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NavyCard
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NeonCyan
import kotlinx.coroutines.delay

@Composable
fun WebAdminScreen(viewModel: MainViewModel) {
    val users by viewModel.webUsers.collectAsStateWithLifecycle()
    val calls by viewModel.filteredCalls.collectAsStateWithLifecycle()
    val serverRunning by viewModel.webServerRunning.collectAsStateWithLifecycle()
    val serverUrl by viewModel.webServerUrl.collectAsStateWithLifecycle()
    val myPhoneNumber by viewModel.myPhoneNumber.collectAsStateWithLifecycle()
    val isLiveSharingEnabled by viewModel.isLiveSharingEnabled.collectAsStateWithLifecycle()
    val backgroundTrackerEnabled by viewModel.backgroundTrackerEnabled.collectAsStateWithLifecycle()
    val geofenceConfig by viewModel.geofenceConfig.collectAsStateWithLifecycle()
    val emergencyPhone by viewModel.emergencyPhone.collectAsStateWithLifecycle()
    val emergencyName by viewModel.emergencyName.collectAsStateWithLifecycle()
    val receivedSosAlerts by viewModel.receivedSosAlerts.collectAsStateWithLifecycle()
    val sentSosAlerts by viewModel.sentSosAlerts.collectAsStateWithLifecycle()
    val is2FAEnabled by SecurityManager.is2FAEnabled.collectAsStateWithLifecycle()
    val lockOnStart by SecurityManager.lockOnStart.collectAsStateWithLifecycle()
    val isBiometricEnabled by SecurityManager.isBiometricEnabled.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var showAddUserDialog by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showMyBeaconDialog by remember { mutableStateOf(false) }
    var showGuardianDialog by remember { mutableStateOf(false) }
    var totpCode by remember { mutableStateOf(SecurityManager.getActiveTwoFactorCode()) }
    var totpRemaining by remember { mutableIntStateOf(SecurityManager.getRemainingTotpSeconds()) }
    var copiedNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            totpCode = SecurityManager.getActiveTwoFactorCode()
            totpRemaining = SecurityManager.getRemainingTotpSeconds()
            delay(1000)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("web_admin_screen")
    ) {
        // Live Embedded HTTP Web Console Control Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, if (serverRunning) EmeraldGreen.copy(alpha = 0.6f) else NavyCardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = null,
                            tint = if (serverRunning) EmeraldGreen else AmberWarning,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "سرور زنده پنل مدیریت تحت وب",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = if (serverRunning) "فعال روی شبکه محلی (Live HTTP + Leaflet Map)" else "سرور وب متوقف است",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (serverRunning) EmeraldGreen else CoralRed
                            )
                        }
                    }

                    Switch(
                        checked = serverRunning,
                        onCheckedChange = { enable ->
                            if (enable) viewModel.startWebServer() else viewModel.stopWebServer()
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = EmeraldGreen,
                            checkedTrackColor = EmeraldGreen.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.testTag("web_server_toggle")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (serverRunning) {
                    val localhostUrl = viewModel.getLocalhostUrl()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(NavyCard)
                            .border(1.dp, NavyCardBorder, RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "آدرس شبکه (کامپیوتر/Wi-Fi):",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = serverUrl.ifBlank { localhostUrl },
                                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, textDirection = TextDirection.Ltr),
                                        color = NeonCyan
                                    )
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(serverUrl.ifBlank { localhostUrl }))
                                            copiedNotice = "آدرس پنل وب کپی شد"
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "کپی آدرس", tint = NeonCyan, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "کد ورود 2FA پنل وب (${totpRemaining}s):",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = totpCode,
                                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, textDirection = TextDirection.Ltr),
                                    color = AmberWarning
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(localhostUrl))
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_web_panel_browser"),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("باز کردن پنل وب", fontSize = 12.sp)
                        }

                        Button(
                            onClick = { showAddUserDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("add_web_user_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("افزودن همکار", fontSize = 12.sp)
                        }
                    }
                }

                copiedNotice?.let { msg ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = msg, color = EmeraldGreen, fontSize = 11.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Live Telemetry Stream Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(NavyCard)
                .border(1.dp, NavyCardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Sensors,
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "جریان زنده همگام‌سازی ابری (Firestore)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(EmeraldGreen.copy(alpha = 0.2f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("همگام لحظه‌ای", color = EmeraldGreen, fontSize = 10.sp)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (calls.isEmpty()) {
                    Text(
                        text = "هنوز تماسی برای نمایش در فید زنده ثبت نشده است.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    calls.take(3).forEach { call ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(NeonCyan)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${call.callerName} (${call.phoneNumber})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp
                                )
                            }

                            Text(
                                text = "${call.province} • ${call.operatorName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarning,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // User Management Section
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.SupervisorAccount,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "اعضای تیم، دسترسی‌ها و ردیابی ناوگان (${users.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (users.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(NavyCard)
                    .border(1.dp, NavyCardBorder, RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                Text(
                    text = "هنوز عضوی تعریف نشده است. با افزودن همکار و شماره موبایل او، موقعیت زنده هنگام تماس ثبت می‌شود.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                users.forEach { user ->
                    UserCardItem(
                        user = user,
                        onToggleStatus = { viewModel.toggleUserStatus(user) },
                        onRoleChange = { newRole -> viewModel.updateUserRole(user, newRole) },
                        onDelete = { viewModel.deleteWebUser(user.id) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // System Security, 2FA & SQLCipher Settings Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(NavyCard)
                .border(1.dp, NavyCardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.Security, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "امنیت، رمزنگاری دیتابیس و تنظیمات 2FA",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                SecurityIndicatorRow(
                    title = "دیتابیس محلی رمزنگاری‌شده:",
                    status = if (CallDatabase.isSqlCipherActive) "فعال (SQLCipher AES-256)" else "فعال (Android Keystore)"
                )
                SecurityIndicatorRow(
                    title = "احراز هویت دو مرحله‌ای (TOTP):",
                    status = if (is2FAEnabled) "فعال (RFC 6238)" else "غیرفعال"
                )
                SecurityIndicatorRow(
                    title = "کلید TOTP (Google Authenticator):",
                    status = SecurityManager.getTotpSecretBase32()
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("قفل خودکار هنگام اجرای برنامه", style = MaterialTheme.typography.bodySmall, color = Color.White)
                    Switch(
                        checked = lockOnStart,
                        onCheckedChange = { SecurityManager.toggleLockOnStart(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = EmeraldGreen)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("احراز هویت اثر انگشت / چهره", style = MaterialTheme.typography.bodySmall, color = Color.White)
                    Switch(
                        checked = isBiometricEnabled,
                        onCheckedChange = { SecurityManager.toggleBiometric(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = EmeraldGreen)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("پایش دائمی تماس و GPS در پس‌زمینه", style = MaterialTheme.typography.bodySmall, color = Color.White)
                    Switch(
                        checked = backgroundTrackerEnabled,
                        onCheckedChange = { viewModel.toggleBackgroundTracker(context, it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = EmeraldGreen),
                        modifier = Modifier.testTag("background_tracker_switch")
                    )
                }

                if (geofenceConfig.enabled) {
                    SecurityIndicatorRow(
                        title = "محدوده امن فعال (Geofence):",
                        status = "${geofenceConfig.name} (${geofenceConfig.radiusMeters} متر)"
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = { showMyBeaconDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("web_admin_beacon_button"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.ShareLocation, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (myPhoneNumber.isBlank()) {
                            "تنظیم شماره من و اشتراک موقعیت زنده دوطرفه"
                        } else {
                            "خط من: $myPhoneNumber (${if (isLiveSharingEnabled) "اشتراک GPS فعال" else "اشتراک خاموش"})"
                        },
                        color = EmeraldGreen,
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = { showGuardianDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("web_admin_guardian_button"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = CoralRed, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (emergencyPhone.isBlank()) {
                            "تنظیم شماره سرپرست / فرد امین برای SOS"
                        } else {
                            "سرپرست SOS: $emergencyName ($emergencyPhone)"
                        },
                        color = CoralRed,
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                SecurityIndicatorRow(
                    title = "هشدارهای SOS (ارسالی / دریافتی):",
                    status = "${sentSosAlerts.size} ارسالی • ${receivedSosAlerts.size} دریافتی"
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = { showChangePinDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("تغییر پین امنیتی ۴ رقمی", color = NeonCyan, fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Support & Contact Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(NavyCard)
                .border(1.dp, NavyCardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            val mailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:Aliaghili1353@gmail.com"))
                            runCatching { context.startActivity(mailIntent) }
                        }
                ) {
                    Icon(
                        imageVector = Icons.Default.Email,
                        contentDescription = "ایمیل پشتیبانی",
                        tint = NeonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "پشتیبانی و ارتباط",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Aliaghili1353@gmail.com",
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Ltr
                            ),
                            color = NeonCyan
                        )
                    }
                }
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString("Aliaghili1353@gmail.com"))
                        copiedNotice = "ایمیل پشتیبانی کپی شد."
                    },
                    modifier = Modifier.testTag("copy_support_email_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "کپی ایمیل",
                        tint = EmeraldGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showAddUserDialog) {
        AddUserDialog(
            onDismiss = { showAddUserDialog = false },
            onAdd = { name, username, email, phone, role ->
                viewModel.addWebUser(name, username, email, phone, role)
                showAddUserDialog = false
            }
        )
    }

    if (showChangePinDialog) {
        ChangePinDialog(
            onDismiss = { showChangePinDialog = false },
            onSave = { newPin ->
                SecurityManager.updatePin(newPin)
                copiedNotice = "پین جدید با موفقیت ذخیره و هش شد."
                showChangePinDialog = false
            }
        )
    }

    if (showMyBeaconDialog) {
        MyPhoneBeaconDialog(
            initialPhone = myPhoneNumber,
            initialEnabled = isLiveSharingEnabled,
            onDismiss = { showMyBeaconDialog = false },
            onSave = { phone, enabled ->
                viewModel.saveMyPhoneAndSyncBeacon(context, phone, enabled)
                showMyBeaconDialog = false
            }
        )
    }

    if (showGuardianDialog) {
        GuardianSetupDialog(
            initialName = emergencyName,
            initialPhone = emergencyPhone,
            onDismiss = { showGuardianDialog = false },
            onSave = { name, phone ->
                viewModel.saveEmergencyContact(name, phone)
                showGuardianDialog = false
            }
        )
    }
}

@Composable
private fun GuardianSetupDialog(
    initialName: String,
    initialPhone: String,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf(initialPhone) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = { onSave(name, phone) },
                enabled = phone.filter(Char::isDigit).length >= 7,
                colors = ButtonDefaults.buttonColors(containerColor = CoralRed)
            ) {
                Text("ذخیره سرپرست SOS", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
        title = { Text("تنظیم فرد امین / سرپرست اضطراری") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "در صورت زدن دکمه قرمز SOS، دوربین ۳ تصویر فوری ثبت کرده و همراه با GPS لحظه‌ای به این شماره در CallGeo و پنل وب ارسال می‌کند.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("نام سرپرست (مثلاً پدر، مدیر ناوگان)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("شماره موبایل سرپرست (مثلاً 0912...)") },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, textDirection = TextDirection.Ltr),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        containerColor = NavyCard
    )
}

@Composable
private fun UserCardItem(
    user: WebAdminUser,
    onToggleStatus: () -> Unit,
    onRoleChange: (UserRole) -> Unit,
    onDelete: () -> Unit
) {
    var showRoleMenu by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(NavyCard)
            .border(1.dp, NavyCardBorder, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(user.userRole.badgeColorHex).copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = user.fullName.take(1).ifBlank { "U" },
                            fontWeight = FontWeight.Bold,
                            color = Color(user.userRole.badgeColorHex)
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column {
                        Text(
                            text = user.fullName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "@${user.username} • ${user.phoneNumber}",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonCyan,
                            fontSize = 11.sp
                        )
                        if (user.lastAddress.isNotBlank()) {
                            Text(
                                text = "موقعیت: ${user.lastAddress}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 10.sp
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = user.active,
                        onCheckedChange = { onToggleStatus() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = EmeraldGreen,
                            checkedTrackColor = EmeraldGreen.copy(alpha = 0.3f)
                        )
                    )
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "حذف کاربر", tint = CoralRed.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(user.userRole.badgeColorHex).copy(alpha = 0.15f))
                            .clickable { showRoleMenu = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "نقش: ${user.userRole.titleFa}",
                            color = Color(user.userRole.badgeColorHex),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    DropdownMenu(
                        expanded = showRoleMenu,
                        onDismissRequest = { showRoleMenu = false },
                        modifier = Modifier.background(Color(0xFF1E293B))
                    ) {
                        UserRole.entries.forEach { role ->
                            DropdownMenuItem(
                                text = { Text(role.titleFa, color = Color.White, fontSize = 12.sp) },
                                onClick = {
                                    onRoleChange(role)
                                    showRoleMenu = false
                                }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (user.canExportExcel) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF0F172A))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("خروجی اکسل", fontSize = 9.sp, color = NeonCyan)
                        }
                    }
                    if (user.canViewLiveMap) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF0F172A))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("نقشه زنده", fontSize = 9.sp, color = EmeraldGreen)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityIndicatorRow(title: String, status: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = status,
                style = MaterialTheme.typography.labelSmall,
                color = EmeraldGreen,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AddUserDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, username: String, email: String, phone: String, role: UserRole) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(UserRole.ANALYST) }
    var showRoles by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && username.isNotBlank()) {
                        onAdd(
                            name,
                            username,
                            email.ifBlank { "$username@callgeo.ir" },
                            phone.ifBlank { "09120000000" },
                            selectedRole
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary)
            ) {
                Text("ثبت در ابر و پنل وب", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
        title = {
            Text("افزودن کاربر و تعریف دسترسی پنل")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("نام و نام خانوادگی") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("نام کاربری انگلیسی") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("شماره موبایل همکار (برای تطبیق GPS)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("ایمیل سازمانی") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Box {
                    OutlinedButton(
                        onClick = { showRoles = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("نقش: ${selectedRole.titleFa}")
                    }
                    DropdownMenu(
                        expanded = showRoles,
                        onDismissRequest = { showRoles = false },
                        modifier = Modifier.background(Color(0xFF1E293B))
                    ) {
                        UserRole.entries.forEach { role ->
                            DropdownMenuItem(
                                text = { Text(role.titleFa, color = Color.White) },
                                onClick = {
                                    selectedRole = role
                                    showRoles = false
                                }
                            )
                        }
                    }
                }
            }
        },
        containerColor = NavyCard
    )
}

@Composable
private fun ChangePinDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = { if (pin.length == 4 && pin.all { it.isDigit() }) onSave(pin) },
                enabled = pin.length == 4 && pin.all { it.isDigit() },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen)
            ) {
                Text("ذخیره پین جدید", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
        title = { Text("تغییر پین ۴ رقمی امنیتی") },
        text = {
            OutlinedTextField(
                value = pin,
                onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) pin = it },
                label = { Text("پین ۴ رقمی جدید") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        containerColor = NavyCard
    )
}
