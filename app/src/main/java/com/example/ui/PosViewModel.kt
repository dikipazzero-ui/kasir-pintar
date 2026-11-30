package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.PosRepository
import com.example.model.CartItem
import com.example.model.PaymentMethod
import com.example.model.PosTab
import com.example.model.Product
import com.example.model.ProductCategory
import com.example.model.StoreSettings
import com.example.model.TransactionRecord
import com.example.model.UiState
import com.example.util.BarcodeNormalizer
import com.example.util.PaymentVoiceAnnouncer
import com.example.util.PosFeedbackHelper
import com.example.util.formatRupiah
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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

enum class StockDialogMode {
    ADD_STOCK,
    OPNAME_EXACT,
}

data class StockAdjustDialogState(
    val product: Product,
    val mode: StockDialogMode = StockDialogMode.ADD_STOCK,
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
            started = SharingStarted.Eagerly,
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
            started = SharingStarted.Eagerly,
            initialValue = UiState.Loading,
        )

    val storeSettingsState: StateFlow<StoreSettings> = repository.observeStoreSettings(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing store settings", firestoreError ?: error)
            emit(StoreSettings(userId = currentUserId))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = StoreSettings(userId = currentUserId),
        )

    private val _selectedTab = MutableStateFlow(PosTab.KASIR)
    val selectedTab: StateFlow<PosTab> = _selectedTab.asStateFlow()

    private val _soundEnabled = MutableStateFlow(true)
    val soundEnabled: StateFlow<Boolean> = _soundEnabled.asStateFlow()

    private val _isMainScannerOpen = MutableStateFlow(false)
    val isMainScannerOpen: StateFlow<Boolean> = _isMainScannerOpen.asStateFlow()

    private val _isStockScannerOpen = MutableStateFlow(false)
    val isStockScannerOpen: StateFlow<Boolean> = _isStockScannerOpen.asStateFlow()

    private val _stockAdjustTarget = MutableStateFlow<StockAdjustDialogState?>(null)
    val stockAdjustTarget: StateFlow<StockAdjustDialogState?> = _stockAdjustTarget.asStateFlow()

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
        started = SharingStarted.Eagerly,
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

    private val _floatingAlerts = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 8)
    val floatingAlerts: SharedFlow<Pair<String, String>> = _floatingAlerts.asSharedFlow()

    private var lastScannedCode: String = ""
    private var lastScanTimeMs: Long = 0L
    private var lastStockScannedCode: String = ""
    private var lastStockScanTimeMs: Long = 0L

    private var pendingUnknownCartCode: String = ""
    private var pendingUnknownCartHits: Int = 0
    private var pendingUnknownCartTimeMs: Long = 0L
    private var isCartLookupRunning: Boolean = false

    private var pendingUnknownStockCode: String = ""
    private var pendingUnknownStockHits: Int = 0
    private var pendingUnknownStockTimeMs: Long = 0L
    private var isStockLookupRunning: Boolean = false

    init {
        viewModelScope.launch {
            repository.ensureDefaultProductsSeededIfFirstLogin(currentUserId)
        }
    }

    fun selectTab(tab: PosTab) {
        if (tab != PosTab.KASIR) {
            _isMainScannerOpen.value = false
        }
        if (tab != PosTab.PRODUK) {
            _isStockScannerOpen.value = false
        }
        _selectedTab.value = tab
    }

    fun toggleSound() {
        val next = !_soundEnabled.value
        _soundEnabled.value = next
        PaymentVoiceAnnouncer.isVoiceEnabled = next
        if (next) {
            feedbackHelper.playSuccessFeedback(true)
        }
        showToast(
            if (next) "Suara scanner & nominal diaktifkan" else "Suara scanner & nominal dimatikan",
            ToastTone.INFO,
        )
    }

    fun setMainScannerOpen(open: Boolean) {
        _isMainScannerOpen.value = open
        if (!open) {
            pendingUnknownCartCode = ""
            pendingUnknownCartHits = 0
        }
    }

    fun setStockScannerOpen(open: Boolean) {
        _isStockScannerOpen.value = open
        if (!open) {
            pendingUnknownStockCode = ""
            pendingUnknownStockHits = 0
        }
    }

    fun updateManualBarcodeInput(value: String) {
        _manualBarcodeInput.value = value
    }

    fun submitManualBarcode() {
        val code = BarcodeNormalizer.normalize(_manualBarcodeInput.value)
        if (code.isEmpty()) return
        _manualBarcodeInput.value = ""
        lookupAndHandleCartBarcode(code, fromCamera = false)
    }

    fun onCameraBarcodeDetected(rawCode: String) {
        onCameraBarcodeCandidates(listOf(rawCode))
    }

    fun onCameraBarcodeCandidates(candidates: List<String>) {
        if (isCartLookupRunning) return
        val normalizedList = candidates.map { BarcodeNormalizer.normalize(it) }.filter { it.isNotEmpty() }
        if (normalizedList.isEmpty()) return

        if (productsState.value is UiState.Loading) {
            showToast("Sedang memuat daftar barang, coba scan ulang sebentar...", ToastTone.INFO)
            return
        }

        val currentProducts = (productsState.value as? UiState.Success)?.data.orEmpty()
        val matchedProduct = currentProducts.firstOrNull { prod ->
            normalizedList.any { code -> BarcodeNormalizer.matches(prod.barcode, code) }
        }

        val now = System.currentTimeMillis()
        if (matchedProduct != null) {
            pendingUnknownCartCode = ""
            pendingUnknownCartHits = 0
            val matchedKey = BarcodeNormalizer.normalize(matchedProduct.barcode)
            if (BarcodeNormalizer.matches(matchedKey, lastScannedCode) && (now - lastScanTimeMs) < SCAN_COOLDOWN_MS) {
                return
            }
            lastScannedCode = matchedKey
            lastScanTimeMs = now
            onKnownProductScannedForCart(matchedProduct)
            return
        }

        val code = normalizedList.first()
        if (BarcodeNormalizer.matches(code, lastScannedCode) && (now - lastScanTimeMs) < SCAN_COOLDOWN_MS) {
            return
        }

        // Require 2 consistent camera frames for an unknown barcode so autofocus glitches never falsely open "New Product"
        if (BarcodeNormalizer.matches(code, pendingUnknownCartCode) && (now - pendingUnknownCartTimeMs) <= UNKNOWN_CONFIRM_WINDOW_MS) {
            pendingUnknownCartHits += 1
        } else {
            pendingUnknownCartCode = code
            pendingUnknownCartHits = 1
        }
        pendingUnknownCartTimeMs = now

        if (pendingUnknownCartHits >= 2) {
            pendingUnknownCartCode = ""
            pendingUnknownCartHits = 0
            lastScannedCode = code
            lastScanTimeMs = now
            lookupAndHandleCartBarcode(code, fromCamera = true)
        }
    }

    fun onStockCameraBarcodeDetected(rawCode: String) {
        onStockCameraBarcodeCandidates(listOf(rawCode))
    }

    fun onStockCameraBarcodeCandidates(candidates: List<String>) {
        if (isStockLookupRunning) return
        val normalizedList = candidates.map { BarcodeNormalizer.normalize(it) }.filter { it.isNotEmpty() }
        if (normalizedList.isEmpty()) return

        if (productsState.value is UiState.Loading) {
            showToast("Sedang memuat daftar barang...", ToastTone.INFO)
            return
        }

        val currentProducts = (productsState.value as? UiState.Success)?.data.orEmpty()
        val matchedProduct = currentProducts.firstOrNull { prod ->
            normalizedList.any { code -> BarcodeNormalizer.matches(prod.barcode, code) }
        }

        val now = System.currentTimeMillis()
        if (matchedProduct != null) {
            pendingUnknownStockCode = ""
            pendingUnknownStockHits = 0
            val matchedKey = BarcodeNormalizer.normalize(matchedProduct.barcode)
            if (BarcodeNormalizer.matches(matchedKey, lastStockScannedCode) && (now - lastStockScanTimeMs) < SCAN_COOLDOWN_MS) {
                return
            }
            lastStockScannedCode = matchedKey
            lastStockScanTimeMs = now
            onKnownProductScannedForStock(matchedProduct)
            return
        }

        val code = normalizedList.first()
        if (BarcodeNormalizer.matches(code, lastStockScannedCode) && (now - lastStockScanTimeMs) < SCAN_COOLDOWN_MS) {
            return
        }

        if (BarcodeNormalizer.matches(code, pendingUnknownStockCode) && (now - pendingUnknownStockTimeMs) <= UNKNOWN_CONFIRM_WINDOW_MS) {
            pendingUnknownStockHits += 1
        } else {
            pendingUnknownStockCode = code
            pendingUnknownStockHits = 1
        }
        pendingUnknownStockTimeMs = now

        if (pendingUnknownStockHits >= 2) {
            pendingUnknownStockCode = ""
            pendingUnknownStockHits = 0
            lastStockScannedCode = code
            lastStockScanTimeMs = now
            lookupAndHandleStockBarcode(code)
        }
    }

    fun submitStockBarcodeManual(rawCode: String) {
        val code = BarcodeNormalizer.normalize(rawCode)
        if (code.isEmpty()) return
        lookupAndHandleStockBarcode(code)
    }

    private fun findProductByBarcode(code: String): Product? {
        val currentProducts = (productsState.value as? UiState.Success)?.data.orEmpty()
        return currentProducts.firstOrNull { BarcodeNormalizer.matches(it.barcode, code) }
    }

    private fun onKnownProductScannedForCart(found: Product) {
        feedbackHelper.playSuccessFeedback(_soundEnabled.value)
        addToCart(found)
        val stockHint = if (found.stock <= 0L) " • Stok: 0" else ""
        showToast("+1 ${found.name} (${formatRupiah(found.price)})$stockHint", ToastTone.SUCCESS)
    }

    private fun onKnownProductScannedForStock(found: Product) {
        feedbackHelper.playSuccessFeedback(_soundEnabled.value)
        _isStockScannerOpen.value = false
        _stockAdjustTarget.value = StockAdjustDialogState(found, StockDialogMode.ADD_STOCK)
    }

    private fun lookupAndHandleCartBarcode(code: String, fromCamera: Boolean) {
        if (productsState.value is UiState.Loading) {
            showToast("Sedang memuat daftar barang, coba scan ulang sebentar...", ToastTone.INFO)
            return
        }
        val localMatch = findProductByBarcode(code)
        if (localMatch != null) {
            onKnownProductScannedForCart(localMatch)
            return
        }

        viewModelScope.launch {
            isCartLookupRunning = true
            val serverMatch = repository.findProductByBarcodeFallback(currentUserId, code)
            isCartLookupRunning = false
            if (serverMatch != null) {
                onKnownProductScannedForCart(serverMatch)
            } else {
                feedbackHelper.playWarningFeedback(_soundEnabled.value)
                val hint = if (fromCamera) {
                    "Barcode $code belum terdaftar. Daftarkan agar langsung masuk keranjang."
                } else {
                    "Barcode $code belum ada. Daftarkan agar langsung masuk keranjang."
                }
                showToast(hint, ToastTone.WARNING)
                _isMainScannerOpen.value = false
                _productDialogState.value = ProductFormDialogState(
                    editingProduct = null,
                    prefillBarcode = code,
                    autoAddToCartOnSave = true,
                )
            }
        }
    }

    private fun lookupAndHandleStockBarcode(code: String) {
        if (productsState.value is UiState.Loading) {
            showToast("Sedang memuat daftar barang...", ToastTone.INFO)
            return
        }
        val localMatch = findProductByBarcode(code)
        if (localMatch != null) {
            onKnownProductScannedForStock(localMatch)
            return
        }

        viewModelScope.launch {
            isStockLookupRunning = true
            val serverMatch = repository.findProductByBarcodeFallback(currentUserId, code)
            isStockLookupRunning = false
            if (serverMatch != null) {
                onKnownProductScannedForStock(serverMatch)
            } else {
                feedbackHelper.playWarningFeedback(_soundEnabled.value)
                showToast("Barcode $code belum terdaftar. Daftarkan produk & stok awal.", ToastTone.WARNING)
                _isStockScannerOpen.value = false
                _productDialogState.value = ProductFormDialogState(
                    editingProduct = null,
                    prefillBarcode = code,
                    autoAddToCartOnSave = false,
                )
            }
        }
    }

    fun openStockAdjustDialog(product: Product, mode: StockDialogMode = StockDialogMode.ADD_STOCK) {
        _isStockScannerOpen.value = false
        _stockAdjustTarget.value = StockAdjustDialogState(product = product, mode = mode)
    }

    fun closeStockAdjustDialog() {
        _stockAdjustTarget.value = null
    }

    fun applyStockAddition(product: Product, addQty: Long) {
        if (addQty == 0L || _isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.adjustProductStock(
                userId = currentUserId,
                productId = product.id,
                currentStock = product.stock,
                delta = addQty,
            )
            _isSaving.value = false
            result.onSuccess { nextStock ->
                feedbackHelper.playSuccessFeedback(_soundEnabled.value)
                _stockAdjustTarget.value = null
                val sign = if (addQty > 0) "+$addQty" else "$addQty"
                val msg = "$sign stok ${product.name} (Total: $nextStock)"
                showToast(msg, ToastTone.SUCCESS)
                _floatingAlerts.tryEmit("Stok Diperbarui" to msg)
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Gagal memperbarui stok.", ToastTone.ERROR)
            }
        }
    }

    fun setExactProductStock(product: Product, physicalStock: Long) {
        if (physicalStock < 0L || _isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.setProductStock(
                userId = currentUserId,
                productId = product.id,
                newStock = physicalStock,
            )
            _isSaving.value = false
            result.onSuccess { savedStock ->
                feedbackHelper.playSuccessFeedback(_soundEnabled.value)
                _stockAdjustTarget.value = null
                val diff = savedStock - product.stock
                val diffLabel = when {
                    diff > 0L -> " (+$diff)"
                    diff < 0L -> " ($diff)"
                    else -> " (Sesuai)"
                }
                showToast("Audit stok ${product.name}: $savedStock$diffLabel", ToastTone.SUCCESS)
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Gagal menyimpan opname stok.", ToastTone.ERROR)
            }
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

    fun completeTransaction(paymentMethod: PaymentMethod, cashAmount: Long) {
        val currentCart = _cart.value
        val totals = cartTotals.value
        val paidAmount = if (paymentMethod == PaymentMethod.TUNAI) cashAmount else totals.total
        if (currentCart.isEmpty() || paidAmount < totals.total || _isSaving.value) return

        val now = Date()
        val idLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()
        val codeDatePart = SimpleDateFormat("yyMMdd", Locale.US).format(now)
        val randomPart = Random.nextInt(1000, 9999)
        val receiptCode = "TRX-$codeDatePart-$randomPart"
        val dateFormatted = SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale).format(now)
        val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
        val change = paidAmount - totals.total

        val channelAccountInfo = if (paymentMethod == PaymentMethod.TUNAI) {
            "Kasir Tunai"
        } else {
            storeSettingsState.value.channelFor(paymentMethod).displayAccountInfo()
        }
        val productStocks = (productsState.value as? UiState.Success)?.data
            ?.associate { it.id to it.stock }
            .orEmpty()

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
                cash = paidAmount,
                change = change,
                paymentMethod = paymentMethod,
                paymentAccountInfo = channelAccountInfo,
                productStocksById = productStocks,
            )
            _isSaving.value = false
            result.onSuccess { record ->
                feedbackHelper.playCheckoutFeedback(_soundEnabled.value)
                feedbackHelper.announceIncomingPayment(
                    channelLabel = paymentMethod.label,
                    totalAmount = record.total,
                    soundEnabled = _soundEnabled.value,
                )
                _isCheckoutVisible.value = false
                clearCart()
                _activeReceipt.value = record
                showToast("Transaksi #${record.receiptCode} via ${paymentMethod.label} selesai!", ToastTone.SUCCESS)
                _floatingAlerts.tryEmit(
                    "Dana Masuk • ${paymentMethod.label}" to
                        "#${record.receiptCode} sebesar ${formatRupiah(record.total)}",
                )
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
        _isStockScannerOpen.value = false
        _productDialogState.value = ProductFormDialogState()
    }

    fun openEditProductDialog(product: Product) {
        _isMainScannerOpen.value = false
        _isStockScannerOpen.value = false
        _productDialogState.value = ProductFormDialogState(editingProduct = product)
    }

    fun closeProductDialog() {
        _productDialogState.value = null
    }

    fun saveProduct(
        barcode: String,
        name: String,
        priceText: String,
        stockText: String,
        category: ProductCategory,
    ) {
        val state = _productDialogState.value ?: return
        val cleanBarcode = BarcodeNormalizer.normalize(barcode)
        val cleanName = name.trim()
        val price = priceText.filter { it.isDigit() }.toLongOrNull() ?: -1L
        val stock = stockText.filter { it.isDigit() }.toLongOrNull() ?: 0L

        if (cleanBarcode.isEmpty() || cleanName.isEmpty() || price < 0L) {
            showToast("Lengkapi barcode, nama, dan harga produk dengan benar.", ToastTone.WARNING)
            return
        }

        val currentProducts = (productsState.value as? UiState.Success)?.data.orEmpty()
        val duplicate = currentProducts.firstOrNull {
            BarcodeNormalizer.matches(it.barcode, cleanBarcode) && it.id != state.editingProduct?.id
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
                stock = stock,
                category = category,
            )
            _isSaving.value = false
            result.onSuccess { savedProduct ->
                if (state.autoAddToCartOnSave) {
                    addToCart(savedProduct)
                    feedbackHelper.playSuccessFeedback(_soundEnabled.value)
                    showToast("+1 ${savedProduct.name} langsung masuk keranjang", ToastTone.SUCCESS)
                } else {
                    showToast(
                        if (state.editingProduct != null) "Produk berhasil diperbarui" else "Produk & stok baru disimpan",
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

    fun saveStoreSettings(settings: StoreSettings) {
        if (_isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.saveStoreSettings(currentUserId, settings)
            _isSaving.value = false
            result.onSuccess {
                feedbackHelper.playSuccessFeedback(_soundEnabled.value)
                showToast("Pengaturan warung & pembayaran tersinkron ke cloud!", ToastTone.SUCCESS)
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Gagal menyimpan pengaturan toko.", ToastTone.ERROR)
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
        const val SCAN_COOLDOWN_MS = 1200L
        const val UNKNOWN_CONFIRM_WINDOW_MS = 1600L
    }
}
