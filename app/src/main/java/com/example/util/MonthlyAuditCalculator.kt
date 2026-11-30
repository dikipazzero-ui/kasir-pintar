package com.example.util

import com.example.model.PaymentMethod
import com.example.model.Product
import com.example.model.TransactionRecord
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class ProductAuditRow(
    val product: Product?,
    val productId: String,
    val barcode: String,
    val name: String,
    val category: String,
    val unitPrice: Long,
    val qtySold: Long,
    val salesRevenue: Long,
    val currentStock: Long,
)

data class MonthlyAuditSummary(
    val monthKey: String,
    val monthLabel: String,
    val totalRevenue: Long,
    val totalDiscount: Long,
    val totalTransactions: Int,
    val totalUnitsSold: Long,
    val revenueByMethod: Map<PaymentMethod, Long>,
    val transactionCountByMethod: Map<PaymentMethod, Int>,
    val stockRows: List<ProductAuditRow>,
    val totalRemainingStock: Long,
    val totalStockAssetValue: Long,
)

object MonthlyAuditCalculator {

    private val indonesiaLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()

    fun currentMonthKey(): String =
        SimpleDateFormat("yyyy-MM", Locale.US).format(Calendar.getInstance().time)

    fun shiftMonthKey(monthKey: String, deltaMonths: Int): String {
        val parts = monthKey.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: return currentMonthKey()
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, deltaMonths)
        }
        return SimpleDateFormat("yyyy-MM", Locale.US).format(cal.time)
    }

    fun formatMonthLabel(monthKey: String): String {
        val parts = monthKey.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: return monthKey
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return SimpleDateFormat("MMMM yyyy", indonesiaLocale)
            .format(cal.time)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(indonesiaLocale) else it.toString() }
    }

    fun buildSummary(
        monthKey: String,
        products: List<Product>,
        transactions: List<TransactionRecord>,
    ): MonthlyAuditSummary {
        val monthTxs = transactions.filter { it.dayKey.startsWith(monthKey) }

        val totalRevenue = monthTxs.sumOf { it.total }
        val totalDiscount = monthTxs.sumOf { it.discount }
        val totalTransactions = monthTxs.size

        val revenueByMethod = PaymentMethod.entries.associateWith { method ->
            monthTxs.filter { PaymentMethod.fromRaw(it.paymentMethod) == method }.sumOf { it.total }
        }
        val countByMethod = PaymentMethod.entries.associateWith { method ->
            monthTxs.count { PaymentMethod.fromRaw(it.paymentMethod) == method }
        }

        data class SoldStats(
            var qtySold: Long = 0L,
            var revenue: Long = 0L,
            var fallbackName: String = "",
            var fallbackBarcode: String = "",
            var fallbackPrice: Long = 0L,
        )

        val statsByProductKey = LinkedHashMap<String, SoldStats>()

        monthTxs.forEach { tx ->
            tx.items.forEach { line ->
                val matchedProduct = products.firstOrNull { prod ->
                    (line.productId.isNotBlank() && prod.id == line.productId) ||
                        (line.barcode.isNotBlank() && BarcodeNormalizer.matches(prod.barcode, line.barcode)) ||
                        prod.name.equals(line.name, ignoreCase = true)
                }
                val key = matchedProduct?.id
                    ?: line.productId.takeIf { it.isNotBlank() }
                    ?: BarcodeNormalizer.normalize(line.barcode).takeIf { it.isNotBlank() }
                    ?: "legacy:${line.name.lowercase()}"

                val bucket = statsByProductKey.getOrPut(key) {
                    SoldStats(
                        fallbackName = line.name,
                        fallbackBarcode = line.barcode,
                        fallbackPrice = line.price,
                    )
                }
                bucket.qtySold += line.qty
                bucket.revenue += line.qty * line.price
            }
        }

        val rows = mutableListOf<ProductAuditRow>()
        val includedKeys = HashSet<String>()

        products.forEach { product ->
            includedKeys.add(product.id)
            val sold = statsByProductKey[product.id]
            rows.add(
                ProductAuditRow(
                    product = product,
                    productId = product.id,
                    barcode = product.barcode,
                    name = product.name,
                    category = product.category,
                    unitPrice = product.price,
                    qtySold = sold?.qtySold ?: 0L,
                    salesRevenue = sold?.revenue ?: 0L,
                    currentStock = product.stock,
                ),
            )
        }

        statsByProductKey.forEach { (key, sold) ->
            if (key !in includedKeys) {
                rows.add(
                    ProductAuditRow(
                        product = null,
                        productId = key,
                        barcode = sold.fallbackBarcode,
                        name = "${sold.fallbackName} (Arsip)",
                        category = "Arsip",
                        unitPrice = sold.fallbackPrice,
                        qtySold = sold.qtySold,
                        salesRevenue = sold.revenue,
                        currentStock = 0L,
                    ),
                )
            }
        }

        val sortedRows = rows.sortedWith(
            compareByDescending<ProductAuditRow> { it.qtySold }
                .thenByDescending { it.salesRevenue }
                .thenBy { it.name.lowercase() },
        )

        val totalUnitsSold = sortedRows.sumOf { it.qtySold }
        val totalRemainingStock = products.sumOf { it.stock }
        val totalStockAssetValue = products.sumOf { it.stock * it.price }

        return MonthlyAuditSummary(
            monthKey = monthKey,
            monthLabel = formatMonthLabel(monthKey),
            totalRevenue = totalRevenue,
            totalDiscount = totalDiscount,
            totalTransactions = totalTransactions,
            totalUnitsSold = totalUnitsSold,
            revenueByMethod = revenueByMethod,
            transactionCountByMethod = countByMethod,
            stockRows = sortedRows,
            totalRemainingStock = totalRemainingStock,
            totalStockAssetValue = totalStockAssetValue,
        )
    }
}
