package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.*
import com.example.core.config.PreferencesManager
import com.example.core.config.SavedShopAccount
import com.example.core.config.SavedShopAccountsHelper
import com.example.core.config.SavedVoiceQuestionsHelper
import com.example.core.config.SupabaseConfig
import com.example.core.config.UserPreferences
import com.example.core.data.CashCalculator
import com.example.core.data.CashDepositChannel
import com.example.core.data.CashLedgerPeriod
import com.example.core.data.CashLedgerStore
import com.example.core.data.CashManualEntry
import com.example.core.model.*
import com.example.core.network.SupabaseClient
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.L10n
import com.example.core.util.PhoneUtils
import com.example.core.util.ProductSpecUtils
import com.example.core.util.PurchaseMetricsCalculator
import com.example.core.util.QrLoginPayloadParser
import com.example.core.util.StockSyncUtils
import com.example.data.offline.HisabSyncEngine
import com.example.data.offline.OfflineAccountSnapshot
import com.example.data.offline.OfflineBusinessSnapshot
import com.example.data.offline.OfflineSyncStore
import com.example.data.offline.PendingPurchaseItemPayload
import com.example.data.offline.PendingSaleItemPayload
import com.example.data.offline.PendingSyncOp
import com.example.data.repository.HisabNexaRepository
import com.example.ui.components.ActivityAlertItem
import com.example.ui.theme.AccentPreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

enum class AuthGateState {
    LOADING,
    UNAUTHENTICATED,
    NEEDS_BUSINESS_SETUP,
    SUBSCRIPTION_GATE,
    READY
}

data class RoleCapabilities(
    val roleId: String = "sales_staff",
    val canViewPurchasePrice: Boolean = false,
    val canViewProfit: Boolean = false,
    val canEditSalePrice: Boolean = false,
    val canManagePurchases: Boolean = false,
    val canManageInventory: Boolean = false,
    val canViewFinancialReports: Boolean = false,
    val canManageSettings: Boolean = false,
    val canManageStaff: Boolean = false,
    // Granular dashboard card (front screen div) visibility
    val canViewDashCash: Boolean = true,
    val canViewDashMonthSales: Boolean = true,
    val canViewDashMonthPurchase: Boolean = true,
    val canViewDashStockValue: Boolean = true,
    val canViewDashStockItems: Boolean = true,
    val canViewDashLoss: Boolean = true,
    val canViewDashDue: Boolean = true,
    val canViewDashExpense: Boolean = true,
    val canViewDashDailyReport: Boolean = true,
    // Granular feature & settings access
    val canAccessSales: Boolean = true,
    val canViewStock: Boolean = true,
    val canViewInvoices: Boolean = true,
    val canViewStockInvoices: Boolean = true,
    val canViewDueKhata: Boolean = true,
    val canViewCashLedger: Boolean = true,
    val canManageExpenses: Boolean = true,
    val canChangeTheme: Boolean = true,
    val canChangeLogo: Boolean = true,
    val canChangeLanguage: Boolean = true
)

data class ManualSaleLineInput(
    val productId: String? = null,
    val productName: String,
    val quantity: Double = 1.0,
    val unitPrice: Double,
    val purchasePrice: Double = 0.0,
    val unit: String = "Pcs"
)

data class HisabNexaUiState(
    val gateState: AuthGateState = AuthGateState.LOADING,
    val isSupabaseConfigured: Boolean = SupabaseConfig.isConfigured,
    val isBusy: Boolean = false,
    val showAdminPortal: Boolean = false,
    val isAdminInitialized: Boolean? = null,
    val isCheckingAdminStatus: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val profile: ProfileDto? = null,
    val businesses: List<BusinessDto> = emptyList(),
    val activeBusiness: BusinessDto? = null,
    val appSettings: AppSettingsDto = AppSettingsDto(),
    val capabilities: RoleCapabilities = RoleCapabilities(),
    val dashboard: DashboardSummaryDto = DashboardSummaryDto(),
    val customers: List<CustomerDto> = emptyList(),
    val suppliers: List<SupplierDto> = emptyList(),
    val products: List<ProductDto> = emptyList(),
    val stockMovements: List<StockMovementDto> = emptyList(),
    val stockVouchers: List<StockEntryVoucherDto> = emptyList(),
    val deletedVoucherIds: Set<String> = emptySet(),
    val sales: List<SaleDto> = emptyList(),
    val purchases: List<PurchaseDto> = emptyList(),
    val invoices: List<InvoiceDto> = emptyList(),
    val salesReturns: List<SaleReturnDto> = emptyList(),
    val expenses: List<ExpenseDto> = emptyList(),
    val incomeList: List<IncomeDto> = emptyList(),
    val payments: List<PaymentDto> = emptyList(),
    val notifications: List<NotificationDto> = emptyList(),
    val members: List<BusinessMemberDto> = emptyList(),
    // Shared Date Filter & Navigation Triggers
    val selectedDateKey: String = DateUtils.todayKey(),
    val openAddProductTrigger: Int = 0,
    val openManualSaleTrigger: Int = 0,
    val openAddDueTrigger: Int = 0,
    val openDailyExpenseTrigger: Int = 0,
    val lastCompletedInvoice: InvoiceDto? = null,
    val aiTopPopupInvoice: InvoiceDto? = null,
    val aiTopPopupSource: String = "app",
    val aiTopPopupStockVoucher: StockEntryVoucherDto? = null,
    val aiTopPopupExpense: ExpenseDto? = null,
    val activityAlerts: List<ActivityAlertItem> = emptyList(),
    val unreadActivityCount: Int = 0,
    // POS Cart
    val posCart: List<PosCartItem> = emptyList(),
    val selectedCustomer: CustomerDto? = null,
    // Purchase Cart
    val purchaseCart: List<PurchaseCartItem> = emptyList(),
    val selectedSupplier: SupplierDto? = null,
    // Subscription & Super Admin
    val subscriptionRequests: List<SubscriptionRequestDto> = emptyList(),
    val subscriptionHistory: List<SubscriptionHistoryDto> = emptyList(),
    val adminProfiles: List<ProfileDto> = emptyList(),
    val adminBusinesses: List<BusinessDto> = emptyList(),
    val adminAuditLogs: List<AdminAuditLogDto> = emptyList(),
    val adminClientMetrics: Map<String, AdminClientMetricsDto> = emptyMap(),
    val adminNotifications: List<NotificationDto> = emptyList(),
    val dismissedNoticeIds: Set<String> = emptySet(),
    val activeApkRelease: ApkReleaseInfo? = null,
    val isUploadingApk: Boolean = false,
    val apkUploadProgress: Float = 0f,
    val apkUploadSentBytes: Long = 0L,
    val apkUploadTotalBytes: Long = 0L,
    val apkUploadError: String? = null,
    // Stock Sync & Pagination State
    val isSyncingStock: Boolean = false,
    val isLoadingMoreProducts: Boolean = false,
    val hasMoreProducts: Boolean = false,
    val isLoadingMoreMovements: Boolean = false,
    val hasMoreMovements: Boolean = true,
    val isLoadingMoreInvoices: Boolean = false,
    val hasMoreInvoices: Boolean = true,
    val logoVersion: Long = 0L
)

data class VoiceAssistantState(
    val messages: List<VoiceChatMessage> = emptyList(),
    val pendingDraft: VoicePendingDraft = VoicePendingDraft(),
    val isProcessing: Boolean = false,
    val error: String? = null
)

sealed interface WebQrLoginState {
    data object Idle : WebQrLoginState
    data class Connecting(val tokenPreview: String) : WebQrLoginState
    data class Success(val sessionToken: String, val connectedAtMs: Long) : WebQrLoginState
    data class Error(val message: String) : WebQrLoginState
}

private data class FetchedBusinessBundle(
    val summary: DashboardSummaryDto?,
    val customers: List<CustomerDto>?,
    val suppliers: List<SupplierDto>?,
    val products: List<ProductDto>?,
    val movements: List<StockMovementDto>?,
    val sales: List<SaleDto>?,
    val purchases: List<PurchaseDto>?,
    val invoices: List<InvoiceDto>?,
    val returns: List<SaleReturnDto>?,
    val expenses: List<ExpenseDto>?,
    val income: List<IncomeDto>?,
    val payments: List<PaymentDto>?,
    val notifications: List<NotificationDto>?,
    val members: List<BusinessMemberDto>?,
    val freshBusinesses: List<BusinessDto>?
)

private data class SyncQuickBundle(
    val products: List<ProductDto>?,
    val movements: List<StockMovementDto>?,
    val summary: DashboardSummaryDto?,
    val sales: List<SaleDto>?,
    val invoices: List<InvoiceDto>?,
    val purchases: List<PurchaseDto>?,
    val customers: List<CustomerDto>?,
    val suppliers: List<SupplierDto>?,
    val expenses: List<ExpenseDto>?,
    val income: List<IncomeDto>?,
    val payments: List<PaymentDto>?,
    val businesses: List<BusinessDto>?,
    val cashEntries: List<CashEntryDto>? = null,
    val members: List<BusinessMemberDto>? = null
)

class HisabNexaViewModel(application: Application) : AndroidViewModel(application) {
    val prefs = PreferencesManager(application)
    private val client = SupabaseClient(prefs)
    val repo = HisabNexaRepository(client, prefs)
    private val offlineStore = OfflineSyncStore(application)
    private val cashStore = CashLedgerStore(application)
    private val syncEngine = HisabSyncEngine(repo, offlineStore)
    private val voiceAiEngine = HisabVoiceAiEngine()

    val userPrefs: StateFlow<UserPreferences> = prefs.preferencesFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        UserPreferences()
    )

    private val _uiState = MutableStateFlow(HisabNexaUiState())
    val uiState: StateFlow<HisabNexaUiState> = _uiState.asStateFlow()

    private val _voiceState = MutableStateFlow(VoiceAssistantState())
    val voiceState: StateFlow<VoiceAssistantState> = _voiceState.asStateFlow()

    private val _webQrLoginState = MutableStateFlow<WebQrLoginState>(WebQrLoginState.Idle)
    val webQrLoginState: StateFlow<WebQrLoginState> = _webQrLoginState.asStateFlow()

    private val _cashEntries = MutableStateFlow<List<CashManualEntry>>(emptyList())
    val cashEntries: StateFlow<List<CashManualEntry>> = _cashEntries.asStateFlow()

    private val _isCashSyncing = MutableStateFlow(false)
    val isCashSyncing: StateFlow<Boolean> = _isCashSyncing.asStateFlow()

    private val _cashSyncTableMissing = MutableStateFlow(false)
    val cashSyncTableMissing: StateFlow<Boolean> = _cashSyncTableMissing.asStateFlow()

    private val cashPullMutex = Mutex()
    private val switchAccountMutex = Mutex()

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var stockPollJob: Job? = null
    private var syncDrainJob: Job? = null
    private var syncRetryJob: Job? = null
    private var accountContextJob: Job? = null
    private var accountRetryJob: Job? = null
    private var isAppInForeground: Boolean = true

    @Volatile
    private var sessionEpoch: Long = 0L

    @Volatile
    private var pendingPullAfterFlush: Boolean = false

    @Volatile
    private var needsAnotherDrain: Boolean = false

    @Volatile
    private var autoRetryAttempt: Int = 0

    @Volatile
    private var lastFullPullMs: Long = 0L

    @Volatile
    private var lastReconnectSyncMs: Long = 0L

    private val fullPullMutex = Mutex()

    // Session baseline trackers for detecting genuinely NEW web sales/products/stock/expenses
    private var alertBaselineBizId: String = ""
    private val seenInvoiceIds = mutableSetOf<String>()
    private val seenProductIds = mutableSetOf<String>()
    private val seenMovementIds = mutableSetOf<String>()
    private val seenExpenseIds = mutableSetOf<String>()
    private val alertedInvoiceNumbers = mutableSetOf<String>()

    init {
        registerSilentNetworkSync()
        observeActiveBusinessCashLedger()
        bootstrapSession()
    }

    private fun observeActiveBusinessCashLedger() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState
                .map { it.activeBusiness?.id.orEmpty() }
                .distinctUntilChanged()
                .collect { bizId ->
                    val loaded = if (bizId.isBlank()) emptyList() else cashStore.load(bizId)
                    _cashEntries.value = loaded
                    if (bizId.isNotBlank() && _uiState.value.gateState == AuthGateState.READY) {
                        refreshCashEntriesSilently(bizId)
                    }
                }
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return runCatching {
            val cm = connectivityManager
                ?: (getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
                    ?.also { connectivityManager = it }
                ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)
    }

    private fun registerSilentNetworkSync() {
        runCatching {
            val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (_uiState.value.gateState == AuthGateState.READY) {
                        val now = System.currentTimeMillis()
                        if (now - lastReconnectSyncMs > 5_000L) {
                            lastReconnectSyncMs = now
                            triggerSilentBackgroundSync(pullIfEmpty = true)
                            refreshCashEntriesSilently()
                        }
                    }
                }

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        _uiState.value.gateState == AuthGateState.READY
                    ) {
                        val now = System.currentTimeMillis()
                        if (now - lastReconnectSyncMs > 5_000L) {
                            lastReconnectSyncMs = now
                            triggerSilentBackgroundSync(pullIfEmpty = true)
                            refreshCashEntriesSilently()
                        }
                    }
                }
            }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
            connectivityManager = cm
            networkCallback = callback
        }
    }

    private fun startForegroundStockPolling() {
        if (stockPollJob?.isActive == true) return
        stockPollJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(StockSyncUtils.STOCK_POLL_INTERVAL_MS)
                if (!isAppInForeground) continue
                if (_uiState.value.gateState != AuthGateState.READY) continue
                if (!isNetworkAvailable()) continue
                val elapsed = System.currentTimeMillis() - lastFullPullMs
                if (elapsed >= StockSyncUtils.STOCK_POLL_INTERVAL_MS - 2_000L) {
                    triggerSilentBackgroundSync(pullIfEmpty = true)
                    refreshCashEntriesSilently()
                }
            }
        }
    }

    private fun stopForegroundStockPolling() {
        stockPollJob?.cancel()
        stockPollJob = null
    }

    private fun cancelAccountBackgroundJobs() {
        sessionEpoch++
        stopForegroundStockPolling()
        syncDrainJob?.cancel()
        syncDrainJob = null
        syncRetryJob?.cancel()
        syncRetryJob = null
        accountContextJob?.cancel()
        accountContextJob = null
        accountRetryJob?.cancel()
        accountRetryJob = null
        pendingPullAfterFlush = false
        needsAnotherDrain = false
        autoRetryAttempt = 0
        repo.resetConnectionPool()
    }

    override fun onCleared() {
        super.onCleared()
        stopForegroundStockPolling()
        syncDrainJob?.cancel()
        syncRetryJob?.cancel()
        accountContextJob?.cancel()
        accountRetryJob?.cancel()
        runCatching {
            val cb = networkCallback
            if (cb != null) connectivityManager?.unregisterNetworkCallback(cb)
        }
    }

    fun onAppForegrounded() {
        isAppInForeground = true
        if (_uiState.value.gateState == AuthGateState.READY) {
            startForegroundStockPolling()
            triggerSilentBackgroundSync(pullIfEmpty = true)
            refreshCashEntriesSilently()
        }
    }

    fun onAppBackgrounded() {
        isAppInForeground = false
        stopForegroundStockPolling()
    }

    private fun strings() = L10n.of(userPrefs.value.languageCode)

    private fun nowUtcIso(): String {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
    }

    fun clearFeedback() {
        _uiState.update { it.copy(message = null, error = null) }
    }

    fun setSelectedDateKey(dateKey: String) {
        _uiState.update { it.copy(selectedDateKey = dateKey) }
    }

    fun triggerOpenAddProduct() {
        _uiState.update { it.copy(openAddProductTrigger = it.openAddProductTrigger + 1) }
    }

    fun triggerOpenManualSale() {
        _uiState.update { it.copy(openManualSaleTrigger = it.openManualSaleTrigger + 1) }
    }

    fun triggerOpenAddDue() {
        _uiState.update { it.copy(openAddDueTrigger = it.openAddDueTrigger + 1) }
    }

    fun triggerOpenDailyExpense() {
        _uiState.update { it.copy(openDailyExpenseTrigger = it.openDailyExpenseTrigger + 1) }
    }

    fun clearLastCompletedInvoice() {
        _uiState.update { it.copy(lastCompletedInvoice = null) }
    }

    fun dismissAiTopPopup() {
        _uiState.update {
            it.copy(
                aiTopPopupInvoice = null,
                aiTopPopupStockVoucher = null,
                aiTopPopupExpense = null
            )
        }
    }

    fun markAllActivityAlertsRead() {
        _uiState.update { s ->
            s.copy(
                activityAlerts = s.activityAlerts.map { if (it.isRead) it else it.copy(isRead = true) },
                unreadActivityCount = 0
            )
        }
    }

    private fun enrichInvoicesWithSaleItems(
        invoices: List<InvoiceDto>,
        saleItemsBySaleId: Map<String, List<SaleItemDto>>,
        sales: List<SaleDto> = emptyList(),
        products: List<ProductDto> = emptyList(),
        stockMovements: List<StockMovementDto> = emptyList(),
        purchases: List<PurchaseDto> = emptyList(),
        isBn: Boolean = userPrefs.value.languageCode == "bn"
    ): List<InvoiceDto> {
        if (invoices.isEmpty()) return invoices
        if (saleItemsBySaleId.isEmpty() && sales.isEmpty() && stockMovements.isEmpty() && purchases.isEmpty()) {
            return invoices
        }
        val productById = products.associateBy { it.id }
        val saleById = sales.filter { it.id.isNotBlank() }.associateBy { it.id }
        val saleByNo = sales.filter { it.invoiceNumber.isNotBlank() }.associateBy { it.invoiceNumber.trim().lowercase() }
        val defaultItemLabel = if (isBn) "পণ্য" else "Item"

        fun buildLineFromSaleItem(si: SaleItemDto, linkedSale: SaleDto?, invNo: String, dateKey: String): InvoiceLineItemDto {
            val resolvedName = com.example.core.util.InvoiceSyncUtils.resolveLineProductName(
                rawName = si.productName,
                productId = si.productId,
                sku = si.sku,
                productById = productById,
                saleNotes = linkedSale?.notes.orEmpty(),
                invoiceNumber = invNo,
                saleDateKey = dateKey,
                stockMovements = stockMovements,
                purchases = purchases,
                fallbackLabel = defaultItemLabel
            )
            val resolvedUnit = productById[si.productId]?.unit?.takeIf { it.isNotBlank() } ?: "Pcs"
            return InvoiceLineItemDto(
                productName = resolvedName,
                quantity = si.quantity,
                unit = resolvedUnit,
                unitPrice = si.unitPrice,
                discount = si.discountAmount,
                lineTotal = if (si.lineTotal > 0.0) si.lineTotal else (si.quantity * si.unitPrice - si.discountAmount).coerceAtLeast(0.0)
            )
        }

        return invoices.map { inv ->
            val resolvedSaleId = inv.saleId.ifBlank {
                saleByNo[inv.invoiceNumber.trim().lowercase()]?.id.orEmpty()
            }
            val linkedSale = (if (resolvedSaleId.isNotBlank()) saleById[resolvedSaleId] else null)
                ?: saleByNo[inv.invoiceNumber.trim().lowercase()]
            val invNo = inv.invoiceNumber.ifBlank { linkedSale?.invoiceNumber.orEmpty() }
            val dateKey = DateUtils.localDateKey(inv.issuedAt?.takeIf { it.isNotBlank() } ?: linkedSale?.createdAt)
            val sItems = if (resolvedSaleId.isNotBlank()) saleItemsBySaleId[resolvedSaleId].orEmpty() else emptyList()

            if (inv.itemsSnapshot.isEmpty()) {
                return@map when {
                    sItems.isNotEmpty() -> inv.copy(
                        saleId = resolvedSaleId,
                        itemsSnapshot = sItems.map { buildLineFromSaleItem(it, linkedSale, invNo, dateKey) }
                    )
                    else -> {
                        val fallbackName = com.example.core.util.InvoiceSyncUtils.resolveLineProductName(
                            rawName = "",
                            productById = productById,
                            saleNotes = linkedSale?.notes.orEmpty(),
                            invoiceNumber = invNo,
                            saleDateKey = dateKey,
                            stockMovements = stockMovements,
                            purchases = purchases,
                            fallbackLabel = ""
                        )
                        if (fallbackName.isNotBlank()) {
                            inv.copy(
                                saleId = resolvedSaleId,
                                itemsSnapshot = listOf(
                                    InvoiceLineItemDto(
                                        productName = fallbackName,
                                        quantity = 1.0,
                                        unit = "Pcs",
                                        unitPrice = inv.grandTotal,
                                        discount = inv.discountTotal,
                                        lineTotal = inv.grandTotal
                                    )
                                )
                            )
                        } else inv
                    }
                }
            }

            if (inv.itemsSnapshot.size == 1 &&
                com.example.core.util.InvoiceSyncUtils.isGenericProductName(inv.itemsSnapshot.first().productName) &&
                sItems.isNotEmpty()
            ) {
                return@map inv.copy(
                    saleId = resolvedSaleId,
                    itemsSnapshot = sItems.map { buildLineFromSaleItem(it, linkedSale, invNo, dateKey) }
                )
            }

            var changed = false
            val updatedLines = inv.itemsSnapshot.mapIndexed { idx, line ->
                val lineIsGeneric = com.example.core.util.InvoiceSyncUtils.isGenericProductName(line.productName)
                val lineSpec = ProductSpecUtils.parseSpec(line.productName)
                val needsColor = lineSpec.color.isBlank() && lineSpec.colorStock.isEmpty()
                val needsMem = lineSpec.ram.isBlank() && lineSpec.rom.isBlank()
                val needsImei = lineSpec.imei.isBlank()
                if (!lineIsGeneric && !needsColor && !needsMem && !needsImei) return@mapIndexed line

                val cleanLine = ProductSpecUtils.stripSpecSuffix(line.productName)
                val matched = sItems.firstOrNull { si ->
                    val cleanSi = ProductSpecUtils.stripSpecSuffix(si.productName)
                    !lineIsGeneric && cleanSi.equals(cleanLine, ignoreCase = true)
                } ?: sItems.getOrNull(idx)

                val resolvedBase = if (lineIsGeneric) {
                    com.example.core.util.InvoiceSyncUtils.resolveLineProductName(
                        rawName = matched?.productName.orEmpty().ifBlank { line.productName },
                        productId = matched?.productId.orEmpty(),
                        sku = matched?.sku.orEmpty(),
                        productById = productById,
                        saleNotes = linkedSale?.notes.orEmpty(),
                        invoiceNumber = invNo,
                        saleDateKey = dateKey,
                        stockMovements = stockMovements,
                        purchases = purchases,
                        fallbackLabel = line.productName.ifBlank { defaultItemLabel }
                    )
                } else cleanLine.ifBlank { line.productName }

                val siSpec = matched?.let { ProductSpecUtils.parseSpec(it.productName) }
                val noteSpec = if (matched == null && linkedSale?.notes.orEmpty().isNotBlank()) {
                    ProductSpecUtils.parseSpec(linkedSale?.notes.orEmpty())
                } else null
                val mergedColor = lineSpec.color.ifBlank { siSpec?.color.orEmpty() }.ifBlank { noteSpec?.color.orEmpty() }
                val mergedRam = lineSpec.ram.ifBlank { siSpec?.ram.orEmpty() }.ifBlank { noteSpec?.ram.orEmpty() }
                val mergedRom = lineSpec.rom.ifBlank { siSpec?.rom.orEmpty() }.ifBlank { noteSpec?.rom.orEmpty() }
                val mergedImei = lineSpec.imei.ifBlank { siSpec?.imei.orEmpty() }.ifBlank { noteSpec?.imei.orEmpty() }
                val mergedColorStock = when {
                    lineSpec.colorStock.isNotEmpty() -> lineSpec.colorStock
                    siSpec != null && siSpec.colorStock.isNotEmpty() -> siSpec.colorStock
                    else -> emptyMap()
                }

                if (!lineIsGeneric && mergedColor.isBlank() && mergedColorStock.isEmpty() && mergedRam.isBlank() && mergedRom.isBlank() && mergedImei.isBlank()) {
                    return@mapIndexed line
                }

                var enrichedName = ProductSpecUtils.formatLineNameWithSpecs(
                    baseName = ProductSpecUtils.stripSpecSuffix(resolvedBase).ifBlank { resolvedBase },
                    color = mergedColor,
                    ram = mergedRam,
                    rom = mergedRom,
                    includeRamRom = true,
                    imei = mergedImei
                )
                if (mergedColorStock.isNotEmpty() && !enrichedName.contains("ColorStock:", ignoreCase = true)) {
                    val encoded = ProductSpecUtils.encodeColorStock(mergedColorStock)
                    if (encoded.isNotBlank()) enrichedName = "$enrichedName | ColorStock: $encoded"
                }
                if (enrichedName != line.productName) {
                    changed = true
                    line.copy(productName = enrichedName)
                } else line
            }
            if (changed) inv.copy(saleId = resolvedSaleId, itemsSnapshot = updatedLines) else inv
        }
    }

    private fun seedAlertBaseline(
        bizId: String,
        invoices: List<InvoiceDto>,
        products: List<ProductDto>,
        movements: List<StockMovementDto>,
        expenses: List<ExpenseDto>
    ) {
        alertBaselineBizId = bizId
        seenInvoiceIds.clear()
        seenProductIds.clear()
        seenMovementIds.clear()
        seenExpenseIds.clear()
        alertedInvoiceNumbers.clear()
        invoices.filter { !it.id.startsWith("local-") }.forEach { seenInvoiceIds.add(it.id) }
        products.filter { !it.id.startsWith("local-") }.forEach { seenProductIds.add(it.id) }
        movements.filter { !it.id.startsWith("local-") }.forEach { seenMovementIds.add(it.id) }
        expenses.filter { !it.id.startsWith("local-") }.forEach { seenExpenseIds.add(it.id) }
    }

    private data class SyncAlertDiff(
        val alerts: List<ActivityAlertItem> = emptyList(),
        val newWebSale: InvoiceDto? = null,
        val newWebStock: StockEntryVoucherDto? = null,
        val newWebExpense: ExpenseDto? = null
    )

    private fun computeSyncActivityAlerts(
        bizId: String,
        isBnLang: Boolean,
        pendingOutbox: List<PendingSyncOp>,
        existingAlerts: List<ActivityAlertItem>,
        hasFreshInvoices: Boolean,
        mergedInvoices: List<InvoiceDto>,
        hasFreshProducts: Boolean,
        mergedProducts: List<ProductDto>,
        hasFreshMovements: Boolean,
        mergedMovements: List<StockMovementDto>,
        hasFreshExpenses: Boolean,
        mergedExpenses: List<ExpenseDto>
    ): SyncAlertDiff {
        val newSyncAlerts = mutableListOf<ActivityAlertItem>()
        var newWebSaleForPopup: InvoiceDto? = null
        var newWebStockForPopup: StockEntryVoucherDto? = null
        var newWebExpenseForPopup: ExpenseDto? = null

        if (hasFreshInvoices) {
            val pendingInvNumbers = pendingOutbox
                .filter { it.opType == "CREATE_SALE" && it.referenceNo.isNotBlank() }
                .map { it.referenceNo }
                .toSet()
            val incomingNewInvs = mergedInvoices.filter {
                !it.id.startsWith("local-") && it.id !in seenInvoiceIds
            }
            incomingNewInvs.forEach { inv ->
                seenInvoiceIds.add(inv.id)
                val alreadyFromApp = inv.invoiceNumber.isNotBlank() &&
                    (inv.invoiceNumber in alertedInvoiceNumbers || inv.invoiceNumber in pendingInvNumbers)
                if (!alreadyFromApp) {
                    newSyncAlerts += ActivityAlertItem(
                        id = "web-sale-${inv.id}",
                        type = "sale",
                        source = "web",
                        title = "নতুন বিক্রি • ${inv.invoiceNumber}",
                        subtitle = buildSaleAlertSummary(inv, true),
                        amountText = CurrencyFormatter.bdtLocalized(inv.grandTotal, "bn"),
                        timestampIso = inv.issuedAt,
                        isRead = false,
                        invoice = inv
                    )
                    if (newWebSaleForPopup == null) newWebSaleForPopup = inv
                }
            }
        }
        if (hasFreshProducts) {
            val incomingNewProds = mergedProducts.filter {
                !it.id.startsWith("local-") && it.id !in seenProductIds
            }
            incomingNewProds.forEach { prod ->
                seenProductIds.add(prod.id)
                val qtyStr = if (prod.stockQuantity % 1.0 == 0.0) prod.stockQuantity.toInt().toString() else prod.stockQuantity.toString()
                val spec = ProductSpecUtils.parseProductSpec(prod)
                val colorInfo = when {
                    spec.colorStock.isNotEmpty() -> spec.colorStock.entries.joinToString(", ") { "${it.key}:${it.value}" }
                    spec.color.isNotBlank() -> spec.color
                    else -> ""
                }
                val voucher = StockEntryVoucherDto(
                    id = "alert-prod-${prod.id}",
                    voucherNumber = "STK-${prod.id.takeLast(6).uppercase()}",
                    businessId = bizId,
                    productId = prod.id,
                    productName = prod.name,
                    categoryName = prod.categoryName,
                    unit = prod.unit,
                    entryType = "new_product",
                    quantity = prod.stockQuantity,
                    unitPurchasePrice = prod.purchasePrice ?: 0.0,
                    unitSellingPrice = prod.sellingPrice,
                    totalCostValue = CurrencyFormatter.round2(prod.stockQuantity * (prod.purchasePrice ?: 0.0)),
                    totalSellingValue = CurrencyFormatter.round2(prod.stockQuantity * prod.sellingPrice),
                    supplierOrSource = if (isBnLang) "ওয়েব" else "Web",
                    note = prod.description,
                    createdAt = prod.createdAt ?: prod.updatedAt
                )
                newSyncAlerts += ActivityAlertItem(
                    id = "web-prod-${prod.id}",
                    type = "product",
                    source = "web",
                    title = "নতুন পণ্য যোগ হয়েছে",
                    subtitle = "${ProductSpecUtils.stripSpecSuffix(prod.name)} • ${DateUtils.localizeDigits(qtyStr, "bn")} পিস" +
                        (if (colorInfo.isNotBlank()) " • $colorInfo" else ""),
                    amountText = CurrencyFormatter.bdtLocalized(prod.sellingPrice, "bn"),
                    timestampIso = prod.createdAt ?: prod.updatedAt,
                    isRead = false,
                    stockVoucher = voucher
                )
                if (newWebStockForPopup == null) newWebStockForPopup = voucher
            }
        }
        if (hasFreshMovements) {
            val prodById = mergedProducts.associateBy { it.id }
            val incomingMoves = mergedMovements.filter {
                !it.id.startsWith("local-") && it.id !in seenMovementIds
            }
            incomingMoves.forEach { mv ->
                seenMovementIds.add(mv.id)
                val signedDelta = StockSyncUtils.signedMovementDelta(mv)
                val tLower = mv.movementType.lowercase()
                val mvNoteLow = mv.note.lowercase()
                val isNoisyEditOrAuto = mvNoteLow.contains("product edit") ||
                    mvNoteLow.contains("manual sale") ||
                    mvNoteLow.contains("adjustment") ||
                    tLower == "adjustment"
                if (!isNoisyEditOrAuto && (tLower == "stock_in" || tLower == "purchase") && signedDelta > 0.001) {
                    val prod = prodById[mv.productId]
                    val qtyStr = if (signedDelta % 1.0 == 0.0) signedDelta.toInt().toString() else signedDelta.toString()
                    val mergedNote = ProductSpecUtils.mergeDescriptionSpecs(mv.note, prod?.description.orEmpty())
                    val voucher = StockEntryVoucherDto(
                        id = "alert-mv-${mv.id}",
                        voucherNumber = "STK-${mv.id.takeLast(6).uppercase()}",
                        businessId = bizId,
                        productId = mv.productId,
                        productName = prod?.name ?: if (isBnLang) "পণ্য" else "Product",
                        categoryName = prod?.categoryName ?: "General",
                        unit = prod?.unit ?: "Pcs",
                        entryType = mv.movementType,
                        quantity = signedDelta,
                        unitPurchasePrice = prod?.purchasePrice ?: 0.0,
                        unitSellingPrice = prod?.sellingPrice ?: 0.0,
                        totalCostValue = CurrencyFormatter.round2(signedDelta * (prod?.purchasePrice ?: 0.0)),
                        totalSellingValue = CurrencyFormatter.round2(signedDelta * (prod?.sellingPrice ?: 0.0)),
                        supplierOrSource = if (isBnLang) "ওয়েব" else "Web",
                        note = mergedNote,
                        createdAt = mv.createdAt
                    )
                    val mvSpec = ProductSpecUtils.parseSpec(mergedNote)
                    val mvColorInfo = when {
                        mvSpec.colorStock.isNotEmpty() -> mvSpec.colorStock.entries.joinToString(", ") { "${it.key}:${it.value}" }
                        mvSpec.color.isNotBlank() -> mvSpec.color
                        else -> ""
                    }
                    newSyncAlerts += ActivityAlertItem(
                        id = "web-stk-${mv.id}",
                        type = "stock",
                        source = "web",
                        title = "স্টক এন্ট্রি হয়েছে",
                        subtitle = "${ProductSpecUtils.stripSpecSuffix(voucher.productName)} • +${DateUtils.localizeDigits(qtyStr, "bn")} পিস" +
                            (if (mvColorInfo.isNotBlank()) " • $mvColorInfo" else ""),
                        amountText = "",
                        timestampIso = mv.createdAt,
                        isRead = false,
                        stockVoucher = voucher
                    )
                    if (newWebStockForPopup == null) newWebStockForPopup = voucher
                }
            }
        }
        if (hasFreshExpenses) {
            val incomingExps = mergedExpenses.filter {
                !it.id.startsWith("local-") && it.id !in seenExpenseIds
            }
            incomingExps.forEach { exp ->
                seenExpenseIds.add(exp.id)
                val alreadyFromApp = existingAlerts.any { alert ->
                    alert.source == "app" &&
                        alert.type == "expense" &&
                        alert.expense?.let {
                            it.expenseDate == exp.expenseDate &&
                                kotlin.math.abs(it.amount - exp.amount) < 0.01 &&
                                it.category == exp.category &&
                                it.description == exp.description
                        } == true
                }
                if (!alreadyFromApp) {
                    newSyncAlerts += ActivityAlertItem(
                        id = "web-exp-${exp.id}",
                        type = "expense",
                        source = "web",
                        title = "নতুন খরচ যোগ হয়েছে",
                        subtitle = listOf(exp.category, exp.description).filter { it.isNotBlank() }.joinToString(" • "),
                        amountText = CurrencyFormatter.bdtLocalized(exp.amount, "bn"),
                        timestampIso = exp.createdAt ?: exp.expenseDate,
                        isRead = false,
                        expense = exp
                    )
                    if (newWebExpenseForPopup == null) newWebExpenseForPopup = exp
                }
            }
        }

        return SyncAlertDiff(
            alerts = newSyncAlerts,
            newWebSale = newWebSaleForPopup,
            newWebStock = newWebStockForPopup,
            newWebExpense = newWebExpenseForPopup
        )
    }

    private fun buildSaleAlertSummary(invoice: InvoiceDto, isBn: Boolean): String {
        val cust = invoice.customerName.ifBlank { if (isBn) "সাধারণ ক্রেতা" else "Walk-in" }
        val firstItem = invoice.itemsSnapshot.firstOrNull()?.let { line ->
            val clean = ProductSpecUtils.stripSpecSuffix(line.productName)
            val spec = ProductSpecUtils.parseSpec(line.productName)
            val cTxt = when {
                spec.colorStock.isNotEmpty() -> spec.colorStock.entries.joinToString(", ") { "${it.key}:${it.value}" }
                spec.color.isNotBlank() -> spec.color
                else -> ""
            }
            if (cTxt.isNotBlank()) "$clean ($cTxt)" else clean
        }.orEmpty()
        return buildString {
            append(cust)
            if (firstItem.isNotBlank()) {
                append(" • ").append(firstItem)
                if (invoice.itemsSnapshot.size > 1) {
                    append(if (isBn) " +আরও ${invoice.itemsSnapshot.size - 1}" else " +${invoice.itemsSnapshot.size - 1} more")
                }
            }
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(message = msg, error = null) }
    }

    fun showError(err: String) {
        _uiState.update { it.copy(error = err, message = null) }
    }

    fun bootstrapSession() {
        viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            if (!SupabaseConfig.isConfigured) {
                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < 1400L) kotlinx.coroutines.delay(1400L - elapsed)
                _uiState.update {
                    it.copy(
                        isSupabaseConfigured = false,
                        gateState = AuthGateState.UNAUTHENTICATED,
                        isBusy = false
                    )
                }
                return@launch
            }
            val currentPrefs = prefs.current()
            val hasStoredSession = currentPrefs.userId.isNotBlank() &&
                (currentPrefs.accessToken.isNotBlank() || currentPrefs.refreshToken.isNotBlank())
            if (!hasStoredSession) {
                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < 1400L) kotlinx.coroutines.delay(1400L - elapsed)
                _uiState.update { it.copy(gateState = AuthGateState.UNAUTHENTICATED, isBusy = false) }
                return@launch
            }
            loadAccountContext()
        }
    }

    fun signIn(phone: String, password: String) {
        if (phone.isBlank() || password.isBlank()) {
            showError("Phone number and password are required.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, error = null) }
            cancelAccountBackgroundJobs()
            repo.signInWithPhone(phone, password)
                .onSuccess {
                    _uiState.value = HisabNexaUiState(
                        gateState = AuthGateState.LOADING,
                        isBusy = true,
                        isSupabaseConfigured = SupabaseConfig.isConfigured
                    )
                    loadAccountContext()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isBusy = false, error = e.message ?: "Login failed") }
                }
        }
    }

    fun signUp(fullName: String, phone: String, password: String) {
        if (fullName.isBlank() || phone.isBlank() || password.length < 6) {
            showError("Full Name, Phone Number, and Password (6+ chars) are all required.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, error = null) }
            cancelAccountBackgroundJobs()
            repo.signUpWithPhone(fullName, phone, password)
                .onSuccess {
                    _uiState.value = HisabNexaUiState(
                        gateState = AuthGateState.LOADING,
                        isBusy = true,
                        isSupabaseConfigured = SupabaseConfig.isConfigured
                    )
                    loadAccountContext()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isBusy = false, error = e.message ?: "Registration failed") }
                }
        }
    }

    fun registerBusiness(name: String, phone: String, address: String) {
        if (name.isBlank() || phone.isBlank()) {
            showError("Business name and phone number are required.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repo.registerBusiness(name, phone, address)
                .onSuccess { loadAccountContext() }
                .onFailure { e -> _uiState.update { it.copy(isBusy = false, error = e.message) } }
        }
    }

    fun openAdminPortal() {
        _uiState.update {
            it.copy(
                showAdminPortal = true,
                isCheckingAdminStatus = true,
                error = null
            )
        }
        refreshAdminInitializationStatus()
    }

    fun closeAdminPortal() {
        _uiState.update { it.copy(showAdminPortal = false, error = null) }
    }

    fun refreshAdminInitializationStatus() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingAdminStatus = true, error = null) }
            repo.isSuperAdminInitialized()
                .onSuccess { initialized ->
                    _uiState.update {
                        it.copy(
                            isAdminInitialized = initialized,
                            isCheckingAdminStatus = false
                        )
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            isCheckingAdminStatus = false,
                            error = e.message ?: "Unable to verify admin setup status."
                        )
                    }
                }
        }
    }

    fun adminFirstTimeSetup(email: String, password: String, confirmPassword: String) {
        if (email.isBlank() || password.isBlank()) {
            showError("Admin email address and password are required.")
            return
        }
        if (password.length < 8) {
            showError("Admin password must be at least 8 characters.")
            return
        }
        if (password != confirmPassword) {
            showError("Passwords do not match.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, error = null) }
            cancelAccountBackgroundJobs()
            repo.adminFirstTimeSetup(email, password)
                .onSuccess {
                    _uiState.value = HisabNexaUiState(
                        gateState = AuthGateState.LOADING,
                        isBusy = true,
                        showAdminPortal = false,
                        isAdminInitialized = true,
                        isSupabaseConfigured = SupabaseConfig.isConfigured,
                        message = "Admin account created securely."
                    )
                    loadAccountContext()
                }
                .onFailure { e ->
                    val initializedNow = repo.isSuperAdminInitialized().getOrNull()
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            isAdminInitialized = initializedNow ?: it.isAdminInitialized,
                            error = e.message ?: "Admin setup failed"
                        )
                    }
                }
        }
    }

    fun adminSignIn(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            showError("Email address and password are required.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, error = null) }
            cancelAccountBackgroundJobs()
            repo.adminSignIn(email, password)
                .onSuccess {
                    _uiState.value = HisabNexaUiState(
                        gateState = AuthGateState.LOADING,
                        isBusy = true,
                        showAdminPortal = false,
                        isAdminInitialized = true,
                        isSupabaseConfigured = SupabaseConfig.isConfigured
                    )
                    loadAccountContext()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isBusy = false, error = e.message ?: "Admin sign in failed") }
                }
        }
    }

    fun logout() {
        viewModelScope.launch {
            switchAccountMutex.withLock {
                // Save current shop's metadata/tokens first so switching back later keeps the shop ID intact
                runCatching { snapshotCurrentShopIntoSavedAccounts() }
                cancelAccountBackgroundJobs()
                // Do NOT revoke server refresh tokens or wipe offlineStore so other saved accounts keep working cleanly
                repo.logout(revokeRemote = false)
                _cashEntries.value = emptyList()
                _uiState.value = HisabNexaUiState(
                    gateState = AuthGateState.UNAUTHENTICATED,
                    isSupabaseConfigured = SupabaseConfig.isConfigured
                )
            }
        }
    }

    private suspend fun snapshotCurrentShopIntoSavedAccounts() {
        val curPrefs = prefs.current()
        val curState = _uiState.value
        val activeProfileId = curState.profile?.id.orEmpty()
        val uid = curPrefs.userId.ifBlank { activeProfileId }
        if (uid.isBlank() || (curPrefs.accessToken.isBlank() && curPrefs.refreshToken.isBlank())) return
        // Strict cross-account isolation: only snapshot activeBusiness when profile matches prefs.userId
        val isMatchingState = activeProfileId.isBlank() || activeProfileId == uid
        val biz = if (isMatchingState) curState.activeBusiness else null
        val safeBizId = biz?.id?.ifBlank { "" }
            ?: if (isMatchingState) curPrefs.activeBusinessId else ""
        prefs.updateSavedAccountShopMeta(
            userId = uid,
            shopName = biz?.name.orEmpty(),
            shopPhone = biz?.phone.orEmpty(),
            shopLogoUrl = biz?.logoUrl.orEmpty(),
            businessId = safeBizId,
            accountPhone = curPrefs.phone.ifBlank {
                if (isMatchingState) curState.profile?.mobileNumber.orEmpty() else ""
            }
        )
    }

    private suspend fun performIsolatedSessionSwitch(
        userId: String,
        phone: String,
        accessToken: String,
        refreshToken: String,
        businessId: String,
        noticeMessage: String
    ) {
        cancelAccountBackgroundJobs()
        val effectiveBizId = businessId
            .ifBlank { prefs.current().savedAccounts.firstOrNull { it.userId == userId }?.businessId.orEmpty() }
            .ifBlank {
                withContext(Dispatchers.IO) {
                    offlineStore.loadAccountSnapshot(userId)?.businesses?.firstOrNull()?.id.orEmpty()
                }
            }
        // Atomically persist user ID, tokens, phone, and business ID in a single DataStore transaction
        prefs.saveSessionAndBusinessAtomically(
            accessToken = accessToken,
            refreshToken = refreshToken,
            userId = userId,
            phone = phone,
            businessId = effectiveBizId
        )
        // Strict isolation: wipe 100% of the previous shop's in-memory state before loading the target shop
        _cashEntries.value = emptyList()
        _uiState.value = HisabNexaUiState(
            gateState = AuthGateState.LOADING,
            isBusy = true,
            isSupabaseConfigured = SupabaseConfig.isConfigured,
            message = noticeMessage
        )
        loadAccountContext()
    }

    fun addAndSwitchShopAccount(
        phone: String,
        password: String,
        isBn: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (phone.isBlank() || password.isBlank()) {
            onError(if (isBn) "মোবাইল নম্বর এবং পাসওয়ার্ড দিন।" else "Phone number and password are required.")
            return
        }
        viewModelScope.launch {
            switchAccountMutex.withLock {
                runCatching {
                    val curPrefs = prefs.current()
                    val existingAccounts = curPrefs.savedAccounts
                    val normalized = PhoneUtils.normalize(phone)
                    val alreadyExistsByPhone = existingAccounts.any { PhoneUtils.normalize(it.phone) == normalized }
                    if (!alreadyExistsByPhone && existingAccounts.size >= SavedShopAccountsHelper.MAX_ACCOUNTS) {
                        throw IllegalStateException(
                            if (isBn) "সর্বোচ্চ ৫টি দোকান সেভ করা যাবে। নতুন যোগ করতে আগের একটি সরান।"
                            else "Maximum 5 shops can be saved. Remove one to add a new shop."
                        )
                    }

                    // Make sure the currently active shop is saved before attempting to switch
                    snapshotCurrentShopIntoSavedAccounts()

                    val (cleanPhone, authBody) = repo.authenticateShopAccount(phone, password).getOrThrow()
                    val newUid = authBody.user?.id.orEmpty()
                    val newAccess = authBody.accessToken.orEmpty()
                    val newRefresh = authBody.refreshToken.orEmpty()
                    if (newUid.isBlank() || (newAccess.isBlank() && newRefresh.isBlank())) {
                        throw IllegalStateException(
                            if (isBn) "সার্ভার থেকে সঠিক সেশন পাওয়া যায়নি।" else "Invalid session returned by server."
                        )
                    }

                    val existingForUid = prefs.current().savedAccounts.firstOrNull { it.userId == newUid }
                    val canInsert = prefs.upsertSavedAccount(
                        SavedShopAccount(
                            userId = newUid,
                            phone = cleanPhone,
                            shopName = existingForUid?.shopName.orEmpty(),
                            shopPhone = existingForUid?.shopPhone.orEmpty(),
                            shopLogoUrl = existingForUid?.shopLogoUrl.orEmpty(),
                            businessId = existingForUid?.businessId.orEmpty(),
                            accessToken = newAccess,
                            refreshToken = newRefresh,
                            lastUsedAt = System.currentTimeMillis()
                        )
                    )
                    if (!canInsert) {
                        throw IllegalStateException(
                            if (isBn) "সর্বোচ্চ ৫টি দোকান সেভ করা যাবে। নতুন যোগ করতে আগের একটি সরান।"
                            else "Maximum 5 shops can be saved. Remove one to add a new shop."
                        )
                    }

                    val savedBizId = existingForUid?.businessId.orEmpty()
                        .ifBlank {
                            withContext(Dispatchers.IO) {
                                offlineStore.loadAccountSnapshot(newUid)?.businesses?.firstOrNull()?.id.orEmpty()
                            }
                        }

                    performIsolatedSessionSwitch(
                        userId = newUid,
                        phone = cleanPhone,
                        accessToken = newAccess,
                        refreshToken = newRefresh,
                        businessId = savedBizId,
                        noticeMessage = if (isBn) "নতুন দোকানে সফলভাবে লগইন হয়েছে" else "Switched to new shop"
                    )
                    onSuccess()
                }.onFailure { e ->
                    onError(e.message ?: if (isBn) "লগইন ব্যর্থ হয়েছে।" else "Login failed.")
                }
            }
        }
    }

    fun switchToSavedShopAccount(
        target: SavedShopAccount,
        isBn: Boolean,
        onNeedsReauth: (String) -> Unit,
        onSwitched: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            switchAccountMutex.withLock {
                val curPrefs = prefs.current()
                if (target.userId.isBlank()) {
                    onError(if (isBn) "দোকানের আইডি সঠিক নয়।" else "Invalid shop ID.")
                    return@withLock
                }
                if (target.userId == curPrefs.userId) {
                    onSwitched()
                    return@withLock
                }

                // Always read the latest persisted entry for target (in case a background refresh rotated its tokens)
                val latestTarget = curPrefs.savedAccounts.firstOrNull { it.userId == target.userId } ?: target
                snapshotCurrentShopIntoSavedAccounts()

                var nextAccess = latestTarget.accessToken
                var nextRefresh = latestTarget.refreshToken

                // Only rotate Supabase's single-use refresh token when access token is missing, mismatched, or expiring soon.
                // Avoiding unnecessary rotations prevents invalidating saved shop IDs during repeated A <-> B switches.
                val canReuseAccess = repo.isAccessTokenUsableForUser(nextAccess, latestTarget.userId)
                if (!canReuseAccess) {
                    if (nextRefresh.isNotBlank()) {
                        val refreshResp = runCatching { repo.refreshTokenDirect(nextRefresh) }.getOrNull()
                        if (refreshResp != null) {
                            if (refreshResp.isSuccessful) {
                                val body = refreshResp.body()
                                val candidateAccess = body?.accessToken.orEmpty()
                                if (candidateAccess.isNotBlank()) {
                                    val candidateRefresh = body?.refreshToken?.takeIf { it.isNotBlank() } ?: nextRefresh
                                    val newSub = repo.extractJwtUserId(candidateAccess)
                                    if (newSub.isNotBlank() && newSub != latestTarget.userId) {
                                        onNeedsReauth(latestTarget.phone)
                                        return@withLock
                                    }
                                    nextAccess = candidateAccess
                                    nextRefresh = candidateRefresh
                                    // Immediately persist rotated single-use refresh token without disturbing shop metadata
                                    prefs.updateSavedAccountTokens(
                                        userId = latestTarget.userId,
                                        phone = latestTarget.phone,
                                        accessToken = nextAccess,
                                        refreshToken = nextRefresh
                                    )
                                }
                            } else if (refreshResp.code() in listOf(400, 401, 403)) {
                                // Session revoked or expired on server: keep saved shop metadata intact and ask for password re-auth
                                onNeedsReauth(latestTarget.phone)
                                return@withLock
                            }
                        } else if (nextAccess.isBlank()) {
                            onError(if (isBn) "ইন্টারনেট সংযোগ চেক করে আবার চেষ্টা করুন।" else "Check internet connection and try again.")
                            return@withLock
                        }
                    } else if (nextAccess.isBlank()) {
                        onNeedsReauth(latestTarget.phone)
                        return@withLock
                    }
                }

                val targetBizId = latestTarget.businessId.ifBlank {
                    withContext(Dispatchers.IO) {
                        offlineStore.loadAccountSnapshot(latestTarget.userId)?.businesses?.firstOrNull()?.id.orEmpty()
                    }
                }

                runCatching {
                    performIsolatedSessionSwitch(
                        userId = latestTarget.userId,
                        phone = latestTarget.phone,
                        accessToken = nextAccess,
                        refreshToken = nextRefresh,
                        businessId = targetBizId,
                        noticeMessage = if (isBn) {
                            "${latestTarget.shopName.ifBlank { latestTarget.phone }} এ সুইচ হয়েছে"
                        } else {
                            "Switched to ${latestTarget.shopName.ifBlank { latestTarget.phone }}"
                        }
                    )
                    onSwitched()
                }.onFailure { e ->
                    onError(e.message ?: if (isBn) "সুইচ ব্যর্থ হয়েছে।" else "Failed to switch shop.")
                }
            }
        }
    }

    fun removeSavedShopAccount(userId: String) {
        viewModelScope.launch {
            val curPrefs = prefs.current()
            if (userId == curPrefs.userId) return@launch
            prefs.removeSavedAccount(userId)
        }
    }

    fun loadAccountContext() {
        loadAccountContextInternal(retryAttempt = 0)
    }

    private fun scheduleAccountContextRetry(expectedEpoch: Long, expectedUid: String, nextAttempt: Int) {
        if (nextAttempt > 3) return
        accountRetryJob?.cancel()
        accountRetryJob = viewModelScope.launch {
            delay(3_000L * nextAttempt)
            if (expectedEpoch == sessionEpoch && prefs.current().userId == expectedUid) {
                loadAccountContextInternal(retryAttempt = nextAttempt)
            }
        }
    }

    private fun loadAccountContextInternal(retryAttempt: Int) {
        accountContextJob?.cancel()
        accountRetryJob?.cancel()
        val myEpoch = ++sessionEpoch
        accountContextJob = viewModelScope.launch {
            val currentPrefs = prefs.current()
            val uid = currentPrefs.userId
            if (uid.isBlank() || (currentPrefs.accessToken.isBlank() && currentPrefs.refreshToken.isBlank())) {
                _uiState.update { it.copy(isBusy = false, gateState = AuthGateState.UNAUTHENTICATED) }
                return@launch
            }

            val savedAccount = currentPrefs.savedAccounts.firstOrNull { it.userId == uid }

            // 1. Restore cached offline account + business data IMMEDIATELY so user never waits or gets logged out offline
            val cachedAccount = withContext(Dispatchers.IO) { offlineStore.loadAccountSnapshot(uid) }
            if (myEpoch != sessionEpoch || prefs.current().userId != uid) return@launch

            val knownBizId = currentPrefs.activeBusinessId
                .ifBlank { savedAccount?.businessId.orEmpty() }
                .ifBlank { cachedAccount?.businesses?.firstOrNull()?.id.orEmpty() }

            val hasKnownExistingShop = !cachedAccount?.businesses.isNullOrEmpty() ||
                savedAccount?.businessId?.isNotBlank() == true ||
                savedAccount?.shopName?.isNotBlank() == true ||
                knownBizId.isNotBlank()

            var hasCachedBizSnapshot = false
            if (cachedAccount != null) {
                val isSuperAdmin = cachedAccount.profile.systemRole == "super_admin"
                val scopedBusinesses = if (isSuperAdmin) emptyList() else cachedAccount.businesses
                val activeBiz = scopedBusinesses.firstOrNull { it.id == knownBizId }
                    ?: scopedBusinesses.firstOrNull()
                if (activeBiz != null) prefs.saveActiveBusiness(activeBiz.id)

                // Never flash NEEDS_BUSINESS_SETUP from cache before the server confirms the account truly has no shop
                val cachedGate = when {
                    isSuperAdmin -> AuthGateState.READY
                    activeBiz != null && activeBiz.subscriptionStatus != "active" -> AuthGateState.SUBSCRIPTION_GATE
                    activeBiz != null -> AuthGateState.READY
                    knownBizId.isNotBlank() -> AuthGateState.READY
                    else -> AuthGateState.LOADING
                }
                val isOwner = activeBiz?.ownerId == cachedAccount.profile.id
                val cachedMember = activeBiz?.let { biz ->
                    cachedAccount.membersByBusiness[biz.id]?.firstOrNull { it.userId == cachedAccount.profile.id }
                }
                val cachedCaps = resolveCapabilities(cachedMember, isSuperAdmin || isOwner)
                val cachedBizData = if (activeBiz != null) {
                    withContext(Dispatchers.IO) { offlineStore.loadBusinessSnapshot(activeBiz.id) }
                } else null
                hasCachedBizSnapshot = cachedBizData != null
                val deletedProdIds = if (activeBiz != null) {
                    withContext(Dispatchers.IO) { offlineStore.getDeletedProductIds(activeBiz.id) }
                } else emptySet()
                val deletedVouchIds = if (activeBiz != null) {
                    withContext(Dispatchers.IO) { offlineStore.getDeletedVoucherIds(activeBiz.id) }
                } else emptySet()
                if (myEpoch != sessionEpoch || prefs.current().userId != uid) return@launch

                _uiState.update { cur ->
                    val base = cur.copy(
                        isBusy = !isSuperAdmin && activeBiz == null,
                        showAdminPortal = false,
                        profile = cachedAccount.profile,
                        businesses = scopedBusinesses,
                        activeBusiness = activeBiz,
                        appSettings = cachedAccount.appSettings,
                        capabilities = cachedCaps,
                        deletedVoucherIds = deletedVouchIds,
                        gateState = cachedGate
                    )
                    if (cachedBizData != null) {
                        base.copy(
                            dashboard = cachedBizData.dashboard,
                            customers = cachedBizData.customers.distinctBy { it.id },
                            suppliers = cachedBizData.suppliers.distinctBy { it.id },
                            products = ProductSpecUtils.sortProductsNewestFirst(cachedBizData.products)
                                .filterNot { it.id in deletedProdIds }
                                .distinctBy { it.id },
                            stockMovements = cachedBizData.stockMovements
                                .filterNot { it.productId in deletedProdIds }
                                .distinctBy { it.id },
                            stockVouchers = cachedBizData.stockVouchers
                                .filterNot { it.id in deletedVouchIds || it.productId in deletedProdIds }
                                .distinctBy { it.id },
                            deletedVoucherIds = deletedVouchIds,
                            sales = cachedBizData.sales.distinctBy { it.id },
                            purchases = cachedBizData.purchases.distinctBy { it.id },
                            invoices = cachedBizData.invoices.distinctBy { it.id },
                            salesReturns = cachedBizData.salesReturns.distinctBy { it.id },
                            expenses = cachedBizData.expenses.distinctBy { it.id },
                            incomeList = cachedBizData.incomeList.distinctBy { it.id },
                            payments = cachedBizData.payments.distinctBy { it.id },
                            members = cachedBizData.members.distinctBy { it.id }
                        )
                    } else base
                }
            } else {
                _uiState.update { it.copy(isBusy = true) }
            }

            // 2. Silently refresh token + sync account context from Supabase in background
            withContext(Dispatchers.IO) { repo.ensureValidSession() }
            if (myEpoch != sessionEpoch || prefs.current().userId != uid) return@launch

            repo.ensureProfileAndBusinessContext(expectedUserId = uid, knownBusinessId = knownBizId)
                .onSuccess { (profile, businesses, appSettings) ->
                    if (myEpoch != sessionEpoch || prefs.current().userId != profile.id) return@onSuccess

                    val isSuperAdmin = profile.systemRole == "super_admin"
                    if (profile.isSuspended) {
                        cancelAccountBackgroundJobs()
                        repo.logout(revokeRemote = false)
                        _uiState.value = HisabNexaUiState(
                            isBusy = false,
                            gateState = AuthGateState.UNAUTHENTICATED,
                            isSupabaseConfigured = SupabaseConfig.isConfigured,
                            error = "This account has been suspended."
                        )
                        return@onSuccess
                    }

                    val scopedBusinesses = if (isSuperAdmin) emptyList() else businesses

                    // Defensive guard: if this account is known to already own a shop, NEVER overwrite its cache
                    // with an empty list or send it to NEEDS_BUSINESS_SETUP on a transient empty server response.
                    if (!isSuperAdmin && scopedBusinesses.isEmpty() && hasKnownExistingShop) {
                        if (knownBizId.isNotBlank()) prefs.saveActiveBusiness(knownBizId)
                        _uiState.update { cur ->
                            cur.copy(
                                isBusy = false,
                                showAdminPortal = false,
                                profile = cur.profile ?: profile,
                                appSettings = appSettings,
                                gateState = if (cur.activeBusiness != null && cur.activeBusiness.subscriptionStatus != "active") {
                                    AuthGateState.SUBSCRIPTION_GATE
                                } else {
                                    AuthGateState.READY
                                }
                            )
                        }
                        scheduleAccountContextRetry(myEpoch, uid, retryAttempt + 1)
                        return@onSuccess
                    }

                    val savedBizId = prefs.current().activeBusinessId.ifBlank { knownBizId }
                    val activeBiz = scopedBusinesses.firstOrNull { it.id == savedBizId } ?: scopedBusinesses.firstOrNull()
                    if (activeBiz != null) prefs.saveActiveBusiness(activeBiz.id)

                    val gate = when {
                        isSuperAdmin -> AuthGateState.READY
                        activeBiz == null -> AuthGateState.NEEDS_BUSINESS_SETUP
                        activeBiz.subscriptionStatus != "active" -> AuthGateState.SUBSCRIPTION_GATE
                        else -> AuthGateState.READY
                    }

                    val membersList = if (activeBiz != null) {
                        runCatching { repo.getBusinessMembers(activeBiz.id) }.getOrNull()
                            ?: cachedAccount?.membersByBusiness?.get(activeBiz.id)
                            ?: emptyList()
                    } else emptyList()
                    if (myEpoch != sessionEpoch || prefs.current().userId != profile.id) return@onSuccess

                    val member = membersList.firstOrNull { it.userId == profile.id }
                    val isOwner = activeBiz?.ownerId == profile.id
                    val caps = resolveCapabilities(member, isSuperAdmin || isOwner)

                    val membersMap = (cachedAccount?.membersByBusiness ?: emptyMap()).toMutableMap()
                    if (activeBiz != null) {
                        membersMap[activeBiz.id] = membersList
                    }

                    // Keep any local unsynced activeBusiness / user profile changes if outbox still has pending updates
                    val pendingOutbox = if (activeBiz != null) offlineStore.getOutbox(activeBiz.id) else emptyList()
                    val mergedActiveBiz = if (activeBiz != null &&
                        pendingOutbox.any { it.opType == "UPDATE_BUSINESS_PROFILE" }
                    ) {
                        _uiState.value.activeBusiness ?: activeBiz
                    } else activeBiz
                    val mergedProfile = if (pendingOutbox.any { it.opType == "UPDATE_USER_PROFILE" }) {
                        _uiState.value.profile ?: profile
                    } else profile

                    if (myEpoch != sessionEpoch || prefs.current().userId != mergedProfile.id) return@onSuccess

                    withContext(Dispatchers.IO) {
                        offlineStore.saveAccountSnapshot(
                            OfflineAccountSnapshot(
                                userId = mergedProfile.id,
                                profile = mergedProfile,
                                businesses = scopedBusinesses,
                                appSettings = appSettings,
                                membersByBusiness = membersMap
                            )
                        )
                    }

                    if (mergedActiveBiz != null || mergedProfile.id.isNotBlank()) {
                        runCatching {
                            prefs.updateSavedAccountShopMeta(
                                userId = mergedProfile.id,
                                shopName = mergedActiveBiz?.name.orEmpty(),
                                shopPhone = mergedActiveBiz?.phone.orEmpty(),
                                shopLogoUrl = mergedActiveBiz?.logoUrl.orEmpty(),
                                businessId = mergedActiveBiz?.id.orEmpty(),
                                accountPhone = mergedProfile.mobileNumber?.takeIf { it.isNotBlank() } ?: currentPrefs.phone
                            )
                        }
                    }

                    if (myEpoch != sessionEpoch || prefs.current().userId != mergedProfile.id) return@onSuccess

                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            showAdminPortal = false,
                            profile = mergedProfile,
                            businesses = scopedBusinesses,
                            activeBusiness = mergedActiveBiz,
                            appSettings = appSettings,
                            capabilities = caps,
                            gateState = gate
                        )
                    }

                    if (gate == AuthGateState.SUBSCRIPTION_GATE) {
                        refreshSubscriptionData()
                    } else if (gate == AuthGateState.READY) {
                        if (isAppInForeground) startForegroundStockPolling()
                        if (!hasCachedBizSnapshot) {
                            refreshAllBusinessData(forceReload = true, showSyncSpinner = false)
                        } else {
                            triggerSilentBackgroundSync(pullIfEmpty = true)
                        }
                    }
                }
                .onFailure { e ->
                    if (myEpoch != sessionEpoch || prefs.current().userId != uid) return@onFailure

                    val hasCachedShop = cachedAccount != null &&
                        (cachedAccount.profile.systemRole == "super_admin" || cachedAccount.businesses.isNotEmpty())
                    val fallbackProfile = cachedAccount?.profile ?: ProfileDto(
                        id = uid,
                        fullName = currentPrefs.phone.ifBlank { "HisabNexa User" },
                        mobileNumber = currentPrefs.phone
                    )

                    when {
                        hasCachedShop -> {
                            // Stay logged in seamlessly offline! Do not show error or clear session.
                            _uiState.update { it.copy(isBusy = false) }
                        }
                        knownBizId.isNotBlank() -> {
                            // Known existing shop without local snapshot: stay in READY and retry silently,
                            // NEVER redirect to NEEDS_BUSINESS_SETUP on a network/auth hiccup.
                            prefs.saveActiveBusiness(knownBizId)
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    profile = fallbackProfile,
                                    gateState = AuthGateState.READY
                                )
                            }
                            scheduleAccountContextRetry(myEpoch, uid, retryAttempt + 1)
                        }
                        repo.isAuthFailure(e) -> {
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    gateState = AuthGateState.UNAUTHENTICATED,
                                    error = "সেশনের মেয়াদ শেষ হয়েছে। অনুগ্রহ করে আবার লগইন করুন।"
                                )
                            }
                        }
                        else -> {
                            // Transient network error without cached shop: ask user to retry login,
                            // NEVER falsely send an existing user to create a new shop.
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    gateState = AuthGateState.UNAUTHENTICATED,
                                    error = e.message?.takeIf { it.isNotBlank() }
                                        ?: "ইন্টারনেট সংযোগ সমস্যা। অনুগ্রহ করে আবার চেষ্টা করুন।"
                                )
                            }
                        }
                    }
                }
        }
    }

    private fun resolveCapabilities(member: BusinessMemberDto?, isSuperAdmin: Boolean): RoleCapabilities {
        if (isSuperAdmin || member?.roleId == "business_owner") {
            return RoleCapabilities(
                roleId = if (isSuperAdmin) "super_admin" else "business_owner",
                canViewPurchasePrice = true,
                canViewProfit = true,
                canEditSalePrice = true,
                canManagePurchases = true,
                canManageInventory = true,
                canViewFinancialReports = true,
                canManageSettings = true,
                canManageStaff = true,
                canViewDashCash = true,
                canViewDashMonthSales = true,
                canViewDashMonthPurchase = true,
                canViewDashStockValue = true,
                canViewDashStockItems = true,
                canViewDashLoss = true,
                canViewDashDue = true,
                canViewDashExpense = true,
                canViewDashDailyReport = true,
                canAccessSales = true,
                canViewStock = true,
                canViewInvoices = true,
                canViewStockInvoices = true,
                canViewDueKhata = true,
                canViewCashLedger = true,
                canManageExpenses = true,
                canChangeTheme = true,
                canChangeLogo = true,
                canChangeLanguage = true
            )
        }
        val role = member?.roleId ?: "sales_staff"
        val custom = member?.customPermissions ?: emptyMap()
        fun allow(key: String): Boolean = SalesmanPermissions.resolveForRole(role, custom, key)
        fun has(key: String, default: Boolean): Boolean = custom[key] ?: default

        return RoleCapabilities(
            roleId = if (role == "manager" || role == "accountant") role else "sales_staff",
            canViewPurchasePrice = allow(SalesmanPermissions.VIEW_PURCHASE_PRICE),
            canViewProfit = allow(SalesmanPermissions.VIEW_DASH_PROFIT),
            canEditSalePrice = allow(SalesmanPermissions.EDIT_SALE_PRICE),
            canManagePurchases = allow(SalesmanPermissions.MANAGE_PURCHASES),
            canManageInventory = allow(SalesmanPermissions.MANAGE_INVENTORY),
            canViewFinancialReports = allow(SalesmanPermissions.VIEW_FINANCIAL_REPORTS),
            canManageSettings = if (role == "manager") has("manage_business_settings", false) else false,
            canManageStaff = if (role == "manager") has("manage_staff", false) else false,
            canViewDashCash = allow(SalesmanPermissions.VIEW_DASH_CASH),
            canViewDashMonthSales = allow(SalesmanPermissions.VIEW_DASH_MONTH_SALES),
            canViewDashMonthPurchase = allow(SalesmanPermissions.VIEW_DASH_MONTH_PURCHASE),
            canViewDashStockValue = allow(SalesmanPermissions.VIEW_DASH_STOCK_VALUE),
            canViewDashStockItems = allow(SalesmanPermissions.VIEW_DASH_STOCK_ITEMS),
            canViewDashLoss = allow(SalesmanPermissions.VIEW_DASH_LOSS),
            canViewDashDue = allow(SalesmanPermissions.VIEW_DASH_DUE),
            canViewDashExpense = allow(SalesmanPermissions.VIEW_DASH_EXPENSE),
            canViewDashDailyReport = allow(SalesmanPermissions.VIEW_DASH_DAILY_REPORT),
            canAccessSales = allow(SalesmanPermissions.ACCESS_SALES),
            canViewStock = allow(SalesmanPermissions.VIEW_STOCK),
            canViewInvoices = allow(SalesmanPermissions.VIEW_INVOICES),
            canViewStockInvoices = allow(SalesmanPermissions.VIEW_STOCK_INVOICES),
            canViewDueKhata = allow(SalesmanPermissions.VIEW_DUE_KHATA),
            canViewCashLedger = allow(SalesmanPermissions.VIEW_CASH_LEDGER),
            canManageExpenses = allow(SalesmanPermissions.MANAGE_EXPENSES),
            canChangeTheme = allow(SalesmanPermissions.CHANGE_THEME_COLOR),
            canChangeLogo = allow(SalesmanPermissions.CHANGE_LOGO),
            canChangeLanguage = allow(SalesmanPermissions.CHANGE_LANGUAGE)
        )
    }

    private fun recomputeAndPersistSnapshot(transform: (HisabNexaUiState) -> HisabNexaUiState) {
        lateinit var updatedState: HisabNexaUiState
        _uiState.update { current ->
            val rawNext = transform(current)
            val next = rawNext.copy(
                customers = rawNext.customers.distinctBy { it.id },
                suppliers = rawNext.suppliers.distinctBy { it.id },
                products = rawNext.products.distinctBy { it.id },
                stockMovements = rawNext.stockMovements.distinctBy { it.id },
                stockVouchers = rawNext.stockVouchers.distinctBy { it.id },
                sales = rawNext.sales.distinctBy { it.id },
                purchases = rawNext.purchases.distinctBy { it.id },
                invoices = rawNext.invoices.distinctBy { it.id },
                salesReturns = rawNext.salesReturns.distinctBy { it.id },
                expenses = rawNext.expenses.distinctBy { it.id },
                incomeList = rawNext.incomeList.distinctBy { it.id },
                payments = rawNext.payments.distinctBy { it.id },
                members = rawNext.members.distinctBy { it.id }
            )
            val newDash = OfflineSyncStore.recomputeDashboardSummary(
                sales = next.sales,
                purchases = next.purchases,
                expenses = next.expenses,
                incomeList = next.incomeList,
                customers = next.customers,
                suppliers = next.suppliers,
                products = next.products,
                canViewProfit = next.capabilities.canViewProfit,
                stockVouchers = next.stockVouchers,
                stockMovements = next.stockMovements
            )
            updatedState = next.copy(dashboard = newDash)
            updatedState
        }
        val bizId = updatedState.activeBusiness?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.saveBusinessSnapshot(
                OfflineBusinessSnapshot(
                    businessId = bizId,
                    dashboard = updatedState.dashboard,
                    customers = updatedState.customers,
                    suppliers = updatedState.suppliers,
                    products = updatedState.products,
                    stockMovements = updatedState.stockMovements,
                    stockVouchers = updatedState.stockVouchers,
                    sales = updatedState.sales,
                    purchases = updatedState.purchases,
                    invoices = updatedState.invoices,
                    salesReturns = updatedState.salesReturns,
                    expenses = updatedState.expenses,
                    incomeList = updatedState.incomeList,
                    payments = updatedState.payments,
                    members = updatedState.members
                )
            )
        }
    }

    private fun isTransientSyncBanner(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return repo.isTransientSyncMessage(raw) ||
            raw.contains("সংযোগ বিচ্ছিন্ন") ||
            raw.contains("Connection to server was reset")
    }

    private fun formatSyncErrorMessage(raw: String, isBn: Boolean): String {
        val clean = raw.trim().take(220)
        if (repo.isTransientSyncMessage(clean)) {
            return if (isBn) {
                "সার্ভারের সাথে সাময়িকভাবে সংযোগ বিচ্ছিন্ন হয়েছে। ডেটা সংরক্ষিত আছে এবং অটোমেটিক্যালি আবার পাঠানো হবে।"
            } else {
                "Connection to server was reset. Your changes are saved and will retry automatically."
            }
        }
        return if (isBn) {
            "সার্ভারে সিঙ্ক ব্যর্থ হয়েছে: $clean"
        } else {
            "Server sync failed: $clean"
        }
    }

    private fun mergePendingProductOps(
        bizId: String,
        freshProducts: List<ProductDto>,
        existingProducts: List<ProductDto>,
        pendingOutbox: List<PendingSyncOp>,
        deletedProdIds: Set<String>
    ): List<ProductDto> {
        val byId = LinkedHashMap<String, ProductDto>()
        freshProducts.filterNot { it.id in deletedProdIds }.forEach { byId[it.id] = it }
        val existingById = existingProducts.associateBy { it.id }

        for (op in pendingOutbox) {
            when (op.opType) {
                "CREATE_PRODUCT" -> {
                    val localId = op.localId
                    val resolvedId = offlineStore.resolveAlias(bizId, localId) ?: localId
                    if (resolvedId in deletedProdIds || localId in deletedProdIds) continue
                    if (!byId.containsKey(resolvedId) && !byId.containsKey(localId)) {
                        val existingLocal = existingById[resolvedId] ?: existingById[localId]
                        byId[localId] = ProductDto(
                            id = localId,
                            businessId = bizId,
                            categoryName = op.category.ifBlank { existingLocal?.categoryName ?: "General" },
                            name = op.name.trim().ifBlank { existingLocal?.name.orEmpty() },
                            description = op.description,
                            imageUrl = op.localFilePath?.takeIf { it.isNotBlank() }?.let { Uri.fromFile(File(it)).toString() }
                                ?: existingLocal?.imageUrl,
                            sku = op.sku.ifBlank { existingLocal?.sku.orEmpty() },
                            barcode = op.barcode.ifBlank { existingLocal?.barcode.orEmpty() },
                            qrCode = op.qrCode.ifBlank { existingLocal?.qrCode.orEmpty() },
                            purchasePrice = op.purchasePrice.takeIf { it >= 0.0 } ?: existingLocal?.purchasePrice,
                            sellingPrice = op.sellingPrice,
                            // Use op.quantity (opening stock) so subsequent ADJUST_STOCK ops replay without double counting
                            stockQuantity = op.quantity.coerceAtLeast(0.0),
                            unit = op.unit.ifBlank { existingLocal?.unit ?: "Pcs" },
                            minStock = op.minStock,
                            status = "active",
                            canViewPurchasePrice = existingLocal?.canViewPurchasePrice ?: true,
                            createdAt = op.saleDateIso ?: op.dateStr.takeIf { it.isNotBlank() } ?: existingLocal?.createdAt
                        )
                    }
                }
                "UPDATE_PRODUCT" -> {
                    val targetId = offlineStore.resolveAlias(bizId, op.targetId) ?: op.targetId
                    val cur = byId[targetId] ?: byId[op.targetId] ?: continue
                    val nextLocalImg = op.localFilePath?.takeIf { it.isNotBlank() }?.let { Uri.fromFile(File(it)).toString() }
                    byId[cur.id] = cur.copy(
                        name = op.name.trim().ifBlank { cur.name },
                        categoryName = op.category.ifBlank { cur.categoryName },
                        sku = op.sku.ifBlank { cur.sku },
                        barcode = op.barcode.ifBlank { cur.barcode },
                        qrCode = op.qrCode.ifBlank { cur.qrCode },
                        purchasePrice = if (op.purchasePrice >= 0.0) op.purchasePrice else cur.purchasePrice,
                        sellingPrice = op.sellingPrice,
                        stockQuantity = op.quantity.coerceAtLeast(0.0),
                        unit = op.unit.ifBlank { cur.unit },
                        minStock = op.minStock,
                        description = op.description,
                        imageUrl = nextLocalImg ?: cur.imageUrl
                    )
                }
                "ADJUST_STOCK" -> {
                    val targetId = offlineStore.resolveAlias(bizId, op.targetId) ?: op.targetId
                    val cur = byId[targetId] ?: byId[op.targetId] ?: continue
                    byId[cur.id] = cur.copy(
                        stockQuantity = (cur.stockQuantity + op.quantity).coerceAtLeast(0.0),
                        purchasePrice = if (op.purchasePrice > 0.0) op.purchasePrice else cur.purchasePrice
                    )
                }
                "DELETE_PRODUCT" -> {
                    val targetId = offlineStore.resolveAlias(bizId, op.targetId) ?: op.targetId
                    byId.remove(targetId)
                    byId.remove(op.targetId)
                }
                "CREATE_PURCHASE" -> {
                    op.purchaseItems.forEach { item ->
                        val targetId = offlineStore.resolveAlias(bizId, item.productId) ?: item.productId
                        val cur = byId[targetId] ?: byId[item.productId] ?: return@forEach
                        byId[cur.id] = cur.copy(
                            stockQuantity = (cur.stockQuantity + item.quantity).coerceAtLeast(0.0),
                            purchasePrice = if (item.purchasePrice > 0.0) item.purchasePrice else cur.purchasePrice
                        )
                    }
                }
            }
        }
        return ProductSpecUtils.sortProductsNewestFirst(byId.values.toList()).distinctBy { it.id }
    }

    private data class SaleCustomerResolution(
        val matchedCustomer: CustomerDto?,
        val resolvedCustId: String?,
        val displayName: String,
        val displayPhone: String,
        val shouldCreateNew: Boolean,
        val newLocalCustId: String?
    )

    private fun isWalkInCustomerName(name: String): Boolean {
        val clean = name.trim().lowercase()
        if (clean.isBlank()) return true
        val localizedWalkIn = strings().walkInCustomer.trim().lowercase()
        return clean == localizedWalkIn || clean in setOf(
            "walk-in customer",
            "walk in customer",
            "walk-in",
            "cash customer",
            "guest",
            "সাধারণ কাস্টমার",
            "ওয়াক-ইন কাস্টমার",
            "ওয়াক-ইন কাস্টমার"
        )
    }

    private fun resolveOrPrepareCustomerForSale(
        bizId: String,
        selectedCustomer: CustomerDto?,
        inputName: String,
        inputPhone: String,
        existingCustomers: List<CustomerDto>
    ): SaleCustomerResolution {
        val trimmedName = inputName.trim()
        val trimmedPhone = inputPhone.trim()

        if (selectedCustomer != null) {
            val resolvedId = offlineStore.resolveAlias(bizId, selectedCustomer.id) ?: selectedCustomer.id
            val displayName = if (!isWalkInCustomerName(trimmedName)) trimmedName else selectedCustomer.name.ifBlank { strings().walkInCustomer }
            val displayPhone = trimmedPhone.ifBlank { selectedCustomer.phone }
            return SaleCustomerResolution(
                matchedCustomer = selectedCustomer,
                resolvedCustId = resolvedId,
                displayName = displayName,
                displayPhone = displayPhone,
                shouldCreateNew = false,
                newLocalCustId = null
            )
        }

        val hasRealName = !isWalkInCustomerName(trimmedName)
        val hasPhone = trimmedPhone.isNotBlank()
        if (!hasRealName && !hasPhone) {
            return SaleCustomerResolution(
                matchedCustomer = null,
                resolvedCustId = null,
                displayName = strings().walkInCustomer,
                displayPhone = "",
                shouldCreateNew = false,
                newLocalCustId = null
            )
        }

        val normPhone = if (hasPhone) PhoneUtils.normalize(trimmedPhone) else ""
        val matched = existingCustomers.firstOrNull { c ->
            normPhone.isNotBlank() && c.phone.isNotBlank() && PhoneUtils.normalize(c.phone) == normPhone
        } ?: if (hasRealName) {
            existingCustomers.firstOrNull { c ->
                c.name.trim().equals(trimmedName, ignoreCase = true)
            }
        } else null

        if (matched != null) {
            val resolvedId = offlineStore.resolveAlias(bizId, matched.id) ?: matched.id
            return SaleCustomerResolution(
                matchedCustomer = matched,
                resolvedCustId = resolvedId,
                displayName = if (hasRealName) trimmedName else matched.name.ifBlank { trimmedPhone },
                displayPhone = trimmedPhone.ifBlank { matched.phone },
                shouldCreateNew = false,
                newLocalCustId = null
            )
        }

        val newLocalId = "local-cust-${UUID.randomUUID()}"
        return SaleCustomerResolution(
            matchedCustomer = null,
            resolvedCustId = newLocalId,
            displayName = if (hasRealName) trimmedName else trimmedPhone,
            displayPhone = trimmedPhone,
            shouldCreateNew = true,
            newLocalCustId = newLocalId
        )
    }

    private fun mergePendingCustomerOps(
        bizId: String,
        freshCustomers: List<CustomerDto>,
        existingCustomers: List<CustomerDto>,
        pendingOutbox: List<PendingSyncOp>
    ): List<CustomerDto> {
        val byId = LinkedHashMap<String, CustomerDto>()
        freshCustomers.forEach { byId[it.id] = it }
        val existingById = existingCustomers.associateBy { it.id }

        for (op in pendingOutbox) {
            when (op.opType) {
                "CREATE_CUSTOMER" -> {
                    val localId = op.localId
                    val resolvedId = offlineStore.resolveAlias(bizId, localId) ?: localId
                    val normOpPhone = if (op.phone.isNotBlank()) PhoneUtils.normalize(op.phone) else ""
                    val alreadyOnServer = byId.containsKey(resolvedId) ||
                        byId.containsKey(localId) ||
                        byId.values.any { c ->
                            (normOpPhone.isNotBlank() && c.phone.isNotBlank() && PhoneUtils.normalize(c.phone) == normOpPhone) ||
                                (op.note == "auto_from_sale" && op.name.isNotBlank() && c.name.trim().equals(op.name.trim(), ignoreCase = true))
                        }
                    if (!alreadyOnServer) {
                        val existingLocal = existingById[resolvedId] ?: existingById[localId]
                        byId[localId] = existingLocal ?: CustomerDto(
                            id = localId,
                            businessId = bizId,
                            name = op.name.trim().ifBlank { op.phone.trim() },
                            phone = op.phone.trim(),
                            address = op.address.trim(),
                            openingBalance = op.amount,
                            currentDue = op.amount,
                            createdAt = op.saleDateIso ?: nowUtcIso()
                        )
                    }
                }
                "DELETE_CUSTOMER" -> {
                    val targetId = offlineStore.resolveAlias(bizId, op.targetId) ?: op.targetId
                    byId.remove(targetId)
                    byId.remove(op.targetId)
                }
            }
        }
        return byId.values.sortedBy { it.name.lowercase() }.distinctBy { it.id }
    }

    private fun mergePendingExpenseOps(
        bizId: String,
        freshExpenses: List<ExpenseDto>,
        existingExpenses: List<ExpenseDto>,
        pendingOutbox: List<PendingSyncOp>
    ): List<ExpenseDto> {
        val byId = LinkedHashMap<String, ExpenseDto>()
        val existingById = existingExpenses.associateBy { it.id }
        freshExpenses.distinctBy { it.id }.forEach { byId[it.id] = it }

        for (op in pendingOutbox) {
            when (op.opType) {
                "CREATE_EXPENSE" -> {
                    val localId = op.localId.ifBlank { continue }
                    val resolvedId = offlineStore.resolveAlias(bizId, localId) ?: localId
                    if (!byId.containsKey(resolvedId) && !byId.containsKey(localId)) {
                        byId[localId] = existingById[resolvedId] ?: existingById[localId] ?: ExpenseDto(
                            id = localId,
                            businessId = bizId,
                            category = op.category,
                            amount = op.amount,
                            expenseDate = op.dateStr,
                            paymentMethod = op.paymentMethod,
                            description = op.note,
                            createdAt = nowUtcIso()
                        )
                    }
                }
                "UPDATE_EXPENSE" -> {
                    val resolvedId = offlineStore.resolveAlias(bizId, op.targetId) ?: op.targetId
                    val base = byId[resolvedId] ?: byId[op.targetId] ?: existingById[resolvedId] ?: existingById[op.targetId]
                    val targetKey = if (byId.containsKey(resolvedId)) resolvedId else op.targetId
                    val updated = (base ?: ExpenseDto(id = targetKey, businessId = bizId)).copy(
                        category = op.category,
                        amount = op.amount,
                        expenseDate = op.dateStr,
                        paymentMethod = op.paymentMethod,
                        description = op.note
                    )
                    byId.remove(op.targetId)
                    byId[targetKey] = updated
                }
                "DELETE_EXPENSE" -> {
                    val resolvedId = offlineStore.resolveAlias(bizId, op.targetId) ?: op.targetId
                    byId.remove(resolvedId)
                    byId.remove(op.targetId)
                }
            }
        }
        return byId.values
            .sortedWith(compareByDescending<ExpenseDto> { it.expenseDate }.thenByDescending { it.createdAt.orEmpty() })
            .distinctBy { it.id }
    }

    private fun scheduleAutoRetrySync(bizId: String, pullAfterFlush: Boolean = false) {
        if (bizId.isBlank()) return
        if (pullAfterFlush) pendingPullAfterFlush = true
        if (syncRetryJob?.isActive == true) return
        val backoffsMs = longArrayOf(1_500L, 3_000L, 6_000L, 12_000L, 20_000L, 30_000L)
        if (autoRetryAttempt >= backoffsMs.size) return
        val delayMs = backoffsMs[autoRetryAttempt]
        autoRetryAttempt++
        syncRetryJob = viewModelScope.launch(Dispatchers.IO) {
            delay(delayMs)
            syncRetryJob = null
            if (_uiState.value.activeBusiness?.id == bizId) {
                triggerSilentBackgroundSync(pullIfEmpty = pendingPullAfterFlush, resetRetry = false)
            }
        }
    }

    private fun triggerSilentBackgroundSync(pullIfEmpty: Boolean = false, resetRetry: Boolean = true) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        if (pullIfEmpty) pendingPullAfterFlush = true
        if (resetRetry) {
            autoRetryAttempt = 0
            syncRetryJob?.cancel()
            syncRetryJob = null
        }
        if (!isNetworkAvailable()) {
            if (offlineStore.hasPendingOps(bizId)) {
                scheduleAutoRetrySync(bizId, pullAfterFlush = pullIfEmpty)
            }
            return
        }
        if (syncDrainJob?.isActive == true) {
            needsAnotherDrain = true
            return
        }
        needsAnotherDrain = false
        syncDrainJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                while (isActive) {
                    needsAnotherDrain = false
                    val activeBizId = _uiState.value.activeBusiness?.id ?: break
                    val hadPending = offlineStore.hasPendingOps(activeBizId)
                    val flushReport = if (hadPending) {
                        runCatching { syncEngine.flushOutboxWithReport(activeBizId) }
                            .getOrElse {
                                val transient = repo.isTransientSyncFailure(it)
                                if (transient) repo.resetConnectionPool()
                                com.example.data.offline.SyncFlushResult(
                                    isEmpty = false,
                                    lastError = if (transient) null else it.message,
                                    failedCount = 1,
                                    hadTransientError = transient
                                )
                            }
                    } else {
                        com.example.data.offline.SyncFlushResult(isEmpty = true)
                    }

                    if (flushReport.hadTransientError) {
                        scheduleAutoRetrySync(activeBizId, pullAfterFlush = pendingPullAfterFlush)
                        break
                    }

                    if (!flushReport.lastError.isNullOrBlank()) {
                        val isBn = userPrefs.value.languageCode == "bn"
                        _uiState.update { it.copy(error = formatSyncErrorMessage(flushReport.lastError, isBn)) }
                    } else if (flushReport.isEmpty) {
                        autoRetryAttempt = 0
                        syncRetryJob?.cancel()
                        syncRetryJob = null
                        _uiState.update { s ->
                            if (isTransientSyncBanner(s.error)) s.copy(error = null) else s
                        }
                    }

                    if (needsAnotherDrain || (flushReport.isEmpty && offlineStore.hasPendingOps(activeBizId))) {
                        // Another op was enqueued while flushing; drain it right away
                        continue
                    }

                    val shouldPull = pendingPullAfterFlush && flushReport.isEmpty
                    if (shouldPull) {
                        pendingPullAfterFlush = false
                        val locked = fullPullMutex.tryLock()
                        if (locked) {
                            try {
                                repo.ensureValidSession()
                                runCatching { repo.reconcileBusinessStock(activeBizId) }
                                pullAndCacheBusinessDataSilently(activeBizId)
                            } finally {
                                fullPullMutex.unlock()
                            }
                        }
                    }
                    if (needsAnotherDrain || offlineStore.hasPendingOps(activeBizId)) {
                        if (offlineStore.hasPendingOps(activeBizId)) continue
                    }
                    break
                }
            } finally {
                syncDrainJob = null
            }
        }
    }

    /**
     * Triggered exclusively when the user taps the Sync icon button.
     */
    fun manualSyncFromServer() {
        refreshAllBusinessData(forceReload = true, showSyncSpinner = true)
    }

    /**
     * Fast foreground sync used when reloading stock/reports or explicitly syncing.
     * Only spins the Sync icon when showSyncSpinner is true.
     */
    suspend fun syncStockSilently(forceReload: Boolean = false, showSyncSpinner: Boolean = false) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val locked = fullPullMutex.tryLock()
        if (!locked && !forceReload) return
        if (!locked) fullPullMutex.lock()
        if (showSyncSpinner) {
            _uiState.update { it.copy(isSyncingStock = true) }
        }
        try {
            var flushError: String? = null
            if (forceReload || offlineStore.hasPendingOps(bizId)) {
                runCatching { repo.ensureValidSession() }
                val report = runCatching { syncEngine.flushOutboxWithReport(bizId) }.getOrNull()
                if (report != null) {
                    if (report.hadTransientError) {
                        scheduleAutoRetrySync(bizId, pullAfterFlush = true)
                    } else {
                        flushError = report.lastError
                        if (report.isEmpty) {
                            autoRetryAttempt = 0
                            syncRetryJob?.cancel()
                            syncRetryJob = null
                        }
                    }
                }
            }
            if (forceReload) {
                runCatching { repo.reconcileBusinessStock(bizId) }
            }
            val cur = _uiState.value
            val isOwnerOrAdmin = cur.profile?.systemRole == "super_admin" ||
                (cur.activeBusiness != null && cur.activeBusiness.ownerId.isNotBlank() && cur.activeBusiness.ownerId == cur.profile?.id)
            val fetchPurchases = cur.capabilities.canManagePurchases || isOwnerOrAdmin
            val movPageSize = StockSyncUtils.DEFAULT_MOVEMENTS_PAGE_SIZE
            val invPageSize = StockSyncUtils.DEFAULT_INVOICES_PAGE_SIZE

            val bundle = coroutineScope {
                val pDef = async {
                    runCatching { repo.getProductsSecure(bizId) }
                        .onFailure { Log.w("HisabNexaSync", "products fetch failed: ${it.message}") }
                        .getOrNull()
                }
                val mDef = async {
                    runCatching { repo.getStockMovements(bizId, limit = movPageSize, offset = 0) }
                        .onFailure { Log.w("HisabNexaSync", "stock_movements fetch failed: ${it.message}") }
                        .getOrNull()
                }
                val sDef = async { repo.getDashboardSummary(bizId).getOrNull() }
                val salesDef = async {
                    runCatching { repo.getSales(bizId) }
                        .onFailure { Log.w("HisabNexaSync", "sales fetch failed: ${it.message}") }
                        .getOrNull()
                }
                val invDef = async {
                    runCatching { repo.getInvoices(bizId, limit = invPageSize, offset = 0) }
                        .onFailure { Log.w("HisabNexaSync", "invoices fetch failed: ${it.message}") }
                        .getOrNull()
                }
                val purDef = async {
                    if (fetchPurchases) {
                        runCatching { repo.getPurchases(bizId) }
                            .onFailure { Log.w("HisabNexaSync", "purchases fetch failed: ${it.message}") }
                            .getOrNull()
                    } else null
                }
                val custDef = async {
                    runCatching { repo.getCustomers(bizId) }
                        .onFailure { Log.w("HisabNexaSync", "customers fetch failed: ${it.message}") }
                        .getOrNull()
                }
                val suppDef = async {
                    runCatching { repo.getSuppliers(bizId) }
                        .onFailure { Log.w("HisabNexaSync", "suppliers fetch failed: ${it.message}") }
                        .getOrNull()
                }
                val expDef = async {
                    runCatching { repo.getExpenses(bizId) }
                        .onFailure { Log.w("HisabNexaSync", "expenses fetch failed: ${it.message}") }
                        .getOrNull()
                }
                val incDef = async {
                    runCatching { repo.getIncome(bizId) }
                        .onFailure { Log.w("HisabNexaSync", "income fetch failed: ${it.message}") }
                        .getOrNull()
                }
                val payDef = async {
                    runCatching { repo.getPayments(bizId) }
                        .onFailure { Log.w("HisabNexaSync", "payments fetch failed: ${it.message}") }
                        .getOrNull()
                }
                val bizDef = async {
                    runCatching { repo.getAllBusinesses() }
                        .onFailure { Log.w("HisabNexaSync", "businesses fetch failed: ${it.message}") }
                        .getOrNull()
                }
                val cashDef = async {
                    repo.getCashEntries(bizId)
                        .onFailure { Log.w("HisabNexaSync", "cash_entries fetch skipped: ${it.message}") }
                        .getOrNull()
                }
                val memDef = async {
                    runCatching { repo.getBusinessMembers(bizId) }
                        .onFailure { Log.w("HisabNexaSync", "members fetch failed: ${it.message}") }
                        .getOrNull()
                }
                SyncQuickBundle(
                    products = pDef.await(),
                    movements = mDef.await(),
                    summary = sDef.await(),
                    sales = salesDef.await(),
                    invoices = invDef.await(),
                    purchases = purDef.await(),
                    customers = custDef.await(),
                    suppliers = suppDef.await(),
                    expenses = expDef.await(),
                    income = incDef.await(),
                    payments = payDef.await(),
                    businesses = bizDef.await(),
                    cashEntries = cashDef.await(),
                    members = memDef.await()
                )
            }
            val freshProducts = bundle.products
            val freshMovements = bundle.movements
            val freshSummary = bundle.summary
            val freshSales = bundle.sales
            val freshInvoices = bundle.invoices
            val freshPurchases = bundle.purchases
            val freshCustomers = bundle.customers
            val freshSuppliers = bundle.suppliers
            val freshExpenses = bundle.expenses
            val freshIncome = bundle.income
            val freshPayments = bundle.payments
            val freshBusinesses = bundle.businesses
            val freshCashEntries = bundle.cashEntries
            val freshMembers = bundle.members

            val canEnrichCosts = isOwnerOrAdmin || cur.capabilities.canViewProfit || cur.capabilities.canViewPurchasePrice
            val quickNameIdsToFetch: List<String> = buildList {
                val invBySaleId = freshInvoices.orEmpty().filter { it.saleId.isNotBlank() }.associateBy { it.saleId }
                val invByNo = freshInvoices.orEmpty().filter { it.invoiceNumber.isNotBlank() }.associateBy { it.invoiceNumber.trim().lowercase() }
                freshInvoices.orEmpty().forEach { inv ->
                    if (com.example.core.util.InvoiceSyncUtils.needsProductNameFetch(inv)) add(inv.saleId)
                }
                freshSales.orEmpty().forEach { sale ->
                    val matchedInv = invBySaleId[sale.id] ?: invByNo[sale.invoiceNumber.trim().lowercase()]
                    if (com.example.core.util.InvoiceSyncUtils.needsProductNameFetch(matchedInv, sale)) add(sale.id)
                }
            }
            val quickSaleItemsBySaleId: Map<String, List<SaleItemDto>> = run {
                val costIds = if (canEnrichCosts && !freshSales.isNullOrEmpty()) {
                    freshSales.filter { !it.id.startsWith("local-") && (it.costOfGoodsSold == null || it.costOfGoodsSold <= 0.0) }.map { it.id } +
                        freshSales.asSequence().filter { !it.id.startsWith("local-") }.take(60).map { it.id }
                } else emptyList()
                val idsToFetch = (quickNameIdsToFetch + costIds).filter { it.isNotBlank() && !it.startsWith("local-") }.distinct()
                if (idsToFetch.isNotEmpty()) {
                    runCatching { repo.getSaleItemsBySaleIds(bizId, idsToFetch) }
                        .getOrDefault(emptyList())
                        .groupBy { it.saleId }
                } else emptyMap()
            }

            val pendingOutbox = offlineStore.getOutbox(bizId)
            val hasPendingBizProfile = pendingOutbox.any { it.opType == "UPDATE_BUSINESS_PROFILE" }
            val hasPendingProductOps = !forceReload && pendingOutbox.any {
                it.opType.contains("PRODUCT") || it.opType == "ADJUST_STOCK"
            }
            val hasPendingCustomerOps = !forceReload && pendingOutbox.any { it.opType.contains("CUSTOMER") }
            val hasPendingSupplierOps = !forceReload && pendingOutbox.any { it.opType.contains("SUPPLIER") }
            val hasPendingExpenseOps = !forceReload && pendingOutbox.any { it.opType.contains("EXPENSE") }
            val hasPendingIncomeOps = !forceReload && pendingOutbox.any { it.opType.contains("INCOME") }
            val hasPendingPaymentOps = !forceReload && pendingOutbox.any {
                it.opType == "RECORD_PAYMENT" || it.opType == "SETTLE_UNLINKED_SALE_DUE"
            }
            val deletedProdIds = offlineStore.getDeletedProductIds(bizId)
            var snapshotToSave: OfflineBusinessSnapshot? = null
            _uiState.update { s ->
                val freshBiz = if (!hasPendingBizProfile) freshBusinesses?.firstOrNull { it.id == bizId } else null
                val resolvedBiz = freshBiz ?: s.activeBusiness
                val prevLogo = s.activeBusiness?.logoUrl.orEmpty()
                val nextLogo = resolvedBiz?.logoUrl.orEmpty()
                val logoChanged = freshBiz != null && nextLogo != prevLogo
                val resolvedLogo = nextLogo.takeIf { it.isNotBlank() }

                val mergedProducts = if (freshProducts != null) {
                    mergePendingProductOps(
                        bizId = bizId,
                        freshProducts = freshProducts,
                        existingProducts = s.products,
                        pendingOutbox = pendingOutbox,
                        deletedProdIds = deletedProdIds
                    )
                } else s.products
                val pendingSaleLocalIds = pendingOutbox
                    .filter { it.opType == "CREATE_SALE" && it.localId.isNotBlank() }
                    .map { it.localId }
                    .toSet()
                val pendingInvLocalIds = pendingOutbox
                    .filter { it.opType == "CREATE_SALE" && it.secondaryLocalId.isNotBlank() }
                    .map { it.secondaryLocalId }
                    .toSet()
                val pendingPurLocalIds = pendingOutbox
                    .filter { it.opType == "CREATE_PURCHASE" && it.localId.isNotBlank() }
                    .map { it.localId }
                    .toSet()
                val hasPendingStockMvOps = !forceReload && pendingOutbox.any {
                    it.opType == "ADJUST_STOCK" || it.opType == "CREATE_SALE" || it.opType == "CREATE_PURCHASE"
                }

                val mergedMovements = if (freshMovements != null) {
                    val localPendingMvs = if (hasPendingStockMvOps) {
                        s.stockMovements.filter {
                            it.id.startsWith("local-mv-") && it.productId !in deletedProdIds
                        }
                    } else emptyList()
                    StockSyncUtils.mergeServerAuthoritativeList(
                        freshHead = freshMovements.filterNot { it.productId in deletedProdIds },
                        existing = s.stockMovements.filterNot { it.productId in deletedProdIds },
                        pendingLocalItems = localPendingMvs,
                        pageSize = movPageSize,
                        idSelector = { it.id }
                    ).sortedByDescending { it.createdAt.orEmpty() }
                } else s.stockMovements
                val mergedSales = if (freshSales != null && !hasPendingPaymentOps) {
                    val pendingLocalSales = s.sales.filter { it.id in pendingSaleLocalIds }
                    StockSyncUtils.mergeServerAuthoritativeList(
                        freshHead = freshSales,
                        existing = s.sales,
                        pendingLocalItems = pendingLocalSales,
                        pageSize = StockSyncUtils.DEFAULT_SALES_PAGE_SIZE,
                        idSelector = { it.id }
                    ).sortedByDescending { it.createdAt.orEmpty() }
                } else s.sales
                val mergedPurchases = if (freshPurchases != null) {
                    val pendingLocalPurchases = s.purchases.filter {
                        it.id in pendingPurLocalIds || it.id.startsWith("adj-pur-")
                    }
                    StockSyncUtils.mergeServerAuthoritativeList(
                        freshHead = freshPurchases,
                        existing = s.purchases,
                        pendingLocalItems = pendingLocalPurchases,
                        pageSize = StockSyncUtils.DEFAULT_PURCHASES_PAGE_SIZE,
                        idSelector = { it.id }
                    ).sortedByDescending { it.createdAt.orEmpty() }
                } else s.purchases
                val mergedCustomers = if (freshCustomers != null && !hasPendingPaymentOps) {
                    mergePendingCustomerOps(
                        bizId = bizId,
                        freshCustomers = freshCustomers,
                        existingCustomers = s.customers,
                        pendingOutbox = pendingOutbox
                    )
                } else s.customers
                val mergedSuppliers = if (freshSuppliers != null && !hasPendingSupplierOps) {
                    freshSuppliers.distinctBy { it.id }
                } else s.suppliers
                val mergedExpenses = if (freshExpenses != null) {
                    mergePendingExpenseOps(
                        bizId = bizId,
                        freshExpenses = freshExpenses,
                        existingExpenses = s.expenses,
                        pendingOutbox = pendingOutbox
                    )
                } else s.expenses
                val mergedIncome = if (freshIncome != null && !hasPendingIncomeOps) {
                    freshIncome.distinctBy { it.id }
                } else s.incomeList
                val mergedPayments = if (freshPayments != null && !hasPendingPaymentOps) {
                    freshPayments.distinctBy { it.id }
                } else s.payments
                val mergedRawInvoices = if (freshInvoices != null) {
                    val pendingLocalInvoices = s.invoices.filter { it.id in pendingInvLocalIds }
                    StockSyncUtils.mergeServerAuthoritativeList(
                        freshHead = freshInvoices,
                        existing = s.invoices,
                        pendingLocalItems = pendingLocalInvoices,
                        pageSize = invPageSize,
                        idSelector = { it.id }
                    ).sortedByDescending { it.issuedAt.orEmpty() }
                } else s.invoices
                val mergedInvoices = if (resolvedLogo != null) {
                    mergedRawInvoices.map { inv ->
                        val curInvLogo = inv.businessLogoUrl.orEmpty()
                        if (!curInvLogo.startsWith("data:") && curInvLogo != resolvedLogo) {
                            inv.copy(businessLogoUrl = resolvedLogo)
                        } else inv
                    }
                } else mergedRawInvoices
                val remappedVouchers = s.stockVouchers
                    .map { v ->
                        val resolvedProd = offlineStore.resolveAlias(bizId, v.productId) ?: v.productId
                        if (resolvedProd != v.productId) v.copy(productId = resolvedProd) else v
                    }
                    .filterNot { it.productId in deletedProdIds }
                    .distinctBy { it.id }

                val mergedMembers = (freshMembers ?: s.members).distinctBy { it.id }
                val currentUserId = s.profile?.id.orEmpty()
                val isSuperAdmin = s.profile?.systemRole == "super_admin"
                val isOwner = resolvedBiz != null && resolvedBiz.ownerId.isNotBlank() && resolvedBiz.ownerId == currentUserId
                val currentMember = if (currentUserId.isNotBlank()) mergedMembers.firstOrNull { it.userId == currentUserId } else null
                val resolvedCaps = if (isSuperAdmin || isOwner || currentMember != null) {
                    resolveCapabilities(currentMember, isSuperAdmin || isOwner)
                } else {
                    s.capabilities
                }

                val baseDash = freshSummary ?: s.dashboard
                val enrichedSales = if (resolvedCaps.canViewProfit || resolvedCaps.canViewPurchasePrice) {
                    com.example.core.util.FinanceMetricsHelper.enrichSalesWithProductCosts(
                        sales = mergedSales.distinctBy { it.id },
                        saleItemsBySaleId = quickSaleItemsBySaleId,
                        invoices = mergedInvoices,
                        products = mergedProducts,
                        stockVouchers = remappedVouchers,
                        deletedVoucherIds = s.deletedVoucherIds
                    )
                } else mergedSales.distinctBy { it.id }
                val quickCarrierManualSaleIds = quickSaleItemsBySaleId.entries
                    .filter { (_, items) ->
                        items.any {
                            it.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true) ||
                                it.sku.equals("HN-MANUAL-SALE", ignoreCase = true) ||
                                com.example.core.util.InvoiceSyncUtils.isManualSaleText(it.productName)
                        }
                    }
                    .map { it.key }
                    .toSet()
                val computedAllPurchases = PurchaseMetricsCalculator.computeTotals(
                    purchases = mergedPurchases,
                    stockVouchers = remappedVouchers,
                    stockMovements = mergedMovements,
                    products = mergedProducts,
                    targetDateKey = s.selectedDateKey,
                    deletedVoucherIds = s.deletedVoucherIds,
                    sales = enrichedSales,
                    invoices = mergedInvoices,
                    extraManualSaleIds = quickCarrierManualSaleIds
                ).allTime
                val effectiveCanProfit = baseDash.canViewProfit || resolvedCaps.canViewProfit
                val fallbackTotalProfit = if (baseDash.totalProfit == null && effectiveCanProfit) {
                    enrichedSales.sumOf { com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it) } +
                        mergedIncome.sumOf { it.amount } -
                        mergedExpenses.sumOf { it.amount }
                } else {
                    baseDash.totalProfit
                }
                val nextDash = baseDash.copy(
                    totalPurchases = if (computedAllPurchases > 0.0) computedAllPurchases else baseDash.totalPurchases,
                    canViewProfit = effectiveCanProfit,
                    totalProfit = fallbackTotalProfit
                )

                val mergedInvoicesWithItems = enrichInvoicesWithSaleItems(
                    invoices = mergedInvoices.distinctBy { it.id },
                    saleItemsBySaleId = quickSaleItemsBySaleId,
                    sales = mergedSales,
                    products = mergedProducts,
                    stockMovements = mergedMovements,
                    purchases = mergedPurchases
                )
                val isBnLang = userPrefs.value.languageCode == "bn"
                val alertDiff = if (alertBaselineBizId != bizId) {
                    seedAlertBaseline(
                        bizId = bizId,
                        invoices = mergedInvoicesWithItems,
                        products = mergedProducts,
                        movements = mergedMovements,
                        expenses = mergedExpenses
                    )
                    SyncAlertDiff()
                } else {
                    computeSyncActivityAlerts(
                        bizId = bizId,
                        isBnLang = isBnLang,
                        pendingOutbox = pendingOutbox,
                        existingAlerts = s.activityAlerts,
                        hasFreshInvoices = freshInvoices != null,
                        mergedInvoices = mergedInvoicesWithItems,
                        hasFreshProducts = freshProducts != null,
                        mergedProducts = mergedProducts,
                        hasFreshMovements = freshMovements != null,
                        mergedMovements = mergedMovements,
                        hasFreshExpenses = freshExpenses != null,
                        mergedExpenses = mergedExpenses
                    )
                }
                val newSyncAlerts = alertDiff.alerts
                val newWebSaleForPopup = alertDiff.newWebSale
                val newWebStockForPopup = alertDiff.newWebStock
                val newWebExpenseForPopup = alertDiff.newWebExpense
                val hasAnyNewWebPopup = newWebSaleForPopup != null || newWebStockForPopup != null || newWebExpenseForPopup != null
                val combinedAlerts = if (newSyncAlerts.isNotEmpty()) {
                    (newSyncAlerts + s.activityAlerts).distinctBy { it.id }.take(60)
                } else s.activityAlerts
                val nextUnreadCount = if (newSyncAlerts.isNotEmpty()) {
                    s.unreadActivityCount + newSyncAlerts.size
                } else s.unreadActivityCount

                val updated = s.copy(
                    activeBusiness = resolvedBiz,
                    businesses = if (!hasPendingBizProfile && freshBusinesses != null) freshBusinesses else s.businesses,
                    logoVersion = if (logoChanged || (forceReload && freshBiz != null) || (freshBiz != null && resolvedLogo != null)) s.logoVersion + 1L else s.logoVersion,
                    members = mergedMembers,
                    capabilities = resolvedCaps,
                    products = mergedProducts,
                    stockMovements = mergedMovements,
                    stockVouchers = remappedVouchers,
                    customers = mergedCustomers,
                    suppliers = mergedSuppliers,
                    sales = enrichedSales,
                    purchases = mergedPurchases.distinctBy { it.id },
                    invoices = mergedInvoicesWithItems,
                    expenses = mergedExpenses,
                    incomeList = mergedIncome,
                    payments = mergedPayments,
                    dashboard = nextDash,
                    activityAlerts = combinedAlerts,
                    unreadActivityCount = nextUnreadCount,
                    aiTopPopupInvoice = when {
                        newWebSaleForPopup != null -> newWebSaleForPopup
                        newWebStockForPopup != null || newWebExpenseForPopup != null -> null
                        else -> s.aiTopPopupInvoice
                    },
                    aiTopPopupSource = if (hasAnyNewWebPopup) "web" else s.aiTopPopupSource,
                    aiTopPopupStockVoucher = when {
                        newWebSaleForPopup != null -> null
                        newWebStockForPopup != null -> newWebStockForPopup
                        newWebExpenseForPopup != null -> null
                        else -> s.aiTopPopupStockVoucher
                    },
                    aiTopPopupExpense = when {
                        newWebSaleForPopup != null || newWebStockForPopup != null -> null
                        newWebExpenseForPopup != null -> newWebExpenseForPopup
                        else -> s.aiTopPopupExpense
                    },
                    hasMoreProducts = if (freshProducts != null && !hasPendingProductOps) false else s.hasMoreProducts,
                    hasMoreMovements = if (freshMovements != null && !hasPendingProductOps) {
                        StockSyncUtils.hasMoreFromPage(freshMovements.size, movPageSize)
                    } else s.hasMoreMovements,
                    hasMoreInvoices = if (freshInvoices != null) {
                        StockSyncUtils.hasMoreFromPage(freshInvoices.size, invPageSize)
                    } else s.hasMoreInvoices,
                    error = if (showSyncSpinner && !flushError.isNullOrBlank()) {
                        formatSyncErrorMessage(flushError, isBnLang)
                    } else s.error
                )
                if (freshProducts != null || freshMovements != null || freshSales != null || freshInvoices != null || freshExpenses != null || freshIncome != null) {
                    snapshotToSave = OfflineBusinessSnapshot(
                        businessId = bizId,
                        dashboard = updated.dashboard,
                        customers = updated.customers,
                        suppliers = updated.suppliers,
                        products = updated.products,
                        stockMovements = updated.stockMovements,
                        stockVouchers = updated.stockVouchers,
                        sales = updated.sales,
                        purchases = updated.purchases,
                        invoices = updated.invoices,
                        salesReturns = updated.salesReturns,
                        expenses = updated.expenses,
                        incomeList = updated.incomeList,
                        payments = updated.payments,
                        members = updated.members
                    )
                }
                updated
            }
            snapshotToSave?.let { offlineStore.saveBusinessSnapshot(it) }
            if (freshCashEntries != null) {
                _cashSyncTableMissing.value = false
                mergeCashEntriesFromServer(bizId, freshCashEntries, pendingOutbox)
            }
            if (freshBusinesses != null) {
                val uid = _uiState.value.profile?.id
                if (!uid.isNullOrBlank()) {
                    offlineStore.loadAccountSnapshot(uid)?.let { snap ->
                        offlineStore.saveAccountSnapshot(snap.copy(businesses = freshBusinesses))
                    }
                }
            }
            lastFullPullMs = System.currentTimeMillis()
        } finally {
            if (showSyncSpinner) {
                _uiState.update { it.copy(isSyncingStock = false) }
            }
            fullPullMutex.unlock()
        }
    }

    fun refreshStockAndReports(forceReload: Boolean = false, showSyncSpinner: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            syncStockSilently(forceReload = forceReload)
        }
    }

    suspend fun fetchSaleItemsForSales(saleIds: List<String>): List<SaleItemDto> {
        val bizId = _uiState.value.activeBusiness?.id ?: return emptyList()
        if (saleIds.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching { repo.getSaleItemsBySaleIds(bizId, saleIds) }.getOrDefault(emptyList())
        }
    }

    fun loadMoreProducts() {
        val s = _uiState.value
        val bizId = s.activeBusiness?.id ?: return
        if (s.isLoadingMoreProducts || !s.hasMoreProducts) return
        val offset = s.products.size
        _uiState.update { it.copy(isLoadingMoreProducts = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val page = runCatching {
                    repo.getProductsSecurePaged(
                        businessId = bizId,
                        limit = StockSyncUtils.DEFAULT_PRODUCTS_PAGE_SIZE,
                        offset = offset
                    )
                }.getOrDefault(emptyList())
                val deletedProdIds = offlineStore.getDeletedProductIds(bizId)
                _uiState.update { cur ->
                    val merged = ProductSpecUtils.sortProductsNewestFirst(
                        StockSyncUtils.mergePagedById(
                            existing = cur.products,
                            incoming = page.filterNot { it.id in deletedProdIds },
                            idSelector = { it.id }
                        )
                    )
                    cur.copy(
                        products = merged,
                        hasMoreProducts = StockSyncUtils.hasMoreFromPage(page.size, StockSyncUtils.DEFAULT_PRODUCTS_PAGE_SIZE),
                        isLoadingMoreProducts = false
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoadingMoreProducts = false) }
            }
        }
    }

    fun loadMoreStockMovements() {
        val s = _uiState.value
        val bizId = s.activeBusiness?.id ?: return
        if (s.isLoadingMoreMovements || !s.hasMoreMovements) return
        val offset = s.stockMovements.size
        _uiState.update { it.copy(isLoadingMoreMovements = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val page = runCatching {
                    repo.getStockMovements(
                        businessId = bizId,
                        limit = StockSyncUtils.DEFAULT_MOVEMENTS_PAGE_SIZE,
                        offset = offset
                    )
                }.getOrDefault(emptyList())
                val deletedProdIds = offlineStore.getDeletedProductIds(bizId)
                _uiState.update { cur ->
                    val merged = StockSyncUtils.mergePagedById(
                        existing = cur.stockMovements,
                        incoming = page.filterNot { it.productId in deletedProdIds },
                        idSelector = { it.id }
                    ).sortedByDescending { it.createdAt.orEmpty() }
                    cur.copy(
                        stockMovements = merged,
                        hasMoreMovements = StockSyncUtils.hasMoreFromPage(page.size, StockSyncUtils.DEFAULT_MOVEMENTS_PAGE_SIZE),
                        isLoadingMoreMovements = false
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoadingMoreMovements = false) }
            }
        }
    }

    fun loadMoreInvoices() {
        val s = _uiState.value
        val bizId = s.activeBusiness?.id ?: return
        if (s.isLoadingMoreInvoices || !s.hasMoreInvoices) return
        val offset = s.invoices.size
        _uiState.update { it.copy(isLoadingMoreInvoices = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val page = runCatching {
                    repo.getInvoices(
                        businessId = bizId,
                        limit = StockSyncUtils.DEFAULT_INVOICES_PAGE_SIZE,
                        offset = offset
                    )
                }.getOrDefault(emptyList())
                _uiState.update { cur ->
                    val merged = StockSyncUtils.mergePagedById(
                        existing = cur.invoices,
                        incoming = page,
                        idSelector = { it.id }
                    ).sortedByDescending { it.issuedAt.orEmpty() }
                    cur.copy(
                        invoices = merged,
                        hasMoreInvoices = StockSyncUtils.hasMoreFromPage(page.size, StockSyncUtils.DEFAULT_INVOICES_PAGE_SIZE),
                        isLoadingMoreInvoices = false
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoadingMoreInvoices = false) }
            }
        }
    }

    private suspend fun pullAndCacheBusinessDataSilently(bizId: String, ignorePendingGuard: Boolean = false) {
        // Double check no new offline ops were queued before overwriting local lists (unless user explicitly forces reload)
        if (!ignorePendingGuard && offlineStore.hasPendingOps(bizId)) return

        val cur = _uiState.value
        val isOwnerOrAdmin = cur.profile?.systemRole == "super_admin" ||
            (cur.activeBusiness != null && cur.activeBusiness.ownerId.isNotBlank() && cur.activeBusiness.ownerId == cur.profile?.id)
        val canManagePurchases = cur.capabilities.canManagePurchases || isOwnerOrAdmin
        val movPageSize = StockSyncUtils.DEFAULT_MOVEMENTS_PAGE_SIZE
        val invPageSize = StockSyncUtils.DEFAULT_INVOICES_PAGE_SIZE

        var productsFetchError: String? = null
        // Execute all network fetches concurrently for drastically faster sync & UI responsiveness
        val (
            summary,
            customers,
            suppliers,
            products,
            movements,
            sales,
            purchases,
            invoices,
            returns,
            expenses,
            income,
            payments,
            notifications,
            members,
            freshBusinesses
        ) = coroutineScope {
            val summaryDef = async { repo.getDashboardSummary(bizId).getOrNull() }
            val customersDef = async { runCatching { repo.getCustomers(bizId) }.getOrNull() }
            val suppliersDef = async { runCatching { repo.getSuppliers(bizId) }.getOrNull() }
            val productsDef = async {
                runCatching { repo.getProductsSecure(bizId) }
                    .onFailure {
                        productsFetchError = it.message
                        Log.w("HisabNexaSync", "products fetch failed: ${it.message}")
                    }
                    .getOrNull()
            }
            val movementsDef = async {
                runCatching { repo.getStockMovements(bizId, limit = movPageSize, offset = 0) }
                    .onFailure { Log.w("HisabNexaSync", "stock_movements fetch failed: ${it.message}") }
                    .getOrNull()
            }
            val salesDef = async {
                runCatching { repo.getSales(bizId) }
                    .onFailure { Log.w("HisabNexaSync", "sales fetch failed: ${it.message}") }
                    .getOrNull()
            }
            val purchasesDef = async {
                if (canManagePurchases) {
                    runCatching { repo.getPurchases(bizId) }
                        .onFailure { Log.w("HisabNexaSync", "purchases fetch failed: ${it.message}") }
                        .getOrNull()
                } else null
            }
            val invoicesDef = async {
                runCatching { repo.getInvoices(bizId, limit = invPageSize, offset = 0) }
                    .onFailure { Log.w("HisabNexaSync", "invoices fetch failed: ${it.message}") }
                    .getOrNull()
            }
            val returnsDef = async { runCatching { repo.getSalesReturns(bizId) }.getOrNull() }
            val expensesDef = async { runCatching { repo.getExpenses(bizId) }.getOrNull() }
            val incomeDef = async { runCatching { repo.getIncome(bizId) }.getOrNull() }
            val paymentsDef = async { runCatching { repo.getPayments(bizId) }.getOrNull() }
            val notificationsDef = async { runCatching { repo.getNotifications() }.getOrNull() }
            val membersDef = async { runCatching { repo.getBusinessMembers(bizId) }.getOrNull() }
            val freshBusinessesDef = async {
                runCatching { repo.getAllBusinesses() }
                    .onFailure { Log.w("HisabNexaSync", "businesses fetch failed: ${it.message}") }
                    .getOrNull()
            }

            listOf(
                summaryDef.await(),
                customersDef.await(),
                suppliersDef.await(),
                productsDef.await(),
                movementsDef.await(),
                salesDef.await(),
                purchasesDef.await(),
                invoicesDef.await(),
                returnsDef.await(),
                expensesDef.await(),
                incomeDef.await(),
                paymentsDef.await(),
                notificationsDef.await(),
                membersDef.await(),
                freshBusinessesDef.await()
            )
        }.let { r ->
            @Suppress("UNCHECKED_CAST")
            FetchedBusinessBundle(
                summary = r[0] as DashboardSummaryDto?,
                customers = r[1] as List<CustomerDto>?,
                suppliers = r[2] as List<SupplierDto>?,
                products = r[3] as List<ProductDto>?,
                movements = r[4] as List<StockMovementDto>?,
                sales = r[5] as List<SaleDto>?,
                purchases = r[6] as List<PurchaseDto>?,
                invoices = r[7] as List<InvoiceDto>?,
                returns = r[8] as List<SaleReturnDto>?,
                expenses = r[9] as List<ExpenseDto>?,
                income = r[10] as List<IncomeDto>?,
                payments = r[11] as List<PaymentDto>?,
                notifications = r[12] as List<NotificationDto>?,
                members = r[13] as List<BusinessMemberDto>?,
                freshBusinesses = r[14] as List<BusinessDto>?
            )
        }
        val freshActiveBiz = freshBusinesses?.firstOrNull { it.id == bizId }
        lastFullPullMs = System.currentTimeMillis()

        val canEnrichFullCosts = run {
            val s0 = _uiState.value
            val isOwner0 = (freshActiveBiz ?: s0.activeBusiness)?.let { it.ownerId.isNotBlank() && it.ownerId == s0.profile?.id } == true
            s0.profile?.systemRole == "super_admin" || isOwner0 || s0.capabilities.canViewProfit || s0.capabilities.canViewPurchasePrice
        }
        val fullNameIdsToFetch: List<String> = buildList {
            val invBySaleId = invoices.orEmpty().filter { it.saleId.isNotBlank() }.associateBy { it.saleId }
            val invByNo = invoices.orEmpty().filter { it.invoiceNumber.isNotBlank() }.associateBy { it.invoiceNumber.trim().lowercase() }
            invoices.orEmpty().forEach { inv ->
                if (com.example.core.util.InvoiceSyncUtils.needsProductNameFetch(inv)) add(inv.saleId)
            }
            sales.orEmpty().forEach { sale ->
                val matchedInv = invBySaleId[sale.id] ?: invByNo[sale.invoiceNumber.trim().lowercase()]
                if (com.example.core.util.InvoiceSyncUtils.needsProductNameFetch(matchedInv, sale)) add(sale.id)
            }
        }
        val fullSaleItemsBySaleId: Map<String, List<SaleItemDto>> = run {
            val costIds = if (canEnrichFullCosts && !sales.isNullOrEmpty()) {
                sales.filter { !it.id.startsWith("local-") && (it.costOfGoodsSold == null || it.costOfGoodsSold <= 0.0) }.map { it.id } +
                    sales.asSequence().filter { !it.id.startsWith("local-") }.take(60).map { it.id }
            } else emptyList()
            val idsToFetch = (fullNameIdsToFetch + costIds).filter { it.isNotBlank() && !it.startsWith("local-") }.distinct()
            if (idsToFetch.isNotEmpty()) {
                runCatching { repo.getSaleItemsBySaleIds(bizId, idsToFetch) }
                    .getOrDefault(emptyList())
                    .groupBy { it.saleId }
            } else emptyMap()
        }

        // Guard again right before applying so a concurrent offline mutation is never overwritten
        if (!ignorePendingGuard && offlineStore.hasPendingOps(bizId)) return

        val pendingOutbox = offlineStore.getOutbox(bizId)
        val hasPendingBizProfile = pendingOutbox.any { it.opType == "UPDATE_BUSINESS_PROFILE" }
        val deletedProdIds = offlineStore.getDeletedProductIds(bizId)
        val deletedVouchIds = offlineStore.getDeletedVoucherIds(bizId)
        val resetCutoffMs = offlineStore.getResetCutoffEpochMs(bizId)

        fun isAfterResetCutoff(isoOrDate: String?, id: String): Boolean {
            if (resetCutoffMs <= 0L) return true
            if (id.startsWith("adj-")) return true
            val parsedMs = DateUtils.parseIsoDate(isoOrDate)?.time
                ?: if (!isoOrDate.isNullOrBlank()) DateUtils.dateKeyToMillis(isoOrDate.take(10)) else 0L
            return parsedMs > resetCutoffMs
        }

        // Only replace fields that succeeded from network; preserve existing cache for any failed call
        var snapshotToSave: OfflineBusinessSnapshot? = null
        _uiState.update { s ->
            val allowedFreshBiz = if (!hasPendingBizProfile) freshActiveBiz else null
            val resolvedBiz = allowedFreshBiz ?: s.activeBusiness
            val prevLogo = s.activeBusiness?.logoUrl.orEmpty()
            val nextLogo = resolvedBiz?.logoUrl.orEmpty()
            val logoChanged = allowedFreshBiz != null && nextLogo != prevLogo
            val resolvedLogo = nextLogo.takeIf { it.isNotBlank() }
            val pendingSaleLocalIds = pendingOutbox
                .filter { it.opType == "CREATE_SALE" && it.localId.isNotBlank() }
                .map { it.localId }
                .toSet()
            val pendingInvLocalIds = pendingOutbox
                .filter { it.opType == "CREATE_SALE" && it.secondaryLocalId.isNotBlank() }
                .map { it.secondaryLocalId }
                .toSet()
            val pendingPurLocalIds = pendingOutbox
                .filter { it.opType == "CREATE_PURCHASE" && it.localId.isNotBlank() }
                .map { it.localId }
                .toSet()
            val hasPendingStockMvOps = !ignorePendingGuard && pendingOutbox.any {
                it.opType == "ADJUST_STOCK" || it.opType == "CREATE_SALE" || it.opType == "CREATE_PURCHASE"
            }

            val mergedRawInvoices = if (invoices != null) {
                val pendingLocalInvoices = s.invoices.filter {
                    it.id in pendingInvLocalIds || it.id.startsWith("adj-")
                }
                StockSyncUtils.mergeServerAuthoritativeList(
                    freshHead = invoices.filter { isAfterResetCutoff(it.issuedAt, it.id) },
                    existing = s.invoices.filter { isAfterResetCutoff(it.issuedAt, it.id) },
                    pendingLocalItems = pendingLocalInvoices,
                    pageSize = invPageSize,
                    idSelector = { it.id }
                ).sortedByDescending { it.issuedAt.orEmpty() }
            } else s.invoices
            val mergedInvoices = if (resolvedLogo != null) {
                mergedRawInvoices.map { inv ->
                    val curInvLogo = inv.businessLogoUrl.orEmpty()
                    if (!curInvLogo.startsWith("data:") && curInvLogo != resolvedLogo) {
                        inv.copy(businessLogoUrl = resolvedLogo)
                    } else inv
                }
            } else mergedRawInvoices
            val finalProducts = mergePendingProductOps(
                bizId = bizId,
                freshProducts = products ?: s.products,
                existingProducts = s.products,
                pendingOutbox = pendingOutbox,
                deletedProdIds = deletedProdIds
            )
            val finalMovements = if (movements != null) {
                val localPendingMvs = if (hasPendingStockMvOps) {
                    s.stockMovements.filter {
                        it.id.startsWith("local-mv-") && it.productId !in deletedProdIds
                    }
                } else emptyList()
                StockSyncUtils.mergeServerAuthoritativeList(
                    freshHead = movements.filter { it.productId !in deletedProdIds && isAfterResetCutoff(it.createdAt, it.id) },
                    existing = s.stockMovements.filter { it.productId !in deletedProdIds && isAfterResetCutoff(it.createdAt, it.id) },
                    pendingLocalItems = localPendingMvs,
                    pageSize = movPageSize,
                    idSelector = { it.id }
                ).sortedByDescending { it.createdAt.orEmpty() }
            } else {
                s.stockMovements.filterNot { it.productId in deletedProdIds }.distinctBy { it.id }
            }
            val finalVouchers = s.stockVouchers
                .map { v ->
                    val resolvedProd = offlineStore.resolveAlias(bizId, v.productId) ?: v.productId
                    if (resolvedProd != v.productId) v.copy(productId = resolvedProd) else v
                }
                .filterNot { it.id in deletedVouchIds || it.productId in deletedProdIds }
                .distinctBy { it.id }
            val finalPurchases = if (purchases != null) {
                val pendingLocalPurchases = s.purchases.filter {
                    it.id in pendingPurLocalIds || it.id.startsWith("adj-")
                }
                StockSyncUtils.mergeServerAuthoritativeList(
                    freshHead = purchases.filter { isAfterResetCutoff(it.createdAt, it.id) },
                    existing = s.purchases.filter { isAfterResetCutoff(it.createdAt, it.id) },
                    pendingLocalItems = pendingLocalPurchases,
                    pageSize = StockSyncUtils.DEFAULT_PURCHASES_PAGE_SIZE,
                    idSelector = { it.id }
                ).sortedByDescending { it.createdAt.orEmpty() }
            } else s.purchases.distinctBy { it.id }
            val finalSales = if (sales != null) {
                val pendingLocalSales = s.sales.filter {
                    it.id in pendingSaleLocalIds || it.id.startsWith("adj-")
                }
                StockSyncUtils.mergeServerAuthoritativeList(
                    freshHead = sales.filter { isAfterResetCutoff(it.createdAt, it.id) },
                    existing = s.sales.filter { isAfterResetCutoff(it.createdAt, it.id) },
                    pendingLocalItems = pendingLocalSales,
                    pageSize = StockSyncUtils.DEFAULT_SALES_PAGE_SIZE,
                    idSelector = { it.id }
                ).sortedByDescending { it.createdAt.orEmpty() }
            } else s.sales.distinctBy { it.id }
            val mergedMembers = (members ?: s.members).distinctBy { it.id }
            val currentUserId = s.profile?.id.orEmpty()
            val isSuperAdmin = s.profile?.systemRole == "super_admin"
            val isOwner = resolvedBiz != null && resolvedBiz.ownerId.isNotBlank() && resolvedBiz.ownerId == currentUserId
            val currentMember = if (currentUserId.isNotBlank()) mergedMembers.firstOrNull { it.userId == currentUserId } else null
            val resolvedCaps = if (isSuperAdmin || isOwner || currentMember != null) {
                resolveCapabilities(currentMember, isSuperAdmin || isOwner)
            } else {
                s.capabilities
            }
            val enrichedFinalSales = if (resolvedCaps.canViewProfit || resolvedCaps.canViewPurchasePrice) {
                com.example.core.util.FinanceMetricsHelper.enrichSalesWithProductCosts(
                    sales = finalSales,
                    saleItemsBySaleId = fullSaleItemsBySaleId,
                    invoices = mergedInvoices,
                    products = finalProducts,
                    stockVouchers = finalVouchers,
                    deletedVoucherIds = deletedVouchIds
                )
            } else finalSales
            val fullCarrierManualSaleIds = fullSaleItemsBySaleId.entries
                .filter { (_, items) ->
                    items.any {
                        it.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true) ||
                            it.sku.equals("HN-MANUAL-SALE", ignoreCase = true) ||
                            com.example.core.util.InvoiceSyncUtils.isManualSaleText(it.productName)
                    }
                }
                .map { it.key }
                .toSet()
            val computedAllPurchases = PurchaseMetricsCalculator.computeTotals(
                purchases = finalPurchases,
                stockVouchers = finalVouchers,
                stockMovements = finalMovements,
                products = finalProducts,
                targetDateKey = s.selectedDateKey,
                deletedVoucherIds = deletedVouchIds,
                sales = enrichedFinalSales,
                invoices = mergedInvoices,
                extraManualSaleIds = fullCarrierManualSaleIds
            ).allTime
            val baseDash = summary ?: s.dashboard
            val effectiveCanProfit = baseDash.canViewProfit || resolvedCaps.canViewProfit
            val pendingLocalExpenses = s.expenses.filter { it.id.startsWith("adj-") }
            val rawFreshExpenses = (expenses ?: s.expenses).filter { isAfterResetCutoff(it.createdAt ?: it.expenseDate, it.id) }
            val finalExpensesList = (pendingLocalExpenses + mergePendingExpenseOps(
                bizId = bizId,
                freshExpenses = rawFreshExpenses,
                existingExpenses = s.expenses.filter { isAfterResetCutoff(it.createdAt ?: it.expenseDate, it.id) },
                pendingOutbox = pendingOutbox
            )).distinctBy { it.id }
            val pendingLocalIncome = s.incomeList.filter { it.id.startsWith("adj-") }
            val finalIncomeList = (pendingLocalIncome + (income ?: s.incomeList).filter {
                isAfterResetCutoff(it.createdAt ?: it.incomeDate, it.id)
            }).distinctBy { it.id }
            val fallbackTotalProfit = if (baseDash.totalProfit == null && effectiveCanProfit) {
                enrichedFinalSales.sumOf { com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it) } +
                    finalIncomeList.sumOf { it.amount } -
                    finalExpensesList.sumOf { it.amount }
            } else {
                baseDash.totalProfit
            }
            val resolvedDash = baseDash.copy(
                totalPurchases = if (computedAllPurchases > 0.0) computedAllPurchases else baseDash.totalPurchases,
                canViewProfit = effectiveCanProfit,
                totalProfit = fallbackTotalProfit
            )
            val enrichedFinalInvoices = enrichInvoicesWithSaleItems(
                invoices = mergedInvoices.distinctBy { it.id },
                saleItemsBySaleId = fullSaleItemsBySaleId,
                sales = finalSales,
                products = finalProducts,
                stockMovements = finalMovements,
                purchases = finalPurchases
            )
            val resolvedFinalExpenses = finalExpensesList
            val isBnLang = userPrefs.value.languageCode == "bn"
            val switchedBizForAlerts = alertBaselineBizId != bizId
            val alertDiff = if (switchedBizForAlerts) {
                seedAlertBaseline(
                    bizId = bizId,
                    invoices = enrichedFinalInvoices,
                    products = finalProducts,
                    movements = finalMovements,
                    expenses = resolvedFinalExpenses
                )
                SyncAlertDiff()
            } else {
                computeSyncActivityAlerts(
                    bizId = bizId,
                    isBnLang = isBnLang,
                    pendingOutbox = pendingOutbox,
                    existingAlerts = s.activityAlerts,
                    hasFreshInvoices = invoices != null,
                    mergedInvoices = enrichedFinalInvoices,
                    hasFreshProducts = products != null,
                    mergedProducts = finalProducts,
                    hasFreshMovements = movements != null,
                    mergedMovements = finalMovements,
                    hasFreshExpenses = expenses != null,
                    mergedExpenses = resolvedFinalExpenses
                )
            }
            val newSyncAlerts = alertDiff.alerts
            val newWebSaleForPopup = alertDiff.newWebSale
            val newWebStockForPopup = alertDiff.newWebStock
            val newWebExpenseForPopup = alertDiff.newWebExpense
            val hasAnyNewWebPopup = newWebSaleForPopup != null || newWebStockForPopup != null || newWebExpenseForPopup != null
            val combinedAlerts = when {
                switchedBizForAlerts -> emptyList()
                newSyncAlerts.isNotEmpty() -> (newSyncAlerts + s.activityAlerts).distinctBy { it.id }.take(60)
                else -> s.activityAlerts
            }
            val nextUnreadCount = when {
                switchedBizForAlerts -> 0
                newSyncAlerts.isNotEmpty() -> s.unreadActivityCount + newSyncAlerts.size
                else -> s.unreadActivityCount
            }
            val updated = s.copy(
                activeBusiness = resolvedBiz,
                businesses = if (!hasPendingBizProfile && freshBusinesses != null) freshBusinesses else s.businesses,
                logoVersion = if (logoChanged || (ignorePendingGuard && allowedFreshBiz != null)) s.logoVersion + 1L else s.logoVersion,
                capabilities = resolvedCaps,
                dashboard = resolvedDash,
                customers = mergePendingCustomerOps(
                    bizId = bizId,
                    freshCustomers = (customers ?: s.customers).filter { isAfterResetCutoff(it.createdAt, it.id) },
                    existingCustomers = s.customers.filter { isAfterResetCutoff(it.createdAt, it.id) },
                    pendingOutbox = pendingOutbox
                ),
                suppliers = (suppliers ?: s.suppliers).filter { isAfterResetCutoff(it.createdAt, it.id) }.distinctBy { it.id },
                products = finalProducts,
                stockMovements = finalMovements,
                stockVouchers = finalVouchers,
                deletedVoucherIds = deletedVouchIds,
                sales = enrichedFinalSales,
                purchases = finalPurchases,
                invoices = enrichedFinalInvoices,
                salesReturns = (returns ?: s.salesReturns).filter { isAfterResetCutoff(it.createdAt, it.id) }.distinctBy { it.id },
                expenses = resolvedFinalExpenses,
                activityAlerts = combinedAlerts,
                unreadActivityCount = nextUnreadCount,
                aiTopPopupInvoice = when {
                    switchedBizForAlerts -> null
                    newWebSaleForPopup != null -> newWebSaleForPopup
                    newWebStockForPopup != null || newWebExpenseForPopup != null -> null
                    else -> s.aiTopPopupInvoice
                },
                aiTopPopupSource = if (hasAnyNewWebPopup) "web" else s.aiTopPopupSource,
                aiTopPopupStockVoucher = when {
                    switchedBizForAlerts -> null
                    newWebSaleForPopup != null -> null
                    newWebStockForPopup != null -> newWebStockForPopup
                    newWebExpenseForPopup != null -> null
                    else -> s.aiTopPopupStockVoucher
                },
                aiTopPopupExpense = when {
                    switchedBizForAlerts -> null
                    newWebSaleForPopup != null || newWebStockForPopup != null -> null
                    newWebExpenseForPopup != null -> newWebExpenseForPopup
                    else -> s.aiTopPopupExpense
                },
                incomeList = finalIncomeList,
                payments = (payments ?: s.payments).filter { isAfterResetCutoff(it.createdAt, it.id) }.distinctBy { it.id },
                notifications = (notifications ?: s.notifications).distinctBy { it.id },
                members = mergedMembers,
                hasMoreProducts = false,
                hasMoreMovements = if (movements != null) {
                    StockSyncUtils.hasMoreFromPage(movements.size, movPageSize)
                } else s.hasMoreMovements,
                hasMoreInvoices = if (invoices != null) {
                    StockSyncUtils.hasMoreFromPage(invoices.size, invPageSize)
                } else s.hasMoreInvoices,
                error = if (ignorePendingGuard && products == null && !productsFetchError.isNullOrBlank()) {
                    val isTransientFetchErr = repo.isTransientSyncMessage(productsFetchError)
                    if (isTransientFetchErr && s.products.isNotEmpty()) {
                        s.error
                    } else {
                        formatSyncErrorMessage(productsFetchError!!, userPrefs.value.languageCode == "bn")
                    }
                } else if (products != null && isTransientSyncBanner(s.error)) {
                    null
                } else s.error
            )
            snapshotToSave = OfflineBusinessSnapshot(
                businessId = bizId,
                dashboard = updated.dashboard,
                customers = updated.customers,
                suppliers = updated.suppliers,
                products = updated.products,
                stockMovements = updated.stockMovements,
                stockVouchers = updated.stockVouchers,
                sales = updated.sales,
                purchases = updated.purchases,
                invoices = updated.invoices,
                salesReturns = updated.salesReturns,
                expenses = updated.expenses,
                incomeList = updated.incomeList,
                payments = updated.payments,
                members = updated.members
            )
            updated
        }
        snapshotToSave?.let { offlineStore.saveBusinessSnapshot(it) }
        if (products == null && !productsFetchError.isNullOrBlank() && repo.isTransientSyncMessage(productsFetchError)) {
            scheduleAutoRetrySync(bizId, pullAfterFlush = true)
        }
        if (freshBusinesses != null) {
            val uid = _uiState.value.profile?.id
            if (!uid.isNullOrBlank()) {
                offlineStore.loadAccountSnapshot(uid)?.let { snap ->
                    offlineStore.saveAccountSnapshot(snap.copy(businesses = freshBusinesses))
                }
            }
        }
    }

    fun refreshAllBusinessData(forceReload: Boolean = true, showSyncSpinner: Boolean = false) {
        val bizId = _uiState.value.activeBusiness?.id
        val isSuperAdmin = _uiState.value.profile?.systemRole == "super_admin"
        viewModelScope.launch(Dispatchers.IO) {
            if (bizId != null) {
                if (!fullPullMutex.tryLock()) {
                    if (!forceReload) return@launch
                    fullPullMutex.lock()
                }
                if (showSyncSpinner) {
                    _uiState.update { it.copy(isSyncingStock = true) }
                }
                try {
                    repo.ensureValidSession()
                    val flushReport = syncEngine.flushOutboxWithReport(bizId)
                    if (flushReport.hadTransientError) {
                        scheduleAutoRetrySync(bizId, pullAfterFlush = true)
                    } else if (flushReport.isEmpty) {
                        autoRetryAttempt = 0
                        syncRetryJob?.cancel()
                        syncRetryJob = null
                    }
                    if (flushReport.isEmpty || forceReload) {
                        runCatching { repo.reconcileBusinessStock(bizId) }
                        pullAndCacheBusinessDataSilently(bizId, ignorePendingGuard = forceReload)
                    }
                    if (showSyncSpinner && !flushReport.hadTransientError && !flushReport.lastError.isNullOrBlank()) {
                        val isBn = userPrefs.value.languageCode == "bn"
                        _uiState.update { it.copy(error = formatSyncErrorMessage(flushReport.lastError, isBn)) }
                    }
                } finally {
                    if (showSyncSpinner) {
                        _uiState.update { it.copy(isSyncingStock = false) }
                    }
                    fullPullMutex.unlock()
                }
            }
            refreshSubscriptionData()
            if (isSuperAdmin) {
                refreshSuperAdminData()
            }
        }
    }

    fun refreshSubscriptionData() {
        viewModelScope.launch(Dispatchers.IO) {
            val reqs = runCatching { repo.getSubscriptionRequests() }.getOrDefault(emptyList())
            val hist = runCatching { repo.getSubscriptionHistory() }.getOrDefault(emptyList())
            _uiState.update { it.copy(subscriptionRequests = reqs, subscriptionHistory = hist) }
        }
    }

    fun refreshSuperAdminData() {
        viewModelScope.launch(Dispatchers.IO) {
            val reqs = runCatching { repo.getSubscriptionRequests() }.getOrDefault(emptyList())
            val profiles = runCatching { repo.getAllProfiles() }.getOrDefault(emptyList())
            val businesses = runCatching { repo.getAllBusinesses() }.getOrDefault(emptyList())
            val logs = runCatching { repo.getAuditLogs() }.getOrDefault(emptyList())
            val metrics = runCatching { repo.getAdminClientMetrics() }.getOrDefault(emptyMap())
            val notifs = runCatching { repo.getAllNotificationsAdmin() }.getOrDefault(emptyList())
            val apkRelease = runCatching { repo.loadActiveApkRelease() }.getOrNull()
            _uiState.update {
                it.copy(
                    subscriptionRequests = reqs,
                    adminProfiles = profiles,
                    adminBusinesses = businesses,
                    adminAuditLogs = logs,
                    adminClientMetrics = metrics,
                    adminNotifications = notifs,
                    activeApkRelease = apkRelease
                )
            }
        }
    }

    // Theme & Language Preferences (gated by salesman permissions)
    fun toggleDarkMode(enabled: Boolean) {
        if (!_uiState.value.capabilities.canChangeTheme) return
        viewModelScope.launch { prefs.setDarkMode(enabled) }
    }
    fun setAccentPreset(preset: AccentPreset) {
        if (!_uiState.value.capabilities.canChangeTheme) return
        viewModelScope.launch { prefs.setAccentPreset(preset) }
    }
    fun setHomeCardShape(shape: com.example.ui.theme.HomeCardShape) {
        if (!_uiState.value.capabilities.canChangeTheme) return
        viewModelScope.launch { prefs.setHomeCardShape(shape) }
    }
    fun setDefaultInvoiceThermal(thermal: Boolean) {
        viewModelScope.launch { prefs.setDefaultInvoiceThermal(thermal) }
    }
    fun setDefaultInvoiceFormat(format: com.example.ui.theme.InvoicePaperFormat) {
        viewModelScope.launch { prefs.setDefaultInvoiceFormat(format) }
    }
    fun setLanguage(code: String) {
        if (!_uiState.value.capabilities.canChangeLanguage) return
        viewModelScope.launch { prefs.setLanguage(code) }
    }
    fun setVoiceGender(gender: String) = viewModelScope.launch { prefs.setVoiceGender(gender) }

    /**
     * Pulls the latest business profile (including Web-updated logo_url) and staff permissions immediately.
     */
    fun refreshBusinessProfileAndMembersSilently() {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val pendingOutbox = offlineStore.getOutbox(bizId)
            val hasPendingBizProfile = pendingOutbox.any { it.opType == "UPDATE_BUSINESS_PROFILE" }
            val freshBusinesses = runCatching { repo.getAllBusinesses() }.getOrNull()
            val freshMembers = runCatching { repo.getBusinessMembers(bizId) }.getOrNull()
            if (freshBusinesses == null && freshMembers == null) return@launch
            var updatedLogoUrl: String? = null
            _uiState.update { s ->
                val freshBiz = if (!hasPendingBizProfile) freshBusinesses?.firstOrNull { it.id == bizId } else null
                val resolvedBiz = freshBiz ?: s.activeBusiness
                val prevLogo = s.activeBusiness?.logoUrl.orEmpty()
                val nextLogo = resolvedBiz?.logoUrl.orEmpty()
                val logoChanged = freshBiz != null && nextLogo != prevLogo
                if (freshBiz != null && nextLogo.isNotBlank()) updatedLogoUrl = nextLogo
                val mergedMembers = (freshMembers ?: s.members).distinctBy { it.id }
                val currentUserId = s.profile?.id.orEmpty()
                val isSuperAdmin = s.profile?.systemRole == "super_admin"
                val isOwner = resolvedBiz != null && resolvedBiz.ownerId.isNotBlank() && resolvedBiz.ownerId == currentUserId
                val currentMember = if (currentUserId.isNotBlank()) mergedMembers.firstOrNull { it.userId == currentUserId } else null
                val resolvedCaps = if (isSuperAdmin || isOwner || currentMember != null) {
                    resolveCapabilities(currentMember, isSuperAdmin || isOwner)
                } else s.capabilities
                val updatedInvoices = if (logoChanged && nextLogo.isNotBlank()) {
                    s.invoices.map { inv ->
                        if (!inv.businessLogoUrl.orEmpty().startsWith("data:")) inv.copy(businessLogoUrl = nextLogo) else inv
                    }
                } else s.invoices
                s.copy(
                    activeBusiness = resolvedBiz,
                    businesses = if (!hasPendingBizProfile && freshBusinesses != null) freshBusinesses else s.businesses,
                    invoices = updatedInvoices,
                    members = mergedMembers,
                    capabilities = resolvedCaps,
                    logoVersion = if (logoChanged || (freshBiz != null && nextLogo.isNotBlank())) s.logoVersion + 1L else s.logoVersion
                )
            }
            if (freshBusinesses != null) {
                val uid = _uiState.value.profile?.id.orEmpty()
                if (uid.isNotBlank()) {
                    offlineStore.loadAccountSnapshot(uid)?.let { snap ->
                        offlineStore.saveAccountSnapshot(snap.copy(businesses = freshBusinesses))
                    }
                    syncSavedAccountLogo(uid, _uiState.value.activeBusiness?.name.orEmpty(), updatedLogoUrl)
                }
            }
        }
    }

    private suspend fun syncSavedAccountLogo(uid: String, shopName: String, logoUrl: String?) {
        if (uid.isBlank()) return
        val existing = prefs.current().savedAccounts.firstOrNull { it.userId == uid } ?: return
        val nextLogo = logoUrl?.takeIf { it.isNotBlank() } ?: return
        if (existing.shopLogoUrl != nextLogo || (shopName.isNotBlank() && existing.shopName != shopName)) {
            prefs.upsertSavedAccount(
                existing.copy(
                    shopName = shopName.ifBlank { existing.shopName },
                    shopLogoUrl = nextLogo,
                    lastUsedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun loadCustomerLedgers(businessId: String, customer: CustomerDto): List<LedgerEntryDto> {
        val resolvedId = offlineStore.resolveAlias(businessId, customer.id) ?: customer.id
        if (!resolvedId.startsWith("local-")) {
            val remote = runCatching { repo.getCustomerLedgers(businessId, resolvedId) }.getOrNull()
            if (remote != null) return remote
        }
        // Offline local ledger fallback constructed from local sales & payments
        val state = _uiState.value
        val saleEntries = state.sales
            .filter { it.customerId == customer.id || it.customerId == resolvedId }
            .map { sale ->
                LedgerEntryDto(
                    id = "led-${sale.id}",
                    businessId = businessId,
                    customerId = customer.id,
                    entryType = "sale",
                    referenceNo = sale.invoiceNumber,
                    debitAmount = sale.grandTotal,
                    creditAmount = sale.paidAmount,
                    balanceAfter = sale.dueAmount,
                    note = "Sale Invoice ${sale.invoiceNumber}",
                    createdAt = sale.createdAt
                )
            }
        val payEntries = state.payments
            .filter { it.partyType == "customer" && (it.customerId == customer.id || it.customerId == resolvedId) }
            .map { pay ->
                LedgerEntryDto(
                    id = "led-${pay.id}",
                    businessId = businessId,
                    customerId = customer.id,
                    entryType = "payment",
                    referenceNo = pay.receiptNumber,
                    debitAmount = 0.0,
                    creditAmount = pay.amount,
                    balanceAfter = customer.currentDue,
                    note = pay.referenceNote.ifBlank { "Due collection" },
                    createdAt = pay.createdAt
                )
            }
        return (saleEntries + payEntries).sortedByDescending { it.createdAt.orEmpty() }
    }

    data class CustomerPurchaseHistory(
        val sales: List<SaleDto> = emptyList(),
        val invoices: List<InvoiceDto> = emptyList(),
        val ledgers: List<LedgerEntryDto> = emptyList(),
        val totalSold: Double = 0.0,
        val totalPaid: Double = 0.0,
        val totalDue: Double = 0.0
    )

    private fun customerMatchesSaleOrInvoice(
        customer: CustomerDto,
        resolvedCustId: String,
        recordCustomerId: String?,
        recordName: String,
        recordPhone: String
    ): Boolean {
        if (!recordCustomerId.isNullOrBlank()) {
            if (recordCustomerId == customer.id || recordCustomerId == resolvedCustId) return true
        }
        val custPhoneNorm = if (customer.phone.isNotBlank()) PhoneUtils.normalize(customer.phone) else ""
        val recPhoneNorm = if (recordPhone.isNotBlank()) PhoneUtils.normalize(recordPhone) else ""
        if (custPhoneNorm.isNotBlank() && recPhoneNorm.isNotBlank() && custPhoneNorm == recPhoneNorm) {
            return true
        }
        val custName = customer.name.trim()
        val recName = recordName.trim()
        if (custName.isNotBlank() && !isWalkInCustomerName(custName) &&
            recName.isNotBlank() && !isWalkInCustomerName(recName) &&
            recName.equals(custName, ignoreCase = true)
        ) {
            return true
        }
        return false
    }

    private fun buildSynthesizedInvoiceFromSale(
        sale: SaleDto,
        saleItems: List<SaleItemDto>,
        business: BusinessDto?,
        products: List<ProductDto>
    ): InvoiceDto {
        val productUnitById = products.associateBy({ it.id }, { it.unit })
        val productUnitByName = products.associateBy({ it.name.trim().lowercase() }, { it.unit })
        val lines = if (saleItems.isNotEmpty()) {
            saleItems.map { item ->
                val resolvedUnit = productUnitById[item.productId]
                    ?: productUnitByName[item.productName.trim().lowercase()]
                    ?: "Pcs"
                InvoiceLineItemDto(
                    productName = item.productName.ifBlank { "Item" },
                    quantity = item.quantity,
                    unit = resolvedUnit,
                    unitPrice = item.unitPrice,
                    discount = item.discountAmount,
                    lineTotal = item.lineTotal
                )
            }
        } else {
            val fallbackName = com.example.core.util.InvoiceSyncUtils.resolveLineProductName(
                rawName = "",
                saleNotes = sale.notes,
                invoiceNumber = sale.invoiceNumber,
                saleDateKey = DateUtils.localDateKey(sale.createdAt),
                fallbackLabel = if (userPrefs.value.languageCode == "bn") {
                    "বিক্রয় বিল (${sale.invoiceNumber.ifBlank { "বিক্রয়" }})"
                } else {
                    "Sale (${sale.invoiceNumber.ifBlank { "Invoice" }})"
                }
            )
            listOf(
                InvoiceLineItemDto(
                    productName = fallbackName,
                    quantity = 1.0,
                    unit = "Pcs",
                    unitPrice = sale.grandTotal,
                    discount = 0.0,
                    lineTotal = sale.grandTotal
                )
            )
        }
        return InvoiceDto(
            id = "syn-inv-${sale.id}",
            businessId = sale.businessId.ifBlank { business?.id.orEmpty() },
            saleId = sale.id,
            invoiceNumber = sale.invoiceNumber.ifBlank { "SALE-${sale.id.take(6).uppercase()}" },
            businessName = business?.name.orEmpty().ifBlank { strings().brandShort },
            businessAddress = business?.address.orEmpty(),
            businessPhone = business?.phone.orEmpty(),
            businessLogoUrl = business?.logoUrl,
            customerName = sale.customerName,
            customerPhone = sale.customerPhone,
            itemsSnapshot = lines,
            subtotal = if (sale.subtotal > 0.0) sale.subtotal else sale.grandTotal,
            discountTotal = sale.overallDiscount,
            vatAmount = sale.vatAmount,
            grandTotal = sale.grandTotal,
            paidAmount = sale.paidAmount,
            dueAmount = sale.dueAmount,
            paymentMethod = sale.paymentMethod,
            issuedAt = sale.createdAt
        )
    }

    private fun mergeCustomerInvoicesAndSales(
        customer: CustomerDto,
        resolvedCustId: String,
        sales: List<SaleDto>,
        invoices: List<InvoiceDto>,
        saleItemsBySaleId: Map<String, List<SaleItemDto>>,
        business: BusinessDto?,
        products: List<ProductDto>
    ): Pair<List<SaleDto>, List<InvoiceDto>> {
        val uniqueSalesByKey = LinkedHashMap<String, SaleDto>()
        sales.forEach { sale ->
            val key = sale.id.ifBlank { sale.invoiceNumber }
            if (key.isNotBlank() && !uniqueSalesByKey.containsKey(key)) {
                uniqueSalesByKey[key] = sale
            }
        }
        val mergedSales = uniqueSalesByKey.values.sortedByDescending { it.createdAt.orEmpty() }
        val matchedSaleIds = mergedSales.map { it.id }.filter { it.isNotBlank() }.toSet()
        val matchedInvNos = mergedSales.map { it.invoiceNumber.trim().uppercase() }.filter { it.isNotBlank() }.toSet()

        val productUnitById = products.associateBy({ it.id }, { it.unit })
        val productUnitByName = products.associateBy({ it.name.trim().lowercase() }, { it.unit })

        val invoiceByKey = LinkedHashMap<String, InvoiceDto>()
        invoices.forEach { inv ->
            val key = inv.invoiceNumber.trim().uppercase().ifBlank { inv.saleId.ifBlank { inv.id } }
            val matches = inv.saleId in matchedSaleIds ||
                inv.invoiceNumber.trim().uppercase() in matchedInvNos ||
                customerMatchesSaleOrInvoice(customer, resolvedCustId, null, inv.customerName, inv.customerPhone)
            if (matches && key.isNotBlank() && !invoiceByKey.containsKey(key)) {
                val enriched = if (inv.itemsSnapshot.isEmpty()) {
                    val items = saleItemsBySaleId[inv.saleId].orEmpty()
                    if (items.isNotEmpty()) {
                        inv.copy(
                            itemsSnapshot = items.map { item ->
                                val resolvedUnit = productUnitById[item.productId]
                                    ?: productUnitByName[item.productName.trim().lowercase()]
                                    ?: "Pcs"
                                InvoiceLineItemDto(
                                    productName = item.productName.ifBlank { "Item" },
                                    quantity = item.quantity,
                                    unit = resolvedUnit,
                                    unitPrice = item.unitPrice,
                                    discount = item.discountAmount,
                                    lineTotal = item.lineTotal
                                )
                            }
                        )
                    } else inv
                } else inv
                invoiceByKey[key] = enriched
            }
        }

        // Synthesize invoices for any matched sales that do not have an invoice row
        val existingSaleIdsInInv = invoiceByKey.values.map { it.saleId }.filter { it.isNotBlank() }.toSet()
        val existingInvNosInInv = invoiceByKey.values.map { it.invoiceNumber.trim().uppercase() }.filter { it.isNotBlank() }.toSet()
        mergedSales.forEach { sale ->
            val invNoKey = sale.invoiceNumber.trim().uppercase()
            val alreadyPresent = (sale.id.isNotBlank() && sale.id in existingSaleIdsInInv) ||
                (invNoKey.isNotBlank() && invNoKey in existingInvNosInInv)
            if (!alreadyPresent) {
                val key = invNoKey.ifBlank { sale.id }
                invoiceByKey[key] = buildSynthesizedInvoiceFromSale(
                    sale = sale,
                    saleItems = saleItemsBySaleId[sale.id].orEmpty(),
                    business = business,
                    products = products
                )
            }
        }

        val finalInvoices = invoiceByKey.values.sortedByDescending { it.issuedAt.orEmpty() }
        return mergedSales to finalInvoices
    }

    fun resolveLocalCustomerHistory(customer: CustomerDto): CustomerPurchaseHistory {
        val state = _uiState.value
        val bizId = state.activeBusiness?.id.orEmpty()
        val resolvedId = if (bizId.isNotBlank()) offlineStore.resolveAlias(bizId, customer.id) ?: customer.id else customer.id
        val localSales = state.sales.filter { sale ->
            customerMatchesSaleOrInvoice(customer, resolvedId, sale.customerId, sale.customerName, sale.customerPhone)
        }
        val (mergedSales, mergedInvoices) = mergeCustomerInvoicesAndSales(
            customer = customer,
            resolvedCustId = resolvedId,
            sales = localSales,
            invoices = state.invoices,
            saleItemsBySaleId = emptyMap(),
            business = state.activeBusiness,
            products = state.products
        )
        val totalSold = mergedInvoices.sumOf { it.grandTotal }
        val totalPaid = mergedInvoices.sumOf { it.paidAmount }
        return CustomerPurchaseHistory(
            sales = mergedSales,
            invoices = mergedInvoices,
            totalSold = totalSold,
            totalPaid = totalPaid,
            totalDue = customer.currentDue
        )
    }

    suspend fun loadCustomerHistory(businessId: String, customer: CustomerDto): CustomerPurchaseHistory {
        val state = _uiState.value
        val resolvedId = offlineStore.resolveAlias(businessId, customer.id) ?: customer.id
        val isRealRemoteCust = !resolvedId.startsWith("local-")
        val custName = customer.name.trim()
        val shouldQueryByName = custName.isNotBlank() && !isWalkInCustomerName(custName)

        val localSales = state.sales.filter { sale ->
            customerMatchesSaleOrInvoice(customer, resolvedId, sale.customerId, sale.customerName, sale.customerPhone)
        }

        val (ledgers, remoteSalesById, remoteSalesByName, remoteInvByName, fallbackRemoteInvoices) = coroutineScope {
            val ledDef = async { loadCustomerLedgers(businessId, customer) }
            val salesByIdDef = async {
                if (isRealRemoteCust) runCatching { repo.getSalesByCustomer(businessId, resolvedId) }.getOrNull().orEmpty()
                else emptyList()
            }
            val salesByNameDef = async {
                if (shouldQueryByName) runCatching { repo.getSalesByCustomerName(businessId, custName) }.getOrNull().orEmpty()
                else emptyList()
            }
            val invByNameDef = async {
                if (shouldQueryByName) runCatching { repo.getInvoicesByCustomerName(businessId, custName) }.getOrNull().orEmpty()
                else emptyList()
            }
            val allInvDef = async {
                if (customer.phone.isNotBlank() && (state.hasMoreInvoices || state.invoices.isEmpty())) {
                    runCatching { repo.getInvoices(businessId, limit = 500, offset = 0) }.getOrNull().orEmpty()
                } else emptyList()
            }
            data class RawFetch(
                val ledgers: List<LedgerEntryDto>,
                val salesById: List<SaleDto>,
                val salesByName: List<SaleDto>,
                val invByName: List<InvoiceDto>,
                val allInv: List<InvoiceDto>
            )
            RawFetch(ledDef.await(), salesByIdDef.await(), salesByNameDef.await(), invByNameDef.await(), allInvDef.await())
        }

        val allSalesPool = (remoteSalesById + remoteSalesByName + localSales).distinctBy { it.id.ifBlank { it.invoiceNumber } }
        val allMatchedSaleIds = allSalesPool.map { it.id }.filter { it.isNotBlank() }.distinct()
        val remoteSaleIds = allMatchedSaleIds.filter { !it.startsWith("local-") }

        val (remoteInvBySaleIds, remoteSaleItems) = coroutineScope {
            val invDef = async {
                if (remoteSaleIds.isNotEmpty()) runCatching { repo.getInvoicesBySaleIds(businessId, remoteSaleIds) }.getOrNull().orEmpty()
                else emptyList()
            }
            val itemsDef = async {
                if (remoteSaleIds.isNotEmpty()) runCatching { repo.getSaleItemsBySaleIds(businessId, remoteSaleIds) }.getOrNull().orEmpty()
                else emptyList()
            }
            invDef.await() to itemsDef.await()
        }

        val saleItemsBySaleId = remoteSaleItems.groupBy { it.saleId }
        val combinedInvoices = (remoteInvBySaleIds + remoteInvByName + fallbackRemoteInvoices + state.invoices)
            .distinctBy { it.invoiceNumber.trim().uppercase().ifBlank { it.id } }

        val (mergedSales, mergedInvoices) = mergeCustomerInvoicesAndSales(
            customer = customer,
            resolvedCustId = resolvedId,
            sales = allSalesPool,
            invoices = combinedInvoices,
            saleItemsBySaleId = saleItemsBySaleId,
            business = state.activeBusiness,
            products = state.products
        )

        return CustomerPurchaseHistory(
            sales = mergedSales,
            invoices = mergedInvoices,
            ledgers = ledgers,
            totalSold = mergedInvoices.sumOf { it.grandTotal },
            totalPaid = mergedInvoices.sumOf { it.paidAmount },
            totalDue = customer.currentDue
        )
    }


    // Customer & Supplier CRUD (Offline-First + Silent Background Sync)
    fun addCustomer(name: String, phone: String, address: String, openingDue: Double) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val trimmedName = name.trim()
        if (trimmedName.isBlank()) return
        val localId = "local-cust-${UUID.randomUUID()}"
        val newCustomer = CustomerDto(
            id = localId,
            businessId = bizId,
            name = trimmedName,
            phone = phone.trim(),
            address = address.trim(),
            openingBalance = openingDue,
            currentDue = openingDue,
            createdAt = nowUtcIso()
        )
        recomputeAndPersistSnapshot { s ->
            s.copy(
                customers = (s.customers + newCustomer).sortedBy { it.name.lowercase() },
                message = strings().msgCustomerSaved
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_CUSTOMER",
                    localId = localId,
                    name = trimmedName,
                    phone = phone.trim(),
                    address = address.trim(),
                    amount = openingDue
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun addManualCustomerDue(
        existingCustomer: CustomerDto?,
        newName: String,
        newPhone: String,
        newAddress: String,
        dueAmount: Double,
        note: String
    ) {
        if (!dueAmount.isFinite() || dueAmount <= 0.0) return
        val cleanDue = CurrencyFormatter.round2(dueAmount)
        val bizId = _uiState.value.activeBusiness?.id ?: return
        if (existingCustomer == null) {
            if (newName.isBlank()) {
                showError(strings().customerNameRequired)
                return
            }
            addCustomer(newName, newPhone, newAddress, cleanDue)
            return
        }
        val resolvedId = offlineStore.resolveAlias(bizId, existingCustomer.id) ?: existingCustomer.id
        val cleanNote = note.trim()
        recomputeAndPersistSnapshot { s ->
            val updatedCustomers = s.customers.map { c ->
                if (c.id == existingCustomer.id || c.id == resolvedId) {
                    val combinedNote = if (cleanNote.isBlank()) c.notes else if (c.notes.isBlank()) cleanNote else "${c.notes}\n$cleanNote"
                    c.copy(currentDue = CurrencyFormatter.round2(c.currentDue + cleanDue), notes = combinedNote)
                } else c
            }
            s.copy(
                customers = updatedCustomers,
                message = strings().msgDueAdded
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "ADD_CUSTOMER_DUE",
                    targetId = resolvedId,
                    amount = cleanDue,
                    note = cleanNote
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    private fun hasVariantTokenMismatch(a: String, b: String): Boolean {
        val variantTokens = setOf(
            "pro", "max", "plus", "ultra", "mini", "lite", "fe", "se", "5g", "4g",
            "air", "note", "edge", "fold", "flip", "gt", "neo", "cover", "case",
            "glass", "charger", "cable", "adapter", "earphone", "buds", "watch"
        )
        val tokA = a.lowercase().split(Regex("[\\s\\-_/+()]+")).filter { it.isNotBlank() }.toSet()
        val tokB = b.lowercase().split(Regex("[\\s\\-_/+()]+")).filter { it.isNotBlank() }.toSet()
        val diffVariants = ((tokA - tokB) + (tokB - tokA)).filter { it in variantTokens || it.all(Char::isDigit) }
        return diffVariants.isNotEmpty()
    }

    private fun matchCatalogProduct(
        products: List<ProductDto>,
        productId: String?,
        productName: String?
    ): ProductDto? {
        val eligible = products.filter { it.sku != HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU }
        val pName = productName?.trim().orEmpty()
        if (pName.isNotBlank()) {
            eligible.firstOrNull { it.name.equals(pName, true) }?.let { return it }
        }
        val byId = productId?.takeIf { it.isNotBlank() }?.let { id ->
            eligible.firstOrNull { it.id == id }
        }
        if (byId != null && (pName.isBlank() || !hasVariantTokenMismatch(byId.name, pName))) {
            return byId
        }
        if (pName.length < 4) return null
        return eligible.firstOrNull {
            !hasVariantTokenMismatch(it.name, pName) &&
                (it.name.contains(pName, true) || (it.name.length >= 4 && pName.contains(it.name, true)))
        }
    }

    fun submitFullManualSale(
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
        saleDateKey: String = _uiState.value.selectedDateKey
    ): InvoiceDto? {
        val state = _uiState.value
        val activeBiz = state.activeBusiness ?: return null
        val bizId = activeBiz.id
        val cleanName = productName.trim()
        val qty = quantity.coerceAtLeast(1).toDouble()
        val unitCost = CurrencyFormatter.round2(purchasePrice.coerceAtLeast(0.0))
        val unitSell = CurrencyFormatter.round2(sellingPrice.coerceAtLeast(0.0))
        if (cleanName.isBlank() || unitSell <= 0.0) return null

        val cleanCat = category.ifBlank { "Mobile" }
        val includeRamRom = ProductSpecUtils.isRamRomCategory(cleanCat, cleanName)
        val joinedImeis = imeis.map { it.trim() }.filter { it.isNotBlank() }.joinToString(", ")
        val formattedLineName = ProductSpecUtils.formatLineNameWithSpecs(
            baseName = cleanName,
            color = color.trim(),
            ram = ram.trim(),
            rom = rom.trim(),
            includeRamRom = includeRamRom,
            imei = joinedImeis
        )
        val encodedDesc = ProductSpecUtils.encodeDescription(
            brand = com.example.core.util.ElectronicsCatalog.inferBrandFromProductName(cleanName, ""),
            model = "",
            color = color.trim(),
            ram = ram.trim(),
            rom = rom.trim(),
            details = "Manual Sale Entry",
            date = saleDateKey,
            imei = joinedImeis,
            colorStock = if (color.isNotBlank()) mapOf(color.trim() to quantity.coerceAtLeast(1)) else emptyMap(),
            includeRamRom = includeRamRom
        )

        val subtotal = CurrencyFormatter.round2(qty * unitSell)
        val totalCost = CurrencyFormatter.round2(qty * unitCost)
        val safeDiscount = CurrencyFormatter.round2(discountAmount.coerceIn(0.0, subtotal))
        val safeVatPct = vatPercent.coerceAtLeast(0.0)
        val taxable = (subtotal - safeDiscount).coerceAtLeast(0.0)
        val vatAmount = CurrencyFormatter.round2(taxable * (safeVatPct / 100.0))
        val grandTotal = CurrencyFormatter.round2(taxable + vatAmount)
        val safePaid = paidAmount.takeIf { it.isFinite() }?.coerceIn(0.0, grandTotal) ?: grandTotal
        val dueAmount = CurrencyFormatter.round2((grandTotal - safePaid).coerceAtLeast(0.0))
        val totalProfit = CurrencyFormatter.round2(grandTotal - totalCost)
        val saleDateIso = DateUtils.toSaleTimestampOrNullIfToday(saleDateKey) ?: nowUtcIso()

        val customerRes = resolveOrPrepareCustomerForSale(
            bizId = bizId,
            selectedCustomer = customer,
            inputName = customerName,
            inputPhone = customerPhone,
            existingCustomers = state.customers
        )
        val shouldCreateNewCustomer = customerRes.shouldCreateNew
        val newLocalCustId = customerRes.newLocalCustId
        val resolvedCustId = customerRes.resolvedCustId
        val resolvedCustName = customerRes.displayName
        val resolvedCustPhone = customerRes.displayPhone

        val dateStamp = SimpleDateFormat("yyMMdd", Locale.US).format(Date())
        val refSuffix = UUID.randomUUID().toString().replace("-", "").take(5).uppercase()
        val invNo = "HN-$dateStamp-$refSuffix"
        val purNo = "PUR-$dateStamp-$refSuffix"
        val sku = "MS-$dateStamp-$refSuffix"
        val barcode = System.currentTimeMillis().toString().takeLast(12)
        val qrCode = "HN-MS-$refSuffix"

        val localProdId = "local-prod-${UUID.randomUUID()}"
        val localPurId = "local-pur-${UUID.randomUUID()}"
        val localSaleId = "local-sale-${UUID.randomUUID()}"
        val localInvoiceId = "local-inv-${UUID.randomUUID()}"

        val localProduct = ProductDto(
            id = localProdId,
            businessId = bizId,
            categoryName = cleanCat,
            name = cleanName,
            description = encodedDesc,
            sku = sku,
            barcode = barcode,
            qrCode = qrCode,
            purchasePrice = unitCost,
            sellingPrice = unitSell,
            stockQuantity = 0.0,
            unit = "Pcs",
            minStock = 0.0,
            status = "active",
            canViewPurchasePrice = state.capabilities.canViewPurchasePrice || unitCost > 0.0,
            createdAt = saleDateIso
        )

        val localPurchase = PurchaseDto(
            id = localPurId,
            businessId = bizId,
            supplierName = "Manual Sale Stock",
            purchaseNumber = purNo,
            subtotal = totalCost,
            discountAmount = 0.0,
            grandTotal = totalCost,
            paidAmount = totalCost,
            dueAmount = 0.0,
            paymentMethod = paymentMethod,
            status = "completed",
            createdAt = saleDateIso
        )

        val localVoucher = StockEntryVoucherDto(
            id = "stk-v-${UUID.randomUUID()}",
            voucherNumber = "STK-$dateStamp-$refSuffix",
            businessId = bizId,
            productId = localProdId,
            productName = formattedLineName,
            categoryName = cleanCat,
            unit = "Pcs",
            entryType = "purchase",
            quantity = qty,
            unitPurchasePrice = unitCost,
            unitSellingPrice = unitSell,
            totalCostValue = totalCost,
            totalSellingValue = grandTotal,
            supplierOrSource = "Manual Sale ($invNo)",
            note = encodedDesc,
            createdAt = saleDateIso
        )

        val localPurchaseMv = StockMovementDto(
            id = "local-mv-${UUID.randomUUID()}",
            businessId = bizId,
            productId = localProdId,
            movementType = "purchase",
            quantityDelta = qty,
            stockAfter = qty,
            note = "Manual Sale Purchase $purNo | $formattedLineName",
            createdAt = saleDateIso
        )

        val localSaleMv = StockMovementDto(
            id = "local-mv-${UUID.randomUUID()}",
            businessId = bizId,
            productId = localProdId,
            movementType = "sale",
            quantityDelta = -qty,
            stockAfter = 0.0,
            note = "Manual Sale Invoice $invNo | $formattedLineName",
            createdAt = saleDateIso
        )

        val localSale = SaleDto(
            id = localSaleId,
            businessId = bizId,
            customerId = resolvedCustId,
            customerName = resolvedCustName,
            customerPhone = resolvedCustPhone,
            invoiceNumber = invNo,
            subtotal = subtotal,
            overallDiscount = safeDiscount,
            vatAmount = vatAmount,
            grandTotal = grandTotal,
            paidAmount = safePaid,
            dueAmount = dueAmount,
            costOfGoodsSold = if (state.capabilities.canViewProfit) totalCost else null,
            totalProfit = if (state.capabilities.canViewProfit) totalProfit else null,
            paymentMethod = paymentMethod,
            status = "completed",
            createdAt = saleDateIso
        )

        val localInvoice = InvoiceDto(
            id = localInvoiceId,
            businessId = bizId,
            saleId = localSaleId,
            invoiceNumber = invNo,
            businessName = activeBiz.name,
            businessAddress = activeBiz.address,
            businessPhone = activeBiz.phone,
            businessLogoUrl = activeBiz.logoUrl,
            customerName = resolvedCustName,
            customerPhone = resolvedCustPhone,
            itemsSnapshot = listOf(
                InvoiceLineItemDto(
                    productName = formattedLineName,
                    quantity = qty,
                    unit = "Pcs",
                    unitPrice = unitSell,
                    discount = 0.0,
                    lineTotal = subtotal
                )
            ),
            subtotal = subtotal,
            discountTotal = safeDiscount,
            vatAmount = vatAmount,
            grandTotal = grandTotal,
            paidAmount = safePaid,
            dueAmount = dueAmount,
            paymentMethod = paymentMethod,
            issuedAt = saleDateIso
        )

        val alertTitle = "ম্যানুয়াল বিক্রি সম্পন্ন • $invNo"
        val alertMessage = buildSaleAlertSummary(localInvoice, true) +
            (if (totalCost > 0.0) " • ক্রয়: ${CurrencyFormatter.bdtLocalized(totalCost, "bn")}" else "")

        recomputeAndPersistSnapshot { s ->
            val updatedCustomers = when {
                shouldCreateNewCustomer && newLocalCustId != null -> {
                    val createdCust = CustomerDto(
                        id = newLocalCustId,
                        businessId = bizId,
                        name = resolvedCustName,
                        phone = resolvedCustPhone,
                        address = "",
                        openingBalance = 0.0,
                        currentDue = dueAmount,
                        createdAt = saleDateIso
                    )
                    (s.customers + createdCust).sortedBy { it.name.lowercase() }
                }
                resolvedCustId != null && (dueAmount > 0.0 || resolvedCustPhone.isNotBlank()) -> {
                    s.customers.map { c ->
                        if (c.id == customerRes.matchedCustomer?.id || c.id == resolvedCustId) {
                            c.copy(
                                currentDue = c.currentDue + dueAmount,
                                phone = c.phone.ifBlank { resolvedCustPhone }
                            )
                        } else c
                    }
                }
                else -> s.customers
            }

            val newPayments = if (safePaid > 0.0) {
                listOf(
                    PaymentDto(
                        id = "local-pay-${UUID.randomUUID()}",
                        businessId = bizId,
                        partyType = "customer",
                        customerId = resolvedCustId,
                        partyName = resolvedCustName,
                        direction = "in",
                        amount = safePaid,
                        paymentMethod = paymentMethod,
                        receiptNumber = "RCP-$invNo",
                        referenceNote = "Manual sale payment • $formattedLineName",
                        createdAt = saleDateIso
                    )
                ) + s.payments
            } else s.payments

            alertedInvoiceNumbers.add(invNo)
            val appAlert = ActivityAlertItem(
                id = "app-manual-sale-$localInvoiceId",
                type = "sale",
                source = "app",
                title = alertTitle,
                subtitle = alertMessage,
                amountText = CurrencyFormatter.bdtLocalized(grandTotal, "bn"),
                timestampIso = saleDateIso,
                isRead = false,
                invoice = localInvoice
            )
            s.copy(
                products = ProductSpecUtils.sortProductsNewestFirst(listOf(localProduct) + s.products),
                purchases = listOf(localPurchase) + s.purchases,
                stockVouchers = listOf(localVoucher) + s.stockVouchers,
                stockMovements = listOf(localSaleMv, localPurchaseMv) + s.stockMovements,
                customers = updatedCustomers,
                sales = listOf(localSale) + s.sales,
                invoices = listOf(localInvoice) + s.invoices,
                payments = newPayments,
                lastCompletedInvoice = localInvoice,
                aiTopPopupInvoice = localInvoice,
                aiTopPopupSource = "app",
                aiTopPopupStockVoucher = null,
                activityAlerts = (listOf(appAlert) + s.activityAlerts).distinctBy { it.id }.take(60),
                unreadActivityCount = s.unreadActivityCount + 1,
                message = if (userPrefs.value.languageCode == "bn") "ম্যানুয়াল বিক্রি, ক্রয় ভাউচার ও ক্যাশ আপডেট হয়েছে!" else "Manual sale, purchase voucher & cash updated!"
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val currentUid = state.profile?.id?.ifBlank { prefs.current().userId } ?: prefs.current().userId
            if (shouldCreateNewCustomer && newLocalCustId != null) {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "CREATE_CUSTOMER",
                        localId = newLocalCustId,
                        name = resolvedCustName,
                        phone = resolvedCustPhone,
                        address = "",
                        amount = 0.0,
                        note = "auto_from_manual_sale"
                    )
                )
            }
            // 1. Create product record in Supabase with net 0 initial qty so purchase adds +qty and sale deducts -qty
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_PRODUCT",
                    localId = localProdId,
                    name = cleanName,
                    category = cleanCat,
                    sku = sku,
                    barcode = barcode,
                    qrCode = qrCode,
                    purchasePrice = unitCost,
                    sellingPrice = unitSell,
                    quantity = 0.0,
                    unit = "Pcs",
                    minStock = 0.0,
                    description = encodedDesc,
                    dateStr = saleDateKey,
                    saleDateIso = saleDateIso
                )
            )
            // 2. Create real Purchase Voucher on Supabase (+qty, paidAmount = totalCost to avoid bogus supplier due)
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_PURCHASE",
                    localId = localPurId,
                    referenceNo = purNo,
                    partyName = "Manual Sale Stock",
                    partyPhone = "",
                    purchaseItems = listOf(
                        PendingPurchaseItemPayload(
                            productId = localProdId,
                            quantity = qty,
                            purchasePrice = unitCost
                        )
                    ),
                    discount = 0.0,
                    paidAmount = totalCost,
                    paymentMethod = paymentMethod,
                    note = "Manual Sale Purchase $invNo | $formattedLineName"
                )
            )
            // 3. Create real Sale & Invoice Voucher on Supabase (-qty back to 0)
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_SALE",
                    localId = localSaleId,
                    secondaryLocalId = localInvoiceId,
                    referenceNo = invNo,
                    customerId = resolvedCustId,
                    partyName = resolvedCustName,
                    partyPhone = resolvedCustPhone,
                    saleItems = listOf(
                        PendingSaleItemPayload(
                            productId = localProdId,
                            customName = formattedLineName,
                            quantity = qty,
                            unitPrice = unitSell,
                            purchasePrice = unitCost,
                            discountAmount = 0.0
                        )
                    ),
                    discount = safeDiscount,
                    vatPercent = safeVatPct,
                    paidAmount = safePaid,
                    paymentMethod = paymentMethod,
                    note = "Manual Sale | $formattedLineName",
                    saleDateIso = saleDateIso
                )
            )
            // 4. Push notification to Supabase so the Web App also receives it immediately
            if (currentUid.isNotBlank()) {
                runCatching {
                    repo.insertBusinessNotification(
                        businessId = bizId,
                        userId = currentUid,
                        type = "sale",
                        title = alertTitle,
                        message = alertMessage
                    )
                }
            }
            triggerSilentBackgroundSync()
        }
        return localInvoice
    }

    fun addManualSaleWithItems(
        items: List<ManualSaleLineInput>,
        paidAmount: Double,
        customer: CustomerDto?,
        newCustomerName: String,
        newCustomerPhone: String,
        paymentMethod: String,
        note: String = "",
        saleDateKey: String = _uiState.value.selectedDateKey,
        fromAi: Boolean = false
    ): InvoiceDto? {
        val state = _uiState.value
        val activeBiz = state.activeBusiness ?: return null
        val bizId = activeBiz.id

        data class ResolvedLine(
            val matchedProduct: ProductDto?,
            val resolvedProductId: String,
            val productName: String,
            val unit: String,
            val quantity: Double,
            val unitPrice: Double,
            val purchasePrice: Double,
            val lineTotal: Double
        )

        val resolvedLines = items.mapNotNull { input ->
            val qty = input.quantity
            val price = CurrencyFormatter.round2(input.unitPrice)
            if (qty <= 0.0 || price < 0.0) return@mapNotNull null
            val matched = matchCatalogProduct(state.products, input.productId, input.productName)
            val resolvedPid = matched?.let { offlineStore.resolveAlias(bizId, it.id) ?: it.id }.orEmpty()
            val label = input.productName.trim().ifBlank { matched?.name ?: strings().manualSaleDefaultItem }
            val unit = matched?.unit?.ifBlank { input.unit } ?: input.unit.ifBlank { "Pcs" }
            val effectiveCost = if (input.purchasePrice.isFinite() && input.purchasePrice > 0.0) {
                CurrencyFormatter.round2(input.purchasePrice)
            } else {
                (matched?.purchasePrice ?: 0.0).coerceAtLeast(0.0)
            }
            val lineTotal = CurrencyFormatter.round2(qty * price)
            ResolvedLine(
                matchedProduct = matched,
                resolvedProductId = resolvedPid,
                productName = label,
                unit = unit,
                quantity = qty,
                unitPrice = price,
                purchasePrice = effectiveCost,
                lineTotal = lineTotal
            )
        }
        if (resolvedLines.isEmpty()) return null

        val grandTotal = CurrencyFormatter.round2(resolvedLines.sumOf { it.lineTotal }).coerceAtLeast(0.0)
        if (!grandTotal.isFinite() || grandTotal <= 0.0) return null

        val safePaidInput = paidAmount.takeIf { it.isFinite() } ?: 0.0
        val safePaid = safePaidInput.coerceIn(0.0, grandTotal)
        val dueAmount = CurrencyFormatter.round2((grandTotal - safePaid).coerceAtLeast(0.0))
        val saleDateIso = DateUtils.toSaleTimestampOrNullIfToday(saleDateKey) ?: nowUtcIso()

        val customerRes = resolveOrPrepareCustomerForSale(
            bizId = bizId,
            selectedCustomer = customer,
            inputName = newCustomerName,
            inputPhone = newCustomerPhone,
            existingCustomers = state.customers
        )
        val shouldCreateNewCustomer = customerRes.shouldCreateNew
        val newLocalCustId = customerRes.newLocalCustId
        val resolvedCustId = customerRes.resolvedCustId
        val resolvedName = customerRes.displayName
        val resolvedPhone = customerRes.displayPhone

        val cogs = CurrencyFormatter.round2(resolvedLines.sumOf { it.quantity * it.purchasePrice })
        val totalProfit = CurrencyFormatter.round2(grandTotal - cogs)

        val localSaleId = "local-sale-${UUID.randomUUID()}"
        val localInvoiceId = "local-inv-${UUID.randomUUID()}"
        val dateStamp = SimpleDateFormat("yyMMdd", Locale.US).format(Date())
        val invSuffix = UUID.randomUUID().toString().replace("-", "").take(5).uppercase()
        val invNo = "HN-$dateStamp-$invSuffix"

        val localSale = SaleDto(
            id = localSaleId,
            businessId = bizId,
            customerId = resolvedCustId,
            customerName = resolvedName,
            customerPhone = resolvedPhone,
            invoiceNumber = invNo,
            subtotal = grandTotal,
            overallDiscount = 0.0,
            vatAmount = 0.0,
            grandTotal = grandTotal,
            paidAmount = safePaid,
            dueAmount = dueAmount,
            costOfGoodsSold = if (state.capabilities.canViewProfit) cogs else null,
            totalProfit = if (state.capabilities.canViewProfit) totalProfit else null,
            paymentMethod = paymentMethod,
            status = "completed",
            createdAt = saleDateIso
        )

        val localInvoice = InvoiceDto(
            id = localInvoiceId,
            businessId = bizId,
            saleId = localSaleId,
            invoiceNumber = invNo,
            businessName = activeBiz.name,
            businessAddress = activeBiz.address,
            businessPhone = activeBiz.phone,
            businessLogoUrl = activeBiz.logoUrl,
            customerName = resolvedName,
            customerPhone = resolvedPhone,
            itemsSnapshot = resolvedLines.map { line ->
                InvoiceLineItemDto(
                    productName = line.productName,
                    quantity = line.quantity,
                    unit = line.unit,
                    unitPrice = line.unitPrice,
                    discount = 0.0,
                    lineTotal = line.lineTotal
                )
            },
            subtotal = grandTotal,
            discountTotal = 0.0,
            vatAmount = 0.0,
            grandTotal = grandTotal,
            paidAmount = safePaid,
            dueAmount = dueAmount,
            paymentMethod = paymentMethod,
            issuedAt = saleDateIso
        )

        val qtyDeductedByProdId = mutableMapOf<String, Double>()
        resolvedLines.forEach { line ->
            if (line.matchedProduct != null && line.resolvedProductId.isNotBlank()) {
                qtyDeductedByProdId[line.resolvedProductId] =
                    (qtyDeductedByProdId[line.resolvedProductId] ?: 0.0) + line.quantity
            }
        }

        val summaryLabel = resolvedLines.joinToString(", ") { it.productName }
            .ifBlank { note.trim().ifBlank { strings().manualSaleDefaultItem } }

        recomputeAndPersistSnapshot { s ->
            val newMovements = mutableListOf<StockMovementDto>()
            val updatedProducts = s.products.map { p ->
                val pRes = offlineStore.resolveAlias(bizId, p.id) ?: p.id
                val ded = qtyDeductedByProdId[pRes] ?: qtyDeductedByProdId[p.id] ?: 0.0
                if (ded > 0.0) {
                    val after = (p.stockQuantity - ded).coerceAtLeast(0.0)
                    newMovements.add(
                        StockMovementDto(
                            id = "local-mv-${UUID.randomUUID()}",
                            businessId = bizId,
                            productId = pRes,
                            movementType = "sale",
                            quantityDelta = -ded,
                            stockAfter = after,
                            note = "Invoice $invNo",
                            createdAt = saleDateIso
                        )
                    )
                    p.copy(stockQuantity = after)
                } else p
            }

            val updatedCustomers = when {
                shouldCreateNewCustomer && newLocalCustId != null -> {
                    val createdCust = CustomerDto(
                        id = newLocalCustId,
                        businessId = bizId,
                        name = resolvedName,
                        phone = resolvedPhone,
                        address = "",
                        openingBalance = 0.0,
                        currentDue = dueAmount,
                        createdAt = saleDateIso
                    )
                    (s.customers + createdCust).sortedBy { it.name.lowercase() }
                }
                resolvedCustId != null && (dueAmount > 0.0 || resolvedPhone.isNotBlank()) -> {
                    s.customers.map { c ->
                        if (c.id == customerRes.matchedCustomer?.id || c.id == resolvedCustId) {
                            c.copy(
                                currentDue = c.currentDue + dueAmount,
                                phone = c.phone.ifBlank { resolvedPhone }
                            )
                        } else c
                    }
                }
                else -> s.customers
            }

            val newPayments = if (safePaid > 0.0) {
                listOf(
                    PaymentDto(
                        id = "local-pay-${UUID.randomUUID()}",
                        businessId = bizId,
                        partyType = "customer",
                        customerId = resolvedCustId,
                        partyName = resolvedName,
                        direction = "in",
                        amount = safePaid,
                        paymentMethod = paymentMethod,
                        receiptNumber = "RCP-$invNo",
                        referenceNote = if (fromAi) "Voice sale payment" else summaryLabel,
                        createdAt = saleDateIso
                    )
                ) + s.payments
            } else s.payments

            alertedInvoiceNumbers.add(invNo)
            val appSaleAlert = ActivityAlertItem(
                id = "app-sale-$localInvoiceId",
                type = "sale",
                source = "app",
                title = "বিক্রি সম্পন্ন • $invNo",
                subtitle = buildSaleAlertSummary(localInvoice, true),
                amountText = CurrencyFormatter.bdtLocalized(localInvoice.grandTotal, "bn"),
                timestampIso = saleDateIso,
                isRead = false,
                invoice = localInvoice
            )
            s.copy(
                products = updatedProducts,
                customers = updatedCustomers,
                sales = listOf(localSale) + s.sales,
                invoices = listOf(localInvoice) + s.invoices,
                stockMovements = newMovements + s.stockMovements,
                payments = newPayments,
                lastCompletedInvoice = localInvoice,
                aiTopPopupInvoice = localInvoice,
                aiTopPopupSource = "app",
                aiTopPopupStockVoucher = null,
                activityAlerts = (listOf(appSaleAlert) + s.activityAlerts).distinctBy { it.id }.take(60),
                unreadActivityCount = s.unreadActivityCount + 1,
                message = if (qtyDeductedByProdId.isNotEmpty()) strings().saleCompletedSuccess else strings().msgManualSaleSaved
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            if (shouldCreateNewCustomer && newLocalCustId != null) {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "CREATE_CUSTOMER",
                        localId = newLocalCustId,
                        name = resolvedName,
                        phone = resolvedPhone,
                        address = "",
                        amount = 0.0,
                        note = "auto_from_sale"
                    )
                )
            }
            if (resolvedLines.size == 1 && resolvedLines.first().matchedProduct == null && resolvedLines.first().quantity == 1.0) {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "CREATE_MANUAL_SALE",
                        localId = localSaleId,
                        secondaryLocalId = localInvoiceId,
                        referenceNo = invNo,
                        customerId = resolvedCustId,
                        partyName = resolvedName,
                        partyPhone = resolvedPhone,
                        amount = grandTotal,
                        purchasePrice = resolvedLines.first().purchasePrice,
                        discount = 0.0,
                        paidAmount = safePaid,
                        paymentMethod = paymentMethod,
                        note = resolvedLines.first().productName,
                        saleDateIso = saleDateIso
                    )
                )
            } else {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "CREATE_SALE",
                        localId = localSaleId,
                        secondaryLocalId = localInvoiceId,
                        referenceNo = invNo,
                        customerId = resolvedCustId,
                        partyName = resolvedName,
                        partyPhone = resolvedPhone,
                        saleItems = resolvedLines.map { line ->
                            PendingSaleItemPayload(
                                productId = line.resolvedProductId,
                                customName = line.productName,
                                quantity = line.quantity,
                                unitPrice = line.unitPrice,
                                purchasePrice = line.purchasePrice,
                                discountAmount = 0.0
                            )
                        },
                        discount = 0.0,
                        vatPercent = 0.0,
                        paidAmount = safePaid,
                        paymentMethod = paymentMethod,
                        note = note,
                        saleDateIso = saleDateIso
                    )
                )
            }
            triggerSilentBackgroundSync()
        }
        return localInvoice
    }

    fun addManualSale(
        saleAmount: Double,
        paidAmount: Double,
        customer: CustomerDto?,
        newCustomerName: String,
        newCustomerPhone: String,
        paymentMethod: String,
        note: String,
        saleDateKey: String = _uiState.value.selectedDateKey,
        fromAi: Boolean = false
    ) {
        val state = _uiState.value
        val activeBiz = state.activeBusiness ?: return
        val bizId = activeBiz.id
        val grandTotal = (saleAmount.takeIf { it.isFinite() } ?: 0.0).coerceAtLeast(0.0)
        if (grandTotal <= 0.0) return

        val safePaid = (paidAmount.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, grandTotal)
        val dueAmount = CurrencyFormatter.round2((grandTotal - safePaid).coerceAtLeast(0.0))
        val saleDateIso = DateUtils.toSaleTimestampOrNullIfToday(saleDateKey) ?: nowUtcIso()

        val customerRes = resolveOrPrepareCustomerForSale(
            bizId = bizId,
            selectedCustomer = customer,
            inputName = newCustomerName,
            inputPhone = newCustomerPhone,
            existingCustomers = state.customers
        )
        val shouldCreateNewCustomer = customerRes.shouldCreateNew
        val newLocalCustId = customerRes.newLocalCustId
        val resolvedCustId = customerRes.resolvedCustId
        val resolvedName = customerRes.displayName
        val resolvedPhone = customerRes.displayPhone

        val localSaleId = "local-sale-${UUID.randomUUID()}"
        val localInvoiceId = "local-inv-${UUID.randomUUID()}"
        val dateStamp = SimpleDateFormat("yyMMdd", Locale.US).format(Date())
        val invSuffix = UUID.randomUUID().toString().replace("-", "").take(5).uppercase()
        val invNo = "HN-$dateStamp-$invSuffix"
        val lineLabel = note.trim().ifBlank { strings().manualSaleDefaultItem }

        val localSale = SaleDto(
            id = localSaleId,
            businessId = bizId,
            customerId = resolvedCustId,
            customerName = resolvedName,
            customerPhone = resolvedPhone,
            invoiceNumber = invNo,
            subtotal = grandTotal,
            overallDiscount = 0.0,
            vatAmount = 0.0,
            grandTotal = grandTotal,
            paidAmount = safePaid,
            dueAmount = dueAmount,
            costOfGoodsSold = if (state.capabilities.canViewProfit) 0.0 else null,
            totalProfit = if (state.capabilities.canViewProfit) grandTotal else null,
            paymentMethod = paymentMethod,
            status = "completed",
            createdAt = saleDateIso
        )

        val localInvoice = InvoiceDto(
            id = localInvoiceId,
            businessId = bizId,
            saleId = localSaleId,
            invoiceNumber = invNo,
            businessName = activeBiz.name,
            businessAddress = activeBiz.address,
            businessPhone = activeBiz.phone,
            businessLogoUrl = activeBiz.logoUrl,
            customerName = resolvedName,
            customerPhone = resolvedPhone,
            itemsSnapshot = listOf(
                InvoiceLineItemDto(
                    productName = lineLabel,
                    quantity = 1.0,
                    unit = "Pcs",
                    unitPrice = grandTotal,
                    discount = 0.0,
                    lineTotal = grandTotal
                )
            ),
            subtotal = grandTotal,
            discountTotal = 0.0,
            vatAmount = 0.0,
            grandTotal = grandTotal,
            paidAmount = safePaid,
            dueAmount = dueAmount,
            paymentMethod = paymentMethod,
            issuedAt = saleDateIso
        )

        recomputeAndPersistSnapshot { s ->
            val updatedCustomers = when {
                shouldCreateNewCustomer && newLocalCustId != null -> {
                    val createdCust = CustomerDto(
                        id = newLocalCustId,
                        businessId = bizId,
                        name = resolvedName,
                        phone = resolvedPhone,
                        address = "",
                        openingBalance = 0.0,
                        currentDue = dueAmount,
                        createdAt = saleDateIso
                    )
                    (s.customers + createdCust).sortedBy { it.name.lowercase() }
                }
                resolvedCustId != null && (dueAmount > 0.0 || resolvedPhone.isNotBlank()) -> {
                    s.customers.map { c ->
                        if (c.id == customerRes.matchedCustomer?.id || c.id == resolvedCustId) {
                            c.copy(
                                currentDue = c.currentDue + dueAmount,
                                phone = c.phone.ifBlank { resolvedPhone }
                            )
                        } else c
                    }
                }
                else -> s.customers
            }

            val newPayments = if (safePaid > 0.0) {
                listOf(
                    PaymentDto(
                        id = "local-pay-${UUID.randomUUID()}",
                        businessId = bizId,
                        partyType = "customer",
                        customerId = resolvedCustId,
                        partyName = resolvedName,
                        direction = "in",
                        amount = safePaid,
                        paymentMethod = paymentMethod,
                        receiptNumber = "RCP-$invNo",
                        referenceNote = lineLabel,
                        createdAt = saleDateIso
                    )
                ) + s.payments
            } else s.payments

            alertedInvoiceNumbers.add(invNo)
            val appManualAlert = ActivityAlertItem(
                id = "app-sale-$localInvoiceId",
                type = "sale",
                source = "app",
                title = "বিক্রি সম্পন্ন • $invNo",
                subtitle = buildSaleAlertSummary(localInvoice, true),
                amountText = CurrencyFormatter.bdtLocalized(localInvoice.grandTotal, "bn"),
                timestampIso = saleDateIso,
                isRead = false,
                invoice = localInvoice
            )
            s.copy(
                customers = updatedCustomers,
                sales = listOf(localSale) + s.sales,
                invoices = listOf(localInvoice) + s.invoices,
                payments = newPayments,
                lastCompletedInvoice = localInvoice,
                aiTopPopupInvoice = localInvoice,
                aiTopPopupSource = "app",
                aiTopPopupStockVoucher = null,
                activityAlerts = (listOf(appManualAlert) + s.activityAlerts).distinctBy { it.id }.take(60),
                unreadActivityCount = s.unreadActivityCount + 1,
                message = strings().msgManualSaleSaved
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            if (shouldCreateNewCustomer && newLocalCustId != null) {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "CREATE_CUSTOMER",
                        localId = newLocalCustId,
                        name = resolvedName,
                        phone = resolvedPhone,
                        address = "",
                        amount = 0.0,
                        note = "auto_from_sale"
                    )
                )
            }
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_MANUAL_SALE",
                    localId = localSaleId,
                    secondaryLocalId = localInvoiceId,
                    referenceNo = invNo,
                    customerId = resolvedCustId,
                    partyName = resolvedName,
                    partyPhone = resolvedPhone,
                    amount = grandTotal,
                    discount = 0.0,
                    paidAmount = safePaid,
                    paymentMethod = paymentMethod,
                    note = lineLabel,
                    saleDateIso = saleDateIso
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun deleteCustomer(id: String) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val resolvedId = offlineStore.resolveAlias(bizId, id) ?: id
        recomputeAndPersistSnapshot { s ->
            s.copy(
                customers = s.customers.filterNot { it.id == id || it.id == resolvedId },
                message = if (userPrefs.value.languageCode == "bn") "কাস্টমার মুছে ফেলা হয়েছে" else "Customer deleted"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "DELETE_CUSTOMER",
                    targetId = resolvedId
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun addSupplier(name: String, phone: String, company: String, address: String, openingDue: Double) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val trimmedName = name.trim()
        if (trimmedName.isBlank()) return
        val localId = "local-sup-${UUID.randomUUID()}"
        val newSupplier = SupplierDto(
            id = localId,
            businessId = bizId,
            name = trimmedName,
            phone = phone.trim(),
            companyName = company.trim(),
            address = address.trim(),
            openingBalance = openingDue,
            currentDue = openingDue,
            createdAt = nowUtcIso()
        )
        recomputeAndPersistSnapshot { s ->
            s.copy(
                suppliers = (s.suppliers + newSupplier).sortedBy { it.name.lowercase() },
                message = strings().msgSupplierSaved
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_SUPPLIER",
                    localId = localId,
                    name = trimmedName,
                    phone = phone.trim(),
                    company = company.trim(),
                    address = address.trim(),
                    amount = openingDue
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun deleteSupplier(id: String) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val resolvedId = offlineStore.resolveAlias(bizId, id) ?: id
        recomputeAndPersistSnapshot { s ->
            s.copy(
                suppliers = s.suppliers.filterNot { it.id == id || it.id == resolvedId },
                message = if (userPrefs.value.languageCode == "bn") "সাপ্লায়ার মুছে ফেলা হয়েছে" else "Supplier deleted"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "DELETE_SUPPLIER",
                    targetId = resolvedId
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    // Products & Inventory (Offline-First + Silent Background Sync)
    fun saveProduct(
        name: String,
        category: String,
        sku: String,
        barcode: String,
        qrCode: String,
        purchasePrice: Double,
        sellingPrice: Double,
        stockQuantity: Double,
        unit: String,
        minStock: Double,
        description: String,
        imageUri: Uri?,
        entryDateKey: String = DateUtils.todayKey(),
        onVoucherCreated: ((StockEntryVoucherDto) -> Unit)? = null,
        supplierName: String = "",
        supplierPhone: String = "",
        paidAmount: Double? = null
    ) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        viewModelScope.launch {
            val localFilePath = if (imageUri != null) {
                withContext(Dispatchers.IO) { offlineStore.copyUriToOfflineMedia(imageUri) }
            } else null
            val localImageUrl = localFilePath?.let { Uri.fromFile(File(it)).toString() }

            val localId = "local-prod-${UUID.randomUUID()}"
            val finalSku = sku.ifBlank { "SKU-${System.currentTimeMillis().toString().takeLast(6)}" }
            val finalBarcode = barcode.ifBlank { System.currentTimeMillis().toString() }
            val finalQr = qrCode.ifBlank { "HN-${UUID.randomUUID().toString().take(8).uppercase()}" }
            val finalCat = category.ifBlank { "General" }
            val finalUnit = unit.ifBlank { "Pcs" }
            val createdIso = DateUtils.toEntryTimestampIso(entryDateKey)
            val dateStamp = SimpleDateFormat("yyMMdd", Locale.US).format(Date())
            val voucherNo = "STK-$dateStamp-${UUID.randomUUID().toString().replace("-", "").take(5).uppercase()}"
            val cleanQty = stockQuantity.coerceAtLeast(0.0)
            val cleanCost = purchasePrice.coerceAtLeast(0.0)
            val totalCostValue = CurrencyFormatter.round2(cleanQty * cleanCost)
            val supplierLabel = listOf(supplierName.trim(), supplierPhone.trim())
                .filter { it.isNotBlank() }
                .joinToString(" • ")
            val paymentSummary = if (totalCostValue > 0.0 && paidAmount != null) {
                val effectivePaid = paidAmount.coerceIn(0.0, totalCostValue)
                val dueAmt = CurrencyFormatter.round2((totalCostValue - effectivePaid).coerceAtLeast(0.0))
                if (dueAmt > 0.01) {
                    "Cash Paid: ${CurrencyFormatter.bdt(effectivePaid)}, Due: ${CurrencyFormatter.bdt(dueAmt)}"
                } else {
                    "Cash Paid: ${CurrencyFormatter.bdt(effectivePaid)}"
                }
            } else {
                ""
            }
            val voucherNote = if (paymentSummary.isNotBlank()) {
                if (description.isNotBlank()) {
                    val parsedSpec = ProductSpecUtils.parseSpec(description)
                    val mergedDetails = listOf(parsedSpec.details.trim(), paymentSummary)
                        .filter { it.isNotBlank() }
                        .joinToString(" — ")
                    ProductSpecUtils.encodeDescription(
                        brand = parsedSpec.brand,
                        model = parsedSpec.model,
                        color = parsedSpec.color,
                        ram = parsedSpec.ram,
                        rom = parsedSpec.rom,
                        details = mergedDetails,
                        date = parsedSpec.date,
                        imei = parsedSpec.imei,
                        colorStock = parsedSpec.colorStock,
                        includeRamRom = ProductSpecUtils.isRamRomCategory(finalCat, name)
                    )
                } else {
                    paymentSummary
                }
            } else {
                description.ifBlank { "New product stock entry" }
            }

            val newProd = ProductDto(
                id = localId,
                businessId = bizId,
                categoryName = finalCat,
                name = name.trim(),
                description = description,
                imageUrl = localImageUrl,
                sku = finalSku,
                barcode = finalBarcode,
                qrCode = finalQr,
                purchasePrice = if (_uiState.value.capabilities.canViewPurchasePrice || cleanCost > 0.0) cleanCost else null,
                sellingPrice = sellingPrice,
                stockQuantity = cleanQty,
                unit = finalUnit,
                minStock = minStock,
                status = "active",
                canViewPurchasePrice = _uiState.value.capabilities.canViewPurchasePrice || cleanCost > 0.0,
                createdAt = createdIso
            )

            val newVoucher = if (cleanQty > 0.0) {
                StockEntryVoucherDto(
                    id = "stk-v-${UUID.randomUUID()}",
                    voucherNumber = voucherNo,
                    businessId = bizId,
                    productId = localId,
                    productName = name.trim(),
                    categoryName = finalCat,
                    unit = finalUnit,
                    entryType = "new_product",
                    quantity = cleanQty,
                    unitPurchasePrice = cleanCost,
                    unitSellingPrice = sellingPrice,
                    totalCostValue = totalCostValue,
                    totalSellingValue = CurrencyFormatter.round2(cleanQty * sellingPrice),
                    supplierOrSource = supplierLabel,
                    note = voucherNote,
                    createdAt = createdIso
                )
            } else null

            recomputeAndPersistSnapshot { s ->
                val prodAlert = newVoucher?.let { v ->
                    val qtyStr = if (v.quantity % 1.0 == 0.0) v.quantity.toInt().toString() else v.quantity.toString()
                    val vSpec = ProductSpecUtils.parseSpec(v.note)
                    val cInfo = when {
                        vSpec.colorStock.isNotEmpty() -> vSpec.colorStock.entries.joinToString(", ") { "${it.key}:${DateUtils.localizeDigits(it.value.toString(), "bn")}" }
                        vSpec.color.isNotBlank() -> vSpec.color
                        else -> ""
                    }
                    ActivityAlertItem(
                        id = "app-prod-${v.id}",
                        type = "product",
                        source = "app",
                        title = "নতুন পণ্য যোগ হয়েছে",
                        subtitle = "${ProductSpecUtils.stripSpecSuffix(v.productName)} • ${DateUtils.localizeDigits(qtyStr, "bn")} পিস" +
                            (if (cInfo.isNotBlank()) " • $cInfo" else ""),
                        amountText = CurrencyFormatter.bdtLocalized(v.unitSellingPrice, "bn"),
                        timestampIso = v.createdAt,
                        isRead = false,
                        stockVoucher = v
                    )
                }
                s.copy(
                    products = ProductSpecUtils.sortProductsNewestFirst(listOf(newProd) + s.products),
                    stockVouchers = if (newVoucher != null) listOf(newVoucher) + s.stockVouchers else s.stockVouchers,
                    aiTopPopupStockVoucher = newVoucher ?: s.aiTopPopupStockVoucher,
                    aiTopPopupSource = if (newVoucher != null) "app" else s.aiTopPopupSource,
                    aiTopPopupInvoice = if (newVoucher != null) null else s.aiTopPopupInvoice,
                    activityAlerts = if (prodAlert != null) (listOf(prodAlert) + s.activityAlerts).distinctBy { it.id }.take(60) else s.activityAlerts,
                    unreadActivityCount = if (prodAlert != null) s.unreadActivityCount + 1 else s.unreadActivityCount,
                    message = strings().msgProductSaved
                )
            }
            if (newVoucher != null) {
                onVoucherCreated?.invoke(newVoucher)
            }

            withContext(Dispatchers.IO) {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "CREATE_PRODUCT",
                        localId = localId,
                        name = name.trim(),
                        category = finalCat,
                        sku = finalSku,
                        barcode = finalBarcode,
                        qrCode = finalQr,
                        purchasePrice = cleanCost,
                        sellingPrice = sellingPrice,
                        quantity = cleanQty,
                        unit = finalUnit,
                        minStock = minStock,
                        localFilePath = localFilePath,
                        description = description,
                        dateStr = entryDateKey,
                        saleDateIso = createdIso
                    )
                )
                triggerSilentBackgroundSync()
            }
        }
    }

    fun updateProduct(
        productId: String,
        name: String,
        category: String,
        sku: String,
        barcode: String,
        qrCode: String,
        purchasePrice: Double,
        sellingPrice: Double,
        stockQuantity: Double,
        unit: String,
        minStock: Double,
        description: String,
        newImageUri: Uri?,
        allowCostOverride: Boolean = false
    ) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val resolvedId = offlineStore.resolveAlias(bizId, productId) ?: productId
        val canEditCost = allowCostOverride || _uiState.value.capabilities.canViewPurchasePrice
        val cleanName = name.trim()
        val finalCat = category.ifBlank { "General" }
        val finalUnit = unit.ifBlank { "Pcs" }
        val cleanQty = stockQuantity.coerceAtLeast(0.0)
        val cleanCost = purchasePrice.coerceAtLeast(0.0)

        viewModelScope.launch {
            val localFilePath = if (newImageUri != null) {
                withContext(Dispatchers.IO) { offlineStore.copyUriToOfflineMedia(newImageUri) }
            } else null
            val localImageUrl = localFilePath?.let { Uri.fromFile(File(it)).toString() }

            var syncPurchasePrice = cleanCost
            var oldQtyCaptured = cleanQty
            var createRestockPurchaseId: String? = null
            var restockQtyDelta = 0.0
            var restockCostRate = 0.0
            var restockAddedTotal = 0.0
            val nowIso = DateUtils.toEntryTimestampIso(DateUtils.todayKey())
            val todayCompact = DateUtils.todayKey().replace("-", "").takeLast(6)
            val rand4 = UUID.randomUUID().toString().take(4).uppercase()
            val isBnLang = userPrefs.value.languageCode == "bn"

            recomputeAndPersistSnapshot { s ->
                val oldProd = s.products.firstOrNull { it.id == productId || it.id == resolvedId }
                val oldQty = oldProd?.stockQuantity ?: cleanQty
                val oldCost = oldProd?.purchasePrice ?: 0.0
                val oldName = oldProd?.name.orEmpty()
                val effectiveCost = if (canEditCost) cleanCost else oldCost
                val qtyDelta = CurrencyFormatter.round2(cleanQty - oldQty)
                val costChanged = canEditCost && kotlin.math.abs(effectiveCost - oldCost) > 0.009

                syncPurchasePrice = effectiveCost
                oldQtyCaptured = oldQty

                var updatedProductRef: ProductDto? = null
                val updatedList = s.products.map { p ->
                    if (p.id == productId || p.id == resolvedId) {
                        p.copy(
                            name = cleanName,
                            categoryName = finalCat,
                            sku = sku.ifBlank { p.sku },
                            barcode = barcode.ifBlank { p.barcode },
                            qrCode = qrCode.ifBlank { p.qrCode },
                            purchasePrice = if (canEditCost) cleanCost else p.purchasePrice,
                            sellingPrice = sellingPrice,
                            stockQuantity = cleanQty,
                            unit = finalUnit,
                            minStock = minStock,
                            description = description,
                            imageUrl = localImageUrl ?: p.imageUrl
                        ).also { updatedProductRef = it }
                    } else p
                }

                // Auto-sync matching stock vouchers so StockReportScreen & Purchase totals update immediately
                val matchingVoucherCount = s.stockVouchers.count {
                    it.productId == productId || it.productId == resolvedId
                }
                val isRestockIncrease = qtyDelta > 0.0001
                val updatedBaseVouchers = s.stockVouchers.map { v ->
                    if (v.productId == productId || v.productId == resolvedId) {
                        val nextUnitCost = if (canEditCost) cleanCost else v.unitPurchasePrice
                        val shouldSyncQty = !isRestockIncrease && matchingVoucherCount == 1 &&
                            (v.entryType.equals("new_product", ignoreCase = true) || v.id.startsWith("synth-prod-"))
                        val effectiveQty = if (shouldSyncQty) cleanQty else v.quantity
                        val mergedNote = if (description.isNotBlank()) {
                            ProductSpecUtils.mergeDescriptionSpecs(
                                primaryDesc = description,
                                fallbackDesc = v.note
                            )
                        } else v.note
                        v.copy(
                            productName = cleanName,
                            categoryName = finalCat,
                            unit = finalUnit,
                            quantity = effectiveQty,
                            unitPurchasePrice = nextUnitCost,
                            unitSellingPrice = sellingPrice,
                            totalCostValue = CurrencyFormatter.round2(effectiveQty * nextUnitCost),
                            totalSellingValue = CurrencyFormatter.round2(effectiveQty * sellingPrice),
                            note = mergedNote
                        )
                    } else v
                }

                val updatedVouchers = if (isRestockIncrease) {
                    val restockVoucher = StockEntryVoucherDto(
                        id = "stk-v-edit-${UUID.randomUUID()}",
                        voucherNumber = "STK-ED-$todayCompact-$rand4",
                        businessId = bizId,
                        productId = resolvedId,
                        productName = cleanName,
                        categoryName = finalCat,
                        unit = finalUnit,
                        entryType = if (canEditCost && effectiveCost > 0.0) "purchase" else "stock_in",
                        quantity = qtyDelta,
                        unitPurchasePrice = effectiveCost,
                        unitSellingPrice = sellingPrice,
                        totalCostValue = CurrencyFormatter.round2(qtyDelta * effectiveCost),
                        totalSellingValue = CurrencyFormatter.round2(qtyDelta * sellingPrice),
                        supplierOrSource = if (isBnLang) "স্টক এডিট / আপডেট" else "Stock Edit / Update",
                        note = description.ifBlank { if (isBnLang) "পণ্য এডিটে স্টক যোগ" else "Stock added via product edit" },
                        createdAt = nowIso
                    )
                    listOf(restockVoucher) + updatedBaseVouchers
                } else updatedBaseVouchers

                // Update purchases & stock movements cleanly without double-counting
                val updatedPurchases: List<PurchaseDto>
                val updatedMovements: List<StockMovementDto>
                if (isRestockIncrease && canEditCost && effectiveCost > 0.0) {
                    val localPurId = "local-pur-${UUID.randomUUID()}"
                    val addedTotal = CurrencyFormatter.round2(qtyDelta * effectiveCost)
                    createRestockPurchaseId = localPurId
                    restockQtyDelta = qtyDelta
                    restockCostRate = effectiveCost
                    restockAddedTotal = addedTotal
                    val restockPur = PurchaseDto(
                        id = localPurId,
                        businessId = bizId,
                        supplierName = if (isBnLang) "স্টক আপডেট" else "Stock Update",
                        purchaseNumber = "PUR-ED-$todayCompact-$rand4",
                        subtotal = addedTotal,
                        discountAmount = 0.0,
                        grandTotal = addedTotal,
                        paidAmount = addedTotal,
                        dueAmount = 0.0,
                        paymentMethod = "cash",
                        status = "completed",
                        notes = "Product edit restock: $cleanName (+$qtyDelta)",
                        createdAt = nowIso
                    )
                    updatedPurchases = listOf(restockPur) + s.purchases
                    updatedMovements = s.stockMovements
                } else if (isRestockIncrease) {
                    val localMv = StockMovementDto(
                        id = "local-mv-edit-${UUID.randomUUID()}",
                        businessId = bizId,
                        productId = resolvedId,
                        movementType = "stock_in",
                        quantityDelta = qtyDelta,
                        stockAfter = cleanQty,
                        note = "Stock added via product edit",
                        createdAt = nowIso
                    )
                    updatedPurchases = s.purchases
                    updatedMovements = listOf(localMv) + s.stockMovements
                } else {
                    // If purchase price changed on an existing product, also scale any matching PUR-ED-* edit purchase
                    updatedPurchases = if (costChanged && oldCost > 0.0) {
                        s.purchases.map { pur ->
                            val matchesProduct = pur.purchaseNumber.startsWith("PUR-ED-", ignoreCase = true) &&
                                oldName.isNotBlank() &&
                                pur.notes.contains("Product edit restock: $oldName ", ignoreCase = true)
                            if (matchesProduct && pur.grandTotal > 0.0) {
                                val nextTotal = CurrencyFormatter.round2(pur.grandTotal * (effectiveCost / oldCost))
                                val nextDue = if (pur.dueAmount <= 0.01) 0.0 else (nextTotal - pur.paidAmount).coerceAtLeast(0.0)
                                pur.copy(
                                    subtotal = nextTotal,
                                    grandTotal = nextTotal,
                                    paidAmount = if (pur.dueAmount <= 0.01) nextTotal else pur.paidAmount.coerceAtMost(nextTotal),
                                    dueAmount = CurrencyFormatter.round2(nextDue)
                                )
                            } else pur
                        }
                    } else s.purchases
                    updatedMovements = s.stockMovements
                }

                // Recompute authoritative totalPurchases so Dashboard & Reports reflect changes instantly
                val newPurchaseTotals = PurchaseMetricsCalculator.computeTotals(
                    purchases = updatedPurchases,
                    stockVouchers = updatedVouchers,
                    stockMovements = updatedMovements,
                    products = updatedList,
                    targetDateKey = s.selectedDateKey,
                    deletedVoucherIds = s.deletedVoucherIds
                )
                val updatedDash = s.dashboard.copy(
                    totalPurchases = newPurchaseTotals.allTime
                )

                val updatedRef = updatedProductRef
                val updatedPosCart = if (updatedRef != null) {
                    s.posCart.map { item ->
                        if (item.product.id == productId || item.product.id == resolvedId) {
                            item.copy(product = updatedRef)
                        } else item
                    }
                } else s.posCart
                val updatedPurchaseCart = if (updatedRef != null) {
                    s.purchaseCart.map { item ->
                        if (item.product.id == productId || item.product.id == resolvedId) {
                            item.copy(product = updatedRef)
                        } else item
                    }
                } else s.purchaseCart

                s.copy(
                    products = updatedList,
                    stockVouchers = updatedVouchers,
                    purchases = updatedPurchases,
                    stockMovements = updatedMovements,
                    dashboard = updatedDash,
                    posCart = updatedPosCart,
                    purchaseCart = updatedPurchaseCart,
                    message = if (isBnLang) "পণ্যের তথ্য, স্টক ও ক্রয় হিসাব আপডেট হয়েছে" else "Product, stock & purchase totals updated"
                )
            }

            withContext(Dispatchers.IO) {
                val purIdForRestock = createRestockPurchaseId
                val updateQtyForServer = if (purIdForRestock != null) oldQtyCaptured else cleanQty
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "UPDATE_PRODUCT",
                        targetId = resolvedId,
                        name = cleanName,
                        category = finalCat,
                        sku = sku,
                        barcode = barcode,
                        qrCode = qrCode,
                        purchasePrice = if (canEditCost) cleanCost else syncPurchasePrice,
                        sellingPrice = sellingPrice,
                        quantity = updateQtyForServer,
                        unit = finalUnit,
                        minStock = minStock,
                        localFilePath = localFilePath,
                        description = description
                    )
                )
                if (purIdForRestock != null && restockQtyDelta > 0.0001 && restockCostRate > 0.0) {
                    offlineStore.enqueueOp(
                        PendingSyncOp(
                            businessId = bizId,
                            opType = "CREATE_PURCHASE",
                            localId = purIdForRestock,
                            partyName = if (isBnLang) "স্টক আপডেট" else "Stock Update",
                            partyPhone = "",
                            paymentMethod = "cash",
                            discount = 0.0,
                            paidAmount = restockAddedTotal,
                            note = "Product edit restock: $cleanName (+$restockQtyDelta)",
                            purchaseItems = listOf(
                                PendingPurchaseItemPayload(
                                    productId = resolvedId,
                                    quantity = restockQtyDelta,
                                    purchasePrice = restockCostRate
                                )
                            )
                        )
                    )
                }
                triggerSilentBackgroundSync()
            }
        }
    }

    fun deleteProduct(productId: String) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val resolvedId = offlineStore.resolveAlias(bizId, productId) ?: productId
        val isPureLocal = productId.startsWith("local-") && resolvedId == productId
        val syntheticVoucherIds = setOf("synth-prod-$productId", "synth-prod-$resolvedId")
        recomputeAndPersistSnapshot { s ->
            s.copy(
                products = s.products.filterNot { it.id == productId || it.id == resolvedId },
                stockMovements = s.stockMovements.filterNot { it.productId == productId || it.productId == resolvedId },
                stockVouchers = s.stockVouchers.filterNot { it.productId == productId || it.productId == resolvedId },
                deletedVoucherIds = s.deletedVoucherIds + syntheticVoucherIds,
                posCart = s.posCart.filterNot { it.product.id == productId || it.product.id == resolvedId },
                purchaseCart = s.purchaseCart.filterNot { it.product.id == productId || it.product.id == resolvedId },
                message = if (userPrefs.value.languageCode == "bn") "পণ্য মুছে ফেলা হয়েছে" else "Product deleted"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.recordDeletedProductId(bizId, productId)
            if (resolvedId != productId) {
                offlineStore.recordDeletedProductId(bizId, resolvedId)
            }
            offlineStore.removePendingOpsForLocalProduct(bizId, productId)
            if (!isPureLocal) {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "DELETE_PRODUCT",
                        targetId = resolvedId
                    )
                )
                triggerSilentBackgroundSync()
            }
        }
    }

    fun deleteStockVoucher(voucher: StockEntryVoucherDto) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val prodId = voucher.productId
        val resolvedProdId = if (prodId.isNotBlank()) offlineStore.resolveAlias(bizId, prodId) ?: prodId else ""
        val synthMvId = voucher.id.removePrefix("synth-mv-").takeIf { voucher.id.startsWith("synth-mv-") }
        var rollbackDelta = 0.0

        recomputeAndPersistSnapshot { s ->
            val updatedProducts = if (resolvedProdId.isNotBlank() && voucher.quantity > 0.0 && voucher.entryType != "purchase") {
                s.products.map { p ->
                    if (p.id == prodId || p.id == resolvedProdId) {
                        val ded = minOf(p.stockQuantity, voucher.quantity).coerceAtLeast(0.0)
                        rollbackDelta = ded
                        p.copy(stockQuantity = (p.stockQuantity - ded).coerceAtLeast(0.0))
                    } else p
                }
            } else s.products

            s.copy(
                products = updatedProducts,
                stockMovements = if (synthMvId != null) {
                    s.stockMovements.filterNot { it.id == synthMvId }
                } else s.stockMovements,
                stockVouchers = s.stockVouchers.filterNot { it.id == voucher.id },
                deletedVoucherIds = s.deletedVoucherIds + voucher.id,
                message = if (userPrefs.value.languageCode == "bn") "স্টক ভাউচার মুছে ফেলা হয়েছে" else "Stock voucher deleted"
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.recordDeletedVoucherId(bizId, voucher.id)
            if (rollbackDelta > 0.0 && resolvedProdId.isNotBlank() && !resolvedProdId.startsWith("local-")) {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "ADJUST_STOCK",
                        targetId = resolvedProdId,
                        movementType = "adjustment",
                        quantity = -rollbackDelta,
                        note = "Deleted stock voucher ${voucher.voucherNumber}"
                    )
                )
                triggerSilentBackgroundSync()
            }
        }
    }

    fun updateInvoice(
        originalInvoice: InvoiceDto,
        customerName: String,
        customerPhone: String,
        lines: List<InvoiceLineItemDto>,
        overallDiscount: Double,
        vatAmount: Double,
        paidAmount: Double,
        paymentMethod: String
    ): InvoiceDto? {
        val bizId = _uiState.value.activeBusiness?.id ?: return null
        val isBn = userPrefs.value.languageCode == "bn"
        val cleanLines = lines
            .mapNotNull { line ->
                val cleanName = line.productName.trim()
                val cleanQty = line.quantity.coerceAtLeast(0.0)
                val cleanPrice = line.unitPrice.coerceAtLeast(0.0)
                val cleanDisc = line.discount.coerceAtLeast(0.0)
                if (cleanName.isBlank() || cleanQty <= 0.0) null
                else line.copy(
                    productName = cleanName,
                    quantity = cleanQty,
                    unitPrice = cleanPrice,
                    discount = cleanDisc,
                    lineTotal = CurrencyFormatter.round2((cleanQty * cleanPrice - cleanDisc).coerceAtLeast(0.0))
                )
            }
        if (cleanLines.isEmpty()) return null

        val subtotal = CurrencyFormatter.round2(cleanLines.sumOf { it.lineTotal })
        val safeDiscount = overallDiscount.coerceIn(0.0, subtotal)
        val safeVat = vatAmount.coerceAtLeast(0.0)
        val grandTotal = CurrencyFormatter.round2((subtotal - safeDiscount + safeVat).coerceAtLeast(0.0))
        val safePaid = paidAmount.coerceIn(0.0, grandTotal)
        val dueAmount = CurrencyFormatter.round2((grandTotal - safePaid).coerceAtLeast(0.0))
        val cleanCustName = customerName.trim().ifBlank { originalInvoice.customerName }
        val cleanCustPhone = customerPhone.trim()
        val cleanMethod = paymentMethod.ifBlank { originalInvoice.paymentMethod }

        val updatedInvoice = originalInvoice.copy(
            customerName = cleanCustName,
            customerPhone = cleanCustPhone,
            itemsSnapshot = cleanLines,
            subtotal = subtotal,
            discountTotal = safeDiscount,
            vatAmount = safeVat,
            grandTotal = grandTotal,
            paidAmount = safePaid,
            dueAmount = dueAmount,
            paymentMethod = cleanMethod
        )

        val stockOpsToSync = mutableListOf<PendingSyncOp>()
        var customerOpToSync: PendingSyncOp? = null
        val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date())

        recomputeAndPersistSnapshot { s ->
            // 1. Compute net stock deltas (oldQty - newQty) for real catalog products
            val oldQtyByProdId = mutableMapOf<String, Double>()
            val newQtyByProdId = mutableMapOf<String, Double>()
            originalInvoice.itemsSnapshot.forEach { oldLine ->
                val prod = matchCatalogProduct(s.products, null, oldLine.productName)
                if (prod != null) {
                    oldQtyByProdId[prod.id] = (oldQtyByProdId[prod.id] ?: 0.0) + oldLine.quantity
                }
            }
            var estimatedNewCogs = 0.0
            var matchedAnyCost = false
            cleanLines.forEach { newLine ->
                val prod = matchCatalogProduct(s.products, null, newLine.productName)
                if (prod != null) {
                    newQtyByProdId[prod.id] = (newQtyByProdId[prod.id] ?: 0.0) + newLine.quantity
                    val unitCost = prod.purchasePrice?.takeIf { it > 0.0 } ?: 0.0
                    if (unitCost > 0.0) {
                        matchedAnyCost = true
                        estimatedNewCogs += newLine.quantity * unitCost
                    }
                }
            }

            val allAffectedProdIds = (oldQtyByProdId.keys + newQtyByProdId.keys).toSet()
            val netDeltaByProdId = mutableMapOf<String, Double>()
            allAffectedProdIds.forEach { pid ->
                val delta = (oldQtyByProdId[pid] ?: 0.0) - (newQtyByProdId[pid] ?: 0.0)
                if (kotlin.math.abs(delta) > 0.0001) {
                    netDeltaByProdId[pid] = delta
                }
            }

            val addedMovements = mutableListOf<StockMovementDto>()
            val updatedProducts = s.products.map { p ->
                val delta = netDeltaByProdId[p.id] ?: return@map p
                val nextQty = (p.stockQuantity + delta).coerceAtLeast(0.0)
                val appliedDelta = nextQty - p.stockQuantity
                addedMovements += StockMovementDto(
                    id = "local-mv-edit-${java.util.UUID.randomUUID().toString().take(8)}",
                    businessId = bizId,
                    productId = p.id,
                    movementType = "adjustment",
                    quantityDelta = appliedDelta,
                    stockAfter = nextQty,
                    note = "Invoice edit ${originalInvoice.invoiceNumber}",
                    createdAt = nowIso
                )
                if (!p.id.startsWith("local-") && kotlin.math.abs(appliedDelta) > 0.0001) {
                    stockOpsToSync += PendingSyncOp(
                        businessId = bizId,
                        opType = "ADJUST_STOCK",
                        targetId = offlineStore.resolveAlias(bizId, p.id) ?: p.id,
                        movementType = "adjustment",
                        quantity = appliedDelta,
                        note = "Invoice edit ${originalInvoice.invoiceNumber}"
                    )
                }
                p.copy(stockQuantity = nextQty)
            }

            // 2. Match & update SaleDto and recompute profit
            val matchedSale = s.sales.firstOrNull {
                (originalInvoice.saleId.isNotBlank() && it.id == originalInvoice.saleId) ||
                    (originalInvoice.invoiceNumber.isNotBlank() && it.invoiceNumber.equals(originalInvoice.invoiceNumber, ignoreCase = true))
            }
            val oldDue = matchedSale?.dueAmount ?: originalInvoice.dueAmount
            val finalCogs = when {
                matchedAnyCost -> CurrencyFormatter.round2(estimatedNewCogs)
                matchedSale?.costOfGoodsSold != null && originalInvoice.subtotal > 0.0 ->
                    CurrencyFormatter.round2(matchedSale.costOfGoodsSold * (subtotal / originalInvoice.subtotal))
                else -> matchedSale?.costOfGoodsSold ?: 0.0
            }
            val finalProfit = CurrencyFormatter.round2((grandTotal - safeVat) - finalCogs)
            val updatedSales = if (matchedSale != null) {
                s.sales.map { sale ->
                    if (sale.id == matchedSale.id) {
                        sale.copy(
                            customerName = cleanCustName,
                            customerPhone = cleanCustPhone,
                            subtotal = subtotal,
                            overallDiscount = safeDiscount,
                            vatAmount = safeVat,
                            grandTotal = grandTotal,
                            paidAmount = safePaid,
                            dueAmount = dueAmount,
                            costOfGoodsSold = finalCogs,
                            totalProfit = finalProfit,
                            paymentMethod = cleanMethod
                        )
                    } else sale
                }
            } else s.sales

            // 3. Apply due delta to matching customer
            val dueDelta = CurrencyFormatter.round2(dueAmount - oldDue)
            val matchedCustomerId = matchedSale?.customerId?.takeIf { it.isNotBlank() }
                ?: s.customers.firstOrNull {
                    (cleanCustPhone.isNotBlank() && it.phone == cleanCustPhone) ||
                        (cleanCustName.isNotBlank() && it.name.equals(cleanCustName, ignoreCase = true))
                }?.id
            val updatedCustomers = if (matchedCustomerId != null && kotlin.math.abs(dueDelta) > 0.009) {
                s.customers.map { c ->
                    if (c.id == matchedCustomerId) {
                        val nextDue = CurrencyFormatter.round2((c.currentDue + dueDelta).coerceAtLeast(0.0))
                        if (!c.id.startsWith("local-")) {
                            customerOpToSync = PendingSyncOp(
                                businessId = bizId,
                                opType = "UPDATE_CUSTOMER",
                                targetId = offlineStore.resolveAlias(bizId, c.id) ?: c.id,
                                name = c.name,
                                phone = c.phone,
                                address = c.address,
                                amount = nextDue
                            )
                        }
                        c.copy(currentDue = nextDue)
                    } else c
                }
            } else s.customers

            val updatedInvoices = s.invoices.map { inv ->
                if (inv.id == originalInvoice.id) updatedInvoice else inv
            }

            s.copy(
                products = updatedProducts,
                stockMovements = if (addedMovements.isNotEmpty()) addedMovements + s.stockMovements else s.stockMovements,
                sales = updatedSales,
                invoices = updatedInvoices,
                customers = updatedCustomers,
                message = if (isBn) "ইনভয়েস আপডেট ও সব হিসাব সিঙ্ক হয়েছে" else "Invoice updated and synced"
            )
        }

        if (stockOpsToSync.isNotEmpty() || customerOpToSync != null) {
            viewModelScope.launch(Dispatchers.IO) {
                stockOpsToSync.forEach { offlineStore.enqueueOp(it) }
                customerOpToSync?.let { offlineStore.enqueueOp(it) }
                triggerSilentBackgroundSync()
            }
        }
        return updatedInvoice
    }

    suspend fun hasAdjustmentPassword(): Boolean = prefs.hasAdjustmentPassword()

    suspend fun setAdjustmentPassword(rawPassword: String): Boolean {
        return runCatching {
            prefs.setAdjustmentPassword(rawPassword)
            true
        }.getOrDefault(false)
    }

    suspend fun verifyAdjustmentPassword(rawPassword: String): Boolean =
        prefs.verifyAdjustmentPassword(rawPassword)

    /**
     * Verifies a protected edit/reset action against either:
     * 1. The user's custom security password stored locally (salted SHA-256), OR
     * 2. The active account's Supabase login password (verified via anonAuthApi without altering active session tokens).
     */
    suspend fun verifyProtectionPassword(rawPassword: String): Boolean {
        val clean = rawPassword.trim()
        if (clean.isEmpty()) return false
        // 1. Check custom salted local security password first (works offline)
        if (prefs.hasAdjustmentPassword() && prefs.verifyAdjustmentPassword(clean)) {
            return true
        }
        // 2. Fallback: verify active account's login password safely without mutating the current session
        val curPrefs = prefs.current()
        val expectedUid = curPrefs.userId.ifBlank { _uiState.value.profile?.id.orEmpty() }
        val loginPhone = curPrefs.phone.ifBlank {
            _uiState.value.profile?.mobileNumber.orEmpty()
        }
        if (expectedUid.isBlank() || loginPhone.isBlank()) return false
        val authResult = withContext(Dispatchers.IO) {
            repo.authenticateShopAccount(loginPhone, clean)
        }
        val body = authResult.getOrNull()?.second ?: return false
        val verifiedUid = body.user?.id.orEmpty()
        return verifiedUid.isNotBlank() && verifiedUid == expectedUid
    }

    suspend fun changeAdjustmentPassword(oldPassword: String, newPassword: String): Boolean {
        if (!verifyProtectionPassword(oldPassword)) return false
        return setAdjustmentPassword(newPassword)
    }

    fun adjustMonthlyAndStockTotals(
        anchorDateKey: String,
        targetMonthSales: Double,
        targetMonthPurchase: Double,
        targetMonthProfit: Double,
        targetMonthLoss: Double,
        targetStockValue: Double? = null,
        targetStockQty: Double? = null,
        canViewPurchasePrice: Boolean = true,
        isBn: Boolean
    ) {
        val biz = _uiState.value.activeBusiness ?: return
        val bizId = biz.id
        val safeDateKey = anchorDateKey.ifBlank { DateUtils.todayKey() }
        val monthKey = safeDateKey.take(7)
        val entryIso = DateUtils.toSaleTimestampOrNullIfToday(safeDateKey)
            ?: java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())

        val adjSaleId = "adj-month-sale-$monthKey"
        val adjInvId = "adj-month-inv-$monthKey"
        val adjPurId = "adj-month-pur-$monthKey"
        val adjIncomeId = "adj-month-income-$monthKey"
        val adjLossId = "adj-month-loss-$monthKey"
        val adjProdId = "adj-stock-prod-$bizId"

        recomputeAndPersistSnapshot { s ->
            val currentRealProducts = s.products.filterNot {
                it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) ||
                    it.status.equals("inactive", ignoreCase = true)
            }

            // Optional stock quantity & total stock value reconciliation
            val nextProducts = if (targetStockQty != null || targetStockValue != null) {
                val baseProds = s.products.filterNot { it.id == adjProdId }
                val activeReal = baseProds.filterNot {
                    it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) ||
                        it.status.equals("inactive", ignoreCase = true)
                }
                val baseQty = activeReal.sumOf { it.stockQuantity.coerceAtLeast(0.0) }
                val latestVoucherCost = StockSyncUtils.latestVoucherUnitCostByProduct(
                    stockVouchers = s.stockVouchers,
                    deletedVoucherIds = s.deletedVoucherIds
                )
                val baseValue = activeReal.sumOf { p ->
                    val unitVal = if (canViewPurchasePrice) {
                        p.purchasePrice?.takeIf { it > 0.0 } ?: latestVoucherCost[p.id] ?: 0.0
                    } else p.sellingPrice
                    (p.stockQuantity.coerceAtLeast(0.0) * unitVal).coerceAtLeast(0.0)
                }
                val desiredQty = (targetStockQty ?: baseQty).coerceAtLeast(0.0)
                val desiredVal = (targetStockValue ?: baseValue).coerceAtLeast(0.0)

                val qtyDiff = CurrencyFormatter.round2(desiredQty - baseQty)
                val valDiff = CurrencyFormatter.round2(desiredVal - baseValue)

                when {
                    kotlin.math.abs(qtyDiff) <= 0.009 && kotlin.math.abs(valDiff) <= 0.009 -> baseProds
                    desiredQty <= 0.0 && desiredVal <= 0.0 -> {
                        baseProds.map { p ->
                            if (p.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true)) p
                            else p.copy(stockQuantity = 0.0)
                        }
                    }
                    activeReal.isNotEmpty() && qtyDiff >= 0.0 && valDiff >= 0.0 -> {
                        val adjQty = if (qtyDiff > 0.009) qtyDiff else 1.0
                        val adjUnitPrice = CurrencyFormatter.round2((valDiff / adjQty).coerceAtLeast(0.0))
                        baseProds + ProductDto(
                            id = adjProdId,
                            businessId = bizId,
                            name = if (isBn) "স্টক সমন্বয়" else "Stock Adjustment",
                            sku = "HN-ADJ-STK",
                            categoryName = if (isBn) "সমন্বয়" else "Adjustment",
                            unit = if (isBn) "পিস" else "pcs",
                            purchasePrice = if (canViewPurchasePrice) adjUnitPrice else 0.0,
                            sellingPrice = adjUnitPrice,
                            stockQuantity = if (qtyDiff > 0.009) qtyDiff else 0.0,
                            minStock = 0.0,
                            status = "active"
                        )
                    }
                    activeReal.isNotEmpty() -> {
                        val qtyRatio = if (baseQty > 0.0 && targetStockQty != null) desiredQty / baseQty else 1.0
                        val scaledAfterQty = baseProds.map { p ->
                            if (p.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) ||
                                p.status.equals("inactive", ignoreCase = true)
                            ) p
                            else p.copy(stockQuantity = CurrencyFormatter.round2((p.stockQuantity.coerceAtLeast(0.0) * qtyRatio).coerceAtLeast(0.0)))
                        }
                        if (targetStockValue != null) {
                            val newActiveVal = scaledAfterQty
                                .filterNot {
                                    it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) ||
                                        it.status.equals("inactive", ignoreCase = true)
                                }
                                .sumOf { p ->
                                    val unitVal = if (canViewPurchasePrice) {
                                        p.purchasePrice?.takeIf { it > 0.0 } ?: latestVoucherCost[p.id] ?: 0.0
                                    } else p.sellingPrice
                                    (p.stockQuantity.coerceAtLeast(0.0) * unitVal).coerceAtLeast(0.0)
                                }
                            if (newActiveVal > 0.0) {
                                val priceRatio = desiredVal / newActiveVal
                                scaledAfterQty.map { p ->
                                    if (p.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) ||
                                        p.status.equals("inactive", ignoreCase = true)
                                    ) p
                                    else if (canViewPurchasePrice) {
                                        val baseCost = p.purchasePrice?.takeIf { it > 0.0 } ?: latestVoucherCost[p.id] ?: 0.0
                                        p.copy(purchasePrice = CurrencyFormatter.round2((baseCost * priceRatio).coerceAtLeast(0.0)))
                                    } else {
                                        p.copy(sellingPrice = CurrencyFormatter.round2((p.sellingPrice * priceRatio).coerceAtLeast(0.0)))
                                    }
                                }
                            } else scaledAfterQty
                        } else scaledAfterQty
                    }
                    else -> {
                        val adjQty = if (desiredQty > 0.0) desiredQty else 1.0
                        val adjUnitPrice = CurrencyFormatter.round2((desiredVal / adjQty).coerceAtLeast(0.0))
                        baseProds + ProductDto(
                            id = adjProdId,
                            businessId = bizId,
                            name = if (isBn) "স্টক সমন্বয়" else "Stock Adjustment",
                            sku = "HN-ADJ-STK",
                            categoryName = if (isBn) "সমন্বয়" else "Adjustment",
                            unit = if (isBn) "পিস" else "pcs",
                            purchasePrice = if (canViewPurchasePrice) adjUnitPrice else 0.0,
                            sellingPrice = adjUnitPrice,
                            stockQuantity = desiredQty,
                            minStock = 0.0,
                            status = "active"
                        )
                    }
                }
            } else s.products

            val nextRealProducts = nextProducts.filterNot {
                it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) ||
                    it.status.equals("inactive", ignoreCase = true)
            }

            // Monthly sales/purchase/profit/loss delta reconciliation
            val baseSalesList = s.sales.filterNot { it.id == adjSaleId }
            val baseInvList = s.invoices.filterNot { it.id == adjInvId }
            val basePurList = s.purchases.filterNot { it.id == adjPurId }
            val baseIncomeList = s.incomeList.filterNot { it.id == adjIncomeId }
            val baseExpList = s.expenses.filterNot { it.id == adjLossId }

            val monthBaseSales = baseSalesList.filter { DateUtils.isSameLocalMonth(it.createdAt, safeDateKey) }
            val baseMonthSalesTotal = monthBaseSales.sumOf { it.grandTotal }
            val baseMonthPurchaseTotal = PurchaseMetricsCalculator.computeTotals(
                purchases = basePurList,
                stockVouchers = s.stockVouchers,
                stockMovements = s.stockMovements,
                products = currentRealProducts.ifEmpty { nextRealProducts },
                targetDateKey = safeDateKey,
                deletedVoucherIds = s.deletedVoucherIds
            ).month
            val baseMonthIncomeTotal = baseIncomeList.filter { DateUtils.isSameLocalMonth(it.incomeDate, safeDateKey) }.sumOf { it.amount }
            val baseMonthProfitTotal = monthBaseSales.sumOf { com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it).coerceAtLeast(0.0) } + baseMonthIncomeTotal
            val baseMonthManualLoss = baseExpList
                .filter { DateUtils.isSameLocalMonth(it.expenseDate, safeDateKey) && com.example.core.util.FinanceMetricsHelper.isLossExpenseCategory(it.category) }
                .sumOf { it.amount }
            val baseMonthLossTotal = baseMonthManualLoss + monthBaseSales.sumOf { (-com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it)).coerceAtLeast(0.0) }

            val salesDelta = CurrencyFormatter.round2(targetMonthSales - baseMonthSalesTotal)
            val purchaseDelta = CurrencyFormatter.round2(targetMonthPurchase - baseMonthPurchaseTotal)
            val profitDelta = CurrencyFormatter.round2(targetMonthProfit - baseMonthProfitTotal)
            val lossDelta = CurrencyFormatter.round2(targetMonthLoss - baseMonthLossTotal)

            val nextSales = if (kotlin.math.abs(salesDelta) > 0.009) {
                listOf(
                    SaleDto(
                        id = adjSaleId,
                        businessId = bizId,
                        customerName = if (isBn) "মাসিক বিক্রয় সমন্বয়" else "Monthly Sales Adjustment",
                        invoiceNumber = "ADJ-M-$monthKey",
                        subtotal = salesDelta,
                        grandTotal = salesDelta,
                        paidAmount = salesDelta,
                        dueAmount = 0.0,
                        costOfGoodsSold = salesDelta,
                        totalProfit = 0.0,
                        paymentMethod = "cash",
                        notes = if (isBn) "সেটিংস থেকে মাসিক বিক্রয় সমন্বয়" else "Monthly sales adjustment from Settings",
                        createdAt = entryIso
                    )
                ) + baseSalesList
            } else baseSalesList

            val nextPurchases = if (kotlin.math.abs(purchaseDelta) > 0.009) {
                listOf(
                    PurchaseDto(
                        id = adjPurId,
                        businessId = bizId,
                        supplierName = if (isBn) "মাসিক ক্রয় সমন্বয়" else "Monthly Purchase Adjustment",
                        purchaseNumber = "ADJ-MPUR-$monthKey",
                        subtotal = purchaseDelta,
                        grandTotal = purchaseDelta,
                        paidAmount = purchaseDelta,
                        dueAmount = 0.0,
                        paymentMethod = "cash",
                        notes = if (isBn) "সেটিংস থেকে মাসিক ক্রয় সমন্বয়" else "Monthly purchase adjustment from Settings",
                        createdAt = entryIso
                    )
                ) + basePurList
            } else basePurList

            val nextIncome = if (kotlin.math.abs(profitDelta) > 0.009) {
                listOf(
                    IncomeDto(
                        id = adjIncomeId,
                        businessId = bizId,
                        category = if (isBn) "মাসিক লাভ (সমন্বয়)" else "Monthly Profit (Adj)",
                        amount = profitDelta,
                        incomeDate = safeDateKey,
                        paymentMethod = "cash",
                        description = if (isBn) "সেটিংস থেকে মাসিক লাভ সমন্বয়" else "Monthly profit adjustment from Settings",
                        createdAt = entryIso
                    )
                ) + baseIncomeList
            } else baseIncomeList

            val nextExpenses = if (kotlin.math.abs(lossDelta) > 0.009) {
                listOf(
                    ExpenseDto(
                        id = adjLossId,
                        businessId = bizId,
                        category = if (isBn) "লস (মাসিক সমন্বয়)" else "Loss (Monthly Adj)",
                        amount = lossDelta,
                        expenseDate = safeDateKey,
                        paymentMethod = "cash",
                        description = if (isBn) "সেটিংস থেকে মাসিক লস সমন্বয়" else "Monthly loss adjustment from Settings",
                        createdAt = entryIso
                    )
                ) + baseExpList
            } else baseExpList

            s.copy(
                products = nextProducts,
                sales = nextSales,
                invoices = baseInvList,
                purchases = nextPurchases,
                incomeList = nextIncome,
                expenses = nextExpenses,
                message = if (isBn) "মাসিক ও স্টক হিসাব সফলভাবে আপডেট হয়েছে" else "Monthly & stock totals updated"
            )
        }
    }

    fun clearMonthAdjustments(dateKey: String, isBn: Boolean) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val monthKey = dateKey.ifBlank { DateUtils.todayKey() }.take(7)
        val adjSaleId = "adj-month-sale-$monthKey"
        val adjInvId = "adj-month-inv-$monthKey"
        val adjPurId = "adj-month-pur-$monthKey"
        val adjIncomeId = "adj-month-income-$monthKey"
        val adjLossId = "adj-month-loss-$monthKey"
        val adjProdId = "adj-stock-prod-$bizId"
        recomputeAndPersistSnapshot { s ->
            s.copy(
                products = s.products.filterNot { it.id == adjProdId },
                sales = s.sales.filterNot { it.id == adjSaleId },
                invoices = s.invoices.filterNot { it.id == adjInvId },
                purchases = s.purchases.filterNot { it.id == adjPurId },
                incomeList = s.incomeList.filterNot { it.id == adjIncomeId },
                expenses = s.expenses.filterNot { it.id == adjLossId },
                message = if (isBn) "মাসিক সমন্বয় এন্ট্রি মুছে আসল হিসাব ফিরিয়ে আনা হয়েছে" else "Monthly adjustments cleared"
            )
        }
    }

    /**
     * Full business accounting wipe: resets sales, purchases, invoices, returns, expenses, income,
     * cash ledger, payments, stock, products, customers, and suppliers to a clean zero state.
     */
    fun resetAllAccountingToZero(isBn: Boolean) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val resetCutoffMs = System.currentTimeMillis()
        val deletedProdIds = mutableListOf<String>()
        val deletedVoucherIdsLocal = mutableSetOf<String>()

        recomputeAndPersistSnapshot { s ->
            s.stockVouchers.forEach { deletedVoucherIdsLocal += it.id }
            s.stockMovements.forEach { deletedVoucherIdsLocal += "synth-mv-${it.id}" }
            s.products.filterNot {
                it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true)
            }.forEach { p ->
                deletedProdIds += p.id
                deletedVoucherIdsLocal += "synth-prod-${p.id}"
            }

            s.copy(
                customers = emptyList(),
                suppliers = emptyList(),
                products = s.products.filter { it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) },
                stockMovements = emptyList(),
                stockVouchers = emptyList(),
                deletedVoucherIds = s.deletedVoucherIds + deletedVoucherIdsLocal,
                sales = emptyList(),
                purchases = emptyList(),
                invoices = emptyList(),
                salesReturns = emptyList(),
                expenses = emptyList(),
                incomeList = emptyList(),
                payments = emptyList(),
                posCart = emptyList(),
                purchaseCart = emptyList(),
                selectedCustomer = null,
                selectedSupplier = null,
                activityAlerts = emptyList(),
                unreadActivityCount = 0,
                dashboard = DashboardSummaryDto(canViewProfit = s.capabilities.canViewProfit),
                message = if (isBn) "পুরা হিসাব-নিকাশ সফলভাবে শূন্য (০) ও নতুন করা হয়েছে" else "All accounting records reset to zero"
            )
        }

        _cashEntries.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            cashStore.replaceAll(bizId, emptyList())
            offlineStore.setResetCutoffEpochMs(bizId, resetCutoffMs)
            deletedVoucherIdsLocal.forEach { offlineStore.recordDeletedVoucherId(bizId, it) }
            deletedProdIds.forEach { offlineStore.recordDeletedProductId(bizId, it) }
            runCatching { repo.wipeBusinessAccountingData(bizId) }
        }
    }

    fun adjustTodayTotals(
        dateKey: String,
        targetSales: Double,
        targetPurchase: Double,
        targetProfit: Double,
        targetLoss: Double,
        isBn: Boolean,
        targetExpense: Double? = null,
        targetCash: Double? = null
    ) {
        val biz = _uiState.value.activeBusiness ?: return
        val bizId = biz.id
        val safeDateKey = dateKey.ifBlank { DateUtils.todayKey() }
        val entryIso = DateUtils.toSaleTimestampOrNullIfToday(safeDateKey)
            ?: java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())

        val adjSaleId = "adj-sale-$safeDateKey"
        val adjInvId = "adj-inv-$safeDateKey"
        val adjPurId = "adj-pur-$safeDateKey"
        val adjIncomeId = "adj-income-$safeDateKey"
        val adjLossId = "adj-loss-$safeDateKey"
        val adjExpenseId = "adj-expense-$safeDateKey"
        val adjCashId = "adj-cash-$bizId"

        var nextSalesForCash: List<SaleDto> = emptyList()
        var nextExpensesForCash: List<ExpenseDto> = emptyList()
        var paymentsForCash: List<PaymentDto> = emptyList()

        recomputeAndPersistSnapshot { s ->
            val realProducts = s.products.filterNot {
                it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) ||
                    it.status.equals("inactive", ignoreCase = true)
            }
            val baseSalesList = s.sales.filterNot { it.id == adjSaleId }
            val baseInvList = s.invoices.filterNot { it.id == adjInvId }
            val basePurList = s.purchases.filterNot { it.id == adjPurId }
            val baseIncomeList = s.incomeList.filterNot { it.id == adjIncomeId }
            val baseExpList = s.expenses.filterNot { it.id == adjLossId || (targetExpense != null && it.id == adjExpenseId) }

            val dateBaseSales = baseSalesList.filter { DateUtils.isSameLocalDate(it.createdAt, safeDateKey) }
            val baseSalesTotal = dateBaseSales.sumOf { it.grandTotal }
            val basePurchaseTotal = PurchaseMetricsCalculator.computeTotals(
                purchases = basePurList,
                stockVouchers = s.stockVouchers,
                stockMovements = s.stockMovements,
                products = realProducts,
                targetDateKey = safeDateKey,
                deletedVoucherIds = s.deletedVoucherIds
            ).day
            val baseIncomeTotal = baseIncomeList.filter { it.incomeDate == safeDateKey }.sumOf { it.amount }
            val baseProfitTotal = dateBaseSales.sumOf { com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it).coerceAtLeast(0.0) } + baseIncomeTotal
            val baseManualLossTotal = baseExpList
                .filter { it.expenseDate == safeDateKey && com.example.core.util.FinanceMetricsHelper.isLossExpenseCategory(it.category) }
                .sumOf { it.amount }
            val baseLossTotal = baseManualLossTotal + dateBaseSales.sumOf { (-com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it)).coerceAtLeast(0.0) }
            val baseDailyExpenseTotal = baseExpList
                .filter { it.expenseDate == safeDateKey && !com.example.core.util.FinanceMetricsHelper.isLossExpenseCategory(it.category) }
                .sumOf { it.amount }

            val salesDelta = CurrencyFormatter.round2(targetSales - baseSalesTotal)
            val purchaseDelta = CurrencyFormatter.round2(targetPurchase - basePurchaseTotal)
            val profitDelta = CurrencyFormatter.round2(targetProfit - baseProfitTotal)
            val lossDelta = CurrencyFormatter.round2(targetLoss - baseLossTotal)
            val expenseDelta = targetExpense?.let { CurrencyFormatter.round2(it - baseDailyExpenseTotal) }

            val nextSales = if (kotlin.math.abs(salesDelta) > 0.009) {
                listOf(
                    SaleDto(
                        id = adjSaleId,
                        businessId = bizId,
                        customerName = if (isBn) "হিসাব সমন্বয়" else "Account Adjustment",
                        invoiceNumber = "ADJ-$safeDateKey",
                        subtotal = salesDelta,
                        grandTotal = salesDelta,
                        paidAmount = salesDelta,
                        dueAmount = 0.0,
                        costOfGoodsSold = salesDelta,
                        totalProfit = 0.0,
                        paymentMethod = "cash",
                        notes = if (isBn) "সেটিংস থেকে বিক্রয় সমন্বয়" else "Sales adjustment from Settings",
                        createdAt = entryIso
                    )
                ) + baseSalesList
            } else baseSalesList

            val nextInvoices = if (kotlin.math.abs(salesDelta) > 0.009) {
                listOf(
                    InvoiceDto(
                        id = adjInvId,
                        businessId = bizId,
                        saleId = adjSaleId,
                        invoiceNumber = "ADJ-$safeDateKey",
                        businessName = biz.name,
                        businessAddress = biz.address,
                        businessPhone = biz.phone,
                        businessLogoUrl = biz.logoUrl,
                        customerName = if (isBn) "হিসাব সমন্বয়" else "Account Adjustment",
                        itemsSnapshot = listOf(
                            InvoiceLineItemDto(
                                productName = if (isBn) "আজকের বিক্রয় সমন্বয়" else "Daily Sales Adjustment",
                                quantity = 1.0,
                                unit = "Entry",
                                unitPrice = salesDelta,
                                discount = 0.0,
                                lineTotal = salesDelta
                            )
                        ),
                        subtotal = salesDelta,
                        grandTotal = salesDelta,
                        paidAmount = salesDelta,
                        dueAmount = 0.0,
                        paymentMethod = "cash",
                        issuedAt = entryIso
                    )
                ) + baseInvList
            } else baseInvList

            val nextPurchases = if (kotlin.math.abs(purchaseDelta) > 0.009) {
                listOf(
                    PurchaseDto(
                        id = adjPurId,
                        businessId = bizId,
                        supplierName = if (isBn) "হিসাব সমন্বয়" else "Account Adjustment",
                        purchaseNumber = "ADJ-PUR-$safeDateKey",
                        subtotal = purchaseDelta,
                        grandTotal = purchaseDelta,
                        paidAmount = purchaseDelta,
                        dueAmount = 0.0,
                        paymentMethod = "cash",
                        notes = if (isBn) "সেটিংস থেকে ক্রয় সমন্বয়" else "Purchase adjustment from Settings",
                        createdAt = entryIso
                    )
                ) + basePurList
            } else basePurList

            val nextIncome = if (kotlin.math.abs(profitDelta) > 0.009) {
                listOf(
                    IncomeDto(
                        id = adjIncomeId,
                        businessId = bizId,
                        category = if (isBn) "সমন্বয় (লাভ)" else "Adjustment (Profit)",
                        amount = profitDelta,
                        incomeDate = safeDateKey,
                        paymentMethod = "cash",
                        description = if (isBn) "সেটিংস থেকে লাভ সমন্বয়" else "Profit adjustment from Settings",
                        createdAt = entryIso
                    )
                ) + baseIncomeList
            } else baseIncomeList

            val nextExpenses = buildList {
                if (kotlin.math.abs(lossDelta) > 0.009) {
                    add(
                        ExpenseDto(
                            id = adjLossId,
                            businessId = bizId,
                            category = if (isBn) "লস (সমন্বয়)" else "Loss (Adjustment)",
                            amount = lossDelta,
                            expenseDate = safeDateKey,
                            paymentMethod = "cash",
                            description = if (isBn) "সেটিংস থেকে লস সমন্বয়" else "Loss adjustment from Settings",
                            createdAt = entryIso
                        )
                    )
                }
                if (expenseDelta != null && kotlin.math.abs(expenseDelta) > 0.009) {
                    add(
                        ExpenseDto(
                            id = adjExpenseId,
                            businessId = bizId,
                            category = if (isBn) "দৈনিক খরচ (সমন্বয়)" else "Daily Expense (Adjustment)",
                            amount = expenseDelta,
                            expenseDate = safeDateKey,
                            paymentMethod = "cash",
                            description = if (isBn) "সেটিংস থেকে দৈনিক খরচ সমন্বয়" else "Daily expense adjustment from Settings",
                            createdAt = entryIso
                        )
                    )
                }
                addAll(baseExpList)
            }

            nextSalesForCash = nextSales
            nextExpensesForCash = nextExpenses
            paymentsForCash = s.payments

            s.copy(
                sales = nextSales,
                invoices = nextInvoices,
                purchases = nextPurchases,
                incomeList = nextIncome,
                expenses = nextExpenses,
                message = if (isBn) "হোমের হিসাব সফলভাবে আপডেট হয়েছে" else "Home totals updated"
            )
        }

        if (targetCash != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val baseCashEntries = cashStore.deleteEntry(bizId, adjCashId)
                val baseCashSummary = CashCalculator.computeSummary(
                    sales = nextSalesForCash,
                    payments = paymentsForCash,
                    expenses = nextExpensesForCash,
                    manualEntries = baseCashEntries,
                    period = CashLedgerPeriod.TODAY,
                    anchorDateKey = safeDateKey
                )
                val cashDelta = CurrencyFormatter.round2(targetCash - baseCashSummary.allTimeCurrentCash)
                val finalEntries = if (kotlin.math.abs(cashDelta) > 0.009) {
                    val adjEntry = CashManualEntry(
                        id = adjCashId,
                        businessId = bizId,
                        kind = if (cashDelta >= 0.0) CashManualEntry.KIND_CASH_IN else CashManualEntry.KIND_CASH_DEPOSIT,
                        amount = kotlin.math.abs(cashDelta),
                        entryDate = safeDateKey,
                        createdAtMs = System.currentTimeMillis(),
                        channel = if (cashDelta < 0.0) "other" else "",
                        invoiceNumber = "ADJ-CSH-$safeDateKey",
                        note = if (isBn) "সেটিংস থেকে ক্যাশ সমন্বয়" else "Cash adjustment from Settings",
                        isSynced = true
                    )
                    cashStore.addEntry(bizId, adjEntry)
                } else {
                    baseCashEntries
                }
                _cashEntries.value = finalEntries
            }
        }
    }

    fun clearDayAdjustments(dateKey: String, isBn: Boolean) {
        val bizId = _uiState.value.activeBusiness?.id
        val safeDateKey = dateKey.ifBlank { DateUtils.todayKey() }
        val adjSaleId = "adj-sale-$safeDateKey"
        val adjInvId = "adj-inv-$safeDateKey"
        val adjPurId = "adj-pur-$safeDateKey"
        val adjIncomeId = "adj-income-$safeDateKey"
        val adjLossId = "adj-loss-$safeDateKey"
        val adjExpenseId = "adj-expense-$safeDateKey"
        recomputeAndPersistSnapshot { s ->
            s.copy(
                sales = s.sales.filterNot { it.id == adjSaleId },
                invoices = s.invoices.filterNot { it.id == adjInvId },
                purchases = s.purchases.filterNot { it.id == adjPurId },
                incomeList = s.incomeList.filterNot { it.id == adjIncomeId },
                expenses = s.expenses.filterNot { it.id == adjLossId || it.id == adjExpenseId },
                message = if (isBn) "আজকের সমন্বয় এন্ট্রি মুছে ফেলা হয়েছে" else "Today's adjustments cleared"
            )
        }
        if (!bizId.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                _cashEntries.value = cashStore.deleteEntry(bizId, "adj-cash-$bizId")
            }
        }
    }

    fun resetAllStock(deleteProducts: Boolean, isBn: Boolean) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val deletedProdIds = mutableListOf<String>()
        val deletedVoucherIdsLocal = mutableSetOf<String>()
        val zeroedProducts = mutableListOf<ProductDto>()

        recomputeAndPersistSnapshot { s ->
            val realProducts = s.products.filterNot {
                it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true)
            }
            s.stockVouchers.forEach { deletedVoucherIdsLocal += it.id }
            s.stockMovements.forEach { deletedVoucherIdsLocal += "synth-mv-${it.id}" }
            realProducts.forEach {
                deletedVoucherIdsLocal += "synth-prod-${it.id}"
                if (deleteProducts) {
                    deletedProdIds += it.id
                } else if (it.stockQuantity != 0.0) {
                    zeroedProducts += it
                }
            }

            val nextProducts = if (deleteProducts) {
                s.products.filter { it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) }
            } else {
                s.products.map { p ->
                    if (p.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true)) p
                    else p.copy(stockQuantity = 0.0)
                }
            }

            s.copy(
                products = nextProducts,
                stockVouchers = emptyList(),
                stockMovements = emptyList(),
                deletedVoucherIds = s.deletedVoucherIds + deletedVoucherIdsLocal,
                posCart = emptyList(),
                purchaseCart = emptyList(),
                message = when {
                    deleteProducts && isBn -> "সব পণ্য ও স্টকের হিসাব রিসেট করা হয়েছে"
                    deleteProducts -> "All products & stock reset"
                    isBn -> "সব স্টকের পরিমাণ ০ ও ভাউচার রিসেট হয়েছে"
                    else -> "All stock quantities reset to 0"
                }
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            deletedVoucherIdsLocal.forEach { offlineStore.recordDeletedVoucherId(bizId, it) }
            if (deleteProducts) {
                deletedProdIds.forEach { pid ->
                    val resolved = offlineStore.resolveAlias(bizId, pid) ?: pid
                    offlineStore.recordDeletedProductId(bizId, pid)
                    if (resolved != pid) offlineStore.recordDeletedProductId(bizId, resolved)
                    offlineStore.removePendingOpsForLocalProduct(bizId, pid)
                    if (!pid.startsWith("local-")) {
                        offlineStore.enqueueOp(
                            PendingSyncOp(
                                businessId = bizId,
                                opType = "DELETE_PRODUCT",
                                targetId = resolved
                            )
                        )
                    }
                }
            } else {
                zeroedProducts.forEach { p ->
                    if (!p.id.startsWith("local-")) {
                        val resolved = offlineStore.resolveAlias(bizId, p.id) ?: p.id
                        offlineStore.enqueueOp(
                            PendingSyncOp(
                                businessId = bizId,
                                opType = "ADJUST_STOCK",
                                targetId = resolved,
                                movementType = "adjustment",
                                quantity = -p.stockQuantity,
                                note = "Total stock reset from Settings"
                            )
                        )
                    }
                }
            }
            triggerSilentBackgroundSync()
        }
    }

    fun adjustStock(
        productId: String,
        type: String,
        delta: Double,
        note: String,
        entryDateKey: String? = null,
        overridePurchasePrice: Double? = null,
        overrideSellingPrice: Double? = null,
        onVoucherCreated: ((StockEntryVoucherDto) -> Unit)? = null
    ) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val resolvedProdId = offlineStore.resolveAlias(bizId, productId) ?: productId
        val entryIso = entryDateKey?.takeIf { it.isNotBlank() }?.let { DateUtils.toEntryTimestampIso(it) } ?: nowUtcIso()
        val dateStamp = entryDateKey?.replace("-", "")?.takeLast(6)?.takeIf { it.length == 6 }
            ?: SimpleDateFormat("yyMMdd", Locale.US).format(Date())
        val voucherNo = "STK-$dateStamp-${UUID.randomUUID().toString().replace("-", "").take(5).uppercase()}"
        var createdVoucher: StockEntryVoucherDto? = null

        recomputeAndPersistSnapshot { s ->
            var stockAfter = 0.0
            var matchedProd: ProductDto? = null
            val updatedProducts = s.products.map { p ->
                if (p.id == productId || p.id == resolvedProdId) {
                    val ns = (p.stockQuantity + delta).coerceAtLeast(0.0)
                    stockAfter = ns
                    val updatedCost = overridePurchasePrice?.takeIf { it > 0.0 } ?: p.purchasePrice
                    val updatedSell = overrideSellingPrice?.takeIf { it > 0.0 } ?: p.sellingPrice
                    p.copy(
                        stockQuantity = ns,
                        purchasePrice = updatedCost,
                        sellingPrice = updatedSell
                    ).also { matchedProd = it }
                } else p
            }
            val mv = StockMovementDto(
                id = "local-mv-${UUID.randomUUID()}",
                businessId = bizId,
                productId = resolvedProdId,
                movementType = type,
                quantityDelta = delta,
                stockAfter = stockAfter,
                note = note,
                createdAt = entryIso
            )
            val newVoucher = if (delta > 0.0) {
                matchedProd?.let { mp ->
                    val unitCost = overridePurchasePrice ?: mp.purchasePrice ?: 0.0
                    val unitSell = overrideSellingPrice ?: mp.sellingPrice
                    StockEntryVoucherDto(
                        id = "stk-v-${UUID.randomUUID()}",
                        voucherNumber = voucherNo,
                        businessId = bizId,
                        productId = resolvedProdId,
                        productName = mp.name,
                        categoryName = mp.categoryName,
                        unit = mp.unit,
                        entryType = "stock_in",
                        quantity = delta,
                        unitPurchasePrice = unitCost,
                        unitSellingPrice = unitSell,
                        totalCostValue = CurrencyFormatter.round2(delta * unitCost),
                        totalSellingValue = CurrencyFormatter.round2(delta * unitSell),
                        supplierOrSource = "",
                        note = note.ifBlank { "Stock In" },
                        createdAt = entryIso
                    )
                }
            } else null
            createdVoucher = newVoucher

            val isBnLang = userPrefs.value.languageCode == "bn"
            val stkAlert = newVoucher?.let { v ->
                val qtyStr = if (v.quantity % 1.0 == 0.0) v.quantity.toInt().toString() else v.quantity.toString()
                val vSpec = ProductSpecUtils.parseSpec(ProductSpecUtils.mergeDescriptionSpecs(v.note, matchedProd?.description.orEmpty()))
                val cInfo = when {
                    vSpec.colorStock.isNotEmpty() -> vSpec.colorStock.entries.joinToString(", ") { "${it.key}:${it.value}" }
                    vSpec.color.isNotBlank() -> vSpec.color
                    else -> ""
                }
                ActivityAlertItem(
                    id = "app-stk-${v.id}",
                    type = "stock",
                    source = "app",
                    title = "স্টক এন্ট্রি হয়েছে",
                    subtitle = "${ProductSpecUtils.stripSpecSuffix(v.productName)} • +${DateUtils.localizeDigits(qtyStr, "bn")} পিস" +
                        (if (cInfo.isNotBlank()) " • $cInfo" else ""),
                    amountText = CurrencyFormatter.bdtLocalized(if (v.totalCostValue > 0.0) v.totalCostValue else v.totalSellingValue, "bn"),
                    timestampIso = v.createdAt,
                    isRead = false,
                    stockVoucher = v
                )
            }
            s.copy(
                products = updatedProducts,
                stockMovements = listOf(mv) + s.stockMovements,
                stockVouchers = if (newVoucher != null) listOf(newVoucher) + s.stockVouchers else s.stockVouchers,
                aiTopPopupStockVoucher = newVoucher ?: s.aiTopPopupStockVoucher,
                aiTopPopupSource = if (newVoucher != null) "app" else s.aiTopPopupSource,
                aiTopPopupInvoice = if (newVoucher != null) null else s.aiTopPopupInvoice,
                activityAlerts = if (stkAlert != null) (listOf(stkAlert) + s.activityAlerts).distinctBy { it.id }.take(60) else s.activityAlerts,
                unreadActivityCount = if (stkAlert != null) s.unreadActivityCount + 1 else s.unreadActivityCount,
                message = strings().msgStockUpdated
            )
        }
        createdVoucher?.let { onVoucherCreated?.invoke(it) }
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "ADJUST_STOCK",
                    targetId = resolvedProdId,
                    movementType = type,
                    quantity = delta,
                    purchasePrice = overridePurchasePrice?.takeIf { it > 0.0 } ?: -1.0,
                    note = note
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    // POS Cart Operations
    fun addToPosCart(product: ProductDto) {
        _uiState.update { state ->
            val existing = state.posCart.indexOfFirst { it.product.id == product.id }
            val updated = if (existing >= 0) {
                state.posCart.toMutableList().apply {
                    val cur = this[existing]
                    this[existing] = cur.copy(quantity = cur.quantity + 1)
                }
            } else {
                state.posCart + PosCartItem(
                    product = product,
                    quantity = 1.0,
                    unitPrice = product.sellingPrice,
                    purchasePrice = (product.purchasePrice ?: 0.0).coerceAtLeast(0.0)
                )
            }
            state.copy(posCart = updated)
        }
    }

    fun addCustomToPosCart(
        name: String,
        quantity: Double,
        unitPrice: Double,
        purchasePrice: Double = 0.0
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank() || !quantity.isFinite() || quantity <= 0.0 || !unitPrice.isFinite() || unitPrice < 0.0) return
        val cleanQty = CurrencyFormatter.round2(quantity)
        val cleanPrice = CurrencyFormatter.round2(unitPrice)
        val cleanCost = if (purchasePrice.isFinite() && purchasePrice >= 0.0) CurrencyFormatter.round2(purchasePrice) else 0.0
        val customProd = ProductDto(
            id = "local-custom-${UUID.randomUUID()}",
            name = cleanName,
            sku = HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU,
            sellingPrice = cleanPrice,
            unit = "Pcs",
            purchasePrice = cleanCost
        )
        _uiState.update { state ->
            state.copy(
                posCart = state.posCart + PosCartItem(
                    product = customProd,
                    quantity = cleanQty,
                    unitPrice = cleanPrice,
                    purchasePrice = cleanCost,
                    customName = cleanName
                )
            )
        }
    }

    fun updatePosCartItem(
        productId: String,
        quantity: Double,
        unitPrice: Double,
        discount: Double,
        customName: String? = null,
        purchasePrice: Double? = null
    ) {
        if (!quantity.isFinite()) return
        val cleanPrice = if (unitPrice.isFinite() && unitPrice >= 0.0) unitPrice else 0.0
        val cleanDiscount = if (discount.isFinite() && discount >= 0.0) discount else 0.0
        _uiState.update { state ->
            val updated = if (quantity <= 0) {
                state.posCart.filterNot { it.product.id == productId }
            } else {
                state.posCart.map {
                    if (it.product.id == productId) {
                        val isCustom = it.product.id.startsWith("local-custom-")
                        val allowedPrice = if (isCustom || state.capabilities.canEditSalePrice) cleanPrice else it.product.sellingPrice
                        val allowedCost = if (purchasePrice != null && purchasePrice.isFinite() && purchasePrice >= 0.0 && (state.capabilities.canViewPurchasePrice || isCustom)) {
                            CurrencyFormatter.round2(purchasePrice)
                        } else {
                            it.purchasePrice
                        }
                        it.copy(
                            quantity = quantity,
                            unitPrice = allowedPrice,
                            purchasePrice = allowedCost,
                            discountAmount = cleanDiscount,
                            customName = customName ?: it.customName
                        )
                    } else it
                }
            }
            state.copy(posCart = updated)
        }
    }

    fun selectPosCustomer(customer: CustomerDto?) {
        _uiState.update { it.copy(selectedCustomer = customer) }
    }

    fun completePosSale(
        walkInName: String,
        walkInPhone: String,
        overallDiscount: Double,
        vatPercent: Double,
        paidAmount: Double,
        paymentMethod: String,
        notes: String,
        saleDateKey: String = _uiState.value.selectedDateKey,
        onInvoiceReady: (InvoiceDto?) -> Unit
    ) {
        val state = _uiState.value
        val activeBiz = state.activeBusiness
        if (activeBiz == null) {
            showError("No active business profile loaded.")
            return
        }
        val bizId = activeBiz.id
        if (state.posCart.isEmpty()) {
            showError(strings().emptyCartHint)
            return
        }

        val cartSnapshot = state.posCart
        val customerRes = resolveOrPrepareCustomerForSale(
            bizId = bizId,
            selectedCustomer = state.selectedCustomer,
            inputName = walkInName,
            inputPhone = walkInPhone,
            existingCustomers = state.customers
        )
        val shouldCreateNewCustomer = customerRes.shouldCreateNew
        val newLocalCustId = customerRes.newLocalCustId
        val resolvedCustId = customerRes.resolvedCustId
        val resolvedName = customerRes.displayName
        val resolvedPhone = customerRes.displayPhone
        val saleDateIso = DateUtils.toSaleTimestampOrNullIfToday(saleDateKey) ?: nowUtcIso()

        val cleanOverallDiscount = (overallDiscount.takeIf { it.isFinite() } ?: 0.0).coerceAtLeast(0.0)
        val cleanVatPercent = (vatPercent.takeIf { it.isFinite() } ?: 0.0).coerceAtLeast(0.0)
        val subtotal = CurrencyFormatter.round2(cartSnapshot.sumOf { it.quantity * it.unitPrice })
        val itemDiscTotal = CurrencyFormatter.round2(cartSnapshot.sumOf { it.discountAmount })
        val netBeforeVat = (subtotal - itemDiscTotal - cleanOverallDiscount).coerceAtLeast(0.0)
        val vatAmount = CurrencyFormatter.round2(netBeforeVat * (cleanVatPercent / 100.0))
        val grandTotal = CurrencyFormatter.round2((netBeforeVat + vatAmount).coerceAtLeast(0.0))
        val safePaid = (paidAmount.takeIf { it.isFinite() } ?: grandTotal).coerceIn(0.0, grandTotal)
        val dueAmount = CurrencyFormatter.round2((grandTotal - safePaid).coerceAtLeast(0.0))
        val cogs = CurrencyFormatter.round2(cartSnapshot.sumOf { it.quantity * it.purchasePrice.coerceAtLeast(0.0) })
        val totalProfit = CurrencyFormatter.round2((grandTotal - vatAmount) - cogs)

        val localSaleId = "local-sale-${UUID.randomUUID()}"
        val localInvoiceId = "local-inv-${UUID.randomUUID()}"
        val dateStamp = SimpleDateFormat("yyMMdd", Locale.US).format(Date())
        val invSuffix = UUID.randomUUID().toString().replace("-", "").take(5).uppercase()
        val invNo = "HN-$dateStamp-$invSuffix"

        val localSale = SaleDto(
            id = localSaleId,
            businessId = bizId,
            customerId = resolvedCustId,
            customerName = resolvedName,
            customerPhone = resolvedPhone,
            invoiceNumber = invNo,
            subtotal = subtotal,
            overallDiscount = cleanOverallDiscount,
            vatAmount = vatAmount,
            grandTotal = grandTotal,
            paidAmount = safePaid,
            dueAmount = dueAmount,
            costOfGoodsSold = if (state.capabilities.canViewProfit) cogs else null,
            totalProfit = if (state.capabilities.canViewProfit) totalProfit else null,
            paymentMethod = paymentMethod,
            status = "completed",
            createdAt = saleDateIso
        )

        val localInvoice = InvoiceDto(
            id = localInvoiceId,
            businessId = bizId,
            saleId = localSaleId,
            invoiceNumber = invNo,
            businessName = activeBiz.name,
            businessAddress = activeBiz.address,
            businessPhone = activeBiz.phone,
            businessLogoUrl = activeBiz.logoUrl,
            customerName = resolvedName,
            customerPhone = resolvedPhone,
            itemsSnapshot = cartSnapshot.map {
                InvoiceLineItemDto(
                    productName = it.customName.ifBlank { it.product.name },
                    quantity = it.quantity,
                    unit = it.product.unit,
                    unitPrice = it.unitPrice,
                    discount = it.discountAmount,
                    lineTotal = it.lineTotal
                )
            },
            subtotal = subtotal,
            discountTotal = itemDiscTotal + cleanOverallDiscount,
            vatAmount = vatAmount,
            grandTotal = grandTotal,
            paidAmount = safePaid,
            dueAmount = dueAmount,
            paymentMethod = paymentMethod,
            issuedAt = saleDateIso
        )

        val qtyDeductedByProdId = mutableMapOf<String, Double>()
        cartSnapshot.forEach { item ->
            val isCustom = item.product.sku == HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU || item.product.id.startsWith("local-custom-")
            if (!isCustom) {
                val pid = offlineStore.resolveAlias(bizId, item.product.id) ?: item.product.id
                qtyDeductedByProdId[pid] = (qtyDeductedByProdId[pid] ?: 0.0) + item.quantity
            }
        }

        recomputeAndPersistSnapshot { s ->
            val newMovements = mutableListOf<StockMovementDto>()
            val updatedProducts = s.products.map { p ->
                val resolvedP = offlineStore.resolveAlias(bizId, p.id) ?: p.id
                val ded = qtyDeductedByProdId[resolvedP] ?: qtyDeductedByProdId[p.id] ?: 0.0
                if (ded > 0.0) {
                    val after = (p.stockQuantity - ded).coerceAtLeast(0.0)
                    newMovements.add(
                        StockMovementDto(
                            id = "local-mv-${UUID.randomUUID()}",
                            businessId = bizId,
                            productId = resolvedP,
                            movementType = "sale",
                            quantityDelta = -ded,
                            stockAfter = after,
                            note = "Invoice $invNo",
                            createdAt = saleDateIso
                        )
                    )
                    p.copy(stockQuantity = after)
                } else p
            }

            val updatedCustomers = when {
                shouldCreateNewCustomer && newLocalCustId != null -> {
                    val createdCust = CustomerDto(
                        id = newLocalCustId,
                        businessId = bizId,
                        name = resolvedName,
                        phone = resolvedPhone,
                        address = "",
                        openingBalance = 0.0,
                        currentDue = dueAmount,
                        createdAt = saleDateIso
                    )
                    (s.customers + createdCust).sortedBy { it.name.lowercase() }
                }
                resolvedCustId != null && (dueAmount > 0.0 || resolvedPhone.isNotBlank()) -> {
                    s.customers.map { c ->
                        if (c.id == customerRes.matchedCustomer?.id || c.id == resolvedCustId) {
                            c.copy(
                                currentDue = c.currentDue + dueAmount,
                                phone = c.phone.ifBlank { resolvedPhone }
                            )
                        } else c
                    }
                }
                else -> s.customers
            }

            val newPayments = if (safePaid > 0.0) {
                listOf(
                    PaymentDto(
                        id = "local-pay-${UUID.randomUUID()}",
                        businessId = bizId,
                        partyType = "customer",
                        customerId = resolvedCustId,
                        partyName = resolvedName,
                        direction = "in",
                        amount = safePaid,
                        paymentMethod = paymentMethod,
                        receiptNumber = "RCP-$invNo",
                        referenceNote = "Sale payment",
                        createdAt = saleDateIso
                    )
                ) + s.payments
            } else s.payments

            alertedInvoiceNumbers.add(invNo)
            val appSaleAlert = ActivityAlertItem(
                id = "app-sale-$localInvoiceId",
                type = "sale",
                source = "app",
                title = "বিক্রি সম্পন্ন • $invNo",
                subtitle = buildSaleAlertSummary(localInvoice, true),
                amountText = CurrencyFormatter.bdtLocalized(localInvoice.grandTotal, "bn"),
                timestampIso = saleDateIso,
                isRead = false,
                invoice = localInvoice
            )
            s.copy(
                isBusy = false,
                posCart = emptyList(),
                selectedCustomer = null,
                products = updatedProducts,
                customers = updatedCustomers,
                sales = listOf(localSale) + s.sales,
                invoices = listOf(localInvoice) + s.invoices,
                stockMovements = newMovements + s.stockMovements,
                payments = newPayments,
                lastCompletedInvoice = localInvoice,
                aiTopPopupInvoice = localInvoice,
                aiTopPopupSource = "app",
                aiTopPopupStockVoucher = null,
                activityAlerts = (listOf(appSaleAlert) + s.activityAlerts).distinctBy { it.id }.take(60),
                unreadActivityCount = s.unreadActivityCount + 1,
                message = strings().saleCompletedSuccess
            )
        }

        onInvoiceReady(localInvoice)

        viewModelScope.launch(Dispatchers.IO) {
            if (shouldCreateNewCustomer && newLocalCustId != null) {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "CREATE_CUSTOMER",
                        localId = newLocalCustId,
                        name = resolvedName,
                        phone = resolvedPhone,
                        address = "",
                        amount = 0.0,
                        note = "auto_from_sale"
                    )
                )
            }
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_SALE",
                    localId = localSaleId,
                    secondaryLocalId = localInvoiceId,
                    referenceNo = invNo,
                    customerId = resolvedCustId,
                    partyName = resolvedName,
                    partyPhone = resolvedPhone,
                    saleItems = cartSnapshot.map { item ->
                        val isCustom = item.product.sku == HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU || item.product.id.startsWith("local-custom-")
                        val pid = if (isCustom) "" else (offlineStore.resolveAlias(bizId, item.product.id) ?: item.product.id)
                        PendingSaleItemPayload(
                            productId = pid,
                            customName = item.customName.ifBlank { item.product.name }.trim(),
                            quantity = item.quantity,
                            unitPrice = item.unitPrice,
                            purchasePrice = item.purchasePrice.coerceAtLeast(0.0),
                            discountAmount = item.discountAmount
                        )
                    },
                    discount = cleanOverallDiscount,
                    vatPercent = cleanVatPercent,
                    paidAmount = safePaid,
                    paymentMethod = paymentMethod,
                    note = notes,
                    saleDateIso = saleDateIso
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    // Purchase Cart Operations
    fun addToPurchaseCart(product: ProductDto) {
        _uiState.update { state ->
            val idx = state.purchaseCart.indexOfFirst { it.product.id == product.id }
            val updated = if (idx >= 0) {
                state.purchaseCart.toMutableList().apply {
                    this[idx] = this[idx].copy(quantity = this[idx].quantity + 1)
                }
            } else {
                state.purchaseCart + PurchaseCartItem(product = product, quantity = 1.0, purchasePrice = product.purchasePrice ?: 0.0)
            }
            state.copy(purchaseCart = updated)
        }
    }

    fun updatePurchaseCartItem(productId: String, qty: Double, cost: Double) {
        _uiState.update { state ->
            val updated = if (qty <= 0) {
                state.purchaseCart.filterNot { it.product.id == productId }
            } else {
                state.purchaseCart.map {
                    if (it.product.id == productId) it.copy(quantity = qty, purchasePrice = cost) else it
                }
            }
            state.copy(purchaseCart = updated)
        }
    }

    fun completePurchase(supplier: SupplierDto?, discount: Double, paid: Double, method: String, notes: String) {
        val state = _uiState.value
        val bizId = state.activeBusiness?.id ?: return
        if (state.purchaseCart.isEmpty()) {
            showError("Add products to purchase.")
            return
        }
        val cartSnapshot = state.purchaseCart
        val resolvedSupId = supplier?.id?.let { offlineStore.resolveAlias(bizId, it) ?: it }
        val supName = supplier?.name ?: "General Supplier"
        val supPhone = supplier?.phone.orEmpty()
        val nowIso = nowUtcIso()

        val cleanDiscount = if (discount.isFinite() && discount >= 0.0) CurrencyFormatter.round2(discount) else 0.0
        val subtotal = CurrencyFormatter.round2(cartSnapshot.sumOf { it.quantity * it.purchasePrice })
        val grandTotal = CurrencyFormatter.round2((subtotal - cleanDiscount).coerceAtLeast(0.0))
        val cleanPaid = if (paid.isFinite() && paid >= 0.0) CurrencyFormatter.round2(paid.coerceIn(0.0, grandTotal)) else grandTotal
        val dueAmount = CurrencyFormatter.round2((grandTotal - cleanPaid).coerceAtLeast(0.0))
        val localPurId = "local-pur-${UUID.randomUUID()}"
        val purNo = "PUR-${SimpleDateFormat("yyMMdd", Locale.US).format(Date())}-${UUID.randomUUID().toString().take(5).uppercase()}"

        val localPurchase = PurchaseDto(
            id = localPurId,
            businessId = bizId,
            supplierId = resolvedSupId,
            supplierName = supName,
            supplierPhone = supPhone,
            purchaseNumber = purNo,
            subtotal = subtotal,
            discountAmount = cleanDiscount,
            grandTotal = grandTotal,
            paidAmount = cleanPaid,
            dueAmount = dueAmount,
            paymentMethod = method,
            status = "completed",
            createdAt = nowIso
        )

        val addByProdId = mutableMapOf<String, Pair<Double, Double>>()
        cartSnapshot.forEach { item ->
            val pid = offlineStore.resolveAlias(bizId, item.product.id) ?: item.product.id
            val prevQty = addByProdId[pid]?.first ?: 0.0
            addByProdId[pid] = (prevQty + item.quantity) to item.purchasePrice
        }

        recomputeAndPersistSnapshot { s ->
            val newMovements = mutableListOf<StockMovementDto>()
            val newVouchers = mutableListOf<StockEntryVoucherDto>()
            val purShort = purNo.removePrefix("PUR-")
            val updatedProducts = s.products.map { p ->
                val resolvedP = offlineStore.resolveAlias(bizId, p.id) ?: p.id
                val entry = addByProdId[resolvedP] ?: addByProdId[p.id]
                if (entry != null) {
                    val after = p.stockQuantity + entry.first
                    newMovements.add(
                        StockMovementDto(
                            id = "local-mv-${UUID.randomUUID()}",
                            businessId = bizId,
                            productId = resolvedP,
                            movementType = "purchase",
                            quantityDelta = entry.first,
                            stockAfter = after,
                            note = "Purchase $purNo",
                            createdAt = nowIso
                        )
                    )
                    newVouchers.add(
                        StockEntryVoucherDto(
                            id = "stk-v-${UUID.randomUUID()}",
                            voucherNumber = "STK-$purShort",
                            businessId = bizId,
                            productId = resolvedP,
                            productName = p.name,
                            categoryName = p.categoryName,
                            unit = p.unit,
                            entryType = "purchase",
                            quantity = entry.first,
                            unitPurchasePrice = entry.second,
                            unitSellingPrice = p.sellingPrice,
                            totalCostValue = CurrencyFormatter.round2(entry.first * entry.second),
                            totalSellingValue = CurrencyFormatter.round2(entry.first * p.sellingPrice),
                            supplierOrSource = supName,
                            note = notes.ifBlank { "Purchase $purNo" },
                            createdAt = nowIso
                        )
                    )
                    p.copy(stockQuantity = after, purchasePrice = entry.second)
                } else p
            }

            val updatedSuppliers = if (resolvedSupId != null && dueAmount > 0.0) {
                s.suppliers.map { sup ->
                    if (sup.id == supplier.id || sup.id == resolvedSupId) {
                        sup.copy(currentDue = sup.currentDue + dueAmount)
                    } else sup
                }
            } else s.suppliers

            val newPayments = if (cleanPaid > 0.0) {
                listOf(
                    PaymentDto(
                        id = "local-pay-${UUID.randomUUID()}",
                        businessId = bizId,
                        partyType = "supplier",
                        supplierId = resolvedSupId,
                        partyName = supName,
                        direction = "out",
                        amount = cleanPaid,
                        paymentMethod = method,
                        receiptNumber = "PAY-$purNo",
                        referenceNote = "Supplier purchase payment",
                        createdAt = nowIso
                    )
                ) + s.payments
            } else s.payments

            val isBnLang = userPrefs.value.languageCode == "bn"
            val purVoucher = newVouchers.firstOrNull()
            val purAlert = purVoucher?.let { v ->
                val qtyStr = if (v.quantity % 1.0 == 0.0) v.quantity.toInt().toString() else v.quantity.toString()
                ActivityAlertItem(
                    id = "app-pur-${v.id}",
                    type = "stock",
                    source = "app",
                    title = "পণ্য ক্রয় / স্টক • $purNo",
                    subtitle = "${ProductSpecUtils.stripSpecSuffix(v.productName)} • +${DateUtils.localizeDigits(qtyStr, "bn")} পিস",
                    amountText = CurrencyFormatter.bdtLocalized(v.totalCostValue, "bn"),
                    timestampIso = v.createdAt,
                    isRead = false,
                    stockVoucher = v
                )
            }
            s.copy(
                isBusy = false,
                purchaseCart = emptyList(),
                products = updatedProducts,
                suppliers = updatedSuppliers,
                purchases = listOf(localPurchase) + s.purchases,
                stockMovements = newMovements + s.stockMovements,
                stockVouchers = newVouchers + s.stockVouchers,
                aiTopPopupStockVoucher = purVoucher ?: s.aiTopPopupStockVoucher,
                aiTopPopupSource = if (purVoucher != null) "app" else s.aiTopPopupSource,
                aiTopPopupInvoice = if (purVoucher != null) null else s.aiTopPopupInvoice,
                activityAlerts = if (purAlert != null) (listOf(purAlert) + s.activityAlerts).distinctBy { it.id }.take(60) else s.activityAlerts,
                unreadActivityCount = if (purAlert != null) s.unreadActivityCount + 1 else s.unreadActivityCount,
                payments = newPayments,
                message = strings().msgPurchaseSaved
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_PURCHASE",
                    localId = localPurId,
                    referenceNo = purNo,
                    supplierId = resolvedSupId,
                    partyName = supName,
                    partyPhone = supPhone,
                    purchaseItems = cartSnapshot.map { item ->
                        val pid = offlineStore.resolveAlias(bizId, item.product.id) ?: item.product.id
                        PendingPurchaseItemPayload(
                            productId = pid,
                            quantity = item.quantity,
                            purchasePrice = item.purchasePrice
                        )
                    },
                    discount = cleanDiscount,
                    paidAmount = cleanPaid,
                    paymentMethod = method,
                    note = notes
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun processSaleReturn(saleId: String, productId: String, qty: Double, refund: Double, reason: String) {
        if (!qty.isFinite() || qty <= 0.0 || !refund.isFinite() || refund < 0.0) return
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val resolvedSaleId = offlineStore.resolveAlias(bizId, saleId) ?: saleId
        val resolvedProdId = offlineStore.resolveAlias(bizId, productId) ?: productId
        val nowIso = nowUtcIso()
        val retNo = "SR-${UUID.randomUUID().toString().take(5).uppercase()}"

        recomputeAndPersistSnapshot { s ->
            val targetSale = s.sales.firstOrNull { it.id == saleId || it.id == resolvedSaleId }
            val updatedProducts = s.products.map { p ->
                if (p.id == productId || p.id == resolvedProdId) {
                    p.copy(stockQuantity = p.stockQuantity + qty)
                } else p
            }
            val updatedCustomers = if (targetSale?.customerId != null && refund > 0.0) {
                s.customers.map { c ->
                    if (c.id == targetSale.customerId) {
                        c.copy(currentDue = (c.currentDue - refund).coerceAtLeast(0.0))
                    } else c
                }
            } else s.customers

            val newRet = SaleReturnDto(
                id = "local-ret-${UUID.randomUUID()}",
                saleId = resolvedSaleId,
                productId = resolvedProdId,
                returnNumber = retNo,
                quantity = qty,
                refundAmount = refund,
                reason = reason,
                createdAt = nowIso
            )
            s.copy(
                products = updatedProducts,
                customers = updatedCustomers,
                salesReturns = listOf(newRet) + s.salesReturns,
                message = "Return processed & stock restored"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "SALE_RETURN",
                    saleId = resolvedSaleId,
                    targetId = resolvedProdId,
                    quantity = qty,
                    amount = refund,
                    note = reason
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun addExpense(category: String, amount: Double, date: String, method: String, desc: String) {
        if (!amount.isFinite() || amount <= 0.0) return
        val cleanAmount = CurrencyFormatter.round2(amount)
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val localId = "local-exp-${UUID.randomUUID()}"
        val newExp = ExpenseDto(
            id = localId,
            businessId = bizId,
            category = category,
            amount = cleanAmount,
            expenseDate = date,
            paymentMethod = method,
            description = desc,
            createdAt = nowUtcIso()
        )
        recomputeAndPersistSnapshot { s ->
            val expAlert = ActivityAlertItem(
                id = "app-exp-$localId",
                type = "expense",
                source = "app",
                title = "নতুন খরচ যোগ হয়েছে",
                subtitle = listOf(category, desc).filter { it.isNotBlank() }.joinToString(" • "),
                amountText = CurrencyFormatter.bdtLocalized(cleanAmount, "bn"),
                timestampIso = newExp.createdAt ?: date,
                isRead = false,
                expense = newExp
            )
            s.copy(
                expenses = listOf(newExp) + s.expenses,
                activityAlerts = (listOf(expAlert) + s.activityAlerts).distinctBy { it.id }.take(60),
                unreadActivityCount = s.unreadActivityCount + 1,
                message = strings().msgExpenseSaved
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_EXPENSE",
                    localId = localId,
                    category = category,
                    amount = cleanAmount,
                    dateStr = date,
                    paymentMethod = method,
                    note = desc
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun updateExpense(
        expenseId: String,
        category: String,
        amount: Double,
        date: String,
        method: String,
        desc: String
    ) {
        if (expenseId.isBlank() || !amount.isFinite() || amount <= 0.0) return
        val cleanAmount = CurrencyFormatter.round2(amount)
        val cleanCategory = category.trim()
        val cleanDate = date.trim()
        val cleanMethod = method.trim().ifBlank { "cash" }
        val cleanDesc = desc.trim()
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val isBn = userPrefs.value.languageCode == "bn"
        recomputeAndPersistSnapshot { s ->
            s.copy(
                expenses = s.expenses.map { e ->
                    if (e.id == expenseId) {
                        e.copy(
                            category = cleanCategory,
                            amount = cleanAmount,
                            expenseDate = cleanDate,
                            paymentMethod = cleanMethod,
                            description = cleanDesc
                        )
                    } else e
                },
                message = if (isBn) "খরচ আপডেট হয়েছে" else "Expense updated"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val resolvedId = offlineStore.resolveAlias(bizId, expenseId) ?: expenseId
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "UPDATE_EXPENSE",
                    targetId = resolvedId,
                    category = cleanCategory,
                    amount = cleanAmount,
                    dateStr = cleanDate,
                    paymentMethod = cleanMethod,
                    note = cleanDesc
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun deleteExpense(expenseId: String) {
        if (expenseId.isBlank()) return
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val isBn = userPrefs.value.languageCode == "bn"
        recomputeAndPersistSnapshot { s ->
            s.copy(
                expenses = s.expenses.filterNot { it.id == expenseId },
                message = if (isBn) "খরচ মুছে ফেলা হয়েছে" else "Expense deleted"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val resolvedId = offlineStore.resolveAlias(bizId, expenseId) ?: expenseId
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "DELETE_EXPENSE",
                    targetId = resolvedId
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun addIncome(category: String, amount: Double, date: String, method: String, desc: String) {
        if (!amount.isFinite() || amount <= 0.0) return
        val cleanAmount = CurrencyFormatter.round2(amount)
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val localId = "local-inc-${UUID.randomUUID()}"
        val newInc = IncomeDto(
            id = localId,
            businessId = bizId,
            category = category,
            amount = cleanAmount,
            incomeDate = date,
            paymentMethod = method,
            description = desc,
            createdAt = nowUtcIso()
        )
        recomputeAndPersistSnapshot { s ->
            s.copy(
                incomeList = listOf(newInc) + s.incomeList,
                message = strings().msgIncomeSaved
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_INCOME",
                    localId = localId,
                    category = category,
                    amount = cleanAmount,
                    dateStr = date,
                    paymentMethod = method,
                    note = desc
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun addManualProfit(title: String, amount: Double, date: String, method: String, desc: String) {
        val lang = userPrefs.value.languageCode
        val cat = com.example.core.util.FinanceMetricsHelper.formatProfitCategory(title, lang)
        addIncome(category = cat, amount = amount, date = date, method = method, desc = desc)
    }

    fun addManualLoss(title: String, amount: Double, date: String, method: String, desc: String) {
        val lang = userPrefs.value.languageCode
        val cat = com.example.core.util.FinanceMetricsHelper.formatLossCategory(title, lang)
        addExpense(category = cat, amount = amount, date = date, method = method, desc = desc)
    }

    fun recordPayment(partyType: String, partyId: String, amount: Double, method: String, note: String) {
        if (!amount.isFinite() || amount <= 0.0) return
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val resolvedPartyId = offlineStore.resolveAlias(bizId, partyId) ?: partyId
        val localId = "local-pay-${UUID.randomUUID()}"
        val rcp = "PMT-${UUID.randomUUID().toString().take(6).uppercase()}"
        val nowIso = nowUtcIso()

        recomputeAndPersistSnapshot { s ->
            val targetCust = if (partyType == "customer") {
                s.customers.firstOrNull { it.id == partyId || it.id == resolvedPartyId }
            } else null
            val partyName = if (partyType == "customer") {
                targetCust?.name.orEmpty()
            } else {
                s.suppliers.firstOrNull { it.id == partyId || it.id == resolvedPartyId }?.name.orEmpty()
            }
            val custPhoneNorm = targetCust?.phone?.filter { it.isDigit() }.orEmpty()
            fun matchesTargetCustomer(saleCustId: String?, salePhone: String, saleName: String): Boolean {
                if (!saleCustId.isNullOrBlank() && (saleCustId == partyId || saleCustId == resolvedPartyId)) return true
                if (custPhoneNorm.length >= 6 && salePhone.filter { it.isDigit() } == custPhoneNorm) return true
                return partyName.isNotBlank() && saleName.equals(partyName, ignoreCase = true)
            }
            val linkedSalesDue = if (partyType == "customer") {
                s.sales
                    .filter { it.dueAmount > 0.009 && matchesTargetCustomer(it.customerId, it.customerPhone, it.customerName) }
                    .sumOf { it.dueAmount }
            } else 0.0
            val prevDue = maxOf(targetCust?.currentDue ?: 0.0, linkedSalesDue)
            val nextDue = (prevDue - amount).coerceAtLeast(0.0)

            val updatedCustomers = if (partyType == "customer") {
                s.customers.map { c ->
                    if (c.id == partyId || c.id == resolvedPartyId) {
                        c.copy(currentDue = CurrencyFormatter.round2((maxOf(c.currentDue, linkedSalesDue) - amount).coerceAtLeast(0.0)))
                    } else c
                }
            } else s.customers

            // Settle unpaid sales & invoices (oldest-first FIFO) so dashboard, sales report & invoices update instantly
            var remainingToSettle = amount
            val settledSaleAmounts = mutableMapOf<String, Double>()
            val updatedSales = if (partyType == "customer") {
                val dueSaleIdsChrono = s.sales
                    .filter { it.dueAmount > 0.009 && matchesTargetCustomer(it.customerId, it.customerPhone, it.customerName) }
                    .sortedBy { it.createdAt.orEmpty() }
                    .map { it.id }
                dueSaleIdsChrono.forEach { saleId ->
                    if (remainingToSettle <= 0.009) return@forEach
                    val sale = s.sales.firstOrNull { it.id == saleId } ?: return@forEach
                    val applied = minOf(remainingToSettle, sale.dueAmount)
                    settledSaleAmounts[saleId] = applied
                    remainingToSettle = (remainingToSettle - applied).coerceAtLeast(0.0)
                }
                if (settledSaleAmounts.isEmpty()) s.sales
                else s.sales.map { sale ->
                    val applied = settledSaleAmounts[sale.id]
                    if (applied != null && applied > 0.0) {
                        sale.copy(
                            paidAmount = CurrencyFormatter.round2(sale.paidAmount + applied),
                            dueAmount = CurrencyFormatter.round2((sale.dueAmount - applied).coerceAtLeast(0.0))
                        )
                    } else sale
                }
            } else s.sales

            val updatedInvoices = if (partyType == "customer" && settledSaleAmounts.isNotEmpty()) {
                s.invoices.map { inv ->
                    val applied = settledSaleAmounts[inv.saleId]
                    if (applied != null && applied > 0.0) {
                        inv.copy(
                            paidAmount = CurrencyFormatter.round2(inv.paidAmount + applied),
                            dueAmount = CurrencyFormatter.round2((inv.dueAmount - applied).coerceAtLeast(0.0))
                        )
                    } else inv
                }
            } else s.invoices

            val updatedSuppliers = if (partyType == "supplier") {
                s.suppliers.map { sup ->
                    if (sup.id == partyId || sup.id == resolvedPartyId) {
                        sup.copy(currentDue = CurrencyFormatter.round2((sup.currentDue - amount).coerceAtLeast(0.0)))
                    } else sup
                }
            } else s.suppliers

            val newPayment = PaymentDto(
                id = localId,
                businessId = bizId,
                partyType = partyType,
                customerId = if (partyType == "customer") resolvedPartyId else null,
                supplierId = if (partyType == "supplier") resolvedPartyId else null,
                partyName = partyName,
                direction = if (partyType == "customer") "in" else "out",
                amount = amount,
                paymentMethod = method,
                receiptNumber = rcp,
                referenceNote = note,
                createdAt = nowIso
            )

            val lang = userPrefs.value.languageCode
            val feedbackMsg = if (partyType == "customer") {
                if (nextDue <= 0.01) {
                    if (lang == "bn") "$partyName-এর বাকি সম্পূর্ণ পরিশোধ হয়েছে।" else "$partyName's due is fully paid."
                } else {
                    if (lang == "bn") "পরিশোধ সফল! অবশিষ্ট বাকি: ${CurrencyFormatter.bdtLocalized(nextDue, lang)}"
                    else "Payment saved! Remaining due: ${CurrencyFormatter.bdtLocalized(nextDue, lang)}"
                }
            } else strings().msgPaymentSaved

            s.copy(
                customers = updatedCustomers,
                suppliers = updatedSuppliers,
                sales = updatedSales,
                invoices = updatedInvoices,
                payments = listOf(newPayment) + s.payments,
                message = feedbackMsg
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "RECORD_PAYMENT",
                    localId = localId,
                    partyType = partyType,
                    targetId = resolvedPartyId,
                    amount = amount,
                    paymentMethod = method,
                    note = note
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun payPayableDue(
        targetId: String,
        kind: String,
        partyName: String,
        supplierId: String?,
        amount: Double,
        method: String,
        note: String
    ) {
        if (!amount.isFinite() || amount <= 0.0) return
        val cleanAmt = CurrencyFormatter.round2(amount)
        if (cleanAmt <= 0.0) return
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val isBn = userPrefs.value.languageCode == "bn"
        val today = DateUtils.todayKey()
        val expLocalId = "local-exp-${UUID.randomUUID()}"
        val category = if (isBn) "পণ্য কেনা বাবত" else "Product Purchase"
        val cleanNote = note.trim().ifBlank {
            if (isBn) "$partyName-এর বাকি পরিশোধ" else "Payable due payment to $partyName"
        }
        val taggedDesc = "$cleanNote [PAYABLE:$targetId:$cleanAmt]"
        val nowIso = nowUtcIso()
        val newExp = ExpenseDto(
            id = expLocalId,
            businessId = bizId,
            category = category,
            amount = cleanAmt,
            expenseDate = today,
            paymentMethod = method,
            description = taggedDesc,
            createdAt = nowIso
        )
        val resolvedSupId = supplierId?.takeIf { it.isNotBlank() }?.let { offlineStore.resolveAlias(bizId, it) ?: it }
        val payLocalId = "local-pay-${UUID.randomUUID()}"

        recomputeAndPersistSnapshot { s ->
            val updatedSuppliers = if (!resolvedSupId.isNullOrBlank()) {
                s.suppliers.map { sup ->
                    if (sup.id == supplierId || sup.id == resolvedSupId) {
                        sup.copy(currentDue = CurrencyFormatter.round2((sup.currentDue - cleanAmt).coerceAtLeast(0.0)))
                    } else sup
                }
            } else s.suppliers

            val updatedPurchases = if (kind == "purchase") {
                s.purchases.map { p ->
                    if (p.id == targetId) {
                        p.copy(
                            paidAmount = CurrencyFormatter.round2(p.paidAmount + cleanAmt),
                            dueAmount = CurrencyFormatter.round2((p.dueAmount - cleanAmt).coerceAtLeast(0.0))
                        )
                    } else p
                }
            } else s.purchases

            val expAlert = ActivityAlertItem(
                id = "app-exp-$expLocalId",
                type = "expense",
                source = "app",
                title = "বাকি পরিশোধ (পণ্য কেনা বাবত)",
                subtitle = "$partyName • $cleanNote",
                amountText = CurrencyFormatter.bdtLocalized(cleanAmt, "bn"),
                timestampIso = nowIso,
                isRead = false,
                expense = newExp
            )

            s.copy(
                suppliers = updatedSuppliers,
                purchases = updatedPurchases,
                expenses = listOf(newExp) + s.expenses,
                activityAlerts = (listOf(expAlert) + s.activityAlerts).distinctBy { it.id }.take(60),
                unreadActivityCount = s.unreadActivityCount + 1,
                aiTopPopupExpense = newExp,
                aiTopPopupInvoice = null,
                aiTopPopupStockVoucher = null,
                aiTopPopupSource = "app",
                message = if (isBn) {
                    "${CurrencyFormatter.bdtLocalized(cleanAmt, "bn")} পরিশোধ হয়েছে — ক্যাশ থেকে বাদ ও দৈনিক খরচে (পণ্য কেনা বাবত) যোগ হয়েছে।"
                } else {
                    "${CurrencyFormatter.bdt(cleanAmt)} paid — deducted from cash and logged under Product Purchase expense."
                }
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_EXPENSE",
                    localId = expLocalId,
                    category = category,
                    amount = cleanAmt,
                    dateStr = today,
                    paymentMethod = method,
                    note = taggedDesc
                )
            )
            if (!resolvedSupId.isNullOrBlank()) {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "RECORD_PAYMENT",
                        localId = payLocalId,
                        partyType = "supplier",
                        targetId = resolvedSupId,
                        amount = cleanAmt,
                        paymentMethod = method,
                        note = cleanNote
                    )
                )
            }
            triggerSilentBackgroundSync()
        }
    }

    fun settleUnlinkedSaleDue(
        saleIds: List<String>,
        customerName: String,
        customerPhone: String,
        amount: Double,
        method: String,
        note: String
    ) {
        if (!amount.isFinite() || amount <= 0.0 || saleIds.isEmpty()) return
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val localId = "local-pay-${UUID.randomUUID()}"
        val rcp = "PMT-${UUID.randomUUID().toString().take(6).uppercase()}"
        val nowIso = nowUtcIso()
        val targetIdSet = saleIds.toSet()

        recomputeAndPersistSnapshot { s ->
            val targetSalesChrono = s.sales
                .filter { it.id in targetIdSet && it.dueAmount > 0.009 }
                .sortedBy { it.createdAt.orEmpty() }
            val totalDueBefore = targetSalesChrono.sumOf { it.dueAmount }
            var remainingToSettle = amount
            val settledSaleAmounts = mutableMapOf<String, Double>()

            targetSalesChrono.forEach { sale ->
                if (remainingToSettle <= 0.009) return@forEach
                val applied = minOf(remainingToSettle, sale.dueAmount)
                settledSaleAmounts[sale.id] = applied
                remainingToSettle = (remainingToSettle - applied).coerceAtLeast(0.0)
            }

            val updatedSales = if (settledSaleAmounts.isEmpty()) s.sales
            else s.sales.map { sale ->
                val applied = settledSaleAmounts[sale.id]
                if (applied != null && applied > 0.0) {
                    sale.copy(
                        paidAmount = CurrencyFormatter.round2(sale.paidAmount + applied),
                        dueAmount = CurrencyFormatter.round2((sale.dueAmount - applied).coerceAtLeast(0.0))
                    )
                } else sale
            }

            val updatedInvoices = if (settledSaleAmounts.isEmpty()) s.invoices
            else s.invoices.map { inv ->
                val applied = settledSaleAmounts[inv.saleId]
                if (applied != null && applied > 0.0) {
                    inv.copy(
                        paidAmount = CurrencyFormatter.round2(inv.paidAmount + applied),
                        dueAmount = CurrencyFormatter.round2((inv.dueAmount - applied).coerceAtLeast(0.0))
                    )
                } else inv
            }

            val newPayment = PaymentDto(
                id = localId,
                businessId = bizId,
                partyType = "customer",
                customerId = null,
                supplierId = null,
                partyName = customerName.ifBlank { "Customer" },
                direction = "in",
                amount = CurrencyFormatter.round2(amount),
                paymentMethod = method,
                receiptNumber = rcp,
                referenceNote = note.ifBlank { "Due settlement" },
                createdAt = nowIso
            )

            val nextDue = CurrencyFormatter.round2((totalDueBefore - amount).coerceAtLeast(0.0))
            val lang = userPrefs.value.languageCode
            val displayName = customerName.ifBlank { if (lang == "bn") "কাস্টমার" else "Customer" }
            val feedbackMsg = if (nextDue <= 0.01) {
                if (lang == "bn") "$displayName-এর বাকি সম্পূর্ণ পরিশোধ হয়েছে।" else "$displayName's due is fully paid."
            } else {
                if (lang == "bn") "পরিশোধ সফল! অবশিষ্ট বাকি: ${CurrencyFormatter.bdtLocalized(nextDue, lang)}"
                else "Payment saved! Remaining due: ${CurrencyFormatter.bdtLocalized(nextDue, lang)}"
            }

            s.copy(
                sales = updatedSales,
                invoices = updatedInvoices,
                payments = listOf(newPayment) + s.payments,
                message = feedbackMsg
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val resolvedSaleIds = saleIds
                .map { offlineStore.resolveAlias(bizId, it) ?: it }
                .distinct()
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "SETTLE_UNLINKED_SALE_DUE",
                    localId = localId,
                    partyType = "customer",
                    partyName = customerName.ifBlank { "Customer" },
                    targetId = resolvedSaleIds.joinToString(","),
                    amount = CurrencyFormatter.round2(amount),
                    paymentMethod = method,
                    note = note.ifBlank { "Due settlement" }
                )
            )
            triggerSilentBackgroundSync()
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            repo.markNotificationRead(id)
            _uiState.update { state ->
                state.copy(notifications = state.notifications.map { if (it.id == id) it.copy(isRead = true) else it })
            }
        }
    }

    fun submitSubscriptionPayment(method: String, senderNumber: String, trxId: String, requestType: String = "new") {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        if (senderNumber.isBlank() || trxId.isBlank()) {
            showError("Enter both Sender Number and Transaction ID.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repo.submitSubscriptionPayment(bizId, method, senderNumber, trxId, requestType)
                .onSuccess {
                    _uiState.update { it.copy(isBusy = false, message = "Payment submitted for Super Admin review.") }
                    loadAccountContext()
                }
                .onFailure { e -> _uiState.update { it.copy(isBusy = false, error = e.message) } }
        }
    }

    fun adminReviewSubscription(requestId: String, action: String, reason: String = "") {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repo.adminReviewSubscription(requestId, action, reason)
                .onSuccess {
                    _uiState.update { it.copy(isBusy = false, message = "Subscription $action completed.") }
                    refreshSuperAdminData()
                }
                .onFailure { e -> _uiState.update { it.copy(isBusy = false, error = e.message) } }
        }
    }

    fun adminUpdateBusinessStatus(
        businessId: String,
        action: String,
        reason: String = "",
        durationMonths: Int? = null,
        onDone: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repo.adminUpdateBusinessStatus(businessId, action, reason, durationMonths)
                .onSuccess {
                    val label = when (action.lowercase()) {
                        "approve" -> "একাউন্টটি সফলভাবে অ্যাপ্রুভ করা হয়েছে।"
                        "renew" -> "সাবস্ক্রিপশন সফলভাবে রিনিউ করা হয়েছে।"
                        "block", "suspend" -> "একাউন্টটি ব্লক করা হয়েছে।"
                        "unblock" -> "একাউন্টটি আনব্লক করা হয়েছে।"
                        "reject" -> "একাউন্টটি রিজেক্ট করা হয়েছে।"
                        else -> "স্ট্যাটাস আপডেট হয়েছে।"
                    }
                    _uiState.update { it.copy(isBusy = false, message = label) }
                    refreshSuperAdminData()
                    onDone?.invoke()
                }
                .onFailure { e -> _uiState.update { it.copy(isBusy = false, error = e.message) } }
        }
    }

    fun adminResetUserPassword(userId: String, newPassword: String, onDone: (() -> Unit)? = null) {
        if (newPassword.length < 6) {
            showError("পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repo.adminResetUserPassword(userId, newPassword)
                .onSuccess {
                    _uiState.update { it.copy(isBusy = false, message = "ইউজার পাসওয়ার্ড সফলভাবে পরিবর্তন করা হয়েছে।") }
                    refreshSuperAdminData()
                    onDone?.invoke()
                }
                .onFailure { e -> _uiState.update { it.copy(isBusy = false, error = e.message) } }
        }
    }

    fun adminSendNotice(
        businessId: String?,
        userId: String?,
        title: String,
        message: String,
        onDone: (() -> Unit)? = null
    ) {
        if (message.isBlank()) {
            showError("নোটিসের লেখা লিখুন।")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repo.adminSendNotice(businessId, userId, title.ifBlank { "অ্যাডমিন নোটিস" }, message)
                .onSuccess {
                    _uiState.update { it.copy(isBusy = false, message = "নোটিস সফলভাবে পাঠানো হয়েছে।") }
                    refreshSuperAdminData()
                    onDone?.invoke()
                }
                .onFailure { e -> _uiState.update { it.copy(isBusy = false, error = e.message) } }
        }
    }

    fun adminDeleteClient(
        businessId: String,
        ownerId: String?,
        deleteOwner: Boolean = true,
        onDone: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repo.adminDeleteClient(businessId, deleteOwner)
                .onSuccess { deletedOwner ->
                    _uiState.update { cur ->
                        val remainingBusinesses = cur.adminBusinesses.filterNot { it.id == businessId }
                        val ownerStillHasBiz = !ownerId.isNullOrBlank() && remainingBusinesses.any { it.ownerId == ownerId }
                        val remainingProfiles = if (deletedOwner && !ownerId.isNullOrBlank() && !ownerStillHasBiz) {
                            cur.adminProfiles.filterNot { it.id == ownerId }
                        } else {
                            cur.adminProfiles
                        }
                        cur.copy(
                            isBusy = false,
                            adminBusinesses = remainingBusinesses,
                            adminProfiles = remainingProfiles,
                            subscriptionRequests = cur.subscriptionRequests.filterNot { it.businessId == businessId },
                            adminClientMetrics = cur.adminClientMetrics - businessId,
                            adminNotifications = cur.adminNotifications.filterNot { it.businessId == businessId },
                            message = if (deletedOwner) {
                                "ক্লায়েন্ট আইডি, ডাটা ও লগইন একাউন্ট সফলভাবে ডিলিট করা হয়েছে।"
                            } else {
                                "ক্লায়েন্টের দোকান ও ডাটা সফলভাবে ডিলিট করা হয়েছে।"
                            }
                        )
                    }
                    refreshSuperAdminData()
                    onDone?.invoke()
                }
                .onFailure { e -> _uiState.update { it.copy(isBusy = false, error = e.message) } }
        }
    }

    fun requestSubscriptionRenewal(note: String = "") {
        val biz = _uiState.value.activeBusiness ?: return
        val phone = biz.phone.ifBlank { _uiState.value.profile?.mobileNumber.orEmpty() }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repo.requestSubscriptionRenewal(biz.id, phone, note)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            message = "আপনার অনুরোধ অ্যাডমিনের ইনবক্সে পাঠানো হয়েছে।"
                        )
                    }
                    refreshSubscriptionData()
                }
                .onFailure { e -> _uiState.update { it.copy(isBusy = false, error = e.message) } }
        }
    }

    fun dismissNoticePopup(notificationId: String) {
        _uiState.update { it.copy(dismissedNoticeIds = it.dismissedNoticeIds + notificationId) }
        if (notificationId.isNotBlank() && !notificationId.startsWith("local_")) {
            markNotificationRead(notificationId)
        }
    }

    fun adminSaveAppSettings(
        bkash: String,
        nagad: String,
        rocket: String,
        price: Double,
        durationMonths: Int,
        instructions: String
    ) {
        viewModelScope.launch {
            repo.adminUpdateAppSettings(
                mapOf(
                    "bkash_number" to bkash.trim(),
                    "nagad_number" to nagad.trim(),
                    "rocket_number" to rocket.trim(),
                    "subscription_price" to price,
                    "subscription_duration_months" to durationMonths,
                    "payment_instructions" to instructions.trim()
                )
            ).onSuccess {
                showMessage("পেমেন্ট ও যোগাযোগের তথ্য আপডেট হয়েছে।")
                loadAccountContext()
            }.onFailure { showError(it.message ?: "Update failed") }
        }
    }

    fun adminUploadApkRelease(
        context: android.content.Context,
        uri: Uri,
        fileName: String,
        fileSizeBytes: Long,
        releaseNotes: String,
        onDone: () -> Unit = {}
    ) {
        if (_uiState.value.profile?.systemRole != "super_admin") {
            showError("শুধুমাত্র সুপার অ্যাডমিন APK আপলোড করতে পারবেন।")
            return
        }
        val previous = _uiState.value.activeApkRelease
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUploadingApk = true,
                    apkUploadProgress = 0f,
                    apkUploadSentBytes = 0L,
                    apkUploadTotalBytes = fileSizeBytes.coerceAtLeast(0L),
                    apkUploadError = null,
                    isBusy = true
                )
            }
            try {
                val uploadRes = withContext(Dispatchers.IO) {
                    repo.uploadApkFile(
                        context = context.applicationContext,
                        uri = uri,
                        displayName = fileName,
                        sizeBytesHint = fileSizeBytes,
                        onProgress = { progress, sent, total ->
                            _uiState.update {
                                it.copy(
                                    apkUploadProgress = progress,
                                    apkUploadSentBytes = sent,
                                    apkUploadTotalBytes = total
                                )
                            }
                        }
                    )
                }
                val uploaded = uploadRes.getOrElse { err ->
                    val msg = err.message ?: "APK আপলোড ব্যর্থ হয়েছে।"
                    _uiState.update { it.copy(apkUploadError = msg) }
                    showError(msg)
                    return@launch
                }
                val metaToSave = uploaded.copy(releaseNotes = releaseNotes.trim())
                val saveRes = withContext(Dispatchers.IO) {
                    repo.saveApkReleaseMetadata(metaToSave)
                }
                saveRes.onSuccess { saved ->
                    if (previous != null &&
                        previous.bucket.isNotBlank() &&
                        previous.storagePath.isNotBlank() &&
                        (previous.bucket != saved.bucket || previous.storagePath != saved.storagePath)
                    ) {
                        withContext(Dispatchers.IO) {
                            runCatching { repo.deleteStorageObject(previous.bucket, previous.storagePath) }
                        }
                    }
                    _uiState.update {
                        it.copy(
                            activeApkRelease = saved,
                            apkUploadProgress = 1f,
                            apkUploadError = null
                        )
                    }
                    showMessage(
                        if (previous != null) "নতুন APK আপডেট ও সেভ হয়েছে।"
                        else "APK সফলভাবে আপলোড হয়েছে।"
                    )
                    onDone()
                }.onFailure { err ->
                    withContext(Dispatchers.IO) {
                        runCatching { repo.deleteStorageObject(uploaded.bucket, uploaded.storagePath) }
                    }
                    val msg = err.message ?: "APK তথ্য সেভ করা যায়নি।"
                    _uiState.update { it.copy(apkUploadError = msg) }
                    showError(msg)
                }
            } finally {
                _uiState.update {
                    it.copy(
                        isUploadingApk = false,
                        apkUploadProgress = 0f,
                        apkUploadSentBytes = 0L,
                        apkUploadTotalBytes = 0L,
                        isBusy = false
                    )
                }
            }
        }
    }

    fun adminSaveExternalApkLink(
        downloadUrl: String,
        releaseNotes: String,
        fileName: String,
        onDone: () -> Unit = {}
    ) {
        if (_uiState.value.profile?.systemRole != "super_admin") {
            showError("শুধুমাত্র সুপার অ্যাডমিন APK লিংক সেভ করতে পারবেন।")
            return
        }
        val previous = _uiState.value.activeApkRelease
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, apkUploadError = null) }
            try {
                val res = withContext(Dispatchers.IO) {
                    repo.saveExternalApkLink(
                        downloadUrl = downloadUrl,
                        releaseNotes = releaseNotes,
                        fileName = fileName
                    )
                }
                res.onSuccess { saved ->
                    if (previous != null && previous.bucket.isNotBlank() && previous.storagePath.isNotBlank()) {
                        withContext(Dispatchers.IO) {
                            runCatching { repo.deleteStorageObject(previous.bucket, previous.storagePath) }
                        }
                    }
                    _uiState.update { it.copy(activeApkRelease = saved, apkUploadError = null) }
                    showMessage("APK ডাউনলোড লিংক সফলভাবে সেভ হয়েছে।")
                    onDone()
                }.onFailure { err ->
                    val msg = err.message ?: "ডাউনলোড লিংক সেভ করা যায়নি।"
                    _uiState.update { it.copy(apkUploadError = msg) }
                    showError(msg)
                }
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun adminClearApkUploadError() {
        _uiState.update { it.copy(apkUploadError = null) }
    }

    fun adminDeleteApkRelease(onDone: () -> Unit = {}) {
        if (_uiState.value.profile?.systemRole != "super_admin") {
            showError("শুধুমাত্র সুপার অ্যাডমিন APK ডিলিট করতে পারবেন।")
            return
        }
        val existing = _uiState.value.activeApkRelease
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, apkUploadError = null) }
            try {
                val res = withContext(Dispatchers.IO) { repo.clearApkReleaseMetadata(existing) }
                res.onSuccess {
                    _uiState.update { it.copy(activeApkRelease = null, apkUploadError = null) }
                    showMessage("আপলোড করা APK মুছে ফেলা হয়েছে।")
                    onDone()
                }.onFailure { err ->
                    showError(err.message ?: "APK মুছে ফেলা যায়নি।")
                }
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun updateBusinessProfile(name: String, phone: String, address: String, logoUri: Uri? = null) {
        val activeBiz = _uiState.value.activeBusiness ?: return
        val bizId = activeBiz.id
        viewModelScope.launch {
            val localLogoPath = if (logoUri != null) {
                withContext(Dispatchers.IO) { offlineStore.copyUriToOfflineMedia(logoUri) }
            } else null
            val localLogoUrl = localLogoPath?.let { Uri.fromFile(File(it)).toString() } ?: activeBiz.logoUrl

            val updatedBiz = activeBiz.copy(
                name = name.trim(),
                phone = phone.trim(),
                address = address.trim(),
                logoUrl = localLogoUrl
            )
            recomputeAndPersistSnapshot { s ->
                val updatedBusinesses = s.businesses.map { if (it.id == bizId) updatedBiz else it }
                val updatedInvoices = s.invoices.map { inv ->
                    inv.copy(
                        businessName = updatedBiz.name,
                        businessPhone = updatedBiz.phone,
                        businessAddress = updatedBiz.address,
                        businessLogoUrl = updatedBiz.logoUrl
                    )
                }
                s.copy(
                    activeBusiness = updatedBiz,
                    businesses = updatedBusinesses,
                    invoices = updatedInvoices,
                    logoVersion = s.logoVersion + 1L,
                    lastCompletedInvoice = s.lastCompletedInvoice?.copy(
                        businessName = updatedBiz.name,
                        businessPhone = updatedBiz.phone,
                        businessAddress = updatedBiz.address,
                        businessLogoUrl = updatedBiz.logoUrl
                    ),
                    message = if (userPrefs.value.languageCode == "bn") "দোকানের তথ্য ও লোগো আপডেট হয়েছে" else "Business profile updated"
                )
            }
            withContext(Dispatchers.IO) {
                val uid = _uiState.value.profile?.id.orEmpty()
                if (uid.isNotBlank()) {
                    offlineStore.loadAccountSnapshot(uid)?.let { snap ->
                        offlineStore.saveAccountSnapshot(
                            snap.copy(businesses = snap.businesses.map { if (it.id == bizId) updatedBiz else it })
                        )
                    }
                }
                var uploadedLogoUrl: String? = null
                if (!localLogoPath.isNullOrBlank()) {
                    val upRes = repo.uploadBusinessLogo(localLogoPath)
                    if (upRes.isSuccess) {
                        uploadedLogoUrl = upRes.getOrNull()
                    }
                }
                val directRes = repo.updateBusinessProfile(
                    businessId = bizId,
                    name = name.trim(),
                    phone = phone.trim(),
                    address = address.trim(),
                    logoUrl = uploadedLogoUrl
                )
                if (directRes.isSuccess) {
                    if (!uploadedLogoUrl.isNullOrBlank()) {
                        offlineStore.deleteOfflineMediaFile(localLogoPath)
                        val syncedBiz = updatedBiz.copy(logoUrl = uploadedLogoUrl)
                        recomputeAndPersistSnapshot { s ->
                            s.copy(
                                activeBusiness = syncedBiz,
                                businesses = s.businesses.map { if (it.id == bizId) syncedBiz else it },
                                invoices = s.invoices.map { it.copy(businessLogoUrl = uploadedLogoUrl) },
                                lastCompletedInvoice = s.lastCompletedInvoice?.copy(businessLogoUrl = uploadedLogoUrl),
                                logoVersion = s.logoVersion + 1L
                            )
                        }
                        if (uid.isNotBlank()) {
                            offlineStore.loadAccountSnapshot(uid)?.let { snap ->
                                offlineStore.saveAccountSnapshot(
                                    snap.copy(businesses = snap.businesses.map { if (it.id == bizId) syncedBiz else it })
                                )
                            }
                            syncSavedAccountLogo(uid, syncedBiz.name, uploadedLogoUrl)
                        }
                    }
                } else {
                    offlineStore.enqueueOp(
                        PendingSyncOp(
                            businessId = bizId,
                            opType = "UPDATE_BUSINESS_PROFILE",
                            name = name.trim(),
                            phone = phone.trim(),
                            address = address.trim(),
                            localFilePath = localLogoPath
                        )
                    )
                    triggerSilentBackgroundSync()
                }
            }
        }
    }

    /**
     * Allows a salesman with `change_logo` permission (or owner) to update the shop logo directly
     * and sync it immediately with Supabase & Web.
     */
    fun updateBusinessLogoOnly(logoUri: Uri) {
        val isBn = userPrefs.value.languageCode == "bn"
        val activeBiz = _uiState.value.activeBusiness ?: return
        val caps = _uiState.value.capabilities
        val isOwner = activeBiz.ownerId.isNotBlank() && activeBiz.ownerId == _uiState.value.profile?.id
        if (!isOwner && !caps.canManageSettings && !caps.canChangeLogo) {
            showError(if (isBn) "আপনার লোগো পরিবর্তনের অনুমতি নেই" else "You don't have permission to change the logo")
            return
        }
        val bizId = activeBiz.id
        viewModelScope.launch {
            val localLogoPath = withContext(Dispatchers.IO) { offlineStore.copyUriToOfflineMedia(logoUri) }
            if (localLogoPath.isNullOrBlank()) {
                showError(if (isBn) "লোগো ফাইল পড়া যায়নি" else "Could not read logo image")
                return@launch
            }
            val localLogoUrl = Uri.fromFile(File(localLogoPath)).toString()
            val optimisticBiz = activeBiz.copy(logoUrl = localLogoUrl)
            recomputeAndPersistSnapshot { s ->
                s.copy(
                    activeBusiness = optimisticBiz,
                    businesses = s.businesses.map { if (it.id == bizId) optimisticBiz else it },
                    invoices = s.invoices.map { it.copy(businessLogoUrl = localLogoUrl) },
                    lastCompletedInvoice = s.lastCompletedInvoice?.copy(businessLogoUrl = localLogoUrl),
                    logoVersion = s.logoVersion + 1L,
                    message = if (isBn) "লোগো আপলোড হচ্ছে..." else "Uploading logo..."
                )
            }
            withContext(Dispatchers.IO) {
                val upRes = repo.uploadBusinessLogo(localLogoPath)
                val uploadedUrl = upRes.getOrNull()
                if (!uploadedUrl.isNullOrBlank()) {
                    val saveRes = repo.updateBusinessLogoOnly(bizId, uploadedUrl)
                    if (saveRes.isSuccess) {
                        offlineStore.deleteOfflineMediaFile(localLogoPath)
                        val syncedBiz = activeBiz.copy(logoUrl = uploadedUrl)
                        recomputeAndPersistSnapshot { s ->
                            s.copy(
                                activeBusiness = syncedBiz,
                                businesses = s.businesses.map { if (it.id == bizId) syncedBiz else it },
                                invoices = s.invoices.map { it.copy(businessLogoUrl = uploadedUrl) },
                                lastCompletedInvoice = s.lastCompletedInvoice?.copy(businessLogoUrl = uploadedUrl),
                                logoVersion = s.logoVersion + 1L,
                                message = if (isBn) "লোগো আপডেট ও ওয়েবে সিঙ্ক হয়েছে ✓" else "Logo updated & synced to Web ✓"
                            )
                        }
                        val uid = _uiState.value.profile?.id.orEmpty()
                        if (uid.isNotBlank()) {
                            offlineStore.loadAccountSnapshot(uid)?.let { snap ->
                                offlineStore.saveAccountSnapshot(
                                    snap.copy(businesses = snap.businesses.map { if (it.id == bizId) syncedBiz else it })
                                )
                            }
                            syncSavedAccountLogo(uid, syncedBiz.name, uploadedUrl)
                        }
                    } else {
                        offlineStore.enqueueOp(
                            PendingSyncOp(
                                businessId = bizId,
                                opType = "UPDATE_BUSINESS_PROFILE",
                                name = "",
                                localFilePath = localLogoPath
                            )
                        )
                        triggerSilentBackgroundSync()
                    }
                } else {
                    offlineStore.enqueueOp(
                        PendingSyncOp(
                            businessId = bizId,
                            opType = "UPDATE_BUSINESS_PROFILE",
                            name = "",
                            localFilePath = localLogoPath
                        )
                    )
                    triggerSilentBackgroundSync()
                }
            }
        }
    }

    fun updateAccountAndBusinessProfile(
        ownerName: String,
        ownerPhone: String,
        bizName: String,
        bizPhone: String,
        bizAddress: String,
        logoUri: Uri? = null
    ) {
        val isBn = userPrefs.value.languageCode == "bn"
        val cleanOwnerName = ownerName.trim()
        if (cleanOwnerName.isBlank()) {
            showError(if (isBn) "অ্যাকাউন্ট / মালিকের নাম লিখুন" else "Please enter account name")
            return
        }
        val cleanOwnerPhoneInput = ownerPhone.trim()
        val normalizedOwnerPhone = if (cleanOwnerPhoneInput.isNotBlank()) {
            val norm = PhoneUtils.normalize(cleanOwnerPhoneInput)
            if (!PhoneUtils.isValid(norm)) {
                showError(if (isBn) "সঠিক মোবাইল নম্বর দিন (যেমন: 017XXXXXXXX)" else "Enter a valid mobile number (e.g. 017XXXXXXXX)")
                return
            }
            norm
        } else {
            _uiState.value.profile?.mobileNumber.orEmpty()
        }

        val currentProfile = _uiState.value.profile
        val activeBiz = _uiState.value.activeBusiness
        val caps = _uiState.value.capabilities
        val isOwner = activeBiz != null && activeBiz.ownerId == currentProfile?.id
        val canEditBiz = activeBiz != null && (caps.canManageSettings || isOwner)
        val canEditLogo = activeBiz != null && (canEditBiz || caps.canChangeLogo)

        if (canEditBiz && bizName.trim().isBlank()) {
            showError(if (isBn) "দোকান / ব্যবসার নাম লিখুন" else "Please enter shop name")
            return
        }

        viewModelScope.launch {
            val cachedUserLogoPath = if (logoUri != null) {
                withContext(Dispatchers.IO) { offlineStore.copyUriToOfflineMedia(logoUri) }
            } else null
            val cachedBizLogoPath = if (logoUri != null && canEditLogo) {
                withContext(Dispatchers.IO) { offlineStore.copyUriToOfflineMedia(logoUri) }
            } else null

            val localAvatarUrl = cachedUserLogoPath?.let { Uri.fromFile(File(it)).toString() } ?: currentProfile?.avatarUrl
            // Only change business logo when user actually picked a new logoUri; never overwrite with stale avatarUrl
            val localBizLogoUrl = cachedBizLogoPath?.let { Uri.fromFile(File(it)).toString() } ?: activeBiz?.logoUrl

            val updatedProfile = (currentProfile ?: ProfileDto(id = prefs.current().userId)).copy(
                fullName = cleanOwnerName,
                mobileNumber = normalizedOwnerPhone.ifBlank { currentProfile?.mobileNumber },
                avatarUrl = localAvatarUrl
            )

            val updatedBiz = when {
                canEditBiz -> activeBiz.copy(
                    name = bizName.trim(),
                    phone = bizPhone.trim(),
                    address = bizAddress.trim(),
                    logoUrl = localBizLogoUrl
                )
                canEditLogo && logoUri != null -> activeBiz.copy(logoUrl = localBizLogoUrl)
                else -> activeBiz
            }

            recomputeAndPersistSnapshot { s ->
                val updatedBusinesses = if (updatedBiz != null) {
                    s.businesses.map { if (it.id == updatedBiz.id) updatedBiz else it }
                } else s.businesses
                val updatedInvoices = if (updatedBiz != null && logoUri != null) {
                    s.invoices.map { inv ->
                        inv.copy(
                            businessName = updatedBiz.name,
                            businessPhone = updatedBiz.phone,
                            businessAddress = updatedBiz.address,
                            businessLogoUrl = updatedBiz.logoUrl
                        )
                    }
                } else if (updatedBiz != null && canEditBiz) {
                    s.invoices.map { inv ->
                        inv.copy(
                            businessName = updatedBiz.name,
                            businessPhone = updatedBiz.phone,
                            businessAddress = updatedBiz.address
                        )
                    }
                } else s.invoices
                s.copy(
                    profile = updatedProfile,
                    activeBusiness = updatedBiz ?: s.activeBusiness,
                    businesses = updatedBusinesses,
                    invoices = updatedInvoices,
                    logoVersion = if (logoUri != null) s.logoVersion + 1L else s.logoVersion,
                    lastCompletedInvoice = if (updatedBiz != null) {
                        s.lastCompletedInvoice?.copy(
                            businessName = updatedBiz.name,
                            businessPhone = updatedBiz.phone,
                            businessAddress = updatedBiz.address,
                            businessLogoUrl = updatedBiz.logoUrl
                        )
                    } else s.lastCompletedInvoice,
                    message = if (isBn) {
                        if (logoUri != null) "লোগো ও তথ্য আপলোড হচ্ছে..." else "আইডি ও দোকানের তথ্য সেভ হয়েছে"
                    } else {
                        if (logoUri != null) "Uploading logo & saving profile..." else "Account & shop profile updated"
                    }
                )
            }

            withContext(Dispatchers.IO) {
                val curSession = prefs.current()
                if (normalizedOwnerPhone.isNotBlank() && curSession.userId.isNotBlank()) {
                    prefs.updateActivePhone(curSession.userId, normalizedOwnerPhone)
                }
                val uid = updatedProfile.id.ifBlank { curSession.userId }
                if (uid.isNotBlank()) {
                    offlineStore.loadAccountSnapshot(uid)?.let { snap ->
                        offlineStore.saveAccountSnapshot(
                            snap.copy(
                                profile = updatedProfile,
                                businesses = if (updatedBiz != null) snap.businesses.map { if (it.id == updatedBiz.id) updatedBiz else it } else snap.businesses
                            )
                        )
                    }
                }

                // Upload logo once to shared business-assets bucket (fallback product-images) so Web & App see the exact same URL
                var uploadedSharedLogoUrl: String? = null
                if (!cachedBizLogoPath.isNullOrBlank()) {
                    val upRes = repo.uploadBusinessLogo(cachedBizLogoPath)
                    if (upRes.isSuccess) {
                        uploadedSharedLogoUrl = upRes.getOrNull()
                    }
                } else if (!cachedUserLogoPath.isNullOrBlank()) {
                    val upRes = repo.uploadBusinessLogo(cachedUserLogoPath)
                    if (upRes.isSuccess) {
                        uploadedSharedLogoUrl = upRes.getOrNull()
                    }
                }

                if (uid.isNotBlank()) {
                    val profileRes = repo.updateUserProfile(
                        userId = uid,
                        fullName = cleanOwnerName,
                        rawPhone = normalizedOwnerPhone,
                        avatarUrl = uploadedSharedLogoUrl
                    )
                    if (!uploadedSharedLogoUrl.isNullOrBlank()) {
                        offlineStore.deleteOfflineMediaFile(cachedUserLogoPath)
                    }
                    if (profileRes.isFailure) {
                        val err = profileRes.exceptionOrNull()
                        if (err != null && repo.isTransientSyncFailure(err) && activeBiz != null) {
                            offlineStore.enqueueOp(
                                PendingSyncOp(
                                    businessId = activeBiz.id,
                                    opType = "UPDATE_USER_PROFILE",
                                    targetId = uid,
                                    name = cleanOwnerName,
                                    phone = normalizedOwnerPhone,
                                    localFilePath = if (uploadedSharedLogoUrl == null) cachedUserLogoPath else null
                                )
                            )
                        }
                    }
                }

                if (updatedBiz != null && (canEditBiz || (canEditLogo && logoUri != null))) {
                    val directBizRes = if (canEditBiz) {
                        repo.updateBusinessProfile(
                            businessId = updatedBiz.id,
                            name = updatedBiz.name,
                            phone = updatedBiz.phone,
                            address = updatedBiz.address,
                            logoUrl = uploadedSharedLogoUrl
                        )
                    } else if (!uploadedSharedLogoUrl.isNullOrBlank()) {
                        repo.updateBusinessLogoOnly(updatedBiz.id, uploadedSharedLogoUrl)
                    } else {
                        Result.failure(IllegalStateException("Logo upload pending"))
                    }

                    if (directBizRes.isSuccess) {
                        if (!uploadedSharedLogoUrl.isNullOrBlank()) {
                            offlineStore.deleteOfflineMediaFile(cachedBizLogoPath)
                        }
                        val remoteLogo = uploadedSharedLogoUrl ?: activeBiz?.logoUrl
                        val syncedBiz = updatedBiz.copy(logoUrl = remoteLogo)
                        recomputeAndPersistSnapshot { s ->
                            s.copy(
                                activeBusiness = syncedBiz,
                                businesses = s.businesses.map { if (it.id == syncedBiz.id) syncedBiz else it },
                                invoices = if (!remoteLogo.isNullOrBlank()) {
                                    s.invoices.map { it.copy(businessLogoUrl = remoteLogo) }
                                } else s.invoices,
                                lastCompletedInvoice = if (!remoteLogo.isNullOrBlank()) {
                                    s.lastCompletedInvoice?.copy(businessLogoUrl = remoteLogo)
                                } else s.lastCompletedInvoice,
                                logoVersion = s.logoVersion + 1L,
                                message = if (isBn) {
                                    if (!uploadedSharedLogoUrl.isNullOrBlank()) "লোগো ও তথ্য ওয়েবে সিঙ্ক হয়েছে ✓" else "আইডি ও দোকানের তথ্য সেভ হয়েছে"
                                } else {
                                    if (!uploadedSharedLogoUrl.isNullOrBlank()) "Logo & profile synced to Web ✓" else "Account & shop profile updated"
                                }
                            )
                        }
                        if (uid.isNotBlank()) {
                            offlineStore.loadAccountSnapshot(uid)?.let { snap ->
                                offlineStore.saveAccountSnapshot(
                                    snap.copy(businesses = snap.businesses.map { if (it.id == syncedBiz.id) syncedBiz else it })
                                )
                            }
                            syncSavedAccountLogo(uid, syncedBiz.name, remoteLogo)
                        }
                    } else {
                        offlineStore.enqueueOp(
                            PendingSyncOp(
                                businessId = updatedBiz.id,
                                opType = "UPDATE_BUSINESS_PROFILE",
                                name = if (canEditBiz) updatedBiz.name else "",
                                phone = updatedBiz.phone,
                                address = updatedBiz.address,
                                localFilePath = if (uploadedSharedLogoUrl == null) cachedBizLogoPath else null
                            )
                        )
                        triggerSilentBackgroundSync()
                    }
                }
            }
        }
    }

    fun submitWebQrLogin(rawQrContent: String) {
        val isBn = userPrefs.value.languageCode == "bn"
        val parsed = QrLoginPayloadParser.parse(rawQrContent)
        if (parsed == null) {
            _webQrLoginState.value = WebQrLoginState.Error(
                if (isBn) "সঠিক ওয়েব লগইন QR কোড স্ক্যান করুন।"
                else "Please scan a valid web login QR code."
            )
            return
        }
        _webQrLoginState.value = WebQrLoginState.Connecting(parsed.token.take(8))

        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                repo.approveWebQrLogin(
                    rawQrContent = rawQrContent,
                    businessId = _uiState.value.activeBusiness?.id
                )
            }
            res.onSuccess { token ->
                _webQrLoginState.value = WebQrLoginState.Success(
                    sessionToken = token,
                    connectedAtMs = System.currentTimeMillis()
                )
                showMessage(
                    if (isBn) "আপনার আইডিটি ওয়েবে লগইন সম্পন্ন হয়েছে!"
                    else "Your account is now logged in on the web!"
                )
            }.onFailure { err ->
                val rawErr = err.message.orEmpty()
                val friendlyErr = when {
                    rawErr.contains("not found or expired", ignoreCase = true) ||
                        rawErr.contains("expired", ignoreCase = true) ->
                        if (isBn) "QR কোডের মেয়াদ শেষ বা সঠিক নয়। ওয়েব থেকে নতুন QR কোড নিয়ে আবার স্ক্যান করুন।"
                        else "QR code expired or not found. Refresh the QR code on web and try again."
                    rawErr.contains("Invalid web login QR", ignoreCase = true) ->
                        if (isBn) "সঠিক ওয়েব লগইন QR কোড স্ক্যান করুন।"
                        else "Please scan a valid web login QR code."
                    rawErr.contains("qr_login_sessions", ignoreCase = true) ||
                        rawErr.contains("approve_qr_login_session", ignoreCase = true) ||
                        rawErr.contains("PGRST205", ignoreCase = true) ||
                        rawErr.contains("PGRST202", ignoreCase = true) ||
                        rawErr.contains("42501", ignoreCase = true) ->
                        if (isBn) "ওয়েব লগইন সার্ভিস আপডেট করতে Supabase-এ সর্বশেষ schema.sql রান করুন।"
                        else "Please run the latest supabase/schema.sql in Supabase SQL Editor to enable Web QR login."
                    rawErr.contains("network", ignoreCase = true) ||
                        rawErr.contains("unable to resolve", ignoreCase = true) ||
                        rawErr.contains("timeout", ignoreCase = true) ->
                        if (isBn) "ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"
                        else "Check your internet connection and try again."
                    else -> rawErr.ifBlank {
                        if (isBn) "ওয়েব লগইন করা যায়নি। আবার চেষ্টা করুন।"
                        else "Failed to connect web login. Please try again."
                    }
                }
                _webQrLoginState.value = WebQrLoginState.Error(friendlyErr)
            }
        }
    }

    fun resetWebQrLoginState() {
        _webQrLoginState.value = WebQrLoginState.Idle
    }

    fun updateMemberPermissions(
        memberId: String,
        roleId: String,
        perms: Map<String, Boolean>,
        onSuccess: () -> Unit = {}
    ) {
        val isBn = userPrefs.value.languageCode == "bn"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, error = null) }
            repo.updateMemberRoleAndPermissions(memberId, roleId, perms)
                .onSuccess {
                    _uiState.update { s ->
                        val nextMembers = s.members.map { m ->
                            if (m.id == memberId) m.copy(roleId = roleId, customPermissions = perms) else m
                        }
                        val currentUserId = s.profile?.id.orEmpty()
                        val isSuperAdmin = s.profile?.systemRole == "super_admin"
                        val isOwner = s.activeBusiness != null && s.activeBusiness.ownerId.isNotBlank() && s.activeBusiness.ownerId == currentUserId
                        val currentMember = if (currentUserId.isNotBlank()) nextMembers.firstOrNull { it.userId == currentUserId } else null
                        val nextCaps = if (isSuperAdmin || isOwner || currentMember != null) {
                            resolveCapabilities(currentMember, isSuperAdmin || isOwner)
                        } else s.capabilities
                        s.copy(
                            isBusy = false,
                            members = nextMembers,
                            capabilities = nextCaps,
                            message = if (isBn) "সেলসম্যানের এক্সেস আপডেট হয়েছে ✓" else "Salesman permissions updated ✓"
                        )
                    }
                    refreshAllBusinessData()
                    onSuccess()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isBusy = false, error = e.message ?: "Failed") }
                }
        }
    }

    fun createSalesmanAccount(
        fullName: String,
        phone: String,
        password: String,
        customPermissions: Map<String, Boolean> = SalesmanPermissions.defaultSalesmanMap(),
        onSuccess: () -> Unit = {}
    ) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, error = null) }
            repo.createSalesmanAccount(bizId, fullName, phone, password, customPermissions)
                .onSuccess {
                    _uiState.update { it.copy(isBusy = false, message = strings().salesmanCreatedMsg) }
                    refreshAllBusinessData()
                    onSuccess()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isBusy = false, error = e.message ?: "Failed to create salesman") }
                }
        }
    }

    fun removeSalesmanMember(memberId: String) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        viewModelScope.launch {
            repo.removeSalesmanMember(bizId, memberId)
                .onSuccess {
                    showMessage(if (userPrefs.value.languageCode == "bn") "সেলসম্যান সরানো হয়েছে" else "Salesman removed")
                    refreshAllBusinessData()
                }
                .onFailure { showError(it.message ?: "Failed") }
        }
    }

    fun clearVoiceConversation() {
        _voiceState.value = VoiceAssistantState()
    }

    fun clearVoiceError() {
        _voiceState.update { it.copy(error = null) }
    }

    fun prewarmVoiceAi() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { voiceAiEngine.prewarm() }
        }
    }

    suspend fun transcribeLiveVoiceSnippet(audioBytes: ByteArray): String {
        val lang = userPrefs.value.languageCode
        return voiceAiEngine.transcribeLiveSnippet(audioBytes, lang)
    }

    fun submitVoiceUtterance(
        utterance: String,
        onSpeak: (String, () -> Unit) -> Unit,
        onPrefetchSpeak: (String) -> Unit = {},
        onNavigate: (String) -> Unit,
        onOpenAddProduct: () -> Unit,
        onCallCustomer: (String) -> Unit = {}
    ) {
        val cleanText = utterance.trim()
        if (cleanText.isBlank()) return
        if (_voiceState.value.isProcessing) return

        val lang = userPrefs.value.languageCode
        val userMsg = VoiceChatMessage(id = UUID.randomUUID().toString(), isUser = true, text = cleanText)
        val streamingReplyMsgId = UUID.randomUUID().toString()
        val historySnapshot = _voiceState.value.messages
        val draftSnapshot = _voiceState.value.pendingDraft
        if (SavedVoiceQuestionsHelper.shouldAutoSaveQuestion(cleanText, hasActiveDraft = draftSnapshot.activeIntent != "none")) {
            viewModelScope.launch {
                runCatching { prefs.recordVoiceQuestion(cleanText) }
            }
        }

        _voiceState.update {
            it.copy(
                messages = it.messages + userMsg,
                isProcessing = true,
                error = null
            )
        }

        viewModelScope.launch {
            try {
                val ctx = withContext(Dispatchers.Default) { buildVoiceBusinessContext(lang) }
                val decision = voiceAiEngine.processUtterance(
                    userText = cleanText,
                    ctx = ctx,
                    currentDraft = draftSnapshot,
                    recentHistory = historySnapshot,
                    onPrefetchSpeech = onPrefetchSpeak
                )
                handleVoiceDecision(
                    decision = decision,
                    lang = lang,
                    streamingUserMsgId = null,
                    streamingReplyMsgId = streamingReplyMsgId,
                    onSpeak = onSpeak,
                    onNavigate = onNavigate,
                    onOpenAddProduct = onOpenAddProduct,
                    onCallCustomer = onCallCustomer
                )
            } catch (e: TimeoutCancellationException) {
                Log.e("HisabVoiceAi", "Voice AI timed out after fallback attempt", e)
                val msg = if (lang == "bn") "এআই রেসপন্স দিতে দেরি হচ্ছে। অনুগ্রহ করে আবার চেষ্টা করুন।" else "AI request timed out. Please try again."
                _voiceState.update { it.copy(isProcessing = false, error = msg) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("HisabVoiceAi", "Voice AI generation failed", e)
                val msg = when {
                    HisabVoiceAiEngine.isQuotaExceededFailure(e) -> {
                        if (lang == "bn")
                            "এই মুহূর্তে এআই ব্যবহারের সীমা পূর্ণ হয়েছে। কিছুক্ষণ পর আবার চেষ্টা করুন।"
                        else
                            "AI quota limit reached right now. Please try again in a moment."
                    }
                    HisabVoiceAiEngine.isNetworkConnectionFailure(e) -> {
                        if (lang == "bn")
                            "ইন্টারনেট বা এআই সার্ভারে সংযোগ সমস্যা হয়েছে। নেটওয়ার্ক চেক করে আবার চেষ্টা করুন।"
                        else
                            "Unable to connect to the AI server. Please check your internet and try again."
                    }
                    else -> {
                        e.localizedMessage ?: if (lang == "bn") "ভয়েস প্রসেস ব্যর্থ হয়েছে।" else "Voice processing failed."
                    }
                }
                _voiceState.update { it.copy(isProcessing = false, error = msg) }
            }
        }
    }

    fun submitVoiceAudio(
        audioBytes: ByteArray,
        mimeType: String = "audio/wav",
        initialUserTranscript: String = "",
        onSpeak: (String, () -> Unit) -> Unit,
        onPrefetchSpeak: (String) -> Unit = {},
        onNavigate: (String) -> Unit,
        onOpenAddProduct: () -> Unit,
        onCallCustomer: (String) -> Unit = {}
    ) {
        if (audioBytes.isEmpty()) return
        if (_voiceState.value.isProcessing) return

        val lang = userPrefs.value.languageCode
        val historySnapshot = _voiceState.value.messages
        val draftSnapshot = _voiceState.value.pendingDraft
        val streamingUserMsgId = UUID.randomUUID().toString()
        val streamingReplyMsgId = UUID.randomUUID().toString()
        val cleanInitial = initialUserTranscript.trim()

        _voiceState.update { stateNow ->
            val updatedMsgs = if (cleanInitial.isNotBlank()) {
                stateNow.messages + VoiceChatMessage(
                    id = streamingUserMsgId,
                    isUser = true,
                    text = cleanInitial
                )
            } else {
                stateNow.messages
            }
            stateNow.copy(
                messages = updatedMsgs,
                isProcessing = true,
                error = null
            )
        }

        viewModelScope.launch {
            try {
                val ctx = withContext(Dispatchers.Default) { buildVoiceBusinessContext(lang) }
                val decision = voiceAiEngine.processAudioUtterance(
                    audioBytes = audioBytes,
                    mimeType = mimeType,
                    ctx = ctx,
                    currentDraft = draftSnapshot,
                    recentHistory = historySnapshot,
                    onPartialTranscript = { partialText ->
                        val cleaned = partialText.trim()
                        if (cleaned.isNotBlank()) {
                            _voiceState.update { stateNow ->
                                val idx = stateNow.messages.indexOfFirst { it.id == streamingUserMsgId }
                                val replyIdx = stateNow.messages.indexOfFirst { it.id == streamingReplyMsgId }
                                val updated = if (idx >= 0) {
                                    stateNow.messages.toMutableList().apply {
                                        this[idx] = this[idx].copy(text = cleaned)
                                    }
                                } else if (replyIdx >= 0) {
                                    stateNow.messages.toMutableList().apply {
                                        add(
                                            replyIdx,
                                            VoiceChatMessage(
                                                id = streamingUserMsgId,
                                                isUser = true,
                                                text = cleaned
                                            )
                                        )
                                    }
                                } else {
                                    stateNow.messages + VoiceChatMessage(
                                        id = streamingUserMsgId,
                                        isUser = true,
                                        text = cleaned
                                    )
                                }
                                stateNow.copy(messages = updated)
                            }
                        }
                    },
                    onPrefetchSpeech = onPrefetchSpeak
                )
                if (SavedVoiceQuestionsHelper.shouldAutoSaveQuestion(
                        decision.transcript,
                        hasActiveDraft = draftSnapshot.activeIntent != "none"
                    )
                ) {
                    viewModelScope.launch {
                        runCatching { prefs.recordVoiceQuestion(decision.transcript) }
                    }
                }
                handleVoiceDecision(
                    decision = decision,
                    lang = lang,
                    streamingUserMsgId = streamingUserMsgId,
                    streamingReplyMsgId = streamingReplyMsgId,
                    onSpeak = onSpeak,
                    onNavigate = onNavigate,
                    onOpenAddProduct = onOpenAddProduct,
                    onCallCustomer = onCallCustomer
                )
            } catch (e: TimeoutCancellationException) {
                Log.e("HisabVoiceAi", "Voice audio AI timed out after fallback attempt", e)
                val msg = if (lang == "bn") "এআই রেসপন্স দিতে দেরি হচ্ছে। অনুগ্রহ করে আবার চেষ্টা করুন।" else "AI request timed out. Please try again."
                _voiceState.update { it.copy(isProcessing = false, error = msg) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("HisabVoiceAi", "Voice audio AI generation failed", e)
                val msg = when {
                    HisabVoiceAiEngine.isQuotaExceededFailure(e) -> {
                        if (lang == "bn")
                            "এই মুহূর্তে এআই ব্যবহারের সীমা পূর্ণ হয়েছে। কিছুক্ষণ পর আবার চেষ্টা করুন।"
                        else
                            "AI quota limit reached right now. Please try again in a moment."
                    }
                    HisabVoiceAiEngine.isNetworkConnectionFailure(e) -> {
                        if (lang == "bn")
                            "ইন্টারনেট বা এআই সার্ভারে সংযোগ সমস্যা হয়েছে। নেটওয়ার্ক চেক করে আবার চেষ্টা করুন।"
                        else
                            "Unable to connect to the AI server. Please check your internet and try again."
                    }
                    else -> {
                        e.localizedMessage ?: if (lang == "bn") "ভয়েস প্রসেস ব্যর্থ হয়েছে।" else "Voice processing failed."
                    }
                }
                _voiceState.update { it.copy(isProcessing = false, error = msg) }
            }
        }
    }

    private fun buildVoiceBusinessContext(lang: String): VoiceBusinessContext {
        val state = _uiState.value
        val todayKey = DateUtils.todayKey()
        val yesterdayKey = DateUtils.shiftDate(todayKey, -1)
        val dayBeforeYesterdayKey = DateUtils.shiftDate(todayKey, -2)
        val bizId = state.activeBusiness?.id.orEmpty()
        val deletedVoucherIds = if (bizId.isNotBlank()) {
            runCatching { offlineStore.getDeletedVoucherIds(bizId) }.getOrDefault(emptySet())
        } else emptySet()

        val realProducts = state.products.filterNot {
            it.sku.equals(HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU, ignoreCase = true)
        }
        val inStockProducts = realProducts.filter { it.stockQuantity > 0.0 }
        val outOfStockProducts = realProducts.filter { it.stockQuantity <= 0.0 }
        val totalStockQty = realProducts.sumOf { it.stockQuantity.coerceAtLeast(0.0) }
        val totalStockCost = realProducts.sumOf { p ->
            val unitCost = p.purchasePrice?.coerceAtLeast(0.0) ?: 0.0
            (p.stockQuantity.coerceAtLeast(0.0) * unitCost).coerceAtLeast(0.0)
        }
        val totalStockSelling = realProducts.sumOf { p ->
            (p.stockQuantity.coerceAtLeast(0.0) * p.sellingPrice).coerceAtLeast(0.0)
        }

        val categoryStockSummary = realProducts
            .groupBy { it.categoryName.trim().ifBlank { "General" } }
            .entries
            .sortedByDescending { entry -> entry.value.sumOf { it.stockQuantity.coerceAtLeast(0.0) } }
            .take(25)
            .joinToString("; ") { (cat, list) ->
                val catQty = list.sumOf { it.stockQuantity.coerceAtLeast(0.0) }
                val qtyStr = if (catQty % 1.0 == 0.0) catQty.toInt().toString() else catQty.toString()
                val inStkCount = list.count { it.stockQuantity > 0.0 }
                "$cat: $qtyStr pcs ($inStkCount/${list.size} items in stock)"
            }

        val lowStockItems = realProducts
            .filter { it.stockQuantity > 0.0 && it.stockQuantity <= it.minStock.coerceAtLeast(2.0) }
            .sortedBy { it.stockQuantity }
            .take(40)
            .joinToString("; ") { p ->
                val q = if (p.stockQuantity % 1.0 == 0.0) p.stockQuantity.toInt().toString() else p.stockQuantity.toString()
                "${p.name} ($q ${p.unit})"
            }
            .ifBlank { "None" }

        val outOfStockSummary = outOfStockProducts
            .take(30)
            .joinToString("; ") { it.name }

        // Read-only enrichment so freshly synced/offline sales recover profit from matching catalog/voucher cost
        val enrichedSales = com.example.core.util.FinanceMetricsHelper.enrichSalesWithProductCosts(
            sales = state.sales,
            saleItemsBySaleId = emptyMap(),
            invoices = state.invoices,
            products = state.products,
            stockVouchers = state.stockVouchers,
            deletedVoucherIds = deletedVoucherIds
        )

        fun expenseDateKey(e: ExpenseDto): String = DateUtils.localDateKey(e.expenseDate).ifBlank { e.expenseDate.take(10) }
        fun incomeDateKey(i: IncomeDto): String = DateUtils.localDateKey(i.incomeDate).ifBlank { i.incomeDate.take(10) }

        fun isRegularExpense(e: ExpenseDto): Boolean =
            !com.example.core.util.FinanceMetricsHelper.isLossExpenseCategory(e.category) &&
                !com.example.core.util.FinanceMetricsHelper.isCashTransferOrDepositExpense(e.category, e.description)

        fun isLossExpense(e: ExpenseDto): Boolean =
            com.example.core.util.FinanceMetricsHelper.isLossExpenseCategory(e.category)

        val salesByDate = enrichedSales.groupBy { DateUtils.localDateKey(it.createdAt) }
        val invoicesByDate = state.invoices.groupBy { DateUtils.localDateKey(it.issuedAt) }
        val vouchersByDate = state.stockVouchers.groupBy { DateUtils.localDateKey(it.createdAt) }
        val expensesByDate = state.expenses.groupBy { expenseDateKey(it) }
        val incomeByDate = state.incomeList.groupBy { incomeDateKey(it) }
        val productsCreatedByDate = realProducts.groupBy { DateUtils.localDateKey(it.createdAt) }

        fun buildSoldSummary(salesList: List<SaleDto>, invList: List<InvoiceDto>): String {
            val itemTotals = linkedMapOf<String, Pair<Double, Double>>()
            val invoicedSaleIds = mutableSetOf<String>()
            val invoicedNos = mutableSetOf<String>()
            invList.forEach { inv ->
                if (inv.saleId.isNotBlank()) invoicedSaleIds += inv.saleId
                if (inv.invoiceNumber.isNotBlank()) invoicedNos += inv.invoiceNumber
                inv.itemsSnapshot.forEach { item ->
                    val cur = itemTotals[item.productName] ?: (0.0 to 0.0)
                    itemTotals[item.productName] = (cur.first + item.quantity) to (cur.second + item.lineTotal)
                }
            }
            val uninvoicedSales = salesList.filter { s ->
                s.id !in invoicedSaleIds && (s.invoiceNumber.isBlank() || s.invoiceNumber !in invoicedNos)
            }
            if (itemTotals.isEmpty() && uninvoicedSales.isEmpty()) return "None"
            val parts = mutableListOf<String>()
            itemTotals.entries.take(50).forEach { (name, pair) ->
                val qtyStr = if (pair.first % 1.0 == 0.0) pair.first.toInt().toString() else pair.first.toString()
                parts += "$name x$qtyStr (${CurrencyFormatter.bdt(pair.second)})"
            }
            if (uninvoicedSales.isNotEmpty()) {
                val uTotal = uninvoicedSales.sumOf { it.grandTotal }
                parts += "${uninvoicedSales.size} cash/manual sale(s) (${CurrencyFormatter.bdt(uTotal)})"
            }
            return parts.joinToString("; ")
        }

        fun buildStockSummary(dateKey: String): String {
            val dayVouchers = vouchersByDate[dateKey].orEmpty()
            if (dayVouchers.isNotEmpty()) {
                val totalVal = dayVouchers.sumOf {
                    if (state.capabilities.canViewPurchasePrice && it.totalCostValue > 0.0) it.totalCostValue else it.totalSellingValue
                }
                val listText = dayVouchers.take(30).joinToString("; ") { v ->
                    val q = if (v.quantity % 1.0 == 0.0) v.quantity.toInt().toString() else v.quantity.toString()
                    val rate = if (state.capabilities.canViewPurchasePrice && v.unitPurchasePrice > 0.0) v.unitPurchasePrice else v.unitSellingPrice
                    val tTime = DateUtils.localTimeFormatted(v.createdAt)
                    "${v.productName} x$q ${v.unit} @${rate.toInt()} ($tTime)"
                }
                return "${dayVouchers.size} entries totaling ${CurrencyFormatter.bdt(totalVal)}: $listText"
            }
            val createdProds = productsCreatedByDate[dateKey].orEmpty()
            if (createdProds.isEmpty()) return "None"
            return createdProds.take(30).joinToString("; ") { p ->
                val q = if (p.stockQuantity % 1.0 == 0.0) p.stockQuantity.toInt().toString() else p.stockQuantity.toString()
                "${p.name} x$q ${p.unit} (${DateUtils.localTimeFormatted(p.createdAt)})"
            }
        }

        fun buildDaySummary(dateKey: String): VoiceDaySummary {
            val sList = salesByDate[dateKey].orEmpty()
            val iList = invoicesByDate[dateKey].orEmpty()
            val eList = expensesByDate[dateKey].orEmpty()
            val incList = incomeByDate[dateKey].orEmpty()
            val salesTotal = sList.sumOf { it.grandTotal }
            val paidTotal = sList.sumOf { it.paidAmount }
            val dueTotal = sList.sumOf { it.dueAmount }
            val grossProfit = sList.sumOf { com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it) }
            val regularExpenses = eList.filter(::isRegularExpense).sumOf { it.amount }
            val losses = eList.filter(::isLossExpense).sumOf { it.amount }
            val extraIncome = incList.sumOf { it.amount }
            val netProfit = grossProfit + extraIncome - regularExpenses - losses
            return VoiceDaySummary(
                dateKey = dateKey,
                salesCount = sList.size,
                salesTotal = salesTotal,
                paidTotal = paidTotal,
                dueTotal = dueTotal,
                grossProfit = grossProfit,
                extraIncome = extraIncome,
                regularExpenses = regularExpenses,
                losses = losses,
                netProfit = netProfit,
                soldItemsSummary = buildSoldSummary(sList, iList),
                stockEntrySummary = buildStockSummary(dateKey)
            )
        }

        fun buildMonthSummary(monthPrefix: String): VoiceDaySummary {
            val sList = enrichedSales.filter { DateUtils.localDateKey(it.createdAt).startsWith(monthPrefix) }
            val eList = state.expenses.filter { expenseDateKey(it).startsWith(monthPrefix) }
            val incList = state.incomeList.filter { incomeDateKey(it).startsWith(monthPrefix) }
            val salesTotal = sList.sumOf { it.grandTotal }
            val paidTotal = sList.sumOf { it.paidAmount }
            val dueTotal = sList.sumOf { it.dueAmount }
            val grossProfit = sList.sumOf { com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it) }
            val regularExpenses = eList.filter(::isRegularExpense).sumOf { it.amount }
            val losses = eList.filter(::isLossExpense).sumOf { it.amount }
            val extraIncome = incList.sumOf { it.amount }
            val netProfit = grossProfit + extraIncome - regularExpenses - losses
            return VoiceDaySummary(
                dateKey = monthPrefix,
                salesCount = sList.size,
                salesTotal = salesTotal,
                paidTotal = paidTotal,
                dueTotal = dueTotal,
                grossProfit = grossProfit,
                extraIncome = extraIncome,
                regularExpenses = regularExpenses,
                losses = losses,
                netProfit = netProfit
            )
        }

        val todaySummary = buildDaySummary(todayKey)
        val yesterdaySummary = buildDaySummary(yesterdayKey)
        val dayBeforeYesterdaySummary = buildDaySummary(dayBeforeYesterdayKey)
        val last7DaysSummaries = (3..6).map { offset ->
            buildDaySummary(DateUtils.shiftDate(todayKey, -offset))
        }

        val thisMonthPrefix = todayKey.take(7)
        val prevMonthPrefix = DateUtils.shiftDate("${thisMonthPrefix}-01", -1).take(7)
        val thisMonthSummary = buildMonthSummary(thisMonthPrefix)
        val prevMonthSummary = buildMonthSummary(prevMonthPrefix)

        val recentDaysKeys = (0..6).map { DateUtils.shiftDate(todayKey, -it) }.toSet()
        val olderActiveDates = (salesByDate.keys + expensesByDate.keys + incomeByDate.keys)
            .filter { it.length == 10 && it !in recentDaysKeys }
            .sortedDescending()
            .take(25)
        val recentActiveDatesSummary = olderActiveDates.joinToString("; ") { dk ->
            val ds = buildDaySummary(dk)
            if (state.capabilities.canViewProfit) {
                "$dk: Sales=${CurrencyFormatter.bdt(ds.salesTotal)}(${ds.salesCount}) GrossP=${CurrencyFormatter.bdt(ds.grossProfit)} Exp=${CurrencyFormatter.bdt(ds.regularExpenses)} NetP=${CurrencyFormatter.bdt(ds.netProfit)}"
            } else {
                "$dk: Sales=${CurrencyFormatter.bdt(ds.salesTotal)}(${ds.salesCount}) Exp=${CurrencyFormatter.bdt(ds.regularExpenses)}"
            }
        }

        val allTimeSalesTotal = enrichedSales.sumOf { it.grandTotal }
        val allTimePaidTotal = enrichedSales.sumOf { it.paidAmount }
        val allTimeDueTotal = enrichedSales.sumOf { it.dueAmount }
        val allTimeGrossProfit = enrichedSales.sumOf { com.example.core.util.FinanceMetricsHelper.effectiveSaleProfit(it) }
        val allTimeRegularExpenses = state.expenses.filter(::isRegularExpense).sumOf { it.amount }
        val allTimeLosses = state.expenses.filter(::isLossExpense).sumOf { it.amount }
        val allTimeExtraIncome = state.incomeList.sumOf { it.amount }
        val allTimeNetProfit = allTimeGrossProfit + allTimeExtraIncome - allTimeRegularExpenses - allTimeLosses

        val totalCustomerDue = state.customers.sumOf { it.currentDue }.takeIf { state.customers.isNotEmpty() }
            ?: state.dashboard.totalCustomerDue
        val totalSupplierDue = state.suppliers.sumOf { it.currentDue }.takeIf { state.suppliers.isNotEmpty() }
            ?: state.dashboard.totalSupplierDue

        return VoiceBusinessContext(
            businessName = state.activeBusiness?.name ?: "HisabNexa",
            ownerName = state.profile?.fullName.orEmpty(),
            ownerPhone = state.profile?.mobileNumber.orEmpty(),
            languageCode = lang,
            canViewPurchasePrice = state.capabilities.canViewPurchasePrice,
            canManagePurchases = state.capabilities.canManagePurchases,
            canViewProfit = state.capabilities.canViewProfit,
            totalStockQty = totalStockQty,
            totalStockCostValue = totalStockCost,
            totalStockSellingValue = totalStockSelling,
            totalCustomerDue = totalCustomerDue,
            todaySalesTotal = todaySummary.salesTotal,
            todayPaidTotal = todaySummary.paidTotal,
            todayDueTotal = todaySummary.dueTotal,
            todayProfitTotal = todaySummary.grossProfit,
            todaySalesCount = todaySummary.salesCount,
            todaySoldItemsSummary = todaySummary.soldItemsSummary,
            todayStockEntrySummary = todaySummary.stockEntrySummary,
            lowStockSummary = lowStockItems,
            todayExpenseTotal = todaySummary.regularExpenses,
            products = state.products,
            customers = state.customers,
            todayKey = todayKey,
            selectedDateKey = state.selectedDateKey,
            inStockProductCount = inStockProducts.size,
            outOfStockProductCount = outOfStockProducts.size,
            categoryStockSummary = categoryStockSummary,
            outOfStockSummary = outOfStockSummary,
            totalSupplierDue = totalSupplierDue,
            todayExtraIncome = todaySummary.extraIncome,
            todayLosses = todaySummary.losses,
            todayNetProfit = todaySummary.netProfit,
            yesterdaySummary = yesterdaySummary,
            dayBeforeYesterdaySummary = dayBeforeYesterdaySummary,
            last7DaysSummaries = last7DaysSummaries,
            recentActiveDatesSummary = recentActiveDatesSummary,
            thisMonthSummary = thisMonthSummary,
            prevMonthSummary = prevMonthSummary,
            allTimeSalesCount = enrichedSales.size,
            allTimeSalesTotal = allTimeSalesTotal,
            allTimePaidTotal = allTimePaidTotal,
            allTimeDueTotal = allTimeDueTotal,
            allTimeGrossProfit = allTimeGrossProfit,
            allTimeExtraIncome = allTimeExtraIncome,
            allTimeRegularExpenses = allTimeRegularExpenses,
            allTimeLosses = allTimeLosses,
            allTimeNetProfit = allTimeNetProfit
        )
    }

    private data class VoiceExecOutcome(
        val missingError: String? = null,
        val createdInvoice: InvoiceDto? = null
    )

    private fun toBengaliDigits(num: Int): String = num.toString()
        .replace('0', '০').replace('1', '১').replace('2', '২').replace('3', '৩').replace('4', '৪')
        .replace('5', '৫').replace('6', '৬').replace('7', '৭').replace('8', '৮').replace('9', '৯')

    private fun buildDetailedInvoiceChatText(inv: InvoiceDto, lang: String): String {
        val isBn = lang == "bn"
        return buildString {
            appendLine(
                if (isBn) "✅ ইনভয়েস তৈরি হয়েছে (${inv.invoiceNumber})"
                else "✅ Invoice Created (${inv.invoiceNumber})"
            )
            val custDisplay = if (inv.customerPhone.isNotBlank()) "${inv.customerName} (${inv.customerPhone})" else inv.customerName
            if (custDisplay.isNotBlank()) {
                appendLine(if (isBn) "কাস্টমার: $custDisplay" else "Customer: $custDisplay")
            }
            inv.itemsSnapshot.forEachIndexed { idx, line ->
                val sl = if (isBn) toBengaliDigits(idx + 1) else "${idx + 1}"
                val qtyStr = if (line.quantity % 1.0 == 0.0) line.quantity.toInt().toString() else line.quantity.toString()
                appendLine(
                    "$sl. ${line.productName} — $qtyStr ${line.unit} × ${CurrencyFormatter.bdt(line.unitPrice)} = ${CurrencyFormatter.bdt(line.lineTotal)}"
                )
            }
            appendLine("──────────────────")
            if (isBn) {
                append("${inv.itemsSnapshot.size}টি পণ্য • মোট বিল: ${CurrencyFormatter.bdt(inv.grandTotal)}")
                append("\nজমা: ${CurrencyFormatter.bdt(inv.paidAmount)} | বাকি: ${CurrencyFormatter.bdt(inv.dueAmount)}")
            } else {
                append("${inv.itemsSnapshot.size} items • Grand Total: ${CurrencyFormatter.bdt(inv.grandTotal)}")
                append("\nPaid: ${CurrencyFormatter.bdt(inv.paidAmount)} | Due: ${CurrencyFormatter.bdt(inv.dueAmount)}")
            }
        }.trim()
    }

    private fun buildSmoothInvoiceTtsSpeech(inv: InvoiceDto, lang: String): String {
        val isBn = lang == "bn"
        val state = _uiState.value
        val todaySalesList = state.sales.filter { DateUtils.isSameLocalDate(it.createdAt, state.selectedDateKey) }
        val isHighSales = VoiceAiMood.isGreatSales(todaySalesList.size, todaySalesList.sumOf { it.grandTotal })
        val itemCount = inv.itemsSnapshot.size
        val itemsPart = inv.itemsSnapshot.mapIndexed { idx, line ->
            val sl = idx + 1
            val amt = line.lineTotal.toInt()
            if (isBn) "$sl নাম্বার ${line.productName} $amt টাকা" else "Number $sl ${line.productName} $amt Taka"
        }.joinToString(", ")
        val totalInt = inv.grandTotal.toInt()
        val dueInt = inv.dueAmount.toInt()
        val cheerTail = if (isHighSales) {
            if (isBn) " আজকে তো মাশাআল্লাহ অনেক ভালো সেল হয়েছে।" else " Today has been a great sales day."
        } else ""
        return if (isBn) {
            val dueText = if (dueInt > 0) "এবং বাকি $dueInt টাকা" else "সম্পূর্ণ টাকা পরিশোধ হয়েছে"
            "$itemCount টি পণ্যের একটি ইনভয়েস তৈরি হয়েছে। $itemsPart। মোট বিল $totalInt টাকা, $dueText।$cheerTail"
        } else {
            val dueText = if (dueInt > 0) "with $dueInt Taka due" else "fully paid"
            "Created one invoice for $itemCount items. $itemsPart. Grand total is $totalInt Taka, $dueText.$cheerTail"
        }
    }

    private suspend fun handleVoiceDecision(
        decision: VoiceAiDecision,
        lang: String,
        streamingUserMsgId: String?,
        streamingReplyMsgId: String?,
        onSpeak: (String, () -> Unit) -> Unit,
        onNavigate: (String) -> Unit,
        onOpenAddProduct: () -> Unit,
        onCallCustomer: (String) -> Unit = {}
    ) {
        var finalDisplayReply = decision.spokenReply
        var finalTtsSpeech = decision.spokenReply
        var nextDraft = decision.draft

        if (decision.readyToExecute) {
            val outcome = executeVoiceDecision(
                decision = decision,
                onNavigate = onNavigate,
                onOpenAddProduct = onOpenAddProduct,
                onCallCustomer = onCallCustomer
            )
            val missingErr = outcome.missingError
            val createdInv = outcome.createdInvoice
            if (missingErr != null) {
                finalDisplayReply = missingErr
                finalTtsSpeech = missingErr
                // Preserve draft so the user can simply speak the missing field on the next turn!
                nextDraft = decision.draft.copy(
                    activeIntent = if (decision.intent in listOf("create_sale", "add_product", "add_stock", "delete_product", "add_due", "add_expense")) {
                        decision.intent
                    } else decision.draft.activeIntent,
                    missingFields = listOf(missingErr)
                )
            } else {
                if (createdInv != null) {
                    finalDisplayReply = buildDetailedInvoiceChatText(createdInv, lang)
                    finalTtsSpeech = buildSmoothInvoiceTtsSpeech(createdInv, lang)
                }
                if (decision.intent in listOf("create_sale", "add_product", "add_stock", "delete_product", "add_due", "add_expense", "navigate", "open_dialog", "call_customer")) {
                    nextDraft = VoicePendingDraft()
                }
            }
        }

        // Start TTS audio immediately and hold message bubble briefly until first audio byte begins playing
        val audioReadySignal = CompletableDeferred<Unit>()
        onSpeak(finalTtsSpeech) { audioReadySignal.complete(Unit) }
        withTimeoutOrNull(1_600L) {
            audioReadySignal.await()
        }

        _voiceState.update { stateNow ->
            val updatedMessages = stateNow.messages.toMutableList()
            if (streamingUserMsgId != null && decision.transcript.isNotBlank()) {
                val uIdx = updatedMessages.indexOfFirst { it.id == streamingUserMsgId }
                val finalUserText = decision.transcript
                if (uIdx >= 0) {
                    updatedMessages[uIdx] = updatedMessages[uIdx].copy(text = finalUserText)
                } else {
                    val rIdx = if (streamingReplyMsgId != null) updatedMessages.indexOfFirst { it.id == streamingReplyMsgId } else -1
                    val userBubble = VoiceChatMessage(id = streamingUserMsgId, isUser = true, text = finalUserText)
                    if (rIdx >= 0) updatedMessages.add(rIdx, userBubble) else updatedMessages.add(userBubble)
                }
            }

            val rIdx = if (streamingReplyMsgId != null) updatedMessages.indexOfFirst { it.id == streamingReplyMsgId } else -1
            if (rIdx >= 0) {
                updatedMessages[rIdx] = updatedMessages[rIdx].copy(text = finalDisplayReply)
            } else {
                updatedMessages.add(
                    VoiceChatMessage(
                        id = streamingReplyMsgId ?: UUID.randomUUID().toString(),
                        isUser = false,
                        text = finalDisplayReply
                    )
                )
            }

            stateNow.copy(
                messages = updatedMessages,
                pendingDraft = nextDraft,
                isProcessing = false,
                error = null
            )
        }
    }

    private fun executeVoiceDecision(
        decision: VoiceAiDecision,
        onNavigate: (String) -> Unit,
        onOpenAddProduct: () -> Unit,
        onCallCustomer: (String) -> Unit = {}
    ): VoiceExecOutcome {
        val state = _uiState.value
        val d = decision.draft
        val lang = userPrefs.value.languageCode
        val method = d.paymentMethod?.lowercase()?.takeIf { it in listOf("cash", "bkash", "nagad", "bank") } ?: "cash"

        when (decision.intent) {
            "query_answer" -> {
                if (decision.navigateTarget != "none") {
                    onNavigate(decision.navigateTarget)
                }
            }
            "call_customer" -> {
                val queryName = d.customerName?.trim().orEmpty()
                val queryPhone = d.customerPhone?.trim().orEmpty()
                val matchedCustomer = when {
                    queryPhone.isNotBlank() -> {
                        val digits = queryPhone.filter { it.isDigit() }
                        state.customers.firstOrNull {
                            it.phone.filter { ch -> ch.isDigit() } == digits && digits.isNotEmpty()
                        } ?: state.customers.firstOrNull { it.phone.contains(queryPhone, ignoreCase = true) }
                    }
                    else -> null
                } ?: queryName.takeIf { it.isNotBlank() }?.let { cname ->
                    val words = cname.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
                    state.customers.firstOrNull { it.name.equals(cname, ignoreCase = true) }
                        ?: state.customers.firstOrNull {
                            it.name.contains(cname, ignoreCase = true) || cname.contains(it.name, ignoreCase = true)
                        }
                        ?: if (words.isNotEmpty()) {
                            state.customers.firstOrNull { c ->
                                val lower = c.name.lowercase()
                                words.any { w -> w in lower }
                            }
                        } else null
                }

                val targetPhone = matchedCustomer?.phone?.trim()?.takeIf { it.isNotBlank() }
                    ?: queryPhone.takeIf { q -> q.count { it.isDigit() } >= 5 }

                if (!targetPhone.isNullOrBlank()) {
                    onCallCustomer(targetPhone)
                    return VoiceExecOutcome()
                }
                if (matchedCustomer != null) {
                    return VoiceExecOutcome(
                        missingError = if (lang == "bn")
                            "${matchedCustomer.name} এর কোনো মোবাইল নম্বর সেভ করা নেই।"
                        else
                            "No phone number saved for ${matchedCustomer.name}."
                    )
                }
                return VoiceExecOutcome(
                    missingError = if (queryName.isBlank() && queryPhone.isBlank()) {
                        if (lang == "bn") "কোন কাস্টমারকে কল দেবেন তার নাম বা নম্বর বলুন।" else "Please tell me the customer name or phone number to call."
                    } else {
                        if (lang == "bn") "$queryName নামের কোনো কাস্টমারের নম্বর পাওয়া যায়নি।" else "No saved customer number found for $queryName."
                    }
                )
            }
            "navigate" -> {
                if (decision.navigateTarget != "none") {
                    onNavigate(decision.navigateTarget)
                }
            }
            "open_dialog" -> {
                when (decision.openDialogTarget) {
                    "add_product" -> onOpenAddProduct()
                    "manual_sale" -> {
                        triggerOpenManualSale()
                        onNavigate("dashboard")
                    }
                    "add_due" -> {
                        triggerOpenAddDue()
                        onNavigate("dashboard")
                    }
                    "daily_expense" -> {
                        triggerOpenDailyExpense()
                        onNavigate("dashboard")
                    }
                }
            }
            "create_sale" -> {
                val candidateItems = when {
                    d.saleItems.isNotEmpty() -> d.saleItems
                    !d.productName.isNullOrBlank() || !d.productId.isNullOrBlank() -> {
                        val qtyVal = (d.quantity ?: 1.0).coerceAtLeast(1.0)
                        val unitVal = d.sellingPrice?.takeIf { it > 0.0 }
                            ?: d.saleTotalAmount?.takeIf { it > 0.0 }?.div(qtyVal)
                        listOf(
                            VoiceSaleLineDraft(
                                productId = d.productId,
                                productName = d.productName.orEmpty(),
                                quantity = qtyVal,
                                unitPrice = unitVal
                            )
                        )
                    }
                    (d.saleTotalAmount ?: 0.0) > 0.0 -> {
                        listOf(
                            VoiceSaleLineDraft(
                                productId = null,
                                productName = d.note?.takeIf { it.isNotBlank() } ?: strings().manualSaleDefaultItem,
                                quantity = 1.0,
                                unitPrice = d.saleTotalAmount
                            )
                        )
                    }
                    else -> emptyList()
                }

                if (candidateItems.isEmpty()) {
                    return VoiceExecOutcome(
                        missingError = if (lang == "bn")
                            "কোন কোন পণ্য কত টাকায় বিক্রি করবেন তা বলুন।"
                        else
                            "Please tell me which products and prices to sell."
                    )
                }

                val missingPriceNames = mutableListOf<String>()
                val missingSpecMsgs = mutableListOf<String>()
                val preResolvedLines = candidateItems.map { item ->
                    val matchedProd = matchCatalogProduct(state.products, item.productId, item.productName)
                    val qty = item.quantity.coerceAtLeast(1.0)
                    val itemLabel = item.productName.trim().ifBlank { matchedProd?.name.orEmpty() }
                    val needsSpecs = ProductSpecUtils.isRamRomCategory(matchedProd?.categoryName ?: "", itemLabel)
                    val matchedSpec = matchedProd?.description?.let { ProductSpecUtils.parseSpec(it) }
                    val resolvedColor = item.color?.trim()?.takeIf { it.isNotBlank() }
                        ?: (if (candidateItems.size == 1) d.color?.trim()?.takeIf { it.isNotBlank() } else null)
                        ?: matchedSpec?.color?.takeIf { it.isNotBlank() }
                        ?: ""
                    val resolvedRam = item.ram?.trim()?.takeIf { it.isNotBlank() }
                        ?: (if (candidateItems.size == 1) d.ram?.trim()?.takeIf { it.isNotBlank() } else null)
                        ?: matchedSpec?.ram?.takeIf { it.isNotBlank() }
                        ?: ""
                    val resolvedRom = item.rom?.trim()?.takeIf { it.isNotBlank() }
                        ?: (if (candidateItems.size == 1) d.rom?.trim()?.takeIf { it.isNotBlank() } else null)
                        ?: matchedSpec?.rom?.takeIf { it.isNotBlank() }
                        ?: ""
                    val skipSpecsForLine = item.skipSpecs || d.skipSpecs

                    if (needsSpecs && !skipSpecsForLine) {
                        val missingForLine = buildList {
                            if (resolvedRam.isBlank()) add(if (lang == "bn") "র‍্যাম (RAM)" else "RAM")
                            if (resolvedRom.isBlank()) add(if (lang == "bn") "রোম (ROM)" else "ROM")
                            if (resolvedColor.isBlank()) add(if (lang == "bn") "কালার" else "Color")
                        }
                        if (missingForLine.isNotEmpty()) {
                            val label = itemLabel.ifBlank { if (lang == "bn") "পণ্য" else "product" }
                            missingSpecMsgs.add(
                                if (lang == "bn") "$label এর ${missingForLine.joinToString(", ")}"
                                else "${missingForLine.joinToString(", ")} for $label"
                            )
                        }
                    }

                    val resolvedUnitPrice = item.unitPrice?.takeIf { it > 0.0 }
                        ?: matchedProd?.sellingPrice?.takeIf { it > 0.0 }
                        ?: if (candidateItems.size == 1) d.saleTotalAmount?.takeIf { it > 0.0 }?.div(qty) else null
                    if (resolvedUnitPrice == null || resolvedUnitPrice <= 0.0) {
                        missingPriceNames.add(itemLabel.ifBlank { if (lang == "bn") "পণ্য" else "product" })
                    }

                    val baseCleanName = ProductSpecUtils.stripSpecSuffix(itemLabel.ifBlank { strings().manualSaleDefaultItem })
                    val formattedLineName = if (resolvedColor.isNotBlank() || (needsSpecs && (resolvedRam.isNotBlank() || resolvedRom.isNotBlank()))) {
                        ProductSpecUtils.formatLineNameWithSpecs(
                            baseName = baseCleanName,
                            color = resolvedColor,
                            ram = resolvedRam,
                            rom = resolvedRom,
                            includeRamRom = needsSpecs
                        )
                    } else {
                        itemLabel.ifBlank { strings().manualSaleDefaultItem }
                    }

                    ManualSaleLineInput(
                        productId = matchedProd?.id,
                        productName = formattedLineName,
                        quantity = qty,
                        unitPrice = resolvedUnitPrice ?: 0.0,
                        unit = matchedProd?.unit ?: "Pcs"
                    )
                }

                if (missingPriceNames.isNotEmpty() || missingSpecMsgs.isNotEmpty()) {
                    val pricePart = if (missingPriceNames.isNotEmpty()) {
                        if (lang == "bn") "${missingPriceNames.joinToString(", ")} এর বিক্রয়মূল্য"
                        else "selling price for ${missingPriceNames.joinToString(", ")}"
                    } else ""
                    val specPart = missingSpecMsgs.joinToString("; ")
                    val combinedAsk = listOf(pricePart, specPart).filter { it.isNotBlank() }.joinToString(
                        if (lang == "bn") " এবং " else " and "
                    )
                    return VoiceExecOutcome(
                        missingError = if (lang == "bn")
                            "অনুগ্রহ করে $combinedAsk বলুন (স্পেস না চাইলে 'বাদ দিন' বলুন)।"
                        else
                            "Please share $combinedAsk (or say 'skip specs')."
                    )
                }

                val linesSubtotal = CurrencyFormatter.round2(preResolvedLines.sumOf { it.quantity * it.unitPrice })
                val total = if (preResolvedLines.size == 1) {
                    (d.saleTotalAmount?.takeIf { it > 0.0 } ?: linesSubtotal)
                } else {
                    linesSubtotal
                }
                if (total <= 0.0) {
                    return VoiceExecOutcome(
                        missingError = if (lang == "bn") "বিক্রির মোট দাম কত টাকা সেটা বলুন।" else "Please state the total sale price."
                    )
                }

                val finalLines = if (preResolvedLines.size == 1 && kotlin.math.abs(linesSubtotal - total) > 0.01) {
                    val only = preResolvedLines.first()
                    listOf(only.copy(unitPrice = CurrencyFormatter.round2(total / only.quantity)))
                } else {
                    preResolvedLines
                }

                val custRes = resolveVoiceSaleCustomer(
                    customers = state.customers,
                    spokenName = d.customerName,
                    spokenPhone = d.customerPhone,
                    skipCustomer = d.skipCustomer
                )
                val resolvedCustName = custRes.resolvedName
                val resolvedCustPhone = custRes.resolvedPhone
                val needsCust = !d.skipCustomer && (custRes.needsCustomerName || resolvedCustName.isBlank() || resolvedCustPhone.isBlank())

                if (d.paidAmount == null) {
                    val serialLinesText = finalLines.mapIndexed { idx, line ->
                        val sl = if (lang == "bn") toBengaliDigits(idx + 1) else "${idx + 1}"
                        val sub = CurrencyFormatter.round2(line.quantity * line.unitPrice)
                        "$sl. ${line.productName} — ${CurrencyFormatter.bdt(sub)}"
                    }.joinToString("\n")
                    val custHintBn = if (needsCust) {
                        if (resolvedCustName.isBlank()) " এবং কাস্টমারের নাম ও মোবাইল নম্বর বলুন (না লাগলে 'লাগবে না' বলুন)"
                        else " এবং $resolvedCustName এর মোবাইল নম্বরটি বলুন"
                    } else ""
                    val custHintEn = if (needsCust) {
                        if (resolvedCustName.isBlank()) " Also share the customer's name and phone (or say 'skip')."
                        else " Also share the phone number for $resolvedCustName."
                    } else ""
                    return VoiceExecOutcome(
                        missingError = if (lang == "bn")
                            "$serialLinesText\nমোট বিল ${total.toInt()} টাকা। পুরো টাকা নগদ পেয়েছেন নাকি বাকি আছে?$custHintBn।"
                        else
                            "$serialLinesText\nTotal is ${total.toInt()} Taka. Was it paid in full or is any amount due?$custHintEn"
                    )
                }

                val rawPaid = d.paidAmount.takeIf { it.isFinite() } ?: total
                val paid = rawPaid.coerceIn(0.0, total)

                if (!d.skipCustomer) {
                    if (custRes.needsCustomerName || resolvedCustName.isBlank()) {
                        return VoiceExecOutcome(
                            missingError = if (lang == "bn")
                                "কাস্টমারের নাম ও মোবাইল নম্বর বলুন (বাদ দিতে চাইলে 'লাগবে না' বলুন)।"
                            else
                                "Please provide the customer's name and phone number (or say 'skip')."
                        )
                    }
                    if (resolvedCustPhone.isBlank()) {
                        return VoiceExecOutcome(
                            missingError = if (lang == "bn")
                                "$resolvedCustName এর মোবাইল নম্বরটি বলুন।"
                            else
                                "Please provide the phone number for $resolvedCustName."
                        )
                    }
                }

                val saleDateKey = d.entryDateKey?.trim()
                    ?.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }
                    ?: state.selectedDateKey
                val createdInv = addManualSaleWithItems(
                    items = finalLines,
                    paidAmount = paid,
                    customer = custRes.matchedCustomer,
                    newCustomerName = resolvedCustName,
                    newCustomerPhone = resolvedCustPhone,
                    paymentMethod = method,
                    note = d.note.orEmpty(),
                    saleDateKey = saleDateKey,
                    fromAi = true
                )
                if (createdInv == null) {
                    return VoiceExecOutcome(
                        missingError = if (lang == "bn")
                            "দুঃখিত, ইনভয়েসটি তৈরি করা যায়নি। পণ্যের নাম, পরিমাণ এবং বিক্রয়মূল্য আরেকবার নিশ্চিত করে বলুন।"
                        else
                            "Could not create the invoice. Please confirm the product name, quantity, and selling price."
                    )
                }
                return VoiceExecOutcome(createdInvoice = createdInv)
            }
            "add_stock" -> {
                val matchedProd = matchCatalogProduct(state.products, d.productId, d.productName)
                if (matchedProd != null) {
                    val existingSpec = ProductSpecUtils.parseSpec(matchedProd.description)
                    val needsRamRom = ProductSpecUtils.isRamRomCategory(matchedProd.categoryName, matchedProd.name)
                    val resolvedModel = d.model?.trim()?.takeIf { it.isNotBlank() }
                        ?: existingSpec.model.takeIf { it.isNotBlank() }
                        ?: HisabVoiceAiEngine.inferModelFromProductName(matchedProd.name)
                        ?: if (!needsRamRom) matchedProd.name else ""
                    val resolvedColor = d.color?.trim()?.takeIf { it.isNotBlank() } ?: existingSpec.color
                    val resolvedRam = d.ram?.trim()?.takeIf { it.isNotBlank() } ?: existingSpec.ram
                    val resolvedRom = d.rom?.trim()?.takeIf { it.isNotBlank() } ?: existingSpec.rom
                    val resolvedDetails = d.details?.trim()?.takeIf { it.isNotBlank() }
                        ?: d.note?.trim()?.takeIf { it.isNotBlank() }
                        ?: existingSpec.details

                    val qty = d.quantity ?: 0.0
                    val buyRate = when {
                        d.purchasePrice != null -> d.purchasePrice.coerceAtLeast(0.0)
                        matchedProd.purchasePrice != null -> matchedProd.purchasePrice.coerceAtLeast(0.0)
                        d.skipPurchasePrice || !state.capabilities.canViewPurchasePrice -> 0.0
                        else -> null
                    }
                    val sellRate = d.sellingPrice ?: matchedProd.sellingPrice

                    val missingParts = buildList {
                        if (needsRamRom && resolvedModel.isBlank()) add(if (lang == "bn") "মডেল" else "model")
                        if (!d.skipSpecs && needsRamRom && resolvedColor.isBlank()) add(if (lang == "bn") "কালার" else "color")
                        if (!d.skipSpecs && needsRamRom && resolvedRam.isBlank()) add(if (lang == "bn") "র‍্যাম (RAM)" else "RAM")
                        if (!d.skipSpecs && needsRamRom && resolvedRom.isBlank()) add(if (lang == "bn") "রোম (ROM)" else "ROM")
                        if (qty <= 0.0) add(if (lang == "bn") "কত পিস" else "quantity")
                        if (sellRate <= 0.0) add(if (lang == "bn") "বিক্রয়মূল্য" else "selling price")
                    }
                    if (missingParts.isNotEmpty() || buyRate == null) {
                        val combinedMsg = buildConsolidatedProductMissingMessage(
                            itemLabel = matchedProd.name,
                            missingParts = missingParts,
                            needsOptionalBuy = buyRate == null && state.capabilities.canViewPurchasePrice,
                            lang = lang
                        )
                        return VoiceExecOutcome(combinedMsg)
                    }
                    val resolvedEntryDateKey = d.entryDateKey?.trim()
                        ?.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }
                        ?: state.selectedDateKey
                    val stockNote = ProductSpecUtils.encodeDescription(
                        brand = existingSpec.brand,
                        model = resolvedModel,
                        color = resolvedColor,
                        ram = resolvedRam,
                        rom = resolvedRom,
                        details = resolvedDetails,
                        date = resolvedEntryDateKey,
                        includeRamRom = needsRamRom
                    )
                    adjustStock(
                        productId = matchedProd.id,
                        type = "stock_in",
                        delta = qty,
                        note = stockNote,
                        entryDateKey = resolvedEntryDateKey,
                        overridePurchasePrice = buyRate,
                        overrideSellingPrice = sellRate,
                        onVoucherCreated = { voucher ->
                            _uiState.update { it.copy(aiTopPopupStockVoucher = voucher, aiTopPopupInvoice = null) }
                        }
                    )
                } else {
                    val pName = d.productName?.trim().orEmpty()
                    if (pName.isBlank()) {
                        return VoiceExecOutcome(if (lang == "bn") "কোন পণ্য যোগ করবো তার নাম, কালার, দাম ও পরিমাণ বলুন।" else "Please tell me the product name, color, price, and quantity.")
                    }
                    val pLow = pName.lowercase()
                    val resolvedCat = d.category?.trim()?.takeIf { it.isNotBlank() && !it.equals("General", true) }
                        ?: when {
                            "laptop" in pLow || "macbook" in pLow || "ল্যাপটপ" in pLow -> "Laptop"
                            "computer" in pLow || "desktop" in pLow || "pc" in pLow || "কম্পিউটার" in pLow || "ডেক্সটপ" in pLow || "ডেস্কটপ" in pLow -> "Computer"
                            ProductSpecUtils.isRamRomCategory("Other", pName) -> "Mobile"
                            else -> "General"
                        }
                    val needsRamRom = ProductSpecUtils.isRamRomCategory(resolvedCat, pName)
                    val modelStr = d.model?.trim()?.takeIf { it.isNotBlank() }
                        ?: HisabVoiceAiEngine.inferModelFromProductName(pName)
                        ?: if (!needsRamRom) pName else ""
                    val colorStr = d.color?.trim().orEmpty()
                    val ramStr = d.ram?.trim().orEmpty()
                    val romStr = d.rom?.trim().orEmpty()
                    val detailsStr = d.details?.trim()?.takeIf { it.isNotBlank() } ?: d.note?.trim().orEmpty()
                    val sell = d.sellingPrice ?: d.saleTotalAmount ?: 0.0
                    val qty = d.quantity ?: 0.0
                    val buyRate = when {
                        d.purchasePrice != null -> d.purchasePrice.coerceAtLeast(0.0)
                        d.skipPurchasePrice || !state.capabilities.canViewPurchasePrice -> 0.0
                        else -> null
                    }

                    val missingParts = buildList {
                        if (needsRamRom && modelStr.isBlank()) add(if (lang == "bn") "মডেল" else "model")
                        if (!d.skipSpecs && needsRamRom && colorStr.isBlank()) add(if (lang == "bn") "কালার" else "color")
                        if (!d.skipSpecs && needsRamRom && ramStr.isBlank()) add(if (lang == "bn") "র‍্যাম (RAM)" else "RAM")
                        if (!d.skipSpecs && needsRamRom && romStr.isBlank()) add(if (lang == "bn") "রোম (ROM)" else "ROM")
                        if (qty <= 0.0) add(if (lang == "bn") "কত পিস" else "quantity")
                        if (sell <= 0.0) add(if (lang == "bn") "বিক্রয়মূল্য" else "selling price")
                    }
                    if (missingParts.isNotEmpty() || buyRate == null) {
                        val combinedMsg = buildConsolidatedProductMissingMessage(
                            itemLabel = pName,
                            missingParts = missingParts,
                            needsOptionalBuy = buyRate == null && state.capabilities.canViewPurchasePrice,
                            lang = lang
                        )
                        return VoiceExecOutcome(combinedMsg)
                    }
                    val resolvedEntryDateKey = d.entryDateKey?.trim()
                        ?.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }
                        ?: state.selectedDateKey
                    val withModel = if (pName.contains(modelStr, true)) pName else "$pName $modelStr"
                    val finalProdName = if (colorStr.isBlank() || withModel.contains(colorStr, true)) withModel else "$withModel ($colorStr)"
                    val desc = ProductSpecUtils.encodeDescription(
                        brand = com.example.core.util.ElectronicsCatalog.inferBrandFromProductName(finalProdName, ""),
                        model = modelStr,
                        color = colorStr,
                        ram = ramStr,
                        rom = romStr,
                        details = detailsStr,
                        date = resolvedEntryDateKey,
                        includeRamRom = needsRamRom
                    )
                    saveProduct(
                        name = finalProdName,
                        category = resolvedCat,
                        sku = "",
                        barcode = "",
                        qrCode = "",
                        purchasePrice = buyRate,
                        sellingPrice = sell,
                        stockQuantity = qty.coerceAtLeast(0.0),
                        unit = d.unit?.ifBlank { "Pcs" } ?: "Pcs",
                        minStock = 5.0,
                        description = desc,
                        imageUri = null,
                        entryDateKey = resolvedEntryDateKey,
                        onVoucherCreated = { voucher ->
                            _uiState.update { it.copy(aiTopPopupStockVoucher = voucher, aiTopPopupInvoice = null) }
                        }
                    )
                }
            }
            "add_product" -> {
                val pName = d.productName?.trim().orEmpty()
                if (pName.isBlank()) {
                    return VoiceExecOutcome(if (lang == "bn") "নতুন পণ্যের নাম, কালার, দাম ও কত পিস তা একসাথে বলুন।" else "Please tell me the new product name, color, price, and quantity.")
                }
                val pLow = pName.lowercase()
                val resolvedCat = d.category?.trim()?.takeIf { it.isNotBlank() && !it.equals("General", true) }
                    ?: when {
                        "laptop" in pLow || "macbook" in pLow || "ল্যাপটপ" in pLow -> "Laptop"
                        "computer" in pLow || "desktop" in pLow || "pc" in pLow || "কম্পিউটার" in pLow || "ডেক্সটপ" in pLow || "ডেস্কটপ" in pLow -> "Computer"
                        ProductSpecUtils.isRamRomCategory("Other", pName) -> "Mobile"
                        else -> "General"
                    }
                val needsRamRom = ProductSpecUtils.isRamRomCategory(resolvedCat, pName)
                val modelStr = d.model?.trim()?.takeIf { it.isNotBlank() }
                    ?: HisabVoiceAiEngine.inferModelFromProductName(pName)
                    ?: if (!needsRamRom) pName else ""
                val colorStr = d.color?.trim().orEmpty()
                val ramStr = d.ram?.trim().orEmpty()
                val romStr = d.rom?.trim().orEmpty()
                val detailsStr = d.details?.trim()?.takeIf { it.isNotBlank() } ?: d.note?.trim().orEmpty()
                val sell = d.sellingPrice ?: d.saleTotalAmount ?: 0.0
                val qty = d.quantity ?: 0.0
                val buyRate = when {
                    d.purchasePrice != null -> d.purchasePrice.coerceAtLeast(0.0)
                    d.skipPurchasePrice || !state.capabilities.canViewPurchasePrice -> 0.0
                    else -> null
                }

                val missingParts = buildList {
                    if (needsRamRom && modelStr.isBlank()) add(if (lang == "bn") "মডেল" else "model")
                    if (!d.skipSpecs && needsRamRom && colorStr.isBlank()) add(if (lang == "bn") "কালার" else "color")
                    if (!d.skipSpecs && needsRamRom && ramStr.isBlank()) add(if (lang == "bn") "র‍্যাম (RAM)" else "RAM")
                    if (!d.skipSpecs && needsRamRom && romStr.isBlank()) add(if (lang == "bn") "রোম (ROM)" else "ROM")
                    if (sell <= 0.0) add(if (lang == "bn") "বিক্রয়মূল্য" else "selling price")
                    if (qty <= 0.0) add(if (lang == "bn") "কত পিস" else "quantity")
                }
                if (missingParts.isNotEmpty() || buyRate == null) {
                    val combinedMsg = buildConsolidatedProductMissingMessage(
                        itemLabel = pName,
                        missingParts = missingParts,
                        needsOptionalBuy = buyRate == null && state.capabilities.canViewPurchasePrice,
                        lang = lang
                    )
                    return VoiceExecOutcome(combinedMsg)
                }
                val resolvedEntryDateKey = d.entryDateKey?.trim()
                    ?.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }
                    ?: state.selectedDateKey
                val withModel = if (pName.contains(modelStr, true)) pName else "$pName $modelStr"
                val finalProdName = if (colorStr.isBlank() || withModel.contains(colorStr, true)) withModel else "$withModel ($colorStr)"
                val desc = ProductSpecUtils.encodeDescription(
                    brand = com.example.core.util.ElectronicsCatalog.inferBrandFromProductName(finalProdName, ""),
                    model = modelStr,
                    color = colorStr,
                    ram = ramStr,
                    rom = romStr,
                    details = detailsStr,
                    date = resolvedEntryDateKey,
                    includeRamRom = needsRamRom
                )
                saveProduct(
                    name = finalProdName,
                    category = resolvedCat,
                    sku = "",
                    barcode = "",
                    qrCode = "",
                    purchasePrice = buyRate,
                    sellingPrice = sell,
                    stockQuantity = qty.coerceAtLeast(0.0),
                    unit = d.unit?.ifBlank { "Pcs" } ?: "Pcs",
                    minStock = 5.0,
                    description = desc,
                    imageUri = null,
                    entryDateKey = resolvedEntryDateKey,
                    onVoucherCreated = { voucher ->
                        _uiState.update { it.copy(aiTopPopupStockVoucher = voucher, aiTopPopupInvoice = null) }
                    }
                )
            }
            "delete_product" -> {
                val eligible = state.products.filter { it.sku != HisabNexaRepository.SYSTEM_MANUAL_SALE_SKU }
                val targetName = d.productName?.trim().orEmpty()
                val byId = d.productId?.takeIf { it.isNotBlank() }?.let { id ->
                    eligible.firstOrNull { it.id == id }
                }
                val matched = byId ?: run {
                    if (targetName.isBlank()) null
                    else {
                        val exact = eligible.filter { it.name.equals(targetName, true) }
                        if (exact.size == 1) exact.first()
                        else {
                            val partial = eligible.filter {
                                !hasVariantTokenMismatch(it.name, targetName) &&
                                    (it.name.contains(targetName, true) || (it.name.length >= 3 && targetName.contains(it.name, true)))
                            }
                            if (partial.size == 1) partial.first()
                            else if (partial.size > 1) {
                                val choices = partial.take(3).joinToString(", ") { it.name }
                                return VoiceExecOutcome(
                                    missingError = if (lang == "bn")
                                        "একাধিক পণ্য মিলেছে ($choices)। কোনটি ডিলিট করবো পরিষ্কার করে বলুন।"
                                    else
                                        "Multiple matching products found ($choices). Please clarify which one to delete."
                                )
                            } else null
                        }
                    }
                }
                if (matched == null) {
                    return VoiceExecOutcome(
                        missingError = if (targetName.isBlank()) {
                            if (lang == "bn") "কোন পণ্যটি ডিলিট করতে চান তার নাম বলুন।" else "Please tell me the product name to delete."
                        } else {
                            if (lang == "bn") "\"$targetName\" নামের কোনো পণ্য স্টকে পাওয়া যায়নি।" else "No product matching \"$targetName\" was found."
                        }
                    )
                }
                deleteProduct(matched.id)
            }
            "add_due" -> {
                val dueAmt = d.saleTotalAmount ?: d.expenseAmount ?: 0.0
                val cname = d.customerName?.trim().orEmpty()
                val existing = cname.takeIf { it.isNotBlank() }?.let { n ->
                    state.customers.firstOrNull { it.name.equals(n, true) }
                }
                if (dueAmt > 0.0 && (existing != null || cname.isNotBlank())) {
                    addManualCustomerDue(
                        existingCustomer = existing,
                        newName = cname,
                        newPhone = d.customerPhone.orEmpty(),
                        newAddress = "",
                        dueAmount = dueAmt,
                        note = d.note.orEmpty()
                    )
                } else {
                    return VoiceExecOutcome(if (lang == "bn") "কাস্টমারের নাম এবং কত টাকা বাকি সেটা বলুন।" else "Please specify the customer name and due amount.")
                }
            }
            "add_expense" -> {
                val amt = d.expenseAmount ?: d.saleTotalAmount ?: 0.0
                if (amt > 0.0) {
                    val cat = d.expenseCategory?.ifBlank { null }
                        ?: if (lang == "bn") "দোকান খরচ" else "Shop Expense"
                    addExpense(
                        category = cat,
                        amount = amt,
                        date = state.selectedDateKey,
                        method = method,
                        desc = d.note.orEmpty()
                    )
                } else {
                    return VoiceExecOutcome(if (lang == "bn") "খরচের টাকার পরিমাণটি বলুন।" else "Please state the expense amount.")
                }
            }
        }
        return VoiceExecOutcome()
    }

    internal data class VoiceCustomerResolution(
        val matchedCustomer: CustomerDto?,
        val resolvedName: String,
        val resolvedPhone: String,
        val needsCustomerName: Boolean
    )

    private fun mergeCashEntriesFromServer(
        bizId: String,
        serverDtos: List<CashEntryDto>,
        pendingOutbox: List<PendingSyncOp>
    ) {
        val currentLocal = cashStore.load(bizId)
        val localById = currentLocal.associateBy { it.id }

        val pendingDeleteIds = pendingOutbox
            .filter { it.opType == "DELETE_CASH_ENTRY" }
            .flatMap { op ->
                val resolved = offlineStore.resolveAlias(bizId, op.targetId) ?: op.targetId
                listOf(op.targetId, resolved)
            }
            .toSet()

        val pendingCreateOps = pendingOutbox.filter { it.opType == "CREATE_CASH_ENTRY" }
        val pendingCreateLocalIds = pendingCreateOps.mapNotNull { op -> op.localId.takeIf { it.isNotBlank() } }.toSet()
        val serverIds = serverDtos.map { it.id }.toSet()
        val serverInvoiceNos = serverDtos.mapNotNull { it.invoiceNumber.trim().takeIf { n -> n.isNotBlank() } }.toSet()

        val mergedFromServer = serverDtos
            .filterNot { it.id in pendingDeleteIds }
            .map { dto ->
                val matchedLocal = localById[dto.id]
                    ?: currentLocal.firstOrNull {
                        it.invoiceNumber.isNotBlank() && it.invoiceNumber.equals(dto.invoiceNumber, ignoreCase = true)
                    }
                CashManualEntry.fromDto(dto, existingLocal = matchedLocal)
            }

        val stillPendingLocal = currentLocal.filter { local ->
            if (local.id in pendingDeleteIds) return@filter false
            val resolvedId = offlineStore.resolveAlias(bizId, local.id) ?: local.id
            val alreadyOnServer = local.id in serverIds ||
                resolvedId in serverIds ||
                (local.invoiceNumber.isNotBlank() && local.invoiceNumber in serverInvoiceNos)
            if (alreadyOnServer) return@filter false
            // Preserve entries with queued CREATE ops or not yet synced local entries
            local.id in pendingCreateLocalIds || !local.isSynced
        }

        val combined = (mergedFromServer + stillPendingLocal)
            .distinctBy { it.id }
            .sortedByDescending { it.createdAtMs }
        cashStore.replaceAll(bizId, combined)
        if (_uiState.value.activeBusiness?.id == bizId) {
            _cashEntries.value = combined
        }
    }

    fun refreshCashEntriesSilently(bizIdOverride: String? = null) {
        val bizId = bizIdOverride?.takeIf { it.isNotBlank() } ?: _uiState.value.activeBusiness?.id ?: return
        if (_uiState.value.gateState != AuthGateState.READY) return
        viewModelScope.launch(Dispatchers.IO) {
            if (!cashPullMutex.tryLock()) return@launch
            try {
                _isCashSyncing.value = true
                // Flush pending cash mutations first so our own updates hit Web immediately
                val pending = offlineStore.getOutbox(bizId)
                val hasPendingCashOps = pending.any {
                    it.opType == "CREATE_CASH_ENTRY" || it.opType == "DELETE_CASH_ENTRY"
                }
                if (hasPendingCashOps) {
                    runCatching { syncEngine.flushOutboxSilently(bizId) }
                }
                val res = repo.getCashEntries(bizId)
                res.onSuccess { serverRows ->
                    _cashSyncTableMissing.value = false
                    mergeCashEntriesFromServer(bizId, serverRows, offlineStore.getOutbox(bizId))
                }.onFailure { err ->
                    val msg = err.message.orEmpty()
                    if (msg.contains("cash_entries", ignoreCase = true) &&
                        (msg.contains("does not exist", ignoreCase = true) ||
                            msg.contains("PGRST205", ignoreCase = true) ||
                            msg.contains("404", ignoreCase = true) ||
                            msg.contains("Could not find", ignoreCase = true))
                    ) {
                        _cashSyncTableMissing.value = true
                    }
                    Log.w("HisabNexaSync", "cash_entries refresh failed: $msg")
                }
            } finally {
                _isCashSyncing.value = false
                cashPullMutex.unlock()
            }
        }
    }

    fun addCashIn(
        amount: Double,
        note: String,
        dateKey: String = DateUtils.todayKey(),
        onCreated: (CashManualEntry) -> Unit = {}
    ) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val isBn = userPrefs.value.languageCode == "bn"
        if (amount <= 0.0 || !amount.isFinite()) {
            _uiState.update {
                it.copy(error = if (isBn) "সঠিক টাকার পরিমাণ লিখুন।" else "Please enter a valid amount.")
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val cleanDate = dateKey.ifBlank { DateUtils.todayKey() }
            val localId = "local-cash-${UUID.randomUUID()}"
            val invNo = CashManualEntry.generateInvoiceNumber(CashManualEntry.KIND_CASH_IN, "", cleanDate)
            val entry = CashManualEntry(
                id = localId,
                businessId = bizId,
                kind = CashManualEntry.KIND_CASH_IN,
                amount = CurrencyFormatter.round2(amount),
                entryDate = cleanDate,
                createdAtMs = System.currentTimeMillis(),
                invoiceNumber = invNo,
                note = note.trim(),
                isSynced = false
            )
            val updated = cashStore.addEntry(bizId, entry)
            _cashEntries.value = updated
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_CASH_ENTRY",
                    localId = localId,
                    movementType = CashManualEntry.KIND_CASH_IN,
                    paymentMethod = "",
                    partyName = "",
                    referenceNo = invNo,
                    description = "",
                    note = note.trim(),
                    dateStr = cleanDate,
                    amount = CurrencyFormatter.round2(amount)
                )
            )
            _uiState.update {
                it.copy(
                    message = if (isBn) {
                        "${CurrencyFormatter.bdtLocalized(amount, "bn")} মেইন ক্যাশে যোগ হয়েছে।"
                    } else {
                        "${CurrencyFormatter.bdt(amount)} added to main cash."
                    }
                )
            }
            withContext(Dispatchers.Main) { onCreated(entry) }
            triggerSilentBackgroundSync()
            refreshCashEntriesSilently(bizId)
        }
    }

    fun addCashDeposit(
        channel: String,
        accountNameOrNumber: String,
        amount: Double,
        transactionId: String,
        note: String,
        receiptUri: Uri?,
        dateKey: String = DateUtils.todayKey(),
        onCreated: (CashManualEntry) -> Unit = {}
    ) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val isBn = userPrefs.value.languageCode == "bn"
        if (amount <= 0.0 || !amount.isFinite()) {
            _uiState.update {
                it.copy(error = if (isBn) "সঠিক টাকার পরিমাণ লিখুন।" else "Please enter a valid amount.")
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val savedReceiptPath = cashStore.copyReceiptToDurableStorage(receiptUri)
            val normalizedChannel = CashDepositChannel.fromKey(channel)
            val cleanDate = dateKey.ifBlank { DateUtils.todayKey() }
            val localId = "local-cash-${UUID.randomUUID()}"
            val invNo = CashManualEntry.generateInvoiceNumber(
                kind = CashManualEntry.KIND_CASH_DEPOSIT,
                channel = normalizedChannel.key,
                dateKey = cleanDate
            )
            val roundedAmount = CurrencyFormatter.round2(amount)
            val entry = CashManualEntry(
                id = localId,
                businessId = bizId,
                kind = CashManualEntry.KIND_CASH_DEPOSIT,
                amount = roundedAmount,
                entryDate = cleanDate,
                createdAtMs = System.currentTimeMillis(),
                channel = normalizedChannel.key,
                accountNameOrNumber = accountNameOrNumber.trim(),
                transactionId = transactionId.trim(),
                invoiceNumber = invNo,
                note = note.trim(),
                receiptLocalPath = savedReceiptPath,
                isSynced = false
            )
            val updated = cashStore.addEntry(bizId, entry)
            _cashEntries.value = updated
            offlineStore.enqueueOp(
                PendingSyncOp(
                    businessId = bizId,
                    opType = "CREATE_CASH_ENTRY",
                    localId = localId,
                    movementType = CashManualEntry.KIND_CASH_DEPOSIT,
                    paymentMethod = normalizedChannel.key,
                    partyName = accountNameOrNumber.trim(),
                    referenceNo = invNo,
                    description = transactionId.trim(),
                    note = note.trim(),
                    dateStr = cleanDate,
                    localFilePath = savedReceiptPath,
                    amount = roundedAmount
                )
            )
            _uiState.update {
                it.copy(
                    message = if (isBn) {
                        "মেইন ক্যাশ থেকে ${CurrencyFormatter.bdtLocalized(roundedAmount, "bn")} কেটে ${normalizedChannel.labelBn}-এ জমা হয়েছে (রশিদ: $invNo)।"
                    } else {
                        "${CurrencyFormatter.bdt(roundedAmount)} deducted from cash & deposited via ${normalizedChannel.labelEn} ($invNo)."
                    }
                )
            }
            withContext(Dispatchers.Main) { onCreated(entry) }
            triggerSilentBackgroundSync()
            refreshCashEntriesSilently(bizId)
        }
    }

    fun deleteCashEntry(entryId: String) {
        val bizId = _uiState.value.activeBusiness?.id ?: return
        val isBn = userPrefs.value.languageCode == "bn"
        viewModelScope.launch(Dispatchers.IO) {
            val resolvedId = offlineStore.resolveAlias(bizId, entryId) ?: entryId
            val updated = cashStore.deleteEntry(bizId, entryId)
            _cashEntries.value = updated
            if (!resolvedId.startsWith("local-")) {
                offlineStore.enqueueOp(
                    PendingSyncOp(
                        businessId = bizId,
                        opType = "DELETE_CASH_ENTRY",
                        targetId = resolvedId
                    )
                )
            }
            _uiState.update {
                it.copy(message = if (isBn) "ক্যাশ এন্ট্রি মুছে ফেলা হয়েছে।" else "Cash entry deleted.")
            }
            triggerSilentBackgroundSync()
            refreshCashEntriesSilently(bizId)
        }
    }

    companion object {
        internal fun resolveVoiceSaleCustomer(
            customers: List<CustomerDto>,
            spokenName: String?,
            spokenPhone: String?,
            skipCustomer: Boolean
        ): VoiceCustomerResolution {
            if (skipCustomer) {
                return VoiceCustomerResolution(
                    matchedCustomer = null,
                    resolvedName = "",
                    resolvedPhone = "",
                    needsCustomerName = false
                )
            }
            val cleanName = spokenName?.trim().orEmpty()
            val cleanPhone = spokenPhone?.trim().orEmpty()
            if (cleanName.isBlank()) {
                return VoiceCustomerResolution(
                    matchedCustomer = null,
                    resolvedName = "",
                    resolvedPhone = cleanPhone,
                    needsCustomerName = true
                )
            }
            val nameMatches = customers.filter { it.name.trim().equals(cleanName, ignoreCase = true) }
            val matchedCustomer = if (cleanPhone.isNotBlank()) {
                nameMatches.firstOrNull { it.phone.trim() == cleanPhone } ?: nameMatches.firstOrNull()
            } else {
                nameMatches.firstOrNull()
            }
            val finalPhone = cleanPhone.ifBlank { matchedCustomer?.phone?.trim().orEmpty() }
            return VoiceCustomerResolution(
                matchedCustomer = matchedCustomer,
                resolvedName = cleanName,
                resolvedPhone = finalPhone,
                needsCustomerName = false
            )
        }

        internal fun buildConsolidatedProductMissingMessage(
            itemLabel: String,
            missingParts: List<String>,
            needsOptionalBuy: Boolean,
            lang: String
        ): String {
            return if (lang == "bn") {
                val mainPart = if (missingParts.isNotEmpty()) {
                    "$itemLabel এর ${missingParts.joinToString(", ")} একসাথে বলুন।"
                } else {
                    ""
                }
                val buyHint = if (needsOptionalBuy) {
                    if (mainPart.isNotEmpty()) " ক্রয়মূল্যও বলতে পারেন বা 'বাদ দিন' বলুন।"
                    else "$itemLabel এর ক্রয়মূল্য কত টাকা? (না দিতে চাইলে 'বাদ দিন' বলুন)"
                } else ""
                "$mainPart$buyHint".trim()
            } else {
                val mainPart = if (missingParts.isNotEmpty()) {
                    "Please provide ${missingParts.joinToString(", ")} for $itemLabel."
                } else {
                    ""
                }
                val buyHint = if (needsOptionalBuy) {
                    if (mainPart.isNotEmpty()) " You can also mention purchase price or say 'skip'."
                    else "What is the purchase price of $itemLabel? (or say 'skip')"
                } else ""
                "$mainPart$buyHint".trim()
            }
        }
    }

}
