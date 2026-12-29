package com.example.core.util

import com.example.core.model.ProductDto
import com.example.core.model.StockEntryVoucherDto
import com.example.core.model.StockMovementDto
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Represents a single resolved stock entry (inbound movement or unlogged opening/edited stock)
 * with consistent unit cost, unit sell, and total value across Dashboard and reports.
 */
data class ResolvedStockEntry(
    val id: String,
    val productId: String,
    val product: ProductDto?,
    val movement: StockMovementDto?,
    val matchedVoucher: StockEntryVoucherDto?,
    val isInitialUnlogged: Boolean,
    val quantity: Double,
    val unitCost: Double,
    val unitSell: Double,
    val unitValue: Double,
    val totalValue: Double,
    val createdAt: String?
)

/**
 * Shared stock synchronization, balance reconciliation, and pagination utilities.
 * Keeps mobile and server stock calculations deterministic and deduplicated.
 */
object StockSyncUtils {

    const val DEFAULT_PRODUCTS_PAGE_SIZE = 200
    const val DEFAULT_MOVEMENTS_PAGE_SIZE = 1000
    const val DEFAULT_SALES_PAGE_SIZE = 500
    const val DEFAULT_PURCHASES_PAGE_SIZE = 500
    const val DEFAULT_INVOICES_PAGE_SIZE = 500
    const val STOCK_POLL_INTERVAL_MS = 8_000L
    private const val SYSTEM_MANUAL_SALE_SKU = "HN-SYS-MANUAL-SALE"
    private const val QTY_EPSILON = 0.001

    /**
     * Merges an existing list with a newly fetched page, deduplicating by [idSelector].
     * Newly fetched items overwrite older copies in place when IDs collide, while new IDs append.
     */
    fun <T> mergePagedById(
        existing: List<T>,
        incoming: List<T>,
        idSelector: (T) -> String
    ): List<T> {
        if (existing.isEmpty()) return incoming.distinctBy(idSelector)
        if (incoming.isEmpty()) return existing.distinctBy(idSelector)
        val map = LinkedHashMap<String, T>(existing.size + incoming.size)
        existing.forEach { item -> map[idSelector(item)] = item }
        incoming.forEach { item -> map[idSelector(item)] = item }
        return map.values.toList()
    }

    /**
     * Merges a refreshed first page from the server with already loaded older pages
     * so infinite-scroll depth is preserved without stale values.
     */
    fun <T> mergeFreshHeadWithLoadedTail(
        freshHead: List<T>,
        existing: List<T>,
        idSelector: (T) -> String
    ): List<T> {
        if (freshHead.isEmpty()) return existing.distinctBy(idSelector)
        val freshIds = freshHead.map(idSelector).toSet()
        val tail = existing.filterNot { idSelector(it) in freshIds }
        return (freshHead + tail).distinctBy(idSelector)
    }

    /**
     * Authoritatively merges a fresh server page with local state:
     * - Strips all synced/zombie `local-*` items not present in [pendingLocalItems].
     * - When [freshHead.size < pageSize], the entire server table was fetched, so any
     *   stale/deleted server rows absent from [freshHead] are removed so app == website.
     * - When [freshHead.size >= pageSize], older non-local server pages remain attached.
     */
    fun <T> mergeServerAuthoritativeList(
        freshHead: List<T>,
        existing: List<T>,
        pendingLocalItems: List<T>,
        pageSize: Int,
        idSelector: (T) -> String
    ): List<T> {
        val cleanPending = pendingLocalItems.distinctBy(idSelector)
        if (freshHead.size < pageSize) {
            return (cleanPending + freshHead).distinctBy(idSelector)
        }
        val freshIds = freshHead.map(idSelector).toSet()
        val pendingIds = cleanPending.map(idSelector).toSet()
        val serverTail = existing.filter { item ->
            val id = idSelector(item)
            id !in freshIds && id !in pendingIds && !id.startsWith("local-")
        }
        return (cleanPending + freshHead + serverTail).distinctBy(idSelector)
    }

    /**
     * Returns true when a server page is full enough to indicate additional rows may exist.
     */
    fun hasMoreFromPage(fetchedCount: Int, pageSize: Int): Boolean {
        if (pageSize <= 0) return false
        return fetchedCount >= pageSize
    }

    /**
     * Normalizes movement quantity sign based on [StockMovementDto.movementType]
     * so inbound/outbound math is deterministic across web and mobile records.
     */
    fun signedMovementDelta(mv: StockMovementDto): Double {
        return when (mv.movementType.lowercase()) {
            "stock_in", "purchase", "sale_return" -> abs(mv.quantityDelta)
            "stock_out", "sale", "purchase_return", "damaged" -> -abs(mv.quantityDelta)
            "adjustment" -> mv.quantityDelta
            else -> mv.quantityDelta
        }
    }

