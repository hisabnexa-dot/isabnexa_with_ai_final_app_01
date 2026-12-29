package com.example.ui.screens.finance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.export.ExportShareHelper
import com.example.core.model.InvoiceDto
import com.example.core.model.InvoiceLineItemDto
import com.example.core.model.ProductDto
import com.example.core.model.SaleItemDto
import com.example.core.model.StockEntryVoucherDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.InvoiceSyncUtils
import com.example.core.util.L10n
import com.example.core.util.ProductSpecUtils
import com.example.ui.components.*
import com.example.ui.screens.inventory.AddProductDialog
import com.example.ui.screens.inventory.FullScreenStockVoucherDialog
import com.example.ui.screens.inventory.ProductColorSwatchFlow
import com.example.ui.screens.inventory.buildUnifiedStockVouchers
import com.example.ui.screens.inventory.parseProductColors
import com.example.ui.screens.inventory.resolveVoucherSpec
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun InvoicesScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn",
    initialTab: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)
    val showPurchaseCost = state.capabilities.canViewPurchasePrice

    // 0 = বিক্রির ইনভয়েস (Sales Invoices), 1 = স্টকের ইনভয়েস (Stock Invoices)
    var invoiceTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var query by remember { mutableStateOf("") }
    var filterByDate by remember { mutableStateOf(false) }
    var filterDateKey by remember(state.selectedDateKey) { mutableStateOf(state.selectedDateKey) }
    var showDatePicker by remember { mutableStateOf(false) }
    var previewInvoice by remember { mutableStateOf<InvoiceDto?>(null) }
    var editingInvoice by remember { mutableStateOf<InvoiceDto?>(null) }
    var previewStockVoucher by remember { mutableStateOf<StockEntryVoucherDto?>(null) }
    var editingStockProduct by remember { mutableStateOf<ProductDto?>(null) }
    var returnSaleInvoice by remember { mutableStateOf<InvoiceDto?>(null) }

    val allStockVouchers = remember(
        state.stockVouchers,
        state.stockMovements,
        state.products,
        state.purchases,
        state.sales,
        state.invoices,
        state.deletedVoucherIds,
        showPurchaseCost,
        isBn
    ) {
        buildUnifiedStockVouchers(state = state, isBn = isBn)
    }

    var saleItemsBySaleId by remember { mutableStateOf<Map<String, List<SaleItemDto>>>(emptyMap()) }
    val saleIdsNeedingItems = remember(state.invoices, state.sales) {
        val invBySaleId = state.invoices.filter { it.saleId.isNotBlank() }.associateBy { it.saleId }
        val invByNo = state.invoices.filter { it.invoiceNumber.isNotBlank() }.associateBy { it.invoiceNumber.trim().lowercase() }
        val missingFromSales = state.sales
            .filter { s ->
                val matchedInv = invBySaleId[s.id] ?: invByNo[s.invoiceNumber.trim().lowercase()]
                InvoiceSyncUtils.needsProductNameFetch(matchedInv, s)
            }
            .map { it.id }
        val emptyOrGenericInvSaleIds = state.invoices
            .filter { InvoiceSyncUtils.needsProductNameFetch(it) }
            .map { it.saleId }
        (missingFromSales + emptyOrGenericInvSaleIds).distinct()
    }
    LaunchedEffect(saleIdsNeedingItems) {
        val toFetch = saleIdsNeedingItems.filter { it !in saleItemsBySaleId }
        if (toFetch.isNotEmpty()) {
            val fetched = runCatching { vm.fetchSaleItemsForSales(toFetch) }.getOrDefault(emptyList())
            if (fetched.isNotEmpty()) {
                saleItemsBySaleId = saleItemsBySaleId + fetched.groupBy { it.saleId }
            }
        }
    }

    val allSalesInvoices = remember(
        state.invoices,
        state.sales,
        state.activeBusiness,
        state.products,
        state.stockMovements,
        state.purchases,
        saleItemsBySaleId,
        isBn,
        t.brandShort
    ) {
        InvoiceSyncUtils.buildUnifiedSalesInvoices(
            invoices = state.invoices,
            sales = state.sales,
            business = state.activeBusiness,
            isBn = isBn,
            fallbackBrandName = t.brandShort,
            saleItemsBySaleId = saleItemsBySaleId,
            products = state.products,
            stockMovements = state.stockMovements,
            purchases = state.purchases
        )
    }

    val filteredSalesInvoices = remember(allSalesInvoices, query, filterByDate, filterDateKey) {
        allSalesInvoices.filter { inv ->
            val matchesDate = !filterByDate || DateUtils.isSameLocalDate(inv.issuedAt, filterDateKey)
            val matchesQuery = query.isBlank() ||
                inv.invoiceNumber.contains(query, true) ||
                inv.customerName.contains(query, true) ||
                inv.customerPhone.contains(query, true) ||
                inv.itemsSnapshot.any { it.productName.contains(query, true) }
            matchesDate && matchesQuery
        }
    }

    val filteredStockVouchers = remember(allStockVouchers, query, filterByDate, filterDateKey) {
        allStockVouchers.filter { v ->
            val matchesDate = !filterByDate || DateUtils.isSameLocalDate(v.createdAt, filterDateKey)
            val matchesQuery = query.isBlank() ||
                v.voucherNumber.contains(query, true) ||
                v.productName.contains(query, true) ||
                v.categoryName.contains(query, true) ||
                v.supplierOrSource.contains(query, true)
            matchesDate && matchesQuery
        }.distinctBy { it.id }
    }

    val salesTotal = remember(filteredSalesInvoices) { filteredSalesInvoices.sumOf { it.grandTotal } }
    val salesDue = remember(filteredSalesInvoices) { filteredSalesInvoices.sumOf { it.dueAmount } }
    val stockTotalValue = remember(filteredStockVouchers, showPurchaseCost) {
        filteredStockVouchers.sumOf { v ->
            if (showPurchaseCost && v.totalCostValue > 0.0) v.totalCostValue else v.totalSellingValue
        }
    }
    val stockTotalUnits = remember(filteredStockVouchers) { filteredStockVouchers.sumOf { it.quantity } }

    val salesListState = rememberLazyListState()
    val stockListState = rememberLazyListState()
    var visibleSalesCount by remember(query, filterByDate, filterDateKey) { mutableIntStateOf(30) }
    var visibleStockCount by remember(query, filterByDate, filterDateKey) { mutableIntStateOf(30) }
    val pagedSalesInvoices = remember(filteredSalesInvoices, visibleSalesCount) {
        filteredSalesInvoices.take(visibleSalesCount)
    }
    val pagedStockVouchers = remember(filteredStockVouchers, visibleStockCount) {
        filteredStockVouchers.take(visibleStockCount)
    }
    val hasMoreLocalSales = filteredSalesInvoices.size > visibleSalesCount
    val hasMoreLocalStock = filteredStockVouchers.size > visibleStockCount

    val shouldLoadMoreSales by remember {
        derivedStateOf {
            val info = salesListState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMoreSales, hasMoreLocalSales, state.hasMoreInvoices, state.isLoadingMoreInvoices, invoiceTab) {
        if (invoiceTab == 0 && shouldLoadMoreSales) {
            if (hasMoreLocalSales) {
                visibleSalesCount += 30
            } else if (state.hasMoreInvoices && !state.isLoadingMoreInvoices) {
                vm.loadMoreInvoices()
            }
        }
    }

    val shouldLoadMoreStock by remember {
        derivedStateOf {
            val info = stockListState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMoreStock, hasMoreLocalStock, state.hasMoreMovements, state.isLoadingMoreMovements, invoiceTab) {
        if (invoiceTab == 1 && shouldLoadMoreStock) {
            if (hasMoreLocalStock) {
                visibleStockCount += 30
            } else if (state.hasMoreMovements && !state.isLoadingMoreMovements) {
                vm.loadMoreStockMovements()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        // Compact header title ("ইনভয়েস সমূহ")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isBn) "ইনভয়েস সমূহ" else t.invoices,
                style = MaterialTheme.typography.titleMedium,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = CurrencyFormatter.bdt(if (invoiceTab == 0) salesTotal else stockTotalValue),
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (invoiceTab == 0) PrimaryBlue else Color(0xFF047857)
            )
        }
        Spacer(modifier = Modifier.height(7.dp))

        // Compact Tab Cards: 1) বিক্রির ইনভয়েস, 2) স্টকের ইনভয়েস
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val salesSelected = invoiceTab == 0
            Surface(
                onClick = { invoiceTab = 0 },
                shape = RoundedCornerShape(12.dp),
                shadowElevation = if (salesSelected) 3.dp else 0.dp,
                border = BorderStroke(
                    width = if (salesSelected) 0.dp else 1.dp,
                    color = if (salesSelected) Color.Transparent else Color(0xFFCBD5E1)
                ),
                color = if (salesSelected) PrimaryBlue else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 52.dp)
                    .testTag("invoice_tab_sales")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = if (salesSelected) Color.White else PrimaryBlue,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isBn) "বিক্রির ইনভয়েস" else "Sales Invoices",
                            color = if (salesSelected) Color.White else DeepNavy,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${filteredSalesInvoices.size} ${if (isBn) "টি" else "items"} • ${CurrencyFormatter.bdt(salesTotal)}",
                        color = if (salesSelected) Color.White.copy(alpha = 0.9f) else PrimaryBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val stockSelected = invoiceTab == 1
            Surface(
                onClick = { invoiceTab = 1 },
                shape = RoundedCornerShape(12.dp),
                shadowElevation = if (stockSelected) 3.dp else 0.dp,
                border = BorderStroke(
                    width = if (stockSelected) 0.dp else 1.dp,
                    color = if (stockSelected) Color.Transparent else Color(0xFFCBD5E1)
                ),
                color = if (stockSelected) Color(0xFF047857) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 52.dp)
                    .testTag("invoice_tab_stock")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Inventory2,
                            contentDescription = null,
                            tint = if (stockSelected) Color.White else Color(0xFF047857),
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isBn) "স্টকের ইনভয়েস" else "Stock Invoices",
                            color = if (stockSelected) Color.White else DeepNavy,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${filteredStockVouchers.size} ${if (isBn) "টি" else "items"} • ${CurrencyFormatter.bdt(stockTotalValue)}",
                        color = if (stockSelected) Color.White.copy(alpha = 0.9f) else Color(0xFF047857),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        // Compact Date Filter Bar (All / By Date + compact < Date > row)
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, BorderLight),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { filterByDate = false },
                        shape = RoundedCornerShape(8.dp),
                        color = if (!filterByDate) PrimaryBlue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, if (!filterByDate) PrimaryBlue else BorderLight),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(30.dp)
                            .testTag("invoices_all_dates_chip")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isBn) "সব ইনভয়েস" else "All Dates",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!filterByDate) PrimaryBlue else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Surface(
                        onClick = { filterByDate = true },
                        shape = RoundedCornerShape(8.dp),
                        color = if (filterByDate) PrimaryBlue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, if (filterByDate) PrimaryBlue else BorderLight),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(30.dp)
                            .testTag("invoices_by_date_chip")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isBn) "তারিখ অনুযায়ী" else "By Date",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (filterByDate) PrimaryBlue else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (filterByDate && filterDateKey != DateUtils.todayKey()) {
                        Surface(
                            onClick = { filterDateKey = DateUtils.todayKey() },
                            shape = RoundedCornerShape(8.dp),
                            color = PrimaryBlue.copy(alpha = 0.10f),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(28.dp)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(t.today, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            filterDateKey = DateUtils.shiftDate(filterDateKey, -1)
                            filterByDate = true
                        }
                    ) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = t.back, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showDatePicker = true }
                            .padding(vertical = 4.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = t.date, tint = PrimaryBlue, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = DateUtils.displayDate(filterDateKey, languageCode),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (filterByDate) PrimaryBlue else SecondaryTextSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            filterDateKey = DateUtils.shiftDate(filterDateKey, 1)
                            filterByDate = true
                        }
                    ) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = t.next, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        // Slightly smaller compact Search Bar
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, BorderLight),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = SecondaryTextSlate,
                    modifier = Modifier.size(18.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = t.search,
                            fontSize = 13.5.sp,
                            color = SecondaryTextSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(PrimaryBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invoices_search_input")
                    )
                }
                if (query.isNotBlank()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(
                            Icons.Rounded.Clear,
                            contentDescription = t.close,
                            tint = SecondaryTextSlate,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(7.dp))

        if (invoiceTab == 0) {
            if (filteredSalesInvoices.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(PrimaryBlue.copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${if (isBn) "মোট বিক্রি বিল" else "Total Sales"}: ${CurrencyFormatter.bdt(salesTotal)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                    Text(
                        "${t.due}: ${CurrencyFormatter.bdt(salesDue)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (salesDue > 0) ErrorRed else SuccessGreen
                    )
                }
                Spacer(modifier = Modifier.height(7.dp))
            }

            if (filteredSalesInvoices.isEmpty()) {
                EmptyStateView(
                    if (isBn) "বিক্রির ইনভয়েস" else t.invoices,
                    if (filterByDate) {
                        if (isBn) "এই তারিখে কোনো বিক্রির ইনভয়েস পাওয়া যায়নি।"
                        else "No sales invoices found on this date."
                    } else {
                        if (isBn) "নতুন বিক্রি সম্পন্ন করলে অটোমেটিক বিক্রির ইনভয়েস তৈরি হবে।"
                        else "Complete a sale to automatically generate sales invoices."
                    }
                )
            } else {
                LazyColumn(state = salesListState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(pagedSalesInvoices, key = { it.id }) { inv ->
                        val resolvedLines = remember(inv.itemsSnapshot, state.products, isBn) {
                            inv.itemsSnapshot.map { line ->
                                resolveInvoiceLineDisplaySpec(line, state.products, isBn)
                            }
                        }
                        val productNames = remember(resolvedLines) {
                            resolvedLines
                                .map { it.cleanName.trim() }
                                .filter { it.isNotEmpty() }
                                .distinct()
                        }
                        val productTitle = when {
                            productNames.isEmpty() -> inv.customerName.ifBlank { inv.invoiceNumber }
                            productNames.size <= 2 -> productNames.joinToString(", ")
                            else -> "${productNames.take(2).joinToString(", ")} +${productNames.size - 2}"
                        }
                        val firstRamRomLine = remember(resolvedLines) {
                            resolvedLines.firstOrNull { it.ramRomLine.isNotBlank() }?.ramRomLine.orEmpty()
                        }
                        val combinedColorStock = remember(resolvedLines) {
                            val map = linkedMapOf<String, Int>()
                            val canonLabels = mutableMapOf<String, String>()
                            resolvedLines.forEach { lineSpec ->
                                lineSpec.colorStock.forEach { (cName, cQty) ->
                                    val alias = ProductSpecUtils.canonicalColorAliasKey(cName)
                                    val label = canonLabels.getOrPut(alias) { cName }
                                    map[label] = (map[label] ?: 0) + cQty
                                }
                            }
                            map
                        }
                        val combinedColors = remember(resolvedLines, combinedColorStock) {
                            (resolvedLines.flatMap { it.colors } + combinedColorStock.keys.toList())
                                .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
                        }
                        val customerMeta = buildString {
                            if (inv.customerName.isNotBlank()) append(inv.customerName)
                            if (inv.customerPhone.isNotBlank()) {
                                if (isNotEmpty()) append(" ")
                                append("(${inv.customerPhone})")
                            }
                            if (isNotEmpty()) append(" • ")
                            append(DateUtils.shortDate(inv.issuedAt))
                        }
                        HisabNexaCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            onClick = { previewInvoice = inv }
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.5.dp)
                                    ) {
                                        // Clean Product Name FIRST (no brackets)
                                        Text(
                                            text = productTitle,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = DeepNavy,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (firstRamRomLine.isNotBlank()) {
                                            Text(
                                                text = firstRamRomLine,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PrimaryBlue,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        // Customer & Date
                                        Text(
                                            text = customerMeta,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        // Payment badge + item count
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            PaymentMethodBadge(method = inv.paymentMethod, isBn = isBn)
                                            Text(
                                                text = "${inv.itemsSnapshot.size} ${if (isBn) "আইটেম" else "items"}",
                                                fontSize = 10.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            CurrencyFormatter.bdt(inv.grandTotal),
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PrimaryBlue
                                        )
                                        if (inv.dueAmount > 0) {
                                            Text("${t.due}: ${CurrencyFormatter.bdt(inv.dueAmount)}", fontSize = 10.5.sp, color = ErrorRed, fontWeight = FontWeight.Bold)
                                        } else {
                                            Text(t.paid, fontSize = 10.5.sp, color = SuccessGreen, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                if (combinedColorStock.isNotEmpty() || combinedColors.isNotEmpty()) {
                                    HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFE2E8F0))
                                    ProductColorSwatchFlow(
                                        colors = combinedColors,
                                        colorStock = combinedColorStock,
                                        isBn = isBn
                                    )
                                }

                                HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFE2E8F0))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = inv.invoiceNumber,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = SecondaryTextSlate,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        onClick = { previewInvoice = inv },
                                        shape = RoundedCornerShape(8.dp),
                                        color = PrimaryBlue.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("view_sales_invoice_btn_${inv.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Visibility,
                                                contentDescription = if (isBn) "ভিউ" else "View",
                                                tint = PrimaryBlue,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = if (isBn) "ভিউ" else "View",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = PrimaryBlue
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.isLoadingMoreInvoices || hasMoreLocalSales) {
                        item(key = "sales_inv_loading_more") {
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
                    } else if (filteredSalesInvoices.size > 10) {
                        item(key = "sales_inv_end_footer") {
                            Text(
                                text = if (isBn) "সব বিক্রির ইনভয়েস দেখানো হয়েছে (${filteredSalesInvoices.size}টি)" else "All invoices loaded (${filteredSalesInvoices.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = SecondaryTextSlate,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
        } else {
            if (filteredStockVouchers.isNotEmpty()) {
                val unitsStr = if (stockTotalUnits % 1.0 == 0.0) stockTotalUnits.toInt().toString() else stockTotalUnits.toString()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF047857).copy(alpha = 0.1f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${if (isBn) "মোট স্টক মূল্য" else "Stock Value"}: ${CurrencyFormatter.bdt(stockTotalValue)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF065F46)
                    )
                    Text(
                        "${if (isBn) "মোট পরিমাণ" else "Units"}: $unitsStr",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                }
                Spacer(modifier = Modifier.height(7.dp))
            }

            if (filteredStockVouchers.isEmpty()) {
                EmptyStateView(
                    if (isBn) "স্টকের ইনভয়েস" else "Stock Invoices",
                    if (filterByDate) {
                        if (isBn) "এই তারিখে কোনো স্টকের ইনভয়েস পাওয়া যায়নি।"
                        else "No stock invoices found on this date."
                    } else {
                        if (isBn) "নতুন পণ্য বা স্টক এন্ট্রি করলে অটোমেটিক স্টক ইনভয়েস তৈরি হবে।"
                        else "Add a product or stock entry to automatically generate stock invoices."
                    }
                )
            } else {
                LazyColumn(state = stockListState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(pagedStockVouchers, key = { it.id }) { voucher ->
                        val matchedProd = remember(state.products, voucher.productId) {
                            state.products.firstOrNull { it.id == voucher.productId }
                        }
                        val prodDesc = matchedProd?.description.orEmpty()
                        val spec = remember(voucher.note, voucher.productName, prodDesc) {
                            resolveVoucherSpec(voucher, prodDesc)
                        }
                        val cleanTitle = remember(voucher.productName) {
                            ProductSpecUtils.stripSpecSuffix(voucher.productName)
                        }
                        val ramRomLine = remember(spec.ram, spec.rom, isBn) {
                            ProductSpecUtils.ramRomDisplayLine(spec, isBn)
                        }
                        val effectiveColorStock = remember(spec, matchedProd?.id, matchedProd?.stockQuantity, voucher.quantity, state.stockMovements, state.stockVouchers) {
                            if (matchedProd != null && spec.colorStock.isEmpty()) {
                                val resolved = ProductSpecUtils.resolveColorStockForProduct(matchedProd, spec, state.stockMovements, state.stockVouchers)
                                if (resolved.isNotEmpty()) resolved else ProductSpecUtils.resolveEffectiveColorStock(spec, voucher.quantity)
                            } else {
                                ProductSpecUtils.resolveEffectiveColorStock(spec, voucher.quantity)
                            }
                        }
                        val colorSwatches = remember(spec.color, effectiveColorStock) {
                            (parseProductColors(spec.color) + effectiveColorStock.keys.toList())
                                .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
                        }
                        val qtyStr = if (voucher.quantity % 1.0 == 0.0) voucher.quantity.toInt().toString() else voucher.quantity.toString()
                        val entryTotal = if (showPurchaseCost && voucher.totalCostValue > 0.0) voucher.totalCostValue else voucher.totalSellingValue
                        val badgeLabel = when (voucher.entryType) {
                            "purchase" -> if (isBn) "ক্রয়" else "Purchase"
                            "stock_in" -> if (isBn) "স্টক ইন" else "Stock In"
                            else -> if (isBn) "নতুন পণ্য" else "New Product"
                        }
                        HisabNexaCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            onClick = { previewStockVoucher = voucher }
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.5.dp)
                                    ) {
                                        // Clean Product Name FIRST (no brackets)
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
                                                fontWeight = FontWeight.Bold,
                                                color = PrimaryBlue,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        val detectedMethod = detectPaymentMethodFromText("${voucher.note} ${voucher.supplierOrSource}")
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.horizontalScroll(rememberScrollState())
                                        ) {
                                            StatusPillBadge(label = badgeLabel, color = Color(0xFF047857))
                                            PaymentMethodBadge(method = detectedMethod, isBn = isBn)
                                        }
                                        Text(
                                            text = "${DateUtils.shortDateTime(voucher.createdAt)} • +$qtyStr ${voucher.unit}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = CurrencyFormatter.bdt(entryTotal),
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF065F46)
                                        )
                                        Text(
                                            text = "+$qtyStr ${voucher.unit}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = SuccessGreen
                                        )
                                    }
                                }

                                if (effectiveColorStock.isNotEmpty() || colorSwatches.isNotEmpty()) {
                                    HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFE2E8F0))
                                    ProductColorSwatchFlow(
                                        colors = colorSwatches,
                                        colorStock = effectiveColorStock,
                                        isBn = isBn
                                    )
                                }

                                HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFE2E8F0))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = voucher.voucherNumber,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = SecondaryTextSlate,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        onClick = { previewStockVoucher = voucher },
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFF047857).copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, Color(0xFF047857).copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("view_stock_invoice_btn_${voucher.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Visibility,
                                                contentDescription = if (isBn) "ভিউ" else "View",
                                                tint = Color(0xFF047857),
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = if (isBn) "ভিউ" else "View",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color(0xFF047857)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.isLoadingMoreMovements || hasMoreLocalStock) {
                        item(key = "stock_inv_loading_more") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.5.dp,
                                    color = Color(0xFF047857)
                                )
                            }
                        }
                    } else if (filteredStockVouchers.size > 10) {
                        item(key = "stock_inv_end_footer") {
                            Text(
                                text = if (isBn) "সব স্টকের ইনভয়েস দেখানো হয়েছে (${filteredStockVouchers.size}টি)" else "All stock invoices loaded (${filteredStockVouchers.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = SecondaryTextSlate,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        BusinessDatePickerDialog(
            initialDateKey = filterDateKey,
            confirmLabel = t.done,
            cancelLabel = t.cancel,
            onDateSelected = {
                filterDateKey = it
                filterByDate = true
            },
            onDismiss = { showDatePicker = false }
        )
    }

    previewInvoice?.let { inv ->
        FullScreenInvoiceDialog(
            invoice = inv,
            languageCode = languageCode,
            fallbackLogoUrl = state.activeBusiness?.logoUrl,
            products = state.products,
            onReturnClick = {
                returnSaleInvoice = inv
                previewInvoice = null
            },
            onEditClick = if (state.capabilities.canEditSalePrice || state.capabilities.canManageSettings || state.activeBusiness?.ownerId == state.profile?.id) {
                {
                    editingInvoice = inv
                    previewInvoice = null
                }
            } else null,
            onDismiss = { previewInvoice = null }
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
                    previewInvoice = updated
                }
            },
            onDismiss = { editingInvoice = null }
        )
    }

    previewStockVoucher?.let { voucher ->
        val matchedProd = state.products.firstOrNull { it.id == voucher.productId }
        FullScreenStockVoucherDialog(
            voucher = voucher,
            fallbackDescription = matchedProd?.description.orEmpty(),
            product = matchedProd,
            stockMovements = state.stockMovements,
            stockVouchers = state.stockVouchers,
            business = state.activeBusiness,
            showPurchaseCost = showPurchaseCost,
            languageCode = languageCode,
            onEditClick = if (matchedProd != null && state.capabilities.canManageInventory) {
                {
                    val mergedDesc = if (voucher.note.isNotBlank()) {
                        ProductSpecUtils.mergeDescriptionSpecs(
                            primaryDesc = matchedProd.description,
                            fallbackDesc = voucher.note
                        )
                    } else matchedProd.description
                    editingStockProduct = if (mergedDesc != matchedProd.description) {
                        matchedProd.copy(description = mergedDesc)
                    } else matchedProd
                    previewStockVoucher = null
                }
            } else null,
            onDismiss = { previewStockVoucher = null }
        )
    }

    editingStockProduct?.let { prod ->
        AddProductDialog(
            languageCode = languageCode,
            canViewPurchasePrice = showPurchaseCost,
            defaultDateKey = state.selectedDateKey,
            initialProduct = prod,
            onSave = { name, category, sku, barcode, qrCode, purchasePrice, sellPrice, stockQty, unit, minStock, desc, uri, _, _, _, _ ->
                vm.updateProduct(
                    productId = prod.id,
                    name = name,
                    category = category,
                    sku = sku,
                    barcode = barcode,
                    qrCode = qrCode,
                    purchasePrice = purchasePrice,
                    sellingPrice = sellPrice,
                    stockQuantity = stockQty,
                    unit = unit,
                    minStock = minStock,
                    description = desc,
                    newImageUri = uri
                )
                editingStockProduct = null
            },
            onDismiss = { editingStockProduct = null }
        )
    }

    returnSaleInvoice?.let { inv ->
        var selectedProdId by remember { mutableStateOf(state.products.firstOrNull()?.id.orEmpty()) }
        var qtyText by remember { mutableStateOf("1") }
        var refundText by remember { mutableStateOf("0") }
        var reason by remember { mutableStateOf("Customer return") }
        AlertDialog(
            onDismissRequest = { returnSaleInvoice = null },
            title = { Text("${inv.invoiceNumber} — ${if (languageCode == "bn") "বিক্রয় রিটার্ন" else "Sales Return"}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).imePadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.products.take(10).forEach { p ->
                            FilterChip(selected = selectedProdId == p.id, onClick = { selectedProdId = p.id }, label = { Text(p.name) }, colors = hisabBlueChipColors())
                        }
                    }
                    OutlinedTextField(value = qtyText, onValueChange = { qtyText = it }, label = { Text(t.stockQtyLabel) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(value = refundText, onValueChange = { refundText = it }, label = { Text(t.paidAmountLabel) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text(t.expenseDescHint) })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val q = CurrencyFormatter.parseAmount(qtyText) ?: 0.0
                    val ref = CurrencyFormatter.parseAmount(refundText) ?: 0.0
                    if (selectedProdId.isNotBlank() && q > 0) {
                        vm.processSaleReturn(inv.saleId, selectedProdId, q, ref, reason)
                        returnSaleInvoice = null
                    }
                }) { Text(t.save) }
            },
            dismissButton = { TextButton(onClick = { returnSaleInvoice = null }) { Text(t.cancel) } }
        )
    }
}

