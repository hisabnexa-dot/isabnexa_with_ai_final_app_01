package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.ExpenseDto
import com.example.core.model.InvoiceDto
import com.example.core.model.NotificationDto
import com.example.core.model.StockEntryVoucherDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.ExpenseDisplayHelper
import com.example.ui.theme.*

@Immutable
data class ActivityAlertItem(
    val id: String,
    val type: String, // "sale", "product", "stock", "expense"
    val source: String, // "web", "app"
    val title: String,
    val subtitle: String,
    val amountText: String = "",
    val timestampIso: String? = null,
    val isRead: Boolean = false,
    val invoice: InvoiceDto? = null,
    val stockVoucher: StockEntryVoucherDto? = null,
    val expense: ExpenseDto? = null
)

object NotificationBnHelper {
    private val invoiceNoRegex = Regex("(INV-[A-Za-z0-9-]+)", RegexOption.IGNORE_CASE)
    private val purchaseNoRegex = Regex("(PUR-[A-Za-z0-9-]+)", RegexOption.IGNORE_CASE)
    private val bdtAmountRegex = Regex("BDT\\s*([0-9,]+(?:\\.[0-9]+)?)", RegexOption.IGNORE_CASE)
    private val lowStockRegex = Regex("^(.+?)\\s+stock is low\\s*\\(([^)]+)\\)\\.?$", RegexOption.IGNORE_CASE)
    private val custPaidRegex = Regex("^(.+?)\\s+paid\\s+BDT\\s*([0-9,]+(?:\\.[0-9]+)?)$", RegexOption.IGNORE_CASE)
    private val supPaidRegex = Regex("^Paid\\s+BDT\\s*([0-9,]+(?:\\.[0-9]+)?)\\s+to\\s+(.+)$", RegexOption.IGNORE_CASE)

    fun filterUsefulServerNotifications(
        serverNotifications: List<NotificationDto>,
        alerts: List<ActivityAlertItem>
    ): List<NotificationDto> {
        val alertInvNos = alerts.mapNotNull { it.invoice?.invoiceNumber?.trim()?.lowercase() }
            .filter { it.isNotBlank() }
            .toSet()
        val hasApprovedSub = serverNotifications.any { it.type.equals("subscription_approved", true) }
        val alertStockTitles = alerts.filter { it.type == "stock" || it.type == "product" }
            .map { it.title.lowercase() }

        return serverNotifications.filter { notice ->
            val type = notice.type.trim().lowercase()
            val title = notice.title.trim()
            val msg = notice.message.trim()
            if (title.isBlank() && msg.isBlank()) return@filter false
            // Hide obsolete pending subscription notice once approved
            if (type == "subscription_pending" && hasApprovedSub) return@filter false
            // Skip duplicate sale notification if already shown as a rich Bengali activity alert
            if (type == "new_sale") {
                val invNo = invoiceNoRegex.find("$title $msg")?.groupValues?.getOrNull(1)?.lowercase()
                if (invNo != null && invNo in alertInvNos) return@filter false
            }
            // Skip noisy edit-restock or duplicate purchase notifications
            if (type == "new_purchase") {
                if (msg.contains("PUR-ED-", ignoreCase = true) || title.contains("PUR-ED-", ignoreCase = true)) {
                    return@filter false
                }
                val purNo = purchaseNoRegex.find("$title $msg")?.groupValues?.getOrNull(1)?.lowercase()
                if (purNo != null && alertStockTitles.any { it.contains(purNo) }) return@filter false
            }
            true
        }
    }

