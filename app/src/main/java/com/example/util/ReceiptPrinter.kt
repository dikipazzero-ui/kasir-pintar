package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import com.example.R
import com.example.model.PaymentMethod
import com.example.model.StoreSettings
import com.example.model.TransactionRecord
import com.example.model.WatermarkStyle
import java.io.FileOutputStream

object ReceiptPrinter {

    fun printReceipt(
        context: Context,
        transaction: TransactionRecord,
        storeSettings: StoreSettings = StoreSettings(),
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val jobName = "Struk_${transaction.receiptCode}"
        val adapter = ThermalReceiptPrintAdapter(context, transaction, storeSettings)
        val attributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A6)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
        printManager.print(jobName, adapter, attributes)
    }

    fun shareReceiptText(
        context: Context,
        transaction: TransactionRecord,
        storeSettings: StoreSettings = StoreSettings(),
    ) {
        val storeName = storeSettings.storeName.ifBlank { context.getString(R.string.store_name) }
        val storeAddr = storeSettings.storeAddress.ifBlank { context.getString(R.string.store_address) }
        val storeWa = storeSettings.storeWhatsapp.trim()
        val paymentMethod = PaymentMethod.fromRaw(transaction.paymentMethod)
        val channelLabel = transaction.paymentChannelLabel.ifBlank { paymentMethod.label }

        val text = buildString {
            appendLine(storeName)
            if (storeAddr.isNotBlank()) appendLine(storeAddr)
            if (storeWa.isNotBlank()) appendLine("WA: $storeWa")
            appendLine(transaction.dateFormatted)
            appendLine("No: #${transaction.receiptCode}")
            appendLine("--------------------------------")
            transaction.items.forEach { item ->
                appendLine(item.name)
                appendLine("  ${item.qty} x ${formatRupiah(item.price)} = ${formatRupiah(item.qty * item.price)}")
            }
            appendLine("--------------------------------")
            appendLine("Subtotal : ${formatRupiah(transaction.subtotal)}")
            if (transaction.discount > 0) {
                appendLine("Diskon   : -${formatRupiah(transaction.discount)}")
            }
            appendLine("TOTAL    : ${formatRupiah(transaction.total)}")
            appendLine("Dana Masuk Lewat : $channelLabel")
            if (transaction.paymentAccountInfo.isNotBlank() && paymentMethod != PaymentMethod.TUNAI) {
                appendLine("Tujuan Akun      : ${transaction.paymentAccountInfo}")
            }
            if (paymentMethod == PaymentMethod.TUNAI) {
                appendLine("Tunai    : ${formatRupiah(transaction.cash)}")
                appendLine("Kembali  : ${formatRupiah(transaction.change)}")
            } else {
                appendLine("Status   : LUNAS ($channelLabel)")
            }
            appendLine("--------------------------------")
            appendLine("Terima kasih atas kunjungan Anda!")
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Struk #${transaction.receiptCode}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Bagikan Struk"))
    }

    fun printMonthlyAudit(
        context: Context,
        summary: MonthlyAuditSummary,
        storeSettings: StoreSettings = StoreSettings(),
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val jobName = "Audit_Bulanan_${summary.monthKey}"
        val adapter = MonthlyAuditPrintAdapter(context, summary, storeSettings)
        val attributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
        printManager.print(jobName, adapter, attributes)
    }

    fun shareMonthlyAuditText(
        context: Context,
        summary: MonthlyAuditSummary,
        storeSettings: StoreSettings = StoreSettings(),
    ) {
        val storeName = storeSettings.storeName.ifBlank { context.getString(R.string.store_name) }
        val storeAddr = storeSettings.storeAddress.ifBlank { context.getString(R.string.store_address) }
        val storeWa = storeSettings.storeWhatsapp.trim()

        val text = buildString {
            appendLine("REKAPAN BULANAN & AUDIT STOK")
            appendLine(storeName)
            if (storeAddr.isNotBlank()) appendLine(storeAddr)
            if (storeWa.isNotBlank()) appendLine("WA: $storeWa")
            appendLine("Periode: ${summary.monthLabel}")
            appendLine("================================")
            appendLine("Total Omset     : ${formatRupiah(summary.totalRevenue)}")
            appendLine("Total Transaksi : ${summary.totalTransactions}")
            appendLine("Total Terjual   : ${summary.totalUnitsSold} pcs")
            if (summary.totalDiscount > 0L) {
                appendLine("Total Diskon    : ${formatRupiah(summary.totalDiscount)}")
            }
            appendLine("--------------------------------")
            appendLine("RINCIAN DANA MASUK PER KANAL:")
            PaymentMethod.entries.forEach { method ->
                val amount = summary.revenueByMethod[method] ?: 0L
                val count = summary.transactionCountByMethod[method] ?: 0
                appendLine("• ${method.label} ($count trx) : ${formatRupiah(amount)}")
            }
            appendLine("--------------------------------")
            appendLine("TABEL STOK & TERJUAL:")
            summary.stockRows.forEachIndexed { idx, row ->
                appendLine("${idx + 1}. ${row.name}")
                appendLine("   Terjual: ${row.qtySold} | Omset: ${formatRupiah(row.salesRevenue)} | Sisa Stok: ${row.currentStock}")
            }
            appendLine("================================")
            appendLine("Total Sisa Stok : ${summary.totalRemainingStock} pcs")
            appendLine("Nilai Aset Stok : ${formatRupiah(summary.totalStockAssetValue)}")
        }

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Audit Bulanan ${summary.monthLabel} - $storeName")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Bagikan Rekap Bulanan"))
    }
}

