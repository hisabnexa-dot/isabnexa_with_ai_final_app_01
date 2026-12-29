package com.example.ui.screens.finance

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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.data.CashCalculator
import com.example.core.data.CashDepositChannel
import com.example.core.data.CashLedgerPeriod
import com.example.core.data.CashLedgerRow
import com.example.core.data.CashManualEntry
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.ui.components.EmptyStateView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.InvoiceDto
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.SecondaryTextSlate
import com.example.ui.theme.SuccessGreen
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import kotlinx.coroutines.delay

@Composable
fun CashLedgerScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn",
    onBack: () -> Unit = {}
) {
    val isBn = languageCode == "bn"
    val cashEntries by vm.cashEntries.collectAsState()
    val isCashSyncing by vm.isCashSyncing.collectAsState()
    val cashSyncTableMissing by vm.cashSyncTableMissing.collectAsState()

    // Live sync with Web/Supabase whenever Cash Ledger opens and every 10s while visible
    LaunchedEffect(state.activeBusiness?.id) {
        while (true) {
            vm.refreshCashEntriesSilently()
            delay(10_000L)
        }
    }

    var selectedPeriod by remember { mutableStateOf(CashLedgerPeriod.TODAY) }
    var filterKey by remember { mutableStateOf("all") } // "all", "sale", "expense", "cash_in", "deposit"
    var showAddCashSheet by remember { mutableStateOf(false) }
    var showDepositSheet by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<CashManualEntry?>(null) }
    var previewReceiptEntry by remember { mutableStateOf<CashManualEntry?>(null) }
    var invoiceTarget by remember { mutableStateOf<CashManualEntry?>(null) }
    var detailRowTarget by remember { mutableStateOf<CashLedgerRow?>(null) }
    var saleInvoiceTarget by remember { mutableStateOf<InvoiceDto?>(null) }
    val invoicesBySaleId = remember(state.invoices) { state.invoices.associateBy { it.saleId } }

    val todayKey = DateUtils.todayKey()
    val summary = remember(state.sales, state.payments, state.expenses, cashEntries, selectedPeriod, todayKey) {
        CashCalculator.computeSummary(
            sales = state.sales,
            payments = state.payments,
            expenses = state.expenses,
            manualEntries = cashEntries,
            period = selectedPeriod,
            anchorDateKey = todayKey
        )
    }

    val allRows = remember(state.sales, state.payments, state.expenses, cashEntries, selectedPeriod, todayKey) {
        CashCalculator.buildRows(
            sales = state.sales,
            payments = state.payments,
            expenses = state.expenses,
            manualEntries = cashEntries,
            period = selectedPeriod,
            anchorDateKey = todayKey
        )
    }

    val filteredRows = remember(allRows, filterKey) {
        if (filterKey == "all") allRows else allRows.filter { it.filterKey == filterKey }
    }

    val onTheme = if (PrimaryBlue.luminance() > 0.55f) Color(0xFF1C1917) else Color.White
    val onThemeMuted = onTheme.copy(alpha = 0.8f)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 14.dp, top = 8.dp, end = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Compact Header Bar
        item(key = "cash_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("cash_ledger_back_btn")
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = if (isBn) "পেছনে" else "Back",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "এখন ক্যাশ হিসাব" else "Cash Register",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = DateUtils.displayDatePretty(todayKey, languageCode),
                        fontSize = 11.sp,
                        color = SecondaryTextSlate,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = { vm.refreshCashEntriesSilently() },
                    enabled = !isCashSyncing,
                    modifier = Modifier.testTag("cash_ledger_sync_btn")
                ) {
                    if (isCashSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = PrimaryBlue
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Sync,
                            contentDescription = if (isBn) "সিঙ্ক করুন" else "Sync",
                            tint = PrimaryBlue
                        )
                    }
                }
            }
        }

        if (cashSyncTableMissing) {
            item(key = "cash_table_missing_notice") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFFEF3C7),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            tint = Color(0xFFB45309),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isBn) {
                                "ওয়েবের সাথে ক্যাশ/ব্যাংক জমা সিঙ্ক চালু করতে Supabase-এ আপডেট schema.sql (cash_entries) রান করুন।"
                            } else {
                                "Run updated schema.sql (cash_entries) in Supabase to enable live Web cash/bank deposit sync."
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF92400E),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 2. Uniform Theme Hero Card with Crystal-Clear Cash Breakdown
        item(key = "cash_hero_summary") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = PrimaryBlue,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cash_hero_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = when (selectedPeriod) {
                                    CashLedgerPeriod.TODAY -> if (isBn) "আজকের ক্যাশে আছে" else "Cash in Hand Today"
                                    CashLedgerPeriod.MONTH -> if (isBn) "এই মাসে ক্যাশ ব্যালেন্স" else "Cash Balance (Month)"
                                    CashLedgerPeriod.ALL -> if (isBn) "মোট ক্যাশ ব্যালেন্স" else "Total Cash Balance"
                                },
                                fontSize = 11.5.sp,
                                color = onThemeMuted,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = CurrencyFormatter.bdtLocalized(summary.closingCash, languageCode),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = onTheme,
                                maxLines = 1
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(onTheme.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.AccountBalanceWallet,
                                contentDescription = null,
                                tint = onTheme,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Period Selector Pills inside hero card
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            CashLedgerPeriod.TODAY to if (isBn) "আজকে" else "Today",
                            CashLedgerPeriod.MONTH to if (isBn) "এই মাস" else "Month",
                            CashLedgerPeriod.ALL to if (isBn) "সব সময়" else "All Time"
                        ).forEach { (period, label) ->
                            val active = selectedPeriod == period
                            Surface(
                                onClick = { selectedPeriod = period },
                                shape = RoundedCornerShape(50),
                                color = if (active) onTheme else onTheme.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("cash_period_${period.key}")
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) PrimaryBlue else onTheme,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.8.dp, color = onTheme.copy(alpha = 0.2f))

                    // Crystal-clear cash equation breakdown (compact 2-column grid)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (selectedPeriod != CashLedgerPeriod.ALL) {
                            CashBreakdownRow(
                                label = if (isBn) "আগের ক্যাশ জের" else "Opening Cash",
                                value = CurrencyFormatter.bdtLocalized(summary.openingCash, languageCode),
                                valueColor = onTheme,
                                labelColor = onThemeMuted
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CashMiniBreakdownBox(
                                label = if (isBn) "+ বিক্রি নগদ" else "+ Sales Cash",
                                value = CurrencyFormatter.bdtLocalized(summary.salesPaidIn, languageCode),
                                subNote = if (summary.salesGrossTotal > summary.salesPaidIn + 0.5) {
                                    if (isBn) "মোট ${CurrencyFormatter.bdtLocalized(summary.salesGrossTotal, languageCode)}"
                                    else "Gross ${CurrencyFormatter.bdt(summary.salesGrossTotal)}"
                                } else null,
                                containerColor = onTheme.copy(alpha = 0.12f),
                                labelColor = onThemeMuted,
                                valueColor = onTheme,
                                modifier = Modifier.weight(1f)
                            )
                            CashMiniBreakdownBox(
                                label = if (isBn) "+ ক্যাশ যোগ" else "+ Cash In",
                                value = CurrencyFormatter.bdtLocalized(summary.manualCashIn, languageCode),
                                subNote = if (summary.dueCollectedIn > 0.0) {
                                    if (isBn) "বাকি আদায় ${CurrencyFormatter.bdtLocalized(summary.dueCollectedIn, languageCode)}"
                                    else "Due ${CurrencyFormatter.bdt(summary.dueCollectedIn)}"
                                } else null,
                                containerColor = onTheme.copy(alpha = 0.12f),
                                labelColor = onThemeMuted,
                                valueColor = onTheme,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CashMiniBreakdownBox(
                                label = if (isBn) "− খরচ" else "− Expenses",
                                value = CurrencyFormatter.bdtLocalized(summary.expenseOut, languageCode),
                                subNote = null,
                                containerColor = onTheme.copy(alpha = 0.12f),
                                labelColor = onThemeMuted,
                                valueColor = onTheme,
                                modifier = Modifier.weight(1f)
                            )
                            CashMiniBreakdownBox(
                                label = if (isBn) "− ক্যাশ জমা" else "− Deposited",
                                value = CurrencyFormatter.bdtLocalized(summary.depositOut, languageCode),
                                subNote = buildString {
                                    if (summary.handDepositOut > 0.0) {
                                        append(if (isBn) "হাতে ${CurrencyFormatter.bdtLocalized(summary.handDepositOut, languageCode)}" else "Hand ${CurrencyFormatter.bdt(summary.handDepositOut)}")
                                    }
                                    if (summary.bankDepositOut > 0.0) {
                                        if (isNotEmpty()) append(" • ")
                                        append(if (isBn) "ব্যাংক ${CurrencyFormatter.bdtLocalized(summary.bankDepositOut, languageCode)}" else "Bank ${CurrencyFormatter.bdt(summary.bankDepositOut)}")
                                    }
                                }.takeIf { it.isNotBlank() },
                                containerColor = onTheme.copy(alpha = 0.12f),
                                labelColor = onThemeMuted,
                                valueColor = onTheme,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // 3. Action Buttons: ক্যাশ যোগ করুন | ক্যাশ জমা দিন
        item(key = "cash_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showAddCashSheet = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SuccessGreen,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cash_ledger_add_btn")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (isBn) "ক্যাশ যোগ করুন" else "Add Cash",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = { showDepositSheet = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryBlue,
                        contentColor = onTheme
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cash_ledger_deposit_btn")
                ) {
                    Icon(Icons.Rounded.AccountBalance, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (isBn) "ক্যাশ জমা দিন" else "Deposit Cash",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // 4. Filter Pills
        item(key = "cash_filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "all" to (if (isBn) "সব" else "All"),
                    "sale" to (if (isBn) "বিক্রি" else "Sales"),
                    "expense" to (if (isBn) "খরচ" else "Expenses"),
                    "cash_in" to (if (isBn) "ক্যাশ যোগ" else "Cash In"),
                    "deposit" to (if (isBn) "ক্যাশ জমা" else "Deposits")
                ).forEach { (key, label) ->
                    val selected = filterKey == key
                    FilterChip(
                        selected = selected,
                        onClick = { filterKey = key },
                        label = {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PrimaryBlue,
                            selectedLabelColor = onTheme
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = MaterialTheme.colorScheme.outline,
                            selectedBorderColor = PrimaryBlue
                        ),
                        modifier = Modifier.testTag("cash_filter_$key")
                    )
                }
            }
        }

        // 5. Section Header
        item(key = "cash_list_label") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBn) "লেনদেনের বিবরণ" else "Cash Transactions",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${DateUtils.localizeDigits(filteredRows.size.toString(), languageCode)} ${if (isBn) "টি" else "items"}",
                    fontSize = 11.sp,
                    color = SecondaryTextSlate,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 6. Ledger Rows
        if (filteredRows.isEmpty()) {
            item(key = "cash_empty") {
                EmptyStateView(
                    title = if (isBn) "কোনো ক্যাশ লেনদেন নেই" else "No cash entries yet",
                    subtitle = if (isBn) "বিক্রি, খরচ, ক্যাশ যোগ বা জমা এখানে স্বয়ংক্রিয়ভাবে দেখাবে" else "Sales, expenses, cash-in, and deposits will appear here"
                )
            }
        } else {
            items(filteredRows, key = { it.id }) { row ->
                CashLedgerItemCard(
                    row = row,
                    languageCode = languageCode,
                    onClickRow = { clickedRow ->
                        when (clickedRow) {
                            is CashLedgerRow.ManualRow -> invoiceTarget = clickedRow.entry
                            is CashLedgerRow.SaleRow -> {
                                val inv = invoicesBySaleId[clickedRow.sale.id]
                                if (inv != null) saleInvoiceTarget = inv else detailRowTarget = clickedRow
                            }
                            is CashLedgerRow.DuePaymentRow,
                            is CashLedgerRow.ExpenseRow -> detailRowTarget = clickedRow
                        }
                    },
                    onOpenInvoice = { invoiceTarget = it },
                    onPreviewReceipt = { previewReceiptEntry = it },
                    onDeleteManual = { deleteTarget = it }
                )
            }
        }
    }

    if (showAddCashSheet) {
        AddCashInSheet(
            currentCashBalance = summary.allTimeCurrentCash,
            languageCode = languageCode,
            onSave = { amount, note, dateKey ->
                vm.addCashIn(
                    amount = amount,
                    note = note,
                    dateKey = dateKey,
                    onCreated = { created -> invoiceTarget = created }
                )
                showAddCashSheet = false
            },
            onDismiss = { showAddCashSheet = false }
        )
    }

    if (showDepositSheet) {
        CashDepositSheet(
            currentCashBalance = summary.allTimeCurrentCash,
            languageCode = languageCode,
            onSave = { channel, account, amount, txId, note, receiptUri, dateKey ->
                vm.addCashDeposit(
                    channel = channel,
                    accountNameOrNumber = account,
                    amount = amount,
                    transactionId = txId,
                    note = note,
                    receiptUri = receiptUri,
                    dateKey = dateKey,
                    onCreated = { created -> invoiceTarget = created }
                )
                showDepositSheet = false
            },
            onDismiss = { showDepositSheet = false }
        )
    }

    deleteTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = {
                Text(
                    if (isBn) "এন্ট্রি মুছে ফেলবেন?" else "Delete Cash Entry?",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                val label = if (entry.kind == CashManualEntry.KIND_CASH_IN) {
                    if (isBn) "ক্যাশ যোগ" else "Cash In"
                } else {
                    CashDepositChannel.fromKey(entry.channel).label(isBn)
                }
                Text(
                    text = "$label • ${CurrencyFormatter.bdtLocalized(entry.amount, languageCode)}",
                    fontSize = 13.sp,
                    color = SecondaryTextSlate
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteCashEntry(entry.id)
                        deleteTarget = null
                    }
                ) {
                    Text(
                        if (isBn) "মুছুন" else "Delete",
                        color = ErrorRed,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    invoiceTarget?.let { entry ->
        val freshEntry = cashEntries.firstOrNull {
            it.id == entry.id ||
                (entry.invoiceNumber.isNotBlank() && it.invoiceNumber.equals(entry.invoiceNumber, ignoreCase = true))
        } ?: entry
        CashDepositInvoiceDialog(
            entry = freshEntry,
            business = state.activeBusiness,
            languageCode = languageCode,
            cashBalanceAfter = summary.allTimeCurrentCash,
            onPreviewImage = { previewReceiptEntry = freshEntry },
            onDismiss = { invoiceTarget = null }
        )
    }

    previewReceiptEntry?.let { entry ->
        val localValid = entry.receiptLocalPath?.takeIf { it.isNotBlank() && File(it).exists() }
        val previewPath = localValid ?: entry.receiptRemoteUrl?.takeIf { it.isNotBlank() }
        if (!previewPath.isNullOrBlank()) {
            val ch = CashDepositChannel.fromKey(entry.channel)
            val sub = buildString {
                if (entry.invoiceNumber.isNotBlank()) append(entry.invoiceNumber)
                if (entry.accountNameOrNumber.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append(entry.accountNameOrNumber)
                }
                if (ch != CashDepositChannel.HAND && entry.transactionId.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append(entry.transactionId)
                }
            }
            CashReceiptPreviewDialog(
                imagePath = previewPath,
                title = "${ch.label(isBn)} • ${CurrencyFormatter.bdtLocalized(entry.amount, languageCode)}",
                subtitle = sub,
                languageCode = languageCode,
                onDismiss = { previewReceiptEntry = null }
            )
        }
    }

    saleInvoiceTarget?.let { inv ->
        FullScreenInvoiceDialog(
            invoice = inv,
            languageCode = languageCode,
            fallbackLogoUrl = state.activeBusiness?.logoUrl,
            products = state.products,
            onDismiss = { saleInvoiceTarget = null }
        )
    }

    detailRowTarget?.let { row ->
        CashLedgerEntryDetailDialog(
            row = row,
            businessName = state.activeBusiness?.name?.ifBlank { "HisabNexa" } ?: "HisabNexa",
            languageCode = languageCode,
            cashBalanceNow = summary.allTimeCurrentCash,
            onDismiss = { detailRowTarget = null }
        )
    }
}

@Composable
private fun CashBreakdownRow(
    label: String,
    value: String,
    valueColor: Color,
    labelColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 11.sp, color = labelColor, fontWeight = FontWeight.Medium)
        Text(text = value, fontSize = 12.sp, color = valueColor, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CashMiniBreakdownBox(
    label: String,
    value: String,
    subNote: String?,
    containerColor: Color,
    labelColor: Color,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(text = label, fontSize = 10.5.sp, color = labelColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(text = value, fontSize = 13.sp, color = valueColor, fontWeight = FontWeight.Bold, maxLines = 1)
        if (!subNote.isNullOrBlank()) {
            Text(text = subNote, fontSize = 9.5.sp, color = labelColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CashLedgerItemCard(
    row: CashLedgerRow,
    languageCode: String,
    onClickRow: (CashLedgerRow) -> Unit,
    onOpenInvoice: (CashManualEntry) -> Unit,
    onPreviewReceipt: (CashManualEntry) -> Unit,
    onDeleteManual: (CashManualEntry) -> Unit
) {
    val isBn = languageCode == "bn"
    val isPositive = row.signedAmount >= 0.0
    val amountColor = if (isPositive) SuccessGreen else ErrorRed
    val signPrefix = if (isPositive) "+" else "−"
    val absAmount = kotlin.math.abs(row.signedAmount)

    val timeLabel = remember(row.dateKey, row.sortTimeMs, languageCode) {
        val datePretty = DateUtils.displayDatePretty(row.dateKey, languageCode)
        if (row.sortTimeMs > 0L) {
            val sdf = SimpleDateFormat("hh:mm a", Locale.US)
            "$datePretty • ${sdf.format(Date(row.sortTimeMs))}"
        } else {
            datePretty
        }
    }

    val topBadgeLabel: String
    val topBadgeColor: Color
    val title: String
    val subtitle: String
    val smallTxToken: String?
    val icon = when (row) {
        is CashLedgerRow.SaleRow -> {
            topBadgeLabel = if (isBn) "বিক্রি পেমেন্ট" else "Sale Payment"
            topBadgeColor = SuccessGreen
            title = if (row.sale.customerName.isNotBlank()) {
                row.sale.customerName
            } else {
                if (isBn) "পণ্য বিক্রি" else "Product Sale"
            }
            val methodLabel = when (row.sale.paymentMethod.trim().lowercase()) {
                "cash" -> if (isBn) "হাতে হাতে পেমেন্ট" else "Cash Payment"
                "bkash" -> if (isBn) "বিকাশ" else "bKash"
                "nagad" -> if (isBn) "নগদ" else "Nagad"
                "rocket" -> if (isBn) "রকেট" else "Rocket"
                "bank" -> if (isBn) "ব্যাংক" else "Bank"
                else -> row.sale.paymentMethod.ifBlank { if (isBn) "হাতে হাতে পেমেন্ট" else "Cash" }
            }
            val invPart = row.sale.invoiceNumber.takeIf { it.isNotBlank() }
            subtitle = listOfNotNull(methodLabel, invPart).joinToString(" • ")
            smallTxToken = null
            Icons.Rounded.PointOfSale
        }
        is CashLedgerRow.DuePaymentRow -> {
            topBadgeLabel = if (isBn) "বাকি আদায়" else "Due Collection"
            topBadgeColor = SuccessGreen
            title = if (row.payment.partyName.isNotBlank()) {
                row.payment.partyName
            } else {
                if (isBn) "কাস্টমার বাকি আদায়" else "Due Collection"
            }
            val methodLabel = when (row.payment.paymentMethod.trim().lowercase()) {
                "cash" -> if (isBn) "হাতে হাতে পেমেন্ট" else "Cash Payment"
                "bkash" -> if (isBn) "বিকাশ" else "bKash"
                "nagad" -> if (isBn) "নগদ" else "Nagad"
                "rocket" -> if (isBn) "রকেট" else "Rocket"
                "bank" -> if (isBn) "ব্যাংক" else "Bank"
                else -> row.payment.paymentMethod.ifBlank { if (isBn) "হাতে হাতে" else "Cash" }
            }
            subtitle = listOf(methodLabel, row.payment.referenceNote).filter { it.isNotBlank() }.joinToString(" • ")
            smallTxToken = null
            Icons.Rounded.Payments
        }
        is CashLedgerRow.ExpenseRow -> {
            if (row.isTransferDeposit) {
                val isHand = com.example.core.util.FinanceMetricsHelper.isHandCashDeposit(
                    row.expense.category,
                    row.expense.description,
                    row.expense.paymentMethod
                )
                topBadgeLabel = if (isHand) {
                    if (isBn) "হাতে হাতে জমা" else "Hand Deposit"
                } else {
                    if (isBn) "ব্যাংক জমা" else "Bank Deposit"
                }
                topBadgeColor = PrimaryBlue
                title = row.expense.category.ifBlank {
                    if (isHand) {
                        if (isBn) "হাতে হাতে ক্যাশ জমা" else "Hand Cash Deposit"
                    } else {
                        if (isBn) "ব্যাংক / ক্যাশ জমা" else "Cash Deposit"
                    }
                }
                subtitle = row.expense.description.ifBlank {
                    if (isHand) (if (isBn) "হাতে হাতে জমা হয়েছে" else "Submitted in hand")
                    else (if (isBn) "ক্যাশ থেকে জমা হয়েছে" else "Deposited from cash")
                }
                smallTxToken = null
                if (isHand) Icons.Rounded.Handshake else Icons.Rounded.AccountBalance
            } else {
                topBadgeLabel = if (isBn) "দৈনিক খরচ" else "Shop Expense"
                topBadgeColor = ErrorRed
                title = row.expense.category.ifBlank { if (isBn) "দোকানের খরচ" else "Expense" }
                val methodLabel = when (row.expense.paymentMethod.trim().lowercase()) {
                    "cash" -> if (isBn) "হাতে হাতে" else "Cash"
                    "bkash" -> if (isBn) "বিকাশ" else "bKash"
                    "nagad" -> if (isBn) "নগদ" else "Nagad"
                    "rocket" -> if (isBn) "রকেট" else "Rocket"
                    "bank" -> if (isBn) "ব্যাংক" else "Bank"
                    else -> ""
                }
                subtitle = listOf(methodLabel, row.expense.description).filter { it.isNotBlank() }.joinToString(" • ")
                    .ifBlank { if (isBn) "খরচের জন্য ক্যাশ আউট" else "Expense paid from cash" }
                smallTxToken = null
                Icons.Rounded.ReceiptLong
            }
        }
        is CashLedgerRow.ManualRow -> {
            val e = row.entry
            if (e.kind == CashManualEntry.KIND_CASH_IN) {
                topBadgeLabel = if (isBn) "ক্যাশ যোগ" else "Cash In"
                topBadgeColor = SuccessGreen
                title = if (isBn) "হাতে হাতে ক্যাশ যোগ" else "Cash Added"
                subtitle = e.note.ifBlank { if (isBn) "মেইন ক্যাশে সরাসরি জমা" else "Direct cash added" }
                smallTxToken = null
                Icons.Rounded.AddCard
            } else {
                val ch = CashDepositChannel.fromKey(e.channel)
                val isHand = ch == CashDepositChannel.HAND
                topBadgeLabel = when (ch) {
                    CashDepositChannel.BANK -> if (isBn) "ব্যাংক জমা" else "Bank Deposit"
                    CashDepositChannel.BKASH -> if (isBn) "বিকাশ জমা" else "bKash Deposit"
                    CashDepositChannel.NAGAD -> if (isBn) "নগদ জমা" else "Nagad Deposit"
                    CashDepositChannel.ROCKET -> if (isBn) "রকেট জমা" else "Rocket Deposit"
                    CashDepositChannel.HAND -> if (isBn) "হাতে হাতে জমা" else "Hand Deposit"
                    CashDepositChannel.OTHER -> if (isBn) "অন্যান্য জমা" else "Other Deposit"
                }
                topBadgeColor = PrimaryBlue
                title = when {
                    e.note.isNotBlank() -> e.note
                    e.accountNameOrNumber.isNotBlank() -> e.accountNameOrNumber
                    isHand -> if (isBn) "হাতে হাতে ক্যাশ জমা" else "Hand Cash Submitted"
                    else -> topBadgeLabel
                }
                subtitle = buildString {
                    if (isHand) {
                        append(if (isBn) "হাতে হাতে" else "In Hand")
                        if (e.accountNameOrNumber.isNotBlank() && e.accountNameOrNumber != title) {
                            append(" • ${e.accountNameOrNumber}")
                        }
                    } else {
                        if (e.accountNameOrNumber.isNotBlank() && e.accountNameOrNumber != title) {
                            append(e.accountNameOrNumber)
                        } else if (e.accountNameOrNumber.isBlank()) {
                            append(ch.label(isBn))
                        }
                    }
                }.ifBlank { ch.label(isBn) }
                smallTxToken = if (!isHand && e.transactionId.isNotBlank()) e.transactionId.trim() else null
                depositChannelIcon(ch)
            }
        }
    }

    val iconTint = if (isPositive) SuccessGreen else if (row is CashLedgerRow.ExpenseRow && !row.isTransferDeposit) ErrorRed else PrimaryBlue
    val manualEntry = (row as? CashLedgerRow.ManualRow)?.entry

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClickRow(row) }
            .testTag("cash_row_${row.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Top Channel/Reason Pill + Amount
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = topBadgeColor.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = topBadgeLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = topBadgeColor,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (!smallTxToken.isNullOrBlank()) {
                        Text(
                            text = smallTxToken,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = SecondaryTextSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = "$signPrefix${CurrencyFormatter.bdtLocalized(absAmount, languageCode)}",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = amountColor,
                    maxLines = 1
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(iconTint.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(17.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = SecondaryTextSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = timeLabel,
                            fontSize = 10.sp,
                            color = SecondaryTextSlate.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (manualEntry != null) {
                            Icon(
                                imageVector = if (manualEntry.isSynced) Icons.Rounded.CloudDone else Icons.Rounded.CloudUpload,
                                contentDescription = if (manualEntry.isSynced) "Synced" else "Syncing",
                                tint = if (manualEntry.isSynced) SuccessGreen else SecondaryTextSlate,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
                if (manualEntry != null) {
                    IconButton(
                        onClick = { onDeleteManual(manualEntry) },
                        modifier = Modifier.testTag("cash_delete_${manualEntry.id}")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = if (isBn) "মুছুন" else "Delete",
                            tint = SecondaryTextSlate,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = if (isBn) "বিস্তারিত" else "Details",
                        tint = SecondaryTextSlate.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Invoice & Receipt strip for manual Cash In / Deposit rows
            if (manualEntry != null) {
                val localFile = manualEntry.receiptLocalPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
                val remoteUrl = manualEntry.receiptRemoteUrl?.takeIf { it.isNotBlank() }
                val thumbModel: Any? = localFile ?: remoteUrl
                val ch = CashDepositChannel.fromKey(manualEntry.channel)
                val btnText = when {
                    manualEntry.kind == CashManualEntry.KIND_CASH_IN -> if (isBn) "রশিদ দেখুন" else "View Receipt"
                    ch == CashDepositChannel.BANK -> if (isBn) "ব্যাংক ইনভয়েস" else "Bank Invoice"
                    ch == CashDepositChannel.HAND -> if (isBn) "হাতে জমার রশিদ" else "Hand Receipt"
                    else -> if (isBn) "${ch.labelBn} রশিদ" else "${ch.labelEn} Receipt"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { onOpenInvoice(manualEntry) },
                        shape = RoundedCornerShape(10.dp),
                        color = PrimaryBlue.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("cash_invoice_btn_${manualEntry.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.Receipt,
                                contentDescription = null,
                                tint = PrimaryBlue,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = btnText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue,
                                maxLines = 1
                            )
                        }
                    }
                    if (thumbModel != null) {
                        Surface(
                            onClick = { onPreviewReceipt(manualEntry) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("cash_slip_btn_${manualEntry.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AsyncImage(
                                    model = thumbModel,
                                    contentDescription = if (isBn) "রশিদ ছবি" else "Receipt photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                )
                                Text(
                                    text = if (isBn) "স্লিপ" else "Slip",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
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
private fun CashLedgerEntryDetailDialog(
    row: CashLedgerRow,
    businessName: String,
    languageCode: String,
    cashBalanceNow: Double,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val isPositive = row.signedAmount >= 0.0
    val absAmt = kotlin.math.abs(row.signedAmount)
    val accentColor = if (isPositive) SuccessGreen else if (row is CashLedgerRow.ExpenseRow && !row.isTransferDeposit) ErrorRed else PrimaryBlue
    val onTheme = if (accentColor.luminance() > 0.55f) Color(0xFF1C1917) else Color.White

    val dateTimeLabel = remember(row.dateKey, row.sortTimeMs, languageCode) {
        val d = DateUtils.displayDatePretty(row.dateKey, languageCode)
        if (row.sortTimeMs > 0L) "$d • ${SimpleDateFormat("hh:mm a", Locale.US).format(Date(row.sortTimeMs))}" else d
    }

    val headerTitle: String
    val statusText: String
    val rowsList = mutableListOf<Pair<String, String>>()
    rowsList += (if (isBn) "তারিখ ও সময়" else "Date & Time") to dateTimeLabel

    when (row) {
        is CashLedgerRow.SaleRow -> {
            headerTitle = if (isBn) "বিক্রি ক্যাশ ইনভয়েস" else "Sale Cash Invoice"
            statusText = if (isBn) "মেইন ক্যাশে জমা হয়েছে" else "Added to Main Cash"
            rowsList += (if (isBn) "কারণ" else "Reason") to (if (isBn) "পণ্য বিক্রি বাবত" else "Product Sale")
            if (row.sale.customerName.isNotBlank()) {
                rowsList += (if (isBn) "কাস্টমার" else "Customer") to row.sale.customerName
            }
            if (row.sale.invoiceNumber.isNotBlank()) {
                rowsList += (if (isBn) "ইনভয়েস নং" else "Invoice No") to row.sale.invoiceNumber
            }
            val method = when (row.sale.paymentMethod.trim().lowercase()) {
                "cash" -> if (isBn) "হাতে হাতে পেমেন্ট" else "Cash Payment"
                "bkash" -> if (isBn) "বিকাশ" else "bKash"
                "nagad" -> if (isBn) "নগদ" else "Nagad"
                "rocket" -> if (isBn) "রকেট" else "Rocket"
                "bank" -> if (isBn) "ব্যাংক" else "Bank"
                else -> row.sale.paymentMethod.ifBlank { if (isBn) "হাতে হাতে পেমেন্ট" else "Cash" }
            }
            rowsList += (if (isBn) "পেমেন্ট মাধ্যম" else "Payment Method") to method
            rowsList += (if (isBn) "মোট বিল" else "Grand Total") to CurrencyFormatter.bdtLocalized(row.sale.grandTotal, languageCode)
            if (row.sale.dueAmount > 0.0) {
                rowsList += (if (isBn) "বাকি" else "Due") to CurrencyFormatter.bdtLocalized(row.sale.dueAmount, languageCode)
            }
        }
        is CashLedgerRow.DuePaymentRow -> {
            headerTitle = if (isBn) "বাকি আদায় রশিদ" else "Due Collection Receipt"
            statusText = if (isBn) "মেইন ক্যাশে জমা হয়েছে" else "Added to Main Cash"
            rowsList += (if (isBn) "কারণ" else "Reason") to (if (isBn) "বাকি আদায়" else "Due Collection")
            if (row.payment.partyName.isNotBlank()) {
                rowsList += (if (isBn) "কার কাছ থেকে" else "Received From") to row.payment.partyName
            }
            val method = when (row.payment.paymentMethod.trim().lowercase()) {
                "cash" -> if (isBn) "হাতে হাতে পেমেন্ট" else "Cash Payment"
                "bkash" -> if (isBn) "বিকাশ" else "bKash"
                "nagad" -> if (isBn) "নগদ" else "Nagad"
                "rocket" -> if (isBn) "রকেট" else "Rocket"
                "bank" -> if (isBn) "ব্যাংক" else "Bank"
                else -> row.payment.paymentMethod.ifBlank { if (isBn) "হাতে হাতে" else "Cash" }
            }
            rowsList += (if (isBn) "মাধ্যম" else "Method") to method
            if (row.payment.receiptNumber.isNotBlank()) {
                rowsList += (if (isBn) "রশিদ নং" else "Receipt No") to row.payment.receiptNumber
            }
            if (row.payment.referenceNote.isNotBlank()) {
                rowsList += (if (isBn) "বিবরণ" else "Note") to row.payment.referenceNote
            }
        }
        is CashLedgerRow.ExpenseRow -> {
            val isHand = com.example.core.util.FinanceMetricsHelper.isHandCashDeposit(
                row.expense.category,
                row.expense.description,
                row.expense.paymentMethod
            )
            if (row.isTransferDeposit) {
                headerTitle = if (isHand) {
                    if (isBn) "হাতে হাতে জমার রশিদ" else "Hand Cash Deposit"
                } else {
                    if (isBn) "ব্যাংক / ক্যাশ জমার রশিদ" else "Bank / Cash Deposit"
                }
                statusText = if (isBn) "মেইন ক্যাশ থেকে কেটে জমা হয়েছে" else "Deducted & Deposited"
                rowsList += (if (isBn) "মাধ্যম" else "Channel") to (if (isHand) (if (isBn) "হাতে হাতে" else "In Hand") else (if (isBn) "ব্যাংক / অন্যান্য" else "Bank / Other"))
            } else {
                headerTitle = if (isBn) "খরচ ক্যাশ ভাউচার" else "Expense Cash Voucher"
                statusText = if (isBn) "খরচের জন্য মেইন ক্যাশ থেকে বাদ" else "Deducted for Expense"
                val method = when (row.expense.paymentMethod.trim().lowercase()) {
                    "cash" -> if (isBn) "হাতে হাতে" else "Cash"
                    "bkash" -> if (isBn) "বিকাশ" else "bKash"
                    "nagad" -> if (isBn) "নগদ" else "Nagad"
                    "rocket" -> if (isBn) "রকেট" else "Rocket"
                    "bank" -> if (isBn) "ব্যাংক" else "Bank"
                    else -> row.expense.paymentMethod.ifBlank { if (isBn) "হাতে হাতে" else "Cash" }
                }
                rowsList += (if (isBn) "মাধ্যম" else "Method") to method
            }
            if (row.expense.category.isNotBlank()) {
                rowsList += (if (isBn) "কারণ / ক্যাটাগরি" else "Category / Reason") to row.expense.category
            }
            if (row.expense.description.isNotBlank()) {
                rowsList += (if (isBn) "বিবরণ" else "Description") to row.expense.description
            }
        }
        is CashLedgerRow.ManualRow -> {
            headerTitle = ""
            statusText = ""
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 440.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(accentColor)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Column(modifier = Modifier.padding(end = 36.dp)) {
                        Text(
                            text = businessName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = onTheme.copy(alpha = 0.85f)
                        )
                        Text(
                            text = headerTitle,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = onTheme
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = if (isBn) "বন্ধ" else "Close",
                            tint = onTheme
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = (if (isPositive) SuccessGreen else ErrorRed).copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, (if (isPositive) SuccessGreen else ErrorRed).copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = statusText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isPositive) SuccessGreen else ErrorRed
                            )
                            Text(
                                text = "${if (isPositive) "+" else "−"}${CurrencyFormatter.bdtLocalized(absAmt, languageCode)}",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isPositive) SuccessGreen else ErrorRed
                            )
                            Text(
                                text = if (isBn) "বর্তমান ক্যাশ: ${CurrencyFormatter.bdtLocalized(cashBalanceNow, languageCode)}"
                                else "Current Cash: ${CurrencyFormatter.bdtLocalized(cashBalanceNow, languageCode)}",
                                fontSize = 11.sp,
                                color = SecondaryTextSlate,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            rowsList.forEach { (label, value) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.5.sp,
                                        color = SecondaryTextSlate,
                                        modifier = Modifier.padding(end = 10.dp)
                                    )
                                    Text(
                                        text = value,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f, fill = false),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = onTheme),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(if (isBn) "ঠিক আছে" else "Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
