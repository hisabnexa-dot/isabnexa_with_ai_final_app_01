package com.example.ui.screens.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.data.CashCalculator
import com.example.core.data.CashLedgerPeriod
import com.example.core.model.CustomerDto
import com.example.core.model.ExpenseDto
import com.example.core.model.IncomeDto
import com.example.core.model.InvoiceDto
import com.example.core.model.PaymentDto
import com.example.core.model.ProductDto
import com.example.core.model.SaleDto
import com.example.core.model.StockEntryVoucherDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.FinanceMetricsHelper
import com.example.core.util.L10n
import com.example.core.util.ProductSpecUtils
import com.example.core.util.PurchaseMetricsCalculator
import com.example.core.util.StockSyncUtils
import com.example.ui.components.*
import com.example.ui.screens.finance.ConfirmDeleteExpenseDialog
import com.example.ui.screens.finance.ExpenseEditorDialog
import com.example.ui.screens.finance.FullScreenInvoiceDialog
import com.example.ui.screens.inventory.AddProductDialog
import com.example.ui.screens.inventory.FullScreenStockVoucherDialog
import com.example.ui.screens.inventory.buildUnifiedStockVouchers
import com.example.ui.screens.settings.AddSalesmanDialog
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel
import com.example.ui.viewmodel.ManualSaleLineInput

