package com.example.ui.screens.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.util.DateUtils
import com.example.core.util.ProductSpecUtils
import com.example.ui.theme.BorderLight
import com.example.ui.theme.ErrorRed

private val STANDALONE_PC_ICON_REGEX = Regex("\\bpc\\b", RegexOption.IGNORE_CASE)
private val PHONE_MODEL_ICON_KEYWORDS = listOf(
    "smartphone", "handset", "cellphone", "cell phone", "feature phone", "button phone", "keypad phone",
    "iphone", "galaxy s", "galaxy a", "galaxy m", "galaxy f", "galaxy z", "galaxy note", "galaxy j",
    "galaxy core", "galaxy grand", "galaxy", "redmi", "xiaomi", "poco", "mi 1", "vivo", "oppo", "realme",
    "narzo", "infinix", "tecno", "camon", "spark ", "itel", "oneplus", "nord", "pixel", "nokia", "honor",
    "huawei", "motorola", "moto ", "symphony", "walton nexg", "nexg", "primo", "orbit y", "xanon",
    "iqoo", "nothing phone", "helio", "benco", "meizu", "xperia", "rog phone", "zenfone", "blackview",
    "umax", "maximus", "winstar", "lava ", "gionee", "zte ", "nubia", "realme c", "reno", "find x"
)

private fun normalizeBnIconText(text: String): String =
    text.trim().lowercase()
        .replace("\u09AF\u09BC", "\u09DF") // য + ় -> য়
        .replace("\u09A1\u09BC", "\u09DC") // ড + ় -> ড়
        .replace("\u09A2\u09BC", "\u09DD") // ঢ + ় -> ঢ়

/**
 * Resolves a relevant Material Symbol icon for a product based on its category, name, and description.
 */
