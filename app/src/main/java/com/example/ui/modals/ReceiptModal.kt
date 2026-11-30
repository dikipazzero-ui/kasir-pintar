package com.example.ui.modals

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.PaymentMethod
import com.example.model.StoreSettings
import com.example.model.TransactionRecord
import com.example.model.WatermarkStyle
import com.example.ui.screens.paymentMethodColor
import com.example.ui.theme.CobaltBright
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SlateDark
import com.example.util.ReceiptPrinter
import com.example.util.formatRupiah

@Composable
fun ReceiptModal(
    transaction: TransactionRecord,
    storeSettings: StoreSettings,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val resolvedStoreName = storeSettings.storeName.ifBlank { stringResource(R.string.store_name) }
    val resolvedAddress = storeSettings.storeAddress.ifBlank { stringResource(R.string.store_address) }
    val resolvedWhatsapp = storeSettings.storeWhatsapp.trim()
    val paymentMethod = PaymentMethod.fromRaw(transaction.paymentMethod)
    val channelLabel = transaction.paymentChannelLabel.ifBlank { paymentMethod.label }
    val channelColor = paymentMethodColor(paymentMethod)
    val watermarkStyle = storeSettings.resolvedWatermarkStyle()
    val watermarkLabel = storeSettings.watermarkBankLabel.ifBlank { StoreSettings.DEFAULT_WATERMARK_LABEL }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = channelColor,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = "Dana Masuk: $channelLabel",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }

                    IconButton(
                        onClick = { ReceiptPrinter.shareReceiptText(context, transaction, storeSettings) },
                        modifier = Modifier.testTag("share_receipt_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Bagikan struk",
                        )
                    }
                }

                // Receipt paper surface with bank-mutation watermark
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .drawReceiptWatermark(
                                style = watermarkStyle,
                                bankLabel = watermarkLabel,
                                storeName = resolvedStoreName,
                                receiptCode = transaction.receiptCode,
                                channelLabel = channelLabel,
                                inkColor = CobaltBright,
                                stampColor = EmeraldSuccess,
                            )
                            .padding(16.dp),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // Store Header
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = resolvedStoreName,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    textAlign = TextAlign.Center,
                                )
                                if (resolvedAddress.isNotBlank()) {
                                    Text(
                                        text = resolvedAddress,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                if (resolvedWhatsapp.isNotBlank()) {
                                    Text(
                                        text = "WA: $resolvedWhatsapp",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        color = CobaltBright,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = transaction.dateFormatted,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "No: #${transaction.receiptCode}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Line Items
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                transaction.items.forEach { item ->
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = item.name,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = "${item.qty} x ${formatRupiah(item.price)}",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = formatRupiah(item.qty * item.price),
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 12.sp,
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Totals & Payment Channel
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                ReceiptLine("Subtotal", formatRupiah(transaction.subtotal))
                                if (transaction.discount > 0L) {
                                    ReceiptLine("Diskon", "-${formatRupiah(transaction.discount)}", muted = true)
                                }
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "TOTAL",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                    )
                                    Text(
                                        text = formatRupiah(transaction.total),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                    )
                                }
                                ReceiptLine("Dana Masuk Lewat", channelLabel, bold = true)
                                if (transaction.paymentAccountInfo.isNotBlank() && paymentMethod != PaymentMethod.TUNAI) {
                                    ReceiptLine("Tujuan Akun", transaction.paymentAccountInfo, muted = true)
                                }
                                if (paymentMethod == PaymentMethod.TUNAI) {
                                    ReceiptLine("Tunai", formatRupiah(transaction.cash))
                                    ReceiptLine("Kembali", formatRupiah(transaction.change), bold = true)
                                } else {
                                    ReceiptLine("Nominal Masuk", formatRupiah(transaction.total), bold = true)
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "Terima kasih atas kunjungan Anda!",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = "Barang yang sudah dibeli tidak dapat ditukar.",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { ReceiptPrinter.printReceipt(context, transaction, storeSettings) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SlateDark,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("print_receipt_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Print,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cetak Struk", style = MaterialTheme.typography.labelLarge)
                    }

                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CobaltBright,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("new_transaction_button"),
                    ) {
                        Text("Transaksi Baru", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

private fun Modifier.drawReceiptWatermark(
    style: WatermarkStyle,
    bankLabel: String,
    storeName: String,
    receiptCode: String,
    channelLabel: String,
    inkColor: Color,
    stampColor: Color,
): Modifier = if (style == WatermarkStyle.NONE) {
    this
} else {
    drawBehind {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val width = size.width
            val height = size.height

            if (style == WatermarkStyle.BANK_MUTATION || style == WatermarkStyle.BANK_AND_STAMP) {
                val patternText = "${bankLabel.uppercase()}  •  ${storeName.uppercase().take(18)}  •  #$receiptCode"
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = inkColor.copy(alpha = 0.085f).toArgb()
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    textSize = 26f
                }

                native.save()
                native.rotate(-26f, width / 2f, height / 2f)
                val stepY = 115f
                val stepX = textPaint.measureText(patternText) + 48f
                var row = -1
                var y = -height * 0.4f
                while (y < height * 1.4f) {
                    val xOffset = if (row % 2 == 0) 0f else -stepX / 2f
                    var x = -width * 0.6f + xOffset
                    while (x < width * 1.6f) {
                        native.drawText(patternText, x, y, textPaint)
                        x += stepX
                    }
                    y += stepY
                    row++
                }
                native.restore()
            }

            if (style == WatermarkStyle.STAMP_LUNAS || style == WatermarkStyle.BANK_AND_STAMP) {
                val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = stampColor.copy(alpha = 0.17f).toArgb()
                    this.style = Paint.Style.STROKE
                    strokeWidth = 4f
                }
                val innerStampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = stampColor.copy(alpha = 0.14f).toArgb()
                    this.style = Paint.Style.STROKE
                    strokeWidth = 1.8f
                }
                val stampTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = stampColor.copy(alpha = 0.22f).toArgb()
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    textSize = 36f
                    textAlign = Paint.Align.CENTER
                }
                val stampSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = stampColor.copy(alpha = 0.20f).toArgb()
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    textSize = 20f
                    textAlign = Paint.Align.CENTER
                }

                native.save()
                val cx = width * 0.68f
                val cy = height * 0.72f
                native.rotate(-14f, cx, cy)
                val outerRect = RectF(cx - 150f, cy - 52f, cx + 150f, cy + 52f)
                val innerRect = RectF(cx - 142f, cy - 44f, cx + 142f, cy + 44f)
                native.drawRoundRect(outerRect, 14f, 14f, stampPaint)
                native.drawRoundRect(innerRect, 10f, 10f, innerStampPaint)
                native.drawText("LUNAS • ${channelLabel.uppercase()}", cx, cy - 4f, stampTitlePaint)
                native.drawText("#$receiptCode", cx, cy + 28f, stampSubPaint)
                native.restore()
            }
        }
    }
}

@Composable
private fun ReceiptLine(
    label: String,
    value: String,
    bold: Boolean = false,
    muted: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontSize = 12.sp,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontSize = 12.sp,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}
