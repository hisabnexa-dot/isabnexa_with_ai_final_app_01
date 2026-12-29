package com.example.core.util

import com.example.core.model.BusinessDto
import com.example.core.model.InvoiceDto
import com.example.core.model.InvoiceLineItemDto
import com.example.core.model.ProductDto
import com.example.core.model.PurchaseDto
import com.example.core.model.SaleDto
import com.example.core.model.SaleItemDto
import com.example.core.model.StockMovementDto

/**
 * Shared helpers to keep sales invoice lists and counts consistent across
 * Dashboard, Invoices, POS daily banner, and Sales Report — including Web sales
 * that may not yet have a corresponding row in `public.invoices` or whose
 * `items_snapshot` lacks real product names (e.g. Web manual sales).
 */
object InvoiceSyncUtils {

    private const val SYSTEM_MANUAL_SALE_SKU = "HN-SYS-MANUAL-SALE"

    private val GENERIC_PRODUCT_NAMES = setOf(
        "item", "items", "product", "products", "পণ্য", "unknown", "custom item",
        "general", "n/a", "na", "none", "null", "undefined", "-", "—",
        "sale", "বিক্রি", "বিক্রয়", "বিক্রয়", "invoice",
        "manual sale", "manual sale entry", "manual entry", "manual stock",
        "ম্যানুয়াল বিক্রি", "ম্যানুয়াল বিক্রি", "ম্যানুয়াল সেল", "ম্যানুয়াল সেল",
        "walk-in", "walk-in customer", "cash", "bank", "bkash", "nagad", "rocket", "mixed"
    )

    private val GENERIC_PREFIXES = listOf(
        "sale (", "sale(", "বিক্রি (", "বিক্রি(", "বিক্রয় (", "বিক্রয়(",
        "বিক্রয় (", "বিক্রয়(", "বিক্রয় বিল (", "বিক্রি বিল (", "বিক্রয় বিল (",
        "invoice ", "inv-"
    )

    private val META_KEY_PREFIX_REGEX = Regex(
        "^(?:color|colour|colorstock|ram|rom|storage|imei|emei|serial|brand|company|model|date|details|note|notes|supplier|source|payment|method|paid|due|total|discount|vat|qty|quantity|customer|phone|কাস্টমার|কালার|রং|র‍্যাম|র্যাম|রম|স্টোরেজ|ব্র্যান্ড|মডেল|তারিখ|পরিশোধ|জমা|বাকি|মোট)\\s*[:=]",
        RegexOption.IGNORE_CASE
    )

    private val INVOICE_OR_PURCHASE_CODE_REGEX = Regex(
        "^(?:HN|INV|PUR|STK|RCP|MS|SKU)-[A-Z0-9-]+$",
        RegexOption.IGNORE_CASE
    )

    private fun normalizedKey(raw: String?): String = raw.orEmpty().trim().lowercase()

    /**
     * Returns true when a product name is blank or a generic placeholder that should be
     * replaced by the real sold product name from `sale_items`, `products`, `sales.notes`,
     * `stock_movements.note`, or `purchases.notes`.
     */
    fun isGenericProductName(raw: String?): Boolean {
        val clean = raw.orEmpty().trim()
        if (clean.isBlank()) return true
        val stripped = ProductSpecUtils.stripSpecSuffix(clean).trim().ifBlank { clean }
        val lower = stripped.lowercase()
        if (lower in GENERIC_PRODUCT_NAMES) return true
        if (GENERIC_PREFIXES.any { lower.startsWith(it) }) return true
        if (INVOICE_OR_PURCHASE_CODE_REGEX.matches(stripped)) return true
        return false
    }

    /**
     * Returns true when text indicates a manual sale entry (English or Bengali).
     */
    fun isManualSaleText(raw: String?): Boolean {
        val lower = raw.orEmpty().trim().lowercase()
        if (lower.isEmpty()) return false
        return lower.contains("manual sale") ||
            lower.contains("manual_sale") ||
            lower.contains("manual-sale") ||
            lower.contains("manual entry") ||
            lower.contains("hn-sys-manual-sale") ||
            lower.contains("ম্যানুয়াল") ||
            lower.contains("ম্যানুয়াল")
    }