fun productCategoryIcon(
    categoryName: String,
    productName: String = "",
    description: String = ""
): ImageVector {
    val cat = normalizeBnIconText(categoryName)
    val name = normalizeBnIconText(productName)
    val desc = normalizeBnIconText(description)
    val catAndName = "$cat $name"
    val allText = "$cat $name $desc"

    return when {
        // Explicit tablet category or tablet model name
        cat.contains("tablet") || cat.contains("ipad") || cat.contains("ট্যাব") ||
            catAndName.contains("tablet") || catAndName.contains("ipad") ||
            catAndName.contains("galaxy tab") || catAndName.contains("redmi pad") ||
            catAndName.contains("mi pad") || catAndName.contains("pad ") -> Icons.Rounded.TabletAndroid

        // Explicit mobile / phone category (English & Bengali)
        cat.contains("mobile") || cat.contains("phone") || cat.contains("handset") ||
            cat.contains("cell") || cat.contains("android") || cat.contains("ios") ||
            cat.contains("মোবাইল") || cat.contains("ফোন") || cat.contains("হ্যান্ডসেট") ||
            cat.contains("সেলফোন") -> Icons.Rounded.Smartphone

        // Explicit laptop category or laptop model name (before generic brand keywords)
        cat.contains("laptop") || cat.contains("notebook") || cat.contains("ল্যাপটপ") ||
            catAndName.contains("macbook") || catAndName.contains("laptop") ||
            catAndName.contains("galaxy book") || catAndName.contains("inbook") ||
            catAndName.contains("thinkpad") || catAndName.contains("ideapad") ||
            catAndName.contains("vivobook") || catAndName.contains("zenbook") ||
            catAndName.contains("pavilion") || catAndName.contains("victus") ||
            catAndName.contains("inspiron") || catAndName.contains("redmibook") -> Icons.Rounded.Laptop

        // Explicit computer / desktop category
        cat.contains("computer") || cat.contains("desktop") || STANDALONE_PC_ICON_REGEX.containsMatchIn(cat) ||
            cat.contains("কম্পিউটার") || cat.contains("ডেস্কটপ") || cat.contains("ডেক্সটপ") ||
            cat.contains("পিসি") -> Icons.Rounded.DesktopWindows

        // Explicit display / TV / audio / wearable / appliance categories
        cat.contains("monitor") || cat.contains("মনিটর") || catAndName.contains("monitor") -> Icons.Rounded.Monitor
        cat == "tv" || cat.contains("television") || cat.contains("smart tv") ||
            cat.contains("led tv") || cat.contains("টিভি") -> Icons.Rounded.Tv
        cat.contains("headphone") || cat.contains("earphone") || cat.contains("earbud") ||
            cat.contains("buds") || cat.contains("airpod") || cat.contains("হেডফোন") ||
            cat.contains("ইয়ারফোন") || catAndName.contains("airpods") || catAndName.contains("earbuds") ||
            catAndName.contains("buds") -> Icons.Rounded.Headphones
        cat.contains("charger") || cat.contains("adapter") || cat.contains("চার্জার") ||
            cat.contains("এডাপ্টার") || cat.contains("অ্যাডাপ্টার") -> Icons.Rounded.BatteryChargingFull
        cat.contains("watch") || cat.contains("স্মার্টওয়াচ") || cat.contains("ওয়াচ") -> Icons.Rounded.Watch
        cat.contains("fridge") || cat.contains("refrigerator") || cat.contains("ফ্রিজ") -> Icons.Rounded.Kitchen
        cat == "ac" || cat.contains("air condition") || cat.contains("এসি") -> Icons.Rounded.AcUnit
        cat.contains("washing") || cat.contains("ওয়াশিং") -> Icons.Rounded.LocalLaundryService
        cat.contains("camera") || cat.contains("ক্যামেরা") -> Icons.Rounded.PhotoCamera
        cat.contains("speaker") || cat.contains("স্পিকার") -> Icons.Rounded.Speaker
        cat.contains("printer") || cat.contains("প্রিন্টার") -> Icons.Rounded.Print
        cat.contains("router") || cat.contains("রাউটার") -> Icons.Rounded.Router
        cat.contains("accessor") || cat.contains("cable") || cat.contains("cover") ||
            cat.contains("এক্সেসরিজ") || cat.contains("কভার") || cat.contains("কেবল") -> Icons.Rounded.Cable

        // Fallback: infer mobile phone from brand/model names or description IMEI/RAM/ROM
        catAndName.contains("phone") || catAndName.contains("মোবাইল") || catAndName.contains("ফোন") ||
            PHONE_MODEL_ICON_KEYWORDS.any { it in allText } ||
            allText.contains("imei") || allText.contains("emei") -> Icons.Rounded.Smartphone

        // Fallback: infer charger/adapter from name only when not a phone
        catAndName.contains("charger") || catAndName.contains("adapter") -> Icons.Rounded.BatteryChargingFull

        // Fallback: word-bounded desktop/PC check (avoids matching "pcs", "spec", "price")
        catAndName.contains("desktop") || catAndName.contains("computer") ||
            STANDALONE_PC_ICON_REGEX.containsMatchIn(catAndName) -> Icons.Rounded.DesktopWindows

        // Fallback: RAM+ROM spec present without desktop/laptop cues almost always means a phone
        (desc.contains("ram:") || desc.contains("rom:") || desc.contains("storage:")) &&
            !allText.contains("desktop") && !allText.contains("laptop") -> Icons.Rounded.Smartphone

        else -> Icons.Rounded.DevicesOther
    }
}

private val GENERIC_CATEGORY_LABELS = setOf(
    "", "general", "জেনারেল", "other", "others", "অন্যান্য",
    "electronics", "ইলেকট্রনিক্স", "product", "products", "পণ্য",
    "default", "uncategorized", "none", "n/a", "null", "item", "items"
)

private fun isGenericCategoryName(categoryName: String): Boolean {
    val norm = normalizeBnIconText(categoryName)
    return norm in GENERIC_CATEGORY_LABELS
}

/**
 * Resolves a canonical English category key (matching AddProductDialog/filter keys such as
 * "Mobile", "Laptop", "Tablet") when a web-stocked product only has a generic label like "General".
 */
