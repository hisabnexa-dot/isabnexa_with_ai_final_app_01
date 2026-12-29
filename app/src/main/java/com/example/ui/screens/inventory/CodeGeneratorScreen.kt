package com.example.ui.screens.inventory

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.export.ExportShareHelper
import com.example.core.util.BarcodeQrGenerator
import com.example.core.util.DateUtils
import com.example.ui.components.HisabNexaCard
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CodeGeneratorScreen(
    state: HisabNexaUiState,
    languageCode: String = "bn",
    initialMode: String = "barcode"
) {
    val isBn = languageCode == "bn"
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isQrMode by remember(initialMode) { mutableStateOf(initialMode.equals("qr", ignoreCase = true)) }
    var countInput by remember { mutableStateOf("200") }
    var labelTitle by remember(state.activeBusiness?.name) {
        mutableStateOf(state.activeBusiness?.name.orEmpty().take(28))
    }
    var prefixInput by remember(isQrMode) { mutableStateOf(if (isQrMode) "QR" else "HN") }
    var priceInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var generatedCodes by remember(isQrMode) { mutableStateOf<List<String>>(emptyList()) }
    var isGenerating by remember { mutableStateOf(false) }
    var isExportingPdf by remember { mutableStateOf(false) }

    val quickCounts = listOf(50, 100, 200, 300, 400, 500)
    val modeLabel = if (isQrMode) {
        if (isBn) "কিউআর কোড" else "QR Code"
    } else {
        if (isBn) "বারকোড" else "Barcode"
    }

    val priceDisplay = remember(priceInput) {
        val clean = priceInput.trim()
        when {
            clean.isEmpty() -> ""
            clean.startsWith("৳") -> clean
            else -> "৳$clean"
        }
    }

    fun generateNow() {
        val parsed = countInput.trim().toIntOrNull()
        if (parsed == null || parsed < 1 || parsed > 1000) {
            errorMsg = if (isBn) "১ থেকে ১০০০ এর মধ্যে সংখ্যা লিখুন (যেমন ২০০, ৩০০, ৪০০, ৫০০)।"
            else "Enter a number between 1 and 1000 (e.g. 200, 300, 400, 500)."
            return
        }
        errorMsg = null
        isGenerating = true
        scope.launch {
            val codes = withContext(Dispatchers.Default) {
                BarcodeQrGenerator.generateUniqueBatchCodes(
                    prefix = prefixInput,
                    count = parsed,
                    startNumber = 1,
                    isQr = isQrMode
                )
            }
            generatedCodes = codes
            isGenerating = false
            Toast.makeText(
                context,
                if (isBn) "${DateUtils.localizeDigits(codes.size.toString(), languageCode)} টি নতুন $modeLabel তৈরি হয়েছে"
                else "Generated ${codes.size} new ${modeLabel}s",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun exportAndRun(forPrint: Boolean) {
        if (generatedCodes.isEmpty() || isExportingPdf) return
        isExportingPdf = true
        scope.launch {
            val pdfFile = withContext(Dispatchers.IO) {
                BarcodeQrGenerator.createBatchCodesPdf(
                    context = context,
                    codes = generatedCodes,
                    isQr = isQrMode,
                    labelTitle = labelTitle,
                    priceText = priceDisplay
                )
            }
            isExportingPdf = false
            if (pdfFile == null) {
                Toast.makeText(
                    context,
                    if (isBn) "PDF তৈরি করা যায়নি, আবার চেষ্টা করুন।" else "Could not create PDF. Please try again.",
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            if (forPrint) {
                ExportShareHelper.printPdf(
                    context = context,
                    file = pdfFile,
                    jobName = if (isQrMode) "HisabNexa QR Codes (${generatedCodes.size})" else "HisabNexa Barcodes (${generatedCodes.size})"
                )
            } else {
                ExportShareHelper.shareFile(
                    context = context,
                    file = pdfFile,
                    mimeType = "application/pdf",
                    title = if (isBn) "${generatedCodes.size} টি $modeLabel শেয়ার করুন" else "Share ${generatedCodes.size} ${modeLabel}s"
                )
            }
        }
    }

    val chunkCols = if (isQrMode) 3 else 2
    val previewRows = remember(generatedCodes, chunkCols) {
        generatedCodes.chunked(chunkCols)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Mode Switch
        item {
            HisabNexaCard(modifier = Modifier.fillMaxWidth(), borderColor = PrimaryBlue) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            color = PrimaryBlue.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isQrMode) Icons.Rounded.QrCode2 else Icons.Rounded.QrCodeScanner,
                                    contentDescription = modeLabel,
                                    tint = PrimaryBlue,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isQrMode) {
                                    if (isBn) "কিউআর কোড তৈরি করুন" else "QR Code Generator"
                                } else {
                                    if (isBn) "বারকোড তৈরি করুন" else "Barcode Generator"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = PrimaryBlue
                            )
                            Text(
                                text = if (isBn) "একসাথে ২০০, ৩০০, ৪০০, ৫০০ পিস তৈরি, প্রিন্ট ও শেয়ার করুন"
                                else "Generate, print & share 200–500+ sticker codes at once",
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryTextSlate
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val barcodeSelected = !isQrMode
                        val qrSelected = isQrMode
                        Surface(
                            onClick = { isQrMode = false },
                            shape = RoundedCornerShape(10.dp),
                            color = if (barcodeSelected) PrimaryBlue else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, PrimaryBlue),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("code_mode_barcode_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ViewWeek,
                                    contentDescription = null,
                                    tint = if (barcodeSelected) Color.White else PrimaryBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "বারকোড" else "Barcode",
                                    fontWeight = FontWeight.Bold,
                                    color = if (barcodeSelected) Color.White else PrimaryBlue,
                                    maxLines = 1
                                )
                            }
                        }
                        Surface(
                            onClick = { isQrMode = true },
                            shape = RoundedCornerShape(10.dp),
                            color = if (qrSelected) PrimaryBlue else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, PrimaryBlue),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("code_mode_qr_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.QrCode2,
                                    contentDescription = null,
                                    tint = if (qrSelected) Color.White else PrimaryBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "কিউআর কোড" else "QR Code",
                                    fontWeight = FontWeight.Bold,
                                    color = if (qrSelected) Color.White else PrimaryBlue,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Batch Inputs Card
        item {
            HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = countInput,
                        onValueChange = { raw ->
                            countInput = raw.filter { it.isDigit() }.take(4)
                            errorMsg = null
                        },
                        label = { Text(if (isBn) "কত পিস $modeLabel তৈরি করবেন? (১–১০০০)" else "How many ${modeLabel}s? (1–1000)") },
                        placeholder = { Text(if (isBn) "যেমন: 200, 300, 400, 500" else "e.g. 200, 300, 400, 500") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        leadingIcon = { Icon(Icons.Rounded.Numbers, contentDescription = null, tint = PrimaryBlue) },
                        modifier = Modifier.fillMaxWidth().testTag("code_batch_count_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickCounts.forEach { n ->
                            val selected = countInput == n.toString()
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    countInput = n.toString()
                                    errorMsg = null
                                },
                                label = {
                                    Text(
                                        text = if (isBn) "${DateUtils.localizeDigits(n.toString(), languageCode)} পিস" else "$n pcs",
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = PrimaryBlue,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.testTag("code_quick_count_$n")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = prefixInput,
                            onValueChange = { prefixInput = it.filter { ch -> ch.isLetterOrDigit() }.take(6).uppercase() },
                            label = { Text(if (isBn) "কোড প্রিফিক্স" else "Code Prefix") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("code_prefix_input")
                        )
                        OutlinedTextField(
                            value = priceInput,
                            onValueChange = { priceInput = it.take(12) },
                            label = { Text(if (isBn) "দাম (ঐচ্ছিক ৳)" else "Price (Optional)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("code_price_input")
                        )
                    }

                    OutlinedTextField(
                        value = labelTitle,
                        onValueChange = { labelTitle = it.take(28) },
                        label = { Text(if (isBn) "দোকান বা পণ্যের নাম (ঐচ্ছিক)" else "Shop / Label Name (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("code_label_title_input")
                    )

                    if (errorMsg != null) {
                        Text(
                            text = errorMsg.orEmpty(),
                            color = ErrorRed,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = { generateNow() },
                        enabled = !isGenerating,
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("generate_codes_submit_btn")
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = if (isQrMode) Icons.Rounded.QrCode2 else Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isQrMode) {
                                    if (isBn) "নতুন কিউআর কোড তৈরি করুন" else "Generate New QR Codes"
                                } else {
                                    if (isBn) "নতুন বারকোড তৈরি করুন" else "Generate New Barcodes"
                                },
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }

        // Actions Card (Print All & Share PDF) once codes are generated
        if (generatedCodes.isNotEmpty()) {
            val pagesCount = if (isQrMode) (generatedCodes.size + 23) / 24 else (generatedCodes.size + 29) / 30
            item {
                HisabNexaCard(modifier = Modifier.fillMaxWidth(), borderColor = PrimaryBlue) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn)
                                        "মোট ${DateUtils.localizeDigits(generatedCodes.size.toString(), languageCode)} টি $modeLabel প্রস্তুত"
                                    else
                                        "${generatedCodes.size} ${modeLabel}s Ready",
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PrimaryBlue,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = if (isBn)
                                        "A4 শিট: ${DateUtils.localizeDigits(pagesCount.toString(), languageCode)} পৃষ্ঠা (এক লিস্টে সব প্রিন্ট/শেয়ার)"
                                    else
                                        "A4 Sheet: $pagesCount page(s) ready to print or share",
                                    fontSize = 11.5.sp,
                                    color = SecondaryTextSlate
                                )
                            }
                            if (isExportingPdf) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = PrimaryBlue,
                                    strokeWidth = 2.5.dp
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { exportAndRun(forPrint = true) },
                                enabled = !isExportingPdf,
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("print_all_codes_btn")
                            ) {
                                Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isBn) "প্রিন্ট করুন" else "Print All", fontWeight = FontWeight.ExtraBold)
                            }
                            OutlinedButton(
                                onClick = { exportAndRun(forPrint = false) },
                                enabled = !isExportingPdf,
                                border = BorderStroke(1.2.dp, PrimaryBlue),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("share_all_codes_btn")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isBn) "শেয়ার করুন" else "Share PDF", fontWeight = FontWeight.ExtraBold, color = PrimaryBlue)
                            }
                        }
                    }
                }
            }

            items(previewRows, key = { it.first() }) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { code ->
                        GeneratedCodeStickerCard(
                            code = code,
                            isQr = isQrMode,
                            labelTitle = labelTitle,
                            priceText = priceDisplay,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(chunkCols - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun GeneratedCodeStickerCard(
    code: String,
    isQr: Boolean,
    labelTitle: String,
    priceText: String,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(code, isQr) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(code, isQr) {
        bitmap = withContext(Dispatchers.Default) {
            if (isQr) {
                BarcodeQrGenerator.generatePrintQrBitmap(code, 180)
            } else {
                BarcodeQrGenerator.generatePrintBarcodeBitmap(code, 300, 88)
            }
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFCBD5E1))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (labelTitle.isNotBlank()) {
                Text(
                    text = labelTitle,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = code,
                    contentScale = ContentScale.Fit,
                    modifier = if (isQr) {
                        Modifier.size(72.dp)
                    } else {
                        Modifier.fillMaxWidth().height(42.dp)
                    }
                )
            } else {
                Box(
                    modifier = if (isQr) Modifier.size(72.dp) else Modifier.fillMaxWidth().height(42.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                }
            }
            Text(
                text = code,
                fontSize = if (isQr) 8.5.sp else 9.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            if (priceText.isNotBlank()) {
                Text(
                    text = priceText,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.Black,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
