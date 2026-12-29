package com.example.ui.screens.finance

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.core.data.CashDepositChannel
import com.example.core.data.CashManualEntry
import com.example.core.model.BusinessDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.SecondaryTextSlate
import com.example.ui.theme.SuccessGreen
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CashDepositInvoiceDialog(
    entry: CashManualEntry,
    business: BusinessDto?,
    languageCode: String = "bn",
    cashBalanceAfter: Double? = null,
    onPreviewImage: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isBn = languageCode == "bn"
    val isCashIn = entry.kind == CashManualEntry.KIND_CASH_IN
    val channel = remember(entry.channel) { CashDepositChannel.fromKey(entry.channel) }
    val onTheme = if (PrimaryBlue.luminance() > 0.55f) Color(0xFF1C1917) else Color.White
    val accentColor = if (isCashIn) SuccessGreen else PrimaryBlue

    val invoiceNo = entry.invoiceNumber.ifBlank {
        val prefix = if (isCashIn) "CIN" else if (channel == CashDepositChannel.BANK) "BNK" else "DEP"
        "$prefix-${entry.entryDate.filter { it.isDigit() }.take(8)}"
    }

    val dateTimeLabel = remember(entry.entryDate, entry.createdAtMs, languageCode) {
        val datePretty = DateUtils.displayDatePretty(entry.entryDate, languageCode)
        if (entry.createdAtMs > 0L) {
            val sdf = SimpleDateFormat("hh:mm a", Locale.US)
            "$datePretty • ${sdf.format(Date(entry.createdAtMs))}"
        } else {
            datePretty
        }
    }

    val receiptModel: Any? = remember(entry.receiptLocalPath, entry.receiptRemoteUrl) {
        val local = entry.receiptLocalPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
        local ?: entry.receiptRemoteUrl?.takeIf { it.isNotBlank() }
    }

    val isHandChannel = !isCashIn && channel == CashDepositChannel.HAND
    val hasDisplayTxId = !isCashIn && !isHandChannel && entry.transactionId.isNotBlank()
    val invoiceTitle = when {
        isCashIn -> if (isBn) "ক্যাশ যোগ রশিদ" else "Cash In Receipt"
        channel == CashDepositChannel.BANK -> if (isBn) "ব্যাংক জমা ইনভয়েস" else "Bank Deposit Invoice"
        isHandChannel -> if (isBn) "হাতে হাতে জমার রশিদ" else "Hand Cash Receipt"
        else -> if (isBn) "${channel.labelBn} জমা রশিদ" else "${channel.labelEn} Deposit Slip"
    }

    val shareText = remember(entry, business, invoiceNo, isBn) {
        buildString {
            appendLine(business?.name?.ifBlank { "HisabNexa" } ?: "HisabNexa")
            if (!business?.phone.isNullOrBlank()) appendLine(business!!.phone)
            appendLine("-------------------------")
            appendLine(invoiceTitle)
            appendLine("${if (isBn) "ইনভয়েস নং" else "Invoice No"}: $invoiceNo")
            appendLine("${if (isBn) "তারিখ" else "Date"}: $dateTimeLabel")
            if (!isCashIn) {
                appendLine("${if (isBn) "মাধ্যম" else "Channel"}: ${channel.label(isBn)}")
                if (entry.accountNameOrNumber.isNotBlank()) {
                    val recLbl = if (isHandChannel) {
                        if (isBn) "কার কাছে গেছে" else "Recipient"
                    } else {
                        if (isBn) "অ্যাকাউন্ট / নম্বর" else "Account"
                    }
                    appendLine("$recLbl: ${entry.accountNameOrNumber}")
                }
                if (hasDisplayTxId) {
                    appendLine("${if (isBn) "ট্রানজেকশন আইডি" else "Transaction ID"}: ${entry.transactionId}")
                }
            }
            appendLine("${if (isBn) "টাকার পরিমাণ" else "Amount"}: ${CurrencyFormatter.bdtLocalized(entry.amount, languageCode)}")
            if (cashBalanceAfter != null) {
                appendLine("${if (isBn) "অবশিষ্ট মেইন ক্যাশ" else "Remaining Cash"}: ${CurrencyFormatter.bdtLocalized(cashBalanceAfter, languageCode)}")
            }
            if (entry.note.isNotBlank()) {
                appendLine("${if (isBn) "নোট" else "Note"}: ${entry.note}")
            }
            if (!entry.receiptRemoteUrl.isNullOrBlank()) {
                appendLine("${if (isBn) "রশিদ লিংক" else "Receipt"}: ${entry.receiptRemoteUrl}")
            }
        }.trim()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Header Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(accentColor)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = business?.name?.ifBlank { "HisabNexa" } ?: "HisabNexa",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = (if (isCashIn) Color.White else onTheme).copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = invoiceTitle,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isCashIn) Color.White else onTheme
                        )
                        Text(
                            text = "${if (isBn) "ইনভয়েস নং" else "Invoice"}: $invoiceNo",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = (if (isCashIn) Color.White else onTheme).copy(alpha = 0.92f)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .testTag("cash_invoice_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = if (isBn) "বন্ধ" else "Close",
                            tint = if (isCashIn) Color.White else onTheme
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Big Amount Box
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = (if (isCashIn) SuccessGreen else ErrorRed).copy(alpha = 0.08f),
                        border = BorderStroke(
                            1.dp,
                            (if (isCashIn) SuccessGreen else ErrorRed).copy(alpha = 0.28f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (isCashIn) {
                                    if (isBn) "মেইন ক্যাশে যোগ হয়েছে" else "Added to Main Cash"
                                } else {
                                    if (isBn) "মেইন ক্যাশ থেকে কেটে জমা হয়েছে" else "Deducted from Cash & Deposited"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isCashIn) SuccessGreen else ErrorRed,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "${if (isCashIn) "+" else "−"}${CurrencyFormatter.bdtLocalized(entry.amount, languageCode)}",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isCashIn) SuccessGreen else ErrorRed
                            )
                            if (cashBalanceAfter != null) {
                                Text(
                                    text = if (isBn) {
                                        "অবশিষ্ট মেইন ক্যাশ: ${CurrencyFormatter.bdtLocalized(cashBalanceAfter, languageCode)}"
                                    } else {
                                        "Remaining Main Cash: ${CurrencyFormatter.bdtLocalized(cashBalanceAfter, languageCode)}"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Key Details Table
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            CashInvoiceDetailRow(
                                label = if (isBn) "তারিখ ও সময়" else "Date & Time",
                                value = dateTimeLabel
                            )
                            if (isCashIn) {
                                CashInvoiceDetailRow(
                                    label = if (isBn) "জমার ধরন" else "Type",
                                    value = if (isBn) "হাতে হাতে ক্যাশ যোগ" else "Cash In (Hand)"
                                )
                            } else {
                                CashInvoiceDetailRow(
                                    label = if (isBn) "জমার মাধ্যম" else "Channel",
                                    value = if (isHandChannel) {
                                        if (isBn) "হাতে হাতে" else "In Hand"
                                    } else {
                                        channel.label(isBn)
                                    }
                                )
                                if (entry.accountNameOrNumber.isNotBlank()) {
                                    val accLabel = when (channel) {
                                        CashDepositChannel.BANK -> if (isBn) "ব্যাংক / অ্যাকাউন্ট" else "Bank / Account"
                                        CashDepositChannel.BKASH,
                                        CashDepositChannel.NAGAD,
                                        CashDepositChannel.ROCKET -> if (isBn) "নম্বর" else "Number"
                                        CashDepositChannel.HAND -> if (isBn) "কার কাছে দেওয়া হয়েছে" else "Given To"
                                        else -> if (isBn) "প্রাপক / বিবরণ" else "Recipient"
                                    }
                                    CashInvoiceDetailRow(label = accLabel, value = entry.accountNameOrNumber)
                                }
                                if (hasDisplayTxId) {
                                    CashInvoiceDetailRow(
                                        label = if (isBn) "ট্রানজেকশন আইডি" else "Transaction ID",
                                        value = entry.transactionId
                                    )
                                }
                            }
                            if (entry.note.isNotBlank()) {
                                CashInvoiceDetailRow(
                                    label = if (isBn) "কারণ / বিবরণ" else "Reason / Note",
                                    value = entry.note
                                )
                            } else {
                                CashInvoiceDetailRow(
                                    label = if (isBn) "কারণ / বিবরণ" else "Reason / Note",
                                    value = when {
                                        isCashIn -> if (isBn) "মেইন ক্যাশে সরাসরি জমা" else "Added directly to cash"
                                        isHandChannel -> if (isBn) "হাতে হাতে ক্যাশ জমা" else "Hand cash deposit"
                                        else -> if (isBn) "${channel.labelBn} জমা" else "${channel.labelEn} deposit"
                                    }
                                )
                            }
                            if (!business?.phone.isNullOrBlank()) {
                                CashInvoiceDetailRow(
                                    label = if (isBn) "প্রতিষ্ঠানের ফোন" else "Shop Phone",
                                    value = business!!.phone
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isBn) "ওয়েব সিঙ্ক" else "Cloud Sync",
                                    fontSize = 11.5.sp,
                                    color = SecondaryTextSlate,
                                    fontWeight = FontWeight.Medium
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (entry.isSynced) Icons.Rounded.CloudDone else Icons.Rounded.CloudUpload,
                                        contentDescription = null,
                                        tint = if (entry.isSynced) SuccessGreen else SecondaryTextSlate,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (entry.isSynced) {
                                            if (isBn) "ওয়েব ও অ্যাপ সিঙ্কড" else "Synced with Web"
                                        } else {
                                            if (isBn) "সিঙ্ক হচ্ছে..." else "Syncing..."
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (entry.isSynced) SuccessGreen else SecondaryTextSlate
                                    )
                                }
                            }
                        }
                    }

                    // Attached Receipt / Bank Slip Photo (local file OR remote Supabase URL)
                    if (receiptModel != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isBn) "সংযুক্ত ব্যাংক স্লিপ / রশিদ" else "Attached Deposit Slip",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SecondaryTextSlate
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(150.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.05f))
                                    .clickable(onClick = onPreviewImage)
                            ) {
                                AsyncImage(
                                    model = receiptModel,
                                    contentDescription = if (isBn) "ব্যাংক স্লিপ ছবি" else "Bank deposit slip",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.OpenInFull,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (isBn) "বড় করে দেখুন" else "View",
                                            fontSize = 10.5.sp,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Action Buttons: Share + Close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "$invoiceTitle - $invoiceNo")
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, invoiceTitle))
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cash_invoice_share_btn")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "শেয়ার" else "Share",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = if (isCashIn) Color.White else onTheme
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cash_invoice_done_btn")
                        ) {
                            Text(
                                text = if (isBn) "ঠিক আছে" else "Done",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CashInvoiceDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = SecondaryTextSlate,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(end = 10.dp)
        )
        Text(
            text = value,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}
