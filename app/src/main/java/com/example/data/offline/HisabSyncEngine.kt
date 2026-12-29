package com.example.data.offline

import android.util.Log
import com.example.core.model.PosCartItem
import com.example.core.model.ProductDto
import com.example.core.model.PurchaseCartItem
import com.example.core.util.PhoneUtils
import com.example.data.repository.HisabNexaRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

data class SyncFlushResult(
    val isEmpty: Boolean,
    val lastError: String? = null,
    val failedCount: Int = 0,
    val hadTransientError: Boolean = false
)

class HisabSyncEngine(
    private val repo: HisabNexaRepository,
    private val store: OfflineSyncStore
) {
    private val syncMutex = Mutex()

    private val protectedStockOps = setOf("CREATE_PRODUCT", "UPDATE_PRODUCT", "ADJUST_STOCK")

    /**
     * Silently flushes all queued offline operations for [businessId] in strict FIFO order.
     * Returns true if the outbox is completely empty after flushing (safe to refresh from server).
     */
    suspend fun flushOutboxSilently(businessId: String): Boolean =
        flushOutboxWithReport(businessId).isEmpty

    /**
     * Flushes queued offline operations and returns a detailed report so callers can surface
     * permanent Supabase errors instead of silently losing stock/product writes.
     */
    suspend fun flushOutboxWithReport(businessId: String): SyncFlushResult {
        if (businessId.isBlank()) return SyncFlushResult(isEmpty = false)
        return syncMutex.withLock {
            val initialOps = store.getOutbox(businessId)
            if (initialOps.isEmpty()) return@withLock SyncFlushResult(isEmpty = true)

            // Silently ensure JWT is valid before replaying queued mutations
            runCatching { repo.ensureValidSession() }

            var lastError: String? = null
            var failedCount = 0
            var hadTransient = false
            val failedLocalProductIds = mutableSetOf<String>()

            for (rawOp in initialOps) {
                // Re-read latest version of this op in case an earlier op remapped its IDs
                val currentOutbox = store.getOutbox(businessId)
                val op = currentOutbox.firstOrNull { it.opId == rawOp.opId } ?: continue

                // Skip ops that depend on a product whose CREATE_PRODUCT failed earlier in this pass
                val resolvedTarget = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                if (op.opType in setOf("UPDATE_PRODUCT", "ADJUST_STOCK", "DELETE_PRODUCT") &&
                    resolvedTarget.startsWith("local-")
                ) {
                    val hasPendingCreate = currentOutbox.any {
                        it.opType == "CREATE_PRODUCT" && it.localId == resolvedTarget
                    }
                    if (!hasPendingCreate) {
                        Log.w("HisabNexaSync", "Dropping orphaned op=${op.opType} for missing local product $resolvedTarget")
                        store.removeOp(businessId, op.opId)
                    } else if (resolvedTarget in failedLocalProductIds) {
                        failedCount++
                    }
                    continue
                }
                if (op.opType in setOf("UPDATE_EXPENSE", "DELETE_EXPENSE") &&
                    resolvedTarget.startsWith("local-")
                ) {
                    val hasPendingCreate = currentOutbox.any {
                        it.opType == "CREATE_EXPENSE" && it.localId == resolvedTarget
                    }
                    if (!hasPendingCreate) {
                        Log.w("HisabNexaSync", "Dropping orphaned op=${op.opType} for missing local expense $resolvedTarget")
                        store.removeOp(businessId, op.opId)
                    }
                    continue
                }

                val result = executeOp(businessId, op)
                if (result.isSuccess) {
                    store.removeOp(businessId, op.opId)
                } else {
                    val err = result.exceptionOrNull() ?: IllegalStateException("Sync failed")
                    val errMsg = err.message?.takeIf { it.isNotBlank() } ?: "Sync failed"
                    val isTransient = repo.isTransientSyncFailure(err)
                    Log.e(
                        "HisabNexaSync",
                        "Sync failed op=${op.opType} local=${op.localId} target=$resolvedTarget attempt=${op.attempts} transient=$isTransient err=$errMsg"
                    )
                    if (isTransient) {
                        repo.resetConnectionPool()
                        hadTransient = true
                        failedCount++
                        // Offline or temporary network/server issue — pause cleanly and let ViewModel auto-retry
                        return@withLock SyncFlushResult(
                            isEmpty = false,
                            lastError = lastError,
                            failedCount = failedCount,
                            hadTransientError = true
                        )
                    } else {
                        failedCount++
                        lastError = errMsg
                        if (op.opType == "CREATE_PRODUCT" && op.localId.isNotBlank()) {
                            failedLocalProductIds += op.localId
                        }
                        if (op.opType in protectedStockOps) {
                            // Never silently delete user's unsynced products/stock adjustments!
                            // Keep in outbox so local UI & subsequent syncs preserve them until fixed.
                            store.incrementAttempt(businessId, op.opId)
                        } else if (op.attempts >= 2) {
                            Log.w("HisabNexaSync", "Dropping poisoned op=${op.opType} after 3 attempts: $errMsg")
                            store.removeOp(businessId, op.opId)
                        } else {
                            store.incrementAttempt(businessId, op.opId)
                        }
                    }
                }
            }
            SyncFlushResult(
                isEmpty = store.getOutbox(businessId).isEmpty(),
                lastError = lastError,
                failedCount = failedCount,
                hadTransientError = hadTransient
            )
        }
    }

    private suspend fun executeOp(businessId: String, op: PendingSyncOp): Result<Unit> = runCatching {
        when (op.opType) {
            "CREATE_CUSTOMER" -> {
                val existingMatch = if (op.note == "auto_from_sale") {
                    val serverCustomers = runCatching { repo.getCustomers(businessId) }.getOrNull().orEmpty()
                    val normPhone = if (op.phone.isNotBlank()) PhoneUtils.normalize(op.phone) else ""
                    serverCustomers.firstOrNull { c ->
                        normPhone.isNotBlank() && c.phone.isNotBlank() && PhoneUtils.normalize(c.phone) == normPhone
                    } ?: serverCustomers.firstOrNull { c ->
                        op.name.isNotBlank() && c.name.trim().equals(op.name.trim(), ignoreCase = true)
                    }
                } else null

                val serverCustomer = existingMatch ?: repo.createCustomer(
                    businessId = businessId,
                    name = op.name,
                    phone = op.phone,
                    address = op.address,
                    openingDue = op.amount
                ).getOrThrow()
                store.remapEntityId(businessId, "customer", op.localId, serverCustomer.id)
            }

            "DELETE_CUSTOMER" -> {
                val targetId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                if (!targetId.startsWith("local-")) {
                    repo.deleteCustomer(targetId).getOrThrow()
                }
            }

            "CREATE_SUPPLIER" -> {
                val created = repo.createSupplier(
                    businessId = businessId,
                    name = op.name,
                    phone = op.phone,
                    company = op.company,
                    address = op.address,
                    openingDue = op.amount
                ).getOrThrow()
                store.remapEntityId(businessId, "supplier", op.localId, created.id)
            }

            "DELETE_SUPPLIER" -> {
                val targetId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                if (!targetId.startsWith("local-")) {
                    repo.deleteSupplier(targetId).getOrThrow()
                }
            }

            "CREATE_PRODUCT" -> {
                var uploadedUrl: String? = null
                val localPath = op.localFilePath
                if (!localPath.isNullOrBlank()) {
                    val localFile = java.io.File(localPath)
                    if (localFile.exists()) {
                        val upRes = repo.uploadFileToStorage("product-images", localPath)
                        if (upRes.isFailure) {
                            upRes.exceptionOrNull()?.let { upErr ->
                                if (repo.isTransientSyncFailure(upErr)) throw upErr
                            }
                        } else {
                            uploadedUrl = upRes.getOrNull()
                        }
                    }
                }
                val baseSku = op.sku.ifBlank { "SKU-${System.currentTimeMillis().toString().takeLast(6)}" }
                val createAttempt = repo.createProduct(
                    businessId = businessId,
                    name = op.name,
                    category = op.category,
                    sku = baseSku,
                    barcode = op.barcode,
                    qrCode = op.qrCode,
                    purchasePrice = op.purchasePrice,
                    sellingPrice = op.sellingPrice,
                    stockQuantity = op.quantity,
                    unit = op.unit,
                    minStock = op.minStock,
                    imageUrl = uploadedUrl,
                    description = op.description,
                    createdAt = op.saleDateIso ?: op.dateStr.takeIf { it.isNotBlank() }
                )
                val created = if (createAttempt.isSuccess) {
                    createAttempt.getOrThrow()
                } else {
                    val firstErr = createAttempt.exceptionOrNull()
                    val firstMsg = firstErr?.message.orEmpty().lowercase()
                    val isDupSku = firstMsg.contains("23505") ||
                        firstMsg.contains("duplicate key") ||
                        firstMsg.contains("sku")
                    if (isDupSku) {
                        val uniqueSku = "${baseSku}-${UUID.randomUUID().toString().take(4).uppercase()}"
                        Log.w("HisabNexaSync", "Retrying CREATE_PRODUCT with unique SKU $uniqueSku")
                        repo.createProduct(
                            businessId = businessId,
                            name = op.name,
                            category = op.category,
                            sku = uniqueSku,
                            barcode = op.barcode,
                            qrCode = op.qrCode,
                            purchasePrice = op.purchasePrice,
                            sellingPrice = op.sellingPrice,
                            stockQuantity = op.quantity,
                            unit = op.unit,
                            minStock = op.minStock,
                            imageUrl = uploadedUrl,
                            description = op.description,
                            createdAt = op.saleDateIso ?: op.dateStr.takeIf { it.isNotBlank() }
                        ).getOrThrow()
                    } else {
                        throw firstErr ?: IllegalStateException("Product create failed")
                    }
                }
                store.remapEntityId(businessId, "product", op.localId, created.id)
                store.deleteOfflineMediaFile(localPath)
            }

            "DELETE_PRODUCT" -> {
                val targetId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                if (!targetId.startsWith("local-")) {
                    repo.deleteProduct(targetId).getOrThrow()
                }
            }

            "UPDATE_PRODUCT" -> {
                val targetId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                if (targetId.startsWith("local-")) {
                    throw IllegalStateException("Waiting for product creation to sync before updating")
                }
                var uploadedUrl: String? = null
                val localPath = op.localFilePath
                if (!localPath.isNullOrBlank()) {
                    val localFile = java.io.File(localPath)
                    if (localFile.exists()) {
                        val upRes = repo.uploadFileToStorage("product-images", localPath)
                        if (upRes.isFailure) {
                            upRes.exceptionOrNull()?.let { upErr ->
                                if (repo.isTransientSyncFailure(upErr)) throw upErr
                            }
                        } else {
                            uploadedUrl = upRes.getOrNull()
                        }
                    }
                }
                val patch = buildMap<String, Any?> {
                    put("name", op.name.trim())
                    put("category_name", op.category.ifBlank { "General" })
                    if (op.sku.isNotBlank()) put("sku", op.sku)
                    if (op.barcode.isNotBlank()) put("barcode", op.barcode)
                    if (op.qrCode.isNotBlank()) put("qr_code", op.qrCode)
                    if (op.purchasePrice >= 0.0) put("purchase_price", op.purchasePrice)
                    put("selling_price", op.sellingPrice)
                    put("stock_quantity", op.quantity)
                    put("unit", op.unit.ifBlank { "Pcs" })
                    put("min_stock", op.minStock)
                    put("description", op.description)
                    if (!uploadedUrl.isNullOrBlank()) put("image_url", uploadedUrl)
                }
                repo.updateProduct(targetId, patch, businessId = businessId).getOrThrow()
                store.deleteOfflineMediaFile(localPath)
            }

            "ADJUST_STOCK" -> {
                val productId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                if (productId.startsWith("local-")) {
                    throw IllegalStateException("Waiting for product creation to sync before adjusting stock")
                }
                repo.adjustStock(
                    businessId = businessId,
                    productId = productId,
                    movementType = op.movementType,
                    delta = op.quantity,
                    note = op.note
                ).getOrThrow()
                if (op.purchasePrice > 0.0) {
                    repo.updateProduct(productId, mapOf("purchase_price" to op.purchasePrice), businessId = businessId).getOrThrow()
                }
            }

            "CREATE_SALE" -> {
                val resolvedCustId = op.customerId?.let { store.resolveAlias(businessId, it) ?: it }
                    ?.takeIf { !it.startsWith("local-") }
                val hasBlankProductId = op.saleItems.any { it.productId.isBlank() }
                val carrierProductId = if (hasBlankProductId) {
                    val allProducts = repo.getProductsSecureRaw(businessId)
                    var utilityProduct = allProducts.firstOrNull { it.sku == HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU }
                    val customQtySum = op.saleItems
                        .filter { it.productId.isBlank() }
                        .sumOf { it.quantity }
                        .coerceAtLeast(1.0)
                    val safeStock = customQtySum + 1000.0
                    if (utilityProduct == null) {
                        utilityProduct = repo.createProduct(
                            businessId = businessId,
                            name = "Manual Sale Entry",
                            category = "General",
                            sku = HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU,
                            barcode = "HN-MS-000",
                            qrCode = "HN-MS-000",
                            purchasePrice = 0.0,
                            sellingPrice = 0.0,
                            stockQuantity = safeStock,
                            unit = "Pcs",
                            minStock = 0.0,
                            imageUrl = null,
                            description = "System manual sale carrier"
                        ).getOrThrow()
                        repo.updateProduct(
                            utilityProduct.id,
                            mapOf(
                                "purchase_price" to 0.0,
                                "status" to "inactive"
                            )
                        ).getOrThrow()
                    } else if (utilityProduct.stockQuantity < customQtySum + 10.0 || !utilityProduct.status.equals("inactive", ignoreCase = true)) {
                        repo.updateProduct(
                            utilityProduct.id,
                            mapOf(
                                "stock_quantity" to safeStock,
                                "purchase_price" to 0.0,
                                "status" to "inactive"
                            )
                        ).getOrThrow()
                    }
                    utilityProduct.id
                } else {
                    ""
                }

                val cartItems = op.saleItems.map { item ->
                    val resolvedProdId = if (item.productId.isBlank()) {
                        carrierProductId
                    } else {
                        val candidate = store.resolveAlias(businessId, item.productId) ?: item.productId
                        if (candidate.startsWith("local-")) {
                            throw IllegalStateException("Waiting for product creation to sync before sale")
                        }
                        candidate
                    }
                    val itemCost = (item.purchasePrice ?: 0.0).coerceAtLeast(0.0)
                    PosCartItem(
                        product = ProductDto(
                            id = resolvedProdId,
                            name = item.customName,
                            sellingPrice = item.unitPrice,
                            purchasePrice = itemCost
                        ),
                        quantity = item.quantity,
                        unitPrice = item.unitPrice,
                        purchasePrice = itemCost,
                        discountAmount = item.discountAmount,
                        customName = item.customName
                    )
                }
                val res = repo.createSaleAtomic(
                    businessId = businessId,
                    customerId = resolvedCustId,
                    customerName = op.partyName,
                    customerPhone = op.partyPhone,
                    items = cartItems,
                    overallDiscount = op.discount,
                    vatPercent = op.vatPercent,
                    paidAmount = op.paidAmount,
                    paymentMethod = op.paymentMethod,
                    notes = op.note,
                    saleDateIso = op.saleDateIso
                ).getOrThrow()
                val serverSaleId = res["sale_id"]?.toString().orEmpty()
                if (serverSaleId.isNotBlank() && op.localId.isNotBlank()) {
                    store.remapEntityId(businessId, "sale", op.localId, serverSaleId)
                }
            }

            "CREATE_PURCHASE" -> {
                val resolvedSupId = op.supplierId?.let { store.resolveAlias(businessId, it) ?: it }
                    ?.takeIf { !it.startsWith("local-") }
                val cartItems = op.purchaseItems.map { item ->
                    val resolvedProdId = store.resolveAlias(businessId, item.productId) ?: item.productId
                    if (resolvedProdId.startsWith("local-")) {
                        throw IllegalStateException("Waiting for product creation to sync before purchase")
                    }
                    PurchaseCartItem(
                        product = ProductDto(id = resolvedProdId, purchasePrice = item.purchasePrice),
                        quantity = item.quantity,
                        purchasePrice = item.purchasePrice
                    )
                }
                repo.createPurchaseAtomic(
                    businessId = businessId,
                    supplierId = resolvedSupId,
                    supplierName = op.partyName,
                    supplierPhone = op.partyPhone,
                    items = cartItems,
                    discountAmount = op.discount,
                    paidAmount = op.paidAmount,
                    paymentMethod = op.paymentMethod,
                    notes = op.note
                ).getOrThrow()
            }

            "SALE_RETURN" -> {
                val resolvedSaleId = store.resolveAlias(businessId, op.saleId) ?: op.saleId
                val resolvedProdId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                repo.processSaleReturn(
                    businessId = businessId,
                    saleId = resolvedSaleId,
                    productId = resolvedProdId,
                    quantity = op.quantity,
                    refundAmount = op.amount,
                    reason = op.note
                ).getOrThrow()
            }

            "CREATE_EXPENSE" -> {
                val created = repo.createExpense(
                    businessId = businessId,
                    category = op.category,
                    amount = op.amount,
                    date = op.dateStr,
                    method = op.paymentMethod,
                    desc = op.note
                ).getOrThrow()
                if (op.localId.isNotBlank()) {
                    store.remapEntityId(businessId, "expense", op.localId, created.id)
                }
            }

            "UPDATE_EXPENSE" -> {
                val targetId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                if (!targetId.startsWith("local-")) {
                    repo.updateExpense(
                        id = targetId,
                        category = op.category,
                        amount = op.amount,
                        date = op.dateStr,
                        method = op.paymentMethod,
                        desc = op.note
                    ).getOrThrow()
                }
            }

            "DELETE_EXPENSE" -> {
                val targetId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                if (!targetId.startsWith("local-")) {
                    repo.deleteExpense(targetId).getOrThrow()
                }
            }

            "CREATE_INCOME" -> {
                repo.createIncome(
                    businessId = businessId,
                    category = op.category,
                    amount = op.amount,
                    date = op.dateStr,
                    method = op.paymentMethod,
                    desc = op.note
                ).getOrThrow()
            }

            "CREATE_CASH_ENTRY" -> {
                var uploadedReceiptUrl: String? = null
                val localPath = op.localFilePath
                if (!localPath.isNullOrBlank()) {
                    val localFile = java.io.File(localPath)
                    if (localFile.exists()) {
                        val upRes = repo.uploadFileToStorage("business-assets", localPath)
                        if (upRes.isFailure) {
                            upRes.exceptionOrNull()?.let { upErr ->
                                if (repo.isTransientSyncFailure(upErr)) throw upErr
                            }
                        } else {
                            uploadedReceiptUrl = upRes.getOrNull()
                        }
                    }
                }
                val created = repo.createCashEntry(
                    businessId = businessId,
                    kind = op.movementType.ifBlank { "cash_in" },
                    amount = op.amount,
                    entryDate = op.dateStr,
                    channel = op.paymentMethod,
                    accountNameOrNumber = op.partyName,
                    transactionId = op.description,
                    invoiceNumber = op.referenceNo,
                    note = op.note,
                    receiptUrl = uploadedReceiptUrl
                ).getOrThrow()
                if (op.localId.isNotBlank()) {
                    store.remapEntityId(businessId, "cash_entry", op.localId, created.id)
                }
            }

            "DELETE_CASH_ENTRY" -> {
                val targetId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                if (!targetId.startsWith("local-")) {
                    repo.deleteCashEntry(targetId).getOrThrow()
                }
            }

            "RECORD_PAYMENT" -> {
                val resolvedPartyId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                repo.recordPayment(
                    businessId = businessId,
                    partyType = op.partyType,
                    partyId = resolvedPartyId,
                    amount = op.amount,
                    method = op.paymentMethod,
                    note = op.note
                ).getOrThrow()
            }

            "SETTLE_UNLINKED_SALE_DUE" -> {
                val rawIds = op.targetId.split(",").map { it.trim() }.filter { it.isNotBlank() }
                val resolvedIds = rawIds.map { store.resolveAlias(businessId, it) ?: it }
                    .filterNot { it.startsWith("local-") }
                if (resolvedIds.isNotEmpty()) {
                    repo.settleUnlinkedSaleDue(
                        businessId = businessId,
                        saleIds = resolvedIds,
                        customerName = op.partyName,
                        amount = op.amount,
                        method = op.paymentMethod,
                        note = op.note
                    ).getOrThrow()
                }
            }

            "UPDATE_BUSINESS_PROFILE" -> {
                var uploadedLogoUrl: String? = null
                val localPath = op.localFilePath
                if (!localPath.isNullOrBlank()) {
                    val localFile = java.io.File(localPath)
                    if (localFile.exists()) {
                        val upRes = repo.uploadBusinessLogo(localPath)
                        if (upRes.isFailure) {
                            upRes.exceptionOrNull()?.let { upErr ->
                                if (repo.isTransientSyncFailure(upErr)) throw upErr
                            }
                        } else {
                            uploadedLogoUrl = upRes.getOrNull()
                        }
                    }
                }
                if (op.name.isBlank() && !uploadedLogoUrl.isNullOrBlank()) {
                    repo.updateBusinessLogoOnly(
                        businessId = businessId,
                        logoUrl = uploadedLogoUrl
                    ).getOrThrow()
                } else {
                    repo.updateBusinessProfile(
                        businessId = businessId,
                        name = op.name,
                        phone = op.phone,
                        address = op.address,
                        logoUrl = uploadedLogoUrl
                    ).getOrThrow()
                }
                if (!uploadedLogoUrl.isNullOrBlank()) {
                    store.deleteOfflineMediaFile(localPath)
                }
            }

            "UPDATE_USER_PROFILE" -> {
                var uploadedAvatarUrl: String? = null
                val localPath = op.localFilePath
                if (!localPath.isNullOrBlank()) {
                    val localFile = java.io.File(localPath)
                    if (localFile.exists()) {
                        val upRes = repo.uploadFileToStorage("product-images", localPath)
                        if (upRes.isFailure) {
                            upRes.exceptionOrNull()?.let { upErr ->
                                if (repo.isTransientSyncFailure(upErr)) throw upErr
                            }
                        } else {
                            uploadedAvatarUrl = upRes.getOrNull()
                        }
                    }
                }
                val uid = op.targetId
                if (uid.isNotBlank()) {
                    repo.updateUserProfile(
                        userId = uid,
                        fullName = op.name,
                        rawPhone = op.phone,
                        avatarUrl = uploadedAvatarUrl
                    ).getOrThrow()
                }
                if (!uploadedAvatarUrl.isNullOrBlank()) {
                    store.deleteOfflineMediaFile(localPath)
                }
            }

            "ADD_CUSTOMER_DUE" -> {
                val targetId = store.resolveAlias(businessId, op.targetId) ?: op.targetId
                if (!targetId.startsWith("local-")) {
                    repo.addCustomerDueAmount(
                        businessId = businessId,
                        customerId = targetId,
                        addedAmount = op.amount,
                        note = op.note
                    ).getOrThrow()
                }
            }

            "CREATE_MANUAL_SALE" -> {
                val resolvedCustId = op.customerId?.let { store.resolveAlias(businessId, it) ?: it }
                    ?.takeIf { !it.startsWith("local-") }
                val allProducts = repo.getProductsSecureRaw(businessId)
                var utilityProduct = allProducts.firstOrNull { it.sku == HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU }
                if (utilityProduct == null) {
                    utilityProduct = repo.createProduct(
                        businessId = businessId,
                        name = "Manual Sale Entry",
                        category = "General",
                        sku = HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU,
                        barcode = "HN-MS-000",
                        qrCode = "HN-MS-000",
                        purchasePrice = 0.0,
                        sellingPrice = op.amount,
                        stockQuantity = 1000.0,
                        unit = "Pcs",
                        minStock = 0.0,
                        imageUrl = null,
                        description = "System manual sale carrier"
                    ).getOrThrow()
                }
                repo.updateProduct(
                    utilityProduct.id,
                    mapOf(
                        "stock_quantity" to 1000.0,
                        "selling_price" to op.amount,
                        "purchase_price" to 0.0,
                        "status" to "inactive"
                    )
                ).getOrThrow()

                val itemName = op.note.trim().ifBlank { "Manual Sale" }
                val itemCost = op.purchasePrice.coerceAtLeast(0.0)
                val cartItems = listOf(
                    PosCartItem(
                        product = utilityProduct.copy(sellingPrice = op.amount, purchasePrice = itemCost),
                        quantity = 1.0,
                        unitPrice = op.amount,
                        purchasePrice = itemCost,
                        discountAmount = 0.0,
                        customName = itemName
                    )
                )
                val res = repo.createSaleAtomic(
                    businessId = businessId,
                    customerId = resolvedCustId,
                    customerName = op.partyName,
                    customerPhone = op.partyPhone,
                    items = cartItems,
                    overallDiscount = op.discount,
                    vatPercent = 0.0,
                    paidAmount = op.paidAmount,
                    paymentMethod = op.paymentMethod,
                    notes = op.note,
                    saleDateIso = op.saleDateIso
                ).getOrThrow()
                val serverSaleId = res["sale_id"]?.toString().orEmpty()
                if (serverSaleId.isNotBlank() && op.localId.isNotBlank()) {
                    store.remapEntityId(businessId, "sale", op.localId, serverSaleId)
                }
                runCatching {
                    repo.updateProduct(
                        utilityProduct.id,
                        mapOf(
                            "stock_quantity" to 0.0,
                            "selling_price" to 0.0,
                            "status" to "inactive"
                        )
                    )
                }
            }
        }
    }
}
