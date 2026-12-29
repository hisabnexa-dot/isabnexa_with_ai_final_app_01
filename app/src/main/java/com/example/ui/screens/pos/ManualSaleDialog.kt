package com.example.ui.screens.pos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.CustomerDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.ElectronicsCatalog
import com.example.core.util.L10n
import com.example.core.util.ProductSpecUtils
import com.example.ui.components.PaymentMethodSelectChip
import com.example.ui.components.hisabBlueChipColors
import com.example.ui.screens.inventory.BarcodeScannerDialog
import com.example.ui.screens.inventory.ImeiScanPickerDialog
import com.example.ui.screens.inventory.resolveColorSwatch
import com.example.ui.theme.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManualSaleDialog(
    customers: List<CustomerDto>,
    defaultDateKey: String,
    languageCode: String = "bn",
    onSubmit: (
        category: String,
        productName: String,
        color: String,
        ram: String,
        rom: String,
        quantity: Int,
        purchasePrice: Double,
        sellingPrice: Double,
        imeis: List<String>,
        customer: CustomerDto?,
        customerName: String,
        customerPhone: String,
        discountAmount: Double,
        vatPercent: Double,
        paidAmount: Double,
        paymentMethod: String,
        saleDateKey: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)

    var categoryKey by remember { mutableStateOf("Mobile") }
    var productName by remember { mutableStateOf("") }
    var colorText by remember { mutableStateOf("") }
    var ramText by remember { mutableStateOf("") }
    var romText by remember { mutableStateOf("") }
    var qtyText by remember { mutableStateOf("1") }
    var purchasePriceText by remember { mutableStateOf("") }
    var sellingPriceText by remember { mutableStateOf("") }

    var selectedCustomer by remember { mutableStateOf<CustomerDto?>(null) }
    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var showCustomerPicker by remember { mutableStateOf(false) }

    var discountText by remember { mutableStateOf("0") }
    var vatPercentText by remember { mutableStateOf("0") }
    var paidText by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("cash") }

    val imeiSlots = remember { mutableStateMapOf<Int, String>() }
    var showImeiPicker by remember { mutableStateOf(false) }
    var activeScanMode by remember { mutableStateOf<String?>(null) }
    var activeImeiSlotIndex by remember { mutableStateOf<Int?>(null) }
    var imeiSectionExpanded by remember { mutableStateOf(false) }

    var validationError by remember { mutableStateOf<String?>(null) }

    val qtyInt = (CurrencyFormatter.parseAmount(qtyText)?.toInt() ?: 1).coerceIn(1, 50)
    val unitCost = (CurrencyFormatter.parseAmount(purchasePriceText) ?: 0.0).coerceAtLeast(0.0)
    val unitSell = (CurrencyFormatter.parseAmount(sellingPriceText) ?: 0.0).coerceAtLeast(0.0)
    val subtotal = CurrencyFormatter.round2(qtyInt * unitSell)
    val totalCost = CurrencyFormatter.round2(qtyInt * unitCost)
    val discountAmt = (CurrencyFormatter.parseAmount(discountText) ?: 0.0).coerceAtLeast(0.0)
    val vatPct = (CurrencyFormatter.parseAmount(vatPercentText) ?: 0.0).coerceAtLeast(0.0)
    val taxable = (subtotal - discountAmt).coerceAtLeast(0.0)
    val vatAmt = CurrencyFormatter.round2(taxable * (vatPct / 100.0))
    val grandTotal = CurrencyFormatter.round2(taxable + vatAmt)
    val effectivePaid = if (paidText.isBlank()) {
        grandTotal
    } else {
        (CurrencyFormatter.parseAmount(paidText) ?: grandTotal).coerceIn(0.0, grandTotal)
    }
    val dueAmt = CurrencyFormatter.round2((grandTotal - effectivePaid).coerceAtLeast(0.0))
    val estimatedProfit = CurrencyFormatter.round2(grandTotal - totalCost)

    val needsRamRom = ProductSpecUtils.isRamRomCategory(categoryKey, productName)
    val presetColors = remember {
        listOf("Black", "White", "Blue", "Silver", "Gold", "Green", "Purple", "Red", "Gray", "Titanium")
    }
    val presetRams = remember { listOf("3GB", "4GB", "6GB", "8GB", "12GB", "16GB") }
    val presetRoms = remember { listOf("32GB", "64GB", "128GB", "256GB", "512GB", "1TB") }

    val whiteFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.White,
        unfocusedContainerColor = Color.White,
        disabledContainerColor = Color(0xFFF8FAFC)
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(22.dp),
            color = Color.White,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrimaryBlue.copy(alpha = 0.06f))
                        .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(PrimaryBlue.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.PostAdd,
                                contentDescription = null,
                                tint = PrimaryBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (isBn) "ম্যানুয়াল বিক্রি" else "Manual Sale",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = DeepNavy,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isBn)
                                    "ক্রয় ভাউচার + বিক্রয় ভাউচার ও ক্যাশে স্বয়ংক্রিয় যোগ"
                                else
                                    "Creates purchase & sale vouchers + updates cash",
                                fontSize = 11.sp,
                                color = SecondaryTextSlate,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = t.close, tint = DeepNavy)
                    }
                }
                HorizontalDivider(color = BorderLight)

                // Scrollable Form
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    // 1. Category Chips
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = if (isBn) "ক্যাটাগরি" else "Category",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = DeepNavy
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("Mobile", "Tablet", "Laptop", "Computer", "Accessories", "Other").forEach { key ->
                                val label = ElectronicsCatalog.categories
                                    .firstOrNull { it.key.equals(key, true) }
                                    ?.label(languageCode) ?: key
                                FilterChip(
                                    selected = categoryKey == key,
                                    onClick = { categoryKey = key },
                                    label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                    colors = hisabBlueChipColors()
                                )
                            }
                        }
                    }

                    // 2. Product Name *
                    OutlinedTextField(
                        value = productName,
                        onValueChange = {
                            productName = it
                            validationError = null
                        },
                        label = { Text(if (isBn) "পণ্যের নাম *" else "Product Name *") },
                        placeholder = {
                            Text(if (isBn) "যেমন: Samsung Galaxy A15" else "e.g., Samsung Galaxy A15")
                        },
                        singleLine = true,
                        colors = whiteFieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_sale_product_name")
                    )

                    // 3. Optional Color Selection
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = if (isBn) "কালার / রঙ (ঐচ্ছিক)" else "Color (Optional)",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = DeepNavy
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            presetColors.forEach { preset ->
                                val selected = colorText.equals(preset, ignoreCase = true)
                                val swatch = resolveColorSwatch(preset)
                                Surface(
                                    onClick = { colorText = if (selected) "" else preset },
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) PrimaryBlue.copy(alpha = 0.12f) else Color(0xFFF8FAFC),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) PrimaryBlue else BorderLight
                                    ),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(swatch)
                                                .border(0.6.dp, Color(0xFF94A3B8), CircleShape)
                                        )
                                        Text(
                                            text = preset,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = if (selected) PrimaryBlue else DeepNavy
                                        )
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = colorText,
                            onValueChange = { colorText = it },
                            placeholder = {
                                Text(if (isBn) "অন্য কালার লিখুন (ঐচ্ছিক)" else "Or type custom color (optional)", fontSize = 12.5.sp)
                            },
                            singleLine = true,
                            colors = whiteFieldColors,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_sale_color_input")
                        )
                    }

                    // 4. Optional RAM & ROM
                    if (needsRamRom) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isBn) "র‍্যাম / রম (ঐচ্ছিক)" else "RAM / ROM (Optional)",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = DeepNavy
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = ramText,
                                    onValueChange = { ramText = it },
                                    label = { Text("RAM") },
                                    placeholder = { Text("8GB") },
                                    singleLine = true,
                                    colors = whiteFieldColors,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).testTag("manual_sale_ram_input")
                                )
                                OutlinedTextField(
                                    value = romText,
                                    onValueChange = { romText = it },
                                    label = { Text("ROM") },
                                    placeholder = { Text("128GB") },
                                    singleLine = true,
                                    colors = whiteFieldColors,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).testTag("manual_sale_rom_input")
                                )
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                presetRams.forEach { r ->
                                    FilterChip(
                                        selected = ramText.equals(r, true),
                                        onClick = { ramText = if (ramText.equals(r, true)) "" else r },
                                        label = { Text(r, fontSize = 11.sp) },
                                        colors = hisabBlueChipColors()
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                presetRoms.forEach { r ->
                                    FilterChip(
                                        selected = romText.equals(r, true),
                                        onClick = { romText = if (romText.equals(r, true)) "" else r },
                                        label = { Text(r, fontSize = 11.sp) },
                                        colors = hisabBlueChipColors()
                                    )
                                }
                            }
                        }
                    }

                    // 5. Quantity Stepper + Purchase & Selling Price
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "পরিমাণ (পিস) *" else "Quantity (Pcs) *",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = DeepNavy,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val next = (qtyInt - 1).coerceAtLeast(1)
                                    qtyText = next.toString()
                                },
                                modifier = Modifier.testTag("manual_sale_qty_minus")
                            ) {
                                Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = "-", tint = PrimaryBlue)
                            }
                            OutlinedTextField(
                                value = qtyText,
                                onValueChange = { raw ->
                                    val digits = raw.filter { it.isDigit() }
                                    qtyText = digits.take(2)
                                },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center,
                                    color = DeepNavy
                                ),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = whiteFieldColors,
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.width(64.dp).testTag("manual_sale_qty_input")
                            )
                            IconButton(
                                onClick = {
                                    val next = (qtyInt + 1).coerceAtMost(50)
                                    qtyText = next.toString()
                                },
                                modifier = Modifier.testTag("manual_sale_qty_plus")
                            ) {
                                Icon(Icons.Rounded.AddCircleOutline, contentDescription = "+", tint = PrimaryBlue)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = purchasePriceText,
                            onValueChange = {
                                purchasePriceText = it
                                validationError = null
                            },
                            label = { Text(if (isBn) "ক্রয় মূল্য (৳) *" else "Buy Price (৳) *") },
                            placeholder = { Text("0") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            colors = whiteFieldColors,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).testTag("manual_sale_purchase_price")
                        )
                        OutlinedTextField(
                            value = sellingPriceText,
                            onValueChange = {
                                sellingPriceText = it
                                validationError = null
                            },
                            label = { Text(if (isBn) "বিক্রয় মূল্য (৳) *" else "Sell Price (৳) *") },
                            placeholder = { Text("0") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            colors = whiteFieldColors,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).testTag("manual_sale_selling_price")
                        )
                    }

                    // 6. Optional Per-Unit IMEI Fields with Barcode / QR Scanner
                    val filledImeiCount = (0 until qtyInt).count { !imeiSlots[it].isNullOrBlank() }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, BorderLight),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clickable { imeiSectionExpanded = !imeiSectionExpanded },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = if (isBn) {
                                            if (filledImeiCount > 0) "IMEI নাম্বার ($filledImeiCount/$qtyInt) - ঐচ্ছিক"
                                            else "IMEI নাম্বার অ্যাড (ঐচ্ছিক)"
                                        } else {
                                            if (filledImeiCount > 0) "IMEI Numbers ($filledImeiCount/$qtyInt) - Optional"
                                            else "Add IMEI Numbers (Optional)"
                                        },
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PrimaryBlue
                                    )
                                }
                                Icon(
                                    if (imeiSectionExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = PrimaryBlue
                                )
                            }
                            if (imeiSectionExpanded) {
                                for (idx in 0 until qtyInt) {
                                    OutlinedTextField(
                                        value = imeiSlots[idx].orEmpty(),
                                        onValueChange = { imeiSlots[idx] = it },
                                        label = {
                                            Text(
                                                text = if (isBn) "IMEI ${idx + 1}" else "IMEI ${idx + 1}",
                                                fontSize = 12.sp
                                            )
                                        },
                                        placeholder = {
                                            Text(
                                                text = if (isBn) "লিখুন বা QR/বারকোড স্ক্যান করুন" else "Enter or scan QR/Barcode",
                                                fontSize = 12.sp
                                            )
                                        },
                                        trailingIcon = {
                                            IconButton(
                                                onClick = {
                                                    activeImeiSlotIndex = idx
                                                    showImeiPicker = true
                                                },
                                                modifier = Modifier.testTag("manual_sale_imei_scan_$idx")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.QrCodeScanner,
                                                    contentDescription = if (isBn) "IMEI ${idx + 1} স্ক্যান করুন" else "Scan IMEI ${idx + 1}",
                                                    tint = PrimaryBlue,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        },
                                        singleLine = true,
                                        colors = whiteFieldColors,
                                        shape = RoundedCornerShape(9.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("manual_sale_imei_input_$idx")
                                    )
                                }
                            }
                        }
                    }

                    // 7. Customer Details (Optional)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "কাস্টমারের তথ্য (ঐচ্ছিক)" else "Customer Info (Optional)",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = DeepNavy
                            )
                            TextButton(
                                onClick = { showCustomerPicker = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.PersonSearch, contentDescription = null, modifier = Modifier.size(16.dp), tint = PrimaryBlue)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isBn) "পুরাতন কাস্টমার" else "Pick Saved",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryBlue
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = customerName,
                                onValueChange = {
                                    customerName = it
                                    if (selectedCustomer != null && it != selectedCustomer?.name) selectedCustomer = null
                                },
                                label = { Text(if (isBn) "নাম" else "Name") },
                                singleLine = true,
                                colors = whiteFieldColors,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).testTag("manual_sale_customer_name")
                            )
                            OutlinedTextField(
                                value = customerPhone,
                                onValueChange = { customerPhone = it },
                                label = { Text(if (isBn) "ফোন নাম্বার" else "Phone") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                colors = whiteFieldColors,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).testTag("manual_sale_customer_phone")
                            )
                        }
                    }

                    // 8. Discount, VAT & Paid Amount
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = discountText,
                            onValueChange = { discountText = it },
                            label = { Text(if (isBn) "ছাড় / ডিসকাউন্ট (৳)" else "Discount (৳)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            colors = whiteFieldColors,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).testTag("manual_sale_discount")
                        )
                        OutlinedTextField(
                            value = vatPercentText,
                            onValueChange = { vatPercentText = it },
                            label = { Text(if (isBn) "ভ্যাট (%)" else "VAT (%)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            colors = whiteFieldColors,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(0.75f).testTag("manual_sale_vat")
                        )
                    }

                    OutlinedTextField(
                        value = paidText,
                        onValueChange = { paidText = it },
                        label = { Text(if (isBn) "জমা / পরিশোধ (৳)" else "Paid Amount (৳)") },
                        placeholder = {
                            Text(
                                text = if (grandTotal > 0.0) {
                                    "${CurrencyFormatter.bdtLocalized(grandTotal, languageCode)} (${if (isBn) "খালি রাখলে পূর্ণ জমা" else "blank = full"})"
                                } else {
                                    if (isBn) "খালি রাখলে পূর্ণ জমা" else "Blank = full paid"
                                },
                                fontSize = 12.sp
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        colors = whiteFieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("manual_sale_paid")
                    )

                    // 9. Payment Method Chips
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = if (isBn) "পেমেন্ট মাধ্যম" else "Payment Method",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = DeepNavy
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            listOf("cash", "bkash", "nagad", "rocket", "bank").forEach { m ->
                                PaymentMethodSelectChip(
                                    method = m,
                                    selected = paymentMethod == m,
                                    isBn = isBn,
                                    onClick = { paymentMethod = m }
                                )
                            }
                        }
                    }

                    // 10. Live Summary Card
                    if (grandTotal > 0.0 || totalCost > 0.0) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = PrimaryBlue.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.22f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ManualSummaryRow(
                                    if (isBn) "মোট ক্রয় মূল্য (ক্রয় ভাউচার)" else "Total Cost (Purchase Voucher)",
                                    CurrencyFormatter.bdtLocalized(totalCost, languageCode),
                                    SecondaryTextSlate
                                )
                                ManualSummaryRow(
                                    if (isBn) "সাবটোটাল (${DateUtils.localizeDigits(qtyInt.toString(), languageCode)} পিস)" else "Subtotal ($qtyInt pcs)",
                                    CurrencyFormatter.bdtLocalized(subtotal, languageCode),
                                    DeepNavy
                                )
                                if (discountAmt > 0.0) {
                                    ManualSummaryRow(
                                        if (isBn) "ছাড় / ডিসকাউন্ট" else "Discount",
                                        "- ${CurrencyFormatter.bdtLocalized(discountAmt, languageCode)}",
                                        ErrorRed
                                    )
                                }
                                if (vatAmt > 0.0) {
                                    ManualSummaryRow(
                                        if (isBn) "ভ্যাট ($vatPct%)" else "VAT ($vatPct%)",
                                        "+ ${CurrencyFormatter.bdtLocalized(vatAmt, languageCode)}",
                                        DeepNavy
                                    )
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 3.dp), color = PrimaryBlue.copy(alpha = 0.18f))
                                ManualSummaryRow(
                                    if (isBn) "সর্বমোট বিক্রয় বিল" else "Grand Total",
                                    CurrencyFormatter.bdtLocalized(grandTotal, languageCode),
                                    PrimaryBlue,
                                    bold = true
                                )
                                ManualSummaryRow(
                                    if (isBn) "ক্যাশে জমা" else "Cash Received",
                                    CurrencyFormatter.bdtLocalized(effectivePaid, languageCode),
                                    SuccessGreen,
                                    bold = true
                                )
                                if (dueAmt > 0.01) {
                                    ManualSummaryRow(
                                        if (isBn) "বাকি (Due)" else "Due",
                                        CurrencyFormatter.bdtLocalized(dueAmt, languageCode),
                                        ErrorRed,
                                        bold = true
                                    )
                                }
                                ManualSummaryRow(
                                    if (isBn) "সম্ভাব্য লাভ" else "Estimated Profit",
                                    CurrencyFormatter.bdtLocalized(estimatedProfit, languageCode),
                                    if (estimatedProfit >= 0.0) SuccessGreen else ErrorRed,
                                    bold = true
                                )
                            }
                        }
                    }

                    validationError?.let { err ->
                        Surface(
                            color = ErrorRed.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(18.dp))
                                Text(err, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = ErrorRed)
                            }
                        }
                    }
                }

                // Footer Submit
                HorizontalDivider(color = BorderLight)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(t.cancel, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            val cleanName = productName.trim()
                            when {
                                cleanName.isBlank() -> {
                                    validationError = if (isBn) "পণ্যের নাম লিখুন।" else "Please enter product name."
                                }
                                unitSell <= 0.0 -> {
                                    validationError = if (isBn) "সঠিক বিক্রয় মূল্য (০ এর বেশি) দিন।" else "Please enter a valid selling price (> 0)."
                                }
                                else -> {
                                    val collectedImeis = (0 until qtyInt)
                                        .mapNotNull { imeiSlots[it]?.trim()?.takeIf { s -> s.isNotBlank() } }
                                    onSubmit(
                                        categoryKey,
                                        cleanName,
                                        colorText.trim(),
                                        if (needsRamRom) ramText.trim() else "",
                                        if (needsRamRom) romText.trim() else "",
                                        qtyInt,
                                        unitCost,
                                        unitSell,
                                        collectedImeis,
                                        selectedCustomer,
                                        customerName.trim(),
                                        customerPhone.trim(),
                                        discountAmt,
                                        vatPct,
                                        effectivePaid,
                                        paymentMethod,
                                        defaultDateKey
                                    )
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("manual_sale_submit_btn")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "বিক্রি সম্পন্ন করুন" else "Complete Sale",
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    if (showCustomerPicker) {
        AlertDialog(
            onDismissRequest = { showCustomerPicker = false },
            title = { Text(t.customers, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                    item {
                        TextButton(onClick = {
                            selectedCustomer = null
                            customerName = ""
                            customerPhone = ""
                            showCustomerPicker = false
                        }) {
                            Text(t.walkInCustomer)
                        }
                    }
                    items(customers.distinctBy { it.id }, key = { it.id }) { c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedCustomer = c
                                    customerName = c.name
                                    customerPhone = c.phone
                                    showCustomerPicker = false
                                }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(c.name, fontWeight = FontWeight.SemiBold)
                            Text(c.phone, style = MaterialTheme.typography.bodySmall, color = SecondaryTextSlate)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCustomerPicker = false }) { Text(t.close) }
            }
        )
    }

    if (showImeiPicker) {
        ImeiScanPickerDialog(
            languageCode = languageCode,
            titleText = activeImeiSlotIndex?.let {
                if (isBn) "IMEI ${it + 1} স্ক্যান করুন" else "Scan IMEI ${it + 1}"
            },
            onSelectMode = { mode ->
                showImeiPicker = false
                activeScanMode = mode
            },
            onDismiss = {
                showImeiPicker = false
                activeImeiSlotIndex = null
            }
        )
    }

    activeScanMode?.let { mode ->
        BarcodeScannerDialog(
            languageCode = languageCode,
            scanMode = mode,
            onCodeScanned = { code ->
                val cleaned = code.trim()
                val slot = activeImeiSlotIndex
                if (cleaned.isNotBlank() && slot != null) {
                    imeiSlots[slot] = cleaned
                }
                activeScanMode = null
                activeImeiSlotIndex = null
            },
            onDismiss = {
                activeScanMode = null
                activeImeiSlotIndex = null
            }
        )
    }
}

@Composable
private fun ManualSummaryRow(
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
            fontSize = if (bold) 13.sp else 12.sp,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Medium,
            color = if (bold) DeepNavy else SecondaryTextSlate
        )
        Text(
            text = value,
            fontSize = if (bold) 13.5.sp else 12.5.sp,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}
