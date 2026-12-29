package com.example.ui.screens.inventory

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.core.export.ExportShareHelper
import com.example.core.model.ProductDto
import com.example.core.util.BarcodeQrGenerator
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.ElectronicsCatalog
import com.example.core.util.L10n
import com.example.core.util.ProductSpecUtils
import com.example.core.util.StockSyncUtils
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel
import java.util.UUID
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProductsScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn",
    onOpenStockReport: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    var query by remember { mutableStateOf("") }
    var selectedCategoryFilter by remember { mutableStateOf("All") }
    var selectedBrandFilter by remember { mutableStateOf("All") }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var showBrandMenu by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showSearchPickerPopup by remember { mutableStateOf(false) }
    var showPhotoSearchDialog by remember { mutableStateOf(false) }
    var showCodeSearchScanner by remember { mutableStateOf(false) }
    var inspectCodesProduct by remember { mutableStateOf<ProductDto?>(null) }
    var detailTarget by remember { mutableStateOf<ProductDto?>(null) }
    var editTarget by remember { mutableStateOf<ProductDto?>(null) }
    var deleteTarget by remember { mutableStateOf<ProductDto?>(null) }
    var lastHandledTrigger by remember { mutableIntStateOf(state.openAddProductTrigger) }

    LaunchedEffect(state.openAddProductTrigger) {
        if (state.openAddProductTrigger > lastHandledTrigger) {
            lastHandledTrigger = state.openAddProductTrigger
            showAddDialog = true
        }
    }

    val categoryFiltered = remember(state.products, selectedCategoryFilter) {
        if (selectedCategoryFilter == "All") {
            state.products
        } else {
            state.products.filter {
                resolveEffectiveCategoryKey(it.categoryName, it.name, it.description)
                    .equals(selectedCategoryFilter, ignoreCase = true)
            }
        }
    }

    val availableBrandsInCat = remember(categoryFiltered) {
        categoryFiltered
            .mapNotNull { prod ->
                ElectronicsCatalog.inferBrandFromProductName(prod.name, prod.description).takeIf { it.isNotBlank() }
            }
            .distinct()
            .sorted()
    }

    LaunchedEffect(selectedCategoryFilter) {
        if (selectedBrandFilter != "All" && selectedBrandFilter !in availableBrandsInCat) {
            selectedBrandFilter = "All"
        }
    }

    val filtered = remember(categoryFiltered, selectedBrandFilter, query) {
        ProductSpecUtils.sortProductsNewestFirst(
            categoryFiltered.filter { prod ->
                val brandOk = selectedBrandFilter == "All" ||
                    ElectronicsCatalog.inferBrandFromProductName(prod.name, prod.description).equals(selectedBrandFilter, true) ||
                    prod.name.contains(selectedBrandFilter, true)
                val queryOk = query.isBlank() ||
                    prod.name.contains(query, true) ||
                    prod.sku.contains(query, true) ||
                    prod.barcode.contains(query, true) ||
                    prod.qrCode.contains(query, true) ||
                    prod.categoryName.contains(query, true) ||
                    resolveDisplayCategoryName(prod.categoryName, prod.name, prod.description, isBn).contains(query, true) ||
                    resolveEffectiveCategoryKey(prod.categoryName, prod.name, prod.description).contains(query, true) ||
                    prod.description.contains(query, true)
                brandOk && queryOk
            }
        ).distinctBy { it.id }
    }

    val totalUnitsInView = remember(filtered) { filtered.sumOf { it.stockQuantity.coerceAtLeast(0.0) } }
    val latestVoucherCostByProdId = remember(state.stockVouchers, state.deletedVoucherIds) {
        StockSyncUtils.latestVoucherUnitCostByProduct(
            stockVouchers = state.stockVouchers,
            deletedVoucherIds = state.deletedVoucherIds
        )
    }
    val totalStockValueInView = remember(filtered, state.capabilities.canViewPurchasePrice, latestVoucherCostByProdId) {
        filtered.sumOf { prod ->
            val unitVal = if (state.capabilities.canViewPurchasePrice) {
                prod.purchasePrice?.takeIf { it > 0.0 }
                    ?: latestVoucherCostByProdId[prod.id]
                    ?: 0.0
            } else {
                prod.sellingPrice
            }
            (prod.stockQuantity.coerceAtLeast(0.0) * unitVal).coerceAtLeast(0.0)
        }
    }

    val listState = rememberLazyListState()
    var visibleCount by remember(selectedCategoryFilter, selectedBrandFilter, query) { mutableIntStateOf(30) }
    val pagedProducts = remember(filtered, visibleCount) {
        filtered.take(visibleCount)
    }
    val hasMoreLocalProducts = filtered.size > visibleCount
    val shouldLoadMoreProducts by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMoreProducts, hasMoreLocalProducts, state.hasMoreProducts, state.isLoadingMoreProducts) {
        if (shouldLoadMoreProducts) {
            if (hasMoreLocalProducts) {
                visibleCount += 30
            } else if (state.hasMoreProducts && !state.isLoadingMoreProducts) {
                vm.loadMoreProducts()
            }
        }
    }

    val categoryCounts = remember(state.products) {
        state.products.groupingBy {
            resolveEffectiveCategoryKey(it.categoryName, it.name, it.description).lowercase()
        }.eachCount()
    }
    val brandCounts = remember(categoryFiltered, availableBrandsInCat) {
        availableBrandsInCat.associateWith { brandName ->
            categoryFiltered.count {
                ElectronicsCatalog.inferBrandFromProductName(it.name, it.description).equals(brandName, true) ||
                    it.name.contains(brandName, true)
            }
        }
    }
    val selectedCategoryLabel = remember(selectedCategoryFilter, state.products.size, categoryCounts, languageCode) {
        if (selectedCategoryFilter == "All") {
            "${t.all} (${state.products.size})"
        } else {
            val matched = ElectronicsCatalog.categories.firstOrNull { it.key.equals(selectedCategoryFilter, true) }
            val count = categoryCounts[selectedCategoryFilter.lowercase()] ?: 0
            val base = matched?.label(languageCode) ?: selectedCategoryFilter
            if (count > 0) "$base ($count)" else base
        }
    }
    val selectedBrandLabel = remember(selectedBrandFilter, brandCounts, t.allBrands) {
        if (selectedBrandFilter == "All") {
            t.allBrands
        } else {
            val count = brandCounts[selectedBrandFilter] ?: 0
            if (count > 0) "$selectedBrandFilter ($count)" else selectedBrandFilter
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Compact scrolling title header
        item(key = "products_title_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 0.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${t.products} (${state.products.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SyncIconButton(
                        isSyncing = state.isSyncingStock,
                        onClick = { vm.manualSyncFromServer() },
                        contentDescription = if (isBn) "সিঙ্ক করুন" else "Sync",
                        testTag = "products_sync_btn"
                    )
                    IconButton(
                        onClick = {
                            scope.launch {
                                runCatching {
                                    val csv = ExportShareHelper.generateCsvFile(
                                        context,
                                        "hisabnexa_products.csv",
                                        "Name,Category,SKU,Barcode,SellingPrice,Stock,Unit",
                                        state.products.map { "${it.name},${it.categoryName},${it.sku},${it.barcode},${it.sellingPrice},${it.stockQuantity},${it.unit}" }
                                    )
                                    ExportShareHelper.shareFile(context, csv, "text/csv", "Export Products CSV")
                                }.onFailure {
                                    android.widget.Toast.makeText(
                                        context,
                                        if (isBn) "CSV এক্সপোর্ট ব্যর্থ হয়েছে" else "Failed to export CSV",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        modifier = Modifier.testTag("products_csv_btn")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, BorderLight, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = "CSV",
                                tint = PrimaryBlue,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = { showAddDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        color = PrimaryBlue,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(34.dp)
                            .testTag("add_product_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text(
                                text = t.addProduct,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // Pinned Search Bar + Compact Camera Icon + Side-by-Side Category ("সব") & Brand Dropdowns
        stickyHeader(key = "products_pinned_controls") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Row 1: Compact Search Bar + Compact Camera Icon
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, BorderLight),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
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
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (query.isEmpty()) {
                                            Text(
                                                text = t.searchProductsHint,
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
                                                .testTag("products_search_input")
                                        )
                                    }
                                    if (query.isNotEmpty()) {
                                        IconButton(
                                            onClick = { query = "" },
                                            modifier = Modifier.testTag("products_search_clear_btn")
                                        ) {
                                            Icon(
                                                Icons.Rounded.Clear,
                                                contentDescription = t.close,
                                                tint = SecondaryTextSlate,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            IconButton(
                                onClick = { showSearchPickerPopup = true },
                                modifier = Modifier.testTag("products_camera_scan_btn")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(PrimaryBlue.copy(alpha = 0.11f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.PhotoCamera,
                                        contentDescription = t.cameraSearchOption,
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }

                        // Row 2: Side-by-Side Category ("সব") & Brand Dropdown Selectors
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Left: Category ("সব") Scrollable Check Menu
                            Box(modifier = Modifier.weight(1f)) {
                                val catActive = selectedCategoryFilter != "All"
                                Surface(
                                    onClick = { showCategoryMenu = true },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (catActive) PrimaryBlue.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = if (catActive) 1.2.dp else 1.dp,
                                        color = if (catActive) PrimaryBlue else BorderLight
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .height(38.dp)
                                        .testTag("products_category_dropdown_btn")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Category,
                                            contentDescription = null,
                                            tint = if (catActive) PrimaryBlue else SecondaryTextSlate,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = selectedCategoryLabel,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (catActive) PrimaryBlue else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = if (catActive) PrimaryBlue else SecondaryTextSlate,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showCategoryMenu,
                                    onDismissRequest = { showCategoryMenu = false },
                                    modifier = Modifier
                                        .widthIn(min = 210.dp)
                                        .heightIn(max = 320.dp)
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${t.all} (${state.products.size})",
                                                fontSize = 13.sp,
                                                fontWeight = if (selectedCategoryFilter == "All") FontWeight.ExtraBold else FontWeight.SemiBold,
                                                color = if (selectedCategoryFilter == "All") PrimaryBlue else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        trailingIcon = {
                                            if (selectedCategoryFilter == "All") {
                                                Icon(Icons.Rounded.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                            }
                                        },
                                        onClick = {
                                            selectedCategoryFilter = "All"
                                            showCategoryMenu = false
                                        }
                                    )
                                    HorizontalDivider(color = BorderLight.copy(alpha = 0.7f))
                                    ElectronicsCatalog.categories.forEach { cat ->
                                        val count = categoryCounts[cat.key.lowercase()] ?: 0
                                        val isSelected = selectedCategoryFilter.equals(cat.key, true)
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (count > 0) "${cat.label(languageCode)} ($count)" else cat.label(languageCode),
                                                    fontSize = 13.sp,
                                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                                    color = if (isSelected) PrimaryBlue else MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            trailingIcon = {
                                                if (isSelected) {
                                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                                }
                                            },
                                            onClick = {
                                                selectedCategoryFilter = cat.key
                                                showCategoryMenu = false
                                            }
                                        )
                                    }
                                }
                            }

                            // Right: Brand Selector Scrollable Check Menu
                            Box(modifier = Modifier.weight(1f)) {
                                val brandActive = selectedBrandFilter != "All"
                                Surface(
                                    onClick = { showBrandMenu = true },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (brandActive) PrimaryBlue.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = if (brandActive) 1.2.dp else 1.dp,
                                        color = if (brandActive) PrimaryBlue else BorderLight
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .height(38.dp)
                                        .testTag("products_brand_dropdown_btn")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.LocalOffer,
                                            contentDescription = null,
                                            tint = if (brandActive) PrimaryBlue else SecondaryTextSlate,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = selectedBrandLabel,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (brandActive) PrimaryBlue else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = if (brandActive) PrimaryBlue else SecondaryTextSlate,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showBrandMenu,
                                    onDismissRequest = { showBrandMenu = false },
                                    modifier = Modifier
                                        .widthIn(min = 200.dp)
                                        .heightIn(max = 320.dp)
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = t.allBrands,
                                                fontSize = 13.sp,
                                                fontWeight = if (selectedBrandFilter == "All") FontWeight.ExtraBold else FontWeight.SemiBold,
                                                color = if (selectedBrandFilter == "All") PrimaryBlue else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        trailingIcon = {
                                            if (selectedBrandFilter == "All") {
                                                Icon(Icons.Rounded.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                            }
                                        },
                                        onClick = {
                                            selectedBrandFilter = "All"
                                            showBrandMenu = false
                                        }
                                    )
                                    if (availableBrandsInCat.isEmpty()) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (isBn) "কোনো ব্র্যান্ড পাওয়া যায়নি" else "No brands found",
                                                    fontSize = 12.sp,
                                                    color = SecondaryTextSlate
                                                )
                                            },
                                            enabled = false,
                                            onClick = {}
                                        )
                                    } else {
                                        HorizontalDivider(color = BorderLight.copy(alpha = 0.7f))
                                        availableBrandsInCat.forEach { brandName ->
                                            val bCount = brandCounts[brandName] ?: 0
                                            val isSelected = selectedBrandFilter.equals(brandName, true)
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = "$brandName ($bCount)",
                                                        fontSize = 13.sp,
                                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                                        color = if (isSelected) PrimaryBlue else MaterialTheme.colorScheme.onSurface
                                                    )
                                                },
                                                trailingIcon = {
                                                    if (isSelected) {
                                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                                    }
                                                },
                                                onClick = {
                                                    selectedBrandFilter = brandName
                                                    showBrandMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.8.dp, color = BorderLight.copy(alpha = 0.8f))
                }
            }
        }

        // Compact Category/Brand Stock Summary Strip (scrolls below pinned Search & Filters)
        item(key = "products_stock_summary_item") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenStockReport() }
                    .testTag("products_stock_summary_strip"),
                shape = RoundedCornerShape(10.dp),
                color = PrimaryBlue.copy(alpha = 0.08f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${filtered.size} ${t.products} • ${totalUnitsInView.toInt()} ${t.unitLabel}",
                            fontSize = 11.5.sp,
                            color = PrimaryBlue.copy(alpha = 0.9f),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "•",
                            fontSize = 11.sp,
                            color = PrimaryBlue.copy(alpha = 0.5f)
                        )
                        Text(
                            text = CurrencyFormatter.bdt(totalStockValueInView),
                            fontSize = 12.5.sp,
                            color = PrimaryBlue,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = PrimaryBlue
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.FactCheck, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Text(
                                text = if (isBn) "স্টক রিপোর্ট" else "Report",
                                fontSize = 11.sp,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    EmptyStateView(
                        title = t.noProductsYet,
                        subtitle = t.noProductsSub,
                        actionLabel = t.addProduct,
                        onAction = { showAddDialog = true }
                    )
                }
            }
        } else {
            items(pagedProducts, key = { it.id }) { p ->
                val isLow = p.stockQuantity <= p.minStock
                val qtyText = if (p.stockQuantity % 1.0 == 0.0) p.stockQuantity.toInt().toString() else p.stockQuantity.toString()
                val displayName = remember(p.name) { ProductSpecUtils.stripSpecSuffix(p.name) }
                val spec = remember(p.id, p.name, p.description) { ProductSpecUtils.parseProductSpec(p) }
                val effectiveColorStock = remember(spec.colorStock, spec.color, p.id, p.stockQuantity, state.stockMovements, state.stockVouchers) {
                    ProductSpecUtils.resolveColorStockForProduct(p, spec, state.stockMovements, state.stockVouchers)
                }
                val colorList = remember(spec.color, effectiveColorStock) {
                    (parseProductColors(spec.color) + effectiveColorStock.keys.toList())
                        .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
                }
                val colorImeisMap = remember(spec.imei) {
                    ProductSpecUtils.parseColorImeis(spec.imei)
                }
                val ramRomLine = remember(spec.ram, spec.rom, isBn) {
                    ProductSpecUtils.ramRomDisplayLine(spec, isBn)
                }
                val displayCategory = remember(p.categoryName, p.name, p.description, isBn) {
                    resolveDisplayCategoryName(p.categoryName, p.name, p.description, isBn)
                }
                val categoryMeta = remember(displayCategory, spec.brand, spec.model) {
                    val extras = listOf(spec.brand, spec.model).filter { it.isNotBlank() && !displayCategory.equals(it, true) }
                    if (extras.isNotEmpty()) "$displayCategory • ${extras.joinToString(" ")}" else displayCategory
                }
                val catIcon = remember(p.categoryName, p.name, p.description) { productCategoryIcon(p.categoryName, p.name, p.description) }
                val qtyColor = if (isLow) ErrorRed else SuccessGreen

                HisabNexaCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("product_card_${p.id}"),
                    containerColor = if (isLow) Color(0xFFFFF8F8) else MaterialTheme.colorScheme.surface,
                    borderColor = if (isLow) ErrorRed.copy(alpha = 0.28f) else BorderLight,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    onClick = { detailTarget = p }
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        // Top Row: Category-specific Icon/Image + Clean Name + RAM/ROM + Compact Action Icons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!p.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = p.imageUrl,
                                    contentDescription = displayName,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(PrimaryBlue.copy(alpha = 0.10f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = catIcon,
                                        contentDescription = displayCategory,
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = displayName,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    lineHeight = 17.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (ramRomLine.isNotBlank()) {
                                    Text(
                                        text = ramRomLine,
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.sp,
                                        color = PrimaryBlue,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = categoryMeta,
                                    fontSize = 11.sp,
                                    color = SecondaryTextSlate,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { inspectCodesProduct = p }
                                ) {
                                    Icon(
                                        Icons.Rounded.QrCode2,
                                        contentDescription = t.viewCodes,
                                        tint = RoyalBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { deleteTarget = p },
                                    modifier = Modifier.testTag("delete_product_${p.id}")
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

                        // Horizontally scrollable color swatches (shows actual color dot + name + per-color stock + IMEI)
                        if (colorList.isNotEmpty() || effectiveColorStock.isNotEmpty()) {
                            ProductColorSwatchStrip(
                                colors = colorList,
                                colorStock = effectiveColorStock,
                                colorImeis = colorImeisMap,
                                isBn = isBn
                            )
                        }

                        HorizontalDivider(color = Color(0xFFE2E8F0).copy(alpha = 0.75f))

                        // Bottom Row below divider: Price on left + HIGHLIGHTED Stock Piece Count on right
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = CurrencyFormatter.bdt(p.sellingPrice),
                                    color = PrimaryBlue,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (state.capabilities.canViewPurchasePrice && p.purchasePrice != null) {
                                    Text(
                                        text = "• ${t.costLabel}: ${CurrencyFormatter.bdt(p.purchasePrice)}",
                                        fontSize = 10.5.sp,
                                        color = SecondaryTextSlate,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Highlighted Stock Piece Count Badge below the divider
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = qtyColor.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, qtyColor.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Inventory2,
                                        contentDescription = null,
                                        tint = qtyColor,
                                        modifier = Modifier.size(12.5.dp)
                                    )
                                    Text(
                                        text = "$qtyText ${p.unit}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = qtyColor,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (state.isLoadingMoreProducts || hasMoreLocalProducts) {
                item(key = "products_loading_more") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                            color = PrimaryBlue
                        )
                    }
                }
            } else if (filtered.size > 10) {
                item(key = "products_end_footer") {
                    Text(
                        text = if (isBn) "সব পণ্য দেখানো হয়েছে (${filtered.size}টি)" else "All products loaded (${filtered.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = SecondaryTextSlate,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }

    detailTarget?.let { prod ->
        ProductDetailsDialog(
            product = prod,
            languageCode = languageCode,
            canViewPurchasePrice = prod.canViewPurchasePrice && state.capabilities.canViewPurchasePrice,
            stockMovements = state.stockMovements,
            stockVouchers = state.stockVouchers,
            onViewCodes = {
                detailTarget = null
                inspectCodesProduct = prod
            },
            onEdit = {
                detailTarget = null
                editTarget = prod
            },
            onDelete = {
                detailTarget = null
                deleteTarget = prod
            },
            onDismiss = { detailTarget = null }
        )
    }

    deleteTarget?.let { prod ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = {
                Text(
                    if (languageCode == "bn") "পণ্য মুছে ফেলবেন?" else "Delete Product?",
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Text(
                    if (languageCode == "bn")
                        "\"${prod.name}\" তালিকা থেকে স্থায়ীভাবে মুছে ফেলা হবে।"
                    else
                        "\"${prod.name}\" will be removed from your products list.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteProduct(prod.id)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White)
                ) {
                    Text(t.delete, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(t.cancel, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showSearchPickerPopup) {
        AlertDialog(
            onDismissRequest = { showSearchPickerPopup = false },
            title = { Text(t.searchModePopupTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            showSearchPickerPopup = false
                            showPhotoSearchDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(t.cameraSearchOption, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            showSearchPickerPopup = false
                            showCodeSearchScanner = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(t.scanBarcodeOrQr, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSearchPickerPopup = false }) { Text(t.close) }
            }
        )
    }

    if (showPhotoSearchDialog) {
        CameraPhotoSearchDialog(
            products = state.products,
            languageCode = languageCode,
            onProductSelected = { matched ->
                query = matched.name
            },
            onDismiss = { showPhotoSearchDialog = false }
        )
    }

    if (showCodeSearchScanner) {
        BarcodeScannerDialog(
            languageCode = languageCode,
            scanMode = "all",
            onCodeScanned = { code ->
                query = code
                showCodeSearchScanner = false
            },
            onDismiss = { showCodeSearchScanner = false }
        )
    }

    inspectCodesProduct?.let { prod ->
        val qrBitmap = remember(prod.qrCode) { BarcodeQrGenerator.generateQrBitmap(prod.qrCode.ifBlank { prod.sku }) }
        val barBitmap = remember(prod.barcode) { BarcodeQrGenerator.generateBarcodeBitmap(prod.barcode.ifBlank { prod.sku }) }
        AlertDialog(
            onDismissRequest = { inspectCodesProduct = null },
            title = { Text(prod.name, fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    if (barBitmap != null) {
                        Text("${t.barcodeLabel}: ${prod.barcode}", style = MaterialTheme.typography.labelMedium)
                        Image(bitmap = barBitmap.asImageBitmap(), contentDescription = t.barcodeLabel, modifier = Modifier.fillMaxWidth().height(90.dp))
                    }
                    if (qrBitmap != null) {
                        Text("${t.qrCodeLabel}: ${prod.qrCode}", style = MaterialTheme.typography.labelMedium)
                        Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = t.qrCodeLabel, modifier = Modifier.size(160.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { inspectCodesProduct = null }) { Text(t.done) } }
        )
    }

    if (showAddDialog || editTarget != null) {
        val editing = editTarget
        AddProductDialog(
            languageCode = languageCode,
            canViewPurchasePrice = state.capabilities.canViewPurchasePrice,
            defaultDateKey = state.selectedDateKey,
            initialProduct = editing,
            onSave = { name, category, sku, barcode, qrCode, purchasePrice, sellPrice, stockQty, unit, minStock, desc, uri, entryDateKey, supplierName, supplierPhone, cashPaid ->
                if (editing != null) {
                    vm.updateProduct(
                        productId = editing.id,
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
                    editTarget = null
                } else {
                    vm.saveProduct(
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
                        imageUri = uri,
                        entryDateKey = entryDateKey,
                        supplierName = supplierName,
                        supplierPhone = supplierPhone,
                        paidAmount = cashPaid
                    )
                    showAddDialog = false
                }
            },
            onDismiss = {
                showAddDialog = false
                editTarget = null
            }
        )
    }
}

private data class InitialProductFormState(
    val categoryKey: String,
    val company: String,
    val model: String,
    val colorStockList: List<Pair<String, String>>,
    val ram: String,
    val rom: String,
    val imei: String,
    val details: String,
    val productName: String,
    val purchasePrice: String,
    val sellingPrice: String,
    val minStock: String,
    val sku: String,
    val barcode: String,
    val qrCode: String,
    val entryDateKey: String,
    val showCustomRamInput: Boolean,
    val showCustomRomInput: Boolean,
    val noColorStockQty: String
)

private fun buildInitialProductFormState(
    initialProduct: ProductDto?,
    initialSpec: com.example.core.util.ProductSpecMeta?,
    defaultDateKey: String
): InitialProductFormState {
    val categoryKey = initialProduct?.let { prod ->
        resolveEffectiveCategoryKey(prod.categoryName, prod.name, prod.description)
    }?.takeIf { key ->
        ElectronicsCatalog.categories.any { it.key.equals(key, ignoreCase = true) }
    }?.let { key ->
        ElectronicsCatalog.categories.first { it.key.equals(key, ignoreCase = true) }.key
    } ?: "Mobile"

    val inferredBrand = initialProduct?.let {
        ElectronicsCatalog.inferBrandFromProductName(it.name, it.description)
    }.orEmpty()
    val company = initialSpec?.brand?.takeIf { it.isNotBlank() } ?: inferredBrand

    val specModel = initialSpec?.model?.trim().orEmpty()
    val model = if (specModel.isNotBlank()) {
        specModel
    } else {
        val stripped = initialProduct?.name?.let { ProductSpecUtils.stripSpecSuffix(it).trim() }.orEmpty()
        val brand = initialSpec?.brand?.trim()?.takeIf { it.isNotBlank() } ?: inferredBrand
        if (brand.isNotBlank() && stripped.startsWith(brand, ignoreCase = true) && stripped.length > brand.length) {
            stripped.substring(brand.length).trim().ifBlank { stripped }
        } else {
            stripped
        }
    }

    val colorStockList = buildList {
        val savedMap = initialSpec?.colorStock.orEmpty()
        if (savedMap.isNotEmpty()) {
            savedMap.forEach { (c, q) ->
                if (c.isNotBlank()) add(c to q.coerceAtLeast(0).toString())
            }
        } else {
            val initialColors = parseProductColors(initialSpec?.color.orEmpty())
            val totalInit = initialProduct?.stockQuantity?.toInt()?.coerceAtLeast(0) ?: 0
            if (initialColors.isNotEmpty()) {
                if (totalInit > 0) {
                    val base = totalInit / initialColors.size
                    val rem = totalInit % initialColors.size
                    initialColors.forEachIndexed { idx, colorName ->
                        val q = base + if (idx == 0) rem else 0
                        add(colorName to q.toString())
                    }
                } else {
                    initialColors.forEach { colorName -> add(colorName to "1") }
                }
            }
        }
    }

    val ram = initialSpec?.ram.orEmpty()
    val rom = initialSpec?.rom.orEmpty()
    val fmtPrice: (Double) -> String = { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }

    return InitialProductFormState(
        categoryKey = categoryKey,
        company = company,
        model = model,
        colorStockList = colorStockList,
        ram = ram,
        rom = rom,
        imei = initialSpec?.imei.orEmpty(),
        details = initialSpec?.details.orEmpty(),
        productName = initialProduct?.name?.let { ProductSpecUtils.stripSpecSuffix(it) }.orEmpty(),
        purchasePrice = initialProduct?.purchasePrice?.takeIf { it > 0.0 }?.let(fmtPrice).orEmpty(),
        sellingPrice = initialProduct?.sellingPrice?.takeIf { it > 0.0 }?.let(fmtPrice).orEmpty(),
        minStock = initialProduct?.minStock?.let(fmtPrice) ?: "5",
        sku = initialProduct?.sku?.ifBlank { null } ?: "SKU-${System.currentTimeMillis().toString().takeLast(5)}",
        barcode = initialProduct?.barcode?.ifBlank { null } ?: System.currentTimeMillis().toString().takeLast(12),
        qrCode = initialProduct?.qrCode?.ifBlank { null } ?: "HN-${UUID.randomUUID().toString().take(8).uppercase()}",
        entryDateKey = initialSpec?.date?.takeIf { it.isNotBlank() } ?: defaultDateKey,
        showCustomRamInput = ram.isNotBlank() && listOf("4GB", "6GB", "8GB", "12GB", "16GB", "32GB").none { it.equals(ram, true) },
        showCustomRomInput = rom.isNotBlank() && listOf("64GB", "128GB", "256GB", "512GB", "1TB").none { it.equals(rom, true) },
        noColorStockQty = (initialProduct?.stockQuantity?.toInt()?.coerceAtLeast(1) ?: 1).toString()
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddProductDialog(
    languageCode: String,
    canViewPurchasePrice: Boolean,
    defaultDateKey: String,
    initialProduct: ProductDto? = null,
    onSave: (
        name: String,
        category: String,
        sku: String,
        barcode: String,
        qrCode: String,
        purchasePrice: Double,
        sellingPrice: Double,
        stockQty: Double,
        unit: String,
        minStock: Double,
        description: String,
        pickedUri: Uri?,
        entryDateKey: String,
        supplierName: String,
        supplierPhone: String,
        cashPaid: Double?
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    val productKey = initialProduct?.id
    val initialSpec = remember(productKey) {
        initialProduct?.let { ProductSpecUtils.parseProductSpec(it) }
    }
    val initForm = remember(productKey, defaultDateKey) {
        buildInitialProductFormState(initialProduct, initialSpec, defaultDateKey)
    }
    var selectedCategoryKey by remember(productKey) { mutableStateOf(initForm.categoryKey) }
    var selectedCompany by remember(productKey) { mutableStateOf(initForm.company) }
    var selectedModel by remember(productKey) { mutableStateOf(initForm.model) }

    // Dynamic per-color stock entries: list of (colorName, qtyString)
    val colorStockEntries = remember(productKey) {
        mutableStateListOf<Pair<String, String>>().apply { addAll(initForm.colorStockList) }
    }
    var customColorInput by remember { mutableStateOf("") }
    var selectedRam by remember(productKey) { mutableStateOf(initForm.ram) }
    var selectedRom by remember(productKey) { mutableStateOf(initForm.rom) }
    var imeiInput by remember(productKey) { mutableStateOf(initForm.imei) }
    var extraDetails by remember(productKey) { mutableStateOf(initForm.details) }
    var productName by remember(productKey) { mutableStateOf(initForm.productName) }
    var lastAutoGeneratedName by remember(productKey) { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var purchasePrice by remember(productKey) { mutableStateOf(initForm.purchasePrice) }
    var sellingPrice by remember(productKey) { mutableStateOf(initForm.sellingPrice) }
    // Strictly Pcs only as requested
    val fixedUnit = "Pcs"
    var minStock by remember(productKey) { mutableStateOf(initForm.minStock) }
    var sku by remember(productKey) { mutableStateOf(initForm.sku) }
    var barcode by remember(productKey) { mutableStateOf(initForm.barcode) }
    var qrCode by remember(productKey) { mutableStateOf(initForm.qrCode) }
    var entryDateKey by remember(productKey) { mutableStateOf(initForm.entryDateKey) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var supplierName by remember(productKey) { mutableStateOf("") }
    var supplierPhone by remember(productKey) { mutableStateOf("") }
    var cashPaidText by remember(productKey) { mutableStateOf("") }
    var cashPaidEdited by remember(productKey) { mutableStateOf(false) }
    val colorImeiExpanded = remember(productKey) { mutableStateMapOf<String, Boolean>() }
    val colorImeiValues = remember(productKey) { mutableStateMapOf<String, String>() }
    var showCustomRamInput by remember(productKey) { mutableStateOf(initForm.showCustomRamInput) }
    var showCustomRomInput by remember(productKey) { mutableStateOf(initForm.showCustomRomInput) }

    var showCompanyPicker by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var showImeiScanModePopup by remember { mutableStateOf(false) }
    var activeImeiScanMode by remember { mutableStateOf<String?>(null) } // "barcode" or "qr"
    var activeColorImeiSlotKey by remember { mutableStateOf<String?>(null) }
    var activeColorImeiLabel by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showCameraPhotoCapture by remember { mutableStateOf(false) }

    val isColorRequired = ProductSpecUtils.isColorRequiredCategory(selectedCategoryKey)
    val showsRamRom = ProductSpecUtils.showsRamRomField(selectedCategoryKey)
    val requiresRamRom = ProductSpecUtils.requiresRamRomCategory(selectedCategoryKey)
    val needsRamRom = showsRamRom
    var noColorStockQty by remember(productKey) { mutableStateOf(initForm.noColorStockQty) }

    // Auto-calculated live total stock from color rows when colors are added, otherwise direct stock input
    val totalColorStock: Int = if (colorStockEntries.isNotEmpty()) {
        colorStockEntries.sumOf { (_, qtyStr) ->
            (CurrencyFormatter.parseAmount(qtyStr) ?: 0.0).toInt().coerceAtLeast(0)
        }
    } else {
        (CurrencyFormatter.parseAmount(noColorStockQty) ?: 0.0).toInt().coerceAtLeast(0)
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pickedUri = uri
    }

    // Pure white editable input colors on subtle #F8FAFC full-page surface
    val whiteFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.White,
        unfocusedContainerColor = Color.White,
        disabledContainerColor = Color(0xFFF1F5F9),
        errorContainerColor = Color.White,
        focusedBorderColor = PrimaryBlue,
        unfocusedBorderColor = Color(0xFFCBD5E1)
    )

    // Comfortable, legible text styles for both Bengali & English
    val sectionLabelStyle = MaterialTheme.typography.labelLarge.copy(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Bold
    )
    val inputTextStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 14.5.sp,
        lineHeight = 19.sp
    )
    val inputLabelStyle = MaterialTheme.typography.labelMedium.copy(
        fontSize = 13.sp,
        lineHeight = 16.sp
    )
    val chipLabelStyle = MaterialTheme.typography.labelMedium.copy(
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold
    )

    fun syncProductName(company: String, model: String) {
        if (initialProduct != null && productName.isNotBlank() && lastAutoGeneratedName.isBlank()) return
        val combined = listOf(company.trim(), model.trim()).filter { it.isNotBlank() }.joinToString(" ")
        if (combined.isNotBlank() && (productName.isBlank() || productName == lastAutoGeneratedName)) {
            productName = combined
            lastAutoGeneratedName = combined
        }
    }

    fun togglePresetColor(colorKey: String) {
        val idx = colorStockEntries.indexOfFirst { it.first.equals(colorKey, ignoreCase = true) }
        if (idx >= 0) {
            colorStockEntries.removeAt(idx)
        } else {
            colorStockEntries.add(colorKey to "1")
        }
        validationError = null
    }

    fun addCustomColor() {
        val clean = customColorInput.trim().replace("|", "").replace(":", "").replace(",", "")
        if (clean.isBlank()) return
        val existingIdx = colorStockEntries.indexOfFirst { it.first.equals(clean, ignoreCase = true) }
        if (existingIdx < 0) {
            colorStockEntries.add(clean to "1")
        }
        customColorInput = ""
        validationError = null
    }

    fun updateColorQty(index: Int, newRaw: String) {
        if (index !in colorStockEntries.indices) return
        val digitsOnly = ProductSpecUtils.normalizeBengaliDigits(newRaw).filter { it.isDigit() }.take(6)
        colorStockEntries[index] = colorStockEntries[index].first to digitsOnly
        validationError = null
    }

    fun stepColorQty(index: Int, delta: Int) {
        if (index !in colorStockEntries.indices) return
        val cur = colorStockEntries[index].second.toIntOrNull() ?: 0
        val next = (cur + delta).coerceAtLeast(0)
        colorStockEntries[index] = colorStockEntries[index].first to next.toString()
        validationError = null
    }

    // True full-page dialog with compact white top bar and subtle page backdrop
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFFF8FAFC)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .navigationBarsPadding()
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.White,
                    shadowElevation = 1.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(start = 16.dp, end = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (initialProduct != null) {
                                    if (isBn) "পণ্য এডিট / আপডেট" else "Edit Product"
                                } else {
                                    t.addNewProductTitle
                                },
                                fontSize = 15.5.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PrimaryBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = t.close,
                                    modifier = Modifier.size(21.dp),
                                    tint = SecondaryTextSlate
                                )
                            }
                        }
                        HorizontalDivider(color = BorderLight)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                        // 1. Product Type / Category (First!)
                        Text(t.productTypeLabel, style = sectionLabelStyle, color = DeepNavy)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ElectronicsCatalog.categories.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategoryKey == cat.key,
                                    onClick = {
                                        selectedCategoryKey = cat.key
                                        val newShowsRamRom = ProductSpecUtils.showsRamRomField(cat.key)
                                        if (!newShowsRamRom) {
                                            selectedRam = ""
                                            selectedRom = ""
                                        }
                                        validationError = null
                                    },
                                    label = { Text(cat.label(languageCode), style = chipLabelStyle) },
                                    colors = hisabBlueChipColors()
                                )
                            }
                        }

                        // 2. Entry Date (Placed BELOW Product Type, single compact Calendar row — no extra Today/Yesterday/Calendar chips)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showDatePicker = true }
                                .testTag("product_entry_date_btn"),
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            border = BorderStroke(
                                1.dp,
                                if (validationError != null && entryDateKey.isBlank()) ErrorRed else Color(0xFFCBD5E1)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.CalendarMonth,
                                        contentDescription = null,
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = if (isBn) "এন্ট্রি তারিখ *" else "Entry Date *",
                                        style = sectionLabelStyle,
                                        color = PrimaryBlue
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = if (entryDateKey.isNotBlank()) DateUtils.displayDate(entryDateKey, languageCode)
                                        else if (isBn) "তারিখ নির্বাচন করুন" else "Select Date",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepNavy
                                    )
                                    Icon(
                                        Icons.Rounded.EditCalendar,
                                        contentDescription = null,
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // 3. Company / Brand Selector
                        OutlinedTextField(
                            value = selectedCompany,
                            onValueChange = {
                                selectedCompany = it
                                syncProductName(it, selectedModel)
                            },
                            label = { Text(t.selectCompanyLabel, style = inputLabelStyle) },
                            textStyle = inputTextStyle,
                            trailingIcon = {
                                TextButton(
                                    onClick = { showCompanyPicker = true },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.ArrowDropDownCircle,
                                        contentDescription = t.selectCompanyPopupTitle,
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        if (isBn) "লিস্ট" else "List",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PrimaryBlue
                                    )
                                }
                            },
                            colors = whiteFieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("product_company_input")
                        )

                        // 4. Model Selector
                        OutlinedTextField(
                            value = selectedModel,
                            onValueChange = {
                                selectedModel = it
                                validationError = null
                                syncProductName(selectedCompany, it)
                            },
                            label = {
                                Text(
                                    if (needsRamRom) t.selectModelLabel else t.selectModelLabel.replace("*", "").trim(),
                                    style = inputLabelStyle
                                )
                            },
                            textStyle = inputTextStyle,
                            isError = validationError != null && selectedModel.isBlank() && (needsRamRom || productName.isBlank()),
                            trailingIcon = {
                                TextButton(
                                    onClick = { showModelPicker = true },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Devices,
                                        contentDescription = t.selectModelPopupTitle,
                                        tint = RoyalBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        if (isBn) "মডেল" else "Models",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = RoyalBlue
                                    )
                                }
                            },
                            colors = whiteFieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("product_model_input")
                        )

                        ProductColorStockSection(
                            languageCode = languageCode,
                            isBn = isBn,
                            isColorRequired = isColorRequired,
                            needsRamRom = needsRamRom,
                            totalColorStock = totalColorStock,
                            colorStockEntries = colorStockEntries,
                            customColorInput = customColorInput,
                            colorImeiExpanded = colorImeiExpanded,
                            colorImeiValues = colorImeiValues,
                            hasValidationError = validationError != null,
                            sectionLabelStyle = sectionLabelStyle,
                            inputTextStyle = inputTextStyle,
                            inputLabelStyle = inputLabelStyle,
                            chipLabelStyle = chipLabelStyle,
                            whiteFieldColors = whiteFieldColors,
                            onCustomColorInputChange = { customColorInput = it },
                            onTogglePresetColor = { togglePresetColor(it) },
                            onAddCustomColor = { addCustomColor() },
                            onStepColorQty = { idx, delta -> stepColorQty(idx, delta) },
                            onUpdateColorQty = { idx, raw -> updateColorQty(idx, raw) },
                            onRequestColorImeiScan = { slotKey, label ->
                                activeColorImeiSlotKey = slotKey
                                activeColorImeiLabel = label
                                showImeiScanModePopup = true
                            }
                        )

                        if (!isColorRequired && colorStockEntries.isEmpty()) {
                            OutlinedTextField(
                                value = noColorStockQty,
                                onValueChange = { raw ->
                                    noColorStockQty = raw.filter { it.isDigit() }
                                    validationError = null
                                },
                                label = {
                                    Text(
                                        if (isBn) "স্টক সংখ্যা (পিস) *" else "Stock Quantity (Pcs) *",
                                        style = inputLabelStyle
                                    )
                                },
                                textStyle = inputTextStyle,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = whiteFieldColors,
                                isError = validationError != null && (CurrencyFormatter.parseAmount(noColorStockQty) ?: 0.0) <= 0.0,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("product_no_color_qty_input")
                            )
                        }

                        // 6. Conditional RAM & ROM Section (Mandatory only for Mobile & Laptop; Optional for Computer/TV/Smartwatch; Hidden for Accessories/Other)
                        if (showsRamRom) {
                            ProductRamRomSection(
                                isBn = isBn,
                                requiresRamRom = requiresRamRom,
                                selectedRam = selectedRam,
                                selectedRom = selectedRom,
                                showCustomRamInput = showCustomRamInput,
                                showCustomRomInput = showCustomRomInput,
                                hasValidationError = validationError != null,
                                sectionLabelStyle = sectionLabelStyle,
                                inputTextStyle = inputTextStyle,
                                inputLabelStyle = inputLabelStyle,
                                chipLabelStyle = chipLabelStyle,
                                whiteFieldColors = whiteFieldColors,
                                onRamChange = {
                                    selectedRam = it
                                    validationError = null
                                },
                                onRomChange = {
                                    selectedRom = it
                                    validationError = null
                                },
                                onToggleCustomRam = { showCustomRamInput = !showCustomRamInput },
                                onToggleCustomRom = { showCustomRomInput = !showCustomRomInput }
                            )
                        }

                        // 7. Clean Product Name (no bracketed specs!)
                        OutlinedTextField(
                            value = productName,
                            onValueChange = {
                                productName = it
                                validationError = null
                            },
                            label = { Text(t.productNameRequired, style = inputLabelStyle) },
                            textStyle = inputTextStyle,
                            colors = whiteFieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("product_name_input")
                        )

                        // 8. Purchase Price & Selling Price side-by-side + Live Profit Preview
                        val showPurchasePriceField = canViewPurchasePrice || initialProduct == null
                        val parsedBuy = CurrencyFormatter.parseAmount(purchasePrice)
                        val parsedSell = CurrencyFormatter.parseAmount(sellingPrice)
                        val totalPurchaseCost = if (showPurchasePriceField && totalColorStock > 0 && (parsedBuy ?: 0.0) > 0.0) {
                            CurrencyFormatter.round2(totalColorStock * (parsedBuy ?: 0.0))
                        } else 0.0
                        val formattedTotalCost = if (totalPurchaseCost % 1.0 == 0.0) {
                            totalPurchaseCost.toLong().toString()
                        } else {
                            String.format(java.util.Locale.US, "%.2f", totalPurchaseCost)
                        }
                        val displayCashPaid = if (cashPaidEdited) cashPaidText else formattedTotalCost
                        val effectiveCashPaid = if (cashPaidEdited) {
                            (CurrencyFormatter.parseAmount(cashPaidText) ?: 0.0).coerceAtLeast(0.0)
                        } else {
                            totalPurchaseCost
                        }
                        val purchaseDueAmount = CurrencyFormatter.round2((totalPurchaseCost - effectiveCashPaid).coerceAtLeast(0.0))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (showPurchasePriceField) {
                                OutlinedTextField(
                                    value = purchasePrice,
                                    onValueChange = { purchasePrice = it },
                                    label = { Text(t.purchasePriceLabel, style = inputLabelStyle) },
                                    textStyle = inputTextStyle,
                                    colors = whiteFieldColors,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("product_purchase_price_input")
                                )
                            }
                            OutlinedTextField(
                                value = sellingPrice,
                                onValueChange = {
                                    sellingPrice = it
                                    validationError = null
                                },
                                label = { Text(t.sellingPriceRequired, style = inputLabelStyle) },
                                textStyle = inputTextStyle,
                                colors = whiteFieldColors,
                                isError = validationError != null && (parsedSell == null || parsedSell <= 0.0),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("product_selling_price_input")
                            )
                        }
                        if (showPurchasePriceField && parsedBuy != null && parsedBuy > 0.0 && parsedSell != null && parsedSell > 0.0) {
                            val unitMargin = CurrencyFormatter.round2(parsedSell - parsedBuy)
                            Text(
                                text = if (isBn) "প্রতি পিস লাভ: ${CurrencyFormatter.bdt(unitMargin)}"
                                else "Unit Profit: ${CurrencyFormatter.bdt(unitMargin)}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (unitMargin >= 0.0) SuccessGreen else ErrorRed
                            )
                        }

                        // 8B. Optional Supplier Info + Auto-calculated Cash Paid / Dynamic Due (new stock entry)
                        if (initialProduct == null) {
                            Text(
                                text = if (isBn) "সাপ্লায়ার / কার কাছ থেকে কেনা (ঐচ্ছিক)" else "Supplier / Source (Optional)",
                                style = sectionLabelStyle,
                                color = DeepNavy
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = supplierName,
                                    onValueChange = { supplierName = it },
                                    label = { Text(if (isBn) "সাপ্লায়ার নাম" else "Supplier Name", style = inputLabelStyle) },
                                    textStyle = inputTextStyle,
                                    colors = whiteFieldColors,
                                    singleLine = true,
                                    modifier = Modifier.weight(1.15f).testTag("product_supplier_name_input")
                                )
                                OutlinedTextField(
                                    value = supplierPhone,
                                    onValueChange = { supplierPhone = it },
                                    label = { Text(if (isBn) "মোবাইল" else "Phone", style = inputLabelStyle) },
                                    textStyle = inputTextStyle,
                                    colors = whiteFieldColors,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("product_supplier_phone_input")
                                )
                            }

                            if (showPurchasePriceField && totalPurchaseCost > 0.0) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) "মোট ক্রয় মূল্য: ${CurrencyFormatter.bdt(totalPurchaseCost)}"
                                        else "Total Cost: ${CurrencyFormatter.bdt(totalPurchaseCost)}",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PrimaryBlue
                                    )
                                    if (cashPaidEdited) {
                                        TextButton(
                                            onClick = {
                                                cashPaidEdited = false
                                                cashPaidText = ""
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = if (isBn) "ফুল" else "Full",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PrimaryBlue
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = displayCashPaid,
                                        onValueChange = { raw ->
                                            cashPaidEdited = true
                                            cashPaidText = raw
                                        },
                                        label = {
                                            Text(
                                                if (isBn) "নগদ পরিশোধ (ক্যাশ টাকা)" else "Cash Paid",
                                                style = inputLabelStyle
                                            )
                                        },
                                        textStyle = inputTextStyle.copy(fontWeight = FontWeight.Bold),
                                        colors = whiteFieldColors,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("product_cash_paid_input")
                                    )
                                    // Show Due badge strictly ONLY when edited Cash Paid is less than Total Cost
                                    if (purchaseDueAmount > 0.01) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = ErrorRed.copy(alpha = 0.1f),
                                            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f))
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                horizontalAlignment = Alignment.End
                                            ) {
                                                Text(
                                                    text = if (isBn) "বাকি" else "Due",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = ErrorRed
                                                )
                                                Text(
                                                    text = CurrencyFormatter.bdt(purchaseDueAmount),
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = ErrorRed,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 9. Optional Product Details
                        OutlinedTextField(
                            value = extraDetails,
                            onValueChange = { extraDetails = it },
                            label = { Text(if (isBn) "বিস্তারিত বিবরণ (ঐচ্ছিক)" else "Product Details (Optional)", style = inputLabelStyle) },
                            placeholder = {
                                Text(
                                    if (isBn) "ওয়ারেন্টি, কন্ডিশন বা অন্য তথ্য লিখুন..."
                                    else "Warranty, condition, or extra notes...",
                                    fontSize = 13.sp
                                )
                            },
                            textStyle = inputTextStyle,
                            colors = whiteFieldColors,
                            minLines = 2,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth().testTag("product_details_input")
                        )

                        // 10. Auto-Summed Total Stock (Strictly Pcs only!) & Min Stock Alert
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.weight(1.2f).testTag("product_stock_qty_input"),
                                shape = RoundedCornerShape(10.dp),
                                color = PrimaryBlue.copy(alpha = 0.06f),
                                border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.25f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = if (isBn) "মোট স্টক (স্বয়ংক্রিয়)" else "Total Stock (Auto)",
                                            fontSize = 12.sp,
                                            color = SecondaryTextSlate,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "$totalColorStock ${if (isBn) "পিস" else "Pcs"}",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PrimaryBlue
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = PrimaryBlue
                                    ) {
                                        Text(
                                            text = if (isBn) "পিস" else "Pcs",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = minStock,
                                onValueChange = { minStock = it },
                                label = { Text(t.minStockLabel, style = inputLabelStyle) },
                                textStyle = inputTextStyle,
                                colors = whiteFieldColors,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // 11. Optional Product Photo
                        Text(t.optionalPhotoBtn, style = sectionLabelStyle, color = DeepNavy)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showCameraPhotoCapture = true },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(t.takePhotoBtn, fontSize = 13.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(t.pickFromGalleryBtn, fontSize = 13.sp, maxLines = 1)
                            }
                        }
                        val previewModel: Any? = pickedUri ?: initialProduct?.imageUrl?.takeIf { it.isNotBlank() }
                        if (previewModel != null) {
                            AsyncImage(
                                model = previewModel,
                                contentDescription = null,
                                modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }

                        ProductCodesSection(
                            isBn = isBn,
                            t = t,
                            sku = sku,
                            barcode = barcode,
                            qrCode = qrCode,
                            imeiInput = imeiInput,
                            inputTextStyle = inputTextStyle,
                            inputLabelStyle = inputLabelStyle,
                            whiteFieldColors = whiteFieldColors,
                            onSkuChange = { sku = it },
                            onBarcodeChange = { barcode = it },
                            onQrCodeChange = { qrCode = it },
                            onImeiChange = { imeiInput = it },
                            onScanBarcode = { showBarcodeScanner = true },
                            onScanQr = { showQrScanner = true },
                            onScanImei = {
                                activeColorImeiSlotKey = null
                                activeColorImeiLabel = null
                                showImeiScanModePopup = true
                            }
                        )

                        // 13. Stock Entry Value Preview
                        val parsedQtyPreview = totalColorStock.toDouble()
                        if (parsedQtyPreview > 0.0 && ((parsedBuy ?: 0.0) > 0.0 || (parsedSell ?: 0.0) > 0.0)) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFF0FDF4),
                                border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) "স্টক মূল্য" else "Stock Value",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepNavy
                                    )
                                    Text(
                                        text = buildString {
                                            if (showPurchasePriceField && (parsedBuy ?: 0.0) > 0.0) {
                                                append("${if (isBn) "ক্রয়" else "Cost"}: ${CurrencyFormatter.bdt(parsedQtyPreview * (parsedBuy ?: 0.0))}")
                                                if ((parsedSell ?: 0.0) > 0.0) append(" • ")
                                            }
                                            if ((parsedSell ?: 0.0) > 0.0) {
                                                append("${if (isBn) "বিক্রয়" else "Sell"}: ${CurrencyFormatter.bdt(parsedQtyPreview * (parsedSell ?: 0.0))}")
                                            }
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = SuccessGreen
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = Color.White,
                        shadowElevation = 4.dp
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(color = BorderLight)
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        validationError?.let { errMsg ->
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                shape = RoundedCornerShape(10.dp),
                                color = ErrorRed.copy(alpha = 0.1f),
                                border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = errMsg,
                                        color = ErrorRed,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text(t.cancel, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = {
                                    val err = validateAndSaveProduct(
                                        isBn = isBn,
                                        isEdit = initialProduct != null,
                                        entryDateKey = entryDateKey,
                                        selectedCategoryKey = selectedCategoryKey,
                                        selectedCompany = selectedCompany,
                                        selectedModel = selectedModel,
                                        productName = productName,
                                        selectedRam = selectedRam,
                                        selectedRom = selectedRom,
                                        isColorRequired = isColorRequired,
                                        showsRamRom = showsRamRom,
                                        requiresRamRom = requiresRamRom,
                                        colorStockEntries = colorStockEntries.toList(),
                                        noColorStockQty = noColorStockQty,
                                        colorImeiValues = colorImeiValues.toMap(),
                                        imeiInput = imeiInput,
                                        extraDetails = extraDetails,
                                        purchasePrice = purchasePrice,
                                        sellingPrice = sellingPrice,
                                        minStock = minStock,
                                        sku = sku,
                                        barcode = barcode,
                                        qrCode = qrCode,
                                        fixedUnit = fixedUnit,
                                        pickedUri = pickedUri,
                                        supplierName = supplierName,
                                        supplierPhone = supplierPhone,
                                        cashPaidText = cashPaidText,
                                        cashPaidEdited = cashPaidEdited,
                                        onSave = onSave
                                    )
                                    if (err != null) validationError = err
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                                modifier = Modifier.weight(1.4f).height(48.dp).testTag("save_product_confirm_btn")
                            ) {
                                Text(
                                    text = if (initialProduct != null) {
                                        if (isBn) "আপডেট করুন" else "Update"
                                    } else {
                                        "${t.saveProductBtn} ($totalColorStock)"
                                    },
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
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

    // Large Searchable Company Picker Popup
    if (showCompanyPicker) {
        var searchCompany by remember { mutableStateOf(selectedCompany) }
        val companies = remember(selectedCategoryKey, searchCompany) {
            ElectronicsCatalog.brandsForCategory(selectedCategoryKey)
                .map { it.company }
                .filter { searchCompany.isBlank() || it.contains(searchCompany, true) }
        }
        Dialog(
            onDismissRequest = { showCompanyPicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.86f),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(t.selectCompanyPopupTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                        IconButton(onClick = { showCompanyPicker = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = t.close)
                        }
                    }
                    OutlinedTextField(
                        value = searchCompany,
                        onValueChange = { searchCompany = it },
                        placeholder = { Text(t.searchOrTypeCompany) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (searchCompany.isNotBlank() && companies.none { it.equals(searchCompany.trim(), true) }) {
                        Button(
                            onClick = {
                                selectedCompany = searchCompany.trim()
                                selectedModel = ""
                                syncProductName(selectedCompany, selectedModel)
                                showCompanyPicker = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${t.useCustomCompany}: \"${searchCompany.trim()}\"", fontWeight = FontWeight.Bold)
                        }
                    }
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(companies) { comp ->
                            val selected = comp.equals(selectedCompany, true)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedCompany = comp
                                        selectedModel = ""
                                        syncProductName(comp, "")
                                        showCompanyPicker = false
                                    },
                                color = if (selected) PrimaryBlue else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ) {
                                Text(
                                    comp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        OutlinedButton(onClick = { showCompanyPicker = false }) { Text(t.cancel, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }

    // Large Searchable Model Picker Popup
    if (showModelPicker) {
        var searchModel by remember { mutableStateOf(selectedModel) }
        val models = remember(selectedCompany, selectedCategoryKey, searchModel) {
            ElectronicsCatalog.modelsForCompany(selectedCompany, selectedCategoryKey)
                .filter { searchModel.isBlank() || it.contains(searchModel, true) }
        }
        Dialog(
            onDismissRequest = { showModelPicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.86f),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (selectedCompany.isNotBlank()) "$selectedCompany — ${t.selectModelPopupTitle}" else t.selectModelPopupTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryBlue,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showModelPicker = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = t.close)
                        }
                    }
                    OutlinedTextField(
                        value = searchModel,
                        onValueChange = { searchModel = it },
                        placeholder = { Text(t.searchOrTypeModel) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (searchModel.isNotBlank() && models.none { it.equals(searchModel.trim(), true) }) {
                        Button(
                            onClick = {
                                selectedModel = searchModel.trim()
                                validationError = null
                                syncProductName(selectedCompany, selectedModel)
                                showModelPicker = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${t.useCustomModel}: \"${searchModel.trim()}\"", fontWeight = FontWeight.Bold)
                        }
                    }
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(models) { model ->
                            val selected = model.equals(selectedModel, true)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedModel = model
                                        validationError = null
                                        syncProductName(selectedCompany, model)
                                        showModelPicker = false
                                    },
                                color = if (selected) PrimaryBlue else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ) {
                                Text(
                                    model,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        OutlinedButton(onClick = { showModelPicker = false }) { Text(t.cancel, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }

    if (showCameraPhotoCapture) {
        CameraPhotoCaptureDialog(
            languageCode = languageCode,
            onPhotoCaptured = { uri ->
                pickedUri = uri
                showCameraPhotoCapture = false
            },
            onDismiss = { showCameraPhotoCapture = false }
        )
    }

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            languageCode = languageCode,
            scanMode = "barcode",
            onCodeScanned = { code ->
                barcode = code
                showBarcodeScanner = false
            },
            onDismiss = { showBarcodeScanner = false }
        )
    }

    if (showQrScanner) {
        BarcodeScannerDialog(
            languageCode = languageCode,
            scanMode = "qr",
            onCodeScanned = { code ->
                qrCode = code
                showQrScanner = false
            },
            onDismiss = { showQrScanner = false }
        )
    }

    if (showImeiScanModePopup) {
        ImeiScanPickerDialog(
            languageCode = languageCode,
            titleText = activeColorImeiLabel?.let {
                if (isBn) "$it স্ক্যান করুন" else "Scan $it"
            },
            onSelectMode = { mode ->
                showImeiScanModePopup = false
                activeImeiScanMode = mode
            },
            onDismiss = {
                showImeiScanModePopup = false
                activeColorImeiSlotKey = null
                activeColorImeiLabel = null
            }
        )
    }

    activeImeiScanMode?.let { mode ->
        BarcodeScannerDialog(
            languageCode = languageCode,
            scanMode = mode,
            onCodeScanned = { code ->
                val cleaned = code.trim()
                val slotKey = activeColorImeiSlotKey
                if (cleaned.isNotBlank()) {
                    if (slotKey != null) {
                        colorImeiValues[slotKey] = cleaned
                    } else {
                        val existing = imeiInput.split(Regex("[,;\\n]+")).map { it.trim() }.filter { it.isNotBlank() }
                        imeiInput = if (existing.any { it.equals(cleaned, ignoreCase = true) }) {
                            existing.joinToString(", ")
                        } else {
                            (existing + cleaned).joinToString(", ")
                        }
                    }
                }
                activeImeiScanMode = null
                activeColorImeiSlotKey = null
                activeColorImeiLabel = null
            },
            onDismiss = {
                activeImeiScanMode = null
                activeColorImeiSlotKey = null
                activeColorImeiLabel = null
            }
        )
    }

    if (showDatePicker) {
        BusinessDatePickerDialog(
            initialDateKey = entryDateKey,
            confirmLabel = t.done,
            cancelLabel = t.cancel,
            onDateSelected = { entryDateKey = it },
            onDismiss = { showDatePicker = false }
        )
    }
}

@Composable
private fun ProductColorStockSection(
    languageCode: String,
    isBn: Boolean,
    isColorRequired: Boolean,
    needsRamRom: Boolean,
    totalColorStock: Int,
    colorStockEntries: androidx.compose.runtime.snapshots.SnapshotStateList<Pair<String, String>>,
    customColorInput: String,
    colorImeiExpanded: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Boolean>,
    colorImeiValues: androidx.compose.runtime.snapshots.SnapshotStateMap<String, String>,
    hasValidationError: Boolean,
    sectionLabelStyle: TextStyle,
    inputTextStyle: TextStyle,
    inputLabelStyle: TextStyle,
    chipLabelStyle: TextStyle,
    whiteFieldColors: TextFieldColors,
    onCustomColorInputChange: (String) -> Unit,
    onTogglePresetColor: (String) -> Unit,
    onAddCustomColor: () -> Unit,
    onStepColorQty: (Int, Int) -> Unit,
    onUpdateColorQty: (Int, String) -> Unit,
    onRequestColorImeiScan: (String, String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isColorRequired) {
                if (isBn) "কালার ও স্টক সংখ্যা *" else "Colors & Stock Qty *"
            } else {
                if (isBn) "কালার ও স্টক সংখ্যা (কালার ঐচ্ছিক)" else "Colors & Stock Qty (Color Optional)"
            },
            style = sectionLabelStyle,
            color = DeepNavy
        )
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (totalColorStock > 0) SuccessGreen.copy(alpha = 0.14f) else PrimaryBlue.copy(alpha = 0.08f)
        ) {
            Text(
                text = if (isBn) "মোট: $totalColorStock পিস" else "Total: $totalColorStock Pcs",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (totalColorStock > 0) SuccessGreen else PrimaryBlue,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
    val presetColors = remember(languageCode) {
        listOf(
            Triple("Black", if (isBn) "কালো" else "Black", Color(0xFF1E293B)),
            Triple("White", if (isBn) "সাদা" else "White", Color(0xFFF8FAFC)),
            Triple("Blue", if (isBn) "নীল" else "Blue", Color(0xFF2563EB)),
            Triple("Silver", if (isBn) "সিলভার" else "Silver", Color(0xFFCBD5E1)),
            Triple("Gold", if (isBn) "গোল্ড" else "Gold", Color(0xFFEAB308)),
            Triple("Green", if (isBn) "সবুজ" else "Green", Color(0xFF16A34A)),
            Triple("Red", if (isBn) "লাল" else "Red", Color(0xFFDC2626)),
            Triple("Gray", if (isBn) "গ্রে" else "Gray", Color(0xFF64748B)),
            Triple("Purple", if (isBn) "বেগুনি" else "Purple", Color(0xFF9333EA)),
            Triple("Titanium", if (isBn) "টাইটানিয়াম" else "Titanium", Color(0xFF8B857B))
        )
    }
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        presetColors.forEach { (valueKey, labelText, dotColor) ->
            val isChosen = colorStockEntries.any { it.first.equals(valueKey, ignoreCase = true) }
            FilterChip(
                selected = isChosen,
                onClick = { onTogglePresetColor(valueKey) },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(11.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                            .border(0.8.dp, Color(0xFF94A3B8), CircleShape)
                    )
                },
                trailingIcon = {
                    Icon(
                        if (isChosen) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                },
                label = { Text(labelText, style = chipLabelStyle) },
                colors = hisabBlueChipColors()
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = customColorInput,
            onValueChange = onCustomColorInputChange,
            label = {
                Text(
                    if (isBn) "নতুন কালার যোগ করুন" else "Add custom color",
                    style = inputLabelStyle
                )
            },
            placeholder = {
                Text(
                    if (isBn) "যেমন: Sky Blue, Bronze..." else "e.g., Sky Blue, Bronze...",
                    fontSize = 13.sp
                )
            },
            textStyle = inputTextStyle,
            colors = whiteFieldColors,
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("product_custom_color_input")
        )
        Button(
            onClick = onAddCustomColor,
            enabled = customColorInput.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            modifier = Modifier.height(50.dp).testTag("add_custom_color_btn")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                if (isBn) "যোগ করুন" else "Add",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }

    if (colorStockEntries.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            colorStockEntries.forEachIndexed { idx, (colorName, qtyStr) ->
                val dotColor = resolveColorSwatch(colorName)
                val colorQty = (CurrencyFormatter.parseAmount(qtyStr) ?: 0.0).toInt().coerceAtLeast(0)
                val imeiKeyPrefix = colorName.trim().lowercase()
                val isColorImeiOpen = colorImeiExpanded[imeiKeyPrefix] == true
                val filledImeiCount = (0 until colorQty.coerceAtLeast(1)).count { slot ->
                    !colorImeiValues["$imeiKeyPrefix#$slot"].isNullOrBlank()
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White,
                    border = BorderStroke(0.9.dp, Color(0xFFCBD5E1))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = if (isColorImeiOpen) 8.dp else 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(13.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                                    .border(0.9.dp, Color(0xFF94A3B8), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = colorName,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = DeepNavy,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onStepColorQty(idx, -1) }) {
                                Icon(
                                    Icons.Rounded.RemoveCircleOutline,
                                    contentDescription = if (isBn) "কমান" else "Decrease",
                                    tint = PrimaryBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            BasicTextField(
                                value = qtyStr,
                                onValueChange = { onUpdateColorQty(idx, it) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = TextStyle(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DeepNavy,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                ),
                                cursorBrush = SolidColor(PrimaryBlue),
                                decorationBox = { inner ->
                                    Box(
                                        modifier = Modifier
                                            .width(42.dp)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(Color.White)
                                            .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(7.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (qtyStr.isBlank()) {
                                            Text("0", fontSize = 13.sp, color = SecondaryTextSlate)
                                        }
                                        inner()
                                    }
                                },
                                modifier = Modifier.testTag("color_stock_input_$idx")
                            )
                            IconButton(onClick = { onStepColorQty(idx, 1) }) {
                                Icon(
                                    Icons.Rounded.AddCircleOutline,
                                    contentDescription = if (isBn) "বাড়ান" else "Increase",
                                    tint = PrimaryBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    colorImeiExpanded.remove(imeiKeyPrefix)
                                    colorStockEntries.removeAt(idx)
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = if (isBn) "মুছুন" else "Remove",
                                    tint = ErrorRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (needsRamRom) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    onClick = { colorImeiExpanded[imeiKeyPrefix] = !isColorImeiOpen },
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (isColorImeiOpen) PrimaryBlue.copy(alpha = 0.10f) else Color(0xFFF8FAFC),
                                    border = BorderStroke(
                                        0.8.dp,
                                        if (isColorImeiOpen) PrimaryBlue.copy(alpha = 0.45f) else Color(0xFFCBD5E1)
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("color_toggle_imei_$idx")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            if (isColorImeiOpen) Icons.Rounded.ExpandLess else Icons.Rounded.Add,
                                            contentDescription = null,
                                            tint = PrimaryBlue,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (isBn) {
                                                if (filledImeiCount > 0) "IMEI ($filledImeiCount/$colorQty)" else "IMEI অ্যাড"
                                            } else {
                                                if (filledImeiCount > 0) "IMEI ($filledImeiCount/$colorQty)" else "Add IMEI"
                                            },
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PrimaryBlue,
                                            maxLines = 1
                                        )
                                    }
                                }
                                if (isColorImeiOpen && colorQty == 0) {
                                    Text(
                                        text = if (isBn) "আগে স্টক সংখ্যা দিন" else "Set stock qty first",
                                        fontSize = 11.5.sp,
                                        color = WarningAmber,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            if (isColorImeiOpen && colorQty > 0) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(end = 10.dp, top = 2.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    for (slot in 0 until colorQty) {
                                        val slotKey = "$imeiKeyPrefix#$slot"
                                        val slotVal = colorImeiValues[slotKey].orEmpty()
                                        OutlinedTextField(
                                            value = slotVal,
                                            onValueChange = { colorImeiValues[slotKey] = it },
                                            label = { Text(text = "$colorName IMEI ${slot + 1}", fontSize = 12.sp) },
                                            placeholder = {
                                                Text(
                                                    text = if (isBn) "লিখুন বা স্ক্যান করুন" else "Enter or scan",
                                                    fontSize = 12.sp
                                                )
                                            },
                                            trailingIcon = {
                                                IconButton(
                                                    onClick = { onRequestColorImeiScan(slotKey, "$colorName IMEI ${slot + 1}") },
                                                    modifier = Modifier.testTag("color_imei_scan_${idx}_$slot")
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.QrCodeScanner,
                                                        contentDescription = if (isBn) "$colorName IMEI ${slot + 1} স্ক্যান করুন" else "Scan $colorName IMEI ${slot + 1}",
                                                        tint = PrimaryBlue,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            },
                                            textStyle = TextStyle(fontSize = 13.5.sp, color = DeepNavy),
                                            colors = whiteFieldColors,
                                            singleLine = true,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth().testTag("color_imei_input_${idx}_$slot")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = if (hasValidationError) ErrorRed.copy(alpha = 0.08f) else Color.White,
            border = BorderStroke(1.dp, if (hasValidationError) ErrorRed.copy(alpha = 0.4f) else BorderLight)
        ) {
            Text(
                text = if (isBn)
                    "উপরের কালার ক্লিক করুন বা নতুন কালার লিখে 'যোগ করুন' বাটনে চাপুন — প্রতি কালারের স্টক ফিল্ড নিচে তৈরি হবে।"
                else
                    "Tap preset colors above or add a custom color — each color gets its own stock input below.",
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = if (hasValidationError) ErrorRed else SecondaryTextSlate,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun ProductCodesSection(
    isBn: Boolean,
    t: com.example.core.util.AppStrings,
    sku: String,
    barcode: String,
    qrCode: String,
    imeiInput: String,
    inputTextStyle: TextStyle,
    inputLabelStyle: TextStyle,
    whiteFieldColors: TextFieldColors,
    onSkuChange: (String) -> Unit,
    onBarcodeChange: (String) -> Unit,
    onQrCodeChange: (String) -> Unit,
    onImeiChange: (String) -> Unit,
    onScanBarcode: () -> Unit,
    onScanQr: () -> Unit,
    onScanImei: () -> Unit
) {
    OutlinedTextField(
        value = sku,
        onValueChange = onSkuChange,
        label = { Text(if (isBn) "SKU / মডেল কোড" else "SKU / Model Code", style = inputLabelStyle) },
        textStyle = inputTextStyle,
        colors = whiteFieldColors,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("product_sku_input")
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = barcode,
            onValueChange = onBarcodeChange,
            label = { Text(t.barcodeLabel, style = inputLabelStyle) },
            textStyle = inputTextStyle,
            colors = whiteFieldColors,
            trailingIcon = {
                IconButton(onClick = onScanBarcode) {
                    Icon(
                        Icons.Rounded.QrCodeScanner,
                        contentDescription = t.scannerTitleBarcode,
                        tint = PrimaryBlue,
                        modifier = Modifier.size(19.dp)
                    )
                }
            },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = qrCode,
            onValueChange = onQrCodeChange,
            label = { Text(t.qrCodeLabel, style = inputLabelStyle) },
            textStyle = inputTextStyle,
            colors = whiteFieldColors,
            trailingIcon = {
                IconButton(onClick = onScanQr) {
                    Icon(
                        Icons.Rounded.QrCode2,
                        contentDescription = t.scannerTitleQr,
                        tint = RoyalBlue,
                        modifier = Modifier.size(19.dp)
                    )
                }
            },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
    }

    OutlinedTextField(
        value = imeiInput,
        onValueChange = onImeiChange,
        label = { Text(if (isBn) "IMEI নাম্বার (ঐচ্ছিক)" else "IMEI Number(s) (Optional)", style = inputLabelStyle) },
        placeholder = {
            Text(
                if (isBn) "IMEI লিখুন বা স্ক্যান করুন (একাধিক হলে কমা দিন)"
                else "Enter or scan IMEI (comma-separated)",
                fontSize = 13.sp
            )
        },
        textStyle = inputTextStyle,
        colors = whiteFieldColors,
        trailingIcon = {
            IconButton(
                onClick = onScanImei,
                modifier = Modifier.testTag("product_imei_scan_btn")
            ) {
                Icon(
                    Icons.Rounded.QrCodeScanner,
                    contentDescription = if (isBn) "IMEI স্ক্যান করুন" else "Scan IMEI",
                    tint = PrimaryBlue,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        minLines = 1,
        maxLines = 3,
        modifier = Modifier.fillMaxWidth().testTag("product_imei_input")
    )
}

@Composable
private fun ProductRamRomSection(
    isBn: Boolean,
    requiresRamRom: Boolean,
    selectedRam: String,
    selectedRom: String,
    showCustomRamInput: Boolean,
    showCustomRomInput: Boolean,
    hasValidationError: Boolean,
    sectionLabelStyle: androidx.compose.ui.text.TextStyle,
    inputTextStyle: androidx.compose.ui.text.TextStyle,
    inputLabelStyle: androidx.compose.ui.text.TextStyle,
    chipLabelStyle: androidx.compose.ui.text.TextStyle,
    whiteFieldColors: TextFieldColors,
    onRamChange: (String) -> Unit,
    onRomChange: (String) -> Unit,
    onToggleCustomRam: () -> Unit,
    onToggleCustomRom: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = if (requiresRamRom) {
                if (isBn) "র‍্যাম (RAM) *" else "RAM *"
            } else {
                if (isBn) "র‍্যাম (RAM) (ঐচ্ছিক)" else "RAM (Optional)"
            },
            style = sectionLabelStyle,
            color = if (requiresRamRom && hasValidationError && selectedRam.isBlank()) ErrorRed else PrimaryBlue
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("4GB", "6GB", "8GB", "12GB", "16GB", "32GB").forEach { ramOpt ->
                FilterChip(
                    selected = selectedRam.equals(ramOpt, true),
                    onClick = {
                        onRamChange(if (!requiresRamRom && selectedRam.equals(ramOpt, true)) "" else ramOpt)
                    },
                    label = { Text(ramOpt, style = chipLabelStyle) },
                    colors = hisabBlueChipColors()
                )
            }
            Surface(
                onClick = onToggleCustomRam,
                shape = RoundedCornerShape(9.dp),
                color = if (showCustomRamInput) PrimaryBlue else Color.White,
                border = BorderStroke(1.dp, PrimaryBlue),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_custom_ram_btn")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (showCustomRamInput) Icons.Rounded.Close else Icons.Rounded.Add,
                        contentDescription = if (isBn) "কাস্টম র‍্যাম যোগ করুন" else "Add custom RAM",
                        tint = if (showCustomRamInput) Color.White else PrimaryBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        if (showCustomRamInput) {
            OutlinedTextField(
                value = selectedRam,
                onValueChange = onRamChange,
                label = {
                    Text(
                        if (requiresRamRom) {
                            if (isBn) "কাস্টম র‍্যাম লিখুন (GB) *" else "Enter Custom RAM (GB) *"
                        } else {
                            if (isBn) "কাস্টম র‍্যাম লিখুন (GB, ঐচ্ছিক)" else "Enter Custom RAM (GB, Optional)"
                        },
                        style = inputLabelStyle
                    )
                },
                textStyle = inputTextStyle,
                placeholder = { Text("24GB", fontSize = 13.sp) },
                colors = whiteFieldColors,
                isError = requiresRamRom && hasValidationError && selectedRam.isBlank(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("product_ram_input")
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = if (requiresRamRom) {
                if (isBn) "রোম / স্টোরেজ (ROM) *" else "ROM / Storage *"
            } else {
                if (isBn) "রোম / স্টোরেজ (ROM) (ঐচ্ছিক)" else "ROM / Storage (Optional)"
            },
            style = sectionLabelStyle,
            color = if (requiresRamRom && hasValidationError && selectedRom.isBlank()) ErrorRed else PrimaryBlue
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("64GB", "128GB", "256GB", "512GB", "1TB").forEach { romOpt ->
                FilterChip(
                    selected = selectedRom.equals(romOpt, true),
                    onClick = {
                        onRomChange(if (!requiresRamRom && selectedRom.equals(romOpt, true)) "" else romOpt)
                    },
                    label = { Text(romOpt, style = chipLabelStyle) },
                    colors = hisabBlueChipColors()
                )
            }
            Surface(
                onClick = onToggleCustomRom,
                shape = RoundedCornerShape(9.dp),
                color = if (showCustomRomInput) PrimaryBlue else Color.White,
                border = BorderStroke(1.dp, PrimaryBlue),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_custom_rom_btn")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (showCustomRomInput) Icons.Rounded.Close else Icons.Rounded.Add,
                        contentDescription = if (isBn) "কাস্টম রোম যোগ করুন" else "Add custom ROM",
                        tint = if (showCustomRomInput) Color.White else PrimaryBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        if (showCustomRomInput) {
            OutlinedTextField(
                value = selectedRom,
                onValueChange = onRomChange,
                label = {
                    Text(
                        if (requiresRamRom) {
                            if (isBn) "কাস্টম রোম / স্টোরেজ লিখুন *" else "Enter Custom ROM / Storage *"
                        } else {
                            if (isBn) "কাস্টম রোম / স্টোরেজ লিখুন (ঐচ্ছিক)" else "Enter Custom ROM / Storage (Optional)"
                        },
                        style = inputLabelStyle
                    )
                },
                textStyle = inputTextStyle,
                placeholder = { Text("2TB", fontSize = 13.sp) },
                colors = whiteFieldColors,
                isError = requiresRamRom && hasValidationError && selectedRom.isBlank(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("product_rom_input")
            )
        }
    }
}

private fun validateAndSaveProduct(
    isBn: Boolean,
    isEdit: Boolean,
    entryDateKey: String,
    selectedCategoryKey: String,
    selectedCompany: String,
    selectedModel: String,
    productName: String,
    selectedRam: String,
    selectedRom: String,
    isColorRequired: Boolean,
    showsRamRom: Boolean,
    requiresRamRom: Boolean,
    colorStockEntries: List<Pair<String, String>>,
    noColorStockQty: String,
    colorImeiValues: Map<String, String>,
    imeiInput: String,
    extraDetails: String,
    purchasePrice: String,
    sellingPrice: String,
    minStock: String,
    sku: String,
    barcode: String,
    qrCode: String,
    fixedUnit: String,
    pickedUri: Uri?,
    supplierName: String,
    supplierPhone: String,
    cashPaidText: String,
    cashPaidEdited: Boolean,
    onSave: (
        name: String,
        category: String,
        sku: String,
        barcode: String,
        qrCode: String,
        purchasePrice: Double,
        sellingPrice: Double,
        stockQty: Double,
        unit: String,
        minStock: Double,
        description: String,
        pickedUri: Uri?,
        entryDateKey: String,
        supplierName: String,
        supplierPhone: String,
        cashPaid: Double?
    ) -> Unit
): String? {
    val sell = CurrencyFormatter.parseAmount(sellingPrice) ?: 0.0
    val cleanCompany = selectedCompany.trim()
    val rawModel = selectedModel.trim()
    val colorStockMap = linkedMapOf<String, Int>()
    colorStockEntries.forEach { (cName, qtyStr) ->
        val cleanC = cName.trim()
        val q = (CurrencyFormatter.parseAmount(qtyStr) ?: 0.0).toInt().coerceAtLeast(0)
        if (cleanC.isNotBlank()) {
            colorStockMap[cleanC] = (colorStockMap[cleanC] ?: 0) + q
        }
    }
    val cleanColor = colorStockMap.keys.joinToString(", ")
    val computedTotalQty = if (colorStockMap.isNotEmpty()) {
        colorStockMap.values.sum().toDouble()
    } else {
        (CurrencyFormatter.parseAmount(noColorStockQty) ?: 0.0).coerceAtLeast(0.0)
    }
    val cleanRam = if (showsRamRom) selectedRam.trim() else ""
    val cleanRom = if (showsRamRom) selectedRom.trim() else ""
    val resolvedModel = when {
        rawModel.isNotBlank() -> rawModel
        !requiresRamRom && productName.isNotBlank() -> productName.trim()
        else -> ""
    }
    val finalName = ProductSpecUtils.stripSpecSuffix(
        productName.trim().ifBlank {
            listOf(cleanCompany, resolvedModel).filter { it.isNotBlank() }.joinToString(" ")
        }
    )
    return when {
        entryDateKey.isBlank() ->
            if (isBn) "অনুগ্রহ করে এন্ট্রি তারিখ সিলেক্ট করুন।" else "Please select an entry date."
        resolvedModel.isBlank() ->
            if (isBn) "মডেল বা পণ্যের নাম লিখুন।" else "Please specify the product model."
        isColorRequired && colorStockMap.isEmpty() ->
            if (isBn) "কমপক্ষে একটি কালার যোগ করুন।" else "Please add at least one color."
        computedTotalQty <= 0.0 -> {
            if (colorStockMap.isNotEmpty()) {
                if (isBn) "কালারের পাশে স্টক সংখ্যা (১ বা তার বেশি) লিখুন।"
                else "Please enter stock quantity (>= 1) for the added color(s)."
            } else {
                if (isBn) "স্টক সংখ্যা (১ বা তার বেশি) লিখুন।"
                else "Please enter stock quantity (>= 1)."
            }
        }
        requiresRamRom && cleanRam.isBlank() ->
            if (isBn) "র‍্যাম (RAM) সিলেক্ট বা লিখুন।" else "Please specify RAM."
        requiresRamRom && cleanRom.isBlank() ->
            if (isBn) "রোম / স্টোরেজ (ROM) সিলেক্ট বা লিখুন।" else "Please specify ROM / Storage."
        finalName.isBlank() ->
            if (isBn) "পণ্যের নাম লিখুন।" else "Please enter the product name."
        sell <= 0.0 ->
            if (isBn) "সঠিক বিক্রয়মূল্য (০ এর বেশি) লিখুন।" else "Please enter a valid selling price (> 0)."
        else -> {
            val catObj = ElectronicsCatalog.categories.firstOrNull { it.key == selectedCategoryKey }
            val catLabel = catObj?.key ?: selectedCategoryKey
            val perColorImeis = buildList {
                colorStockEntries.forEach { (cName, qtyStr) ->
                    val q = (CurrencyFormatter.parseAmount(qtyStr) ?: 0.0).toInt().coerceAtLeast(0)
                    val prefix = cName.trim().lowercase()
                    val vals = (0 until q)
                        .mapNotNull { slot -> colorImeiValues["$prefix#$slot"]?.trim()?.takeIf { it.isNotBlank() } }
                    if (vals.isNotEmpty()) {
                        add("${cName.trim()}: ${vals.joinToString(", ")}")
                    }
                }
                val generalImei = imeiInput.trim()
                if (generalImei.isNotBlank()) add(generalImei)
            }.joinToString(", ")
            val desc = ProductSpecUtils.encodeDescription(
                brand = cleanCompany,
                model = resolvedModel,
                color = cleanColor,
                ram = cleanRam,
                rom = cleanRom,
                details = extraDetails,
                date = entryDateKey,
                imei = perColorImeis,
                colorStock = colorStockMap,
                includeRamRom = showsRamRom && (cleanRam.isNotBlank() || cleanRom.isNotBlank())
            )
            val buyRate = CurrencyFormatter.parseAmount(purchasePrice) ?: 0.0
            val computedTotalCost = CurrencyFormatter.round2(computedTotalQty * buyRate)
            val computedCashPaid = if (!isEdit && computedTotalCost > 0.0) {
                val rawPaid = if (cashPaidEdited) {
                    (CurrencyFormatter.parseAmount(cashPaidText) ?: 0.0).coerceAtLeast(0.0)
                } else {
                    computedTotalCost
                }
                rawPaid.coerceAtMost(computedTotalCost)
            } else null
            onSave(
                finalName,
                catLabel,
                sku,
                barcode,
                qrCode,
                buyRate,
                sell,
                computedTotalQty,
                fixedUnit,
                CurrencyFormatter.parseAmount(minStock) ?: 5.0,
                desc,
                pickedUri,
                entryDateKey,
                supplierName.trim(),
                supplierPhone.trim(),
                computedCashPaid
            )
            null
        }
    }
}

@Composable
private fun ProductDetailsDialog(
    product: ProductDto,
    languageCode: String,
    canViewPurchasePrice: Boolean,
    onViewCodes: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    stockMovements: List<com.example.core.model.StockMovementDto> = emptyList(),
    stockVouchers: List<com.example.core.model.StockEntryVoucherDto> = emptyList()
) {
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    val displayName = remember(product.name) { ProductSpecUtils.stripSpecSuffix(product.name) }
    val spec = remember(product.id, product.name, product.description) { ProductSpecUtils.parseProductSpec(product) }
    val effectiveColorStock = remember(spec.colorStock, spec.color, product.id, product.stockQuantity, stockMovements, stockVouchers) {
        ProductSpecUtils.resolveColorStockForProduct(product, spec, stockMovements, stockVouchers)
    }
    val detailColorList = remember(spec.color, effectiveColorStock) {
        (parseProductColors(spec.color) + effectiveColorStock.keys.toList())
            .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
    }
    val detailColorImeis = remember(spec.imei) {
        ProductSpecUtils.parseColorImeis(spec.imei)
    }
    val brandVal = remember(spec.brand, product.name, product.description) {
        spec.brand.ifBlank { ElectronicsCatalog.inferBrandFromProductName(product.name, product.description) }
    }
    val ramDisplay = remember(spec.ram) { ProductSpecUtils.formatMemoryGb(spec.ram) }
    val romDisplay = remember(spec.rom) { ProductSpecUtils.formatMemoryGb(spec.rom) }
    val catIcon = remember(product.categoryName, product.name, product.description) {
        productCategoryIcon(product.categoryName, product.name, product.description)
    }
    val isLow = product.stockQuantity <= product.minStock
    val qtyText = if (product.stockQuantity % 1.0 == 0.0) product.stockQuantity.toInt().toString() else product.stockQuantity.toString()
    val minQtyText = if (product.minStock % 1.0 == 0.0) product.minStock.toInt().toString() else product.minStock.toString()
    val totalSellingStockVal = (product.stockQuantity.coerceAtLeast(0.0) * product.sellingPrice).coerceAtLeast(0.0)
    val totalCostStockVal = product.purchasePrice?.takeIf { it > 0.0 }?.let {
        (product.stockQuantity.coerceAtLeast(0.0) * it).coerceAtLeast(0.0)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .widthIn(max = 620.dp)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "পণ্যের বিস্তারিত তথ্য" else "Product Details",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = PrimaryBlue
                        )
                        val detailDisplayCategory = resolveDisplayCategoryName(product.categoryName, product.name, product.description, isBn)
                        Text(
                            text = listOf(detailDisplayCategory, brandVal).filter { it.isNotBlank() }.distinct().joinToString(" • "),
                            style = MaterialTheme.typography.labelLarge,
                            color = SecondaryTextSlate,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = t.close)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Hero Product Section (clean name without brackets!)
                    HisabNexaCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = if (isLow) Color(0xFFFFF5F5) else PrimaryBlue.copy(alpha = 0.05f),
                        borderColor = if (isLow) ErrorRed.copy(alpha = 0.30f) else PrimaryBlue.copy(alpha = 0.18f),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!product.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = product.imageUrl,
                                    contentDescription = displayName,
                                    modifier = Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(PrimaryBlue.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(catIcon, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(38.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (spec.model.isNotBlank() && !displayName.contains(spec.model, ignoreCase = true)) {
                                    Text(
                                        text = "${if (isBn) "মডেল" else "Model"}: ${spec.model}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SecondaryTextSlate,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                StatusPillBadge(
                                    label = if (isLow) {
                                        if (isBn) "কম স্টক: $qtyText ${product.unit}" else "Low Stock: $qtyText ${product.unit}"
                                    } else {
                                        "${t.stockLabel}: $qtyText ${product.unit}"
                                    },
                                    color = if (isLow) ErrorRed else SuccessGreen
                                )
                            }
                        }
                    }

                    // Highlighted Memory (RAM / ROM) Tiles
                    if (ramDisplay.isNotBlank() || romDisplay.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (ramDisplay.isNotBlank()) {
                                HisabNexaCard(
                                    modifier = Modifier.weight(1f),
                                    containerColor = PrimaryBlue.copy(alpha = 0.08f),
                                    borderColor = PrimaryBlue.copy(alpha = 0.25f),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = if (isBn) "র‍্যাম (RAM)" else "RAM",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SecondaryTextSlate,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = ramDisplay,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = PrimaryBlue,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                            if (romDisplay.isNotBlank()) {
                                HisabNexaCard(
                                    modifier = Modifier.weight(1f),
                                    containerColor = RoyalBlue.copy(alpha = 0.08f),
                                    borderColor = RoyalBlue.copy(alpha = 0.25f),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = if (isBn) "রম / স্টোরেজ (ROM)" else "ROM / Storage",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SecondaryTextSlate,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = romDisplay,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = RoyalBlue,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }

                    // Dedicated Color Section (shows every color & per-color stock counts when available!)
                    if (effectiveColorStock.isNotEmpty() || detailColorList.isNotEmpty() || spec.color.isNotBlank()) {
                        val mergedDetailColors = if (detailColorList.isNotEmpty()) {
                            detailColorList
                        } else {
                            effectiveColorStock.keys.toList()
                        }
                        HisabNexaCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = MaterialTheme.colorScheme.surface,
                            borderColor = BorderLight,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val count = mergedDetailColors.size.coerceAtLeast(1)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) "কালার / রঙ ও স্টক (${DateUtils.localizeDigits(count.toString(), "bn")}টি)" else "Colors & Stock ($count)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PrimaryBlue
                                    )
                                    Text(
                                        text = if (isBn) "মোট ${DateUtils.localizeDigits(qtyText, "bn")} ${product.unit}" else "Total $qtyText ${product.unit}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = SecondaryTextSlate
                                    )
                                }
                                when {
                                    effectiveColorStock.isNotEmpty() -> {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            mergedDetailColors.forEach { colorName ->
                                                val cQty = findColorStockQty(colorName, effectiveColorStock)
                                                val isColorOutOfStock = cQty != null && cQty <= 0
                                                val swatch = resolveColorSwatch(colorName)
                                                val mappedImeis = ProductSpecUtils.findColorImeis(colorName, detailColorImeis)
                                                Surface(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .alpha(if (isColorOutOfStock) 0.48f else 1f),
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (isColorOutOfStock) {
                                                        Color(0xFFF1F5F9)
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                                    },
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isColorOutOfStock) Color(0xFFCBD5E1) else BorderLight
                                                    )
                                                ) {
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(13.dp)
                                                                        .clip(CircleShape)
                                                                        .background(swatch)
                                                                        .border(1.dp, Color(0xFF94A3B8), CircleShape)
                                                                )
                                                                Text(
                                                                    text = colorName,
                                                                    fontSize = 12.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = MaterialTheme.colorScheme.onSurface
                                                                )
                                                            }
                                                            Text(
                                                                text = if (cQty != null) {
                                                                    if (isBn) "${DateUtils.localizeDigits(cQty.toString(), "bn")} পিস" else "$cQty Pcs"
                                                                } else {
                                                                    if (isBn) "আলাদা সংখ্যা নেই" else "Not split"
                                                                },
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.ExtraBold,
                                                                color = when {
                                                                    cQty == null -> SecondaryTextSlate
                                                                    isColorOutOfStock -> ErrorRed
                                                                    else -> PrimaryBlue
                                                                }
                                                            )
                                                        }
                                                        if (mappedImeis.isNotEmpty()) {
                                                            Row(
                                                                verticalAlignment = Alignment.Top,
                                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                                modifier = Modifier.padding(start = 21.dp)
                                                            ) {
                                                                Text(
                                                                    text = "IMEI:",
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = if (isColorOutOfStock) SecondaryTextSlate else PrimaryBlue
                                                                )
                                                                Text(
                                                                    text = mappedImeis.joinToString(", "),
                                                                    fontSize = 11.sp,
                                                                    lineHeight = 14.sp,
                                                                    fontWeight = FontWeight.Medium,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    mergedDetailColors.isNotEmpty() -> {
                                        ProductColorSwatchFlow(
                                            colors = mergedDetailColors,
                                            colorStock = effectiveColorStock,
                                            colorImeis = detailColorImeis,
                                            isBn = isBn
                                        )
                                        if (mergedDetailColors.size > 1) {
                                            Text(
                                                text = if (isBn)
                                                    "মোট স্টক ${DateUtils.localizeDigits(qtyText, "bn")} ${product.unit} • আলাদা কালারভিত্তিক সংখ্যা সার্ভারে যুক্ত করা হয়নি।"
                                                else
                                                    "Total stock $qtyText ${product.unit} • Per-color breakdown was not recorded on the server.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SecondaryTextSlate
                                            )
                                            OutlinedButton(
                                                onClick = onEdit,
                                                modifier = Modifier
                                                    .padding(top = 2.dp)
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("set_color_stock_btn_${product.id}"),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Edit,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = if (isBn) "কালারভিত্তিক স্টক সেট করুন" else "Set per-color stock",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    else -> {
                                        Text(
                                            text = spec.color,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Pricing & Stock Card
                    HisabNexaCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        borderColor = BorderLight,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (isBn) "দাম ও স্টক হিসাব" else "Pricing & Stock Summary",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = PrimaryBlue
                            )
                            ProductDetailInfoRow(
                                label = t.sellPriceLabel,
                                value = CurrencyFormatter.bdt(product.sellingPrice),
                                valueColor = PrimaryBlue,
                                bold = true
                            )
                            if (canViewPurchasePrice && product.purchasePrice != null) {
                                ProductDetailInfoRow(
                                    label = t.costLabel,
                                    value = CurrencyFormatter.bdt(product.purchasePrice),
                                    valueColor = SecondaryTextSlate,
                                    bold = true
                                )
                                val unitProfit = CurrencyFormatter.round2(product.sellingPrice - product.purchasePrice)
                                ProductDetailInfoRow(
                                    label = if (isBn) "প্রতি পিস লাভ" else "Unit Profit",
                                    value = CurrencyFormatter.bdt(unitProfit),
                                    valueColor = if (unitProfit >= 0) SuccessGreen else ErrorRed,
                                    bold = true
                                )
                                if (totalCostStockVal != null) {
                                    ProductDetailInfoRow(
                                        label = if (isBn) "মোট স্টক মূল্য (ক্রয়)" else "Total Stock Value (Cost)",
                                        value = CurrencyFormatter.bdt(totalCostStockVal),
                                        valueColor = PrimaryBlue,
                                        bold = true
                                    )
                                }
                            }
                            ProductDetailInfoRow(
                                label = if (isBn) "মোট স্টক মূল্য (বিক্রয়)" else "Total Stock Value (Sell)",
                                value = CurrencyFormatter.bdt(totalSellingStockVal),
                                valueColor = SuccessGreen,
                                bold = true
                            )
                            ProductDetailInfoRow(
                                label = if (isBn) "বর্তমান স্টক" else "Current Stock",
                                value = "$qtyText ${product.unit}",
                                valueColor = if (isLow) ErrorRed else SuccessGreen,
                                bold = true
                            )
                            ProductDetailInfoRow(
                                label = t.minStockLabel,
                                value = "$minQtyText ${product.unit}"
                            )
                        }
                    }

                    // Additional Specs & Notes Card
                    HisabNexaCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.surface,
                        borderColor = BorderLight,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(
                                text = if (isBn) "অতিরিক্ত তথ্য" else "Specifications & Info",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = PrimaryBlue
                            )
                            ProductDetailInfoRow(
                                if (isBn) "ক্যাটাগরি" else "Category",
                                resolveDisplayCategoryName(product.categoryName, product.name, product.description, isBn)
                            )
                            if (brandVal.isNotBlank()) {
                                ProductDetailInfoRow(if (isBn) "ব্র্যান্ড / কোম্পানি" else "Brand / Company", brandVal)
                            }
                            if (spec.model.isNotBlank()) {
                                ProductDetailInfoRow(if (isBn) "মডেল" else "Model", spec.model)
                            }
                            if (ramDisplay.isNotBlank()) {
                                ProductDetailInfoRow(if (isBn) "র‍্যাম (RAM)" else "RAM", ramDisplay, bold = true)
                            }
                            if (romDisplay.isNotBlank()) {
                                ProductDetailInfoRow(if (isBn) "রম / স্টোরেজ (ROM)" else "ROM / Storage", romDisplay, bold = true)
                            }
                            if (spec.details.isNotBlank()) {
                                ProductDetailInfoRow(if (isBn) "বিস্তারিত বিবরণ" else "Details", spec.details)
                            }
                            val entryDateStr = spec.date.ifBlank { DateUtils.shortDateTime(product.createdAt) }
                            if (entryDateStr.isNotBlank() && entryDateStr != "-") {
                                ProductDetailInfoRow(if (isBn) "এন্ট্রি তারিখ" else "Entry Date", entryDateStr)
                            }
                        }
                    }

                    // Codes & View Codes Button
                    HisabNexaCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.surface,
                        borderColor = BorderLight,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(
                                text = if (isBn) "কোড ও বারকোড" else "SKU & Codes",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = PrimaryBlue
                            )
                            ProductDetailInfoRow(t.skuLabel, product.sku.ifBlank { "-" })
                            ProductDetailInfoRow(t.barcodeLabel, product.barcode.ifBlank { "-" })
                            ProductDetailInfoRow(t.qrCodeLabel, product.qrCode.ifBlank { "-" })
                            if (spec.imei.isNotBlank()) {
                                ProductDetailInfoRow(if (isBn) "IMEI নাম্বার" else "IMEI Number", spec.imei, bold = true)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = onViewCodes,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(t.viewCodes, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.weight(0.9f).height(48.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(t.delete, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onEdit,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryBlue),
                        border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("edit_product_detail_btn")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(if (isBn) "এডিট" else "Edit", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(t.close, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductDetailInfoRow(
    label: String,
    value: String,
    valueColor: Color = PrimaryTextNavy,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = SecondaryTextSlate,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(0.9f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = valueColor,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Bold,
            modifier = Modifier.weight(1.3f)
        )
    }
}

@Composable
fun InventoryScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn",
    onOpenStockReport: () -> Unit = {}
) {
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    var adjustTarget by remember { mutableStateOf<ProductDto?>(null) }
    var deleteTarget by remember { mutableStateOf<ProductDto?>(null) }
    var detailTarget by remember { mutableStateOf<ProductDto?>(null) }
    var editTarget by remember { mutableStateOf<ProductDto?>(null) }
    var inspectCodesProduct by remember { mutableStateOf<ProductDto?>(null) }
    val listState = rememberLazyListState()
    var visibleProductsCount by remember { mutableIntStateOf(30) }
    var visibleMovementsCount by remember { mutableIntStateOf(30) }

    val uniqueProducts = remember(state.products) { state.products.distinctBy { it.id } }
    val lowStockList = remember(uniqueProducts) { uniqueProducts.filter { it.stockQuantity <= it.minStock } }
    val totalPieces = remember(uniqueProducts) { uniqueProducts.sumOf { it.stockQuantity.coerceAtLeast(0.0) } }
    val costValuation = remember(uniqueProducts) {
        uniqueProducts.sumOf {
            val unitCost = it.purchasePrice?.takeIf { p -> p > 0.0 } ?: it.sellingPrice
            (it.stockQuantity.coerceAtLeast(0.0) * unitCost).coerceAtLeast(0.0)
        }
    }
    val retailValuation = remember(uniqueProducts) {
        uniqueProducts.sumOf {
            (it.stockQuantity.coerceAtLeast(0.0) * it.sellingPrice).coerceAtLeast(0.0)
        }
    }
    val uniqueMovements = remember(state.stockMovements) { state.stockMovements.distinctBy { it.id } }
    val pagedProducts = remember(uniqueProducts, visibleProductsCount) { uniqueProducts.take(visibleProductsCount) }
    val pagedMovements = remember(uniqueMovements, visibleMovementsCount) { uniqueMovements.take(visibleMovementsCount) }
    val hasMoreLocalProducts = uniqueProducts.size > visibleProductsCount
    val hasMoreLocalMovements = uniqueMovements.size > visibleMovementsCount

    val shouldLoadMoreInv by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 4
        }
    }
    LaunchedEffect(
        shouldLoadMoreInv,
        hasMoreLocalProducts,
        hasMoreLocalMovements,
        state.hasMoreMovements,
        state.isLoadingMoreMovements
    ) {
        if (shouldLoadMoreInv) {
            if (hasMoreLocalProducts) {
                visibleProductsCount += 30
            } else if (hasMoreLocalMovements) {
                visibleMovementsCount += 30
            } else if (state.hasMoreMovements && !state.isLoadingMoreMovements) {
                vm.loadMoreStockMovements()
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    t.inventory,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onOpenStockReport,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                    modifier = Modifier.testTag("inventory_stock_report_btn")
                ) {
                    Icon(Icons.Rounded.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (languageCode == "bn") "স্টক রিপোর্ট ও ভাউচার" else "Stock Report",
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.capabilities.canViewPurchasePrice) {
                        KpiStatCard(
                            title = t.costStockValueLabel,
                            value = CurrencyFormatter.bdt(costValuation),
                            icon = Icons.Rounded.AccountBalanceWallet,
                            accentColor = PrimaryBlue,
                            subtitle = "${totalPieces.toInt()} ${if (languageCode == "bn") "পিস" else "pcs"}",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    KpiStatCard(
                        title = t.sellingStockValueLabel,
                        value = CurrencyFormatter.bdt(retailValuation),
                        icon = Icons.Rounded.Inventory,
                        accentColor = SuccessGreen,
                        subtitle = "${state.products.size} ${t.products}",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiStatCard(
                        title = t.totalStockQtyLabel,
                        value = "${totalPieces.toInt()} ${if (languageCode == "bn") "পিস" else "pcs"}",
                        icon = Icons.Rounded.Inventory2,
                        accentColor = RoyalBlue,
                        modifier = Modifier.weight(1f)
                    )
                    KpiStatCard(
                        title = t.lowStock,
                        value = "${lowStockList.size}",
                        icon = Icons.Rounded.WarningAmber,
                        accentColor = ErrorRed,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (lowStockList.isNotEmpty()) {
            item {
                HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                    Text(t.lowStock, fontWeight = FontWeight.Bold, color = ErrorRed)
                    Spacer(modifier = Modifier.height(6.dp))
                    lowStockList.forEach { p ->
                        Text("• ${ProductSpecUtils.stripSpecSuffix(p.name)}: ${p.stockQuantity} ${p.unit} (Min: ${p.minStock})", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            SectionHeader(if (languageCode == "bn") "বর্তমান স্টক তালিকা" else "Current Stock Levels")
        }
        items(pagedProducts, key = { it.id }) { p ->
            val unitVal = if (state.capabilities.canViewPurchasePrice) {
                p.purchasePrice?.coerceAtLeast(0.0) ?: 0.0
            } else {
                p.sellingPrice
            }
            val stockVal = (p.stockQuantity.coerceAtLeast(0.0) * unitVal).coerceAtLeast(0.0)
            val invQtyText = if (p.stockQuantity % 1.0 == 0.0) p.stockQuantity.toInt().toString() else p.stockQuantity.toString()
            val invIsLow = p.stockQuantity <= p.minStock
            val displayName = remember(p.name) { ProductSpecUtils.stripSpecSuffix(p.name) }
            val spec = remember(p.id, p.name, p.description) { ProductSpecUtils.parseProductSpec(p) }
            val effectiveColorStock = remember(spec.colorStock, spec.color, p.id, p.stockQuantity, state.stockMovements, state.stockVouchers) {
                ProductSpecUtils.resolveColorStockForProduct(p, spec, state.stockMovements, state.stockVouchers)
            }
            val colorList = remember(spec.color, effectiveColorStock) {
                (parseProductColors(spec.color) + effectiveColorStock.keys.toList())
                    .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
            }
            val ramRomLine = remember(spec.ram, spec.rom, isBn) {
                ProductSpecUtils.ramRomDisplayLine(spec, isBn)
            }
            val displayCategory = remember(p.categoryName, p.name, p.description, isBn) {
                resolveDisplayCategoryName(p.categoryName, p.name, p.description, isBn)
            }
            val catIcon = remember(p.categoryName, p.name, p.description) { productCategoryIcon(p.categoryName, p.name, p.description) }
            val subtitleText = remember(displayCategory, p.sku, spec.brand) {
                listOf(spec.brand, displayCategory, p.sku).filter { it.isNotBlank() }.distinct().take(2).joinToString(" • ")
            }

            HisabNexaCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inventory_stock_card_${p.id}"),
                containerColor = if (invIsLow) Color(0xFFFFF8F8) else MaterialTheme.colorScheme.surface,
                borderColor = if (invIsLow) ErrorRed.copy(alpha = 0.28f) else BorderLight,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                onClick = { detailTarget = p }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!p.imageUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = p.imageUrl,
                                contentDescription = displayName,
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(PrimaryBlue.copy(alpha = 0.10f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = catIcon,
                                    contentDescription = displayCategory,
                                    tint = PrimaryBlue,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = displayName,
                                fontWeight = FontWeight.ExtraBold,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (ramRomLine.isNotBlank()) {
                                Text(
                                    text = ramRomLine,
                                    fontSize = 11.5.sp,
                                    lineHeight = 14.sp,
                                    color = PrimaryBlue,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (subtitleText.isNotBlank()) {
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        StatusPillBadge(
                            label = "$invQtyText ${p.unit}",
                            color = if (invIsLow) ErrorRed else SuccessGreen
                        )
                    }

                    if (colorList.isNotEmpty() || effectiveColorStock.isNotEmpty()) {
                        ProductColorSwatchStrip(
                            colors = colorList,
                            colorStock = effectiveColorStock,
                            isBn = isBn
                        )
                    }

                    HorizontalDivider(color = Color(0xFFE2E8F0).copy(alpha = 0.7f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${t.totalStockValueTitle}: ${CurrencyFormatter.bdt(stockVal)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = PrimaryBlue,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.capabilities.canManageInventory) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(
                                    onClick = { adjustTarget = p },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(if (languageCode == "bn") "সমন্বয়" else "Adjust", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                                IconButton(
                                    onClick = { deleteTarget = p },
                                    modifier = Modifier.testTag("inventory_delete_product_${p.id}")
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = t.delete, tint = ErrorRed)
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            SectionHeader(
                title = if (languageCode == "bn") "সাম্প্রতিক স্টক পরিবর্তন" else "Recent Stock Movements",
                actionText = if (languageCode == "bn") "সব রিপোর্ট >" else "Full Report >",
                onAction = onOpenStockReport
            )
        }
        items(pagedMovements, key = { "mv-${it.id}" }) { m ->
            HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(m.movementType.replace("_", " ").uppercase(), fontWeight = FontWeight.SemiBold)
                        Text("${DateUtils.shortDateTime(m.createdAt)} • ${m.note}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "${if (m.quantityDelta >= 0) "+" else ""}${m.quantityDelta} (${m.stockAfter})",
                        color = if (m.quantityDelta >= 0) SuccessGreen else ErrorRed,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        if (state.isLoadingMoreMovements || hasMoreLocalProducts || hasMoreLocalMovements) {
            item(key = "inv_loading_more") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = PrimaryBlue
                    )
                }
            }
        } else if (uniqueMovements.size > 10) {
            item(key = "inv_end_footer") {
                Text(
                    text = if (languageCode == "bn") "সব স্টক ইতিহাস দেখানো হয়েছে (${uniqueMovements.size}টি)" else "No more stock records (${uniqueMovements.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = SecondaryTextSlate,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }

    detailTarget?.let { prod ->
        ProductDetailsDialog(
            product = prod,
            languageCode = languageCode,
            canViewPurchasePrice = prod.canViewPurchasePrice && state.capabilities.canViewPurchasePrice,
            stockMovements = state.stockMovements,
            stockVouchers = state.stockVouchers,
            onViewCodes = {
                detailTarget = null
                inspectCodesProduct = prod
            },
            onEdit = {
                detailTarget = null
                editTarget = prod
            },
            onDelete = {
                detailTarget = null
                deleteTarget = prod
            },
            onDismiss = { detailTarget = null }
        )
    }

    inspectCodesProduct?.let { prod ->
        val qrBitmap = remember(prod.qrCode) { BarcodeQrGenerator.generateQrBitmap(prod.qrCode.ifBlank { prod.sku }) }
        val barBitmap = remember(prod.barcode) { BarcodeQrGenerator.generateBarcodeBitmap(prod.barcode.ifBlank { prod.sku }) }
        AlertDialog(
            onDismissRequest = { inspectCodesProduct = null },
            title = { Text(ProductSpecUtils.stripSpecSuffix(prod.name), fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    if (barBitmap != null) {
                        Text("${t.barcodeLabel}: ${prod.barcode}", style = MaterialTheme.typography.labelMedium)
                        Image(bitmap = barBitmap.asImageBitmap(), contentDescription = t.barcodeLabel, modifier = Modifier.fillMaxWidth().height(90.dp))
                    }
                    if (qrBitmap != null) {
                        Text("${t.qrCodeLabel}: ${prod.qrCode}", style = MaterialTheme.typography.labelMedium)
                        Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = t.qrCodeLabel, modifier = Modifier.size(160.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { inspectCodesProduct = null }) { Text(t.done) } }
        )
    }

    editTarget?.let { editing ->
        AddProductDialog(
            languageCode = languageCode,
            canViewPurchasePrice = state.capabilities.canViewPurchasePrice,
            defaultDateKey = state.selectedDateKey,
            initialProduct = editing,
            onSave = { name, category, sku, barcode, qrCode, purchasePrice, sellPrice, stockQty, unit, minStock, desc, uri, _, _, _, _ ->
                vm.updateProduct(
                    productId = editing.id,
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
                editTarget = null
            },
            onDismiss = { editTarget = null }
        )
    }

    adjustTarget?.let { prod ->
        var type by remember { mutableStateOf("stock_in") }
        var qty by remember { mutableStateOf("1") }
        val existingSpec = remember(prod.id, prod.description) { ProductSpecUtils.parseSpec(prod.description) }
        val adjustNeedsRamRom = remember(prod.categoryName, prod.name) {
            ProductSpecUtils.isRamRomCategory(prod.categoryName, prod.name)
        }
        var adjustDateKey by remember(prod.id) { mutableStateOf(state.selectedDateKey.ifBlank { DateUtils.todayKey() }) }
        var showAdjustDatePicker by remember { mutableStateOf(false) }
        var adjustModel by remember(prod.id) { mutableStateOf(existingSpec.model.ifBlank { ProductSpecUtils.stripSpecSuffix(prod.name) }) }
        var adjustColor by remember(prod.id) { mutableStateOf(existingSpec.color) }
        var adjustRam by remember(prod.id) { mutableStateOf(existingSpec.ram) }
        var adjustRom by remember(prod.id) { mutableStateOf(existingSpec.rom) }
        var adjustPurchasePrice by remember(prod.id) {
            mutableStateOf(
                if (state.capabilities.canViewPurchasePrice) {
                    prod.purchasePrice?.takeIf { it > 0.0 }?.let {
                        if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                    }.orEmpty()
                } else ""
            )
        }
        var note by remember { mutableStateOf("") }
        var adjustError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { adjustTarget = null },
            title = { Text("${prod.name} — ${t.inventory}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).imePadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "stock_in" to (if (languageCode == "bn") "স্টক ইন" else "Stock In"),
                            "stock_out" to (if (languageCode == "bn") "স্টক আউট" else "Stock Out"),
                            "damaged" to (if (languageCode == "bn") "নষ্ট/ক্ষতি" else "Damaged")
                        ).forEach { (k, l) ->
                            FilterChip(
                                selected = type == k,
                                onClick = {
                                    type = k
                                    adjustError = null
                                },
                                label = { Text(l) },
                                colors = hisabBlueChipColors()
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { showAdjustDatePicker = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (languageCode == "bn") "তারিখ *: ${DateUtils.displayDate(adjustDateKey, languageCode)}"
                            else "Date *: ${DateUtils.displayDate(adjustDateKey, languageCode)}",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = qty,
                            onValueChange = { qty = it },
                            label = { Text(t.stockQtyLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("adjust_stock_qty_input")
                        )
                        if (type == "stock_in" && state.capabilities.canViewPurchasePrice) {
                            OutlinedTextField(
                                value = adjustPurchasePrice,
                                onValueChange = { adjustPurchasePrice = it },
                                label = { Text(t.purchasePriceLabel) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("adjust_stock_purchase_price_input")
                            )
                        }
                    }
                    if (type == "stock_in") {
                        OutlinedTextField(
                            value = adjustModel,
                            onValueChange = {
                                adjustModel = it
                                adjustError = null
                            },
                            label = { Text(if (languageCode == "bn") "মডেল *" else "Model *") },
                            isError = adjustError != null && adjustModel.isBlank(),
                            singleLine = true,
                            modifier = Modifier.testTag("adjust_stock_model_input")
                        )
                        OutlinedTextField(
                            value = adjustColor,
                            onValueChange = {
                                adjustColor = it
                                adjustError = null
                            },
                            label = { Text(if (languageCode == "bn") "কালার / রঙ *" else "Color *") },
                            isError = adjustError != null && adjustColor.isBlank(),
                            singleLine = true,
                            modifier = Modifier.testTag("adjust_stock_color_input")
                        )
                        if (adjustNeedsRamRom) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = adjustRam,
                                    onValueChange = {
                                        adjustRam = it
                                        adjustError = null
                                    },
                                    label = { Text(if (languageCode == "bn") "র‍্যাম *" else "RAM *") },
                                    placeholder = { Text("8GB") },
                                    isError = adjustError != null && adjustRam.isBlank(),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = adjustRom,
                                    onValueChange = {
                                        adjustRom = it
                                        adjustError = null
                                    },
                                    label = { Text(if (languageCode == "bn") "রোম *" else "ROM *") },
                                    placeholder = { Text("128GB") },
                                    isError = adjustError != null && adjustRom.isBlank(),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(if (languageCode == "bn") "কারণ / নোট" else "Reason / Note") }
                    )
                    adjustError?.let { err ->
                        Text(
                            text = err,
                            color = ErrorRed,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val q = CurrencyFormatter.parseAmount(qty) ?: 0.0
                    if (adjustDateKey.isBlank()) {
                        adjustError = if (languageCode == "bn") "তারিখ সিলেক্ট করুন।" else "Please select date."
                    } else if (q <= 0.0) {
                        adjustError = if (languageCode == "bn") "সঠিক পরিমাণ দিন।" else "Enter valid quantity."
                    } else if (type == "stock_in" && (adjustModel.isBlank() || adjustColor.isBlank())) {
                        adjustError = if (languageCode == "bn") "স্টক ইন এন্ট্রির জন্য মডেল ও কালার দিন।" else "Please specify Model and Color."
                    } else if (type == "stock_in" && adjustNeedsRamRom && (adjustRam.isBlank() || adjustRom.isBlank())) {
                        adjustError = if (languageCode == "bn") "র‍্যাম ও রোম (RAM/ROM) দেওয়া বাধ্যতামূলক।" else "Please specify RAM and ROM."
                    } else {
                        val delta = if (type == "stock_in") q else -q
                        val fullNote = if (type == "stock_in") {
                            ProductSpecUtils.encodeDescription(
                                brand = existingSpec.brand,
                                model = adjustModel.trim(),
                                color = adjustColor.trim(),
                                ram = if (adjustNeedsRamRom) adjustRam.trim() else "",
                                rom = if (adjustNeedsRamRom) adjustRom.trim() else "",
                                details = note.trim().ifBlank { existingSpec.details },
                                date = adjustDateKey,
                                includeRamRom = adjustNeedsRamRom
                            )
                        } else note
                        val overrideCost = if (type == "stock_in" && state.capabilities.canViewPurchasePrice) {
                            CurrencyFormatter.parseAmount(adjustPurchasePrice)?.takeIf { it > 0.0 }
                        } else null
                        vm.adjustStock(
                            productId = prod.id,
                            type = type,
                            delta = delta,
                            note = fullNote,
                            entryDateKey = adjustDateKey,
                            overridePurchasePrice = overrideCost
                        )
                        adjustTarget = null
                    }
                }) { Text(t.save) }
            },
            dismissButton = { TextButton(onClick = { adjustTarget = null }) { Text(t.cancel) } }
        )

        if (showAdjustDatePicker) {
            BusinessDatePickerDialog(
                initialDateKey = adjustDateKey,
                confirmLabel = t.done,
                cancelLabel = t.cancel,
                onDateSelected = { adjustDateKey = it },
                onDismiss = { showAdjustDatePicker = false }
            )
        }
    }

    deleteTarget?.let { prod ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = {
                Text(
                    if (languageCode == "bn") "পণ্য মুছে ফেলবেন?" else "Delete Product?",
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Text(
                    if (languageCode == "bn")
                        "\"${prod.name}\" স্টক ও পণ্য তালিকা থেকে মুছে ফেলা হবে।"
                    else
                        "\"${prod.name}\" will be removed from your products and stock list.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteProduct(prod.id)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White)
                ) {
                    Text(t.delete, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(t.cancel, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