private class ThermalReceiptPrintAdapter(
    private val context: Context,
    private val tx: TransactionRecord,
    private val storeSettings: StoreSettings,
) : PrintDocumentAdapter() {

    private var pdfDocument: PrintedPdfDocument? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        pdfDocument = PrintedPdfDocument(context, newAttributes)
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder("struk_${tx.receiptCode}.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(1)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        val doc = pdfDocument ?: return
        val page = doc.startPage(0)
        if (cancellationSignal?.isCanceled == true) {
            doc.close()
            pdfDocument = null
            callback.onWriteCancelled()
            return
        }

        drawReceiptPage(page)
        doc.finishPage(page)

        try {
            FileOutputStream(destination.fileDescriptor).use { out ->
                doc.writeTo(out)
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        } finally {
            doc.close()
            pdfDocument = null
        }
    }

    private fun drawReceiptPage(page: PdfDocument.Page) {
        val canvas = page.canvas
        val pageWidth = page.info.pageWidth.toFloat()
        val pageHeight = page.info.pageHeight.toFloat()
        val margin = 24f
        val rightEdge = pageWidth - margin

        val storeName = storeSettings.storeName.ifBlank { context.getString(R.string.store_name) }
        val storeAddr = storeSettings.storeAddress.ifBlank { context.getString(R.string.store_address) }
        val storeWa = storeSettings.storeWhatsapp.trim()
        val paymentMethod = PaymentMethod.fromRaw(tx.paymentMethod)
        val channelLabel = tx.paymentChannelLabel.ifBlank { paymentMethod.label }

        drawPdfWatermark(
            canvas = canvas,
            pageWidth = pageWidth,
            pageHeight = pageHeight,
            storeName = storeName,
            channelLabel = channelLabel,
        )

        val boldCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 13f
            textAlign = Paint.Align.CENTER
        }
        val regularCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            typeface = Typeface.MONOSPACE
            textSize = 9.5f
            textAlign = Paint.Align.CENTER
        }
        val regularLeft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.MONOSPACE
            textSize = 9.5f
            textAlign = Paint.Align.LEFT
        }
        val boldLeft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 10f
            textAlign = Paint.Align.LEFT
        }
        val regularRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.MONOSPACE
            textSize = 9.5f
            textAlign = Paint.Align.RIGHT
        }
        val boldRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 11f
            textAlign = Paint.Align.RIGHT
        }
        val dashPaint = Paint().apply {
            color = Color.GRAY
            strokeWidth = 1f
        }

        var y = 36f
        val centerX = pageWidth / 2f

        canvas.drawText(storeName, centerX, y, boldCenter)
        y += 14f
        if (storeAddr.isNotBlank()) {
            canvas.drawText(storeAddr.take(44), centerX, y, regularCenter)
            y += 13f
        }
        if (storeWa.isNotBlank()) {
            canvas.drawText("WA: $storeWa", centerX, y, regularCenter)
            y += 13f
        }
        canvas.drawText(tx.dateFormatted, centerX, y, regularCenter)
        y += 12f
        canvas.drawText("No: #${tx.receiptCode}", centerX, y, regularCenter)
        y += 10f

        canvas.drawLine(margin, y, rightEdge, y, dashPaint)
        y += 16f

        tx.items.forEach { item ->
            canvas.drawText(item.name.take(34), margin, y, boldLeft)
            y += 12f
            canvas.drawText("${item.qty} x ${formatRupiah(item.price)}", margin, y, regularLeft)
            canvas.drawText(formatRupiah(item.qty * item.price), rightEdge, y, regularRight)
            y += 15f
        }

        canvas.drawLine(margin, y, rightEdge, y, dashPaint)
        y += 16f

        canvas.drawText("Subtotal", margin, y, regularLeft)
        canvas.drawText(formatRupiah(tx.subtotal), rightEdge, y, regularRight)
        y += 13f

        if (tx.discount > 0) {
            canvas.drawText("Diskon", margin, y, regularLeft)
            canvas.drawText("-${formatRupiah(tx.discount)}", rightEdge, y, regularRight)
            y += 13f
        }

        canvas.drawText("TOTAL", margin, y, boldLeft)
        canvas.drawText(formatRupiah(tx.total), rightEdge, y, boldRight)
        y += 15f

        canvas.drawText("Dana Masuk", margin, y, boldLeft)
        canvas.drawText(channelLabel, rightEdge, y, boldRight)
        y += 13f

        if (tx.paymentAccountInfo.isNotBlank() && paymentMethod != PaymentMethod.TUNAI) {
            canvas.drawText("Tujuan", margin, y, regularLeft)
            canvas.drawText(tx.paymentAccountInfo.take(26), rightEdge, y, regularRight)
            y += 13f
        }

        if (paymentMethod == PaymentMethod.TUNAI) {
            canvas.drawText("Tunai", margin, y, regularLeft)
            canvas.drawText(formatRupiah(tx.cash), rightEdge, y, regularRight)
            y += 13f

            canvas.drawText("Kembali", margin, y, boldLeft)
            canvas.drawText(formatRupiah(tx.change), rightEdge, y, boldRight)
            y += 14f
        } else {
            canvas.drawText("Status", margin, y, regularLeft)
            canvas.drawText("LUNAS ($channelLabel)", rightEdge, y, boldRight)
            y += 14f
        }

        canvas.drawLine(margin, y, rightEdge, y, dashPaint)
        y += 16f

        canvas.drawText("Terima kasih atas kunjungan Anda!", centerX, y, regularCenter)
        y += 12f
        canvas.drawText("Barang yang sudah dibeli tidak dapat ditukar.", centerX, y, regularCenter)
    }

    private fun drawPdfWatermark(
        canvas: Canvas,
        pageWidth: Float,
        pageHeight: Float,
        storeName: String,
        channelLabel: String,
    ) {
        val style = storeSettings.resolvedWatermarkStyle()
        if (style == WatermarkStyle.NONE) return

        val bankLabel = storeSettings.watermarkBankLabel.ifBlank { StoreSettings.DEFAULT_WATERMARK_LABEL }

        if (style == WatermarkStyle.BANK_MUTATION || style == WatermarkStyle.BANK_AND_STAMP) {
            val patternText = "${bankLabel.uppercase()} • ${storeName.uppercase().take(16)} • #${tx.receiptCode}"
            val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(26, 21, 94, 239)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textSize = 9.5f
            }
            canvas.save()
            canvas.clipRect(0f, 0f, pageWidth, pageHeight)
            canvas.rotate(-26f, pageWidth / 2f, pageHeight / 2f)
            val stepY = 44f
            val stepX = wmPaint.measureText(patternText) + 20f
            var row = -1
            var y = -pageHeight * 0.3f
            while (y < pageHeight * 1.4f) {
                val xOffset = if (row % 2 == 0) 0f else -stepX / 2f
                var x = -pageWidth * 0.6f + xOffset
                while (x < pageWidth * 1.6f) {
                    canvas.drawText(patternText, x, y, wmPaint)
                    x += stepX
                }
                y += stepY
                row++
            }
            canvas.restore()
        }

        if (style == WatermarkStyle.STAMP_LUNAS || style == WatermarkStyle.BANK_AND_STAMP) {
            val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(42, 5, 150, 105)
                this.style = Paint.Style.STROKE
                strokeWidth = 1.6f
            }
            val stampTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(56, 5, 150, 105)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textSize = 11f
                textAlign = Paint.Align.CENTER
            }
            val stampSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(48, 5, 150, 105)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textSize = 7.5f
                textAlign = Paint.Align.CENTER
            }
            canvas.save()
            val cx = pageWidth * 0.66f
            val cy = pageHeight * 0.68f
            canvas.rotate(-14f, cx, cy)
            canvas.drawRoundRect(RectF(cx - 56f, cy - 18f, cx + 56f, cy + 18f), 5f, 5f, stampPaint)
            canvas.drawText("LUNAS • ${channelLabel.uppercase()}", cx, cy - 1f, stampTextPaint)
            canvas.drawText("#${tx.receiptCode}", cx, cy + 10f, stampSubPaint)
            canvas.restore()
        }
    }
}