    /**
     * Extracts a human-readable product name (preserving inline specs when available)
     * from a free-text note such as:
     * - `"Manual Sale | Samsung Galaxy A15 (Black, 8/128GB)"`
     * - `"Manual Sale Invoice HN-250101-AB12C | iPhone 15 Pro - Black"`
     * - `"Manual Sale Purchase PUR-250101-AB12C | Redmi Note 13 | Color: Blue | RAM: 8GB"`
     */
    fun extractProductNameFromNote(
        rawNote: String?,
        invoiceNumber: String = "",
        purchaseNumber: String = ""
    ): String {
        val text = rawNote.orEmpty().trim()
        if (text.isBlank()) return ""
        var cleaned = text
            .replace(Regex("(?i)^\\s*(?:manual\\s*sale\\s*(?:purchase|invoice|stock|entry)?|ম্যানু[য়য]াল\\s*(?:বিক্রি|বিক্রয়|বিক্রয়|সেল))\\s*(?:[A-Z]{2,5}-[A-Z0-9-]+)?\\s*[:\\-|•]*\\s*"), "")
            .replace(Regex("(?i)^\\s*(?:purchase\\s*invoice|sale\\s*invoice|invoice|purchase|note)\\s*(?:[A-Z]{2,5}-[A-Z0-9-]+)?\\s*[:\\-|•]+\\s*"), "")
            .trim()
        if (invoiceNumber.isNotBlank()) {
            cleaned = cleaned.replace(invoiceNumber, "", ignoreCase = true)
        }
        if (purchaseNumber.isNotBlank()) {
            cleaned = cleaned.replace(purchaseNumber, "", ignoreCase = true)
        }
        val segments = cleaned.split("|")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val candidateBase = segments.firstOrNull { seg ->
            val trimmed = seg.trim('-', ':', '•', ' ')
            trimmed.isNotBlank() &&
                !META_KEY_PREFIX_REGEX.containsMatchIn(trimmed) &&
                !isGenericProductName(trimmed) &&
                !trimmed.equals("Manual Sale Stock", ignoreCase = true)
        }?.trim('-', ':', '•', ' ').orEmpty()
        if (candidateBase.isBlank()) return ""

        // Preserve useful inline spec segments from the rest of the note if missing from candidateBase
        val baseSpec = ProductSpecUtils.parseSpec(candidateBase)
        val fullSpec = ProductSpecUtils.parseSpec(text)
        return ProductSpecUtils.formatLineNameWithSpecs(
            baseName = candidateBase,
            color = baseSpec.color.ifBlank { fullSpec.color },
            ram = baseSpec.ram.ifBlank { fullSpec.ram },
            rom = baseSpec.rom.ifBlank { fullSpec.rom },
            includeRamRom = baseSpec.ram.isNotBlank() || baseSpec.rom.isNotBlank() || fullSpec.ram.isNotBlank() || fullSpec.rom.isNotBlank(),
            imei = baseSpec.imei.ifBlank { fullSpec.imei }
        )
    }

    /**
     * Resolves the best non-generic product name for an invoice/sale line using:
     * 1. Line's own name (if not generic)
     * 2. Linked non-carrier product name (if `productId` matches)
     * 3. `saleNotes`
     * 4. Matching `stock_movements` notes (by invoice number or product/date)
     * 5. Matching `purchases` notes (by invoice number or manual-sale date)
     */
    fun resolveLineProductName(
        rawName: String,
        productId: String = "",
        sku: String = "",
        productById: Map<String, ProductDto> = emptyMap(),
        saleNotes: String = "",
        invoiceNumber: String = "",
        saleDateKey: String = "",
        stockMovements: List<StockMovementDto> = emptyList(),
        purchases: List<PurchaseDto> = emptyList(),
        fallbackLabel: String = ""
    ): String {
        val trimmedRaw = rawName.trim()
        if (!isGenericProductName(trimmedRaw)) return trimmedRaw

        val matchedProd = productId.takeIf { it.isNotBlank() }?.let { productById[it] }
        if (matchedProd != null &&
            !matchedProd.sku.equals(SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) &&
            !sku.equals(SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) &&
            !isGenericProductName(matchedProd.name)
        ) {
            return matchedProd.name
        }

        val fromSaleNote = extractProductNameFromNote(saleNotes, invoiceNumber = invoiceNumber)
        if (fromSaleNote.isNotBlank() && !isGenericProductName(fromSaleNote)) return fromSaleNote

        if (invoiceNumber.isNotBlank()) {
            val mvMatch = stockMovements.firstOrNull { mv ->
                mv.note.contains(invoiceNumber, ignoreCase = true) &&
                    extractProductNameFromNote(mv.note, invoiceNumber = invoiceNumber).isNotBlank()
            }
            if (mvMatch != null) {
                val fromMv = extractProductNameFromNote(mvMatch.note, invoiceNumber = invoiceNumber)
                if (fromMv.isNotBlank() && !isGenericProductName(fromMv)) return fromMv
            }
            val purMatch = purchases.firstOrNull { pur ->
                pur.notes.contains(invoiceNumber, ignoreCase = true) &&
                    extractProductNameFromNote(pur.notes, invoiceNumber = invoiceNumber, purchaseNumber = pur.purchaseNumber).isNotBlank()
            }
            if (purMatch != null) {
                val fromPur = extractProductNameFromNote(purMatch.notes, invoiceNumber = invoiceNumber, purchaseNumber = purMatch.purchaseNumber)
                if (fromPur.isNotBlank() && !isGenericProductName(fromPur)) return fromPur
            }
        }

        if (saleDateKey.isNotBlank()) {
            val carrierMvMatch = stockMovements.firstOrNull { mv ->
                DateUtils.localDateKey(mv.createdAt) == saleDateKey &&
                    isManualSaleText(mv.note) &&
                    extractProductNameFromNote(mv.note, invoiceNumber = invoiceNumber).isNotBlank() &&
                    (invoiceNumber.isBlank() || mv.note.contains(invoiceNumber, ignoreCase = true))
            }
            if (carrierMvMatch != null) {
                val fromMv = extractProductNameFromNote(carrierMvMatch.note, invoiceNumber = invoiceNumber)
                if (fromMv.isNotBlank() && !isGenericProductName(fromMv)) return fromMv
            }
        }

        return trimmedRaw.ifBlank { fallbackLabel }
    }

