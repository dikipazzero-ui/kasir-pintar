package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PosTab(val route: String) {
    KASIR("kasir"),
    PRODUK("produk"),
    RIWAYAT("riwayat"),
    TOKO("toko"),
}

enum class ProductCategory(val label: String) {
    MAKANAN("Makanan"),
    MINUMAN("Minuman"),
    SEMBAKO("Sembako"),
    PERAWATAN("Perawatan"),
    LAINNYA("Lainnya");

    companion object {
        fun fromRaw(raw: String): ProductCategory =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) } ?: LAINNYA
    }
}

enum class PaymentMethod(val code: String, val label: String) {
    TUNAI("TUNAI", "Tunai"),
    DANA("DANA", "DANA"),
    SEABANK("SEABANK", "SeaBank"),
    GOPAY("GOPAY", "GoPay"),
    SHOPEEPAY("SHOPEEPAY", "ShopeePay");

    companion object {
        val digitalChannels: List<PaymentMethod> = listOf(DANA, SEABANK, GOPAY, SHOPEEPAY)

        fun fromRaw(raw: String): PaymentMethod =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) }
                ?: TUNAI
    }
}

enum class WatermarkStyle(val label: String) {
    BANK_MUTATION("Mutasi Bank (Diagonal)"),
    STAMP_LUNAS("Stempel Lunas Resmi"),
    BANK_AND_STAMP("Mutasi Bank + Stempel"),
    NONE("Tanpa Watermark");

    companion object {
        fun fromRaw(raw: String): WatermarkStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BANK_AND_STAMP
    }
}

@Keep
@IgnoreExtraProperties
data class PaymentChannelConfig(
    val method: String = "",
    val enabled: Boolean = true,
    val accountName: String = "",
    val accountNumber: String = "",
    val qrPayload: String = "",
    val qrImageBase64: String = "",
) {
    fun hasQrConfigured(): Boolean = qrPayload.isNotBlank() || qrImageBase64.isNotBlank()

    fun displayAccountInfo(): String {
        val parts = listOf(accountNumber.trim(), accountName.trim()).filter { it.isNotBlank() }
        return parts.joinToString(" • ")
    }
}

@Keep
@IgnoreExtraProperties
data class StoreSettings(
    @DocumentId val id: String = "store",
    val userId: String = "",
    val storeName: String = DEFAULT_STORE_NAME,
    val storeAddress: String = DEFAULT_STORE_ADDRESS,
    val storeWhatsapp: String = "",
    val watermarkStyle: String = WatermarkStyle.BANK_AND_STAMP.name,
    val watermarkBankLabel: String = DEFAULT_WATERMARK_LABEL,
    val paymentChannels: List<PaymentChannelConfig> = defaultPaymentChannels(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun channelFor(method: PaymentMethod): PaymentChannelConfig =
        paymentChannels.firstOrNull { it.method.equals(method.code, ignoreCase = true) }
            ?: PaymentChannelConfig(method = method.code, enabled = true)

    fun resolvedWatermarkStyle(): WatermarkStyle = WatermarkStyle.fromRaw(watermarkStyle)

    companion object {
        const val DEFAULT_STORE_NAME = "WARUNG KASIR PINTAR"
        const val DEFAULT_STORE_ADDRESS = "Jl. Merdeka No. 123, Indonesia"
        const val DEFAULT_WATERMARK_LABEL = "MUTASI BRI • LUNAS"

        val watermarkPresets = listOf(
            "MUTASI BRI • LUNAS",
            "MUTASI BCA • LUNAS",
            "MUTASI MANDIRI • LUNAS",
            "MUTASI SEABANK • LUNAS",
            "QRIS TERVERIFIKASI • LUNAS",
        )

        fun defaultPaymentChannels(): List<PaymentChannelConfig> =
            PaymentMethod.digitalChannels.map { channel ->
                PaymentChannelConfig(method = channel.code, enabled = true)
            }
    }
}

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val userId: String = "",
    val barcode: String = "",
    val name: String = "",
    val price: Long = 0L,
    val stock: Long = 0L,
    val category: String = ProductCategory.MAKANAN.label,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class TransactionLineItem(
    val productId: String = "",
    val barcode: String = "",
    val name: String = "",
    val price: Long = 0L,
    val qty: Long = 1L,
)

@Keep
@IgnoreExtraProperties
data class TransactionRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val receiptCode: String = "",
    val dateFormatted: String = "",
    val dayKey: String = "",
    val items: List<TransactionLineItem> = emptyList(),
    val subtotal: Long = 0L,
    val discount: Long = 0L,
    val total: Long = 0L,
    val cash: Long = 0L,
    val change: Long = 0L,
    val paymentMethod: String = PaymentMethod.TUNAI.code,
    val paymentChannelLabel: String = PaymentMethod.TUNAI.label,
    val paymentAccountInfo: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

data class CartItem(
    val productId: String,
    val barcode: String,
    val name: String,
    val price: Long,
    val qty: Int,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class DefaultSampleProduct(
    val docId: String,
    val barcode: String,
    val name: String,
    val price: Long,
    val stock: Long,
    val category: ProductCategory,
)

object DefaultProducts {
    val list = listOf(
        DefaultSampleProduct("p1", "8998866200578", "Indomie Goreng Spesial 85g", 3500L, 24L, ProductCategory.MAKANAN),
        DefaultSampleProduct("p2", "8996001301012", "Teh Botol Sosro Kotak 250ml", 4000L, 30L, ProductCategory.MINUMAN),
        DefaultSampleProduct("p3", "8886008101053", "Aqua Air Mineral 600ml", 4000L, 40L, ProductCategory.MINUMAN),
        DefaultSampleProduct("p4", "8998866107518", "Chitato Sapi Panggang 68g", 11500L, 18L, ProductCategory.MAKANAN),
        DefaultSampleProduct("p5", "8999999036416", "Sabun Lifebuoy Total 10 70g", 4500L, 15L, ProductCategory.PERAWATAN),
        DefaultSampleProduct("p6", "8992761111014", "Beras Premium Ramos 5kg", 74000L, 10L, ProductCategory.SEMBAKO),
    )
}