fun resolveEffectiveCategoryKey(
    categoryName: String,
    productName: String = "",
    description: String = ""
): String {
    if (!isGenericCategoryName(categoryName)) return categoryName.trim()
    return when (productCategoryIcon(categoryName, productName, description)) {
        Icons.Rounded.Smartphone -> "Mobile"
        Icons.Rounded.TabletAndroid -> "Tablet"
        Icons.Rounded.Laptop -> "Laptop"
        Icons.Rounded.DesktopWindows -> "Computer"
        Icons.Rounded.Monitor -> "Monitor"
        Icons.Rounded.Tv -> "TV"
        Icons.Rounded.Headphones -> "Headphone"
        Icons.Rounded.BatteryChargingFull -> "Charger"
        Icons.Rounded.Watch -> "Smartwatch"
        Icons.Rounded.Kitchen -> "Fridge"
        Icons.Rounded.AcUnit -> "AC"
        Icons.Rounded.LocalLaundryService -> "Washing Machine"
        Icons.Rounded.PhotoCamera -> "Camera"
        Icons.Rounded.Speaker -> "Speaker"
        Icons.Rounded.Print -> "Printer"
        Icons.Rounded.Router -> "Router"
        Icons.Rounded.Cable -> "Accessories"
        else -> categoryName.trim().ifBlank { "General" }
    }
}

/**
 * Returns a localized user-facing category name, automatically upgrading generic labels
 * like "General" to "মোবাইল ফোন" / "Mobile Phone" (or matching device category) when inferred.
 */
fun resolveDisplayCategoryName(
    categoryName: String,
    productName: String = "",
    description: String = "",
    isBn: Boolean = true
): String {
    if (!isGenericCategoryName(categoryName)) return categoryName.trim()
    return when (productCategoryIcon(categoryName, productName, description)) {
        Icons.Rounded.Smartphone -> if (isBn) "মোবাইল ফোন" else "Mobile Phone"
        Icons.Rounded.TabletAndroid -> if (isBn) "ট্যাবলেট" else "Tablet"
        Icons.Rounded.Laptop -> if (isBn) "ল্যাপটপ" else "Laptop"
        Icons.Rounded.DesktopWindows -> if (isBn) "কম্পিউটার" else "Computer"
        Icons.Rounded.Monitor -> if (isBn) "মনিটর" else "Monitor"
        Icons.Rounded.Tv -> if (isBn) "টিভি" else "TV"
        Icons.Rounded.Headphones -> if (isBn) "হেডফোন" else "Headphone"
        Icons.Rounded.BatteryChargingFull -> if (isBn) "চার্জার" else "Charger"
        Icons.Rounded.Watch -> if (isBn) "স্মার্টওয়াচ" else "Smartwatch"
        Icons.Rounded.Kitchen -> if (isBn) "ফ্রিজ" else "Fridge"
        Icons.Rounded.AcUnit -> if (isBn) "এসি" else "AC"
        Icons.Rounded.LocalLaundryService -> if (isBn) "ওয়াশিং মেশিন" else "Washing Machine"
        Icons.Rounded.PhotoCamera -> if (isBn) "ক্যামেরা" else "Camera"
        Icons.Rounded.Speaker -> if (isBn) "স্পিকার" else "Speaker"
        Icons.Rounded.Print -> if (isBn) "প্রিন্টার" else "Printer"
        Icons.Rounded.Router -> if (isBn) "রাউটার" else "Router"
        Icons.Rounded.Cable -> if (isBn) "এক্সেসরিজ" else "Accessories"
        else -> categoryName.trim().ifBlank { if (isBn) "অন্যান্য" else "General" }
    }
}

/**
 * Splits a product's color specification string into distinct trimmed color labels.
 */
fun parseProductColors(rawColor: String): List<String> {
    if (rawColor.isBlank()) return emptyList()
    val seen = LinkedHashSet<String>()
    val result = mutableListOf<String>()
    rawColor
        .split(Regex("[,;/•+&]|\\band\\b|\\bএবং\\b", RegexOption.IGNORE_CASE))
        .map { it.trim() }
        .filter { it.isNotBlank() && it != "-" }
        .forEach { token ->
            val key = token.lowercase()
            if (seen.add(key)) result.add(token)
        }
    return result
}

