package com.example.ui.screens.finance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ExpenseDto
import com.example.core.util.CurrencyFormatter
import com.example.core.util.DateUtils
import com.example.core.util.ExpenseDisplayHelper
import com.example.core.util.L10n
import com.example.ui.components.BusinessDatePickerDialog
import com.example.ui.components.PaymentMethodSelectChip
import com.example.ui.components.hisabBlueChipColors
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.SecondaryTextSlate
import com.example.ui.theme.SkyBlue

private val ExpenseColDate: Dp = 108.dp
private val ExpenseColName: Dp = 148.dp
private val ExpenseColCategory: Dp = 156.dp
private val ExpenseColDesc: Dp = 112.dp
private val ExpenseColAmount: Dp = 94.dp
private val ExpenseColAction: Dp = 104.dp
private val ExpenseTableMinWidth: Dp =
    ExpenseColDate + ExpenseColName + ExpenseColCategory + ExpenseColDesc + ExpenseColAmount + ExpenseColAction + 32.dp

/**
 * Reusable 6-column Daily Expense table matching the requested web design:
 * তারিখ | খরচের নাম | ক্যাটাগরি | বিবরণ | পরিমাণ | অ্যাকশন
 * Supports lockstep horizontal scrolling on compact phones and fills full width on tablets.
 */
