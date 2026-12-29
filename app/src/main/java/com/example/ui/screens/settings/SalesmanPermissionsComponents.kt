package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.BusinessMemberDto
import com.example.core.model.PermissionGroup
import com.example.core.model.SalesmanPermissions
import com.example.core.util.DateUtils
import com.example.core.util.L10n
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.SuccessGreen

@Composable
fun SalesmanPermissionsEditor(
    permissions: Map<String, Boolean>,
    onPermissionsChange: (Map<String, Boolean>) -> Unit,
    languageCode: String,
    modifier: Modifier = Modifier
) {
    val isBn = languageCode == "bn"
    val enabledCount = SalesmanPermissions.ALL_ITEMS.count { permissions[it.key] == true }
    val totalCount = SalesmanPermissions.ALL_ITEMS.size

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header + count badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isBn) "কোন কোন এক্সেস পাবে নির্বাচন করুন" else "Select Allowed Access",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = PrimaryBlue,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = PrimaryBlue.copy(alpha = 0.12f)
            ) {
                Text(
                    text = if (isBn)
                        "${DateUtils.localizeDigits(enabledCount.toString(), languageCode)}/${DateUtils.localizeDigits(totalCount.toString(), languageCode)} চালু"
                    else
                        "$enabledCount/$totalCount ON",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryBlue,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        // Quick preset chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(
                onClick = { onPermissionsChange(SalesmanPermissions.defaultSalesmanMap()) },
                label = { Text(if (isBn) "ডিফল্ট" else "Default", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("perm_preset_default")
            )
            AssistChip(
                onClick = { onPermissionsChange(SalesmanPermissions.allEnabledMap()) },
                label = { Text(if (isBn) "সব চালু" else "Allow All", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = SuccessGreen) },
                modifier = Modifier.testTag("perm_preset_all")
            )
            AssistChip(
                onClick = { onPermissionsChange(SalesmanPermissions.allDisabledMap()) },
                label = { Text(if (isBn) "সব বন্ধ (ভাষা ছাড়া)" else "Minimal", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(16.dp), tint = ErrorRed) },
                modifier = Modifier.testTag("perm_preset_min")
            )
        }

        PermissionGroup.entries.forEach { group ->
            val items = remember(group) { SalesmanPermissions.ALL_ITEMS.filter { it.group == group } }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) group.labelBn else group.labelEn,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PrimaryBlue
                        )
                        val groupOn = items.count { permissions[it.key] == true }
                        Text(
                            text = if (isBn)
                                "${DateUtils.localizeDigits(groupOn.toString(), languageCode)}/${DateUtils.localizeDigits(items.size.toString(), languageCode)}"
                            else
                                "$groupOn/${items.size}",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    items.forEachIndexed { idx, item ->
                        val checked = permissions[item.key] == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    onPermissionsChange(permissions + (item.key to !checked))
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("perm_row_${item.key}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) item.labelBn else item.labelEn,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isBn) item.descBn else item.descEn,
                                    fontSize = 10.sp,
                                    lineHeight = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = checked,
                                onCheckedChange = { isOn ->
                                    onPermissionsChange(permissions + (item.key to isOn))
                                },
                                modifier = Modifier.testTag("perm_switch_${item.key}")
                            )
                        }
                        if (idx < items.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EditSalesmanPermissionsDialog(
    member: BusinessMemberDto,
    isBusy: Boolean,
    languageCode: String,
    onSave: (Map<String, Boolean>) -> Unit,
    onDismiss: () -> Unit
) {
    val t = L10n.of(languageCode)
    val isBn = languageCode == "bn"
    var perms by remember(member.id) {
        mutableStateOf(SalesmanPermissions.effectiveMap(member.roleId, member.customPermissions))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "সেলসম্যানের এক্সেস সেটিংস" else "Salesman Access Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                    Text(
                        text = buildString {
                            append(member.staffName.ifBlank { member.userId.take(8) })
                            if (member.staffPhone.isNotBlank()) append(" • ${member.staffPhone}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = t.close)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isBn)
                        "এই সেলসম্যান অ্যাপে কোন কোন কার্ড ও ফিচার দেখতে বা ব্যবহার করতে পারবে তা চালু/বন্ধ করুন। প্রতিটি সেলসম্যানের এক্সেস আলাদাভাবে সেট করা যাবে।"
                    else
                        "Toggle which dashboard cards and features this salesman can see or use. Each salesman can have independent permissions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SalesmanPermissionsEditor(
                    permissions = perms,
                    onPermissionsChange = { perms = it },
                    languageCode = languageCode
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(perms) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                modifier = Modifier.testTag("save_salesman_permissions_btn")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text(if (isBn) "এক্সেস সেভ করুন" else "Save Access", fontWeight = FontWeight.Bold)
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
