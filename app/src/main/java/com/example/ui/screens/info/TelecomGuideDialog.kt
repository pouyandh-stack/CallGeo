package com.example.ui.screens.info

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NavyCard
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NeonCyan

private const val DEVELOPER_SUPPORT_EMAIL = "Aliaghili1353@gmail.com"

@Composable
fun TelecomGuideDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary)
            ) {
                Text("متوجه شدم", color = Color.White)
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "راهنمای فنی مکان‌یابی مخابراتی",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth()
            ) {
                Text(
                    text = "شفاف‌سازی فنی استانداردهای شبکه و نحوه عملکرد برنامه:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 22.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                GuideSection(
                    icon = Icons.Default.CellTower,
                    iconTint = NeonCyan,
                    title = "۱. شناسایی موقعیت اپراتور و پیش‌شماره (ملی و بین‌الملل)",
                    desc = "در پروتکل‌های مخابراتی (GSM/VoLTE)، پیش‌شماره‌های تلفن ثابت و همراه به مراکز استانی و شهری متصل هستند. برنامه CallGeo با پایگاه داده هوشمند خود، استان، شهر، مرکز مخابراتی و اپراتور (همراه اول، ایرانسل، رایتل و ثابت) را به صورت لحظه‌ای تشخیص می‌دهد."
                )

                Spacer(modifier = Modifier.height(10.dp))

                GuideSection(
                    icon = Icons.Default.Security,
                    iconTint = EmeraldGreen,
                    title = "۲. ثبت موقعیت GPS دستگاه و نقطه تماس",
                    desc = "هنگام تماس ورودی یا خروجی، مختصات دقیق جغرافیایی مکانی که در آن حضور دارید توسط سنسورهای GPS گوشی ثبت شده و روی نقشه برای تحلیل و گزارش اکسل ذخیره می‌گردد."
                )

                Spacer(modifier = Modifier.height(10.dp))

                GuideSection(
                    icon = Icons.Default.CheckCircle,
                    iconTint = AmberWarning,
                    title = "۳. رهگیری سازمانی و ناوگان (کلاینت مشترک)",
                    desc = "برای دریافت موقعیت زنده GPS نقطه مقابل (مثلاً همکاران، پرسنل یا اعضای خانواده)، اتصال کلاینت سازمانی مشترک به پنل وب الزامی است تا موقعیت زنده دوطرفه با رضایت و امنیت کامل همگام شود."
                )

                Spacer(modifier = Modifier.height(10.dp))

                GuideSection(
                    icon = Icons.Default.Warning,
                    iconTint = Color(0xFFEF4444),
                    title = "۴. امنیت و حریم خصوصی استاندارد",
                    desc = "برنامه با احراز هویت دو مرحله‌ای (2FA) و رمزنگاری دیتابیس (AES-256) طراحی شده تا داده‌های تماس شما کاملاً امن و محرمانه نگهداری شوند."
                )

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0F172A))
                        .border(1.dp, NavyCardBorder, RoundedCornerShape(12.dp))
                        .clickable {
                            val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:$DEVELOPER_SUPPORT_EMAIL")
                            }
                            runCatching { context.startActivity(mailIntent) }
                        }
                        .padding(12.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Email,
                                    contentDescription = "ایمیل پشتیبانی",
                                    tint = NeonCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "پشتیبانی و ارتباط:",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NeonCyan,
                                    fontSize = 12.sp
                                )
                            }
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(DEVELOPER_SUPPORT_EMAIL))
                                    copied = true
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "کپی ایمیل پشتیبانی",
                                    tint = EmeraldGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = DEVELOPER_SUPPORT_EMAIL,
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Ltr
                            ),
                            color = Color.White
                        )
                        if (copied) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "ایمیل کپی شد.",
                                fontSize = 10.sp,
                                color = EmeraldGreen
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
private fun GuideSection(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    desc: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0F172A))
            .padding(12.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = iconTint,
                    fontSize = 12.sp
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.5.sp,
                lineHeight = 18.sp
            )
        }
    }
}