    /**
     * Returns true when an invoice or sale needs its `sale_items` fetched from Supabase
     * to resolve missing or generic product names.
     */
    fun needsProductNameFetch(invoice: InvoiceDto?, sale: SaleDto? = null): Boolean {
        val saleId = invoice?.saleId?.takeIf { it.isNotBlank() } ?: sale?.id.orEmpty()
        if (saleId.isBlank() || saleId.startsWith("local-")) return false
        if (invoice == null || invoice.itemsSnapshot.isEmpty()) return true
        return invoice.itemsSnapshot.any { isGenericProductName(it.productName) }
    }

    /**
     * Builds a deduplicated list of sales invoices combining server `invoices` rows with
     * synthesized invoices for any `sales` rows missing an invoice record (e.g., Web sales).
     * When `saleItemsBySaleId`, `stockMovements`, or `purchases` are provided, populates real
     * sold product names instead of blank/generic labels.
     */
    fun buildUnifiedSalesInvoices(
        invoices: List<InvoiceDto>,
        sales: List<SaleDto>,
        business: BusinessDto?,
        isBn: Boolean,
        fallbackBrandName: String,
        saleItemsBySaleId: Map<String, List<SaleItemDto>> = emptyMap(),
        products: List<ProductDto> = emptyList(),
        stockMovements: List<StockMovementDto> = emptyList(),
        purchases: List<PurchaseDto> = emptyList()
    ): List<InvoiceDto> {
        val productById = products.associateBy { it.id }
        val productUnitById = products.associate { it.id to it.unit.ifBlank { "Pcs" } }
        val saleById = sales.filter { it.id.isNotBlank() }.associateBy { it.id }
        val saleByNo = sales.filter { it.invoiceNumber.isNotBlank() }.associateBy { normalizedKey(it.invoiceNumber) }
        val defaultItemLabel = if (isBn) "পণ্য" else "Item"

        fun mapSaleItemToLine(si: SaleItemDto, linkedSale: SaleDto?, invNo: String): InvoiceLineItemDto {
            val resolvedName = resolveLineProductName(
                rawName = si.productName,
                productId = si.productId,
                sku = si.sku,
                productById = productById,
                saleNotes = linkedSale?.notes.orEmpty(),
                invoiceNumber = invNo,
                saleDateKey = DateUtils.localDateKey(linkedSale?.createdAt),
                stockMovements = stockMovements,
                purchases = purchases,
                fallbackLabel = defaultItemLabel
            )
            val resolvedUnit = productUnitById[si.productId] ?: "Pcs"
            return InvoiceLineItemDto(
                productName = resolvedName,
                quantity = si.quantity,
                unit = resolvedUnit,
                unitPrice = si.unitPrice,
                discount = si.discountAmount,
                lineTotal = if (si.lineTotal > 0.0) si.lineTotal else (si.quantity * si.unitPrice - si.discountAmount).coerceAtLeast(0.0)
            )
        }

        val existing = invoices
            .distinctBy { inv ->
                when {
                    inv.id.isNotBlank() -> "id:${inv.id}"
                    inv.saleId.isNotBlank() -> "sale:${normalizedKey(inv.saleId)}"
                    inv.invoiceNumber.isNotBlank() -> "no:${normalizedKey(inv.invoiceNumber)}"
                    else -> "obj:${inv.hashCode()}"
                }
            }
            .map { inv ->
                val resolvedSaleId = inv.saleId.ifBlank {
                    saleByNo[normalizedKey(inv.invoiceNumber)]?.id.orEmpty()
                }
                val linkedSale = (if (resolvedSaleId.isNotBlank()) saleById[resolvedSaleId] else null)
                    ?: saleByNo[normalizedKey(inv.invoiceNumber)]
                val effectiveInvNo = inv.invoiceNumber.ifBlank { linkedSale?.invoiceNumber.orEmpty() }
                val effectiveDateKey = DateUtils.localDateKey(inv.issuedAt?.takeIf { it.isNotBlank() } ?: linkedSale?.createdAt)
                val fetchedItems = if (resolvedSaleId.isNotBlank()) {
                    saleItemsBySaleId[resolvedSaleId].orEmpty()
                } else emptyList()
                val needsItems = inv.itemsSnapshot.isEmpty() ||
                    inv.itemsSnapshot.any { isGenericProductName(it.productName) }

                val enrichedSnapshot = when {
                    inv.itemsSnapshot.isEmpty() && fetchedItems.isNotEmpty() -> {
                        fetchedItems.map { mapSaleItemToLine(it, linkedSale, effectiveInvNo) }
                    }
                    needsItems && fetchedItems.isNotEmpty() && (inv.itemsSnapshot.size == 1 && isGenericProductName(inv.itemsSnapshot.first().productName)) -> {
                        fetchedItems.map { mapSaleItemToLine(it, linkedSale, effectiveInvNo) }
                    }
                    needsItems && inv.itemsSnapshot.isNotEmpty() -> {
                        inv.itemsSnapshot.mapIndexed { idx, line ->
                            if (!isGenericProductName(line.productName)) {
                                line
                            } else {
                                val si = fetchedItems.getOrNull(idx)
                                val resolvedName = resolveLineProductName(
                                    rawName = si?.productName.orEmpty().ifBlank { line.productName },
                                    productId = si?.productId.orEmpty(),
                                    sku = si?.sku.orEmpty(),
                                    productById = productById,
                                    saleNotes = linkedSale?.notes.orEmpty(),
                                    invoiceNumber = effectiveInvNo,
                                    saleDateKey = effectiveDateKey,
                                    stockMovements = stockMovements,
                                    purchases = purchases,
                                    fallbackLabel = line.productName.ifBlank { defaultItemLabel }
                                )
                                line.copy(productName = resolvedName)
                            }
                        }
                    }
                    inv.itemsSnapshot.isEmpty() -> {
                        val fallbackFromNote = resolveLineProductName(
                            rawName = "",
                            productById = productById,
                            saleNotes = linkedSale?.notes.orEmpty(),
                            invoiceNumber = effectiveInvNo,
                            saleDateKey = effectiveDateKey,
                            stockMovements = stockMovements,
                            purchases = purchases,
                            fallbackLabel = ""
                        )
                        if (fallbackFromNote.isNotBlank()) {
                            listOf(
                                InvoiceLineItemDto(
                                    productName = fallbackFromNote,
                                    quantity = 1.0,
                                    unit = "Pcs",
                                    unitPrice = inv.grandTotal,
                                    discount = inv.discountTotal,
                                    lineTotal = inv.grandTotal
                                )
                            )
                        } else inv.itemsSnapshot
                    }
                    else -> inv.itemsSnapshot
                }
                inv.copy(
                    saleId = resolvedSaleId,
                    itemsSnapshot = enrichedSnapshot,
                    issuedAt = inv.issuedAt?.takeIf { it.isNotBlank() } ?: linkedSale?.createdAt
                )
            }

        val existingSaleIds = existing.map { normalizedKey(it.saleId) }.filter { it.isNotBlank() }.toSet()
        val existingInvNos = existing.map { normalizedKey(it.invoiceNumber) }.filter { it.isNotBlank() }.toSet()

        val synthetic = sales
            .distinctBy { it.id.ifBlank { it.invoiceNumber } }
            .filter { s ->
                val sid = normalizedKey(s.id)
                val ino = normalizedKey(s.invoiceNumber)
                (sid.isBlank() || sid !in existingSaleIds) && (ino.isBlank() || ino !in existingInvNos)
            }
            .map { s ->
                val fetchedItems = saleItemsBySaleId[s.id].orEmpty()
                val snapshot = if (fetchedItems.isNotEmpty()) {
                    fetchedItems.map { mapSaleItemToLine(it, s, s.invoiceNumber) }
                } else {
                    val resolvedFromNote = resolveLineProductName(
                        rawName = "",
                        productById = productById,
                        saleNotes = s.notes,
                        invoiceNumber = s.invoiceNumber,
                        saleDateKey = DateUtils.localDateKey(s.createdAt),
                        stockMovements = stockMovements,
                        purchases = purchases,
                        fallbackLabel = if (isBn) "বিক্রি (${s.invoiceNumber})" else "Sale (${s.invoiceNumber})"
                    )
                    listOf(
                        InvoiceLineItemDto(
                            productName = resolvedFromNote,
                            quantity = 1.0,
                            unit = "Pcs",
                            unitPrice = s.grandTotal,
                            discount = s.overallDiscount,
                            lineTotal = s.grandTotal
                        )
                    )
                }
                InvoiceDto(
                    id = "synth-${s.id.ifBlank { s.invoiceNumber }}",
                    businessId = s.businessId,
                    saleId = s.id,
                    invoiceNumber = s.invoiceNumber,
                    businessName = business?.name ?: fallbackBrandName,
                    businessAddress = business?.address.orEmpty(),
                    businessPhone = business?.phone.orEmpty(),
                    businessLogoUrl = business?.logoUrl,
                    customerName = s.customerName,
                    customerPhone = s.customerPhone,
                    itemsSnapshot = snapshot,
                    subtotal = s.subtotal,
                    discountTotal = s.overallDiscount,
                    vatAmount = s.vatAmount,
                    grandTotal = s.grandTotal,
                    paidAmount = s.paidAmount,
                    dueAmount = s.dueAmount,
                    paymentMethod = s.paymentMethod,
                    issuedAt = s.createdAt
                )
            }

        return (existing + synthetic).sortedByDescending { it.issuedAt.orEmpty() }
    }

