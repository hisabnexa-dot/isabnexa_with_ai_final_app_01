package com.example.ui.screens.inventory

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.core.model.PosCartItem
import com.example.core.model.ProductDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.L10n
import com.example.core.util.ProductSpecUtils
import com.example.core.util.ScanSoundPlayer
import com.example.core.util.VisualImageMatcher
import com.example.core.util.VisualMatchResult
import com.example.data.repository.HisabNexaRepository
import com.example.ui.components.StatusPillBadge
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.RoyalBlue
import com.example.ui.theme.SuccessGreen
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

@OptIn(ExperimentalGetImage::class)
@Composable
fun BarcodeScannerDialog(
    languageCode: String = "bn",
    scanMode: String = "all", // "barcode", "qr", or "all"
    onCodeScanned: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val t = L10n.of(languageCode)

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var manualCode by remember { mutableStateOf("") }
    var scannedOnce by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    val titleText = when (scanMode) {
        "barcode" -> t.scannerTitleBarcode
        "qr" -> t.scannerTitleQr
        else -> t.scannerTitleBoth
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                Text(titleText, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (hasPermission) {
                    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
                    var isDisposed by remember { mutableStateOf(false) }
                    val executor = remember { Executors.newSingleThreadExecutor() }
                    val scanner = remember(scanMode) {
                        val optionsBuilder = BarcodeScannerOptions.Builder()
                        if (scanMode == "qr") {
                            optionsBuilder.setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                        } else {
                            optionsBuilder.setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
                        }
                        BarcodeScanning.getClient(optionsBuilder.build())
                    }
                    DisposableEffect(scanner) {
                        onDispose {
                            isDisposed = true
                            runCatching { boundProvider?.unbindAll() }
                            runCatching { executor.shutdownNow() }
                            runCatching { scanner.close() }
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(12.dp))) {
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
                                                            onCodeScanned(raw)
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
                    }
                } else {
                    Text(t.cameraPermissionHint, style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                        Text(t.grantCameraPermission)
                    }
                }

                OutlinedTextField(
                    value = manualCode,
                    onValueChange = { manualCode = it },
                    label = { Text(t.manualCodeLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (manualCode.isNotBlank()) onCodeScanned(manualCode.trim()) },
                enabled = manualCode.isNotBlank()
            ) {
                Text(t.useCodeBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t.close) }
        }
    )
}

/**
 * Compact 2-option popup letting the user choose between Barcode or QR scanning for an IMEI input field.
 */
@Composable
fun ImeiScanPickerDialog(
    languageCode: String = "bn",
    titleText: String? = null,
    onSelectMode: (String) -> Unit, // "barcode" or "qr"
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = PrimaryBlue)
                Text(
                    text = titleText ?: if (isBn) "IMEI স্ক্যান করুন" else "Scan IMEI",
                    fontWeight = FontWeight.ExtraBold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    onClick = { onSelectMode("barcode") },
                    shape = RoundedCornerShape(12.dp),
                    color = PrimaryBlue.copy(alpha = 0.08f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(PrimaryBlue.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                tint = PrimaryBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "বারকোড স্ক্যান করুন" else "Scan Barcode",
                                fontWeight = FontWeight.ExtraBold,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isBn) "বক্সের বারকোড থেকে IMEI নিন" else "Read IMEI from box barcode",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Surface(
                    onClick = { onSelectMode("qr") },
                    shape = RoundedCornerShape(12.dp),
                    color = RoyalBlue.copy(alpha = 0.08f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, RoyalBlue.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(RoyalBlue.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.QrCode2,
                                contentDescription = null,
                                tint = RoyalBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "কিউআর কোড স্ক্যান করুন" else "Scan QR Code",
                                fontWeight = FontWeight.ExtraBold,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isBn) "বক্সের QR কোড থেকে IMEI নিন" else "Read IMEI from QR code",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(t.close) }
        }
    )
}

@Composable
fun CameraPhotoCaptureDialog(
    languageCode: String = "bn",
    onPhotoCaptured: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val t = L10n.of(languageCode)

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isCapturing by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(Manifest.permission.CAMERA)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(t.takePhotoBtn, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = t.close)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (hasPermission) {
                    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
                    var isDisposed by remember { mutableStateOf(false) }
                    DisposableEffect(Unit) {
                        onDispose {
                            isDisposed = true
                            runCatching { boundProvider?.unbindAll() }
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(14.dp))) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val previewView = PreviewView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                                val capture = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .build()
                                imageCapture = capture

                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                cameraProviderFuture.addListener({
                                    if (isDisposed) return@addListener
                                    val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@addListener
                                    boundProvider = cameraProvider
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    runCatching {
                                        cameraProvider.unbindAll()
                                        cameraProvider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            capture
                                        )
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            }
                        )
                    }
                } else {
                    Text(t.cameraPermissionHint, style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                        Text(t.grantCameraPermission)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = hasPermission && imageCapture != null && !isCapturing,
                onClick = {
                    val cap = imageCapture ?: return@Button
                    isCapturing = true
                    val photoFile = File(context.cacheDir, "hn_prod_${System.currentTimeMillis()}.jpg")
                    val output = ImageCapture.OutputFileOptions.Builder(photoFile).build()
                    cap.takePicture(
                        output,
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                isCapturing = false
                                onPhotoCaptured(photoFile.toUri())
                            }

                            override fun onError(exception: ImageCaptureException) {
                                isCapturing = false
                            }
                        }
                    )
                }
            ) {
                Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(t.takePhotoBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t.cancel) }
        }
    )
}

