package com.example.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.util.DateUtils
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.SuccessGreen
import com.example.ui.viewmodel.HisabNexaUiState
import com.example.ui.viewmodel.HisabNexaViewModel
import kotlin.math.roundToInt

private const val MAX_APK_BYTES = 250L * 1024L * 1024L

private const val SUPABASE_APK_BUCKET_SQL = """INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES ('app-releases', 'app-releases', TRUE, 52428800, ARRAY['application/vnd.android.package-archive','application/octet-stream'])
ON CONFLICT (id) DO UPDATE SET public = TRUE, file_size_limit = EXCLUDED.file_size_limit, allowed_mime_types = EXCLUDED.allowed_mime_types;

DROP POLICY IF EXISTS storage_apk_read ON storage.objects;
CREATE POLICY storage_apk_read ON storage.objects FOR SELECT USING (bucket_id = 'app-releases');

DROP POLICY IF EXISTS storage_apk_insert ON storage.objects;
CREATE POLICY storage_apk_insert ON storage.objects FOR INSERT WITH CHECK (auth.role() = 'authenticated' AND bucket_id = 'app-releases');

DROP POLICY IF EXISTS storage_apk_update ON storage.objects;
CREATE POLICY storage_apk_update ON storage.objects FOR UPDATE USING (auth.role() = 'authenticated' AND bucket_id = 'app-releases');

DROP POLICY IF EXISTS storage_apk_delete ON storage.objects;
CREATE POLICY storage_apk_delete ON storage.objects FOR DELETE USING (auth.role() = 'authenticated' AND bucket_id = 'app-releases');"""

