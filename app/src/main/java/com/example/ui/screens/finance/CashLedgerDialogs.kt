package com.example.ui.screens.finance

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.core.data.CashDepositChannel
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.ui.components.BusinessDatePickerDialog
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.SecondaryTextSlate
import com.example.ui.theme.SuccessGreen
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCashInSheet(
    currentCashBalance: Double,
    languageCode: String,
    onSave: (amount: Double, note: String, dateKey: String) -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var amountStr by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var dateKey by remember { mutableStateOf(DateUtils.todayKey()) }
    var showDatePicker by remember { mutableStateOf(false) }

    val parsedAmount = CurrencyFormatter.parseAmount(amountStr) ?: 0.0
    val isValid = parsedAmount > 0.0
    val previewBalance = currentCashBalance + parsedAmount.coerceAtLeast(0.0)
    val onTheme = if (PrimaryBlue.luminance() > 0.55f) Color(0xFF1C1917) else Color.White

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(SuccessGreen.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.AddCard,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isBn) "ক্যাশ যোগ করুন" else "Add Cash",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isBn) "সরাসরি ক্যাশে টাকা যুক্ত করুন" else "Add money directly to cash",
                            fontSize = 11.sp,
                            color = SecondaryTextSlate
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = if (isBn) "বন্ধ" else "Close")
                }
            }

            OutlinedTextField(
                value = amountStr,
                onValueChange = { amountStr = it },
                label = { Text(if (isBn) "পরিমাণ (৳) *" else "Amount (৳) *", fontSize = 12.sp) },
                placeholder = { Text("0", fontSize = 13.sp) },
                leadingIcon = {
                    Text(
                        "৳",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cash_in_amount_input")
            )

            // Quick amount chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(500, 1000, 2000, 5000).forEach { preset ->
                    Surface(
                        onClick = { amountStr = preset.toString() },
                        shape = RoundedCornerShape(10.dp),
                        color = PrimaryBlue.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.2f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(
                                text = "+${DateUtils.localizeDigits(preset.toString(), languageCode)}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(if (isBn) "বিবরণ / উৎস (ঐচ্ছিক)" else "Source / Note (Optional)", fontSize = 12.sp) },
                placeholder = {
                    Text(
                        if (isBn) "যেমন: মূলধন, মালিকের জমা" else "e.g. Opening cash, owner top-up",
                        fontSize = 12.sp
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Surface(
                onClick = { showDatePicker = true },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CalendarToday,
                            contentDescription = null,
                            tint = PrimaryBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = DateUtils.displayDatePretty(dateKey, languageCode),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = if (isBn) "পরিবর্তন" else "Change",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SuccessGreen.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "নতুন ক্যাশ ব্যালেন্স" else "New Cash Balance",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = CurrencyFormatter.bdtLocalized(previewBalance, languageCode),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = SuccessGreen
                    )
                }
            }

            Button(
                onClick = { onSave(parsedAmount, note, dateKey) },
                enabled = isValid,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryBlue,
                    contentColor = onTheme
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("cash_in_dialog_save")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBn) "ক্যাশে যোগ করুন" else "Save Cash In",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (showDatePicker) {
        BusinessDatePickerDialog(
            initialDateKey = dateKey,
            confirmLabel = if (isBn) "ঠিক আছে" else "Done",
            cancelLabel = if (isBn) "বাতিল" else "Cancel",
            onDateSelected = { dateKey = it },
            onDismiss = { showDatePicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashDepositSheet(
    currentCashBalance: Double,
    languageCode: String,
    onSave: (
        channel: String,
        accountNameOrNumber: String,
        amount: Double,
        transactionId: String,
        note: String,
        receiptUri: Uri?,
        dateKey: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isBn = languageCode == "bn"
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedChannel by remember { mutableStateOf(CashDepositChannel.BANK) }
    var accountField by remember { mutableStateOf("") }
    var amountStr by remember { mutableStateOf("") }
    var transactionId by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var dateKey by remember { mutableStateOf(DateUtils.todayKey()) }
    var showDatePicker by remember { mutableStateOf(false) }

    var receiptUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) receiptUri = uri
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && pendingCameraUri != null) {
            receiptUri = pendingCameraUri
        }
    }

    fun launchCameraCapture() {
        runCatching {
            val dir = File(context.cacheDir, "cash_camera").apply { if (!exists()) mkdirs() }
            val photoFile = File(dir, "deposit_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        }.onFailure {
            Toast.makeText(
                context,
                if (isBn) "ক্যামেরা চালু করা যায়নি।" else "Unable to open camera.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            Toast.makeText(
                context,
                if (isBn) "ছবি তুলতে ক্যামেরার অনুমতি দিন।" else "Camera permission is required to capture receipts.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val parsedAmount = CurrencyFormatter.parseAmount(amountStr) ?: 0.0
    val remainingCash = currentCashBalance - parsedAmount.coerceAtLeast(0.0)
    val needsAccount = selectedChannel != CashDepositChannel.HAND && selectedChannel != CashDepositChannel.OTHER
    val isValid = parsedAmount > 0.0 && (!needsAccount || accountField.trim().isNotEmpty())
    val onTheme = if (PrimaryBlue.luminance() > 0.55f) Color(0xFF1C1917) else Color.White

    val accountLabel = when (selectedChannel) {
        CashDepositChannel.BANK -> if (isBn) "ব্যাংকের নাম *" else "Bank Name *"
        CashDepositChannel.BKASH -> if (isBn) "বিকাশ নম্বর *" else "bKash Number *"
        CashDepositChannel.NAGAD -> if (isBn) "নগদ নম্বর *" else "Nagad Number *"
        CashDepositChannel.ROCKET -> if (isBn) "রকেট নম্বর *" else "Rocket Number *"
        CashDepositChannel.HAND -> if (isBn) "কার কাছে দিয়েছেন (ঐচ্ছিক)" else "Recipient (Optional)"
        CashDepositChannel.OTHER -> if (isBn) "বিবরণ / মাধ্যম (ঐচ্ছিক)" else "Account / Details (Optional)"
    }
    val accountHint = when (selectedChannel) {
        CashDepositChannel.BANK -> if (isBn) "যেমন: ইসলামী ব্যাংক, ডাচ-বাংলা" else "e.g. Islami Bank, DBBL"
        CashDepositChannel.BKASH,
        CashDepositChannel.NAGAD,
        CashDepositChannel.ROCKET -> if (isBn) "০১XXXXXXXXX" else "01XXXXXXXXX"
        CashDepositChannel.HAND -> if (isBn) "যেমন: মালিক, ম্যানেজার" else "e.g. Owner, Manager"
        CashDepositChannel.OTHER -> if (isBn) "মাধ্যমের নাম লিখুন" else "Enter channel or note"
    }
    val isPhoneKeyboard = selectedChannel == CashDepositChannel.BKASH ||
        selectedChannel == CashDepositChannel.NAGAD ||
        selectedChannel == CashDepositChannel.ROCKET

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(PrimaryBlue.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.AccountBalance,
                            contentDescription = null,
                            tint = PrimaryBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isBn) "ক্যাশ জমা দিন" else "Deposit Cash",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isBn) "হাতে হাতে, ব্যাংক, বিকাশ, নগদ বা রকেটে জমা" else "Hand cash, Bank, bKash, Nagad, or Rocket",
                            fontSize = 11.sp,
                            color = SecondaryTextSlate
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = if (isBn) "বন্ধ" else "Close")
                }
            }

            // Channel selector grid (2 rows × 3 columns)
            Text(
                text = if (isBn) "জমার মাধ্যম নির্বাচন করুন" else "Select Channel",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = SecondaryTextSlate
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CashDepositChannel.entries.chunked(3).forEach { rowChannels ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowChannels.forEach { channel ->
                            val selected = selectedChannel == channel
                            val chipBg = if (selected) PrimaryBlue else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            val chipFg = if (selected) onTheme else MaterialTheme.colorScheme.onSurface
                            Surface(
                                onClick = {
                                    if (selectedChannel != channel) {
                                        selectedChannel = channel
                                        accountField = ""
                                        if (channel == CashDepositChannel.HAND) {
                                            transactionId = ""
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(11.dp),
                                color = chipBg,
                                border = BorderStroke(
                                    width = if (selected) 1.2.dp else 1.dp,
                                    color = if (selected) PrimaryBlue else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("deposit_channel_${channel.key}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = depositChannelIcon(channel),
                                        contentDescription = null,
                                        tint = chipFg,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = channel.label(isBn),
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = chipFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Dynamic Bank Name / Mobile Number input
            OutlinedTextField(
                value = accountField,
                onValueChange = { accountField = it },
                label = { Text(accountLabel, fontSize = 12.sp) },
                placeholder = { Text(accountHint, fontSize = 12.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = if (isPhoneKeyboard) Icons.Rounded.PhoneAndroid else Icons.Rounded.AccountBalance,
                        contentDescription = null,
                        tint = PrimaryBlue,
                        modifier = Modifier.size(18.dp)
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (isPhoneKeyboard) KeyboardType.Phone else KeyboardType.Text
                ),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("deposit_account_input")
            )

            // Amount input
            OutlinedTextField(
                value = amountStr,
                onValueChange = { amountStr = it },
                label = { Text(if (isBn) "পরিমাণ (৳) *" else "Amount (৳) *", fontSize = 12.sp) },
                placeholder = { Text("0", fontSize = 13.sp) },
                leadingIcon = {
                    Text(
                        "৳",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("deposit_amount_input")
            )

            // Optional Transaction ID (hidden for hand cash deposits)
            if (selectedChannel != CashDepositChannel.HAND) {
                OutlinedTextField(
                    value = transactionId,
                    onValueChange = { transactionId = it },
                    label = { Text(if (isBn) "ট্রানজেকশন আইডি (ঐচ্ছিক)" else "Transaction ID (Optional)", fontSize = 12.sp) },
                    placeholder = { Text(if (isBn) "যেমন: TXN123456" else "e.g. TXN123456", fontSize = 12.sp) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Tag,
                            contentDescription = null,
                            tint = SecondaryTextSlate,
                            modifier = Modifier.size(17.dp)
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("deposit_txid_input")
                )
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(if (isBn) "নোট / বিবরণ (ঐচ্ছিক)" else "Note (Optional)", fontSize = 12.sp) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Optional Document / Receipt Photo (Camera + Gallery)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isBn) "ডকুমেন্ট / রশিদ ছবি (ঐচ্ছিক)" else "Document / Receipt Photo (Optional)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (receiptUri != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.06f))
                        ) {
                            AsyncImage(
                                model = receiptUri,
                                contentDescription = if (isBn) "সংযুক্ত রশিদ" else "Attached receipt",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            IconButton(
                                onClick = { receiptUri = null },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = if (isBn) "ছবি মুছুন" else "Remove photo",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) launchCameraCapture()
                                else cameraPermLauncher.launch(Manifest.permission.CAMERA)
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("cash_deposit_camera_btn")
                        ) {
                            Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "ক্যামেরা" else "Camera",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("cash_deposit_gallery_btn")
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "গ্যালারি" else "Gallery",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Date selector
            Surface(
                onClick = { showDatePicker = true },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CalendarToday,
                            contentDescription = null,
                            tint = PrimaryBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = DateUtils.displayDatePretty(dateKey, languageCode),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = if (isBn) "পরিবর্তন" else "Change",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                }
            }

            // Live remaining cash summary
            val isNegative = remainingCash < 0.0
            val remColor = if (isNegative) ErrorRed else PrimaryBlue
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = remColor.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, remColor.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isBn) "জমার পর অবশিষ্ট ক্যাশ" else "Cash After Deposit",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isNegative) {
                            Text(
                                text = if (isBn) "বর্তমান ক্যাশের চেয়ে বেশি" else "Exceeds current cash",
                                fontSize = 10.sp,
                                color = ErrorRed
                            )
                        }
                    }
                    Text(
                        text = CurrencyFormatter.bdtLocalized(remainingCash, languageCode),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = remColor
                    )
                }
            }

            Button(
                onClick = {
                    onSave(
                        selectedChannel.key,
                        accountField,
                        parsedAmount,
                        if (selectedChannel == CashDepositChannel.HAND) "" else transactionId,
                        note,
                        receiptUri,
                        dateKey
                    )
                },
                enabled = isValid,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryBlue,
                    contentColor = onTheme
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("cash_deposit_dialog_save")
            ) {
                Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBn) "জমা সাবমিট করুন" else "Submit Deposit",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (showDatePicker) {
        BusinessDatePickerDialog(
            initialDateKey = dateKey,
            confirmLabel = if (isBn) "ঠিক আছে" else "Done",
            cancelLabel = if (isBn) "বাতিল" else "Cancel",
            onDateSelected = { dateKey = it },
            onDismiss = { showDatePicker = false }
        )
    }
}

@Composable
fun CashReceiptPreviewDialog(
    imagePath: String,
    title: String,
    subtitle: String,
    languageCode: String,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val model: Any = remember(imagePath) {
        if (imagePath.startsWith("http://", ignoreCase = true) ||
            imagePath.startsWith("https://", ignoreCase = true)
        ) imagePath else File(imagePath)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss)
        ) {
            AsyncImage(
                model = model,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 72.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = if (isBn) "বন্ধ" else "Close",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

internal fun depositChannelIcon(channel: CashDepositChannel) = when (channel) {
    CashDepositChannel.BANK -> Icons.Rounded.AccountBalance
    CashDepositChannel.BKASH -> Icons.Rounded.PhoneAndroid
    CashDepositChannel.NAGAD -> Icons.Rounded.Payments
    CashDepositChannel.ROCKET -> Icons.Rounded.RocketLaunch
    CashDepositChannel.HAND -> Icons.Rounded.Handshake
    CashDepositChannel.OTHER -> Icons.Rounded.SwapHoriz
}