    fun localizeTitle(notice: NotificationDto): String {
        val raw = notice.title.trim()
        val type = notice.type.trim().lowercase()
        val rawLow = raw.lowercase()
        return when {
            raw.any { it in '\u0980'..'\u09FF' } -> raw
            type == "new_sale" || rawLow == "new sale completed" || rawLow == "new sale" -> "নতুন বিক্রি সম্পন্ন"
            type == "new_purchase" || rawLow == "new purchase recorded" || rawLow == "new purchase" -> "নতুন পণ্য ক্রয়"
            type == "low_stock" || rawLow == "low stock alert" -> "স্টক কমে গেছে"
            type == "customer_payment" && rawLow.contains("settled") -> "বাকি টাকা আদায় হয়েছে"
            type == "customer_payment" || rawLow == "customer payment received" -> "ক্রেতার পেমেন্ট পাওয়া গেছে"
            type == "supplier_payment" || rawLow == "supplier payment sent" -> "সাপ্লায়ার পেমেন্ট সম্পন্ন"
            type == "subscription_pending" || rawLow == "subscription pending" -> "সাবস্ক্রিপশন অপেক্ষমাণ"
            type == "subscription_approved" || rawLow == "subscription approved" -> "সাবস্ক্রিপশন চালু হয়েছে"
            type == "subscription_rejected" || rawLow == "subscription rejected" -> "সাবস্ক্রিপশন বাতিল হয়েছে"
            type == "admin_notice" && (raw.isBlank() || rawLow == "admin notice") -> "অ্যাডমিন নোটিস"
            raw.isBlank() -> "নোটিশ"
            else -> raw
        }
    }

    fun localizeMessage(notice: NotificationDto): String {
        val raw = notice.message.trim()
        if (raw.isBlank() || raw.any { it in '\u0980'..'\u09FF' }) return raw
        val type = notice.type.trim().lowercase()
        val rawLow = raw.lowercase()

        if (type == "new_sale" || rawLow.startsWith("invoice ")) {
            val invNo = invoiceNoRegex.find(raw)?.groupValues?.getOrNull(1).orEmpty()
            val amt = bdtAmountRegex.find(raw)?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull()
            val amtStr = amt?.let { CurrencyFormatter.bdtLocalized(it, "bn") }.orEmpty()
            if (invNo.isNotBlank() && amtStr.isNotBlank()) return "ইনভয়েস $invNo • মোট $amtStr বিক্রি হয়েছে।"
            if (amtStr.isNotBlank()) return "মোট $amtStr বিক্রি সম্পন্ন হয়েছে।"
        }
        if (type == "new_purchase" || rawLow.startsWith("purchase ")) {
            val purNo = purchaseNoRegex.find(raw)?.groupValues?.getOrNull(1).orEmpty()
            val amt = bdtAmountRegex.find(raw)?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull()
            val amtStr = amt?.let { CurrencyFormatter.bdtLocalized(it, "bn") }.orEmpty()
            if (purNo.isNotBlank() && amtStr.isNotBlank()) return "ক্রয় ভাউচার $purNo • মোট $amtStr এন্ট্রি হয়েছে।"
            if (amtStr.isNotBlank()) return "মোট $amtStr পণ্য ক্রয় হয়েছে।"
        }
        lowStockRegex.find(raw)?.let { m ->
            val prodName = m.groupValues[1].trim()
            val leftPart = m.groupValues[2].trim().replace("left", "বাকি", ignoreCase = true)
            return "$prodName এর স্টক কমে গেছে ($leftPart)।"
        }
        custPaidRegex.find(raw)?.let { m ->
            val name = m.groupValues[1].trim().ifBlank { "ক্রেতা" }
            val amt = m.groupValues[2].replace(",", "").toDoubleOrNull()
            val amtStr = amt?.let { CurrencyFormatter.bdtLocalized(it, "bn") } ?: "৳${m.groupValues[2]}"
            return "$name $amtStr পরিশোধ করেছেন।"
        }
        supPaidRegex.find(raw)?.let { m ->
            val amt = m.groupValues[1].replace(",", "").toDoubleOrNull()
            val amtStr = amt?.let { CurrencyFormatter.bdtLocalized(it, "bn") } ?: "৳${m.groupValues[1]}"
            val name = m.groupValues[2].trim().ifBlank { "সাপ্লায়ার" }
            return "$name কে $amtStr পরিশোধ করা হয়েছে।"
        }
        if (type == "subscription_pending" || rawLow.contains("12-month activation")) {
            return "আপনার হিসাবনেক্সা প্রোফাইল তৈরি হয়েছে। চালু করতে সাবস্ক্রিপশন পেমেন্ট সম্পন্ন করুন।"
        }
        if (type == "subscription_approved" || rawLow.contains("subscription is now active")) {
            return "আপনার হিসাবনেক্সা সাবস্ক্রিপশন এখন চালু হয়েছে!"
        }
        if (type == "subscription_rejected" || rawLow.contains("payment verification failed")) {
            return "পেমেন্ট যাচাই সফল হয়নি। অনুগ্রহ করে সঠিক ট্রানজেকশন আইডি দিন।"
        }
        return raw
    }
}

