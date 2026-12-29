package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.example.core.export.ExportShareHelper
import com.example.core.model.BusinessDto
import com.example.core.model.ExpenseDto
import com.example.core.model.InvoiceDto
import com.example.core.model.StockEntryVoucherDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.L10n
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiActionTopNotificationBanner(
    invoice: InvoiceDto?,
    stockVoucher: StockEntryVoucherDto?,
    business: BusinessDto?,
    showPurchaseCost: Boolean,
    languageCode: String,
    sourceTag: String = "app",
    expense: ExpenseDto? = null,
    onOpenFullInvoice: (InvoiceDto) -> Unit,
    onOpenFullStockVoucher: (StockEntryVoucherDto) -> Unit,
    onOpenFullExpense: (ExpenseDto) -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)

    val visible = invoice != null || stockVoucher != null || expense != null

    LaunchedEffect(invoice?.id, stockVoucher?.id, expense?.id) {
        if (visible) {
            delay(6_500L)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { -it - 40 }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it - 40 }) + fadeOut(),
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .pointerInput(invoice?.id, stockVoucher?.id, expense?.id) {
                var totalDrag = 0f
                detectVerticalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        totalDrag += dragAmount
                        if (totalDrag < -40f) {
                            onDismiss()
                        }
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            if (invoice != null) {
                val isWebSale = sourceTag.equals("web", ignoreCase = true)
                val deeperTheme = androidx.compose.ui.graphics.lerp(PrimaryBlue, Color(0xFF0F172A), 0.24f)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    shadowElevation = 18.dp,
                    border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.42f)),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .testTag("ai_top_invoice_popup")
                        .clickable {
                            onDismiss()
                            onOpenFullInvoice(invoice)
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .background(Brush.horizontalGradient(listOf(PrimaryBlue, deeperTheme)))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.20f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isWebSale) Icons.Rounded.Language else Icons.Rounded.ReceiptLong,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isWebSale) SuccessGreen else Color(0xFF0F172A).copy(alpha = 0.65f)
                                        ) {
                                            Text(
                                                text = if (isWebSale) {
                                                    if (isBn) "ওয়েব সেল" else "WEB SALE"
                                                } else {
                                                    if (isBn) "অ্যাপ সেল" else "APP SALE"
                                                },
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = invoice.invoiceNumber,
                                            color = Color.White.copy(alpha = 0.92f),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${invoice.customerName.ifBlank { if (isBn) "সাধারণ ক্রেতা" else "Walk-in" }} • ${CurrencyFormatter.bdt(invoice.grandTotal)}",
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val paySummary = buildString {
                                        append(if (isBn) "জমা: " else "Paid: ").append(CurrencyFormatter.bdt(invoice.paidAmount))
                                        if (invoice.dueAmount > 0.0) {
                                            append(" | ").append(if (isBn) "বাকি: " else "Due: ").append(CurrencyFormatter.bdt(invoice.dueAmount))
                                        }
                                    }
                                    Text(
                                        text = paySummary,
                                        color = Color.White.copy(alpha = 0.88f),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = onDismiss
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = t.close,
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (invoice.itemsSnapshot.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                invoice.itemsSnapshot.take(4).forEachIndexed { idx, line ->
                                    val sl = if (isBn) {
                                        (idx + 1).toString()
                                            .replace('0', '০').replace('1', '১').replace('2', '২').replace('3', '৩').replace('4', '৪')
                                            .replace('5', '৫').replace('6', '৬').replace('7', '৭').replace('8', '৮').replace('9', '৯')
                                    } else "${idx + 1}"
                                    val q = if (line.quantity % 1.0 == 0.0) line.quantity.toInt().toString() else line.quantity.toString()
                                    val cleanTitle = com.example.core.util.ProductSpecUtils.stripSpecSuffix(line.productName)
                                    val spec = com.example.core.util.ProductSpecUtils.parseSpec(line.productName)
                                    val colorTag = when {
                                        spec.colorStock.isNotEmpty() -> spec.colorStock.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                                        spec.color.isNotBlank() -> spec.color
                                        else -> ""
                                    }
                                    val detailLabel = buildString {
                                        append("$sl. $cleanTitle")
                                        if (colorTag.isNotBlank()) append(" • $colorTag")
                                        append(" ($q ${line.unit})")
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = detailLabel,
                                            color = Color.White.copy(alpha = 0.96f),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                                        )
                                        Text(
                                            text = CurrencyFormatter.bdt(line.lineTotal),
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                                if (invoice.itemsSnapshot.size > 4) {
                                    Text(
                                        text = if (isBn) "+ আরও ${invoice.itemsSnapshot.size - 4}টি পণ্য" else "+ ${invoice.itemsSnapshot.size - 4} more items",
                                        color = Color.White.copy(alpha = 0.82f),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }

                        // Quick Action Pills + Tap Hint to View Full Screen
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = {
                                    onDismiss()
                                    onOpenFullInvoice(invoice)
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                modifier = Modifier.weight(1.25f).heightIn(min = 42.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.OpenInFull, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = if (isBn) "ইনভয়েস দেখুন" else "View Invoice",
                                        color = PrimaryBlue,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val logoUrl = ExportShareHelper.resolveRenderableLogoUrl(
                                                preferredUrl = business?.logoUrl,
                                                secondaryUrl = invoice.businessLogoUrl
                                            )
                                            val logoBmp = ExportShareHelper.loadLogoBitmap(context, logoUrl)
                                            val file = withContext(Dispatchers.IO) {
                                                ExportShareHelper.generateInvoicePdf(context, invoice, false, logoBmp)
                                            }
                                            ExportShareHelper.savePdfToDownloads(context, file, "Invoice_${invoice.invoiceNumber}")
                                                .onSuccess { savedPath ->
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        if (isBn) "ডাউনলোড ফোল্ডারে সেভ হয়েছে: $savedPath" else "Saved PDF: $savedPath",
                                                        android.widget.Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                                .onFailure {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        if (isBn) "PDF সেভ ব্যর্থ হয়েছে" else "Failed to save PDF",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (isBn) "PDF তৈরি ব্যর্থ হয়েছে" else "Failed to generate PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                modifier = Modifier.weight(0.9f).heightIn(min = 38.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) "সেভ" else "Save",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val logoUrl = ExportShareHelper.resolveRenderableLogoUrl(
                                                preferredUrl = business?.logoUrl,
                                                secondaryUrl = invoice.businessLogoUrl
                                            )
                                            val logoBmp = ExportShareHelper.loadLogoBitmap(context, logoUrl)
                                            val file = withContext(Dispatchers.IO) {
                                                ExportShareHelper.generateInvoicePdf(context, invoice, false, logoBmp)
                                            }
                                            val shareText = "${t.shopInvoiceTitle} ${invoice.invoiceNumber}\n${invoice.businessName}\n${t.grandTotalLabel}: ${CurrencyFormatter.bdt(invoice.grandTotal)}\n${t.paid}: ${CurrencyFormatter.bdt(invoice.paidAmount)} | ${t.due}: ${CurrencyFormatter.bdt(invoice.dueAmount)}"
                                            ExportShareHelper.shareToWhatsApp(context, shareText, file)
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (isBn) "PDF শেয়ার ব্যর্থ হয়েছে" else "Failed to share PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF16A34A),
                                modifier = Modifier.weight(1.05f).heightIn(min = 38.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Chat, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = t.whatsapp,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (stockVoucher != null) {
                val qtyStr = if (stockVoucher.quantity % 1.0 == 0.0) {
                    stockVoucher.quantity.toInt().toString()
                } else {
                    stockVoucher.quantity.toString()
                }
                val displayTotal = if (showPurchaseCost && stockVoucher.totalCostValue > 0.0) {
                    stockVoucher.totalCostValue
                } else {
                    stockVoucher.totalSellingValue
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    shadowElevation = 18.dp,
                    border = BorderStroke(1.5.dp, Color(0xFF6EE7B7)),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .testTag("ai_top_stock_popup")
                        .clickable {
                            onDismiss()
                            onOpenFullStockVoucher(stockVoucher)
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .background(Brush.horizontalGradient(listOf(Color(0xFF064E3B), Color(0xFF047857))))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Inventory2,
                                        contentDescription = null,
                                        tint = Color(0xFFA7F3D0),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val isWebStock = sourceTag.equals("web", ignoreCase = true)
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isWebStock) Color(0xFF059669) else Color(0xFF10B981)
                                        ) {
                                            Text(
                                                text = if (isWebStock) {
                                                    if (isBn) "ওয়েব স্টক" else "WEB STOCK"
                                                } else {
                                                    if (isBn) "স্টক রিসিভ সাকসেস" else "STOCK RECEIVED"
                                                },
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = stockVoucher.voucherNumber,
                                            color = Color(0xFFA7F3D0),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${stockVoucher.productName} • +$qtyStr ${stockVoucher.unit}",
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${CurrencyFormatter.bdt(displayTotal)} • ${DateUtils.shortDateTime(stockVoucher.createdAt)}",
                                        color = Color.White.copy(alpha = 0.88f),
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = onDismiss
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = t.close,
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = {
                                    onDismiss()
                                    onOpenFullStockVoucher(stockVoucher)
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                modifier = Modifier.weight(1.25f).heightIn(min = 38.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.OpenInFull, contentDescription = null, tint = Color(0xFF064E3B), modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = if (isBn) "স্টক ইনভয়েস দেখুন" else "Stock Invoice",
                                        color = Color(0xFF064E3B),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val logoBmp = ExportShareHelper.loadLogoBitmap(context, business?.logoUrl)
                                            val file = withContext(Dispatchers.IO) {
                                                ExportShareHelper.generateStockVoucherPdf(
                                                    context = context,
                                                    businessName = business?.name ?: t.brandShort,
                                                    businessPhone = business?.phone.orEmpty(),
                                                    businessAddress = business?.address.orEmpty(),
                                                    voucher = stockVoucher,
                                                    showPurchaseCost = showPurchaseCost,
                                                    shopLogoBitmap = logoBmp
                                                )
                                            }
                                            ExportShareHelper.savePdfToDownloads(context, file, "Stock_${stockVoucher.voucherNumber}")
                                                .onSuccess { savedPath ->
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        if (isBn) "ডাউনলোড ফোল্ডারে সেভ হয়েছে: $savedPath" else "Saved PDF: $savedPath",
                                                        android.widget.Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                                .onFailure {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        if (isBn) "PDF সেভ ব্যর্থ হয়েছে" else "Failed to save PDF",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (isBn) "PDF তৈরি ব্যর্থ হয়েছে" else "Failed to generate PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                modifier = Modifier.weight(0.9f).heightIn(min = 38.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) "সেভ" else "Save",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val logoBmp = ExportShareHelper.loadLogoBitmap(context, business?.logoUrl)
                                            val file = withContext(Dispatchers.IO) {
                                                ExportShareHelper.generateStockVoucherPdf(
                                                    context = context,
                                                    businessName = business?.name ?: t.brandShort,
                                                    businessPhone = business?.phone.orEmpty(),
                                                    businessAddress = business?.address.orEmpty(),
                                                    voucher = stockVoucher,
                                                    showPurchaseCost = showPurchaseCost,
                                                    shopLogoBitmap = logoBmp
                                                )
                                            }
                                            val msg = "${if (isBn) "স্টক এন্ট্রি ভাউচার" else "Stock Entry Voucher"} ${stockVoucher.voucherNumber}\n${stockVoucher.productName} • +$qtyStr ${stockVoucher.unit}\n${CurrencyFormatter.bdt(displayTotal)}"
                                            ExportShareHelper.shareToWhatsApp(context, msg, file)
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (isBn) "PDF শেয়ার ব্যর্থ হয়েছে" else "Failed to share PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF16A34A),
                                modifier = Modifier.weight(1.05f).heightIn(min = 38.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Chat, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = t.whatsapp,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (expense != null) {
                val isWebExp = sourceTag.equals("web", ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    shadowElevation = 18.dp,
                    border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.42f)),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .testTag("ai_top_expense_popup")
                        .clickable {
                            onDismiss()
                            onOpenFullExpense(expense)
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .background(Brush.horizontalGradient(listOf(Color(0xFF991B1B), ErrorRed)))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoneyOff,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF0F172A).copy(alpha = 0.55f)
                                ) {
                                    Text(
                                        text = if (isWebExp) {
                                            if (isBn) "ওয়েব খরচ" else "WEB EXPENSE"
                                        } else {
                                            if (isBn) "নতুন খরচ" else "NEW EXPENSE"
                                        },
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = CurrencyFormatter.bdtLocalized(expense.amount, languageCode),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Text(
                                text = listOf(expense.category, expense.description)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • ")
                                    .ifBlank { if (isBn) "খরচ যুক্ত হয়েছে" else "Expense recorded" },
                                color = Color.White.copy(alpha = 0.94f),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = DateUtils.shortDateTime(expense.createdAt ?: expense.expenseDate),
                                color = Color.White.copy(alpha = 0.82f),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = t.close,
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
