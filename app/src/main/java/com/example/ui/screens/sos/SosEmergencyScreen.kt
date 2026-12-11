package com.example.ui.screens.sos

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.SosAlert
import com.example.data.model.SosDispatchResult
import com.example.device.GpsReading
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralRed
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyCard
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NeonCyan
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CapturedEvidenceFrame(
    val file: File,
    val base64Jpeg: String,
    val previewBitmap: Bitmap
)

@Composable
fun SosEmergencyDialog(
    initialGuardianPhone: String,
    guardianName: String,
    currentGps: GpsReading?,
    isSending: Boolean,
    lastResult: SosDispatchResult?,
    onSaveGuardian: (name: String, phone: String) -> Unit,
    onSendSos: (guardianPhone: String, note: String, photoBase64List: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var guardianPhone by remember { mutableStateOf(initialGuardianPhone) }
    var sosNote by remember { mutableStateOf("درخواست کمک فوری (SOS) — ثبت تصویر دوربین و موقعیت لحظه‌ای") }
    var useFrontCamera by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var autoDispatched by remember { mutableStateOf(false) }
    var burstProgress by remember { mutableIntStateOf(0) }
    var burstRunning by remember { mutableStateOf(false) }
    var captureError by remember { mutableStateOf<String?>(null) }

    val capturedFrames = remember { mutableStateListOf<CapturedEvidenceFrame>() }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var cameraReady by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "sos_pulse")
    val alertPulseColor by pulseTransition.animateColor(
        initialValue = Color(0xFF991B1B),
        targetValue = Color(0xFFEF4444),
        animationSpec = infiniteRepeatable(
            animation = tween(650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sos_color"
    )

    // Auto-capture a 3-photo burst when camera binds for immediate emergency documentation
    LaunchedEffect(cameraReady, hasCameraPermission) {
        if (hasCameraPermission && cameraReady && capturedFrames.isEmpty() && !burstRunning) {
            val cap = imageCaptureRef ?: return@LaunchedEffect
            burstRunning = true
            captureError = null
            for (shot in 1..3) {
                burstProgress = shot
                captureSosFrame(
                    context = context,
                    imageCapture = cap,
                    shotIndex = shot,
                    onCaptured = { frame ->
                        if (capturedFrames.size < 3) {
                            capturedFrames.add(frame)
                        }
                    },
                    onError = { err ->
                        captureError = err
                    }
                )
                if (shot < 3) delay(1100L)
            }
            burstRunning = false
            // Auto-send immediately if guardian phone is already configured
            if (!autoDispatched && guardianPhone.filter(Char::isDigit).length >= 7 && capturedFrames.isNotEmpty()) {
                autoDispatched = true
                onSendSos(
                    guardianPhone,
                    sosNote,
                    capturedFrames.map { it.base64Jpeg }
                )
            }
        }
    }

    LaunchedEffect(torchEnabled, boundCamera) {
        runCatching {
            boundCamera?.cameraControl?.enableTorch(torchEnabled)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
                .testTag("sos_emergency_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = MidnightNavy
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                // Pulsing Emergency Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(alertPulseColor.copy(alpha = 0.25f))
                        .border(1.5.dp, alertPulseColor, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "هشدار اضطراری",
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "حالت اضطراری SOS — دوربین مستندساز",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = when {
                                    burstRunning -> "دوربین را به سمت فرد یا حادثه بگیرید... عکس $burstProgress از ۳"
                                    capturedFrames.isNotEmpty() -> "${capturedFrames.size} تصویر با وضوح کامل ثبت شد"
                                    hasCameraPermission -> "آماده‌سازی دوربین..."
                                    else -> "نیاز به مجوز دوربین برای ثبت تصویر اضطراری"
                                },
                                fontSize = 11.sp,
                                color = Color(0xFFFECACA)
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("sos_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "بستن SOS", tint = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Live Visible CameraX Preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .border(1.dp, NavyCardBorder, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (hasCameraPermission) {
                        val previewView = remember {
                            PreviewView(context).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                            }
                        }

                        LaunchedEffect(useFrontCamera, lifecycleOwner) {
                            cameraReady = false
                            val providerFuture = ProcessCameraProvider.getInstance(context)
                            providerFuture.addListener({
                                try {
                                    val cameraProvider = providerFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val imageCapture = ImageCapture.Builder()
                                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                        .build()
                                    val selector = if (useFrontCamera) {
                                        CameraSelector.DEFAULT_FRONT_CAMERA
                                    } else {
                                        CameraSelector.DEFAULT_BACK_CAMERA
                                    }
                                    cameraProvider.unbindAll()
                                    val camera = cameraProvider.bindToLifecycle(
                                        lifecycleOwner,
                                        selector,
                                        preview,
                                        imageCapture
                                    )
                                    imageCaptureRef = imageCapture
                                    boundCamera = camera
                                    cameraReady = true
                                } catch (e: Exception) {
                                    Log.e("SosCamera", "Camera bind failed: ${e.message}")
                                    captureError = "عدم امکان راه‌اندازی دوربین: ${e.localizedMessage}"
                                }
                            }, ContextCompat.getMainExecutor(context))
                        }

                        AndroidView(
                            factory = { previewView },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Camera HUD controls (visible flash/torch & camera flip + manual retake)
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = { torchEnabled = !torchEnabled },
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.6f))
                            ) {
                                Icon(
                                    imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                    contentDescription = "نور فلش",
                                    tint = if (torchEnabled) AmberWarning else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { useFrontCamera = !useFrontCamera },
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.6f))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Cameraswitch,
                                    contentDescription = "تعویض دوربین",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Manual Shutter / Retake Burst Button
                        Button(
                            onClick = {
                                val cap = imageCaptureRef ?: return@Button
                                if (!burstRunning) {
                                    capturedFrames.clear()
                                    autoDispatched = false
                                    cameraReady = false
                                    cameraReady = true
                                } else {
                                    captureSosFrame(
                                        context = context,
                                        imageCapture = cap,
                                        shotIndex = capturedFrames.size + 1,
                                        onCaptured = { frame ->
                                            if (capturedFrames.size < 3) {
                                                capturedFrames.add(frame)
                                            } else {
                                                capturedFrames[0] = capturedFrames[1]
                                                capturedFrames[1] = capturedFrames[2]
                                                capturedFrames[2] = frame
                                            }
                                        },
                                        onError = { captureError = it }
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CoralRed.copy(alpha = 0.9f)),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp)
                                .testTag("sos_retake_burst_button")
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (burstRunning) "در حال ثبت..." else "ثبت مجدد ۳ عکس فوری",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, tint = CoralRed, modifier = Modifier.size(40.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "برای ثبت تصویر فرد مزاحم یا محیط حادثه، مجوز دوربین را تایید کنید.",
                                color = Color.White,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary)
                            ) {
                                Text("اعطای دسترسی دوربین")
                            }
                        }
                    }
                }

                captureError?.let { err ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = err, color = AmberWarning, fontSize = 11.sp)
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Captured 3-Photo Burst Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (idx in 0 until 3) {
                        val frame = capturedFrames.getOrNull(idx)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1.1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(NavyCard)
                                .border(
                                    1.dp,
                                    if (frame != null) EmeraldGreen.copy(alpha = 0.7f) else NavyCardBorder,
                                    RoundedCornerShape(10.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (frame != null) {
                                Image(
                                    bitmap = frame.previewBitmap.asImageBitmap(),
                                    contentDescription = "تصویر اضطراری ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text("${idx + 1}/3", color = EmeraldGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (burstRunning && burstProgress == idx + 1) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = CoralRed)
                                    } else {
                                        Text("تصویر ${idx + 1}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Current GPS Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NavyCard)
                        .border(1.dp, NavyCardBorder, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (currentGps != null) {
                                "GPS ارسالی: ${currentGps.addressLine} (${String.format("%.4f", currentGps.latitude)}, ${String.format("%.4f", currentGps.longitude)})"
                            } else {
                                "GPS دستگاه در حال جستجو است؛ هنگام ارسال پیوست می‌شود."
                            },
                            fontSize = 11.sp,
                            color = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Guardian Number Input (LTR)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = guardianPhone,
                        onValueChange = { guardianPhone = it },
                        label = { Text("شماره سرپرست / فرد امین ($guardianName)", fontSize = 12.sp) },
                        placeholder = { Text("0912...") },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, textDirection = TextDirection.Ltr, fontWeight = FontWeight.Bold),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CoralRed,
                            unfocusedBorderColor = NavyCardBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sos_guardian_phone_input")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = sosNote,
                    onValueChange = { sosNote = it },
                    label = { Text("پیام اضطراری ارسالی", fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonCyan,
                        unfocusedBorderColor = NavyCardBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // Delivery Result Feedback
                lastResult?.let { res ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (res.deliveredToGuardianInbox) EmeraldGreen.copy(alpha = 0.18f) else AmberWarning.copy(alpha = 0.16f)
                            )
                            .border(
                                1.dp,
                                if (res.deliveredToGuardianInbox) EmeraldGreen else AmberWarning,
                                RoundedCornerShape(10.dp)
                            )
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (res.deliveredToGuardianInbox) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (res.deliveredToGuardianInbox) EmeraldGreen else AmberWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (res.deliveredToGuardianInbox) {
                                    "هشدار SOS + ${res.alert.photoBase64List().size} عکس + موقعیت GPS مستقیماً به صندوق سرپرست (${res.alert.guardianPhone}) و پنل وب ارسال شد!"
                                } else {
                                    "هشدار و عکس‌ها در حساب ابری و پنل وب ذخیره شد. شماره سرپرست هنوز در CallGeo فعال نشده؛ از دکمه «اشتراک با پیام‌رسان» یا «تماس فوری» نیز استفاده کنید."
                                },
                                fontSize = 11.sp,
                                color = Color.White
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Primary Action: Dispatch SOS + Photos to Guardian & Cloud
                Button(
                    onClick = {
                        if (guardianPhone.filter(Char::isDigit).length >= 7) {
                            onSaveGuardian(guardianName, guardianPhone)
                            onSendSos(
                                guardianPhone,
                                sosNote,
                                capturedFrames.map { it.base64Jpeg }
                            )
                        }
                    },
                    enabled = !isSending && guardianPhone.filter(Char::isDigit).length >= 7,
                    colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sos_dispatch_button")
                ) {
                    if (isSending) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("در حال ارسال فوری تصاویر و GPS...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "ارسال فوری SOS + ${capturedFrames.size} عکس + GPS برای سرپرست",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Secondary Emergency Actions: Instant Call + Share Evidence Files (WhatsApp/Telegram/etc.)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clean = guardianPhone.trim()
                            if (clean.isNotBlank()) {
                                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean"))
                                runCatching { context.startActivity(dialIntent) }
                            }
                        },
                        enabled = guardianPhone.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Call, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("تماس با سرپرست", color = EmeraldGreen, fontSize = 11.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            shareSosEvidenceIntent(
                                context = context,
                                frames = capturedFrames.toList(),
                                gps = currentGps,
                                note = sosNote
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("ارسال در پیام‌رسان", color = NeonCyan, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun GuardianSosInboxDialog(
    alerts: List<SosAlert>,
    onShowOnMap: (SosAlert) -> Unit,
    onDeleteAlert: (SosAlert) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var zoomedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    zoomedBitmap?.let { bmp ->
        AlertDialog(
            onDismissRequest = { zoomedBitmap = null },
            confirmButton = {
                TextButton(onClick = { zoomedBitmap = null }) { Text("بستن") }
            },
            text = {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "تصویر بزرگ‌شده هشدار SOS",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            },
            containerColor = NavyCard
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary)
            ) {
                Text("بستن صندوق هشدار")
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = CoralRed, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("هشدارهای اضطراری دریافتی (${alerts.size})", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (alerts.isEmpty()) {
                    Text(
                        text = "در حال حاضر هشدار اضطراری فعالی برای شماره شما وجود ندارد.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val timeFmt = remember { SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault()) }
                    alerts.forEach { alert ->
                        val bitmaps = remember(alert.id, alert.photo1B64, alert.photo2B64, alert.photo3B64) {
                            alert.photoBase64List().mapNotNull { decodeBase64ToBitmap(it) }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0F172A))
                                .border(1.dp, CoralRed.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${alert.senderName} (${alert.senderPhone})",
                                        fontWeight = FontWeight.Bold,
                                        color = CoralRed,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = timeFmt.format(Date(alert.timestampMs)),
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteAlert(alert) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "حذف هشدار", tint = AmberWarning, modifier = Modifier.size(16.dp))
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = alert.note, fontSize = 11.sp, color = Color.White)
                            Text(
                                text = "موقعیت: ${alert.address} (${String.format("%.4f", alert.latitude)}, ${String.format("%.4f", alert.longitude)})",
                                fontSize = 10.sp,
                                color = EmeraldGreen
                            )

                            if (bitmaps.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    bitmaps.forEachIndexed { i, bmp ->
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "عکس ارسالی ${i + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(1.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                                .clickable { zoomedBitmap = bmp }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onShowOnMap(alert) },
                                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("نمایش روی نقشه", fontSize = 11.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${alert.senderPhone}"))
                                        runCatching { context.startActivity(dialIntent) }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Call, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("تماس با ارسال‌کننده", color = EmeraldGreen, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        },
        containerColor = NavyCard
    )
}

private fun captureSosFrame(
    context: Context,
    imageCapture: ImageCapture,
    shotIndex: Int,
    onCaptured: (CapturedEvidenceFrame) -> Unit,
    onError: (String) -> Unit
) {
    val executor = ContextCompat.getMainExecutor(context)
    imageCapture.takePicture(
        executor,
        object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (decoded == null) {
                        onError("خطا در پردازش تصویر $shotIndex")
                        return
                    }
                    val rotated = rotateBitmapIfNeeded(decoded, image.imageInfo.rotationDegrees)
                    val evidenceDir = File(context.cacheDir, "sos_evidence").apply { mkdirs() }
                    val jpgFile = File(evidenceDir, "sos_${System.currentTimeMillis()}_$shotIndex.jpg")
                    FileOutputStream(jpgFile).use { out ->
                        rotated.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    }

                    // Scale down for fast zero-latency cloud & web panel Base64 transmission
                    val maxDim = 480
                    val scale = minOf(maxDim.toFloat() / rotated.width, maxDim.toFloat() / rotated.height, 1f)
                    val thumb = if (scale < 1f) {
                        Bitmap.createScaledBitmap(
                            rotated,
                            (rotated.width * scale).toInt().coerceAtLeast(1),
                            (rotated.height * scale).toInt().coerceAtLeast(1),
                            true
                        )
                    } else {
                        rotated
                    }
                    val baos = ByteArrayOutputStream()
                    thumb.compress(Bitmap.CompressFormat.JPEG, 58, baos)
                    val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

                    onCaptured(
                        CapturedEvidenceFrame(
                            file = jpgFile,
                            base64Jpeg = b64,
                            previewBitmap = thumb
                        )
                    )
                } catch (e: Exception) {
                    onError("خطا در ذخیره عکس: ${e.localizedMessage}")
                } finally {
                    image.close()
                }
            }

            override fun onError(exception: ImageCaptureException) {
                onError("خطای دوربین: ${exception.localizedMessage}")
            }
        }
    )
}

private fun rotateBitmapIfNeeded(source: Bitmap, rotationDegrees: Int): Bitmap {
    if (rotationDegrees == 0) return source
    val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
    return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
}

private fun decodeBase64ToBitmap(b64: String): Bitmap? {
    return runCatching {
        val clean = b64.substringAfter(",")
        val bytes = Base64.decode(clean, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}

private fun shareSosEvidenceIntent(
    context: Context,
    frames: List<CapturedEvidenceFrame>,
    gps: GpsReading?,
    note: String
) {
    val mapUrl = if (gps != null) "https://maps.google.com/?q=${gps.latitude},${gps.longitude}" else ""
    val message = buildString {
        appendLine("🚨 هشدار اضطراری SOS — CallGeo")
        appendLine(note)
        if (gps != null) {
            appendLine("موقعیت: ${gps.addressLine}")
            appendLine("نقشه گوگل: $mapUrl")
        }
    }

    val uris = ArrayList<Uri>()
    frames.forEach { frame ->
        if (frame.file.exists()) {
            runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    frame.file
                )
            }.getOrNull()?.let { uris.add(it) }
        }
    }

    val intent = if (uris.isNotEmpty()) {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_TEXT, message)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "ارسال فوری اطلاعات SOS برای سرپرست"))
    }
}
