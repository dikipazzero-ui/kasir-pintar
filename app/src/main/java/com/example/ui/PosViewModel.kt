package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.PosRepository
import com.example.model.CartItem
import com.example.model.PosTab
import com.example.model.Product
import com.example.model.ProductCategory
import com.example.model.TransactionRecord
import com.example.model.UiState
import com.example.util.PosFeedbackHelper
import com.example.util.formatRupiah
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

enum class ToastTone {
    SUCCESS,
    WARNING,
    ERROR,
    INFO,
}

data class ToastBanner(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val tone: ToastTone,
)

data class ProductFormDialogState(
    val editingProduct: Product? = null,
    val prefillBarcode: String = "",
    val autoAddToCartOnSave: Boolean = false,
)

data class CartTotals(
    val subtotal: Long = 0L,
    val discount: Long = 0L,
    val total: Long = 0L,
    val totalQty: Int = 0,
)

class PosViewModel(
    private val repository: PosRepository,
    private val feedbackHelper: PosFeedbackHelper,
    private val currentUserId: String,
) : ViewModel() {

    val productsState: StateFlow<UiState<List<Product>>> = repository.observeProducts(currentUserId)
        .map<List<Product>, UiState<List<Product>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing products", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Gagal memuat produk."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    val transactionsState: StateFlow<UiState<List<TransactionRecord>>> = repository.observeTransactions(currentUserId)
        .map<List<TransactionRecord>, UiState<List<TransactionRecord>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing transactions", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Gagal memuat riwayat."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    private val _selectedTab = MutableStateFlow(PosTab.KASIR)
    val selectedTab: StateFlow<PosTab> = _selectedTab.asStateFlow()

    private val _soundEnabled = MutableStateFlow(true)
    val soundEnabled: StateFlow<Boolean> = _soundEnabled.asStateFlow()

    private val _isMainScannerOpen = MutableStateFlow(false)
    val isMainScannerOpen: StateFlow<Boolean> = _isMainScannerOpen.asStateFlow()

    private val _manualBarcodeInput = MutableStateFlow("")
    val manualBarcodeInput: StateFlow<String> = _manualBarcodeInput.asStateFlow()

    private val _productSearchQuery = MutableStateFlow("")
    val productSearchQuery: StateFlow<String> = _productSearchQuery.asStateFlow()

    private val _cart = MutableStateFlow<List<CartItem>>(emptyList())
    val cart: StateFlow<List<CartItem>> = _cart.asStateFlow()

    private val _discountInput = MutableStateFlow("")
    val discountInput: StateFlow<String> = _discountInput.asStateFlow()

    val cartTotals: StateFlow<CartTotals> = combine(_cart, _discountInput) { items, discountRaw ->
        val subtotal = items.sumOf { it.price * it.qty }
        val parsedDiscount = discountRaw.filter { it.isDigit() }.toLongOrNull() ?: 0L
        val validDiscount = parsedDiscount.coerceIn(0L, subtotal)
        val total = (subtotal - validDiscount).coerceAtLeast(0L)
        val qty = items.sumOf { it.qty }
        CartTotals(subtotal = subtotal, discount = validDiscount, total = total, totalQty = qty)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = CartTotals(),
    )

    private val _productDialogState = MutableStateFlow<ProductFormDialogState?>(null)
    val productDialogState: StateFlow<ProductFormDialogState?> = _productDialogState.asStateFlow()

    private val _isCheckoutVisible = MutableStateFlow(false)
    val isCheckoutVisible: StateFlow<Boolean> = _isCheckoutVisible.asStateFlow()

    private val _activeReceipt = MutableStateFlow<TransactionRecord?>(null)
    val activeReceipt: StateFlow<TransactionRecord?> = _activeReceipt.asStateFlow()

    private val _toastBanner = MutableStateFlow<ToastBanner?>(null)
    val toastBanner: StateFlow<ToastBanner?> = _toastBanner.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private var lastScannedCode: String = ""
    private var lastScanTimeMs: Long = 0L

    init {
        viewModelScope.launch {
            repository.ensureDefaultProductsSeededIfFirstLogin(currentUserId)
        }
    }

    fun selectTab(tab: PosTab) {
        if (tab != PosTab.KASIR) {
            _isMainScannerOpen.value = false
        }
        _selectedTab.value = tab
    }

    fun toggleSound() {
        val next = !_soundEnabled.value
        _soundEnabled.value = next
        showToast(
            if (next) "Suara scanner diaktifkan" else "Suara scanner dimatikan",
            ToastTone.INFO,
        )
    }

    fun setMainScannerOpen(open: Boolean) {
        _isMainScannerOpen.value = open
    }

    fun updateManualBarcodeInput(value: String) {
        _manualBarcodeInput.value = value
    }

    fun submitManualBarcode() {
        val code = _manualBarcodeInput.value.trim()
        if (code.isEmpty()) return
        _manualBarcodeInput.value = ""
        processBarcodeLookup(code)
    }

    fun onCameraBarcodeDetected(rawCode: String) {
        val code = rawCode.trim()
        if (code.isEmpty()) return
        val now = System.currentTimeMillis()
        if (code == lastScannedCode && (now - lastScanTimeMs) < SCAN_COOLDOWN_MS) {
            return
        }
        lastScannedCode = code
        lastScanTimeMs = now
        processBarcodeLookup(code)
    }

    fun simulateQuickScan(barcode: String) {
        processBarcodeLookup(barcode)
    }

    fun simulateRandomUnknownBarcode() {
        val randomSuffix = Random.nextInt(100000, 999999)
        processBarcodeLookup("8999999$randomSuffix")
    }

    private fun processBarcodeLookup(code: String) {
        val currentProducts = (productsState.value as? UiState.Success)?.data.orEmpty()
        val found = currentProducts.firstOrNull { it.barcode == code }
        if (found != null) {
            feedbackHelper.playSuccessFeedback(_soundEnabled.value)
            addToCart(found)
            showToast("+1 ${found.name} (${formatRupiah(found.price)})", ToastTone.SUCCESS)
        } else {
            feedbackHelper.playWarningFeedback(_soundEnabled.value)
            showToast("Barcode $code belum terdaftar! Silakan daftarkan.", ToastTone.WARNING)
            _isMainScannerOpen.value = false
            _productDialogState.value = ProductFormDialogState(
                editingProduct = null,
                prefillBarcode = code,
                autoAddToCartOnSave = true,
            )
        }
    }

    fun addToCart(product: Product) {
        _cart.update { list ->
            val idx = list.indexOfFirst { it.productId == product.id }
            if (idx >= 0) {
                list.toMutableList().also { mutable ->
                    val current = mutable[idx]
                    mutable[idx] = current.copy(qty = current.qty + 1)
                }
            } else {
                list + CartItem(
                    productId = product.id,
                    barcode = product.barcode,
                    name = product.name,
                    price = product.price,
                    qty = 1,
                )
            }
        }
    }

    fun updateCartItemQty(productId: String, delta: Int) {
        _cart.update { list ->
            list.mapNotNull { item ->
                if (item.productId != productId) {
                    item
                } else {
                    val nextQty = item.qty + delta
                    if (nextQty <= 0) null else item.copy(qty = nextQty)
                }
            }
        }
    }

    fun removeCartItem(productId: String) {
        _cart.update { list -> list.filterNot { it.productId == productId } }
    }

    fun clearCart() {
        _cart.value = emptyList()
        _discountInput.value = ""
    }

    fun updateDiscountInput(raw: String) {
        _discountInput.value = raw.filter { it.isDigit() }.take(10)
    }

    fun openCheckout() {
        if (_cart.value.isEmpty()) return
        _isMainScannerOpen.value = false
        _isCheckoutVisible.value = true
    }

    fun closeCheckout() {
        _isCheckoutVisible.value = false
    }

    fun completeTransaction(cashAmount: Long) {
        val currentCart = _cart.value
        val totals = cartTotals.value
        if (currentCart.isEmpty() || cashAmount < totals.total || _isSaving.value) return

        val now = Date()
        val idLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()
        val codeDatePart = SimpleDateFormat("yyMMdd", Locale.US).format(now)
        val randomPart = Random.nextInt(1000, 9999)
        val receiptCode = "TRX-$codeDatePart-$randomPart"
        val dateFormatted = SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale).format(now)
        val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
        val change = cashAmount - totals.total

        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.completeTransaction(
                userId = currentUserId,
                receiptCode = receiptCode,
                dateFormatted = dateFormatted,
                dayKey = dayKey,
                items = currentCart,
                subtotal = totals.subtotal,
                discount = totals.discount,
                total = totals.total,
                cash = cashAmount,
                change = change,
            )
            _isSaving.value = false
            result.onSuccess { record ->
                feedbackHelper.playCheckoutFeedback(_soundEnabled.value)
                _isCheckoutVisible.value = false
                clearCart()
                _activeReceipt.value = record
                showToast("Transaksi #${record.receiptCode} selesai!", ToastTone.SUCCESS)
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Gagal menyimpan transaksi.", ToastTone.ERROR)
            }
        }
    }

    fun openReceipt(record: TransactionRecord) {
        _activeReceipt.value = record
    }

    fun closeReceipt() {
        _activeReceipt.value = null
    }

    fun updateProductSearchQuery(query: String) {
        _productSearchQuery.value = query
    }

    fun openAddProductDialog() {
        _isMainScannerOpen.value = false
        _productDialogState.value = ProductFormDialogState()
    }

    fun openEditProductDialog(product: Product) {
        _isMainScannerOpen.value = false
        _productDialogState.value = ProductFormDialogState(editingProduct = product)
    }

    fun closeProductDialog() {
        _productDialogState.value = null
    }

    fun saveProduct(
        barcode: String,
        name: String,
        priceText: String,
        category: ProductCategory,
    ) {
        val state = _productDialogState.value ?: return
        val cleanBarcode = barcode.trim()
        val cleanName = name.trim()
        val price = priceText.filter { it.isDigit() }.toLongOrNull() ?: -1L

        if (cleanBarcode.isEmpty() || cleanName.isEmpty() || price < 0L) {
            showToast("Lengkapi barcode, nama, dan harga produk dengan benar.", ToastTone.WARNING)
            return
        }

        val currentProducts = (productsState.value as? UiState.Success)?.data.orEmpty()
        val duplicate = currentProducts.firstOrNull {
            it.barcode == cleanBarcode && it.id != state.editingProduct?.id
        }
        if (duplicate != null) {
            showToast("Barcode sudah dipakai oleh \"${duplicate.name}\"", ToastTone.ERROR)
            return
        }

        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.saveProduct(
                userId = currentUserId,
                existingProductId = state.editingProduct?.id,
                barcode = cleanBarcode,
                name = cleanName,
                price = price,
                category = category,
            )
            _isSaving.value = false
            result.onSuccess { savedProduct ->
                if (state.autoAddToCartOnSave) {
                    addToCart(savedProduct)
                    feedbackHelper.playSuccessFeedback(_soundEnabled.value)
                    showToast("+1 ${savedProduct.name} masuk ke keranjang", ToastTone.SUCCESS)
                } else {
                    showToast(
                        if (state.editingProduct != null) "Produk berhasil diperbarui" else "Produk baru berhasil disimpan",
                        ToastTone.SUCCESS,
                    )
                }
                _productDialogState.value = null
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Gagal menyimpan produk.", ToastTone.ERROR)
            }
        }
    }

    fun deleteProduct(product: Product) {
        viewModelScope.launch {
            val result = repository.deleteProduct(currentUserId, product.id)
            result.onSuccess {
                removeCartItem(product.id)
                showToast("Produk dihapus dari database", ToastTone.INFO)
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Gagal menghapus produk.", ToastTone.ERROR)
            }
        }
    }

    fun resetSampleProducts() {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.resetSampleProducts(currentUserId)
            _isSaving.value = false
            result.onSuccess {
                showToast("Data contoh produk dipulihkan", ToastTone.SUCCESS)
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Gagal memulihkan contoh produk.", ToastTone.ERROR)
            }
        }
    }

    fun clearTransactionHistory() {
        val txs = (transactionsState.value as? UiState.Success)?.data.orEmpty()
        if (txs.isEmpty()) return
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.clearAllTransactions(currentUserId, txs.map { it.id })
            _isSaving.value = false
            result.onSuccess {
                showToast("Riwayat transaksi telah dibersihkan", ToastTone.INFO)
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Gagal menghapus riwayat.", ToastTone.ERROR)
            }
        }
    }

    fun showToast(message: String, tone: ToastTone) {
        _toastBanner.value = ToastBanner(message = message, tone = tone)
    }

    fun dismissToast(id: Long) {
        if (_toastBanner.value?.id == id) {
            _toastBanner.value = null
        }
    }

    fun todayDayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private companion object {
        const val TAG = "PosViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val SCAN_COOLDOWN_MS = 1500L
    }
}
