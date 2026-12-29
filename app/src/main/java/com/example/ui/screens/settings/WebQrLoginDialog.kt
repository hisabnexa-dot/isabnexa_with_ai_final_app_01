package com.example.ui.screens.settings

import android.Manifest
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.util.ScanSoundPlayer
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.RoyalBlue
import com.example.ui.theme.SkyBlue
import com.example.ui.theme.SuccessGreen
import com.example.ui.viewmodel.WebQrLoginState
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

@OptIn(ExperimentalGetImage::class)
@Composable
fun WebQrLoginDialog(
    languageCode: String,
    ownerDisplayName: String,
    ownerDisplayPhone: String,
    shopName: String,
    webQrState: WebQrLoginState,
    onQrScanned: (String) -> Unit,
    onRetryScan: () -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var scannedOnce by remember { mutableStateOf(false) }
    var manualCode by remember { mutableStateOf("") }
    var showManualEntry by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission && webQrState is WebQrLoginState.Idle) {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (webQrState !is WebQrLoginState.Connecting) onDismiss()
        },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(PrimaryBlue.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            tint = PrimaryBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = if (isBn) "ওয়েব লগইন (QR স্ক্যান)" else "Web Login (Scan QR)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (webQrState !is WebQrLoginState.Connecting) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = if (isBn) "বন্ধ করুন" else "Close"
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (webQrState) {
                    is WebQrLoginState.Connecting -> {
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(PrimaryBlue.copy(alpha = 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = PrimaryBlue,
                                strokeWidth = 4.dp,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                        Text(
                            text = if (isBn) "আপনার আইডিটি ওয়েবে লগইন হচ্ছে..." else "Logging your account into the web...",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = PrimaryBlue
                        )
                        Text(
                            text = buildString {
                                append(ownerDisplayName)
                                if (ownerDisplayPhone.isNotBlank() && ownerDisplayPhone != "—") {
                                    append(" • ")
                                    append(ownerDisplayPhone)
                                }
                                if (shopName.isNotBlank()) {
                                    append("\n")
                                    append(shopName)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    is WebQrLoginState.Success -> {
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(SuccessGreen.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreen,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                        Text(
                            text = if (isBn) "ওয়েবে লগইন সম্পন্ন হয়েছে!" else "Web Login Successful!",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            color = SuccessGreen
                        )
                        Text(
                            text = if (isBn) {
                                "আপনার এই আইডি ($ownerDisplayName) এখন ওয়েবে কানেক্ট ও লগইন হয়ে গেছে।"
                            } else {
                                "Your account ($ownerDisplayName) is now connected and logged in on the web."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    is WebQrLoginState.Error -> {
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(ErrorRed.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = ErrorRed,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                        Text(
                            text = if (isBn) "ওয়েবে লগইন করা যায়নি" else "Web Login Failed",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = ErrorRed
                        )
                        Text(
                            text = webQrState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    WebQrLoginState.Idle -> {
                        Text(
                            text = if (isBn) {
                                "ওয়েব স্ক্রিনে থাকা QR কোডটি ক্যামেরার ফ্রেমের ভেতর ধরুন। স্ক্যান করার সাথে সাথে আপনার আইডি ওয়েবে লগইন হয়ে যাবে।"
                            } else {
                                "Point the camera at the QR code shown on your web screen to connect and log in automatically."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (hasPermission) {
                            var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
                            var isDisposed by remember { mutableStateOf(false) }
                            val executor = remember { Executors.newSingleThreadExecutor() }
                            val scanner = remember {
                                val options = BarcodeScannerOptions.Builder()
                                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                                    .build()
                                BarcodeScanning.getClient(options)
                            }
                            DisposableEffect(scanner) {
                                onDispose {
                                    isDisposed = true
                                    runCatching { boundProvider?.unbindAll() }
                                    runCatching { executor.shutdownNow() }
                                    runCatching { scanner.close() }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(1.5.dp, PrimaryBlue.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            ) {
                                AndroidView(
                                    modifier = Modifier.fillMaxSize(),
                                    factory = { ctx ->
                                        val previewView = PreviewView(ctx).apply {
                                            layoutParams = ViewGroup.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                        }
                                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                        cameraProviderFuture.addListener({
                                            if (isDisposed) return@addListener
                                            val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@addListener
                                            boundProvider = cameraProvider
                                            val preview = Preview.Builder().build().also {
                                                it.surfaceProvider = previewView.surfaceProvider
                                            }
                                            val analysis = ImageAnalysis.Builder()
                                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                                .build()
                                            analysis.setAnalyzer(executor) { imageProxy ->
                                                val mediaImage = imageProxy.image
                                                if (mediaImage != null && !scannedOnce && !isDisposed) {
                                                    try {
                                                        val inputImage = InputImage.fromMediaImage(
                                                            mediaImage,
                                                            imageProxy.imageInfo.rotationDegrees
                                                        )
                                                        scanner.process(inputImage)
                                                            .addOnSuccessListener { barcodes ->
                                                                val raw = barcodes.firstOrNull()?.rawValue
                                                                if (!raw.isNullOrBlank() && !scannedOnce && !isDisposed) {
                                                                    scannedOnce = true
                                                                    ScanSoundPlayer.playScanFeedback(context, view)
                                                                    onQrScanned(raw)
                                                                }
                                                            }
                                                            .addOnCompleteListener { imageProxy.close() }
                                                    } catch (_: Exception) {
                                                        imageProxy.close()
                                                    }
                                                } else {
                                                    imageProxy.close()
                                                }
                                            }
                                            runCatching {
                                                cameraProvider.unbindAll()
                                                cameraProvider.bindToLifecycle(
                                                    lifecycleOwner,
                                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                                    preview,
                                                    analysis
                                                )
                                            }
                                        }, ContextCompat.getMainExecutor(ctx))
                                        previewView
                                    }
                                )

                                // Crisp Dark Red QR scanner corner viewfinder overlay
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val boxSize = minOf(size.width, size.height) * 0.62f
                                    val left = (size.width - boxSize) / 2f
                                    val top = (size.height - boxSize) / 2f
                                    val right = left + boxSize
                                    val bottom = top + boxSize
                                    val cornerLen = boxSize * 0.2f
                                    val stroke = 4.dp.toPx()
                                    val frameColor = Color(0xFFFFFFFF)
                                    val accentColor = Color(0xFFFCA5A5)

                                    // Top-left
                                    drawLine(accentColor, Offset(left, top), Offset(left + cornerLen, top), strokeWidth = stroke, cap = StrokeCap.Round)
                                    drawLine(accentColor, Offset(left, top), Offset(left, top + cornerLen), strokeWidth = stroke, cap = StrokeCap.Round)
                                    // Top-right
                                    drawLine(accentColor, Offset(right - cornerLen, top), Offset(right, top), strokeWidth = stroke, cap = StrokeCap.Round)
                                    drawLine(accentColor, Offset(right, top), Offset(right, top + cornerLen), strokeWidth = stroke, cap = StrokeCap.Round)
                                    // Bottom-left
                                    drawLine(accentColor, Offset(left, bottom - cornerLen), Offset(left, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
                                    drawLine(accentColor, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
                                    // Bottom-right
                                    drawLine(accentColor, Offset(right - cornerLen, bottom), Offset(right, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
                                    drawLine(accentColor, Offset(right, bottom - cornerLen), Offset(right, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
                                    // Subtle center laser guide
                                    val midY = (top + bottom) / 2f
                                    drawLine(
                                        frameColor.copy(alpha = 0.55f),
                                        Offset(left + 14.dp.toPx(), midY),
                                        Offset(right - 14.dp.toPx(), midY),
                                        strokeWidth = 1.5.dp.toPx()
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SkyBlue.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.CameraAlt,
                                        contentDescription = null,
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(30.dp)
                                    )
                                    Text(
                                        text = if (isBn) "QR কোড স্ক্যান করতে ক্যামেরা পারমিশন দিন।" else "Grant camera permission to scan the web QR code.",
                                        style = MaterialTheme.typography.bodySmall,
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = { launcher.launch(Manifest.permission.CAMERA) },
                                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(if (isBn) "ক্যামেরা চালু করুন" else "Allow Camera", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        TextButton(
                            onClick = { showManualEntry = !showManualEntry },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = if (isBn) {
                                    if (showManualEntry) "ম্যানুয়াল কোড লুকান" else "ম্যানুয়াল কোড দিয়ে কানেক্ট করবেন?"
                                } else {
                                    if (showManualEntry) "Hide manual code" else "Enter code manually instead?"
                                },
                                color = RoyalBlue,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (showManualEntry) {
                            OutlinedTextField(
                                value = manualCode,
                                onValueChange = { manualCode = it },
                                label = { Text(if (isBn) "ওয়েব সেশন কোড / লিংক" else "Web Session Code / Link") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("web_qr_manual_code_input")
                            )
                            GradientPrimaryButton(
                                text = if (isBn) "ওয়েবে কানেক্ট করুন" else "Connect to Web",
                                onClick = {
                                    if (manualCode.isNotBlank()) {
                                        scannedOnce = true
                                        onQrScanned(manualCode.trim())
                                    }
                                },
                                enabled = manualCode.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "web_qr_manual_connect_btn"
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (webQrState) {
                is WebQrLoginState.Success -> {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = Color.White),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("web_qr_done_btn")
                    ) {
                        Text(if (isBn) "সম্পন্ন" else "Done", fontWeight = FontWeight.Bold)
                    }
                }
                is WebQrLoginState.Error -> {
                    Button(
                        onClick = {
                            scannedOnce = false
                            onRetryScan()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("web_qr_retry_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBn) "আবার স্ক্যান করুন" else "Scan Again", fontWeight = FontWeight.Bold)
                    }
                }
                is WebQrLoginState.Connecting -> {}
                WebQrLoginState.Idle -> {}
            }
        },
        dismissButton = {
            if (webQrState !is WebQrLoginState.Connecting && webQrState !is WebQrLoginState.Success) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "বন্ধ করুন" else "Close")
                }
            }
        }
    )
}
