package com.example.ui.screens.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.ExpenseDto
import com.example.core.model.PurchaseDto
import com.example.core.model.StockEntryVoucherDto
import com.example.core.model.SupplierDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.ProductSpecUtils
import com.example.ui.components.PaymentMethodSelectChip
import com.example.ui.theme.*

data class PayableDueEntry(
    val id: String,
    val kind: String, // "purchase", "voucher", "supplier"
    val referenceLabel: String,
    val partyName: String,
    val partyPhone: String = "",
    val supplierId: String? = null,
    val dateIso: String? = null,
    val totalAmount: Double = 0.0,
    val remainingDue: Double = 0.0,
    val isCurrentMonth: Boolean = false
)

data class PayableDueSummary(
    val currentMonthDue: Double = 0.0,
    val previousMonthsDue: Double = 0.0,
    val currentYearDue: Double = 0.0,
    val items: List<PayableDueEntry> = emptyList()
)

object PayableDueCalculator {
    private val VOUCHER_DUE_REGEX = Regex(
        "(?:due|বাকি)\\s*[:=]\\s*[^0-9০-৯]{0,4}([0-9০-৯][0-9০-৯,]*(?:\\.[0-9০-৯]+)?)",
        RegexOption.IGNORE_CASE
    )
    private val PAYABLE_TAG_REGEX = Regex("\\[PAYABLE:([^:\\]]+):([0-9]+(?:\\.[0-9]+)?)\\]")

    private fun parseSettledByTarget(expenses: List<ExpenseDto>): Map<String, Double> {
        val settled = mutableMapOf<String, Double>()
        expenses.forEach { exp ->
            val desc = exp.description
            if (desc.contains("[PAYABLE:")) {
                PAYABLE_TAG_REGEX.findAll(desc).forEach { m ->
                    val targetId = m.groupValues[1].trim()
                    val amt = m.groupValues[2].toDoubleOrNull() ?: 0.0
                    if (targetId.isNotBlank() && amt > 0.0) {
                        settled[targetId] = (settled[targetId] ?: 0.0) + amt
                    }
                }
            }
        }
        return settled
    }

    private fun parseDueFromNote(note: String): Double {
        if (note.isBlank()) return 0.0
        val match = VOUCHER_DUE_REGEX.find(note) ?: return 0.0
        val raw = ProductSpecUtils.normalizeBengaliDigits(match.groupValues[1]).replace(",", "")
        return raw.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    }

