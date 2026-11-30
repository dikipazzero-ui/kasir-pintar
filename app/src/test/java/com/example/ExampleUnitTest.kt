package com.example

import com.example.model.PaymentChannelConfig
import com.example.model.PaymentMethod
import com.example.model.ProductCategory
import com.example.model.StoreSettings
import com.example.model.WatermarkStyle
import com.example.util.IndonesianNumberFormatter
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
}
