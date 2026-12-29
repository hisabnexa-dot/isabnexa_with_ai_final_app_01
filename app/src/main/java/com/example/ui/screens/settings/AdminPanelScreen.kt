package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.BusinessDto
import com.example.core.model.ProfileDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.L10n
import com.example.ui.components.ShopLogoImage
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel

@Composable
fun AdminPanelScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn",
    onLogout: () -> Unit = { vm.logout() }
) {
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    val userPrefs by vm.userPrefs.collectAsState()
    val palette = remember(userPrefs.isDarkMode) { AdminPalette(userPrefs.isDarkMode) }

    if (state.profile?.systemRole != "super_admin") {
        Box(
            modifier = Modifier.fillMaxSize().background(palette.bg).padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (isBn) "অ্যাক্সেস অনুমোদিত নয়: সুপার অ্যাডমিন প্রয়োজন।" else "Access denied: authorized Super Admin required.",
                    color = ErrorRed,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(onClick = onLogout) { Text(t.logout) }
            }
        }
        return
    }

    var adminTab by remember { mutableIntStateOf(0) } // 0=Dashboard/Clients, 1=Inbox, 2=Settings, 3=Logs
    var statusFilter by remember { mutableStateOf("all") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedBizId by remember { mutableStateOf<String?>(null) }
    var rejectTarget by remember { mutableStateOf<BusinessDto?>(null) }
    var noticeTarget by remember { mutableStateOf<Pair<BusinessDto?, ProfileDto?>?>(null) }
    var showBroadcastNotice by remember { mutableStateOf(false) }
    var resetPwdTarget by remember { mutableStateOf<Pair<BusinessDto, ProfileDto>?>(null) }
    var deleteTarget by remember { mutableStateOf<BusinessDto?>(null) }

    val businesses = state.adminBusinesses
    val profilesById = remember(state.adminProfiles) { state.adminProfiles.associateBy { it.id } }
    val pendingCount = businesses.count { it.subscriptionStatus == "pending" || it.subscriptionStatus == "processing" }
    val activeCount = businesses.count { it.subscriptionStatus == "active" }
    val blockedCount = businesses.count { it.subscriptionStatus == "suspended" }
    val rejectedCount = businesses.count { it.subscriptionStatus == "rejected" || it.subscriptionStatus == "expired" }
    val pendingReqCount = state.subscriptionRequests.count { it.status == "pending" || it.status == "processing" }
    val inboxCount = pendingReqCount + state.adminNotifications.count { it.type == "subscription_inquiry" && !it.isRead }
    val totalDataBytes = remember(state.adminClientMetrics) { state.adminClientMetrics.values.sumOf { it.estimatedBytes } }
    val defaultMonths = state.appSettings.subscriptionDurationMonths.coerceAtLeast(1)

    val filteredBusinesses = remember(businesses, statusFilter, searchQuery, profilesById) {
        val q = searchQuery.trim().lowercase()
        businesses.filter { biz ->
            val matchStatus = when (statusFilter) {
                "all" -> true
                "pending" -> biz.subscriptionStatus == "pending" || biz.subscriptionStatus == "processing"
                "active" -> biz.subscriptionStatus == "active"
                "blocked" -> biz.subscriptionStatus == "suspended"
                "rejected" -> biz.subscriptionStatus == "rejected" || biz.subscriptionStatus == "expired"
                else -> true
            }
            val owner = profilesById[biz.ownerId]
            val matchQuery = q.isBlank() ||
                biz.name.lowercase().contains(q) ||
                biz.phone.lowercase().contains(q) ||
                owner?.fullName?.lowercase()?.contains(q) == true ||
                owner?.mobileNumber?.lowercase()?.contains(q) == true ||
                owner?.email?.lowercase()?.contains(q) == true
            matchStatus && matchQuery
        }
    }

    val selectedBiz = remember(selectedBizId, businesses) {
        selectedBizId?.let { id -> businesses.firstOrNull { it.id == id } }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        // Compact Monochrome Tab Strip + Quick Actions
        Surface(
            color = palette.surface,
            border = BorderStroke(0.5.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "সুপার অ্যাডমিন কন্ট্রোল" else "Super Admin Console",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.ink
                        )
                        Text(
                            text = if (isBn) "মোট ডাটা: ${formatDataBytes(totalDataBytes)} • ${state.adminProfiles.size} ইউজার"
                            else "Storage: ${formatDataBytes(totalDataBytes)} • ${state.adminProfiles.size} users",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.inkMuted
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { vm.refreshSuperAdminData() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = palette.ink, modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { showBroadcastNotice = true }) {
                            Icon(Icons.Rounded.Campaign, contentDescription = "Notice", tint = ErrorRed, modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = onLogout,
                            modifier = Modifier.testTag("admin_panel_logout_button")
                        ) {
                            Icon(Icons.Rounded.Logout, contentDescription = t.logout, tint = palette.ink, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                // Monochrome Pill Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val tabs = listOf(
                        0 to (if (isBn) "ড্যাশবোর্ড" else "Dashboard"),
                        1 to (if (isBn) "ইনবক্স ($inboxCount)" else "Inbox ($inboxCount)"),
                        2 to (if (isBn) "সেটিংস" else "Settings"),
                        3 to (if (isBn) "লগ" else "Logs"),
                        4 to (if (isBn) "APK আপলোড" else "APK Upload")
                    )
                    tabs.forEach { (index, label) ->
                        val active = adminTab == index
                        Surface(
                            color = if (active) palette.pillBg else palette.surfaceAlt,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, if (active) palette.pillBg else palette.border),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { adminTab = index }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) palette.pillText else palette.ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.isBusy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = palette.ink,
                trackColor = palette.border
            )
        }

        when (adminTab) {
            0 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Centered Stat Divs Grid (Pending, Active, Blocked, Rejected, Inbox, Total)
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        AdminCenteredStatDiv(
                            icon = Icons.Rounded.HourglassTop,
                            label = if (isBn) "পেন্ডিং" else "Pending",
                            count = "$pendingCount",
                            accent = WarningAmber,
                            selected = statusFilter == "pending",
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            onClick = { statusFilter = if (statusFilter == "pending") "all" else "pending" }
                        )
                        AdminCenteredStatDiv(
                            icon = Icons.Rounded.Verified,
                            label = if (isBn) "অ্যাক্টিভ" else "Active",
                            count = "$activeCount",
                            accent = SuccessGreen,
                            selected = statusFilter == "active",
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            onClick = { statusFilter = if (statusFilter == "active") "all" else "active" }
                        )
                        AdminCenteredStatDiv(
                            icon = Icons.Rounded.Block,
                            label = if (isBn) "ব্লক" else "Blocked",
                            count = "$blockedCount",
                            accent = ErrorRed,
                            selected = statusFilter == "blocked",
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            onClick = { statusFilter = if (statusFilter == "blocked") "all" else "blocked" }
                        )
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        AdminCenteredStatDiv(
                            icon = Icons.Rounded.Cancel,
                            label = if (isBn) "রিজেক্ট" else "Rejected",
                            count = "$rejectedCount",
                            accent = ErrorRed,
                            selected = statusFilter == "rejected",
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            onClick = { statusFilter = if (statusFilter == "rejected") "all" else "rejected" }
                        )
                        AdminCenteredStatDiv(
                            icon = Icons.Rounded.Inbox,
                            label = if (isBn) "ইনবক্স" else "Inbox",
                            count = "$inboxCount",
                            accent = palette.ink,
                            selected = false,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            onClick = { adminTab = 1 }
                        )
                        AdminCenteredStatDiv(
                            icon = Icons.Rounded.Groups,
                            label = if (isBn) "মোট ক্লায়েন্ট" else "Clients",
                            count = "${businesses.size}",
                            accent = palette.ink,
                            selected = statusFilter == "all",
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            onClick = { statusFilter = "all" }
                        )
                    }
                }

                // Compact Search Bar
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.inkMuted) },
                        trailingIcon = if (searchQuery.isNotBlank()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, tint = palette.inkMuted)
                                }
                            }
                        } else null,
                        placeholder = {
                            Text(
                                if (isBn) "নাম, দোকান বা ফোন নাম্বার খুঁজুন..." else "Search shop, owner, phone...",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.inkMuted
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.ink,
                            unfocusedBorderColor = palette.border,
                            focusedContainerColor = palette.surface,
                            unfocusedContainerColor = palette.surface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "ক্লায়েন্ট তালিকা (${filteredBusinesses.size})" else "Clients (${filteredBusinesses.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.ink
                        )
                        if (statusFilter != "all") {
                            TextButton(onClick = { statusFilter = "all" }) {
                                Text(if (isBn) "সব দেখুন" else "Show All", color = palette.ink, fontSize = 12.sp)
                            }
                        }
                    }
                }

                if (filteredBusinesses.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = palette.surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Column(
                                modifier = Modifier.padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Storefront, contentDescription = null, tint = palette.inkMuted, modifier = Modifier.size(36.dp))
                                Text(
                                    if (isBn) "এই ক্যাটাগরিতে কোনো একাউন্ট পাওয়া যায়নি।" else "No accounts match this filter.",
                                    color = palette.inkMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                } else {
                    items(filteredBusinesses, key = { it.id }) { biz ->
                        val owner = profilesById[biz.ownerId]
                        val metrics = state.adminClientMetrics[biz.id]
                        AdminClientRowCard(
                            biz = biz,
                            owner = owner,
                            dataBytes = metrics?.estimatedBytes,
                            salesCount = metrics?.salesCount,
                            productsCount = metrics?.productsCount,
                            activeRecent = isRecentlyActive(metrics?.lastActiveAt ?: biz.createdAt),
                            defaultMonths = defaultMonths,
                            logoVersion = state.logoVersion,
                            palette = palette,
                            isBn = isBn,
                            onClick = { selectedBizId = biz.id },
                            onQuickApprove = {
                                vm.adminUpdateBusinessStatus(biz.id, "approve", durationMonths = defaultMonths)
                            },
                            onDelete = { deleteTarget = biz }
                        )
                    }
                }
            }

            1 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Button(
                        onClick = { showBroadcastNotice = true },
                        colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (isBn) "সব ইউজারকে নোটিস পপআপ পাঠান" else "Broadcast Red Notice Popup to All",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                item {
                    Text(
                        if (isBn) "সাবস্ক্রিপশন ও রিনিউয়াল অনুরোধ (${state.subscriptionRequests.size})"
                        else "Requests & Renewal Inquiries (${state.subscriptionRequests.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.ink
                    )
                }

                if (state.subscriptionRequests.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = palette.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Text(
                                text = if (isBn) "ইনবক্সে এখনো কোনো অনুরোধ নেই।" else "Inbox is empty.",
                                color = palette.inkMuted,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(state.subscriptionRequests, key = { it.id }) { req ->
                        val biz = businesses.firstOrNull { it.id == req.businessId }
                        Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (biz != null) selectedBizId = biz.id
                            }
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            biz?.name ?: if (isBn) "অজানা দোকান" else "Unknown Shop",
                                            fontWeight = FontWeight.Bold,
                                            color = palette.ink
                                        )
                                        Text(
                                            "${req.senderNumber} • ${CurrencyFormatter.bdt(req.amount)} • ${req.requestType}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.inkMuted
                                        )
                                        if (req.transactionId.isNotBlank()) {
                                            Text(req.transactionId, style = MaterialTheme.typography.labelSmall, color = palette.inkMuted)
                                        }
                                    }
                                    val c = statusBadgeColor(req.status)
                                    Surface(color = c.copy(alpha = 0.14f), shape = RoundedCornerShape(50)) {
                                        Text(
                                            statusLabel(req.status, isBn),
                                            color = c,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                if (req.status != "approved") {
                                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { vm.adminReviewSubscription(req.id, "approve") },
                                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = Color.White),
                                            modifier = Modifier.heightIn(min = 42.dp)
                                        ) {
                                            Text(if (isBn) "অ্যাপ্রুভ (${defaultMonths}ম)" else "Approve ${defaultMonths}m", fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(onClick = { vm.adminReviewSubscription(req.id, "reject", "Rejected by admin") }) {
                                            Text(if (isBn) "রিজেক্ট" else "Reject", color = ErrorRed)
                                        }
                                        OutlinedButton(onClick = { vm.adminReviewSubscription(req.id, "suspend") }) {
                                            Text(if (isBn) "ব্লক" else "Block", color = ErrorRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.adminNotifications.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            if (isBn) "সাম্প্রতিক নোটিস ও বার্তা" else "Recent Notices & Activity",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.ink
                        )
                    }
                    items(state.adminNotifications.take(30), key = { it.id }) { n ->
                        Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (n.type == "admin_notice") ErrorRed.copy(alpha = 0.4f) else palette.border
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(n.title, fontWeight = FontWeight.Bold, color = palette.ink, modifier = Modifier.weight(1f))
                                    Text(DateUtils.shortDate(n.createdAt), style = MaterialTheme.typography.labelSmall, color = palette.inkMuted)
                                }
                                Text(n.message, style = MaterialTheme.typography.bodySmall, color = palette.inkMuted)
                            }
                        }
                    }
                }
            }

            2 -> {
                var contactPhone by remember(state.appSettings) { mutableStateOf(state.appSettings.contactPhone) }
                var price by remember(state.appSettings) { mutableStateOf(state.appSettings.subscriptionPrice.toInt().toString()) }
                var months by remember(state.appSettings) { mutableStateOf(state.appSettings.subscriptionDurationMonths.toString()) }
                var instructions by remember(state.appSettings) { mutableStateOf(state.appSettings.paymentInstructions) }

                LazyColumn(
                    modifier = Modifier.fillMaxSize().imePadding(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.SupportAgent, contentDescription = null, tint = palette.ink)
                                    Text(
                                        if (isBn) "যোগাযোগ ও সাবস্ক্রিপশন সেটিংস" else "Contact & Subscription Settings",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = palette.ink
                                    )
                                }
                                Text(
                                    if (isBn) "ইউজার অ্যাপের পেন্ডিং ও রিনিউয়াল পেজে শুধু নিচের ফোন নাম্বার ও ফি-এর পরিমাণ দেখানো হবে।"
                                    else "Only this phone number and fee will be shown to users on the Pending/Renewal screen.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.inkMuted
                                )
                                OutlinedTextField(
                                    value = contactPhone,
                                    onValueChange = { contactPhone = it },
                                    label = { Text(if (isBn) "যোগাযোগ ও পেমেন্ট ফোন নাম্বার" else "Contact & Payment Phone") },
                                    leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("admin_contact_phone_input")
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = price,
                                        onValueChange = { price = it },
                                        label = { Text(if (isBn) "বার্ষিক ফি (৳)" else "Fee (BDT)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("admin_sub_price_input")
                                    )
                                    OutlinedTextField(
                                        value = months,
                                        onValueChange = { months = it },
                                        label = { Text(if (isBn) "মেয়াদ (মাস)" else "Months") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                OutlinedTextField(
                                    value = instructions,
                                    onValueChange = { instructions = it },
                                    label = { Text(if (isBn) "অতিরিক্ত নির্দেশনা / নোটিস লেখা" else "Instructions / Notice") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        val parsedPrice = (CurrencyFormatter.parseAmount(price) ?: 1000.0).coerceAtLeast(0.0)
                                        val parsedMonths = (months.trim().toIntOrNull() ?: 12).coerceAtLeast(1)
                                        vm.adminSaveAppSettings(
                                            bkash = contactPhone,
                                            nagad = "",
                                            rocket = "",
                                            price = parsedPrice,
                                            durationMonths = parsedMonths,
                                            instructions = instructions
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.pillBg, contentColor = palette.pillText),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("admin_save_settings_button")
                                ) {
                                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(t.save, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            3 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.adminAuditLogs.isEmpty()) {
                    item {
                        Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (isBn) "কোনো অডিট লগ পাওয়া যায়নি।" else "No audit logs yet.",
                                color = palette.inkMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(state.adminAuditLogs, key = { it.id }) { log ->
                        Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp).fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(log.action, fontWeight = FontWeight.Bold, color = palette.ink, fontSize = 13.sp)
                                    Text(
                                        "Admin: ${log.adminId.take(8)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.inkMuted
                                    )
                                }
                                Text(DateUtils.shortDateTime(log.createdAt), style = MaterialTheme.typography.labelSmall, color = palette.inkMuted)
                            }
                        }
                    }
                }
            }

            4 -> AdminApkReleaseSection(
                vm = vm,
                state = state,
                isBn = isBn,
                palette = palette
            )
        }
    }

    // Client Detail Dialog
    if (selectedBiz != null) {
        val owner = profilesById[selectedBiz.ownerId]
        AdminClientDetailDialog(
            biz = selectedBiz,
            owner = owner,
            metrics = state.adminClientMetrics[selectedBiz.id],
            defaultMonths = defaultMonths,
            logoVersion = state.logoVersion,
            palette = palette,
            isBn = isBn,
            isBusy = state.isBusy,
            onDismiss = { selectedBizId = null },
            onApprove = { vm.adminUpdateBusinessStatus(selectedBiz.id, "approve", durationMonths = defaultMonths) },
            onRenew = { vm.adminUpdateBusinessStatus(selectedBiz.id, "renew", durationMonths = defaultMonths) },
            onBlock = { vm.adminUpdateBusinessStatus(selectedBiz.id, "block") },
            onUnblock = { vm.adminUpdateBusinessStatus(selectedBiz.id, "unblock") },
            onOpenReject = { rejectTarget = selectedBiz },
            onOpenNotice = { noticeTarget = selectedBiz to owner },
            onOpenResetPassword = {
                if (owner != null) {
                    resetPwdTarget = selectedBiz to owner
                }
            },
            onOpenDelete = { deleteTarget = selectedBiz }
        )
    }

    // Reject Reason Dialog
    rejectTarget?.let { target ->
        AdminRejectReasonDialog(
            businessName = target.name,
            isBn = isBn,
            isBusy = state.isBusy,
            onDismiss = { rejectTarget = null },
            onConfirm = { reason ->
                vm.adminUpdateBusinessStatus(target.id, "reject", reason = reason) {
                    rejectTarget = null
                }
            }
        )
    }

    // Targeted Notice Dialog
    noticeTarget?.let { (biz, owner) ->
        AdminSendNoticeDialog(
            targetLabel = biz?.name ?: owner?.fullName ?: "",
            isBn = isBn,
            isBusy = state.isBusy,
            onDismiss = { noticeTarget = null },
            onSend = { title, body ->
                vm.adminSendNotice(biz?.id, biz?.ownerId ?: owner?.id, title, body) {
                    noticeTarget = null
                }
            }
        )
    }

    // Broadcast Notice Dialog
    if (showBroadcastNotice) {
        AdminSendNoticeDialog(
            targetLabel = if (isBn) "সকল ক্লায়েন্ট (${businesses.size})" else "All Clients (${businesses.size})",
            isBn = isBn,
            isBusy = state.isBusy,
            onDismiss = { showBroadcastNotice = false },
            onSend = { title, body ->
                vm.adminSendNotice(null, null, title, body) {
                    showBroadcastNotice = false
                }
            }
        )
    }

    // Password Reset Dialog
    resetPwdTarget?.let { (biz, owner) ->
        AdminResetPasswordDialog(
            targetName = "${biz.name} (${owner.mobileNumber ?: owner.fullName})",
            isBn = isBn,
            isBusy = state.isBusy,
            onDismiss = { resetPwdTarget = null },
            onConfirm = { newPwd ->
                vm.adminResetUserPassword(owner.id, newPwd) {
                    resetPwdTarget = null
                }
            }
        )
    }

    // Delete Client Confirmation Dialog
    deleteTarget?.let { target ->
        val owner = profilesById[target.ownerId]
        AdminDeleteClientConfirmDialog(
            biz = target,
            owner = owner,
            isBn = isBn,
            isBusy = state.isBusy,
            onDismiss = { deleteTarget = null },
            onConfirm = { deleteOwner ->
                vm.adminDeleteClient(
                    businessId = target.id,
                    ownerId = target.ownerId,
                    deleteOwner = deleteOwner
                ) {
                    if (selectedBizId == target.id) {
                        selectedBizId = null
                    }
                    deleteTarget = null
                }
            }
        )
    }
}

