package com.example.ui.screens.history

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallMissed
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CallDatabase
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.ui.MainViewModel
import com.example.ui.TimeFilter
import com.example.ui.components.CallTypeBadge
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralRed
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NavyCard
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NeonCyan
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallHistoryScreen(
    viewModel: MainViewModel,
    onShowOnMap: (CallRecord) -> Unit = {}
) {
    val calls by viewModel.filteredCalls.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedType by viewModel.selectedTypeFilter.collectAsStateWithLifecycle()
    val selectedTime by viewModel.selectedTimeFilter.collectAsStateWithLifecycle()
    val selectedCall by viewModel.selectedCall.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var showDeleteConfirmDialog by remember { mutableStateOf<CallRecord?>(null) }

    val callLogLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms[Manifest.permission.READ_CALL_LOG] == true) {
            viewModel.importSystemCallLogs(context)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Security Status Pill & System Call Log Sync Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, NavyCardBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Security, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (CallDatabase.isSqlCipherActive) "SQLCipher AES-256 + همگام‌سازی ابر" else "همگام‌سازی ابری و حفاظت Keystore",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldGreen,
                    fontSize = 10.5.sp
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${calls.size} تماس",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonCyan,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        val hasCallLog = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.READ_CALL_LOG
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasCallLog) {
                            viewModel.importSystemCallLogs(context)
                        } else {
                            callLogLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CALL_LOG,
                                    Manifest.permission.PROCESS_OUTGOING_CALLS
                                )
                            )
                        }
                    },
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("sync_system_call_log_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = "همگام‌سازی گزارش تماس گوشی",
                        tint = NeonCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Search bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.setSearchQuery(it) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("call_history_search_input"),
            placeholder = { Text("جستجو بر اساس نام، شماره، شهر یا استان...", fontSize = 13.sp) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "جستجو",
                    tint = NeonCyan
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.setSearchQuery("") }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "پاک کردن",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = NavyCard,
                unfocusedContainerColor = NavyCard,
                focusedBorderColor = NeonCyan,
                unfocusedBorderColor = NavyCardBorder
            )
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Filter Chips Row (Call Type)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedType == null,
                    onClick = { viewModel.setTypeFilter(null) },
                    label = { Text("همه تماس‌ها", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanPrimary,
                        selectedLabelColor = Color.White
                    )
                )
            }
            item {
                FilterChip(
                    selected = selectedType == CallType.INCOMING,
                    onClick = { viewModel.setTypeFilter(CallType.INCOMING) },
                    label = { Text("ورودی", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldGreen,
                        selectedLabelColor = Color.White
                    )
                )
            }
            item {
                FilterChip(
                    selected = selectedType == CallType.OUTGOING,
                    onClick = { viewModel.setTypeFilter(CallType.OUTGOING) },
                    label = { Text("خروجی", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanPrimary,
                        selectedLabelColor = Color.White
                    )
                )
            }
            item {
                FilterChip(
                    selected = selectedType == CallType.MISSED,
                    onClick = { viewModel.setTypeFilter(CallType.MISSED) },
                    label = { Text("بی‌پاسخ", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CoralRed,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Time Filters Row
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TimeFilter.entries.forEach { filter ->
                item {
                    val isSelected = selectedTime == filter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) NeonCyan.copy(alpha = 0.2f) else Color.Transparent)
                            .border(1.dp, if (isSelected) NeonCyan else NavyCardBorder, RoundedCornerShape(8.dp))
                            .clickable { viewModel.setTimeFilter(filter) }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = filter.titleFa,
                            color = if (isSelected) NeonCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Call List
        if (calls.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "هیچ تماسی ثبت یا یافت نشد",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "از تب تماس یک تماس واقعی یا آزمایشی برقرار کنید تا مختصات GPS آن ثبت شود.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("call_history_list"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(calls, key = { "${it.id}_${it.cloudId}_${it.timestamp}" }) { call ->
                    CallItemCard(
                        call = call,
                        onClick = { viewModel.selectCall(call) },
                        onToggleStar = { viewModel.toggleStarred(call) },
                        onDelete = { showDeleteConfirmDialog = call }
                    )
                }
            }
        }
    }

    // Detail Dialog
    selectedCall?.let { call ->
        CallDetailDialog(
            call = call,
            onDismiss = { viewModel.selectCall(null) },
            onCall = {
                val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                    data = Uri.parse("tel:${call.phoneNumber}")
                }
                context.startActivity(dialIntent)
            },
            onShowOnMap = {
                viewModel.selectCall(null)
                onShowOnMap(call)
            },
            onSaveNotes = { updatedNotes ->
                viewModel.updateCallNotes(call, updatedNotes)
            },
            onDelete = {
                viewModel.deleteCall(call)
            }
        )
    }

    // Delete Confirmation Dialog
    showDeleteConfirmDialog?.let { targetCall ->
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = null },
            title = { Text("حذف تماس از پایگاه داده رمزنگاری‌شده") },
            text = { Text("آیا از حذف رکورد تماس ${targetCall.callerName} از حافظه محلی و ابر اطمینان دارید؟") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCall(targetCall)
                        showDeleteConfirmDialog = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralRed)
                ) {
                    Text("حذف رکورد", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = null }) {
                    Text("انصراف")
                }
            },
            containerColor = NavyCard
        )
    }
}