/**
 * Maps English & Bengali product color names and popular electronics shades to display Color swatches.
 */
fun resolveColorSwatch(colorName: String): Color {
    val lower = colorName.trim().lowercase()
    return when {
        // Blacks & darks
        lower.contains("phantom black") || lower.contains("midnight") || lower.contains("obsidian") ||
            lower.contains("black") || lower.contains("কালো") -> Color(0xFF1E293B)
        lower.contains("graphite") || lower.contains("charcoal") || lower.contains("space gray") ||
            lower.contains("space grey") -> Color(0xFF475569)
        // Whites & lights
        lower.contains("starlight") || lower.contains("cream") || lower.contains("ivory") ||
            lower.contains("beige") -> Color(0xFFF5F0E1)
        lower.contains("white") || lower.contains("pearl") || lower.contains("সাদা") -> Color(0xFFF8FAFC)
        // Silvers & grays
        lower.contains("titanium") && !lower.contains("blue") && !lower.contains("black") -> Color(0xFF8A857C)
        lower.contains("silver") || lower.contains("রুপালী") || lower.contains("সিলভার") -> Color(0xFFCBD5E1)
        lower.contains("gray") || lower.contains("grey") || lower.contains("ধূসর") -> Color(0xFF94A3B8)
        // Blues & cyans
        lower.contains("navy") || lower.contains("dark blue") || lower.contains("deep blue") -> Color(0xFF1E3A8A)
        lower.contains("sky") || lower.contains("ice blue") || lower.contains("light blue") || lower.contains("আকাশী") -> Color(0xFF38BDF8)
        lower.contains("cyan") || lower.contains("aqua") || lower.contains("turquoise") -> Color(0xFF06B6D4)
        lower.contains("teal") || lower.contains("সি গ্রিন") -> Color(0xFF0D9488)
        lower.contains("blue") || lower.contains("নীল") -> Color(0xFF2563EB)
        // Greens
        lower.contains("mint") || lower.contains("lime") || lower.contains("light green") -> Color(0xFF6EE7B7)
        lower.contains("olive") || lower.contains("sage") || lower.contains("emerald") -> Color(0xFF059669)
        lower.contains("green") || lower.contains("সবুজ") -> Color(0xFF16A34A)
        // Pinks, reds, oranges
        lower.contains("rose gold") -> Color(0xFFE0A899)
        lower.contains("pink") || lower.contains("rose") || lower.contains("গোলাপী") || lower.contains("গোলাপি") -> Color(0xFFEC4899)
        lower.contains("maroon") || lower.contains("burgundy") || lower.contains("মেরুন") -> Color(0xFF881337)
        lower.contains("coral") || lower.contains("peach") -> Color(0xFFFB7185)
        lower.contains("red") || lower.contains("crimson") || lower.contains("লাল") -> Color(0xFFDC2626)
        lower.contains("orange") || lower.contains("কমলা") -> Color(0xFFF97316)
        // Yellows & golds
        lower.contains("gold") || lower.contains("champagne") || lower.contains("সোনালী") || lower.contains("সোনালি") -> Color(0xFFD4AF37)
        lower.contains("yellow") || lower.contains("amber") || lower.contains("হলুদ") -> Color(0xFFEAB308)
        // Purples
        lower.contains("lavender") || lower.contains("lilac") -> Color(0xFFC084FC)
        lower.contains("purple") || lower.contains("violet") || lower.contains("বেগুনী") || lower.contains("বেগুনি") -> Color(0xFF7C3AED)
        // Browns & bronzes
        lower.contains("bronze") || lower.contains("copper") -> Color(0xFFB45309)
        lower.contains("brown") || lower.contains("chocolate") || lower.contains("বাদামী") || lower.contains("বাদামি") -> Color(0xFF78350F)
        // Fallback neutral blue-gray
        else -> Color(0xFF64748B)
    }
}