@Composable
private fun AdminCenteredStatDiv(
    icon: ImageVector,
    label: String,
    count: String,
    accent: Color,
    selected: Boolean,
    palette: AdminPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .heightIn(min = 92.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) palette.pillBg else palette.surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) palette.pillBg else palette.border),
        shadowElevation = if (selected) 4.dp else 0.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (selected) palette.pillText.copy(alpha = 0.14f) else accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (selected) palette.pillText else accent,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = count,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                color = if (selected) palette.pillText else palette.ink,
                textAlign = TextAlign.Center
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) palette.pillText.copy(alpha = 0.85f) else palette.inkMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AdminClientRowCard(
    biz: BusinessDto,
    owner: ProfileDto?,
    dataBytes: Long?,
    salesCount: Long?,
    productsCount: Long?,
    activeRecent: Boolean,
    defaultMonths: Int,
    logoVersion: Long,
    palette: AdminPalette,
    isBn: Boolean,
    onClick: () -> Unit,
    onQuickApprove: () -> Unit,
    onDelete: () -> Unit
) {
    val statusColor = statusBadgeColor(biz.subscriptionStatus)
    val isPending = biz.subscriptionStatus == "pending" || biz.subscriptionStatus == "processing"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box {
                    ShopLogoImage(
                        logoUrl = biz.logoUrl ?: owner?.avatarUrl,
                        contentDescription = biz.name,
                        fallbackDrawableRes = R.drawable.img_hisabnexa_logo,
                        logoVersion = logoVersion,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Box(
                        modifier = Modifier
                            .size(11.dp)
                            .align(Alignment.BottomEnd)
                            .clip(CircleShape)
                            .background(palette.surface)
                            .padding(1.5.dp)
                            .clip(CircleShape)
                            .background(if (activeRecent) SuccessGreen else palette.inkMuted.copy(alpha = 0.5f))
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = biz.name,
                        fontWeight = FontWeight.Bold,
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            owner?.fullName?.takeIf { it.isNotBlank() },
                            biz.phone.takeIf { it.isNotBlank() } ?: owner?.mobileNumber?.takeIf { it.isNotBlank() }
                        ).joinToString(" • ").ifBlank { DateUtils.shortDate(biz.createdAt) },
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(color = statusColor.copy(alpha = 0.14f), shape = RoundedCornerShape(50)) {
                    Text(
                        text = statusLabel(biz.subscriptionStatus, isBn),
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            // Countdown Progress Bar
            SubscriptionCountdownBar(biz = biz, defaultMonths = defaultMonths, palette = palette, isBn = isBn)

            // Bottom Data Usage Strip + Quick Approve
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dataBytes != null) {
                        Text(
                            text = "💾 ${formatDataBytes(dataBytes)}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.ink,
                            maxLines = 1
                        )
                    }
                    if (productsCount != null && salesCount != null) {
                        Text(
                            text = if (isBn) "পণ্য $productsCount • বিক্রি $salesCount" else "Prod $productsCount • Sales $salesCount",
                            fontSize = 11.sp,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = if (isBn) "বিস্তারিত দেখতে ট্যাপ করুন" else "Tap for details",
                            fontSize = 11.sp,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isPending) {
                        Button(
                            onClick = onQuickApprove,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) {
                            Text(if (isBn) "অ্যাপ্রুভ" else "Approve", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("admin_delete_client_${biz.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = if (isBn) "ডিলিট করুন" else "Delete client",
                            tint = ErrorRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (!isPending) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.inkMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
