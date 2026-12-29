package com.example.ui.screens.reports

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
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.data.CashDepositChannel
import com.example.core.data.CashManualEntry
import com.example.core.export.ExportShareHelper
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.FinanceMetricsHelper
import com.example.core.util.L10n
import com.example.ui.components.BusinessDatePickerDialog
import com.example.ui.components.HisabNexaCard
import com.example.ui.components.hisabBlueChipColors
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import kotlinx.coroutines.launch

@Composable
fun ReportsScreen(
    state: HisabNexaUiState,
    cashEntries: List<CashManualEntry> = emptyList(),
    languageCode: String = "bn",
    onDateSelected: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    val selectedDateKey = state.selectedDateKey
    val todayKey = DateUtils.todayKey()
    var showDatePicker by remember { mutableStateOf(false) }

    val availableReports = remember(state.capabilities, languageCode) {
        buildList {
            add("daily_sales" to if (isBn) "দৈনিক রিপোর্ট" else "Daily Report")
            add("monthly_sales" to if (isBn) "মাসিক বিক্রি" else "Monthly Sales")
            add("yearly_sales" to if (isBn) "বাৎসরিক বিক্রি" else "Yearly Sales")
            if (state.capabilities.canManagePurchases) {
                add("purchase" to if (isBn) "ক্রয় রিপোর্ট" else "Purchase Report")
            }
            if (state.capabilities.canViewProfit && state.capabilities.canViewFinancialReports) {
                add("profit" to if (isBn) "প্রফিট রিপোর্ট" else "Profit Report")
            }
            add("expense" to if (isBn) "খরচ রিপোর্ট" else "Expense Report")
            add("income" to if (isBn) "আয় রিপোর্ট" else "Income Report")
            add("cust_due" to t.customerDue)
            add("sup_due" to t.supplierDue)
            add("stock" to if (isBn) "পণ্য স্টক" else "Product Stock")
            if (state.capabilities.canViewPurchasePrice) {
                add("valuation" to if (isBn) "স্টক ভ্যালুয়েশন" else "Inventory Valuation")
            }
            add("payments" to t.payments)
        }
    }

    var selectedReportKey by remember { mutableStateOf(availableReports.first().first) }
    val selectedTitle = availableReports.firstOrNull { it.first == selectedReportKey }?.second ?: t.reports
    val prettySelectedDate = remember(selectedDateKey, languageCode) {
        DateUtils.displayDatePretty(selectedDateKey, languageCode)
    }

    val canViewProfit = state.capabilities.canViewProfit
    val showCosting = state.capabilities.canViewPurchasePrice || canViewProfit
    val realProducts = remember(state.products) {
        state.products.filterNot { it.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true) }
    }
    val invoicesBySaleId = remember(state.invoices) { state.invoices.associateBy { it.saleId } }

    // Daily summary metrics matching the Home Page structured Daily Report card
    val dailySummary = remember(
        state.sales,
        state.expenses,
        state.incomeList,
        cashEntries,
        selectedDateKey
    ) {
        val targetDk = selectedDateKey.trim().take(10)
        val daySales = state.sales.filter { DateUtils.isSameLocalDate(it.createdAt, selectedDateKey) }
        val dayAllExpenses = state.expenses.distinctBy { it.id }.filter { it.expenseDate.trim().take(10) == targetDk }
        val dayShopExpenses = dayAllExpenses.filterNot {
            FinanceMetricsHelper.isLossExpenseCategory(it.category) ||
                FinanceMetricsHelper.isCashTransferOrDepositExpense(it.category, it.description)
        }
        val dayTransferExpenses = dayAllExpenses.filter {
            FinanceMetricsHelper.isCashTransferOrDepositExpense(it.category, it.description)
        }
        val dayManualLosses = dayAllExpenses.filter { FinanceMetricsHelper.isLossExpenseCategory(it.category) }
        val dayIncome = state.incomeList.filter { it.incomeDate.trim().take(10) == targetDk }

        var handDeposited = 0.0
        var bankDeposited = 0.0
        cashEntries.distinctBy { it.id }.forEach { entry ->
            if (entry.kind != CashManualEntry.KIND_CASH_IN && entry.entryDate.trim().take(10) == targetDk) {
                if (CashDepositChannel.fromKey(entry.channel) == CashDepositChannel.HAND) {
                    handDeposited += entry.amount.coerceAtLeast(0.0)
                } else {
                    bankDeposited += entry.amount.coerceAtLeast(0.0)
                }
            }
        }
        dayTransferExpenses.forEach { exp ->
            if (FinanceMetricsHelper.isHandCashDeposit(exp.category, exp.description, exp.paymentMethod)) {
                handDeposited += exp.amount.coerceAtLeast(0.0)
            } else {
                bankDeposited += exp.amount.coerceAtLeast(0.0)
            }
        }

        val totalSales = daySales.sumOf { it.grandTotal }
        val totalCogs = daySales.sumOf { sale ->
            sale.costOfGoodsSold ?: ((sale.grandTotal - sale.vatAmount) - FinanceMetricsHelper.effectiveSaleProfit(sale)).coerceAtLeast(0.0)
        }
        val totalExpense = dayShopExpenses.sumOf { it.amount }
        val totalIncome = dayIncome.sumOf { it.amount }
        val totalProfit = daySales.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it).coerceAtLeast(0.0) } + totalIncome
        val totalLoss = dayManualLosses.sumOf { it.amount } + daySales.sumOf { (-FinanceMetricsHelper.effectiveSaleProfit(it)).coerceAtLeast(0.0) }
        val rawSalesProfit = daySales.sumOf { FinanceMetricsHelper.effectiveSaleProfit(it) }
        val netProfit = rawSalesProfit + totalIncome - totalExpense - dayManualLosses.sumOf { it.amount }

        DailyReportSummary(
            totalSales = totalSales,
            totalCogs = totalCogs,
            totalExpense = totalExpense,
            totalProfit = totalProfit,
            totalLoss = totalLoss,
            netProfit = netProfit,
            handDeposited = handDeposited,
            bankDeposited = bankDeposited
        )
    }

    val reportRows: List<Pair<String, String>> = remember(
        selectedReportKey,
        state.sales,
        state.purchases,
        state.expenses,
        state.incomeList,
        state.customers,
        state.suppliers,
        realProducts,
        state.payments,
        invoicesBySaleId,
        selectedDateKey,
        languageCode
    ) {
        when (selectedReportKey) {
            "daily_sales" -> state.sales
                .filter { DateUtils.isSameLocalDate(it.createdAt, selectedDateKey) }
                .sortedByDescending { it.createdAt.orEmpty() }
                .map { s ->
                    val names = invoicesBySaleId[s.id]?.itemsSnapshot
                        ?.mapNotNull { it.productName.trim().takeIf { n -> n.isNotBlank() } }
                        ?.distinct()
                        ?.joinToString(", ")
                        .orEmpty()
                    val title = names.ifBlank { s.customerName.ifBlank { s.invoiceNumber } }
                    "$title • ${DateUtils.localDateKey(s.createdAt)}" to CurrencyFormatter.bdtLocalized(s.grandTotal, languageCode)
                }
            "monthly_sales" -> state.sales
                .filter { DateUtils.isSameLocalMonth(it.createdAt, selectedDateKey) }
                .sortedByDescending { it.createdAt.orEmpty() }
                .map { s ->
                    val names = invoicesBySaleId[s.id]?.itemsSnapshot
                        ?.mapNotNull { it.productName.trim().takeIf { n -> n.isNotBlank() } }
                        ?.distinct()
                        ?.joinToString(", ")
                        .orEmpty()
                    val title = names.ifBlank { s.customerName.ifBlank { s.invoiceNumber } }
                    "$title • ${DateUtils.localDateKey(s.createdAt)}" to CurrencyFormatter.bdtLocalized(s.grandTotal, languageCode)
                }
            "yearly_sales" -> state.sales
                .filter { DateUtils.isSameLocalYear(it.createdAt, selectedDateKey) }
                .sortedByDescending { it.createdAt.orEmpty() }
                .map { s ->
                    val names = invoicesBySaleId[s.id]?.itemsSnapshot
                        ?.mapNotNull { it.productName.trim().takeIf { n -> n.isNotBlank() } }
                        ?.distinct()
                        ?.joinToString(", ")
                        .orEmpty()
                    val title = names.ifBlank { s.customerName.ifBlank { s.invoiceNumber } }
                    "$title • ${DateUtils.localDateKey(s.createdAt)}" to CurrencyFormatter.bdtLocalized(s.grandTotal, languageCode)
                }
            "purchase" -> state.purchases
                .sortedByDescending { it.createdAt.orEmpty() }
                .map { "${it.supplierName.ifBlank { it.purchaseNumber }} • ${DateUtils.localDateKey(it.createdAt)}" to CurrencyFormatter.bdtLocalized(it.grandTotal, languageCode) }
            "profit" -> state.sales
                .filter { DateUtils.isSameLocalMonth(it.createdAt, selectedDateKey) }
                .sortedByDescending { it.createdAt.orEmpty() }
                .map { s ->
                    val names = invoicesBySaleId[s.id]?.itemsSnapshot
                        ?.mapNotNull { it.productName.trim().takeIf { n -> n.isNotBlank() } }
                        ?.distinct()
                        ?.joinToString(", ")
                        .orEmpty()
                    val title = names.ifBlank { s.customerName.ifBlank { s.invoiceNumber } }
                    "$title • ${DateUtils.localDateKey(s.createdAt)}" to CurrencyFormatter.bdtLocalized(FinanceMetricsHelper.effectiveSaleProfit(s), languageCode)
                }
            "expense" -> state.expenses
                .filterNot {
                    FinanceMetricsHelper.isLossExpenseCategory(it.category) ||
                        FinanceMetricsHelper.isCashTransferOrDepositExpense(it.category, it.description)
                }
                .sortedByDescending { it.expenseDate }
                .map { "${it.category} • ${it.expenseDate}" to CurrencyFormatter.bdtLocalized(it.amount, languageCode) }
            "income" -> state.incomeList
                .sortedByDescending { it.incomeDate }
                .map { "${FinanceMetricsHelper.stripProfitPrefix(it.category)} • ${it.incomeDate}" to CurrencyFormatter.bdtLocalized(it.amount, languageCode) }
            "cust_due" -> state.customers
                .filter { it.currentDue > 0 }
                .map { "${it.name} (${it.phone})" to CurrencyFormatter.bdtLocalized(it.currentDue, languageCode) }
            "sup_due" -> state.suppliers
                .filter { it.currentDue > 0 }
                .map { "${it.name} (${it.phone})" to CurrencyFormatter.bdtLocalized(it.currentDue, languageCode) }
            "stock" -> realProducts
                .map { "${it.name} (${it.sku})" to "${DateUtils.localizeDigits(it.stockQuantity.toInt().toString(), languageCode)} ${it.unit}" }
            "valuation" -> realProducts
                .map {
                    val cost = it.purchasePrice?.coerceAtLeast(0.0) ?: 0.0
                    "${it.name} (${DateUtils.localizeDigits(it.stockQuantity.toInt().toString(), languageCode)} ${it.unit})" to
                        CurrencyFormatter.bdtLocalized(cost * it.stockQuantity.coerceAtLeast(0.0), languageCode)
                }
            "payments" -> state.payments
                .sortedByDescending { it.createdAt.orEmpty() }
                .map { "${it.partyName.ifBlank { it.receiptNumber }} • ${DateUtils.localDateKey(it.createdAt)}" to "${if (it.direction == "in") "+" else "-"}${CurrencyFormatter.bdtLocalized(it.amount, languageCode)}" }
            else -> emptyList()
        }
    }

    val exportLines = remember(selectedReportKey, dailySummary, reportRows, showCosting, canViewProfit, prettySelectedDate, isBn, languageCode) {
        buildList {
            if (selectedReportKey == "daily_sales") {
                add("${if (isBn) "তারিখ" else "Date"}: $prettySelectedDate")
                add("${if (isBn) "মোট বিক্রি" else "Total Sales"} — ${CurrencyFormatter.bdtLocalized(dailySummary.totalSales, languageCode)}")
                if (showCosting) {
                    add("${if (isBn) "পণ্যের কস্টিং (ক্রয়মূল্য)" else "Product Costing"} — ${CurrencyFormatter.bdtLocalized(dailySummary.totalCogs, languageCode)}")
                }
                add("${if (isBn) "দৈনিক খরচ" else "Daily Expense"} — ${CurrencyFormatter.bdtLocalized(dailySummary.totalExpense, languageCode)}")
                add("${if (isBn) "হাতে জমা দেওয়া হয়েছে" else "Hand Cash Submitted"} — ${CurrencyFormatter.bdtLocalized(dailySummary.handDeposited, languageCode)}")
                add("${if (isBn) "ব্যাংকে জমা দেওয়া হয়েছে" else "Bank / MFS Deposited"} — ${CurrencyFormatter.bdtLocalized(dailySummary.bankDeposited, languageCode)}")
                if (canViewProfit) {
                    add("${if (isBn) "মোট লাভ" else "Total Profit"} — ${CurrencyFormatter.bdtLocalized(dailySummary.totalProfit, languageCode)}")
                    add("${if (isBn) "মোট লস" else "Total Loss"} — ${CurrencyFormatter.bdtLocalized(dailySummary.totalLoss, languageCode)}")
                    val isGain = dailySummary.netProfit >= 0
                    val netLabel = if (isGain) {
                        if (isBn) "মোট ফলাফল (নিট লাভ)" else "Net Profit"
                    } else {
                        if (isBn) "মোট ফলাফল (নিট লস)" else "Net Loss"
                    }
                    add("$netLabel — ${CurrencyFormatter.bdtLocalized(kotlin.math.abs(dailySummary.netProfit), languageCode)}")
                }
                add("----------------------------------------")
            }
            reportRows.forEach { (k, v) -> add("$k  —  $v") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(t.reports, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)

        // Top Date Bar (always accessible to inspect any date's Daily Report & filtered reports)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onDateSelected(DateUtils.shiftDate(selectedDateKey, -1)) },
                    modifier = Modifier.testTag("reports_date_prev_btn")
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
                        text = prettySelectedDate,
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
                if (selectedDateKey != todayKey) {
                    TextButton(
                        onClick = { onDateSelected(todayKey) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(t.today, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                    }
                }
                IconButton(
                    onClick = { onDateSelected(DateUtils.shiftDate(selectedDateKey, 1)) },
                    modifier = Modifier.testTag("reports_date_next_btn")
                ) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = t.next)
                }
            }
        }

        // Report Category Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            availableReports.forEach { (key, label) ->
                FilterChip(
                    selected = selectedReportKey == key,
                    onClick = { selectedReportKey = key },
                    label = { Text(label, fontWeight = FontWeight.Bold) },
                    colors = hisabBlueChipColors()
                )
            }
        }

        // Export Actions (PDF / CSV / Print)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                scope.launch {
                    runCatching {
                        val pdf = ExportShareHelper.generateTextReportPdf(
                            context,
                            "$selectedTitle ($prettySelectedDate)",
                            exportLines,
                            "hisabnexa_$selectedReportKey.pdf"
                        )
                        ExportShareHelper.shareFile(context, pdf, "application/pdf", selectedTitle)
                    }.onFailure {
                        android.widget.Toast.makeText(
                            context,
                            if (isBn) "PDF তৈরি ব্যর্থ হয়েছে" else "Failed to export PDF",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("PDF", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = {
                scope.launch {
                    runCatching {
                        val csv = ExportShareHelper.generateCsvFile(
                            context,
                            "hisabnexa_$selectedReportKey.csv",
                            "Item,Value",
                            reportRows.map { "\"${it.first}\",\"${it.second}\"" }
                        )
                        ExportShareHelper.shareFile(context, csv, "text/csv", selectedTitle)
                    }.onFailure {
                        android.widget.Toast.makeText(
                            context,
                            if (isBn) "CSV তৈরি ব্যর্থ হয়েছে" else "Failed to export CSV",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }) {
                Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("CSV", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = {
                scope.launch {
                    runCatching {
                        val pdf = ExportShareHelper.generateTextReportPdf(
                            context,
                            "$selectedTitle ($prettySelectedDate)",
                            exportLines,
                            "print_report.pdf"
                        )
                        ExportShareHelper.printPdf(context, pdf, selectedTitle)
                    }.onFailure {
                        android.widget.Toast.makeText(
                            context,
                            if (isBn) "প্রিন্ট ব্যর্থ হয়েছে" else "Failed to print PDF",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }) {
                Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(t.print, fontWeight = FontWeight.Bold)
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 84.dp)
        ) {
            if (selectedReportKey == "daily_sales") {
                item(key = "reports_daily_summary_card") {
                    HisabNexaCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reports_structured_daily_summary_card"),
                        containerColor = MaterialTheme.colorScheme.surface,
                        borderColor = MaterialTheme.colorScheme.outline
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = prettySelectedDate,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PrimaryBlue,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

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
                                    ReportSummaryRow(
                                        label = if (isBn) "মোট বিক্রি" else "Total Sales",
                                        value = CurrencyFormatter.bdtLocalized(dailySummary.totalSales, languageCode),
                                        valueColor = RoyalBlue,
                                        bold = true
                                    )
                                    if (showCosting) {
                                        ReportSummaryRow(
                                            label = if (isBn) "মোট পণ্যের কস্টিং (ক্রয়মূল্য)" else "Product Costing",
                                            value = CurrencyFormatter.bdtLocalized(dailySummary.totalCogs, languageCode),
                                            valueColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    ReportSummaryRow(
                                        label = if (isBn) "দৈনিক খরচ" else "Daily Expense",
                                        value = CurrencyFormatter.bdtLocalized(dailySummary.totalExpense, languageCode),
                                        valueColor = ErrorRed
                                    )
                                    ReportSummaryRow(
                                        label = if (isBn) "হাতে জমা দেওয়া হয়েছে" else "Hand Cash Submitted",
                                        value = CurrencyFormatter.bdtLocalized(dailySummary.handDeposited, languageCode),
                                        valueColor = if (dailySummary.handDeposited > 0.0) PrimaryBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    ReportSummaryRow(
                                        label = if (isBn) "ব্যাংকে জমা দেওয়া হয়েছে" else "Bank / MFS Deposited",
                                        value = CurrencyFormatter.bdtLocalized(dailySummary.bankDeposited, languageCode),
                                        valueColor = if (dailySummary.bankDeposited > 0.0) PrimaryBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (canViewProfit) {
                                        ReportSummaryRow(
                                            label = if (isBn) "লাভ" else "Profit",
                                            value = CurrencyFormatter.bdtLocalized(dailySummary.totalProfit, languageCode),
                                            valueColor = SuccessGreen
                                        )
                                        ReportSummaryRow(
                                            label = if (isBn) "লস" else "Loss",
                                            value = CurrencyFormatter.bdtLocalized(dailySummary.totalLoss, languageCode),
                                            valueColor = ErrorRed
                                        )
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 2.dp),
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                        val isGain = dailySummary.netProfit >= 0
                                        ReportSummaryRow(
                                            label = if (isGain) {
                                                if (isBn) "মোট ফলাফল (নিট লাভ)" else "Net Result (Profit)"
                                            } else {
                                                if (isBn) "মোট ফলাফল (নিট লস)" else "Net Result (Loss)"
                                            },
                                            value = CurrencyFormatter.bdtLocalized(kotlin.math.abs(dailySummary.netProfit), languageCode),
                                            valueColor = if (isGain) SuccessGreen else ErrorRed,
                                            bold = true
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (reportRows.isEmpty()) {
                item(key = "reports_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isBn) "এই তারিখে কোনো বিস্তারিত এন্ট্রি নেই।" else "No entries found for this date.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(reportRows) { (label, value) ->
                    HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = label,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = value,
                                fontWeight = FontWeight.ExtraBold,
                                color = PrimaryBlue,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        BusinessDatePickerDialog(
            initialDateKey = selectedDateKey,
            confirmLabel = t.done,
            cancelLabel = t.cancel,
            onDateSelected = onDateSelected,
            onDismiss = { showDatePicker = false }
        )
    }
}

private data class DailyReportSummary(
    val totalSales: Double,
    val totalCogs: Double,
    val totalExpense: Double,
    val totalProfit: Double,
    val totalLoss: Double,
    val netProfit: Double,
    val handDeposited: Double = 0.0,
    val bankDeposited: Double = 0.0
)

@Composable
private fun ReportSummaryRow(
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
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor
        )
    }
}
