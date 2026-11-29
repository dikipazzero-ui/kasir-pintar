package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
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
import com.example.model.TransactionRecord
import java.io.FileOutputStream

object ReceiptPrinter {

    fun printReceipt(context: Context, transaction: TransactionRecord) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val jobName = "Struk_${transaction.receiptCode}"
        val adapter = ThermalReceiptPrintAdapter(context, transaction)
        val attributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A6)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
        printManager.print(jobName, adapter, attributes)
    }

    fun shareReceiptText(context: Context, transaction: TransactionRecord) {
        val storeName = context.getString(R.string.store_name)
        val storeAddr = context.getString(R.string.store_address)
        val text = buildString {
            appendLine(storeName)
            appendLine(storeAddr)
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
            appendLine("Tunai    : ${formatRupiah(transaction.cash)}")
            appendLine("Kembali  : ${formatRupiah(transaction.change)}")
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
}

private class ThermalReceiptPrintAdapter(
    private val context: Context,
    private val tx: TransactionRecord,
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
        val margin = 24f
        val rightEdge = pageWidth - margin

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

        canvas.drawText(context.getString(R.string.store_name), centerX, y, boldCenter)
        y += 14f
        canvas.drawText(context.getString(R.string.store_address), centerX, y, regularCenter)
        y += 14f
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

        canvas.drawText("Tunai", margin, y, regularLeft)
        canvas.drawText(formatRupiah(tx.cash), rightEdge, y, regularRight)
        y += 13f

        canvas.drawText("Kembali", margin, y, boldLeft)
        canvas.drawText(formatRupiah(tx.change), rightEdge, y, boldRight)
        y += 14f

        canvas.drawLine(margin, y, rightEdge, y, dashPaint)
        y += 16f

        canvas.drawText("Terima kasih atas kunjungan Anda!", centerX, y, regularCenter)
        y += 12f
        canvas.drawText("Barang yang sudah dibeli tidak dapat ditukar.", centerX, y, regularCenter)
    }
}