@Composable
fun DashboardScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String,
    onNavigate: (String) -> Unit,
    onAddProductClick: () -> Unit,
    onRefresh: () -> Unit
) {
    val t = L10n.of(languageCode)
    val dash = state.dashboard
    val selectedDateKey = state.selectedDateKey
    val todayKey = DateUtils.todayKey()
    val isViewingToday = selectedDateKey == todayKey
    val isSalesman = state.capabilities.roleId == "sales_staff"

    var periodTab by remember { mutableStateOf("daily") } // "daily", "monthly", "yearly"
    var showDatePicker by remember { mutableStateOf(false) }
    var showDailyExpenseDialog by remember { mutableStateOf(false) }
    var presetExpenseCategory by remember { mutableStateOf<String?>(null) }
    var expenseDialogDateKey by remember { mutableStateOf<String?>(null) }
    var showProfitLossDialogMode by remember { mutableStateOf<Boolean?>(null) } // true=Profit, false=Loss
    var showManualSaleDialog by remember { mutableStateOf(false) }
    var showAddDueDialog by remember { mutableStateOf(false) }
    var showAddSalesmanDialog by remember { mutableStateOf(false) }
    var previewHomeInvoice by remember { mutableStateOf<InvoiceDto?>(null) }
    var previewHomeStockVoucher by remember { mutableStateOf<StockEntryVoucherDto?>(null) }
    var editingHomeStockProduct by remember { mutableStateOf<ProductDto?>(null) }
    var detailRequest by remember { mutableStateOf<HomeDetailFilterRequest?>(null) }
    var editingDetailExpense by remember { mutableStateOf<ExpenseDto?>(null) }
    var deletingDetailExpense by remember { mutableStateOf<ExpenseDto?>(null) }
    var showPayableDueDialog by remember { mutableStateOf(false) }

    val cashEntries by vm.cashEntries.collectAsState()
    val cashSummary = remember(state.sales, state.payments, state.expenses, cashEntries, todayKey) {
        CashCalculator.computeSummary(
            sales = state.sales,
            payments = state.payments,
            expenses = state.expenses,
            manualEntries = cashEntries,
            period = CashLedgerPeriod.TODAY,
            anchorDateKey = todayKey
        )
    }

    val homeStockVouchers = remember(
        state.stockVouchers,
        state.stockMovements,
        state.products,
        state.purchases,
        state.sales,
        state.invoices,
        state.deletedVoucherIds,
        languageCode
    ) {
        buildUnifiedStockVouchers(state = state, isBn = languageCode == "bn")
    }
    val payableSummary = remember(state.purchases, state.suppliers, homeStockVouchers, state.expenses, todayKey) {
        PayableDueCalculator.compute(
            purchases = state.purchases,
            suppliers = state.suppliers,
            stockVouchers = homeStockVouchers,
            expenses = state.expenses,
            todayKey = todayKey
        )
    }

    var lastManualSaleTrigger by remember { mutableIntStateOf(state.openManualSaleTrigger) }
    var lastAddDueTrigger by remember { mutableIntStateOf(state.openAddDueTrigger) }
    var lastDailyExpenseTrigger by remember { mutableIntStateOf(state.openDailyExpenseTrigger) }

    LaunchedEffect(state.openManualSaleTrigger) {
        if (state.openManualSaleTrigger > lastManualSaleTrigger) {
            lastManualSaleTrigger = state.openManualSaleTrigger
            showManualSaleDialog = true
        }
    }
    LaunchedEffect(state.openAddDueTrigger) {
        if (state.openAddDueTrigger > lastAddDueTrigger) {
            lastAddDueTrigger = state.openAddDueTrigger
            showAddDueDialog = true
        }
    }
    LaunchedEffect(state.openDailyExpenseTrigger) {
        if (state.openDailyExpenseTrigger > lastDailyExpenseTrigger) {
            lastDailyExpenseTrigger = state.openDailyExpenseTrigger
            showDailyExpenseDialog = true
        }
    }

    // Real stock totals & alert counts from active product catalog (excluding system manual-sale SKU & inactive/deleted products)
    val realProducts = remember(state.products) {
        state.products
            .distinctBy { it.id }
            .filterNot {
                it.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true) ||
                    it.status.equals("inactive", ignoreCase = true)
            }
    }
    val totalStockQty = remember(realProducts) {
        realProducts.sumOf { it.stockQuantity.coerceAtLeast(0.0) }
    }
    val outOfStockCount = remember(realProducts) {
        realProducts.count { it.stockQuantity <= 0.0 }
    }
    val lowStockCount = remember(realProducts) {
        realProducts.count { it.stockQuantity > 0.0 && it.stockQuantity <= it.minStock }
    }
    val latestVoucherCostByProdId = remember(state.stockVouchers, state.deletedVoucherIds) {
        StockSyncUtils.latestVoucherUnitCostByProduct(
            stockVouchers = state.stockVouchers,
            deletedVoucherIds = state.deletedVoucherIds
        )
    }
    val manualSaleStockCostValue = remember(state.sales, state.stockMovements, state.invoices, state.products) {
        PurchaseMetricsCalculator.manualSalePurchaseCostNotInOnHandStock(
            sales = state.sales,
            stockMovements = state.stockMovements,
            invoices = state.invoices,
            products = state.products
        )
    }
    val totalStockCostValue = remember(realProducts, latestVoucherCostByProdId, manualSaleStockCostValue) {
        realProducts.sumOf { prod ->
            val unitCost = prod.purchasePrice?.takeIf { it > 0.0 }
                ?: latestVoucherCostByProdId[prod.id]
                ?: 0.0
            (prod.stockQuantity.coerceAtLeast(0.0) * unitCost).coerceAtLeast(0.0)
        } + manualSaleStockCostValue
    }
    val totalStockSellingValue = remember(realProducts) {
        realProducts.sumOf { prod ->
            (prod.stockQuantity.coerceAtLeast(0.0) * prod.sellingPrice).coerceAtLeast(0.0)
        }
    }
    val totalStockValue = if (state.capabilities.canViewPurchasePrice) totalStockCostValue else totalStockSellingValue

    // Compute accurate daily, monthly, yearly & monthly-product-entry totals
    val dateStats = remember(
        state.sales,
        state.purchases,
        state.expenses,
        state.incomeList,
        state.payments,
        state.invoices,
        state.products,
        state.stockMovements,
        state.stockVouchers,
        state.deletedVoucherIds,
        state.capabilities.canViewPurchasePrice,
        homeStockVouchers,
        selectedDateKey,
        todayKey,
        periodTab
    ) {
        val uniqueSales = state.sales.distinctBy { it.id }
        val uniquePurchases = state.purchases.distinctBy { it.id }
        val uniqueExpenses = state.expenses.distinctBy { it.id }
        val uniqueIncome = state.incomeList.distinctBy { it.id }
        val uniquePayments = state.payments.distinctBy { it.id }
        val uniqueInvoices = state.invoices.distinctBy { it.id }
        val uniqueMovements = state.stockMovements.distinctBy { it.id }

        val dateSales = uniqueSales.filter { DateUtils.isSameLocalDate(it.createdAt, selectedDateKey) }
        val monthSales = uniqueSales.filter { DateUtils.isSameLocalMonth(it.createdAt, selectedDateKey) }
        val yearSales = uniqueSales.filter { DateUtils.isSameLocalYear(it.createdAt, selectedDateKey) }

        val dateAllExpenses = uniqueExpenses.filter { it.expenseDate == selectedDateKey }
        val monthAllExpenses = uniqueExpenses.filter { DateUtils.isSameLocalMonth(it.expenseDate, selectedDateKey) }
        val yearAllExpenses = uniqueExpenses.filter { DateUtils.isSameLocalYear(it.expenseDate, selectedDateKey) }

        val dateShopExpenses = dateAllExpenses.filterNot {
            FinanceMetricsHelper.isLossExpenseCategory(it.category) ||
                FinanceMetricsHelper.isCashTransferOrDepositExpense(it.category, it.description)
        }
        val monthShopExpenses = monthAllExpenses.filterNot {
            FinanceMetricsHelper.isLossExpenseCategory(it.category) ||
                FinanceMetricsHelper.isCashTransferOrDepositExpense(it.category, it.description)
        }
        val yearShopExpenses = yearAllExpenses.filterNot {
            FinanceMetricsHelper.isLossExpenseCategory(it.category) ||
                FinanceMetricsHelper.isCashTransferOrDepositExpense(it.category, it.description)
        }

        val dateManualLosses = dateAllExpenses.filter { FinanceMetricsHelper.isLossExpenseCategory(it.category) }
        val monthManualLosses = monthAllExpenses.filter { FinanceMetricsHelper.isLossExpenseCategory(it.category) }
        val yearManualLosses = yearAllExpenses.filter { FinanceMetricsHelper.isLossExpenseCategory(it.category) }

        val dateIncome = uniqueIncome.filter { it.incomeDate == selectedDateKey }
        val monthIncome = uniqueIncome.filter { DateUtils.isSameLocalMonth(it.incomeDate, selectedDateKey) }
        val yearIncome = uniqueIncome.filter { DateUtils.isSameLocalYear(it.incomeDate, selectedDateKey) }

        val purchaseTotals = PurchaseMetricsCalculator.computeTotals(
            purchases = uniquePurchases,
            stockVouchers = state.stockVouchers,
            stockMovements = uniqueMovements,
            products = realProducts,
            targetDateKey = selectedDateKey,
            deletedVoucherIds = state.deletedVoucherIds,
            sales = uniqueSales,
            invoices = uniqueInvoices
        )

        val daySalesTotal = dateSales.sumOf { it.grandTotal }
        val monthSalesTotal = monthSales.sumOf { it.grandTotal }
        val yearSalesTotal = yearSales.sumOf { it.grandTotal }
        val allTimeSalesTotal = uniqueSales.sumOf { it.grandTotal }

        val dayPurchasesTotal = purchaseTotals.day
        val monthPurchasesTotal = purchaseTotals.month

        val dayCogs = dateSales.sumOf { sale ->
            sale.costOfGoodsSold ?: ((sale.grandTotal - sale.vatAmount) - FinanceMetricsHelper.effectiveSaleProfit(sale)).coerceAtLeast(0.0)
        }
        val dayShopExpenseTotal = dateShopExpenses.sumOf { it.amount }
        val monthShopExpenseTotal = monthShopExpenses.sumOf { it.amount }
        val yearShopExpenseTotal = yearShopExpenses.sumOf { it.amount }
        val allTimeShopExpenseTotal = uniqueExpenses
            .filterNot {
                FinanceMetricsHelper.isLossExpenseCategory(it.category) ||
                    FinanceMetricsHelper.isCashTransferOrDepositExpense(it.category, it.description)
            }
            .sumOf { it.amount }

        val dayManualLossTotal = dateManualLosses.sumOf { it.amount }
        val monthManualLossTotal = monthManualLosses.sumOf { it.amount }
        val yearManualLossTotal = yearManualLosses.sumOf { it.amount }

        val dayIncomeTotal = dateIncome.sumOf { it.amount }
        val monthIncomeTotal = monthIncome.sumOf { it.amount }
        val yearIncomeTotal = yearIncome.sumOf { it.amount }

        val dayRawSalesProfit = dateSales.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it) }
        val monthRawSalesProfit = monthSales.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it) }
        val yearRawSalesProfit = yearSales.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it) }

        val dayTotalProfit = dateSales.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it).coerceAtLeast(0.0) } + dayIncomeTotal
        val monthTotalProfit = monthSales.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it).coerceAtLeast(0.0) } + monthIncomeTotal
        val yearTotalProfit = yearSales.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it).coerceAtLeast(0.0) } + yearIncomeTotal
        val dayTotalLoss = dayManualLossTotal + dateSales.sumOf { (-FinanceMetricsHelper.effectiveSaleProfit(it)).coerceAtLeast(0.0) }
        val monthTotalLoss = monthManualLossTotal + monthSales.sumOf { (-FinanceMetricsHelper.effectiveSaleProfit(it)).coerceAtLeast(0.0) }
        val yearTotalLoss = yearManualLossTotal + yearSales.sumOf { (-FinanceMetricsHelper.effectiveSaleProfit(it)).coerceAtLeast(0.0) }

        val dayNetProfit = dayRawSalesProfit + dayIncomeTotal - dayShopExpenseTotal - dayManualLossTotal
        val monthNetProfit = monthRawSalesProfit + monthIncomeTotal - monthShopExpenseTotal - monthManualLossTotal
        val yearNetProfit = yearRawSalesProfit + yearIncomeTotal - yearShopExpenseTotal - yearManualLossTotal

        val dayRevenue = daySalesTotal + dayIncomeTotal
        val monthRevenue = monthSalesTotal + monthIncomeTotal

        val monthNewDue = monthSales.sumOf { it.dueAmount }
        val isStandaloneCustomerPayment: (PaymentDto) -> Boolean = { p ->
            p.partyType == "customer" &&
                p.direction == "in" &&
                !p.receiptNumber.startsWith("RCP-", ignoreCase = true) &&
                !p.referenceNote.trim().equals("Sale payment", ignoreCase = true)
        }
        val dayDueCollected = uniquePayments
            .filter {
                isStandaloneCustomerPayment(it) &&
                    DateUtils.isSameLocalDate(it.createdAt, selectedDateKey)
            }
            .sumOf { it.amount }
        val monthDueCollected = uniquePayments
            .filter {
                isStandaloneCustomerPayment(it) &&
                    DateUtils.isSameLocalMonth(it.createdAt, selectedDateKey)
            }
            .sumOf { it.amount }
        val yearDueCollected = uniquePayments
            .filter {
                isStandaloneCustomerPayment(it) &&
                    DateUtils.isSameLocalYear(it.createdAt, selectedDateKey)
            }
            .sumOf { it.amount }

        val dayCashCollected = dateSales.sumOf { it.paidAmount } + dayDueCollected
        val monthCashCollected = monthSales.sumOf { it.paidAmount } + monthDueCollected
        val yearCashCollected = yearSales.sumOf { it.paidAmount } + yearDueCollected

        val dayInvoiceCount = com.example.core.util.InvoiceSyncUtils.countUnifiedSalesInvoicesMatching(
            invoices = uniqueInvoices,
            sales = uniqueSales
        ) { DateUtils.isSameLocalDate(it, selectedDateKey) }
        val monthInvoiceCount = com.example.core.util.InvoiceSyncUtils.countUnifiedSalesInvoicesMatching(
            invoices = uniqueInvoices,
            sales = uniqueSales
        ) { DateUtils.isSameLocalMonth(it, selectedDateKey) }

        val dayStockVouchers = homeStockVouchers.filter { DateUtils.isSameLocalDate(it.createdAt, selectedDateKey) }

        val stockEntryRecords = StockSyncUtils.buildStockEntryRecords(
            products = realProducts,
            stockMovements = uniqueMovements,
            stockVouchers = state.stockVouchers,
            deletedVoucherIds = state.deletedVoucherIds,
            canViewPurchasePrice = state.capabilities.canViewPurchasePrice
        )

        var dayEntryQty = 0.0
        var dayEntryValue = 0.0
        val dayEntryProdIds = mutableSetOf<String>()
        var monthEntryQty = 0.0
        var monthEntryValue = 0.0
        val unmatchedManualPurchases = PurchaseMetricsCalculator.unmatchedManualSalePurchases(
            sales = uniqueSales,
            purchases = uniquePurchases,
            stockMovements = uniqueMovements,
            invoices = uniqueInvoices
        )
        stockEntryRecords.forEach { entry ->
            if (DateUtils.isSameLocalDate(entry.createdAt, selectedDateKey)) {
                dayEntryQty += entry.quantity
                dayEntryValue += entry.totalValue
                dayEntryProdIds += entry.productId
            }
            if (DateUtils.isSameLocalMonth(entry.createdAt, selectedDateKey)) {
                monthEntryQty += entry.quantity
                monthEntryValue += entry.totalValue
            }
        }
        val manualDayEntryValue = if (state.capabilities.canViewPurchasePrice) {
            unmatchedManualPurchases
                .filter { (sale, _) -> DateUtils.isSameLocalDate(sale.createdAt, selectedDateKey) }
                .sumOf { it.second }
        } else 0.0
        val manualMonthEntryValue = if (state.capabilities.canViewPurchasePrice) {
            unmatchedManualPurchases
                .filter { (sale, _) -> DateUtils.isSameLocalMonth(sale.createdAt, selectedDateKey) }
                .sumOf { it.second }
        } else 0.0
        dayEntryValue += manualDayEntryValue
        monthEntryValue += manualMonthEntryValue
        val dayNewDue = dateSales.sumOf { it.dueAmount }
        val allTimeTotalProfit = uniqueSales.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it).coerceAtLeast(0.0) } +
            uniqueIncome.sumOf { it.amount }
        val allTimeTotalLoss = uniqueExpenses
            .filter { FinanceMetricsHelper.isLossExpenseCategory(it.category) }
            .sumOf { it.amount } +
            uniqueSales.sumOf { (-FinanceMetricsHelper.effectiveSaleProfit(it)).coerceAtLeast(0.0) }
        val monthStockVoucherCount = homeStockVouchers.count { DateUtils.isSameLocalMonth(it.createdAt, selectedDateKey) }

        val periodSales = when (periodTab) {
            "monthly" -> monthSalesTotal
            "yearly" -> yearSalesTotal
            else -> daySalesTotal
        }
        val periodCashCollected = when (periodTab) {
            "monthly" -> monthCashCollected
            "yearly" -> yearCashCollected
            else -> dayCashCollected
        }
        val periodPurchases = when (periodTab) {
            "monthly" -> monthPurchasesTotal
            "yearly" -> purchaseTotals.year
            else -> dayPurchasesTotal
        }
        val periodRevenue = when (periodTab) {
            "monthly" -> monthRevenue
            "yearly" -> yearSalesTotal + yearIncomeTotal
            else -> dayRevenue
        }
        val periodProfit = when (periodTab) {
            "monthly" -> monthNetProfit
            "yearly" -> yearNetProfit
            else -> dayNetProfit
        }
        val periodTotalProfit = when (periodTab) {
            "monthly" -> monthTotalProfit
            "yearly" -> yearTotalProfit
            else -> dayTotalProfit
        }
        val periodTotalLoss = when (periodTab) {
            "monthly" -> monthTotalLoss
            "yearly" -> yearTotalLoss
            else -> dayTotalLoss
        }

        // Fixed current-month / current-year metrics anchored to todayKey (NOT affected by top date bar)
        val curDaySalesList = uniqueSales.filter { DateUtils.isSameLocalDate(it.createdAt, todayKey) }
        val curMonthSalesList = uniqueSales.filter { DateUtils.isSameLocalMonth(it.createdAt, todayKey) }
        val curYearSalesList = uniqueSales.filter { DateUtils.isSameLocalYear(it.createdAt, todayKey) }
        val curMonthSalesTotal = curMonthSalesList.sumOf { it.grandTotal }
        val curYearSalesTotal = curYearSalesList.sumOf { it.grandTotal }

        val curPurchasesTotals = PurchaseMetricsCalculator.computeTotals(
            purchases = uniquePurchases,
            stockVouchers = state.stockVouchers,
            stockMovements = uniqueMovements,
            products = realProducts,
            targetDateKey = todayKey,
            deletedVoucherIds = state.deletedVoucherIds,
            sales = uniqueSales,
            invoices = uniqueInvoices
        )

        var curMonthEntryQty = 0.0
        var curMonthEntryValue = 0.0
        val curMonthEntryProdIds = mutableSetOf<String>()
        var curYearEntryQty = 0.0
        var curYearEntryValue = 0.0
        stockEntryRecords.forEach { entry ->
            if (DateUtils.isSameLocalMonth(entry.createdAt, todayKey)) {
                curMonthEntryQty += entry.quantity
                curMonthEntryValue += entry.totalValue
                curMonthEntryProdIds += entry.productId
            }
            if (DateUtils.isSameLocalYear(entry.createdAt, todayKey)) {
                curYearEntryQty += entry.quantity
                curYearEntryValue += entry.totalValue
            }
        }
        val manualCurMonthEntryValue = if (state.capabilities.canViewPurchasePrice) {
            unmatchedManualPurchases
                .filter { (sale, _) -> DateUtils.isSameLocalMonth(sale.createdAt, todayKey) }
                .sumOf { it.second }
        } else 0.0
        val manualCurYearEntryValue = if (state.capabilities.canViewPurchasePrice) {
            unmatchedManualPurchases
                .filter { (sale, _) -> DateUtils.isSameLocalYear(sale.createdAt, todayKey) }
                .sumOf { it.second }
        } else 0.0
        curMonthEntryValue += manualCurMonthEntryValue
        curYearEntryValue += manualCurYearEntryValue

        val curMonthIncomeTotal = uniqueIncome
            .filter { DateUtils.isSameLocalMonth(it.incomeDate, todayKey) }
            .sumOf { it.amount }
        val curYearIncomeTotal = uniqueIncome
            .filter { DateUtils.isSameLocalYear(it.incomeDate, todayKey) }
            .sumOf { it.amount }
        val curMonthManualLossTotal = uniqueExpenses
            .filter { FinanceMetricsHelper.isLossExpenseCategory(it.category) && DateUtils.isSameLocalMonth(it.expenseDate, todayKey) }
            .sumOf { it.amount }
        val curYearManualLossTotal = uniqueExpenses
            .filter { FinanceMetricsHelper.isLossExpenseCategory(it.category) && DateUtils.isSameLocalYear(it.expenseDate, todayKey) }
            .sumOf { it.amount }

        val curMonthTotalProfit = curMonthSalesList.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it).coerceAtLeast(0.0) } + curMonthIncomeTotal
        val curYearTotalProfit = curYearSalesList.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it).coerceAtLeast(0.0) } + curYearIncomeTotal
        val curMonthTotalLoss = curMonthManualLossTotal + curMonthSalesList.sumOf { (-FinanceMetricsHelper.effectiveSaleProfit(it)).coerceAtLeast(0.0) }
        val curYearTotalLoss = curYearManualLossTotal + curYearSalesList.sumOf { (-FinanceMetricsHelper.effectiveSaleProfit(it)).coerceAtLeast(0.0) }
        val curTodayNewDue = curDaySalesList.sumOf { it.dueAmount }
        val curMonthNewDue = curMonthSalesList.sumOf { it.dueAmount }

        DashboardComputedStats(
            selectedDateSales = daySalesTotal,
            selectedMonthSales = monthSalesTotal,
            selectedYearSales = yearSalesTotal,
            allTimeSales = allTimeSalesTotal,
            selectedDateCashCollected = dayCashCollected,
            selectedDateCogs = dayCogs,
            selectedDateExpense = dayShopExpenseTotal,
            selectedMonthExpense = monthShopExpenseTotal,
            allTimeExpense = allTimeShopExpenseTotal,
            selectedDateTotalProfit = dayTotalProfit,
            selectedMonthTotalProfit = monthTotalProfit,
            allTimeTotalProfit = allTimeTotalProfit,
            selectedDateTotalLoss = dayTotalLoss,
            selectedMonthTotalLoss = monthTotalLoss,
            allTimeTotalLoss = allTimeTotalLoss,
            selectedDateTotalCosting = dayCogs + dayShopExpenseTotal,
            selectedDateNetProfit = dayNetProfit,
            selectedMonthNetProfit = monthNetProfit,
            selectedDatePurchases = dayPurchasesTotal,
            selectedMonthPurchases = monthPurchasesTotal,
            selectedDateRevenue = dayRevenue,
            selectedMonthRevenue = monthRevenue,
            selectedDateNewDue = dayNewDue,
            selectedMonthNewDue = monthNewDue,
            selectedMonthDueCollected = monthDueCollected,
            selectedDateInvoiceCount = dayInvoiceCount,
            selectedMonthInvoiceCount = monthInvoiceCount,
            selectedDateStockVoucherCount = dayStockVouchers.size,
            selectedMonthStockVoucherCount = monthStockVoucherCount,
            selectedDateStockEntryQty = dayEntryQty,
            selectedDateStockEntryValue = dayEntryValue,
            selectedDateStockEntryItemCount = dayEntryProdIds.size,
            selectedMonthProductEntryQty = monthEntryQty,
            selectedMonthProductEntryValue = monthEntryValue,
            periodSales = periodSales,
            periodCashCollected = periodCashCollected,
            periodRevenue = periodRevenue,
            periodPurchases = periodPurchases,
            periodProfit = periodProfit,
            periodTotalProfit = periodTotalProfit,
            periodTotalLoss = periodTotalLoss,
            currentMonthSales = curMonthSalesTotal,
            currentYearSales = curYearSalesTotal,
            currentMonthPurchases = curPurchasesTotals.month,
            currentYearPurchases = curPurchasesTotals.year,
            currentMonthStockEntryValue = curMonthEntryValue,
            currentMonthStockEntryQty = curMonthEntryQty,
            currentMonthStockEntryItemCount = curMonthEntryProdIds.size,
            currentYearStockEntryValue = curYearEntryValue,
            currentYearStockEntryQty = curYearEntryQty,
            currentMonthTotalProfit = curMonthTotalProfit,
            currentYearTotalProfit = curYearTotalProfit,
            currentMonthTotalLoss = curMonthTotalLoss,
            currentYearTotalLoss = curYearTotalLoss,
            todayNewDue = curTodayNewDue,
            currentMonthNewDue = curMonthNewDue,
            selectedDateSalesList = dateSales,
            selectedDateShopExpensesList = dateShopExpenses,
            selectedDateLossesList = dateManualLosses,
            selectedDateIncomeList = dateIncome,
            selectedDateStockVouchersList = dayStockVouchers
        )
    }

    val isBn = languageCode == "bn"
    val pcsUnit = if (isBn) "পিস" else "pcs"
    val prettySelectedDate = remember(selectedDateKey, languageCode) {
        DateUtils.displayDatePretty(selectedDateKey, languageCode)
    }
    val periodLabel = when (periodTab) {
        "monthly" -> t.monthly
        "yearly" -> t.yearly
        else -> t.daily
    }
    val listState = rememberLazyListState()
    val heroColor = PrimaryBlue

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. CRISP WHITE DATE SELECTOR PILL BAR (matches reference design)
        item(key = "dash_date_bar") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { vm.setSelectedDateKey(DateUtils.shiftDate(selectedDateKey, -1)) },
                        modifier = Modifier.testTag("date_prev_btn")
                    ) {
                        Icon(
                            Icons.Rounded.ChevronLeft,
                            contentDescription = t.back,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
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
                            text = prettySelectedDate,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            Icons.Rounded.ArrowDropDown,
                            contentDescription = null,
                            tint = SecondaryTextSlate,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (!isViewingToday) {
                        TextButton(
                            onClick = { vm.setSelectedDateKey(todayKey) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(t.today, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                        }
                    }

                    IconButton(
                        onClick = { vm.setSelectedDateKey(DateUtils.shiftDate(selectedDateKey, 1)) },
                        modifier = Modifier.testTag("date_next_btn")
                    ) {
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = t.next,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        val caps = state.capabilities
        val canViewProfitHero = caps.canViewProfit
        val canViewLossHero = caps.canViewDashLoss
        val canViewSalesHero = caps.canViewDashMonthSales
        val canViewPurchaseHero = caps.canViewDashMonthPurchase
        val canViewStockValueHero = caps.canViewDashStockValue
        val canViewStockItemsHero = caps.canViewDashStockItems
        val showHeroCard = canViewSalesHero || canViewPurchaseHero || canViewProfitHero || canViewLossHero || canViewStockValueHero

        // 2. 2x2 TIGHT SPLIT HERO GRID (outer corners rounded, inner corners sharp) + DAILY EXPENSE & CASH CARD
        val showExpenseOrCashCard = caps.canViewDashExpense || caps.canViewDashCash
        if (showHeroCard || showExpenseOrCashCard) {
            item(key = "dash_hero_card") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val topGridVisible = canViewSalesHero || canViewPurchaseHero || canViewProfitHero || canViewLossHero
                    if (topGridVisible) {
                        val heroMode = "day"
                        val heroSales = dateStats.selectedDateSales
                        val heroPurchases = dateStats.selectedDatePurchases
                        val heroProfit = dateStats.selectedDateTotalProfit
                        val heroLoss = dateStats.selectedDateTotalLoss
                        val dayPrefix = if (isViewingToday) {
                            if (isBn) "আজকের" else "Today's"
                        } else {
                            if (isBn) "সেদিনের" else "Day's"
                        }
                        val onHeroText = if (PrimaryBlue.luminance() > 0.55f) Color(0xFF0F172A) else Color.White
                        val heroGlowBase = if (PrimaryBlue.luminance() > 0.85f) Color(0xFF64748B) else PrimaryBlue
                        val heroTopColor = lerp(PrimaryBlue, Color.White, 0.10f)
                        val heroBottomColor = lerp(PrimaryBlue, Color.Black, 0.06f)

                        val topLeftVisible = canViewSalesHero
                        val topRightVisible = canViewPurchaseHero
                        val bottomLeftVisible = canViewProfitHero
                        val bottomRightVisible = canViewLossHero
                        val hasTopRow = topLeftVisible || topRightVisible
                        val hasBottomRow = bottomLeftVisible || bottomRightVisible

                        val homeShapeStyle = ActiveThemeState.homeCardShape
                        val gridGap = 16.dp
                        val appBg = MaterialTheme.colorScheme.background

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(appBg),
                            contentAlignment = Alignment.Center
                        ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 264.dp)
                                .background(appBg)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(appBg),
                                verticalArrangement = Arrangement.spacedBy(gridGap)
                            ) {
                                if (hasTopRow) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(gridGap)
                                    ) {
                                        if (topLeftVisible) {
                                            HeroQuadrantTile(
                                                label = if (isBn) "$dayPrefix বিক্রি" else "$dayPrefix Sales",
                                                value = CurrencyFormatter.bdtLocalized(heroSales, languageCode),
                                                valueColor = onHeroText,
                                                icon = Icons.Rounded.PointOfSale,
                                                iconAccent = Color(0xFF2563EB),
                                                topColor = heroTopColor,
                                                bottomColor = heroBottomColor,
                                                onTileText = onHeroText,
                                                glowColor = heroGlowBase,
                                                shape = resolveHeroTileShape(
                                                    style = homeShapeStyle,
                                                    isTopLeft = true,
                                                    sharpInner = topRightVisible || hasBottomRow
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("hero_sales_cell"),
                                                onClick = {
                                                    detailRequest = HomeDetailFilterRequest(
                                                        type = HomeDetailMetricType.SALES,
                                                        initialMode = heroMode,
                                                        initialDateKey = selectedDateKey
                                                    )
                                                }
                                            )
                                        }
                                        if (topRightVisible) {
                                            HeroQuadrantTile(
                                                label = if (isBn) "$dayPrefix ক্রয়" else "$dayPrefix Purchase",
                                                value = CurrencyFormatter.bdtLocalized(heroPurchases, languageCode),
                                                valueColor = if (onHeroText == Color.White) Color(0xFFFDE68A) else Color(0xFF9A3412),
                                                icon = Icons.Rounded.ShoppingBag,
                                                iconAccent = Color(0xFFEA580C),
                                                topColor = heroTopColor,
                                                bottomColor = heroBottomColor,
                                                onTileText = onHeroText,
                                                glowColor = heroGlowBase,
                                                shape = resolveHeroTileShape(
                                                    style = homeShapeStyle,
                                                    isTopRight = true,
                                                    sharpInner = topLeftVisible || hasBottomRow
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("hero_purchase_cell"),
                                                onClick = {
                                                    detailRequest = HomeDetailFilterRequest(
                                                        type = HomeDetailMetricType.PURCHASE,
                                                        initialMode = heroMode,
                                                        initialDateKey = selectedDateKey
                                                    )
                                                }
                                            )
                                        }
                                        if (topLeftVisible != topRightVisible) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }

                                if (hasBottomRow) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(gridGap)
                                    ) {
                                        if (bottomLeftVisible) {
                                            HeroQuadrantTile(
                                                label = if (isBn) "$dayPrefix লাভ" else "$dayPrefix Profit",
                                                value = CurrencyFormatter.bdtLocalized(heroProfit, languageCode),
                                                valueColor = if (onHeroText == Color.White) Color(0xFF86EFAC) else Color(0xFF166534),
                                                icon = Icons.Rounded.TrendingUp,
                                                iconAccent = Color(0xFF16A34A),
                                                topColor = heroTopColor,
                                                bottomColor = heroBottomColor,
                                                onTileText = onHeroText,
                                                glowColor = heroGlowBase,
                                                shape = resolveHeroTileShape(
                                                    style = homeShapeStyle,
                                                    isBottomLeft = true,
                                                    sharpInner = bottomRightVisible || hasTopRow
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("hero_profit_cell"),
                                                onClick = {
                                                    detailRequest = HomeDetailFilterRequest(
                                                        type = HomeDetailMetricType.PROFIT,
                                                        initialMode = heroMode,
                                                        initialDateKey = selectedDateKey
                                                    )
                                                }
                                            )
                                        }
                                        if (bottomRightVisible) {
                                            HeroQuadrantTile(
                                                label = if (isBn) "$dayPrefix লস" else "$dayPrefix Loss",
                                                value = CurrencyFormatter.bdtLocalized(heroLoss, languageCode),
                                                valueColor = if (onHeroText == Color.White) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                                                icon = Icons.Rounded.TrendingDown,
                                                iconAccent = Color(0xFFDC2626),
                                                topColor = heroTopColor,
                                                bottomColor = heroBottomColor,
                                                onTileText = onHeroText,
                                                glowColor = heroGlowBase,
                                                shape = resolveHeroTileShape(
                                                    style = homeShapeStyle,
                                                    isBottomRight = true,
                                                    sharpInner = bottomLeftVisible || hasTopRow
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("hero_loss_cell"),
                                                onClick = {
                                                    detailRequest = HomeDetailFilterRequest(
                                                        type = HomeDetailMetricType.LOSS,
                                                        initialMode = heroMode,
                                                        initialDateKey = selectedDateKey
                                                    )
                                                }
                                            )
                                        }
                                        if (bottomLeftVisible != bottomRightVisible) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }

                    // 3. MERGED DAILY EXPENSE + CURRENT CASH CARD (same layout & theme color, now with vibrant colorful icons!)
                    if (showExpenseOrCashCard) {
                        val onThemeMerged = if (PrimaryBlue.luminance() > 0.55f) Color(0xFF1C1917) else Color.White
                        val onThemeMergedMuted = onThemeMerged.copy(alpha = 0.85f)
                        val expAccent = Color(0xFFEA580C)
                        val cashAccent = Color(0xFF059669)
                        val glowColor = if (PrimaryBlue.luminance() > 0.85f) Color(0xFF64748B) else PrimaryBlue
                        val cashSubText = buildString {
                            if (isBn) {
                                append("আজ বিক্রি ${CurrencyFormatter.bdtLocalized(cashSummary.todaySalesPaidIn, languageCode)}")
                                append(" • খরচ ${CurrencyFormatter.bdtLocalized(cashSummary.todayExpenseOut, languageCode)}")
                                if (cashSummary.todayDepositOut > 0.0) {
                                    append(" • জমা ${CurrencyFormatter.bdtLocalized(cashSummary.todayDepositOut, languageCode)}")
                                }
                            } else {
                                append("Sales ${CurrencyFormatter.bdt(cashSummary.todaySalesPaidIn)}")
                                append(" • Exp ${CurrencyFormatter.bdt(cashSummary.todayExpenseOut)}")
                                if (cashSummary.todayDepositOut > 0.0) {
                                    append(" • Dep ${CurrencyFormatter.bdt(cashSummary.todayDepositOut)}")
                                }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = PrimaryBlue,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .homeBacklitGlow(
                                    glowColor = glowColor,
                                    cornerRadiusDp = 16.dp,
                                    alphaScale = 0.72f
                                )
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (caps.canViewDashExpense) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                detailRequest = HomeDetailFilterRequest(
                                                    type = HomeDetailMetricType.EXPENSE,
                                                    initialMode = "day",
                                                    initialDateKey = selectedDateKey
                                                )
                                            }
                                            .padding(start = 14.dp, top = 11.dp, end = 6.dp, bottom = 10.dp)
                                            .testTag("dash_daily_expense_btn"),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(CircleShape)
                                                    .background(lerp(Color.White, expAccent, 0.14f))
                                                    .border(1.2.dp, expAccent.copy(alpha = 0.45f), CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ReceiptLong,
                                                    contentDescription = t.dailyShopExpense,
                                                    tint = expAccent,
                                                    modifier = Modifier.size(21.dp)
                                                )
                                            }
                                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                Text(
                                                    text = t.dailyShopExpense,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = onThemeMerged,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "$prettySelectedDate • ${if (isBn) "মাস" else "Mo"}: ${CurrencyFormatter.bdtLocalized(dateStats.selectedMonthExpense, languageCode)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 10.5.sp,
                                                    color = onThemeMergedMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = CurrencyFormatter.bdtLocalized(dateStats.selectedDateExpense, languageCode),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontSize = 17.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = onThemeMerged,
                                                maxLines = 1
                                            )
                                            IconButton(
                                                onClick = {
                                                    if (caps.canManageExpenses) {
                                                        presetExpenseCategory = null
                                                        expenseDialogDateKey = selectedDateKey
                                                        showDailyExpenseDialog = true
                                                    }
                                                },
                                                modifier = Modifier.testTag("dash_daily_expense_quick_add_btn")
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .background(onThemeMerged.copy(alpha = 0.22f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Add,
                                                        contentDescription = t.dailyShopExpense,
                                                        tint = onThemeMerged,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (caps.canViewDashExpense && caps.canViewDashCash) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 18.dp),
                                        thickness = 0.9.dp,
                                        color = onThemeMerged.copy(alpha = 0.22f)
                                    )
                                }

                                if (caps.canViewDashCash) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = caps.canViewCashLedger) {
                                                if (caps.canViewCashLedger) onNavigate("cash_ledger")
                                            }
                                            .padding(horizontal = 14.dp, vertical = 11.dp)
                                            .testTag("dash_cash_banner_card"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(lerp(Color.White, cashAccent, 0.14f))
                                                .border(1.2.dp, cashAccent.copy(alpha = 0.45f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AccountBalanceWallet,
                                                contentDescription = if (isBn) "এখন ক্যাশ আছে" else "Current Cash",
                                                tint = cashAccent,
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(1.dp)
                                        ) {
                                            Text(
                                                text = if (isBn) "এখন ক্যাশ আছে" else "Current Cash",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = onThemeMergedMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = CurrencyFormatter.bdtLocalized(cashSummary.allTimeCurrentCash, languageCode),
                                                fontSize = 19.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = onThemeMerged,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = cashSubText,
                                                fontSize = 10.5.sp,
                                                color = onThemeMergedMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (caps.canViewCashLedger) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = onThemeMerged.copy(alpha = 0.16f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Text(
                                                        text = if (isBn) "বিস্তারিত" else "Details",
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = onThemeMerged
                                                    )
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                        contentDescription = null,
                                                        tint = onThemeMerged,
                                                        modifier = Modifier.size(13.dp)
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
        }

        // Dynamic Permission-Driven Grouped Full-Width White List Sections with Theme-Colored Backlit Glow
        val realItemCountLabel = DateUtils.localizeDigits(realProducts.size.toString(), languageCode)
        val realStockQtyLabel = StockSyncUtils.formatQuantity(totalStockQty, languageCode)
        val curYearStockQtyLabel = StockSyncUtils.formatQuantity(dateStats.currentYearStockEntryQty, languageCode)

        data class HomeGroupRowSpec(
            val key: String,
            val title: String,
            val value: String? = null,
            val subtitle: String,
            val icon: ImageVector,
            val accent: Color,
            val valueColor: Color? = null,
            val testTag: String,
            val onClick: () -> Unit
        )

        val monthYearItems = buildList {
            if (caps.canViewDashMonthSales) {
                add(
                    HomeGroupRowSpec(
                        key = "month_sales",
                        title = if (isBn) "এই মাসের মোট বিক্রি" else "This Month Sales",
                        value = CurrencyFormatter.bdtLocalized(dateStats.currentMonthSales, languageCode),
                        subtitle = "${if (isBn) "বছর" else "Year"}: ${CurrencyFormatter.bdtLocalized(dateStats.currentYearSales, languageCode)}",
                        icon = Icons.Rounded.PointOfSale,
                        accent = Color(0xFF2563EB),
                        testTag = "dash_month_sales_card",
                        onClick = {
                            detailRequest = HomeDetailFilterRequest(
                                type = HomeDetailMetricType.SALES,
                                initialMode = "month",
                                initialDateKey = todayKey
                            )
                        }
                    )
                )
            }
            if (caps.canViewDashMonthPurchase) {
                val authoritativeTotalPurchase = if (state.dashboard.totalPurchases > 0.0) {
                    state.dashboard.totalPurchases
                } else {
                    dateStats.currentYearPurchases
                }
                add(
                    HomeGroupRowSpec(
                        key = "month_purchase",
                        title = if (isBn) "এই মাসের মোট ক্রয়" else "This Month Purchase",
                        value = CurrencyFormatter.bdtLocalized(dateStats.currentMonthPurchases, languageCode),
                        subtitle = "${if (isBn) "বছর / মোট" else "Total"}: ${CurrencyFormatter.bdtLocalized(authoritativeTotalPurchase, languageCode)}",
                        icon = Icons.Rounded.ShoppingBag,
                        accent = Color(0xFFEA580C),
                        testTag = "dash_month_purchase_card",
                        onClick = {
                            detailRequest = HomeDetailFilterRequest(
                                type = HomeDetailMetricType.PURCHASE,
                                initialMode = "month",
                                initialDateKey = todayKey
                            )
                        }
                    )
                )
            }
            if (canViewProfitHero) {
                add(
                    HomeGroupRowSpec(
                        key = "month_profit",
                        title = if (isBn) "এই মাসের লাভ" else "This Month Profit",
                        value = CurrencyFormatter.bdtLocalized(dateStats.currentMonthTotalProfit, languageCode),
                        subtitle = "${if (isBn) "বছর" else "Year"}: ${CurrencyFormatter.bdtLocalized(dateStats.currentYearTotalProfit, languageCode)}",
                        icon = Icons.Rounded.ArrowCircleUp,
                        accent = Color(0xFF16A34A),
                        valueColor = Color(0xFF15803D),
                        testTag = "dash_month_profit_card",
                        onClick = {
                            detailRequest = HomeDetailFilterRequest(
                                type = HomeDetailMetricType.PROFIT,
                                initialMode = "month",
                                initialDateKey = todayKey
                            )
                        }
                    )
                )
            }
            if (canViewLossHero) {
                add(
                    HomeGroupRowSpec(
                        key = "month_loss",
                        title = if (isBn) "এই মাসের লস" else "This Month Loss",
                        value = CurrencyFormatter.bdtLocalized(dateStats.currentMonthTotalLoss, languageCode),
                        subtitle = "${if (isBn) "বছর" else "Year"}: ${CurrencyFormatter.bdtLocalized(dateStats.currentYearTotalLoss, languageCode)}",
                        icon = Icons.Rounded.ArrowCircleDown,
                        accent = Color(0xFFDC2626),
                        valueColor = Color(0xFFB91C1C),
                        testTag = "dash_month_loss_card",
                        onClick = {
                            detailRequest = HomeDetailFilterRequest(
                                type = HomeDetailMetricType.LOSS,
                                initialMode = "month",
                                initialDateKey = todayKey
                            )
                        }
                    )
                )
            }
            if (caps.canViewDashStockValue) {
                add(
                    HomeGroupRowSpec(
                        key = "month_stock_value",
                        title = if (isBn) "মোট স্টক মূল্য" else "Total Stock Value",
                        value = CurrencyFormatter.bdtLocalized(totalStockValue, languageCode),
                        subtitle = "${if (isBn) "বছর" else "Year"}: ${CurrencyFormatter.bdtLocalized(dateStats.currentYearStockEntryValue, languageCode)}",
                        icon = Icons.Rounded.Inventory2,
                        accent = Color(0xFF0D9488),
                        testTag = "dash_total_stock_card",
                        onClick = {
                            detailRequest = HomeDetailFilterRequest(
                                type = HomeDetailMetricType.STOCK_VALUE,
                                initialMode = "month",
                                initialDateKey = todayKey
                            )
                        }
                    )
                )
            }
            if (caps.canViewDashStockItems) {
                add(
                    HomeGroupRowSpec(
                        key = "month_stock_items",
                        title = if (isBn) "এই মাসের স্টক পণ্য" else "This Month Stock",
                        value = if (isBn) "$realStockQtyLabel পিস" else "$realStockQtyLabel pcs",
                        subtitle = if (isBn) "$realItemCountLabel আইটেম • বছর: $curYearStockQtyLabel পিস" else "$realItemCountLabel items • Year: $curYearStockQtyLabel pcs",
                        icon = Icons.Rounded.Category,
                        accent = Color(0xFF4F46E5),
                        testTag = "dash_month_stock_items_card",
                        onClick = {
                            detailRequest = HomeDetailFilterRequest(
                                type = HomeDetailMetricType.STOCK_ITEMS,
                                initialMode = "month",
                                initialDateKey = todayKey
                            )
                        }
                    )
                )
            }
        }

        val invoiceItems = buildList {
            if (caps.canViewInvoices) {
                val totalSalesInvCount = com.example.core.util.InvoiceSyncUtils.countUnifiedSalesInvoices(
                    invoices = state.invoices,
                    sales = state.sales
                )
                add(
                    HomeGroupRowSpec(
                        key = "sales_invoices",
                        title = if (isBn) "বিক্রির ইনভয়েস" else "Sales Invoices",
                        value = DateUtils.localizeDigits(totalSalesInvCount.toString(), languageCode),
                        subtitle = if (isBn) "আজ: ${DateUtils.localizeDigits(dateStats.selectedDateInvoiceCount.toString(), languageCode)} • সব দেখুন" else "Today: ${dateStats.selectedDateInvoiceCount} • View all",
                        icon = Icons.Rounded.Receipt,
                        accent = Color(0xFF7C3AED),
                        testTag = "dash_sales_invoices_card",
                        onClick = { onNavigate("invoices_sales") }
                    )
                )
            }
            if (caps.canViewStockInvoices) {
                add(
                    HomeGroupRowSpec(
                        key = "entry_invoices",
                        title = if (isBn) "এন্ট্রি ইনভয়েস" else "Entry Invoices",
                        value = DateUtils.localizeDigits(homeStockVouchers.size.toString(), languageCode),
                        subtitle = if (isBn) "আজ: ${DateUtils.localizeDigits(dateStats.selectedDateStockVoucherCount.toString(), languageCode)} • সব দেখুন" else "Today: ${dateStats.selectedDateStockVoucherCount} • View all",
                        icon = Icons.Rounded.Inventory,
                        accent = Color(0xFF0284C7),
                        testTag = "dash_entry_invoices_card",
                        onClick = { onNavigate("invoices_stock") }
                    )
                )
            }
        }

        val dueItems = buildList {
            if (caps.canViewDashDue) {
                add(
                    HomeGroupRowSpec(
                        key = "total_due",
                        title = if (isBn) "মোট বাকি" else "Total Due",
                        value = CurrencyFormatter.bdtLocalized(dateStats.todayNewDue, languageCode),
                        subtitle = "${if (isBn) "মাস" else "Mo"}: ${CurrencyFormatter.bdtLocalized(dateStats.currentMonthNewDue, languageCode)}",
                        icon = Icons.Rounded.AccountBalanceWallet,
                        accent = Color(0xFFD97706),
                        testTag = "dash_total_due_card",
                        onClick = { if (caps.canViewDueKhata) onNavigate("due_customers") }
                    )
                )
            }
            add(
                HomeGroupRowSpec(
                    key = "payable_due",
                    title = if (isBn) "আমাদের কাছে পাবে" else "We Owe",
                    value = CurrencyFormatter.bdtLocalized(payableSummary.currentMonthDue, languageCode),
                    subtitle = "${if (isBn) "বছর" else "Year"}: ${CurrencyFormatter.bdtLocalized(payableSummary.currentYearDue, languageCode)}",
                    icon = Icons.Rounded.AccountBalance,
                    accent = Color(0xFFE11D48),
                    testTag = "dash_payable_due_card",
                    onClick = { showPayableDueDialog = true }
                )
            )
        }

        val manualEntryItems = buildList {
            if (caps.canAccessSales) {
                add(
                    HomeGroupRowSpec(
                        key = "manual_sale",
                        title = t.addManualSaleBtn,
                        subtitle = if (isBn) "হাতে দ্রুত বিক্রি যোগ করুন" else "Quick manual sale entry",
                        icon = Icons.Rounded.AddShoppingCart,
                        accent = Color(0xFF059669),
                        testTag = "dash_manual_sale_btn",
                        onClick = { showManualSaleDialog = true }
                    )
                )
            }
            if (caps.canViewDueKhata) {
                add(
                    HomeGroupRowSpec(
                        key = "manual_due",
                        title = t.addNewDueBtn,
                        subtitle = if (isBn) "নতুন কাস্টমার বাকি এন্ট্রি করুন" else "Record new customer due",
                        icon = Icons.Rounded.PersonAdd,
                        accent = Color(0xFF9333EA),
                        testTag = "dash_add_due_btn",
                        onClick = { showAddDueDialog = true }
                    )
                )
            }
        }

        // Group 1: এই মাস এবং বছরের হিসাব
        if (monthYearItems.isNotEmpty()) {
            item(key = "dash_group_month_year") {
                HomeGlowGroupSection(
                    sectionTitle = if (isBn) "এই মাস এবং বছরের হিসাব" else "This Month & Year Summary",
                    sectionIcon = Icons.Rounded.CalendarMonth,
                    items = monthYearItems.map { spec ->
                        HomeGlowRowData(
                            title = spec.title,
                            value = spec.value,
                            subtitle = spec.subtitle,
                            icon = spec.icon,
                            accentColor = spec.accent,
                            valueColor = spec.valueColor,
                            testTag = spec.testTag,
                            onClick = spec.onClick
                        )
                    }
                )
            }
        }

        // Group 2: ইনভয়েস
        if (invoiceItems.isNotEmpty()) {
            item(key = "dash_group_invoices") {
                HomeGlowGroupSection(
                    sectionTitle = if (isBn) "ইনভয়েস" else "Invoices",
                    sectionIcon = Icons.Rounded.Description,
                    items = invoiceItems.map { spec ->
                        HomeGlowRowData(
                            title = spec.title,
                            value = spec.value,
                            subtitle = spec.subtitle,
                            icon = spec.icon,
                            accentColor = spec.accent,
                            valueColor = spec.valueColor,
                            testTag = spec.testTag,
                            onClick = spec.onClick
                        )
                    }
                )
            }
        }

        // Group 3: বাকির হিসাব
        if (dueItems.isNotEmpty()) {
            item(key = "dash_group_due") {
                HomeGlowGroupSection(
                    sectionTitle = if (isBn) "বাকির হিসাব" else "Due Summary",
                    sectionIcon = Icons.Rounded.AccountBalanceWallet,
                    items = dueItems.map { spec ->
                        HomeGlowRowData(
                            title = spec.title,
                            value = spec.value,
                            subtitle = spec.subtitle,
                            icon = spec.icon,
                            accentColor = spec.accent,
                            valueColor = spec.valueColor,
                            testTag = spec.testTag,
                            onClick = spec.onClick
                        )
                    }
                )
            }
        }

        // Group 4: ম্যানুয়াল বিক্রি / ম্যানুয়াল এন্ট্রি
        if (manualEntryItems.isNotEmpty()) {
            item(key = "dash_manual_inputs_section") {
                HomeGlowGroupSection(
                    sectionTitle = if (isBn) "ম্যানুয়াল এন্ট্রি" else "Manual Entry",
                    sectionIcon = Icons.Rounded.EditNote,
                    modifier = Modifier.testTag("dash_bottom_manual_inputs_section"),
                    items = manualEntryItems.map { spec ->
                        HomeGlowRowData(
                            title = spec.title,
                            value = spec.value,
                            subtitle = spec.subtitle,
                            icon = spec.icon,
                            accentColor = spec.accent,
                            valueColor = spec.valueColor,
                            testTag = spec.testTag,
                            onClick = spec.onClick
                        )
                    }
                )
            }
        }

        // Simplified DAILY REPORT Card — stays at the bottom below quick actions
        if (caps.canViewDashDailyReport) {
            item(key = "dash_daily_report_card") {
                val dayDeposits = remember(cashEntries, state.expenses, selectedDateKey) {
                    var hand = 0.0
                    var bank = 0.0
                    val targetDk = selectedDateKey.trim().take(10)
                    cashEntries.distinctBy { it.id }.forEach { entry ->
                        val entryDk = entry.entryDate.trim().take(10)
                        if (entry.kind != com.example.core.data.CashManualEntry.KIND_CASH_IN &&
                            entryDk == targetDk
                        ) {
                            if (com.example.core.data.CashDepositChannel.fromKey(entry.channel) == com.example.core.data.CashDepositChannel.HAND) {
                                hand += entry.amount.coerceAtLeast(0.0)
                            } else {
                                bank += entry.amount.coerceAtLeast(0.0)
                            }
                        }
                    }
                    state.expenses.distinctBy { it.id }.forEach { exp ->
                        val expDk = exp.expenseDate.trim().take(10)
                        if (expDk == targetDk &&
                            FinanceMetricsHelper.isCashTransferOrDepositExpense(exp.category, exp.description)
                        ) {
                            if (FinanceMetricsHelper.isHandCashDeposit(exp.category, exp.description, exp.paymentMethod)) {
                                hand += exp.amount.coerceAtLeast(0.0)
                            } else {
                                bank += exp.amount.coerceAtLeast(0.0)
                            }
                        }
                    }
                    hand to bank
                }
                HomeStructuredDailyReportCard(
                    prettySelectedDate = prettySelectedDate,
                    stats = dateStats,
                    handDeposited = dayDeposits.first,
                    bankDeposited = dayDeposits.second,
                    canViewProfit = canViewProfitHero,
                    canViewLoss = canViewLossHero,
                    canViewExpense = caps.canViewDashExpense,
                    canViewPurchasePrice = caps.canViewPurchasePrice,
                    languageCode = languageCode,
                    onPrevDate = { vm.setSelectedDateKey(DateUtils.shiftDate(selectedDateKey, -1)) },
                    onNextDate = { vm.setSelectedDateKey(DateUtils.shiftDate(selectedDateKey, 1)) },
                    onOpenCalendar = { showDatePicker = true },
                    onOpenDetails = { onNavigate("reports") }
                )
            }
        }
    }

    if (showDatePicker) {
        BusinessDatePickerDialog(
            initialDateKey = selectedDateKey,
            confirmLabel = t.done,
            cancelLabel = t.cancel,
            onDateSelected = { vm.setSelectedDateKey(it) },
            onDismiss = { showDatePicker = false }
        )
    }

    if (showManualSaleDialog) {
        AddManualSaleDialog(
            products = state.products,
            customers = state.customers,
            canViewPurchasePrice = state.capabilities.canViewPurchasePrice,
            selectedDateKey = selectedDateKey,
            languageCode = languageCode,
            onSave = { items, paid, customer, newName, newPhone, method, note ->
                vm.addManualSaleWithItems(
                    items = items,
                    paidAmount = paid,
                    customer = customer,
                    newCustomerName = newName,
                    newCustomerPhone = newPhone,
                    paymentMethod = method,
                    note = note,
                    saleDateKey = selectedDateKey
                )
                showManualSaleDialog = false
            },
            onDismiss = { showManualSaleDialog = false }
        )
    }

    if (showAddDueDialog) {
        AddManualDueDialog(
            customers = state.customers,
            preselectedCustomer = null,
            languageCode = languageCode,
            onSave = { existingCust, newName, newPhone, newAddress, amount, note ->
                vm.addManualCustomerDue(existingCust, newName, newPhone, newAddress, amount, note)
                showAddDueDialog = false
            },
            onDismiss = { showAddDueDialog = false }
        )
    }

    if (showDailyExpenseDialog) {
        ExpenseEditorDialog(
            defaultDateKey = expenseDialogDateKey ?: selectedDateKey,
            presetCategory = presetExpenseCategory,
            languageCode = languageCode,
            onSave = { category, amt, date, method, desc ->
                vm.addExpense(category, amt, date, method, desc)
                showDailyExpenseDialog = false
                presetExpenseCategory = null
                expenseDialogDateKey = null
            },
            onDismiss = {
                showDailyExpenseDialog = false
                presetExpenseCategory = null
                expenseDialogDateKey = null
            }
        )
    }

    detailRequest?.let { req ->
        HomeMetricDetailDialog(
            request = req,
            state = state,
            stockVouchers = homeStockVouchers,
            languageCode = languageCode,
            loadSaleItems = { saleIds -> vm.fetchSaleItemsForSales(saleIds) },
            onOpenInvoice = { previewHomeInvoice = it },
            onOpenStockVoucher = { previewHomeStockVoucher = it },
            onAddExpense = { dateKey ->
                presetExpenseCategory = null
                expenseDialogDateKey = dateKey
                showDailyExpenseDialog = true
            },
            onEditExpense = { editingDetailExpense = it },
            onDeleteExpense = { deletingDetailExpense = it },
            onDismiss = { detailRequest = null }
        )
    }

    editingDetailExpense?.let { exp ->
        ExpenseEditorDialog(
            initialExpense = exp,
            defaultDateKey = exp.expenseDate,
            languageCode = languageCode,
            onSave = { category, amt, date, method, desc ->
                vm.updateExpense(exp.id, category, amt, date, method, desc)
                editingDetailExpense = null
            },
            onDismiss = { editingDetailExpense = null }
        )
    }

    deletingDetailExpense?.let { exp ->
        ConfirmDeleteExpenseDialog(
            expense = exp,
            languageCode = languageCode,
            onConfirm = {
                vm.deleteExpense(exp.id)
                deletingDetailExpense = null
            },
            onDismiss = { deletingDetailExpense = null }
        )
    }

    if (showAddSalesmanDialog) {
        AddSalesmanDialog(
            vm = vm,
            state = state,
            languageCode = languageCode,
            onDismiss = { showAddSalesmanDialog = false }
        )
    }

    previewHomeInvoice?.let { inv ->
        FullScreenInvoiceDialog(
            invoice = inv,
            languageCode = languageCode,
            fallbackLogoUrl = state.activeBusiness?.logoUrl,
            products = state.products,
            onDismiss = { previewHomeInvoice = null }
        )
    }

    showProfitLossDialogMode?.let { isProfitMode ->
        AddManualProfitLossDialog(
            isProfit = isProfitMode,
            selectedDateKey = selectedDateKey,
            languageCode = languageCode,
            onSave = { title, amount, method, desc ->
                if (isProfitMode) {
                    vm.addManualProfit(title, amount, selectedDateKey, method, desc)
                } else {
                    vm.addManualLoss(title, amount, selectedDateKey, method, desc)
                }
                showProfitLossDialogMode = null
            },
            onDismiss = { showProfitLossDialogMode = null }
        )
    }

    previewHomeStockVoucher?.let { voucher ->
        val matchedProd = state.products.firstOrNull { it.id == voucher.productId }
        FullScreenStockVoucherDialog(
            voucher = voucher,
            fallbackDescription = matchedProd?.description.orEmpty(),
            product = matchedProd,
            stockMovements = state.stockMovements,
            stockVouchers = state.stockVouchers,
            business = state.activeBusiness,
            showPurchaseCost = state.capabilities.canViewPurchasePrice,
            languageCode = languageCode,
            onEditClick = if (matchedProd != null && state.capabilities.canManageInventory) {
                {
                    val mergedDesc = if (voucher.note.isNotBlank()) {
                        ProductSpecUtils.mergeDescriptionSpecs(
                            primaryDesc = matchedProd.description,
                            fallbackDesc = voucher.note
                        )
                    } else matchedProd.description
                    editingHomeStockProduct = if (mergedDesc != matchedProd.description) {
                        matchedProd.copy(description = mergedDesc)
                    } else matchedProd
                    previewHomeStockVoucher = null
                }
            } else null,
            onDismiss = { previewHomeStockVoucher = null }
        )
    }

    editingHomeStockProduct?.let { prod ->
        AddProductDialog(
            languageCode = languageCode,
            canViewPurchasePrice = state.capabilities.canViewPurchasePrice,
            defaultDateKey = selectedDateKey,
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
                editingHomeStockProduct = null
            },
            onDismiss = { editingHomeStockProduct = null }
        )
    }

    if (showPayableDueDialog) {
        PayableDueDialog(
            summary = payableSummary,
            currentCash = cashSummary.allTimeCurrentCash,
            languageCode = languageCode,
            onPayEntry = { entry, amount, method, note ->
                vm.payPayableDue(
                    targetId = entry.id,
                    kind = entry.kind,
                    partyName = entry.partyName,
                    supplierId = entry.supplierId,
                    amount = amount,
                    method = method,
                    note = note
                )
            },
            onDismiss = { showPayableDueDialog = false }
        )
    }
}

private data class ManualSaleDraftRow(
    val id: Int,
    val productId: String? = null,
    val categoryName: String = "",
    val name: String = "",
    val color: String = "",
    val ram: String = "",
    val rom: String = "",
    val qtyStr: String = "1",
    val priceStr: String = "",
    val purchasePriceStr: String = "",
    val unit: String = "Pcs"
)

@Composable
fun AddManualSaleDialog(
    products: List<ProductDto>,
    customers: List<CustomerDto>,
    canViewPurchasePrice: Boolean = true,
    selectedDateKey: String,
    languageCode: String,
    onSave: (
        items: List<ManualSaleLineInput>,
        paidAmount: Double,
        customer: CustomerDto?,
        newCustomerName: String,
        newCustomerPhone: String,
        paymentMethod: String,
        note: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    var nextRowId by remember { mutableIntStateOf(2) }
    var rows by remember { mutableStateOf(listOf(ManualSaleDraftRow(id = 1))) }
    var paidAmountStr by remember { mutableStateOf("") }
    var selectedCustomer by remember { mutableStateOf<CustomerDto?>(null) }
    var newCustomerName by remember { mutableStateOf("") }
    var newCustomerPhone by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("cash") }

    val parsedLines = remember(rows, canViewPurchasePrice) {
        rows.mapNotNull { row ->
            val qty = (CurrencyFormatter.parseAmount(row.qtyStr) ?: 0.0).coerceAtLeast(0.0)
            val price = (CurrencyFormatter.parseAmount(row.priceStr) ?: 0.0).coerceAtLeast(0.0)
            val purchaseCost = if (canViewPurchasePrice || row.productId == null) {
                (CurrencyFormatter.parseAmount(row.purchasePriceStr) ?: 0.0).coerceAtLeast(0.0)
            } else {
                0.0
            }
            if (qty > 0.0 && price > 0.0) {
                val baseName = row.name.trim().ifBlank { t.manualSaleDefaultItem }
                val includeRamRom = row.ram.isNotBlank() || row.rom.isNotBlank()
                val fullName = com.example.core.util.ProductSpecUtils.formatLineNameWithSpecs(
                    baseName = baseName,
                    color = row.color,
                    ram = row.ram,
                    rom = row.rom,
                    includeRamRom = includeRamRom
                )
                ManualSaleLineInput(
                    productId = row.productId,
                    productName = fullName,
                    quantity = qty,
                    unitPrice = price,
                    purchasePrice = purchaseCost,
                    unit = row.unit
                )
            } else {
                null
            }
        }
    }

    val saleAmount = remember(parsedLines) {
        CurrencyFormatter.round2(parsedLines.sumOf { it.quantity * it.unitPrice })
    }
    val totalPurchaseCost = remember(parsedLines) {
        CurrencyFormatter.round2(parsedLines.sumOf { it.quantity * it.purchasePrice })
    }
    val estimatedSaleProfit = CurrencyFormatter.round2(saleAmount - totalPurchaseCost)
    val paidAmount = if (paidAmountStr.isBlank()) saleAmount else (CurrencyFormatter.parseAmount(paidAmountStr) ?: 0.0)
    val dueAmount = (saleAmount - paidAmount).coerceAtLeast(0.0)
    val onPrimaryColor = if (PrimaryBlue.luminance() > 0.55f) Color(0xFF0F172A) else Color.White

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Full-screen Top Header Bar
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(PrimaryBlue.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EditNote,
                                    contentDescription = null,
                                    tint = PrimaryBlue,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = t.manualSaleDialogTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${t.date}: ${DateUtils.displayDate(selectedDateKey, languageCode)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = PrimaryBlue,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("manual_sale_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = t.close,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Scrollable Full-Screen Form Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {

                val selectableProducts = remember(products) {
                    products.filter { it.sku != com.example.data.repository.HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU }
                }
                if (selectableProducts.isNotEmpty()) {
                    Text(
                        text = if (isBn) "স্টকের পণ্য থেকে দ্রুত যোগ করুন (ঐচ্ছিক)" else "Quick add from stock (optional)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = SecondaryTextSlate
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        selectableProducts.take(15).forEach { prod ->
                            FilterChip(
                                selected = rows.any { it.productId == prod.id },
                                onClick = {
                                    val existingIdx = rows.indexOfFirst { it.productId == prod.id }
                                    if (existingIdx >= 0) {
                                        val cur = rows[existingIdx]
                                        val nextQty = ((CurrencyFormatter.parseAmount(cur.qtyStr) ?: 1.0) + 1.0)
                                        val qtyLabel = if (nextQty % 1.0 == 0.0) nextQty.toInt().toString() else nextQty.toString()
                                        rows = rows.toMutableList().apply {
                                            this[existingIdx] = cur.copy(qtyStr = qtyLabel)
                                        }
                                    } else {
                                        val emptyIdx = rows.indexOfFirst { it.name.isBlank() && it.priceStr.isBlank() }
                                        val priceText = if (prod.sellingPrice % 1.0 == 0.0) prod.sellingPrice.toInt().toString() else prod.sellingPrice.toString()
                                        val buyText = if (canViewPurchasePrice && (prod.purchasePrice ?: 0.0) > 0.0) {
                                            val buyVal = prod.purchasePrice ?: 0.0
                                            if (buyVal % 1.0 == 0.0) buyVal.toInt().toString() else buyVal.toString()
                                        } else {
                                            ""
                                        }
                                        val pSpec = com.example.core.util.ProductSpecUtils.parseSpec(prod.description)
                                        val baseName = com.example.core.util.ProductSpecUtils.stripSpecSuffix(prod.name)
                                        if (emptyIdx >= 0) {
                                            rows = rows.toMutableList().apply {
                                                this[emptyIdx] = this[emptyIdx].copy(
                                                    productId = prod.id,
                                                    categoryName = prod.categoryName,
                                                    name = baseName,
                                                    color = pSpec.color,
                                                    ram = pSpec.ram,
                                                    rom = pSpec.rom,
                                                    qtyStr = "1",
                                                    priceStr = priceText,
                                                    purchasePriceStr = buyText,
                                                    unit = prod.unit.ifBlank { "Pcs" }
                                                )
                                            }
                                        } else {
                                            val id = nextRowId++
                                            rows = rows + ManualSaleDraftRow(
                                                id = id,
                                                productId = prod.id,
                                                categoryName = prod.categoryName,
                                                name = baseName,
                                                color = pSpec.color,
                                                ram = pSpec.ram,
                                                rom = pSpec.rom,
                                                qtyStr = "1",
                                                priceStr = priceText,
                                                purchasePriceStr = buyText,
                                                unit = prod.unit.ifBlank { "Pcs" }
                                            )
                                        }
                                    }
                                },
                                label = {
                                    Text(
                                        "${prod.name} • ${CurrencyFormatter.bdt(prod.sellingPrice)}",
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = hisabBlueChipColors()
                            )
                        }
                    }
                }

                rows.forEachIndexed { idx, row ->
                    val rowQty = (CurrencyFormatter.parseAmount(row.qtyStr) ?: 0.0).coerceAtLeast(0.0)
                    val rowPrice = (CurrencyFormatter.parseAmount(row.priceStr) ?: 0.0).coerceAtLeast(0.0)
                    val rowCost = if (canViewPurchasePrice || row.productId == null) {
                        (CurrencyFormatter.parseAmount(row.purchasePriceStr) ?: 0.0).coerceAtLeast(0.0)
                    } else {
                        0.0
                    }
                    val rowSub = CurrencyFormatter.round2(rowQty * rowPrice)
                    val rowProfit = CurrencyFormatter.round2(rowSub - (rowQty * rowCost))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isBn) {
                                        val bnIdx = (idx + 1).toString()
                                            .replace('0', '০').replace('1', '১').replace('2', '২').replace('3', '৩').replace('4', '৪')
                                            .replace('5', '৫').replace('6', '৬').replace('7', '৭').replace('8', '৮').replace('9', '৯')
                                        "সিরিয়াল #$bnIdx"
                                    } else {
                                        "Serial #${idx + 1}"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PrimaryBlue
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (rowSub > 0.0) {
                                        Text(
                                            text = CurrencyFormatter.bdt(rowSub),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = SuccessGreen
                                        )
                                    }
                                    if (rows.size > 1) {
                                        IconButton(
                                            onClick = { rows = rows.filterNot { it.id == row.id } }
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = t.delete,
                                                tint = ErrorRed,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = row.name,
                                onValueChange = { updated ->
                                    rows = rows.map { if (it.id == row.id) it.copy(name = updated, productId = null) else it }
                                },
                                label = { Text(if (isBn) "পণ্যের নাম (ঐচ্ছিক)" else "Product Name (Optional)") },
                                placeholder = { Text(if (isBn) "যেমন: Samsung A15" else "e.g. Samsung A15") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("manual_sale_item_name_${idx}")
                            )

                            // Always-visible optional Color / RAM / ROM fields
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = row.ram,
                                    onValueChange = { updated ->
                                        rows = rows.map { if (it.id == row.id) it.copy(ram = updated) else it }
                                    },
                                    label = { Text(if (isBn) "RAM (ঐচ্ছিক)" else "RAM (Opt)") },
                                    placeholder = { Text("8GB") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("manual_sale_item_ram_${idx}")
                                )
                                OutlinedTextField(
                                    value = row.rom,
                                    onValueChange = { updated ->
                                        rows = rows.map { if (it.id == row.id) it.copy(rom = updated) else it }
                                    },
                                    label = { Text(if (isBn) "ROM (ঐচ্ছিক)" else "ROM (Opt)") },
                                    placeholder = { Text("128GB") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("manual_sale_item_rom_${idx}")
                                )
                                OutlinedTextField(
                                    value = row.color,
                                    onValueChange = { updated ->
                                        rows = rows.map { if (it.id == row.id) it.copy(color = updated) else it }
                                    },
                                    label = { Text(if (isBn) "কালার" else "Color") },
                                    placeholder = { Text("Black") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("manual_sale_item_color_${idx}")
                                )
                            }

                            // Quick optional RAM / ROM / Color chips
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "RAM:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Bold
                                    )
                                    listOf("4GB", "6GB", "8GB", "12GB", "16GB").forEach { preset ->
                                        FilterChip(
                                            selected = row.ram.equals(preset, ignoreCase = true),
                                            onClick = {
                                                rows = rows.map {
                                                    if (it.id == row.id) it.copy(ram = if (it.ram.equals(preset, ignoreCase = true)) "" else preset) else it
                                                }
                                            },
                                            label = { Text(preset, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                                            colors = hisabBlueChipColors()
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "ROM:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Bold
                                    )
                                    listOf("64GB", "128GB", "256GB", "512GB", "1TB").forEach { preset ->
                                        FilterChip(
                                            selected = row.rom.equals(preset, ignoreCase = true),
                                            onClick = {
                                                rows = rows.map {
                                                    if (it.id == row.id) it.copy(rom = if (it.rom.equals(preset, ignoreCase = true)) "" else preset) else it
                                                }
                                            },
                                            label = { Text(preset, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                                            colors = hisabBlueChipColors()
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = row.qtyStr,
                                    onValueChange = { updated ->
                                        rows = rows.map { if (it.id == row.id) it.copy(qtyStr = updated) else it }
                                    },
                                    label = { Text(if (isBn) "সংখ্যা" else "Qty") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(0.35f).testTag("manual_sale_item_qty_${idx}")
                                )
                                OutlinedTextField(
                                    value = row.priceStr,
                                    onValueChange = { updated ->
                                        rows = rows.map { if (it.id == row.id) it.copy(priceStr = updated) else it }
                                    },
                                    label = { Text(if (isBn) "বিক্রয়মূল্য (৳) *" else "Sell Price (৳) *") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(0.65f).testTag("manual_sale_amount_input_${idx}")
                                )
                            }

                            if (canViewPurchasePrice || row.productId == null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = row.purchasePriceStr,
                                        onValueChange = { updated ->
                                            rows = rows.map { if (it.id == row.id) it.copy(purchasePriceStr = updated) else it }
                                        },
                                        label = {
                                            Text(if (isBn) "ক্রয়মূল্য (৳, ঐচ্ছিক)" else "Purchase Price (৳, Optional)")
                                        },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("manual_sale_purchase_price_${idx}")
                                    )
                                    if (rowSub > 0.0 && rowCost > 0.0) {
                                        val isRowGain = rowProfit >= 0.0
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = (if (isRowGain) SuccessGreen else ErrorRed).copy(alpha = 0.12f)
                                        ) {
                                            Text(
                                                text = "${if (isRowGain) t.profitLabel else t.lossLabel}: ${CurrencyFormatter.bdt(kotlin.math.abs(rowProfit))}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isRowGain) SuccessGreen else ErrorRed,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        val id = nextRowId++
                        rows = rows + ManualSaleDraftRow(id = id)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("manual_sale_add_item_btn"),
                    border = BorderStroke(1.dp, PrimaryBlue)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBn) "আরও পণ্য যোগ করুন" else "Add Another Product",
                        color = PrimaryBlue,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                if (saleAmount > 0.0) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = PrimaryBlue.copy(alpha = 0.09f),
                        border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.28f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isBn) "মোট বিল (${parsedLines.size}টি পণ্য)" else "Total (${parsedLines.size} items)",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PrimaryTextNavy
                                )
                                Text(
                                    text = CurrencyFormatter.bdt(saleAmount),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PrimaryBlue,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            if (canViewPurchasePrice && totalPurchaseCost > 0.0) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${t.costLabel}: ${CurrencyFormatter.bdt(totalPurchaseCost)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SecondaryTextSlate,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${if (estimatedSaleProfit >= 0) t.profitLabel else t.lossLabel}: ${CurrencyFormatter.bdt(kotlin.math.abs(estimatedSaleProfit))}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (estimatedSaleProfit >= 0) SuccessGreen else ErrorRed,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = paidAmountStr,
                    onValueChange = { paidAmountStr = it },
                    label = { Text(t.paidAmountLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (saleAmount > 0.0) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = (if (dueAmount > 0.0) WarningAmber else SuccessGreen).copy(alpha = 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(t.dueAmountLabel, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                            Text(
                                CurrencyFormatter.bdt(dueAmount),
                                fontWeight = FontWeight.ExtraBold,
                                color = if (dueAmount > 0.0) ErrorRed else SuccessGreen,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(t.manualSaleNoteHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(t.paymentMethodLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("cash", "bkash", "nagad", "rocket", "bank").forEach { m ->
                        PaymentMethodSelectChip(
                            method = m,
                            selected = paymentMethod == m,
                            isBn = isBn,
                            onClick = { paymentMethod = m }
                        )
                    }
                }

                if (customers.isNotEmpty()) {
                    Text(t.selectSavedCustomer, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedCustomer == null,
                            onClick = { selectedCustomer = null },
                            label = { Text(t.walkInCustomer, fontWeight = FontWeight.Bold) },
                            colors = hisabBlueChipColors()
                        )
                        customers.take(12).forEach { cust ->
                            FilterChip(
                                selected = selectedCustomer?.id == cust.id,
                                onClick = { selectedCustomer = cust },
                                label = { Text(cust.name, fontWeight = FontWeight.Bold) },
                                colors = hisabBlueChipColors()
                            )
                        }
                    }
                }

                if (selectedCustomer == null) {
                    OutlinedTextField(
                        value = newCustomerName,
                        onValueChange = { newCustomerName = it },
                        label = { Text(t.customerNameOptional) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newCustomerPhone,
                        onValueChange = { newCustomerPhone = it },
                        label = { Text(t.customerPhoneOptional) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                }

                // Sticky Bottom Action Bar
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (saleAmount > 0.0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isBn) "মোট বিক্রি" else "Grand Total",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = CurrencyFormatter.bdt(saleAmount),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryBlue
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(0.4f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(t.cancel, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = {
                                    if (parsedLines.isNotEmpty() && saleAmount > 0.0) {
                                        onSave(
                                            parsedLines,
                                            paidAmount.coerceIn(0.0, saleAmount),
                                            selectedCustomer,
                                            newCustomerName,
                                            newCustomerPhone,
                                            paymentMethod,
                                            note
                                        )
                                    }
                                },
                                enabled = parsedLines.isNotEmpty() && saleAmount > 0.0,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PrimaryBlue,
                                    contentColor = onPrimaryColor
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(0.6f)
                                    .heightIn(min = 48.dp)
                                    .testTag("manual_sale_save_btn")
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "বিক্রি সংরক্ষণ" else t.save,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddManualDueDialog(
    customers: List<CustomerDto>,
    preselectedCustomer: CustomerDto?,
    languageCode: String,
    onSave: (
        existingCustomer: CustomerDto?,
        newName: String,
        newPhone: String,
        newAddress: String,
        dueAmount: Double,
        note: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val t = L10n.of(languageCode)
    var useExisting by remember(preselectedCustomer, customers) {
        mutableStateOf(preselectedCustomer != null || customers.isNotEmpty())
    }
    var selectedCust by remember(preselectedCustomer, customers) {
        mutableStateOf(preselectedCustomer ?: customers.firstOrNull())
    }
    var searchCust by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }
    var newAddress by remember { mutableStateOf("") }
    var dueAmountStr by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    val dueAmount = CurrencyFormatter.parseAmount(dueAmountStr) ?: 0.0
    val filteredCustomers = remember(customers, searchCust) {
        if (searchCust.isBlank()) customers
        else customers.filter { it.name.contains(searchCust, true) || it.phone.contains(searchCust, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    t.addNewDueDialogTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = PrimaryBlue,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = t.close)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (customers.isNotEmpty() && preselectedCustomer == null) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = useExisting,
                            onClick = { useExisting = true },
                            label = { Text(t.existingCustomerLabel, fontWeight = FontWeight.Bold) },
                            colors = hisabBlueChipColors(),
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = !useExisting,
                            onClick = { useExisting = false },
                            label = { Text(t.newCustomerLabel, fontWeight = FontWeight.Bold) },
                            colors = hisabBlueChipColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (useExisting && customers.isNotEmpty()) {
                    if (preselectedCustomer == null && customers.size > 4) {
                        OutlinedTextField(
                            value = searchCust,
                            onValueChange = { searchCust = it },
                            placeholder = { Text(t.searchCustomerHint) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        filteredCustomers.take(15).forEach { cust ->
                            FilterChip(
                                selected = selectedCust?.id == cust.id,
                                onClick = { selectedCust = cust },
                                label = { Text(cust.name, fontWeight = FontWeight.Bold) },
                                colors = hisabBlueChipColors()
                            )
                        }
                    }
                    selectedCust?.let { cust ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = PrimaryBlue.copy(alpha = 0.08f)
                        ) {
                            Text(
                                text = "${cust.name} • ${t.due}: ${CurrencyFormatter.bdt(cust.currentDue)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = PrimaryBlue,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(t.customerNameRequired) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPhone,
                        onValueChange = { newPhone = it },
                        label = { Text(t.mobileNumberLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newAddress,
                        onValueChange = { newAddress = it },
                        label = { Text(t.addressLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = dueAmountStr,
                    onValueChange = { dueAmountStr = it },
                    label = { Text(t.newDueAmountHint) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("manual_due_amount_input")
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(t.expenseDescHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val valid = dueAmount > 0.0 && ((useExisting && selectedCust != null) || (!useExisting && newName.isNotBlank()))
            Button(
                onClick = {
                    if (valid) {
                        onSave(
                            if (useExisting) selectedCust else null,
                            newName,
                            newPhone,
                            newAddress,
                            dueAmount,
                            note
                        )
                    }
                },
                enabled = valid,
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White)
            ) {
                Text(t.save, fontWeight = FontWeight.ExtraBold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text(t.cancel, fontWeight = FontWeight.Bold) }
        }
    )
}

private data class DashboardComputedStats(
    val selectedDateSales: Double,
    val selectedMonthSales: Double,
    val selectedYearSales: Double,
    val allTimeSales: Double,
    val selectedDateCashCollected: Double,
    val selectedDateCogs: Double,
    val selectedDateExpense: Double,
    val selectedMonthExpense: Double,
    val allTimeExpense: Double,
    val selectedDateTotalProfit: Double,
    val selectedMonthTotalProfit: Double,
    val allTimeTotalProfit: Double,
    val selectedDateTotalLoss: Double,
    val selectedMonthTotalLoss: Double,
    val allTimeTotalLoss: Double,
    val selectedDateTotalCosting: Double,
    val selectedDateNetProfit: Double,
    val selectedMonthNetProfit: Double,
    val selectedDatePurchases: Double,
    val selectedMonthPurchases: Double,
    val selectedDateRevenue: Double,
    val selectedMonthRevenue: Double,
    val selectedDateNewDue: Double,
    val selectedMonthNewDue: Double,
    val selectedMonthDueCollected: Double,
    val selectedDateInvoiceCount: Int,
    val selectedMonthInvoiceCount: Int,
    val selectedDateStockVoucherCount: Int,
    val selectedMonthStockVoucherCount: Int,
    val selectedDateStockEntryQty: Double,
    val selectedDateStockEntryValue: Double,
    val selectedDateStockEntryItemCount: Int,
    val selectedMonthProductEntryQty: Double,
    val selectedMonthProductEntryValue: Double,
    val periodSales: Double,
    val periodCashCollected: Double,
    val periodRevenue: Double,
    val periodPurchases: Double,
    val periodProfit: Double,
    val periodTotalProfit: Double,
    val periodTotalLoss: Double,
    val currentMonthSales: Double,
    val currentYearSales: Double,
    val currentMonthPurchases: Double,
    val currentYearPurchases: Double,
    val currentMonthStockEntryValue: Double,
    val currentMonthStockEntryQty: Double,
    val currentMonthStockEntryItemCount: Int,
    val currentYearStockEntryValue: Double,
    val currentYearStockEntryQty: Double,
    val currentMonthTotalProfit: Double,
    val currentYearTotalProfit: Double,
    val currentMonthTotalLoss: Double,
    val currentYearTotalLoss: Double,
    val todayNewDue: Double,
    val currentMonthNewDue: Double,
    val selectedDateSalesList: List<SaleDto>,
    val selectedDateShopExpensesList: List<ExpenseDto>,
    val selectedDateLossesList: List<ExpenseDto>,
    val selectedDateIncomeList: List<IncomeDto>,
    val selectedDateStockVouchersList: List<StockEntryVoucherDto>
)

/**
 * Soft multi-layer theme-colored backlit glow rendered behind Home dashboard cards
 * so light appears to softly radiate from behind the card edges on all Android versions.
 */
private fun Modifier.homeBacklitGlow(
    glowColor: Color,
    cornerRadiusDp: androidx.compose.ui.unit.Dp,
    alphaScale: Float = 1f
): Modifier = this.drawBehind {
    val layers = listOf(
        10.dp.toPx() to (0.045f * alphaScale),
        6.dp.toPx() to (0.085f * alphaScale),
        3.dp.toPx() to (0.135f * alphaScale)
    )
    val baseRadius = cornerRadiusDp.toPx()
    layers.forEach { (spread, alpha) ->
        drawRoundRect(
            color = glowColor.copy(alpha = alpha),
            topLeft = Offset(-spread * 0.45f, -spread * 0.20f),
            size = Size(size.width + spread * 0.90f, size.height + spread * 0.95f),
            cornerRadius = CornerRadius(baseRadius + spread * 0.55f, baseRadius + spread * 0.55f)
        )
    }
}

private fun resolveHeroTileShape(
    style: HomeCardShape,
    isTopLeft: Boolean = false,
    isTopRight: Boolean = false,
    isBottomLeft: Boolean = false,
    isBottomRight: Boolean = false,
    sharpInner: Boolean = false
): Shape = when (style) {
    HomeCardShape.FLOWER -> RoundedCornerShape(
        topStart = if (isBottomRight && sharpInner) 0.dp else 20.dp,
        topEnd = if (isBottomLeft && sharpInner) 0.dp else 20.dp,
        bottomStart = if (isTopRight && sharpInner) 0.dp else 20.dp,
        bottomEnd = if (isTopLeft && sharpInner) 0.dp else 20.dp
    )
    HomeCardShape.SHARP -> RoundedCornerShape(0.dp)
    HomeCardShape.ROUNDED -> RoundedCornerShape(16.dp)
    HomeCardShape.SOFT -> RoundedCornerShape(28.dp)
    HomeCardShape.CIRCLE -> CircleShape
}

@Composable
private fun HeroQuadrantTile(
    label: String,
    value: String,
    valueColor: Color,
    icon: ImageVector,
    iconAccent: Color,
    topColor: Color,
    bottomColor: Color,
    onTileText: Color,
    glowColor: Color,
    shape: Shape,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(
                elevation = 5.dp,
                shape = shape,
                ambientColor = glowColor.copy(alpha = 0.36f),
                spotColor = glowColor.copy(alpha = 0.36f),
                clip = false
            )
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = bottomColor,
        border = BorderStroke(0.75.dp, onTileText.copy(alpha = 0.16f)),
        shadowElevation = 0.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(colors = listOf(topColor, bottomColor)))
                .padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(lerp(Color.White, iconAccent, 0.14f))
                        .border(1.dp, iconAccent.copy(alpha = 0.42f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = iconAccent,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = onTileText.copy(alpha = 0.94f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = valueColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private data class HomeGlowRowData(
    val title: String,
    val value: String?,
    val subtitle: String,
    val icon: ImageVector,
    val accentColor: Color,
    val valueColor: Color? = null,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
private fun HomeGlowGroupSection(
    sectionTitle: String,
    sectionIcon: ImageVector,
    items: List<HomeGlowRowData>,
    modifier: Modifier = Modifier
) {
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.25f
    val cardBg = if (isDarkSurface) MaterialTheme.colorScheme.surface else Color.White
    val primaryText = if (isDarkSurface) MaterialTheme.colorScheme.onSurface else Color(0xFF0F172A)
    val secondaryText = if (isDarkSurface) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF475569)
    val glowBase = if (PrimaryBlue.luminance() > 0.85f) Color(0xFF64748B) else PrimaryBlue
    val outerCorner = 16.dp
    val innerCorner = 4.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Section Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(PrimaryBlue)
            )
            Icon(
                imageVector = sectionIcon,
                contentDescription = sectionTitle,
                tint = PrimaryBlue,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = sectionTitle,
                style = MaterialTheme.typography.titleSmall,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Individual white row cards with slim clearly-visible gap (2.5.dp), thin border, and theme backlit glow
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .homeBacklitGlow(
                    glowColor = glowBase,
                    cornerRadiusDp = outerCorner,
                    alphaScale = if (isDarkSurface) 0.85f else 1.05f
                )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.5.dp)
            ) {
                items.forEachIndexed { index, row ->
                    val isFirst = index == 0
                    val isLast = index == items.lastIndex
                    val rowShape = RoundedCornerShape(
                        topStart = if (isFirst) outerCorner else innerCorner,
                        topEnd = if (isFirst) outerCorner else innerCorner,
                        bottomStart = if (isLast) outerCorner else innerCorner,
                        bottomEnd = if (isLast) outerCorner else innerCorner
                    )
                    Surface(
                        onClick = row.onClick,
                        shape = rowShape,
                        color = cardBg,
                        border = BorderStroke(
                            width = 0.5.dp,
                            color = glowBase.copy(alpha = if (isDarkSurface) 0.22f else 0.14f)
                        ),
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(row.testTag)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 58.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Left colorful filled icon in soft-tinted circle
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(lerp(Color.White, row.accentColor, 0.14f))
                                    .border(1.1.dp, row.accentColor.copy(alpha = 0.40f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = row.icon,
                                    contentDescription = row.title,
                                    tint = row.accentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            // Center Title + Year/Secondary Subtitle (right of icon)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = row.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = row.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Right Value + Chevron
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (!row.value.isNullOrBlank()) {
                                    Text(
                                        text = row.value,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isDarkSurface && row.valueColor == null) primaryText else (row.valueColor ?: primaryText),
                                        maxLines = 1
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = glowBase.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFFCBD5E1),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontSize = 18.sp,
            color = valueColor,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HomeDailyExpenseWideCard(
    title: String,
    value: String,
    subtitle: String,
    dateLabel: String,
    onCardClick: () -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val expColor = PrimaryBlue
    Surface(
        onClick = onCardClick,
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        shadowElevation = 2.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(expColor)
                .padding(start = 14.dp, top = 11.dp, end = 6.dp, bottom = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ReceiptLong,
                        contentDescription = title,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$dateLabel • $subtitle",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.5.sp,
                        color = Color.White.copy(alpha = 0.86f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1
                )
                IconButton(
                    onClick = onAddClick,
                    modifier = Modifier.testTag("dash_daily_expense_quick_add_btn")
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = title,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PremiumWhiteKpiTile(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    compactValue: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.25f
    val cardTopColor = if (isDarkSurface) {
        lerp(PrimaryBlue, Color.White, 0.14f)
    } else {
        lerp(PrimaryBlue, Color.White, 0.26f)
    }
    val cardBottomColor = if (isDarkSurface) {
        lerp(PrimaryBlue, Color.Black, 0.08f)
    } else {
        lerp(PrimaryBlue, Color.White, 0.10f)
    }
    val onCardColor = if (cardTopColor.luminance() > 0.55f) Color(0xFF0F172A) else Color.White
    val iconBgColor = lerp(Color.White, accentColor, 0.14f)
    val iconBorderColor = accentColor.copy(alpha = 0.42f)
    val cardShape = RoundedCornerShape(14.dp)

    Surface(
        modifier = modifier
            .heightIn(min = 90.dp)
            .clip(cardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = cardShape,
        color = cardBottomColor,
        border = BorderStroke(1.dp, onCardColor.copy(alpha = 0.20f)),
        shadowElevation = 2.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(cardTopColor, cardBottomColor)
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(iconBgColor)
                        .border(1.2.dp, iconBorderColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 11.sp,
                    color = onCardColor.copy(alpha = 0.96f),
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = if (compactValue) 11.5.sp else 14.5.sp,
                    color = onCardColor,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.5.sp,
                    color = onCardColor.copy(alpha = 0.88f),
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HomeQuickBlueWhiteButton(
    label: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.25f
    val cardTopColor = if (isDarkSurface) {
        lerp(PrimaryBlue, Color.White, 0.14f)
    } else {
        lerp(PrimaryBlue, Color.White, 0.26f)
    }
    val cardBottomColor = if (isDarkSurface) {
        lerp(PrimaryBlue, Color.Black, 0.08f)
    } else {
        lerp(PrimaryBlue, Color.White, 0.10f)
    }
    val onCardColor = if (cardTopColor.luminance() > 0.55f) Color(0xFF0F172A) else Color.White
    val iconBgColor = lerp(Color.White, accentColor, 0.14f)
    val iconBorderColor = accentColor.copy(alpha = 0.42f)
    val cardShape = RoundedCornerShape(14.dp)

    Surface(
        modifier = modifier
            .heightIn(min = 90.dp)
            .clip(cardShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = cardShape,
        color = cardBottomColor,
        border = BorderStroke(1.dp, onCardColor.copy(alpha = 0.20f)),
        shadowElevation = 2.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(cardTopColor, cardBottomColor)
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(iconBgColor)
                        .border(1.2.dp, iconBorderColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = accentColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontSize = 12.5.sp,
                    color = onCardColor,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.5.sp,
                    color = onCardColor.copy(alpha = 0.88f),
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SummaryMetricRow(
    label: String,
    value: String,
    valueColor: Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Bold
        )
        Text(
            value,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor
        )
    }
}

@Composable
private fun HomeBottomTwoInvoicesGridSection(
    salesInvoices: List<InvoiceDto>,
    stockVouchers: List<StockEntryVoucherDto>,
    showPurchaseCost: Boolean,
    languageCode: String,
    onOpenInvoice: (InvoiceDto) -> Unit,
    onOpenStockVoucher: (StockEntryVoucherDto) -> Unit,
    onSeeAllSalesInvoices: () -> Unit,
    onSeeAllStockInvoices: () -> Unit
) {
    val isBn = languageCode == "bn"
    val salesTotal = remember(salesInvoices) { salesInvoices.sumOf { it.grandTotal } }
    val stockTotal = remember(stockVouchers, showPurchaseCost) {
        stockVouchers.sumOf { v ->
            if (showPurchaseCost && v.totalCostValue > 0.0) v.totalCostValue else v.totalSellingValue
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 12.dp)
            .testTag("dash_bottom_invoices_two_grid"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionHeader(
            title = if (isBn) "বিক্রি ও স্টক এন্ট্রি ইনভয়েস" else "Sales & Stock Entry Invoices",
            actionText = if (isBn) "সব ইনভয়েস >" else "All >",
            onAction = onSeeAllSalesInvoices
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            // GRID 1: Sales Invoices (বিক্রির ইনভয়েস)
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .testTag("dash_sales_invoices_grid"),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, BorderLight),
                shadowElevation = 1.5.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(DeepNavy, PrimaryBlue)))
                            .clickable(onClick = onSeeAllSalesInvoices)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Rounded.ReceiptLong,
                                    contentDescription = null,
                                    tint = SkyBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isBn) "বিক্রির ইনভয়েস" else "Sales Invoices",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = DateUtils.localizeDigits(salesInvoices.size.toString(), languageCode),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = CurrencyFormatter.bdtLocalized(salesTotal, languageCode),
                                color = SkyBlue,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (isBn) "সব >" else "All >",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Entries List
                    if (salesInvoices.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Receipt,
                                contentDescription = null,
                                tint = PrimaryBlue.copy(alpha = 0.45f),
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = if (isBn) "এখনো বিক্রির ইনভয়েস নেই" else "No sales invoices yet",
                                style = MaterialTheme.typography.labelSmall,
                                color = SecondaryTextSlate,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            salesInvoices.forEach { inv ->
                                Surface(
                                    onClick = { onOpenInvoice(inv) },
                                    shape = RoundedCornerShape(11.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, BorderLight),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("home_sales_inv_${inv.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = inv.invoiceNumber,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PrimaryBlue,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = inv.customerName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DeepNavy,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (inv.itemsSnapshot.isNotEmpty()) {
                                            val previewLine = inv.itemsSnapshot.take(2).mapIndexed { i, it ->
                                                "${i + 1}.${it.productName}"
                                            }.joinToString(" ") + if (inv.itemsSnapshot.size > 2) " +${inv.itemsSnapshot.size - 2}" else ""
                                            Text(
                                                text = previewLine,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SecondaryTextSlate,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = CurrencyFormatter.bdt(inv.grandTotal),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = PrimaryBlue,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = if (inv.dueAmount > 0.0) (if (isBn) "বাকি" else "Due")
                                                else (if (isBn) "পরিশোধ" else "Paid"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (inv.dueAmount > 0.0) ErrorRed else SuccessGreen,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                        Text(
                                            text = DateUtils.shortDate(inv.issuedAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SecondaryTextSlate,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // GRID 2: Stock Entry Invoices (স্টক এন্ট্রি ইনভয়েস)
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .testTag("dash_stock_invoices_grid"),
                shape = RoundedCornerShape(16.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, BorderLight),
                shadowElevation = 1.5.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(PrimaryBlue, RoyalBlue)))
                            .clickable(onClick = onSeeAllStockInvoices)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Rounded.Inventory2,
                                    contentDescription = null,
                                    tint = SkyBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isBn) "স্টক এন্ট্রি ইনভয়েস" else "Stock Invoices",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = "${stockVouchers.size}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = CurrencyFormatter.bdtLocalized(stockTotal, languageCode),
                                color = SkyBlue,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (isBn) "সব >" else "All >",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Entries List
                    if (stockVouchers.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Inventory,
                                contentDescription = null,
                                tint = RoyalBlue.copy(alpha = 0.45f),
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = if (isBn) "এখনো স্টক ইনভয়েস নেই" else "No stock invoices yet",
                                style = MaterialTheme.typography.labelSmall,
                                color = SecondaryTextSlate,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            stockVouchers.forEach { voucher ->
                                val qtyStr = if (voucher.quantity % 1.0 == 0.0) voucher.quantity.toInt().toString() else voucher.quantity.toString()
                                val entryVal = if (showPurchaseCost && voucher.totalCostValue > 0.0) voucher.totalCostValue else voucher.totalSellingValue
                                Surface(
                                    onClick = { onOpenStockVoucher(voucher) },
                                    shape = RoundedCornerShape(11.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, BorderLight),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("home_stock_voucher_${voucher.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = voucher.voucherNumber,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = RoyalBlue,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = voucher.productName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DeepNavy,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (voucher.note.isNotBlank()) {
                                            Text(
                                                text = voucher.note,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = PrimaryBlue,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "+$qtyStr ${voucher.unit}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = RoyalBlue,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Text(
                                                text = CurrencyFormatter.bdtLocalized(entryVal, languageCode),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = DeepNavy,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1
                                            )
                                        }
                                        Text(
                                            text = DateUtils.shortDate(voucher.createdAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SecondaryTextSlate,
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
    }
}

@Composable
private fun DailyProfitLossActionCard(
    title: String,
    value: String,
    monthlySubtitle: String,
    actionLabel: String,
    icon: ImageVector,
    accentColor: Color,
    onCardClick: () -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardTestTag: String,
    addBtnTestTag: String
) {
    HisabNexaCard(
        modifier = modifier.testTag(cardTestTag),
        containerColor = MaterialTheme.colorScheme.surface,
        borderColor = accentColor.copy(alpha = 0.28f),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
        onClick = onCardClick
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(21.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = accentColor,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = monthlySubtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Surface(
                onClick = onAddClick,
                shape = RoundedCornerShape(10.dp),
                color = accentColor.copy(alpha = 0.11f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.32f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag(addBtnTestTag)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeStructuredDailyReportCard(
    prettySelectedDate: String,
    stats: DashboardComputedStats,
    handDeposited: Double = 0.0,
    bankDeposited: Double = 0.0,
    canViewProfit: Boolean,
    canViewLoss: Boolean,
    canViewExpense: Boolean,
    canViewPurchasePrice: Boolean,
    languageCode: String,
    onPrevDate: () -> Unit,
    onNextDate: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenDetails: () -> Unit = {}
) {
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    val showCosting = canViewPurchasePrice || canViewProfit

    HisabNexaCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dash_structured_daily_report_card"),
        containerColor = MaterialTheme.colorScheme.surface,
        borderColor = MaterialTheme.colorScheme.outline,
        onClick = onOpenDetails
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header: "দৈনিক রিপোর্ট" + inline Prev/Next arrows + Calendar filter icon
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
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(PrimaryBlue.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Assessment,
                            contentDescription = null,
                            tint = PrimaryBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isBn) "দৈনিক রিপোর্ট" else "Daily Report",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = prettySelectedDate,
                            style = MaterialTheme.typography.labelSmall,
                            color = PrimaryBlue,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Date arrows + Calendar icon filter (48dp touch targets)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPrevDate,
                        modifier = Modifier.testTag("daily_report_prev_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = t.back,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = onOpenCalendar,
                        modifier = Modifier.testTag("daily_report_calendar_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = t.date,
                            tint = PrimaryBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onNextDate,
                        modifier = Modifier.testTag("daily_report_next_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = t.next,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Compact summary box (ONLY: মোট বিক্রি, পণ্যের কস্টিং, দৈনিক খরচ, মোট ফলাফল)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryMetricRow(
                        label = if (isBn) "মোট বিক্রি" else "Total Sales",
                        value = CurrencyFormatter.bdtLocalized(stats.selectedDateSales, languageCode),
                        valueColor = RoyalBlue,
                        bold = true
                    )
                    if (showCosting) {
                        SummaryMetricRow(
                            label = if (isBn) "পণ্যের কস্টিং (ক্রয়মূল্য)" else "Product Costing",
                            value = CurrencyFormatter.bdtLocalized(stats.selectedDateCogs, languageCode),
                            valueColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (canViewExpense) {
                        SummaryMetricRow(
                            label = t.dailyShopExpense,
                            value = CurrencyFormatter.bdtLocalized(stats.selectedDateExpense, languageCode),
                            valueColor = ErrorRed
                        )
                    }
                    SummaryMetricRow(
                        label = if (isBn) "হাতে জমা দেওয়া হয়েছে" else "Hand Cash Submitted",
                        value = CurrencyFormatter.bdtLocalized(handDeposited, languageCode),
                        valueColor = if (handDeposited > 0.0) PrimaryBlue else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SummaryMetricRow(
                        label = if (isBn) "ব্যাংকে জমা দেওয়া হয়েছে" else "Bank / MFS Deposited",
                        value = CurrencyFormatter.bdtLocalized(bankDeposited, languageCode),
                        valueColor = if (bankDeposited > 0.0) PrimaryBlue else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (canViewProfit) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 2.dp),
                            color = MaterialTheme.colorScheme.outline
                        )
                        val isGain = stats.selectedDateNetProfit >= 0
                        SummaryMetricRow(
                            label = if (isGain) {
                                if (isBn) "মোট ফলাফল (নিট লাভ)" else "Net Result (Profit)"
                            } else {
                                if (isBn) "মোট ফলাফল (নিট লস)" else "Net Result (Loss)"
                            },
                            value = CurrencyFormatter.bdtLocalized(kotlin.math.abs(stats.selectedDateNetProfit), languageCode),
                            valueColor = if (isGain) SuccessGreen else ErrorRed,
                            bold = true
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = PrimaryBlue.copy(alpha = 0.07f)
            ) {
                val monthParts = buildList {
                    if (isBn) {
                        add("বিক্রি: ${CurrencyFormatter.bdtLocalized(stats.selectedMonthSales, languageCode)}")
                        if (canViewExpense) add("খরচ: ${CurrencyFormatter.bdtLocalized(stats.selectedMonthExpense, languageCode)}")
                        if (canViewProfit) add("লাভ: ${CurrencyFormatter.bdtLocalized(stats.selectedMonthTotalProfit, languageCode)}")
                        if (canViewLoss) add("লস: ${CurrencyFormatter.bdtLocalized(stats.selectedMonthTotalLoss, languageCode)}")
                    } else {
                        add("Sales: ${CurrencyFormatter.bdt(stats.selectedMonthSales)}")
                        if (canViewExpense) add("Expense: ${CurrencyFormatter.bdt(stats.selectedMonthExpense)}")
                        if (canViewProfit) add("Profit: ${CurrencyFormatter.bdt(stats.selectedMonthTotalProfit)}")
                        if (canViewLoss) add("Loss: ${CurrencyFormatter.bdt(stats.selectedMonthTotalLoss)}")
                    }
                }
                val prefix = if (isBn) "এই মাসে — " else "This Month — "
                Text(
                    text = prefix + monthParts.joinToString(" | "),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrimaryBlue,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }

            Button(
                onClick = onOpenDetails,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("daily_report_details_btn"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryBlue,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = if (isBn) "বিস্তারিত দেখুন" else "View Details",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = if (isBn) "বিস্তারিত রিপোর্ট খুলুন" else "Open detailed report",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun AddManualProfitLossDialog(
    isProfit: Boolean,
    selectedDateKey: String,
    languageCode: String,
    onSave: (title: String, amount: Double, method: String, desc: String) -> Unit,
    onDismiss: () -> Unit
) {
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    val accent = if (isProfit) SuccessGreen else ErrorRed
    val quickTags = remember(isProfit, isBn) {
        if (isProfit) {
            if (isBn) listOf("কমিশন লাভ", "অতিরিক্ত লাভ", "সার্ভিস চার্জ", "ক্যাশব্যাক")
            else listOf("Commission", "Extra Profit", "Service Fee", "Cashback")
        } else {
            if (isBn) listOf("পণ্য নষ্ট / ড্যামেজ", "ডিসকাউন্ট লস", "বাকি মওকুফ", "যন্ত্রাংশ ক্ষতি")
            else listOf("Damaged Goods", "Discount Loss", "Due Write-off", "Parts Damage")
        }
    }
    var title by remember(isProfit) { mutableStateOf(quickTags.first()) }
    var amountStr by remember(isProfit) { mutableStateOf("") }
    var method by remember(isProfit) { mutableStateOf("cash") }
    var desc by remember(isProfit) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isProfit) t.addProfitBtn else t.addLossBtn,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = t.close)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "${t.date}: ${DateUtils.displayDate(selectedDateKey, languageCode)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = PrimaryBlue,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickTags.forEach { tag ->
                        FilterChip(
                            selected = title == tag,
                            onClick = { title = tag },
                            label = { Text(tag, fontWeight = FontWeight.Bold) },
                            colors = hisabBlueChipColors()
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(
                            if (isProfit) (if (isBn) "লাভের উৎস / শিরোনাম" else "Profit Source / Title")
                            else (if (isBn) "লসের কারণ / শিরোনাম" else "Loss Reason / Title")
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = { Text(if (isBn) "টাকার পরিমাণ (৳) *" else "Amount (৳) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("manual_profit_loss_amount_input")
                )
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
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text(t.expenseDescHint) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val amt = CurrencyFormatter.parseAmount(amountStr) ?: 0.0
            Button(
                onClick = {
                    if (title.isNotBlank() && amt > 0.0) {
                        onSave(title.trim(), amt, method, desc.trim())
                    }
                },
                enabled = title.isNotBlank() && amt > 0.0,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                modifier = Modifier.testTag("manual_profit_loss_save_btn")
            ) {
                Text(t.save, fontWeight = FontWeight.ExtraBold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text(t.cancel, fontWeight = FontWeight.Bold) }
        }
    )
}

