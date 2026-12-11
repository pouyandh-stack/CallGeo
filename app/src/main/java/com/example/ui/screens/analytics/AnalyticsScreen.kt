package com.example.ui.screens.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CallType
import com.example.ui.MainViewModel
import com.example.ui.TimeFilter
import com.example.ui.components.MetricCard
import com.example.ui.screens.export.ExportReportScreen
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralRed
import com.example.ui.theme.CyanDark
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NavyCard
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NeonCyan
import java.util.Calendar

@Composable
fun AnalyticsScreen(viewModel: MainViewModel) {
    val calls by viewModel.filteredCalls.collectAsStateWithLifecycle()
    val selectedTime by viewModel.selectedTimeFilter.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showExportModal by remember { mutableStateOf(false) }

    val totalCalls = calls.size
    val totalDurationSecs = remember(calls) { calls.sumOf { it.durationSeconds } }
    val incomingCalls = remember(calls) { calls.count { it.callType == CallType.INCOMING } }
    val outgoingCalls = remember(calls) { calls.count { it.callType == CallType.OUTGOING } }
    val missedCalls = remember(calls) { calls.count { it.callType == CallType.MISSED } }
    val rejectedCalls = remember(calls) { calls.count { it.callType == CallType.REJECTED } }

    val incomingRatio = if (totalCalls > 0) (incomingCalls * 100 / totalCalls) else 0
    val outgoingRatio = if (totalCalls > 0) (outgoingCalls * 100 / totalCalls) else 0
    val missedRatio = if (totalCalls > 0) (missedCalls * 100 / totalCalls) else 0
    val avgDurationSecs = if (totalCalls > 0) totalDurationSecs / totalCalls else 0

    if (showExportModal) {
        AlertDialog(
            onDismissRequest = { showExportModal = false },
            confirmButton = {
                TextButton(onClick = { showExportModal = false }) { Text("بستن") }
            },
            text = {
                Box(modifier = Modifier.height(480.dp)) {
                    ExportReportScreen(viewModel = viewModel)
                }
            },
            containerColor = NavyCard
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("analytics_screen")
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "گزارشات و نمودارهای آماری",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "تحلیل کمی، ساعات اوج و خروجی بومی .xlsx",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(
                    onClick = { showExportModal = true },
                    modifier = Modifier.testTag("analytics_export_preview_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.TableChart,
                        contentDescription = "تنظیمات و پیش‌نمایش گزارش",
                        tint = NeonCyan
                    )
                }
                IconButton(
                    onClick = { viewModel.exportPdf(context) },
                    modifier = Modifier.testTag("analytics_export_pdf_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureAsPdf,
                        contentDescription = "خروجی رسمی PDF",
                        tint = AmberWarning
                    )
                }
                Button(
                    onClick = { viewModel.exportExcel(context) },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("analytics_export_excel_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.FileDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("اکسل", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Quick Time Filter Chips
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeFilter.entries.forEach { filter ->
                item {
                    FilterChip(
                        selected = selectedTime == filter,
                        onClick = { viewModel.setTimeFilter(filter) },
                        label = { Text(filter.titleFa, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanPrimary,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Top Summary Metric Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricCard(
                title = "کل تماس‌ها",
                value = "$totalCalls تماس",
                subtitle = "سوابق فیلتر شده",
                icon = Icons.Default.Call,
                accentColor = NeonCyan,
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                title = "مجموع مکالمات",
                value = "${totalDurationSecs / 60} دقیقه",
                subtitle = "${totalDurationSecs % 60} ثانیه",
                icon = Icons.Default.AccessTime,
                accentColor = EmeraldGreen,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricCard(
                title = "سهم تماس‌های ورودی",
                value = "$incomingRatio%",
                subtitle = "$incomingCalls تماس ورودی",
                icon = Icons.Default.TrendingUp,
                accentColor = CyanPrimary,
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                title = "میانگین هر مکالمه",
                value = "${avgDurationSecs / 60}:${String.format("%02d", avgDurationSecs % 60)}",
                subtitle = "مدت زمان مفید",
                icon = Icons.Default.PieChart,
                accentColor = AmberWarning,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Chart 1: Donut Chart of Call Types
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
                    Icon(imageVector = Icons.Default.PieChart, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "نسبت توزیع تماس‌ها",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Box(
                        modifier = Modifier.size(130.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeWidth = 26f
                            val radius = (size.minDimension - strokeWidth) / 2
                            val center = Offset(size.width / 2, size.height / 2)

                            if (totalCalls == 0) {
                                drawCircle(
                                    color = Color(0xFF334155),
                                    radius = radius,
                                    center = center,
                                    style = Stroke(width = strokeWidth)
                                )
                            } else {
                                var startAngle = -90f
                                val incSweep = (incomingCalls.toFloat() / totalCalls) * 360f
                                val outSweep = (outgoingCalls.toFloat() / totalCalls) * 360f
                                val misSweep = (missedCalls.toFloat() / totalCalls) * 360f
                                val rejSweep = (rejectedCalls.toFloat() / totalCalls) * 360f

                                if (incSweep > 0) {
                                    drawArc(
                                        color = EmeraldGreen,
                                        startAngle = startAngle,
                                        sweepAngle = incSweep,
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                                    )
                                    startAngle += incSweep
                                }
                                if (outSweep > 0) {
                                    drawArc(
                                        color = CyanPrimary,
                                        startAngle = startAngle,
                                        sweepAngle = outSweep,
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                                    )
                                    startAngle += outSweep
                                }
                                if (misSweep > 0) {
                                    drawArc(
                                        color = CoralRed,
                                        startAngle = startAngle,
                                        sweepAngle = misSweep,
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                                    )
                                    startAngle += misSweep
                                }
                                if (rejSweep > 0) {
                                    drawArc(
                                        color = Color(0xFF64748B),
                                        startAngle = startAngle,
                                        sweepAngle = rejSweep,
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                                    )
                                }
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$totalCalls",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "تماس",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LegendItem(color = EmeraldGreen, label = "ورودی", value = "$incomingCalls ($incomingRatio%)")
                        LegendItem(color = CyanPrimary, label = "خروجی", value = "$outgoingCalls ($outgoingRatio%)")
                        LegendItem(color = CoralRed, label = "بی‌پاسخ", value = "$missedCalls ($missedRatio%)")
                        LegendItem(color = Color(0xFF64748B), label = "رد شده", value = "$rejectedCalls")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Chart 2: Hourly Call Traffic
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
                    Icon(imageVector = Icons.Default.BarChart, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "توزیع ساعتی مکالمات در ۲۴ ساعت",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                val hourlyCounts = remember(calls) {
                    val counts = IntArray(24) { 0 }
                    val cal = Calendar.getInstance()
                    calls.forEach { call ->
                        cal.timeInMillis = call.timestamp
                        val hour = cal.get(Calendar.HOUR_OF_DAY)
                        if (hour in 0..23) counts[hour]++
                    }
                    counts
                }

                val maxCount = (hourlyCounts.maxOrNull() ?: 1).coerceAtLeast(1)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    for (h in 0..23) {
                        val cnt = hourlyCounts[h]
                        val heightFraction = cnt.toFloat() / maxCount

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .height((heightFraction * 80).coerceAtLeast(6f).dp)
                                    .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                    .background(
                                        if (cnt > 0) {
                                            Brush.verticalGradient(listOf(NeonCyan, CyanDark))
                                        } else {
                                            Brush.verticalGradient(listOf(Color(0xFF1E293B), Color(0xFF1E293B)))
                                        }
                                    )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("۰۰:۰۰", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("۰۶:۰۰", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("۱۲:۰۰", fontSize = 10.sp, color = NeonCyan)
                    Text("۱۸:۰۰", fontSize = 10.sp, color = NeonCyan)
                    Text("۲۳:۵۹", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Chart 3: Top Provinces Ranking
        val provinceRanks = remember(calls) {
            calls.groupBy { it.province.ifBlank { "نامشخص" } }
                .mapValues { it.value.size }
                .toList()
                .sortedByDescending { it.second }
                .take(5)
        }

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
                    Icon(imageVector = Icons.Default.Public, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "تراکم جغرافیایی تماس‌ها بر اساس استان",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (provinceRanks.isEmpty()) {
                    Text(
                        text = "هنوز داده‌ای برای تحلیل جغرافیایی ثبت نشده است.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val maxProvinceCount = (provinceRanks.firstOrNull()?.second ?: 1).coerceAtLeast(1)

                    provinceRanks.forEach { (prov, cnt) ->
                        val fraction = cnt.toFloat() / maxProvinceCount
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = prov,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "$cnt تماس",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF0F172A))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Brush.horizontalGradient(listOf(NeonCyan, EmeraldGreen)))
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun LegendItem(color: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "$label: ",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            fontSize = 12.sp
        )
    }
}