    /**
     * Exact total count of unique sales invoices (server invoices + sales missing an invoice row).
     */
    fun countUnifiedSalesInvoices(
        invoices: List<InvoiceDto>,
        sales: List<SaleDto>
    ): Int {
        val uniqueInvoices = invoices.distinctBy { it.id.ifBlank { "${it.saleId}|${it.invoiceNumber}" } }
        val existingSaleIds = uniqueInvoices.map { normalizedKey(it.saleId) }.filter { it.isNotBlank() }.toSet()
        val existingInvNos = uniqueInvoices.map { normalizedKey(it.invoiceNumber) }.filter { it.isNotBlank() }.toSet()
        val extraSalesCount = sales
            .distinctBy { it.id.ifBlank { it.invoiceNumber } }
            .count { s ->
                val sid = normalizedKey(s.id)
                val ino = normalizedKey(s.invoiceNumber)
                (sid.isBlank() || sid !in existingSaleIds) && (ino.isBlank() || ino !in existingInvNos)
            }
        return uniqueInvoices.size + extraSalesCount
    }

    /**
     * Exact count of unique sales invoices matching a date predicate (e.g., today or current month).
     */
    fun countUnifiedSalesInvoicesMatching(
        invoices: List<InvoiceDto>,
        sales: List<SaleDto>,
        dateMatches: (String?) -> Boolean
    ): Int {
        val uniqueInvoices = invoices
            .distinctBy { it.id.ifBlank { "${it.saleId}|${it.invoiceNumber}" } }
            .filter { dateMatches(it.issuedAt) }
        val existingSaleIds = uniqueInvoices.map { normalizedKey(it.saleId) }.filter { it.isNotBlank() }.toSet()
        val existingInvNos = uniqueInvoices.map { normalizedKey(it.invoiceNumber) }.filter { it.isNotBlank() }.toSet()
        val extraSalesCount = sales
            .distinctBy { it.id.ifBlank { it.invoiceNumber } }
            .count { s ->
                if (!dateMatches(s.createdAt)) return@count false
                val sid = normalizedKey(s.id)
                val ino = normalizedKey(s.invoiceNumber)
                (sid.isBlank() || sid !in existingSaleIds) && (ino.isBlank() || ino !in existingInvNos)
            }
        return uniqueInvoices.size + extraSalesCount
    }
}
