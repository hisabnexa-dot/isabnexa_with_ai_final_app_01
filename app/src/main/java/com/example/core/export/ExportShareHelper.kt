package com.example.core.export

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.R
import com.example.core.model.CustomerDto
import com.example.core.model.InvoiceDto
import com.example.core.model.LedgerEntryDto
import com.example.core.model.ProductDto
import com.example.core.model.StockEntryVoucherDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.ProductSpecUtils
import com.example.ui.theme.InvoicePaperFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object ExportShareHelper {

    private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int = 3): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return listOf("")
        if (paint.measureText(clean) <= maxWidth) return listOf(clean)
        val words = clean.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current.clear()
                current.append(candidate)
            } else {
                if (current.isNotEmpty()) {
                    lines.add(current.toString())
                    current.clear()
                    if (lines.size >= maxLines) break
                }
                if (paint.measureText(word) <= maxWidth) {
                    current.append(word)
                } else {
                    var part = word
                    while (part.isNotEmpty() && lines.size < maxLines) {
                        var cut = part.length
                        while (cut > 1 && paint.measureText(part.substring(0, cut)) > maxWidth) {
                            cut--
                        }
                        lines.add(part.substring(0, cut))
                        part = part.substring(cut)
                    }
                }
            }
        }
        if (current.isNotEmpty() && lines.size < maxLines) {
            lines.add(current.toString())
        }
        return lines.ifEmpty { listOf(clean.take(40)) }
    }

    fun resolveRenderableLogoUrl(preferredUrl: String?, secondaryUrl: String? = null): String? {
        fun isUsable(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val trimmed = url.trim()
            return when {
                trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true) ||
                    trimmed.startsWith("content://", ignoreCase = true) -> true
                trimmed.startsWith("file://", ignoreCase = true) -> {
                    val path = runCatching { Uri.parse(trimmed).path }.getOrNull()
                    !path.isNullOrBlank() && File(path).exists()
                }
                else -> File(trimmed).exists()
            }
        }
        return preferredUrl?.trim()?.takeIf(::isUsable)
            ?: secondaryUrl?.trim()?.takeIf(::isUsable)
    }

    suspend fun loadLogoBitmap(context: Context, logoUrl: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (!logoUrl.isNullOrBlank()) {
            val trimmed = logoUrl.trim()
            val loaded = when {
                trimmed.startsWith("file://", ignoreCase = true) -> runCatching {
                    val path = Uri.parse(trimmed).path
                    if (!path.isNullOrBlank() && File(path).exists()) BitmapFactory.decodeFile(path) else null
                }.getOrNull()
                trimmed.startsWith("content://", ignoreCase = true) -> runCatching {
                    context.contentResolver.openInputStream(Uri.parse(trimmed))?.use {
                        BitmapFactory.decodeStream(it)
                    }
                }.getOrNull()
                trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true) -> runCatching {
                    val conn = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 6000
                        readTimeout = 6000
                        instanceFollowRedirects = true
                    }
                    try {
                        conn.inputStream.use { BitmapFactory.decodeStream(it) }
                    } finally {
                        runCatching { conn.disconnect() }
                    }
                }.getOrNull()
                else -> runCatching {
                    val f = File(trimmed)
                    if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
                }.getOrNull()
            }
            if (loaded != null) return@withContext loaded
        }
        runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.img_hisabnexa_logo)
        }.getOrNull()
    }

    private fun fmtThermalAmt(v: Double, isBn: Boolean): String {
        val clean = if (kotlin.math.abs(v - kotlin.math.round(v)) < 0.005) {
            kotlin.math.round(v).toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.2f", v)
        }
        return DateUtils.localizeDigits(clean, if (isBn) "bn" else "en")
    }

    private fun fmtThermalQty(v: Double, isBn: Boolean): String {
        val clean = if (kotlin.math.abs(v - kotlin.math.round(v)) < 0.005) {
            kotlin.math.round(v).toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
        }
        return DateUtils.localizeDigits(clean, if (isBn) "bn" else "en")
    }

    private fun buildThermalLayout(
        text: String,
        paint: TextPaint,
        widthPx: Int,
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): StaticLayout {
        val safe = text.ifEmpty { " " }
        return StaticLayout.Builder.obtain(safe, 0, safe.length, paint, widthPx.coerceAtLeast(10))
            .setAlignment(align)
            .setIncludePad(false)
            .setLineSpacing(1.5f, 1.05f)
            .build()
    }

    private fun drawThermalLayout(canvas: Canvas, layout: StaticLayout, x: Float, yTop: Float) {
        canvas.save()
        canvas.translate(x, yTop)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawThermalPairRow(
        canvas: Canvas,
        pageW: Int,
        padX: Float,
        contentW: Int,
        left: String,
        right: String,
        yTop: Float,
        leftTp: TextPaint,
        rightTp: TextPaint
    ): Float {
        val rightW = (contentW * 0.48f).toInt()
        val leftW = (contentW * 0.68f).toInt()
        val rightLayout = buildThermalLayout(right, rightTp, rightW, Layout.Alignment.ALIGN_OPPOSITE)
        val leftLayout = buildThermalLayout(left, leftTp, leftW, Layout.Alignment.ALIGN_NORMAL)
        drawThermalLayout(canvas, leftLayout, padX, yTop)
        drawThermalLayout(canvas, rightLayout, pageW - padX - rightW, yTop)
        return maxOf(leftLayout.height, rightLayout.height).toFloat()
    }

    private fun writeThermalInvoicePdf(
        file: File,
        invoice: InvoiceDto,
        resolvedNames: List<Triple<String, String, List<String>>>,
        resolvedImeis: List<String>,
        previousDue: Double,
        isBn: Boolean
    ) {
        val pageW = 226
        val padX = 12f
        val contentW = (pageW - padX * 2f).toInt()
        val ink = Color.parseColor("#111827")
        val mutedInk = Color.parseColor("#374151")

        val shopTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 13.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val addrTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = mutedInk; textSize = 7.6f }
        val metaTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 8.4f }
        val metaBoldTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 8.6f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemTitleTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 9.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemSubTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = mutedInk; textSize = 7.4f }
        val totalTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 11.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val footerTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 8.6f }
        val poweredTp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = mutedInk; textSize = 7.6f }
        val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.STROKE
            strokeWidth = 0.85f
            pathEffect = DashPathEffect(floatArrayOf(2.8f, 2.2f), 0f)
        }
        val solidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.STROKE
            strokeWidth = 0.85f
        }

        val parsedDate = DateUtils.parseIsoDate(invoice.issuedAt)
        val rawDate = if (parsedDate != null) {
            java.text.SimpleDateFormat("dd/MM/yyyy hh:mm a", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getDefault()
            }.format(parsedDate)
        } else {
            DateUtils.shortDate(invoice.issuedAt)
        }
        val dateStr = DateUtils.localizeDigits(rawDate, if (isBn) "bn" else "en")
        val shopNameTxt = invoice.businessName.ifBlank { "HisabNexa" }
        val custPhonePart = invoice.customerPhone.takeIf { it.isNotBlank() }?.let {
            " (${DateUtils.localizeDigits(it, if (isBn) "bn" else "en")})"
        }.orEmpty()
        val custLine = "${if (isBn) "কাস্টমার" else "Customer"}: ${invoice.customerName.ifBlank { if (isBn) "সাধারণ কাস্টমার" else "Walk-in" }}$custPhonePart"
        val sellerLine = invoice.businessPhone.takeIf { it.isNotBlank() }?.let {
            "${if (isBn) "বিক্রেতা" else "Seller"}: $it"
        }.orEmpty()
        val payLabel = when (invoice.paymentMethod.lowercase()) {
            "bkash" -> if (isBn) "বিকাশ" else "bKash"
            "nagad" -> if (isBn) "নগদ" else "Nagad"
            "rocket" -> if (isBn) "রকেট" else "Rocket"
            "bank" -> if (isBn) "ব্যাংক" else "Bank"
            "card" -> if (isBn) "কার্ড" else "Card"
            "due" -> if (isBn) "বাকি" else "Due"
            else -> if (isBn) "ক্যাশ" else "Cash"
        }
        val totalDueAll = (previousDue + invoice.dueAmount).coerceAtLeast(0.0)

        val shopLayout = buildThermalLayout(shopNameTxt, shopTp, contentW, Layout.Alignment.ALIGN_CENTER)
        val addrLayout = if (invoice.businessAddress.isNotBlank()) {
            buildThermalLayout(invoice.businessAddress, addrTp, contentW, Layout.Alignment.ALIGN_CENTER)
        } else null
        val custLayout = buildThermalLayout(custLine, metaTp, contentW)
        val sellerLayout = if (sellerLine.isNotBlank()) buildThermalLayout(sellerLine, metaTp, contentW) else null
        val totalDueLabel = if (isBn) "সর্বমোট বাকি (আগের + এখনকার)" else "Total Due (Prev + Now)"
        val totalDueLabelLayout = buildThermalLayout(totalDueLabel, metaBoldTp, (contentW * 0.72f).toInt())

        var estimatedH = 16f + shopLayout.height + (addrLayout?.let { it.height + 2f } ?: 0f) + 12f
        estimatedH += 14f + custLayout.height + 2f + (sellerLayout?.let { it.height + 2f } ?: 0f) + 12f
        invoice.itemsSnapshot.forEachIndexed { idx, item ->
            val (cleanName, ramRom, colorLines) = resolvedNames[idx]
            val imei = resolvedImeis[idx]
            estimatedH += buildThermalLayout(cleanName, itemTitleTp, contentW).height + 15f
            if (imei.isNotBlank()) estimatedH += 11f
            if (ramRom.isNotBlank()) estimatedH += 11f
            estimatedH += colorLines.size * 11f
            if (item.discount > 0.0) estimatedH += 11f
            if (idx < invoice.itemsSnapshot.lastIndex) estimatedH += 5f
        }
        estimatedH += 14f + 14f
        if (invoice.discountTotal > 0.0) estimatedH += 12f
        if (invoice.vatAmount > 0.0) estimatedH += 12f
        estimatedH += 10f + 20f + 10f + 16f + 14f + 14f + totalDueLabelLayout.height + 16f + 30f + 20f

        val pageH = estimatedH.toInt().coerceAtLeast(300)
        val thermalDoc = PdfDocument()
        try {
            val tPage = thermalDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            val c = tPage.canvas
            c.drawColor(Color.WHITE)

            var y = 14f
            drawThermalLayout(c, shopLayout, padX, y)
            y += shopLayout.height + 2f
            if (addrLayout != null) {
                drawThermalLayout(c, addrLayout, padX, y)
                y += addrLayout.height + 2f
            }
            y += 4f
            c.drawLine(padX, y, pageW - padX, y, dashedPaint)
            y += 6f

            y += drawThermalPairRow(c, pageW, padX, contentW, invoice.invoiceNumber, dateStr, y, metaBoldTp, metaTp) + 2f
            drawThermalLayout(c, custLayout, padX, y)
            y += custLayout.height + 2f
            if (sellerLayout != null) {
                drawThermalLayout(c, sellerLayout, padX, y)
                y += sellerLayout.height + 2f
            }
            y += 4f
            c.drawLine(padX, y, pageW - padX, y, dashedPaint)
            y += 6f

            invoice.itemsSnapshot.forEachIndexed { idx, item ->
                val (cleanName, ramRom, colorLines) = resolvedNames[idx]
                val imei = resolvedImeis[idx]
                val nameLayout = buildThermalLayout(cleanName, itemTitleTp, contentW)
                drawThermalLayout(c, nameLayout, padX, y)
                y += nameLayout.height + 1.5f
                val qtyPriceTxt = "${fmtThermalQty(item.quantity, isBn)} × ${fmtThermalAmt(item.unitPrice, isBn)}"
                y += drawThermalPairRow(c, pageW, padX, contentW, qtyPriceTxt, fmtThermalAmt(item.lineTotal, isBn), y, metaTp, metaBoldTp) + 1.5f
                if (imei.isNotBlank()) {
                    val l = buildThermalLayout("IMEI: $imei", itemSubTp, contentW)
                    drawThermalLayout(c, l, padX, y)
                    y += l.height + 1f
                }
                if (ramRom.isNotBlank()) {
                    val l = buildThermalLayout(ramRom, itemSubTp, contentW)
                    drawThermalLayout(c, l, padX, y)
                    y += l.height + 1f
                }
                colorLines.forEach { cl ->
                    val l = buildThermalLayout(cl, itemSubTp, contentW)
                    drawThermalLayout(c, l, padX, y)
                    y += l.height + 1f
                }
                if (item.discount > 0.0) {
                    val l = buildThermalLayout("${if (isBn) "ছাড়" else "Discount"}: -${fmtThermalAmt(item.discount, isBn)}", itemSubTp, contentW)
                    drawThermalLayout(c, l, padX, y)
                    y += l.height + 1f
                }
                if (idx < invoice.itemsSnapshot.lastIndex) {
                    y += 4f
                }
            }

            y += 4f
            c.drawLine(padX, y, pageW - padX, y, dashedPaint)
            y += 6f

            y += drawThermalPairRow(c, pageW, padX, contentW, if (isBn) "মোট" else "Subtotal", fmtThermalAmt(invoice.subtotal, isBn), y, metaTp, metaTp) + 2f
            if (invoice.discountTotal > 0.0) {
                y += drawThermalPairRow(c, pageW, padX, contentW, if (isBn) "ছাড়" else "Discount", "-${fmtThermalAmt(invoice.discountTotal, isBn)}", y, itemSubTp, itemSubTp) + 2f
            }
            if (invoice.vatAmount > 0.0) {
                y += drawThermalPairRow(c, pageW, padX, contentW, if (isBn) "ভ্যাট" else "VAT", fmtThermalAmt(invoice.vatAmount, isBn), y, itemSubTp, itemSubTp) + 2f
            }

            y += 3f
            c.drawLine(padX, y, pageW - padX, y, solidPaint)
            y += 5f
            y += drawThermalPairRow(c, pageW, padX, contentW, if (isBn) "সর্বমোট" else "Grand Total", "৳ ${fmtThermalAmt(invoice.grandTotal, isBn)}", y, totalTp, totalTp) + 4f
            c.drawLine(padX, y, pageW - padX, y, solidPaint)
            y += 5f

            y += drawThermalPairRow(c, pageW, padX, contentW, payLabel, fmtThermalAmt(invoice.paidAmount, isBn), y, metaTp, metaTp) + 4f
            y += drawThermalPairRow(c, pageW, padX, contentW, if (isBn) "আগের বাকি" else "Previous Due", fmtThermalAmt(previousDue, isBn), y, metaTp, metaTp) + 2f
            y += drawThermalPairRow(c, pageW, padX, contentW, if (isBn) "এই বিক্রির বাকি" else "This Sale Due", fmtThermalAmt(invoice.dueAmount, isBn), y, metaTp, metaTp) + 2f
            y += drawThermalPairRow(c, pageW, padX, contentW, totalDueLabel, fmtThermalAmt(totalDueAll, isBn), y, metaBoldTp, metaBoldTp) + 5f

            c.drawLine(padX, y, pageW - padX, y, dashedPaint)
            y += 7f
            val thankLayout = buildThermalLayout(
                if (isBn) "ধন্যবাদ, আবার আসবেন!" else "Thank you, visit again!",
                footerTp,
                contentW,
                Layout.Alignment.ALIGN_CENTER
            )
            drawThermalLayout(c, thankLayout, padX, y)
            y += thankLayout.height + 3f
            val brandLayout = buildThermalLayout(
                "Powered by HisabNexa",
                poweredTp,
                contentW,
                Layout.Alignment.ALIGN_CENTER
            )
            drawThermalLayout(c, brandLayout, padX, y)

            thermalDoc.finishPage(tPage)
            FileOutputStream(file).use { thermalDoc.writeTo(it) }
        } finally {
            thermalDoc.close()
        }
    }

    suspend fun generateInvoicePdf(
        context: Context,
        invoice: InvoiceDto,
        thermalMode: Boolean = false,
        shopLogoBitmap: Bitmap? = null,
        products: List<ProductDto> = emptyList(),
        previousDue: Double = 0.0,
        isBn: Boolean = true,
        paperFormat: InvoicePaperFormat = if (thermalMode) InvoicePaperFormat.RECEIPT_80MM else InvoicePaperFormat.A4
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeNum = invoice.invoiceNumber.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "invoice" }
        val suffix = when (paperFormat) {
            InvoicePaperFormat.RECEIPT_80MM -> "_receipt80mm"
            InvoicePaperFormat.A5 -> "_a5"
            InvoicePaperFormat.A4 -> "_a4"
        }
        val file = File(dir, "${safeNum}${suffix}.pdf")

        val logoBmp = shopLogoBitmap ?: runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.img_hisabnexa_logo)
        }.getOrNull()

        data class PdfLineSpec(
            val cleanName: String,
            val ramRom: String,
            val colorLines: List<String>,
            val imei: String = ""
        )
        fun resolvePdfLineSpec(rawName: String, qty: Double): PdfLineSpec {
            val cleanName = ProductSpecUtils.stripSpecSuffix(rawName).ifBlank { rawName }
            val lineSpec = ProductSpecUtils.parseSpec(rawName)
            val lineColorFromName = ProductSpecUtils.extractColorFromName(rawName)
            val (lineRamFromName, lineRomFromName) = ProductSpecUtils.extractRamRom(rawName)
            val imeiFromParens = Regex("IMEI\\s*[:=]\\s*([^•)|,;]+)", RegexOption.IGNORE_CASE)
                .find(rawName)?.groupValues?.get(1)?.trim().orEmpty()
            val matchedProduct = products.firstOrNull { prod ->
                val pClean = ProductSpecUtils.stripSpecSuffix(prod.name)
                prod.name.equals(rawName.trim(), ignoreCase = true) ||
                    (cleanName.isNotBlank() && pClean.equals(cleanName, ignoreCase = true))
            }
            val prodSpec = matchedProduct?.let { ProductSpecUtils.parseProductSpec(it) }
            val mergedRam = ProductSpecUtils.formatMemoryGb(
                lineSpec.ram.ifBlank { lineRamFromName.ifBlank { prodSpec?.ram.orEmpty() } }
            )
            val mergedRom = ProductSpecUtils.formatMemoryGb(
                lineSpec.rom.ifBlank { lineRomFromName.ifBlank { prodSpec?.rom.orEmpty() } }
            )
            val lineParsedColors = lineSpec.color.ifBlank { lineColorFromName }
                .split(Regex("[,;/•+&]|\\band\\b|\\bএবং\\b", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { it.isNotBlank() && it != "-" }
                .distinctBy { it.lowercase() }
            val resolvedColor = lineSpec.color.ifBlank {
                lineColorFromName.ifBlank { prodSpec?.color.orEmpty() }
            }
            val resolvedImei = lineSpec.imei.ifBlank { imeiFromParens.ifBlank { prodSpec?.imei.orEmpty() } }
            val soldQtyInt = qty.toInt().coerceAtLeast(1)
            val prodSingleColor = prodSpec?.color.orEmpty()
                .split(Regex("[,;/•+&]|\\band\\b|\\bএবং\\b", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { it.isNotBlank() && it != "-" }
                .distinctBy { it.lowercase() }
                .size == 1
            val baseColorStock = when {
                lineSpec.colorStock.isNotEmpty() -> lineSpec.colorStock
                lineParsedColors.size == 1 -> linkedMapOf(lineParsedColors.first() to soldQtyInt)
                lineParsedColors.size > 1 -> emptyMap()
                prodSpec != null && prodSpec.colorStock.isNotEmpty() && prodSingleColor -> prodSpec.colorStock
                else -> emptyMap()
            }
            val effectiveSpec = lineSpec.copy(
                color = resolvedColor,
                ram = mergedRam,
                rom = mergedRom,
                imei = resolvedImei,
                colorStock = baseColorStock
            )
            val effectiveColorStock = if (lineParsedColors.size == 1 && baseColorStock.isNotEmpty()) {
                baseColorStock
            } else {
                ProductSpecUtils.resolveEffectiveColorStock(effectiveSpec, qty)
            }
            val ramRom = buildList {
                if (mergedRam.isNotBlank()) add("RAM: $mergedRam")
                if (mergedRom.isNotBlank()) add("ROM: $mergedRom")
            }.joinToString(" | ")
            val colorLines = when {
                effectiveColorStock.isNotEmpty() -> {
                    effectiveColorStock.entries.map { (c, q) ->
                        val unitWord = if (q == 1) "pc" else "pcs"
                        "• $c - $q $unitWord"
                    }
                }
                resolvedColor.isNotBlank() -> {
                    val splitColors = resolvedColor.split(Regex("[,;/•]+")).map { it.trim() }.filter { it.isNotBlank() }
                    if (splitColors.isNotEmpty()) listOf("Color: ${splitColors.joinToString(", ")}") else emptyList()
                }
                else -> emptyList()
            }
            return PdfLineSpec(cleanName = cleanName, ramRom = ramRom, colorLines = colorLines, imei = resolvedImei)
        }

        val resolvedLines = invoice.itemsSnapshot.map { item -> resolvePdfLineSpec(item.productName, item.quantity) }

        if (paperFormat == InvoicePaperFormat.RECEIPT_80MM) {
            writeThermalInvoicePdf(
                file = file,
                invoice = invoice,
                resolvedNames = resolvedLines.map { Triple(it.cleanName, it.ramRom, it.colorLines) },
                resolvedImeis = resolvedLines.map { it.imei },
                previousDue = previousDue,
                isBn = isBn
            )
            return@withContext file
        }

        val totalsRows = buildList {
            add("Subtotal" to CurrencyFormatter.bdt(invoice.subtotal))
            if (invoice.discountTotal > 0) add("Discount" to "-${CurrencyFormatter.bdt(invoice.discountTotal)}")
            if (invoice.vatAmount > 0) add("VAT" to CurrencyFormatter.bdt(invoice.vatAmount))
        }
        val boxH = (totalsRows.size * 16f) + 56f
        val rowStep = 26f

        val isA5 = paperFormat == InvoicePaperFormat.A5
        val pageWidthPt = if (isA5) 420 else 595
        val pageHeightPt = if (isA5) 595 else 842
        val width = 595
        val height = 842
        val scaleX = pageWidthPt.toFloat() / width.toFloat()
        val scaleY = pageHeightPt.toFloat() / height.toFloat()

        val doc = PdfDocument()
        try {
            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, pageNum).create())
            var canvas = page.canvas
            if (isA5) canvas.scale(scaleX, scaleY)

            val sheetOuterMargin = 20f
            val innerPad = 32f

        val backdropPaint = Paint().apply {
            color = Color.parseColor("#DCE5F0")
            style = Paint.Style.FILL
        }
        val shadowPaint = Paint().apply {
            color = Color.parseColor("#B6C4D6")
            style = Paint.Style.FILL
        }
        val paperPaint = Paint().apply {
            color = Color.parseColor("#FFFFFA")
            style = Paint.Style.FILL
        }
        val paperBorderPaint = Paint().apply {
            color = Color.parseColor("#94A3B8")
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        val topBrandBgPaint = Paint().apply {
            color = Color.parseColor("#800F19")
            style = Paint.Style.FILL
        }
        val topBrandPaint = Paint().apply {
            color = Color.WHITE
            textSize = if (thermalMode) 9f else 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val memoBadgePaint = Paint().apply {
            color = Color.parseColor("#FCA5A5")
            textSize = if (thermalMode) 8.5f else 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val shopNamePaint = Paint().apply {
            color = Color.parseColor("#4A080E")
            textSize = if (thermalMode) 12.5f else 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val navyBoldPaint = Paint().apply {
            color = Color.parseColor("#4A080E")
            textSize = if (thermalMode) 9.5f else 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint().apply {
            color = Color.parseColor("#1C1917")
            textSize = if (thermalMode) 8.5f else 10f
        }
        val mutedPaint = Paint().apply {
            color = Color.parseColor("#64748B")
            textSize = if (thermalMode) 7.5f else 9f
        }
        val blueBoldPaint = Paint().apply {
            color = Color.parseColor("#800F19")
            textSize = if (thermalMode) 8.5f else 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val gridLinePaint = Paint().apply {
            color = Color.parseColor("#94A3B8")
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val accentRulePaint = Paint().apply {
            color = Color.parseColor("#800F19")
            strokeWidth = 1.6f
        }
        val altRowPaint = Paint().apply {
            color = Color.parseColor("#FFF8F8")
            style = Paint.Style.FILL
        }
        val tableHeaderBgPaint = Paint().apply {
            color = Color.parseColor("#FEE2E2")
            style = Paint.Style.FILL
        }
        val infoBoxBgPaint = Paint().apply {
            color = Color.parseColor("#F8FAFC")
            style = Paint.Style.FILL
        }
        val duePaint = Paint().apply {
            color = if (invoice.dueAmount > 0) Color.parseColor("#DC2626") else Color.parseColor("#16A34A")
            textSize = if (thermalMode) 9.5f else 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        fun drawPaperBackdrop() {
            if (!thermalMode) {
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backdropPaint)
                canvas.drawRoundRect(
                    RectF(sheetOuterMargin + 4f, sheetOuterMargin + 5f, width - sheetOuterMargin + 4f, height - sheetOuterMargin + 5f),
                    6f, 6f, shadowPaint
                )
            }
            val paperRect = RectF(sheetOuterMargin, sheetOuterMargin, width - sheetOuterMargin, height - sheetOuterMargin)
            canvas.drawRoundRect(paperRect, 6f, 6f, paperPaint)
            canvas.drawRoundRect(paperRect, 6f, 6f, paperBorderPaint)
        }

        val colSl = innerPad
        val colItem = innerPad + (if (thermalMode) 22f else 32f)
        val colQty = if (thermalMode) width * 0.52f else width * 0.52f
        val colRate = if (thermalMode) width * 0.67f else width * 0.66f
        val colTotal = if (thermalMode) width * 0.82f else width * 0.81f
        val tableRight = width - innerPad

        fun drawTableHeader(yTop: Float): Float {
            val h = if (thermalMode) 20f else 24f
            canvas.drawRect(colSl, yTop, tableRight, yTop + h, tableHeaderBgPaint)
            canvas.drawRect(colSl, yTop, tableRight, yTop + h, gridLinePaint)
            canvas.drawLine(colItem, yTop, colItem, yTop + h, gridLinePaint)
            canvas.drawLine(colQty, yTop, colQty, yTop + h, gridLinePaint)
            canvas.drawLine(colRate, yTop, colRate, yTop + h, gridLinePaint)
            canvas.drawLine(colTotal, yTop, colTotal, yTop + h, gridLinePaint)
            val ty = yTop + (if (thermalMode) 13.5f else 16f)
            canvas.drawText("SL", colSl + 5f, ty, blueBoldPaint)
            canvas.drawText("Item", colItem + 5f, ty, blueBoldPaint)
            canvas.drawText("Qty", colQty + 4f, ty, blueBoldPaint)
            canvas.drawText("Rate", colRate + 4f, ty, blueBoldPaint)
            canvas.drawText("Total", colTotal + 4f, ty, blueBoldPaint)
            return yTop + h
        }

        drawPaperBackdrop()

        // Shop Header only (Shop Logo + Shop Name + Phone + Address) — no HisabNexa/Cash Memo colored strip
        var y = sheetOuterMargin + (if (thermalMode) 12f else 18f)
        val shopLogoSize = if (thermalMode) 28f else 42f
        val textStartX = if (logoBmp != null && !logoBmp.isRecycled) {
            val dest = RectF(innerPad, y, innerPad + shopLogoSize, y + shopLogoSize)
            canvas.drawBitmap(logoBmp, Rect(0, 0, logoBmp.width, logoBmp.height), dest, null)
            canvas.drawRect(dest, gridLinePaint)
            innerPad + shopLogoSize + (if (thermalMode) 8f else 12f)
        } else {
            innerPad
        }

        canvas.drawText(
            invoice.businessName.ifBlank { "HisabNexa Store" }.take(if (thermalMode) 24 else 36),
            textStartX,
            y + (if (thermalMode) 12f else 16f),
            shopNamePaint
        )
        val contactLine = listOfNotNull(
            invoice.businessPhone.takeIf { it.isNotBlank() }?.let { "Ph: $it" },
            invoice.businessAddress.takeIf { it.isNotBlank() }?.take(38)
        ).joinToString("  |  ")
        if (contactLine.isNotBlank()) {
            canvas.drawText(contactLine, textStartX, y + (if (thermalMode) 24f else 32f), mutedPaint)
        }

        y += shopLogoSize + (if (thermalMode) 8f else 12f)
        canvas.drawLine(innerPad, y, tableRight, y, accentRulePaint)
        y += (if (thermalMode) 8f else 12f)

        // Bordered Customer & Invoice Info Box
        val infoH = if (thermalMode) 44f else 48f
        canvas.drawRect(innerPad, y, tableRight, y + infoH, infoBoxBgPaint)
        canvas.drawRect(innerPad, y, tableRight, y + infoH, gridLinePaint)
        val midX = innerPad + (tableRight - innerPad) * 0.54f
        canvas.drawLine(midX, y, midX, y + infoH, gridLinePaint)

        canvas.drawText(
            "Customer: ${invoice.customerName.take(if (thermalMode) 16 else 24)}",
            innerPad + 6f,
            y + 16f,
            navyBoldPaint
        )
        canvas.drawText(
            "Phone: ${invoice.customerPhone.ifBlank { "Walk-in" }.take(20)}",
            innerPad + 6f,
            y + 33f,
            mutedPaint
        )
        canvas.drawText(
            "No: ${invoice.invoiceNumber}",
            midX + 6f,
            y + 16f,
            blueBoldPaint
        )
        canvas.drawText(
            "Date: ${DateUtils.shortDate(invoice.issuedAt)} (${invoice.paymentMethod.uppercase()})",
            midX + 6f,
            y + 33f,
            mutedPaint
        )
        y += infoH + (if (thermalMode) 10f else 14f)

        // Bordered Khata Ledger Table
        y = drawTableHeader(y)
        val itemBoldPaint = Paint().apply {
            color = Color.parseColor("#1C1917")
            textSize = if (thermalMode) 8.5f else 9.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val specMetaPaint = Paint().apply {
            color = Color.parseColor("#1D4ED8")
            textSize = if (thermalMode) 7.2f else 8.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val colorMetaPaint = Paint().apply {
            color = Color.parseColor("#334155")
            textSize = if (thermalMode) 7.0f else 8.2f
        }
        val itemColWidth = (colQty - colItem - 10f).coerceAtLeast(60f)
        val lineSpacing = if (thermalMode) 10.5f else 12.2f
        val subLineSpacing = if (thermalMode) 9.5f else 10.8f
        invoice.itemsSnapshot.forEachIndexed { idx, item ->
            val specInfo = resolvedLines[idx]
            val wrappedItemLines = wrapText(specInfo.cleanName, itemBoldPaint, itemColWidth, maxLines = 3)
            val wrappedColorLines = specInfo.colorLines.flatMap { cLine ->
                wrapText(cLine, colorMetaPaint, itemColWidth, maxLines = 2)
            }
            val subCount = (if (specInfo.ramRom.isNotBlank()) 1 else 0) +
                wrappedColorLines.size +
                (if (specInfo.imei.isNotBlank()) 1 else 0)
            val contentH = (if (thermalMode) 8f else 10f) +
                (wrappedItemLines.size * lineSpacing) +
                (subCount * subLineSpacing) +
                (if (subCount > 0) 4f else 2f)
            val dynamicRowHeight = contentH.coerceAtLeast(rowStep)

            if (y + dynamicRowHeight > height - 155f) {
                doc.finishPage(page)
                pageNum += 1
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, pageNum).create())
                canvas = page.canvas
                if (isA5) canvas.scale(scaleX, scaleY)
                drawPaperBackdrop()
                y = sheetOuterMargin + 24f
                canvas.drawText("${invoice.invoiceNumber} (Page $pageNum)", innerPad, y, blueBoldPaint)
                y += 12f
                y = drawTableHeader(y)
            }

            if (idx % 2 == 1) {
                canvas.drawRect(colSl, y, tableRight, y + dynamicRowHeight, altRowPaint)
            }
            canvas.drawRect(colSl, y, tableRight, y + dynamicRowHeight, gridLinePaint)
            canvas.drawLine(colItem, y, colItem, y + dynamicRowHeight, gridLinePaint)
            canvas.drawLine(colQty, y, colQty, y + dynamicRowHeight, gridLinePaint)
            canvas.drawLine(colRate, y, colRate, y + dynamicRowHeight, gridLinePaint)
            canvas.drawLine(colTotal, y, colTotal, y + dynamicRowHeight, gridLinePaint)

            val baseline = y + (if (thermalMode) 12.5f else 14.5f)
            canvas.drawText("${idx + 1}", colSl + 5f, baseline, mutedPaint)
            var cursorY = baseline
            wrappedItemLines.forEach { txtLine ->
                canvas.drawText(txtLine, colItem + 5f, cursorY, itemBoldPaint)
                cursorY += lineSpacing
            }
            if (specInfo.ramRom.isNotBlank()) {
                canvas.drawText(specInfo.ramRom, colItem + 5f, cursorY - 0.5f, specMetaPaint)
                cursorY += subLineSpacing
            }
            wrappedColorLines.forEach { cTxt ->
                canvas.drawText(cTxt, colItem + 5f, cursorY - 0.5f, colorMetaPaint)
                cursorY += subLineSpacing
            }
            if (specInfo.imei.isNotBlank()) {
                canvas.drawText("IMEI: ${specInfo.imei}", colItem + 5f, cursorY - 0.5f, mutedPaint)
                cursorY += subLineSpacing
            }
            val qtyStr = "${if (item.quantity % 1.0 == 0.0) item.quantity.toInt() else item.quantity} ${item.unit}"
            canvas.drawText(qtyStr.take(9), colQty + 4f, baseline, bodyPaint)
            canvas.drawText(CurrencyFormatter.bdt(item.unitPrice), colRate + 4f, baseline, mutedPaint)
            canvas.drawText(CurrencyFormatter.bdt(item.lineTotal), colTotal + 4f, baseline, navyBoldPaint)
            y += dynamicRowHeight
        }

        val sigOffset = if (thermalMode) 36f else 48f
        val footerReserve = if (thermalMode) 26f else 32f
        if (y + 12f + boxH + sigOffset + footerReserve > height - sheetOuterMargin) {
            doc.finishPage(page)
            pageNum += 1
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, pageNum).create())
            canvas = page.canvas
            if (isA5) canvas.scale(scaleX, scaleY)
            drawPaperBackdrop()
            y = sheetOuterMargin + 26f
            canvas.drawText("${invoice.invoiceNumber} — Summary (Page $pageNum)", innerPad, y, blueBoldPaint)
            y += 8f
        }

        y += 12f
        // Bordered Totals Box
        val boxLeft = if (thermalMode) innerPad else width * 0.52f
        canvas.drawRect(boxLeft, y, tableRight, y + boxH, infoBoxBgPaint)
        canvas.drawRect(boxLeft, y, tableRight, y + boxH, gridLinePaint)

        var ty = y + 16f
        totalsRows.forEach { (k, v) ->
            canvas.drawText(k, boxLeft + 8f, ty, mutedPaint)
            canvas.drawText(v, tableRight - 8f - bodyPaint.measureText(v), ty, bodyPaint)
            ty += 16f
        }
        canvas.drawLine(boxLeft, ty - 6f, tableRight, ty - 6f, accentRulePaint)
        ty += 8f
        canvas.drawText("Grand Total", boxLeft + 8f, ty, navyBoldPaint)
        val gtStr = CurrencyFormatter.bdt(invoice.grandTotal)
        canvas.drawText(gtStr, tableRight - 8f - blueBoldPaint.measureText(gtStr), ty, blueBoldPaint)
        ty += 17f
        val paidDueTxt = "Paid: ${CurrencyFormatter.bdt(invoice.paidAmount)} | Due: ${CurrencyFormatter.bdt(invoice.dueAmount)}"
        canvas.drawText(paidDueTxt, boxLeft + 8f, ty, duePaint)

        // Signature Row
        val sigY = (y + boxH + sigOffset).coerceAtMost(height - sheetOuterMargin - 28f)
        val sigWidth = if (thermalMode) 90f else 150f
        canvas.drawLine(innerPad, sigY, innerPad + sigWidth, sigY, gridLinePaint)
        canvas.drawText("Customer Signature", innerPad + 6f, sigY + 12f, mutedPaint)

        canvas.drawLine(tableRight - sigWidth, sigY, tableRight, sigY, gridLinePaint)
        canvas.drawText("Seller Signature", tableRight - sigWidth + 12f, sigY + 12f, mutedPaint)

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        file
    }

    suspend fun generateCustomerAllInvoicesPdf(
        context: Context,
        businessName: String,
        businessPhone: String,
        businessAddress: String,
        customer: CustomerDto,
        invoices: List<InvoiceDto>,
        shopLogoBitmap: Bitmap? = null
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeCust = customer.name.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "customer" }
        val file = File(dir, "invoices_${safeCust}.pdf")

        val width = 595
        val height = 842
        val pad = 32f
        val doc = PdfDocument()
        try {
            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNum).create())
            var canvas: Canvas = page.canvas

            val headerBgPaint = Paint().apply { color = Color.parseColor("#800F19"); style = Paint.Style.FILL }
            val headerWhitePaint = Paint().apply {
                color = Color.WHITE; textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headerSubPaint = Paint().apply { color = Color.parseColor("#FEE2E2"); textSize = 10f }
            val sectionPaint = Paint().apply {
                color = Color.parseColor("#800F19"); textSize = 13f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply { color = Color.parseColor("#1C1917"); textSize = 10.5f }
            val boldBodyPaint = Paint().apply {
                color = Color.parseColor("#4A080E"); textSize = 10.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val mutedPaint = Paint().apply { color = Color.parseColor("#64748B"); textSize = 9.5f }
            val boxBgPaint = Paint().apply { color = Color.parseColor("#F1F5F9"); style = Paint.Style.FILL }
            val linePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 1f }

            fun ensureSpace(needed: Float, yCurrent: Float): Float {
                if (yCurrent + needed <= height - 42f) return yCurrent
                doc.finishPage(page)
                pageNum += 1
                page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNum).create())
                canvas = page.canvas
                canvas.drawText("${customer.name} — Invoices & Products (Page $pageNum)", pad, 36f, mutedPaint)
                return 56f
            }

            // Top Banner
            canvas.drawRect(0f, 0f, width.toFloat(), 76f, headerBgPaint)
            val bannerTextX = if (shopLogoBitmap != null && !shopLogoBitmap.isRecycled) {
                val dest = RectF(pad, 17f, pad + 42f, 59f)
                canvas.drawBitmap(shopLogoBitmap, Rect(0, 0, shopLogoBitmap.width, shopLogoBitmap.height), dest, null)
                pad + 54f
            } else {
                pad
            }
        canvas.drawText(businessName.ifBlank { "HisabNexa Store" }, bannerTextX, 32f, headerWhitePaint)
        val bizSub = listOfNotNull(
            businessPhone.takeIf { it.isNotBlank() },
            businessAddress.takeIf { it.isNotBlank() }?.take(42)
        ).joinToString(" • ")
        canvas.drawText(bizSub.ifBlank { "Customer Invoices & Products Report" }, bannerTextX, 52f, headerSubPaint)

        var y = 96f
        val totalBilled = invoices.sumOf { it.grandTotal }
        val totalPaid = invoices.sumOf { it.paidAmount }

        // Customer Summary Box
        canvas.drawRoundRect(RectF(pad, y, width - pad, y + 66f), 8f, 8f, boxBgPaint)
        canvas.drawText("Customer: ${customer.name} (${customer.phone.ifBlank { "N/A" }})", pad + 12f, y + 20f, boldBodyPaint)
        if (customer.address.isNotBlank()) {
            canvas.drawText("Address: ${customer.address.take(56)}", pad + 12f, y + 36f, mutedPaint)
        }
        canvas.drawText(
            "Invoices: ${invoices.size}   |   Total Billed: ${CurrencyFormatter.bdt(totalBilled)}   |   Paid: ${CurrencyFormatter.bdt(totalPaid)}   |   Due: ${CurrencyFormatter.bdt(customer.currentDue)}",
            pad + 12f,
            y + 54f,
            boldBodyPaint
        )
        y += 86f

        // Aggregated Products Purchased
        data class ProductAgg(val name: String, val unit: String, var qty: Double = 0.0, var total: Double = 0.0)
        val aggMap = linkedMapOf<String, ProductAgg>()
        invoices.forEach { inv ->
            inv.itemsSnapshot.forEach { item ->
                val key = "${item.productName.trim().lowercase()}|${item.unit}"
                val existing = aggMap.getOrPut(key) { ProductAgg(item.productName, item.unit) }
                existing.qty += item.quantity
                existing.total += item.lineTotal
            }
        }

        if (aggMap.isNotEmpty()) {
            y = ensureSpace(46f, y)
            canvas.drawText("All Purchased Products (${aggMap.size})", pad, y, sectionPaint)
            y += 18f
            aggMap.values.forEachIndexed { idx, p ->
                val wrapped = wrapText("${idx + 1}. ${p.name}", bodyPaint, width * 0.56f - pad, maxLines = 2)
                y = ensureSpace(16f * wrapped.size + 4f, y)
                val qtyTxt = if (p.qty % 1.0 == 0.0) p.qty.toInt().toString() else p.qty.toString()
                wrapped.forEachIndexed { li, lineTxt ->
                    canvas.drawText(lineTxt, pad + 6f, y + (li * 13f), bodyPaint)
                }
                canvas.drawText("$qtyTxt ${p.unit}", width * 0.62f, y, boldBodyPaint)
                canvas.drawText(CurrencyFormatter.bdt(p.total), width - pad - 65f, y, boldBodyPaint)
                y += 14f * wrapped.size + 4f
            }
            y += 8f
            canvas.drawLine(pad, y, width - pad, y, linePaint)
            y += 22f
        }

        // Detailed Invoices List
        y = ensureSpace(40f, y)
        canvas.drawText("Detailed Invoices (${invoices.size})", pad, y, sectionPaint)
        y += 20f

        invoices.forEach { inv ->
            y = ensureSpace(44f, y)
            canvas.drawText(
                "${inv.invoiceNumber}  •  ${DateUtils.shortDate(inv.issuedAt)}  •  ${inv.paymentMethod.uppercase()}",
                pad,
                y,
                boldBodyPaint
            )
            canvas.drawText(
                "Total: ${CurrencyFormatter.bdt(inv.grandTotal)} | Paid: ${CurrencyFormatter.bdt(inv.paidAmount)} | Due: ${CurrencyFormatter.bdt(inv.dueAmount)}",
                width - pad - 240f,
                y,
                mutedPaint
            )
            y += 15f
            inv.itemsSnapshot.forEach { line ->
                val qStr = if (line.quantity % 1.0 == 0.0) line.quantity.toInt().toString() else line.quantity.toString()
                val wrapped = wrapText("  - ${line.productName} ($qStr ${line.unit} x ${CurrencyFormatter.bdt(line.unitPrice)})", mutedPaint, width - pad * 2 - 80f, maxLines = 2)
                y = ensureSpace(14f * wrapped.size + 2f, y)
                wrapped.forEachIndexed { li, txt ->
                    canvas.drawText(txt, pad + 8f, y + (li * 12.5f), mutedPaint)
                }
                canvas.drawText(CurrencyFormatter.bdt(line.lineTotal), width - pad - 60f, y, bodyPaint)
                y += 13f * wrapped.size + 2f
            }
            y += 6f
            canvas.drawLine(pad, y, width - pad, y, linePaint)
            y += 16f
        }

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        file
    }

    suspend fun generateDateSalesReportPdf(
        context: Context,
        businessName: String,
        businessPhone: String,
        businessAddress: String,
        dateKey: String,
        totalSales: Double,
        totalPaid: Double,
        totalDue: Double,
        invoices: List<InvoiceDto>,
        shopLogoBitmap: Bitmap? = null
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeDate = dateKey.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "today" }
        val file = File(dir, "sales_report_${safeDate}.pdf")

        val width = 595
        val height = 842
        val pad = 30f
        val doc = PdfDocument()
        try {
            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNum).create())
            var canvas: Canvas = page.canvas

            val headerBgPaint = Paint().apply { color = Color.parseColor("#800F19"); style = Paint.Style.FILL }
            val headerWhitePaint = Paint().apply {
                color = Color.WHITE; textSize = 17f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headerSubPaint = Paint().apply { color = Color.parseColor("#FEE2E2"); textSize = 10f }
            val sectionPaint = Paint().apply {
                color = Color.parseColor("#800F19"); textSize = 12.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply { color = Color.parseColor("#1C1917"); textSize = 10f }
            val boldBodyPaint = Paint().apply {
                color = Color.parseColor("#4A080E"); textSize = 10f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val mutedPaint = Paint().apply { color = Color.parseColor("#64748B"); textSize = 9f }
            val boxBgPaint = Paint().apply { color = Color.parseColor("#FEF2F2"); style = Paint.Style.FILL }
            val memoCardBgPaint = Paint().apply { color = Color.parseColor("#F8FAFC"); style = Paint.Style.FILL }
            val borderPaint = Paint().apply {
                color = Color.parseColor("#CBD5E1"); style = Paint.Style.STROKE; strokeWidth = 1f
            }
            val linePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 0.9f }
            val greenBoldPaint = Paint().apply {
                color = Color.parseColor("#16A34A"); textSize = 10f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val redBoldPaint = Paint().apply {
                color = Color.parseColor("#DC2626"); textSize = 10f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            fun ensureSpace(needed: Float, yCurrent: Float): Float {
                if (yCurrent + needed <= height - 38f) return yCurrent
                doc.finishPage(page)
                pageNum += 1
                page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNum).create())
                canvas = page.canvas
                canvas.drawText("${businessName.ifBlank { "HisabNexa" }} — Sales Report ($dateKey) • Page $pageNum", pad, 34f, mutedPaint)
                return 52f
            }

            // Top Banner
            canvas.drawRect(0f, 0f, width.toFloat(), 76f, headerBgPaint)
            val bannerTextX = if (shopLogoBitmap != null && !shopLogoBitmap.isRecycled) {
                val dest = RectF(pad, 17f, pad + 42f, 59f)
                canvas.drawBitmap(shopLogoBitmap, Rect(0, 0, shopLogoBitmap.width, shopLogoBitmap.height), dest, null)
                pad + 54f
            } else {
                pad
            }
        canvas.drawText(businessName.ifBlank { "HisabNexa Store" }, bannerTextX, 32f, headerWhitePaint)
        val bizSub = listOfNotNull(
            "Daily Sales Report ($dateKey)",
            businessPhone.takeIf { it.isNotBlank() },
            businessAddress.takeIf { it.isNotBlank() }?.take(32)
        ).joinToString(" • ")
        canvas.drawText(bizSub, bannerTextX, 52f, headerSubPaint)

        var y = 94f
        canvas.drawRoundRect(RectF(pad, y, width - pad, y + 58f), 8f, 8f, boxBgPaint)
        canvas.drawRoundRect(RectF(pad, y, width - pad, y + 58f), 8f, 8f, borderPaint)
        canvas.drawText("Sales Summary — $dateKey (${invoices.size} Invoices)", pad + 12f, y + 20f, sectionPaint)
        canvas.drawText(
            "Total Sales: ${CurrencyFormatter.bdt(totalSales)}   |   Paid: ${CurrencyFormatter.bdt(totalPaid)}   |   Due: ${CurrencyFormatter.bdt(totalDue)}",
            pad + 12f,
            y + 42f,
            boldBodyPaint
        )
        y += 76f

        // Aggregated Sold Products
        data class SoldAgg(val name: String, val unit: String, var qty: Double = 0.0, var total: Double = 0.0)
        val aggMap = linkedMapOf<String, SoldAgg>()
        invoices.forEach { inv ->
            inv.itemsSnapshot.forEach { line ->
                val key = "${line.productName.trim().lowercase()}|${line.unit}"
                val entry = aggMap.getOrPut(key) { SoldAgg(line.productName, line.unit) }
                entry.qty += line.quantity
                entry.total += line.lineTotal
            }
        }

        if (aggMap.isNotEmpty()) {
            y = ensureSpace(46f, y)
            canvas.drawText("Items Sold Summary (${aggMap.size} items)", pad, y, sectionPaint)
            y += 18f
            aggMap.values.forEachIndexed { idx, item ->
                y = ensureSpace(18f, y)
                val qtyTxt = if (item.qty % 1.0 == 0.0) item.qty.toInt().toString() else item.qty.toString()
                canvas.drawText("${idx + 1}. ${item.name.take(36)}", pad + 6f, y, bodyPaint)
                canvas.drawText("$qtyTxt ${item.unit}", width * 0.62f, y, boldBodyPaint)
                canvas.drawText(CurrencyFormatter.bdt(item.total), width - pad - 70f, y, boldBodyPaint)
                y += 16f
            }
            y += 8f
            canvas.drawLine(pad, y, width - pad, y, linePaint)
            y += 20f
        }

        // Sequential Invoices One After Another
        y = ensureSpace(38f, y)
        canvas.drawText("All Invoices (${invoices.size})", pad, y, sectionPaint)
        y += 18f

        invoices.forEachIndexed { idx, inv ->
            val blockHeight = 56f + (inv.itemsSnapshot.size.coerceAtLeast(1) * 15f)
            y = ensureSpace(blockHeight.coerceAtMost(240f), y)
            val cardTop = y
            canvas.drawRoundRect(RectF(pad, cardTop, width - pad, cardTop + 36f), 6f, 6f, memoCardBgPaint)
            canvas.drawText(
                "#${idx + 1}  ${inv.invoiceNumber}  •  ${inv.customerName}${if (inv.customerPhone.isNotBlank()) " (${inv.customerPhone})" else ""}",
                pad + 10f,
                cardTop + 15f,
                boldBodyPaint
            )
            canvas.drawText(
                "${DateUtils.shortDate(inv.issuedAt)} • ${inv.paymentMethod.uppercase()}",
                pad + 10f,
                cardTop + 29f,
                mutedPaint
            )
            canvas.drawText(
                CurrencyFormatter.bdt(inv.grandTotal),
                width - pad - 78f,
                cardTop + 16f,
                boldBodyPaint
            )
            canvas.drawText(
                if (inv.dueAmount > 0) "Due: ${CurrencyFormatter.bdt(inv.dueAmount)}" else "PAID",
                width - pad - 78f,
                cardTop + 29f,
                if (inv.dueAmount > 0) redBoldPaint else greenBoldPaint
            )
            y = cardTop + 48f

            inv.itemsSnapshot.forEach { line ->
                y = ensureSpace(16f, y)
                val qStr = if (line.quantity % 1.0 == 0.0) line.quantity.toInt().toString() else line.quantity.toString()
                canvas.drawText(
                    "  • ${line.productName.take(38)} ($qStr ${line.unit} × ${CurrencyFormatter.bdt(line.unitPrice)})",
                    pad + 8f,
                    y,
                    bodyPaint
                )
                canvas.drawText(CurrencyFormatter.bdt(line.lineTotal), width - pad - 70f, y, boldBodyPaint)
                y += 15f
            }
            y += 6f
            canvas.drawLine(pad, y, width - pad, y, linePaint)
            y += 14f
        }

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        file
    }

    suspend fun generateStockVoucherPdf(
        context: Context,
        businessName: String,
        businessPhone: String,
        businessAddress: String,
        voucher: StockEntryVoucherDto,
        showPurchaseCost: Boolean,
        shopLogoBitmap: Bitmap? = null,
        fallbackDescription: String = ""
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeNo = voucher.voucherNumber.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "voucher" }
        val file = File(dir, "stock_voucher_${safeNo}.pdf")

        val width = 595
        val height = 842
        val pad = 32f
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, 1).create())
            val canvas = page.canvas

            val headerBgPaint = Paint().apply { color = Color.parseColor("#800F19"); style = Paint.Style.FILL }
            val headerWhitePaint = Paint().apply {
                color = Color.WHITE; textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headerSubPaint = Paint().apply { color = Color.parseColor("#FEE2E2"); textSize = 10f }
            val sectionPaint = Paint().apply {
                color = Color.parseColor("#800F19"); textSize = 13f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply { color = Color.parseColor("#1C1917"); textSize = 11f }
            val boldPaint = Paint().apply {
                color = Color.parseColor("#4A080E"); textSize = 11f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val mutedPaint = Paint().apply { color = Color.parseColor("#64748B"); textSize = 9.5f }
            val boxBgPaint = Paint().apply { color = Color.parseColor("#FEF2F2"); style = Paint.Style.FILL }
            val borderPaint = Paint().apply {
                color = Color.parseColor("#F3D4D4"); style = Paint.Style.STROKE; strokeWidth = 1.2f
            }
            val linePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 1f }

            val shopTitlePaint = Paint().apply {
                color = Color.parseColor("#1C1917"); textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bannerTextX = if (shopLogoBitmap != null && !shopLogoBitmap.isRecycled) {
                val dest = RectF(pad, 24f, pad + 44f, 68f)
                canvas.drawBitmap(shopLogoBitmap, Rect(0, 0, shopLogoBitmap.width, shopLogoBitmap.height), dest, null)
                pad + 56f
            } else {
                pad
            }
        canvas.drawText(businessName.ifBlank { "" }, bannerTextX, 41f, shopTitlePaint)
        val bizSub = listOfNotNull(
            businessPhone.takeIf { it.isNotBlank() },
            businessAddress.takeIf { it.isNotBlank() }?.take(46)
        ).joinToString(" • ")
        if (bizSub.isNotBlank()) {
            canvas.drawText(bizSub, bannerTextX, 59f, mutedPaint)
        }
        canvas.drawLine(pad, 82f, width - pad, 82f, linePaint)

        val noteSpec = ProductSpecUtils.parseSpec(voucher.note)
        val fallbackSpec = ProductSpecUtils.parseSpec(fallbackDescription)
        val nameColor = ProductSpecUtils.extractColorFromName(voucher.productName)
        val (nameRam, nameRom) = ProductSpecUtils.extractRamRom(voucher.productName)
        val mergedColorStock = linkedMapOf<String, Int>().apply {
            putAll(fallbackSpec.colorStock)
            noteSpec.colorStock.forEach { (k, v) ->
                val alias = ProductSpecUtils.canonicalColorAliasKey(k)
                val existingKey = keys.firstOrNull { ProductSpecUtils.canonicalColorAliasKey(it) == alias }
                if (existingKey != null) remove(existingKey)
                put(k, v)
            }
        }
        val resolvedColor = noteSpec.color.ifBlank {
            fallbackSpec.color.ifBlank {
                mergedColorStock.keys.joinToString(", ").ifBlank { nameColor }
            }
        }
        val mergedRam = ProductSpecUtils.formatMemoryGb(noteSpec.ram.ifBlank { fallbackSpec.ram.ifBlank { nameRam } })
        val mergedRom = ProductSpecUtils.formatMemoryGb(noteSpec.rom.ifBlank { fallbackSpec.rom.ifBlank { nameRom } })
        val vSpec = noteSpec.copy(
            color = resolvedColor,
            ram = mergedRam,
            rom = mergedRom,
            date = noteSpec.date.ifBlank { fallbackSpec.date },
            details = noteSpec.details.ifBlank { fallbackSpec.details },
            imei = noteSpec.imei.ifBlank { fallbackSpec.imei },
            colorStock = mergedColorStock
        )
        val effectiveColorStock = ProductSpecUtils.resolveEffectiveColorStock(vSpec, voucher.quantity)
        val cleanProductName = ProductSpecUtils.stripSpecSuffix(voucher.productName).ifBlank { voucher.productName }
        val includeRamRom = mergedRam.isNotBlank() || mergedRom.isNotBlank()
        val ramRomLine = if (includeRamRom) {
            buildList {
                if (mergedRam.isNotBlank()) add("RAM: $mergedRam")
                if (mergedRom.isNotBlank()) add("ROM: $mergedRom")
            }.joinToString(" | ")
        } else ""

        var y = 108f
        val metaH = if (vSpec.date.isNotBlank()) 76f else 66f
        canvas.drawRoundRect(RectF(pad, y, width - pad, y + metaH), 8f, 8f, boxBgPaint)
        canvas.drawRoundRect(RectF(pad, y, width - pad, y + metaH), 8f, 8f, borderPaint)
        canvas.drawText("Voucher No: ${voucher.voucherNumber}", pad + 14f, y + 22f, sectionPaint)
        canvas.drawText("Date & Time: ${DateUtils.shortDateTime(voucher.createdAt)}", pad + 14f, y + 40f, boldPaint)
        val typeLabel = when (voucher.entryType) {
            "purchase" -> "Supplier Purchase"
            "stock_in" -> "Stock Adjustment (In)"
            else -> "New Product Entry"
        }
        canvas.drawText(
            "Type: $typeLabel${if (voucher.supplierOrSource.isNotBlank()) "  |  Source: ${voucher.supplierOrSource}" else ""}",
            pad + 14f,
            y + 56f,
            mutedPaint
        )
        if (vSpec.date.isNotBlank()) {
            canvas.drawText("Entry Date: ${vSpec.date}", pad + 14f, y + 70f, boldPaint)
        }
        y += metaH + 20f

        // Table Header
        canvas.drawRoundRect(RectF(pad, y, width - pad, y + 28f), 6f, 6f, boxBgPaint)
        canvas.drawText("Product", pad + 10f, y + 18f, boldPaint)
        canvas.drawText("Qty", width * 0.50f, y + 18f, boldPaint)
        canvas.drawText(if (showPurchaseCost) "Cost Rate" else "Sell Rate", width * 0.64f, y + 18f, boldPaint)
        canvas.drawText("Total Value", width - pad - 86f, y + 18f, boldPaint)
        y += 44f

        val qtyStr = if (voucher.quantity % 1.0 == 0.0) voucher.quantity.toInt().toString() else voucher.quantity.toString()
        val unitRate = if (showPurchaseCost && voucher.unitPurchasePrice > 0.0) voucher.unitPurchasePrice else voucher.unitSellingPrice
        val totalVal = if (showPurchaseCost && voucher.totalCostValue > 0.0) voucher.totalCostValue else voucher.totalSellingValue

        val blueSpecPaint = Paint().apply {
            color = Color.parseColor("#1D4ED8"); textSize = 9.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val colorRowPaint = Paint().apply {
            color = Color.parseColor("#334155"); textSize = 9.3f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val wrappedProd = wrapText(cleanProductName, boldPaint, width * 0.45f - pad, maxLines = 2)
        val topRowY = y
        wrappedProd.forEachIndexed { li, txt ->
            canvas.drawText(txt, pad + 10f, y + (li * 14f), boldPaint)
        }
        canvas.drawText("$qtyStr ${voucher.unit}", width * 0.50f, topRowY, bodyPaint)
        canvas.drawText(CurrencyFormatter.bdt(unitRate), width * 0.64f, topRowY, bodyPaint)
        canvas.drawText(CurrencyFormatter.bdt(totalVal), width - pad - 86f, topRowY, boldPaint)
        y += (wrappedProd.size * 14.5f) + 2f

        if (ramRomLine.isNotBlank()) {
            canvas.drawText(ramRomLine, pad + 10f, y, blueSpecPaint)
            y += 13f
        }
        if (effectiveColorStock.isNotEmpty()) {
            canvas.drawLine(pad + 10f, y - 5f, width * 0.46f, y - 5f, linePaint)
            y += 6f
            effectiveColorStock.forEach { (cName, cQty) ->
                val unitWord = if (cQty == 1) "pc" else "pcs"
                canvas.drawText("• $cName - $cQty $unitWord", pad + 12f, y, colorRowPaint)
                y += 13f
            }
        } else if (resolvedColor.isNotBlank()) {
            canvas.drawLine(pad + 10f, y - 5f, width * 0.46f, y - 5f, linePaint)
            y += 6f
            canvas.drawText("Color: $resolvedColor", pad + 12f, y, colorRowPaint)
            y += 13f
        }
        if (vSpec.imei.isNotBlank()) {
            canvas.drawText("IMEI: ${vSpec.imei}", pad + 10f, y, mutedPaint)
            y += 13f
        }
        y += 4f
        canvas.drawText("Category: ${voucher.categoryName}  •  Selling Rate: ${CurrencyFormatter.bdt(voucher.unitSellingPrice)}", pad + 10f, y, mutedPaint)
        y += 16f
        canvas.drawLine(pad, y, width - pad, y, linePaint)
        y += 22f

        val cleanNote = vSpec.details.takeUnless {
            it.equals("Initial stock entry", ignoreCase = true) ||
                it.equals("প্রাথমিক স্টক এন্ট্রি", ignoreCase = true)
        }.orEmpty()
        if (cleanNote.isNotBlank()) {
            val noteLines = wrapText("Note: $cleanNote", mutedPaint, width - pad * 2, maxLines = 3)
            noteLines.forEach { nLine ->
                canvas.drawText(nLine, pad, y, mutedPaint)
                y += 14f
            }
            y += 10f
        }

        canvas.drawRoundRect(RectF(width * 0.45f, y, width - pad, y + 58f), 8f, 8f, boxBgPaint)
        canvas.drawRoundRect(RectF(width * 0.45f, y, width - pad, y + 58f), 8f, 8f, borderPaint)
        if (showPurchaseCost) {
            canvas.drawText("Total Entry Cost:", width * 0.48f, y + 22f, boldPaint)
            canvas.drawText(CurrencyFormatter.bdt(voucher.totalCostValue), width - pad - 86f, y + 22f, sectionPaint)
            canvas.drawText("Retail Stock Value:", width * 0.48f, y + 44f, bodyPaint)
            canvas.drawText(CurrencyFormatter.bdt(voucher.totalSellingValue), width - pad - 86f, y + 44f, boldPaint)
        } else {
            canvas.drawText("Total Stock Value:", width * 0.48f, y + 34f, boldPaint)
            canvas.drawText(CurrencyFormatter.bdt(voucher.totalSellingValue), width - pad - 86f, y + 34f, sectionPaint)
        }

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        file
    }

    suspend fun generateDateStockReportPdf(
        context: Context,
        businessName: String,
        businessPhone: String,
        businessAddress: String,
        periodLabel: String,
        totalUnits: Double,
        totalCostValue: Double,
        totalRetailValue: Double,
        vouchers: List<StockEntryVoucherDto>,
        showPurchaseCost: Boolean,
        shopLogoBitmap: Bitmap? = null
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeDate = periodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "all" }
        val file = File(dir, "stock_report_${safeDate}.pdf")

        val width = 595
        val height = 842
        val pad = 30f
        val doc = PdfDocument()
        try {
            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNum).create())
            var canvas: Canvas = page.canvas

            val headerBgPaint = Paint().apply { color = Color.parseColor("#800F19"); style = Paint.Style.FILL }
            val headerWhitePaint = Paint().apply {
                color = Color.WHITE; textSize = 17f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headerSubPaint = Paint().apply { color = Color.parseColor("#FEE2E2"); textSize = 10f }
            val sectionPaint = Paint().apply {
                color = Color.parseColor("#800F19"); textSize = 12.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply { color = Color.parseColor("#1C1917"); textSize = 10f }
            val boldBodyPaint = Paint().apply {
                color = Color.parseColor("#4A080E"); textSize = 10f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val mutedPaint = Paint().apply { color = Color.parseColor("#64748B"); textSize = 9f }
            val boxBgPaint = Paint().apply { color = Color.parseColor("#FEF2F2"); style = Paint.Style.FILL }
            val borderPaint = Paint().apply {
                color = Color.parseColor("#CBD5E1"); style = Paint.Style.STROKE; strokeWidth = 1f
            }
            val linePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 0.9f }

            fun ensureSpace(needed: Float, yCurrent: Float): Float {
                if (yCurrent + needed <= height - 38f) return yCurrent
                doc.finishPage(page)
                pageNum += 1
                page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNum).create())
                canvas = page.canvas
                canvas.drawText("${businessName.ifBlank { "HisabNexa" }} — Stock Report ($periodLabel) • Page $pageNum", pad, 34f, mutedPaint)
                return 52f
            }

            canvas.drawRect(0f, 0f, width.toFloat(), 76f, headerBgPaint)
            val bannerTextX = if (shopLogoBitmap != null && !shopLogoBitmap.isRecycled) {
                val dest = RectF(pad, 17f, pad + 42f, 59f)
                canvas.drawBitmap(shopLogoBitmap, Rect(0, 0, shopLogoBitmap.width, shopLogoBitmap.height), dest, null)
                pad + 54f
            } else {
                pad
            }
        canvas.drawText(businessName.ifBlank { "HisabNexa Store" }, bannerTextX, 32f, headerWhitePaint)
        val bizSub = listOfNotNull(
            "Stock Entry Report ($periodLabel)",
            businessPhone.takeIf { it.isNotBlank() },
            businessAddress.takeIf { it.isNotBlank() }?.take(30)
        ).joinToString(" • ")
        canvas.drawText(bizSub, bannerTextX, 52f, headerSubPaint)

        var y = 94f
        canvas.drawRoundRect(RectF(pad, y, width - pad, y + 58f), 8f, 8f, boxBgPaint)
        canvas.drawRoundRect(RectF(pad, y, width - pad, y + 58f), 8f, 8f, borderPaint)
        canvas.drawText("Stock Entry Summary — $periodLabel (${vouchers.size} Entries)", pad + 12f, y + 20f, sectionPaint)
        val unitsStr = if (totalUnits % 1.0 == 0.0) totalUnits.toInt().toString() else totalUnits.toString()
        val summaryLine = if (showPurchaseCost) {
            "Units Entered: $unitsStr   |   Cost Value: ${CurrencyFormatter.bdt(totalCostValue)}   |   Retail Value: ${CurrencyFormatter.bdt(totalRetailValue)}"
        } else {
            "Units Entered: $unitsStr   |   Retail Value: ${CurrencyFormatter.bdt(totalRetailValue)}"
        }
        canvas.drawText(summaryLine, pad + 12f, y + 42f, boldBodyPaint)
        y += 76f

        y = ensureSpace(38f, y)
        canvas.drawText("Stock Entry Vouchers (${vouchers.size})", pad, y, sectionPaint)
        y += 18f

        vouchers.forEachIndexed { idx, v ->
            val vSpec = ProductSpecUtils.parseSpec(v.note)
            val includeRamRom = ProductSpecUtils.isRamRomCategory(v.categoryName, v.productName)
            val specLine = buildList {
                if (vSpec.date.isNotBlank()) add("Date: ${vSpec.date}")
                if (includeRamRom && vSpec.ram.isNotBlank()) add("RAM: ${vSpec.ram}")
                if (includeRamRom && vSpec.rom.isNotBlank()) add("ROM: ${vSpec.rom}")
                if (vSpec.color.isNotBlank()) add("Color: ${vSpec.color}")
                if (v.supplierOrSource.isNotBlank()) add("Source: ${v.supplierOrSource}")
            }.joinToString("  •  ")

            y = ensureSpace(if (specLine.isNotBlank()) 68f else 54f, y)
            val qtyStr = if (v.quantity % 1.0 == 0.0) v.quantity.toInt().toString() else v.quantity.toString()
            val primaryAmt = if (showPurchaseCost && v.totalCostValue > 0.0) v.totalCostValue else v.totalSellingValue
            val unitRate = if (showPurchaseCost && v.unitPurchasePrice > 0.0) v.unitPurchasePrice else v.unitSellingPrice

            canvas.drawText(
                "#${idx + 1}  ${v.voucherNumber}  •  ${v.productName.take(36)}",
                pad,
                y,
                boldBodyPaint
            )
            canvas.drawText(CurrencyFormatter.bdt(primaryAmt), width - pad - 76f, y, boldBodyPaint)
            y += 15f
            canvas.drawText(
                "${DateUtils.shortDateTime(v.createdAt)}  •  Qty: $qtyStr ${v.unit}  •  Rate: ${CurrencyFormatter.bdt(unitRate)} (Sell: ${CurrencyFormatter.bdt(v.unitSellingPrice)})",
                pad + 8f,
                y,
                mutedPaint
            )
            y += 14f
            if (specLine.isNotBlank()) {
                canvas.drawText("  $specLine".take(82), pad + 8f, y, bodyPaint)
                y += 14f
            } else if (v.note.isNotBlank()) {
                canvas.drawText("  ${v.note}".take(82), pad + 8f, y, bodyPaint)
                y += 14f
            }
            canvas.drawLine(pad, y, width - pad, y, linePaint)
            y += 14f
        }

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        file
    }

    suspend fun generateTextReportPdf(context: Context, title: String, lines: List<String>, fileName: String): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, fileName)
            val doc = PdfDocument()
            try {
                var pageNum = 1
                var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                var canvas = page.canvas

                val titlePaint = Paint().apply {
                    color = Color.parseColor("#4A080E")
                    textSize = 18f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val bodyPaint = Paint().apply {
                    color = Color.parseColor("#1C1917")
                    textSize = 11f
                }

                var y = 48f
                canvas.drawText("HisabNexa — $title", 36f, y, titlePaint)
                y += 28f
                lines.forEach { line ->
                    if (y > 800f) {
                        doc.finishPage(page)
                        pageNum += 1
                        page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                        canvas = page.canvas
                        y = 48f
                    }
                    canvas.drawText(line.take(86), 36f, y, bodyPaint)
                    y += 18f
                }

                doc.finishPage(page)
                FileOutputStream(file).use { doc.writeTo(it) }
            } finally {
                doc.close()
            }
            file
        }

    suspend fun generateCsvFile(context: Context, fileName: String, header: String, rows: List<String>): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeText(buildString {
                appendLine(header)
                rows.forEach { appendLine(it) }
            })
            file
        }

    suspend fun generateCustomerStatementPdf(
        context: Context,
        businessName: String,
        customerName: String,
        customerPhone: String,
        currentDue: Double,
        entries: List<LedgerEntryDto>
    ): File {
        val lines = buildList {
            add("Business: $businessName")
            add("Customer: $customerName ($customerPhone)")
            add("Current Due: ${CurrencyFormatter.bdt(currentDue)}")
            add("------------------------------------------------------------")
            entries.forEach { e ->
                add("${DateUtils.shortDate(e.createdAt)} | ${e.entryType.uppercase()} | Dr: ${CurrencyFormatter.bdt(e.debitAmount)} | Cr: ${CurrencyFormatter.bdt(e.creditAmount)} | Bal: ${CurrencyFormatter.bdt(e.balanceAfter)}")
            }
        }
        return generateTextReportPdf(context, "Customer Statement", lines, "statement_${customerName.replace(" ", "_")}.pdf")
    }

    suspend fun savePdfToDownloads(context: Context, sourcePdf: File, displayFileName: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(sourcePdf.exists() && sourcePdf.length() > 0L) { "PDF file is empty or missing" }
                val cleanName = displayFileName
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                    .let { if (it.endsWith(".pdf", ignoreCase = true)) it else "$it.pdf" }

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    val resolver = context.contentResolver
                    val candidatePaths = listOf(
                        "${android.os.Environment.DIRECTORY_DOWNLOADS}/HisabNexa" to "Downloads/HisabNexa/$cleanName",
                        android.os.Environment.DIRECTORY_DOWNLOADS to "Downloads/$cleanName"
                    )
                    for ((relPath, displayPath) in candidatePaths) {
                        var insertedUri: android.net.Uri? = null
                        val saved = runCatching {
                            val values = android.content.ContentValues().apply {
                                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, cleanName)
                                put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/pdf")
                                put(android.provider.MediaStore.Downloads.RELATIVE_PATH, relPath)
                                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                            }
                            val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                                ?: error("Could not create file in Downloads")
                            insertedUri = uri
                            resolver.openOutputStream(uri)?.use { out ->
                                FileInputStream(sourcePdf).use { input -> input.copyTo(out) }
                            } ?: error("Could not open Downloads output stream")
                            val doneValues = android.content.ContentValues().apply {
                                put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                            }
                            resolver.update(uri, doneValues, null, null)
                            displayPath
                        }
                        if (saved.isSuccess) return@runCatching saved.getOrThrow()
                        insertedUri?.let { stale -> runCatching { resolver.delete(stale, null, null) } }
                    }
                }

                // Fallback for pre-Q devices or restricted MediaStore environments
                val baseDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "exports")
                val targetDir = File(baseDir, "HisabNexa").apply { mkdirs() }
                val dest = File(targetDir, cleanName)
                FileInputStream(sourcePdf).use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
                dest.name
            }
        }

    fun openPdf(context: Context, file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Open PDF").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivitySafely(context, chooser, "No PDF viewer app found")
        }.onFailure {
            Toast.makeText(context, "Unable to open PDF", Toast.LENGTH_SHORT).show()
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private fun startActivitySafely(context: Context, intent: Intent, fallbackMsg: String) {
        val launchContext = context.findActivity() ?: context
        if (launchContext !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            launchContext.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, fallbackMsg, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(context, fallbackMsg, Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, title).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivitySafely(context, chooser, "No app found to share this file")
        }.onFailure {
            Toast.makeText(context, "Unable to share file", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareToWhatsApp(context: Context, message: String, pdfFile: File? = null) {
        val baseIntent = runCatching {
            Intent(Intent.ACTION_SEND).apply {
                if (pdfFile != null) {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    type = "text/plain"
                }
                putExtra(Intent.EXTRA_TEXT, message)
            }
        }.getOrNull() ?: run {
            Toast.makeText(context, "Unable to prepare WhatsApp share", Toast.LENGTH_SHORT).show()
            return
        }

        val launchContext = context.findActivity() ?: context
        if (launchContext !is Activity) {
            baseIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val targeted = Intent(baseIntent).setPackage(pkg)
            try {
                launchContext.startActivity(targeted)
                return
            } catch (_: Exception) {
                // Try next WhatsApp package or fallback chooser
            }
        }
        val chooser = Intent.createChooser(Intent(baseIntent).setPackage(null), "Share via WhatsApp").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivitySafely(context, chooser, "WhatsApp not installed")
    }

    fun shareToMessenger(context: Context, message: String, pdfFile: File? = null) {
        val intent = runCatching {
            Intent(Intent.ACTION_SEND).apply {
                if (pdfFile != null) {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    type = "text/plain"
                }
                putExtra(Intent.EXTRA_TEXT, message)
                setPackage("com.facebook.orca")
            }
        }.getOrNull() ?: return

        val launchContext = context.findActivity() ?: context
        if (launchContext !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            launchContext.startActivity(intent)
        } catch (_: Exception) {
            val chooser = Intent.createChooser(Intent(intent).setPackage(null), "Share via Messenger").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivitySafely(context, chooser, "Messenger not installed")
        }
    }

    fun printPdf(context: Context, file: File, jobName: String) {
        val activity = context.findActivity()
        val printManager = (activity ?: context).getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (activity == null || printManager == null) {
            Toast.makeText(context, "Printing is not supported from this view", Toast.LENGTH_SHORT).show()
            return
        }
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                val fd = destination?.fileDescriptor
                if (fd == null) {
                    callback?.onWriteFailed("Invalid print destination")
                    return
                }
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(fd).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        runCatching {
            printManager.print(jobName, adapter, PrintAttributes.Builder().build())
        }.onFailure {
            Toast.makeText(context, "Unable to start print job", Toast.LENGTH_SHORT).show()
        }
    }
}
