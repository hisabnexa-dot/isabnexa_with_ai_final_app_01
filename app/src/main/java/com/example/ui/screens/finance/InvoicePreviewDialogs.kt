package com.example.ui.screens.finance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.core.export.ExportShareHelper
import com.example.core.model.BusinessDto
import com.example.core.model.CustomerDto
import com.example.core.model.InvoiceDto
import com.example.core.model.InvoiceLineItemDto
import com.example.core.model.ProductDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.L10n
import com.example.core.util.ProductSpecUtils
import com.example.ui.components.PaymentMethodBadge
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.hisabBlueChipColors
import com.example.ui.screens.inventory.parseProductColors
import com.example.ui.screens.inventory.resolveColorSwatch
import com.example.ui.theme.*
import kotlinx.coroutines.launch

internal data class InvoiceLineDisplaySpec(
    val cleanName: String,
    val ramRomLine: String,
    val colorStock: Map<String, Int>,
    val colors: List<String>,
    val imei: String = ""
)

internal fun resolveInvoiceLineDisplaySpec(
    line: InvoiceLineItemDto,
    products: List<ProductDto>,
    isBn: Boolean
): InvoiceLineDisplaySpec {
    val cleanName = ProductSpecUtils.stripSpecSuffix(line.productName)
    val lineSpec = ProductSpecUtils.parseSpec(line.productName)
    val lineColorFromName = ProductSpecUtils.extractColorFromName(line.productName)
    val (lineRamFromName, lineRomFromName) = ProductSpecUtils.extractRamRom(line.productName)
    val imeiFromParens = Regex("IMEI\\s*[:=]\\s*([^•)|,;]+)", RegexOption.IGNORE_CASE)
        .find(line.productName)?.groupValues?.get(1)?.trim().orEmpty()

    val matchedProduct = products.firstOrNull { prod ->
        val pClean = ProductSpecUtils.stripSpecSuffix(prod.name)
        prod.name.equals(line.productName.trim(), ignoreCase = true) ||
            (cleanName.isNotBlank() && pClean.equals(cleanName, ignoreCase = true))
    }
    val prodSpec = matchedProduct?.let { ProductSpecUtils.parseProductSpec(it) }

    val mergedRam = ProductSpecUtils.formatMemoryGb(
        lineSpec.ram.ifBlank { lineRamFromName.ifBlank { prodSpec?.ram.orEmpty() } }
    )
    val mergedRom = ProductSpecUtils.formatMemoryGb(
        lineSpec.rom.ifBlank { lineRomFromName.ifBlank { prodSpec?.rom.orEmpty() } }
    )
    val lineParsedColors = parseProductColors(lineSpec.color.ifBlank { lineColorFromName })
    val resolvedColor = lineSpec.color.ifBlank {
        lineColorFromName.ifBlank { prodSpec?.color.orEmpty() }
    }
    val resolvedImei = lineSpec.imei.ifBlank { imeiFromParens.ifBlank { prodSpec?.imei.orEmpty() } }
    val soldQtyInt = line.quantity.toInt().coerceAtLeast(1)
    val baseColorStock = when {
        lineSpec.colorStock.isNotEmpty() -> lineSpec.colorStock
        lineParsedColors.size == 1 -> linkedMapOf(lineParsedColors.first() to soldQtyInt)
        lineParsedColors.size > 1 -> emptyMap()
        prodSpec != null && prodSpec.colorStock.isNotEmpty() && parseProductColors(prodSpec.color).size == 1 -> prodSpec.colorStock
        else -> emptyMap()
    }
    val effectiveSpec = lineSpec.copy(
        color = resolvedColor,
        ram = mergedRam,
        rom = mergedRom,
        imei = resolvedImei,
        colorStock = baseColorStock
    )
    val effectiveColorStock = if (lineParsedColors.size == 1 && baseColorStock.isNotEmpty()) {
        baseColorStock
    } else {
        ProductSpecUtils.resolveEffectiveColorStock(effectiveSpec, line.quantity)
    }
    val colorList = lineParsedColors.ifEmpty {
        parseProductColors(resolvedColor).ifEmpty { effectiveColorStock.keys.toList() }
    }
    val includeRamRom = mergedRam.isNotBlank() || mergedRom.isNotBlank()
    val ramRomLine = if (includeRamRom) ProductSpecUtils.ramRomDisplayLine(effectiveSpec, isBn) else ""
    return InvoiceLineDisplaySpec(
        cleanName = cleanName.ifBlank { line.productName },
        ramRomLine = ramRomLine,
        colorStock = effectiveColorStock,
        colors = colorList,
        imei = resolvedImei
    )
}

