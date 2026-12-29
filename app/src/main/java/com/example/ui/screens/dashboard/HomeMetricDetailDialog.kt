package com.example.ui.screens.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.ExpenseDto
import com.example.core.model.InvoiceDto
import com.example.core.model.ProductDto
import com.example.core.model.SaleDto
import com.example.core.model.SaleItemDto
import com.example.core.model.StockEntryVoucherDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.ExpenseDisplayHelper
import com.example.core.util.FinanceMetricsHelper
import com.example.core.util.L10n
import com.example.core.util.StockSyncUtils
import com.example.ui.components.BusinessDatePickerDialog
import com.example.ui.components.hisabBlueChipColors
import com.example.ui.screens.finance.DailyExpenseTable
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class HomeDetailMetricType {
    SALES,
    PURCHASE,
    STOCK_VALUE,
    STOCK_ITEMS,
    EXPENSE,
    PROFIT,
    LOSS
}

data class HomeDetailFilterRequest(
    val type: HomeDetailMetricType,
    val initialMode: String = "month", // "day", "month", "year"
    val initialDateKey: String = DateUtils.todayKey()
)

private data class DetailEntryRow(
    val id: String,
    val title: String,
    val subtitle: String,
    val dateKey: String,
    val amount: Double,
    val amountLabel: String,
    val amountColor: Color,
    val badge: String = "",
    val searchExtra: String = "",
    val invoice: InvoiceDto? = null,
    val stockVoucher: StockEntryVoucherDto? = null,
    val profitBreakdownSale: SaleDto? = null,
    val profitBreakdownInvoice: InvoiceDto? = null
)

private fun shiftMonthKey(dateKey: String, deltaMonths: Int): String = try {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val d = sdf.parse(dateKey) ?: java.util.Date()
    val cal = Calendar.getInstance().apply {
        time = d
        set(Calendar.DAY_OF_MONTH, 1)
        add(Calendar.MONTH, deltaMonths)
    }
    sdf.format(cal.time)
} catch (_: Exception) {
    DateUtils.todayKey()
}

private fun shiftYearKey(dateKey: String, deltaYears: Int): String = try {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val d = sdf.parse(dateKey) ?: java.util.Date()
    val cal = Calendar.getInstance().apply {
        time = d
        add(Calendar.YEAR, deltaYears)
    }
    sdf.format(cal.time)
} catch (_: Exception) {
    DateUtils.todayKey()
}

private fun setMonthInDateKey(dateKey: String, monthIndex: Int): String = try {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val d = sdf.parse(dateKey) ?: java.util.Date()
    val cal = Calendar.getInstance().apply {
        time = d
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.MONTH, monthIndex.coerceIn(0, 11))
    }
    sdf.format(cal.time)
} catch (_: Exception) {
    DateUtils.todayKey()
}

private fun currentMonthIndex(dateKey: String): Int = try {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val d = sdf.parse(dateKey) ?: java.util.Date()
    Calendar.getInstance().apply { time = d }.get(Calendar.MONTH)
} catch (_: Exception) {
    0
}

private fun currentYearNumber(dateKey: String): Int = try {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val d = sdf.parse(dateKey) ?: java.util.Date()
    Calendar.getInstance().apply { time = d }.get(Calendar.YEAR)
} catch (_: Exception) {
    2026
}

private fun formatPeriodLabel(dateKey: String, mode: String, lang: String): String {
    val isBn = lang == "bn"
    return when (mode) {
        "day" -> DateUtils.displayDatePretty(dateKey, lang)
        "year" -> {
            val y = DateUtils.localizeDigits(currentYearNumber(dateKey).toString(), lang)
            if (isBn) "$y সাল" else "Year $y"
        }
        else -> {
            val bnMonths = listOf("জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন", "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর")
            val enMonths = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
            val mIdx = currentMonthIndex(dateKey)
            val mName = if (isBn) bnMonths.getOrElse(mIdx) { "" } else enMonths.getOrElse(mIdx) { "" }
            val y = DateUtils.localizeDigits(currentYearNumber(dateKey).toString(), lang)
            "$mName $y"
        }
    }
}

private fun matchesFilterPeriod(rawDateOrIso: String?, filterDateKey: String, mode: String): Boolean {
    if (rawDateOrIso.isNullOrBlank()) return false
    return when (mode) {
        "day" -> DateUtils.isSameLocalDate(rawDateOrIso, filterDateKey)
        "year" -> DateUtils.isSameLocalYear(rawDateOrIso, filterDateKey)
        else -> DateUtils.isSameLocalMonth(rawDateOrIso, filterDateKey)
    }
}

private fun resolveSoldProductNames(sale: SaleDto, invoice: InvoiceDto?, isBn: Boolean): String {
    val names = invoice?.itemsSnapshot
        ?.mapNotNull { it.productName.trim().takeIf { n -> n.isNotBlank() && !com.example.core.util.InvoiceSyncUtils.isGenericProductName(n) } }
        ?.distinct()
        .orEmpty()
    if (names.isNotEmpty()) return names.joinToString(", ")
    val fromNote = com.example.core.util.InvoiceSyncUtils.extractProductNameFromNote(sale.notes, sale.invoiceNumber)
    if (fromNote.isNotBlank()) return fromNote
    val anyNames = invoice?.itemsSnapshot
        ?.mapNotNull { it.productName.trim().takeIf { n -> n.isNotBlank() } }
        ?.distinct()
        .orEmpty()
    if (anyNames.isNotEmpty()) return anyNames.joinToString(", ")
    return sale.customerName.ifBlank { if (isBn) "সাধারণ বিক্রি" else "Sale" }
}

private data class ResolvedSaleProfitLine(
    val productName: String,
    val quantity: Double,
    val unit: String,
    val buyTotal: Double,
    val sellTotal: Double,
    val profit: Double
)

