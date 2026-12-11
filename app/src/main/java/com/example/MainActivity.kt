package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Map
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.CallDatabase
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.security.SecurityManager
import com.example.service.CallGeoTrackerService
import com.example.ui.MainViewModel
import com.example.ui.screens.analytics.AnalyticsScreen
import com.example.ui.screens.auth.AuthScreen
import com.example.ui.screens.auth.signOut
import com.example.ui.screens.dialer.DialerScreen
import com.example.ui.screens.history.CallHistoryScreen
import com.example.ui.screens.info.TelecomGuideDialog
import com.example.ui.screens.map.CallMapScreen
import com.example.ui.screens.security.LockScreen
import com.example.ui.screens.sos.GuardianSosInboxDialog
import com.example.ui.screens.sos.SosEmergencyDialog
import com.example.ui.screens.webadmin.WebAdminScreen
import com.example.ui.theme.CoralRed
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.NeonCyan
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class NavTab(val title: String, val icon: ImageVector, val tag: String) {
    DIALER("تماس", Icons.Default.Dialpad, "tab_dialer"),
    HISTORY("تاریخچه", Icons.Default.History, "tab_history"),
    MAP("نقشه", Icons.Default.Map, "tab_map"),
    ANALYTICS("آمار", Icons.Default.Analytics, "tab_analytics"),
    WEB_ADMIN("پنل وب", Icons.Default.Web, "tab_web_admin")
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth -> trySend(auth.currentUser) }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : FragmentActivity() {

    private var deepLinkTabState by mutableStateOf<NavTab?>(null)
    private var deepLinkPhoneState by mutableStateOf<String?>(null)
    private var deepLinkOpenSosInboxState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SecurityManager.init(applicationContext)
        handleNotificationIntent(intent)
        enableEdgeToEdge()

        setContent {
            MyApplicationTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MidnightNavy
                    ) {
                        AppRoot(
                            deepLinkTab = deepLinkTabState,
                            deepLinkPhone = deepLinkPhoneState,
                            deepLinkOpenSosInbox = deepLinkOpenSosInboxState,
                            onConsumeDeepLink = {
                                deepLinkTabState = null
                                deepLinkPhoneState = null
                                deepLinkOpenSosInboxState = false
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val target = intent?.getStringExtra(CallGeoTrackerService.EXTRA_OPEN_TAB)
        when (target) {
            "MAP" -> {
                deepLinkTabState = NavTab.MAP
                deepLinkPhoneState = intent.getStringExtra(CallGeoTrackerService.EXTRA_TRACK_PHONE)
            }
            "SOS_INBOX" -> {
                deepLinkOpenSosInboxState = true
                deepLinkPhoneState = intent.getStringExtra(CallGeoTrackerService.EXTRA_TRACK_PHONE)
            }
        }
    }
}

@Composable
private fun AppRoot(
    deepLinkTab: NavTab? = null,
    deepLinkPhone: String? = null,
    deepLinkOpenSosInbox: Boolean = false,
    onConsumeDeepLink: () -> Unit = {}
) {
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    if (currentUser == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(currentUser!!.uid) {
            SignedInAppShell(
                user = currentUser!!,
                deepLinkTab = deepLinkTab,
                deepLinkPhone = deepLinkPhone,
                deepLinkOpenSosInbox = deepLinkOpenSosInbox,
                onConsumeDeepLink = onConsumeDeepLink
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignedInAppShell(
    user: FirebaseUser,
    deepLinkTab: NavTab? = null,
    deepLinkPhone: String? = null,
    deepLinkOpenSosInbox: Boolean = false,
    onConsumeDeepLink: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val repository = remember(user.uid) {
        MainViewModel.createRepository(context.applicationContext, Firebase.auth)
    }

    val viewModel: MainViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer { MainViewModel(repository = repository, currentUserId = user.uid) }
        }
    )

    val isLocked by viewModel.isLocked.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val currentGps by viewModel.currentGps.collectAsStateWithLifecycle()
    val emergencyPhone by viewModel.emergencyPhone.collectAsStateWithLifecycle()
    val emergencyName by viewModel.emergencyName.collectAsStateWithLifecycle()
    val isSendingSos by viewModel.isSendingSos.collectAsStateWithLifecycle()
    val lastSosResult by viewModel.lastSosResult.collectAsStateWithLifecycle()
    val receivedSosAlerts by viewModel.receivedSosAlerts.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(NavTab.DIALER) }
    var showGuideDialog by remember { mutableStateOf(false) }
    var showSosCameraDialog by remember { mutableStateOf(false) }
    var showGuardianInboxDialog by remember { mutableStateOf(false) }
    val alertedIds = remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(receivedSosAlerts) {
        val newest = receivedSosAlerts.firstOrNull()
        if (newest != null && newest.id !in alertedIds.value) {
            alertedIds.value = alertedIds.value + newest.id
            CallGeoTrackerService.postSosAlertNotification(
                context = context,
                senderName = newest.senderName,
                senderPhone = newest.senderPhone,
                address = newest.address
            )
            showGuardianInboxDialog = true
        }
    }

    LaunchedEffect(deepLinkTab, deepLinkPhone, deepLinkOpenSosInbox) {
        if (deepLinkOpenSosInbox) {
            showGuardianInboxDialog = true
            onConsumeDeepLink()
        } else if (deepLinkTab != null) {
            currentTab = deepLinkTab
            if (!deepLinkPhone.isNullOrBlank()) {
                viewModel.startLivePeerTracking(deepLinkPhone)
            }
            onConsumeDeepLink()
        }
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val hasLoc = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val hasContacts = perms[Manifest.permission.READ_CONTACTS] == true
        val hasPhone = perms[Manifest.permission.READ_PHONE_STATE] == true
        viewModel.syncDeviceSensorsAndProfile(context, hasLoc, hasContacts, hasPhone)
    }

    LaunchedEffect(user.uid) {
        val basePerms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.PROCESS_OUTGOING_CALLS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            basePerms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val needed = basePerms.toTypedArray()
        val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val hasPhone = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val hasCallLog = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        val hasOutgoing = ContextCompat.checkSelfPermission(context, Manifest.permission.PROCESS_OUTGOING_CALLS) == PackageManager.PERMISSION_GRANTED
        val hasNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        if (hasLoc && hasContacts && hasPhone && hasCallLog && hasOutgoing && hasNotif) {
            viewModel.syncDeviceSensorsAndProfile(context, true, true, true)
        } else {
            viewModel.syncDeviceSensorsAndProfile(context, hasLoc, hasContacts, hasPhone)
            permissionsLauncher.launch(needed)
        }
    }

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.cleanupReceiver(context)
        }
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    if (isLocked) {
        LockScreen(onUnlocked = {})
    } else {
        if (showGuideDialog) {
            TelecomGuideDialog(onDismiss = { showGuideDialog = false })
        }

        if (showSosCameraDialog) {
            SosEmergencyDialog(
                initialGuardianPhone = emergencyPhone,
                guardianName = emergencyName,
                currentGps = currentGps,
                isSending = isSendingSos,
                lastResult = lastSosResult,
                onSaveGuardian = { name, phone -> viewModel.saveEmergencyContact(name, phone) },
                onSendSos = { gPhone, note, photos ->
                    viewModel.sendSosWithPhotos(context, gPhone, note, photos)
                },
                onDismiss = {
                    showSosCameraDialog = false
                    viewModel.clearLastSosResult()
                }
            )
        }

        if (showGuardianInboxDialog) {
            GuardianSosInboxDialog(
                alerts = receivedSosAlerts,
                onShowOnMap = { alert ->
                    viewModel.focusCallOnMap(
                        CallRecord(
                            callerName = "🚨 SOS: ${alert.senderName}",
                            phoneNumber = alert.senderPhone,
                            callType = CallType.INCOMING,
                            timestamp = alert.timestampMs,
                            durationSeconds = 0,
                            latitude = alert.latitude,
                            longitude = alert.longitude,
                            locationName = alert.address,
                            province = "",
                            operatorName = "هشدار اضطراری",
                            notes = alert.note
                        )
                    )
                    viewModel.startLivePeerTracking(alert.senderPhone)
                    showGuardianInboxDialog = false
                    currentTab = NavTab.MAP
                },
                onDeleteAlert = { alert -> viewModel.dismissGuardianInboxAlert(alert) },
                onDismiss = { showGuardianInboxDialog = false }
            )
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MidnightNavy,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(NeonCyan.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Public,
                                    contentDescription = null,
                                    tint = NeonCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "CallGeo",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = user.email ?: "ردیاب موقعیت تماس و گزارش‌گیری",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldGreen,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    },
                    actions = {
                        // One-Tap Emergency SOS Camera Trigger
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(CoralRed)
                                .clickable {
                                    viewModel.clearLastSosResult()
                                    showSosCameraDialog = true
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("app_bar_sos_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = "هشدار اضطراری SOS و ثبت تصویر",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "SOS",
                                fontSize = 11.sp,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        if (receivedSosAlerts.isNotEmpty()) {
                            IconButton(
                                onClick = { showGuardianInboxDialog = true },
                                modifier = Modifier.testTag("app_bar_sos_inbox_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.NotificationsActive,
                                    contentDescription = "هشدارهای اضطراری دریافتی",
                                    tint = CoralRed
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0F172A))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = EmeraldGreen,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (CallDatabase.isSqlCipherActive) "SQLCipher" else "AES-256",
                                    fontSize = 10.sp,
                                    color = EmeraldGreen,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        IconButton(
                            onClick = { showGuideDialog = true },
                            modifier = Modifier.testTag("app_bar_guide_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "راهنما",
                                tint = NeonCyan
                            )
                        }

                        IconButton(
                            onClick = { SecurityManager.lockApp() },
                            modifier = Modifier.testTag("app_bar_lock_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "قفل امنیتی 2FA",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { signOut(credentialManager, scope) },
                            modifier = Modifier.testTag("app_bar_logout_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "خروج از حساب گوگل",
                                tint = Color(0xFFEF4444)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xFF0F172A)
                    )
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = Color(0xFF0F172A),
                    tonalElevation = 8.dp
                ) {
                    NavTab.entries.forEach { tab ->
                        val isSelected = currentTab == tab
                        NavigationBarItem(
                            selected = isSelected,
                            onClick = { currentTab = tab },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.title,
                                    modifier = Modifier.size(22.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = tab.title,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color(0xFF00363D),
                                selectedTextColor = NeonCyan,
                                indicatorColor = NeonCyan,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.testTag(tab.tag)
                        )
                    }
                }
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "tab_transition"
                ) { tab ->
                    when (tab) {
                        NavTab.DIALER -> DialerScreen(viewModel = viewModel)
                        NavTab.HISTORY -> CallHistoryScreen(
                            viewModel = viewModel,
                            onShowOnMap = { call ->
                                viewModel.focusCallOnMap(call)
                                currentTab = NavTab.MAP
                            }
                        )
                        NavTab.MAP -> CallMapScreen(viewModel = viewModel)
                        NavTab.ANALYTICS -> AnalyticsScreen(viewModel = viewModel)
                        NavTab.WEB_ADMIN -> WebAdminScreen(viewModel = viewModel)
                    }
                }
            }
        }
    }
}
