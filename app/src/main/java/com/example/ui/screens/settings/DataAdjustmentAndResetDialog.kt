package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.ProductDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.FinanceMetricsHelper
import com.example.core.util.L10n
import com.example.core.util.PurchaseMetricsCalculator
import com.example.core.util.StockSyncUtils
import com.example.data.repository.HisabNexaRepository
import com.example.ui.components.HisabNexaCard
import com.example.ui.screens.inventory.AddProductDialog
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel
import kotlinx.coroutines.launch

@Composable
fun DataAdjustmentAndResetDialog(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn",
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val todayKey = DateUtils.todayKey()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        UnlockedAdjustmentPanel(
            vm = vm,
            state = state,
            todayKey = todayKey,
            isBn = isBn,
            languageCode = languageCode,
            onDismiss = onDismiss
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnlockedAdjustmentPanel(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    todayKey: String,
    isBn: Boolean,
    languageCode: String,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val t = L10n.of(languageCode)
    val monthKey = todayKey.take(7)
    val canViewPurchasePrice = state.capabilities.canViewPurchasePrice

    var activeTab by remember { mutableIntStateOf(0) }
    var editingProduct by remember { mutableStateOf<ProductDto?>(null) }
    var pendingPasswordAction by remember { mutableStateOf<PendingProtectedAction?>(null) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var hasCustomPin by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        hasCustomPin = vm.hasAdjustmentPassword()
    }

    val realProducts = remember(state.products) {
        state.products
            .distinctBy { it.id }
            .filterNot {
                it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) ||
                    it.status.equals("inactive", ignoreCase = true)
            }
    }
    val latestVoucherCostByProdId = remember(state.stockVouchers, state.deletedVoucherIds) {
        StockSyncUtils.latestVoucherUnitCostByProduct(
            stockVouchers = state.stockVouchers,
            deletedVoucherIds = state.deletedVoucherIds
        )
    }
    val totalItemsCount = realProducts.size
    val totalUnits = remember(realProducts) { realProducts.sumOf { it.stockQuantity.coerceAtLeast(0.0) } }
    val totalStockCost = remember(realProducts, latestVoucherCostByProdId) {
        realProducts.sumOf { p ->
            val unitCost = p.purchasePrice?.takeIf { it > 0.0 } ?: latestVoucherCostByProdId[p.id] ?: 0.0
            (p.stockQuantity.coerceAtLeast(0.0) * unitCost).coerceAtLeast(0.0)
        }
    }
    val totalStockSell = remember(realProducts) {
        realProducts.sumOf { (it.sellingPrice.coerceAtLeast(0.0) * it.stockQuantity.coerceAtLeast(0.0)).coerceAtLeast(0.0) }
    }
    val activeStockValue = if (canViewPurchasePrice) totalStockCost else totalStockSell

    // Live Current Month Metrics (identical formulas to DashboardScreen)
    val monthSalesList = remember(state.sales, todayKey) {
        state.sales.distinctBy { it.id }.filter { DateUtils.isSameLocalMonth(it.createdAt, todayKey) }
    }
    val monthSalesTotal = remember(monthSalesList) { monthSalesList.sumOf { it.grandTotal } }
    val monthPurchaseTotal = remember(state.purchases, state.stockVouchers, state.stockMovements, realProducts, state.deletedVoucherIds, todayKey) {
        PurchaseMetricsCalculator.computeTotals(
            purchases = state.purchases,
            stockVouchers = state.stockVouchers,
            stockMovements = state.stockMovements,
            products = realProducts,
            targetDateKey = todayKey,
            deletedVoucherIds = state.deletedVoucherIds
        ).month
    }
    val monthIncomeTotal = remember(state.incomeList, todayKey) {
        state.incomeList.distinctBy { it.id }
            .filter { DateUtils.isSameLocalMonth(it.incomeDate, todayKey) }
            .sumOf { it.amount }
    }
    val monthManualLossTotal = remember(state.expenses, todayKey) {
        state.expenses.distinctBy { it.id }
            .filter {
                FinanceMetricsHelper.isLossExpenseCategory(it.category) &&
                    DateUtils.isSameLocalMonth(it.expenseDate, todayKey)
            }
            .sumOf { it.amount }
    }
    val monthProfitTotal = remember(monthSalesList, monthIncomeTotal) {
        monthSalesList.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it).coerceAtLeast(0.0) } + monthIncomeTotal
    }
    val monthLossTotal = remember(monthSalesList, monthManualLossTotal) {
        monthManualLossTotal + monthSalesList.sumOf { (-FinanceMetricsHelper.effectiveSaleProfit(it)).coerceAtLeast(0.0) }
    }

    val bizIdForAdj = state.activeBusiness?.id.orEmpty()
    val hasMonthAdjustments = remember(state.sales, state.purchases, state.incomeList, state.expenses, state.products, monthKey, bizIdForAdj) {
        state.sales.any { it.id == "adj-month-sale-$monthKey" } ||
            state.purchases.any { it.id == "adj-month-pur-$monthKey" } ||
            state.incomeList.any { it.id == "adj-month-income-$monthKey" } ||
            state.expenses.any { it.id == "adj-month-loss-$monthKey" } ||
            (bizIdForAdj.isNotBlank() && state.products.any { it.id == "adj-stock-prod-$bizIdForAdj" })
    }

    var monthSalesInput by remember(monthSalesTotal) { mutableStateOf(fmtNum(monthSalesTotal)) }
    var monthPurchaseInput by remember(monthPurchaseTotal) { mutableStateOf(fmtNum(monthPurchaseTotal)) }
    var stockValueInput by remember(activeStockValue) { mutableStateOf(fmtNum(activeStockValue)) }
    var stockQtyInput by remember(totalUnits) { mutableStateOf(fmtNum(totalUnits)) }
    var monthProfitInput by remember(monthProfitTotal) { mutableStateOf(fmtNum(monthProfitTotal)) }
    var monthLossInput by remember(monthLossTotal) { mutableStateOf(fmtNum(monthLossTotal)) }

    val isDarkBg = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val headerBg = if (isDarkBg) MaterialTheme.colorScheme.surface else Color.White
    val headerFg = if (isDarkBg) Color.White else PrimaryBlue
    val headerSubFg = if (isDarkBg) Color.White.copy(alpha = 0.72f) else SecondaryTextSlate

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(color = headerBg, contentColor = headerFg, shadowElevation = 4.dp) {
                Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_adjustment_panel")) {
                                Icon(Icons.Rounded.Close, contentDescription = t.close, tint = headerFg)
                            }
                            Column {
                                Text(
                                    text = if (isBn) "হিসাব এডিট ও সম্পূর্ণ রিসেট" else "Edit Totals & Full Reset",
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = headerFg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isBn) "প্রতিটি আপডেট বা রিসেটে একবার পাসওয়ার্ড লাগবে" else "Single password check on update or reset",
                                    fontSize = 11.sp,
                                    color = headerSubFg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { showChangePasswordDialog = true },
                            modifier = Modifier.testTag("open_change_adj_password_btn")
                        ) {
                            Icon(
                                Icons.Rounded.Key,
                                contentDescription = if (isBn) "পাসওয়ার্ড সেট/পরিবর্তন" else "Set/Change Password",
                                tint = headerFg
                            )
                        }
                    }

                    PrimaryTabRow(
                        selectedTabIndex = activeTab,
                        containerColor = headerBg,
                        contentColor = headerFg
                    ) {
                        Tab(
                            selected = activeTab == 0,
                            onClick = { activeTab = 0 },
                            text = { Text(if (isBn) "মাসিক ও স্টক" else "Monthly", fontWeight = FontWeight.Bold, maxLines = 1) },
                            modifier = Modifier.testTag("adj_tab_monthly")
                        )
                        Tab(
                            selected = activeTab == 1,
                            onClick = { activeTab = 1 },
                            text = { Text(if (isBn) "পণ্য এডিট" else "Items", fontWeight = FontWeight.Bold, maxLines = 1) },
                            modifier = Modifier.testTag("adj_tab_stock")
                        )
                        Tab(
                            selected = activeTab == 2,
                            onClick = { activeTab = 2 },
                            text = { Text(if (isBn) "রিসেট (০)" else "Reset", fontWeight = FontWeight.Bold, maxLines = 1) },
                            modifier = Modifier.testTag("adj_tab_reset")
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            if (statusBanner != null) {
                Surface(
                    color = SuccessGreen.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            statusBanner.orEmpty(),
                            color = SuccessGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { statusBanner = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = t.close, tint = SuccessGreen, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            when (activeTab) {
                0 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HisabNexaCard(modifier = Modifier.fillMaxWidth(), borderColor = PrimaryBlue) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (isBn) "বর্তমান মাসিক ও স্টক সারসংক্ষেপ" else "Current Monthly & Stock Summary",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PrimaryBlue
                                )
                                SummaryMetricRow(if (isBn) "এ মাসের মোট বিক্রয়" else "This Month Sales", monthSalesTotal, PrimaryBlue)
                                SummaryMetricRow(if (isBn) "এ মাসের মোট ক্রয়" else "This Month Purchase", monthPurchaseTotal, PrimaryBlue)
                                SummaryMetricRow(if (isBn) "মোট স্টক মূল্য" else "Total Stock Value", activeStockValue, PrimaryBlue)
                                SummaryMetricRow(
                                    label = if (isBn) "কয়টি আইটেমে কয়টি পণ্য" else "Items & Total Qty",
                                    valueText = if (isBn) "${DateUtils.localizeDigits(totalItemsCount.toString(), languageCode)} টি আইটেম • ${fmtNum(totalUnits)} পিস" else "$totalItemsCount items • ${fmtNum(totalUnits)} pcs",
                                    accent = PrimaryBlue
                                )
                                SummaryMetricRow(if (isBn) "এ মাসের লাভ" else "This Month Profit", monthProfitTotal, SuccessGreen)
                                SummaryMetricRow(if (isBn) "এ মাসের লস" else "This Month Loss", monthLossTotal, ErrorRed)
                            }
                        }

                        HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = if (isBn) "পাসওয়ার্ড দিয়ে হিসাব আপডেট করুন" else "Update Totals with Password",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DeepNavy
                                )
                                OutlinedTextField(
                                    value = monthSalesInput,
                                    onValueChange = { monthSalesInput = it },
                                    label = { Text(if (isBn) "এ মাসের মোট বিক্রয় (৳)" else "This Month Total Sales (৳)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth().testTag("adj_month_sales_input")
                                )
                                OutlinedTextField(
                                    value = monthPurchaseInput,
                                    onValueChange = { monthPurchaseInput = it },
                                    label = { Text(if (isBn) "এ মাসের মোট ক্রয় (৳)" else "This Month Total Purchase (৳)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth().testTag("adj_month_purchase_input")
                                )
                                OutlinedTextField(
                                    value = stockValueInput,
                                    onValueChange = { stockValueInput = it },
                                    label = { Text(if (isBn) "মোট স্টক মূল্য (৳)" else "Total Stock Value (৳)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth().testTag("adj_total_stock_value_input")
                                )
                                OutlinedTextField(
                                    value = stockQtyInput,
                                    onValueChange = { stockQtyInput = it },
                                    label = { Text(if (isBn) "মোট স্টক পিস / সংখ্যা (আইটেম: $totalItemsCount)" else "Total Stock Qty (Items: $totalItemsCount)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth().testTag("adj_total_stock_qty_input")
                                )
                                OutlinedTextField(
                                    value = monthProfitInput,
                                    onValueChange = { monthProfitInput = it },
                                    label = { Text(if (isBn) "এ মাসের লাভ (৳)" else "This Month Profit (৳)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth().testTag("adj_month_profit_input")
                                )
                                OutlinedTextField(
                                    value = monthLossInput,
                                    onValueChange = { monthLossInput = it },
                                    label = { Text(if (isBn) "এ মাসের লস (৳)" else "This Month Loss (৳)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth().testTag("adj_month_loss_input")
                                )

                                Text(
                                    text = if (isBn)
                                        "আপডেট বাটনে চাপ দিলে একবার পাসওয়ার্ড চাওয়া হবে। আপনার অ্যাকাউন্টের লগইন পাসওয়ার্ড (অথবা সেট করা নিরাপত্তা পাসওয়ার্ড) দিলেই আপডেট হয়ে যাবে।"
                                    else
                                        "Clicking Update asks for your password once (account login password or custom security password).",
                                    fontSize = 11.5.sp,
                                    color = SecondaryTextSlate
                                )

                                Button(
                                    onClick = {
                                        val sVal = monthSalesInput.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: monthSalesTotal
                                        val pVal = monthPurchaseInput.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: monthPurchaseTotal
                                        val svVal = stockValueInput.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: activeStockValue
                                        val sqVal = stockQtyInput.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: totalUnits
                                        val prVal = monthProfitInput.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: monthProfitTotal
                                        val lVal = monthLossInput.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: monthLossTotal

                                        pendingPasswordAction = PendingProtectedAction(
                                            title = if (isBn) "পাসওয়ার্ড দিয়ে আপডেট নিশ্চিত করুন" else "Confirm Update",
                                            description = if (isBn)
                                                "এ মাসের ক্রয়, বিক্রয়, স্টক মূল্য, স্টক পিস ও লাভ-লস আপডেট করতে আপনার পাসওয়ার্ড দিন।"
                                            else
                                                "Enter your password to apply the updated monthly and stock totals.",
                                            confirmLabel = if (isBn) "আপডেট করুন" else "Update",
                                            isDestructive = false,
                                            onConfirmed = {
                                                vm.adjustMonthlyAndStockTotals(
                                                    anchorDateKey = todayKey,
                                                    targetMonthSales = sVal,
                                                    targetMonthPurchase = pVal,
                                                    targetMonthProfit = prVal,
                                                    targetMonthLoss = lVal,
                                                    targetStockValue = svVal,
                                                    targetStockQty = sqVal,
                                                    canViewPurchasePrice = canViewPurchasePrice,
                                                    isBn = isBn
                                                )
                                                statusBanner = if (isBn) "সব মাসিক ও স্টক হিসাব সফলভাবে আপডেট হয়েছে।" else "Monthly and stock totals updated."
                                            }
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("save_month_adjustments_btn")
                                ) {
                                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isBn) "পাসওয়ার্ড দিয়ে আপডেট করুন" else "Update with Password", fontWeight = FontWeight.ExtraBold)
                                }

                                OutlinedButton(
                                    onClick = { activeTab = 1 },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("jump_to_stock_edit_btn")
                                ) {
                                    Icon(Icons.Rounded.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) "প্রতিটি পণ্য ও দাম আলাদাভাবে এডিট করুন" else "Edit Individual Items & Prices",
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                if (hasMonthAdjustments) {
                                    OutlinedButton(
                                        onClick = {
                                            pendingPasswordAction = PendingProtectedAction(
                                                title = if (isBn) "সমন্বয় মুছতে পাসওয়ার্ড দিন" else "Confirm Clear Adjustments",
                                                description = if (isBn)
                                                    "মাসিক সমন্বয় মুছে আসল হিসাব ফিরিয়ে আনতে আপনার পাসওয়ার্ড দিন।"
                                                else
                                                    "Enter your password to remove monthly adjustments and restore original totals.",
                                                confirmLabel = if (isBn) "মুছে আসল হিসাব দেখুন" else "Restore Original",
                                                isDestructive = true,
                                                onConfirmed = {
                                                    vm.clearMonthAdjustments(todayKey, isBn)
                                                    statusBanner = if (isBn) "মাসিক সমন্বয় মুছে আসল হিসাব ফিরিয়ে আনা হয়েছে।" else "Monthly adjustments cleared."
                                                }
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.5f)),
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("clear_month_adjustments_btn")
                                    ) {
                                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isBn) "মাসিক সমন্বয় মুছে আসল হিসাব দেখুন" else "Clear Monthly Adjustments", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    val filteredProducts = remember(realProducts, searchQuery) {
                        if (searchQuery.isBlank()) realProducts
                        else realProducts.filter {
                            it.name.contains(searchQuery, true) ||
                                it.categoryName.contains(searchQuery, true) ||
                                it.sku.contains(searchQuery, true)
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            HisabNexaCard(modifier = Modifier.fillMaxWidth(), borderColor = PrimaryBlue) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = if (isBn) "মোট স্টকের হিসাব" else "Total Stock Summary",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PrimaryBlue
                                    )
                                    SummaryMetricRow(if (isBn) "মোট আইটেম" else "Total Items", totalItemsCount.toDouble(), PrimaryBlue, isCurrency = false)
                                    SummaryMetricRow(if (isBn) "মোট পিস / পরিমাণ" else "Total Qty", totalUnits, PrimaryBlue, isCurrency = false)
                                    SummaryMetricRow(if (isBn) "মোট ক্রয় মূল্য" else "Total Cost Value", totalStockCost, PrimaryBlue)
                                    SummaryMetricRow(if (isBn) "মোট বিক্রয় মূল্য" else "Total Selling Value", totalStockSell, SuccessGreen)
                                }
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                placeholder = { Text(if (isBn) "পণ্যের নাম বা ক্যাটাগরি খুঁজুন..." else "Search products...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("adj_stock_search_input")
                            )
                        }
                        if (filteredProducts.isEmpty()) {
                            item {
                                Text(
                                    text = if (isBn) "কোনো স্টক পণ্য পাওয়া যায়নি।" else "No stock products found.",
                                    color = SecondaryTextSlate,
                                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                                )
                            }
                        } else {
                            items(filteredProducts, key = { it.id }) { prod ->
                                val unitCost = (prod.purchasePrice ?: 0.0).coerceAtLeast(0.0)
                                val qty = prod.stockQuantity.coerceAtLeast(0.0)
                                HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = prod.name,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = DeepNavy,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${if (isBn) "স্টক" else "Stock"}: ${fmtNum(qty)} ${prod.unit} • ${if (isBn) "ক্রয়" else "Cost"}: ${CurrencyFormatter.bdt(unitCost)} • ${if (isBn) "বিক্রয়" else "Sell"}: ${CurrencyFormatter.bdt(prod.sellingPrice)}",
                                                fontSize = 11.5.sp,
                                                color = SecondaryTextSlate
                                            )
                                            Text(
                                                text = "${if (isBn) "মোট মূল্য" else "Total"}: ${CurrencyFormatter.bdt(unitCost * qty)} (${if (isBn) "বিক্রয়" else "Sell"}: ${CurrencyFormatter.bdt(prod.sellingPrice * qty)})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PrimaryBlue
                                            )
                                        }
                                        IconButton(
                                            onClick = { editingProduct = prod },
                                            modifier = Modifier.testTag("adj_edit_prod_${prod.id}")
                                        ) {
                                            Icon(Icons.Rounded.Edit, contentDescription = if (isBn) "এডিট" else "Edit", tint = PrimaryBlue)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // PRIMARY FULL ZERO RESET CARD
                        HisabNexaCard(
                            modifier = Modifier.fillMaxWidth(),
                            borderColor = ErrorRed
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(24.dp))
                                    Text(
                                        text = if (isBn) "পুরা হিসাব-নিকাশ জিরো (০) ও নতুন করুন" else "Full Reset All Data to Zero",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = ErrorRed
                                    )
                                }
                                Text(
                                    text = if (isBn)
                                        "সব বিক্রি, ক্রয়, ইনভয়েস, খরচ, আয়, ক্যাশ, বাকি খাতা, কাস্টমার, সাপ্লায়ার, স্টক ও পণ্য মুছে অ্যাপটি একেবারে নতুন শূন্য (০) অবস্থায় চলে আসবে। রিসেট বাটনে চাপ দিলে একবার পাসওয়ার্ড চাওয়া হবে।"
                                    else
                                        "Clears all sales, purchases, invoices, expenses, income, cash ledger, dues, customers, suppliers, stock, and products back to a brand-new zero state. Asks for your password once.",
                                    fontSize = 12.5.sp,
                                    color = DeepNavy
                                )
                                Button(
                                    onClick = {
                                        pendingPasswordAction = PendingProtectedAction(
                                            title = if (isBn) "পুরা হিসাব জিরো (০) করতে পাসওয়ার্ড দিন" else "Confirm Full Reset to Zero",
                                            description = if (isBn)
                                                "পাসওয়ার্ড মিলে গেলে আপনার পুরা হিসাব-নিকাশ সাথে সাথে শূন্য (০) হয়ে যাবে। এটি ফেরানো যাবে না।"
                                            else
                                                "Once your password is verified, all accounting data will be reset to zero. This cannot be undone.",
                                            confirmLabel = if (isBn) "সব রিসেট (০) করুন" else "Reset All to Zero",
                                            isDestructive = true,
                                            onConfirmed = {
                                                vm.resetAllAccountingToZero(isBn = isBn)
                                                statusBanner = if (isBn) "পুরা হিসাব-নিকাশ সফলভাবে শূন্য (০) ও নতুন করা হয়েছে।" else "All accounting records reset to zero."
                                            }
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("full_reset_all_zero_btn")
                                ) {
                                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) "পাসওয়ার্ড দিয়ে পুরা হিসাব রিসেট (০)" else "Reset Everything to Zero",
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }

                        HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (isBn) "শুধু স্টকের পরিমাণ ০ করুন (পণ্য থাকবে)" else "Zero Stock Quantities Only",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DeepNavy
                                )
                                Text(
                                    text = if (isBn)
                                        "সব পণ্যের নাম ও দাম ঠিক থাকবে, কিন্তু স্টক পরিমাণ ০ হবে।"
                                    else
                                        "Keeps product names and prices while setting all stock quantities to 0.",
                                    fontSize = 12.sp,
                                    color = SecondaryTextSlate
                                )
                                OutlinedButton(
                                    onClick = {
                                        pendingPasswordAction = PendingProtectedAction(
                                            title = if (isBn) "স্টক ০ করতে পাসওয়ার্ড দিন" else "Confirm Zero Stock Reset",
                                            description = if (isBn)
                                                "সব পণ্যের স্টক ০ করতে আপনার পাসওয়ার্ড দিন।"
                                            else
                                                "Enter your password to set all stock quantities to 0.",
                                            confirmLabel = if (isBn) "স্টক ০ করুন" else "Zero Stock",
                                            isDestructive = true,
                                            onConfirmed = {
                                                vm.resetAllStock(deleteProducts = false, isBn = isBn)
                                                statusBanner = if (isBn) "সব স্টকের পরিমাণ ০ করা হয়েছে।" else "All stock quantities reset to 0."
                                            }
                                        )
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WarningAmber),
                                    border = BorderStroke(1.dp, WarningAmber),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("reset_stock_zero_btn")
                                ) {
                                    Icon(Icons.Rounded.ExposureZero, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isBn) "পাসওয়ার্ড দিয়ে স্টক ০ করুন" else "Reset Stock to 0", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }

                        HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (isBn) "নিরাপত্তা পাসওয়ার্ড (ঐচ্ছিক)" else "Security Password (Optional)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DeepNavy
                                )
                                Text(
                                    text = if (isBn) {
                                        if (hasCustomPin) "আপনি নিজস্ব নিরাপত্তা পাসওয়ার্ড সেট করেছেন। এছাড়া আপনার অ্যাকাউন্টের লগইন পাসওয়ার্ডও কাজ করবে।"
                                        else "বর্তমানে আপনার অ্যাকাউন্টের লগইন পাসওয়ার্ড দিয়েই সব আপডেট/রিসেট হবে। চাইলে আলাদা নিরাপত্তা পাসওয়ার্ডও সেট করতে পারেন।"
                                    } else {
                                        if (hasCustomPin) "Custom security password is active. Your account login password also works."
                                        else "Your account login password verifies updates/resets. You can also set a separate security password."
                                    },
                                    fontSize = 12.sp,
                                    color = SecondaryTextSlate
                                )
                                OutlinedButton(
                                    onClick = { showChangePasswordDialog = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("change_adj_password_btn")
                                ) {
                                    Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        if (hasCustomPin) {
                                            if (isBn) "নিরাপত্তা পাসওয়ার্ড পরিবর্তন করুন" else "Change Security Password"
                                        } else {
                                            if (isBn) "আলাদা নিরাপত্তা পাসওয়ার্ড সেট করুন" else "Set Security Password"
                                        },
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

    editingProduct?.let { prod ->
        AddProductDialog(
            languageCode = languageCode,
            canViewPurchasePrice = true,
            defaultDateKey = todayKey,
            initialProduct = prod,
            onSave = { name, category, sku, barcode, qrCode, purchasePrice, sellPrice, stockQty, unit, minStock, desc, uri, _, _, _, _ ->
                editingProduct = null
                pendingPasswordAction = PendingProtectedAction(
                    title = if (isBn) "পণ্য আপডেট করতে পাসওয়ার্ড দিন" else "Confirm Product Update",
                    description = if (isBn)
                        "\"$name\" এর নতুন স্টক ও দাম আপডেট করতে আপনার পাসওয়ার্ড দিন।"
                    else
                        "Enter your password to update \"$name\".",
                    confirmLabel = if (isBn) "আপডেট করুন" else "Update",
                    isDestructive = false,
                    onConfirmed = {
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
                            newImageUri = uri,
                            allowCostOverride = true
                        )
                        statusBanner = if (isBn) "\"$name\" আপডেট ও সিঙ্ক হয়েছে।" else "\"$name\" updated and synced."
                    }
                )
            },
            onDismiss = { editingProduct = null }
        )
    }

    pendingPasswordAction?.let { action ->
        var confirmPw by remember(action) { mutableStateOf("") }
        var showConfirmPw by remember(action) { mutableStateOf(false) }
        var confirmErr by remember(action) { mutableStateOf<String?>(null) }
        var busy by remember(action) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!busy) pendingPasswordAction = null },
            title = {
                Text(
                    text = action.title,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (action.isDestructive) ErrorRed else DeepNavy
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(action.description, fontSize = 13.sp)
                    OutlinedTextField(
                        value = confirmPw,
                        onValueChange = {
                            confirmPw = it
                            confirmErr = null
                        },
                        label = {
                            Text(
                                if (isBn) "অ্যাকাউন্ট লগইন বা নিরাপত্তা পাসওয়ার্ড"
                                else "Login or Security Password"
                            )
                        },
                        singleLine = true,
                        visualTransformation = if (showConfirmPw) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showConfirmPw = !showConfirmPw }) {
                                Icon(
                                    imageVector = if (showConfirmPw) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (isBn) "পাসওয়ার্ড দেখুন/লুকান" else "Toggle password visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("confirm_reset_password_input")
                    )
                    if (confirmErr != null) {
                        Text(confirmErr.orEmpty(), color = ErrorRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanPw = confirmPw.trim()
                        if (cleanPw.isEmpty()) {
                            confirmErr = if (isBn) "পাসওয়ার্ড দিন!" else "Enter your password!"
                            return@Button
                        }
                        busy = true
                        scope.launch {
                            val ok = vm.verifyProtectionPassword(cleanPw)
                            busy = false
                            if (ok) {
                                confirmPw = ""
                                pendingPasswordAction = null
                                action.onConfirmed()
                            } else {
                                confirmErr = if (isBn)
                                    "ভুল পাসওয়ার্ড! সঠিক লগইন বা নিরাপত্তা পাসওয়ার্ড দিন।"
                                else
                                    "Incorrect password! Enter your login or security password."
                            }
                        }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (action.isDestructive) ErrorRed else PrimaryBlue,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("confirm_reset_execute_btn")
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text(action.confirmLabel, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!busy) pendingPasswordAction = null }) {
                    Text(t.cancel, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showChangePasswordDialog) {
        var oldPw by remember { mutableStateOf("") }
        var newPw by remember { mutableStateOf("") }
        var confirmNewPw by remember { mutableStateOf("") }
        var changeErr by remember { mutableStateOf<String?>(null) }
        var savingPw by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!savingPw) showChangePasswordDialog = false },
            title = {
                Text(
                    if (hasCustomPin) {
                        if (isBn) "নিরাপত্তা পাসওয়ার্ড পরিবর্তন" else "Change Security Password"
                    } else {
                        if (isBn) "নিরাপত্তা পাসওয়ার্ড সেট করুন" else "Set Security Password"
                    },
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = oldPw,
                        onValueChange = { oldPw = it; changeErr = null },
                        label = {
                            Text(
                                if (hasCustomPin) {
                                    if (isBn) "পুরোনো বা লগইন পাসওয়ার্ড" else "Current or Login Password"
                                } else {
                                    if (isBn) "অ্যাকাউন্ট লগইন পাসওয়ার্ড" else "Account Login Password"
                                }
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPw,
                        onValueChange = { newPw = it; changeErr = null },
                        label = { Text(if (isBn) "নতুন পাসওয়ার্ড (কমপক্ষে ৪ অক্ষর)" else "New Password (min 4 chars)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmNewPw,
                        onValueChange = { confirmNewPw = it; changeErr = null },
                        label = { Text(if (isBn) "নতুন পাসওয়ার্ড নিশ্চিত করুন" else "Confirm New Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (changeErr != null) {
                        Text(changeErr.orEmpty(), color = ErrorRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !savingPw,
                    onClick = {
                        if (newPw.trim().length < 4) {
                            changeErr = if (isBn) "নতুন পাসওয়ার্ড কমপক্ষে ৪ অক্ষরের দিন" else "New password must be at least 4 characters"
                        } else if (newPw.trim() != confirmNewPw.trim()) {
                            changeErr = if (isBn) "নতুন পাসওয়ার্ড মেলেনি" else "New passwords do not match"
                        } else {
                            savingPw = true
                            scope.launch {
                                val ok = vm.changeAdjustmentPassword(oldPw, newPw)
                                savingPw = false
                                if (ok) {
                                    hasCustomPin = true
                                    showChangePasswordDialog = false
                                    statusBanner = if (isBn) "নিরাপত্তা পাসওয়ার্ড সফলভাবে সংরক্ষিত হয়েছে।" else "Security password saved."
                                } else {
                                    changeErr = if (isBn) "বর্তমান/লগইন পাসওয়ার্ড সঠিক নয়" else "Current/login password is incorrect"
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White)
                ) {
                    if (savingPw) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text(if (isBn) "সংরক্ষণ" else "Save", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!savingPw) showChangePasswordDialog = false }) {
                    Text(t.cancel, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun SummaryMetricRow(
    label: String,
    value: Double,
    accent: Color,
    isCurrency: Boolean = true
) {
    SummaryMetricRow(
        label = label,
        valueText = if (isCurrency) CurrencyFormatter.bdt(value) else fmtNum(value),
        accent = accent
    )
}

@Composable
private fun SummaryMetricRow(
    label: String,
    valueText: String,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 12.5.sp, color = SecondaryTextSlate, fontWeight = FontWeight.SemiBold)
        Text(
            text = valueText,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = accent
        )
    }
}

private data class PendingProtectedAction(
    val title: String,
    val description: String,
    val confirmLabel: String,
    val isDestructive: Boolean,
    val onConfirmed: () -> Unit
)

private fun fmtNum(v: Double): String {
    val r = CurrencyFormatter.round2(v)
    return if (r % 1.0 == 0.0) r.toLong().toString() else r.toString()
}