    fun compute(
        purchases: List<PurchaseDto>,
        suppliers: List<SupplierDto>,
        stockVouchers: List<StockEntryVoucherDto>,
        expenses: List<ExpenseDto>,
        todayKey: String = DateUtils.todayKey()
    ): PayableDueSummary {
        val settledMap = parseSettledByTarget(expenses)
        val entries = mutableListOf<PayableDueEntry>()
        val accountedBySupplierId = mutableMapOf<String, Double>()
        val accountedPurchaseNumbers = mutableSetOf<String>()

        // 1. Purchase dues
        purchases.distinctBy { it.id }.forEach { pur ->
            val rawDue = pur.dueAmount.coerceAtLeast(0.0)
            if (rawDue <= 0.009) return@forEach
            val alreadySettled = settledMap[pur.id] ?: 0.0
            val remaining = CurrencyFormatter.round2((rawDue - alreadySettled).coerceAtLeast(0.0))
            if (remaining <= 0.009) return@forEach
            if (!pur.supplierId.isNullOrBlank()) {
                accountedBySupplierId[pur.supplierId] = (accountedBySupplierId[pur.supplierId] ?: 0.0) + remaining
            }
            if (pur.purchaseNumber.isNotBlank()) accountedPurchaseNumbers.add(pur.purchaseNumber.lowercase())
            val dateIso = pur.createdAt
            entries += PayableDueEntry(
                id = pur.id,
                kind = "purchase",
                referenceLabel = pur.purchaseNumber.ifBlank { "PUR" },
                partyName = pur.supplierName.ifBlank { "Supplier" },
                partyPhone = pur.supplierPhone,
                supplierId = pur.supplierId,
                dateIso = dateIso,
                totalAmount = pur.grandTotal,
                remainingDue = remaining,
                isCurrentMonth = DateUtils.isSameLocalMonth(dateIso, todayKey)
            )
        }

        // 2. Stock-entry voucher dues (from Add Product / Stock In with partial cash paid)
        stockVouchers.distinctBy { it.id }.forEach { v ->
            val parsedDue = parseDueFromNote(v.note)
            if (parsedDue <= 0.009) return@forEach
            if (v.voucherNumber.isNotBlank() && v.voucherNumber.lowercase() in accountedPurchaseNumbers) return@forEach
            val alreadySettled = settledMap[v.id] ?: 0.0
            val remaining = CurrencyFormatter.round2((parsedDue - alreadySettled).coerceAtLeast(0.0))
            if (remaining <= 0.009) return@forEach
            val parts = v.supplierOrSource.split("•").map { it.trim() }
            val sName = parts.getOrNull(0).orEmpty().ifBlank { ProductSpecUtils.stripSpecSuffix(v.productName) }
            val sPhone = parts.getOrNull(1).orEmpty()
            entries += PayableDueEntry(
                id = v.id,
                kind = "voucher",
                referenceLabel = "${v.voucherNumber} • ${ProductSpecUtils.stripSpecSuffix(v.productName)}",
                partyName = sName,
                partyPhone = sPhone,
                supplierId = null,
                dateIso = v.createdAt,
                totalAmount = v.totalCostValue.takeIf { it > 0.0 } ?: parsedDue,
                remainingDue = remaining,
                isCurrentMonth = DateUtils.isSameLocalMonth(v.createdAt, todayKey)
            )
        }

        // 3. Supplier-level remaining due (not already covered by purchase rows)
        suppliers.distinctBy { it.id }.forEach { sup ->
            val rawSupDue = sup.currentDue.coerceAtLeast(0.0)
            if (rawSupDue <= 0.009) return@forEach
            val covered = accountedBySupplierId[sup.id] ?: 0.0
            val extraDue = CurrencyFormatter.round2((rawSupDue - covered).coerceAtLeast(0.0))
            if (extraDue <= 0.009) return@forEach
            entries += PayableDueEntry(
                id = sup.id,
                kind = "supplier",
                referenceLabel = sup.companyName.ifBlank { sup.name },
                partyName = sup.name,
                partyPhone = sup.phone,
                supplierId = sup.id,
                dateIso = sup.createdAt,
                totalAmount = rawSupDue,
                remainingDue = extraDue,
                isCurrentMonth = DateUtils.isSameLocalMonth(sup.createdAt, todayKey)
            )
        }

        val sorted = entries.sortedByDescending { it.dateIso.orEmpty() }
        var curMonth = 0.0
        var prevMonths = 0.0
        sorted.forEach { e ->
            if (e.isCurrentMonth) {
                curMonth += e.remainingDue
            } else {
                prevMonths += e.remainingDue
            }
        }
        return PayableDueSummary(
            currentMonthDue = CurrencyFormatter.round2(curMonth),
            previousMonthsDue = CurrencyFormatter.round2(prevMonths),
            currentYearDue = CurrencyFormatter.round2(curMonth + prevMonths),
            items = sorted
        )
    }
}

