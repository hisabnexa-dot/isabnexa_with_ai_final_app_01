package com.example.data.offline

import android.content.Context
import android.net.Uri
import com.example.core.model.*
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.util.UUID

@JsonClass(generateAdapter = true)
data class OfflineAccountSnapshot(
    val userId: String = "",
    val profile: ProfileDto = ProfileDto(),
    val businesses: List<BusinessDto> = emptyList(),
    val appSettings: AppSettingsDto = AppSettingsDto(),
    val membersByBusiness: Map<String, List<BusinessMemberDto>> = emptyMap(),
    val updatedAtMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class OfflineBusinessSnapshot(
    val businessId: String = "",
    val dashboard: DashboardSummaryDto = DashboardSummaryDto(),
    val customers: List<CustomerDto> = emptyList(),
    val suppliers: List<SupplierDto> = emptyList(),
    val products: List<ProductDto> = emptyList(),
    val stockMovements: List<StockMovementDto> = emptyList(),
    val stockVouchers: List<StockEntryVoucherDto> = emptyList(),
    val sales: List<SaleDto> = emptyList(),
    val purchases: List<PurchaseDto> = emptyList(),
    val invoices: List<InvoiceDto> = emptyList(),
    val salesReturns: List<SaleReturnDto> = emptyList(),
    val expenses: List<ExpenseDto> = emptyList(),
    val incomeList: List<IncomeDto> = emptyList(),
    val payments: List<PaymentDto> = emptyList(),
    val members: List<BusinessMemberDto> = emptyList(),
    val updatedAtMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class PendingSaleItemPayload(
    val productId: String = "",
    val customName: String = "",
    val quantity: Double = 1.0,
    val unitPrice: Double = 0.0,
    val purchasePrice: Double? = null,
    val discountAmount: Double = 0.0
)

@JsonClass(generateAdapter = true)
data class PendingPurchaseItemPayload(
    val productId: String = "",
    val quantity: Double = 1.0,
    val purchasePrice: Double = 0.0
)

@JsonClass(generateAdapter = true)
data class PendingSyncOp(
    val opId: String = UUID.randomUUID().toString(),
    val businessId: String = "",
    val opType: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val localId: String = "",
    val secondaryLocalId: String = "",
    val targetId: String = "",
    val customerId: String? = null,
    val supplierId: String? = null,
    val saleId: String = "",
    val name: String = "",
    val phone: String = "",
    val company: String = "",
    val address: String = "",
    val category: String = "",
    val sku: String = "",
    val barcode: String = "",
    val qrCode: String = "",
    val unit: String = "Pcs",
    val description: String = "",
    val movementType: String = "",
    val partyType: String = "",
    val partyName: String = "",
    val partyPhone: String = "",
    val paymentMethod: String = "cash",
    val referenceNo: String = "",
    val note: String = "",
    val dateStr: String = "",
    val saleDateIso: String? = null,
    val localFilePath: String? = null,
    val amount: Double = 0.0,
    val purchasePrice: Double = 0.0,
    val sellingPrice: Double = 0.0,
    val quantity: Double = 0.0,
    val minStock: Double = 5.0,
    val discount: Double = 0.0,
    val vatPercent: Double = 0.0,
    val paidAmount: Double = 0.0,
    val saleItems: List<PendingSaleItemPayload> = emptyList(),
    val purchaseItems: List<PendingPurchaseItemPayload> = emptyList(),
    val attempts: Int = 0
)

@JsonClass(generateAdapter = true)
data class PendingOutboxEnvelope(
    val ops: List<PendingSyncOp> = emptyList(),
    val idAliases: Map<String, String> = emptyMap(),
    val deletedProductIds: Set<String> = emptySet(),
    val deletedVoucherIds: Set<String> = emptySet(),
    val resetBeforeEpochMs: Long = 0L
)

class OfflineSyncStore(private val context: Context) {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val accountAdapter = moshi.adapter(OfflineAccountSnapshot::class.java)
    private val businessAdapter = moshi.adapter(OfflineBusinessSnapshot::class.java)
    private val outboxAdapter = moshi.adapter(PendingOutboxEnvelope::class.java)

    private val storeLock = Any()

    private val rootDir: File
        get() = File(context.filesDir, "hisabnexa_offline").apply { mkdirs() }

    private val mediaDir: File
        get() = File(context.filesDir, "hisabnexa_offline_media").apply { mkdirs() }

    private fun safeKey(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }

    private fun accountFile(userId: String): File = File(rootDir, "account_${safeKey(userId)}.json")
    private fun businessFile(businessId: String): File = File(rootDir, "business_${safeKey(businessId)}.json")
    private fun outboxFile(businessId: String): File = File(rootDir, "outbox_${safeKey(businessId)}.json")

    private fun writeAtomically(target: File, json: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun copyUriToOfflineMedia(uri: Uri): String? {
        return try {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val ext = if (mime.contains("png", ignoreCase = true)) "png" else "jpg"
            val dest = File(mediaDir, "${UUID.randomUUID()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (dest.exists() && dest.length() > 0L) dest.absolutePath else null
        } catch (_: Exception) {
            null
        }
    }

    fun deleteOfflineMediaFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists() && file.parentFile?.canonicalPath == mediaDir.canonicalPath) {
                file.delete()
            }
        }
    }

    fun saveAccountSnapshot(snapshot: OfflineAccountSnapshot) {
        if (snapshot.userId.isBlank()) return
        synchronized(storeLock) {
            runCatching {
                val json = accountAdapter.toJson(snapshot.copy(updatedAtMs = System.currentTimeMillis()))
                writeAtomically(accountFile(snapshot.userId), json)
            }
        }
    }

    fun loadAccountSnapshot(userId: String): OfflineAccountSnapshot? {
        if (userId.isBlank()) return null
        synchronized(storeLock) {
            return runCatching {
                val file = accountFile(userId)
                if (!file.exists()) return null
                accountAdapter.fromJson(file.readText(Charsets.UTF_8))
            }.getOrNull()
        }
    }

    fun saveBusinessSnapshot(snapshot: OfflineBusinessSnapshot) {
        if (snapshot.businessId.isBlank()) return
        synchronized(storeLock) {
            runCatching {
                val json = businessAdapter.toJson(snapshot.copy(updatedAtMs = System.currentTimeMillis()))
                writeAtomically(businessFile(snapshot.businessId), json)
            }
        }
    }

    fun loadBusinessSnapshot(businessId: String): OfflineBusinessSnapshot? {
        if (businessId.isBlank()) return null
        synchronized(storeLock) {
            return runCatching {
                val file = businessFile(businessId)
                if (!file.exists()) return null
                businessAdapter.fromJson(file.readText(Charsets.UTF_8))
            }.getOrNull()
        }
    }

    private fun loadEnvelopeLocked(businessId: String): PendingOutboxEnvelope {
        if (businessId.isBlank()) return PendingOutboxEnvelope()
        return runCatching {
            val file = outboxFile(businessId)
            if (!file.exists()) return PendingOutboxEnvelope()
            outboxAdapter.fromJson(file.readText(Charsets.UTF_8)) ?: PendingOutboxEnvelope()
        }.getOrDefault(PendingOutboxEnvelope())
    }

    private fun saveEnvelopeLocked(businessId: String, envelope: PendingOutboxEnvelope) {
        if (businessId.isBlank()) return
        runCatching {
            writeAtomically(outboxFile(businessId), outboxAdapter.toJson(envelope))
        }
    }

    fun getOutbox(businessId: String): List<PendingSyncOp> {
        if (businessId.isBlank()) return emptyList()
        synchronized(storeLock) {
            return loadEnvelopeLocked(businessId).ops
        }
    }

    fun hasPendingOps(businessId: String): Boolean {
        return getOutbox(businessId).isNotEmpty()
    }

    fun resolveAlias(businessId: String, id: String?): String? {
        if (id.isNullOrBlank()) return id
        synchronized(storeLock) {
            val aliases = loadEnvelopeLocked(businessId).idAliases
            var current = id
            var hops = 0
            while (aliases.containsKey(current) && hops < 5) {
                current = aliases[current] ?: break
                hops++
            }
            return current
        }
    }

    fun enqueueOp(op: PendingSyncOp) {
        if (op.businessId.isBlank()) return
        synchronized(storeLock) {
            val env = loadEnvelopeLocked(op.businessId)
            saveEnvelopeLocked(op.businessId, env.copy(ops = env.ops + op))
        }
    }

    fun removeOp(businessId: String, opId: String) {
        if (businessId.isBlank()) return
        synchronized(storeLock) {
            val env = loadEnvelopeLocked(businessId)
            saveEnvelopeLocked(
                businessId,
                env.copy(ops = env.ops.filterNot { it.opId == opId })
            )
        }
    }

    fun incrementAttempt(businessId: String, opId: String) {
        if (businessId.isBlank()) return
        synchronized(storeLock) {
            val env = loadEnvelopeLocked(businessId)
            saveEnvelopeLocked(
                businessId,
                env.copy(ops = env.ops.map { if (it.opId == opId) it.copy(attempts = it.attempts + 1) else it })
            )
        }
    }

    fun recordDeletedProductId(businessId: String, productId: String) {
        if (businessId.isBlank() || productId.isBlank()) return
        synchronized(storeLock) {
            val env = loadEnvelopeLocked(businessId)
            val resolved = run {
                var cur = productId
                var hops = 0
                while (env.idAliases.containsKey(cur) && hops < 5) {
                    cur = env.idAliases[cur] ?: break
                    hops++
                }
                cur
            }
            val nextProducts = (env.deletedProductIds + productId + resolved).toList().takeLast(500).toSet()
            val nextVouchers = (env.deletedVoucherIds + "prod-$productId" + "prod-$resolved").toList().takeLast(500).toSet()
            saveEnvelopeLocked(
                businessId,
                env.copy(deletedProductIds = nextProducts, deletedVoucherIds = nextVouchers)
            )
        }
    }

    fun getDeletedProductIds(businessId: String): Set<String> {
        if (businessId.isBlank()) return emptySet()
        synchronized(storeLock) {
            return loadEnvelopeLocked(businessId).deletedProductIds
        }
    }

    fun recordDeletedVoucherId(businessId: String, voucherId: String) {
        if (businessId.isBlank() || voucherId.isBlank()) return
        synchronized(storeLock) {
            val env = loadEnvelopeLocked(businessId)
            val nextVouchers = (env.deletedVoucherIds + voucherId).toList().takeLast(500).toSet()
            saveEnvelopeLocked(businessId, env.copy(deletedVoucherIds = nextVouchers))
        }
    }

    fun getDeletedVoucherIds(businessId: String): Set<String> {
        if (businessId.isBlank()) return emptySet()
        synchronized(storeLock) {
            return loadEnvelopeLocked(businessId).deletedVoucherIds
        }
    }

    fun setResetCutoffEpochMs(businessId: String, epochMs: Long) {
        if (businessId.isBlank()) return
        synchronized(storeLock) {
            val env = loadEnvelopeLocked(businessId)
            saveEnvelopeLocked(businessId, env.copy(ops = emptyList(), resetBeforeEpochMs = epochMs))
        }
    }

    fun getResetCutoffEpochMs(businessId: String): Long {
        if (businessId.isBlank()) return 0L
        synchronized(storeLock) {
            return loadEnvelopeLocked(businessId).resetBeforeEpochMs
        }
    }

    fun clearPendingOps(businessId: String) {
        if (businessId.isBlank()) return
        synchronized(storeLock) {
            val env = loadEnvelopeLocked(businessId)
            saveEnvelopeLocked(businessId, env.copy(ops = emptyList()))
        }
    }

    fun removePendingOpsForLocalProduct(businessId: String, localProductId: String) {
        if (businessId.isBlank() || !localProductId.startsWith("local-")) return
        synchronized(storeLock) {
            val env = loadEnvelopeLocked(businessId)
            val filtered = env.ops.filterNot { op ->
                (op.opType == "CREATE_PRODUCT" && op.localId == localProductId) ||
                    ((op.opType == "UPDATE_PRODUCT" || op.opType == "ADJUST_STOCK" || op.opType == "DELETE_PRODUCT") && op.targetId == localProductId)
            }
            saveEnvelopeLocked(businessId, env.copy(ops = filtered))
        }
    }

    fun remapEntityId(businessId: String, entityType: String, localId: String, serverId: String) {
        if (businessId.isBlank() || localId.isBlank() || serverId.isBlank() || localId == serverId) return
        synchronized(storeLock) {
            val env = loadEnvelopeLocked(businessId)
            val newAliases = env.idAliases.toMutableMap().apply { put(localId, serverId) }
            val updatedOps = env.ops.map { op ->
                when (entityType) {
                    "customer" -> op.copy(
                        customerId = if (op.customerId == localId) serverId else op.customerId,
                        targetId = if ((op.opType == "DELETE_CUSTOMER" || op.opType == "ADD_CUSTOMER_DUE" || (op.opType == "RECORD_PAYMENT" && op.partyType == "customer")) && op.targetId == localId) serverId else op.targetId
                    )
                    "supplier" -> op.copy(
                        supplierId = if (op.supplierId == localId) serverId else op.supplierId,
                        targetId = if ((op.opType == "DELETE_SUPPLIER" || (op.opType == "RECORD_PAYMENT" && op.partyType == "supplier")) && op.targetId == localId) serverId else op.targetId
                    )
                    "product" -> op.copy(
                        targetId = if ((op.opType == "ADJUST_STOCK" || op.opType == "UPDATE_PRODUCT" || op.opType == "SALE_RETURN" || op.opType == "DELETE_PRODUCT") && op.targetId == localId) serverId else op.targetId,
                        saleItems = op.saleItems.map { item ->
                            if (item.productId == localId) item.copy(productId = serverId) else item
                        },
                        purchaseItems = op.purchaseItems.map { item ->
                            if (item.productId == localId) item.copy(productId = serverId) else item
                        }
                    )
                    "sale" -> op.copy(
                        saleId = if (op.opType == "SALE_RETURN" && op.saleId == localId) serverId else op.saleId
                    )
                    "expense" -> op.copy(
                        targetId = if ((op.opType == "UPDATE_EXPENSE" || op.opType == "DELETE_EXPENSE") && op.targetId == localId) serverId else op.targetId
                    )
                    else -> op
                }
            }
            saveEnvelopeLocked(businessId, env.copy(ops = updatedOps, idAliases = newAliases))

            val snap = runCatching {
                val file = businessFile(businessId)
                if (file.exists()) businessAdapter.fromJson(file.readText(Charsets.UTF_8)) else null
            }.getOrNull()

            if (snap != null) {
                val updatedSnap = when (entityType) {
                    "customer" -> snap.copy(
                        customers = snap.customers.map { if (it.id == localId) it.copy(id = serverId) else it }.distinctBy { it.id },
                        sales = snap.sales.map { if (it.customerId == localId) it.copy(customerId = serverId) else it }.distinctBy { it.id },
                        payments = snap.payments.map { if (it.customerId == localId) it.copy(customerId = serverId) else it }.distinctBy { it.id }
                    )
                    "supplier" -> snap.copy(
                        suppliers = snap.suppliers.map { if (it.id == localId) it.copy(id = serverId) else it }.distinctBy { it.id },
                        purchases = snap.purchases.map { if (it.supplierId == localId) it.copy(supplierId = serverId) else it }.distinctBy { it.id },
                        payments = snap.payments.map { if (it.supplierId == localId) it.copy(supplierId = serverId) else it }.distinctBy { it.id }
                    )
                    "product" -> snap.copy(
                        products = snap.products.map { if (it.id == localId) it.copy(id = serverId) else it }.distinctBy { it.id },
                        stockMovements = snap.stockMovements.map { if (it.productId == localId) it.copy(productId = serverId) else it }.distinctBy { it.id },
                        salesReturns = snap.salesReturns.map { if (it.productId == localId) it.copy(productId = serverId) else it }.distinctBy { it.id }
                    )
                    "sale" -> snap.copy(
                        sales = snap.sales.map { if (it.id == localId) it.copy(id = serverId) else it }.distinctBy { it.id },
                        invoices = snap.invoices.map { if (it.saleId == localId) it.copy(saleId = serverId) else it }.distinctBy { it.id },
                        salesReturns = snap.salesReturns.map { if (it.saleId == localId) it.copy(saleId = serverId) else it }.distinctBy { it.id }
                    )
                    "expense" -> snap.copy(
                        expenses = snap.expenses.map { if (it.id == localId) it.copy(id = serverId) else it }.distinctBy { it.id }
                    )
                    else -> snap
                }
                runCatching {
                    writeAtomically(businessFile(businessId), businessAdapter.toJson(updatedSnap))
                }
            }
        }
    }

    fun clearAll() {
        synchronized(storeLock) {
            runCatching { rootDir.deleteRecursively() }
            runCatching { mediaDir.deleteRecursively() }
        }
    }

    companion object {
        fun recomputeDashboardSummary(
            sales: List<SaleDto>,
            purchases: List<PurchaseDto>,
            expenses: List<ExpenseDto>,
            incomeList: List<IncomeDto>,
            customers: List<CustomerDto>,
            suppliers: List<SupplierDto>,
            products: List<ProductDto>,
            canViewProfit: Boolean,
            stockVouchers: List<StockEntryVoucherDto> = emptyList(),
            stockMovements: List<StockMovementDto> = emptyList()
        ): DashboardSummaryDto {
            val totalSales = sales.sumOf { it.grandTotal }
            val totalReceived = sales.sumOf { it.paidAmount }
            val totalPurchases = com.example.core.util.PurchaseMetricsCalculator.computeTotals(
                purchases = purchases,
                stockVouchers = stockVouchers,
                stockMovements = stockMovements,
                products = products,
                sales = sales
            ).allTime
            val totalExpenses = expenses
                .filterNot {
                    com.example.core.util.FinanceMetricsHelper.isLossExpenseCategory(it.category) ||
                        com.example.core.util.FinanceMetricsHelper.isCashTransferOrDepositExpense(it.category, it.description)
                }
                .sumOf { it.amount }
            val totalLosses = expenses
                .filter { com.example.core.util.FinanceMetricsHelper.isLossExpenseCategory(it.category) }
                .sumOf { it.amount }
            val totalIncome = incomeList.sumOf { it.amount }
            val totalGrossProfit = sales.sumOf { com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it) }
            val netProfit = if (canViewProfit) (totalGrossProfit + totalIncome - totalExpenses - totalLosses) else null
            val totalCustomerDue = customers.sumOf { it.currentDue }
            val totalSupplierDue = suppliers.sumOf { it.currentDue }
            val lowStock = products.count { it.stockQuantity <= it.minStock }
            return DashboardSummaryDto(
                totalSales = totalSales,
                totalReceived = totalReceived,
                totalPurchases = totalPurchases,
                totalExpenses = totalExpenses,
                totalIncome = totalIncome,
                totalProfit = netProfit,
                canViewProfit = canViewProfit,
                totalCustomerDue = totalCustomerDue,
                totalSupplierDue = totalSupplierDue,
                totalCustomers = customers.size,
                totalSuppliers = suppliers.size,
                totalProducts = products.size,
                lowStockProducts = lowStock
            )
        }
    }
}