@Composable
fun FullScreenInvoiceDialog(
    invoice: InvoiceDto,
    languageCode: String = "bn",
    fallbackLogoUrl: String? = null,
    products: List<ProductDto> = emptyList(),
    previousDue: Double = 0.0,
    onReturnClick: (() -> Unit)? = null,
    onEditClick: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = L10n.of(languageCode)
    val defaultFormat = ActiveThemeState.defaultInvoiceFormat
    var selectedFormat by remember(defaultFormat) { mutableStateOf(defaultFormat) }
    val thermalPreview = selectedFormat == InvoicePaperFormat.RECEIPT_80MM

    val effectiveLogoUrl = remember(invoice.businessLogoUrl, fallbackLogoUrl) {
        ExportShareHelper.resolveRenderableLogoUrl(
            preferredUrl = fallbackLogoUrl,
            secondaryUrl = invoice.businessLogoUrl
        )
    }

    val itemSummary = invoice.itemsSnapshot.take(8).joinToString("\n") { line ->
        val qTxt = if (line.quantity % 1.0 == 0.0) line.quantity.toInt().toString() else line.quantity.toString()
        "• ${line.productName} ($qTxt ${line.unit}) - ${CurrencyFormatter.bdt(line.lineTotal)}"
    }
    val shareText = buildString {
        append("${t.shopInvoiceTitle} ${invoice.invoiceNumber}\n")
        append("${invoice.businessName}\n")
        if (itemSummary.isNotBlank()) {
            append("$itemSummary\n")
        }
        append("${t.grandTotalLabel}: ${CurrencyFormatter.bdt(invoice.grandTotal)}\n")
        append("${t.paid}: ${CurrencyFormatter.bdt(invoice.paidAmount)} | ${t.due}: ${CurrencyFormatter.bdt(invoice.dueAmount)}")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color(0xFFDCE5F0),
            topBar = {
                Surface(color = DeepNavy, contentColor = Color.White, shadowElevation = 4.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("close_fullscreen_invoice")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = t.close, tint = Color.White, modifier = Modifier.size(21.dp))
                            }
                            Column {
                                Text(
                                    invoice.invoiceNumber,
                                    fontSize = 14.sp,
                                    lineHeight = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    invoice.businessName.ifBlank { "" },
                                    fontSize = 10.sp,
                                    color = CyanAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val logoBmp = ExportShareHelper.loadLogoBitmap(context, effectiveLogoUrl)
                                            val file = ExportShareHelper.generateInvoicePdf(
                                                context = context,
                                                invoice = invoice,
                                                thermalMode = thermalPreview,
                                                shopLogoBitmap = logoBmp,
                                                products = products,
                                                previousDue = previousDue,
                                                isBn = languageCode == "bn",
                                                paperFormat = selectedFormat
                                            )
                                            ExportShareHelper.savePdfToDownloads(context, file, "Invoice_${invoice.invoiceNumber}")
                                                .onSuccess { savedPath ->
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        if (languageCode == "bn") "ডাউনলোড ফোল্ডারে সেভ হয়েছে: $savedPath" else "Saved PDF: $savedPath",
                                                        android.widget.Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                                .onFailure {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        if (languageCode == "bn") "PDF সেভ ব্যর্থ হয়েছে" else "Failed to save PDF",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (languageCode == "bn") "PDF তৈরি ব্যর্থ হয়েছে" else "Failed to generate PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("top_download_invoice_pdf_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.Download,
                                    contentDescription = if (languageCode == "bn") "ডাউনলোড / সেভ" else "Download / Save",
                                    tint = CyanAccent
                                )
                            }
                            if (onEditClick != null) {
                                IconButton(
                                    onClick = onEditClick,
                                    modifier = Modifier.testTag("edit_invoice_btn")
                                ) {
                                    Icon(
                                        Icons.Rounded.Edit,
                                        contentDescription = if (languageCode == "bn") "ইনভয়েস এডিট" else "Edit Invoice",
                                        tint = Color.White
                                    )
                                }
                            }
                            if (onReturnClick != null) {
                                IconButton(onClick = onReturnClick) {
                                    Icon(
                                        Icons.Rounded.AssignmentReturn,
                                        contentDescription = if (languageCode == "bn") "রিটার্ন" else "Return",
                                        tint = WarningAmber
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                Surface(color = Color.White, shadowElevation = 10.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val logoBmp = ExportShareHelper.loadLogoBitmap(context, effectiveLogoUrl)
                                            val file = ExportShareHelper.generateInvoicePdf(
                                                context = context,
                                                invoice = invoice,
                                                thermalMode = thermalPreview,
                                                shopLogoBitmap = logoBmp,
                                                products = products,
                                                previousDue = previousDue,
                                                isBn = languageCode == "bn",
                                                paperFormat = selectedFormat
                                            )
                                            ExportShareHelper.savePdfToDownloads(context, file, "Invoice_${invoice.invoiceNumber}")
                                                .onSuccess { savedPath ->
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        if (languageCode == "bn") "ডাউনলোড ফোল্ডারে সেভ হয়েছে: $savedPath" else "Saved PDF: $savedPath",
                                                        android.widget.Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                                .onFailure {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        if (languageCode == "bn") "PDF সেভ ব্যর্থ হয়েছে" else "Failed to save PDF",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (languageCode == "bn") "PDF তৈরি ব্যর্থ হয়েছে" else "Failed to generate PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("download_invoice_pdf_btn")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (languageCode == "bn") "ডাউনলোড / সেভ" else "Download / Save",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val logoBmp = ExportShareHelper.loadLogoBitmap(context, effectiveLogoUrl)
                                            val file = ExportShareHelper.generateInvoicePdf(
                                                context = context,
                                                invoice = invoice,
                                                thermalMode = thermalPreview,
                                                shopLogoBitmap = logoBmp,
                                                products = products,
                                                previousDue = previousDue,
                                                isBn = languageCode == "bn",
                                                paperFormat = selectedFormat
                                            )
                                            ExportShareHelper.shareToWhatsApp(context, shareText, file)
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (languageCode == "bn") "PDF শেয়ার ব্যর্থ হয়েছে" else "Failed to share PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A), contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("whatsapp_invoice_btn")
                            ) {
                                Icon(Icons.Rounded.Chat, contentDescription = t.whatsapp, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(t.whatsapp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val logoBmp = ExportShareHelper.loadLogoBitmap(context, effectiveLogoUrl)
                                            val file = ExportShareHelper.generateInvoicePdf(
                                                context = context,
                                                invoice = invoice,
                                                thermalMode = thermalPreview,
                                                shopLogoBitmap = logoBmp,
                                                products = products,
                                                previousDue = previousDue,
                                                isBn = languageCode == "bn",
                                                paperFormat = selectedFormat
                                            )
                                            ExportShareHelper.shareFile(
                                                context,
                                                file,
                                                "application/pdf",
                                                "${t.shopInvoiceTitle} ${invoice.invoiceNumber}"
                                            )
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (languageCode == "bn") "PDF শেয়ার ব্যর্থ হয়েছে" else "Failed to share PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("share_invoice_pdf_btn")
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = t.share, modifier = Modifier.size(18.dp), tint = PrimaryBlue)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (languageCode == "bn") "PDF শেয়ার" else "Share PDF",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryBlue
                                )
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val logoBmp = ExportShareHelper.loadLogoBitmap(context, effectiveLogoUrl)
                                            val file = ExportShareHelper.generateInvoicePdf(
                                                context = context,
                                                invoice = invoice,
                                                thermalMode = thermalPreview,
                                                shopLogoBitmap = logoBmp,
                                                products = products,
                                                previousDue = previousDue,
                                                isBn = languageCode == "bn",
                                                paperFormat = selectedFormat
                                            )
                                            ExportShareHelper.printPdf(context, file, invoice.invoiceNumber)
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (languageCode == "bn") "প্রিন্ট ব্যর্থ হয়েছে" else "Failed to print PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("print_invoice_pdf_btn")
                            ) {
                                Icon(Icons.Rounded.Print, contentDescription = t.print, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(t.print, maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        ) { padding ->
            val isBn = languageCode == "bn"
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 3-Pill Format Switcher (রসিদ (৮০মিমি) | A4 ইনভয়েস | A5 ইনভয়েস)
                InvoiceFormatSwitcherBar(
                    selectedFormat = selectedFormat,
                    isBn = isBn,
                    onSelect = { selectedFormat = it }
                )
                Spacer(modifier = Modifier.height(10.dp))

                // Crisp Receipt Sheet: 80mm Thermal Receipt OR A4 OR A5 Invoice
                if (selectedFormat == InvoicePaperFormat.RECEIPT_80MM) {
                    ThermalReceiptPreviewCard(
                        invoice = invoice,
                        products = products,
                        previousDue = previousDue,
                        isBn = isBn,
                        fallbackShopName = t.brandShort,
                        walkInLabel = t.walkInCustomer
                    )
                } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = if (selectedFormat == InvoicePaperFormat.A5) 420.dp else 580.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .offset(x = 3.dp, y = 4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF9EB0C7).copy(alpha = 0.42f))
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White,
                        border = BorderStroke(0.9.dp, Color(0xFFCBD5E1)),
                        shadowElevation = 6.dp
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Compact Shop Header
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.White)
                                            .border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (effectiveLogoUrl != null) {
                                            AsyncImage(
                                                model = effectiveLogoUrl,
                                                contentDescription = invoice.businessName,
                                                placeholder = painterResource(id = R.drawable.img_hisabnexa_logo),
                                                error = painterResource(id = R.drawable.img_hisabnexa_logo),
                                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            Image(
                                                painter = painterResource(id = R.drawable.img_hisabnexa_logo),
                                                contentDescription = invoice.businessName,
                                                modifier = Modifier.fillMaxSize().padding(3.dp),
                                                contentScale = ContentScale.Fit
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(
                                            invoice.businessName.ifBlank { t.brandShort },
                                            fontSize = 14.sp,
                                            lineHeight = 17.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = DeepNavy,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val shopContact = listOfNotNull(
                                            invoice.businessPhone.takeIf { it.isNotBlank() },
                                            invoice.businessAddress.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        if (shopContact.isNotBlank()) {
                                            Text(
                                                shopContact,
                                                fontSize = 9.5.sp,
                                                lineHeight = 12.sp,
                                                color = SecondaryTextSlate,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(thickness = 1.4.dp, color = PrimaryBlue)

                                // Compact 2-Column Customer & Memo Info Grid
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color(0xFFF8FAFC))
                                        .border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(7.dp))
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1.12f).padding(horizontal = 9.dp, vertical = 7.dp),
                                        verticalArrangement = Arrangement.spacedBy(1.5.dp)
                                    ) {
                                        Text(
                                            t.customers,
                                            fontSize = 8.5.sp,
                                            color = SecondaryTextSlate,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            invoice.customerName,
                                            fontSize = 11.5.sp,
                                            lineHeight = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = DeepNavy,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            invoice.customerPhone.ifBlank { t.walkInCustomer },
                                            fontSize = 9.5.sp,
                                            color = PrimaryBlue,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    VerticalDivider(thickness = 0.8.dp, color = Color(0xFFCBD5E1))
                                    Column(
                                        modifier = Modifier.weight(0.88f).padding(horizontal = 9.dp, vertical = 7.dp),
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            invoice.invoiceNumber,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PrimaryBlue,
                                            maxLines = 1
                                        )
                                        Text(
                                            DateUtils.shortDateTime(invoice.issuedAt),
                                            fontSize = 9.sp,
                                            color = SecondaryTextSlate,
                                            maxLines = 1
                                        )
                                        PaymentMethodBadge(
                                            method = invoice.paymentMethod,
                                            isBn = isBn
                                        )
                                    }
                                }

                                // Crisp Compact Ledger Table (নং | পণ্যের নাম | পরিমাণ | দর | মোট)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(7.dp))
                                        .border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(7.dp))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min)
                                            .background(Color(0xFFFEF2F2)),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        KhataCellText(t.slNoLabel, weight = 0.38f, bold = true, color = PrimaryBlue, align = TextAlign.Center, isHeader = true)
                                        VerticalDivider(thickness = 0.7.dp, color = Color(0xFFCBD5E1))
                                        KhataCellText(if (isBn) "পণ্যের নাম" else "Item", weight = 1.75f, bold = true, color = PrimaryBlue, isHeader = true)
                                        VerticalDivider(thickness = 0.7.dp, color = Color(0xFFCBD5E1))
                                        KhataCellText(t.qtyColLabel, weight = 0.68f, bold = true, color = PrimaryBlue, align = TextAlign.Center, isHeader = true)
                                        VerticalDivider(thickness = 0.7.dp, color = Color(0xFFCBD5E1))
                                        KhataCellText(t.unitPriceColLabel, weight = 0.82f, bold = true, color = PrimaryBlue, align = TextAlign.End, isHeader = true)
                                        VerticalDivider(thickness = 0.7.dp, color = Color(0xFFCBD5E1))
                                        KhataCellText(if (isBn) "মোট" else "Total", weight = 0.92f, bold = true, color = PrimaryBlue, align = TextAlign.End, isHeader = true)
                                    }
                                    HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFCBD5E1))

                                    invoice.itemsSnapshot.forEachIndexed { idx, line ->
                                        val qtyTxt = if (line.quantity % 1.0 == 0.0) "${line.quantity.toInt()}" else "${line.quantity}"
                                        val serialLabel = if (isBn) {
                                            (idx + 1).toString()
                                                .replace('0', '০').replace('1', '১').replace('2', '২').replace('3', '৩').replace('4', '৪')
                                                .replace('5', '৫').replace('6', '৬').replace('7', '৭').replace('8', '৮').replace('9', '৯')
                                        } else {
                                            "${idx + 1}"
                                        }
                                        val lineDisplay = remember(line.productName, line.quantity, products, isBn) {
                                            resolveInvoiceLineDisplaySpec(line, products, isBn)
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(IntrinsicSize.Min)
                                                .background(if (idx % 2 == 1) Color(0xFFF8FAFC) else Color.White),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            KhataCellText(serialLabel, weight = 0.38f, bold = true, color = PrimaryBlue, align = TextAlign.Center)
                                            VerticalDivider(thickness = 0.7.dp, color = Color(0xFFE2E8F0))
                                            Column(
                                                modifier = Modifier
                                                    .weight(1.75f)
                                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = lineDisplay.cleanName,
                                                    fontSize = 10.5.sp,
                                                    lineHeight = 13.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = DeepNavy,
                                                    maxLines = 3,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (lineDisplay.ramRomLine.isNotBlank()) {
                                                    Text(
                                                        text = lineDisplay.ramRomLine,
                                                        fontSize = 8.8.sp,
                                                        lineHeight = 11.sp,
                                                        color = PrimaryBlue,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                if (lineDisplay.colorStock.isNotEmpty() || lineDisplay.colors.isNotEmpty()) {
                                                    HorizontalDivider(
                                                        thickness = 0.6.dp,
                                                        color = Color(0xFFE2E8F0),
                                                        modifier = Modifier.padding(vertical = 1.5.dp)
                                                    )
                                                    if (lineDisplay.colorStock.isNotEmpty()) {
                                                        lineDisplay.colorStock.forEach { (cName, cQty) ->
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(6.5.dp)
                                                                        .clip(CircleShape)
                                                                        .background(resolveColorSwatch(cName))
                                                                        .border(0.5.dp, Color(0xFF94A3B8), CircleShape)
                                                                )
                                                                Text(
                                                                    text = if (isBn) "$cName — $cQty পিস" else "$cName — $cQty pcs",
                                                                    fontSize = 8.8.sp,
                                                                    lineHeight = 11.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = DeepNavy
                                                                )
                                                            }
                                                        }
                                                    } else {
                                                        Text(
                                                            text = (if (isBn) "কালার: " else "Color: ") + lineDisplay.colors.joinToString(", "),
                                                            fontSize = 8.8.sp,
                                                            lineHeight = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = SecondaryTextSlate
                                                        )
                                                    }
                                                }
                                                if (lineDisplay.imei.isNotBlank()) {
                                                    Text(
                                                        text = "IMEI: ${lineDisplay.imei}",
                                                        fontSize = 8.8.sp,
                                                        lineHeight = 11.sp,
                                                        color = DeepNavy,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                                if (line.discount > 0.0) {
                                                    Text(
                                                        text = (if (isBn) "ছাড়: -" else "Disc: -") + CurrencyFormatter.bdt(line.discount),
                                                        fontSize = 8.5.sp,
                                                        color = ErrorRed,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                            }
                                            VerticalDivider(thickness = 0.7.dp, color = Color(0xFFE2E8F0))
                                            KhataCellText("$qtyTxt ${line.unit}", weight = 0.68f, color = DeepNavy, align = TextAlign.Center)
                                            VerticalDivider(thickness = 0.7.dp, color = Color(0xFFE2E8F0))
                                            KhataCellText(CurrencyFormatter.bdt(line.unitPrice), weight = 0.82f, color = SecondaryTextSlate, align = TextAlign.End)
                                            VerticalDivider(thickness = 0.7.dp, color = Color(0xFFE2E8F0))
                                            KhataCellText(CurrencyFormatter.bdt(line.lineTotal), weight = 0.92f, bold = true, color = DeepNavy, align = TextAlign.End)
                                        }
                                        if (idx < invoice.itemsSnapshot.lastIndex) {
                                            HorizontalDivider(thickness = 0.7.dp, color = Color(0xFFE2E8F0))
                                        }
                                    }
                                }

                                // Compact Totals Summary Card
                                val totalQtySum = invoice.itemsSnapshot.sumOf { it.quantity }
                                val totalQtyStr = if (totalQtySum % 1.0 == 0.0) totalQtySum.toInt().toString() else totalQtySum.toString()
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color(0xFFF8FAFC))
                                        .border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(7.dp))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    CompactInvoiceRow(
                                        label = if (isBn) "মোট আইটেম ও পরিমাণ" else "Items & Total Qty",
                                        value = if (isBn) "${invoice.itemsSnapshot.size}টি পণ্য • $totalQtyStr পিস" else "${invoice.itemsSnapshot.size} items • $totalQtyStr pcs",
                                        valueColor = SecondaryTextSlate
                                    )
                                    CompactInvoiceRow(t.subtotalLabel, CurrencyFormatter.bdt(invoice.subtotal), DeepNavy)
                                    if (invoice.discountTotal > 0) {
                                        CompactInvoiceRow(t.discountLabel, "-${CurrencyFormatter.bdt(invoice.discountTotal)}", ErrorRed)
                                    }
                                    if (invoice.vatAmount > 0) {
                                        CompactInvoiceRow(t.vatLabel, CurrencyFormatter.bdt(invoice.vatAmount), DeepNavy)
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(6.dp),
                                        color = PrimaryBlue.copy(alpha = 0.08f)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 5.5.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                t.grandTotalLabel,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = DeepNavy
                                            )
                                            Text(
                                                CurrencyFormatter.bdt(invoice.grandTotal),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = PrimaryBlue
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(5.dp),
                                            color = SuccessGreen.copy(alpha = 0.10f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(t.paid, fontSize = 9.5.sp, color = SuccessGreen, fontWeight = FontWeight.Bold)
                                                Text(CurrencyFormatter.bdt(invoice.paidAmount), fontSize = 10.sp, color = SuccessGreen, fontWeight = FontWeight.ExtraBold)
                                            }
                                        }
                                        val dueColor = if (invoice.dueAmount > 0) ErrorRed else SuccessGreen
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(5.dp),
                                            color = dueColor.copy(alpha = 0.10f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(t.due, fontSize = 9.5.sp, color = dueColor, fontWeight = FontWeight.Bold)
                                                Text(CurrencyFormatter.bdt(invoice.dueAmount), fontSize = 10.sp, color = dueColor, fontWeight = FontWeight.ExtraBold)
                                            }
                                        }
                                    }
                                }

                                // Compact Signature Row
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.width(102.dp)
                                    ) {
                                        HorizontalDivider(color = Color(0xFF94A3B8), thickness = 0.8.dp)
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(t.customerSigLabel, fontSize = 9.sp, color = SecondaryTextSlate)
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.width(102.dp)
                                    ) {
                                        HorizontalDivider(color = Color(0xFF94A3B8), thickness = 0.8.dp)
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(t.sellerSigLabel, fontSize = 9.sp, color = SecondaryTextSlate)
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
internal fun InvoiceFormatSwitcherBar(
    selectedFormat: InvoicePaperFormat,
    isBn: Boolean,
    onSelect: (InvoicePaperFormat) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeBg = PrimaryBlue
    val activeText = if (PrimaryBlue.luminance() > 0.55f) Color(0xFF1C1917) else Color.White
    Row(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        InvoicePaperFormat.entries.forEach { fmt ->
            val selected = selectedFormat == fmt
            Surface(
                onClick = { onSelect(fmt) },
                shape = RoundedCornerShape(10.dp),
                color = if (selected) activeBg else Color.White,
                border = if (selected) null else BorderStroke(1.dp, Color(0xFFCBD5E1)),
                shadowElevation = if (selected) 2.dp else 0.dp,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("invoice_format_pill_${fmt.key}")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isBn) fmt.labelBn else fmt.labelEn,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) activeText else Color(0xFF1E293B),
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
private fun ThermalDashedDivider(
    color: Color = Color(0xFF1F2937),
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
    ) {
        drawLine(
            color = color,
            start = Offset(0f, 0f),
            end = Offset(size.width, 0f),
            strokeWidth = 1.6f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
        )
    }
}

private fun formatThermalAmount(amount: Double, isBn: Boolean): String {
    val clean = if (kotlin.math.abs(amount - kotlin.math.round(amount)) < 0.005) {
        kotlin.math.round(amount).toLong().toString()
    } else {
        String.format(java.util.Locale.US, "%.2f", amount)
    }
    return DateUtils.localizeDigits(clean, if (isBn) "bn" else "en")
}

private fun formatThermalQty(qty: Double, isBn: Boolean): String {
    val clean = if (kotlin.math.abs(qty - kotlin.math.round(qty)) < 0.005) {
        kotlin.math.round(qty).toLong().toString()
    } else {
        String.format(java.util.Locale.US, "%.2f", qty).trimEnd('0').trimEnd('.')
    }
    return DateUtils.localizeDigits(clean, if (isBn) "bn" else "en")
}

private fun formatThermalDateTime(iso: String?, isBn: Boolean): String {
    val parsed = DateUtils.parseIsoDate(iso)
    val raw = if (parsed != null) {
        java.text.SimpleDateFormat("dd/MM/yyyy hh:mm a", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getDefault()
        }.format(parsed)
    } else {
        DateUtils.shortDate(iso)
    }
    return DateUtils.localizeDigits(raw, if (isBn) "bn" else "en")
}

@Composable
private fun ThermalReceiptPreviewCard(
    invoice: InvoiceDto,
    products: List<ProductDto>,
    previousDue: Double,
    isBn: Boolean,
    fallbackShopName: String,
    walkInLabel: String
) {
    val ink = Color(0xFF111827)
    val mutedInk = Color(0xFF374151)
    val totalDueAll = (previousDue + invoice.dueAmount).coerceAtLeast(0.0)
    val paymentLabel = when (invoice.paymentMethod.lowercase()) {
        "bkash" -> if (isBn) "বিকাশ" else "bKash"
        "nagad" -> if (isBn) "নগদ" else "Nagad"
        "rocket" -> if (isBn) "রকেট" else "Rocket"
        "bank" -> if (isBn) "ব্যাংক" else "Bank"
        "card" -> if (isBn) "কার্ড" else "Card"
        "due" -> if (isBn) "বাকি" else "Due"
        else -> if (isBn) "ক্যাশ" else "Cash"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 320.dp)
            .testTag("thermal_receipt_preview")
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(4.dp),
            color = Color.White,
            border = BorderStroke(0.8.dp, Color(0xFFD1D5DB)),
            shadowElevation = 5.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Centered bold shop name
                Text(
                    text = invoice.businessName.ifBlank { fallbackShopName },
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (invoice.businessAddress.isNotBlank()) {
                    Text(
                        text = invoice.businessAddress,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        color = mutedInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))
                ThermalDashedDivider()
                Spacer(modifier = Modifier.height(2.dp))

                // Invoice # & Date/Time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = invoice.invoiceNumber,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = ink,
                        maxLines = 1
                    )
                    Text(
                        text = formatThermalDateTime(invoice.issuedAt, isBn),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = ink,
                        maxLines = 1
                    )
                }

                // Customer & Seller lines
                val custPhoneTxt = invoice.customerPhone.ifBlank { "" }.let { p ->
                    if (p.isNotBlank()) " (${DateUtils.localizeDigits(p, if (isBn) "bn" else "en")})" else ""
                }
                Text(
                    text = "${if (isBn) "কাস্টমার" else "Customer"}: ${invoice.customerName.ifBlank { walkInLabel }}$custPhoneTxt",
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    color = ink
                )
                if (invoice.businessPhone.isNotBlank()) {
                    Text(
                        text = "${if (isBn) "বিক্রেতা" else "Seller"}: ${invoice.businessPhone}",
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        color = ink
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))
                ThermalDashedDivider()
                Spacer(modifier = Modifier.height(2.dp))

                // Items list
                invoice.itemsSnapshot.forEachIndexed { idx, line ->
                    val lineDisplay = remember(line.productName, line.quantity, products, isBn) {
                        resolveInvoiceLineDisplaySpec(line, products, isBn)
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = lineDisplay.cleanName,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = ink
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${formatThermalQty(line.quantity, isBn)} × ${formatThermalAmount(line.unitPrice, isBn)}",
                                fontSize = 11.5.sp,
                                color = ink
                            )
                            Text(
                                text = formatThermalAmount(line.lineTotal, isBn),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ink
                            )
                        }
                        if (lineDisplay.imei.isNotBlank()) {
                            Text(
                                text = "IMEI: ${lineDisplay.imei}",
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                color = mutedInk
                            )
                        }
                        if (lineDisplay.ramRomLine.isNotBlank()) {
                            Text(
                                text = lineDisplay.ramRomLine,
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                color = mutedInk
                            )
                        }
                        if (lineDisplay.colors.isNotEmpty()) {
                            Text(
                                text = "${if (isBn) "কালার" else "Color"}: ${lineDisplay.colors.joinToString(", ")}",
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                color = mutedInk
                            )
                        }
                        if (line.discount > 0.0) {
                            Text(
                                text = "${if (isBn) "ছাড়" else "Discount"}: -${formatThermalAmount(line.discount, isBn)}",
                                fontSize = 10.sp,
                                color = mutedInk
                            )
                        }
                    }
                    if (idx < invoice.itemsSnapshot.lastIndex) {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                ThermalDashedDivider()
                Spacer(modifier = Modifier.height(2.dp))

                // Subtotal / Discount / VAT
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(if (isBn) "মোট" else "Subtotal", fontSize = 12.sp, color = ink)
                    Text(formatThermalAmount(invoice.subtotal, isBn), fontSize = 12.sp, color = ink)
                }
                if (invoice.discountTotal > 0.0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(if (isBn) "ছাড়" else "Discount", fontSize = 11.5.sp, color = mutedInk)
                        Text("-${formatThermalAmount(invoice.discountTotal, isBn)}", fontSize = 11.5.sp, color = mutedInk)
                    }
                }
                if (invoice.vatAmount > 0.0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(if (isBn) "ভ্যাট" else "VAT", fontSize = 11.5.sp, color = mutedInk)
                        Text(formatThermalAmount(invoice.vatAmount, isBn), fontSize = 11.5.sp, color = mutedInk)
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = ink, modifier = Modifier.padding(vertical = 2.dp))

                // Grand Total
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (isBn) "সর্বমোট" else "Grand Total",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ink
                    )
                    Text(
                        "৳ ${formatThermalAmount(invoice.grandTotal, isBn)}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ink
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = ink, modifier = Modifier.padding(vertical = 2.dp))

                // Payment & Due breakdown
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(paymentLabel, fontSize = 12.sp, color = ink)
                    Text(formatThermalAmount(invoice.paidAmount, isBn), fontSize = 12.sp, color = ink)
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(if (isBn) "আগের বাকি" else "Previous Due", fontSize = 11.5.sp, color = ink)
                    Text(formatThermalAmount(previousDue, isBn), fontSize = 11.5.sp, color = ink)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(if (isBn) "এই বিক্রির বাকি" else "This Sale Due", fontSize = 11.5.sp, color = ink)
                    Text(formatThermalAmount(invoice.dueAmount, isBn), fontSize = 11.5.sp, color = ink)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (isBn) "সর্বমোট বাকি (আগের + এখনকার)" else "Total Due (Prev + Now)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ink,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        formatThermalAmount(totalDueAll, isBn),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ink
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))
                ThermalDashedDivider()
                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (isBn) "ধন্যবাদ, আবার আসবেন!" else "Thank you, visit again!",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Powered by HisabNexa",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = mutedInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun CompactInvoiceRow(
    label: String,
    value: String,
    valueColor: Color = DeepNavy
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 10.sp, color = SecondaryTextSlate, fontWeight = FontWeight.Medium)
        Text(value, fontSize = 10.sp, color = valueColor, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun RowScope.KhataCellText(
    text: String,
    weight: Float,
    color: Color,
    bold: Boolean = false,
    align: TextAlign = TextAlign.Start,
    isHeader: Boolean = false
) {
    Text(
        text = text,
        fontSize = if (isHeader) 9.sp else 9.5.sp,
        lineHeight = 12.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
        color = color,
        textAlign = align,
        maxLines = if (isHeader) 1 else 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .weight(weight)
            .padding(horizontal = 4.dp, vertical = if (isHeader) 5.dp else 5.5.dp)
    )
}

@Composable
fun FullScreenCustomerAllInvoicesDialog(
    business: BusinessDto?,
    customer: CustomerDto,
    customerInvoices: List<InvoiceDto>,
    languageCode: String = "bn",
    onOpenSingleInvoice: (InvoiceDto) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = L10n.of(languageCode)
    val effectiveBizLogoUrl = remember(business?.logoUrl) {
        ExportShareHelper.resolveRenderableLogoUrl(business?.logoUrl)
    }

    // Aggregate all purchased products across all customer invoices
    val aggregatedProducts = remember(customerInvoices) {
        data class ProdAgg(val name: String, val unit: String, var qty: Double = 0.0, var total: Double = 0.0)
        val map = linkedMapOf<String, ProdAgg>()
        customerInvoices.forEach { inv ->
            inv.itemsSnapshot.forEach { line ->
                val key = "${line.productName.trim().lowercase()}|${line.unit}"
                val entry = map.getOrPut(key) { ProdAgg(line.productName, line.unit) }
                entry.qty += line.quantity
                entry.total += line.lineTotal
            }
        }
        map.values.map { Triple(it.name, "${if (it.qty % 1.0 == 0.0) it.qty.toInt() else it.qty} ${it.unit}", it.total) }
    }

    val totalBilled = remember(customerInvoices) { customerInvoices.sumOf { it.grandTotal } }
    val totalPaid = remember(customerInvoices) { customerInvoices.sumOf { it.paidAmount } }
    val shareMsg = "${customer.name} — ${t.invoices} (${customerInvoices.size})\n${t.grandTotalLabel}: ${CurrencyFormatter.bdt(totalBilled)} | ${t.due}: ${CurrencyFormatter.bdt(customer.currentDue)}"

    suspend fun buildCombinedPdf(): java.io.File {
        val logoBmp = ExportShareHelper.loadLogoBitmap(context, effectiveBizLogoUrl)
        return ExportShareHelper.generateCustomerAllInvoicesPdf(
            context = context,
            businessName = business?.name.orEmpty().ifBlank { t.brandShort },
            businessPhone = business?.phone.orEmpty(),
            businessAddress = business?.address.orEmpty(),
            customer = customer,
            invoices = customerInvoices,
            shopLogoBitmap = logoBmp
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color(0xFFEAF0F7),
            topBar = {
                Surface(color = DeepNavy, contentColor = Color.White, shadowElevation = 4.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_customer_all_invoices_pdf")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = t.close, tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${customer.name} — ${t.invoices} (${customerInvoices.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (languageCode == "bn") "সকল ইনভয়েস ও পণ্যের ফুল-স্ক্রিন PDF" else "All Customer Invoices & Products PDF",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanAccent
                            )
                        }
                    }
                }
            },
            bottomBar = {
                Surface(color = Color.White, shadowElevation = 10.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        val pdf = buildCombinedPdf()
                                        ExportShareHelper.shareToWhatsApp(context, shareMsg, pdf)
                                    }.onFailure {
                                        android.widget.Toast.makeText(
                                            context,
                                            if (languageCode == "bn") "PDF শেয়ার ব্যর্থ হয়েছে" else "Failed to share PDF",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Chat, contentDescription = t.whatsapp, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(t.whatsapp, maxLines = 1, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        val pdf = buildCombinedPdf()
                                        ExportShareHelper.shareFile(context, pdf, "application/pdf", "${customer.name} Invoices PDF")
                                    }.onFailure {
                                        android.widget.Toast.makeText(
                                            context,
                                            if (languageCode == "bn") "PDF শেয়ার ব্যর্থ হয়েছে" else "Failed to share PDF",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("share_customer_all_pdf_btn")
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = t.share, modifier = Modifier.size(18.dp), tint = PrimaryBlue)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                if (languageCode == "bn") "PDF শেয়ার" else "Share PDF",
                                maxLines = 1,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue
                            )
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        val pdf = buildCombinedPdf()
                                        ExportShareHelper.printPdf(context, pdf, "Invoices_${customer.name}")
                                    }.onFailure {
                                        android.widget.Toast.makeText(
                                            context,
                                            if (languageCode == "bn") "প্রিন্ট ব্যর্থ হয়েছে" else "Failed to print PDF",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("print_customer_all_pdf_btn")
                        ) {
                            Icon(Icons.Rounded.Print, contentDescription = t.print, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(t.print, maxLines = 1, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White,
                    shadowElevation = 6.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Top Business Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(PrimaryBlue)
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                if (effectiveBizLogoUrl != null) {
                                    AsyncImage(
                                        model = effectiveBizLogoUrl,
                                        contentDescription = business?.name ?: t.brandShort,
                                        placeholder = painterResource(id = R.drawable.img_hisabnexa_logo),
                                        error = painterResource(id = R.drawable.img_hisabnexa_logo),
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_hisabnexa_logo),
                                        contentDescription = business?.name ?: t.brandShort,
                                        modifier = Modifier.fillMaxSize().padding(4.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    business?.name?.ifBlank { t.brandShort } ?: t.brandShort,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                                Text(
                                    if (languageCode == "bn") "কাস্টমারের সব ইনভয়েস ও ক্রয়কৃত পণ্যের তালিকা" else "Customer Complete Invoices & Products Report",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CyanAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Customer Summary Box
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFF8FAFC))
                                    .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(10.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(customer.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = DeepNavy)
                                if (customer.phone.isNotBlank()) {
                                    Text("${t.mobileNumberLabel}: ${customer.phone}", style = MaterialTheme.typography.bodySmall, color = PrimaryBlue)
                                }
                                if (customer.address.isNotBlank()) {
                                    Text(customer.address, style = MaterialTheme.typography.bodySmall, color = SecondaryTextSlate)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${t.invoices}: ${customerInvoices.size}", fontWeight = FontWeight.Bold, color = DeepNavy)
                                    Text("${t.grandTotalLabel}: ${CurrencyFormatter.bdt(totalBilled)}", fontWeight = FontWeight.Bold, color = PrimaryBlue)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${t.paid}: ${CurrencyFormatter.bdt(totalPaid)}", fontWeight = FontWeight.Bold, color = SuccessGreen)
                                    Text("${t.due}: ${CurrencyFormatter.bdt(customer.currentDue)}", fontWeight = FontWeight.Bold, color = if (customer.currentDue > 0) ErrorRed else SuccessGreen)
                                }
                            }

                            // Purchased Products Summary
                            Text(
                                if (languageCode == "bn") "মোট কেনা পণ্যসমূহ (${aggregatedProducts.size})" else "All Purchased Products (${aggregatedProducts.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue
                            )
                            if (aggregatedProducts.isEmpty()) {
                                Text(
                                    if (languageCode == "bn") "এখনো কোনো পণ্যের ইনভয়েস নেই।" else "No product invoices recorded yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SecondaryTextSlate
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(10.dp))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFFFEF2F2))
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Text(if (languageCode == "bn") "পণ্য" else "Product", fontWeight = FontWeight.Bold, color = PrimaryBlue, modifier = Modifier.weight(1.5f))
                                        Text(if (languageCode == "bn") "সংখ্যা" else "Qty", fontWeight = FontWeight.Bold, color = PrimaryBlue, textAlign = TextAlign.Center, modifier = Modifier.weight(0.8f))
                                        Text(if (languageCode == "bn") "মোট" else "Total", fontWeight = FontWeight.Bold, color = PrimaryBlue, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                                    }
                                    aggregatedProducts.forEachIndexed { idx, (prodName, qtyStr, totalVal) ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("${idx + 1}. $prodName", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = DeepNavy, modifier = Modifier.weight(1.5f))
                                            Text(qtyStr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = PrimaryBlue, textAlign = TextAlign.Center, modifier = Modifier.weight(0.8f))
                                            Text(CurrencyFormatter.bdt(totalVal), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = DeepNavy, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                                        }
                                        HorizontalDivider(color = Color(0xFFF1F5F9))
                                    }
                                }
                            }

                            // Every Invoice Detailed Breakdown
                            Text(
                                if (languageCode == "bn") "সবগুলো ইনভয়েস (${customerInvoices.size})" else "All Invoices (${customerInvoices.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue
                            )
                            customerInvoices.forEach { inv ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(10.dp))
                                        .clickable { onOpenSingleInvoice(inv) }
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column {
                                            Text(inv.invoiceNumber, fontWeight = FontWeight.ExtraBold, color = PrimaryBlue)
                                            Text("${DateUtils.shortDate(inv.issuedAt)} • ${inv.paymentMethod.uppercase()}", style = MaterialTheme.typography.labelSmall, color = SecondaryTextSlate)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(CurrencyFormatter.bdt(inv.grandTotal), fontWeight = FontWeight.Bold, color = DeepNavy)
                                            Text(
                                                "${t.paid}: ${CurrencyFormatter.bdt(inv.paidAmount)} | ${t.due}: ${CurrencyFormatter.bdt(inv.dueAmount)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (inv.dueAmount > 0) ErrorRed else SuccessGreen,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = Color(0xFFE2E8F0))
                                    inv.itemsSnapshot.forEach { item ->
                                        val qTxt = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else item.quantity.toString()
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("• ${item.productName} ($qTxt ${item.unit} x ${CurrencyFormatter.bdt(item.unitPrice)})", style = MaterialTheme.typography.bodySmall, color = DeepNavy, modifier = Modifier.weight(1f))
                                            Text(CurrencyFormatter.bdt(item.lineTotal), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = DeepNavy)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfTotalRow(label: String, value: String, valueColor: Color, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, color = DeepNavy)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = valueColor)
    }
}
