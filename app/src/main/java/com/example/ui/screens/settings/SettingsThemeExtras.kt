package com.example.ui.screens.settings

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.export.ExportShareHelper
import com.example.core.export.FullAppReportPdfGenerator
import com.example.core.util.DateUtils
import com.example.ui.theme.HomeCardShape
import com.example.ui.theme.PrimaryBlue
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun miniHomeCardShape(
    shapeOption: HomeCardShape,
    tl: Boolean = false,
    tr: Boolean = false,
    bl: Boolean = false,
    br: Boolean = false
): Shape = when (shapeOption) {
    HomeCardShape.FLOWER -> RoundedCornerShape(
        topStart = if (br) 0.dp else 6.dp,
        topEnd = if (bl) 0.dp else 6.dp,
        bottomStart = if (tr) 0.dp else 6.dp,
        bottomEnd = if (tl) 0.dp else 6.dp
    )
    HomeCardShape.SHARP -> RoundedCornerShape(0.dp)
    HomeCardShape.ROUNDED -> RoundedCornerShape(4.dp)
    HomeCardShape.SOFT -> RoundedCornerShape(6.dp)
    HomeCardShape.CIRCLE -> CircleShape
}

@Composable
internal fun HomeCardShapeSelectorSection(
    activeShape: HomeCardShape,
    previewColor: Color,
    isBnLang: Boolean,
    onSelectShape: (HomeCardShape) -> Unit
) {
    val context = LocalContext.current
    Spacer(modifier = Modifier.height(16.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = if (isBnLang) "হোম পেজের ৪টি কার্ডের শেপ বাছাই করুন" else "Home Page 4-Card Shape",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = if (isBnLang) "ট্যাপ করলেই হোম পেজের ৪টি কার্ডের আকৃতি সাথে সাথে বদলে যাবে" else "Tap any shape to update the 4 home cards immediately",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        HomeCardShape.entries.forEach { shapeOption ->
            val isSelected = activeShape == shapeOption
            HomeCardShapeOptionChip(
                shapeOption = shapeOption,
                isSelected = isSelected,
                previewColor = previewColor,
                isBnLang = isBnLang,
                modifier = Modifier.weight(1f),
                onClick = {
                    onSelectShape(shapeOption)
                    val msg = if (isBnLang) "${shapeOption.labelBn} শেপ সেট হয়েছে" else "${shapeOption.labelEn} shape selected"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}

@Composable
private fun HomeCardShapeOptionChip(
    shapeOption: HomeCardShape,
    isSelected: Boolean,
    previewColor: Color,
    isBnLang: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) previewColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 1.8.dp else 0.9.dp,
            color = if (isSelected) previewColor else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .heightIn(min = 78.dp)
            .testTag("home_shape_${shapeOption.key}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(miniHomeCardShape(shapeOption, tl = true))
                            .background(previewColor)
                    )
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(miniHomeCardShape(shapeOption, tr = true))
                            .background(previewColor.copy(alpha = 0.78f))
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(miniHomeCardShape(shapeOption, bl = true))
                            .background(previewColor.copy(alpha = 0.78f))
                    )
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(miniHomeCardShape(shapeOption, br = true))
                            .background(previewColor)
                    )
                }
            }
            Text(
                text = if (isBnLang) shapeOption.labelBn.substringBefore(" ") else shapeOption.labelEn,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.5.sp,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (isSelected) previewColor else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun DefaultInvoiceFormatSection(
    selectedFormat: com.example.ui.theme.InvoicePaperFormat,
    isBnLang: Boolean,
    onChangeFormat: (com.example.ui.theme.InvoicePaperFormat) -> Unit
) {
    val activeContentColor = if (PrimaryBlue.luminance() > 0.55f) Color(0xFF1C1917) else Color.White
    Spacer(modifier = Modifier.height(16.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = if (isBnLang) "ডিফল্ট ইনভয়েস সাইজ" else "Default Invoice Format",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = if (isBnLang) "রসিদ (৮০মিমি), A4 বা A5 — যেকোনো সময় ইনভয়েস থেকেও বদলানো যাবে" else "Choose 80mm receipt, A4, or A5 (can still switch inside any invoice)",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        com.example.ui.theme.InvoicePaperFormat.entries.forEach { fmt ->
            val selected = selectedFormat == fmt
            Surface(
                onClick = { onChangeFormat(fmt) },
                shape = RoundedCornerShape(10.dp),
                color = if (selected) PrimaryBlue else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) PrimaryBlue else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("default_invoice_${fmt.key}_btn")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isBnLang) fmt.labelBn else fmt.labelEn,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) activeContentColor else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
internal fun FullAppPdfDownloadSection(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    isBnLang: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cashEntries by vm.cashEntries.collectAsState()
    var isGenerating by remember { mutableStateOf(false) }
    var lastSavedFile by remember { mutableStateOf<File?>(null) }
    var lastSavedPath by remember { mutableStateOf<String?>(null) }
    var lastErrorMsg by remember { mutableStateOf<String?>(null) }

    Spacer(modifier = Modifier.height(16.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = if (isBnLang) "সম্পূর্ণ ব্যবসার পিডিএফ রিপোর্ট" else "Full App PDF Report",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = if (isBnLang) "স্টক, আজকের বিক্রি, ক্রয়, লাভ-লস, খরচ, বাকি ও ক্যাশ — এক ক্লিকে ফোনে PDF ডাউনলোড হবে" else "Download complete stock, sales, purchases, cash, expenses & dues in one PDF",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(8.dp))
    Button(
        onClick = {
            if (!isGenerating) {
                isGenerating = true
                lastErrorMsg = null
                scope.launch {
                    try {
                        val pdfFile = FullAppReportPdfGenerator.generate(
                            context = context,
                            state = state,
                            cashEntries = cashEntries,
                            isBn = isBnLang
                        )
                        val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
                        val savedPath = ExportShareHelper.savePdfToDownloads(
                            context = context,
                            sourcePdf = pdfFile,
                            displayFileName = "HisabNexa_Full_Report_${DateUtils.todayKey()}_$stamp"
                        ).getOrElse { saveErr ->
                            Log.w("FullAppPdf", "Downloads save fallback: ${saveErr.message}", saveErr)
                            pdfFile.name
                        }
                        lastSavedFile = pdfFile
                        lastSavedPath = savedPath
                        val msg = if (isBnLang) "PDF ডাউনলোড হয়েছে: $savedPath" else "Saved PDF: $savedPath"
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Throwable) {
                        Log.e("FullAppPdf", "Failed to generate full app PDF", e)
                        val detail = e.localizedMessage?.take(90).orEmpty()
                        val msg = if (isBnLang) {
                            if (detail.isNotBlank()) "PDF তৈরি ব্যর্থ হয়েছে: $detail" else "PDF তৈরি/সেভ করতে সমস্যা হয়েছে"
                        } else {
                            if (detail.isNotBlank()) "Failed to generate PDF: $detail" else "Failed to generate/save PDF"
                        }
                        lastErrorMsg = msg
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    } finally {
                        isGenerating = false
                    }
                }
            }
        },
        enabled = !isGenerating,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF0F766E),
            contentColor = Color.White
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("download_full_app_pdf_btn")
    ) {
        if (isGenerating) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isBnLang) "পিডিএফ তৈরি হচ্ছে..." else "Generating PDF...",
                fontWeight = FontWeight.ExtraBold
            )
        } else {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(19.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isBnLang) "পুরা অ্যাপের পিডিএফ ডাউনলোড" else "Download Full App PDF",
                fontWeight = FontWeight.ExtraBold
            )
        }
    }

    lastErrorMsg?.let { errText ->
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            color = Color(0xFFFEF2F2),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Color(0xFFFCA5A5)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Color(0xFFB91C1C), modifier = Modifier.size(18.dp))
                Text(
                    text = errText,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF991B1B),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    val readyFile = lastSavedFile
    if (readyFile != null && readyFile.exists()) {
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            color = Color(0xFFF0FDF4),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Color(0xFF86EFAC)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF15803D), modifier = Modifier.size(18.dp))
                    Text(
                        text = if (isBnLang) "PDF প্রস্তুত: ${lastSavedPath ?: readyFile.name}" else "PDF ready: ${lastSavedPath ?: readyFile.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF166534),
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { ExportShareHelper.openPdf(context, readyFile) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF15803D),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("open_full_app_pdf_btn")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBnLang) "পিডিএফ দেখুন" else "Open PDF", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            ExportShareHelper.shareFile(
                                context = context,
                                file = readyFile,
                                mimeType = "application/pdf",
                                title = if (isBnLang) "সম্পূর্ণ ব্যবসার PDF রিপোর্ট" else "Full Business PDF Report"
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFF15803D)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("share_full_app_pdf_btn")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, tint = Color(0xFF15803D), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBnLang) "শেয়ার" else "Share", color = Color(0xFF15803D), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}
