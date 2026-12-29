package com.example.ui.screens.inventory

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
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
import com.example.core.model.ProductDto
import com.example.core.model.StockEntryVoucherDto
import com.example.core.model.StockMovementDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.L10n
import com.example.core.util.ProductSpecMeta
import com.example.core.util.ProductSpecUtils
import com.example.core.util.StockSyncUtils
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockReportScreen(
    state: HisabNexaUiState,
    languageCode: String = "bn",
    onBack: () -> Unit,
    onAddProductOrStock: () -> Unit,
    onDeleteVoucher: (StockEntryVoucherDto) -> Unit = {},
    onUpdateProduct: ((ProductDto, Uri?) -> Unit)? = null,
    onLoadMoreMovements: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)
    val todayKey = DateUtils.todayKey()
    val yesterdayKey = DateUtils.shiftDate(todayKey, -1)

    // "today", "yesterday", "custom", "all"
    var filterMode by remember { mutableStateOf("all") }
    var customDateKey by remember(state.selectedDateKey) { mutableStateOf(state.selectedDateKey) }
    var showDatePicker by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedVoucher by remember { mutableStateOf<StockEntryVoucherDto?>(null) }
    var deleteVoucherTarget by remember { mutableStateOf<StockEntryVoucherDto?>(null) }
    var editingProductTarget by remember { mutableStateOf<ProductDto?>(null) }

    val activeDateKey = when (filterMode) {
        "today" -> todayKey
        "yesterday" -> yesterdayKey
        "custom" -> customDateKey
        else -> ""
    }

    val allVouchers = remember(
        state.stockVouchers,
        state.stockMovements,
        state.products,
        state.purchases,
        state.sales,
        state.invoices,
        state.deletedVoucherIds,
        state.capabilities.canViewPurchasePrice,
        isBn
    ) {
        buildUnifiedStockVouchers(state = state, isBn = isBn)
    }

    val filteredVouchers = remember(allVouchers, filterMode, activeDateKey, searchQuery) {
        allVouchers.filter { v ->
            val dateMatch = filterMode == "all" || DateUtils.isSameLocalDate(v.createdAt, activeDateKey)
            val qMatch = searchQuery.isBlank() ||
                v.productName.contains(searchQuery, true) ||
                v.voucherNumber.contains(searchQuery, true) ||
                v.supplierOrSource.contains(searchQuery, true) ||
                v.categoryName.contains(searchQuery, true)
            dateMatch && qMatch
        }
    }

    val totalUnits = remember(filteredVouchers) { filteredVouchers.sumOf { it.quantity } }
    val totalCostVal = remember(filteredVouchers) {
        filteredVouchers.sumOf { if (it.totalCostValue > 0.0) it.totalCostValue else it.totalSellingValue }
    }
    val totalRetailVal = remember(filteredVouchers) { filteredVouchers.sumOf { it.totalSellingValue } }

    val listState = rememberLazyListState()
    var visibleCount by remember(filterMode, activeDateKey, searchQuery) { mutableIntStateOf(30) }
    val pagedVouchers = remember(filteredVouchers, visibleCount) { filteredVouchers.take(visibleCount) }
    val hasMoreLocal = filteredVouchers.size > visibleCount
    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMore, hasMoreLocal, state.hasMoreMovements, state.isLoadingMoreMovements) {
        if (shouldLoadMore) {
            if (hasMoreLocal) {
                visibleCount += 30
            } else if (state.hasMoreMovements && !state.isLoadingMoreMovements) {
                onLoadMoreMovements()
            }
        }
    }

    val periodLabel = when (filterMode) {
        "today" -> if (isBn) "আজকের স্টক এন্ট্রি" else "Today's Stock Entries"
        "yesterday" -> if (isBn) "গতকালের স্টক এন্ট্রি" else "Yesterday's Stock Entries"
        "custom" -> DateUtils.displayDate(customDateKey, languageCode)
        else -> if (isBn) "সর্বমোট স্টক এন্ট্রি ইতিহাস" else "All Stock Entry History"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        // Header with Back + Export All PDF button
        Surface(
            color = Color.White,
            shadowElevation = 2.dp,
            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("stock_report_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = t.back, tint = PrimaryBlue)
                    }
                    Column {
                        Text(
                            text = if (isBn) "স্টক রিপোর্ট ও ভাউচার" else "Stock Report & Vouchers",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = DeepNavy,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = periodLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = PrimaryBlue,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Button(
                    onClick = {
                        scope.launch {
                            runCatching {
                                val logoBmp = withContext(Dispatchers.IO) {
                                    ExportShareHelper.loadLogoBitmap(context, state.activeBusiness?.logoUrl)
                                }
                                val pdf = withContext(Dispatchers.IO) {
                                    ExportShareHelper.generateDateStockReportPdf(
                                        context = context,
                                        businessName = state.activeBusiness?.name ?: t.brandShort,
                                        businessPhone = state.activeBusiness?.phone.orEmpty(),
                                        businessAddress = state.activeBusiness?.address.orEmpty(),
                                        periodLabel = if (filterMode == "all") "all_history" else activeDateKey,
                                        totalUnits = totalUnits,
                                        totalCostValue = totalCostVal,
                                        totalRetailValue = totalRetailVal,
                                        vouchers = filteredVouchers,
                                        showPurchaseCost = state.capabilities.canViewPurchasePrice,
                                        shopLogoBitmap = logoBmp
                                    )
                                }
                                ExportShareHelper.shareFile(context, pdf, "application/pdf", "Stock Entry Report")
                            }.onFailure {
                                android.widget.Toast.makeText(
                                    context,
                                    if (isBn) "রিপোর্ট PDF তৈরি ব্যর্থ হয়েছে" else "Failed to generate report PDF",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    enabled = filteredVouchers.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("stock_report_pdf_btn")
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = "PDF", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (isBn) "রিপোর্ট PDF" else "PDF Report",
                        fontWeight = FontWeight.ExtraBold,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Date Filter Strip + Search Bar
            item {
                HisabNexaCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    borderColor = BorderLight,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = filterMode == "all",
                            onClick = { filterMode = "all" },
                            label = { Text(if (isBn) "সব তারিখ" else "All Dates", fontWeight = FontWeight.ExtraBold) },
                            colors = hisabBlueChipColors()
                        )
                        FilterChip(
                            selected = filterMode == "today",
                            onClick = { filterMode = "today" },
                            label = { Text(if (isBn) "আজকে" else "Today", fontWeight = FontWeight.ExtraBold) },
                            colors = hisabBlueChipColors()
                        )
                        FilterChip(
                            selected = filterMode == "yesterday",
                            onClick = { filterMode = "yesterday" },
                            label = { Text(if (isBn) "গতকাল" else "Yesterday", fontWeight = FontWeight.ExtraBold) },
                            colors = hisabBlueChipColors()
                        )
                        FilterChip(
                            selected = filterMode == "custom",
                            onClick = { showDatePicker = true },
                            leadingIcon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = {
                                Text(
                                    if (filterMode == "custom") DateUtils.displayDate(customDateKey, languageCode)
                                    else if (isBn) "তারিখ বাছাই" else "Pick Date",
                                    fontWeight = FontWeight.ExtraBold
                                )
                            },
                            colors = hisabBlueChipColors()
                        )
                    }

                    if (filterMode == "custom") {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { customDateKey = DateUtils.shiftDate(customDateKey, -1) }) {
                                Icon(Icons.Rounded.ChevronLeft, contentDescription = t.back, tint = PrimaryBlue)
                            }
                            Text(
                                text = DateUtils.displayDate(customDateKey, languageCode),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = PrimaryBlue,
                                modifier = Modifier.clickable { showDatePicker = true }
                            )
                            IconButton(onClick = { customDateKey = DateUtils.shiftDate(customDateKey, 1) }) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = t.next, tint = PrimaryBlue)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(t.search) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Clear, contentDescription = t.close)
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("stock_report_search")
                    )
                }
            }

            // 2. Deep Blue Summary Card
            item {
                val displayTotal = if (state.capabilities.canViewPurchasePrice) totalCostVal else totalRetailVal
                val unitsTxt = if (totalUnits % 1.0 == 0.0) totalUnits.toInt().toString() else totalUnits.toString()

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(DeepNavy, PrimaryBlue, RoyalBlue)))
                        .padding(18.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = periodLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = CyanAccent,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = if (isBn) "${filteredVouchers.size}টি ভাউচার" else "${filteredVouchers.size} Vouchers",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = CurrencyFormatter.bdt(displayTotal),
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold
                        )

                        HorizontalDivider(color = Color.White.copy(alpha = 0.22f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    if (isBn) "মোট এন্ট্রি পরিমাণ" else "Total Entered Qty",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "$unitsTxt ${if (isBn) "পিস" else "pcs"}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CyanAccent,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            if (state.capabilities.canViewPurchasePrice) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        if (isBn) "বিক্রয়মূল্যে মূল্যমান" else "Retail Valuation",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.8f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = CurrencyFormatter.bdt(totalRetailVal),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color(0xFF86EFAC),
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Stock Entry History Cards + Voucher Tap
            item {
                SectionHeader(
                    title = if (isBn) "কবে কখন স্টক এন্ট্রি হয়েছে (${filteredVouchers.size})" else "Stock Entry History & Vouchers (${filteredVouchers.size})",
                    actionText = if (isBn) "+ পণ্য/স্টক যোগ" else "+ Add Stock",
                    onAction = onAddProductOrStock
                )
            }

            if (filteredVouchers.isEmpty()) {
                item {
                    EmptyStateView(
                        title = if (isBn) "এই সময়ে কোনো স্টক এন্ট্রি নেই" else "No Stock Entries Found",
                        subtitle = if (isBn)
                            "নতুন পণ্য বা স্টক এন্ট্রি করলে এখানে তারিখ, সময় ও ভাউচার দেখা যাবে।"
                        else
                            "When you add products or stock, dated entries and vouchers appear here.",
                        actionLabel = if (isBn) "+ পণ্য যোগ করুন" else "+ Add Product",
                        onAction = onAddProductOrStock
                    )
                }
            } else {
                itemsIndexed(pagedVouchers, key = { _, v -> v.id }) { idx, voucher ->
                    val matchedProd = state.products.firstOrNull { it.id == voucher.productId }
                    StockEntryVoucherRowCard(
                        index = idx + 1,
                        voucher = voucher,
                        fallbackDescription = matchedProd?.description.orEmpty(),
                        product = matchedProd,
                        stockMovements = state.stockMovements,
                        stockVouchers = state.stockVouchers,
                        showPurchaseCost = state.capabilities.canViewPurchasePrice,
                        isBn = isBn,
                        onClick = { selectedVoucher = voucher },
                        onEditClick = if (onUpdateProduct != null && matchedProd != null && state.capabilities.canManageInventory) {
                            {
                                val mergedDesc = if (voucher.note.isNotBlank()) {
                                    ProductSpecUtils.mergeDescriptionSpecs(
                                        primaryDesc = matchedProd.description,
                                        fallbackDesc = voucher.note
                                    )
                                } else matchedProd.description
                                editingProductTarget = if (mergedDesc != matchedProd.description) {
                                    matchedProd.copy(description = mergedDesc)
                                } else matchedProd
                            }
                        } else null,
                        onDeleteClick = if (state.capabilities.canManageInventory) {
                            { deleteVoucherTarget = voucher }
                        } else null
                    )
                }
                if (state.isLoadingMoreMovements || hasMoreLocal) {
                    item(key = "stock_report_loading_more") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp,
                                color = PrimaryBlue
                            )
                        }
                    }
                } else if (filteredVouchers.size > 10) {
                    item(key = "stock_report_end_footer") {
                        Text(
                            text = if (isBn) "সব স্টক ভাউচার দেখানো হয়েছে (${filteredVouchers.size}টি)" else "No more stock entries (${filteredVouchers.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = SecondaryTextSlate,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        BusinessDatePickerDialog(
            initialDateKey = customDateKey,
            confirmLabel = t.done,
            cancelLabel = t.cancel,
            onDateSelected = {
                customDateKey = it
                filterMode = "custom"
            },
            onDismiss = { showDatePicker = false }
        )
    }

    selectedVoucher?.let { v ->
        val matchedProd = state.products.firstOrNull { it.id == v.productId }
        FullScreenStockVoucherDialog(
            voucher = v,
            fallbackDescription = matchedProd?.description.orEmpty(),
            product = matchedProd,
            stockMovements = state.stockMovements,
            stockVouchers = state.stockVouchers,
            business = state.activeBusiness,
            showPurchaseCost = state.capabilities.canViewPurchasePrice,
            languageCode = languageCode,
            onEditClick = if (onUpdateProduct != null && matchedProd != null && state.capabilities.canManageInventory) {
                {
                    val mergedDesc = if (v.note.isNotBlank()) {
                        ProductSpecUtils.mergeDescriptionSpecs(
                            primaryDesc = matchedProd.description,
                            fallbackDesc = v.note
                        )
                    } else matchedProd.description
                    editingProductTarget = if (mergedDesc != matchedProd.description) {
                        matchedProd.copy(description = mergedDesc)
                    } else matchedProd
                    selectedVoucher = null
                }
            } else null,
            onDismiss = { selectedVoucher = null }
        )
    }

    editingProductTarget?.let { prod ->
        AddProductDialog(
            languageCode = languageCode,
            canViewPurchasePrice = state.capabilities.canViewPurchasePrice,
            defaultDateKey = state.selectedDateKey.ifBlank { todayKey },
            initialProduct = prod,
            onSave = { name, category, sku, barcode, qrCode, purchasePrice, sellPrice, stockQty, unit, minStock, desc, uri, _, _, _, _ ->
                onUpdateProduct?.invoke(
                    prod.copy(
                        name = name,
                        categoryName = category,
                        sku = sku,
                        barcode = barcode,
                        qrCode = qrCode,
                        purchasePrice = if (state.capabilities.canViewPurchasePrice) purchasePrice else prod.purchasePrice,
                        sellingPrice = sellPrice,
                        stockQuantity = stockQty,
                        unit = unit,
                        minStock = minStock,
                        description = desc
                    ),
                    uri
                )
                editingProductTarget = null
            },
            onDismiss = { editingProductTarget = null }
        )
    }

    deleteVoucherTarget?.let { v ->
        AlertDialog(
            onDismissRequest = { deleteVoucherTarget = null },
            title = {
                Text(
                    if (isBn) "স্টক এন্ট্রি মুছে ফেলবেন?" else "Delete Stock Entry?",
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Text(
                    if (isBn)
                        "\"${v.productName}\" (${v.voucherNumber}) স্টক রিপোর্ট থেকে মুছে ফেলা হবে।"
                    else
                        "\"${v.productName}\" (${v.voucherNumber}) will be removed from the stock report.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteVoucher(v)
                        deleteVoucherTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White)
                ) {
                    Text(t.delete, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteVoucherTarget = null }) {
                    Text(t.cancel, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

internal fun resolveVoucherSpec(
    voucher: StockEntryVoucherDto,
    fallbackDescription: String
): ProductSpecMeta {
    val noteSpec = ProductSpecUtils.parseSpec(voucher.note)
    val fallbackSpec = ProductSpecUtils.parseSpec(fallbackDescription)
    val nameColor = ProductSpecUtils.extractColorFromName(voucher.productName)
    val (nameRam, nameRom) = ProductSpecUtils.extractRamRom(voucher.productName)
    val mergedColorStock = linkedMapOf<String, Int>().apply {
        putAll(fallbackSpec.colorStock)
        noteSpec.colorStock.forEach { (k, v) ->
            val alias = ProductSpecUtils.canonicalColorAliasKey(k)
            val existingKey = keys.firstOrNull { ProductSpecUtils.canonicalColorAliasKey(it) == alias }
            if (existingKey != null) remove(existingKey)
            put(k, v)
        }
    }
    val resolvedColor = noteSpec.color.ifBlank {
        fallbackSpec.color.ifBlank {
            mergedColorStock.keys.joinToString(", ").ifBlank { nameColor }
        }
    }
    return ProductSpecMeta(
        brand = noteSpec.brand.ifBlank { fallbackSpec.brand },
        model = noteSpec.model.ifBlank { fallbackSpec.model },
        color = resolvedColor,
        ram = ProductSpecUtils.formatMemoryGb(noteSpec.ram.ifBlank { fallbackSpec.ram.ifBlank { nameRam } }),
        rom = ProductSpecUtils.formatMemoryGb(noteSpec.rom.ifBlank { fallbackSpec.rom.ifBlank { nameRom } }),
        details = noteSpec.details.ifBlank { fallbackSpec.details },
        date = noteSpec.date.ifBlank { fallbackSpec.date },
        imei = noteSpec.imei.ifBlank { fallbackSpec.imei },
        colorStock = mergedColorStock
    )
}

@Composable
private fun StockEntryVoucherRowCard(
    index: Int,
    voucher: StockEntryVoucherDto,
    fallbackDescription: String = "",
    product: ProductDto? = null,
    stockMovements: List<StockMovementDto> = emptyList(),
    stockVouchers: List<StockEntryVoucherDto> = emptyList(),
    showPurchaseCost: Boolean,
    isBn: Boolean,
    onClick: () -> Unit,
    onEditClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null
) {
    val spec = remember(voucher.note, voucher.productName, fallbackDescription) {
        resolveVoucherSpec(voucher, fallbackDescription)
    }
    val cleanTitle = remember(voucher.productName) {
        ProductSpecUtils.stripSpecSuffix(voucher.productName)
    }
    val ramRomLine = remember(spec.ram, spec.rom, isBn) {
        ProductSpecUtils.ramRomDisplayLine(spec, isBn)
    }
    val effectiveColorStock = remember(spec, product?.id, product?.stockQuantity, voucher.quantity, stockMovements, stockVouchers) {
        if (product != null && spec.colorStock.isEmpty()) {
            val resolvedFromMoves = ProductSpecUtils.resolveColorStockForProduct(product, spec, stockMovements, stockVouchers)
            if (resolvedFromMoves.isNotEmpty()) resolvedFromMoves else ProductSpecUtils.resolveEffectiveColorStock(spec, voucher.quantity)
        } else {
            ProductSpecUtils.resolveEffectiveColorStock(spec, voucher.quantity)
        }
    }
    val colorSwatches = remember(spec.color, effectiveColorStock) {
        (parseProductColors(spec.color) + effectiveColorStock.keys.toList())
            .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
    }
    val entryDateDisplay = remember(spec.date, voucher.createdAt, isBn) {
        if (spec.date.isNotBlank()) DateUtils.displayDate(spec.date, if (isBn) "bn" else "en")
        else DateUtils.shortDateTime(voucher.createdAt)
    }
    val qtyStr = if (voucher.quantity % 1.0 == 0.0) voucher.quantity.toInt().toString() else voucher.quantity.toString()
    val typeBadge = when (voucher.entryType) {
        "purchase" -> (if (isBn) "ক্রয় ভাউচার" else "Purchase") to RoyalBlue
        "stock_in" -> (if (isBn) "স্টক ইন" else "Stock In") to SuccessGreen
        else -> (if (isBn) "নতুন পণ্য" else "New Product") to PurpleAccent
    }
    val primaryTotal = if (showPurchaseCost && voucher.totalCostValue > 0.0) voucher.totalCostValue else voucher.totalSellingValue

    HisabNexaCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stock_voucher_card_${voucher.id}"),
        containerColor = MaterialTheme.colorScheme.surface,
        borderColor = BorderLight,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = PrimaryBlue.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = "#$index",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = PrimaryBlue,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = cleanTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = DeepNavy,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (ramRomLine.isNotBlank()) {
                        Text(
                            text = ramRomLine,
                            fontSize = 11.5.sp,
                            color = PrimaryBlue,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = "${voucher.voucherNumber} • $entryDateDisplay",
                            style = MaterialTheme.typography.labelSmall,
                            color = SecondaryTextSlate,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        PaymentMethodBadge(
                            method = detectPaymentMethodFromText("${voucher.note} ${voucher.supplierOrSource}"),
                            isBn = isBn
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPillBadge(label = typeBadge.first, color = typeBadge.second)
                if (onEditClick != null) {
                    IconButton(
                        onClick = onEditClick,
                        modifier = Modifier.testTag("edit_stock_voucher_${voucher.id}")
                    ) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = if (isBn) "এডিট" else "Edit",
                            tint = PrimaryBlue,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                if (onDeleteClick != null) {
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.testTag("delete_stock_voucher_${voucher.id}")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = if (isBn) "মুছুন" else "Delete",
                            tint = ErrorRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        if (colorSwatches.isNotEmpty() || effectiveColorStock.isNotEmpty()) {
            Spacer(modifier = Modifier.height(7.dp))
            HorizontalDivider(color = Color(0xFFE2E8F0))
            Spacer(modifier = Modifier.height(6.dp))
            ProductColorSwatchFlow(
                colors = colorSwatches,
                colorStock = effectiveColorStock,
                isBn = isBn
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = Color(0xFFE2E8F0))
        Spacer(modifier = Modifier.height(7.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "মোট পরিমাণ: +$qtyStr ${voucher.unit}" else "Qty: +$qtyStr ${voucher.unit}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = SuccessGreen
                )
                val priceLine = buildString {
                    if (showPurchaseCost) {
                        append(if (isBn) "ক্রয়: " else "Cost: ")
                        append(CurrencyFormatter.bdt(voucher.unitPurchasePrice))
                        append(" • ")
                    }
                    append(if (isBn) "বিক্রয়: " else "Sell: ")
                    append(CurrencyFormatter.bdt(voucher.unitSellingPrice))
                }
                Text(
                    text = priceLine,
                    fontSize = 11.sp,
                    color = SecondaryTextSlate,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = CurrencyFormatter.bdt(primaryTotal),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PrimaryBlue
                )
                Surface(
                    onClick = onClick,
                    shape = RoundedCornerShape(8.dp),
                    color = PrimaryBlue.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.35f)),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Visibility,
                            contentDescription = if (isBn) "ভিউ" else "View",
                            tint = PrimaryBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isBn) "ভিউ" else "View",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PrimaryBlue
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullScreenStockVoucherDialog(
    voucher: StockEntryVoucherDto,
    fallbackDescription: String = "",
    product: ProductDto? = null,
    stockMovements: List<StockMovementDto> = emptyList(),
    stockVouchers: List<StockEntryVoucherDto> = emptyList(),
    business: BusinessDto?,
    showPurchaseCost: Boolean,
    languageCode: String,
    onEditClick: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)
    val spec = remember(voucher.note, voucher.productName, fallbackDescription) {
        resolveVoucherSpec(voucher, fallbackDescription)
    }
    val includeRamRom = remember(voucher.categoryName, voucher.productName) {
        ProductSpecUtils.isRamRomCategory(voucher.categoryName, voucher.productName)
    }
    val qtyStr = if (voucher.quantity % 1.0 == 0.0) voucher.quantity.toInt().toString() else voucher.quantity.toString()
    val voucherShareMsg = buildString {
        append(if (isBn) "স্টক এন্ট্রি ভাউচার" else "Stock Entry Voucher")
        append(" ${voucher.voucherNumber}\n")
        append("${business?.name ?: t.brandShort}\n")
        val itemDisplay = ProductSpecUtils.formatLineNameWithSpecs(
            voucher.productName,
            color = spec.color,
            ram = spec.ram,
            rom = spec.rom,
            includeRamRom = includeRamRom
        )
        append("$itemDisplay • $qtyStr ${voucher.unit}\n")
        val totalVal = if (showPurchaseCost && voucher.totalCostValue > 0.0) voucher.totalCostValue else voucher.totalSellingValue
        append("${if (isBn) "মোট মূল্যমান" else "Total Value"}: ${CurrencyFormatter.bdt(totalVal)}\n")
        append(if (spec.date.isNotBlank()) DateUtils.displayDate(spec.date, languageCode) else DateUtils.shortDateTime(voucher.createdAt))
    }

    suspend fun createPdf() = withContext(Dispatchers.IO) {
        val logoBmp = ExportShareHelper.loadLogoBitmap(context, business?.logoUrl)
        ExportShareHelper.generateStockVoucherPdf(
            context = context,
            businessName = business?.name ?: t.brandShort,
            businessPhone = business?.phone.orEmpty(),
            businessAddress = business?.address.orEmpty(),
            voucher = voucher,
            showPurchaseCost = showPurchaseCost,
            shopLogoBitmap = logoBmp,
            fallbackDescription = fallbackDescription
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
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("close_fullscreen_stock_voucher")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = t.close, tint = Color.White, modifier = Modifier.size(21.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ProductSpecUtils.stripSpecSuffix(voucher.productName),
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    lineHeight = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${voucher.voucherNumber} • ${if (isBn) "স্টক ভাউচার" else "Stock Voucher"}",
                                    color = CyanAccent,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (onEditClick != null) {
                                IconButton(
                                    onClick = onEditClick,
                                    modifier = Modifier.testTag("edit_fullscreen_stock_voucher_btn")
                                ) {
                                    Icon(
                                        Icons.Rounded.Edit,
                                        contentDescription = if (isBn) "এডিট" else "Edit",
                                        tint = Color.White
                                    )
                                }
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    runCatching {
                                        val pdf = createPdf()
                                        ExportShareHelper.savePdfToDownloads(context, pdf, "Stock_${voucher.voucherNumber}")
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
                                            if (isBn) "PDF তৈরি ব্যর্থ হয়েছে" else "Failed to create PDF",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }) {
                                Icon(Icons.Rounded.Download, contentDescription = if (isBn) "ডাউনলোড" else "Download", tint = CyanAccent)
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
                                            val pdf = createPdf()
                                            ExportShareHelper.savePdfToDownloads(context, pdf, "Stock_${voucher.voucherNumber}")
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
                                                if (isBn) "PDF তৈরি ব্যর্থ হয়েছে" else "Failed to create PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("download_stock_voucher_pdf_btn")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (isBn) "ডাউনলোড / সেভ" else "Download / Save",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val pdf = createPdf()
                                            ExportShareHelper.shareToWhatsApp(context, voucherShareMsg, pdf)
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (isBn) "PDF শেয়ার ব্যর্থ হয়েছে" else "Failed to share PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A), contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("whatsapp_stock_voucher_btn")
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
                                            val pdf = createPdf()
                                            ExportShareHelper.shareFile(context, pdf, "application/pdf", "Stock Voucher ${voucher.voucherNumber}")
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (isBn) "PDF শেয়ার ব্যর্থ হয়েছে" else "Failed to share PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("share_stock_voucher_pdf_btn")
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = t.share, modifier = Modifier.size(18.dp), tint = PrimaryBlue)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (isBn) "PDF শেয়ার" else "Share PDF",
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
                                            val pdf = createPdf()
                                            ExportShareHelper.printPdf(context, pdf, voucher.voucherNumber)
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                context,
                                                if (isBn) "প্রিন্ট ব্যর্থ হয়েছে" else "Failed to print PDF",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("print_stock_voucher_pdf_btn")
                            ) {
                                Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isBn) "প্রিন্ট" else "Print", maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        ) { padding ->
            val entryTypeLabel = when (voucher.entryType) {
                "purchase" -> if (isBn) "সাপ্লায়ার ক্রয়" else "Purchase"
                "stock_in" -> if (isBn) "স্টক ইন" else "Stock In"
                else -> if (isBn) "নতুন পণ্য" else "New Entry"
            }
            val specChips = remember(spec, isBn) {
                buildList {
                    if (spec.brand.isNotBlank()) add((if (isBn) "ব্র্যান্ড: " else "Brand: ") + spec.brand)
                    if (spec.imei.isNotBlank()) add("IMEI: " + spec.imei)
                }
            }
            val rateShown = if (showPurchaseCost && voucher.unitPurchasePrice > 0.0) voucher.unitPurchasePrice else voucher.unitSellingPrice
            val lineTotalShown = if (showPurchaseCost && voucher.totalCostValue > 0.0) voucher.totalCostValue else voucher.totalSellingValue
            val cleanNote = spec.details.ifBlank { voucher.note }.trim()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 580.dp)) {
                    // Subtle layered paper shadow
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
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Compact Shop Branding Row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ShopLogoImage(
                                        logoUrl = business?.logoUrl,
                                        contentDescription = business?.name ?: t.brandShort,
                                        fallbackDrawableRes = R.drawable.img_hisabnexa_logo,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(0.8.dp, Color(0xFFE2E8F0), RoundedCornerShape(8.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(
                                            text = business?.name ?: t.brandShort,
                                            fontSize = 14.sp,
                                            lineHeight = 17.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = DeepNavy,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val contactLine = listOfNotNull(
                                            business?.phone?.takeIf { it.isNotBlank() },
                                            business?.address?.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        if (contactLine.isNotBlank()) {
                                            Text(
                                                text = contactLine,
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

                                // Compact 2-Column Metadata Grid (replaces oversized tall rows)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color(0xFFF8FAFC))
                                        .border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(7.dp))
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1.1f).padding(horizontal = 9.dp, vertical = 7.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = if (isBn) "ভাউচার নং" else "Voucher No",
                                            fontSize = 8.5.sp,
                                            color = SecondaryTextSlate,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = voucher.voucherNumber,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PrimaryBlue,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = PrimaryBlue.copy(alpha = 0.09f)
                                            ) {
                                                Text(
                                                    text = entryTypeLabel,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = PrimaryBlue,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                                )
                                            }
                                            if (voucher.supplierOrSource.isNotBlank()) {
                                                Text(
                                                    text = voucher.supplierOrSource,
                                                    fontSize = 9.sp,
                                                    color = DeepNavy,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    VerticalDivider(thickness = 0.8.dp, color = Color(0xFFCBD5E1))
                                    Column(
                                        modifier = Modifier.weight(0.9f).padding(horizontal = 9.dp, vertical = 7.dp),
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = if (isBn) "তারিখ ও সময়" else "Date & Time",
                                            fontSize = 8.5.sp,
                                            color = SecondaryTextSlate,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = if (spec.date.isNotBlank()) DateUtils.displayDate(spec.date, languageCode)
                                            else DateUtils.shortDate(voucher.createdAt),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = DeepNavy,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = DateUtils.shortDateTime(voucher.createdAt),
                                            fontSize = 8.5.sp,
                                            color = SecondaryTextSlate,
                                            maxLines = 1
                                        )
                                        PaymentMethodBadge(
                                            method = detectPaymentMethodFromText("${voucher.note} ${voucher.supplierOrSource}"),
                                            isBn = isBn
                                        )
                                    }
                                }

                                // Compact Spec Pills Strip (RAM / ROM / Color / Brand on one sleek line)
                                if (specChips.isNotEmpty()) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        specChips.forEach { chip ->
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = Color(0xFFF1F5F9),
                                                border = BorderStroke(0.7.dp, Color(0xFFCBD5E1))
                                            ) {
                                                Text(
                                                    text = chip,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = DeepNavy,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }

                                val effectiveColorStock = remember(spec, product?.id, product?.stockQuantity, voucher.quantity, stockMovements, stockVouchers) {
                                    if (product != null && spec.colorStock.isEmpty()) {
                                        val resolvedFromMoves = ProductSpecUtils.resolveColorStockForProduct(product, spec, stockMovements, stockVouchers)
                                        if (resolvedFromMoves.isNotEmpty()) resolvedFromMoves else ProductSpecUtils.resolveEffectiveColorStock(spec, voucher.quantity)
                                    } else {
                                        ProductSpecUtils.resolveEffectiveColorStock(spec, voucher.quantity)
                                    }
                                }
                                val colorList = remember(spec.color, effectiveColorStock) {
                                    (parseProductColors(spec.color) + effectiveColorStock.keys.toList())
                                        .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
                                }
                                val ramRomLine = remember(spec.ram, spec.rom, includeRamRom, isBn) {
                                    if (includeRamRom) ProductSpecUtils.ramRomDisplayLine(spec, isBn) else ""
                                }

                                // Crisp Cash-Memo Style Item Table (Product Name -> RAM/ROM -> Divider -> Color & Qty | Qty | Rate | Total)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(7.dp))
                                        .border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(7.dp))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFFFEF2F2))
                                            .padding(horizontal = 8.dp, vertical = 5.5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(if (isBn) "পণ্যের বিবরণ" else "Product Details", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = PrimaryBlue, modifier = Modifier.weight(1.8f))
                                        Text(if (isBn) "পরিমাণ" else "Qty", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = PrimaryBlue, textAlign = TextAlign.Center, modifier = Modifier.weight(0.65f))
                                        Text(if (isBn) "দাম" else "Price", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = PrimaryBlue, textAlign = TextAlign.End, modifier = Modifier.weight(0.82f))
                                        Text(if (isBn) "মোট দাম" else "Total", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = PrimaryBlue, textAlign = TextAlign.End, modifier = Modifier.weight(0.88f))
                                    }
                                    HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFCBD5E1))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color.White)
                                            .padding(horizontal = 8.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1.8f).padding(end = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.5.dp)
                                        ) {
                                            Text(
                                                text = ProductSpecUtils.stripSpecSuffix(voucher.productName),
                                                fontSize = 11.5.sp,
                                                lineHeight = 14.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = DeepNavy
                                            )
                                            if (ramRomLine.isNotBlank()) {
                                                Text(
                                                    text = ramRomLine,
                                                    fontSize = 9.5.sp,
                                                    lineHeight = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = PrimaryBlue
                                                )
                                            }
                                            if (effectiveColorStock.isNotEmpty() || colorList.isNotEmpty()) {
                                                HorizontalDivider(
                                                    thickness = 0.6.dp,
                                                    color = Color(0xFFE2E8F0),
                                                    modifier = Modifier.padding(vertical = 2.dp)
                                                )
                                                if (effectiveColorStock.isNotEmpty()) {
                                                    effectiveColorStock.forEach { (cName, cQty) ->
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(7.dp)
                                                                    .clip(CircleShape)
                                                                    .background(resolveColorSwatch(cName))
                                                                    .border(0.5.dp, Color(0xFF94A3B8), CircleShape)
                                                            )
                                                            Text(
                                                                text = if (isBn) "$cName — $cQty পিস" else "$cName — $cQty pcs",
                                                                fontSize = 9.5.sp,
                                                                lineHeight = 12.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = DeepNavy
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    Text(
                                                        text = (if (isBn) "কালার: " else "Color: ") + colorList.joinToString(", "),
                                                        fontSize = 9.5.sp,
                                                        lineHeight = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = SecondaryTextSlate
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "$qtyStr ${voucher.unit}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = SuccessGreen,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.weight(0.65f)
                                        )
                                        Text(
                                            text = CurrencyFormatter.bdt(rateShown),
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SecondaryTextSlate,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.weight(0.82f)
                                        )
                                        Text(
                                            text = CurrencyFormatter.bdt(lineTotalShown),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = DeepNavy,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.weight(0.88f)
                                        )
                                    }
                                }

                                // Compact Price & Total Summary Box
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color(0xFFF8FAFC))
                                        .border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(7.dp))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.5.dp)
                                ) {
                                    if (showPurchaseCost) {
                                        VoucherMetricRow(
                                            label = if (isBn) "একক ক্রয়মূল্য" else "Unit Cost Price",
                                            value = CurrencyFormatter.bdt(voucher.unitPurchasePrice)
                                        )
                                    }
                                    VoucherMetricRow(
                                        label = if (isBn) "একক বিক্রয়মূল্য" else "Unit Selling Price",
                                        value = CurrencyFormatter.bdt(voucher.unitSellingPrice)
                                    )
                                    HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 0.8.dp, modifier = Modifier.padding(vertical = 2.dp))
                                    if (showPurchaseCost) {
                                        VoucherMetricRow(
                                            label = if (isBn) "মোট ক্রয় মূল্য (ভাউচার মোট)" else "Total Entry Cost",
                                            value = CurrencyFormatter.bdt(voucher.totalCostValue),
                                            valueColor = PrimaryBlue,
                                            bold = true,
                                            large = true
                                        )
                                    }
                                    VoucherMetricRow(
                                        label = if (isBn) "মোট বিক্রয় মূল্যমান" else "Total Retail Value",
                                        value = CurrencyFormatter.bdt(voucher.totalSellingValue),
                                        valueColor = SuccessGreen,
                                        bold = true,
                                        large = !showPurchaseCost
                                    )
                                }

                                // Compact Note Strip
                                if (cleanNote.isNotBlank()) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFFF8FAFC),
                                        border = BorderStroke(0.7.dp, Color(0xFFE2E8F0))
                                    ) {
                                        Text(
                                            text = "${if (isBn) "নোট" else "Note"}: $cleanNote",
                                            fontSize = 9.5.sp,
                                            lineHeight = 13.sp,
                                            color = SecondaryTextSlate,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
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
}

@Composable
private fun VoucherMetricRow(
    label: String,
    value: String,
    valueColor: Color = DeepNavy,
    bold: Boolean = false,
    large: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = if (large) 11.sp else 10.sp,
            color = if (bold) DeepNavy else SecondaryTextSlate,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = if (large) 12.5.sp else 10.5.sp,
            color = valueColor,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold,
            textAlign = TextAlign.End
        )
    }
}

fun buildUnifiedStockVouchers(
    state: HisabNexaUiState,
    isBn: Boolean
): List<StockEntryVoucherDto> {
    val explicit = state.stockVouchers.distinctBy { it.id }
    val uniqueProducts = state.products
        .distinctBy { it.id }
        .filterNot {
            it.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true) ||
                it.status.equals("inactive", ignoreCase = true)
        }
    val realProdIds = uniqueProducts.map { it.id }.toSet()
    val allMovements = state.stockMovements.distinctBy { it.id }
    val uniqueMovements = allMovements.filter { it.productId in realProdIds }
    val carrierMovements = allMovements.filter { it.productId !in realProdIds }
    val prodById = uniqueProducts.associateBy { it.id }
    val allProdById = state.products.associateBy { it.id }
    val uniquePurchases = state.purchases.distinctBy { it.id }
    val uniqueSales = state.sales.distinctBy { it.id }
    val uniqueInvoices = state.invoices.distinctBy { it.id }

    val latestVoucherCostByProdId = StockSyncUtils.latestVoucherUnitCostByProduct(explicit, state.deletedVoucherIds)
    val coveredProductInitials = explicit
        .filter { it.entryType == "new_product" }
        .map { it.productId }
        .toSet()
    val coveredMoveKeys = explicit.map {
        "${it.productId}|${DateUtils.localDateKey(it.createdAt)}|${kotlin.math.round(it.quantity * 1000.0).toLong()}"
    }.toSet()

    val backfilledMovements = uniqueMovements
        .filter { mv ->
            val tLower = mv.movementType.lowercase()
            val signedDelta = StockSyncUtils.signedMovementDelta(mv)
            (tLower == "stock_in" || tLower == "purchase" || tLower == "adjustment") &&
                signedDelta > 0.001 &&
                "${mv.productId}|${DateUtils.localDateKey(mv.createdAt)}|${kotlin.math.round(signedDelta * 1000.0).toLong()}" !in coveredMoveKeys
        }
        .map { mv ->
            val prod = prodById[mv.productId]
            val signedDelta = StockSyncUtils.signedMovementDelta(mv)
            val unitCost = prod?.purchasePrice?.takeIf { it > 0.0 }
                ?: latestVoucherCostByProdId[mv.productId]
                ?: 0.0
            val unitSell = prod?.sellingPrice ?: 0.0
            StockEntryVoucherDto(
                id = "synth-mv-${mv.id}",
                voucherNumber = "STK-${mv.id.takeLast(6).uppercase()}",
                businessId = mv.businessId,
                productId = mv.productId,
                productName = prod?.name ?: "Product",
                categoryName = prod?.categoryName ?: "General",
                unit = prod?.unit ?: "Pcs",
                entryType = mv.movementType,
                quantity = signedDelta,
                unitPurchasePrice = unitCost,
                unitSellingPrice = unitSell,
                totalCostValue = CurrencyFormatter.round2(signedDelta * unitCost),
                totalSellingValue = CurrencyFormatter.round2(signedDelta * unitSell),
                supplierOrSource = "",
                note = ProductSpecUtils.mergeDescriptionSpecs(mv.note, prod?.description.orEmpty()),
                createdAt = mv.createdAt
            )
        }

    val movementNetByProd = uniqueMovements
        .filter { "synth-mv-${it.id}" !in state.deletedVoucherIds }
        .groupBy { it.productId }
        .mapValues { (_, list) -> list.sumOf { StockSyncUtils.signedMovementDelta(it) } }
    val backfilledProducts = uniqueProducts
        .filter { it.id !in coveredProductInitials }
        .mapNotNull { prod ->
            val netMoves = movementNetByProd[prod.id] ?: 0.0
            val initialQty = prod.stockQuantity - netMoves
            if (initialQty <= 0.001) return@mapNotNull null
            val unitCost = prod.purchasePrice?.takeIf { it > 0.0 }
                ?: latestVoucherCostByProdId[prod.id]
                ?: 0.0
            StockEntryVoucherDto(
                id = "synth-prod-${prod.id}",
                voucherNumber = "STK-${prod.sku.removePrefix("SKU-").takeLast(6).ifBlank { prod.id.takeLast(6).uppercase() }}",
                businessId = prod.businessId,
                productId = prod.id,
                productName = prod.name,
                categoryName = prod.categoryName,
                unit = prod.unit,
                entryType = "new_product",
                quantity = initialQty,
                unitPurchasePrice = unitCost,
                unitSellingPrice = prod.sellingPrice,
                totalCostValue = CurrencyFormatter.round2(initialQty * unitCost),
                totalSellingValue = CurrencyFormatter.round2(initialQty * prod.sellingPrice),
                supplierOrSource = "",
                note = prod.description.ifBlank { if (isBn) "প্রাথমিক স্টক এন্ট্রি" else "Initial stock entry" },
                createdAt = prod.createdAt?.takeIf { it.isNotBlank() } ?: prod.updatedAt
            )
        }

    val baseVouchers = explicit + backfilledMovements + backfilledProducts
    val coveredInvoiceRefs = baseVouchers
        .flatMap { listOf(it.supplierOrSource, it.note) }
        .joinToString(" ")
        .lowercase()
    val coveredNameDateQtyKeys = baseVouchers.map { v ->
        val clean = ProductSpecUtils.stripSpecSuffix(v.productName).trim().lowercase()
        "$clean|${DateUtils.localDateKey(v.createdAt)}|${kotlin.math.round(v.quantity * 1000.0).toLong()}"
    }.toMutableSet()

    // Backfill inbound stock movements logged on carrier / inactive products (e.g. Web manual sales)
    val carrierInboundVouchers = carrierMovements.mapNotNull { mv ->
        val tLower = mv.movementType.lowercase()
        val signedDelta = StockSyncUtils.signedMovementDelta(mv)
        if ((tLower != "stock_in" && tLower != "purchase" && tLower != "adjustment") || signedDelta <= 0.001) {
            return@mapNotNull null
        }
        val prodName = com.example.core.util.InvoiceSyncUtils.extractProductNameFromNote(mv.note)
        if (prodName.isBlank() || com.example.core.util.InvoiceSyncUtils.isGenericProductName(prodName)) {
            return@mapNotNull null
        }
        val key = "${ProductSpecUtils.stripSpecSuffix(prodName).trim().lowercase()}|${DateUtils.localDateKey(mv.createdAt)}|${kotlin.math.round(signedDelta * 1000.0).toLong()}"
        if (!coveredNameDateQtyKeys.add(key)) return@mapNotNull null
        val matchedProd = allProdById[mv.productId]
        val inferredCategory = resolveDisplayCategoryName(
            categoryName = matchedProd?.categoryName.orEmpty(),
            productName = prodName,
            description = mv.note,
            isBn = isBn
        )
        StockEntryVoucherDto(
            id = "synth-cmv-${mv.id}",
            voucherNumber = "STK-MS-${mv.id.takeLast(6).uppercase()}",
            businessId = mv.businessId,
            productId = mv.productId,
            productName = prodName,
            categoryName = inferredCategory,
            unit = matchedProd?.unit ?: "Pcs",
            entryType = "purchase",
            quantity = signedDelta,
            unitPurchasePrice = matchedProd?.purchasePrice?.takeIf { it > 0.0 } ?: 0.0,
            unitSellingPrice = matchedProd?.sellingPrice ?: 0.0,
            totalCostValue = CurrencyFormatter.round2(signedDelta * (matchedProd?.purchasePrice ?: 0.0)),
            totalSellingValue = CurrencyFormatter.round2(signedDelta * (matchedProd?.sellingPrice ?: 0.0)),
            supplierOrSource = if (isBn) "ম্যানুয়াল বিক্রি" else "Manual Sale",
            note = mv.note,
            createdAt = mv.createdAt
        )
    }

    // Backfill Web manual sales that have no explicit stock voucher or inbound movement
    val invBySaleId = uniqueInvoices.filter { it.saleId.isNotBlank() }.associateBy { it.saleId }
    val invByNo = uniqueInvoices.filter { it.invoiceNumber.isNotBlank() }.associateBy { it.invoiceNumber.trim().lowercase() }
    val carrierSaleDates = carrierMovements
        .filter { it.movementType.equals("sale", ignoreCase = true) }
        .groupBy { DateUtils.localDateKey(it.createdAt) }
    val manualPurchasesByDate = uniquePurchases
        .filter {
            com.example.core.util.InvoiceSyncUtils.isManualSaleText(it.supplierName) ||
                com.example.core.util.InvoiceSyncUtils.isManualSaleText(it.notes)
        }
        .groupBy { DateUtils.localDateKey(it.createdAt) }
    val realProdCleanNames = uniqueProducts.map { ProductSpecUtils.stripSpecSuffix(it.name).trim().lowercase() }.toSet()

    val manualSaleVouchers = mutableListOf<StockEntryVoucherDto>()
    uniqueSales.forEach { sale ->
        val invNo = sale.invoiceNumber.trim()
        val invNoLower = invNo.lowercase()
        if (invNoLower.isNotBlank() && coveredInvoiceRefs.contains(invNoLower)) return@forEach
        val inv = invBySaleId[sale.id] ?: invByNo[invNoLower]
        val dateKey = DateUtils.localDateKey(sale.createdAt)
        val matchedCarrierMv = carrierSaleDates[dateKey].orEmpty().firstOrNull { mv ->
            invNo.isNotBlank() && mv.note.contains(invNo, ignoreCase = true)
        }
        val matchedManualPurchase = manualPurchasesByDate[dateKey].orEmpty().firstOrNull { pur ->
            (invNo.isNotBlank() && pur.notes.contains(invNo, ignoreCase = true)) ||
                (sale.costOfGoodsSold != null && sale.costOfGoodsSold > 0.0 && kotlin.math.abs(pur.grandTotal - sale.costOfGoodsSold) < 1.0)
        }
        val lines = inv?.itemsSnapshot.orEmpty()
        val isExplicitManualSale = matchedCarrierMv != null ||
            matchedManualPurchase != null ||
            com.example.core.util.InvoiceSyncUtils.isManualSaleText(sale.notes) ||
            (invNo.isNotBlank() && allMovements.any { it.note.contains(invNo, ignoreCase = true) && com.example.core.util.InvoiceSyncUtils.isManualSaleText(it.note) }) ||
            lines.any {
                val clean = ProductSpecUtils.stripSpecSuffix(it.productName).trim().lowercase()
                com.example.core.util.InvoiceSyncUtils.isManualSaleText(it.productName) ||
                    (clean.isNotBlank() && clean !in realProdCleanNames && !com.example.core.util.InvoiceSyncUtils.isGenericProductName(it.productName))
            }
        if (!isExplicitManualSale) return@forEach

        val hasNonRealProductLine = lines.isNotEmpty()
        if (hasNonRealProductLine) {
            val totalQty = lines.sumOf { it.quantity.coerceAtLeast(1.0) }.coerceAtLeast(1.0)
            lines.forEachIndexed { idx, line ->
                val resolvedName = com.example.core.util.InvoiceSyncUtils.resolveLineProductName(
                    rawName = line.productName,
                    productById = allProdById,
                    saleNotes = sale.notes,
                    invoiceNumber = invNo,
                    saleDateKey = dateKey,
                    stockMovements = allMovements,
                    purchases = uniquePurchases,
                    fallbackLabel = ""
                )
                if (resolvedName.isBlank() || com.example.core.util.InvoiceSyncUtils.isGenericProductName(resolvedName)) {
                    return@forEachIndexed
                }
                val cleanKeyName = ProductSpecUtils.stripSpecSuffix(resolvedName).trim().lowercase()
                // Skip regular stocked product lines unless this sale is strictly tied to a carrier/manual purchase
                if (matchedCarrierMv == null && matchedManualPurchase == null && !com.example.core.util.InvoiceSyncUtils.isManualSaleText(sale.notes) && cleanKeyName in realProdCleanNames) {
                    return@forEachIndexed
                }
                val qty = line.quantity.coerceAtLeast(1.0)
                val dedupKey = "$cleanKeyName|$dateKey|${kotlin.math.round(qty * 1000.0).toLong()}"
                if (!coveredNameDateQtyKeys.add(dedupKey)) return@forEachIndexed

                val lineSell = if (line.lineTotal > 0.0) line.lineTotal else (line.unitPrice * qty).coerceAtLeast(0.0)
                val estUnitCost = when {
                    matchedManualPurchase != null && matchedManualPurchase.grandTotal > 0.0 -> matchedManualPurchase.grandTotal / totalQty
                    sale.costOfGoodsSold != null && sale.costOfGoodsSold > 0.0 -> sale.costOfGoodsSold / totalQty
                    else -> 0.0
                }
                val inferredCat = resolveDisplayCategoryName(
                    categoryName = "",
                    productName = resolvedName,
                    description = sale.notes,
                    isBn = isBn
                )
                val noteSpec = listOfNotNull(
                    resolvedName.takeIf { it.contains("|") || it.contains("(") },
                    matchedManualPurchase?.notes?.takeIf { it.isNotBlank() },
                    sale.notes.takeIf { it.isNotBlank() }
                ).joinToString(" | ")
                manualSaleVouchers += StockEntryVoucherDto(
                    id = "synth-ms-${sale.id}-$idx",
                    voucherNumber = "STK-MS-${invNo.takeLast(6).ifBlank { sale.id.takeLast(6) }.uppercase()}",
                    businessId = sale.businessId,
                    productId = matchedCarrierMv?.productId.orEmpty(),
                    productName = resolvedName,
                    categoryName = inferredCat,
                    unit = line.unit.ifBlank { "Pcs" },
                    entryType = "purchase",
                    quantity = qty,
                    unitPurchasePrice = CurrencyFormatter.round2(estUnitCost),
                    unitSellingPrice = CurrencyFormatter.round2(if (line.unitPrice > 0.0) line.unitPrice else lineSell / qty),
                    totalCostValue = CurrencyFormatter.round2(estUnitCost * qty),
                    totalSellingValue = CurrencyFormatter.round2(lineSell),
                    supplierOrSource = if (isBn) "ম্যানুয়াল বিক্রি ($invNo)" else "Manual Sale ($invNo)",
                    note = noteSpec,
                    createdAt = sale.createdAt
                )
            }
        } else {
            val resolvedName = com.example.core.util.InvoiceSyncUtils.resolveLineProductName(
                rawName = "",
                productById = allProdById,
                saleNotes = sale.notes,
                invoiceNumber = invNo,
                saleDateKey = dateKey,
                stockMovements = allMovements,
                purchases = uniquePurchases,
                fallbackLabel = ""
            )
            if (resolvedName.isBlank() || com.example.core.util.InvoiceSyncUtils.isGenericProductName(resolvedName)) {
                return@forEach
            }
            val cleanKeyName = ProductSpecUtils.stripSpecSuffix(resolvedName).trim().lowercase()
            val dedupKey = "$cleanKeyName|$dateKey|1000"
            if (!coveredNameDateQtyKeys.add(dedupKey)) return@forEach
            val estCost = when {
                matchedManualPurchase != null && matchedManualPurchase.grandTotal > 0.0 -> matchedManualPurchase.grandTotal
                sale.costOfGoodsSold != null && sale.costOfGoodsSold > 0.0 -> sale.costOfGoodsSold
                else -> 0.0
            }
            manualSaleVouchers += StockEntryVoucherDto(
                id = "synth-ms-${sale.id}",
                voucherNumber = "STK-MS-${invNo.takeLast(6).ifBlank { sale.id.takeLast(6) }.uppercase()}",
                businessId = sale.businessId,
                productId = matchedCarrierMv?.productId.orEmpty(),
                productName = resolvedName,
                categoryName = resolveDisplayCategoryName(
                    categoryName = "",
                    productName = resolvedName,
                    description = sale.notes,
                    isBn = isBn
                ),
                unit = "Pcs",
                entryType = "purchase",
                quantity = 1.0,
                unitPurchasePrice = CurrencyFormatter.round2(estCost),
                unitSellingPrice = CurrencyFormatter.round2(sale.grandTotal),
                totalCostValue = CurrencyFormatter.round2(estCost),
                totalSellingValue = CurrencyFormatter.round2(sale.grandTotal),
                supplierOrSource = if (isBn) "ম্যানুয়াল বিক্রি ($invNo)" else "Manual Sale ($invNo)",
                note = sale.notes.ifBlank { matchedManualPurchase?.notes.orEmpty() },
                createdAt = sale.createdAt
            )
        }
    }

    return (baseVouchers + carrierInboundVouchers + manualSaleVouchers)
        .filterNot { it.id in state.deletedVoucherIds }
        .distinctBy { it.id }
        .sortedByDescending { it.createdAt.orEmpty() }
}