fun findColorStockQty(colorLabel: String, colorStock: Map<String, Int>): Int? =
    ProductSpecUtils.findColorStockQty(colorLabel, colorStock)

/**
 * Single crisp color swatch chip with color dot, high-contrast label, and optional per-color stock qty.
 */
@Composable
private fun ColorSwatchChip(
    colorLabel: String,
    qty: Int? = null,
    imeis: List<String> = emptyList(),
    isBn: Boolean = true
) {
    val swatch = resolveColorSwatch(colorLabel)
    val isLight = swatch.luminance() > 0.68f
    val isOutOfStock = qty != null && qty <= 0
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val chipBg = when {
        isOutOfStock -> Color(0xFFF1F5F9)
        isDarkSurface -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
        isLight -> Color(0xFFF1F5F9)
        else -> swatch.copy(alpha = 0.09f)
    }
    val chipBorder = when {
        isOutOfStock -> Color(0xFFCBD5E1)
        isDarkSurface -> MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
        isLight -> Color(0xFFCBD5E1)
        else -> swatch.copy(alpha = 0.35f)
    }
    Surface(
        shape = RoundedCornerShape(if (imeis.isNotEmpty()) 12.dp else 50.dp),
        color = chipBg,
        border = BorderStroke(0.9.dp, chipBorder),
        modifier = Modifier.alpha(if (isOutOfStock) 0.45f else 1f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.5.dp)
                        .clip(CircleShape)
                        .background(swatch)
                        .border(
                            width = if (isLight) 1.dp else 0.5.dp,
                            color = if (isLight) Color(0xFF64748B) else Color.Black.copy(alpha = 0.22f),
                            shape = CircleShape
                        )
                )
                Text(
                    text = colorLabel,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false
                )
                if (qty != null) {
                    val qtyDigits = DateUtils.localizeDigits(qty.toString(), if (isBn) "bn" else "en")
                    val badgeTint = if (isOutOfStock) ErrorRed else MaterialTheme.colorScheme.primary
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = badgeTint.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (isBn) "$qtyDigits পিস" else "$qtyDigits pcs",
                            fontSize = 10.5.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = badgeTint,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                        )
                    }
                }
            }
            if (imeis.isNotEmpty()) {
                Text(
                    text = "IMEI: ${imeis.joinToString(", ")}",
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Horizontally scrollable strip of compact color swatch chips displaying each color's actual swatch dot, label, optional stock qty, and linked IMEIs.
 */
@Composable
fun ProductColorSwatchStrip(
    colors: List<String>,
    modifier: Modifier = Modifier,
    colorStock: Map<String, Int> = emptyMap(),
    colorImeis: Map<String, List<String>> = emptyMap(),
    isBn: Boolean = true
) {
    val displayColors = (colors + colorStock.keys.toList())
        .filter { it.isNotBlank() }
        .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
    if (displayColors.isEmpty()) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        displayColors.forEach { colorLabel ->
            ColorSwatchChip(
                colorLabel = colorLabel,
                qty = findColorStockQty(colorLabel, colorStock),
                imeis = ProductSpecUtils.findColorImeis(colorLabel, colorImeis),
                isBn = isBn
            )
        }
    }
}

/**
 * Multi-row wrapping grid of color swatch chips so every color (and optional stock qty / IMEI) is visible at once.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductColorSwatchFlow(
    colors: List<String>,
    modifier: Modifier = Modifier,
    colorStock: Map<String, Int> = emptyMap(),
    colorImeis: Map<String, List<String>> = emptyMap(),
    isBn: Boolean = true
) {
    val displayColors = (colors + colorStock.keys.toList())
        .filter { it.isNotBlank() }
        .distinctBy { ProductSpecUtils.canonicalColorAliasKey(it) }
    if (displayColors.isEmpty()) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        displayColors.forEach { colorLabel ->
            ColorSwatchChip(
                colorLabel = colorLabel,
                qty = findColorStockQty(colorLabel, colorStock),
                imeis = ProductSpecUtils.findColorImeis(colorLabel, colorImeis),
                isBn = isBn
            )
        }
    }
}
