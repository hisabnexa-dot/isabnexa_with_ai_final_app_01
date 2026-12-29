package com.example.core.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.core.data.CashCalculator
import com.example.core.data.CashLedgerPeriod
import com.example.core.data.CashManualEntry
import com.example.core.model.StockEntryVoucherDto
import com.example.core.util.DateUtils
import com.example.core.util.FinanceMetricsHelper
import com.example.core.util.ProductSpecUtils
import com.example.ui.screens.dashboard.PayableDueCalculator
import com.example.ui.viewmodel.HisabNexaUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.round

object FullAppReportPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN_X = 28f
    private const val MARGIN_TOP = 28f
    private const val MARGIN_BOTTOM = 38f
    private const val CONTENT_W = PAGE_W - (MARGIN_X * 2f)

    private val PRIMARY = Color.parseColor("#800F19")
    private val PRIMARY_DARK = Color.parseColor("#4A080E")
    private val PRIMARY_SOFT = Color.parseColor("#FEF2F2")
    private val INK = Color.parseColor("#111827")
    private val MUTED = Color.parseColor("#4B5563")
    private val BORDER = Color.parseColor("#CBD5E1")
    private val ALT_ROW = Color.parseColor("#F8FAFC")
    private val CARD_BG = Color.parseColor("#F8FAFC")
    private val GREEN = Color.parseColor("#15803D")
    private val RED = Color.parseColor("#B91C1C")
    private val ORANGE = Color.parseColor("#C2410C")

    private data class ColumnSpec(
        val title: String,
        val weight: Float,
        val align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    )

    private fun formatMoney(v: Double, lang: String): String {
        val clean = if (abs(v - round(v)) < 0.005) {
            round(v).toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", v)
        }
        return "৳${DateUtils.localizeDigits(clean, lang)}"
    }

    private fun formatQty(v: Double, lang: String): String {
        val clean = if (abs(v - round(v)) < 0.005) {
            round(v).toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
        }
        return DateUtils.localizeDigits(clean, lang)
    }

    private fun formatNum(v: Int, lang: String): String =
        DateUtils.localizeDigits(v.toString(), lang)

    private fun layoutOf(
        text: String,
        paint: TextPaint,
        widthPx: Int,
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): StaticLayout {
        val safe = text.replace("\u0000", "").ifEmpty { " " }
        return StaticLayout.Builder.obtain(safe, 0, safe.length, paint, widthPx.coerceAtLeast(12))
            .setAlignment(align)
            .setIncludePad(false)
            .setLineSpacing(1.2f, 1.05f)
            .build()
    }

    private fun drawLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private class ReportPdfWriter(
        private val doc: PdfDocument,
        private val shopName: String,
        private val nowFormatted: String,
        private val isBn: Boolean,
        private val lang: String
    ) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PRIMARY; style = Paint.Style.FILL }
        private val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CARD_BG; style = Paint.Style.FILL }
        private val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PRIMARY_SOFT; style = Paint.Style.FILL }
        private val altRowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ALT_ROW; style = Paint.Style.FILL }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BORDER
            style = Paint.Style.STROKE
            strokeWidth = 0.7f
        }
        private val strongLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PRIMARY
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }

        val titleTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subBannerTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FEE2E2")
            textSize = 8.4f
        }
        private val sectionTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PRIMARY_DARK
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val cardLabelTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MUTED
            textSize = 7.8f
        }
        private val cardValueTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            textSize = 11.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val thTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PRIMARY_DARK
            textSize = 7.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val cellTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            textSize = 7.5f
        }
        private val cellBoldTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            textSize = 7.6f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val footerTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MUTED
            textSize = 7.4f
        }

        private var pageIndex = 1
        private var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageIndex).create())
        private var canvas = page.canvas
        private var y = MARGIN_TOP

        init {
            canvas.drawRect(0f, 0f, PAGE_W.toFloat(), PAGE_H.toFloat(), bgPaint)
        }

        fun drawBanner(shopPhone: String, shopAddr: String) {
            val bannerRect = RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + 66f)
            canvas.drawRoundRect(bannerRect, 10f, 10f, accentPaint)
            val bTitleL = layoutOf(shopName, titleTp, (CONTENT_W - 170f).toInt())
            drawLayout(canvas, bTitleL, MARGIN_X + 14f, y + 11f)
            val contactStr = listOfNotNull(
                shopPhone.takeIf { it.isNotBlank() }?.let { if (isBn) "ফোন: $it" else "Ph: $it" },
                shopAddr.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            if (contactStr.isNotBlank()) {
                val cL = layoutOf(contactStr, subBannerTp, (CONTENT_W - 170f).toInt())
                drawLayout(canvas, cL, MARGIN_X + 14f, y + 32f)
            }
            val reportLabel = if (isBn) "সম্পূর্ণ ব্যবসার প্রতিবেদন\nতারিখ: $nowFormatted" else "Complete Business Report\nDate: $nowFormatted"
            val rL = layoutOf(reportLabel, subBannerTp, 156, Layout.Alignment.ALIGN_OPPOSITE)
            drawLayout(canvas, rL, PAGE_W - MARGIN_X - 170f, y + 16f)
            y += 78f
        }

        private fun drawFooter() {
            val fy = PAGE_H - 22f
            canvas.drawLine(MARGIN_X, fy - 6f, PAGE_W - MARGIN_X, fy - 6f, borderPaint)
            val leftL = layoutOf("Powered by HisabNexa • $nowFormatted", footerTp, (CONTENT_W * 0.72f).toInt())
            val rightTxt = if (isBn) "পৃষ্ঠা ${formatNum(pageIndex, lang)}" else "Page $pageIndex"
            val rightL = layoutOf(rightTxt, footerTp, (CONTENT_W * 0.28f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
            drawLayout(canvas, leftL, MARGIN_X, fy)
            drawLayout(canvas, rightL, PAGE_W - MARGIN_X - (CONTENT_W * 0.28f), fy)
        }

        private fun startNewPage() {
            drawFooter()
            doc.finishPage(page)
            pageIndex += 1
            page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageIndex).create())
            canvas = page.canvas
            canvas.drawRect(0f, 0f, PAGE_W.toFloat(), PAGE_H.toFloat(), bgPaint)
            val barL = layoutOf("$shopName — ${if (isBn) "সম্পূর্ণ ব্যবসার প্রতিবেদন" else "Complete Business Report"}", footerTp, CONTENT_W.toInt())
            drawLayout(canvas, barL, MARGIN_X, 16f)
            canvas.drawLine(MARGIN_X, 28f, PAGE_W - MARGIN_X, 28f, strongLinePaint)
            y = 38f
        }

        private fun ensureSpace(needed: Float) {
            if (y + needed > PAGE_H - MARGIN_BOTTOM) {
                startNewPage()
            }
        }

        fun drawSectionHeader(title: String) {
            ensureSpace(28f)
            canvas.drawRoundRect(RectF(MARGIN_X, y + 1f, MARGIN_X + 3.5f, y + 15f), 2f, 2f, accentPaint)
            val l = layoutOf(title, sectionTp, (CONTENT_W - 10f).toInt())
            drawLayout(canvas, l, MARGIN_X + 9f, y)
            y += maxOf(16f, l.height.toFloat()) + 3f
            canvas.drawLine(MARGIN_X, y, PAGE_W - MARGIN_X, y, borderPaint)
            y += 7f
        }

        fun drawMetricGrid(items: List<Triple<String, String, Int>>, cols: Int) {
            val gap = 8f
            val cardW = (CONTENT_W - gap * (cols - 1)) / cols
            val cardH = 44f
            items.chunked(cols).forEach { rowItems ->
                ensureSpace(cardH + 8f)
                rowItems.forEachIndexed { idx, (label, value, vColor) ->
                    val left = MARGIN_X + idx * (cardW + gap)
                    val rect = RectF(left, y, left + cardW, y + cardH)
                    canvas.drawRoundRect(rect, 6f, 6f, cardBgPaint)
                    canvas.drawRoundRect(rect, 6f, 6f, borderPaint)
                    val labL = layoutOf(label, cardLabelTp, (cardW - 14f).toInt())
                    drawLayout(canvas, labL, left + 7f, y + 7f)
                    val valTp = TextPaint(cardValueTp).apply { color = vColor }
                    val valL = layoutOf(value, valTp, (cardW - 14f).toInt())
                    drawLayout(canvas, valL, left + 7f, y + 21f)
                }
                y += cardH + 7f
            }
            y += 4f
        }

        private fun drawTableHeaderRow(columns: List<ColumnSpec>, colWidths: List<Float>) {
            val headerCells = columns.mapIndexed { i, col ->
                layoutOf(col.title, thTp, (colWidths[i] - 8f).toInt(), col.align)
            }
            val rowH = (headerCells.maxOfOrNull { it.height } ?: 12) + 10f
            ensureSpace(rowH + 14f)
            canvas.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, y + rowH, headerBgPaint)
            canvas.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, y + rowH, borderPaint)
            var cx = MARGIN_X
            headerCells.forEachIndexed { i, layout ->
                if (i > 0) canvas.drawLine(cx, y, cx, y + rowH, borderPaint)
                drawLayout(canvas, layout, cx + 4f, y + 5f)
                cx += colWidths[i]
            }
            y += rowH
        }

        fun drawTable(
            columns: List<ColumnSpec>,
            rows: List<List<String>>,
            emptyMessage: String,
            continuationTitle: String
        ) {
            if (rows.isEmpty()) {
                ensureSpace(24f)
                val emptyL = layoutOf(emptyMessage, footerTp, CONTENT_W.toInt())
                drawLayout(canvas, emptyL, MARGIN_X + 6f, y + 4f)
                y += emptyL.height + 14f
                return
            }
            val totalWeight = columns.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
            val colWidths = columns.map { CONTENT_W * (it.weight / totalWeight) }
            drawTableHeaderRow(columns, colWidths)

            rows.forEachIndexed { rIdx, rowVals ->
                val cellLayouts = rowVals.mapIndexed { cIdx, text ->
                    val tp = if (cIdx == columns.lastIndex) cellBoldTp else cellTp
                    layoutOf(text, tp, (colWidths[cIdx] - 8f).toInt(), columns[cIdx].align)
                }
                val rowH = (cellLayouts.maxOfOrNull { it.height } ?: 11) + 8f
                if (y + rowH > PAGE_H - MARGIN_BOTTOM) {
                    startNewPage()
                    drawSectionHeader(continuationTitle)
                    drawTableHeaderRow(columns, colWidths)
                }
                if (rIdx % 2 == 1) {
                    canvas.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, y + rowH, altRowPaint)
                }
                canvas.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, y + rowH, borderPaint)
                var cx = MARGIN_X
                cellLayouts.forEachIndexed { cIdx, layout ->
                    if (cIdx > 0) canvas.drawLine(cx, y, cx, y + rowH, borderPaint)
                    drawLayout(canvas, layout, cx + 4f, y + 4f)
                    cx += colWidths[cIdx]
                }
                y += rowH
            }
            y += 10f
        }

        fun finish() {
            drawFooter()
            doc.finishPage(page)
        }
    }

    suspend fun generate(
        context: Context,
        state: HisabNexaUiState,
        cashEntries: List<CashManualEntry>,
        isBn: Boolean
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val todayKey = DateUtils.todayKey()
        val timeStamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
        val file = File(dir, "HisabNexa_Full_Report_${todayKey}_${timeStamp}.pdf")

        val lang = if (isBn) "bn" else "en"
        val nowFormatted = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }.format(Date()).let { DateUtils.localizeDigits(it, lang) }

        val canViewPurchase = state.capabilities.canViewPurchasePrice
        val activeProducts = state.products
            .distinctBy { it.id }
            .filter { p ->
                !p.sku.equals("HN-SYS-MANUAL-SALE", ignoreCase = true) &&
                    !p.status.equals("inactive", ignoreCase = true) &&
                    !p.status.equals("deleted", ignoreCase = true)
            }
            .sortedBy { it.name.lowercase() }

        val totalStockQty = activeProducts.sumOf { it.stockQuantity.coerceAtLeast(0.0) }
        val totalStockValue = activeProducts.sumOf { p ->
            val unitVal = if (canViewPurchase && (p.purchasePrice ?: 0.0) > 0.0) {
                p.purchasePrice ?: p.sellingPrice
            } else {
                p.sellingPrice
            }
            p.stockQuantity.coerceAtLeast(0.0) * unitVal
        }

        val todaySalesList = state.sales
            .distinctBy { it.id }
            .filter { DateUtils.localDateKey(it.createdAt) == todayKey }
            .sortedByDescending { it.createdAt.orEmpty() }

        val todaySalesTotal = todaySalesList.sumOf { it.grandTotal }
        val todayProfitFromSales = todaySalesList.sumOf { (it.totalProfit ?: 0.0).coerceAtLeast(0.0) }
        val todayLossFromSales = todaySalesList.sumOf {
            val p = it.totalProfit ?: 0.0
            if (p < 0.0) -p else 0.0
        }

        val todayVouchers = state.stockVouchers
            .distinctBy { it.id }
            .filter { it.id !in state.deletedVoucherIds && DateUtils.localDateKey(it.createdAt) == todayKey }
            .sortedByDescending { it.createdAt.orEmpty() }

        val todayPurchasesLegacy = state.purchases
            .distinctBy { it.id }
            .filter { DateUtils.localDateKey(it.createdAt) == todayKey }

        val todayPurchaseTotal = todayVouchers.sumOf { it.totalCostValue } +
            todayPurchasesLegacy.sumOf { it.grandTotal }

        val todayExpenseTotal = state.expenses
            .distinctBy { it.id }
            .filter { e ->
                val dk = e.expenseDate.ifBlank { DateUtils.localDateKey(e.createdAt) }
                dk == todayKey &&
                    !FinanceMetricsHelper.isLossExpenseCategory(e.category) &&
                    !FinanceMetricsHelper.isCashTransferOrDepositExpense(e.category, e.description)
            }
            .sumOf { it.amount }

        val todayLossExpenses = state.expenses
            .distinctBy { it.id }
            .filter { e ->
                val dk = e.expenseDate.ifBlank { DateUtils.localDateKey(e.createdAt) }
                dk == todayKey && FinanceMetricsHelper.isLossExpenseCategory(e.category)
            }
            .sumOf { it.amount }
        val todayLossTotal = todayLossFromSales + todayLossExpenses

        val cashSummary = CashCalculator.computeSummary(
            sales = state.sales,
            payments = state.payments,
            expenses = state.expenses,
            manualEntries = cashEntries,
            period = CashLedgerPeriod.TODAY,
            anchorDateKey = todayKey
        )

        val customerDueList = state.customers
            .distinctBy { it.id }
            .filter { it.currentDue > 0.01 }
            .sortedByDescending { it.currentDue }
        val totalCustomerDue = customerDueList.sumOf { it.currentDue }

        val payableSummary = PayableDueCalculator.compute(
            purchases = state.purchases,
            suppliers = state.suppliers,
            stockVouchers = state.stockVouchers.filter { it.id !in state.deletedVoucherIds },
            expenses = state.expenses,
            todayKey = todayKey
        )
        val totalPayableDue = payableSummary.items.sumOf { it.remainingDue }
        val invoiceBySaleId = state.invoices.filter { it.saleId.isNotBlank() }.associateBy { it.saleId }

        val doc = PdfDocument()
        try {
            val shopName = state.activeBusiness?.name.orEmpty().ifBlank { "HisabNexa" }
            val writer = ReportPdfWriter(doc, shopName, nowFormatted, isBn, lang)
            writer.drawBanner(
                shopPhone = state.activeBusiness?.phone.orEmpty(),
                shopAddr = state.activeBusiness?.address.orEmpty()
            )

            writer.drawSectionHeader(if (isBn) "১. আজকের সারাংশ ও ক্যাশ হিসাব" else "1. Today's Summary & Cash")
            writer.drawMetricGrid(
                items = listOf(
                    Triple(if (isBn) "আজকের বিক্রি" else "Today Sales", formatMoney(todaySalesTotal, lang), INK),
                    Triple(if (isBn) "আজকের ক্রয়" else "Today Purchase", formatMoney(todayPurchaseTotal, lang), ORANGE),
                    Triple(if (isBn) "আজকের লাভ" else "Today Profit", formatMoney(todayProfitFromSales, lang), GREEN),
                    Triple(if (isBn) "আজকের লস" else "Today Loss", formatMoney(todayLossTotal, lang), RED)
                ),
                cols = 4
            )
            writer.drawMetricGrid(
                items = listOf(
                    Triple(if (isBn) "আজকের দৈনিক খরচ" else "Today Expense", formatMoney(todayExpenseTotal, lang), ORANGE),
                    Triple(if (isBn) "এখন ক্যাশ আছে" else "Current Cash", formatMoney(cashSummary.allTimeCurrentCash, lang), GREEN),
                    Triple(if (isBn) "মোট কাস্টমার বাকি" else "Customer Due", formatMoney(totalCustomerDue, lang), RED),
                    Triple(if (isBn) "মোট দেয় বাকি (সাপ্লায়ার)" else "Supplier Payable", formatMoney(totalPayableDue, lang), RED)
                ),
                cols = 4
            )
            writer.drawMetricGrid(
                items = listOf(
                    Triple(if (isBn) "আজকে ক্যাশ ইন" else "Today Cash In", formatMoney(cashSummary.todaySalesPaidIn + cashSummary.todayCashIn + cashSummary.dueCollectedIn, lang), GREEN),
                    Triple(if (isBn) "আজকে ডিপোজিট/আউট" else "Today Deposit/Out", formatMoney(cashSummary.todayDepositOut + cashSummary.todayExpenseOut, lang), ORANGE),
                    Triple(if (isBn) "মোট পণ্য ও স্টক" else "Active Products & Qty", "${formatNum(activeProducts.size, lang)} / ${formatQty(totalStockQty, lang)}", INK),
                    Triple(if (isBn) "মোট স্টকের মূল্য" else "Total Stock Value", formatMoney(totalStockValue, lang), PRIMARY_DARK)
                ),
                cols = 4
            )

            writer.drawSectionHeader(
                if (isBn) "২. সম্পূর্ণ স্টক ইনভেন্টরি (${formatNum(activeProducts.size, lang)}টি পণ্য)"
                else "2. Complete Stock Inventory (${activeProducts.size} Products)"
            )
            val stockCols = buildList {
                add(ColumnSpec(if (isBn) "নং" else "SL", 0.55f, Layout.Alignment.ALIGN_CENTER))
                add(ColumnSpec(if (isBn) "পণ্য ও ক্যাটাগরি" else "Product & Category", 3.1f))
                add(ColumnSpec(if (isBn) "স্টক" else "Qty", 0.85f, Layout.Alignment.ALIGN_CENTER))
                if (canViewPurchase) add(ColumnSpec(if (isBn) "ক্রয় দর" else "Buy", 1.0f, Layout.Alignment.ALIGN_OPPOSITE))
                add(ColumnSpec(if (isBn) "বিক্রয় দর" else "Sell", 1.0f, Layout.Alignment.ALIGN_OPPOSITE))
                add(ColumnSpec(if (isBn) "মোট মূল্য" else "Value", 1.15f, Layout.Alignment.ALIGN_OPPOSITE))
            }
            val stockRows = activeProducts.mapIndexed { idx, p ->
                val spec = ProductSpecUtils.parseProductSpec(p)
                val cleanName = ProductSpecUtils.stripSpecSuffix(p.name).ifBlank { p.name }
                val metaParts = buildList {
                    if (p.categoryName.isNotBlank()) add(p.categoryName)
                    if (spec.ram.isNotBlank() || spec.rom.isNotBlank()) {
                        add(listOfNotNull(spec.ram.takeIf { it.isNotBlank() }, spec.rom.takeIf { it.isNotBlank() }).joinToString("/"))
                    }
                    if (spec.color.isNotBlank()) add(spec.color)
                    if (spec.imei.isNotBlank()) add("IMEI:${spec.imei}")
                    else if (p.sku.isNotBlank()) add("SKU:${p.sku}")
                }
                val displayCell = if (metaParts.isNotEmpty()) "$cleanName\n${metaParts.joinToString(" • ")}" else cleanName
                val unitRate = if (canViewPurchase && (p.purchasePrice ?: 0.0) > 0.0) p.purchasePrice ?: p.sellingPrice else p.sellingPrice
                val value = p.stockQuantity.coerceAtLeast(0.0) * unitRate
                buildList {
                    add(formatNum(idx + 1, lang))
                    add(displayCell)
                    add("${formatQty(p.stockQuantity, lang)} ${p.unit}")
                    if (canViewPurchase) add(formatMoney(p.purchasePrice ?: 0.0, lang))
                    add(formatMoney(p.sellingPrice, lang))
                    add(formatMoney(value, lang))
                }
            }
            writer.drawTable(
                columns = stockCols,
                rows = stockRows,
                emptyMessage = if (isBn) "কোনো সক্রিয় পণ্য পাওয়া যায়নি।" else "No active products found.",
                continuationTitle = if (isBn) "২. সম্পূর্ণ স্টক ইনভেন্টরি (চলমান)" else "2. Stock Inventory (Cont.)"
            )

            writer.drawSectionHeader(
                if (isBn) "৩. আজকের বিক্রি ও বিক্রিত পণ্য (${formatNum(todaySalesList.size, lang)}টি)"
                else "3. Today's Sales (${todaySalesList.size})"
            )
            val salesCols = listOf(
                ColumnSpec(if (isBn) "ইনভয়েস" else "Invoice", 1.15f),
                ColumnSpec(if (isBn) "কাস্টমার" else "Customer", 1.55f),
                ColumnSpec(if (isBn) "পণ্যসমূহ" else "Items", 2.4f),
                ColumnSpec(if (isBn) "মোট" else "Total", 1.0f, Layout.Alignment.ALIGN_OPPOSITE),
                ColumnSpec(if (isBn) "জমা" else "Paid", 0.95f, Layout.Alignment.ALIGN_OPPOSITE),
                ColumnSpec(if (isBn) "বাকি" else "Due", 0.9f, Layout.Alignment.ALIGN_OPPOSITE)
            )
            val salesRows = todaySalesList.map { sale ->
                val inv = invoiceBySaleId[sale.id]
                val itemsDesc = inv?.itemsSnapshot?.joinToString(", ") { item ->
                    "${ProductSpecUtils.stripSpecSuffix(item.productName).ifBlank { item.productName }} (${formatQty(item.quantity, lang)})"
                }.orEmpty().ifBlank { sale.notes.ifBlank { "-" } }
                val custLabel = sale.customerName.ifBlank { if (isBn) "সাধারণ কাস্টমার" else "Walk-in" } +
                    sale.customerPhone.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
                listOf(
                    sale.invoiceNumber.ifBlank { "-" },
                    custLabel,
                    itemsDesc,
                    formatMoney(sale.grandTotal, lang),
                    formatMoney(sale.paidAmount, lang),
                    formatMoney(sale.dueAmount, lang)
                )
            }
            writer.drawTable(
                columns = salesCols,
                rows = salesRows,
                emptyMessage = if (isBn) "আজকে কোনো বিক্রি হয়নি।" else "No sales recorded today.",
                continuationTitle = if (isBn) "৩. আজকের বিক্রি (চলমান)" else "3. Today's Sales (Cont.)"
            )

            writer.drawSectionHeader(
                if (isBn) "৪. আজকের স্টক এন্ট্রি ও ক্রয় (${formatNum(todayVouchers.size + todayPurchasesLegacy.size, lang)}টি)"
                else "4. Today's Stock Entries & Purchases"
            )
            val purCols = listOf(
                ColumnSpec(if (isBn) "ভাউচার" else "Voucher", 1.25f),
                ColumnSpec(if (isBn) "পণ্য / সাপ্লায়ার" else "Product / Supplier", 2.75f),
                ColumnSpec(if (isBn) "পরিমাণ" else "Qty", 0.9f, Layout.Alignment.ALIGN_CENTER),
                ColumnSpec(if (isBn) "দর" else "Rate", 1.0f, Layout.Alignment.ALIGN_OPPOSITE),
                ColumnSpec(if (isBn) "মোট" else "Total", 1.15f, Layout.Alignment.ALIGN_OPPOSITE)
            )
            val purRows = buildList {
                todayVouchers.forEach { v: StockEntryVoucherDto ->
                    val nameMeta = if (v.supplierOrSource.isNotBlank()) "${v.productName.ifBlank { "-" }}\n${v.supplierOrSource}" else v.productName.ifBlank { "-" }
                    add(listOf(v.voucherNumber.ifBlank { "-" }, nameMeta, "${formatQty(v.quantity, lang)} ${v.unit}", formatMoney(v.unitPurchasePrice, lang), formatMoney(v.totalCostValue, lang)))
                }
                todayPurchasesLegacy.forEach { p ->
                    add(listOf(p.purchaseNumber.ifBlank { "PUR" }, p.supplierName.ifBlank { if (isBn) "সাপ্লায়ার" else "Supplier" }, "-", "-", formatMoney(p.grandTotal, lang)))
                }
            }
            writer.drawTable(
                columns = purCols,
                rows = purRows,
                emptyMessage = if (isBn) "আজকে কোনো স্টক এন্ট্রি বা ক্রয় নেই।" else "No stock entries or purchases today.",
                continuationTitle = if (isBn) "৪. আজকের স্টক এন্ট্রি (চলমান)" else "4. Today's Stock Entries (Cont.)"
            )

            val recentExpenses = state.expenses
                .distinctBy { it.id }
                .filterNot { FinanceMetricsHelper.isCashTransferOrDepositExpense(it.category, it.description) }
                .sortedByDescending { it.expenseDate.ifBlank { DateUtils.localDateKey(it.createdAt) } }
                .take(30)
            writer.drawSectionHeader(
                if (isBn) "৫. দোকানের খরচ (আজকে ও সাম্প্রতিক)"
                else "5. Shop Expenses (Today & Recent)"
            )
            val expCols = listOf(
                ColumnSpec(if (isBn) "তারিখ" else "Date", 1.1f),
                ColumnSpec(if (isBn) "খাত" else "Category", 1.6f),
                ColumnSpec(if (isBn) "বিবরণ" else "Description", 2.9f),
                ColumnSpec(if (isBn) "টাকা" else "Amount", 1.15f, Layout.Alignment.ALIGN_OPPOSITE)
            )
            val expRows = recentExpenses.map { e ->
                listOf(
                    e.expenseDate.ifBlank { DateUtils.shortDate(e.createdAt) },
                    e.category.ifBlank { "-" },
                    e.description.replace(Regex("\\[PAYABLE:[^\\]]+\\]"), "").trim().ifBlank { "-" },
                    formatMoney(e.amount, lang)
                )
            }
            writer.drawTable(
                columns = expCols,
                rows = expRows,
                emptyMessage = if (isBn) "কোনো খরচের রেকর্ড নেই।" else "No expense records found.",
                continuationTitle = if (isBn) "৫. দোকানের খরচ (চলমান)" else "5. Shop Expenses (Cont.)"
            )

            writer.drawSectionHeader(
                if (isBn) "৬. কাস্টমার বাকি তালিকা (${formatNum(customerDueList.size, lang)} জন • ${formatMoney(totalCustomerDue, lang)})"
                else "6. Customer Dues (${customerDueList.size} • ${formatMoney(totalCustomerDue, lang)})"
            )
            val custDueCols = listOf(
                ColumnSpec(if (isBn) "নং" else "SL", 0.55f, Layout.Alignment.ALIGN_CENTER),
                ColumnSpec(if (isBn) "কাস্টমারের নাম" else "Customer Name", 2.2f),
                ColumnSpec(if (isBn) "মোবাইল" else "Phone", 1.55f),
                ColumnSpec(if (isBn) "ঠিকানা" else "Address", 1.7f),
                ColumnSpec(if (isBn) "বাকি টাকা" else "Due Amount", 1.2f, Layout.Alignment.ALIGN_OPPOSITE)
            )
            val custDueRows = customerDueList.mapIndexed { idx, c ->
                listOf(formatNum(idx + 1, lang), c.name.ifBlank { "-" }, DateUtils.localizeDigits(c.phone.ifBlank { "-" }, lang), c.address.ifBlank { "-" }, formatMoney(c.currentDue, lang))
            }
            writer.drawTable(
                columns = custDueCols,
                rows = custDueRows,
                emptyMessage = if (isBn) "কোনো কাস্টমার বাকি নেই।" else "No pending customer dues.",
                continuationTitle = if (isBn) "৬. কাস্টমার বাকি (চলমান)" else "6. Customer Dues (Cont.)"
            )

            writer.drawSectionHeader(
                if (isBn) "৭. দেয় বাকি / সাপ্লায়ার পাওনা (${formatNum(payableSummary.items.size, lang)}টি • ${formatMoney(totalPayableDue, lang)})"
                else "7. Supplier Payables (${payableSummary.items.size} • ${formatMoney(totalPayableDue, lang)})"
            )
            val payCols = listOf(
                ColumnSpec(if (isBn) "রেফারেন্স" else "Ref", 1.25f),
                ColumnSpec(if (isBn) "সাপ্লায়ার / পার্টি" else "Supplier / Party", 2.4f),
                ColumnSpec(if (isBn) "মোবাইল" else "Phone", 1.4f),
                ColumnSpec(if (isBn) "মোট বিল" else "Bill", 1.05f, Layout.Alignment.ALIGN_OPPOSITE),
                ColumnSpec(if (isBn) "দেয় বাকি" else "Remaining", 1.15f, Layout.Alignment.ALIGN_OPPOSITE)
            )
            val payRows = payableSummary.items.map { item ->
                listOf(item.referenceLabel, item.partyName, DateUtils.localizeDigits(item.partyPhone.ifBlank { "-" }, lang), formatMoney(item.totalAmount, lang), formatMoney(item.remainingDue, lang))
            }
            writer.drawTable(
                columns = payCols,
                rows = payRows,
                emptyMessage = if (isBn) "কোনো দেয় বাকি নেই।" else "No pending supplier payables.",
                continuationTitle = if (isBn) "৭. দেয় বাকি (চলমান)" else "7. Supplier Payables (Cont.)"
            )

            writer.finish()
            FileOutputStream(file).use { out ->
                doc.writeTo(out)
                out.flush()
            }
        } finally {
            runCatching { doc.close() }
        }
        check(file.exists() && file.length() > 0L) { "Generated PDF file is empty" }
        file
    }
}