@Composable
fun PayableDueDialog(
    summary: PayableDueSummary,
    currentCash: Double,
    languageCode: String,
    onPayEntry: (entry: PayableDueEntry, amount: Double, method: String, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    var payingEntry by remember { mutableStateOf<PayableDueEntry?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .testTag("payable_due_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(
                    color = PrimaryBlue,
                    contentColor = Color.White,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.testTag("close_payable_due_dialog")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowBack,
                                        contentDescription = if (isBn) "ফিরে যান" else "Back",
                                        tint = Color.White
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (isBn) "আমাদের কাছে পাবে" else "We Owe (Payable Due)",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = if (isBn) "স্টক/ক্রয় বাবত বাকি পরিশোধ করলে ক্যাশ ও দৈনিক খরচে যুক্ত হবে"
                                        else "Payments deduct from cash & add to daily expense",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.88f)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(
                                        text = if (isBn) "এই মাসের বাকি" else "This Month Due",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.86f),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = CurrencyFormatter.bdtLocalized(summary.currentMonthDue, languageCode),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(
                                        text = if (isBn) "এই বছরের মোট বাকি" else "This Year Total",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.86f),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = CurrencyFormatter.bdtLocalized(summary.currentYearDue, languageCode),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }

                        if (summary.previousMonthsDue > 0.009) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFFEF3C7),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.Info, contentDescription = null, tint = Color(0xFF92400E), modifier = Modifier.size(16.dp))
                                    Text(
                                        text = if (isBn) {
                                            "আগের মাসের অপরিশোধিত বাকি ${CurrencyFormatter.bdtLocalized(summary.previousMonthsDue, languageCode)} বছরের মোট বাকিতে যোগ হয়েছে।"
                                        } else {
                                            "Previous unpaid months (${CurrencyFormatter.bdt(summary.previousMonthsDue)}) are added to the yearly total."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF92400E),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) {
                                    "বর্তমান ক্যাশ ব্যালেন্স: ${CurrencyFormatter.bdtLocalized(currentCash, languageCode)}"
                                } else {
                                    "Current Cash Balance: ${CurrencyFormatter.bdt(currentCash)}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.92f),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (summary.items.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(70.dp)
                                    .clip(CircleShape)
                                    .background(SuccessGreen.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(38.dp))
                            }
                            Text(
                                text = if (isBn) "কোনো বাকি নেই!" else "No Payable Dues!",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (isBn) "স্টক এন্ট্রি বা পণ্য কেনা বাবত বর্তমানে আপনার কাছে কোনো বাকি নেই।"
                                else "You currently have no unpaid supplier or stock purchase dues.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(summary.items, key = { "${it.kind}_${it.id}" }) { entry ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (entry.isCurrentMonth) BorderLight else Color(0xFFF59E0B).copy(alpha = 0.55f)),
                                shadowElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(ErrorRed.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = when (entry.kind) {
                                                "purchase" -> Icons.Rounded.ShoppingCart
                                                "voucher" -> Icons.Rounded.Inventory2
                                                else -> Icons.Rounded.LocalShipping
                                            },
                                            contentDescription = null,
                                            tint = ErrorRed,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = entry.partyName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = if (entry.isCurrentMonth) PrimaryBlue.copy(alpha = 0.12f) else Color(0xFFFEF3C7)
                                            ) {
                                                Text(
                                                    text = if (entry.isCurrentMonth) {
                                                        if (isBn) "এই মাস" else "This mo"
                                                    } else {
                                                        if (isBn) "আগের মাস" else "Carried"
                                                    },
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (entry.isCurrentMonth) PrimaryBlue else Color(0xFF92400E),
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = entry.referenceLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = DateUtils.shortDateTime(entry.dateIso),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                        )
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = CurrencyFormatter.bdtLocalized(entry.remainingDue, languageCode),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = ErrorRed
                                        )
                                        Button(
                                            onClick = { payingEntry = entry },
                                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 40.dp)
                                                .minimumInteractiveComponentSize()
                                                .testTag("pay_payable_btn_${entry.id}")
                                        ) {
                                            Text(
                                                text = if (isBn) "পরিশোধ করুন" else "Pay Now",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = BorderLight)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isBn) "বন্ধ করুন" else "Close", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    payingEntry?.let { entry ->
        var amountStr by remember(entry.id) {
            mutableStateOf(
                if (entry.remainingDue % 1.0 == 0.0) entry.remainingDue.toInt().toString()
                else CurrencyFormatter.round2(entry.remainingDue).toString()
            )
        }
        var method by remember(entry.id) { mutableStateOf("cash") }
        var note by remember(entry.id) {
            mutableStateOf(
                if (isBn) "পণ্য কেনা বাবত বাকি পরিশোধ (${entry.partyName})"
                else "Product purchase due payment (${entry.partyName})"
            )
        }

        AlertDialog(
            onDismissRequest = { payingEntry = null },
            title = {
                Text(
                    text = if (isBn) "বাকি পরিশোধ করুন" else "Pay Payable Due",
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ErrorRed.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(entry.partyName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${if (isBn) "মোট বাকি" else "Remaining Due"}: ${CurrencyFormatter.bdtLocalized(entry.remainingDue, languageCode)}",
                                color = ErrorRed,
                                fontWeight = FontWeight.ExtraBold,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text(if (isBn) "পরিশোধের পরিমাণ (৳)" else "Payment Amount (৳)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = if (isBn) "পেমেন্ট মাধ্যম" else "Payment Method",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("cash", "bkash", "bank").forEach { k ->
                            PaymentMethodSelectChip(
                                method = k,
                                selected = method == k,
                                isBn = isBn,
                                onClick = { method = k },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(if (isBn) "নোট" else "Note") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = if (isBn) "পরিশোধ করলে টাকা ক্যাশ থেকে মাইনাস হয়ে দৈনিক খরচে 'পণ্য কেনা বাবত' যোগ হবে।"
                        else "This amount will deduct from cash and record under daily expenses as Product Purchase.",
                        style = MaterialTheme.typography.labelSmall,
                        color = PrimaryBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            confirmButton = {
                val parsedAmt = ProductSpecUtils.normalizeBengaliDigits(amountStr).toDoubleOrNull() ?: 0.0
                Button(
                    onClick = {
                        if (parsedAmt > 0.0) {
                            onPayEntry(entry, parsedAmt.coerceAtMost(entry.remainingDue), method, note)
                            payingEntry = null
                        }
                    },
                    enabled = parsedAmt > 0.0,
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "পরিশোধ নিশ্চিত করুন" else "Confirm Payment", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { payingEntry = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }
}