    /**
     * Computes accurate available stock balance from opening stock plus signed movements.
     * Never returns negative stock when clamped.
     */
    fun calculateAvailableStock(
        openingStock: Double,
        movements: List<StockMovementDto>
    ): Double {
        val netDelta = movements.sumOf { signedMovementDelta(it) }
        return (openingStock + netDelta).coerceAtLeast(0.0)
    }

    /**
     * Computes effective purchase price when saving an edit: preserves the existing cost
     * if the user lacks cost-edit permission, otherwise applies the validated new cost.
     */
    fun resolveEditedPurchasePrice(
        canEditCost: Boolean,
        newInputCost: Double,
        existingCost: Double?
    ): Double {
        return if (canEditCost) newInputCost.coerceAtLeast(0.0) else (existingCost ?: 0.0).coerceAtLeast(0.0)
    }

    /**
     * Extracts the latest positive unit purchase price per product from active stock vouchers
     * so stock valuations do not drop to 0 when a product row temporarily lacks purchasePrice.
     */
    fun latestVoucherUnitCostByProduct(
        stockVouchers: List<StockEntryVoucherDto>,
        deletedVoucherIds: Set<String> = emptySet()
    ): Map<String, Double> {
        val result = mutableMapOf<String, Double>()
        stockVouchers
            .distinctBy { it.id }
            .filterNot { it.id in deletedVoucherIds || it.productId.isBlank() }
            .sortedByDescending { it.createdAt.orEmpty() }
            .forEach { v ->
                if (v.productId in result) return@forEach
                val unitCost = extractVoucherUnitCost(v)
                if (unitCost != null && unitCost > 0.0) {
                    result[v.productId] = unitCost
                }
            }
        return result
    }

    private fun extractVoucherUnitCost(v: StockEntryVoucherDto): Double? {
        return when {
            v.unitPurchasePrice > 0.0 -> v.unitPurchasePrice
            v.quantity > 0.0 && v.totalCostValue > 0.0 -> v.totalCostValue / v.quantity
            else -> null
        }
    }