private fun resolveSaleProfitLines(
    sale: SaleDto,
    invoice: InvoiceDto?,
    saleItems: List<SaleItemDto>,
    products: List<ProductDto>,
    stockVouchers: List<StockEntryVoucherDto> = emptyList(),
    deletedVoucherIds: Set<String> = emptySet(),
    isBn: Boolean
): List<ResolvedSaleProfitLine> {
    val defaultUnit = if (isBn) "পিস" else "Pcs"
    val prodById = products.associateBy { it.id }
    val prodBySku = products
        .filter { it.sku.isNotBlank() && !it.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true) }
        .groupBy { it.sku.trim().lowercase() }
        .filter { it.value.size == 1 }
        .mapValues { it.value.first() }
    val prodByName = products
        .filter { it.name.isNotBlank() && !it.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true) }
        .groupBy { it.name.trim().lowercase() }
        .filter { it.value.size == 1 }
        .mapValues { it.value.first() }
    val prodByBaseName = products
        .filter { it.name.isNotBlank() && !it.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true) }
        .groupBy { it.name.substringBefore('(').trim().lowercase() }
        .filter { it.key.isNotBlank() && it.value.size == 1 }
        .mapValues { it.value.first() }
    val latestVoucherCostByProdId = StockSyncUtils.latestVoucherUnitCostByProduct(stockVouchers, deletedVoucherIds)

    fun matchProduct(productId: String?, sku: String?, name: String): ProductDto? {
        if (!productId.isNullOrBlank()) {
            prodById[productId]?.let { return it }
        }
        val cleanSku = sku?.trim()?.lowercase().orEmpty()
        if (cleanSku.isNotEmpty()) {
            prodBySku[cleanSku]?.let { return it }
        }
        val clean = name.trim().lowercase()
        if (clean.isNotEmpty()) {
            prodByName[clean]?.let { return it }
            val base = name.substringBefore('(').trim().lowercase()
            if (base.isNotEmpty()) {
                prodByBaseName[base]?.let { return it }
            }
        }
        return null
    }

    fun resolveFallbackCost(matchedProd: ProductDto?, sku: String?): Double? {
        if (sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true)) return null
        if (matchedProd == null || matchedProd.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true)) return null
        return matchedProd.purchasePrice?.takeIf { it > 0.0 }
            ?: latestVoucherCostByProdId[matchedProd.id]
    }

    data class RawLine(
        val name: String,
        val qty: Double,
        val unit: String,
        val rawSell: Double,
        val knownUnitBuy: Double?,
        val usedFallbackCost: Boolean
    )

    val snapshotLines = invoice?.itemsSnapshot.orEmpty()
    val rawLines: List<RawLine> = when {
        saleItems.isNotEmpty() -> {
            saleItems.mapIndexed { idx, si ->
                val matchedProd = matchProduct(si.productId, si.sku, si.productName)
                val snapLine = snapshotLines.getOrNull(idx)
                val unit = matchedProd?.unit?.takeIf { it.isNotBlank() }
                    ?: snapLine?.unit?.takeIf { it.isNotBlank() }
                    ?: defaultUnit
                val rawSell = if (si.lineTotal > 0.0) si.lineTotal
                else ((si.unitPrice * si.quantity) - si.discountAmount).coerceAtLeast(0.0)
                val snapshotCost = si.unitCostSnapshot?.takeIf { it > 0.0 }
                val fallbackCost = if (snapshotCost == null) resolveFallbackCost(matchedProd, si.sku) else null
                val unitBuy = snapshotCost ?: fallbackCost
                RawLine(
                    name = si.productName.ifBlank { snapLine?.productName.orEmpty() }
                        .ifBlank { if (isBn) "পণ্য" else "Item" },
                    qty = si.quantity,
                    unit = unit,
                    rawSell = rawSell,
                    knownUnitBuy = unitBuy,
                    usedFallbackCost = fallbackCost != null
                )
            }
        }
        snapshotLines.isNotEmpty() -> {
            snapshotLines.map { line ->
                val matchedProd = matchProduct(null, null, line.productName)
                val rawSell = if (line.lineTotal > 0.0) line.lineTotal
                else ((line.unitPrice * line.quantity) - line.discount).coerceAtLeast(0.0)
                val fallbackCost = resolveFallbackCost(matchedProd, null)
                RawLine(
                    name = line.productName.ifBlank { if (isBn) "পণ্য" else "Item" },
                    qty = line.quantity,
                    unit = line.unit.ifBlank { matchedProd?.unit ?: defaultUnit },
                    rawSell = rawSell,
                    knownUnitBuy = fallbackCost,
                    usedFallbackCost = fallbackCost != null
                )
            }
        }
        else -> return emptyList()
    }

    val saleSellTotal = (sale.grandTotal - sale.vatAmount).coerceAtLeast(0.0)
    val saleProfitTotal = FinanceMetricsHelper.effectiveSaleProfit(sale)
    val rawSaleCogs = sale.costOfGoodsSold ?: 0.0
    val saleCogsTotal = (if (rawSaleCogs > 0.0) rawSaleCogs else (saleSellTotal - saleProfitTotal)).coerceAtLeast(0.0)
    val anyUsedFallback = rawLines.any { it.usedFallbackCost }

    // Normalize line selling totals so their sum matches net sale revenue (handles overall discounts)
    val rawSellSum = rawLines.sumOf { it.rawSell }
    val adjSells = if (rawLines.size == 1) {
        listOf(CurrencyFormatter.round2(saleSellTotal))
    } else if (rawSellSum > 0.0 && kotlin.math.abs(rawSellSum - saleSellTotal) > 0.01) {
        var running = 0.0
        rawLines.mapIndexed { idx, line ->
            if (idx == rawLines.lastIndex) {
                CurrencyFormatter.round2((saleSellTotal - running).coerceAtLeast(0.0))
            } else {
                val share = CurrencyFormatter.round2(saleSellTotal * (line.rawSell / rawSellSum))
                running += share
                share
            }
        }
    } else {
        rawLines.map { CurrencyFormatter.round2(it.rawSell) }
    }

    // Resolve per-line cost: prefer recovered fallback product/voucher costs whenever Web sales had 0/missing COGS
    val knownBuyTotals = rawLines.map { line ->
        line.knownUnitBuy?.let { CurrencyFormatter.round2(it * line.qty) }
    }
    val unknownIndices = knownBuyTotals.indices.filter { knownBuyTotals[it] == null }
    val knownSum = knownBuyTotals.sumOf { it ?: 0.0 }
    val trustRecoveredKnownSum = knownSum > 0.0 && (rawSaleCogs <= 0.0 || (anyUsedFallback && knownSum > rawSaleCogs + 0.01))

    val adjBuys: List<Double> = when {
        rawLines.size == 1 -> {
            val singleKnown = knownBuyTotals[0] ?: 0.0
            val singleBuy = when {
                trustRecoveredKnownSum && singleKnown > 0.0 -> singleKnown
                rawSaleCogs > 0.0 -> rawSaleCogs
                singleKnown > 0.0 -> singleKnown
                else -> saleCogsTotal
            }
            listOf(CurrencyFormatter.round2(singleBuy))
        }
        unknownIndices.isEmpty() -> {
            if (trustRecoveredKnownSum) {
                knownBuyTotals.map { CurrencyFormatter.round2(it ?: 0.0) }
            } else if (rawSaleCogs > 0.0 && knownSum > 0.0 && kotlin.math.abs(knownSum - rawSaleCogs) > 0.01) {
                var running = 0.0
                knownBuyTotals.mapIndexed { idx, kb ->
                    val b = kb ?: 0.0
                    if (idx == knownBuyTotals.lastIndex) {
                        CurrencyFormatter.round2((rawSaleCogs - running).coerceAtLeast(0.0))
                    } else {
                        val scaled = CurrencyFormatter.round2(rawSaleCogs * (b / knownSum))
                        running += scaled
                        scaled
                    }
                }
            } else if (rawSaleCogs > 0.0 && knownSum == 0.0) {
                val sellBasis = adjSells.sum().takeIf { it > 0.0 } ?: 1.0
                var running = 0.0
                adjSells.mapIndexed { idx, sv ->
                    if (idx == adjSells.lastIndex) {
                        CurrencyFormatter.round2((rawSaleCogs - running).coerceAtLeast(0.0))
                    } else {
                        val scaled = CurrencyFormatter.round2(rawSaleCogs * (sv / sellBasis))
                        running += scaled
                        scaled
                    }
                }
            } else {
                knownBuyTotals.map { CurrencyFormatter.round2(it ?: 0.0) }
            }
        }
        else -> {
            val targetCogs = if (trustRecoveredKnownSum) knownSum else saleCogsTotal
            val remainingCogs = (targetCogs - knownSum).coerceAtLeast(0.0)
            val unknownSellSum = unknownIndices.sumOf { adjSells[it] }
            var runningUnknown = 0.0
            rawLines.indices.map { idx ->
                val known = knownBuyTotals[idx]
                if (known != null) {
                    CurrencyFormatter.round2(known)
                } else if (idx == unknownIndices.last()) {
                    CurrencyFormatter.round2((remainingCogs - runningUnknown).coerceAtLeast(0.0))
                } else {
                    val share = if (unknownSellSum > 0.0) {
                        CurrencyFormatter.round2(remainingCogs * (adjSells[idx] / unknownSellSum))
                    } else {
                        CurrencyFormatter.round2(remainingCogs / unknownIndices.size)
                    }
                    runningUnknown += share
                    share
                }
            }
        }
    }

    return rawLines.mapIndexed { idx, line ->
        val sell = adjSells[idx]
        val buy = adjBuys[idx]
        ResolvedSaleProfitLine(
            productName = line.name,
            quantity = line.qty,
            unit = line.unit,
            buyTotal = buy,
            sellTotal = sell,
            profit = CurrencyFormatter.round2(sell - buy)
        )
    }
}