@Composable
fun ExpensesIncomeScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn"
) {
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)
    var tabIndex by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<com.example.core.model.ExpenseDto?>(null) }
    var deletingExpense by remember { mutableStateOf<com.example.core.model.ExpenseDto?>(null) }

    val sortedExpenses = remember(state.expenses) {
        state.expenses
            .filterNot {
                com.example.core.util.FinanceMetricsHelper.isLossExpenseCategory(it.category) ||
                    com.example.core.util.FinanceMetricsHelper.isCashTransferOrDepositExpense(
                        it.category,
                        it.description
                    )
            }
            .sortedWith(
                compareByDescending<com.example.core.model.ExpenseDto> { it.expenseDate }
                    .thenByDescending { it.createdAt.orEmpty() }
            )
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (tabIndex == 0 && isBn) "দৈনিক খরচ" else t.expensesIncome,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            GradientPrimaryButton(
                text = if (tabIndex == 0) t.addExpense else (if (isBn) "আয় যোগ" else "Add Income"),
                onClick = { showAddDialog = true },
                icon = Icons.Rounded.Add
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        TabRow(selectedTabIndex = tabIndex) {
            Tab(
                selected = tabIndex == 0,
                onClick = { tabIndex = 0 },
                text = {
                    Text(
                        "${t.totalExpenses} (${CurrencyFormatter.bdtLocalized(sortedExpenses.sumOf { it.amount }, languageCode)})",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
            Tab(
                selected = tabIndex == 1,
                onClick = { tabIndex = 1 },
                text = {
                    Text(
                        "${t.totalIncome} (${CurrencyFormatter.bdtLocalized(state.incomeList.sumOf { it.amount }, languageCode)})",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (tabIndex == 0) {
            DailyExpenseTable(
                expenses = sortedExpenses,
                languageCode = languageCode,
                onEdit = { editingExpense = it },
                onDelete = { deletingExpense = it },
                useLazyList = true,
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.incomeList) { inc ->
                    HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(inc.category, fontWeight = FontWeight.Bold)
                                Text(
                                    "${inc.incomeDate} • ${inc.paymentMethod.uppercase()}${if (inc.description.isNotBlank()) " • ${inc.description}" else ""}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                "+${CurrencyFormatter.bdtLocalized(inc.amount, languageCode)}",
                                color = SuccessGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        if (tabIndex == 0) {
            ExpenseEditorDialog(
                defaultDateKey = state.selectedDateKey,
                languageCode = languageCode,
                onSave = { category, amt, date, method, desc ->
                    vm.addExpense(category, amt, date, method, desc)
                    showAddDialog = false
                },
                onDismiss = { showAddDialog = false }
            )
        } else {
            var category by remember { mutableStateOf(if (isBn) "সার্ভিস চার্জ" else "Service Charge") }
            var amount by remember { mutableStateOf("") }
            var date by remember { mutableStateOf(state.selectedDateKey) }
            var method by remember { mutableStateOf("cash") }
            var desc by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showAddDialog = false },
                title = { Text(if (isBn) "নতুন আয়" else "Record Income") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()).imePadding(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text(t.expenseCategoryHint) })
                        OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text(t.expenseAmountHint) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("${t.date} (YYYY-MM-DD)") })
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("cash", "bkash", "nagad", "rocket", "bank").forEach { m ->
                                PaymentMethodSelectChip(
                                    method = m,
                                    selected = method == m,
                                    isBn = isBn,
                                    onClick = { method = m }
                                )
                            }
                        }
                        OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text(t.expenseDescHint) })
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        val amt = CurrencyFormatter.parseAmount(amount) ?: 0.0
                        if (category.isNotBlank() && amt > 0) {
                            vm.addIncome(category, amt, date, method, desc)
                            showAddDialog = false
                        }
                    }) { Text(t.save) }
                },
                dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text(t.cancel) } }
            )
        }
    }

    editingExpense?.let { target ->
        ExpenseEditorDialog(
            initialExpense = target,
            defaultDateKey = state.selectedDateKey,
            languageCode = languageCode,
            onSave = { category, amt, date, method, desc ->
                vm.updateExpense(target.id, category, amt, date, method, desc)
                editingExpense = null
            },
            onDismiss = { editingExpense = null }
        )
    }

    deletingExpense?.let { target ->
        ConfirmDeleteExpenseDialog(
            expense = target,
            languageCode = languageCode,
            onConfirm = {
                vm.deleteExpense(target.id)
                deletingExpense = null
            },
            onDismiss = { deletingExpense = null }
        )
    }
}

