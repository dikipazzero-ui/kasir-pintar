package com.example

import com.example.model.ProductCategory
import com.example.util.formatRupiah
import org.junit.Assert.assertEquals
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
}
