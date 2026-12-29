package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.core.config.SupabaseConfig
import com.example.core.model.ProductDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.ProductSpecUtils
import java.io.File
import com.example.ui.screens.inventory.ProductColorSwatchStrip
import com.example.ui.screens.inventory.parseProductColors
import com.example.ui.screens.inventory.productCategoryIcon
import com.example.ui.theme.*

@Composable
fun GradientPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    testTag: String = "gradient_button"
) {
    val brush = Brush.horizontalGradient(
        colors = if (enabled) listOf(PrimaryBlue, RoyalBlue) else listOf(Color.Gray.copy(alpha = 0.4f), Color.Gray.copy(alpha = 0.4f))
    )
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(brush)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Text(
                text = text,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun HisabNexaCard(
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    borderColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val resolvedBg = when {
        containerColor == null -> MaterialTheme.colorScheme.surface
        isDark -> MaterialTheme.colorScheme.surface
        else -> containerColor
    }
    val resolvedBorder = when {
        borderColor == null -> MaterialTheme.colorScheme.outline
        isDark -> MaterialTheme.colorScheme.outline
        else -> borderColor
    }
    Surface(
        modifier = modifier
            .border(1.dp, resolvedBorder, shape)
            .clip(shape)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        shape = shape,
        color = resolvedBg,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun StockProductSellRowCard(
    product: ProductDto,
    cartQuantity: Double,
    stockLabelText: String,
    languageCode: String,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    borderColor: Color? = null,
    canViewPurchasePrice: Boolean = false,
    stockMovements: List<com.example.core.model.StockMovementDto> = emptyList(),
    stockVouchers: List<com.example.core.model.StockEntryVoucherDto> = emptyList()
) {
    val isBn = languageCode == "bn"
    val inCart = cartQuantity > 0.0
    val qtyDisplay = if (cartQuantity % 1.0 == 0.0) cartQuantity.toInt().toString() else String.format("%.1f", cartQuantity)
    val stockRaw = if (product.stockQuantity % 1.0 == 0.0) product.stockQuantity.toInt().toString() else product.stockQuantity.toString()
    val stockDisplay = DateUtils.localizeDigits(stockRaw, languageCode)
    val isLow = product.stockQuantity <= product.minStock
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val displayName = remember(product.name) { ProductSpecUtils.stripSpecSuffix(product.name) }
    val spec = remember(product.id, product.name, product.description) { ProductSpecUtils.parseProductSpec(product) }
    val effectiveColorStock = remember(spec, product.id, product.stockQuantity, stockMovements, stockVouchers) {
        ProductSpecUtils.resolveColorStockForProduct(product, spec, stockMovements, stockVouchers)
    }
    val colors = remember(spec.color, effectiveColorStock) {
        (parseProductColors(spec.color) + effectiveColorStock.keys.toList())
            .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
    }
    val ramRomLine = remember(spec.ram, spec.rom, isBn) {
        ProductSpecUtils.ramRomDisplayLine(spec, isBn)
    }
    val categoryIcon = remember(product.categoryName, product.name, product.description) {
        productCategoryIcon(product.categoryName, product.name, product.description)
    }

    val bgTint = when {
        inCart && !isDark -> Color(0xFFFEF2F2)
        containerColor != null && !isDark -> containerColor
        else -> MaterialTheme.colorScheme.surface
    }
    val strokeTint = when {
        inCart -> PrimaryBlue
        borderColor != null && !isDark -> borderColor
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(if (inCart) 1.4.dp else 0.9.dp, strokeTint, RoundedCornerShape(13.dp))
            .clip(RoundedCornerShape(13.dp))
            .clickable { onIncrement() }
            .testTag("stock_sell_row_${product.id}"),
        shape = RoundedCornerShape(13.dp),
        color = bgTint,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Compact category-aware icon or product thumbnail
            if (!product.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = product.imageUrl,
                    contentDescription = product.name,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.8.dp, PrimaryBlue.copy(alpha = 0.18f), RoundedCornerShape(10.dp)),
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
                        imageVector = categoryIcon,
                        contentDescription = product.name,
                        tint = PrimaryBlue,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                // Row 1: Clean Product Name (no bracket specs)
                Text(
                    text = displayName,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Row 2: Clear labeled RAM / ROM line directly below name
                if (ramRomLine.isNotBlank()) {
                    Text(
                        text = ramRomLine,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Row 3: Crisp high-contrast color swatch chips below RAM/ROM (with per-color stock qty!)
                if (colors.isNotEmpty() || effectiveColorStock.isNotEmpty()) {
                    ProductColorSwatchStrip(
                        colors = colors,
                        colorStock = effectiveColorStock,
                        isBn = isBn,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                }

                // Row 3: Stock / Pcs directly below color & underline
                Text(
                    text = "$stockLabelText: $stockDisplay ${product.unit}",
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isLow) ErrorRed else SecondaryTextSlate,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Row 4: Compact Purchase Price + Selling Price
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canViewPurchasePrice) {
                        val buyText = product.purchasePrice?.takeIf { it > 0.0 }?.let {
                            CurrencyFormatter.bdtLocalized(it, languageCode)
                        } ?: "-"
                        Text(
                            text = "${if (isBn) "ক্রয়" else "Buy"}: $buyText",
                            fontSize = 10.5.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = SecondaryTextSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${if (isBn) "বিক্রয়" else "Sell"}: ${CurrencyFormatter.bdtLocalized(product.sellingPrice, languageCode)}",
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PrimaryBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Compact Add / Quantity Stepper (48.dp touch target safe)
            if (inCart) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.border(1.dp, PrimaryBlue.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 1.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = onDecrement)
                                .testTag("stock_sell_minus_${product.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RemoveCircle,
                                contentDescription = if (isBn) "কমান" else "Decrease",
                                tint = ErrorRed,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = DateUtils.localizeDigits(qtyDisplay, languageCode),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PrimaryBlue,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = onIncrement)
                                .testTag("stock_sell_plus_${product.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddCircle,
                                contentDescription = if (isBn) "বাড়ান" else "Increase",
                                tint = PrimaryBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(onClick = onIncrement)
                        .testTag("stock_sell_add_${product.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(PrimaryBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = if (isBn) "যোগ করুন" else "Add",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun hisabBlueChipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
    selectedContainerColor = PrimaryBlue,
    selectedLabelColor = Color.White,
    selectedLeadingIconColor = Color.White,
    selectedTrailingIconColor = Color.White
)

@Composable
fun KpiStatCard(
    title: String,
    value: String,
    icon: ImageVector,
    accentColor: Color = RoyalBlue,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    HisabNexaCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accentColor, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
fun StatusPillBadge(
    label: String,
    color: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label.uppercase(),
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EmptyStateView(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_khata),
            contentDescription = title,
            modifier = Modifier
                .size(160.dp)
                .clip(RoundedCornerShape(20.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            GradientPrimaryButton(text = actionLabel, onClick = onAction, icon = Icons.Rounded.Add)
        }
    }
}

@Composable
fun SupabaseSetupBanner(modifier: Modifier = Modifier) {
    HisabNexaCard(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(WarningAmber.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.CloudOff, contentDescription = "Supabase setup needed", tint = WarningAmber)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Supabase Connection Required",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = WarningAmber
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Set SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets, and execute supabase/schema.sql in your Supabase SQL Editor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun RevenueLineChart(
    labels: List<String>,
    values: List<Double>,
    lineColor: Color = RoyalBlue,
    modifier: Modifier = Modifier
) {
    if (values.isEmpty()) return
    val safeValues = values.map { if (it.isFinite() && it >= 0.0) it else 0.0 }
    val maxVal = (safeValues.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            val stepX = if (safeValues.size > 1) size.width / (safeValues.size - 1) else size.width
            val path = Path()
            val fillPath = Path()
            val points = safeValues.mapIndexed { index, v ->
                val x = index * stepX
                val y = size.height - ((v / maxVal).toFloat() * (size.height - 16f)) - 8f
                Offset(x, y)
            }
            points.forEachIndexed { idx, pt ->
                if (idx == 0) {
                    path.moveTo(pt.x, pt.y)
                    fillPath.moveTo(pt.x, size.height)
                    fillPath.lineTo(pt.x, pt.y)
                } else {
                    path.lineTo(pt.x, pt.y)
                    fillPath.lineTo(pt.x, pt.y)
                }
            }
            if (points.isNotEmpty()) {
                fillPath.lineTo(points.last().x, size.height)
                fillPath.close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.25f), Color.Transparent))
            )
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 5f, cap = StrokeCap.Round)
            )
            points.forEach { pt ->
                drawCircle(color = Color.White, radius = 7f, center = pt)
                drawCircle(color = lineColor, radius = 4.5f, center = pt)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEach { lbl ->
                Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, actionText: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (actionText != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionText, color = RoyalBlue)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusinessDatePickerDialog(
    initialDateKey: String,
    confirmLabel: String,
    cancelLabel: String,
    onDateSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val initialMs = com.example.core.util.DateUtils.dateKeyToMillis(initialDateKey)
    val pickerState = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = initialMs
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val chosen = pickerState.selectedDateMillis
                if (chosen != null) {
                    onDateSelected(com.example.core.util.DateUtils.formatMillisToDateKey(chosen))
                }
                onDismiss()
            }) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(cancelLabel)
            }
        }
    ) {
        androidx.compose.material3.DatePicker(state = pickerState)
    }
}

@Composable
fun SyncIconButton(
    isSyncing: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    iconTint: Color = RoyalBlue,
    borderColor: Color? = MaterialTheme.colorScheme.outlineVariant,
    testTag: String = "sync_button"
) {
    val rotation = if (isSyncing) {
        val infiniteTransition = rememberInfiniteTransition(label = "sync_spin")
        val angle by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "sync_rotation"
        )
        angle
    } else {
        0f
    }

    IconButton(
        onClick = onClick,
        enabled = !isSyncing,
        modifier = modifier.testTag(testTag)
    ) {
        Surface(
            modifier = Modifier.size(34.dp),
            shape = CircleShape,
            color = containerColor,
            border = borderColor?.let { BorderStroke(1.dp, it) },
            shadowElevation = if (containerColor == Color.White) 1.dp else 0.dp
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = contentDescription,
                    tint = if (isSyncing) iconTint.copy(alpha = 0.85f) else iconTint,
                    modifier = Modifier
                        .size(19.dp)
                        .rotate(rotation)
                )
            }
        }
    }
}

/**
 * Displays a shop logo synced from Supabase Web or App.
 * Handles both `data:image/...;base64,...` strings (decoded in-memory) and `http/https` URLs
 * (via Coil with versioned cache keys so logo updates on the web show up immediately).
 */
@Composable
fun ShopLogoImage(
    logoUrl: String?,
    logoVersion: Long = 0L,
    contentDescription: String,
    modifier: Modifier = Modifier,
    fallbackIcon: ImageVector = Icons.Rounded.Storefront,
    fallbackIconTint: Color = SkyBlue,
    fallbackDrawableRes: Int? = null,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val trimmed = logoUrl?.trim().orEmpty()

    val decodedBitmap = remember(trimmed) {
        if (trimmed.startsWith("data:image", ignoreCase = true) && trimmed.contains(",")) {
            runCatching {
                val base64Part = trimmed.substringAfter(",").trim()
                val bytes = Base64.decode(base64Part, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        } else null
    }

    val resolvedUrl = remember(trimmed) {
        when {
            trimmed.isBlank() || trimmed.startsWith("data:", ignoreCase = true) -> ""
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("content://", ignoreCase = true) -> trimmed
            trimmed.startsWith("file://", ignoreCase = true) -> {
                val path = runCatching { android.net.Uri.parse(trimmed).path }.getOrNull().orEmpty()
                if (path.isNotBlank() && File(path).exists()) trimmed else ""
            }
            trimmed.startsWith("/") && SupabaseConfig.url.startsWith("https://") -> {
                "${SupabaseConfig.url}$trimmed"
            }
            trimmed.startsWith("/") -> if (File(trimmed).exists()) "file://$trimmed" else ""
            SupabaseConfig.url.startsWith("https://") -> {
                val cleanPath = trimmed.removePrefix("storage/v1/object/public/")
                if (cleanPath.startsWith("business-assets/") || cleanPath.startsWith("product-images/")) {
                    "${SupabaseConfig.url}/storage/v1/object/public/$cleanPath"
                } else {
                    "${SupabaseConfig.url}/storage/v1/object/public/business-assets/$cleanPath"
                }
            }
            else -> ""
        }
    }

    when {
        decodedBitmap != null -> {
            Image(
                bitmap = decodedBitmap.asImageBitmap(),
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = contentScale
            )
        }
        resolvedUrl.isNotBlank() -> {
            val cacheBustedData = remember(resolvedUrl, logoVersion) {
                if (logoVersion > 0L && (resolvedUrl.startsWith("http://") || resolvedUrl.startsWith("https://"))) {
                    val sep = if (resolvedUrl.contains("?")) "&" else "?"
                    "${resolvedUrl}${sep}v=$logoVersion"
                } else resolvedUrl
            }
            val request = remember(cacheBustedData, logoVersion) {
                ImageRequest.Builder(context)
                    .data(cacheBustedData)
                    .memoryCacheKey("$resolvedUrl#$logoVersion")
                    .diskCacheKey("$resolvedUrl#$logoVersion")
                    .crossfade(true)
                    .build()
            }
            val fallbackPainter = fallbackDrawableRes?.let { painterResource(id = it) }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = contentScale,
                error = fallbackPainter,
                fallback = fallbackPainter
            )
        }
        fallbackDrawableRes != null -> {
            Image(
                painter = painterResource(id = fallbackDrawableRes),
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = contentScale
            )
        }
        else -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = contentDescription,
                    tint = fallbackIconTint,
                    modifier = Modifier.fillMaxSize(0.58f)
                )
            }
        }
    }
}

data class PaymentMethodMeta(
    val key: String,
    val labelEn: String,
    val labelBn: String,
    val brandColor: Color,
    val badgeBg: Color,
    val icon: ImageVector,
    val shortMark: String? = null
)

fun normalizePaymentMethodKey(raw: String?): String {
    val value = raw?.trim()?.lowercase().orEmpty()
    return when {
        value.contains("bkash") || value.contains("বিকাশ") -> "bkash"
        value.contains("nagad") || value.contains("নগদ") -> "nagad"
        value.contains("rocket") || value.contains("রকেট") || value.contains("dbbl") -> "rocket"
        value.contains("bank") || value.contains("ব্যাংক") || value.contains("card") || value.contains("transfer") -> "bank"
        else -> "cash"
    }
}

fun detectPaymentMethodFromText(text: String): String {
    val lower = text.lowercase()
    return when {
        lower.contains("bkash") || lower.contains("বিকাশ") -> "bkash"
        lower.contains("nagad") || lower.contains("নগদ") -> "nagad"
        lower.contains("rocket") || lower.contains("রকেট") || lower.contains("dbbl") -> "rocket"
        lower.contains("bank") || lower.contains("ব্যাংক") || lower.contains("card") -> "bank"
        else -> "cash"
    }
}

fun paymentMethodMeta(method: String?): PaymentMethodMeta {
    return when (normalizePaymentMethodKey(method)) {
        "bkash" -> PaymentMethodMeta(
            key = "bkash",
            labelEn = "bKash",
            labelBn = "বিকাশ",
            brandColor = Color(0xFFE2136E),
            badgeBg = Color(0xFFFDF2F8),
            icon = Icons.Rounded.CurrencyExchange,
            shortMark = "bK"
        )
        "nagad" -> PaymentMethodMeta(
            key = "nagad",
            labelEn = "Nagad",
            labelBn = "নগদ",
            brandColor = Color(0xFFEA580C),
            badgeBg = Color(0xFFFFF7ED),
            icon = Icons.Rounded.AccountBalanceWallet,
            shortMark = "ন"
        )
        "rocket" -> PaymentMethodMeta(
            key = "rocket",
            labelEn = "Rocket",
            labelBn = "রকেট",
            brandColor = Color(0xFF8C3494),
            badgeBg = Color(0xFFFAF5FF),
            icon = Icons.Rounded.RocketLaunch,
            shortMark = null
        )
        "bank" -> PaymentMethodMeta(
            key = "bank",
            labelEn = "Bank",
            labelBn = "ব্যাংক",
            brandColor = Color(0xFF1E40AF),
            badgeBg = Color(0xFFEFF6FF),
            icon = Icons.Rounded.AccountBalance,
            shortMark = null
        )
        else -> PaymentMethodMeta(
            key = "cash",
            labelEn = "Cash",
            labelBn = "ক্যাশ",
            brandColor = Color(0xFF15803D),
            badgeBg = Color(0xFFF0FDF4),
            icon = Icons.Rounded.Payments,
            shortMark = "৳"
        )
    }
}

@Composable
fun PaymentMethodIconBadge(
    method: String?,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val meta = paymentMethodMeta(method)
    val iconRes = when (meta.key) {
        "bkash" -> com.example.R.drawable.ic_pay_bkash
        "nagad" -> com.example.R.drawable.ic_pay_nagad
        "rocket" -> com.example.R.drawable.ic_pay_rocket
        "bank" -> com.example.R.drawable.ic_pay_bank
        else -> com.example.R.drawable.ic_pay_cash
    }
    Image(
        painter = painterResource(id = iconRes),
        contentDescription = meta.labelEn,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape((size.value * 0.26f).dp))
    )
}

@Composable
fun PaymentMethodBadge(
    method: String?,
    isBn: Boolean,
    modifier: Modifier = Modifier
) {
    val meta = paymentMethodMeta(method)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = meta.badgeBg,
        border = BorderStroke(0.9.dp, meta.brandColor.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PaymentMethodIconBadge(method = meta.key, size = 16.dp)
            Text(
                text = if (isBn) meta.labelBn else meta.labelEn,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = meta.brandColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun PaymentMethodSelectChip(
    method: String,
    selected: Boolean,
    isBn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val meta = paymentMethodMeta(method)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) meta.brandColor.copy(alpha = 0.11f) else Color.White,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) meta.brandColor else Color(0xFFDCE3EC)
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag("payment_method_chip_${meta.key}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            PaymentMethodIconBadge(method = meta.key, size = 20.dp)
            Text(
                text = if (isBn) meta.labelBn else meta.labelEn,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (selected) meta.brandColor else Color(0xFF334155),
                maxLines = 1
            )
        }
    }
}