@Composable
fun CameraPhotoSearchDialog(
    products: List<ProductDto>,
    languageCode: String = "bn",
    onProductSelected: (ProductDto) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val t = L10n.of(languageCode)

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isMatching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var matches by remember { mutableStateOf<List<VisualMatchResult>>(emptyList()) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    fun runMatchFromProvider(loader: suspend () -> Bitmap?) {
        scope.launch {
            isMatching = true
            hasSearched = true
            val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { loader() }.getOrNull()
            }
            if (bmp != null) {
                try {
                    matches = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        VisualImageMatcher.findMatchingProducts(bmp, products)
                    }
                } finally {
                    bmp.recycle()
                }
            } else {
                matches = emptyList()
            }
            isMatching = false
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runMatchFromProvider { VisualImageMatcher.decodeBitmapFromUri(context, uri) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                // Header with Title & Close 'X'
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = PrimaryBlue)
                        Text(t.cameraSearchOption, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = t.close)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))

                // Camera Preview Box
                if (hasPermission) {
                    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
                    var isDisposed by remember { mutableStateOf(false) }
                    DisposableEffect(Unit) {
                        onDispose {
                            isDisposed = true
                            runCatching { boundProvider?.unbindAll() }
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(14.dp))) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val previewView = PreviewView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                                val capture = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .build()
                                imageCapture = capture

                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                cameraProviderFuture.addListener({
                                    if (isDisposed) return@addListener
                                    val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@addListener
                                    boundProvider = cameraProvider
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    runCatching {
                                        cameraProvider.unbindAll()
                                        cameraProvider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            capture
                                        )
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            }
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(t.cameraPermissionHint, style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                            Text(t.grantCameraPermission)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val cap = imageCapture ?: return@Button
                            isMatching = true
                            val tmpFile = File(context.cacheDir, "hn_search_${System.currentTimeMillis()}.jpg")
                            val output = ImageCapture.OutputFileOptions.Builder(tmpFile).build()
                            cap.takePicture(
                                output,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                        runMatchFromProvider {
                                            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                                            val bmp = BitmapFactory.decodeFile(tmpFile.absolutePath, opts)
                                            tmpFile.delete()
                                            bmp
                                        }
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        isMatching = false
                                    }
                                }
                            )
                        },
                        enabled = hasPermission && imageCapture != null && !isMatching,
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(t.capturePhotoToSearch)
                    }
                    OutlinedButton(
                        onClick = { galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        enabled = !isMatching,
                        modifier = Modifier.weight(0.9f)
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(t.pickFromGalleryBtn)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (isMatching) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator()
                            Text(t.analyzingPhoto, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                } else if (hasSearched) {
                    Text(t.matchingProductsFound, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    if (matches.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text(t.noVisualMatchFound, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(matches) { res ->
                                val p = res.product
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            onProductSelected(p)
                                            onDismiss()
                                        },
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (!p.imageUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = p.imageUrl,
                                                contentDescription = p.name,
                                                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(p.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${t.stockLabel}: ${p.stockQuantity} ${p.unit} • ${CurrencyFormatter.bdt(p.sellingPrice)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = PrimaryBlue,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        StatusPillBadge("${res.scorePercent}%", SuccessGreen)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text(t.cameraSearchDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text(t.cancel, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Full-screen continuous QR/Barcode sale scanner.
 * Automatically matches scanned codes against stock products, plays a crisp beep,
 * adds items to the POS cart live, and displays a floating theme-colored summary bar
 * with checkmark feedback, running count, total amount, and a "Next" button to proceed
 * directly to checkout (color/customer selection and sale completion).
 */
@OptIn(ExperimentalGetImage::class)
@Composable
fun ContinuousQrSaleScannerDialog(
    products: List<ProductDto>,
    cartItems: List<PosCartItem> = emptyList(),
    cartItemCount: Int,
    cartTotalAmount: Double,
    languageCode: String = "bn",
    onProductScanned: (ProductDto) -> Unit,
    onUpdateItemQty: (productId: String, newQty: Double) -> Unit = { _, _ -> },
    onRemoveItem: (productId: String) -> Unit = { _ -> },
    onProceedToCheckout: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }

    var lastScannedProduct by remember { mutableStateOf<ProductDto?>(null) }
    var notFoundCode by remember { mutableStateOf<String?>(null) }

    val latestProducts by rememberUpdatedState(products)
    val latestOnProductScanned by rememberUpdatedState(onProductScanned)
    val latestCartItems by rememberUpdatedState(cartItems)

    // Strict per-session single-scan lock: never auto-add the same code/product more than once
    val scannedProductIds = remember { mutableSetOf<String>() }
    val scannedCodeKeys = remember { mutableSetOf<String>() }
    val productIdToCodes = remember { mutableMapOf<String, MutableSet<String>>() }
    val lastMissAtByCode = remember { mutableMapOf<String, Long>() }

    // Seed with items already in the cart when the scanner opens so they aren't re-added accidentally
    LaunchedEffect(Unit) {
        cartItems.forEach { scannedProductIds.add(it.product.id) }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(Manifest.permission.CAMERA)
    }
    LaunchedEffect(notFoundCode) {
        if (notFoundCode != null) {
            delay(2000L)
            notFoundCode = null
        }
    }

    val onPrimaryColor = if (PrimaryBlue.luminance() > 0.55f) Color(0xFF0F172A) else Color.White
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.25f
    val listBgColor = if (isDarkSurface) MaterialTheme.colorScheme.background else Color.White

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = listBgColor
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Compact Top Live Camera Section (smaller height, back button at top-left, no bottom nav)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.23f)
                        .background(Color.Black)
                ) {
                    if (hasPermission) {
                        var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
                        var isDisposed by remember { mutableStateOf(false) }
                        val executor = remember { Executors.newSingleThreadExecutor() }
                        val scanner = remember {
                            val options = BarcodeScannerOptions.Builder()
                                .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
                                .build()
                            BarcodeScanning.getClient(options)
                        }
                        DisposableEffect(scanner) {
                            onDispose {
                                isDisposed = true
                                runCatching { boundCamera?.cameraControl?.enableTorch(false) }
                                runCatching { boundProvider?.unbindAll() }
                                runCatching { executor.shutdownNow() }
                                runCatching { scanner.close() }
                            }
                        }

                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val previewView = PreviewView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    scaleType = PreviewView.ScaleType.FILL_CENTER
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
                                        if (mediaImage != null && !isDisposed) {
                                            try {
                                                val inputImage = InputImage.fromMediaImage(
                                                    mediaImage,
                                                    imageProxy.imageInfo.rotationDegrees
                                                )
                                                scanner.process(inputImage)
                                                    .addOnSuccessListener { barcodes ->
                                                        if (isDisposed) return@addOnSuccessListener
                                                        val raw = barcodes.firstOrNull()?.rawValue?.trim()
                                                        if (raw.isNullOrBlank()) return@addOnSuccessListener

                                                        val codeKey = raw.lowercase()
                                                        // Never scan the same code more than once in this session
                                                        if (codeKey in scannedCodeKeys) return@addOnSuccessListener

                                                        val now = System.currentTimeMillis()
                                                        val matched = latestProducts.firstOrNull { p ->
                                                            if (p.sku == HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU) return@firstOrNull false
                                                            p.barcode.equals(raw, ignoreCase = true) ||
                                                                p.qrCode.equals(raw, ignoreCase = true) ||
                                                                p.sku.equals(raw, ignoreCase = true) ||
                                                                p.id.equals(raw, ignoreCase = true) ||
                                                                ProductSpecUtils.parseSpec(p.description).imei
                                                                    .split(",", ";", "\n", " ")
                                                                    .any { im -> im.isNotBlank() && im.trim().equals(raw, ignoreCase = true) }
                                                        }

                                                        if (matched != null) {
                                                            val alreadyInCart = latestCartItems.any { it.product.id == matched.id }
                                                            if (matched.id !in scannedProductIds && !alreadyInCart) {
                                                                scannedProductIds.add(matched.id)
                                                                scannedCodeKeys.add(codeKey)
                                                                productIdToCodes.getOrPut(matched.id) { mutableSetOf() }.add(codeKey)
                                                                ScanSoundPlayer.playScanFeedback(context, view)
                                                                lastScannedProduct = matched
                                                                notFoundCode = null
                                                                latestOnProductScanned(matched)
                                                            }
                                                        } else {
                                                            val prevMiss = lastMissAtByCode[codeKey] ?: 0L
                                                            if (now - prevMiss >= 2200L) {
                                                                lastMissAtByCode[codeKey] = now
                                                                notFoundCode = raw
                                                            }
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
                                        val cam = cameraProvider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            analysis
                                        )
                                        boundCamera = cam
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            }
                        )

                        // Compact Viewfinder Frame + Green Scan Line
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val boxW = size.width * 0.68f
                            val boxH = (size.height * 0.48f).coerceAtLeast(56f)
                            val left = (size.width - boxW) / 2f
                            val top = (size.height - boxH) * 0.76f
                            val right = left + boxW
                            val bottom = top + boxH
                            val cornerLen = minOf(boxW, boxH) * 0.24f
                            val stroke = 3.dp.toPx()

                            val dim = Color.Black.copy(alpha = 0.32f)
                            drawRect(dim, topLeft = Offset(0f, 0f), size = androidx.compose.ui.geometry.Size(size.width, top))
                            drawRect(dim, topLeft = Offset(0f, bottom), size = androidx.compose.ui.geometry.Size(size.width, size.height - bottom))
                            drawRect(dim, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(left, boxH))
                            drawRect(dim, topLeft = Offset(right, top), size = androidx.compose.ui.geometry.Size(size.width - right, boxH))

                            val frameColor = Color.White
                            drawLine(frameColor, Offset(left, top), Offset(left + cornerLen, top), strokeWidth = stroke, cap = StrokeCap.Round)
                            drawLine(frameColor, Offset(left, top), Offset(left, top + cornerLen), strokeWidth = stroke, cap = StrokeCap.Round)
                            drawLine(frameColor, Offset(right, top), Offset(right - cornerLen, top), strokeWidth = stroke, cap = StrokeCap.Round)
                            drawLine(frameColor, Offset(right, top), Offset(right, top + cornerLen), strokeWidth = stroke, cap = StrokeCap.Round)
                            drawLine(frameColor, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
                            drawLine(frameColor, Offset(left, bottom), Offset(left, bottom - cornerLen), strokeWidth = stroke, cap = StrokeCap.Round)
                            drawLine(frameColor, Offset(right, bottom), Offset(right - cornerLen, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
                            drawLine(frameColor, Offset(right, bottom), Offset(right, bottom - cornerLen), strokeWidth = stroke, cap = StrokeCap.Round)

                            val midY = (top + bottom) / 2f
                            drawLine(
                                Color(0xFF22C55E).copy(alpha = 0.9f),
                                Offset(left + 10.dp.toPx(), midY),
                                Offset(right - 10.dp.toPx(), midY),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = t.cameraPermissionHint,
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = { launcher.launch(Manifest.permission.CAMERA) },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = onPrimaryColor),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Text(t.grantCameraPermission, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Top Overlay Header: Left Back Button + Title + Flash Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(Color.Black.copy(alpha = 0.48f))
                            .statusBarsPadding()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("qr_sale_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = if (isBn) "ফিরে যান" else "Back",
                                tint = Color.White
                            )
                        }
                        Text(
                            text = if (isBn) "বারকোড বিক্রি" else "Barcode Sale",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                        )
                        IconButton(
                            onClick = {
                                val next = !torchEnabled
                                torchEnabled = next
                                runCatching { boundCamera?.cameraControl?.enableTorch(next) }
                            },
                            modifier = Modifier.testTag("qr_sale_torch_btn")
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = if (isBn) "ফ্ল্যাশ" else "Flash",
                                tint = if (torchEnabled) Color(0xFFFACC15) else Color.White
                            )
                        }
                    }

                    // Not found warning pill at bottom edge of camera preview
                    notFoundCode?.let { miss ->
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(50),
                            color = Color(0xFFDC2626).copy(alpha = 0.94f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (isBn) "স্টকে পাওয়া যায়নি: $miss" else "Not found in stock: $miss",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // White Scrollable Scanned Products List Below Camera
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(listBgColor)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "স্ক্যান করা পণ্যসমূহ" else "Scanned Products",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = PrimaryBlue.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = if (isBn) "${DateUtils.localizeDigits(cartItemCount.toString(), languageCode)}টি" else "$cartItemCount pcs",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (cartItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .background(PrimaryBlue.copy(alpha = 0.10f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.QrCodeScanner,
                                        contentDescription = null,
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Text(
                                    text = if (isBn) "বারকোড বা QR কোড স্ক্যান করুন" else "Scan a barcode or QR code",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isBn) "প্রতিটি পণ্য একবার করে অটো যোগ হবে। পরিমাণ বাড়াতে নিচে + / - ব্যবহার করুন।" else "Each product auto-adds once. Use + / - below to adjust quantity.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 10.dp)
                        ) {
                            items(cartItems, key = { it.product.id }) { item ->
                                val isLatest = lastScannedProduct?.id == item.product.id
                                val qtyInt = item.quantity.toInt().coerceAtLeast(1)
                                val qtyLabel = if (item.quantity % 1.0 == 0.0) {
                                    item.quantity.toInt().toString()
                                } else {
                                    item.quantity.toString()
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isLatest) PrimaryBlue.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = if (isLatest) 1.3.dp else 1.dp,
                                        color = if (isLatest) PrimaryBlue else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    shadowElevation = 1.dp
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = if (isBn) "যোগ হয়েছে" else "Added",
                                                    tint = if (isLatest) SuccessGreen else PrimaryBlue,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = item.customName,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = CurrencyFormatter.bdtLocalized(item.unitPrice, languageCode),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                            // Cross / Delete button (also unlocks re-scanning if deleted)
                                            IconButton(
                                                onClick = {
                                                    scannedProductIds.remove(item.product.id)
                                                    productIdToCodes.remove(item.product.id)?.forEach {
                                                        scannedCodeKeys.remove(it)
                                                    }
                                                    if (lastScannedProduct?.id == item.product.id) {
                                                        lastScannedProduct = null
                                                    }
                                                    onRemoveItem(item.product.id)
                                                },
                                                modifier = Modifier.testTag("qr_item_delete_${item.product.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = if (isBn) "মুছে ফেলুন" else "Remove",
                                                    tint = Color(0xFFDC2626),
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }

                                        // Qty Stepper (- / qty / +) & Line Total Row
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(end = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Surface(
                                                    onClick = {
                                                        val nextQty = (qtyInt - 1).toDouble()
                                                        if (nextQty <= 0.0) {
                                                            scannedProductIds.remove(item.product.id)
                                                            productIdToCodes.remove(item.product.id)?.forEach {
                                                                scannedCodeKeys.remove(it)
                                                            }
                                                            if (lastScannedProduct?.id == item.product.id) {
                                                                lastScannedProduct = null
                                                            }
                                                            onRemoveItem(item.product.id)
                                                        } else {
                                                            onUpdateItemQty(item.product.id, nextQty)
                                                        }
                                                    },
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .size(32.dp)
                                                        .testTag("qr_item_minus_${item.product.id}")
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Remove,
                                                            contentDescription = if (isBn) "কমান" else "Decrease",
                                                            tint = MaterialTheme.colorScheme.onSurface,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = DateUtils.localizeDigits(qtyLabel, languageCode),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(horizontal = 6.dp)
                                                )
                                                Surface(
                                                    onClick = {
                                                        onUpdateItemQty(item.product.id, (qtyInt + 1).toDouble())
                                                    },
                                                    shape = CircleShape,
                                                    color = PrimaryBlue,
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .size(32.dp)
                                                        .testTag("qr_item_plus_${item.product.id}")
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Add,
                                                            contentDescription = if (isBn) "বাড়ান" else "Increase",
                                                            tint = onPrimaryColor,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = CurrencyFormatter.bdtLocalized(item.lineTotal, languageCode),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = PrimaryBlue,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Slimmer Compact Bottom Total Pop-up Bar
                AnimatedVisibility(
                    visible = cartItemCount > 0,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                        color = PrimaryBlue,
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = onPrimaryColor.copy(alpha = 0.22f)
                                ) {
                                    Text(
                                        text = if (isBn) "${DateUtils.localizeDigits(cartItemCount.toString(), languageCode)}টি" else "$cartItemCount",
                                        fontSize = 11.sp,
                                        color = onPrimaryColor,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (isBn) "মোট" else "Total",
                                        fontSize = 10.sp,
                                        color = onPrimaryColor.copy(alpha = 0.86f),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = CurrencyFormatter.bdtLocalized(cartTotalAmount, languageCode),
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = onPrimaryColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Button(
                                onClick = onProceedToCheckout,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = onPrimaryColor,
                                    contentColor = PrimaryBlue
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 40.dp)
                                    .testTag("qr_sale_next_btn")
                            ) {
                                Text(
                                    text = if (isBn) "পরবর্তী" else t.next,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = if (isBn) "পরবর্তী" else t.next,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

