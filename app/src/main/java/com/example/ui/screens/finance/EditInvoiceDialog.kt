package com.example.ui.screens.finance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.InvoiceDto
import com.example.core.model.InvoiceLineItemDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.L10n
import com.example.ui.components.HisabNexaCard
import com.example.ui.components.hisabBlueChipColors
import com.example.ui.theme.*
import java.util.UUID

private data class EditableInvoiceLine(
    val key: String = UUID.randomUUID().toString(),
    val productName: String,
    val unit: String,
    val qtyText: String,
    val priceText: String,
    val discountText: String
) {
    val qty: Double get() = qtyText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val unitPrice: Double get() = priceText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val discount: Double get() = discountText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val lineTotal: Double get() = CurrencyFormatter.round2((qty * unitPrice - discount).coerceAtLeast(0.0))

    fun toDto(): InvoiceLineItemDto = InvoiceLineItemDto(
        productName = productName.trim(),
        quantity = qty,
        unit = unit.trim().ifBlank { "Pcs" },
        unitPrice = unitPrice,
        discount = discount,
        lineTotal = lineTotal
    )
}

@Composable
fun EditInvoiceDialog(
    invoice: InvoiceDto,
    languageCode: String = "bn",
    onSave: (
        customerName: String,
        customerPhone: String,
        lines: List<InvoiceLineItemDto>,
        overallDiscount: Double,
        vatAmount: Double,
        paidAmount: Double,
        paymentMethod: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)

    var customerName by remember(invoice.id) { mutableStateOf(invoice.customerName) }
    var customerPhone by remember(invoice.id) { mutableStateOf(invoice.customerPhone) }
    var lines by remember(invoice.id) {
        mutableStateOf(
            if (invoice.itemsSnapshot.isNotEmpty()) {
                invoice.itemsSnapshot.map { item ->
                    EditableInvoiceLine(
                        productName = item.productName,
                        unit = item.unit.ifBlank { "Pcs" },
                        qtyText = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else item.quantity.toString(),
                        priceText = formatEditableNumber(item.unitPrice),
                        discountText = if (item.discount > 0.0) formatEditableNumber(item.discount) else "0"
                    )
                }
            } else {
                listOf(
                    EditableInvoiceLine(
                        productName = if (isBn) "বিক্রি পণ্য" else "Sold Item",
                        unit = "Pcs",
                        qtyText = "1",
                        priceText = formatEditableNumber(invoice.subtotal.coerceAtLeast(invoice.grandTotal)),
                        discountText = "0"
                    )
                )
            }
        )
    }
    var overallDiscountText by remember(invoice.id) { mutableStateOf(formatEditableNumber(invoice.discountTotal)) }
    var vatText by remember(invoice.id) { mutableStateOf(formatEditableNumber(invoice.vatAmount)) }
    var paidText by remember(invoice.id) { mutableStateOf(formatEditableNumber(invoice.paidAmount)) }
    var paymentMethod by remember(invoice.id) { mutableStateOf(invoice.paymentMethod.ifBlank { "cash" }) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val subtotal = lines.sumOf { it.lineTotal }
    val overallDiscount = (overallDiscountText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, subtotal)
    val vatAmount = (vatText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val grandTotal = CurrencyFormatter.round2((subtotal - overallDiscount + vatAmount).coerceAtLeast(0.0))
    val paidAmount = (paidText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, grandTotal)
    val dueAmount = CurrencyFormatter.round2((grandTotal - paidAmount).coerceAtLeast(0.0))

    val paymentMethods = listOf(
        "cash" to (if (isBn) "ক্যাশ" else "Cash"),
        "bkash" to (if (isBn) "বিকাশ" else "bKash"),
        "nagad" to (if (isBn) "নগদ" else "Nagad"),
        "bank" to (if (isBn) "ব্যাংক" else "Bank")
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Surface(color = DeepNavy, contentColor = Color.White, shadowElevation = 4.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("close_edit_invoice_dialog")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = t.close, tint = Color.White)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "ইনভয়েস এডিট করুন" else "Edit Invoice",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = invoice.invoiceNumber,
                                    fontSize = 11.5.sp,
                                    color = CyanAccent,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SuccessGreen.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = CurrencyFormatter.bdt(grandTotal),
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 10.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (errorMsg != null) {
                            Text(
                                text = errorMsg.orEmpty(),
                                color = ErrorRed,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(0.4f).height(50.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(t.cancel, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = {
                                    val validLines = lines.map { it.toDto() }.filter { it.productName.isNotBlank() && it.quantity > 0.0 }
                                    if (validLines.isEmpty()) {
                                        errorMsg = if (isBn) "অন্তত একটি পণ্যের নাম ও পরিমাণ দিন" else "Add at least one valid item"
                                        return@Button
                                    }
                                    errorMsg = null
                                    onSave(
                                        customerName.trim(),
                                        customerPhone.trim(),
                                        validLines,
                                        overallDiscount,
                                        vatAmount,
                                        paidAmount,
                                        paymentMethod
                                    )
                                },
                                modifier = Modifier
                                    .weight(0.6f)
                                    .height(50.dp)
                                    .testTag("save_edited_invoice_btn"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White)
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (isBn) "আপডেট ও সিঙ্ক করুন" else "Save & Sync",
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 14.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Live totals banner
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = PrimaryBlue.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    if (isBn) "সর্বমোট" else "Grand Total",
                                    fontSize = 11.sp,
                                    color = SecondaryTextSlate,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    CurrencyFormatter.bdt(grandTotal),
                                    fontSize = 16.sp,
                                    color = DeepNavy,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (isBn) "পরিশোধ" else "Paid",
                                    fontSize = 11.sp,
                                    color = SecondaryTextSlate,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    CurrencyFormatter.bdt(paidAmount),
                                    fontSize = 15.sp,
                                    color = SuccessGreen,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    if (isBn) "বাকি" else "Due",
                                    fontSize = 11.sp,
                                    color = SecondaryTextSlate,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    CurrencyFormatter.bdt(dueAmount),
                                    fontSize = 15.sp,
                                    color = if (dueAmount > 0.0) ErrorRed else SuccessGreen,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }

                // Customer details
                item {
                    HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (isBn) "কাস্টমারের তথ্য" else "Customer Information",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = DeepNavy
                            )
                            OutlinedTextField(
                                value = customerName,
                                onValueChange = { customerName = it },
                                label = { Text(if (isBn) "কাস্টমারের নাম" else "Customer Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("edit_invoice_customer_name")
                            )
                            OutlinedTextField(
                                value = customerPhone,
                                onValueChange = { customerPhone = it },
                                label = { Text(if (isBn) "মোবাইল নম্বর" else "Phone Number") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier.fillMaxWidth().testTag("edit_invoice_customer_phone")
                            )
                        }
                    }
                }

                // Line items header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "পণ্যের তালিকা (${lines.size}টি)" else "Line Items (${lines.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = DeepNavy
                        )
                        TextButton(
                            onClick = {
                                lines = lines + EditableInvoiceLine(
                                    productName = "",
                                    unit = "Pcs",
                                    qtyText = "1",
                                    priceText = "0",
                                    discountText = "0"
                                )
                            },
                            modifier = Modifier.testTag("edit_invoice_add_line_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "নতুন পণ্য" else "Add Item", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                itemsIndexed(lines, key = { _, item -> item.key }) { idx, item ->
                    HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "#${idx + 1} • ${if (isBn) "মোট" else "Total"}: ${CurrencyFormatter.bdt(item.lineTotal)}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PrimaryBlue
                                )
                                if (lines.size > 1) {
                                    IconButton(
                                        onClick = { lines = lines.filterNot { it.key == item.key } },
                                        modifier = Modifier.testTag("edit_invoice_remove_line_$idx")
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = if (isBn) "মুছুন" else "Remove",
                                            tint = ErrorRed,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = item.productName,
                                onValueChange = { v ->
                                    lines = lines.map { if (it.key == item.key) it.copy(productName = v) else it }
                                },
                                label = { Text(if (isBn) "পণ্যের নাম" else "Product Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = item.qtyText,
                                    onValueChange = { v ->
                                        lines = lines.map { if (it.key == item.key) it.copy(qtyText = v) else it }
                                    },
                                    label = { Text(if (isBn) "পরিমাণ" else "Qty") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(0.3f)
                                )
                                OutlinedTextField(
                                    value = item.priceText,
                                    onValueChange = { v ->
                                        lines = lines.map { if (it.key == item.key) it.copy(priceText = v) else it }
                                    },
                                    label = { Text(if (isBn) "একক দাম" else "Unit Price") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(0.4f)
                                )
                                OutlinedTextField(
                                    value = item.discountText,
                                    onValueChange = { v ->
                                        lines = lines.map { if (it.key == item.key) it.copy(discountText = v) else it }
                                    },
                                    label = { Text(if (isBn) "ছাড়" else "Disc") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(0.3f)
                                )
                            }
                        }
                    }
                }

                // Totals & payment section
                item {
                    HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (isBn) "ডিসকাউন্ট, ভ্যাট ও পেমেন্ট" else "Totals & Payment",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = DeepNavy
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = overallDiscountText,
                                    onValueChange = { overallDiscountText = it },
                                    label = { Text(if (isBn) "মোট ছাড়" else "Discount") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = vatText,
                                    onValueChange = { vatText = it },
                                    label = { Text(if (isBn) "ভ্যাট" else "VAT") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = paidText,
                                    onValueChange = { paidText = it },
                                    label = { Text(if (isBn) "পরিশোধিত টাকা" else "Paid Amount") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f).testTag("edit_invoice_paid_input")
                                )
                                FilledTonalButton(
                                    onClick = { paidText = formatEditableNumber(grandTotal) },
                                    modifier = Modifier.height(52.dp)
                                ) {
                                    Text(if (isBn) "ফুল পেইড" else "Full Paid", fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                paymentMethods.forEach { (key, label) ->
                                    FilterChip(
                                        selected = paymentMethod.equals(key, ignoreCase = true),
                                        onClick = { paymentMethod = key },
                                        label = { Text(label, fontWeight = FontWeight.Bold) },
                                        colors = hisabBlueChipColors()
                                    )
                                }
                            }
                            HorizontalDivider(color = BorderLight)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(if (isBn) "সাবটোটাল" else "Subtotal", color = SecondaryTextSlate, fontSize = 12.5.sp)
                                Text(CurrencyFormatter.bdt(subtotal), fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            }
                            Text(
                                text = if (isBn)
                                    "সেভ করলে স্টক পরিমাণ, কাস্টমার বাকি, ড্যাশবোর্ড ও রিপোর্টে অটোমেটিক সিঙ্ক হয়ে যাবে।"
                                else
                                    "Saving auto-syncs stock quantities, customer due, dashboard totals, and reports.",
                                fontSize = 11.5.sp,
                                color = SecondaryTextSlate,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp))
                                    .padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatEditableNumber(value: Double): String {
    val rounded = CurrencyFormatter.round2(value)
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
}
