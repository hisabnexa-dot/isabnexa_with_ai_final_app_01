package com.example.ui.screens.settings

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import coil.compose.AsyncImage
import com.example.R
import com.example.core.config.SavedShopAccount
import com.example.core.config.SavedShopAccountsHelper
import com.example.core.config.UserPreferences
import com.example.core.model.BusinessMemberDto
import com.example.core.model.SalesmanPermissions
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.L10n
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel
import com.example.ui.viewmodel.WebQrLoginState

@Composable
fun NotificationsScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn"
) {
    val t = L10n.of(languageCode)
    val usefulNotifications = remember(state.notifications, state.activityAlerts) {
        com.example.ui.components.NotificationBnHelper.filterUsefulServerNotifications(
            serverNotifications = state.notifications,
            alerts = state.activityAlerts
        )
    }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            "নোটিফিকেশন (${DateUtils.localizeDigits(usefulNotifications.count { !it.isRead }.toString(), "bn")})",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (usefulNotifications.isEmpty()) {
            EmptyStateView(
                "নোটিফিকেশন",
                "নতুন বিক্রি, কম স্টক, পেমেন্ট ও জরুরি নোটিশ এখানে বাংলায় দেখা যাবে।"
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(usefulNotifications, key = { it.id }) { n ->
                    HisabNexaCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { if (!n.isRead) vm.markNotificationRead(n.id) }
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    com.example.ui.components.NotificationBnHelper.localizeTitle(n),
                                    fontWeight = FontWeight.Bold,
                                    color = if (n.isRead) MaterialTheme.colorScheme.onSurface else PrimaryBlue
                                )
                                Text(
                                    com.example.ui.components.NotificationBnHelper.localizeMessage(n),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(DateUtils.shortDate(n.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!n.isRead) {
                                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(RoyalBlue))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SubscriptionScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn"
) {
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val userPrefs by vm.userPrefs.collectAsState()
    val palette = remember(userPrefs.isDarkMode) { AdminPalette(userPrefs.isDarkMode) }
    val biz = state.activeBusiness
    val settings = state.appSettings
    val contactPhone = settings.contactPhone
    val months = settings.subscriptionDurationMonths.coerceAtLeast(1)
    val daysLeft = DateUtils.remainingDays(biz?.subscriptionExpiresAt)
    val isExpired = biz?.subscriptionStatus == "expired" || (biz?.subscriptionExpiresAt != null && (daysLeft ?: 0L) <= 0L)
    var note by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(t.subscription, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        item {
            HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "${months} মাসের সাবস্ক্রিপশন — ${CurrencyFormatter.bdt(settings.subscriptionPrice)}"
                            else "${months}m Subscription — ${CurrencyFormatter.bdt(settings.subscriptionPrice)}",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (biz?.subscriptionExpiresAt.isNullOrBlank())
                                (if (isBn) "মেয়াদ এখনো শুরু হয়নি" else "Not activated yet")
                            else "${if (isBn) "মেয়াদ শেষ" else "Expires"}: ${DateUtils.shortDate(biz?.subscriptionExpiresAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPillBadge(
                        label = statusLabel(biz?.subscriptionStatus ?: "pending", isBn),
                        color = statusBadgeColor(biz?.subscriptionStatus ?: "pending")
                    )
                }
                if (biz != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    SubscriptionCountdownBar(biz = biz, defaultMonths = months, palette = palette, isBn = isBn)
                }
            }
        }
        item {
            HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (isExpired) (if (isBn) "মেয়াদ শেষ — রিনিউয়াল করুন" else "Expired — Renew Now")
                    else (if (isBn) "রিনিউয়াল ও যোগাযোগ" else "Renewal & Contact"),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isBn) "আপনার একাউন্টের $months মাসের ফি ${CurrencyFormatter.bdt(settings.subscriptionPrice)} পরিশোধ করে রিনিউয়াল করতে নিচের নাম্বারে যোগাযোগ করুন।"
                    else "Contact the number below to pay ${CurrencyFormatter.bdt(settings.subscriptionPrice)} for $months months.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (contactPhone.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(if (isBn) "যোগাযোগ করুন" else "Contact Phone", style = MaterialTheme.typography.labelSmall)
                                Text(contactPhone, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                            }
                            Row {
                                IconButton(onClick = {
                                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(contactPhone))
                                    vm.showMessage(if (isBn) "নাম্বার কপি হয়েছে" else "Phone copied")
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                                }
                                IconButton(onClick = {
                                    runCatching {
                                        val i = android.content.Intent(
                                            android.content.Intent.ACTION_DIAL,
                                            android.net.Uri.parse("tel:${android.net.Uri.encode(contactPhone)}")
                                        ).apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }
                                        context.startActivity(i)
                                    }
                                }) {
                                    Icon(Icons.Rounded.Call, contentDescription = "Call", tint = SuccessGreen)
                                }
                            }
                        }
                    }
                }
                if (settings.paymentInstructions.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(settings.paymentInstructions, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(if (isBn) "নোট / মন্তব্য (ঐচ্ছিক)" else "Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                GradientPrimaryButton(
                    text = if (isBn) "রিনিউয়াল অনুরোধ পাঠান" else "Request Renewal",
                    onClick = {
                        vm.requestSubscriptionRenewal(note)
                        note = ""
                    },
                    enabled = !state.isBusy,
                    icon = Icons.Rounded.Autorenew,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        items(state.subscriptionHistory) { h ->
            HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("${CurrencyFormatter.bdt(h.planPrice)} • ${h.durationMonths}m", fontWeight = FontWeight.Bold)
                        Text("${DateUtils.shortDate(h.startDate)} → ${DateUtils.shortDate(h.expiryDate)}", style = MaterialTheme.typography.bodySmall)
                    }
                    StatusPillBadge(statusLabel(h.status, isBn), RoyalBlue)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    userPrefs: UserPreferences,
    onLogout: () -> Unit
) {
    val t = L10n.of(userPrefs.languageCode)
    val isBn = userPrefs.languageCode == "bn"
    val webQrState by vm.webQrLoginState.collectAsState()

    var ownerName by remember(state.profile?.id, state.profile?.fullName) {
        mutableStateOf(state.profile?.fullName.orEmpty())
    }
    var ownerPhone by remember(state.profile?.id, state.profile?.mobileNumber, userPrefs.phone) {
        mutableStateOf(
            state.profile?.mobileNumber?.ifBlank { null }
                ?: userPrefs.phone
        )
    }
    var bizName by remember(state.activeBusiness) { mutableStateOf(state.activeBusiness?.name.orEmpty()) }
    var bizPhone by remember(state.activeBusiness) { mutableStateOf(state.activeBusiness?.phone.orEmpty()) }
    var bizAddress by remember(state.activeBusiness) { mutableStateOf(state.activeBusiness?.address.orEmpty()) }
    var pickedLogoUri by remember(state.activeBusiness?.id, state.activeBusiness?.logoUrl, state.profile?.avatarUrl) {
        mutableStateOf<Uri?>(null)
    }
    var showAddSalesmanDialog by remember { mutableStateOf(false) }
    var editingMember by remember { mutableStateOf<BusinessMemberDto?>(null) }
    var showWebQrScanner by remember { mutableStateOf(false) }
    var showDataAdjustmentDialog by remember { mutableStateOf(false) }
    var showAddShopDialog by remember { mutableStateOf(false) }
    var addShopPrefillPhone by remember { mutableStateOf("") }
    var addShopInfoBanner by remember { mutableStateOf<String?>(null) }
    var isSwitchingShop by remember { mutableStateOf(false) }
    var removeShopTarget by remember { mutableStateOf<SavedShopAccount?>(null) }
    val settingsCtx = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(state.activeBusiness?.id) {
        vm.refreshBusinessProfileAndMembersSilently()
    }

    val isOwner = state.activeBusiness != null && state.activeBusiness.ownerId == state.profile?.id
    val canEditBusiness = state.activeBusiness != null && (state.capabilities.canManageSettings || isOwner)
    val canEditLogo = state.activeBusiness != null && (canEditBusiness || state.capabilities.canChangeLogo)

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && canEditLogo) {
            pickedLogoUri = uri
            if (canEditBusiness) {
                vm.updateAccountAndBusinessProfile(
                    ownerName = ownerName.ifBlank { state.profile?.fullName.orEmpty() }.ifBlank { "HisabNexa User" },
                    ownerPhone = ownerPhone.ifBlank { state.profile?.mobileNumber.orEmpty() },
                    bizName = bizName.ifBlank { state.activeBusiness?.name.orEmpty() },
                    bizPhone = bizPhone.ifBlank { state.activeBusiness?.phone.orEmpty() },
                    bizAddress = bizAddress.ifBlank { state.activeBusiness?.address.orEmpty() },
                    logoUri = uri
                )
            } else {
                vm.updateBusinessLogoOnly(uri)
            }
        }
    }

    val ownerDisplayName = ownerName.ifBlank {
        state.profile?.fullName?.ifBlank { null }
            ?: (if (isBn) "ব্যবসায়ী" else "Owner")
    }
    val ownerDisplayPhone = DateUtils.localizeDigits(
        (ownerPhone.ifBlank { null }
            ?: state.profile?.mobileNumber?.ifBlank { null }
            ?: state.activeBusiness?.phone?.ifBlank { null }
            ?: "").ifBlank { "—" },
        userPrefs.languageCode
    )
    val roleLabel = when (state.capabilities.roleId) {
        "sales_staff" -> if (isBn) "সেলস স্টাফ" else "Sales Staff"
        "manager" -> if (isBn) "ম্যানেজার" else "Manager"
        else -> if (isBn) "দোকানের মালিক" else "Shop Owner"
    }

    var activeSection by remember { mutableStateOf<String?>(null) }

    val canShowThemeOrLang = state.capabilities.canChangeTheme || state.capabilities.canChangeLanguage
    val canShowStaff = state.capabilities.canManageStaff
    val canShowDataReset = isOwner || canEditBusiness || state.capabilities.canManageInventory
    val activeUid = state.profile?.id?.ifBlank { userPrefs.userId } ?: userPrefs.userId
    val displayAccounts = remember(userPrefs.savedAccounts, activeUid, state.activeBusiness, state.profile, userPrefs.phone) {
        val base = userPrefs.savedAccounts.toMutableList()
        val curIdx = base.indexOfFirst { it.userId == activeUid }
        val activeSnapshot = SavedShopAccount(
            userId = activeUid,
            phone = state.profile?.mobileNumber?.ifBlank { userPrefs.phone } ?: userPrefs.phone,
            shopName = state.activeBusiness?.name.orEmpty(),
            shopPhone = state.activeBusiness?.phone.orEmpty(),
            shopLogoUrl = state.activeBusiness?.logoUrl.orEmpty(),
            businessId = state.activeBusiness?.id.orEmpty(),
            accessToken = userPrefs.accessToken,
            refreshToken = userPrefs.refreshToken,
            lastUsedAt = System.currentTimeMillis()
        )
        if (activeUid.isNotBlank()) {
            if (curIdx >= 0) {
                val existing = base[curIdx]
                base[curIdx] = existing.copy(
                    phone = activeSnapshot.phone.ifBlank { existing.phone },
                    shopName = activeSnapshot.shopName.ifBlank { existing.shopName },
                    shopPhone = activeSnapshot.shopPhone.ifBlank { existing.shopPhone },
                    shopLogoUrl = activeSnapshot.shopLogoUrl.ifBlank { existing.shopLogoUrl },
                    businessId = activeSnapshot.businessId.ifBlank { existing.businessId }
                )
            } else {
                base.add(0, activeSnapshot)
            }
        }
        base.sortedByDescending { it.userId == activeUid }
    }
    val savedCount = displayAccounts.size
    val maxShops = SavedShopAccountsHelper.MAX_ACCOUNTS
    val countLabel = if (isBn) {
        "${DateUtils.localizeDigits(savedCount.toString(), "bn")}/${DateUtils.localizeDigits(maxShops.toString(), "bn")}টি দোকান"
    } else {
        "$savedCount/$maxShops Shops"
    }
    val staffCount = state.members.count { it.roleId != "business_owner" }

    BackHandler(enabled = activeSection != null) {
        activeSection = null
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        val currentSection = activeSection
        if (currentSection == null) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Text(
                        text = t.settingsTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Compact Profile Summary Header (tap to open profile editor)
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { activeSection = "profile" }
                            .testTag("settings_profile_summary_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ShopLogoImage(
                                logoUrl = state.activeBusiness?.logoUrl?.takeIf { it.isNotBlank() } ?: state.profile?.avatarUrl,
                                logoVersion = state.logoVersion,
                                contentDescription = t.shopLogoLabel,
                                fallbackDrawableRes = R.drawable.img_hisabnexa_logo,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, PrimaryBlue.copy(alpha = 0.25f), RoundedCornerShape(14.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = state.activeBusiness?.name?.ifBlank { ownerDisplayName } ?: ownerDisplayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$ownerDisplayName • $ownerDisplayPhone",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                StatusPillBadge(roleLabel, PrimaryBlue)
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Group 1: Account & Shop
                item {
                    SettingsGroupCard(title = if (isBn) "অ্যাকাউন্ট ও দোকান" else "Account & Shop") {
                        SettingsMenuRow(
                            icon = Icons.Rounded.Storefront,
                            iconTint = Color(0xFF2563EB),
                            title = if (isBn) "আইডি ও দোকানের প্রোফাইল" else "Account ID & Shop Profile",
                            subtitle = if (isBn) "নাম, লোগো, ফোন ও দোকানের ঠিকানা পরিবর্তন" else "Edit logo, name, phones & address",
                            testTag = "settings_row_profile",
                            showDivider = true,
                            onClick = { activeSection = "profile" }
                        )
                        SettingsMenuRow(
                            icon = Icons.Rounded.SwitchAccount,
                            iconTint = Color(0xFF0D9488),
                            title = if (isBn) "দোকান / আইডি সুইচ" else "Switch Shop / Account",
                            subtitle = if (isBn) "পাসওয়ার্ড ছাড়াই সেভ করা দোকান পরিবর্তন" else "Switch saved shops in one tap",
                            badgeText = countLabel,
                            testTag = "settings_row_shops",
                            showDivider = true,
                            onClick = { activeSection = "shops" }
                        )
                        SettingsMenuRow(
                            icon = Icons.Rounded.QrCodeScanner,
                            iconTint = Color(0xFF7C3AED),
                            title = if (isBn) "ওয়েব লগইন (QR স্ক্যান)" else "Web Login (Scan QR)",
                            subtitle = if (isBn) "কম্পিউটার বা ওয়েবে দ্রুত সাইন ইন করুন" else "Scan QR code to sign in on web",
                            badgeText = if (webQrState is WebQrLoginState.Success) (if (isBn) "সক্রিয়" else "Active") else null,
                            testTag = "settings_row_web_qr",
                            showDivider = false,
                            onClick = { activeSection = "web_qr" }
                        )
                    }
                }

                // Group 2: App & Invoice
                item {
                    val activePresetLabel = if (isBn) userPrefs.accentPreset.labelBn else userPrefs.accentPreset.label
                    val langShort = if (isBn) "বাংলা" else "EN"
                    SettingsGroupCard(title = if (isBn) "অ্যাপ ও ইনভয়েস" else "App & Invoice") {
                        if (canShowThemeOrLang) {
                            SettingsMenuRow(
                                icon = Icons.Rounded.Palette,
                                iconTint = Color(0xFFEA580C),
                                title = if (isBn) "থিম, ভাষা ও ইনভয়েস ফরম্যাট" else "Theme, Language & Invoice",
                                subtitle = "$activePresetLabel • $langShort • ${if (userPrefs.isDarkMode) (if (isBn) "ডার্ক" else "Dark") else (if (isBn) "লাইট" else "Light")}",
                                testTag = "settings_row_theme",
                                showDivider = true,
                                onClick = { activeSection = "theme" }
                            )
                        }
                        SettingsMenuRow(
                            icon = Icons.Rounded.PictureAsPdf,
                            iconTint = Color(0xFFDC2626),
                            title = if (isBn) "সম্পূর্ণ হিসাব PDF ডাউনলোড" else "Full App PDF Statement",
                            subtitle = if (isBn) "সম্পূর্ণ ব্যবসার রিপোর্ট ডাউনলোড ও শেয়ার করুন" else "Download or share full business PDF",
                            testTag = "settings_row_pdf_report",
                            showDivider = false,
                            onClick = { activeSection = "pdf_report" }
                        )
                    }
                }

                // Group 3: Team & Control
                if (canShowStaff || canShowDataReset) {
                    item {
                        SettingsGroupCard(title = if (isBn) "টিম ও নিয়ন্ত্রণ" else "Team & Control") {
                            if (canShowStaff) {
                                SettingsMenuRow(
                                    icon = Icons.Rounded.ManageAccounts,
                                    iconTint = Color(0xFF0284C7),
                                    title = t.staffPermissionsLabel,
                                    subtitle = if (isBn) "সেলসম্যান যোগ ও এক্সেস পারমিশন নিয়ন্ত্রণ" else "Add staff & manage permissions",
                                    badgeText = if (staffCount > 0) DateUtils.localizeDigits(staffCount.toString(), userPrefs.languageCode) else null,
                                    testTag = "settings_row_staff",
                                    showDivider = canShowDataReset,
                                    onClick = { activeSection = "staff" }
                                )
                            }
                            if (canShowDataReset) {
                                SettingsMenuRow(
                                    icon = Icons.Rounded.LockReset,
                                    iconTint = Color(0xFF4F46E5),
                                    title = if (isBn) "মাসিক হিসাব এডিট ও রিসেট" else "Monthly Edit & Full Reset",
                                    subtitle = if (isBn) "পাসওয়ার্ড সুরক্ষিত হিসাব আপডেট বা শূন্য করুন" else "Password-protected totals edit or reset",
                                    testTag = "settings_row_data_reset",
                                    showDivider = false,
                                    onClick = { activeSection = "data_reset" }
                                )
                            }
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick = onLogout,
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("settings_logout_btn"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "${t.logout} (${state.profile?.mobileNumber ?: userPrefs.phone.ifBlank { "" }})",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        } else {
            val sectionMeta = when (currentSection) {
                "profile" -> Triple(
                    if (isBn) "আইডি ও দোকানের প্রোফাইল" else "Account ID & Shop Profile",
                    Icons.Rounded.Storefront,
                    Color(0xFF2563EB)
                )
                "shops" -> Triple(
                    if (isBn) "দোকান / আইডি সুইচ" else "Switch Shop / Account",
                    Icons.Rounded.SwitchAccount,
                    Color(0xFF0D9488)
                )
                "web_qr" -> Triple(
                    if (isBn) "ওয়েব লগইন (QR স্ক্যান)" else "Web Login (Scan QR)",
                    Icons.Rounded.QrCodeScanner,
                    Color(0xFF7C3AED)
                )
                "theme" -> Triple(
                    if (isBn) "থিম, ভাষা ও ইনভয়েস" else "Theme, Language & Invoice",
                    Icons.Rounded.Palette,
                    Color(0xFFEA580C)
                )
                "pdf_report" -> Triple(
                    if (isBn) "সম্পূর্ণ হিসাব PDF" else "Full App PDF Statement",
                    Icons.Rounded.PictureAsPdf,
                    Color(0xFFDC2626)
                )
                "staff" -> Triple(
                    t.staffPermissionsLabel,
                    Icons.Rounded.ManageAccounts,
                    Color(0xFF0284C7)
                )
                else -> Triple(
                    if (isBn) "মাসিক হিসাব এডিট ও রিসেট" else "Monthly Edit & Reset",
                    Icons.Rounded.LockReset,
                    Color(0xFF4F46E5)
                )
            }

            SettingsSectionTopBar(
                title = sectionMeta.first,
                icon = sectionMeta.second,
                iconTint = sectionMeta.third,
                backContentDescription = if (isBn) "সেটিংসে ফিরুন" else "Back to Settings",
                onBack = { activeSection = null }
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Account ID & Shop Profile Card (Editable Logo, Name, Phone Numbers & Address)
                if (currentSection == "profile") {
                    item {
                        HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "আইডি ও দোকানের প্রোফাইল" else "Account ID & Shop Profile",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                    StatusPillBadge(roleLabel, PrimaryBlue)
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Logo Picker Row (48.dp+ touch target)
                val logoModel: Any? = pickedLogoUri
                    ?: state.activeBusiness?.logoUrl?.takeIf { it.isNotBlank() }
                    ?: state.profile?.avatarUrl?.takeIf { it.isNotBlank() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .then(
                            if (canEditLogo) {
                                Modifier.clickable {
                                    logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            } else Modifier
                        )
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (pickedLogoUri != null) {
                        AsyncImage(
                            model = pickedLogoUri,
                            contentDescription = t.shopLogoLabel,
                            modifier = Modifier
                                .size(62.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.5.dp, PrimaryBlue.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        ShopLogoImage(
                            logoUrl = state.activeBusiness?.logoUrl?.takeIf { it.isNotBlank() } ?: state.profile?.avatarUrl,
                            logoVersion = state.logoVersion,
                            contentDescription = t.shopLogoLabel,
                            fallbackDrawableRes = R.drawable.img_hisabnexa_logo,
                            modifier = Modifier
                                .size(62.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.5.dp, PrimaryBlue.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "দোকান ও আইডির লোগো" else "Shop & Account Logo",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$ownerDisplayName • $ownerDisplayPhone",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        if (canEditLogo) {
                            OutlinedButton(
                                onClick = {
                                    logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("upload_shop_logo_btn")
                            ) {
                                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (logoModel != null) t.changeShopLogoBtn else t.uploadShopLogoBtn,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Text(
                                text = if (isBn) "লোগো পরিবর্তনের অনুমতি নেই" else "Logo change disabled by owner",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { ownerName = it },
                    label = { Text(if (isBn) "মালিক / আইডির নাম *" else "Owner / Account Name *") },
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null, tint = PrimaryBlue) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_owner_name_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = ownerPhone,
                    onValueChange = { ownerPhone = it },
                    label = { Text(if (isBn) "আইডি মোবাইল নম্বর *" else "Account ID Phone Number *") },
                    leadingIcon = { Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = PrimaryBlue) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_owner_phone_input")
                )

                if (canEditBusiness) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = t.businessProfileLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = bizName,
                        onValueChange = { bizName = it },
                        label = { Text(t.businessNameReq) },
                        leadingIcon = { Icon(Icons.Rounded.Storefront, contentDescription = null, tint = RoyalBlue) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_biz_name_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = bizPhone,
                        onValueChange = { bizPhone = it },
                        label = { Text(t.businessPhoneReq) },
                        leadingIcon = { Icon(Icons.Rounded.Call, contentDescription = null, tint = RoyalBlue) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_biz_phone_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = bizAddress,
                        onValueChange = { bizAddress = it },
                        label = { Text(t.businessAddress) },
                        leadingIcon = { Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = RoyalBlue) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_biz_address_input")
                    )
                } else if (state.activeBusiness != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${t.businessProfileLabel}: ${state.activeBusiness.name}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (state.activeBusiness.phone.isNotBlank()) {
                                Text(
                                    text = "${if (isBn) "দোকানের ফোন" else "Shop Phone"}: ${state.activeBusiness.phone}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (state.activeBusiness.address.isNotBlank()) {
                                Text(
                                    text = "${if (isBn) "দোকানের ঠিকানা" else "Address"}: ${state.activeBusiness.address}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                GradientPrimaryButton(
                    text = if (isBn) "আইডি ও দোকানের তথ্য সেভ করুন" else "Save ID & Shop Info",
                    onClick = {
                        vm.updateAccountAndBusinessProfile(
                            ownerName = ownerName,
                            ownerPhone = ownerPhone,
                            bizName = bizName,
                            bizPhone = bizPhone,
                            bizAddress = bizAddress,
                            logoUri = pickedLogoUri
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "save_business_profile_btn"
                )
                        }
                    }
                }

                // 1B. Multi-Shop / Multi-ID Switcher Card (Max 5 Saved Shops)
                if (currentSection == "shops") {
                    item {
                        HisabNexaCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shop_switcher_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(PrimaryBlue.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwitchAccount,
                                contentDescription = if (isBn) "দোকান সুইচ" else "Switch Shop",
                                tint = PrimaryBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (isBn) "দোকান / আইডি সুইচ" else "Switch Shop / Account",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue
                            )
                            Text(
                                text = if (isBn) "পাসওয়ার্ড ছাড়াই এক ট্যাপে দোকান পরিবর্তন করুন" else "Tap any saved shop to switch without password",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    StatusPillBadge(label = countLabel, color = PrimaryBlue)
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    displayAccounts.forEach { acct ->
                        val isActive = acct.userId == activeUid
                        val titleText = acct.shopName.ifBlank {
                            if (isBn) "দোকান (${acct.phone})" else acct.phone
                        }
                        val subText = listOfNotNull(
                            acct.phone.takeIf { it.isNotBlank() }?.let { DateUtils.localizeDigits(it, userPrefs.languageCode) },
                            acct.shopPhone.takeIf { it.isNotBlank() && it != acct.phone }?.let { DateUtils.localizeDigits(it, userPrefs.languageCode) }
                        ).joinToString(" • ")

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isActive) PrimaryBlue.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = if (isActive) PrimaryBlue else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !isActive && !isSwitchingShop) {
                                    isSwitchingShop = true
                                    vm.switchToSavedShopAccount(
                                        target = acct,
                                        isBn = isBn,
                                        onNeedsReauth = { phonePrefill ->
                                            isSwitchingShop = false
                                            addShopPrefillPhone = phonePrefill
                                            addShopInfoBanner = if (isBn) {
                                                "এই দোকানের সেশন শেষ হয়েছে। পুনরায় পাসওয়ার্ড দিয়ে লগইন করুন।"
                                            } else {
                                                "Session expired for this shop. Please re-enter password."
                                            }
                                            showAddShopDialog = true
                                        },
                                        onSwitched = {
                                            isSwitchingShop = false
                                            android.widget.Toast.makeText(
                                                settingsCtx,
                                                if (isBn) "$titleText এ সুইচ হয়েছে" else "Switched to $titleText",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        onError = { msg ->
                                            isSwitchingShop = false
                                            android.widget.Toast.makeText(settingsCtx, msg, android.widget.Toast.LENGTH_LONG).show()
                                        }
                                    )
                                }
                                .testTag("saved_shop_item_${acct.userId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    ShopLogoImage(
                                        logoUrl = acct.shopLogoUrl.takeIf { it.isNotBlank() },
                                        logoVersion = if (isActive) state.logoVersion else 0L,
                                        contentDescription = titleText,
                                        fallbackIcon = Icons.Rounded.Storefront,
                                        fallbackIconTint = PrimaryBlue,
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = titleText,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isActive) PrimaryBlue else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (subText.isNotBlank()) {
                                        Text(
                                            text = subText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (isActive) {
                                    StatusPillBadge(
                                        label = if (isBn) "সক্রিয় ✓" else "Active ✓",
                                        color = SuccessGreen
                                    )
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = PrimaryBlue.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                text = if (isBn) "সুইচ" else "Switch",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = PrimaryBlue,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { removeShopTarget = acct },
                                            modifier = Modifier.testTag("remove_saved_shop_${acct.userId}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = if (isBn) "দোকান সরান" else "Remove shop",
                                                tint = ErrorRed,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isSwitchingShop) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = PrimaryBlue)
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        if (savedCount >= maxShops) {
                            android.widget.Toast.makeText(
                                settingsCtx,
                                if (isBn) "সর্বোচ্চ ৫টি দোকান সেভ করা যাবে। নতুন যোগ করতে আগের একটি সরান।"
                                else "Maximum 5 shops can be saved. Remove one to add another.",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        } else {
                            addShopPrefillPhone = ""
                            addShopInfoBanner = null
                            showAddShopDialog = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.2.dp, PrimaryBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("add_new_shop_account_btn")
                ) {
                    Icon(Icons.Rounded.AddBusiness, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) "নতুন দোকান যোগ করুন ($savedCount/$maxShops)" else "Add New Shop ($savedCount/$maxShops)",
                        color = PrimaryBlue,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                        }
                    }
                }

                // 2. Web QR Login Card
                if (currentSection == "web_qr") {
                    item {
                        HisabNexaCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("web_qr_login_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(PrimaryBlue.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = if (isBn) "ওয়েব লগইন QR স্ক্যানার" else "Web Login QR Scanner",
                            tint = PrimaryBlue,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (isBn) "ওয়েব লগইন (QR কোড স্ক্যান)" else "Web Login (Scan QR Code)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isBn) {
                                "ওয়েবসাইটের QR কোড স্ক্যান করলে আপনার এই আইডি অটো ওয়েবে লগইন হয়ে যাবে।"
                            } else {
                                "Scan the QR code on the web login page to automatically sign in with this account."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (webQrState is WebQrLoginState.Success) {
                    Spacer(modifier = Modifier.height(8.dp))
                    StatusPillBadge(
                        label = if (isBn) "ওয়েবে লগইন সম্পন্ন ✓" else "Logged in on Web ✓",
                        color = SuccessGreen
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                GradientPrimaryButton(
                    text = if (isBn) "QR কোড স্ক্যান করুন" else "Scan Web QR Code",
                    onClick = {
                        vm.resetWebQrLoginState()
                        showWebQrScanner = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "open_web_qr_scanner_btn"
                )
                        }
                    }
                }

                // 3. Theme & Language Card (individually gated by canChangeTheme & canChangeLanguage)
                if (currentSection == "theme" && (state.capabilities.canChangeTheme || state.capabilities.canChangeLanguage)) {
                    item {
                        HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                    Text(t.themeAndLanguage, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (state.capabilities.canChangeTheme) {
                        val isBnMode = userPrefs.languageCode == "bn"
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (isBnMode) "অ্যাপ মোড বাছাই করুন" else "Display Mode",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val lightSelected = !userPrefs.isDarkMode
                            val darkSelected = userPrefs.isDarkMode
                            Surface(
                                onClick = { vm.toggleDarkMode(false) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (lightSelected) PrimaryBlue else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    width = if (lightSelected) 1.5.dp else 1.dp,
                                    color = if (lightSelected) PrimaryBlue else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("light_mode_btn")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val lightContentColor = if (lightSelected) {
                                        if (PrimaryBlue.luminance() > 0.55f) Color(0xFF1C1917) else Color.White
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.LightMode,
                                        contentDescription = if (isBnMode) "লাইট মোড" else "Light Mode",
                                        tint = lightContentColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBnMode) "লাইট মোড" else "Light Mode",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = lightContentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                onClick = { vm.toggleDarkMode(true) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (darkSelected) PrimaryBlue else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    width = if (darkSelected) 1.5.dp else 1.dp,
                                    color = if (darkSelected) PrimaryBlue else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("dark_mode_btn")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val darkContentColor = if (darkSelected) {
                                        if (PrimaryBlue.luminance() > 0.55f) Color(0xFF1C1917) else Color.White
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.DarkMode,
                                        contentDescription = if (isBnMode) "ডার্ক মোড" else "Dark Mode",
                                        tint = darkContentColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBnMode) "ডার্ক মোড" else "Dark Mode",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = darkContentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (state.capabilities.canChangeLanguage) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(t.languageLabel, style = MaterialTheme.typography.labelMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = userPrefs.languageCode == "bn",
                                onClick = { vm.setLanguage("bn") },
                                label = { Text("বাংলা (Bangla)", fontWeight = FontWeight.SemiBold) },
                                colors = hisabBlueChipColors()
                            )
                            FilterChip(
                                selected = userPrefs.languageCode == "en",
                                onClick = { vm.setLanguage("en") },
                                label = { Text("English", fontWeight = FontWeight.SemiBold) },
                                colors = hisabBlueChipColors()
                            )
                        }
                    }
                    if (state.capabilities.canChangeTheme) {
                        Spacer(modifier = Modifier.height(12.dp))
                        var pendingPreset by remember(userPrefs.accentPreset) { mutableStateOf(userPrefs.accentPreset) }
                        val hasUnsavedTheme = pendingPreset != userPrefs.accentPreset
                        val isBnLang = userPrefs.languageCode == "bn"
                        val totalThemeCount = AccentPreset.entries.size
                        val countLabel = DateUtils.localizeDigits(totalThemeCount.toString(), if (isBnLang) "bn" else "en")
                        Text(
                            text = if (isBnLang) "থিমের রঙ বাছাই করুন ($countLabel টি ভেরিয়েন্ট)" else "Choose App Theme ($countLabel Variants)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val previewContentColor = if (pendingPreset.primary.luminance() > 0.55f) Color(0xFF1C1917) else Color.White
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(pendingPreset.primary)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(pendingPreset.swatchColor)
                                            .border(1.5.dp, previewContentColor, CircleShape)
                                    )
                                    Text(
                                        text = if (isBnLang) pendingPreset.labelBn else pendingPreset.label,
                                        color = previewContentColor,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Text(
                                    text = if (hasUnsavedTheme) {
                                        if (isBnLang) "সেভ করা হয়নি" else "Unsaved"
                                    } else {
                                        if (isBnLang) "✓ সক্রিয় থিম" else "✓ Active"
                                    },
                                    color = previewContentColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        val groupedFamilies = remember {
                            ThemeFamily.entries.map { fam ->
                                fam to AccentPreset.entries.filter { it.family == fam }
                            }
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            groupedFamilies.forEach { (family, presets) ->
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isBnLang) {
                                            "${family.labelBn} (${DateUtils.localizeDigits(presets.size.toString(), "bn")})"
                                        } else {
                                            "${family.labelEn} (${presets.size})"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        presets.forEach { preset ->
                                            val isSelected = pendingPreset == preset
                                            Surface(
                                                onClick = { pendingPreset = preset },
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (isSelected) {
                                                    if (userPrefs.isDarkMode) preset.darkElevated
                                                    else preset.containerLight.copy(alpha = 0.7f)
                                                } else {
                                                    MaterialTheme.colorScheme.surface
                                                },
                                                border = BorderStroke(
                                                    width = if (isSelected) 1.8.dp else 0.9.dp,
                                                    color = if (isSelected) {
                                                        preset.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.outlineVariant
                                                    }
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 56.dp)
                                                    .testTag("theme_preset_${preset.key}")
                                            ) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 2.dp, vertical = 7.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .clip(CircleShape)
                                                            .background(preset.swatchColor)
                                                            .border(
                                                                width = if (isSelected) 1.5.dp else 0.5.dp,
                                                                color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Black.copy(alpha = 0.12f),
                                                                shape = CircleShape
                                                            ),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (isSelected) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Check,
                                                                contentDescription = preset.label,
                                                                tint = preset.onSwatchIcon,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.height(3.dp))
                                                    Text(
                                                        text = (if (isBnLang) preset.labelBn else preset.label)
                                                            .substringBefore(" "),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontSize = 9.5.sp,
                                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                        repeat((5 - presets.size).coerceAtLeast(0)) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        val settingsContext = androidx.compose.ui.platform.LocalContext.current
                        Button(
                            onClick = {
                                vm.setAccentPreset(pendingPreset)
                                android.widget.Toast.makeText(
                                    settingsContext,
                                    if (isBnLang) "${pendingPreset.labelBn} থিম সেভ হয়েছে" else "${pendingPreset.label} theme saved",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = pendingPreset.primary,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_theme_btn")
                        ) {
                            Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBnLang) "থিম সেভ করুন" else "Save Theme",
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        HomeCardShapeSelectorSection(
                            activeShape = userPrefs.homeCardShape,
                            previewColor = pendingPreset.primary,
                            isBnLang = isBnLang,
                            onSelectShape = { vm.setHomeCardShape(it) }
                        )
                        DefaultInvoiceFormatSection(
                            selectedFormat = userPrefs.defaultInvoiceFormat,
                            isBnLang = isBnLang,
                            onChangeFormat = { vm.setDefaultInvoiceFormat(it) }
                        )
                    }
                }
                    }
                }

                // 3B. Dedicated Full App PDF Download Section
                if (currentSection == "pdf_report") {
                    item {
                        HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                            FullAppPdfDownloadSection(
                                vm = vm,
                                state = state,
                                isBnLang = isBn
                            )
                        }
                    }
                }

                if (currentSection == "staff" && state.capabilities.canManageStaff) {
                    item {
                        HisabNexaCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(t.staffPermissionsLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Button(
                            onClick = { showAddSalesmanDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                            modifier = Modifier.testTag("settings_add_salesman_btn")
                        ) {
                            Icon(Icons.Rounded.PersonAdd, contentDescription = t.addSalesman, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(t.addSalesman, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    val staffList = state.members.filter { it.roleId != "business_owner" }
                    if (staffList.isEmpty()) {
                        Text(
                            t.noSalesmenYet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        staffList.forEach { m ->
                            val enabledCount = SalesmanPermissions.enabledCount(m.roleId, m.customPermissions)
                            val totalCount = SalesmanPermissions.ALL_ITEMS.size
                            val effective = SalesmanPermissions.effectiveMap(m.roleId, m.customPermissions)
                            val quickLabels = buildList {
                                if (effective[SalesmanPermissions.VIEW_DASH_CASH] == true) add(if (isBn) "ক্যাশ" else "Cash")
                                if (effective[SalesmanPermissions.VIEW_DASH_PROFIT] == true) add(if (isBn) "লাভ" else "Profit")
                                if (effective[SalesmanPermissions.VIEW_DASH_LOSS] == true) add(if (isBn) "লস" else "Loss")
                                if (effective[SalesmanPermissions.VIEW_DASH_MONTH_PURCHASE] == true || effective[SalesmanPermissions.MANAGE_PURCHASES] == true) add(if (isBn) "ক্রয়" else "Buy")
                                if (effective[SalesmanPermissions.VIEW_STOCK] == true) add(if (isBn) "স্টক" else "Stock")
                                if (effective[SalesmanPermissions.VIEW_FINANCIAL_REPORTS] == true) add(if (isBn) "রিপোর্ট" else "Report")
                                if (effective[SalesmanPermissions.CHANGE_THEME_COLOR] == true) add(if (isBn) "থিম" else "Theme")
                                if (effective[SalesmanPermissions.CHANGE_LOGO] == true) add(if (isBn) "লোগো" else "Logo")
                                if (effective[SalesmanPermissions.CHANGE_LANGUAGE] == true) add(if (isBn) "ভাষা" else "Lang")
                            }
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                m.staffName.ifBlank { m.userId.take(8) },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (m.staffPhone.isNotBlank()) {
                                                Text(
                                                    m.staffPhone,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = PrimaryBlue,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            StatusPillBadge(
                                                label = if (isBn)
                                                    "${DateUtils.localizeDigits(enabledCount.toString(), userPrefs.languageCode)}/${DateUtils.localizeDigits(totalCount.toString(), userPrefs.languageCode)} এক্সেস"
                                                else
                                                    "$enabledCount/$totalCount",
                                                color = PrimaryBlue
                                            )
                                            IconButton(onClick = { vm.removeSalesmanMember(m.id) }) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = t.removeSalesman, tint = ErrorRed)
                                            }
                                        }
                                    }

                                    if (quickLabels.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            quickLabels.forEach { tag ->
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = PrimaryBlue.copy(alpha = 0.1f)
                                                ) {
                                                    Text(
                                                        text = tag,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = PrimaryBlue,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = { editingMember = m },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("edit_salesman_access_${m.id}")
                                    ) {
                                        Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isBn) "এক্সেস সেট ও লিমিট করুন" else "Manage Access & Limits",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                        }
                    }
                }

                if (currentSection == "data_reset" && (isOwner || canEditBusiness || state.capabilities.canManageInventory)) {
                    item {
                        HisabNexaCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_data_adjustment_card")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = PrimaryBlue.copy(alpha = 0.12f),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.LockReset,
                                        contentDescription = null,
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "মাসিক হিসাব এডিট ও সম্পূর্ণ রিসেট" else "Monthly Totals Edit & Full Reset",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DeepNavy
                                )
                                Text(
                                    text = if (isBn)
                                        "পাসওয়ার্ড দিয়ে এ মাসের ক্রয়, বিক্রয়, স্টক মূল্য, পণ্যের সংখ্যা ও লাভ-লস আপডেট অথবা পুরা হিসাব শূন্য (০) করুন।"
                                    else
                                        "Password-protected editing for monthly purchase, sales, stock value, item count, profit/loss, or full reset to zero.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SecondaryTextSlate
                                )
                            }
                        }
                        Button(
                            onClick = { showDataAdjustmentDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("open_data_adjustment_dialog_btn")
                        ) {
                            Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "এডিট ও রিসেট খুলুন" else "Open Edit & Reset",
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                        }
                    }
                }
            }
        }
    }

    if (showDataAdjustmentDialog) {
        DataAdjustmentAndResetDialog(
            vm = vm,
            state = state,
            languageCode = userPrefs.languageCode,
            onDismiss = { showDataAdjustmentDialog = false }
        )
    }

    if (showAddSalesmanDialog) {
        AddSalesmanDialog(
            vm = vm,
            state = state,
            languageCode = userPrefs.languageCode,
            onDismiss = { showAddSalesmanDialog = false }
        )
    }

    editingMember?.let { member ->
        EditSalesmanPermissionsDialog(
            member = member,
            isBusy = state.isBusy,
            languageCode = userPrefs.languageCode,
            onSave = { updatedPerms ->
                vm.updateMemberPermissions(member.id, member.roleId, updatedPerms) {
                    editingMember = null
                }
            },
            onDismiss = { editingMember = null }
        )
    }

    if (showWebQrScanner) {
        WebQrLoginDialog(
            languageCode = userPrefs.languageCode,
            ownerDisplayName = ownerDisplayName,
            ownerDisplayPhone = ownerDisplayPhone,
            shopName = state.activeBusiness?.name.orEmpty(),
            webQrState = webQrState,
            onQrScanned = { rawCode -> vm.submitWebQrLogin(rawCode) },
            onRetryScan = { vm.resetWebQrLoginState() },
            onDismiss = {
                showWebQrScanner = false
                if (webQrState !is WebQrLoginState.Success) {
                    vm.resetWebQrLoginState()
                }
            }
        )
    }

    if (showAddShopDialog) {
        AddShopAccountDialog(
            initialPhone = addShopPrefillPhone,
            infoBanner = addShopInfoBanner,
            isBn = isBn,
            onSubmit = { phone, password, onDone, onFail ->
                vm.addAndSwitchShopAccount(
                    phone = phone,
                    password = password,
                    isBn = isBn,
                    onSuccess = {
                        onDone()
                        showAddShopDialog = false
                        android.widget.Toast.makeText(
                            settingsCtx,
                            if (isBn) "নতুন দোকানে সফলভাবে সুইচ হয়েছে" else "Added and switched to new shop",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    onError = onFail
                )
            },
            onDismiss = { showAddShopDialog = false }
        )
    }

    removeShopTarget?.let { target ->
        val displayName = target.shopName.ifBlank { target.phone }
        AlertDialog(
            onDismissRequest = { removeShopTarget = null },
            title = {
                Text(
                    text = if (isBn) "সেভ করা দোকান সরাবেন?" else "Remove Saved Shop?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "\"$displayName\" অ্যাপের সুইচ তালিকা থেকে সরানো হবে। পরবর্তীতে চাইলে আইডি ও পাসওয়ার্ড দিয়ে আবার যোগ করতে পারবেন।"
                    } else {
                        "\"$displayName\" will be removed from the quick-switch list. You can add it again later with ID and password."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.removeSavedShopAccount(target.userId)
                        removeShopTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White)
                ) {
                    Text(if (isBn) "সরান" else "Remove", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { removeShopTarget = null }) {
                    Text(t.cancel)
                }
            }
        )
    }
}

@Composable
private fun AddShopAccountDialog(
    initialPhone: String,
    infoBanner: String?,
    isBn: Boolean,
    onSubmit: (phone: String, password: String, onDone: () -> Unit, onFail: (String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var phone by remember(initialPhone) { mutableStateOf(initialPhone) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBn) "নতুন দোকান লগইন" else "Add New Shop Login",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryBlue
                )
                IconButton(onClick = { if (!isSubmitting) onDismiss() }) {
                    Icon(Icons.Rounded.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!infoBanner.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = WarningAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = infoBanner,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else {
                    Text(
                        text = if (isBn) {
                            "নতুন দোকানের মোবাইল নম্বর ও পাসওয়ার্ড দিন। লগইন হলে এটি সেভ থাকবে এবং পরবর্তীতে পাসওয়ার্ড ছাড়াই সুইচ করতে পারবেন।"
                        } else {
                            "Enter the phone number and password of your other shop. It will stay saved for one-tap switching."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = phone,
                    onValueChange = {
                        phone = it
                        localError = null
                    },
                    label = { Text(if (isBn) "দোকানের আইডি (মোবাইল নম্বর)" else "Shop ID (Phone Number)") },
                    leadingIcon = { Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = PrimaryBlue) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().testTag("add_shop_phone_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        localError = null
                    },
                    label = { Text(if (isBn) "পাসওয়ার্ড" else "Password") },
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = PrimaryBlue) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag("add_shop_password_input")
                )

                if (!localError.isNullOrBlank()) {
                    Text(
                        text = localError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorRed,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    localError = null
                    isSubmitting = true
                    onSubmit(
                        phone.trim(),
                        password,
                        { isSubmitting = false },
                        { err ->
                            isSubmitting = false
                            localError = err
                        }
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                modifier = Modifier.testTag("confirm_add_shop_login_btn")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(if (isBn) "লগইন ও সেভ করুন" else "Login & Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(enabled = !isSubmitting, onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
fun AddSalesmanDialog(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String,
    onDismiss: () -> Unit
) {
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var permissions by remember { mutableStateOf(SalesmanPermissions.defaultSalesmanMap()) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(t.addSalesman, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = t.close)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    if (isBn)
                        "সেলসম্যানের নাম, মোবাইল নম্বর ও পাসওয়ার্ড দিয়ে নিচে থেকে নির্ধারণ করুন সে কোন কোন কার্ড, স্টক, রিপোর্ট, লোগো, থিম ও ভাষা ব্যবহার করতে পারবে।"
                    else
                        "Enter salesman's name, mobile & password, then configure exactly which dashboard cards, modules, logo, theme & language they can access.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it; localError = null },
                    label = { Text(t.salesmanNameReq) },
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("salesman_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it; localError = null },
                    label = { Text(t.salesmanPhoneReq) },
                    leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("salesman_phone_input")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; localError = null },
                    label = { Text(t.salesmanPassReq) },
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = t.passwordLabel
                            )
                        }
                    },
                    visualTransformation = if (showPassword) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("salesman_password_input")
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SalesmanPermissionsEditor(
                    permissions = permissions,
                    onPermissionsChange = { permissions = it },
                    languageCode = languageCode
                )

                if (!localError.isNullOrBlank()) {
                    Text(localError.orEmpty(), color = ErrorRed, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        fullName.isBlank() -> localError = if (isBn) "সেলসম্যানের নাম লিখুন" else "Please enter salesman name"
                        !com.example.core.util.PhoneUtils.isValid(phone) -> localError = if (isBn) "সঠিক ১১ ডিজিটের মোবাইল নম্বর দিন" else "Enter valid mobile number"
                        password.length < 6 -> localError = if (isBn) "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে" else "Password must be at least 6 characters"
                        else -> vm.createSalesmanAccount(fullName, phone, password, customPermissions = permissions, onSuccess = onDismiss)
                    }
                },
                enabled = !state.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                modifier = Modifier.testTag("save_salesman_btn")
            ) {
                if (state.isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text(t.createSalesmanBtn, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(t.cancel)
            }
        }
    )
}

@Composable
fun SuperAdminScreen(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    languageCode: String = "bn",
    onLogout: () -> Unit = { vm.logout() }
) {
    AdminPanelScreen(
        vm = vm,
        state = state,
        languageCode = languageCode,
        onLogout = onLogout
    )
}
