package com.example.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BarcodeQrGenerator {

    fun generateQrBitmap(content: String, sizePx: Int = 400): Bitmap? =
        encodeQr(content = content, sizePx = sizePx, fgColor = Color.parseColor("#4A080E"))

    fun generatePrintQrBitmap(content: String, sizePx: Int = 240): Bitmap? =
        encodeQr(content = content, sizePx = sizePx, fgColor = Color.BLACK)

    fun generateBarcodeBitmap(content: String, widthPx: Int = 600, heightPx: Int = 180): Bitmap? =
        encodeCode128(content = content, widthPx = widthPx, heightPx = heightPx, fgColor = Color.parseColor("#4A080E"))

    fun generatePrintBarcodeBitmap(content: String, widthPx: Int = 420, heightPx: Int = 120): Bitmap? =
        encodeCode128(content = content, widthPx = widthPx, heightPx = heightPx, fgColor = Color.BLACK)

    private fun encodeQr(content: String, sizePx: Int, fgColor: Int): Bitmap? {
        if (content.isBlank() || sizePx <= 0) return null
        return try {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix[x, y]) fgColor else Color.WHITE
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeCode128(content: String, widthPx: Int, heightPx: Int, fgColor: Int): Bitmap? {
        if (content.isBlank() || widthPx <= 0 || heightPx <= 0) return null
        return try {
            val hints = mapOf(EncodeHintType.MARGIN to 4)
            val matrix = MultiFormatWriter().encode(content, BarcodeFormat.CODE_128, widthPx, heightPx, hints)
            val pixels = IntArray(widthPx * heightPx)
            for (y in 0 until heightPx) {
                val offset = y * widthPx
                for (x in 0 until widthPx) {
                    pixels[offset + x] = if (matrix[x, y]) fgColor else Color.WHITE
                }
            }
            Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.RGB_565).apply {
                setPixels(pixels, 0, widthPx, 0, 0, widthPx, heightPx)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Generates a fresh batch of unique ASCII scannable codes (CODE_128 & QR safe).
     * Each batch uses a compact date + batch suffix so repeated runs never collide.
     */
    fun generateUniqueBatchCodes(
        prefix: String,
        count: Int,
        startNumber: Int = 1,
        isQr: Boolean = false
    ): List<String> {
        val safeCount = count.coerceIn(1, 1000)
        val cleanPrefix = prefix
            .uppercase(Locale.US)
            .filter { it.isLetterOrDigit() }
            .take(6)
            .ifBlank { if (isQr) "QR" else "HN" }
        val dateStamp = SimpleDateFormat("yyMMdd", Locale.US).format(Date())
        val batchTag = ((System.currentTimeMillis() / 1000L) % 1000L).toString().padStart(3, '0')
        val padLen = (startNumber + safeCount - 1).toString().length.coerceAtLeast(3)
        return List(safeCount) { idx ->
            val seq = (startNumber + idx).toString().padStart(padLen, '0')
            "$cleanPrefix$dateStamp$batchTag$seq"
        }
    }

    /**
     * Renders all generated barcode or QR stickers onto multi-page A4 PDF sheets ready for Print or Share.
     */
    fun createBatchCodesPdf(
        context: Context,
        codes: List<String>,
        isQr: Boolean,
        labelTitle: String = "",
        priceText: String = ""
    ): File? {
        if (codes.isEmpty()) return null
        val pageWidth = 595 // A4 width pt
        val pageHeight = 842 // A4 height pt
        val marginX = 18f
        val marginTop = 22f
        val marginBottom = 20f
        val gapX = 8f
        val gapY = 8f

        val cols = if (isQr) 4 else 3
        val rows = if (isQr) 6 else 10
        val perPage = cols * rows

        val cellW = (pageWidth - marginX * 2f - gapX * (cols - 1)) / cols
        val cellH = (pageHeight - marginTop - marginBottom - gapY * (rows - 1)) / rows

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
            pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (isQr) 7.5f else 7.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (isQr) 6.8f else 7.5f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
        val pricePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 7.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 7f
            textAlign = Paint.Align.CENTER
        }
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

        val cleanTitle = labelTitle.trim().take(28)
        val cleanPrice = priceText.trim().take(18)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val kindTag = if (isQr) "qr" else "barcode"
        val outFile = File(dir, "hisabnexa_${kindTag}_${codes.size}_${System.currentTimeMillis()}.pdf")

        val doc = PdfDocument()
        try {
            val totalPages = (codes.size + perPage - 1) / perPage
            for (pageIndex in 0 until totalPages) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
                val page = doc.startPage(pageInfo)
                val canvas: Canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val startIdx = pageIndex * perPage
                val endIdx = minOf(startIdx + perPage, codes.size)

                for (i in startIdx until endIdx) {
                    val slot = i - startIdx
                    val col = slot % cols
                    val row = slot / cols

                    val left = marginX + col * (cellW + gapX)
                    val top = marginTop + row * (cellH + gapY)
                    val right = left + cellW
                    val bottom = top + cellH
                    val centerX = (left + right) / 2f

                    // Dashed cut guide border
                    canvas.drawRoundRect(left, top, right, bottom, 4f, 4f, borderPaint)

                    var curY = top + if (isQr) 11f else 9f
                    if (cleanTitle.isNotEmpty()) {
                        canvas.drawText(cleanTitle, centerX, curY, titlePaint)
                        curY += if (isQr) 5f else 4f
                    } else {
                        curY = top + if (isQr) 8f else 6f
                    }

                    val reserveBottom = when {
                        cleanPrice.isNotEmpty() -> if (isQr) 22f else 19f
                        else -> if (isQr) 13f else 11f
                    }
                    val availH = (bottom - reserveBottom - curY).coerceAtLeast(24f)
                    val availW = (cellW - 12f).coerceAtLeast(36f)

                    val code = codes[i]
                    val bmp = if (isQr) {
                        val side = minOf(availW, availH).toInt().coerceAtLeast(32)
                        generatePrintQrBitmap(code, (side * 2).coerceAtMost(260))
                    } else {
                        generatePrintBarcodeBitmap(code, 360, 96)
                    }

                    if (bmp != null) {
                        val dstRect = if (isQr) {
                            val side = minOf(availW, availH)
                            val dl = (centerX - side / 2f).toInt()
                            val dt = curY.toInt()
                            Rect(dl, dt, (dl + side).toInt(), (dt + side).toInt())
                        } else {
                            val dl = (left + 6f).toInt()
                            val dt = curY.toInt()
                            Rect(dl, dt, (right - 6f).toInt(), (dt + availH).toInt())
                        }
                        canvas.drawBitmap(bmp, null, dstRect, bitmapPaint)
                        bmp.recycle()
                    }

                    val codeY = if (cleanPrice.isNotEmpty()) bottom - 12f else bottom - 4.5f
                    canvas.drawText(code, centerX, codeY, codePaint)
                    if (cleanPrice.isNotEmpty()) {
                        canvas.drawText(cleanPrice, centerX, bottom - 3.5f, pricePaint)
                    }
                }

                canvas.drawText(
                    "${if (isQr) "QR Codes" else "Barcodes"} (${codes.size}) • Page ${pageIndex + 1} / $totalPages",
                    pageWidth / 2f,
                    pageHeight - 6f,
                    footerPaint
                )

                doc.finishPage(page)
            }
            FileOutputStream(outFile).use { doc.writeTo(it) }
            return outFile
        } catch (_: Exception) {
            runCatching { outFile.delete() }
            return null
        } finally {
            doc.close()
        }
    }
}
