package com.example.ui.screens.dialer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RingVolume
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShareLocation
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.telecom.TelecomPrefixLookup
import com.example.device.DeviceContact
import com.example.device.LocationTracker
import com.example.ui.ActiveCallInfo
import com.example.ui.MainViewModel
import com.example.ui.screens.info.TelecomGuideDialog
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralRed
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NavyCard
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NeonCyan
import kotlinx.coroutines.delay

@Composable
fun DialerScreen(viewModel: MainViewModel) {
    var inputNumber by remember { mutableStateOf("") }
    var inputName by remember { mutableStateOf("") }
    var showGuideDialog by remember { mutableStateOf(false) }
    var showContactsDialog by remember { mutableStateOf(false) }
    var showMyBeaconDialog by remember { mutableStateOf(false) }

    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val currentGps by viewModel.currentGps.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val liveTelephonyBanner by viewModel.liveTelephonyBanner.collectAsStateWithLifecycle()
    val webUsers by viewModel.webUsers.collectAsStateWithLifecycle()
    val myPhoneNumber by viewModel.myPhoneNumber.collectAsStateWithLifecycle()
    val isLiveSharingEnabled by viewModel.isLiveSharingEnabled.collectAsStateWithLifecycle()
    val resolvedDialerPeer by viewModel.resolvedDialerPeer.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(inputNumber) {
        delay(350)
        viewModel.lookupPeerForDialer(inputNumber)
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.loadContacts(context)
            showContactsDialog = true
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms.values.any { it }) {
            viewModel.refreshGpsLocation(context)
        }
    }

    val matchedTeamMember = remember(inputNumber, webUsers) {
        viewModel.findTeamMemberByPhone(inputNumber)
    }

    val telecomInfo = remember(inputNumber) {
        TelecomPrefixLookup.lookupNumber(inputNumber.ifBlank { "021" })
    }

    if (showGuideDialog) {
        TelecomGuideDialog(onDismiss = { showGuideDialog = false })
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

    if (showContactsDialog) {
        ContactsPickerDialog(
            contacts = contacts,
            onDismiss = { showContactsDialog = false },
            onSelect = { contact ->
                inputNumber = contact.phoneNumber
                inputName = contact.name
                showContactsDialog = false
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header Info & Quick Guide
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "مرکز تماس و ردیاب زنده GPS",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "ثبت مختصات واقعی تماس‌ها، مخاطبین گوشی و ناوگان",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row {
                    IconButton(
                        onClick = {
                            val hasContacts = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.READ_CONTACTS
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasContacts) {
                                if (contacts.isEmpty()) viewModel.loadContacts(context)
                                showContactsDialog = true
                            } else {
                                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            }
                        },
                        modifier = Modifier.testTag("open_contacts_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Contacts,
                            contentDescription = "دفترچه تلفن گوشی",
                            tint = EmeraldGreen
                        )
                    }

                    IconButton(
                        onClick = { showGuideDialog = true },
                        modifier = Modifier.testTag("telecom_guide_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "راهنمای مخابراتی",
                            tint = NeonCyan
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Live Device GPS & Telephony Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0F172A))
                    .border(1.dp, EmeraldGreen.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = null,
                            tint = if (currentGps != null) EmeraldGreen else AmberWarning,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = currentGps?.let {
                                    "GPS زنده شما: ${it.addressLine}"
                                } ?: "موقعیت GPS زنده آماده فعال‌سازی",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (currentGps != null) Color.White else AmberWarning,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = liveTelephonyBanner ?: (
                                    currentGps?.let {
                                        val spd = if (it.speedKmh >= 1f) " • ${it.speedKmh.toInt()} km/h" else ""
                                        "${String.format("%.4f", it.latitude)}, ${String.format("%.4f", it.longitude)}$spd • ${contacts.size} مخاطب"
                                    } ?: "برای ثبت مختصات دقیق تماس، دکمه بروزرسانی GPS را بزنید"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 10.5.sp
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            val fineGranted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.ACCESS_FINE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            if (fineGranted) {
                                viewModel.refreshGpsLocation(context)
                            } else {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("refresh_gps_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "بروزرسانی GPS",
                            tint = NeonCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Two-Way Live Peer GPS Setup Chip / Strip
            val beaconActive = myPhoneNumber.isNotBlank() && isLiveSharingEnabled
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (beaconActive) EmeraldGreen.copy(alpha = 0.12f) else AmberWarning.copy(alpha = 0.12f))
                    .border(
                        1.dp,
                        if (beaconActive) EmeraldGreen.copy(alpha = 0.5f) else AmberWarning.copy(alpha = 0.6f),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { showMyBeaconDialog = true }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("my_phone_beacon_chip")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Default.ShareLocation,
                            contentDescription = "اشتراک‌گذاری موقعیت دوطرفه",
                            tint = if (beaconActive) EmeraldGreen else AmberWarning,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = when {
                                    myPhoneNumber.isBlank() -> "ثبت شماره موبایل شما برای اشتراک موقعیت دوطرفه"
                                    isLiveSharingEnabled -> "موقعیت دوطرفه فعال • خط شما: $myPhoneNumber"
                                    else -> "اشتراک موقعیت خط $myPhoneNumber موقتاً خاموش است"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (beaconActive) EmeraldGreen else AmberWarning,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "هنگام تماس بین دو کاربر CallGeo، مختصات زنده هر دو طرف روی نقشه دیده می‌شود",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 10.sp
                            )
                        }
                    }
                    Text(
                        text = if (myPhoneNumber.isBlank()) "تنظیم" else "ویرایش",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = NeonCyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Real-Time Telecom & Two-Way Peer GPS Intelligence Card
            val hasPeerMatch = resolvedDialerPeer != null || matchedTeamMember != null
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NavyCard)
                    .border(
                        1.dp,
                        if (hasPeerMatch) EmeraldGreen else NavyCardBorder,
                        RoundedCornerShape(16.dp)
                    )
                    .padding(14.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (hasPeerMatch) Icons.Default.GpsFixed else Icons.Default.CellTower,
                                contentDescription = null,
                                tint = if (hasPeerMatch) EmeraldGreen else NeonCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    resolvedDialerPeer != null -> "موقعیت زنده طرف مقابل (CallGeo):"
                                    matchedTeamMember != null -> "عضو تیم با GPS زنده شناسایی شد:"
                                    else -> "تحلیل پیش‌شماره و اپراتور:"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (hasPeerMatch) EmeraldGreen else NeonCyan
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background((if (resolvedDialerPeer != null) EmeraldGreen else CyanPrimary).copy(alpha = 0.2f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = when {
                                    resolvedDialerPeer != null -> "GPS زنده دوطرفه"
                                    matchedTeamMember != null -> matchedTeamMember.userRole.titleFa
                                    else -> telecomInfo.networkType
                                },
                                color = if (resolvedDialerPeer != null) EmeraldGreen else CyanPrimary,
                                fontSize = 10.5.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (resolvedDialerPeer != null) {
                        val peer = resolvedDialerPeer!!
                        val distanceText = currentGps?.let { gps ->
                            val d = LocationTracker.distanceMeters(gps.latitude, gps.longitude, peer.latitude, peer.longitude)
                            val dir = LocationTracker.bearingLabelFa(
                                LocationTracker.bearingDegrees(gps.latitude, gps.longitude, peer.latitude, peer.longitude)
                            )
                            " • فاصله دقیق: ${LocationTracker.formatDistanceFa(d)} ($dir)"
                        } ?: ""
                        Text(
                            text = "${peer.displayName.ifBlank { peer.phoneNumber }} • ${peer.address.ifBlank { "ثبت‌شده روی نقشه ابر" }}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "مختصات زنده: ${String.format(java.util.Locale.US, "%.5f", peer.latitude)} N, ${String.format(java.util.Locale.US, "%.5f", peer.longitude)} E$distanceText",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldGreen
                        )
                    } else if (matchedTeamMember != null) {
                        Text(
                            text = "${matchedTeamMember.fullName} • ${matchedTeamMember.lastAddress.ifBlank { "ثبت‌شده روی نقشه ابر" }}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "مختصات زنده همکار: ${String.format("%.4f", matchedTeamMember.lastLat)} N, ${String.format("%.4f", matchedTeamMember.lastLng)} E",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldGreen
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "استان / شهر مخابراتی:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (inputNumber.isBlank()) "در انتظار شماره‌گیری" else "${telecomInfo.province} / ${telecomInfo.city}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "اپراتور شبکه:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (inputNumber.isBlank()) "---" else telecomInfo.operatorName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = EmeraldGreen
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Number Display Box — strictly LTR for digits & backspace alignment
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0F172A))
                        .border(1.dp, NavyCardBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (inputName.isNotBlank()) {
                                Text(
                                    text = inputName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = EmeraldGreen
                                )
                            }
                            Text(
                                text = inputNumber.ifBlank { "09... / 021..." },
                                style = TextStyle(
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.5.sp,
                                    textDirection = TextDirection.Ltr
                                ),
                                color = if (inputNumber.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("dialer_number_display")
                            )
                        }

                        if (inputNumber.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    inputNumber = inputNumber.dropLast(1)
                                    if (inputNumber.isEmpty()) inputName = ""
                                },
                                modifier = Modifier.testTag("dialer_backspace_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Backspace,
                                    contentDescription = "پاک کردن رقم",
                                    tint = CoralRed
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Standard Phone Keypad Grid — MUST BE LTR so 1-2-3 / 4-5-6 / 7-8-9 / *-0-# never reverse in RTL!
            val keys = listOf(
                listOf("1" to "", "2" to "ABC", "3" to "DEF"),
                listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
                listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
                listOf("*" to "", "0" to "+", "#" to "")
            )

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    for (row in keys) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            for ((digit, sub) in row) {
                                KeypadButton(
                                    digit = digit,
                                    sub = sub,
                                    onClick = {
                                        inputNumber += digit
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Real System Dialer Button (Intent.ACTION_DIAL + Real GPS/Cloud Log)
                Button(
                    onClick = {
                        if (inputNumber.isNotBlank()) {
                            viewModel.logSystemDialedCall(context, inputNumber, inputName)
                            val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                                data = Uri.parse("tel:$inputNumber")
                            }
                            context.startActivity(dialIntent)
                        }
                    },
                    enabled = inputNumber.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("real_system_dial_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary)
                ) {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("تماس واقعی گوشی", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }

                // Quick Log & Test Session Outgoing
                Button(
                    onClick = {
                        if (inputNumber.isNotBlank()) {
                            viewModel.startCallSession(context, inputNumber, inputName, isIncoming = false)
                        }
                    },
                    enabled = inputNumber.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("simulate_outgoing_call_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhoneInTalk,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ثبت تماس خروجی", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick Incoming Call Test & Contacts shortcut
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val numberToTest = inputNumber.ifBlank { "09121234567" }
                        viewModel.startCallSession(context, numberToTest, inputName, isIncoming = true)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("simulate_incoming_call_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = ButtonDefaults.outlinedButtonBorder.copy(
                        brush = androidx.compose.ui.graphics.SolidColor(AmberWarning)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.RingVolume,
                        contentDescription = null,
                        tint = AmberWarning,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "آزمایش زنگ ورودی",
                        color = AmberWarning,
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        val hasContacts = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.READ_CONTACTS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasContacts) {
                            if (contacts.isEmpty()) viewModel.loadContacts(context)
                            showContactsDialog = true
                        } else {
                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pick_contact_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = ButtonDefaults.outlinedButtonBorder.copy(
                        brush = androidx.compose.ui.graphics.SolidColor(NeonCyan)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Contacts,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "مخاطبین (${contacts.size})",
                        color = NeonCyan,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        // Active Call Overlay
        activeCall?.let { call ->
            ActiveCallOverlay(
                call = call,
                onAnswer = { viewModel.answerIncomingCall() },
                onReject = { viewModel.rejectIncomingCall(context) },
                onEnd = { viewModel.endCurrentCall(context) }
            )
        }
    }
}

@Composable
private fun ContactsPickerDialog(
    contacts: List<DeviceContact>,
    onDismiss: () -> Unit,
    onSelect: (DeviceContact) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(contacts, search) {
        if (search.isBlank()) contacts else contacts.filter {
            it.name.contains(search, ignoreCase = true) || it.phoneNumber.contains(search)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("بستن") }
        },
        title = {
            Text("دفترچه تلفن دستگاه (${contacts.size})")
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("جستجوی نام یا شماره...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = NeonCyan) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonCyan,
                        unfocusedBorderColor = NavyCardBorder
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))

                if (filtered.isEmpty()) {
                    Text(
                        text = "مخاطبی یافت نشد.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.id + it.phoneNumber }) { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF0F172A))
                                    .clickable { onSelect(contact) }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Person, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = contact.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = contact.phoneNumber,
                                            style = TextStyle(fontSize = 12.sp, textDirection = TextDirection.Ltr),
                                            color = EmeraldGreen
                                        )
                                    }
                                }
                                Icon(Icons.Default.Call, contentDescription = "انتخاب", tint = EmeraldGreen, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        containerColor = NavyCard
    )
}

@Composable
private fun KeypadButton(
    digit: String,
    sub: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(70.dp)
            .clip(CircleShape)
            .background(NavyCard)
            .border(1.dp, NavyCardBorder, CircleShape)
            .clickable { onClick() }
            .testTag("keypad_$digit"),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = digit,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 24.sp
            )
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp
                )
            }
        }
    }
}

@Composable
private fun ActiveCallOverlay(
    call: ActiveCallInfo,
    onAnswer: () -> Unit,
    onReject: () -> Unit,
    onEnd: () -> Unit
) {
    var isMuted by remember { mutableStateOf(false) }
    var isSpeakerOn by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "ring_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("active_call_overlay"),
        color = Color(0xF50A1128)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 40.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .scale(if (call.isRinging) pulseScale else 1f)
                        .clip(CircleShape)
                        .background(if (call.isRinging) AmberWarning.copy(alpha = 0.2f) else CyanPrimary.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(if (call.isRinging) AmberWarning else CyanPrimary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (call.isRinging) Icons.Default.RingVolume else Icons.Default.PhoneInTalk,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = call.callerName,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = call.phoneNumber,
                    style = TextStyle(fontSize = 18.sp, letterSpacing = 1.sp, textDirection = TextDirection.Ltr),
                    color = NeonCyan
                )

                Spacer(modifier = Modifier.height(16.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(NavyCard)
                        .border(1.dp, if (call.isLivePeerGps) EmeraldGreen else NavyCardBorder, RoundedCornerShape(20.dp))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = if (call.isLivePeerGps) EmeraldGreen else AmberWarning,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (call.isLivePeerGps) {
                                "موقعیت زنده GPS دوطرفه: ${call.city} (${String.format("%.4f", call.latitude)}, ${String.format("%.4f", call.longitude)})"
                            } else {
                                "${call.province} • ${call.city} (${call.operatorName})"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (call.isRinging) {
                    Text(
                        text = "در حال زنگ خوردن (تماس ورودی)...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = AmberWarning,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    val mins = call.durationSeconds / 60
                    val secs = call.durationSeconds % 60
                    Text(
                        text = String.format("%02d:%02d", mins, secs),
                        style = MaterialTheme.typography.headlineSmall,
                        color = EmeraldGreen,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 30.dp)
            ) {
                if (call.isConnected) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        IconButton(
                            onClick = { isMuted = !isMuted },
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(if (isMuted) CoralRed else NavyCard)
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                contentDescription = "بی‌صدا",
                                tint = Color.White
                            )
                        }

                        IconButton(
                            onClick = { isSpeakerOn = !isSpeakerOn },
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(if (isSpeakerOn) CyanPrimary else NavyCard)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = "بلندگو",
                                tint = Color.White
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(30.dp))

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(CoralRed)
                            .clickable { onEnd() }
                            .testTag("end_active_call_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CallEnd,
                            contentDescription = "قطع و ثبت تماس",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                } else if (call.isRinging) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(CoralRed)
                                .clickable { onReject() }
                                .testTag("reject_incoming_call_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CallEnd,
                                contentDescription = "رد تماس",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(EmeraldGreen)
                                .clickable { onAnswer() }
                                .testTag("answer_incoming_call_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "پاسخ تماس",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MyPhoneBeaconDialog(
    initialPhone: String,
    initialEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (phone: String, sharingEnabled: Boolean) -> Unit
) {
    var phone by remember { mutableStateOf(initialPhone) }
    var sharingEnabled by remember { mutableStateOf(initialEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = { onSave(phone, sharingEnabled) },
                enabled = phone.filter { it.isDigit() }.length >= 7,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen),
                modifier = Modifier.testTag("save_my_beacon_button")
            ) {
                Text("ذخیره و همگام‌سازی", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
        title = { Text("تنظیم خط من برای موقعیت دوطرفه") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "با ثبت شماره موبایل خود، هنگام تماس ورودی یا خروجی با سایر کاربران CallGeo، هر دو طرف موقعیت واقعی GPS یکدیگر را می‌بینند.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("شماره موبایل شما (مثلاً 09123456789)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("my_beacon_phone_input")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "اشتراک‌گذاری زنده GPS در تماس‌ها",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                    Switch(
                        checked = sharingEnabled,
                        onCheckedChange = { sharingEnabled = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = EmeraldGreen),
                        modifier = Modifier.testTag("my_beacon_sharing_switch")
                    )
                }
            }
        },
        containerColor = NavyCard
    )
}
