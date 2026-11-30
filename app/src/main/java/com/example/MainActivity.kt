package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthScreen
import com.example.auth.signOut
import com.example.data.PosRepository
import com.example.model.PosTab
import com.example.ui.PosViewModel
import com.example.ui.ToastBanner
import com.example.ui.ToastTone
import com.example.ui.modals.CheckoutModal
import com.example.ui.modals.ProductFormDialog
import com.example.ui.modals.ReceiptModal
import com.example.ui.modals.StockAdjustDialog
import com.example.ui.screens.KasirTab
import com.example.ui.screens.ProdukTab
import com.example.ui.screens.RiwayatTab
import com.example.ui.screens.TokoTab
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltBright
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.KasirPintarTheme
import com.example.ui.theme.RoseError
import com.example.ui.theme.SlateDark
import com.example.util.PosFeedbackHelper
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KasirPintarTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    val context = LocalContext.current
    val isFirebaseInitialized = remember(context) {
        FirebaseApp.getApps(context).isNotEmpty() ||
            runCatching { FirebaseApp.initializeApp(context) != null }.getOrDefault(false)
    }

    if (!isFirebaseInitialized) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Konfigurasi Firebase Diperlukan",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Build APK ini belum menyertakan file google-services.json. Tambahkan secret GOOGLE_SERVICES_JSON di GitHub repository untuk mengaktifkan login Google dan sinkronisasi cloud.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        key(uid) {
            KasirPintarMainScreen(currentUserId = uid)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KasirPintarMainScreen(currentUserId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: PosViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                PosViewModel(
                    repository = PosRepository(db),
                    feedbackHelper = PosFeedbackHelper(app),
                    currentUserId = currentUserId,
                )
            }
        },
    )

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val soundEnabled by viewModel.soundEnabled.collectAsStateWithLifecycle()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val transactionsState by viewModel.transactionsState.collectAsStateWithLifecycle()
    val storeSettings by viewModel.storeSettingsState.collectAsStateWithLifecycle()
    val isScannerOpen by viewModel.isMainScannerOpen.collectAsStateWithLifecycle()
    val isStockScannerOpen by viewModel.isStockScannerOpen.collectAsStateWithLifecycle()
    val stockAdjustTarget by viewModel.stockAdjustTarget.collectAsStateWithLifecycle()
    val manualBarcodeInput by viewModel.manualBarcodeInput.collectAsStateWithLifecycle()
    val productSearchQuery by viewModel.productSearchQuery.collectAsStateWithLifecycle()
    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val cartTotals by viewModel.cartTotals.collectAsStateWithLifecycle()
    val discountInput by viewModel.discountInput.collectAsStateWithLifecycle()
    val productDialogState by viewModel.productDialogState.collectAsStateWithLifecycle()
    val isCheckoutVisible by viewModel.isCheckoutVisible.collectAsStateWithLifecycle()
    val activeReceipt by viewModel.activeReceipt.collectAsStateWithLifecycle()
    val toastBanner by viewModel.toastBanner.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()

    var showSignOutConfirm by remember { mutableStateOf(false) }

    if (selectedTab != PosTab.KASIR) {
        BackHandler {
            viewModel.selectTab(PosTab.KASIR)
        }
    }

    LaunchedEffect(toastBanner?.id) {
        val currentId = toastBanner?.id ?: return@LaunchedEffect
        delay(2400L)
        viewModel.dismissToast(currentId)
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Keluar Akun?") },
            text = { Text("Anda akan keluar dari sesi Google Kasir Pintar.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutConfirm = false
                        viewModel.setMainScannerOpen(false)
                        viewModel.setStockScannerOpen(false)
                        signOut(credentialManager, scope)
                    },
                ) {
                    Text("Keluar", color = RoseError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Batal")
                }
            },
        )
    }

    val headerTitle = storeSettings.storeName.ifBlank { stringResource(R.string.app_name) }
    val headerSubtitle = listOfNotNull(
        storeSettings.storeAddress.trim().takeIf { it.isNotBlank() },
        storeSettings.storeWhatsapp.trim().takeIf { it.isNotBlank() }?.let { "WA $it" },
    ).joinToString(" • ").ifBlank { stringResource(R.string.app_subtitle) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 720.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = CobaltBright,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCodeScanner,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = headerTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = headerSubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.toggleSound() },
                            modifier = Modifier.testTag("toggle_sound_button"),
                        ) {
                            Icon(
                                imageVector = if (soundEnabled) {
                                    Icons.AutoMirrored.Filled.VolumeUp
                                } else {
                                    Icons.AutoMirrored.Filled.VolumeOff
                                },
                                contentDescription = if (soundEnabled) "Matikan suara beep" else "Aktifkan suara beep",
                                tint = if (soundEnabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    RoseError
                                },
                            )
                        }
                        IconButton(
                            onClick = { showSignOutConfirm = true },
                            modifier = Modifier.testTag("sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Keluar akun",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        PosTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, isSelected),
                                        contentDescription = tabLabel(tab),
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_${tab.route}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            Spacer(modifier = Modifier.weight(0.1f))
                            PosTab.entries.forEach { tab ->
                                val isSelected = selectedTab == tab
                                NavigationRailItem(
                                    selected = isSelected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = tabIcon(tab, isSelected),
                                            contentDescription = tabLabel(tab),
                                        )
                                    },
                                    label = { Text(tabLabel(tab)) },
                                    modifier = Modifier.testTag("nav_${tab.route}"),
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (selectedTab) {
                            PosTab.KASIR -> KasirTab(
                                cart = cart,
                                cartTotals = cartTotals,
                                isScannerOpen = isScannerOpen,
                                manualBarcodeInput = manualBarcodeInput,
                                discountInput = discountInput,
                                onToggleScanner = viewModel::setMainScannerOpen,
                                onCameraBarcodeDetected = viewModel::onCameraBarcodeDetected,
                                onManualBarcodeChange = viewModel::updateManualBarcodeInput,
                                onManualBarcodeSubmit = viewModel::submitManualBarcode,
                                onUpdateCartQty = viewModel::updateCartItemQty,
                                onRemoveCartItem = viewModel::removeCartItem,
                                onClearCart = viewModel::clearCart,
                                onDiscountChange = viewModel::updateDiscountInput,
                                onCheckoutClick = viewModel::openCheckout,
                                onShowMessage = viewModel::showToast,
                            )

                            PosTab.PRODUK -> ProdukTab(
                                productsState = productsState,
                                searchQuery = productSearchQuery,
                                isStockScannerOpen = isStockScannerOpen,
                                onToggleStockScanner = viewModel::setStockScannerOpen,
                                onStockCameraBarcodeDetected = viewModel::onStockCameraBarcodeDetected,
                                onStockManualBarcodeSubmit = viewModel::submitStockBarcodeManual,
                                onSearchQueryChange = viewModel::updateProductSearchQuery,
                                onAddProductClick = viewModel::openAddProductDialog,
                                onAddStockClick = viewModel::openStockAdjustDialog,
                                onEditProductClick = viewModel::openEditProductDialog,
                                onDeleteProductClick = viewModel::deleteProduct,
                                onResetSamplesClick = viewModel::resetSampleProducts,
                                onShowMessage = viewModel::showToast,
                            )

                            PosTab.RIWAYAT -> RiwayatTab(
                                transactionsState = transactionsState,
                                todayDayKey = viewModel.todayDayKey(),
                                onTransactionClick = viewModel::openReceipt,
                                onClearHistoryConfirm = viewModel::clearTransactionHistory,
                            )

                            PosTab.TOKO -> TokoTab(
                                storeSettings = storeSettings,
                                isSaving = isSaving,
                                onSaveSettings = viewModel::saveStoreSettings,
                                onShowMessage = viewModel::showToast,
                            )
                        }
                    }
                }

                // Floating Toast Banner
                AnimatedVisibility(
                    visible = toastBanner != null,
                    enter = fadeIn() + slideInVertically { -it },
                    exit = fadeOut() + slideOutVertically { -it },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp, start = 16.dp, end = 16.dp),
                ) {
                    toastBanner?.let { banner ->
                        ToastPill(banner = banner)
                    }
                }
            }
        }
    }

    productDialogState?.let { dialogState ->
        ProductFormDialog(
            state = dialogState,
            isSaving = isSaving,
            onDismiss = viewModel::closeProductDialog,
            onSave = viewModel::saveProduct,
            onScanSuccessFeedback = {
                PosFeedbackHelper(context).playSuccessFeedback(soundEnabled)
            },
            onShowMessage = viewModel::showToast,
        )
    }

    stockAdjustTarget?.let { targetProduct ->
        StockAdjustDialog(
            product = targetProduct,
            isSaving = isSaving,
            onDismiss = viewModel::closeStockAdjustDialog,
            onConfirmAddStock = { addQty ->
                viewModel.applyStockAddition(targetProduct, addQty)
            },
        )
    }

    if (isCheckoutVisible) {
        CheckoutModal(
            storeSettings = storeSettings,
            totalDue = cartTotals.total,
            isSaving = isSaving,
            onDismiss = viewModel::closeCheckout,
            onOpenStorePaymentSettings = {
                viewModel.closeCheckout()
                viewModel.selectTab(PosTab.TOKO)
            },
            onCompleteTransaction = viewModel::completeTransaction,
        )
    }

    activeReceipt?.let { receipt ->
        ReceiptModal(
            transaction = receipt,
            storeSettings = storeSettings,
            onDismiss = viewModel::closeReceipt,
        )
    }
}

@Composable
private fun ToastPill(banner: ToastBanner) {
    val bgColor = when (banner.tone) {
        ToastTone.SUCCESS -> EmeraldSuccess
        ToastTone.WARNING -> AmberWarning
        ToastTone.ERROR -> RoseError
        ToastTone.INFO -> SlateDark
    }
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth(0.94f),
    ) {
        Text(
            text = banner.message,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

private fun tabIcon(tab: PosTab, selected: Boolean) = when (tab) {
    PosTab.KASIR -> if (selected) Icons.Filled.QrCodeScanner else Icons.Outlined.QrCodeScanner
    PosTab.PRODUK -> if (selected) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2
    PosTab.RIWAYAT -> if (selected) Icons.Filled.Receipt else Icons.Outlined.Receipt
    PosTab.TOKO -> if (selected) Icons.Filled.Storefront else Icons.Outlined.Storefront
}

private fun tabLabel(tab: PosTab) = when (tab) {
    PosTab.KASIR -> "Kasir"
    PosTab.PRODUK -> "Produk"
    PosTab.RIWAYAT -> "Riwayat"
    PosTab.TOKO -> "Toko"
}