private fun formatLineQty(qty: Double, lang: String): String {
    val raw = if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(Locale.US, "%.2f", qty).trimEnd('0').trimEnd('.')
    return DateUtils.localizeDigits(raw, lang)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeMetricDetailDialog(
    request: HomeDetailFilterRequest,
    state: HisabNexaUiState,
    stockVouchers: List<StockEntryVoucherDto>,
    languageCode: String,
    loadSaleItems: suspend (List<String>) -> List<SaleItemDto> = { emptyList() },
    onOpenInvoice: (InvoiceDto) -> Unit,
    onOpenStockVoucher: (StockEntryVoucherDto) -> Unit,
    onAddExpense: (String) -> Unit,
    onEditExpense: (ExpenseDto) -> Unit,
    onDeleteExpense: (ExpenseDto) -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)
    var filterMode by remember(request) { mutableStateOf(request.initialMode) }
    var filterDateKey by remember(request) { mutableStateOf(request.initialDateKey) }
    var showDatePicker by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var profitBreakdownPair by remember { mutableStateOf<Pair<SaleDto, InvoiceDto?>?>(null) }
    var saleItemsBySaleId by remember(request.type) { mutableStateOf<Map<String, List<SaleItemDto>>>(emptyMap()) }

    val screenTitle = when (request.type) {
        HomeDetailMetricType.SALES -> if (isBn) "বিক্রির হিসাব ও তালিকা" else "Sales History"
        HomeDetailMetricType.PURCHASE -> if (isBn) "ক্রয়ের হিসাব ও তালিকা" else "Purchase History"
        HomeDetailMetricType.STOCK_VALUE -> if (isBn) "বর্তমান মোট স্টক মূল্য" else "Current Stock Value"
        HomeDetailMetricType.STOCK_ITEMS -> if (isBn) "স্টক পণ্যের হিসাব" else "Stock Items History"
        HomeDetailMetricType.EXPENSE -> if (isBn) "খরচের হিসাব ও তালিকা" else "Expense History"
        HomeDetailMetricType.PROFIT -> if (isBn) "লাভের হিসাব ও তালিকা" else "Profit History"
        HomeDetailMetricType.LOSS -> if (isBn) "লসের হিসাব ও তালিকা" else "Loss History"
    }

    val accentColor = when (request.type) {
        HomeDetailMetricType.PROFIT -> SuccessGreen
        HomeDetailMetricType.LOSS, HomeDetailMetricType.EXPENSE -> ErrorRed
        else -> PrimaryBlue
    }

    val realProducts = remember(state.products) {
        state.products
            .distinctBy { it.id }
            .filterNot {
                it.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true) ||
                    it.status.equals("inactive", ignoreCase = true)
            }
    }
    val realProductIds = remember(realProducts) { realProducts.map { it.id }.toSet() }
    val prodById = remember(realProducts) { realProducts.associateBy { it.id } }
    val invoicesBySaleId = remember(state.invoices) { state.invoices.associateBy { it.saleId } }
    val invoicesByNo = remember(state.invoices) { state.invoices.associateBy { it.invoiceNumber } }
    val canViewCost = state.capabilities.canViewPurchasePrice

    val filteredExpenses = remember(state.expenses, filterDateKey, filterMode, query, request.type) {
        if (request.type != HomeDetailMetricType.EXPENSE) emptyList()
        else {
            val q = query.trim().lowercase()
            state.expenses
                .filterNot { FinanceMetricsHelper.isLossExpenseCategory(it.category) }
                .filterNot { FinanceMetricsHelper.isCashTransferOrDepositExpense(it.category, it.description) }
                .filter { matchesFilterPeriod(it.expenseDate, filterDateKey, filterMode) }
                .filter { e ->
                    if (q.isBlank()) true else {
                        e.category.lowercase().contains(q) ||
                            e.description.lowercase().contains(q) ||
                            e.expenseDate.contains(q)
                    }
                }
                .sortedWith(compareByDescending<ExpenseDto> { it.expenseDate }.thenByDescending { it.createdAt.orEmpty() })
        }
    }

    val periodRemoteSaleIds = remember(request.type, state.sales, filterDateKey, filterMode) {
        if (request.type != HomeDetailMetricType.PROFIT && request.type != HomeDetailMetricType.LOSS) {
            emptyList()
        } else {
            state.sales
                .asSequence()
                .distinctBy { it.id }
                .filter { matchesFilterPeriod(it.createdAt, filterDateKey, filterMode) && !it.id.startsWith("local-") }
                .map { it.id }
                .sorted()
                .toList()
        }
    }
    LaunchedEffect(request.type, periodRemoteSaleIds) {
        if (periodRemoteSaleIds.isEmpty()) return@LaunchedEffect
        val missingIds = periodRemoteSaleIds.filter { it !in saleItemsBySaleId }
        if (missingIds.isEmpty()) return@LaunchedEffect
        val fetched = loadSaleItems(missingIds)
        if (fetched.isNotEmpty()) {
            val grouped = fetched.groupBy { it.saleId }
            saleItemsBySaleId = saleItemsBySaleId + grouped
        }
    }

    val computedData = remember(
        request.type,
        state.sales,
        state.invoices,
        invoicesBySaleId,
        invoicesByNo,
        saleItemsBySaleId,
        state.purchases,
        realProducts,
        realProductIds,
        state.products,
        state.stockMovements,
        state.stockVouchers,
        state.deletedVoucherIds,
        state.incomeList,
        state.expenses,
        stockVouchers,
        filterDateKey,
        filterMode,
        query,
        languageCode,
        canViewCost
    ) {
        val q = query.trim().lowercase()
        val pcsUnit = if (isBn) "পিস" else "pcs"
        val entries = mutableListOf<DetailEntryRow>()
        var stockItemsDistinct = 0
        var stockQtyTotal = 0.0

        val vouchersByProdId = stockVouchers.groupBy { it.productId }

        val uniqueSales = state.sales.distinctBy { it.id }
        val uniqueInvoices = state.invoices.distinctBy { it.id }
        val uniquePurchases = state.purchases.distinctBy { it.id }
        val allUniqueMovements = state.stockMovements.distinctBy { it.id }
        val uniqueMovements = allUniqueMovements.filter { it.productId in realProductIds }
        val productsWithInboundMove = uniqueMovements
            .filter {
                val tLower = it.movementType.lowercase()
                (tLower == "stock_in" || tLower == "purchase") && StockSyncUtils.signedMovementDelta(it) > 0.0
            }
            .map { it.productId }
            .toSet()
        val movementNetByProdShared = uniqueMovements
            .groupBy { it.productId }
            .mapValues { (_, list) -> list.sumOf { StockSyncUtils.signedMovementDelta(it) } }

        when (request.type) {
            HomeDetailMetricType.SALES -> {
                uniqueSales
                    .filter { matchesFilterPeriod(it.createdAt, filterDateKey, filterMode) }
                    .sortedByDescending { it.createdAt.orEmpty() }
                    .forEach { s ->
                        val inv = invoicesBySaleId[s.id] ?: invoicesByNo[s.invoiceNumber]
                        val dateStr = DateUtils.localDateKey(s.createdAt)
                        val productTitle = resolveSoldProductNames(s, inv, isBn)
                        val totalQty = inv?.itemsSnapshot?.sumOf { it.quantity } ?: 0.0
                        val sub = buildString {
                            if (totalQty > 0.0) {
                                append("${DateUtils.localizeDigits(totalQty.toInt().toString(), languageCode)} $pcsUnit • ")
                            }
                            append(s.customerName.ifBlank { if (isBn) "সাধারণ কাস্টমার" else "Walk-in" })
                            if (s.dueAmount > 0.0) {
                                append(" • ${t.due}: ${CurrencyFormatter.bdtLocalized(s.dueAmount, languageCode)}")
                            }
                        }
                        entries += DetailEntryRow(
                            id = "sale_${s.id}",
                            title = productTitle,
                            subtitle = sub,
                            dateKey = dateStr,
                            amount = s.grandTotal,
                            amountLabel = CurrencyFormatter.bdtLocalized(s.grandTotal, languageCode),
                            amountColor = PrimaryBlue,
                            badge = if (s.dueAmount > 0.0) t.due else t.paid,
                            searchExtra = "${s.invoiceNumber} ${s.customerName} ${s.customerPhone}",
                            invoice = inv
                        )
                    }
            }

            HomeDetailMetricType.PURCHASE -> {
                uniquePurchases
                    .filter { matchesFilterPeriod(it.createdAt, filterDateKey, filterMode) && it.grandTotal > 0.0 }
                    .forEach { p ->
                        val dateStr = DateUtils.localDateKey(p.createdAt)
                        val matchingVoucher = stockVouchers.firstOrNull {
                            it.entryType.equals("purchase", ignoreCase = true) &&
                                DateUtils.localDateKey(it.createdAt) == dateStr &&
                                (kotlin.math.abs(it.totalCostValue - p.grandTotal) < 1.0 ||
                                    (p.supplierName.isNotBlank() && it.supplierOrSource.equals(p.supplierName, ignoreCase = true)))
                        }
                        val voucherToOpen = matchingVoucher ?: StockEntryVoucherDto(
                            id = "pur-vch-${p.id}",
                            voucherNumber = p.purchaseNumber.ifBlank { "PUR-${p.id.takeLast(6).uppercase()}" },
                            businessId = p.businessId,
                            productId = "",
                            productName = p.supplierName.ifBlank { if (isBn) "ক্রয় ভাউচার" else "Purchase Invoice" },
                            categoryName = if (isBn) "ক্রয়" else "Purchase",
                            unit = "Pcs",
                            entryType = "purchase",
                            quantity = 1.0,
                            unitPurchasePrice = p.grandTotal,
                            unitSellingPrice = 0.0,
                            totalCostValue = p.grandTotal,
                            totalSellingValue = 0.0,
                            supplierOrSource = p.supplierName,
                            note = if (p.dueAmount > 0.0) {
                                "${t.paid}: ${CurrencyFormatter.bdtLocalized(p.paidAmount, languageCode)} • ${t.due}: ${CurrencyFormatter.bdtLocalized(p.dueAmount, languageCode)}"
                            } else {
                                "${t.paid}: ${CurrencyFormatter.bdtLocalized(p.paidAmount, languageCode)}"
                            },
                            createdAt = p.createdAt
                        )
                        val displayTitle = matchingVoucher?.productName?.takeIf { it.isNotBlank() }
                            ?: p.supplierName.ifBlank { if (isBn) "সাপ্লায়ার ক্রয়" else "Supplier Purchase" }
                        entries += DetailEntryRow(
                            id = "pur_${p.id}",
                            title = displayTitle,
                            subtitle = buildString {
                                if (p.supplierName.isNotBlank() && p.supplierName != displayTitle) {
                                    append("${p.supplierName} • ")
                                }
                                append(if (isBn) "ক্রয় ভাউচার" else "Purchase Entry")
                                if (p.dueAmount > 0.0) {
                                    append(" • ${t.due}: ${CurrencyFormatter.bdtLocalized(p.dueAmount, languageCode)}")
                                }
                            },
                            dateKey = dateStr,
                            amount = p.grandTotal,
                            amountLabel = CurrencyFormatter.bdtLocalized(p.grandTotal, languageCode),
                            amountColor = PrimaryBlue,
                            badge = if (isBn) "ক্রয়" else "Purchase",
                            searchExtra = "${p.purchaseNumber} ${p.supplierName}",
                            stockVoucher = voucherToOpen
                        )
                    }

                com.example.core.util.PurchaseMetricsCalculator.unmatchedManualSalePurchases(
                    sales = uniqueSales,
                    purchases = uniquePurchases,
                    stockMovements = allUniqueMovements,
                    invoices = uniqueInvoices
                )
                    .filter { (sale, _) -> matchesFilterPeriod(sale.createdAt, filterDateKey, filterMode) }
                    .forEach { (sale, cost) ->
                        val dateStr = DateUtils.localDateKey(sale.createdAt)
                        val titleText = com.example.core.util.InvoiceSyncUtils.extractProductNameFromNote(
                            sale.notes,
                            invoiceNumber = sale.invoiceNumber
                        ).ifBlank { if (isBn) "ম্যানুয়াল বিক্রির ক্রয়মূল্য" else "Manual Sale Purchase" }
                        entries += DetailEntryRow(
                            id = "pur_ms_${sale.id}",
                            title = titleText,
                            subtitle = buildString {
                                if (sale.invoiceNumber.isNotBlank()) append("${sale.invoiceNumber} • ")
                                append(if (isBn) "ম্যানুয়াল বিক্রি" else "Manual Sale")
                            },
                            dateKey = dateStr,
                            amount = cost,
                            amountLabel = CurrencyFormatter.bdtLocalized(cost, languageCode),
                            amountColor = PrimaryBlue,
                            badge = if (isBn) "ক্রয়" else "Purchase",
                            searchExtra = "${sale.invoiceNumber} ${sale.notes}"
                        )
                    }

                val voucherCostsByProdQty = mutableMapOf<Pair<String, Int>, MutableList<Double>>()
                state.stockVouchers
                    .distinctBy { it.id }
                    .filter { !it.entryType.equals("purchase", ignoreCase = true) && it.productId in realProductIds }
                    .forEach { v ->
                        val unitCost = if (v.unitPurchasePrice > 0.0) v.unitPurchasePrice
                        else if (v.quantity > 0.0 && v.totalCostValue > 0.0) v.totalCostValue / v.quantity
                        else 0.0
                        if (unitCost > 0.0) {
                            voucherCostsByProdQty
                                .getOrPut(v.productId to v.quantity.toInt()) { mutableListOf() }
                                .add(unitCost)
                        }
                    }

                val purchaseNumbersLower = uniquePurchases
                    .mapNotNull { it.purchaseNumber.trim().lowercase().takeIf { s -> s.isNotBlank() } }
                    .toSet()
                val purchaseDateAmounts = uniquePurchases
                    .filter { it.grandTotal > 0.0 }
                    .map { DateUtils.localDateKey(it.createdAt) to it.grandTotal }
                val consumedPurchaseIdxs = mutableSetOf<Int>()

                uniqueMovements.forEach { mv ->
                    if ("synth-mv-${mv.id}" in state.deletedVoucherIds) return@forEach
                    val signedDelta = StockSyncUtils.signedMovementDelta(mv)
                    if (mv.movementType.equals("stock_in", ignoreCase = true) && signedDelta > 0.0) {
                        val noteLow = mv.note.lowercase()
                        val mentionsPurchaseNo = purchaseNumbersLower.any { it.length >= 3 && noteLow.contains(it) } ||
                            noteLow.startsWith("purchase ") || noteLow.contains("purchase #") || noteLow.contains("purchase:")
                        if (mentionsPurchaseNo) return@forEach
                        val qInt = signedDelta.toInt()
                        val costList = voucherCostsByProdQty[mv.productId to qInt]
                        val voucherUnitCost = if (!costList.isNullOrEmpty()) costList.removeAt(0) else null
                        if (matchesFilterPeriod(mv.createdAt, filterDateKey, filterMode)) {
                            val prod = prodById[mv.productId]
                            val unitCost = voucherUnitCost ?: (prod?.purchasePrice?.coerceAtLeast(0.0) ?: 0.0)
                            val cost = CurrencyFormatter.round2(signedDelta * unitCost)
                            val mvDate = DateUtils.localDateKey(mv.createdAt)
                            val dupIdx = purchaseDateAmounts.indices.firstOrNull { idx ->
                                idx !in consumedPurchaseIdxs &&
                                    purchaseDateAmounts[idx].first == mvDate &&
                                    kotlin.math.abs(purchaseDateAmounts[idx].second - cost) < 1.0
                            }
                            if (dupIdx != null) {
                                consumedPurchaseIdxs += dupIdx
                                return@forEach
                            }
                            if (cost > 0.0) {
                                val qtyStr = DateUtils.localizeDigits(qInt.toString(), languageCode)
                                val voucher = vouchersByProdId[mv.productId]?.firstOrNull {
                                    it.quantity.toInt() == qInt
                                } ?: StockEntryVoucherDto(
                                    id = "synth-mv-${mv.id}",
                                    voucherNumber = "STK-${mv.id.takeLast(6).uppercase()}",
                                    businessId = mv.businessId,
                                    productId = mv.productId,
                                    productName = prod?.name ?: (if (isBn) "স্টক পণ্য" else "Stock Product"),
                                    categoryName = prod?.categoryName ?: "General",
                                    unit = prod?.unit ?: "Pcs",
                                    entryType = mv.movementType,
                                    quantity = signedDelta,
                                    unitPurchasePrice = unitCost,
                                    unitSellingPrice = prod?.sellingPrice ?: 0.0,
                                    totalCostValue = cost,
                                    totalSellingValue = CurrencyFormatter.round2(signedDelta * (prod?.sellingPrice ?: 0.0)),
                                    note = mv.note,
                                    createdAt = mv.createdAt
                                )
                                entries += DetailEntryRow(
                                    id = "mv_${mv.id}",
                                    title = prod?.name ?: (if (isBn) "স্টক পণ্য" else "Stock Product"),
                                    subtitle = "$qtyStr ${prod?.unit ?: "Pcs"} × ${CurrencyFormatter.bdtLocalized(unitCost, languageCode)}",
                                    dateKey = DateUtils.localDateKey(mv.createdAt),
                                    amount = cost,
                                    amountLabel = CurrencyFormatter.bdtLocalized(cost, languageCode),
                                    amountColor = RoyalBlue,
                                    badge = if (isBn) "স্টক যোগ" else "Stock In",
                                    stockVoucher = voucher
                                )
                            }
                        }
                    }
                }

                // Legacy backfill ONLY for products with zero inbound stock_in/purchase movements
                realProducts
                    .filter { it.id !in productsWithInboundMove && matchesFilterPeriod(it.createdAt, filterDateKey, filterMode) }
                    .forEach { prod ->
                        val netMoves = movementNetByProdShared[prod.id] ?: 0.0
                        val initialQty = (prod.stockQuantity - netMoves).coerceAtLeast(0.0)
                        val unitCost = prod.purchasePrice?.coerceAtLeast(0.0) ?: 0.0
                        val cost = CurrencyFormatter.round2(initialQty * unitCost)
                        if (cost > 0.0) {
                            val qtyStr = DateUtils.localizeDigits(initialQty.toInt().toString(), languageCode)
                            val voucher = vouchersByProdId[prod.id]?.firstOrNull {
                                it.entryType.equals("new_product", ignoreCase = true)
                            } ?: StockEntryVoucherDto(
                                id = "synth-prod-${prod.id}",
                                voucherNumber = "STK-${prod.id.takeLast(6).uppercase()}",
                                businessId = prod.businessId,
                                productId = prod.id,
                                productName = prod.name,
                                categoryName = prod.categoryName,
                                unit = prod.unit,
                                entryType = "new_product",
                                quantity = initialQty,
                                unitPurchasePrice = unitCost,
                                unitSellingPrice = prod.sellingPrice,
                                totalCostValue = cost,
                                totalSellingValue = CurrencyFormatter.round2(initialQty * prod.sellingPrice),
                                note = prod.description,
                                createdAt = prod.createdAt
                            )
                            entries += DetailEntryRow(
                                id = "prod_${prod.id}",
                                title = prod.name,
                                subtitle = "$qtyStr ${prod.unit} × ${CurrencyFormatter.bdtLocalized(unitCost, languageCode)}",
                                dateKey = DateUtils.localDateKey(prod.createdAt),
                                amount = cost,
                                amountLabel = CurrencyFormatter.bdtLocalized(cost, languageCode),
                                amountColor = PrimaryBlue,
                                badge = if (isBn) "নতুন পণ্য" else "New Item",
                                stockVoucher = voucher
                            )
                        }
                    }
            }

            HomeDetailMetricType.STOCK_VALUE -> {
                val latestVoucherCostByProdId = StockSyncUtils.latestVoucherUnitCostByProduct(
                    stockVouchers = state.stockVouchers,
                    deletedVoucherIds = state.deletedVoucherIds
                )
                val distinctProds = mutableSetOf<String>()
                realProducts
                    .filter { it.stockQuantity > 0.001 }
                    .forEach { prod ->
                        val unitCost = prod.purchasePrice?.takeIf { it > 0.0 }
                            ?: latestVoucherCostByProdId[prod.id]
                            ?: 0.0
                        val unitVal = if (canViewCost) unitCost else prod.sellingPrice.coerceAtLeast(0.0)
                        val remainingVal = CurrencyFormatter.round2(prod.stockQuantity.coerceAtLeast(0.0) * unitVal)
                        val qtyStr = StockSyncUtils.formatQuantity(prod.stockQuantity, languageCode)
                        val unitLabel = prod.unit.ifBlank { pcsUnit }
                        val voucher = vouchersByProdId[prod.id]?.firstOrNull() ?: StockEntryVoucherDto(
                            id = "synth-cur-${prod.id}",
                            voucherNumber = "STK-${prod.id.takeLast(6).uppercase()}",
                            businessId = prod.businessId,
                            productId = prod.id,
                            productName = prod.name,
                            categoryName = prod.categoryName,
                            unit = prod.unit,
                            entryType = "current_stock",
                            quantity = prod.stockQuantity,
                            unitPurchasePrice = unitCost,
                            unitSellingPrice = prod.sellingPrice,
                            totalCostValue = CurrencyFormatter.round2(prod.stockQuantity * unitCost),
                            totalSellingValue = CurrencyFormatter.round2(prod.stockQuantity * prod.sellingPrice),
                            note = prod.description,
                            createdAt = prod.updatedAt?.takeIf { it.isNotBlank() } ?: prod.createdAt
                        )
                        distinctProds += prod.id
                        stockQtyTotal += prod.stockQuantity
                        entries += DetailEntryRow(
                            id = "stk_live_${prod.id}",
                            title = prod.name,
                            subtitle = "$qtyStr $unitLabel × ${CurrencyFormatter.bdtLocalized(unitVal, languageCode)}",
                            dateKey = DateUtils.localDateKey(prod.updatedAt?.takeIf { it.isNotBlank() } ?: prod.createdAt),
                            amount = remainingVal,
                            amountLabel = CurrencyFormatter.bdtLocalized(remainingVal, languageCode),
                            amountColor = PrimaryBlue,
                            badge = if (isBn) "বাকি স্টক" else "In Stock",
                            searchExtra = "${prod.sku} ${prod.categoryName}",
                            stockVoucher = voucher
                        )
                    }
                stockItemsDistinct = distinctProds.size
            }

            HomeDetailMetricType.STOCK_ITEMS -> {
                val distinctProds = mutableSetOf<String>()
                val stockEntryRecords = StockSyncUtils.buildStockEntryRecords(
                    products = realProducts,
                    stockMovements = uniqueMovements,
                    stockVouchers = state.stockVouchers,
                    deletedVoucherIds = state.deletedVoucherIds,
                    canViewPurchasePrice = canViewCost
                )

                stockEntryRecords
                    .filter { matchesFilterPeriod(it.createdAt, filterDateKey, filterMode) }
                    .forEach { entry ->
                        val prod = entry.product
                        val qtyStr = StockSyncUtils.formatQuantity(entry.quantity, languageCode)
                        val unitLabel = prod?.unit?.takeIf { it.isNotBlank() } ?: pcsUnit
                        val itemName = prod?.name ?: entry.matchedVoucher?.productName
                            ?: (if (isBn) "স্টক পণ্য" else "Product")
                        val voucher = entry.matchedVoucher ?: StockEntryVoucherDto(
                            id = if (entry.isInitialUnlogged) "synth-prod-${entry.productId}" else "synth-mv-${entry.movement?.id ?: entry.id}",
                            voucherNumber = "STK-${(entry.movement?.id ?: entry.productId).takeLast(6).uppercase()}",
                            businessId = prod?.businessId ?: entry.movement?.businessId.orEmpty(),
                            productId = entry.productId,
                            productName = itemName,
                            categoryName = prod?.categoryName ?: "General",
                            unit = prod?.unit ?: "Pcs",
                            entryType = if (entry.isInitialUnlogged) "new_product" else (entry.movement?.movementType ?: "stock_in"),
                            quantity = entry.quantity,
                            unitPurchasePrice = entry.unitCost,
                            unitSellingPrice = entry.unitSell,
                            totalCostValue = CurrencyFormatter.round2(entry.quantity * entry.unitCost),
                            totalSellingValue = CurrencyFormatter.round2(entry.quantity * entry.unitSell),
                            note = if (entry.isInitialUnlogged) prod?.description.orEmpty() else entry.movement?.note.orEmpty(),
                            createdAt = entry.createdAt
                        )
                        distinctProds += entry.productId
                        stockQtyTotal += entry.quantity
                        entries += DetailEntryRow(
                            id = entry.id,
                            title = itemName,
                            subtitle = "$qtyStr $unitLabel × ${CurrencyFormatter.bdtLocalized(entry.unitValue, languageCode)}",
                            dateKey = DateUtils.localDateKey(entry.createdAt),
                            amount = entry.totalValue,
                            amountLabel = "$qtyStr $pcsUnit",
                            amountColor = if (entry.isInitialUnlogged) PrimaryBlue else RoyalBlue,
                            badge = when {
                                entry.isInitialUnlogged -> if (isBn) "নতুন স্টক" else "New"
                                entry.movement?.movementType.equals("purchase", true) -> if (isBn) "ক্রয় স্টক" else "Purchase"
                                else -> if (isBn) "স্টক যোগ" else "Added"
                            },
                            stockVoucher = voucher
                        )
                    }
                stockItemsDistinct = distinctProds.size
            }

            HomeDetailMetricType.PROFIT -> {
                uniqueSales
                    .filter { matchesFilterPeriod(it.createdAt, filterDateKey, filterMode) }
                    .forEach { s ->
                        val inv = invoicesBySaleId[s.id] ?: invoicesByNo[s.invoiceNumber]
                        val sItems = saleItemsBySaleId[s.id].orEmpty()
                        val resolvedLines = resolveSaleProfitLines(
                            sale = s,
                            invoice = inv,
                            saleItems = sItems,
                            products = state.products,
                            stockVouchers = state.stockVouchers,
                            deletedVoucherIds = state.deletedVoucherIds,
                            isBn = isBn
                        )
                        if (resolvedLines.isNotEmpty()) {
                            resolvedLines.forEachIndexed { idx, line ->
                                if (line.profit > 0.0) {
                                    val qtyStr = formatLineQty(line.quantity, languageCode)
                                    val lineTitle = if (line.quantity > 0.0) {
                                        "${line.productName} ($qtyStr ${line.unit})"
                                    } else line.productName
                                    entries += DetailEntryRow(
                                        id = "prof_sale_${s.id}_$idx",
                                        title = lineTitle,
                                        subtitle = if (isBn) {
                                            "কেনা: ${CurrencyFormatter.bdtLocalized(line.buyTotal, languageCode)} • বিক্রি: ${CurrencyFormatter.bdtLocalized(line.sellTotal, languageCode)}"
                                        } else {
                                            "Buy: ${CurrencyFormatter.bdtLocalized(line.buyTotal, languageCode)} • Sell: ${CurrencyFormatter.bdtLocalized(line.sellTotal, languageCode)}"
                                        },
                                        dateKey = DateUtils.localDateKey(s.createdAt),
                                        amount = line.profit,
                                        amountLabel = "+${CurrencyFormatter.bdtLocalized(line.profit, languageCode)}",
                                        amountColor = SuccessGreen,
                                        badge = if (isBn) "লাভ" else "Profit",
                                        searchExtra = "${s.invoiceNumber} ${s.customerName} ${line.productName}",
                                        profitBreakdownSale = s,
                                        profitBreakdownInvoice = inv
                                    )
                                }
                            }
                        } else {
                            val pVal = FinanceMetricsHelper.effectiveSaleProfit(s)
                            if (pVal > 0.0) {
                                val productTitle = resolveSoldProductNames(s, inv, isBn)
                                val sellVal = (s.grandTotal - s.vatAmount).coerceAtLeast(0.0)
                                val costVal = s.costOfGoodsSold ?: (sellVal - pVal).coerceAtLeast(0.0)
                                entries += DetailEntryRow(
                                    id = "prof_sale_${s.id}",
                                    title = productTitle,
                                    subtitle = if (isBn) {
                                        "কেনা: ${CurrencyFormatter.bdtLocalized(costVal, languageCode)} • বিক্রি: ${CurrencyFormatter.bdtLocalized(sellVal, languageCode)}"
                                    } else {
                                        "Buy: ${CurrencyFormatter.bdtLocalized(costVal, languageCode)} • Sell: ${CurrencyFormatter.bdtLocalized(sellVal, languageCode)}"
                                    },
                                    dateKey = DateUtils.localDateKey(s.createdAt),
                                    amount = pVal,
                                    amountLabel = "+${CurrencyFormatter.bdtLocalized(pVal, languageCode)}",
                                    amountColor = SuccessGreen,
                                    badge = if (isBn) "লাভ" else "Profit",
                                    searchExtra = "${s.invoiceNumber} ${s.customerName}",
                                    profitBreakdownSale = s,
                                    profitBreakdownInvoice = inv
                                )
                            }
                        }
                    }
                state.incomeList
                    .filter { matchesFilterPeriod(it.incomeDate, filterDateKey, filterMode) }
                    .forEach { inc ->
                        entries += DetailEntryRow(
                            id = "prof_inc_${inc.id}",
                            title = FinanceMetricsHelper.stripProfitPrefix(inc.category),
                            subtitle = inc.description.ifBlank { inc.paymentMethod.uppercase() },
                            dateKey = inc.incomeDate,
                            amount = inc.amount,
                            amountLabel = "+${CurrencyFormatter.bdtLocalized(inc.amount, languageCode)}",
                            amountColor = SuccessGreen,
                            badge = if (isBn) "অতিরিক্ত লাভ" else "Extra Profit"
                        )
                    }
            }

            HomeDetailMetricType.LOSS -> {
                uniqueSales
                    .filter { matchesFilterPeriod(it.createdAt, filterDateKey, filterMode) }
                    .forEach { s ->
                        val inv = invoicesBySaleId[s.id] ?: invoicesByNo[s.invoiceNumber]
                        val sItems = saleItemsBySaleId[s.id].orEmpty()
                        val resolvedLines = resolveSaleProfitLines(
                            sale = s,
                            invoice = inv,
                            saleItems = sItems,
                            products = state.products,
                            stockVouchers = state.stockVouchers,
                            deletedVoucherIds = state.deletedVoucherIds,
                            isBn = isBn
                        )
                        if (resolvedLines.isNotEmpty()) {
                            resolvedLines.forEachIndexed { idx, line ->
                                if (line.profit < 0.0) {
                                    val lVal = (-line.profit).coerceAtLeast(0.0)
                                    val qtyStr = formatLineQty(line.quantity, languageCode)
                                    val lineTitle = if (line.quantity > 0.0) {
                                        "${line.productName} ($qtyStr ${line.unit})"
                                    } else line.productName
                                    entries += DetailEntryRow(
                                        id = "loss_sale_${s.id}_$idx",
                                        title = lineTitle,
                                        subtitle = if (isBn) {
                                            "কেনা: ${CurrencyFormatter.bdtLocalized(line.buyTotal, languageCode)} • বিক্রি: ${CurrencyFormatter.bdtLocalized(line.sellTotal, languageCode)}"
                                        } else {
                                            "Buy: ${CurrencyFormatter.bdtLocalized(line.buyTotal, languageCode)} • Sell: ${CurrencyFormatter.bdtLocalized(line.sellTotal, languageCode)}"
                                        },
                                        dateKey = DateUtils.localDateKey(s.createdAt),
                                        amount = lVal,
                                        amountLabel = "-${CurrencyFormatter.bdtLocalized(lVal, languageCode)}",
                                        amountColor = ErrorRed,
                                        badge = if (isBn) "লস" else "Loss",
                                        searchExtra = "${s.invoiceNumber} ${s.customerName} ${line.productName}",
                                        profitBreakdownSale = s,
                                        profitBreakdownInvoice = inv
                                    )
                                }
                            }
                        } else {
                            val saleProfit = FinanceMetricsHelper.effectiveSaleProfit(s)
                            if (saleProfit < 0.0) {
                                val lVal = (-saleProfit).coerceAtLeast(0.0)
                                val productTitle = resolveSoldProductNames(s, inv, isBn)
                                val sellVal = (s.grandTotal - s.vatAmount).coerceAtLeast(0.0)
                                val costVal = s.costOfGoodsSold ?: (sellVal + lVal).coerceAtLeast(0.0)
                                entries += DetailEntryRow(
                                    id = "loss_sale_${s.id}",
                                    title = productTitle,
                                    subtitle = if (isBn) {
                                        "কেনা: ${CurrencyFormatter.bdtLocalized(costVal, languageCode)} • বিক্রি: ${CurrencyFormatter.bdtLocalized(sellVal, languageCode)}"
                                    } else {
                                        "Buy: ${CurrencyFormatter.bdtLocalized(costVal, languageCode)} • Sell: ${CurrencyFormatter.bdtLocalized(sellVal, languageCode)}"
                                    },
                                    dateKey = DateUtils.localDateKey(s.createdAt),
                                    amount = lVal,
                                    amountLabel = "-${CurrencyFormatter.bdtLocalized(lVal, languageCode)}",
                                    amountColor = ErrorRed,
                                    badge = if (isBn) "লস" else "Loss",
                                    searchExtra = "${s.invoiceNumber} ${s.customerName}",
                                    profitBreakdownSale = s,
                                    profitBreakdownInvoice = inv
                                )
                            }
                        }
                    }
                state.expenses
                    .filter {
                        FinanceMetricsHelper.isLossExpenseCategory(it.category) &&
                            matchesFilterPeriod(it.expenseDate, filterDateKey, filterMode)
                    }
                    .forEach { exp ->
                        val parsed = ExpenseDisplayHelper.parse(exp.category, exp.description)
                        entries += DetailEntryRow(
                            id = "loss_exp_${exp.id}",
                            title = FinanceMetricsHelper.stripLossPrefix(exp.category),
                            subtitle = parsed.detail.ifBlank { parsed.name },
                            dateKey = exp.expenseDate,
                            amount = exp.amount,
                            amountLabel = "-${CurrencyFormatter.bdtLocalized(exp.amount, languageCode)}",
                            amountColor = ErrorRed,
                            badge = if (isBn) "লস এন্ট্রি" else "Loss"
                        )
                    }
            }

            HomeDetailMetricType.EXPENSE -> Unit
        }

        val finalRows = entries
            .filter { row ->
                if (q.isBlank()) true else {
                    row.title.lowercase().contains(q) ||
                        row.subtitle.lowercase().contains(q) ||
                        row.dateKey.contains(q) ||
                        row.searchExtra.lowercase().contains(q)
                }
            }
            .sortedByDescending { it.dateKey }

        Triple(finalRows, stockItemsDistinct, stockQtyTotal)
    }

    val (rows, stockDistinctCount, stockQtySum) = computedData
    val totalAmount = if (request.type == HomeDetailMetricType.EXPENSE) {
        filteredExpenses.sumOf { it.amount }
    } else {
        rows.sumOf { it.amount }
    }
    val entryCount = if (request.type == HomeDetailMetricType.EXPENSE) filteredExpenses.size else rows.size
    val pcsUnit = if (isBn) "পিস" else "pcs"

    val bnShortMonths = remember {
        listOf("জানু", "ফেব্রু", "মার্চ", "এপ্রিল", "মে", "জুন", "জুলাই", "আগস্ট", "সেপ্টে", "অক্টো", "নভে", "ডিসে")
    }
    val enShortMonths = remember {
        listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    }
    val selectedMonthIdx = remember(filterDateKey) { currentMonthIndex(filterDateKey) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = screenTitle,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("home_detail_back_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = t.back)
                        }
                    },
                    actions = {
                        if (request.type == HomeDetailMetricType.EXPENSE) {
                            TextButton(
                                onClick = { onAddExpense(filterDateKey) },
                                modifier = Modifier.testTag("home_detail_add_expense_btn")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(t.addExpense, fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (request.type != HomeDetailMetricType.STOCK_VALUE) {
                    // FIXED Calendar Date Bar ONLY (no Day / Month / Year chips!)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = {
                                filterDateKey = when (filterMode) {
                                    "day" -> DateUtils.shiftDate(filterDateKey, -1)
                                    "year" -> shiftYearKey(filterDateKey, -1)
                                    else -> shiftMonthKey(filterDateKey, -1)
                                }
                            },
                            modifier = Modifier.testTag("home_detail_prev_btn")
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = t.back)
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showDatePicker = true }
                                .padding(vertical = 8.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.CalendarMonth,
                                contentDescription = t.date,
                                tint = PrimaryBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = formatPeriodLabel(filterDateKey, filterMode, languageCode),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                Icons.Rounded.ArrowDropDown,
                                contentDescription = null,
                                tint = SecondaryTextSlate,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                filterDateKey = when (filterMode) {
                                    "day" -> DateUtils.shiftDate(filterDateKey, 1)
                                    "year" -> shiftYearKey(filterDateKey, 1)
                                    else -> shiftMonthKey(filterDateKey, 1)
                                }
                            },
                            modifier = Modifier.testTag("home_detail_next_btn")
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = t.next)
                        }
                    }
                }
                }

                // EVERYTHING BELOW the fixed Calendar Bar scrolls smoothly together
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (request.type != HomeDetailMetricType.STOCK_VALUE) {
                        // Month quick-select strip (always visible below fixed Calendar bar, scrolls with content)
                        item(key = "detail_month_strip") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val monthLabels = if (isBn) bnShortMonths else enShortMonths
                                monthLabels.forEachIndexed { idx, label ->
                                    FilterChip(
                                        selected = filterMode == "month" && selectedMonthIdx == idx,
                                        onClick = {
                                            filterDateKey = setMonthInDateKey(filterDateKey, idx)
                                            filterMode = "month"
                                        },
                                        label = { Text(label, fontWeight = FontWeight.Bold) },
                                        colors = hisabBlueChipColors()
                                    )
                                }
                            }
                        }
                    }

                    // Search bar
                    item(key = "detail_search_box") {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = {
                                Text(if (isBn) "পণ্যের নাম বা তারিখ দিয়ে খুঁজুন..." else "Search product name or date...")
                            },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (query.isNotBlank()) {
                                    IconButton(onClick = { query = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = t.close)
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("home_detail_search_input")
                        )
                    }

                    // Summary Banner
                    item(key = "detail_summary_banner") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = accentColor.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = if (request.type == HomeDetailMetricType.STOCK_VALUE) {
                                            if (isBn) "বিক্রির পর এখন বাকি স্টক" else "Remaining stock after sales"
                                        } else {
                                            formatPeriodLabel(filterDateKey, filterMode, languageCode)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accentColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (request.type == HomeDetailMetricType.STOCK_ITEMS || request.type == HomeDetailMetricType.STOCK_VALUE) {
                                            val qLabel = StockSyncUtils.formatQuantity(stockQtySum, languageCode)
                                            if (isBn) {
                                                "${DateUtils.localizeDigits(stockDistinctCount.toString(), languageCode)} টি আইটেম • $qLabel $pcsUnit"
                                            } else {
                                                "$stockDistinctCount items • $qLabel $pcsUnit"
                                            }
                                        } else {
                                            if (isBn) "${DateUtils.localizeDigits(entryCount.toString(), languageCode)} টি এন্ট্রি"
                                            else "$entryCount entries"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = if (request.type == HomeDetailMetricType.STOCK_ITEMS) {
                                        "${StockSyncUtils.formatQuantity(stockQtySum, languageCode)} $pcsUnit"
                                    } else {
                                        CurrencyFormatter.bdtLocalized(totalAmount, languageCode)
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    color = accentColor,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    // Body Content
                    if (request.type == HomeDetailMetricType.EXPENSE) {
                        item(key = "detail_expense_table") {
                            DailyExpenseTable(
                                expenses = filteredExpenses,
                                languageCode = languageCode,
                                onEdit = onEditExpense,
                                onDelete = onDeleteExpense,
                                useLazyList = false,
                                modifier = Modifier.fillMaxWidth(),
                                emptyMessage = if (isBn) "এই সময়ে কোনো খরচ পাওয়া যায়নি।" else "No expenses found for this period."
                            )
                        }
                    } else if (rows.isEmpty()) {
                        item(key = "detail_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isBn) "এই সময়ে কোনো তথ্য পাওয়া যায়নি।" else "No records found for this period.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(rows, key = { it.id }) { row ->
                            val isClickable = row.invoice != null || row.stockVoucher != null || row.profitBreakdownSale != null
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = isClickable) {
                                        when {
                                            row.profitBreakdownSale != null -> {
                                                profitBreakdownPair = row.profitBreakdownSale to row.profitBreakdownInvoice
                                            }
                                            row.stockVoucher != null -> onOpenStockVoucher(row.stockVoucher)
                                            row.invoice != null -> onOpenInvoice(row.invoice)
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(row.amountColor.copy(alpha = 0.12f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = when (request.type) {
                                                    HomeDetailMetricType.SALES -> Icons.Rounded.ShoppingBag
                                                    HomeDetailMetricType.PURCHASE -> Icons.Rounded.LocalShipping
                                                    HomeDetailMetricType.STOCK_VALUE, HomeDetailMetricType.STOCK_ITEMS -> Icons.Rounded.Inventory2
                                                    HomeDetailMetricType.PROFIT -> Icons.Rounded.TrendingUp
                                                    HomeDetailMetricType.LOSS -> Icons.Rounded.TrendingDown
                                                    HomeDetailMetricType.EXPENSE -> Icons.Rounded.ReceiptLong
                                                },
                                                contentDescription = null,
                                                tint = row.amountColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = row.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = row.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${row.dateKey}${if (row.badge.isNotBlank()) " • ${row.badge}" else ""}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = PrimaryBlue
                                            )
                                        }
                                    }
                                    Text(
                                        text = row.amountLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = row.amountColor,
                                        maxLines = 1
                                    )
                                }
                            }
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
                filterMode = "day"
            },
            onDismiss = { showDatePicker = false }
        )
    }

    profitBreakdownPair?.let { (sale, inv) ->
        SaleProfitBreakdownDialog(
            sale = sale,
            invoice = inv,
            saleItems = saleItemsBySaleId[sale.id].orEmpty(),
            products = realProducts,
            stockVouchers = state.stockVouchers,
            deletedVoucherIds = state.deletedVoucherIds,
            languageCode = languageCode,
            onDismiss = { profitBreakdownPair = null }
        )
    }
}

@Composable
private fun SaleProfitBreakdownDialog(
    sale: SaleDto,
    invoice: InvoiceDto?,
    saleItems: List<SaleItemDto>,
    products: List<ProductDto>,
    stockVouchers: List<StockEntryVoucherDto>,
    deletedVoucherIds: Set<String>,
    languageCode: String,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)
    val resolvedLines = remember(sale, invoice, saleItems, products, stockVouchers, deletedVoucherIds, isBn) {
        resolveSaleProfitLines(
            sale = sale,
            invoice = invoice,
            saleItems = saleItems,
            products = products,
            stockVouchers = stockVouchers,
            deletedVoucherIds = deletedVoucherIds,
            isBn = isBn
        )
    }
    val sellTotal = if (resolvedLines.isNotEmpty()) {
        CurrencyFormatter.round2(resolvedLines.sumOf { it.sellTotal })
    } else {
        (sale.grandTotal - sale.vatAmount).coerceAtLeast(0.0)
    }
    val profit = if (resolvedLines.isNotEmpty()) {
        CurrencyFormatter.round2(resolvedLines.sumOf { it.profit })
    } else {
        FinanceMetricsHelper.effectiveSaleProfit(sale)
    }
    val buyTotal = if (resolvedLines.isNotEmpty()) {
        CurrencyFormatter.round2(resolvedLines.sumOf { it.buyTotal })
    } else {
        sale.costOfGoodsSold ?: (sellTotal - profit).coerceAtLeast(0.0)
    }
    val isProfit = profit >= 0.0
    val accent = if (isProfit) SuccessGreen else ErrorRed
    val productNames = resolvedLines
        .map { it.productName.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .takeIf { it.isNotEmpty() }
        ?.joinToString(", ")
        ?: resolveSoldProductNames(sale, invoice, isBn)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isProfit) {
                        if (isBn) "প্রফিট: +${CurrencyFormatter.bdtLocalized(profit, languageCode)}"
                        else "Profit: +${CurrencyFormatter.bdtLocalized(profit, languageCode)}"
                    } else {
                        if (isBn) "লস: -${CurrencyFormatter.bdtLocalized(kotlin.math.abs(profit), languageCode)}"
                        else "Loss: -${CurrencyFormatter.bdtLocalized(kotlin.math.abs(profit), languageCode)}"
                    },
                    fontWeight = FontWeight.ExtraBold,
                    color = accent,
                    fontSize = 19.sp
                )
                Text(
                    text = productNames,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = DateUtils.displayDatePretty(DateUtils.localDateKey(sale.createdAt), languageCode),
                    style = MaterialTheme.typography.labelSmall,
                    color = SecondaryTextSlate
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accent.copy(alpha = 0.07f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BreakdownRow(
                            label = if (isBn) "কেনা প্রাইস" else "Purchase Price",
                            value = CurrencyFormatter.bdtLocalized(buyTotal, languageCode),
                            valueColor = MaterialTheme.colorScheme.onSurface
                        )
                        BreakdownRow(
                            label = if (isBn) "বিক্রি প্রাইস" else "Selling Price",
                            value = CurrencyFormatter.bdtLocalized(sellTotal, languageCode),
                            valueColor = PrimaryBlue
                        )
                        HorizontalDivider(color = accent.copy(alpha = 0.2f))
                        BreakdownRow(
                            label = if (isProfit) {
                                if (isBn) "প্রফিট" else "Profit"
                            } else {
                                if (isBn) "লস" else "Loss"
                            },
                            value = "${if (isProfit) "+" else "-"}${CurrencyFormatter.bdtLocalized(kotlin.math.abs(profit), languageCode)}",
                            valueColor = accent,
                            bold = true
                        )
                    }
                }

                if (resolvedLines.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        resolvedLines.forEach { line ->
                            val qtyStr = formatLineQty(line.quantity, languageCode)
                            val lineIsProfit = line.profit >= 0.0
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "${line.productName} ($qtyStr ${line.unit})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val pLabel = if (lineIsProfit) {
                                        if (isBn) "প্রফিট: +${CurrencyFormatter.bdtLocalized(line.profit, languageCode)}"
                                        else "Profit: +${CurrencyFormatter.bdtLocalized(line.profit, languageCode)}"
                                    } else {
                                        if (isBn) "লস: -${CurrencyFormatter.bdtLocalized(kotlin.math.abs(line.profit), languageCode)}"
                                        else "Loss: -${CurrencyFormatter.bdtLocalized(kotlin.math.abs(line.profit), languageCode)}"
                                    }
                                    val detailText = if (isBn) {
                                        "কেনা: ${CurrencyFormatter.bdtLocalized(line.buyTotal, languageCode)} • বিক্রি: ${CurrencyFormatter.bdtLocalized(line.sellTotal, languageCode)} • $pLabel"
                                    } else {
                                        "Buy: ${CurrencyFormatter.bdtLocalized(line.buyTotal, languageCode)} • Sell: ${CurrencyFormatter.bdtLocalized(line.sellTotal, languageCode)} • $pLabel"
                                    }
                                    Text(
                                        text = detailText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (lineIsProfit) SuccessGreen else ErrorRed
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue)
            ) {
                Text(t.close, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun BreakdownRow(
    label: String,
    value: String,
    valueColor: Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor
        )
    }
}