@Composable
fun NotificationBellButton(
    unreadCount: Int,
    onClick: () -> Unit,
    contentDescription: String,
    containerColor: Color = Color.White,
    iconTint: Color = RoyalBlue,
    languageCode: String = "en",
    testTag: String = "topbar_notifications_btn",
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clickable(
                interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = androidx.compose.material3.ripple(bounded = false, radius = 24.dp),
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (unreadCount > 0) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(19.dp)
            )
        }
        if (unreadCount > 0) {
            val rawBadge = if (unreadCount > 99) "99+" else unreadCount.toString()
            val badgeText = DateUtils.localizeDigits(rawBadge, languageCode)
            val isCompactCount = rawBadge.length <= 2
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 2.dp)
                    .defaultMinSize(minWidth = 19.dp, minHeight = 19.dp)
                    .background(ErrorRed, if (isCompactCount) CircleShape else RoundedCornerShape(50))
                    .border(1.5.dp, containerColor, if (isCompactCount) CircleShape else RoundedCornerShape(50))
                    .padding(horizontal = if (isCompactCount) 4.dp else 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    color = Color.White,
                    style = TextStyle(
                        fontSize = 9.5.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible
                )
            }
        }
    }
}

@Composable
fun ActivityNotificationsDialog(
    alerts: List<ActivityAlertItem>,
    serverNotifications: List<NotificationDto>,
    languageCode: String,
    onOpenInvoice: (InvoiceDto) -> Unit,
    onOpenStockVoucher: (StockEntryVoucherDto) -> Unit,
    onOpenExpense: (ExpenseDto, String) -> Unit = { _, _ -> },
    onOpenServerNotice: (NotificationDto) -> Unit = {},
    onMarkServerNotificationRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = true
    val filteredServerNotifications = NotificationBnHelper.filterUsefulServerNotifications(serverNotifications, alerts)
    val totalCount = alerts.size + filteredServerNotifications.size

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .testTag("notifications_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Full-width theme-colored top header bar
                Surface(
                    color = PrimaryBlue,
                    contentColor = Color.White,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("close_notifications_dialog")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = if (isBn) "ফিরে যান" else "Back",
                                    tint = Color.White
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "নোটিফিকেশন ও আপডেট" else "Notifications & Updates",
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isBn) {
                                        "মোট ${DateUtils.localizeDigits(totalCount.toString(), languageCode)}টি আপডেট • দেখতে ট্যাপ করুন"
                                    } else {
                                        "$totalCount total updates • Tap to view details"
                                    },
                                    color = Color.White.copy(alpha = 0.88f),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (totalCount > 0) {
                            TextButton(
                                onClick = onMarkAllRead,
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isBn) "সব পড়া" else "Read all",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                if (totalCount == 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(PrimaryBlue.copy(alpha = 0.10f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsNone,
                                    contentDescription = null,
                                    tint = PrimaryBlue.copy(alpha = 0.7f),
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                            Text(
                                text = if (isBn) "কোনো নতুন আপডেট নেই" else "No new notifications yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isBn) "ওয়েব বা অ্যাপে বিক্রি, ইনভয়েস, স্টক বা খরচ যোগ ও আপডেট হলে এখানে সাথে সাথে দেখা যাবে।"
                                else "New sales, invoices, stock entries, or expenses from web and app will appear here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        if (alerts.isNotEmpty()) {
                            item(key = "header_activity") {
                                Text(
                                    text = if (isBn) "বিক্রি, স্টক ও খরচের আপডেট" else "Sales, Stock & Expense Activity",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            items(alerts, key = { "alert_${it.id}" }) { item ->
                                ActivityAlertRow(
                                    item = item,
                                    isBn = isBn,
                                    onClick = {
                                        when {
                                            item.invoice != null -> {
                                                onDismiss()
                                                onOpenInvoice(item.invoice)
                                            }
                                            item.stockVoucher != null -> {
                                                onDismiss()
                                                onOpenStockVoucher(item.stockVoucher)
                                            }
                                            item.expense != null -> {
                                                onDismiss()
                                                onOpenExpense(item.expense, item.source)
                                            }
                                            else -> {
                                                onDismiss()
                                                onOpenServerNotice(
                                                    NotificationDto(
                                                        id = item.id,
                                                        businessId = "",
                                                        type = item.type,
                                                        title = item.title,
                                                        message = listOf(item.subtitle, item.amountText)
                                                            .filter { it.isNotBlank() }
                                                            .joinToString("\n"),
                                                        isRead = true,
                                                        createdAt = item.timestampIso
                                                    )
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        if (filteredServerNotifications.isNotEmpty()) {
                            item(key = "header_server") {
                                Text(
                                    text = "জরুরি নোটিশ ও বার্তা",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = if (alerts.isNotEmpty()) 8.dp else 2.dp, bottom = 2.dp)
                                )
                            }
                            items(filteredServerNotifications, key = { "srv_${it.id}" }) { notice ->
                                ServerNoticeRow(
                                    notice = notice,
                                    isBn = isBn,
                                    onClick = {
                                        if (!notice.isRead) onMarkServerNotificationRead(notice.id)
                                        onDismiss()
                                        onOpenServerNotice(notice)
                                    }
                                )
                            }
                        }
                    }
                }

                // Bottom bar safe area padding
                HorizontalDivider(color = BorderLight)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onMarkAllRead,
                        enabled = totalCount > 0,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "সব পড়া হয়েছে" else "Mark all read",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (isBn) "বন্ধ করুন" else "Close",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityAlertRow(
    item: ActivityAlertItem,
    isBn: Boolean,
    onClick: () -> Unit
) {
    val (icon, tint) = when (item.type) {
        "sale" -> Icons.Rounded.ReceiptLong to PrimaryBlue
        "product" -> Icons.Rounded.AddBox to SuccessGreen
        "stock" -> Icons.Rounded.Inventory2 to Color(0xFF047857)
        "expense" -> Icons.Rounded.MoneyOff to ErrorRed
        else -> Icons.Rounded.Notifications to PrimaryBlue
    }
    val sourceLabel = when (item.source.lowercase()) {
        "web" -> if (isBn) "ওয়েব" else "WEB"
        else -> if (isBn) "অ্যাপ" else "APP"
    }
    val sourceColor = if (item.source.equals("web", true)) SuccessGreen else PrimaryBlue
    val actionHint = when {
        item.invoice != null -> if (isBn) "ইনভয়েস ও প্রিন্ট ›" else "Invoice & Print ›"
        item.stockVoucher != null -> if (isBn) "ভাউচার ও প্রিন্ট ›" else "Voucher & Print ›"
        item.expense != null -> if (isBn) "বিস্তারিত ›" else "Details ›"
        else -> if (isBn) "দেখুন ›" else "Open ›"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (!item.isRead) tint.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (!item.isRead) tint.copy(alpha = 0.38f) else BorderLight),
        shadowElevation = if (!item.isRead) 1.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("activity_alert_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = sourceColor
                    ) {
                        Text(
                            text = sourceLabel,
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = DateUtils.shortDateTime(item.timestampIso),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                    )
                    Text(
                        text = actionHint,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = tint
                    )
                }
            }
            if (item.amountText.isNotBlank()) {
                Text(
                    text = item.amountText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = tint
                )
            }
        }
    }
}

@Composable
private fun ServerNoticeRow(
    notice: NotificationDto,
    isBn: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (!notice.isRead) PrimaryBlue.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (!notice.isRead) PrimaryBlue.copy(alpha = 0.30f) else BorderLight),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(PrimaryBlue.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Campaign, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(19.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val bnTitle = NotificationBnHelper.localizeTitle(notice)
                val bnMsg = NotificationBnHelper.localizeMessage(notice)
                Text(
                    text = bnTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (bnMsg.isNotBlank()) {
                    Text(
                        text = bnMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = DateUtils.shortDateTime(notice.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                    )
                    Text(
                        text = if (isBn) "বিস্তারিত ›" else "Open ›",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                }
            }
        }
    }
}

@Composable
fun ExpenseDetailPopupDialog(
    expense: ExpenseDto,
    source: String,
    languageCode: String,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val parsed = ExpenseDisplayHelper.parse(expense.category, expense.description)
    val sourceLabel = if (source.equals("web", true)) {
        if (isBn) "ওয়েব" else "WEB"
    } else {
        if (isBn) "অ্যাপ" else "APP"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(ErrorRed.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.MoneyOff, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(24.dp))
            }
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (isBn) "খরচের বিস্তারিত" else "Expense Details",
                    fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = CurrencyFormatter.bdtLocalized(expense.amount, languageCode),
                    color = ErrorRed,
                    fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.headlineSmall
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailInfoRow(label = if (isBn) "উৎস" else "Source", value = sourceLabel)
                DetailInfoRow(
                    label = if (isBn) "তারিখ" else "Date",
                    value = DateUtils.displayDate(expense.expenseDate.ifBlank { DateUtils.localDateKey(expense.createdAt) }, languageCode)
                )
                DetailInfoRow(
                    label = if (isBn) "ক্যাটাগরি" else "Category",
                    value = expense.category.ifBlank { "-" }
                )
                if (parsed.name.isNotBlank() && parsed.name != "-") {
                    DetailInfoRow(label = if (isBn) "খরচের নাম" else "Expense Name", value = parsed.name)
                }
                if (expense.paymentMethod.isNotBlank()) {
                    DetailInfoRow(label = if (isBn) "পেমেন্ট মাধ্যম" else "Payment Method", value = expense.paymentMethod.uppercase())
                }
                val detailText = parsed.detail.ifBlank { if (parsed.name != expense.description) expense.description else "" }
                if (detailText.isNotBlank()) {
                    DetailInfoRow(label = if (isBn) "বিবরণ" else "Description", value = detailText)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "বন্ধ করুন" else "Close", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun ServerNoticeDetailDialog(
    notice: NotificationDto,
    linkedInvoice: InvoiceDto?,
    languageCode: String,
    onOpenLinkedInvoice: (InvoiceDto) -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(PrimaryBlue.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Notifications, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(24.dp))
            }
        },
        title = {
            Text(
                text = NotificationBnHelper.localizeTitle(notice),
                fontWeight = FontWeight.ExtraBold,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val bnMsg = NotificationBnHelper.localizeMessage(notice)
                if (bnMsg.isNotBlank()) {
                    Text(
                        text = bnMsg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (!notice.createdAt.isNullOrBlank()) {
                    Text(
                        text = DateUtils.shortDateTime(notice.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        dismissButton = if (linkedInvoice != null) {
            {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenLinkedInvoice(linkedInvoice)
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isBn) "ইনভয়েস দেখুন" else "Open Invoice", fontWeight = FontWeight.Bold)
                }
            }
        } else null,
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "বন্ধ করুন" else "Close", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 10.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}
