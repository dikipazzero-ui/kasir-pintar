package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.PaymentMethod
import com.example.model.Product
import com.example.model.StoreSettings
import com.example.model.TransactionRecord
import com.example.model.UiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltBright
import com.example.ui.theme.CobaltContainer
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RoseContainer
import com.example.ui.theme.RoseError
import com.example.util.MonthlyAuditCalculator
import com.example.util.ProductAuditRow
import com.example.util.ReceiptPrinter
import com.example.util.formatRupiah

private enum class RiwayatViewMode {
    DAILY_HISTORY,
    MONTHLY_AUDIT,
}

private enum class AuditRowFilter(val label: String) {
    ALL("Semua"),
    SOLD_ONLY("Terjual"),
    LOW_STOCK("Stok <= 5"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RiwayatTab(
    transactionsState: UiState<List<TransactionRecord>>,
    productsState: UiState<List<Product>>,
    storeSettings: StoreSettings,
    todayDayKey: String,
    onTransactionClick: (TransactionRecord) -> Unit,
    onAuditStockClick: (Product) -> Unit,
    onClearHistoryConfirm: () -> Unit,
) {
    val context = LocalContext.current
    var showConfirmClear by remember { mutableStateOf(false) }
    var viewMode by remember { mutableStateOf(RiwayatViewMode.DAILY_HISTORY) }
    var selectedMonthKey by remember { mutableStateOf(MonthlyAuditCalculator.currentMonthKey()) }
    var rowFilter by remember { mutableStateOf(AuditRowFilter.ALL) }

    val transactions = (transactionsState as? UiState.Success)?.data.orEmpty()
    val products = (productsState as? UiState.Success)?.data.orEmpty()

    val todayTransactions = remember(transactions, todayDayKey) {
        transactions.filter { it.dayKey == todayDayKey }
    }
    val todayRevenue = remember(todayTransactions) {
        todayTransactions.sumOf { it.total }
    }

    val monthlyAudit = remember(selectedMonthKey, products, transactions) {
        MonthlyAuditCalculator.buildSummary(selectedMonthKey, products, transactions)
    }

    val filteredAuditRows = remember(monthlyAudit.stockRows, rowFilter) {
        when (rowFilter) {
            AuditRowFilter.ALL -> monthlyAudit.stockRows
            AuditRowFilter.SOLD_ONLY -> monthlyAudit.stockRows.filter { it.qtySold > 0L }
            AuditRowFilter.LOW_STOCK -> monthlyAudit.stockRows.filter { it.product != null && it.currentStock <= 5L }
        }
    }

    if (showConfirmClear) {
        AlertDialog(
            onDismissRequest = { showConfirmClear = false },
            title = { Text("Hapus Semua Riwayat?") },
            text = { Text("Semua struk transaksi akan dihapus permanen dari akun Anda.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmClear = false
                        onClearHistoryConfirm()
                    },
                ) {
                    Text("Hapus", color = RoseError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmClear = false }) {
                    Text("Batal")
                }
            },
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "mode_switcher") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            onClick = { viewMode = RiwayatViewMode.DAILY_HISTORY },
                            shape = RoundedCornerShape(12.dp),
                            color = if (viewMode == RiwayatViewMode.DAILY_HISTORY) CobaltBright else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tab_daily_history"),
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ReceiptLong,
                                    contentDescription = null,
                                    tint = if (viewMode == RiwayatViewMode.DAILY_HISTORY) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Struk Harian",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (viewMode == RiwayatViewMode.DAILY_HISTORY) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        Surface(
                            onClick = { viewMode = RiwayatViewMode.MONTHLY_AUDIT },
                            shape = RoundedCornerShape(12.dp),
                            color = if (viewMode == RiwayatViewMode.MONTHLY_AUDIT) CobaltBright else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tab_monthly_audit"),
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.TableChart,
                                    contentDescription = null,
                                    tint = if (viewMode == RiwayatViewMode.MONTHLY_AUDIT) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Rekap Bulanan",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (viewMode == RiwayatViewMode.MONTHLY_AUDIT) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            if (viewMode == RiwayatViewMode.DAILY_HISTORY) {
                item(key = "revenue_hero") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(CobaltBright, IndigoAccent),
                                ),
                            )
                            .padding(20.dp),
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Omzet Penjualan Hari Ini",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                                    contentDescription = "Omzet penjualan",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(22.dp),
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = formatRupiah(todayRevenue),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                            )

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = Color.White.copy(alpha = 0.2f))
                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Transaksi Hari Ini: ${todayTransactions.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.9f),
                                )
                                Text(
                                    text = "Total Semua: ${transactions.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.9f),
                                )
                            }
                        }
                    }
                }

                item(key = "history_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Riwayat Struk Transaksi",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (transactions.isNotEmpty()) {
                            TextButton(
                                onClick = { showConfirmClear = true },
                                modifier = Modifier.testTag("clear_history_button"),
                            ) {
                                Text(
                                    text = "Hapus Riwayat",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = RoseError,
                                )
                            }
                        }
                    }
                }

                when (transactionsState) {
                    is UiState.Loading -> {
                        item(key = "loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }

                    is UiState.Error -> {
                        item(key = "error") {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = transactionsState.message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    }

                    is UiState.Success -> {
                        if (transactions.isEmpty()) {
                            item(key = "empty") {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(32.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ReceiptLong,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(36.dp),
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = "Belum ada riwayat transaksi",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Transaksi yang selesai akan muncul di sini",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        } else {
                            items(transactions, key = { it.id }) { tx ->
                                TransactionHistoryCard(
                                    transaction = tx,
                                    onClick = { onTransactionClick(tx) },
                                )
                            }
                        }
                    }
                }
            } else {
                // Monthly Recap & End-of-Month Stock Audit
                item(key = "month_selector") {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            IconButton(
                                onClick = {
                                    selectedMonthKey = MonthlyAuditCalculator.shiftMonthKey(selectedMonthKey, -1)
                                },
                                modifier = Modifier.testTag("prev_month_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ChevronLeft,
                                    contentDescription = "Bulan sebelumnya",
                                )
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "REKAP BULANAN & AUDIT STOK",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CobaltBright,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = monthlyAudit.monthLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }

                            IconButton(
                                onClick = {
                                    selectedMonthKey = MonthlyAuditCalculator.shiftMonthKey(selectedMonthKey, 1)
                                },
                                modifier = Modifier.testTag("next_month_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Bulan berikutnya",
                                )
                            }
                        }
                    }
                }

                item(key = "monthly_omset_card") {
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
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.linearGradient(colors = listOf(CobaltBright, IndigoAccent)),
                                    )
                                    .padding(16.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Total Omset Uang (${monthlyAudit.monthLabel})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White.copy(alpha = 0.88f),
                                    )
                                    Text(
                                        text = formatRupiah(monthlyAudit.totalRevenue),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "${monthlyAudit.totalTransactions} Transaksi",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                        )
                                        Text(
                                            text = "${monthlyAudit.totalUnitsSold} Unit Terjual",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Cocokkan Uang Masuk per Kanal Pembayaran",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PaymentMethod.entries.forEach { method ->
                                    val amount = monthlyAudit.revenueByMethod[method] ?: 0L
                                    val count = monthlyAudit.transactionCountByMethod[method] ?: 0
                                    val accent = paymentMethodColor(method)
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Surface(
                                                    color = accent,
                                                    shape = RoundedCornerShape(6.dp),
                                                ) {
                                                    Text(
                                                        text = method.label.uppercase(),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    )
                                                }
                                                Text(
                                                    text = "$count trx",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Text(
                                                text = formatRupiah(amount),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        ReceiptPrinter.printMonthlyAudit(context, monthlyAudit, storeSettings)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CobaltBright,
                                        contentColor = Color.White,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("print_monthly_audit_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Print,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cetak Audit PDF", style = MaterialTheme.typography.labelMedium)
                                }

                                OutlinedButton(
                                    onClick = {
                                        ReceiptPrinter.shareMonthlyAuditText(context, monthlyAudit, storeSettings)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("share_monthly_audit_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Bagikan Rekap", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                item(key = "stock_audit_table_card") {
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
                            Column {
                                Text(
                                    text = "Tabel Stok & Stok Terjual",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Ketuk tombol Opname untuk menyesuaikan stok fisik akhir bulan",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                AuditRowFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = rowFilter == filter,
                                        onClick = { rowFilter = filter },
                                        label = { Text(filter.label) },
                                    )
                                }
                            }

                            if (filteredAuditRows.isEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Tidak ada data barang untuk filter ini.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(20.dp),
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .horizontalScroll(rememberScrollState()),
                                ) {
                                    // Table Header
                                    Row(
                                        modifier = Modifier
                                            .background(CobaltContainer)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Produk",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = CobaltBright,
                                            modifier = Modifier.width(155.dp),
                                        )
                                        Text(
                                            text = "Terjual",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = CobaltBright,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(64.dp),
                                        )
                                        Text(
                                            text = "Omset",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = CobaltBright,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(102.dp),
                                        )
                                        Text(
                                            text = "Stok Sisa",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = CobaltBright,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(74.dp),
                                        )
                                        Text(
                                            text = "Audit",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = CobaltBright,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.width(86.dp),
                                        )
                                    }

                                    filteredAuditRows.forEachIndexed { idx, row ->
                                        AuditTableRowItem(
                                            row = row,
                                            striped = idx % 2 == 1,
                                            onOpnameClick = {
                                                row.product?.let { onAuditStockClick(it) }
                                            },
                                        )
                                    }

                                    // Footer Totals Row
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                    Row(
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "TOTAL (${filteredAuditRows.size} item)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.width(155.dp),
                                        )
                                        Text(
                                            text = "${filteredAuditRows.sumOf { it.qtySold }}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(64.dp),
                                        )
                                        Text(
                                            text = formatRupiah(filteredAuditRows.sumOf { it.salesRevenue }),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = CobaltBright,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(102.dp),
                                        )
                                        Text(
                                            text = "${filteredAuditRows.sumOf { it.currentStock }}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(74.dp),
                                        )
                                        Spacer(modifier = Modifier.width(86.dp))
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = EmeraldContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Nilai Aset Sisa Stok (${monthlyAudit.totalRemainingStock} pcs)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EmeraldSuccess,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = formatRupiah(monthlyAudit.totalStockAssetValue),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = EmeraldSuccess,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditTableRowItem(
    row: ProductAuditRow,
    striped: Boolean,
    onOpnameClick: () -> Unit,
) {
    val stockBg = when {
        row.currentStock <= 0L -> RoseContainer
        row.currentStock <= 5L -> AmberContainer
        else -> EmeraldContainer
    }
    val stockColor = when {
        row.currentStock <= 0L -> RoseError
        row.currentStock <= 5L -> AmberWarning
        else -> EmeraldSuccess
    }

    Row(
        modifier = Modifier
            .background(
                if (striped) {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                } else {
                    MaterialTheme.colorScheme.surface
                },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.width(155.dp)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (row.barcode.isNotBlank()) row.barcode else row.category,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Text(
            text = "${row.qtySold}",
            style = MaterialTheme.typography.bodySmall,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.width(64.dp),
        )

        Text(
            text = formatRupiah(row.salesRevenue),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = JetBrainsMonoFontFamily,
            textAlign = TextAlign.End,
            modifier = Modifier.width(102.dp),
        )

        Box(
            modifier = Modifier.width(74.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Surface(
                color = stockBg,
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(
                    text = "${row.currentStock}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    color = stockColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        Box(
            modifier = Modifier.width(86.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (row.product != null) {
                Surface(
                    onClick = onOpnameClick,
                    shape = RoundedCornerShape(8.dp),
                    color = CobaltContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EditNote,
                            contentDescription = "Audit stok ${row.name}",
                            tint = CobaltBright,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Opname",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = CobaltBright,
                        )
                    }
                }
            } else {
                Text(
                    text = "Arsip",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TransactionHistoryCard(
    transaction: TransactionRecord,
    onClick: () -> Unit,
) {
    val summary = remember(transaction.items) {
        transaction.items.joinToString(", ") { "${it.qty}x ${it.name}" }
    }
    val method = PaymentMethod.fromRaw(transaction.paymentMethod)
    val channelLabel = transaction.paymentChannelLabel.ifBlank { method.label }
    val channelColor = paymentMethodColor(method)

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_tx_${transaction.id}"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "#${transaction.receiptCode}",
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = CobaltBright,
                    )
                    Surface(
                        color = channelColor,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = channelLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = transaction.dateFormatted,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                )
                Text(
                    text = formatRupiah(transaction.total),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            if (transaction.paymentAccountInfo.isNotBlank() && method != PaymentMethod.TUNAI) {
                Text(
                    text = "Dana masuk: $channelLabel (${transaction.paymentAccountInfo})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
