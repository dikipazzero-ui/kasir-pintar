package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.model.PaymentChannelConfig
import com.example.model.PaymentMethod
import com.example.model.StoreSettings
import com.example.model.WatermarkStyle
import com.example.ui.ToastTone
import com.example.ui.components.CameraBarcodePreview
import com.example.ui.theme.CobaltBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseError
import com.example.util.KasirNotificationHelper
import com.example.util.PaymentVoiceAnnouncer
import com.example.util.QrCodeHelper
import com.google.mlkit.vision.barcode.common.Barcode
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TokoTab(
    storeSettings: StoreSettings,
    isSaving: Boolean,
    isBackgroundNotifActive: Boolean,
    onToggleBackgroundNotif: () -> Unit,
    onTestFloatingNotif: () -> Unit,
    onSaveSettings: (StoreSettings) -> Unit,
    onShowMessage: (String, ToastTone) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var storeName by remember { mutableStateOf(storeSettings.storeName) }
    var storeAddress by remember { mutableStateOf(storeSettings.storeAddress) }
    var storeWhatsapp by remember { mutableStateOf(storeSettings.storeWhatsapp) }
    var watermarkStyle by remember { mutableStateOf(storeSettings.resolvedWatermarkStyle()) }
    var watermarkBankLabel by remember { mutableStateOf(storeSettings.watermarkBankLabel) }

    val channelConfigs = remember {
        mutableStateMapOf<PaymentMethod, PaymentChannelConfig>().apply {
            PaymentMethod.digitalChannels.forEach { method ->
                put(method, storeSettings.channelFor(method))
            }
        }
    }

    LaunchedEffect(storeSettings) {
        storeName = storeSettings.storeName
        storeAddress = storeSettings.storeAddress
        storeWhatsapp = storeSettings.storeWhatsapp
        watermarkStyle = storeSettings.resolvedWatermarkStyle()
        watermarkBankLabel = storeSettings.watermarkBankLabel
        PaymentMethod.digitalChannels.forEach { method ->
            channelConfigs[method] = storeSettings.channelFor(method)
        }
    }

    var scanningChannel by remember { mutableStateOf<PaymentMethod?>(null) }
    var pickingChannel by remember { mutableStateOf<PaymentMethod?>(null) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            scanningChannel = null
            onShowMessage("Izin kamera diperlukan untuk scan QR pembayaran.", ToastTone.ERROR)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val target = pickingChannel
        pickingChannel = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val extracted = QrCodeHelper.extractQrFromGalleryUri(context, uri)
            if (extracted.qrPayload.isBlank() && extracted.fallbackBase64.isBlank()) {
                onShowMessage("Gagal membaca gambar QR. Coba pilih gambar lain atau scan kamera.", ToastTone.ERROR)
                return@launch
            }
            val current = channelConfigs[target] ?: PaymentChannelConfig(method = target.code)
            channelConfigs[target] = current.copy(
                qrPayload = extracted.qrPayload,
                qrImageBase64 = extracted.fallbackBase64,
            )
            val msg = if (extracted.qrPayload.isNotBlank()) {
                "QR ${target.label} terbaca otomatis! Tekan Simpan untuk sinkronisasi."
            } else {
                "Gambar QR ${target.label} dimuat. Tekan Simpan untuk sinkronisasi."
            }
            onShowMessage(msg, ToastTone.SUCCESS)
        }
    }

    val buildUpdatedSettings: () -> StoreSettings = {
        storeSettings.copy(
            storeName = storeName.trim().ifBlank { StoreSettings.DEFAULT_STORE_NAME },
            storeAddress = storeAddress.trim(),
            storeWhatsapp = storeWhatsapp.trim(),
            watermarkStyle = watermarkStyle.name,
            watermarkBankLabel = watermarkBankLabel.trim(),
            paymentChannels = PaymentMethod.digitalChannels.map { method ->
                channelConfigs[method] ?: PaymentChannelConfig(method = method.code)
            },
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Section 1: Store Identity
            item(key = "store_identity") {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Storefront,
                                contentDescription = null,
                                tint = CobaltBright,
                            )
                            Text(
                                text = "Identitas Warung & Kontak Struk",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }

                        OutlinedTextField(
                            value = storeName,
                            onValueChange = { storeName = it },
                            label = { Text("Nama Warung / Toko") },
                            placeholder = { Text("Contoh: WARUNG BERKAH JAYA") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("store_name_input"),
                        )

                        OutlinedTextField(
                            value = storeAddress,
                            onValueChange = { storeAddress = it },
                            label = { Text("Alamat / Jalan (Jl.)") },
                            placeholder = { Text("Contoh: Jl. Merdeka No. 123, Bandung") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("store_address_input"),
                        )

                        OutlinedTextField(
                            value = storeWhatsapp,
                            onValueChange = { storeWhatsapp = it.take(32) },
                            label = { Text("Nomor WhatsApp (No. WA)") },
                            placeholder = { Text("Contoh: 0812-3456-7890") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("store_whatsapp_input"),
                        )
                    }
                }
            }

            // Section 1B: Notifikasi Floating & Latar Belakang
            item(key = "background_notifications") {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    tint = CobaltBright,
                                )
                                Column {
                                    Text(
                                        text = "Notifikasi Floating & Latar Belakang",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Tetap aktif di latar belakang & muncul mengambang di luar aplikasi",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Surface(
                                color = if (isBackgroundNotifActive) EmeraldContainer else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                Text(
                                    text = if (isBackgroundNotifActive) "Aktif" else "Nonaktif",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isBackgroundNotifActive) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onToggleBackgroundNotif,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isBackgroundNotifActive) RoseError else CobaltBright,
                                    contentColor = Color.White,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("toggle_background_service_button"),
                            ) {
                                Text(
                                    text = if (isBackgroundNotifActive) "Matikan Latar Belakang" else "Aktifkan Latar Belakang",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }

                            OutlinedButton(
                                onClick = onTestFloatingNotif,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("test_floating_notif_button"),
                            ) {
                                Text(
                                    text = "Uji Notif",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                PaymentVoiceAnnouncer.announcePayment(
                                    context = context,
                                    channelLabel = "DANA",
                                    totalAmount = 50_000L,
                                    delayMs = 0L,
                                    forceSpeak = true,
                                )
                                onShowMessage(
                                    "Menguji suara: Dana masuk lewat DANA sebesar lima puluh ribu rupiah",
                                    ToastTone.INFO,
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_voice_nominal_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RecordVoiceOver,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Uji Suara Sebut Nominal Masuk",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }

                        OutlinedButton(
                            onClick = { KasirNotificationHelper.openFloatingChannelSettings(context) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Izinkan Notif Mengambang di Setelan HP",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }

            // Section 2: Payment QR Channels (DANA, SeaBank, GoPay, ShopeePay)
            item(key = "payment_channels") {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.QrCode2,
                                contentDescription = null,
                                tint = CobaltBright,
                            )
                            Column {
                                Text(
                                    text = "Barcode Pembayaran Digital",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Tersinkron ke cloud & muncul saat checkout + di struk",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        PaymentMethod.digitalChannels.forEach { method ->
                            val config = channelConfigs[method] ?: PaymentChannelConfig(method = method.code)
                            val isScanningThis = scanningChannel == method
                            PaymentChannelEditorCard(
                                method = method,
                                config = config,
                                isScanningThis = isScanningThis,
                                onUpdateConfig = { updated -> channelConfigs[method] = updated },
                                onToggleScanQr = {
                                    if (isScanningThis) {
                                        scanningChannel = null
                                    } else {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.CAMERA,
                                        ) == PackageManager.PERMISSION_GRANTED
                                        scanningChannel = method
                                        if (!granted) {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    }
                                },
                                onQrScanned = { rawQr ->
                                    channelConfigs[method] = config.copy(
                                        qrPayload = rawQr.trim(),
                                        qrImageBase64 = "",
                                    )
                                    scanningChannel = null
                                    onShowMessage(
                                        "QR ${method.label} terscan! Tekan Simpan untuk sinkronisasi.",
                                        ToastTone.SUCCESS,
                                    )
                                },
                                onPickGalleryQr = {
                                    pickingChannel = method
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                onClearQr = {
                                    channelConfigs[method] = config.copy(
                                        qrPayload = "",
                                        qrImageBase64 = "",
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // Section 3: Watermark Struk Ala Mutasi Bank
            item(key = "watermark_settings") {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccountBalance,
                                contentDescription = null,
                                tint = CobaltBright,
                            )
                            Column {
                                Text(
                                    text = "Watermark Struk (Ala Mutasi Bank)",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Tampil pada struk digital dan cetakan PDF",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            WatermarkStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = watermarkStyle == style,
                                    onClick = { watermarkStyle = style },
                                    label = { Text(style.label) },
                                )
                            }
                        }

                        if (watermarkStyle != WatermarkStyle.NONE) {
                            OutlinedTextField(
                                value = watermarkBankLabel,
                                onValueChange = { watermarkBankLabel = it.take(60) },
                                label = { Text("Teks Watermark Struk") },
                                placeholder = { Text("MUTASI BRI • LUNAS") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("watermark_label_input"),
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                StoreSettings.watermarkPresets.forEach { preset ->
                                    FilterChip(
                                        selected = watermarkBankLabel.equals(preset, ignoreCase = true),
                                        onClick = { watermarkBankLabel = preset },
                                        label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Save button
            item(key = "save_settings_button") {
                Button(
                    onClick = { onSaveSettings(buildUpdatedSettings()) },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CobaltBright,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("save_store_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Save,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSaving) "Menyimpan..." else "Simpan & Sinkronkan Pengaturan",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun PaymentChannelEditorCard(
    method: PaymentMethod,
    config: PaymentChannelConfig,
    isScanningThis: Boolean,
    onUpdateConfig: (PaymentChannelConfig) -> Unit,
    onToggleScanQr: () -> Unit,
    onQrScanned: (String) -> Unit,
    onPickGalleryQr: () -> Unit,
    onClearQr: () -> Unit,
) {
    val accentColor = paymentMethodColor(method)
    val qrBitmap = remember(config.qrPayload, config.qrImageBase64) {
        when {
            config.qrPayload.isNotBlank() -> QrCodeHelper.generateQrBitmap(config.qrPayload, 320)
            config.qrImageBase64.isNotBlank() -> QrCodeHelper.decodeBase64Bitmap(config.qrImageBase64)
            else -> null
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        color = accentColor,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = method.label.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    if (config.hasQrConfigured()) {
                        Surface(
                            color = EmeraldContainer,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Verified,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "QR Siap",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldSuccess,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                if (config.hasQrConfigured()) {
                    IconButton(
                        onClick = onClearQr,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Hapus QR ${method.label}",
                            tint = RoseError,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = config.accountName,
                    onValueChange = { onUpdateConfig(config.copy(accountName = it.take(80))) },
                    label = { Text("Atas Nama") },
                    placeholder = { Text("Warung Anda") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = config.accountNumber,
                    onValueChange = { onUpdateConfig(config.copy(accountNumber = it.take(48))) },
                    label = { Text(if (method == PaymentMethod.SEABANK) "No. Rek" else "No. HP") },
                    placeholder = { Text("0812...") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
            }

            AnimatedVisibility(visible = isScanningThis) {
                CameraBarcodePreview(
                    height = 190.dp,
                    hintText = "Scan QR Code ${method.label} Anda",
                    formats = intArrayOf(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_ALL_FORMATS),
                    onBarcodeDetected = onQrScanned,
                )
            }

            if (qrBitmap != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(6.dp),
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Preview QR ${method.label}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (config.qrPayload.isNotBlank()) "QRIS / Kode QR Terdeteksi" else "Gambar QR Tersimpan",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = "Pelanggan tinggal scan QR ini saat pembayaran ${method.label}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onToggleScanQr,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (isScanningThis) Icons.Filled.Close else Icons.Filled.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isScanningThis) "Tutup Scan" else "Scan QR",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                OutlinedButton(
                    onClick = onPickGalleryQr,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Foto Galeri",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

fun paymentMethodColor(method: PaymentMethod): Color = when (method) {
    PaymentMethod.TUNAI -> CobaltBright
    PaymentMethod.DANA -> Color(0xFF118EEA)
    PaymentMethod.SEABANK -> Color(0xFFFF6A00)
    PaymentMethod.GOPAY -> Color(0xFF00AA13)
    PaymentMethod.SHOPEEPAY -> Color(0xFFEE4D2D)
}