private class MonthlyAuditPrintAdapter(
    private val context: Context,
    private val summary: MonthlyAuditSummary,
    private val storeSettings: StoreSettings,
) : PrintDocumentAdapter() {

    private var pdfDocument: PrintedPdfDocument? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        pdfDocument = PrintedPdfDocument(context, newAttributes)
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder("audit_${summary.monthKey}.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(1)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        val doc = pdfDocument ?: return
        val page = doc.startPage(0)
        if (cancellationSignal?.isCanceled == true) {
            doc.close()
            pdfDocument = null
            callback.onWriteCancelled()
            return
        }
        drawAuditPage(page)
        doc.finishPage(page)

        try {
            FileOutputStream(destination.fileDescriptor).use { out ->
                doc.writeTo(out)
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        } finally {
            doc.close()
            pdfDocument = null
        }
    }

    private fun drawAuditPage(page: PdfDocument.Page) {
        val canvas = page.canvas
        val pageWidth = page.info.pageWidth.toFloat()
        val pageHeight = page.info.pageHeight.toFloat()
        val margin = 28f
        val rightEdge = pageWidth - margin

        val storeName = storeSettings.storeName.ifBlank { context.getString(R.string.store_name) }
        val storeAddr = storeSettings.storeAddress.ifBlank { context.getString(R.string.store_address) }
        val storeWa = storeSettings.storeWhatsapp.trim()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 14f
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 9.5f
        }
        val regularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textSize = 9f
        }
        val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 9.5f
            textAlign = Paint.Align.RIGHT
        }
        val rightRegularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textSize = 9f
            textAlign = Paint.Align.RIGHT
        }
        val linePaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 1f
        }

        var y = 36f
        canvas.drawText("REKAP BULANAN & AUDIT STOK (${summary.monthLabel.uppercase()})", margin, y, titlePaint)
        y += 16f
        canvas.drawText("$storeName • $storeAddr", margin, y, regularPaint)
        y += 12f
        if (storeWa.isNotBlank()) {
            canvas.drawText("WA: $storeWa", margin, y, regularPaint)
            y += 12f
        }
        canvas.drawLine(margin, y, rightEdge, y, linePaint)
        y += 16f

        canvas.drawText("Total Omset: ${formatRupiah(summary.totalRevenue)}", margin, y, boldPaint)
        canvas.drawText("Trx: ${summary.totalTransactions} • Terjual: ${summary.totalUnitsSold} pcs", rightEdge, y, rightBoldPaint)
        y += 14f

        PaymentMethod.entries.forEach { method ->
            val amt = summary.revenueByMethod[method] ?: 0L
            val cnt = summary.transactionCountByMethod[method] ?: 0
            canvas.drawText("${method.label} ($cnt trx)", margin + 8f, y, regularPaint)
            canvas.drawText(formatRupiah(amt), rightEdge, y, rightRegularPaint)
            y += 12f
        }

        y += 6f
        canvas.drawLine(margin, y, rightEdge, y, linePaint)
        y += 14f

        val colSoldX = rightEdge - 145f
        val colRevX = rightEdge - 58f
        canvas.drawText("NAMA BARANG", margin, y, boldPaint)
        canvas.drawText("TERJUAL", colSoldX, y, rightBoldPaint)
        canvas.drawText("OMSET", colRevX, y, rightBoldPaint)
        canvas.drawText("STOK", rightEdge, y, rightBoldPaint)
        y += 6f
        canvas.drawLine(margin, y, rightEdge, y, linePaint)
        y += 13f

        summary.stockRows.forEach { row ->
            if (y > pageHeight - 44f) return@forEach
            canvas.drawText(row.name.take(28), margin, y, regularPaint)
            canvas.drawText("${row.qtySold}", colSoldX, y, rightRegularPaint)
            canvas.drawText(formatRupiah(row.salesRevenue), colRevX, y, rightRegularPaint)
            canvas.drawText("${row.currentStock}", rightEdge, y, rightBoldPaint)
            y += 13f
        }

        canvas.drawLine(margin, y, rightEdge, y, linePaint)
        y += 14f
        canvas.drawText("TOTAL KESELURUHAN", margin, y, boldPaint)
        canvas.drawText("${summary.totalUnitsSold}", colSoldX, y, rightBoldPaint)
        canvas.drawText(formatRupiah(summary.totalRevenue), colRevX, y, rightBoldPaint)
        canvas.drawText("${summary.totalRemainingStock}", rightEdge, y, rightBoldPaint)
    }
}
