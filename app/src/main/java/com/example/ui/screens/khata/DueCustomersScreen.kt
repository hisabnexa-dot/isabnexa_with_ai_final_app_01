package com.example.ui.screens.khata

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import com.example.core.model.CustomerDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.L10n
import com.example.ui.components.EmptyStateView
import com.example.ui.components.HisabNexaCard
import com.example.ui.components.PaymentMethodSelectChip
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel

@Composable
fun DueCustomersScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn",
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)

    var query by remember { mutableStateOf("") }
    var dueFilter by remember { mutableStateOf("all") } // "all", "due", "paid"
    var payTarget by remember { mutableStateOf<DueListEntry?>(null) }
    var detailTarget by remember { mutableStateOf<DueListEntry?>(null) }

    val standaloneCustomerPayments = remember(state.payments) {
        state.payments.distinctBy { it.id }.filter { p ->
            p.partyType.equals("customer", ignoreCase = true) &&
                p.direction.equals("in", ignoreCase = true) &&
                p.amount > 0.0 &&
                !p.receiptNumber.startsWith("RCP-", ignoreCase = true) &&
                !p.referenceNote.trim().equals("Sale payment", ignoreCase = true)
        }
    }
    val totalCollectedAmount = remember(standaloneCustomerPayments) {
        CurrencyFormatter.round2(standaloneCustomerPayments.sumOf { it.amount })
    }

    val allDueEntries = remember(state.customers, state.sales, standaloneCustomerPayments, isBn) {
        buildUnifiedDueEntries(
            customers = state.customers,
            sales = state.sales,
            standalonePayments = standaloneCustomerPayments,
            isBn = isBn
        )
    }
    val dueOnlyEntries = remember(allDueEntries) {
        allDueEntries
            .filter { it.effectiveDue > 0.009 }
            .sortedByDescending { it.effectiveDue }
    }
    val paidOnlyEntries = remember(allDueEntries) {
        allDueEntries
            .filter { it.effectiveDue <= 0.009 }
            .sortedWith(
                compareByDescending<DueListEntry> { it.lastPaymentMs }
                    .thenBy { it.displayCustomer.name.lowercase() }
            )
    }
    val totalDueAmount = remember(dueOnlyEntries) {
        CurrencyFormatter.round2(dueOnlyEntries.sumOf { it.effectiveDue })
    }

    val displayedEntries = remember(dueOnlyEntries, paidOnlyEntries, dueFilter, query) {
        val base = when (dueFilter) {
            "due" -> dueOnlyEntries
            "paid" -> paidOnlyEntries
            else -> dueOnlyEntries + paidOnlyEntries
        }
        if (query.isBlank()) base
        else base.filter {
            it.displayCustomer.name.contains(query, ignoreCase = true) ||
                it.displayCustomer.phone.contains(query, ignoreCase = true) ||
                it.displayCustomer.address.contains(query, ignoreCase = true) ||
                it.invoiceHint.contains(query, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header Bar with Back Button
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            border = BorderStroke(0.8.dp, BorderLight)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("due_list_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = t.back,
                            tint = PrimaryBlue
                        )
                    }
                    Column {
                        Text(
                            text = if (isBn) "বাকি তালিকা" else "Due List",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isBn) {
                                "${DateUtils.localizeDigits(dueOnlyEntries.size.toString(), languageCode)} জন কাস্টমারের বকেয়া"
                            } else {
                                "${dueOnlyEntries.size} customers with due"
                            },
                            fontSize = 11.5.sp,
                            color = SecondaryTextSlate,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ErrorRed.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = CurrencyFormatter.bdtLocalized(totalDueAmount, languageCode),
                        color = ErrorRed,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Total Due Summary Card
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PrimaryBlue,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (isBn) "সর্বমোট বাকি টাকা" else "Total Outstanding Due",
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = CurrencyFormatter.bdtLocalized(totalDueAmount, languageCode),
                                color = Color.White,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.18f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = DateUtils.localizeDigits(dueOnlyEntries.size.toString(), languageCode),
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = if (isBn) "বাকি" else "Due",
                                        color = Color.White.copy(alpha = 0.9f),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SuccessGreen.copy(alpha = 0.28f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = DateUtils.localizeDigits(paidOnlyEntries.size.toString(), languageCode),
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = if (isBn) "পরিশোধিত" else "Paid",
                                        color = Color.White.copy(alpha = 0.95f),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                    if (totalCollectedAmount > 0.0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isBn) "মোট আদায় (পরিশোধিত)" else "Total Due Collected",
                                        color = Color.White.copy(alpha = 0.92f),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = CurrencyFormatter.bdtLocalized(totalCollectedAmount, languageCode),
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            // Compact 3-Tab Filter Pills: All / Due / Paid
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val allSelected = dueFilter == "all"
                val dueSelected = dueFilter == "due"
                val paidSelected = dueFilter == "paid"

                Surface(
                    onClick = { dueFilter = "all" },
                    shape = RoundedCornerShape(10.dp),
                    color = if (allSelected) PrimaryBlue.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (allSelected) PrimaryBlue else BorderLight),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(34.dp)
                        .testTag("due_filter_all_btn")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isBn) {
                                "সব (${DateUtils.localizeDigits(allDueEntries.size.toString(), languageCode)})"
                            } else "All (${allDueEntries.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (allSelected) PrimaryBlue else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Surface(
                    onClick = { dueFilter = "due" },
                    shape = RoundedCornerShape(10.dp),
                    color = if (dueSelected) ErrorRed.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (dueSelected) ErrorRed else BorderLight),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(34.dp)
                        .testTag("due_filter_only_due_btn")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isBn) {
                                "বাকি আছে (${DateUtils.localizeDigits(dueOnlyEntries.size.toString(), languageCode)})"
                            } else "Due (${dueOnlyEntries.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (dueSelected) ErrorRed else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Surface(
                    onClick = { dueFilter = "paid" },
                    shape = RoundedCornerShape(10.dp),
                    color = if (paidSelected) SuccessGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (paidSelected) SuccessGreen else BorderLight),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(34.dp)
                        .testTag("due_filter_paid_btn")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isBn) {
                                "পরিশোধিত (${DateUtils.localizeDigits(paidOnlyEntries.size.toString(), languageCode)})"
                            } else "Paid (${paidOnlyEntries.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (paidSelected) SuccessGreen else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Compact Search Bar
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, BorderLight),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                text = if (isBn) "নাম বা ফোন নম্বর দিয়ে খুঁজুন..." else "Search by name or phone...",
                                fontSize = 13.sp,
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
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(PrimaryBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("due_search_input")
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = t.close, tint = SecondaryTextSlate, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Customer Due List
            if (displayedEntries.isEmpty()) {
                EmptyStateView(
                    title = when (dueFilter) {
                        "due" -> if (isBn) "কোনো বাকি নেই!" else "No Pending Dues!"
                        "paid" -> if (isBn) "কোনো পরিশোধিত হিসাব নেই" else "No Paid Accounts Yet"
                        else -> t.noCustomersFound
                    },
                    subtitle = when (dueFilter) {
                        "due" -> if (isBn) "সব কাস্টমারের বকেয়া পরিশোধ হয়ে গেছে।" else "All customer dues have been settled."
                        "paid" -> if (isBn) "বাকি পরিশোধ করলে তা এখানে 'পরিশোধিত' হিসেবে দেখাবে।" else "Settled dues will appear here as Paid."
                        else -> t.noCustomersSub
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(displayedEntries, key = { it.key }) { entry ->
                        val cust = entry.displayCustomer
                        val hasDue = entry.effectiveDue > 0.009
                        val dialable = remember(cust.phone) {
                            cust.phone.filter { it.isDigit() || it == '+' }.takeIf { it.length >= 3 }
                        }
                        HisabNexaCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("due_customer_card_${entry.key}"),
                            containerColor = if (hasDue) Color(0xFFFFF8F8) else MaterialTheme.colorScheme.surface,
                            borderColor = if (hasDue) ErrorRed.copy(alpha = 0.28f) else SuccessGreen.copy(alpha = 0.30f),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            onClick = { detailTarget = entry }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (hasDue) ErrorRed.copy(alpha = 0.12f)
                                                else SuccessGreen.copy(alpha = 0.14f)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = cust.name.trim().firstOrNull()?.uppercase() ?: "?",
                                            color = if (hasDue) ErrorRed else SuccessGreen,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = cust.name,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Phone,
                                                contentDescription = null,
                                                tint = PrimaryBlue,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = cust.phone.ifBlank { if (isBn) "নম্বর নেই" else "No phone" },
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PrimaryBlue,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (entry.invoiceHint.isNotBlank()) {
                                            Text(
                                                text = entry.invoiceHint,
                                                fontSize = 10.5.sp,
                                                color = SecondaryTextSlate,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = (if (hasDue) ErrorRed else SuccessGreen).copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = if (hasDue) {
                                            "${if (isBn) "বাকি" else "Due"}: ${CurrencyFormatter.bdtLocalized(entry.effectiveDue, languageCode)}"
                                        } else {
                                            if (isBn) "পরিশোধিত" else "Paid"
                                        },
                                        color = if (hasDue) ErrorRed else SuccessGreen,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(7.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (hasDue) {
                                        Button(
                                            onClick = { payTarget = entry },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = PrimaryBlue,
                                                contentColor = Color.White
                                            ),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .height(36.dp)
                                                .testTag("due_pay_btn_${entry.key}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Payments,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isBn) "পরিশোধ করুন" else "Pay Due",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    } else {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier.padding(vertical = 4.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    tint = SuccessGreen,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = if (isBn) "সম্পূর্ণ পরিশোধিত" else "Fully Settled",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = SuccessGreen
                                                )
                                            }
                                            if (entry.lastPaymentAmount != null && entry.lastPaymentAmount > 0.0) {
                                                val dateSuffix = entry.lastPaymentDate
                                                    ?.takeIf { it.isNotBlank() }
                                                    ?.let { " • ${DateUtils.displayDatePretty(it, languageCode)}" }
                                                    .orEmpty()
                                                Text(
                                                    text = if (isBn) {
                                                        "শেষ পরিশোধ: ${CurrencyFormatter.bdtLocalized(entry.lastPaymentAmount, languageCode)}$dateSuffix"
                                                    } else {
                                                        "Last paid: ${CurrencyFormatter.bdtLocalized(entry.lastPaymentAmount, languageCode)}$dateSuffix"
                                                    },
                                                    fontSize = 11.sp,
                                                    color = SecondaryTextSlate,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                                if (dialable != null) {
                                    IconButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialable")))
                                            }
                                        },
                                        modifier = Modifier.testTag("due_call_btn_${cust.id}")
                                    ) {
                                        Icon(Icons.Rounded.Call, contentDescription = "Call", tint = SuccessGreen, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Detail popup when tapping anywhere on a due customer card
    detailTarget?.let { entry ->
        val freshEntry = allDueEntries.find { it.key == entry.key } ?: entry
        val cust = freshEntry.displayCustomer
        val hasDue = freshEntry.effectiveDue > 0.009
        val detailStats = remember(freshEntry, state.sales, state.invoices) {
            if (freshEntry.linkedCustomerId != null) {
                val h = vm.resolveLocalCustomerHistory(cust)
                h.totalSold to h.invoices.size
            } else {
                val idSet = freshEntry.unlinkedSaleIds.toSet()
                val matchedSales = state.sales.filter { it.id in idSet }
                val matchedInvCount = state.invoices.count { it.saleId in idSet }
                matchedSales.sumOf { it.grandTotal } to matchedInvCount
            }
        }
        val detailTotalSold = detailStats.first
        val detailInvoiceCount = detailStats.second
        val dialable = remember(cust.phone) {
            cust.phone.filter { it.isDigit() || it == '+' }.takeIf { it.length >= 3 }
        }
        AlertDialog(
            onDismissRequest = { detailTarget = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(cust.name, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    Text(
                        text = cust.phone.ifBlank { if (isBn) "ফোন নম্বর নেই" else "No phone" },
                        color = PrimaryBlue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (freshEntry.invoiceHint.isNotBlank()) {
                        Text(
                            text = freshEntry.invoiceHint,
                            fontSize = 11.5.sp,
                            color = SecondaryTextSlate
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = (if (hasDue) ErrorRed else SuccessGreen).copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, (if (hasDue) ErrorRed else SuccessGreen).copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (hasDue) {
                                    if (isBn) "বর্তমান বকেয়া" else "Current Due"
                                } else {
                                    if (isBn) "অবস্থা" else "Status"
                                },
                                fontSize = 11.5.sp,
                                color = SecondaryTextSlate,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (hasDue) CurrencyFormatter.bdtLocalized(freshEntry.effectiveDue, languageCode)
                                else (if (isBn) "সম্পূর্ণ পরিশোধিত (৳০)" else "Fully Paid (৳0)"),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (hasDue) ErrorRed else SuccessGreen
                            )
                        }
                    }
                    if (freshEntry.lastPaymentAmount != null && freshEntry.lastPaymentAmount > 0.0) {
                        val dateSuffix = freshEntry.lastPaymentDate
                            ?.takeIf { it.isNotBlank() }
                            ?.let { " • ${DateUtils.displayDatePretty(it, languageCode)}" }
                            .orEmpty()
                        Text(
                            text = if (isBn) {
                                "শেষ পরিশোধ: ${CurrencyFormatter.bdtLocalized(freshEntry.lastPaymentAmount, languageCode)}$dateSuffix"
                            } else {
                                "Last Payment: ${CurrencyFormatter.bdtLocalized(freshEntry.lastPaymentAmount, languageCode)}$dateSuffix"
                            },
                            fontSize = 12.5.sp,
                            color = SuccessGreen,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (detailTotalSold > 0.0 || detailInvoiceCount > 0) {
                        Text(
                            text = if (isBn) {
                                "মোট বিক্রয়: ${CurrencyFormatter.bdtLocalized(detailTotalSold, languageCode)} • ${detailInvoiceCount}টি ইনভয়েস"
                            } else {
                                "Total Sales: ${CurrencyFormatter.bdtLocalized(detailTotalSold, languageCode)} • $detailInvoiceCount invoices"
                            },
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (dialable != null) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialable")))
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "কল করুন (${cust.phone})" else "Call (${cust.phone})", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                if (hasDue) {
                    Button(
                        onClick = {
                            detailTarget = null
                            payTarget = freshEntry
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                        modifier = Modifier.testTag("due_detail_pay_btn")
                    ) {
                        Icon(Icons.Rounded.Payments, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBn) "পরিশোধ করুন" else "Pay Due", fontWeight = FontWeight.ExtraBold)
                    }
                } else {
                    Button(onClick = { detailTarget = null }) {
                        Text(t.close)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { detailTarget = null }) {
                    Text(t.cancel)
                }
            }
        )
    }

    // Shared Due Payment Dialog
    payTarget?.let { entry ->
        val freshEntry = allDueEntries.find { it.key == entry.key } ?: entry
        DuePaymentDialog(
            customer = freshEntry.displayCustomer.copy(currentDue = freshEntry.effectiveDue),
            languageCode = languageCode,
            onConfirm = { amt, method, note ->
                if (freshEntry.linkedCustomerId != null) {
                    vm.recordPayment("customer", freshEntry.linkedCustomerId, amt, method, note)
                } else {
                    vm.settleUnlinkedSaleDue(
                        saleIds = freshEntry.unlinkedSaleIds,
                        customerName = freshEntry.displayCustomer.name,
                        customerPhone = freshEntry.displayCustomer.phone,
                        amount = amt,
                        method = method,
                        note = note
                    )
                }
                payTarget = null
            },
            onDismiss = { payTarget = null }
        )
    }
}

private data class DueListEntry(
    val key: String,
    val linkedCustomerId: String?,
    val unlinkedSaleIds: List<String>,
    val displayCustomer: CustomerDto,
    val effectiveDue: Double,
    val invoiceHint: String,
    val lastPaymentAmount: Double? = null,
    val lastPaymentDate: String? = null,
    val lastPaymentMs: Long = 0L
)

private fun buildUnifiedDueEntries(
    customers: List<CustomerDto>,
    sales: List<com.example.core.model.SaleDto>,
    standalonePayments: List<com.example.core.model.PaymentDto>,
    isBn: Boolean
): List<DueListEntry> {
    val uniqueCustomers = customers.distinctBy { it.id }
    val allUniqueSales = sales.distinctBy { it.id }
    val dueSales = allUniqueSales.filter { it.dueAmount > 0.009 }
    val matchedSaleIds = mutableSetOf<String>()
    val matchedPaymentIds = mutableSetOf<String>()
    val result = mutableListOf<DueListEntry>()

    uniqueCustomers.forEach { cust ->
        val custPhoneNorm = cust.phone.filter { it.isDigit() }
        val custDueSales = dueSales.filter { sale ->
            val matchId = !sale.customerId.isNullOrBlank() && sale.customerId == cust.id
            val matchPhone = custPhoneNorm.length >= 6 && sale.customerPhone.filter { it.isDigit() } == custPhoneNorm
            val matchName = cust.name.isNotBlank() && sale.customerName.trim().equals(cust.name.trim(), ignoreCase = true)
            matchId || matchPhone || matchName
        }
        custDueSales.forEach { matchedSaleIds += it.id }

        val custPayments = standalonePayments.filter { p ->
            val matchId = !p.customerId.isNullOrBlank() && p.customerId == cust.id
            val matchName = p.customerId.isNullOrBlank() &&
                cust.name.isNotBlank() &&
                p.partyName.trim().equals(cust.name.trim(), ignoreCase = true)
            matchId || matchName
        }
        custPayments.forEach { matchedPaymentIds += it.id }

        val lastPay = custPayments.maxByOrNull { DateUtils.parseIsoDate(it.createdAt)?.time ?: 0L }
        val lastPayMs = lastPay?.let { DateUtils.parseIsoDate(it.createdAt)?.time } ?: 0L
        val lastPayDate = lastPay?.createdAt?.let { DateUtils.localDateKey(it) }?.takeIf { it.isNotBlank() }

        val latestDueSaleMs = custDueSales.maxOfOrNull { DateUtils.parseIsoDate(it.createdAt)?.time ?: 0L } ?: 0L
        val salesDueSum = custDueSales.sumOf { it.dueAmount }
        val custPaySum = custPayments.sumOf { it.amount }

        // Zero-double-subtraction rule: if customer ledger is already 0 and a standalone payment
        // covers or post-dates the due sales, trust currentDue (0.0) even on older backends.
        val isLegacySettled = cust.currentDue <= 0.009 &&
            custPayments.isNotEmpty() &&
            (lastPayMs >= latestDueSaleMs || custPaySum + 0.01 >= salesDueSum)

        val effectiveDue = if (isLegacySettled) {
            0.0
        } else {
            CurrencyFormatter.round2(maxOf(cust.currentDue.coerceAtLeast(0.0), salesDueSum))
        }

        val hintSourceSales = if (custDueSales.isNotEmpty()) {
            custDueSales
        } else {
            allUniqueSales.filter { sale ->
                (!sale.customerId.isNullOrBlank() && sale.customerId == cust.id) ||
                    (custPhoneNorm.length >= 6 && sale.customerPhone.filter { it.isDigit() } == custPhoneNorm) ||
                    (cust.name.isNotBlank() && sale.customerName.trim().equals(cust.name.trim(), ignoreCase = true))
            }.sortedByDescending { it.createdAt.orEmpty() }
        }
        val hint = hintSourceSales
            .mapNotNull { it.invoiceNumber.takeIf { n -> n.isNotBlank() } }
            .distinct()
            .take(2)
            .joinToString(", ")

        result += DueListEntry(
            key = "cust_${cust.id}",
            linkedCustomerId = cust.id,
            unlinkedSaleIds = emptyList(),
            displayCustomer = cust,
            effectiveDue = effectiveDue,
            invoiceHint = hint,
            lastPaymentAmount = lastPay?.amount,
            lastPaymentDate = lastPayDate,
            lastPaymentMs = lastPayMs
        )
    }

    // Group remaining unmatched due sales (walk-in or sales without CustomerDto record)
    val unmatched = dueSales.filterNot { it.id in matchedSaleIds }
    val groupedUnmatched = unmatched.groupBy { sale ->
        val phoneNorm = sale.customerPhone.filter { it.isDigit() }
        val nameNorm = sale.customerName.trim().lowercase()
        when {
            phoneNorm.length >= 6 -> "p_$phoneNorm"
            nameNorm.isNotBlank() && nameNorm != "walk-in" && nameNorm != "walk in" -> "n_$nameNorm"
            else -> "s_${sale.id}"
        }
    }

    val seenUnmatchedNames = mutableSetOf<String>()
    groupedUnmatched.forEach { (groupKey, groupSales) ->
        val first = groupSales.first()
        val displayName = first.customerName.trim().ifBlank {
            if (isBn) "সাধারণ কাস্টমার" else "Walk-in Customer"
        }
        seenUnmatchedNames += displayName.trim().lowercase()
        val totalDue = CurrencyFormatter.round2(groupSales.sumOf { it.dueAmount })
        val invHint = groupSales.mapNotNull { it.invoiceNumber.takeIf { n -> n.isNotBlank() } }.take(3).joinToString(", ")
        result += DueListEntry(
            key = "sale_$groupKey",
            linkedCustomerId = null,
            unlinkedSaleIds = groupSales.map { it.id },
            displayCustomer = CustomerDto(
                id = "unlinked_$groupKey",
                businessId = first.businessId,
                name = displayName,
                phone = first.customerPhone.trim(),
                currentDue = totalDue
            ),
            effectiveDue = totalDue,
            invoiceHint = if (invHint.isNotBlank()) invHint else if (isBn) "বিক্রয়ের বাকি" else "Sale due"
        )
    }

    // Keep settled walk-in / unlinked due payments visible as "পরিশোধিত" in the main Due List
    val unmatchedPayments = standalonePayments.filterNot { it.id in matchedPaymentIds }
    val groupedPaidWalkIns = unmatchedPayments.groupBy { p ->
        val cleanName = p.partyName.trim().lowercase()
        if (cleanName.isNotBlank()) "wp_$cleanName" else "wp_${p.id}"
    }
    groupedPaidWalkIns.forEach { (pKey, pList) ->
        val lastPay = pList.maxByOrNull { DateUtils.parseIsoDate(it.createdAt)?.time ?: 0L } ?: return@forEach
        val displayName = lastPay.partyName.trim().ifBlank {
            if (isBn) "সাধারণ কাস্টমার" else "Walk-in Customer"
        }
        if (displayName.trim().lowercase() in seenUnmatchedNames) return@forEach
        val lastPayMs = DateUtils.parseIsoDate(lastPay.createdAt)?.time ?: 0L
        val lastPayDate = lastPay.createdAt?.let { DateUtils.localDateKey(it) }?.takeIf { it.isNotBlank() }
        val matchingSettledSales = allUniqueSales.filter { sale ->
            sale.customerName.trim().equals(displayName, ignoreCase = true)
        }
        val phoneHint = matchingSettledSales.firstOrNull { it.customerPhone.isNotBlank() }?.customerPhone.orEmpty()
        val invHint = matchingSettledSales
            .mapNotNull { it.invoiceNumber.takeIf { n -> n.isNotBlank() } }
            .distinct()
            .take(2)
            .joinToString(", ")
        result += DueListEntry(
            key = "paid_$pKey",
            linkedCustomerId = null,
            unlinkedSaleIds = emptyList(),
            displayCustomer = CustomerDto(
                id = "settled_$pKey",
                businessId = lastPay.businessId,
                name = displayName,
                phone = phoneHint,
                currentDue = 0.0
            ),
            effectiveDue = 0.0,
            invoiceHint = invHint,
            lastPaymentAmount = lastPay.amount,
            lastPaymentDate = lastPayDate,
            lastPaymentMs = lastPayMs
        )
    }

    return result
}

/**
 * Shared Due Payment ("পরিশোধ") Dialog used on both DueCustomersScreen and CustomersScreen.
 * Shows live settlement preview: full payment clears the due completely, partial payment shows remaining due.
 */
@Composable
fun DuePaymentDialog(
    customer: CustomerDto,
    languageCode: String = "bn",
    onConfirm: (amount: Double, method: String, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)
    val currentDue = customer.currentDue.coerceAtLeast(0.0)
    val formattedDefault = remember(currentDue) {
        if (currentDue % 1.0 == 0.0) currentDue.toLong().toString() else currentDue.toString()
    }
    var amountText by remember(customer.id, currentDue) { mutableStateOf(formattedDefault) }
    var method by remember { mutableStateOf("cash") }
    var note by remember { mutableStateOf("") }
    var amountError by remember { mutableStateOf(false) }

    val enteredAmt = CurrencyFormatter.parseAmount(amountText) ?: 0.0
    val remainingAfterPay = CurrencyFormatter.round2((currentDue - enteredAmt).coerceAtLeast(0.0))
    val isFullSettlement = enteredAmt > 0.0 && enteredAmt + 0.01 >= currentDue

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isBn) "বাকি পরিশোধ" else "Pay Customer Due",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp
                )
                Text(
                    text = "${customer.name}${if (customer.phone.isNotBlank()) " • ${customer.phone}" else ""}",
                    fontSize = 12.5.sp,
                    color = SecondaryTextSlate,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ErrorRed.copy(alpha = 0.09f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "বর্তমান বাকি" else "Current Due",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ErrorRed
                        )
                        Text(
                            text = CurrencyFormatter.bdtLocalized(currentDue, languageCode),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = ErrorRed
                        )
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        if (amountError) amountError = false
                    },
                    label = { Text(if (isBn) "পরিশোধের টাকা" else "Payment Amount") },
                    isError = amountError,
                    supportingText = if (amountError) {
                        { Text(if (isBn) "সঠিক টাকার পরিমাণ লিখুন" else "Enter a valid amount") }
                    } else null,
                    leadingIcon = { Icon(Icons.Rounded.Payments, contentDescription = null, tint = PrimaryBlue) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("due_payment_amount_input")
                )

                // Quick full / half chips
                if (currentDue > 0.0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = {
                                amountText = formattedDefault
                                amountError = false
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = PrimaryBlue.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.35f)),
                            modifier = Modifier.minimumInteractiveComponentSize().height(32.dp)
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (isBn) "সম্পূর্ণ" else "Full",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryBlue
                                )
                            }
                        }
                        val half = CurrencyFormatter.round2(currentDue / 2.0)
                        val halfStr = if (half % 1.0 == 0.0) half.toLong().toString() else half.toString()
                        Surface(
                            onClick = {
                                amountText = halfStr
                                amountError = false
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, BorderLight),
                            modifier = Modifier.minimumInteractiveComponentSize().height(32.dp)
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (isBn) "অর্ধেক" else "Half",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Live settlement status preview
                if (enteredAmt > 0.0) {
                    val statusColor = if (isFullSettlement) SuccessGreen else Color(0xFFB45309)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = statusColor.copy(alpha = 0.11f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isFullSettlement) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isFullSettlement) {
                                    if (isBn) "সম্পূর্ণ পরিশোধ হয়ে যাবে (অবশিষ্ট বাকি: ৳০)"
                                    else "Will be fully paid (Remaining due: ৳0)"
                                } else {
                                    if (isBn) "পরিশোধের পর অবশিষ্ট বাকি থাকবে: ${CurrencyFormatter.bdtLocalized(remainingAfterPay, languageCode)}"
                                    else "Remaining due after payment: ${CurrencyFormatter.bdtLocalized(remainingAfterPay, languageCode)}"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                        }
                    }
                }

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
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(if (isBn) "নোট / বিবরণ (ঐচ্ছিক)" else "Note (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = CurrencyFormatter.parseAmount(amountText) ?: 0.0
                    if (amt <= 0.0) {
                        amountError = true
                        return@Button
                    }
                    onConfirm(amt, method, note)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isFullSettlement) SuccessGreen else PrimaryBlue,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("due_payment_confirm_btn")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBn) "পরিশোধ নিশ্চিত" else "Confirm Pay",
                    fontWeight = FontWeight.ExtraBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(t.cancel)
            }
        }
    )
}
