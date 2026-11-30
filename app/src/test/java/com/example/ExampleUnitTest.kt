package com.example

import com.example.model.PaymentChannelConfig
import com.example.model.PaymentMethod
import com.example.model.Product
import com.example.model.ProductCategory
import com.example.model.StoreSettings
import com.example.model.TransactionLineItem
import com.example.model.TransactionRecord
import com.example.model.WatermarkStyle
import com.example.util.BarcodeNormalizer
import com.example.util.IndonesianNumberFormatter
import com.example.util.MonthlyAuditCalculator
import com.example.util.formatRupiah
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun formatRupiah_formatsIndonesianCurrency() {
        assertEquals("Rp 0", formatRupiah(0L))
        assertEquals("Rp 3.500", formatRupiah(3500L))
        assertEquals("Rp 74.000", formatRupiah(74000L))
    }

    @Test
    fun productCategory_fallsBackSafely() {
        assertEquals(ProductCategory.MAKANAN, ProductCategory.fromRaw("Makanan"))
        assertEquals(ProductCategory.MINUMAN, ProductCategory.fromRaw("minuman"))
        assertEquals(ProductCategory.LAINNYA, ProductCategory.fromRaw("UnknownCategory"))
    }

    @Test
    fun paymentMethod_parsesAllDigitalChannels() {
        assertEquals(PaymentMethod.TUNAI, PaymentMethod.fromRaw("tunai"))
        assertEquals(PaymentMethod.DANA, PaymentMethod.fromRaw("DANA"))
        assertEquals(PaymentMethod.SEABANK, PaymentMethod.fromRaw("SeaBank"))
        assertEquals(PaymentMethod.GOPAY, PaymentMethod.fromRaw("GOPAY"))
        assertEquals(PaymentMethod.SHOPEEPAY, PaymentMethod.fromRaw("ShopeePay"))
        assertEquals(PaymentMethod.TUNAI, PaymentMethod.fromRaw("invalid"))
    }

    @Test
    fun storeSettings_resolvesChannelsAndWatermark() {
        val settings = StoreSettings(
            watermarkStyle = "BANK_MUTATION",
            paymentChannels = listOf(
                PaymentChannelConfig(
                    method = "DANA",
                    accountName = "Warung Berkah",
                    accountNumber = "08123456789",
                    qrPayload = "000201010211...",
                ),
            ),
        )
        assertEquals(WatermarkStyle.BANK_MUTATION, settings.resolvedWatermarkStyle())
        val dana = settings.channelFor(PaymentMethod.DANA)
        assertTrue(dana.hasQrConfigured())
        assertEquals("08123456789 • Warung Berkah", dana.displayAccountInfo())

        val seabank = settings.channelFor(PaymentMethod.SEABANK)
        assertFalse(seabank.hasQrConfigured())
    }

    @Test
    fun indonesianNumberFormatter_formatsNominalSpeechCorrectly() {
        assertEquals("nol", IndonesianNumberFormatter.amountToWords(0L))
        assertEquals("tiga ribu lima ratus", IndonesianNumberFormatter.amountToWords(3_500L))
        assertEquals("sebelas ribu lima ratus", IndonesianNumberFormatter.amountToWords(11_500L))
        assertEquals("tujuh puluh empat ribu", IndonesianNumberFormatter.amountToWords(74_000L))
        assertEquals("seratus lima puluh ribu", IndonesianNumberFormatter.amountToWords(150_000L))
        assertEquals("satu juta dua ratus lima puluh ribu", IndonesianNumberFormatter.amountToWords(1_250_000L))

        assertEquals(
            "Dana masuk lewat DANA sebesar lima puluh ribu rupiah",
            IndonesianNumberFormatter.buildIncomingPaymentSpeech("DANA", 50_000L),
        )
        assertEquals(
            "Pembayaran tunai masuk sebesar dua puluh ribu rupiah",
            IndonesianNumberFormatter.buildIncomingPaymentSpeech("Tunai", 20_000L),
        )
    }

    @Test
    fun barcodeNormalizer_matchesLeadingZerosAndSpaces() {
        assertTrue(BarcodeNormalizer.matches("051306104572", "0051306104572"))
        assertTrue(BarcodeNormalizer.matches("051306-104572", " 051306 104572 "))
        assertFalse(BarcodeNormalizer.matches("051306104572", "8998866200578"))
        assertEquals(
            "051306104572",
            BarcodeNormalizer.pickMatchedCandidate(
                candidates = listOf("999999", "051306104572"),
                knownBarcodes = listOf("0051306104572"),
            ),
        )
    }

    @Test
    fun monthlyAuditCalculator_aggregatesChannelsAndStockRows() {
        val products = listOf(
            Product(id = "p1", barcode = "111", name = "Indomie", price = 3500L, stock = 18L),
            Product(id = "p2", barcode = "222", name = "Aqua", price = 4000L, stock = 10L),
        )
        val txs = listOf(
            TransactionRecord(
                id = "t1",
                dayKey = "2026-11-05",
                total = 11_000L,
                paymentMethod = "DANA",
                items = listOf(
                    TransactionLineItem(productId = "p1", barcode = "111", name = "Indomie", price = 3500L, qty = 2L),
                    TransactionLineItem(productId = "p2", barcode = "222", name = "Aqua", price = 4000L, qty = 1L),
                ),
            ),
            TransactionRecord(
                id = "t2",
                dayKey = "2026-10-28",
                total = 7_000L,
                paymentMethod = "TUNAI",
                items = listOf(
                    TransactionLineItem(productId = "p1", barcode = "111", name = "Indomie", price = 3500L, qty = 2L),
                ),
            ),
        )

        val summary = MonthlyAuditCalculator.buildSummary("2026-11", products, txs)
        assertEquals(11_000L, summary.totalRevenue)
        assertEquals(1, summary.totalTransactions)
        assertEquals(3L, summary.totalUnitsSold)
        assertEquals(11_000L, summary.revenueByMethod[PaymentMethod.DANA])
        assertEquals(0L, summary.revenueByMethod[PaymentMethod.TUNAI])
        assertEquals(28L, summary.totalRemainingStock)
        assertEquals(2, summary.stockRows.size)
        val indomieRow = summary.stockRows.first { it.productId == "p1" }
        assertEquals(2L, indomieRow.qtySold)
        assertEquals(18L, indomieRow.currentStock)
    }
}