@Composable
fun PaymentsScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn"
) {
    val t = L10n.of(languageCode)
    var showNewPayment by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(t.payments, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            GradientPrimaryButton(t.collectPayment, onClick = { showNewPayment = true }, icon = Icons.Rounded.Payments)
        }
        Spacer(modifier = Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.payments) { p ->
                HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("${p.partyName} (${p.partyType.uppercase()})", fontWeight = FontWeight.Bold)
                            Text("${p.receiptNumber} • ${p.paymentMethod.uppercase()} • ${DateUtils.shortDate(p.createdAt)}", style = MaterialTheme.typography.bodySmall)
                            if (p.referenceNote.isNotBlank()) Text(p.referenceNote, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(
                            "${if (p.direction == "in") "+" else "-"}${CurrencyFormatter.bdt(p.amount)}",
                            color = if (p.direction == "in") SuccessGreen else ErrorRed,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showNewPayment) {
        var partyType by remember { mutableStateOf("customer") }
        var selectedPartyId by remember { mutableStateOf(state.customers.firstOrNull()?.id.orEmpty()) }
        var amount by remember { mutableStateOf("") }
        var method by remember { mutableStateOf("cash") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewPayment = false },
            title = { Text(t.collectPayment) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).imePadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = partyType == "customer", onClick = {
                            partyType = "customer"
                            selectedPartyId = state.customers.firstOrNull()?.id.orEmpty()
                        }, label = { Text(t.customerDue) })
                        FilterChip(selected = partyType == "supplier", onClick = {
                            partyType = "supplier"
                            selectedPartyId = state.suppliers.firstOrNull()?.id.orEmpty()
                        }, label = { Text(t.supplierDue) })
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (partyType == "customer") {
                            state.customers.forEach { c ->
                                FilterChip(selected = selectedPartyId == c.id, onClick = { selectedPartyId = c.id }, label = { Text("${c.name} (${CurrencyFormatter.bdt(c.currentDue)})") })
                            }
                        } else {
                            state.suppliers.forEach { s ->
                                FilterChip(selected = selectedPartyId == s.id, onClick = { selectedPartyId = s.id }, label = { Text("${s.name} (${CurrencyFormatter.bdt(s.currentDue)})") })
                            }
                        }
                    }
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text(t.paidAmountLabel) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    val isBnPay = languageCode == "bn"
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("cash", "bkash", "nagad", "rocket", "bank").forEach { m ->
                            PaymentMethodSelectChip(
                                method = m,
                                selected = method == m,
                                isBn = isBnPay,
                                onClick = { method = m }
                            )
                        }
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text(t.expenseDescHint) })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = CurrencyFormatter.parseAmount(amount) ?: 0.0
                    if (selectedPartyId.isNotBlank() && amt > 0) {
                        vm.recordPayment(partyType, selectedPartyId, amt, method, note)
                        showNewPayment = false
                    }
                }) { Text(t.save) }
            },
            dismissButton = { TextButton(onClick = { showNewPayment = false }) { Text(t.cancel) } }
        )
    }
}
