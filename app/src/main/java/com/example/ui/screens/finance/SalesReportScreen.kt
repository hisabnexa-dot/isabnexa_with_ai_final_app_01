package com.example.ui.screens.finance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.example.core.model.InvoiceDto
import com.example.core.model.InvoiceLineItemDto
import com.example.core.model.SaleItemDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.InvoiceSyncUtils
import com.example.core.util.L10n
import com.example.core.util.ProductSpecUtils
import com.example.ui.components.*
import com.example.ui.screens.inventory.resolveColorSwatch
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SoldItemSummaryRow(
    val displayName: String,
    val colorText: String,
    val ramRomText: String,
    val unit: String,
    val totalQty: Double,
    val totalAmount: Double,
    val billCount: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesReportScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn",
    onBack: () -> Unit,
    onGoToPos: () -> Unit
) {
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)
    val todayKey = DateUtils.todayKey()
    val yesterdayKey = DateUtils.shiftDate(todayKey, -1)

    var reportDateKey by remember(state.selectedDateKey) { mutableStateOf(state.selectedDateKey) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showAllInvoicesPdfDialog by remember { mutableStateOf(false) }
    var selectedSingleInvoice by remember { mutableStateOf<InvoiceDto?>(null) }
    var editingInvoice by remember { mutableStateOf<InvoiceDto?>(null) }

    // Gather all sales & invoices on reportDateKey (synthesize fallback invoice for any sale missing one)
    val dateSales = remember(state.sales, reportDateKey) {
        state.sales.filter { DateUtils.isSameLocalDate(it.createdAt, reportDateKey) }
    }

    var saleItemsBySaleId by remember(reportDateKey) { mutableStateOf<Map<String, List<SaleItemDto>>>(emptyMap()) }
    val dateInvoiceRows = remember(state.invoices, reportDateKey) {
        state.invoices.filter { DateUtils.isSameLocalDate(it.issuedAt, reportDateKey) }
    }
    val dateSaleIdsNeedingItems = remember(dateInvoiceRows, dateSales) {
        val invBySaleId = dateInvoiceRows.filter { it.saleId.isNotBlank() }.associateBy { it.saleId }
        val invByNo = dateInvoiceRows.filter { it.invoiceNumber.isNotBlank() }.associateBy { it.invoiceNumber.trim().lowercase() }
        val missingFromSales = dateSales
            .filter { s ->
                val matchedInv = invBySaleId[s.id] ?: invByNo[s.invoiceNumber.trim().lowercase()]
                InvoiceSyncUtils.needsProductNameFetch(matchedInv, s)
            }
            .map { it.id }
        val emptyOrGenericInvIds = dateInvoiceRows
            .filter { InvoiceSyncUtils.needsProductNameFetch(it) }
            .map { it.saleId }
        (missingFromSales + emptyOrGenericInvIds).distinct()
    }
    LaunchedEffect(dateSaleIdsNeedingItems) {
        val toFetch = dateSaleIdsNeedingItems.filter { it !in saleItemsBySaleId }
        if (toFetch.isNotEmpty()) {
            val fetched = runCatching { vm.fetchSaleItemsForSales(toFetch) }.getOrDefault(emptyList())
            if (fetched.isNotEmpty()) {
                saleItemsBySaleId = saleItemsBySaleId + fetched.groupBy { it.saleId }
            }
        }
    }

    val dateInvoices = remember(
        dateInvoiceRows,
        dateSales,
        state.activeBusiness,
        state.products,
        state.stockMovements,
        state.purchases,
        saleItemsBySaleId,
        isBn,
        t.brandShort
    ) {
        InvoiceSyncUtils.buildUnifiedSalesInvoices(
            invoices = dateInvoiceRows,
            sales = dateSales,
            business = state.activeBusiness,
            isBn = isBn,
            fallbackBrandName = t.brandShort,
            saleItemsBySaleId = saleItemsBySaleId,
            products = state.products,
            stockMovements = state.stockMovements,
            purchases = state.purchases
        )
    }

    val totalSalesAmount = remember(dateSales, dateInvoices) {
        if (dateSales.isNotEmpty()) dateSales.sumOf { it.grandTotal }
        else dateInvoices.sumOf { it.grandTotal }
    }
    val totalPaidAmount = remember(dateSales, dateInvoices) {
        if (dateSales.isNotEmpty()) dateSales.sumOf { it.paidAmount }
        else dateInvoices.sumOf { it.paidAmount }
    }
    val totalDueAmount = remember(dateSales, dateInvoices) {
        if (dateSales.isNotEmpty()) dateSales.sumOf { it.dueAmount }
        else dateInvoices.sumOf { it.dueAmount }
    }
    val totalProfitAmount = remember(dateSales) {
        dateSales.sumOf { com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it) }
    }

    val aggregatedItems = remember(dateInvoices, state.products, isBn) {
        data class Acc(
            val displayName: String,
            var colorText: String,
            var ramRomText: String,
            val unit: String,
            var qty: Double = 0.0,
            var total: Double = 0.0,
            val bills: MutableSet<String> = mutableSetOf()
        )
        val prodByFullName = state.products.associateBy { it.name.trim().lowercase() }
        val prodByCleanName = state.products.associateBy { ProductSpecUtils.stripSpecSuffix(it.name).trim().lowercase() }
        val map = linkedMapOf<String, Acc>()
        dateInvoices.forEach { inv ->
            inv.itemsSnapshot.forEach { line ->
                val cleanName = ProductSpecUtils.stripSpecSuffix(line.productName).ifBlank { line.productName }
                val lineSpec = ProductSpecUtils.parseSpec(line.productName)
                val matchedProd = prodByFullName[line.productName.trim().lowercase()]
                    ?: prodByCleanName[cleanName.trim().lowercase()]
                val prodSpec = matchedProd?.let { ProductSpecUtils.parseProductSpec(it) }
                val resolvedColor = lineSpec.color.ifBlank {
                    lineSpec.colorStock.keys.joinToString(", ")
                }.ifBlank {
                    val pColors = prodSpec?.color.orEmpty()
                    if (pColors.isNotBlank() && !pColors.contains(",")) pColors else ""
                }
                val resolvedRam = ProductSpecUtils.formatMemoryGb(lineSpec.ram.ifBlank { prodSpec?.ram.orEmpty() })
                val resolvedRom = ProductSpecUtils.formatMemoryGb(lineSpec.rom.ifBlank { prodSpec?.rom.orEmpty() })
                val ramRomTxt = listOfNotNull(
                    resolvedRam.takeIf { it.isNotBlank() },
                    resolvedRom.takeIf { it.isNotBlank() }
                ).joinToString("/")
                val key = "${cleanName.trim().lowercase()}|${resolvedColor.trim().lowercase()}|${ramRomTxt.lowercase()}|${line.unit.trim().lowercase()}"
                val acc = map.getOrPut(key) {
                    Acc(
                        displayName = cleanName,
                        colorText = resolvedColor,
                        ramRomText = ramRomTxt,
                        unit = line.unit
                    )
                }
                if (acc.colorText.isBlank() && resolvedColor.isNotBlank()) acc.colorText = resolvedColor
                if (acc.ramRomText.isBlank() && ramRomTxt.isNotBlank()) acc.ramRomText = ramRomTxt
                acc.qty += line.quantity
                acc.total += line.lineTotal
                acc.bills.add(inv.invoiceNumber)
            }
        }
        map.values.map {
            SoldItemSummaryRow(
                displayName = it.displayName,
                colorText = it.colorText,
                ramRomText = it.ramRomText,
                unit = it.unit,
                totalQty = it.qty,
                totalAmount = it.total,
                billCount = it.bills.size
            )
        }.sortedByDescending { it.totalAmount }
    }

    val totalUnitsSold = remember(aggregatedItems) { aggregatedItems.sumOf { it.totalQty } }

    val dateHeaderTitle = when (reportDateKey) {
        todayKey -> if (isBn) "আজকের মোট বিক্রি" else "Today's Total Sales"
        yesterdayKey -> if (isBn) "গতকালের মোট বিক্রি" else "Yesterday's Total Sales"
        else -> if (isBn) "${DateUtils.displayDate(reportDateKey, languageCode)} এর বিক্রি" else "Sales • ${DateUtils.displayDate(reportDateKey, languageCode)}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Seamless Top Bar integrated directly into Status Bar (zero border / zero divider line)
        Surface(
            color = PrimaryBlue,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("sales_report_back_btn")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = t.back,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Text(
                            text = if (isBn) "বিক্রি রিপোর্ট" else "Sales Report",
                            fontSize = 14.5.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isBn) "এই মাসের বিক্রি রিপোর্ট • ${DateUtils.displayDate(reportDateKey, languageCode)}"
                            else "This Month • ${DateUtils.displayDate(reportDateKey, languageCode)}",
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            color = Color.White.copy(alpha = 0.86f),
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.testTag("sales_report_calendar_btn")
                    ) {
                        Icon(
                            Icons.Rounded.CalendarMonth,
                            contentDescription = t.date,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    // Compact PDF Button
                    Surface(
                        onClick = { if (dateInvoices.isNotEmpty()) showAllInvoicesPdfDialog = true },
                        shape = RoundedCornerShape(8.dp),
                        color = if (dateInvoices.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.45f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .padding(end = 6.dp)
                            .testTag("sales_report_pdf_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PictureAsPdf,
                                contentDescription = "PDF",
                                tint = PrimaryBlue,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isBn) "PDF ইনভয়েস" else "PDF",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Compact Total Sales Summary Card
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(DeepNavy, PrimaryBlue, RoyalBlue)))
                        .padding(horizontal = 13.dp, vertical = 11.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dateHeaderTitle,
                                fontSize = 11.5.sp,
                                color = CyanAccent,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = if (isBn) "${dateInvoices.size}টি ইনভয়েস" else "${dateInvoices.size} Invoices",
                                    color = Color.White,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text(
                            text = CurrencyFormatter.bdt(totalSalesAmount),
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold
                        )

                        HorizontalDivider(color = Color.White.copy(alpha = 0.2f), thickness = 0.7.dp)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    if (isBn) "নগদ / আদায়" else "Paid",
                                    fontSize = 9.5.sp,
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    CurrencyFormatter.bdt(totalPaidAmount),
                                    fontSize = 12.sp,
                                    color = Color(0xFF86EFAC),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (isBn) "বাকি" else "Due",
                                    fontSize = 9.5.sp,
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    CurrencyFormatter.bdt(totalDueAmount),
                                    fontSize = 12.sp,
                                    color = if (totalDueAmount > 0) Color(0xFFFCA5A5) else Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    if (isBn) "মোট বিক্রি" else "Items Sold",
                                    fontSize = 9.5.sp,
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "${if (totalUnitsSold % 1.0 == 0.0) totalUnitsSold.toInt() else totalUnitsSold} ${if (isBn) "পিস" else "pcs"}",
                                    fontSize = 12.sp,
                                    color = CyanAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (state.capabilities.canViewProfit && dateSales.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        if (isBn) "সম্ভাব্য লাভ" else "Estimated Profit",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        CurrencyFormatter.bdt(totalProfitAmount),
                                        color = Color(0xFF86EFAC),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Compact Itemized "What Was Sold" Breakdown Table (Name + Color + RAM/ROM + Qty)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "কী কী বিক্রি হয়েছে (${aggregatedItems.size}টি পণ্য)" else "Items Sold (${aggregatedItems.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = DeepNavy
                    )
                    TextButton(
                        onClick = onGoToPos,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.heightIn(min = 36.dp)
                    ) {
                        Text(
                            text = if (isBn) "+ নতুন বিক্রি" else "+ New Sale",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryBlue
                        )
                    }
                }
            }

            if (aggregatedItems.isEmpty()) {
                item {
                    EmptyStateView(
                        title = if (isBn) "এই তারিখে কোনো বিক্রি নেই" else "No Sales on This Date",
                        subtitle = if (isBn)
                            "উপরের ক্যালেন্ডার আইকন থেকে অন্য তারিখ বেছে নিন।"
                        else
                            "Tap the calendar icon above to pick another date.",
                        actionLabel = if (isBn) "বিক্রি করুন" else "Go to POS",
                        onAction = onGoToPos
                    )
                }
            } else {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        border = BorderStroke(0.9.dp, BorderLight),
                        shadowElevation = 0.dp
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Compact Table Header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(PrimaryBlue.copy(alpha = 0.08f))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "#",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepNavy,
                                    modifier = Modifier.width(20.dp)
                                )
                                Text(
                                    text = if (isBn) "পণ্য, কালার ও র‍্যাম/রম" else "Item, Color & Specs",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepNavy,
                                    modifier = Modifier.weight(1.75f)
                                )
                                Text(
                                    text = if (isBn) "পিস" else "Qty",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepNavy,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(0.65f)
                                )
                                Text(
                                    text = if (isBn) "মোট" else "Total",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepNavy,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(0.9f)
                                )
                            }

                            aggregatedItems.forEachIndexed { idx, row ->
                                val qtyTxt = if (row.totalQty % 1.0 == 0.0) row.totalQty.toInt().toString() else row.totalQty.toString()
                                val rowBg = if (idx % 2 == 1) Color(0xFFF8FAFC) else Color.Transparent
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(rowBg)
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = "${idx + 1}.",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SecondaryTextSlate,
                                        modifier = Modifier.width(20.dp)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1.75f).padding(end = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = row.displayName,
                                            fontSize = 11.sp,
                                            lineHeight = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = DeepNavy,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (row.colorText.isNotBlank() || row.ramRomText.isNotBlank()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                if (row.colorText.isNotBlank()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(7.dp)
                                                            .clip(CircleShape)
                                                            .background(resolveColorSwatch(row.colorText))
                                                            .border(0.5.dp, Color(0xFF94A3B8), CircleShape)
                                                    )
                                                    Text(
                                                        text = row.colorText,
                                                        fontSize = 9.5.sp,
                                                        lineHeight = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = PrimaryBlue,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (row.ramRomText.isNotBlank()) {
                                                    Text(
                                                        text = if (row.colorText.isNotBlank()) "• ${row.ramRomText}" else row.ramRomText,
                                                        fontSize = 9.5.sp,
                                                        lineHeight = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = SecondaryTextSlate,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = if (isBn) "${row.billCount}টি বিলে বিক্রি" else "${row.billCount} bill(s)",
                                            fontSize = 9.sp,
                                            lineHeight = 11.sp,
                                            color = SecondaryTextSlate
                                        )
                                    }
                                    Text(
                                        text = "$qtyTxt ${row.unit}",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PrimaryBlue,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.weight(0.65f)
                                    )
                                    Text(
                                        text = CurrencyFormatter.bdt(row.totalAmount),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepNavy,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(0.9f)
                                    )
                                }
                                HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 0.6.dp)
                            }

                            // Compact Grand Total Footer
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(PrimaryBlue.copy(alpha = 0.06f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isBn) "সর্বমোট বিক্রি" else "Grand Total",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PrimaryBlue,
                                    modifier = Modifier.weight(1.75f)
                                )
                                Text(
                                    text = "${if (totalUnitsSold % 1.0 == 0.0) totalUnitsSold.toInt() else totalUnitsSold} ${if (isBn) "পিস" else "pcs"}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PrimaryBlue,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(0.65f)
                                )
                                Text(
                                    text = CurrencyFormatter.bdt(totalSalesAmount),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DeepNavy,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(0.9f)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Compact Individual Invoices List for this Date
            if (dateInvoices.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "ইনভয়েসসমূহ (${dateInvoices.size}টি)" else "Invoices (${dateInvoices.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = DeepNavy
                        )
                        TextButton(
                            onClick = { showAllInvoicesPdfDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) {
                            Text(
                                text = if (isBn) "সব PDF" else "All PDF",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue
                            )
                        }
                    }
                }

                itemsIndexed(dateInvoices, key = { idx, inv -> "${inv.id}_$idx" }) { idx, inv ->
                    HisabNexaCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.surface,
                        borderColor = BorderLight,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        onClick = { selectedSingleInvoice = inv }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "#${idx + 1} • ${inv.invoiceNumber}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryBlue
                                )
                                Text(
                                    text = "${inv.customerName}${if (inv.customerPhone.isNotBlank()) " (${inv.customerPhone})" else ""}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DeepNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                inv.itemsSnapshot.take(3).forEach { line ->
                                    val cleanName = ProductSpecUtils.stripSpecSuffix(line.productName).ifBlank { line.productName }
                                    val lSpec = ProductSpecUtils.parseSpec(line.productName)
                                    val q = if (line.quantity % 1.0 == 0.0) line.quantity.toInt().toString() else line.quantity.toString()
                                    val ramRom = listOfNotNull(
                                        ProductSpecUtils.formatMemoryGb(lSpec.ram).takeIf { it.isNotBlank() },
                                        ProductSpecUtils.formatMemoryGb(lSpec.rom).takeIf { it.isNotBlank() }
                                    ).joinToString("/")
                                    val metaParts = buildList {
                                        if (lSpec.color.isNotBlank()) add(lSpec.color)
                                        if (ramRom.isNotBlank()) add(ramRom)
                                    }.joinToString(" • ")
                                    Text(
                                        text = "• $cleanName ($q)${if (metaParts.isNotBlank()) " — $metaParts" else ""}",
                                        fontSize = 9.5.sp,
                                        lineHeight = 12.sp,
                                        color = SecondaryTextSlate,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (inv.itemsSnapshot.size > 3) {
                                    Text(
                                        text = if (isBn) "+ আরও ${inv.itemsSnapshot.size - 3}টি পণ্য" else "+ ${inv.itemsSnapshot.size - 3} more",
                                        fontSize = 9.sp,
                                        color = PrimaryBlue
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = CurrencyFormatter.bdt(inv.grandTotal),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DeepNavy
                                )
                                Text(
                                    text = if (inv.dueAmount > 0) "${t.due}: ${CurrencyFormatter.bdt(inv.dueAmount)}" else t.paid,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (inv.dueAmount > 0) ErrorRed else SuccessGreen
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        BusinessDatePickerDialog(
            initialDateKey = reportDateKey,
            confirmLabel = t.done,
            cancelLabel = t.cancel,
            onDateSelected = { reportDateKey = it },
            onDismiss = { showDatePicker = false }
        )
    }

    selectedSingleInvoice?.let { inv ->
        FullScreenInvoiceDialog(
            invoice = inv,
            languageCode = languageCode,
            fallbackLogoUrl = state.activeBusiness?.logoUrl,
            products = state.products,
            onEditClick = if (state.capabilities.canManageSettings || state.activeBusiness?.ownerId == state.profile?.id) {
                {
                    editingInvoice = inv
                    selectedSingleInvoice = null
                }
            } else null,
            onDismiss = { selectedSingleInvoice = null }
        )
    }

    editingInvoice?.let { inv ->
        EditInvoiceDialog(
            invoice = inv,
            languageCode = languageCode,
            onSave = { custName, custPhone, lines, disc, vat, paid, method ->
                val updated = vm.updateInvoice(
                    originalInvoice = inv,
                    customerName = custName,
                    customerPhone = custPhone,
                    lines = lines,
                    overallDiscount = disc,
                    vatAmount = vat,
                    paidAmount = paid,
                    paymentMethod = method
                )
                editingInvoice = null
                if (updated != null) {
                    selectedSingleInvoice = updated
                }
            },
            onDismiss = { editingInvoice = null }
        )
    }

    if (showAllInvoicesPdfDialog) {
        FullScreenDateSalesInvoicesPdfDialog(
            business = state.activeBusiness,
            dateKey = reportDateKey,
            totalSales = totalSalesAmount,
            totalPaid = totalPaidAmount,
            totalDue = totalDueAmount,
            invoices = dateInvoices,
            languageCode = languageCode,
            onOpenSingleInvoice = { inv ->
                showAllInvoicesPdfDialog = false
                selectedSingleInvoice = inv
            },
            onDismiss = { showAllInvoicesPdfDialog = false }
        )
    }
}

@Composable
fun FullScreenDateSalesInvoicesPdfDialog(
    business: BusinessDto?,
    dateKey: String,
    totalSales: Double,
    totalPaid: Double,
    totalDue: Double,
    invoices: List<InvoiceDto>,
    languageCode: String = "bn",
    onOpenSingleInvoice: (InvoiceDto) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    val effectiveBizLogoUrl = remember(business?.logoUrl, invoices) {
        ExportShareHelper.resolveRenderableLogoUrl(
            preferredUrl = business?.logoUrl,
            secondaryUrl = invoices.firstOrNull { !it.businessLogoUrl.isNullOrBlank() }?.businessLogoUrl
        )
    }

    val shareText = "${business?.name ?: t.brandShort} — $dateKey (${invoices.size} ${t.invoices})\n${t.totalSales}: ${CurrencyFormatter.bdt(totalSales)} | ${t.paid}: ${CurrencyFormatter.bdt(totalPaid)} | ${t.due}: ${CurrencyFormatter.bdt(totalDue)}"

    suspend fun buildReportPdf(): java.io.File = withContext(Dispatchers.IO) {
        val logoBmp = ExportShareHelper.loadLogoBitmap(context, effectiveBizLogoUrl)
        ExportShareHelper.generateDateSalesReportPdf(
            context = context,
            businessName = business?.name.orEmpty().ifBlank { t.brandShort },
            businessPhone = business?.phone.orEmpty(),
            businessAddress = business?.address.orEmpty(),
            dateKey = dateKey,
            totalSales = totalSales,
            totalPaid = totalPaid,
            totalDue = totalDue,
            invoices = invoices,
            shopLogoBitmap = logoBmp
        )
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
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_sales_all_invoices_pdf")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = t.close, tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "সব ইনভয়েস PDF (${invoices.size}টি)" else "All Invoices PDF (${invoices.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = DateUtils.displayDate(dateKey, languageCode),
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
                                        val pdf = buildReportPdf()
                                        ExportShareHelper.shareToWhatsApp(context, shareText, pdf)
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
                                        val pdf = buildReportPdf()
                                        ExportShareHelper.shareFile(context, pdf, "application/pdf", "Sales_Invoices_$dateKey")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("share_sales_report_pdf_btn")
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = t.share, modifier = Modifier.size(18.dp), tint = PrimaryBlue)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                if (isBn) "PDF শেয়ার" else "Share PDF",
                                maxLines = 1,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue
                            )
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        val pdf = buildReportPdf()
                                        ExportShareHelper.printPdf(context, pdf, "Sales_$dateKey")
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("print_sales_report_pdf_btn")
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
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Top Shop Summary Sheet
                Surface(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFFFFEFA),
                    border = BorderStroke(1.2.dp, Color(0xFF94A3B8)),
                    shadowElevation = 6.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(PrimaryBlue)
                                .padding(16.dp),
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
                                    if (isBn)
                                        "তারিখ অনুযায়ী সকল ইনভয়েস (${DateUtils.displayDate(dateKey, languageCode)})"
                                    else
                                        "All Sequential Invoices (${DateUtils.displayDate(dateKey, languageCode)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CyanAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFFEF2F2))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(if (isBn) "মোট বিক্রি" else "Total Sales", style = MaterialTheme.typography.labelSmall, color = SecondaryTextSlate, fontWeight = FontWeight.Bold)
                                Text(CurrencyFormatter.bdt(totalSales), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = PrimaryBlue)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(t.paid, style = MaterialTheme.typography.labelSmall, color = SecondaryTextSlate, fontWeight = FontWeight.Bold)
                                Text(CurrencyFormatter.bdt(totalPaid), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = SuccessGreen)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(t.due, style = MaterialTheme.typography.labelSmall, color = SecondaryTextSlate, fontWeight = FontWeight.Bold)
                                Text(CurrencyFormatter.bdt(totalDue), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = if (totalDue > 0) ErrorRed else SuccessGreen)
                            }
                        }
                    }
                }

                // Every Invoice rendered one-after-another like Cash Memo sheets
                invoices.forEachIndexed { idx, inv ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                            .clickable { onOpenSingleInvoice(inv) },
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFFFFEFA),
                        border = BorderStroke(1.1.dp, Color(0xFF94A3B8)),
                        shadowElevation = 5.dp
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(PrimaryBlue)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "#${idx + 1} • ${inv.invoiceNumber}",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${DateUtils.shortDate(inv.issuedAt)} • ${inv.paymentMethod.uppercase()}",
                                    color = CyanAccent,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }

                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${if (isBn) "কাস্টমার" else "Customer"}: ${inv.customerName}${if (inv.customerPhone.isNotBlank()) " (${inv.customerPhone})" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepNavy
                                    )
                                }

                                // Invoice Item Table
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(6.dp))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFFFEE2E2))
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Text(if (isBn) "পণ্য" else "Item", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = PrimaryBlue, modifier = Modifier.weight(1.5f))
                                        Text(if (isBn) "সংখ্যা" else "Qty", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = PrimaryBlue, textAlign = TextAlign.Center, modifier = Modifier.weight(0.7f))
                                        Text(if (isBn) "দর" else "Rate", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = PrimaryBlue, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                                        Text(if (isBn) "মোট" else "Total", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = PrimaryBlue, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                                    }
                                    inv.itemsSnapshot.forEach { item ->
                                        val qTxt = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else item.quantity.toString()
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(item.productName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = DeepNavy, modifier = Modifier.weight(1.5f))
                                            Text("$qTxt ${item.unit}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = PrimaryBlue, textAlign = TextAlign.Center, modifier = Modifier.weight(0.7f))
                                            Text(CurrencyFormatter.bdt(item.unitPrice), style = MaterialTheme.typography.bodySmall, color = SecondaryTextSlate, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                                            Text(CurrencyFormatter.bdt(item.lineTotal), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = DeepNavy, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                                        }
                                        HorizontalDivider(color = Color(0xFFF1F5F9))
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${t.paid}: ${CurrencyFormatter.bdt(inv.paidAmount)} | ${t.due}: ${CurrencyFormatter.bdt(inv.dueAmount)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (inv.dueAmount > 0) ErrorRed else SuccessGreen
                                    )
                                    Text(
                                        text = "${t.grandTotalLabel}: ${CurrencyFormatter.bdt(inv.grandTotal)}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PrimaryBlue
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