@Composable
private fun CallItemCard(
    call: CallRecord,
    onClick: () -> Unit,
    onToggleStar: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(NavyCard)
            .border(1.dp, NavyCardBorder, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(14.dp)
            .testTag("call_item_${call.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val (icon, tint) = when (call.callType) {
                CallType.INCOMING -> Icons.Default.CallReceived to EmeraldGreen
                CallType.OUTGOING -> Icons.Default.CallMade to CyanPrimary
                CallType.MISSED -> Icons.Default.CallMissed to CoralRed
                CallType.REJECTED -> Icons.Default.Clear to Color(0xFF94A3B8)
            }

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = call.callType.titleFa,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = call.callerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    CallTypeBadge(callType = call.callType)
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = call.phoneNumber,
                    style = TextStyle(fontSize = 13.sp, letterSpacing = 0.5.sp, textDirection = TextDirection.Ltr),
                    color = NeonCyan
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        tint = AmberWarning,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "${call.province} • ${call.locationName.take(32)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }

                if (call.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "برچسب/یادداشت: ${call.notes.take(40)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeonCyan,
                        fontSize = 10.sp
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = dateFormat.format(Date(call.timestamp)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = call.formatDuration(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (call.durationSeconds > 0) EmeraldGreen else Color(0xFF94A3B8)
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleStar,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (call.isStarred) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "نشان کردن",
                            tint = if (call.isStarred) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "حذف",
                            tint = CoralRed.copy(alpha = 0.8f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallDetailDialog(
    call: CallRecord,
    onDismiss: () -> Unit,
    onCall: () -> Unit,
    onShowOnMap: () -> Unit,
    onSaveNotes: (String) -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault()) }
    var draftNotes by remember(call.id, call.notes) { mutableStateOf(call.notes) }
    val quickTags = listOf("مشتری VIP", "پیگیری فوری", "ارسال مرسوله", "تایید شده")

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onShowOnMap) {
                    Icon(imageVector = Icons.Default.Map, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("نقشه", color = EmeraldGreen)
                }
                Button(
                    onClick = onCall,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary)
                ) {
                    Icon(imageVector = Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("تماس")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onDelete()
                    onDismiss()
                }
            ) {
                Icon(imageVector = Icons.Default.Delete, contentDescription = null, tint = CoralRed, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("حذف رکورد", color = CoralRed)
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = AmberWarning,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "جزئیات تماس و موقعیت مکانی",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow(label = "مخاطب:", value = call.callerName)
                DetailRow(label = "شماره تلفن:", value = call.phoneNumber, isLtr = true)
                DetailRow(label = "نوع تماس:", value = call.callType.titleFa)
                DetailRow(label = "مدت مکالمه:", value = "${call.formatDuration()} (${call.durationSeconds} ثانیه)")
                DetailRow(label = "تاریخ و زمان:", value = dateFormat.format(Date(call.timestamp)))
                DetailRow(label = "استان و آدرس:", value = "${call.province} - ${call.locationName}")
                DetailRow(label = "اپراتور مخابراتی:", value = call.operatorName)
                DetailRow(
                    label = "مختصات GPS:",
                    value = "${String.format("%.4f", call.latitude)}, ${String.format("%.4f", call.longitude)}",
                    isLtr = true
                )
                DetailRow(label = "رمزنگاری:", value = if (CallDatabase.isSqlCipherActive) "SQLCipher AES-256" else "Keystore + TLS")
                DetailRow(label = "هش اصالت داده:", value = call.securityHash.take(12) + "...")

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "برچسب سریع و یادداشت تماس:",
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(quickTags) { tag ->
                        FilterChip(
                            selected = draftNotes.contains(tag),
                            onClick = {
                                draftNotes = if (draftNotes.isBlank()) tag else if (draftNotes.contains(tag)) draftNotes else "$tag • $draftNotes"
                            },
                            label = { Text(tag, fontSize = 10.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = draftNotes,
                    onValueChange = { draftNotes = it },
                    placeholder = { Text("یادداشت یا توضیح تماس را بنویسید...", fontSize = 12.sp) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { onSaveNotes(draftNotes) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_call_notes_button")
                ) {
                    Text("ذخیره یادداشت در دیتابیس و ابر", color = EmeraldGreen, fontSize = 12.sp)
                }
            }
        },
        containerColor = NavyCard
    )
}

@Composable
private fun DetailRow(label: String, value: String, isLtr: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (isLtr) TextStyle(fontSize = 12.sp, textDirection = TextDirection.Ltr) else MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