    /**
     * Builds the authoritative, deduplicated list of inbound stock entries for valuation and history:
     * - Prices each inbound movement (`stock_in`, `purchase`, or positive `adjustment`) using its
     *   matching stock voucher cost snapshot when available, falling back to product purchasePrice
     *   (or latest positive voucher cost) so later price edits do not corrupt past stock values.
     * - Recovers any unlogged opening or directly edited stock (`stockQuantity - netMovements > 0`)
     *   even when later `stock_in` or `purchase` movements exist for the same product, without
     *   double-counting movements that are already logged.
     */
    fun buildStockEntryRecords(
        products: List<ProductDto>,
        stockMovements: List<StockMovementDto>,
        stockVouchers: List<StockEntryVoucherDto>,
        deletedVoucherIds: Set<String> = emptySet(),
        canViewPurchasePrice: Boolean = true
    ): List<ResolvedStockEntry> {
        val realProducts = products
            .distinctBy { it.id }
            .filterNot {
                it.sku.equals(SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) ||
                    it.status.equals("inactive", ignoreCase = true)
            }
        val prodById = realProducts.associateBy { it.id }
        val realProdIds = prodById.keys

        val activeVouchers = stockVouchers
            .distinctBy { it.id }
            .filterNot { it.id in deletedVoucherIds || it.productId.isBlank() }
            .sortedByDescending { it.createdAt.orEmpty() }
        val latestVoucherCostByProdId = latestVoucherUnitCostByProduct(activeVouchers, emptySet())
        val voucherPoolByProdId = activeVouchers
            .groupBy { it.productId }
            .mapValues { (_, list) -> list.toMutableList() }

        fun takeMatchingVoucher(
            productId: String,
            qty: Double,
            isoDate: String?,
            typeHint: String
        ): StockEntryVoucherDto? {
            val pool = voucherPoolByProdId[productId] ?: return null
            if (pool.isEmpty()) return null
            val targetDate = DateUtils.localDateKey(isoDate)
            val targetQtyKey = (qty * 1000.0).roundToLong()

            fun qtyMatches(v: StockEntryVoucherDto): Boolean =
                (v.quantity * 1000.0).roundToLong() == targetQtyKey

            fun typeMatches(v: StockEntryVoucherDto): Boolean {
                val vt = v.entryType.lowercase()
                return when (typeHint) {
                    "new_product" -> vt == "new_product" || vt == "opening"
                    "purchase" -> vt == "purchase"
                    else -> vt == "stock_in" || vt == "adjustment"
                }
            }

            fun dateMatches(v: StockEntryVoucherDto): Boolean =
                targetDate.isNotBlank() && DateUtils.localDateKey(v.createdAt) == targetDate

            val idx = pool.indexOfFirst { qtyMatches(it) && dateMatches(it) && typeMatches(it) }
                .takeIf { it >= 0 }
                ?: pool.indexOfFirst { qtyMatches(it) && dateMatches(it) }.takeIf { it >= 0 }
                ?: pool.indexOfFirst { qtyMatches(it) && typeMatches(it) }.takeIf { it >= 0 }
                ?: pool.indexOfFirst { qtyMatches(it) }.takeIf { it >= 0 }
                ?: -1
            return if (idx >= 0) pool.removeAt(idx) else null
        }

        val realMovements = stockMovements
            .distinctBy { it.id }
            .filter { it.productId in realProdIds && "synth-mv-${it.id}" !in deletedVoucherIds }
            .sortedByDescending { it.createdAt.orEmpty() }

        val movementNetByProd = mutableMapOf<String, Double>()
        val entries = mutableListOf<ResolvedStockEntry>()

        realMovements.forEach { mv ->
            val signedDelta = signedMovementDelta(mv)
            movementNetByProd[mv.productId] = (movementNetByProd[mv.productId] ?: 0.0) + signedDelta

            val tLower = mv.movementType.lowercase()
            val isInbound = (tLower == "stock_in" || tLower == "purchase" || tLower == "adjustment") &&
                signedDelta > QTY_EPSILON
            if (isInbound) {
                val prod = prodById[mv.productId]
                val matchedVoucher = takeMatchingVoucher(mv.productId, signedDelta, mv.createdAt, tLower)
                val voucherUnitCost = matchedVoucher?.let { extractVoucherUnitCost(it) }
                val unitCost = voucherUnitCost
                    ?: prod?.purchasePrice?.takeIf { it > 0.0 }
                    ?: latestVoucherCostByProdId[mv.productId]
                    ?: 0.0
                val unitSell = matchedVoucher?.unitSellingPrice?.takeIf { it > 0.0 }
                    ?: prod?.sellingPrice?.coerceAtLeast(0.0)
                    ?: 0.0
                val unitVal = if (canViewPurchasePrice) unitCost else unitSell
                entries += ResolvedStockEntry(
                    id = "stk_mv_${mv.id}",
                    productId = mv.productId,
                    product = prod,
                    movement = mv,
                    matchedVoucher = matchedVoucher,
                    isInitialUnlogged = false,
                    quantity = signedDelta,
                    unitCost = unitCost,
                    unitSell = unitSell,
                    unitValue = unitVal,
                    totalValue = CurrencyFormatter.round2(signedDelta * unitVal),
                    createdAt = mv.createdAt
                )
            }
        }

        realProducts.forEach { prod ->
            if ("synth-prod-${prod.id}" in deletedVoucherIds) return@forEach
            val netAfter = movementNetByProd[prod.id] ?: 0.0
            val unloggedQty = prod.stockQuantity - netAfter
            if (unloggedQty > QTY_EPSILON) {
                val dateIso = prod.createdAt?.takeIf { it.isNotBlank() } ?: prod.updatedAt
                val matchedVoucher = takeMatchingVoucher(prod.id, unloggedQty, dateIso, "new_product")
                val voucherUnitCost = matchedVoucher?.let { extractVoucherUnitCost(it) }
                val unitCost = voucherUnitCost
                    ?: prod.purchasePrice?.takeIf { it > 0.0 }
                    ?: latestVoucherCostByProdId[prod.id]
                    ?: 0.0
                val unitSell = matchedVoucher?.unitSellingPrice?.takeIf { it > 0.0 }
                    ?: prod.sellingPrice.coerceAtLeast(0.0)
                val unitVal = if (canViewPurchasePrice) unitCost else unitSell
                entries += ResolvedStockEntry(
                    id = "stk_prod_${prod.id}",
                    productId = prod.id,
                    product = prod,
                    movement = null,
                    matchedVoucher = matchedVoucher,
                    isInitialUnlogged = true,
                    quantity = unloggedQty,
                    unitCost = unitCost,
                    unitSell = unitSell,
                    unitValue = unitVal,
                    totalValue = CurrencyFormatter.round2(unloggedQty * unitVal),
                    createdAt = dateIso
                )
            }
        }

        return entries
    }

    /**
     * Formats stock quantity cleanly: shows integer digits for whole numbers,
     * and up to 2 decimals for fractional units (e.g. kg/litre).
     */
    fun formatQuantity(qty: Double, languageCode: String): String {
        val rounded = CurrencyFormatter.round2(qty.coerceAtLeast(0.0))
        val raw = if (rounded % 1.0 == 0.0) {
            rounded.toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
        }
        return DateUtils.localizeDigits(raw, languageCode)
    }
}