@Composable
internal fun AdminApkReleaseSection(
    vm: HisabNexaViewModel,
    state: HisabNexaUiState,
    isBn: Boolean,
    palette: AdminPalette
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    val activeApk = state.activeApkRelease
    var publishMode by remember { mutableIntStateOf(0) } // 0 = file upload, 1 = direct URL
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedName by remember { mutableStateOf("") }
    var selectedSize by remember { mutableLongStateOf(0L) }
    var pickerError by remember { mutableStateOf<String?>(null) }
    var releaseNotes by remember { mutableStateOf(activeApk?.releaseNotes.orEmpty()) }
    var externalUrl by remember { mutableStateOf("") }
    var externalFileName by remember { mutableStateOf("HisabNexa.apk") }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(activeApk?.downloadUrl) {
        if (releaseNotes.isBlank() && !activeApk?.releaseNotes.isNullOrBlank()) {
            releaseNotes = activeApk?.releaseNotes.orEmpty()
        }
    }

    val apkPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        vm.adminClearApkUploadError()
        val (name, size) = queryDocumentMeta(context, uri)
        val cleanName = name.trim()
        when {
            !cleanName.lowercase().endsWith(".apk") -> {
                selectedUri = null
                selectedName = ""
                selectedSize = 0L
                pickerError = if (isBn) "শুধুমাত্র .apk ফাইল নির্বাচন করুন।" else "Please select a valid .apk file."
            }
            size > MAX_APK_BYTES -> {
                selectedUri = null
                selectedName = ""
                selectedSize = 0L
                pickerError = if (isBn) "APK ফাইলের সাইজ সর্বোচ্চ 250 MB হতে পারবে।" else "APK size must be 250 MB or less."
            }
            else -> {
                selectedUri = uri
                selectedName = cleanName
                selectedSize = size
                pickerError = null
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Current Published APK Card
        item {
            if (activeApk != null && activeApk.downloadUrl.isNotBlank()) {
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth().testTag("admin_active_apk_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(SuccessGreen.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Android,
                                        contentDescription = null,
                                        tint = SuccessGreen,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeApk.fileName.ifBlank { "HisabNexa.apk" },
                                        fontWeight = FontWeight.Bold,
                                        color = palette.ink,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            if (activeApk.fileSizeBytes > 0L) {
                                                append(formatDataBytes(activeApk.fileSizeBytes))
                                            }
                                            if (activeApk.updatedAt.isNotBlank()) {
                                                if (isNotEmpty()) append(" • ")
                                                append(DateUtils.shortDateTime(activeApk.updatedAt))
                                            }
                                        }.ifBlank { if (isBn) "সর্বশেষ ভার্সন" else "Latest release" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.inkMuted
                                    )
                                }
                            }
                            Surface(
                                color = SuccessGreen.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(50)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Verified,
                                        contentDescription = null,
                                        tint = SuccessGreen,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (isBn) "লাইভ" else "Live",
                                        color = SuccessGreen,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (activeApk.releaseNotes.isNotBlank()) {
                            Surface(
                                color = palette.surfaceAlt,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = activeApk.releaseNotes,
                                    color = palette.ink,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Surface(
                            color = palette.surfaceAlt,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Link,
                                    contentDescription = null,
                                    tint = palette.inkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = activeApk.downloadUrl,
                                    color = palette.inkMuted,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        HorizontalDivider(color = palette.border)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(activeApk.downloadUrl))
                                    vm.showMessage(
                                        if (isBn) "ডাউনলোড লিংক কপি হয়েছে।" else "Download link copied."
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, palette.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("admin_apk_copy_link_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    tint = palette.ink,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "কপি" else "Copy",
                                    color = palette.ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    openSafeDownloadUrl(
                                        context = context,
                                        url = activeApk.downloadUrl,
                                        onError = { vm.showError(it) },
                                        isBn = isBn
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, palette.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("admin_apk_open_link_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    tint = palette.ink,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "ডাউনলোড" else "Download",
                                    color = palette.ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }

                        Button(
                            onClick = { showDeleteConfirm = true },
                            enabled = !state.isUploadingApk && !state.isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ErrorRed.copy(alpha = 0.12f),
                                contentColor = ErrorRed
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("admin_apk_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = ErrorRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "APK ডিলিট করুন" else "Delete APK",
                                color = ErrorRed,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth().testTag("admin_no_apk_card")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(palette.surfaceAlt),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Android,
                                contentDescription = null,
                                tint = palette.inkMuted,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "কোনো APK আপলোড করা নেই" else "No APK Uploaded Yet",
                                color = palette.ink,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = if (isBn) "নিচ থেকে .apk ফাইল আপলোড করুন অথবা সরাসরি ডাউনলোড লিংক সেভ করুন।"
                                else "Upload a .apk file below or save a direct download link for the website.",
                                color = palette.inkMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        // Upload / Update Form Card
        item {
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (activeApk != null) {
                            if (isBn) "নতুন APK আপডেট করুন" else "Update Published APK"
                        } else {
                            if (isBn) "নতুন APK আপলোড করুন" else "Upload New APK"
                        },
                        color = palette.ink,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )

                    // Mode Switcher: File Upload vs Direct URL
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceAlt)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val modes = listOf(
                            0 to (if (isBn) "ফাইল আপলোড" else "Upload File"),
                            1 to (if (isBn) "সরাসরি লিংক" else "Direct Link")
                        )
                        modes.forEach { (idx, title) ->
                            val selected = publishMode == idx
                            Surface(
                                color = if (selected) palette.pillBg else Color.Transparent,
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable(enabled = !state.isUploadingApk) {
                                        publishMode = idx
                                        vm.adminClearApkUploadError()
                                    }
                                    .testTag("admin_apk_mode_$idx")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text(
                                        text = title,
                                        color = if (selected) palette.pillText else palette.inkMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Inline Upload Error Card with 1-tap SQL Copy on Supabase limit error
                    val uploadError = state.apkUploadError
                    if (!uploadError.isNullOrBlank()) {
                        val showSqlHelper = uploadError.contains("app-releases", ignoreCase = true) ||
                            uploadError.contains("সীমা", ignoreCase = true) ||
                            uploadError.contains("413", ignoreCase = true) ||
                            uploadError.contains("বাকেট", ignoreCase = true)
                        Surface(
                            color = ErrorRed.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth().testTag("admin_apk_error_banner")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = ErrorRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = uploadError,
                                        color = ErrorRed,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { vm.adminClearApkUploadError() }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = if (isBn) "বন্ধ করুন" else "Dismiss",
                                            tint = ErrorRed,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (showSqlHelper) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(SUPABASE_APK_BUCKET_SQL))
                                                vm.showMessage(
                                                    if (isBn) "Supabase SQL কপি হয়েছে — SQL Editor-এ রান করুন।"
                                                    else "Bucket SQL copied — run in Supabase SQL Editor."
                                                )
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f)),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.heightIn(min = 40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = null,
                                                tint = ErrorRed,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = if (isBn) "বাকেট SQL কপি করুন" else "Copy Bucket SQL",
                                                color = ErrorRed,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                publishMode = 1
                                                vm.adminClearApkUploadError()
                                            }
                                        ) {
                                            Text(
                                                text = if (isBn) "লিংক ব্যবহার করুন" else "Use Link",
                                                color = palette.ink,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (publishMode == 0) {
                        OutlinedButton(
                            onClick = {
                                if (!state.isUploadingApk) {
                                    apkPickerLauncher.launch(arrayOf("*/*"))
                                }
                            },
                            enabled = !state.isUploadingApk,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("admin_apk_pick_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.UploadFile,
                                contentDescription = null,
                                tint = palette.ink,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (selectedUri != null) {
                                    if (isBn) "অন্য APK ফাইল পরিবর্তন করুন" else "Change Selected APK"
                                } else {
                                    if (isBn) ".apk ফাইল নির্বাচন করুন" else "Choose .apk File"
                                },
                                color = palette.ink,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }

                        if (pickerError != null) {
                            Text(
                                text = pickerError.orEmpty(),
                                color = ErrorRed,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        if (selectedUri != null) {
                            Surface(
                                color = palette.surfaceAlt,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, palette.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Android,
                                        contentDescription = null,
                                        tint = SuccessGreen,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = selectedName,
                                            color = palette.ink,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (selectedSize > 0L) {
                                            Text(
                                                text = formatDataBytes(selectedSize),
                                                color = palette.inkMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            selectedUri = null
                                            selectedName = ""
                                            selectedSize = 0L
                                            pickerError = null
                                        },
                                        enabled = !state.isUploadingApk
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = if (isBn) "ফাইল বাদ দিন" else "Clear file",
                                            tint = palette.inkMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = externalUrl,
                            onValueChange = { externalUrl = it },
                            enabled = !state.isBusy,
                            label = {
                                Text(if (isBn) "সরাসরি APK ডাউনলোড লিংক (https://...)" else "Direct APK Download URL")
                            },
                            placeholder = {
                                Text("https://example.com/HisabNexa.apk")
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.ink,
                                unfocusedBorderColor = palette.border,
                                focusedTextColor = palette.ink,
                                unfocusedTextColor = palette.ink,
                                focusedLabelColor = palette.ink,
                                unfocusedLabelColor = palette.inkMuted,
                                cursorColor = palette.ink
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_apk_external_url_input")
                        )
                        OutlinedTextField(
                            value = externalFileName,
                            onValueChange = { externalFileName = it },
                            enabled = !state.isBusy,
                            label = {
                                Text(if (isBn) "অ্যাপ/ফাইলের নাম" else "APK File Name")
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.ink,
                                unfocusedBorderColor = palette.border,
                                focusedTextColor = palette.ink,
                                unfocusedTextColor = palette.ink,
                                focusedLabelColor = palette.ink,
                                unfocusedLabelColor = palette.inkMuted,
                                cursorColor = palette.ink
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = releaseNotes,
                        onValueChange = { releaseNotes = it },
                        enabled = !state.isUploadingApk,
                        label = {
                            Text(if (isBn) "আপডেট বিবরণ / টেক্সট (ভার্সন নোট)" else "Release Notes / Download Text")
                        },
                        placeholder = {
                            Text(
                                if (isBn) "যেমন: ভার্সন 2.1 — নতুন বারকোড ও দ্রুত সিঙ্ক সুবিধা যুক্ত হয়েছে।"
                                else "e.g., Version 2.1 — faster sync and barcode generator."
                            )
                        },
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.ink,
                            unfocusedBorderColor = palette.border,
                            focusedTextColor = palette.ink,
                            unfocusedTextColor = palette.ink,
                            focusedLabelColor = palette.ink,
                            unfocusedLabelColor = palette.inkMuted,
                            cursorColor = palette.ink
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_apk_notes_input")
                    )

                    if (state.isUploadingApk) {
                        val pct = (state.apkUploadProgress * 100f).roundToInt().coerceIn(0, 100)
                        val sentLabel = if (state.apkUploadTotalBytes > 0L) {
                            "${formatDataBytes(state.apkUploadSentBytes)} / ${formatDataBytes(state.apkUploadTotalBytes)}"
                        } else {
                            "$pct%"
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = when {
                                        pct >= 99 -> if (isBn) "সার্ভারে যাচাই হচ্ছে..." else "Finalizing on server..."
                                        else -> if (isBn) "আপলোড হচ্ছে... ($sentLabel)" else "Uploading... ($sentLabel)"
                                    },
                                    color = palette.ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "$pct%",
                                    color = palette.inkMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            LinearProgressIndicator(
                                progress = { state.apkUploadProgress.coerceIn(0f, 1f) },
                                color = palette.ink,
                                trackColor = palette.border,
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                            )
                        }
                    }

                    if (publishMode == 0) {
                        Button(
                            onClick = {
                                val uri = selectedUri ?: return@Button
                                vm.adminUploadApkRelease(
                                    context = context,
                                    uri = uri,
                                    fileName = selectedName,
                                    fileSizeBytes = selectedSize,
                                    releaseNotes = releaseNotes,
                                    onDone = {
                                        selectedUri = null
                                        selectedName = ""
                                        selectedSize = 0L
                                        pickerError = null
                                    }
                                )
                            },
                            enabled = selectedUri != null && !state.isUploadingApk && !state.isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.pillBg,
                                contentColor = palette.pillText
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("admin_apk_upload_button")
                        ) {
                            if (state.isUploadingApk) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = palette.pillText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isBn) "আপলোড হচ্ছে..." else "Uploading...",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CloudUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (activeApk != null) {
                                        if (isBn) "নতুন APK আপডেট করুন" else "Update APK"
                                    } else {
                                        if (isBn) "APK আপলোড করুন" else "Upload APK"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                vm.adminSaveExternalApkLink(
                                    downloadUrl = externalUrl,
                                    releaseNotes = releaseNotes,
                                    fileName = externalFileName,
                                    onDone = { externalUrl = "" }
                                )
                            },
                            enabled = externalUrl.trim().isNotEmpty() && !state.isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.pillBg,
                                contentColor = palette.pillText
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("admin_apk_save_link_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Save,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "ডাউনলোড লিংক সেভ করুন" else "Save Download Link",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // Info note for website integration
        item {
            Surface(
                color = palette.surfaceAlt,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = palette.inkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isBn) {
                            "ফাইল আপলোড করার আগে বাকেটের সীমা যাচাই করা হয়—তাই সীমা কম থাকলে অযথা লোডিং না হয়ে সাথে সাথে জানাবে। আপডেট বা ডিলিট করলে ডাউনলোড লিংকও সাথে সাথে আপডেট/মুছে যাবে।"
                        } else {
                            "Bucket limits are checked before uploading so oversized files fail instantly without repeated loading. Updating or deleting immediately updates or removes the live download link."
                        },
                        color = palette.inkMuted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = palette.surface,
            titleContentColor = palette.ink,
            textContentColor = palette.inkMuted,
            title = {
                Text(
                    text = if (isBn) "APK ডিলিট করবেন?" else "Delete APK?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "বর্তমান আপলোড করা APK ফাইল এবং ওয়েবসাইটের ডাউনলোড লিংক স্থায়ীভাবে মুছে ফেলা হবে। নিশ্চিত কি?"
                    } else {
                        "This will permanently remove the uploaded APK file and clear its download link."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        vm.adminDeleteApkRelease()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                    modifier = Modifier.testTag("admin_apk_delete_confirm_button")
                ) {
                    Text(if (isBn) "হ্যাঁ, ডিলিট করুন" else "Yes, Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel", color = palette.ink)
                }
            }
        )
    }
}

private fun queryDocumentMeta(context: Context, uri: Uri): Pair<String, Long> {
    var name = "HisabNexa.apk"
    var size = 0L
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        name = cursor.getString(nameIdx).orEmpty().ifBlank { name }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
    }
    return name to size
}

private fun openSafeDownloadUrl(
    context: Context,
    url: String,
    isBn: Boolean,
    onError: (String) -> Unit
) {
    val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull()
    val scheme = parsed?.scheme?.lowercase().orEmpty()
    if (parsed == null || (scheme != "https" && scheme != "http")) {
        onError(if (isBn) "অবৈধ ডাউনলোড লিংক।" else "Invalid download URL.")
        return
    }
    val intent = Intent(Intent.ACTION_VIEW, parsed).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        onError(if (isBn) "লিংক খোলার মতো ব্রাউজার পাওয়া যায়নি।" else "No browser found to open this link.")
    }
}