@Composable
fun DailyExpenseTable(
    expenses: List<ExpenseDto>,
    languageCode: String,
    onEdit: (ExpenseDto) -> Unit,
    onDelete: (ExpenseDto) -> Unit,
    modifier: Modifier = Modifier,
    useLazyList: Boolean = false,
    emptyMessage: String? = null
) {
    val isBn = languageCode == "bn"
    val isDark = isSystemInDarkTheme() || MaterialTheme.colorScheme.background.red < 0.25f

    val cardBorderColor = if (isDark) MaterialTheme.colorScheme.outline else Color(0xFFF3E2E2)
    val headerBgColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant else Color(0xFFFDF2F2)
    val headerTextColor = if (isDark) SkyBlue else PrimaryBlue
    val dividerColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFF2E6E6)
    val categoryColor = if (isDark) SkyBlue else PrimaryBlue
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else SecondaryTextSlate
    val actionIconTint = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF6B7280)

    val hScrollState = rememberScrollState()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("expense_table_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, cardBorderColor),
        shadowElevation = 1.dp
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val containerWidth = maxWidth
            val needsScroll = containerWidth < ExpenseTableMinWidth
            val tableWidth = if (needsScroll) ExpenseTableMinWidth else containerWidth
            val extraSpace = (tableWidth - ExpenseTableMinWidth).coerceAtLeast(0.dp)

            val dateW = ExpenseColDate + extraSpace * 0.14f
            val nameW = ExpenseColName + extraSpace * 0.24f
            val catW = ExpenseColCategory + extraSpace * 0.24f
            val descW = ExpenseColDesc + extraSpace * 0.18f
            val amtW = ExpenseColAmount + extraSpace * 0.10f
            val actW = ExpenseColAction + extraSpace * 0.10f

            val scrollModifier = if (needsScroll) {
                Modifier.horizontalScroll(hScrollState)
            } else {
                Modifier
            }

            Column(
                modifier = scrollModifier.width(tableWidth)
            ) {
                // Header Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerBgColor)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "তারিখ" else "Date",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = headerTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(dateW).padding(end = 8.dp)
                    )
                    Text(
                        text = if (isBn) "খরচের নাম" else "Expense Name",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = headerTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(nameW).padding(end = 8.dp)
                    )
                    Text(
                        text = if (isBn) "ক্যাটাগরি" else "Category",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = headerTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(catW).padding(end = 8.dp)
                    )
                    Text(
                        text = if (isBn) "বিবরণ" else "Description",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = headerTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(descW).padding(end = 8.dp)
                    )
                    Text(
                        text = if (isBn) "পরিমাণ" else "Amount",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = headerTextColor,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(amtW).padding(end = 8.dp)
                    )
                    Text(
                        text = if (isBn) "অ্যাকশন" else "Action",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = headerTextColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(actW)
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = dividerColor)

                if (expenses.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .width(if (needsScroll) containerWidth else tableWidth)
                            .padding(horizontal = 16.dp, vertical = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = emptyMessage ?: if (isBn) "কোনো দৈনিক খরচ পাওয়া যায়নি।" else "No daily expenses recorded.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = mutedColor,
                            textAlign = TextAlign.Center
                        )
                    }
                } else if (useLazyList) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        itemsIndexed(
                            items = expenses,
                            key = { idx, item -> item.id.ifBlank { "exp_$idx" } }
                        ) { index, expense ->
                            DailyExpenseTableRow(
                                expense = expense,
                                languageCode = languageCode,
                                dateW = dateW,
                                nameW = nameW,
                                catW = catW,
                                descW = descW,
                                amtW = amtW,
                                actW = actW,
                                categoryColor = categoryColor,
                                mutedColor = mutedColor,
                                actionIconTint = actionIconTint,
                                onEdit = onEdit,
                                onDelete = onDelete
                            )
                            if (index < expenses.lastIndex) {
                                HorizontalDivider(thickness = 1.dp, color = dividerColor)
                            }
                        }
                    }
                } else {
                    expenses.forEachIndexed { index, expense ->
                        DailyExpenseTableRow(
                            expense = expense,
                            languageCode = languageCode,
                            dateW = dateW,
                            nameW = nameW,
                            catW = catW,
                            descW = descW,
                            amtW = amtW,
                            actW = actW,
                            categoryColor = categoryColor,
                            mutedColor = mutedColor,
                            actionIconTint = actionIconTint,
                            onEdit = onEdit,
                            onDelete = onDelete
                        )
                        if (index < expenses.lastIndex) {
                            HorizontalDivider(thickness = 1.dp, color = dividerColor)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyExpenseTableRow(
    expense: ExpenseDto,
    languageCode: String,
    dateW: Dp,
    nameW: Dp,
    catW: Dp,
    descW: Dp,
    amtW: Dp,
    actW: Dp,
    categoryColor: Color,
    mutedColor: Color,
    actionIconTint: Color,
    onEdit: (ExpenseDto) -> Unit,
    onDelete: (ExpenseDto) -> Unit
) {
    val isBn = languageCode == "bn"
    val parsed = remember(expense.category, expense.description) {
        ExpenseDisplayHelper.parse(expense.category, expense.description)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("expense_row_${expense.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = expense.expenseDate.ifBlank { "-" },
            fontSize = 13.sp,
            fontWeight = FontWeight.Normal,
            color = mutedColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(dateW).padding(end = 8.dp)
        )
        Text(
            text = parsed.name,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(nameW).padding(end = 8.dp)
        )
        Text(
            text = expense.category.ifBlank { if (isBn) "অন্যান্য" else "General" },
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = categoryColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(catW).padding(end = 8.dp)
        )
        Text(
            text = parsed.detail.ifBlank { "-" },
            fontSize = 13.sp,
            fontWeight = FontWeight.Normal,
            color = mutedColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(descW).padding(end = 8.dp)
        )
        Text(
            text = CurrencyFormatter.bdtLocalized(expense.amount, languageCode),
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(amtW).padding(end = 8.dp)
        )
        Row(
            modifier = Modifier.width(actW),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { onEdit(expense) },
                modifier = Modifier.testTag("expense_edit_btn_${expense.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = if (isBn) "খরচ এডিট করুন" else "Edit Expense",
                    tint = actionIconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(
                onClick = { onDelete(expense) },
                modifier = Modifier.testTag("expense_delete_btn_${expense.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = if (isBn) "খরচ মুছুন" else "Delete Expense",
                    tint = actionIconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

private fun expenseCategoryIcon(categoryLabel: String, isOther: Boolean): ImageVector {
    if (isOther) return Icons.Rounded.EditNote
    val lower = categoryLabel.lowercase()
    return when {
        lower.contains("বিদ্যুৎ") || lower.contains("কারেন্ট") || lower.contains("electric") || lower.contains("bill") -> Icons.Rounded.Bolt
        lower.contains("ভাড়া") || lower.contains("ভাড়া") || lower.contains("rent") -> Icons.Rounded.Store
        lower.contains("নাস্তা") || lower.contains("আপ্যায়ন") || lower.contains("snack") || lower.contains("food") -> Icons.Rounded.LocalCafe
        lower.contains("বেতন") || lower.contains("salary") || lower.contains("staff") -> Icons.Rounded.Badge
        lower.contains("যাতায়াত") || lower.contains("যাতায়াত") || lower.contains("ডেলিভারি") || lower.contains("transport") || lower.contains("delivery") -> Icons.Rounded.LocalShipping
        lower.contains("প্যাকেজিং") || lower.contains("packag") -> Icons.Rounded.Inventory2
        lower.contains("মেরামত") || lower.contains("রক্ষণাবেক্ষণ") || lower.contains("repair") || lower.contains("maintenance") -> Icons.Rounded.Build
        else -> Icons.Rounded.ReceiptLong
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEditorDialog(
    initialExpense: ExpenseDto? = null,
    defaultDateKey: String,
    presetCategory: String? = null,
    languageCode: String = "bn",
    onSave: (category: String, amount: Double, date: String, method: String, encodedDescription: String) -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val t = L10n.of(languageCode)
    val categories = remember(languageCode) { ExpenseDisplayHelper.defaultCategories(languageCode) }
    val otherCategory = categories.last()
    val isEditing = initialExpense != null

    val initialParsed = remember(initialExpense) {
        if (initialExpense != null) {
            ExpenseDisplayHelper.parse(initialExpense.category, initialExpense.description)
        } else null
    }
    val initialCatCandidate = remember(initialExpense, presetCategory, categories) {
        initialExpense?.category?.takeIf { it.isNotBlank() }
            ?: presetCategory?.takeIf { it.isNotBlank() }
            ?: categories.first()
    }
    val initialIsCustom = remember(initialExpense, initialParsed, initialCatCandidate, categories, otherCategory) {
        if (initialExpense != null) {
            val parsedName = initialParsed?.name.orEmpty().trim()
            initialCatCandidate == otherCategory ||
                (initialCatCandidate !in categories) ||
                (parsedName.isNotEmpty() && parsedName !in categories && parsedName != initialCatCandidate)
        } else {
            initialCatCandidate == otherCategory || initialCatCandidate !in categories
        }
    }

    var isCustomMode by remember(initialExpense, presetCategory, languageCode) {
        mutableStateOf(initialIsCustom)
    }
    var category by remember(initialExpense, presetCategory, languageCode) {
        mutableStateOf(
            if (initialIsCustom && initialExpense == null) otherCategory
            else if (initialCatCandidate in categories) initialCatCandidate
            else otherCategory
        )
    }
    var customName by remember(initialExpense, initialParsed, initialIsCustom) {
        mutableStateOf(
            if (initialIsCustom) {
                val parsedName = initialParsed?.name.orEmpty().trim()
                when {
                    parsedName.isNotEmpty() && parsedName != otherCategory && parsedName != "-" -> parsedName
                    initialExpense?.category?.isNotBlank() == true && initialExpense.category !in categories -> initialExpense.category
                    else -> ""
                }
            } else {
                ""
            }
        )
    }
    var amount by remember(initialExpense) {
        mutableStateOf(
            initialExpense?.amount?.let {
                if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
            }.orEmpty()
        )
    }
    var date by remember(initialExpense, defaultDateKey) {
        mutableStateOf(initialExpense?.expenseDate?.takeIf { it.isNotBlank() } ?: defaultDateKey)
    }
    var method by remember(initialExpense) {
        mutableStateOf(initialExpense?.paymentMethod?.takeIf { it.isNotBlank() } ?: "cash")
    }
    var detail by remember(initialExpense) {
        mutableStateOf(initialParsed?.detail.orEmpty())
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var amountError by remember { mutableStateOf(false) }

    val selectedDisplayName = if (isCustomMode) {
        customName.trim().ifBlank { otherCategory }
    } else {
        category
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Pinned Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, top = 0.dp, bottom = 8.dp),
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
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(PrimaryBlue.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = if (isDark) SkyBlue else PrimaryBlue,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isEditing) {
                                if (isBn) "খরচ এডিট করুন" else "Edit Expense"
                            } else {
                                t.addExpense
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isBn) "নিচ থেকে ক্যাটাগরি বেছে নিন" else "Pick a category below",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("expense_sheet_close_btn")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = t.close)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Scrollable Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Auto-filled Selected Expense Summary (replaces standalone free-text name box)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDark) PrimaryBlue.copy(alpha = 0.22f) else PrimaryBlue.copy(alpha = 0.08f),
                    border = BorderStroke(1.2.dp, if (isDark) SkyBlue.copy(alpha = 0.45f) else PrimaryBlue.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(PrimaryBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = expenseCategoryIcon(selectedDisplayName, isCustomMode),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "নির্বাচিত খরচ ও ক্যাটাগরি" else "Selected Expense & Category",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = selectedDisplayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isDark) Color.White else PrimaryBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (isDark) SkyBlue else PrimaryBlue,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Vertical Top-to-Bottom Category List (NO horizontal slider)
                Text(
                    text = if (isBn) "ক্যাটাগরি নির্বাচন করুন" else "Select Category",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        val isOther = cat == otherCategory
                        val selected = if (isOther) isCustomMode else (!isCustomMode && category == cat)
                        Surface(
                            onClick = {
                                if (isOther) {
                                    isCustomMode = true
                                    category = otherCategory
                                } else {
                                    isCustomMode = false
                                    category = cat
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) {
                                if (isDark) PrimaryBlue.copy(alpha = 0.25f) else PrimaryBlue.copy(alpha = 0.10f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            },
                            border = BorderStroke(
                                width = if (selected) 1.6.dp else 1.dp,
                                color = if (selected) {
                                    if (isDark) SkyBlue else PrimaryBlue
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("expense_cat_item_${categories.indexOf(cat)}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) PrimaryBlue
                                            else MaterialTheme.colorScheme.surface
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = expenseCategoryIcon(cat, isOther),
                                        contentDescription = cat,
                                        tint = if (selected) Color.White else (if (isDark) SkyBlue else PrimaryBlue),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cat,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (isOther) {
                                        Text(
                                            text = if (isBn) "তালিকায় না থাকলে হাতে লিখে ইনপুট করুন" else "Type manually if not in list",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (selected) {
                                        if (isDark) SkyBlue else PrimaryBlue
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        // Conditional Custom Name Text Input shown ONLY when "অন্যান্য খরচ" is selected
                        if (isOther) {
                            AnimatedVisibility(visible = isCustomMode) {
                                OutlinedTextField(
                                    value = customName,
                                    onValueChange = { customName = it },
                                    label = {
                                        Text(if (isBn) "নিজের খরচের নাম লিখুন" else "Enter custom expense name")
                                    },
                                    placeholder = {
                                        Text(if (isBn) "যেমন: চা নাস্তা, কুরিয়ার চার্জ..." else "e.g. Courier charge, tea...")
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Edit, contentDescription = null, tint = PrimaryBlue)
                                    },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                        .testTag("expense_name_input")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Amount Input
                OutlinedTextField(
                    value = amount,
                    onValueChange = {
                        amount = it
                        if (amountError) amountError = false
                    },
                    label = { Text(t.expenseAmountHint) },
                    isError = amountError,
                    supportingText = if (amountError) {
                        { Text(if (isBn) "সঠিক টাকার পরিমাণ লিখুন" else "Enter a valid amount") }
                    } else null,
                    leadingIcon = {
                        Icon(Icons.Rounded.Payments, contentDescription = null, tint = PrimaryBlue)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("expense_amount_input")
                )

                // Date Selector (tap opens Calendar picker)
                Surface(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("expense_date_input")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = PrimaryBlue)
                            Column {
                                Text(
                                    text = t.date,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = DateUtils.displayDatePretty(date, languageCode),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Payment Method Selector with Branded Icons
                Text(
                    text = if (isBn) "পেমেন্ট মাধ্যম" else "Payment Method",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        listOf("cash", "bkash", "nagad"),
                        listOf("rocket", "bank")
                    ).forEach { rowMethods ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowMethods.forEach { m ->
                                PaymentMethodSelectChip(
                                    method = m,
                                    selected = method == m,
                                    isBn = isBn,
                                    onClick = { method = m },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - rowMethods.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Optional Description Note
                OutlinedTextField(
                    value = detail,
                    onValueChange = { detail = it },
                    label = { Text(if (isBn) "বিবরণ / নোট (ঐচ্ছিক)" else "Description / Note (Optional)") },
                    modifier = Modifier.fillMaxWidth().testTag("expense_detail_input")
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            // Pinned Bottom Save Bar
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(0.4f)
                        .height(48.dp)
                        .testTag("expense_cancel_button")
                ) {
                    Text(t.cancel, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        val amt = CurrencyFormatter.parseAmount(amount) ?: 0.0
                        if (amt <= 0.0) {
                            amountError = true
                            return@Button
                        }
                        val cleanCat = if (isCustomMode) otherCategory else category
                        val finalName = if (isCustomMode) {
                            customName.trim().ifBlank { otherCategory }
                        } else {
                            category
                        }
                        val encodedDesc = ExpenseDisplayHelper.encodeDescription(finalName, detail)
                        onSave(cleanCat, amt, date.trim().ifBlank { defaultDateKey }, method, encodedDesc)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                    modifier = Modifier
                        .weight(0.6f)
                        .height(48.dp)
                        .testTag("expense_save_button")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(t.save, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }

    if (showDatePicker) {
        BusinessDatePickerDialog(
            initialDateKey = date,
            confirmLabel = if (isBn) "নির্বাচন" else "Select",
            cancelLabel = t.cancel,
            onDateSelected = { selected ->
                date = selected
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false }
        )
    }
}

@Composable
fun ConfirmDeleteExpenseDialog(
    expense: ExpenseDto,
    languageCode: String = "bn",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val isBn = languageCode == "bn"
    val parsed = remember(expense.category, expense.description) {
        ExpenseDisplayHelper.parse(expense.category, expense.description)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isBn) "খরচ মুছে ফেলবেন?" else "Delete Expense?",
                fontWeight = FontWeight.ExtraBold
            )
        },
        text = {
            Text(
                text = if (isBn) {
                    "\"${parsed.name}\" (${CurrencyFormatter.bdtLocalized(expense.amount, languageCode)}) তালিকা থেকে মুছে ফেলা হবে।"
                } else {
                    "\"${parsed.name}\" (${CurrencyFormatter.bdtLocalized(expense.amount, languageCode)}) will be removed."
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("expense_confirm_delete_btn")
            ) {
                Text(if (isBn) "মুছুন" else "Delete", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(L10n.of(languageCode).cancel)
            }
        }
    )
}
