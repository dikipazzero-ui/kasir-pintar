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

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val userId: String = "",
    val barcode: String = "",
    val name: String = "",
    val price: Long = 0L,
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
    val category: ProductCategory,
)

object DefaultProducts {
    val list = listOf(
        DefaultSampleProduct("p1", "8998866200578", "Indomie Goreng Spesial 85g", 3500L, ProductCategory.MAKANAN),
        DefaultSampleProduct("p2", "8996001301012", "Teh Botol Sosro Kotak 250ml", 4000L, ProductCategory.MINUMAN),
        DefaultSampleProduct("p3", "8886008101053", "Aqua Air Mineral 600ml", 4000L, ProductCategory.MINUMAN),
        DefaultSampleProduct("p4", "8998866107518", "Chitato Sapi Panggang 68g", 11500L, ProductCategory.MAKANAN),
        DefaultSampleProduct("p5", "8999999036416", "Sabun Lifebuoy Total 10 70g", 4500L, ProductCategory.PERAWATAN),
        DefaultSampleProduct("p6", "8992761111014", "Beras Premium Ramos 5kg", 74000L, ProductCategory.SEMBAKO),
    )
}
