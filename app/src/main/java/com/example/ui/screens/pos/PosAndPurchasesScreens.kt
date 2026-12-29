package com.example.ui.screens.pos

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.export.ExportShareHelper
import com.example.core.model.InvoiceDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.ElectronicsCatalog
import com.example.core.util.InvoiceSyncUtils
import com.example.core.util.L10n
import com.example.core.util.ProductSpecUtils
import com.example.ui.components.*
import com.example.ui.screens.finance.FullScreenInvoiceDialog
import com.example.ui.screens.inventory.BarcodeScannerDialog
import com.example.ui.screens.inventory.CameraPhotoSearchDialog
import com.example.ui.screens.inventory.ContinuousQrSaleScannerDialog
import com.example.ui.screens.inventory.ProductColorSwatchStrip
import com.example.ui.screens.inventory.parseProductColors
import com.example.ui.screens.inventory.resolveColorSwatch
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PosSalesScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn",
    onNavigateToInvoices: () -> Unit,
    onNavigateToSalesReport: () -> Unit = {},
    onCheckoutModeChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val t = L10n.of(languageCode)

    var searchQuery by remember { mutableStateOf("") }
    var showSearchModePopup by remember { mutableStateOf(false) }
    var showCameraPhotoSearch by remember { mutableStateOf(false) }
    var activeScannerMode by remember { mutableStateOf<String?>(null) } // "barcode" or "qr"
    var showQrSaleScanner by remember { mutableStateOf(false) }

    var isCheckoutStep by remember { mutableStateOf(false) }
    LaunchedEffect(isCheckoutStep) {
        onCheckoutModeChanged(isCheckoutStep)
    }
    DisposableEffect(Unit) {
        onDispose { onCheckoutModeChanged(false) }
    }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var saleDateKey by remember(state.selectedDateKey) { mutableStateOf(state.selectedDateKey) }

    // Optional Customer fields (NOT mandatory)
    var walkInName by remember { mutableStateOf("") }
    var walkInPhone by remember { mutableStateOf("") }
    var overallDiscountText by remember { mutableStateOf("0") }
    var vatPercentText by remember { mutableStateOf("0") }
    var paidAmountText by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("cash") }

    var generatedInvoiceDialog by remember { mutableStateOf<InvoiceDto?>(null) }
    var showCustomItemDialog by remember { mutableStateOf(false) }
    var showManualSaleDialog by remember { mutableStateOf(false) }
    var lastHandledManualSaleTrigger by remember { mutableIntStateOf(state.openManualSaleTrigger) }
    LaunchedEffect(state.openManualSaleTrigger) {
        if (state.openManualSaleTrigger > lastHandledManualSaleTrigger) {
            lastHandledManualSaleTrigger = state.openManualSaleTrigger
            showManualSaleDialog = true
        }
    }

    val matchingProducts = remember(state.products, searchQuery) {
        ProductSpecUtils.sortProductsNewestFirst(
            state.products.filter {
                searchQuery.isBlank() ||
                    it.name.contains(searchQuery, true) ||
                    it.sku.contains(searchQuery, true) ||
                    it.barcode.contains(searchQuery, true) ||
                    it.qrCode.contains(searchQuery, true) ||
                    it.categoryName.contains(searchQuery, true) ||
                    it.description.contains(searchQuery, true)
            }
        ).distinctBy { it.id }
    }

    val subtotal = state.posCart.sumOf { it.quantity * it.unitPrice }
    val itemDiscountTotal = state.posCart.sumOf { it.discountAmount }
    val overallDiscount = CurrencyFormatter.parseAmount(overallDiscountText) ?: 0.0
    val vatPercent = CurrencyFormatter.parseAmount(vatPercentText) ?: 0.0
    val taxable = (subtotal - itemDiscountTotal - overallDiscount).coerceAtLeast(0.0)
    val vatAmount = CurrencyFormatter.round2(taxable * (vatPercent / 100.0))
    val grandTotal = CurrencyFormatter.round2(taxable + vatAmount)
    val paidAmount = if (paidAmountText.isBlank()) grandTotal else (CurrencyFormatter.parseAmount(paidAmountText) ?: grandTotal)
    val dueAmount = (grandTotal - paidAmount).coerceAtLeast(0.0)

    if (isCheckoutStep) {
        val isBn = languageCode == "bn"
        val cartItems = remember(state.posCart) { state.posCart.distinctBy { it.product.id } }
        var checkoutValidationError by remember { mutableStateOf<String?>(null) }
        var colorErrorItemIds by remember { mutableStateOf<Set<String>>(emptySet()) }
        val imeiDrafts = remember { mutableStateMapOf<String, String>() }
        val selectedColors = remember { mutableStateMapOf<String, String>() }
        val colorMenuExpanded = remember { mutableStateMapOf<String, Boolean>() }
        val imeiExpanded = remember { mutableStateMapOf<String, Boolean>() }
        val whiteInputColors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color.White,
            unfocusedContainerColor = Color.White,
            disabledContainerColor = Color(0xFFF8FAFC)
        )

        fun itemColorMeta(item: com.example.core.model.PosCartItem): Triple<List<String>, Map<String, Int>, String> {
            val prodSpec = ProductSpecUtils.parseProductSpec(item.product)
            val customSpec = ProductSpecUtils.parseSpec(item.customName)
            val effectiveStock = ProductSpecUtils.resolveColorStockForProduct(
                item.product,
                prodSpec,
                state.stockMovements,
                state.stockVouchers
            )
            val available = (parseProductColors(prodSpec.color) + effectiveStock.keys)
                .map { it.trim() }
                .filter { it.isNotBlank() && it != "-" }
                .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
            val explicitPick = selectedColors[item.product.id]?.trim().orEmpty()
            val fromCustom = customSpec.color.ifBlank { ProductSpecUtils.extractColorFromName(item.customName) }
            val parsedSelected = parseProductColors(fromCustom)
            val active = when {
                explicitPick.isNotBlank() && (available.isEmpty() || available.any { it.equals(explicitPick, true) }) ->
                    available.firstOrNull { it.equals(explicitPick, true) } ?: explicitPick
                parsedSelected.size == 1 && (available.isEmpty() || available.any { it.equals(parsedSelected.first(), true) }) ->
                    available.firstOrNull { it.equals(parsedSelected.first(), true) } ?: parsedSelected.first()
                available.size == 1 && (ProductSpecUtils.findColorStockQty(available.first(), effectiveStock) ?: 1) > 0 ->
                    available.first()
                else -> ""
            }
            return Triple(available, effectiveStock, active)
        }

        BackHandler { isCheckoutStep = false }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.White,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Surface(
                    color = Color.White,
                    shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 2.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { isCheckoutStep = false },
                                    modifier = Modifier.testTag("checkout_back_button")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = t.back,
                                        tint = DeepNavy,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Text(
                                    text = if (isBn) "বিক্রি সম্পন্ন করুন" else "Complete Sale",
                                    fontSize = 16.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DeepNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                SyncIconButton(
                                    isSyncing = state.isSyncingStock,
                                    onClick = { vm.manualSyncFromServer() },
                                    contentDescription = if (isBn) "সিঙ্ক করুন" else "Sync",
                                    testTag = "sales_checkout_sync_btn"
                                )
                                Surface(
                                    onClick = { showDatePicker = true },
                                    shape = RoundedCornerShape(9.dp),
                                    color = Color(0xFFF1F5F9),
                                    border = BorderStroke(0.9.dp, Color(0xFFCBD5E1)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("checkout_date_picker_pill")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.CalendarMonth,
                                            contentDescription = t.date,
                                            tint = PrimaryBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = DateUtils.displayDate(saleDateKey, languageCode),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = DeepNavy,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFE2E8F0))
                    }
                }
            },
            bottomBar = {
                Surface(
                    color = Color.White,
                    shadowElevation = 10.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFE2E8F0))
                        checkoutValidationError?.let { errMsg ->
                            Surface(
                                color = ErrorRed.copy(alpha = 0.10f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(17.dp))
                                    Text(
                                        text = errMsg,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ErrorRed
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = if (isBn) "সর্বমোট বিল" else "Grand Total",
                                    fontSize = 11.5.sp,
                                    color = SecondaryTextSlate,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = CurrencyFormatter.bdtLocalized(grandTotal, languageCode),
                                    fontSize = 18.5.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PrimaryBlue
                                )
                                if (dueAmount > 0.01) {
                                    Text(
                                        text = "${if (isBn) "বাকি" else "Due"}: ${CurrencyFormatter.bdtLocalized(dueAmount, languageCode)}",
                                        fontSize = 12.sp,
                                        color = ErrorRed,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    val missingIds = cartItems.filter { item ->
                                        val (availableColors, _, activeSelectedColor) = itemColorMeta(item)
                                        availableColors.isNotEmpty() && activeSelectedColor.isBlank()
                                    }.map { it.product.id }.toSet()
                                    if (missingIds.isNotEmpty()) {
                                        colorErrorItemIds = missingIds
                                        val msg = if (isBn) "কালার সিলেক্ট করুন!" else "Please select a color!"
                                        checkoutValidationError = msg
                                        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }
                                    val outOfStockIds = cartItems.filter { item ->
                                        val (availableColors, effStock, activeSelectedColor) = itemColorMeta(item)
                                        if (availableColors.isEmpty() || activeSelectedColor.isBlank()) return@filter false
                                        val qty = ProductSpecUtils.findColorStockQty(activeSelectedColor, effStock)
                                        qty != null && qty <= 0
                                    }.map { it.product.id }.toSet()
                                    if (outOfStockIds.isNotEmpty()) {
                                        colorErrorItemIds = outOfStockIds
                                        val msg = if (isBn) "সিলেক্ট করা কালারের স্টক নেই!" else "Selected color is out of stock!"
                                        checkoutValidationError = msg
                                        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }
                                    colorErrorItemIds = emptySet()
                                    checkoutValidationError = null
                                    vm.completePosSale(
                                        walkInName = walkInName,
                                        walkInPhone = walkInPhone,
                                        overallDiscount = overallDiscount,
                                        vatPercent = vatPercent,
                                        paidAmount = paidAmount,
                                        paymentMethod = paymentMethod,
                                        notes = "",
                                        saleDateKey = saleDateKey
                                    ) { invoice ->
                                        isCheckoutStep = false
                                        walkInName = ""
                                        walkInPhone = ""
                                        paidAmountText = ""
                                        overallDiscountText = "0"
                                        vatPercentText = "0"
                                        imeiDrafts.clear()
                                        selectedColors.clear()
                                        colorMenuExpanded.clear()
                                        imeiExpanded.clear()
                                        if (invoice != null) {
                                            generatedInvoiceDialog = invoice
                                        } else {
                                            onNavigateToInvoices()
                                        }
                                    }
                                },
                                enabled = !state.isBusy && state.posCart.isNotEmpty(),
                                shape = RoundedCornerShape(11.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PrimaryBlue,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp)
                                    .testTag("complete_sale_button")
                            ) {
                                if (state.isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.ReceiptLong,
                                        contentDescription = null,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (state.isBusy) {
                                        if (isBn) "প্রসেসিং..." else "Processing..."
                                    } else {
                                        if (isBn) "বিক্রি সম্পন্ন করুন" else "Complete Sale"
                                    },
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Selected Product List FIRST
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) {
                            "নির্বাচিত পণ্য (${DateUtils.localizeDigits(cartItems.size.toString(), languageCode)})"
                        } else {
                            "Selected Items (${cartItems.size})"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = DeepNavy
                    )
                    TextButton(
                        onClick = { isCheckoutStep = false },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (isBn) "আরও পণ্য যোগ করুন" else "Add More",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryBlue
                        )
                    }
                }

                if (cartItems.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFDCE3EC)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = t.emptyCartHint,
                                fontSize = 13.5.sp,
                                color = SecondaryTextSlate,
                                textAlign = TextAlign.Center
                            )
                            TextButton(onClick = { isCheckoutStep = false }) {
                                Text(if (isBn) "পণ্য নির্বাচন করুন" else "Select Products", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        cartItems.forEach { item ->
                            val prodSpec = remember(item.product.id, item.product.name, item.product.description) {
                                ProductSpecUtils.parseProductSpec(item.product)
                            }
                            val customSpec = remember(item.customName) {
                                ProductSpecUtils.parseSpec(item.customName)
                            }
                            val cleanName = remember(item.customName, item.product.name) {
                                ProductSpecUtils.stripSpecSuffix(item.customName.ifBlank { item.product.name })
                            }
                            val mergedRam = remember(customSpec.ram, prodSpec.ram) {
                                ProductSpecUtils.formatMemoryGb(customSpec.ram.ifBlank { prodSpec.ram })
                            }
                            val mergedRom = remember(customSpec.rom, prodSpec.rom) {
                                ProductSpecUtils.formatMemoryGb(customSpec.rom.ifBlank { prodSpec.rom })
                            }
                            val ramRomLine = remember(mergedRam, mergedRom, isBn) {
                                ProductSpecUtils.ramRomDisplayLine(
                                    prodSpec.copy(ram = mergedRam, rom = mergedRom),
                                    isBn
                                )
                            }
                            val (availableColors, effectiveColorStock, activeSelectedColor) = itemColorMeta(item)
                            val parsedColorImeis = remember(prodSpec.imei) {
                                ProductSpecUtils.parseColorImeis(prodSpec.imei)
                            }
                            val activeColorImeis = remember(activeSelectedColor, parsedColorImeis, availableColors.size) {
                                val mapped = ProductSpecUtils.findColorImeis(activeSelectedColor, parsedColorImeis)
                                if (mapped.isNotEmpty()) {
                                    mapped
                                } else if (activeSelectedColor.isNotBlank() && parsedColorImeis.keys.all { it.isBlank() }) {
                                    ProductSpecUtils.findUnassignedImeis(parsedColorImeis)
                                } else {
                                    emptyList()
                                }
                            }
                            val missingColor = item.product.id in colorErrorItemIds && availableColors.isNotEmpty() && activeSelectedColor.isBlank()
                            val supportsImei = ProductSpecUtils.isRamRomCategory(item.product.categoryName, cleanName.ifBlank { item.product.name }) ||
                                prodSpec.imei.isNotBlank() ||
                                customSpec.imei.isNotBlank()
                            val currentImei = imeiDrafts[item.product.id] ?: customSpec.imei.ifBlank { "" }
                            val isImeiOpen = imeiExpanded[item.product.id] == true ||
                                currentImei.isNotBlank() ||
                                (activeSelectedColor.isNotBlank() && activeColorImeis.isNotEmpty())
                            val isColorMenuOpen = colorMenuExpanded[item.product.id] == true
                            val qtyText = if (item.quantity % 1.0 == 0.0) {
                                DateUtils.localizeDigits(item.quantity.toInt().toString(), languageCode)
                            } else {
                                DateUtils.localizeDigits(item.quantity.toString(), languageCode)
                            }

                            fun pushCartName(selectedCol: String, imeiVal: String) {
                                val includeMem = ProductSpecUtils.isRamRomCategory(
                                    item.product.categoryName,
                                    cleanName.ifBlank { item.product.name }
                                )
                                val updatedName = ProductSpecUtils.formatLineNameWithSpecs(
                                    baseName = cleanName.ifBlank { item.product.name },
                                    color = selectedCol,
                                    ram = mergedRam,
                                    rom = mergedRom,
                                    includeRamRom = includeMem,
                                    imei = imeiVal
                                )
                                vm.updatePosCartItem(
                                    productId = item.product.id,
                                    quantity = item.quantity,
                                    unitPrice = item.unitPrice,
                                    discount = item.discountAmount,
                                    customName = updatedName
                                )
                            }

                            LaunchedEffect(item.product.id, activeSelectedColor, prodSpec.imei) {
                                if (activeSelectedColor.isNotBlank() &&
                                    activeColorImeis.isNotEmpty() &&
                                    !imeiDrafts.containsKey(item.product.id) &&
                                    customSpec.imei.isBlank()
                                ) {
                                    val autoImei = activeColorImeis
                                        .take(item.quantity.toInt().coerceAtLeast(1))
                                        .joinToString(", ")
                                    imeiDrafts[item.product.id] = autoImei
                                    imeiExpanded[item.product.id] = true
                                    pushCartName(activeSelectedColor, autoImei)
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = Color.White,
                                border = BorderStroke(
                                    width = if (missingColor) 1.4.dp else 0.9.dp,
                                    color = if (missingColor) ErrorRed else Color(0xFFDCE3EC)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("checkout_item_card_${item.product.id}")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 11.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    // Row 1: Name + RAM/ROM on left, Delete on right
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(top = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = cleanName.ifBlank { item.product.name },
                                                fontSize = 14.5.sp,
                                                lineHeight = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = DeepNavy,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (ramRomLine.isNotBlank()) {
                                                Text(
                                                    text = ramRomLine,
                                                    fontSize = 12.sp,
                                                    lineHeight = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = PrimaryBlue,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                imeiDrafts.remove(item.product.id)
                                                selectedColors.remove(item.product.id)
                                                colorMenuExpanded.remove(item.product.id)
                                                imeiExpanded.remove(item.product.id)
                                                colorErrorItemIds = colorErrorItemIds - item.product.id
                                                vm.updatePosCartItem(
                                                    productId = item.product.id,
                                                    quantity = 0.0,
                                                    unitPrice = item.unitPrice,
                                                    discount = item.discountAmount
                                                )
                                            },
                                            modifier = Modifier.testTag("checkout_delete_item_${item.product.id}")
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = if (isBn) "পণ্য বাদ দিন" else "Remove item",
                                                tint = ErrorRed,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    // Row 2: Compact Color Dropdown Picker + Optional "+ IMEI অ্যাড" toggle
                                    if (availableColors.isNotEmpty() || supportsImei) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(end = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            if (availableColors.isNotEmpty()) {
                                                val chosenQty = ProductSpecUtils.findColorStockQty(
                                                    activeSelectedColor,
                                                    effectiveColorStock
                                                )
                                                Box(modifier = Modifier.weight(1f, fill = false)) {
                                                    Surface(
                                                        onClick = { colorMenuExpanded[item.product.id] = true },
                                                        shape = RoundedCornerShape(9.dp),
                                                        color = Color.White,
                                                        border = BorderStroke(
                                                            width = if (missingColor) 1.3.dp else 1.dp,
                                                            color = when {
                                                                missingColor -> ErrorRed
                                                                activeSelectedColor.isNotBlank() -> PrimaryBlue.copy(alpha = 0.55f)
                                                                else -> Color(0xFFCBD5E1)
                                                            }
                                                        ),
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("checkout_color_dropdown_${item.product.id}")
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            if (activeSelectedColor.isNotBlank()) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(11.dp)
                                                                        .clip(CircleShape)
                                                                        .background(resolveColorSwatch(activeSelectedColor))
                                                                        .border(0.7.dp, Color(0xFF94A3B8), CircleShape)
                                                                )
                                                                Text(
                                                                    text = if (chosenQty != null) "$activeSelectedColor ($chosenQty)" else activeSelectedColor,
                                                                    fontSize = 12.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = PrimaryBlue,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            } else {
                                                                Text(
                                                                    text = if (isBn) "কালার সিলেক্ট *" else "Select Color *",
                                                                    fontSize = 12.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = if (missingColor) ErrorRed else DeepNavy,
                                                                    maxLines = 1
                                                                )
                                                            }
                                                            Icon(
                                                                Icons.Rounded.KeyboardArrowDown,
                                                                contentDescription = if (isBn) "কালার তালিকা" else "Color options",
                                                                tint = if (missingColor) ErrorRed else PrimaryBlue,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                    }

                                                    DropdownMenu(
                                                        expanded = isColorMenuOpen,
                                                        onDismissRequest = { colorMenuExpanded[item.product.id] = false },
                                                        modifier = Modifier.background(Color.White)
                                                    ) {
                                                        availableColors.forEach { colorName ->
                                                            val isChosen = activeSelectedColor.equals(colorName, true)
                                                            val cQty = ProductSpecUtils.findColorStockQty(
                                                                colorName,
                                                                effectiveColorStock
                                                            )
                                                            val isOutOfStock = cQty != null && cQty <= 0
                                                            val cImeis = ProductSpecUtils.findColorImeis(colorName, parsedColorImeis)
                                                            val cQtyDigits = cQty?.let {
                                                                DateUtils.localizeDigits(it.toString(), if (isBn) "bn" else "en")
                                                            }
                                                            DropdownMenuItem(
                                                                enabled = !isOutOfStock,
                                                                modifier = Modifier
                                                                    .alpha(if (isOutOfStock) 0.42f else 1f)
                                                                    .testTag("checkout_color_${item.product.id}_${colorName.lowercase().replace(" ", "_")}"),
                                                                text = {
                                                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                                        Row(
                                                                            verticalAlignment = Alignment.CenterVertically,
                                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                                        ) {
                                                                            Box(
                                                                                modifier = Modifier
                                                                                    .size(12.dp)
                                                                                    .clip(CircleShape)
                                                                                    .background(resolveColorSwatch(colorName))
                                                                                    .border(0.7.dp, Color(0xFF94A3B8), CircleShape)
                                                                            )
                                                                            Text(
                                                                                text = colorName,
                                                                                fontSize = 13.5.sp,
                                                                                fontWeight = if (isChosen) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                                                color = if (isChosen) PrimaryBlue else DeepNavy
                                                                            )
                                                                            if (cQty != null && cQtyDigits != null) {
                                                                                Text(
                                                                                    text = if (isOutOfStock) {
                                                                                        if (isBn) "($cQtyDigits পিস • শেষ)" else "($cQtyDigits pcs • Out)"
                                                                                    } else {
                                                                                        if (isBn) "($cQtyDigits পিস)" else "($cQtyDigits pcs)"
                                                                                    },
                                                                                    fontSize = 12.sp,
                                                                                    fontWeight = FontWeight.Bold,
                                                                                    color = if (isOutOfStock) ErrorRed else SecondaryTextSlate
                                                                                )
                                                                            }
                                                                            if (isChosen) {
                                                                                Icon(
                                                                                    Icons.Rounded.Check,
                                                                                    contentDescription = null,
                                                                                    tint = PrimaryBlue,
                                                                                    modifier = Modifier.size(16.dp)
                                                                                )
                                                                            }
                                                                        }
                                                                        if (cImeis.isNotEmpty()) {
                                                                            Text(
                                                                                text = "IMEI: ${cImeis.joinToString(", ")}",
                                                                                fontSize = 10.5.sp,
                                                                                color = SecondaryTextSlate,
                                                                                maxLines = 1,
                                                                                overflow = TextOverflow.Ellipsis,
                                                                                modifier = Modifier.padding(start = 20.dp)
                                                                            )
                                                                        }
                                                                    }
                                                                },
                                                                onClick = {
                                                                    if (isOutOfStock) return@DropdownMenuItem
                                                                    selectedColors[item.product.id] = colorName
                                                                    colorMenuExpanded[item.product.id] = false
                                                                    colorErrorItemIds = colorErrorItemIds - item.product.id
                                                                    checkoutValidationError = null
                                                                    val matchedImeis = ProductSpecUtils.findColorImeis(colorName, parsedColorImeis)
                                                                        .ifEmpty {
                                                                            if (parsedColorImeis.keys.all { it.isBlank() }) {
                                                                                ProductSpecUtils.findUnassignedImeis(parsedColorImeis)
                                                                            } else {
                                                                                emptyList()
                                                                            }
                                                                        }
                                                                    val autoImei = if (matchedImeis.isNotEmpty()) {
                                                                        matchedImeis.take(item.quantity.toInt().coerceAtLeast(1)).joinToString(", ")
                                                                    } else {
                                                                        ""
                                                                    }
                                                                    imeiDrafts[item.product.id] = autoImei
                                                                    if (matchedImeis.isNotEmpty()) {
                                                                        imeiExpanded[item.product.id] = true
                                                                    }
                                                                    pushCartName(colorName, autoImei)
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            } else {
                                                Spacer(modifier = Modifier.width(1.dp))
                                            }

                                            if (supportsImei) {
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Surface(
                                                    onClick = {
                                                        imeiExpanded[item.product.id] = !isImeiOpen
                                                    },
                                                    shape = RoundedCornerShape(9.dp),
                                                    color = if (isImeiOpen) PrimaryBlue.copy(alpha = 0.10f) else Color.White,
                                                    border = BorderStroke(
                                                        0.9.dp,
                                                        if (isImeiOpen) PrimaryBlue.copy(alpha = 0.45f) else Color(0xFFCBD5E1)
                                                    ),
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("checkout_toggle_imei_${item.product.id}")
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Icon(
                                                            if (isImeiOpen) Icons.Rounded.Close else Icons.Rounded.Add,
                                                            contentDescription = null,
                                                            tint = PrimaryBlue,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                        Text(
                                                            text = if (isBn) "IMEI অ্যাড" else "Add IMEI",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = PrimaryBlue,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Auto-filled editable Color + IMEI box
                                    if (supportsImei && isImeiOpen) {
                                        Surface(
                                            color = Color(0xFFF8FAFC),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(0.9.dp, PrimaryBlue.copy(alpha = 0.25f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(end = 6.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 9.dp, vertical = 7.dp),
                                                verticalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                if (activeSelectedColor.isNotBlank()) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(10.dp)
                                                                .clip(CircleShape)
                                                                .background(resolveColorSwatch(activeSelectedColor))
                                                                .border(0.7.dp, Color(0xFF94A3B8), CircleShape)
                                                        )
                                                        Text(
                                                            text = if (isBn) "কালার: $activeSelectedColor • IMEI (এডিটযোগ্য)" else "Color: $activeSelectedColor • IMEI (editable)",
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = PrimaryBlue,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                OutlinedTextField(
                                                    value = currentImei,
                                                    onValueChange = { nextImei ->
                                                        imeiDrafts[item.product.id] = nextImei
                                                        pushCartName(activeSelectedColor, nextImei)
                                                    },
                                                    label = {
                                                        Text(
                                                            if (isBn) "IMEI নাম্বার" else "IMEI Number",
                                                            fontSize = 12.sp
                                                        )
                                                    },
                                                    placeholder = {
                                                        Text(
                                                            if (isBn) "IMEI লিখুন বা এডিট করুন" else "Enter or edit IMEI",
                                                            fontSize = 12.sp
                                                        )
                                                    },
                                                    textStyle = TextStyle(fontSize = 13.5.sp, color = DeepNavy, fontWeight = FontWeight.SemiBold),
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(9.dp),
                                                    colors = whiteInputColors,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("checkout_imei_${item.product.id}")
                                                )
                                                if (activeColorImeis.size > 1) {
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        activeColorImeis.forEach { imeiOption ->
                                                            val selectedThis = currentImei.contains(imeiOption)
                                                            Surface(
                                                                onClick = {
                                                                    imeiDrafts[item.product.id] = imeiOption
                                                                    pushCartName(activeSelectedColor, imeiOption)
                                                                },
                                                                shape = RoundedCornerShape(8.dp),
                                                                color = if (selectedThis) PrimaryBlue.copy(alpha = 0.14f) else Color.White,
                                                                border = BorderStroke(
                                                                    0.9.dp,
                                                                    if (selectedThis) PrimaryBlue else Color(0xFFCBD5E1)
                                                                ),
                                                                modifier = Modifier.minimumInteractiveComponentSize()
                                                            ) {
                                                                Text(
                                                                    text = imeiOption,
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = if (selectedThis) PrimaryBlue else DeepNavy,
                                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    HorizontalDivider(
                                        modifier = Modifier.padding(end = 6.dp),
                                        thickness = 0.7.dp,
                                        color = Color(0xFFEEF2F6)
                                    )

                                    // Row 3: Compact qty stepper + price total
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    vm.updatePosCartItem(
                                                        item.product.id,
                                                        item.quantity - 1.0,
                                                        item.unitPrice,
                                                        item.discountAmount,
                                                        item.customName
                                                    )
                                                }
                                            ) {
                                                Icon(
                                                    Icons.Rounded.RemoveCircleOutline,
                                                    contentDescription = if (isBn) "কমান" else "Decrease",
                                                    tint = PrimaryBlue,
                                                    modifier = Modifier.size(21.dp)
                                                )
                                            }
                                            Text(
                                                text = "$qtyText ${item.product.unit}",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = DeepNavy
                                            )
                                            IconButton(
                                                onClick = {
                                                    vm.updatePosCartItem(
                                                        item.product.id,
                                                        item.quantity + 1.0,
                                                        item.unitPrice,
                                                        item.discountAmount,
                                                        item.customName
                                                    )
                                                }
                                            ) {
                                                Icon(
                                                    Icons.Rounded.AddCircleOutline,
                                                    contentDescription = if (isBn) "বাড়ান" else "Increase",
                                                    tint = PrimaryBlue,
                                                    modifier = Modifier.size(21.dp)
                                                )
                                            }
                                        }

                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "${CurrencyFormatter.bdtLocalized(item.unitPrice, languageCode)}${if (item.discountAmount > 0) " (-${CurrencyFormatter.bdtLocalized(item.discountAmount, languageCode)})" else ""}",
                                                fontSize = 11.5.sp,
                                                color = SecondaryTextSlate
                                            )
                                            Text(
                                                text = CurrencyFormatter.bdtLocalized(item.lineTotal, languageCode),
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = PrimaryBlue
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFEEF2F6))

                // 2. Customer Information
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "কাস্টমারের তথ্য" else "Customer Info",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = DeepNavy
                        )
                        Surface(
                            onClick = { showCustomerPicker = true },
                            shape = RoundedCornerShape(9.dp),
                            color = PrimaryBlue.copy(alpha = 0.08f),
                            border = BorderStroke(0.9.dp, PrimaryBlue.copy(alpha = 0.30f)),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.PersonSearch, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(16.dp))
                                Text(
                                    text = if (isBn) "সংরক্ষিত কাস্টমার" else "Saved Customer",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryBlue
                                )
                            }
                        }
                    }

                    if (state.selectedCustomer != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.selectedCustomer.name,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepNavy
                                    )
                                    if (state.selectedCustomer.phone.isNotBlank()) {
                                        Text(
                                            text = state.selectedCustomer.phone,
                                            fontSize = 12.5.sp,
                                            color = SecondaryTextSlate
                                        )
                                    }
                                }
                                IconButton(onClick = { vm.selectPosCustomer(null) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = if (isBn) "বাদ দিন" else "Clear", tint = SecondaryTextSlate, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = walkInName,
                                onValueChange = { walkInName = it },
                                label = { Text(if (isBn) "নাম (ঐচ্ছিক)" else "Name (Optional)", fontSize = 12.5.sp) },
                                textStyle = TextStyle(fontSize = 14.sp, color = DeepNavy),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = whiteInputColors,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pos_customer_name_optional")
                            )
                            OutlinedTextField(
                                value = walkInPhone,
                                onValueChange = { walkInPhone = it },
                                label = { Text(if (isBn) "মোবাইল (ঐচ্ছিক)" else "Phone (Optional)", fontSize = 12.5.sp) },
                                textStyle = TextStyle(fontSize = 14.sp, color = DeepNavy),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = whiteInputColors,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pos_customer_phone_optional")
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFEEF2F6))

                // 3. Discount, VAT, Paid Amount & Summary (above payment methods!)
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = overallDiscountText,
                            onValueChange = { overallDiscountText = it },
                            label = { Text(if (isBn) "ছাড় (৳)" else "Discount (৳)", fontSize = 12.5.sp) },
                            textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DeepNavy),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = whiteInputColors,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = vatPercentText,
                            onValueChange = { vatPercentText = it },
                            label = { Text(if (isBn) "ভ্যাট (%)" else "VAT (%)", fontSize = 12.5.sp) },
                            textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DeepNavy),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = whiteInputColors,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = paidAmountText,
                        onValueChange = { paidAmountText = it },
                        label = {
                            Text(
                                text = if (isBn) {
                                    "জমা টাকা (ফাঁকা = ${CurrencyFormatter.bdt(grandTotal)})"
                                } else {
                                    "Paid Amount (blank = ${CurrencyFormatter.bdt(grandTotal)})"
                                },
                                fontSize = 12.5.sp
                            )
                        },
                        textStyle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DeepNavy),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = whiteInputColors,
                        trailingIcon = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                TextButton(
                                    onClick = { paidAmountText = "" },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(if (isBn) "ফুল" else "Full", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = SuccessGreen)
                                }
                                TextButton(
                                    onClick = { paidAmountText = "0" },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(if (isBn) "বাকি" else "Due", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = ErrorRed)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("checkout_paid_amount_input")
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF8FAFC),
                        border = BorderStroke(0.9.dp, Color(0xFFDCE3EC)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CheckoutSummaryLine(if (isBn) "সাবটোটাল" else "Subtotal", CurrencyFormatter.bdtLocalized(subtotal, languageCode))
                            if (itemDiscountTotal + overallDiscount > 0.001) {
                                CheckoutSummaryLine(
                                    if (isBn) "মোট ছাড়" else "Discount",
                                    "-${CurrencyFormatter.bdtLocalized(itemDiscountTotal + overallDiscount, languageCode)}",
                                    valueColor = ErrorRed
                                )
                            }
                            if (vatAmount > 0.001) {
                                CheckoutSummaryLine(
                                    "${if (isBn) "ভ্যাট" else "VAT"} ($vatPercent%)",
                                    CurrencyFormatter.bdtLocalized(vatAmount, languageCode)
                                )
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), thickness = 0.8.dp, color = Color(0xFFCBD5E1))
                            CheckoutSummaryLine(
                                if (isBn) "সর্বমোট বিল" else "Grand Total",
                                CurrencyFormatter.bdtLocalized(grandTotal, languageCode),
                                bold = true,
                                valueColor = PrimaryBlue
                            )
                            CheckoutSummaryLine(
                                if (isBn) "জমা" else "Paid",
                                CurrencyFormatter.bdtLocalized(paidAmount, languageCode),
                                bold = true,
                                valueColor = SuccessGreen
                            )
                            CheckoutSummaryLine(
                                if (isBn) "বাকি" else "Due",
                                CurrencyFormatter.bdtLocalized(dueAmount, languageCode),
                                bold = true,
                                valueColor = if (dueAmount > 0.01) ErrorRed else SuccessGreen
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFEEF2F6))

                // 4. Payment Method (Moved to the VERY BOTTOM below Due & Summary)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isBn) "পেমেন্ট মাধ্যম" else "Payment Method",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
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

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    } else {
        // Step 1: Search Bar (+ 3-Mode Search/Scan Popup), Product Selection, Editable Price Cart, Next Button
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    val isBn = languageCode == "bn"

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Compact Header: title + Report pill + sync + date pill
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
                                Text(
                                    text = if (isBn) "পণ্য বিক্রি" else "Sell Products",
                                    fontSize = 15.5.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    onClick = { onNavigateToSalesReport() },
                                    shape = RoundedCornerShape(50),
                                    color = PrimaryBlue,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("pos_daily_sales_report_banner")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.ReceiptLong,
                                            contentDescription = if (isBn) "বিক্রি রিপোর্ট" else "Sales Report",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (isBn) "রিপোর্ট" else "Report",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                SyncIconButton(
                                    isSyncing = state.isSyncingStock,
                                    onClick = { vm.manualSyncFromServer() },
                                    contentDescription = if (isBn) "সিঙ্ক করুন" else "Sync",
                                    testTag = "sales_sync_btn"
                                )
                                Surface(
                                    onClick = { showDatePicker = true },
                                    shape = RoundedCornerShape(9.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = androidx.compose.foundation.BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.CalendarMonth,
                                            contentDescription = t.date,
                                            tint = PrimaryBlue,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = DateUtils.displayDate(saleDateKey, languageCode),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Compact Slim Search Bar + Camera / Scan Icon Beside It
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = androidx.compose.foundation.BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = 10.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = SecondaryTextSlate,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (searchQuery.isEmpty()) {
                                            Text(
                                                text = t.searchSellHint,
                                                fontSize = 12.sp,
                                                color = SecondaryTextSlate,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        BasicTextField(
                                            value = searchQuery,
                                            onValueChange = { searchQuery = it },
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            cursorBrush = SolidColor(PrimaryBlue),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("pos_search_input")
                                        )
                                    }
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { searchQuery = "" },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                Icons.Rounded.Clear,
                                                contentDescription = t.close,
                                                tint = SecondaryTextSlate,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showSearchModePopup = true }
                                    .testTag("pos_search_mode_popup_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = PrimaryBlue.copy(alpha = 0.11f),
                                    border = androidx.compose.foundation.BorderStroke(0.9.dp, PrimaryBlue.copy(alpha = 0.30f)),
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.PhotoCamera,
                                            contentDescription = t.searchModePopupTitle,
                                            tint = PrimaryBlue,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Compact Section Header + Prominent Manual Sale Button
                item {
                    val isBn = languageCode == "bn"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, start = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn)
                                "স্টকের পণ্য (${DateUtils.localizeDigits(matchingProducts.size.toString(), languageCode)})"
                            else
                                "Stock Products (${matchingProducts.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { showQrSaleScanner = true },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.2.dp, PrimaryBlue),
                                shadowElevation = 1.dp,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pos_qr_sale_scanner_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.QrCodeScanner,
                                        contentDescription = if (isBn) "বারকোড বিক্রি" else "Barcode Sale",
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (isBn) "বারকোড বিক্রি" else "Barcode Sale",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PrimaryBlue,
                                        maxLines = 1
                                    )
                                }
                            }
                            Surface(
                                onClick = { showManualSaleDialog = true },
                                shape = RoundedCornerShape(50),
                                color = PrimaryBlue,
                                shadowElevation = 1.dp,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pos_manual_sale_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.PostAdd,
                                        contentDescription = if (isBn) "ম্যানুয়াল বিক্রি" else "Manual Sale",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (isBn) "ম্যানুয়াল বিক্রি" else "Manual Sale",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                if (matchingProducts.isEmpty()) {
                    item {
                        HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                            Text(t.noProductsYet, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    items(matchingProducts, key = { "stock_${it.id}" }) { prod ->
                        val cartItem = state.posCart.firstOrNull { it.product.id == prod.id }
                        StockProductSellRowCard(
                            product = prod,
                            cartQuantity = cartItem?.quantity ?: 0.0,
                            stockLabelText = t.stockLabel,
                            languageCode = languageCode,
                            canViewPurchasePrice = state.capabilities.canViewPurchasePrice,
                            stockMovements = state.stockMovements,
                            stockVouchers = state.stockVouchers,
                            onIncrement = { vm.addToPosCart(prod) },
                            onDecrement = {
                                if (cartItem != null) {
                                    vm.updatePosCartItem(
                                        prod.id,
                                        cartItem.quantity - 1,
                                        cartItem.unitPrice,
                                        cartItem.discountAmount,
                                        cartItem.customName
                                    )
                                }
                            }
                        )
                    }
                }

                // Compact Cart Header + Add Custom Item button
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${t.cartItemsTitle} (${DateUtils.localizeDigits(state.posCart.size.toString(), languageCode)})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 2.dp)
                        )
                        TextButton(
                            onClick = { showCustomItemDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("pos_add_custom_item_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = if (languageCode == "bn") "কাস্টম পণ্য" else "Custom Item",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue
                            )
                        }
                    }
                }

                if (state.posCart.isEmpty()) {
                    item {
                        HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                            Text(t.emptyCartHint, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    items(state.posCart.distinctBy { it.product.id }, key = { it.product.id }) { item ->
                        val initialSpec = remember(item.product.id, item.product.name, item.product.description) {
                            ProductSpecUtils.parseProductSpec(item.product)
                        }
                        var editingName by remember(item.product.id) { mutableStateOf(item.customName) }
                        var editingColor by remember(item.product.id) { mutableStateOf(initialSpec.color) }
                        val cartColorSwatches = remember(editingColor) { parseProductColors(editingColor) }
                        var editingRam by remember(item.product.id) { mutableStateOf(initialSpec.ram) }
                        var editingRom by remember(item.product.id) { mutableStateOf(initialSpec.rom) }
                        var editingPrice by remember(item.product.id) { mutableStateOf(item.unitPrice.toString()) }
                        var editingPurchasePrice by remember(item.product.id) {
                            mutableStateOf(
                                item.purchasePrice.takeIf { it > 0.0 }?.let {
                                    if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                                }.orEmpty()
                            )
                        }
                        var editingDisc by remember(item.product.id) { mutableStateOf(item.discountAmount.toString()) }
                        var showCostEye by remember(item.product.id) { mutableStateOf(false) }

                        val itemNeedsRamRom = ProductSpecUtils.isRamRomCategory(
                            item.product.categoryName,
                            editingName.ifBlank { item.product.name }
                        )
                        val isBn = languageCode == "bn"

                        fun syncSpecIntoCartName(
                            baseInput: String = ProductSpecUtils.stripSpecSuffix(editingName),
                            colorVal: String = editingColor,
                            ramVal: String = editingRam,
                            romVal: String = editingRom
                        ) {
                            val needsMem = ProductSpecUtils.isRamRomCategory(item.product.categoryName, baseInput.ifBlank { item.product.name })
                            val formatted = ProductSpecUtils.formatLineNameWithSpecs(
                                baseName = baseInput.ifBlank { item.product.name },
                                color = colorVal,
                                ram = ramVal,
                                rom = romVal,
                                includeRamRom = needsMem
                            )
                            editingName = formatted
                            vm.updatePosCartItem(item.product.id, item.quantity, item.unitPrice, item.discountAmount, formatted)
                        }

                        HisabNexaCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = Color(0xFFF3F8FF),
                            borderColor = PrimaryBlue.copy(alpha = 0.25f)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!item.product.imageUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = item.product.imageUrl,
                                        contentDescription = item.product.name,
                                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    val cartCleanTitle = remember(item.customName, item.product.name) {
                                        ProductSpecUtils.stripSpecSuffix(item.customName.ifBlank { item.product.name })
                                    }
                                    val cartRamRomLine = remember(editingRam, editingRom, isBn) {
                                        ProductSpecUtils.ramRomDisplayLine(
                                            initialSpec.copy(ram = editingRam, rom = editingRom),
                                            isBn
                                        )
                                    }
                                    Text(
                                        cartCleanTitle,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    if (cartRamRomLine.isNotBlank()) {
                                        Text(
                                            text = cartRamRomLine,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PrimaryBlue,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val cartEffectiveStock = remember(initialSpec, item.product.id, item.product.stockQuantity, state.stockMovements, state.stockVouchers) {
                                        ProductSpecUtils.resolveColorStockForProduct(item.product, initialSpec, state.stockMovements, state.stockVouchers)
                                    }
                                    if (cartColorSwatches.isNotEmpty() || cartEffectiveStock.isNotEmpty()) {
                                        ProductColorSwatchStrip(
                                            colors = (cartColorSwatches + cartEffectiveStock.keys.toList())
                                                .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) },
                                            colorStock = cartEffectiveStock,
                                            isBn = isBn,
                                            modifier = Modifier.padding(vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        "${t.sellPriceLabel}: ${CurrencyFormatter.bdt(item.product.sellingPrice)} / ${item.product.unit}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    // Purchase price hidden behind Eye icon for authorized users only
                                    if (state.capabilities.canViewPurchasePrice) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .clickable { showCostEye = !showCostEye }
                                        ) {
                                            Text(
                                                text = if (showCostEye) {
                                                    "${t.costLabel}: ${CurrencyFormatter.bdt(item.purchasePrice)}"
                                                } else {
                                                    "${t.costLabel}: •••••"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (showCostEye) PrimaryBlue else SecondaryTextSlate,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Icon(
                                                imageVector = if (showCostEye) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = t.purchasePriceHiddenHint,
                                                tint = PrimaryBlue,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { vm.updatePosCartItem(item.product.id, item.quantity - 1, item.unitPrice, item.discountAmount, editingName) }) {
                                        Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = null)
                                    }
                                    Text("${item.quantity}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                    IconButton(onClick = { vm.updatePosCartItem(item.product.id, item.quantity + 1, item.unitPrice, item.discountAmount, editingName) }) {
                                        Icon(Icons.Rounded.AddCircleOutline, contentDescription = null)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = editingName,
                                onValueChange = {
                                    editingName = it
                                    vm.updatePosCartItem(item.product.id, item.quantity, item.unitPrice, item.discountAmount, it)
                                },
                                label = { Text(t.editItemNameLabel) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("cart_edit_name_${item.product.id}")
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = editingColor,
                                    onValueChange = {
                                        editingColor = it
                                        syncSpecIntoCartName(colorVal = it)
                                    },
                                    label = { Text(if (isBn) "কালার" else "Color") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("cart_edit_color_${item.product.id}")
                                )
                                if (itemNeedsRamRom) {
                                    OutlinedTextField(
                                        value = editingRam,
                                        onValueChange = {
                                            editingRam = it
                                            syncSpecIntoCartName(ramVal = it)
                                        },
                                        label = { Text("RAM") },
                                        placeholder = { Text("8GB") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.75f).testTag("cart_edit_ram_${item.product.id}")
                                    )
                                    OutlinedTextField(
                                        value = editingRom,
                                        onValueChange = {
                                            editingRom = it
                                            syncSpecIntoCartName(romVal = it)
                                        },
                                        label = { Text("ROM") },
                                        placeholder = { Text("128GB") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.75f).testTag("cart_edit_rom_${item.product.id}")
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (state.capabilities.canEditSalePrice || item.product.id.startsWith("local-custom-")) {
                                    OutlinedTextField(
                                        value = editingPrice,
                                        onValueChange = {
                                            editingPrice = it
                                            val p = CurrencyFormatter.parseAmount(it)
                                            if (p != null && p >= 0) {
                                                vm.updatePosCartItem(item.product.id, item.quantity, p, item.discountAmount, editingName)
                                            }
                                        },
                                        label = { Text(t.customSellingPrice) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("cart_edit_price_${item.product.id}")
                                    )
                                } else {
                                    Text(CurrencyFormatter.bdt(item.unitPrice), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedTextField(
                                    value = editingDisc,
                                    onValueChange = {
                                        editingDisc = it
                                        val d = CurrencyFormatter.parseAmount(it) ?: 0.0
                                        vm.updatePosCartItem(item.product.id, item.quantity, item.unitPrice, d, editingName)
                                    },
                                    label = { Text(t.itemDiscount) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(0.9f)
                                )
                                Text(
                                    CurrencyFormatter.bdt(item.lineTotal),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PrimaryBlue,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            if (state.capabilities.canViewPurchasePrice || item.product.id.startsWith("local-custom-")) {
                                Spacer(modifier = Modifier.height(6.dp))
                                val lineProfit = item.lineProfit
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = editingPurchasePrice,
                                        onValueChange = {
                                            editingPurchasePrice = it
                                            val cost = if (it.isBlank()) 0.0 else CurrencyFormatter.parseAmount(it)
                                            if (cost != null && cost >= 0.0) {
                                                vm.updatePosCartItem(
                                                    productId = item.product.id,
                                                    quantity = item.quantity,
                                                    unitPrice = item.unitPrice,
                                                    discount = item.discountAmount,
                                                    customName = editingName,
                                                    purchasePrice = cost
                                                )
                                            }
                                        },
                                        label = { Text(t.purchasePriceLabel) },
                                        placeholder = { Text("0") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("cart_edit_purchase_price_${item.product.id}")
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = (if (lineProfit >= 0.0) SuccessGreen else ErrorRed).copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            text = if (lineProfit >= 0.0) {
                                                "${if (isBn) "লাভ" else "Profit"}: ${CurrencyFormatter.bdt(lineProfit)}"
                                            } else {
                                                "${if (isBn) "লস" else "Loss"}: ${CurrencyFormatter.bdt(kotlin.math.abs(lineProfit))}"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (lineProfit >= 0.0) SuccessGreen else ErrorRed,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Floating Rounded Theme-Colored Bottom Cart Bar — appears smoothly only when cart has items
            AnimatedVisibility(
                visible = state.posCart.isNotEmpty(),
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 2.dp)
            ) {
                val cartItemCount = state.posCart.sumOf {
                    if (it.quantity % 1.0 == 0.0) it.quantity.toInt() else 1
                }
                val nextButtonBg = androidx.compose.ui.graphics.lerp(
                    PrimaryBlue,
                    Color(0xFF0F172A),
                    0.72f
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 8.dp,
                    color = PrimaryBlue,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = t.grandTotalLabel,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                if (cartItemCount > 0) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color.White.copy(alpha = 0.20f)
                                    ) {
                                        Text(
                                            text = if (languageCode == "bn") "${DateUtils.localizeDigits(cartItemCount.toString(), languageCode)}টি" else "$cartItemCount pcs",
                                            fontSize = 10.sp,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = CurrencyFormatter.bdtLocalized(grandTotal, languageCode),
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val nextEnabled = state.posCart.isNotEmpty()
                        Button(
                            onClick = { isCheckoutStep = true },
                            enabled = nextEnabled,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = nextButtonBg,
                                contentColor = Color.White,
                                disabledContainerColor = Color.White.copy(alpha = 0.20f),
                                disabledContentColor = Color.White.copy(alpha = 0.60f)
                            ),
                            border = if (nextEnabled) BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)) else null,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("pos_next_button")
                        ) {
                            Text(
                                text = t.next,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            }
        }
    }

    // 3-Option Search Mode Popup (Camera Photo Search, Barcode Search, QR Code Search)
    if (showSearchModePopup) {
        AlertDialog(
            onDismissRequest = { showSearchModePopup = false },
            title = { Text(t.searchModePopupTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchModeOptionCard(
                        title = t.cameraSearchOption,
                        subtitle = t.cameraSearchDesc,
                        icon = Icons.Rounded.PhotoCamera,
                        accent = RoyalBlue,
                        onClick = {
                            showSearchModePopup = false
                            showCameraPhotoSearch = true
                        },
                        testTag = "search_mode_camera_photo"
                    )
                    SearchModeOptionCard(
                        title = t.barcodeSearchOption,
                        subtitle = t.barcodeSearchDesc,
                        icon = Icons.Rounded.QrCodeScanner,
                        accent = PrimaryBlue,
                        onClick = {
                            showSearchModePopup = false
                            activeScannerMode = "barcode"
                        },
                        testTag = "search_mode_barcode"
                    )
                    SearchModeOptionCard(
                        title = t.qrSearchOption,
                        subtitle = t.qrSearchDesc,
                        icon = Icons.Rounded.QrCode2,
                        accent = PurpleAccent,
                        onClick = {
                            showSearchModePopup = false
                            activeScannerMode = "qr"
                        },
                        testTag = "search_mode_qr"
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSearchModePopup = false }) { Text(t.close) }
            }
        )
    }

    // Visual Camera Photo Search against Database Products
    if (showCameraPhotoSearch) {
        CameraPhotoSearchDialog(
            products = state.products,
            languageCode = languageCode,
            onProductSelected = { matched ->
                vm.addToPosCart(matched)
            },
            onDismiss = { showCameraPhotoSearch = false }
        )
    }

    // Barcode or QR Camera Scanner
    activeScannerMode?.let { mode ->
        BarcodeScannerDialog(
            languageCode = languageCode,
            scanMode = mode,
            onCodeScanned = { code ->
                val hit = state.products.firstOrNull {
                    it.sku != com.example.data.repository.HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU && (
                        it.barcode.equals(code, true) ||
                            it.qrCode.equals(code, true) ||
                            it.sku.equals(code, true) ||
                            it.id.equals(code, true) ||
                            ProductSpecUtils.parseSpec(it.description).imei
                                .split(",", ";", "\n", " ")
                                .any { im -> im.isNotBlank() && im.trim().equals(code, true) }
                        )
                }
                if (hit != null) {
                    vm.addToPosCart(hit)
                } else {
                    searchQuery = code
                }
                activeScannerMode = null
            },
            onDismiss = { activeScannerMode = null }
        )
    }

    // Continuous Full-Screen QR Code Sale Scanner
    if (showQrSaleScanner) {
        val liveCartCount = state.posCart.sumOf {
            if (it.quantity % 1.0 == 0.0) it.quantity.toInt() else 1
        }
        ContinuousQrSaleScannerDialog(
            products = state.products,
            cartItems = state.posCart,
            cartItemCount = liveCartCount,
            cartTotalAmount = grandTotal,
            languageCode = languageCode,
            onProductScanned = { product -> vm.addToPosCart(product) },
            onUpdateItemQty = { prodId, newQty ->
                val item = state.posCart.firstOrNull { it.product.id == prodId }
                if (item != null) {
                    vm.updatePosCartItem(
                        productId = prodId,
                        quantity = newQty,
                        unitPrice = item.unitPrice,
                        discount = item.discountAmount
                    )
                }
            },
            onRemoveItem = { prodId ->
                vm.updatePosCartItem(
                    productId = prodId,
                    quantity = 0.0,
                    unitPrice = 0.0,
                    discount = 0.0
                )
            },
            onProceedToCheckout = {
                showQrSaleScanner = false
                if (state.posCart.isNotEmpty()) {
                    isCheckoutStep = true
                }
            },
            onDismiss = { showQrSaleScanner = false }
        )
    }

    // Saved Customer Picker
    if (showCustomerPicker) {
        AlertDialog(
            onDismissRequest = { showCustomerPicker = false },
            title = { Text(t.customers, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    item {
                        TextButton(onClick = {
                            vm.selectPosCustomer(null)
                            showCustomerPicker = false
                        }) { Text(t.walkInCustomer) }
                    }
                    items(state.customers.distinctBy { it.id }, key = { it.id }) { c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    vm.selectPosCustomer(c)
                                    showCustomerPicker = false
                                }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(c.name, fontWeight = FontWeight.SemiBold)
                            Text(c.phone, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCustomerPicker = false }) { Text(t.close) } }
        )
    }

    if (showDatePicker) {
        BusinessDatePickerDialog(
            initialDateKey = saleDateKey,
            confirmLabel = t.done,
            cancelLabel = t.cancel,
            onDateSelected = { saleDateKey = it },
            onDismiss = { showDatePicker = false }
        )
    }

    if (showCustomItemDialog) {
        var customCatKey by remember { mutableStateOf("Mobile") }
        var customName by remember { mutableStateOf("") }
        var customColor by remember { mutableStateOf("") }
        var customRam by remember { mutableStateOf("") }
        var customRom by remember { mutableStateOf("") }
        var customQty by remember { mutableStateOf("1") }
        var customPrice by remember { mutableStateOf("") }
        var customPurchasePrice by remember { mutableStateOf("") }
        val isBn = languageCode == "bn"
        val customNeedsRamRom = ProductSpecUtils.isRamRomCategory(customCatKey, customName)
        AlertDialog(
            onDismissRequest = { showCustomItemDialog = false },
            title = {
                Text(
                    if (isBn) "কার্টে কাস্টম পণ্য যোগ করুন" else "Add Custom Item to Bill",
                    fontWeight = FontWeight.ExtraBold,
                    color = PrimaryBlue
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).imePadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Mobile", "Laptop", "Computer", "TV", "Other").forEach { catKey ->
                            val label = ElectronicsCatalog.categories.firstOrNull { it.key == catKey }?.label(languageCode) ?: catKey
                            FilterChip(
                                selected = customCatKey == catKey,
                                onClick = {
                                    customCatKey = catKey
                                    if (!ProductSpecUtils.isRamRomCategory(catKey)) {
                                        customRam = ""
                                        customRom = ""
                                    }
                                },
                                label = { Text(label, fontWeight = FontWeight.SemiBold) },
                                colors = hisabBlueChipColors()
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text(if (isBn) "পণ্যের নাম *" else "Item Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = customColor,
                        onValueChange = { customColor = it },
                        label = { Text(if (isBn) "কালার" else "Color") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (customNeedsRamRom) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customRam,
                                onValueChange = { customRam = it },
                                label = { Text("RAM") },
                                placeholder = { Text("8GB") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = customRom,
                                onValueChange = { customRom = it },
                                label = { Text("ROM") },
                                placeholder = { Text("128GB") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customQty,
                            onValueChange = { customQty = it },
                            label = { Text(if (isBn) "সংখ্যা" else "Qty") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(0.4f)
                        )
                        OutlinedTextField(
                            value = customPrice,
                            onValueChange = { customPrice = it },
                            label = { Text(if (isBn) "বিক্রয় দাম (৳) *" else "Sell Price (৳) *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(0.6f)
                        )
                    }
                    OutlinedTextField(
                        value = customPurchasePrice,
                        onValueChange = { customPurchasePrice = it },
                        label = { Text(t.purchasePriceLabel) },
                        placeholder = { Text("0") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("pos_custom_purchase_price_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val qtyVal = (CurrencyFormatter.parseAmount(customQty) ?: 1.0).coerceAtLeast(1.0)
                        val priceVal = CurrencyFormatter.parseAmount(customPrice) ?: 0.0
                        val costVal = (CurrencyFormatter.parseAmount(customPurchasePrice) ?: 0.0).coerceAtLeast(0.0)
                        if (customName.isNotBlank() && priceVal > 0.0) {
                            val finalCustomName = ProductSpecUtils.formatLineNameWithSpecs(
                                baseName = customName.trim(),
                                color = customColor,
                                ram = customRam,
                                rom = customRom,
                                includeRamRom = customNeedsRamRom
                            )
                            vm.addCustomToPosCart(finalCustomName, qtyVal, priceVal, costVal)
                            showCustomItemDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White)
                ) {
                    Text(t.save, fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCustomItemDialog = false }) { Text(t.cancel) }
            }
        )
    }

    if (showManualSaleDialog) {
        ManualSaleDialog(
            customers = state.customers,
            defaultDateKey = saleDateKey,
            languageCode = languageCode,
            onSubmit = { category, prodName, color, ram, rom, qty, buyPrice, sellPrice, imeis, cust, custName, custPhone, discountAmt, vatPct, paidAmt, method, dateKey ->
                val created = vm.submitFullManualSale(
                    category = category,
                    productName = prodName,
                    color = color,
                    ram = ram,
                    rom = rom,
                    quantity = qty,
                    purchasePrice = buyPrice,
                    sellingPrice = sellPrice,
                    imeis = imeis,
                    customer = cust,
                    customerName = custName,
                    customerPhone = custPhone,
                    discountAmount = discountAmt,
                    vatPercent = vatPct,
                    paidAmount = paidAmt,
                    paymentMethod = method,
                    saleDateKey = dateKey
                )
                showManualSaleDialog = false
                if (created != null) {
                    generatedInvoiceDialog = created
                }
            },
            onDismiss = { showManualSaleDialog = false }
        )
    }

    // Immediate Full-Screen Branded Shop Invoice PDF Modal after Sale Completion (WhatsApp, Share PDF, Print)
    generatedInvoiceDialog?.let { inv ->
        FullScreenInvoiceDialog(
            invoice = inv,
            languageCode = languageCode,
            fallbackLogoUrl = state.activeBusiness?.logoUrl,
            products = state.products,
            onDismiss = { generatedInvoiceDialog = null }
        )
    }
}

@Composable
private fun SearchModeOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.08f)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = accent)
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold)
        Text(value, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold, color = if (bold) PrimaryBlue else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun PurchasesScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn"
) {
    val t = L10n.of(languageCode)
    if (!state.capabilities.canManagePurchases) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            HisabNexaCard {
                Text(
                    if (languageCode == "bn") "অনুমতি সীমাবদ্ধ" else "Restricted Access",
                    fontWeight = FontWeight.Bold,
                    color = ErrorRed
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    if (languageCode == "bn") "ক্রয় মূল্য দেখা বা নতুন ক্রয় করার অনুমতি আপনার রোলের জন্য নির্ধারিত নেই।"
                    else "Your role does not have permission to view purchase prices or create supplier purchases."
                )
            }
        }
        return
    }

    var selectedSupplier by remember { mutableStateOf(state.suppliers.firstOrNull()) }
    LaunchedEffect(state.suppliers) {
        if (selectedSupplier == null && state.suppliers.isNotEmpty()) {
            selectedSupplier = state.suppliers.firstOrNull()
        }
    }
    var showSupPicker by remember { mutableStateOf(false) }
    var discountText by remember { mutableStateOf("0") }
    var paidText by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("cash") }

    val subtotal = state.purchaseCart.sumOf { it.lineTotal }
    val disc = CurrencyFormatter.parseAmount(discountText) ?: 0.0
    val grandTotal = (subtotal - disc).coerceAtLeast(0.0)
    val paid = if (paidText.isBlank()) grandTotal else (CurrencyFormatter.parseAmount(paidText) ?: grandTotal)

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(t.purchases, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        item {
            HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(t.suppliers, style = MaterialTheme.typography.labelMedium)
                        Text(selectedSupplier?.name ?: t.suppliers, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = { showSupPicker = true }) { Text(t.selectSavedCustomer) }
                }
            }
        }
        item {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                state.products.take(15).forEach { prod ->
                    HisabNexaCard(modifier = Modifier.width(160.dp), onClick = { vm.addToPurchaseCart(prod) }) {
                        Text(prod.name, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text("${t.costLabel}: ${CurrencyFormatter.bdt(prod.purchasePrice ?: 0.0)}", color = PrimaryBlue)
                    }
                }
            }
        }
        items(state.purchaseCart.distinctBy { it.product.id }, key = { it.product.id }) { item ->
            var qtyText by remember(item.product.id) { mutableStateOf(item.quantity.toString()) }
            var costText by remember(item.product.id) { mutableStateOf(item.purchasePrice.toString()) }
            HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                Text(item.product.name, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = {
                            qtyText = it
                            val q = CurrencyFormatter.parseAmount(it) ?: 0.0
                            vm.updatePurchaseCartItem(item.product.id, q, item.purchasePrice)
                        },
                        label = { Text(t.stockQtyLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = costText,
                        onValueChange = {
                            costText = it
                            val c = CurrencyFormatter.parseAmount(it) ?: 0.0
                            vm.updatePurchaseCartItem(item.product.id, item.quantity, c)
                        },
                        label = { Text(t.purchasePriceLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    Text(CurrencyFormatter.bdt(item.lineTotal), fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = discountText, onValueChange = { discountText = it }, label = { Text(t.discountLabel) }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(value = paidText, onValueChange = { paidText = it }, label = { Text("${t.paid} (${CurrencyFormatter.bdt(grandTotal)})") }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("cash", "bkash", "nagad", "rocket", "bank").forEach { m ->
                        PaymentMethodSelectChip(
                            method = m,
                            selected = method == m,
                            isBn = languageCode == "bn",
                            onClick = { method = m }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                GradientPrimaryButton(
                    text = t.addPurchase,
                    onClick = { vm.completePurchase(selectedSupplier, disc, paid, method, "") },
                    enabled = state.purchaseCart.isNotEmpty() && !state.isBusy,
                    icon = Icons.Rounded.LocalShipping,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item {
            SectionHeader("${t.purchases} (${state.purchases.size})")
        }
        items(state.purchases.distinctBy { it.id }, key = { it.id }) { pur ->
            HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(pur.purchaseNumber, fontWeight = FontWeight.Bold)
                        Text("${pur.supplierName} • ${DateUtils.shortDate(pur.createdAt)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(CurrencyFormatter.bdt(pur.grandTotal), fontWeight = FontWeight.Bold, color = PrimaryBlue)
                        Text("${t.due}: ${CurrencyFormatter.bdt(pur.dueAmount)}", style = MaterialTheme.typography.bodySmall, color = if (pur.dueAmount > 0) ErrorRed else SuccessGreen)
                    }
                }
            }
        }
    }

    if (showSupPicker) {
        AlertDialog(
            onDismissRequest = { showSupPicker = false },
            title = { Text(t.suppliers) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                    items(state.suppliers.distinctBy { it.id }, key = { it.id }) { sup ->
                        TextButton(onClick = { selectedSupplier = sup; showSupPicker = false }) {
                            Text("${sup.name} (${sup.phone})")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSupPicker = false }) { Text(t.close) } }
        )
    }
}

@Composable
private fun CheckoutSummaryLine(
    label: String,
    value: String,
    bold: Boolean = false,
    valueColor: Color = DeepNavy
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = if (bold) 14.sp else 13.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = if (bold) DeepNavy else SecondaryTextSlate
        )
        Text(
            text = value,
            fontSize = if (bold) 14.5.sp else 13.sp,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}
