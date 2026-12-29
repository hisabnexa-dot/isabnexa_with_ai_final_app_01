package com.example.core.model

/**
 * Single source of truth for per-salesman / per-staff granular access permissions.
 * Stored inside `public.business_members.custom_permissions` (JSONB) so both
 * Android App and Web stay synchronized automatically.
 */
enum class PermissionGroup(val labelBn: String, val labelEn: String) {
    DASHBOARD("ড্যাশবোর্ড কার্ড (সামনের ডিভ)", "Dashboard Cards (Home Divs)"),
    FEATURES("মেনু ও ফিচার এক্সেস", "Pages & Feature Access"),
    SETTINGS("সেটিংস ও কাস্টমাইজেশন", "Settings & Appearance")
}

data class SalesmanPermissionItem(
    val key: String,
    val group: PermissionGroup,
    val labelBn: String,
    val labelEn: String,
    val descBn: String,
    val descEn: String,
    val defaultSalesman: Boolean = false,
    val defaultManager: Boolean = true,
    val defaultAccountant: Boolean = false
)

object SalesmanPermissions {
    // --- Dashboard cards (front screen divs) ---
    const val VIEW_DASH_CASH = "view_dash_cash"
    const val VIEW_DASH_MONTH_SALES = "view_dash_month_sales"
    const val VIEW_DASH_MONTH_PURCHASE = "view_dash_month_purchase"
    const val VIEW_DASH_STOCK_VALUE = "view_dash_stock_value"
    const val VIEW_DASH_STOCK_ITEMS = "view_dash_stock_items"
    const val VIEW_DASH_PROFIT = "view_profit" // Reuses existing backend key so Web & RLS match!
    const val VIEW_DASH_LOSS = "view_dash_loss"
    const val VIEW_DASH_DUE = "view_dash_due"
    const val VIEW_DASH_EXPENSE = "view_dash_expense"
    const val VIEW_DASH_DAILY_REPORT = "view_dash_daily_report"

    // --- Features & Modules ---
    const val ACCESS_SALES = "access_sales"
    const val EDIT_SALE_PRICE = "edit_sale_price"
    const val VIEW_STOCK = "view_stock"
    const val VIEW_PURCHASE_PRICE = "view_purchase_price"
    const val MANAGE_INVENTORY = "manage_inventory"
    const val MANAGE_PURCHASES = "manage_purchases"
    const val VIEW_INVOICES = "view_invoices"
    const val VIEW_STOCK_INVOICES = "view_stock_invoices"
    const val VIEW_DUE_KHATA = "view_due_khata"
    const val VIEW_CASH_LEDGER = "view_cash_ledger"
    const val VIEW_FINANCIAL_REPORTS = "view_financial_reports"
    const val MANAGE_EXPENSES = "manage_expenses"

    // --- Settings & Appearance ---
    const val CHANGE_THEME_COLOR = "change_theme_color"
    const val CHANGE_LOGO = "change_logo"
    const val CHANGE_LANGUAGE = "change_language"

    val ALL_ITEMS: List<SalesmanPermissionItem> = listOf(
        // Dashboard cards
        SalesmanPermissionItem(
            key = VIEW_DASH_CASH,
            group = PermissionGroup.DASHBOARD,
            labelBn = "এখন ক্যাশ আছে / আজকের ক্যাশ",
            labelEn = "Current Cash / Today's Cash",
            descBn = "হোম পেজে নগদ ক্যাশের কার্ড দেখাবে",
            descEn = "Shows the live cash-in-hand card on home",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_DASH_MONTH_SALES,
            group = PermissionGroup.DASHBOARD,
            labelBn = "এই মাসের বিক্রি",
            labelEn = "This Month's Sales",
            descBn = "মাসিক বিক্রি ও হিরো বিক্রির হিসাব",
            descEn = "Shows sales totals on home hero & monthly card",
            defaultSalesman = true,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_DASH_MONTH_PURCHASE,
            group = PermissionGroup.DASHBOARD,
            labelBn = "এই মাসের ক্রয়",
            labelEn = "This Month's Purchase",
            descBn = "হোম পেজে ক্রয়ের মোট হিসাব",
            descEn = "Shows purchase totals on home hero & monthly card",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_DASH_STOCK_VALUE,
            group = PermissionGroup.DASHBOARD,
            labelBn = "এই মাসের / মোট স্টক মূল্য",
            labelEn = "Monthly / Total Stock Value",
            descBn = "টাকায় মোট স্টক মূল্য দেখাবে",
            descEn = "Shows monetary stock value cards on home",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_DASH_STOCK_ITEMS,
            group = PermissionGroup.DASHBOARD,
            labelBn = "মোট স্টক পণ্য (পিস)",
            labelEn = "Current Stock Items (Pcs)",
            descBn = "কয়টি পণ্য ও কত পিস স্টক আছে দেখাবে",
            descEn = "Shows item count and pcs quantity on home",
            defaultSalesman = true,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_DASH_PROFIT,
            group = PermissionGroup.DASHBOARD,
            labelBn = "লাভ / প্রফিট দেখা",
            labelEn = "View Profit",
            descBn = "আজকের ও এই মাসের লাভ দেখাবে",
            descEn = "Shows today & monthly profit cards",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_DASH_LOSS,
            group = PermissionGroup.DASHBOARD,
            labelBn = "লস / ক্ষতি দেখা",
            labelEn = "View Loss",
            descBn = "আজকের ও এই মাসের লস দেখাবে",
            descEn = "Shows today & monthly loss cards",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_DASH_DUE,
            group = PermissionGroup.DASHBOARD,
            labelBn = "মোট বাকি দেখা",
            labelEn = "View Total Due",
            descBn = "হোম পেজে মোট বাকি কার্ড দেখাবে",
            descEn = "Shows total due card on home",
            defaultSalesman = true,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_DASH_EXPENSE,
            group = PermissionGroup.DASHBOARD,
            labelBn = "আজকের খরচ কার্ড",
            labelEn = "Daily Expense Card",
            descBn = "হোম পেজে দৈনিক খরচের কার্ড দেখাবে",
            descEn = "Shows daily expense strip on home",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_DASH_DAILY_REPORT,
            group = PermissionGroup.DASHBOARD,
            labelBn = "আজকের দিনের রিপোর্ট",
            labelEn = "Today's Daily Report",
            descBn = "হোম পেজের দৈনিক রিপোর্ট কার্ড দেখাবে",
            descEn = "Shows the daily report summary card on home",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),

        // Features & Pages
        SalesmanPermissionItem(
            key = ACCESS_SALES,
            group = PermissionGroup.FEATURES,
            labelBn = "পণ্য বিক্রি (POS)",
            labelEn = "Sell Products (POS)",
            descBn = "বিক্রি পেজ ও হাতে বিক্রি যোগ ব্যবহার করতে পারবে",
            descEn = "Can access POS sales screen & manual sale",
            defaultSalesman = true,
            defaultManager = true,
            defaultAccountant = false
        ),
        SalesmanPermissionItem(
            key = EDIT_SALE_PRICE,
            group = PermissionGroup.FEATURES,
            labelBn = "বিক্রয়মূল্য পরিবর্তন",
            labelEn = "Edit Selling Price",
            descBn = "বিক্রির সময় পণ্যের দাম পরিবর্তন করতে পারবে",
            descEn = "Can override selling price during sale",
            defaultSalesman = true,
            defaultManager = true,
            defaultAccountant = false
        ),
        SalesmanPermissionItem(
            key = VIEW_STOCK,
            group = PermissionGroup.FEATURES,
            labelBn = "স্টক ও পণ্য তালিকা দেখা",
            labelEn = "View Stock & Products",
            descBn = "স্টক পেজ ও স্টক রিপোর্ট দেখতে পারবে",
            descEn = "Can view products, stock list & stock report",
            defaultSalesman = true,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_PURCHASE_PRICE,
            group = PermissionGroup.FEATURES,
            labelBn = "ক্রয়মূল্য দেখা",
            labelEn = "View Purchase Price",
            descBn = "পণ্যের কেনা দাম দেখতে পারবে",
            descEn = "Can view purchase/cost prices on items",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = MANAGE_INVENTORY,
            group = PermissionGroup.FEATURES,
            labelBn = "স্টক যোগ ও এডিট",
            labelEn = "Add & Edit Stock",
            descBn = "নতুন পণ্য ও স্টক যোগ/আপডেট করতে পারবে",
            descEn = "Can add new products and adjust stock",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = false
        ),
        SalesmanPermissionItem(
            key = MANAGE_PURCHASES,
            group = PermissionGroup.FEATURES,
            labelBn = "ক্রয় (Purchase) পেজ",
            labelEn = "Purchases Module",
            descBn = "পণ্য ক্রয় ও সাপ্লায়ার এন্ট্রি করতে পারবে",
            descEn = "Can access and record purchases & suppliers",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = false
        ),
        SalesmanPermissionItem(
            key = VIEW_INVOICES,
            group = PermissionGroup.FEATURES,
            labelBn = "বিক্রির ইনভয়েস",
            labelEn = "Sales Invoices",
            descBn = "বিক্রির মেমো ও ইনভয়েস দেখতে পারবে",
            descEn = "Can open sales invoices & receipts",
            defaultSalesman = true,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_STOCK_INVOICES,
            group = PermissionGroup.FEATURES,
            labelBn = "স্টক / এন্ট্রি ইনভয়েস",
            labelEn = "Stock Entry Invoices",
            descBn = "স্টক এন্ট্রি ভাউচার ও ইনভয়েস দেখতে পারবে",
            descEn = "Can open stock entry vouchers & invoices",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_DUE_KHATA,
            group = PermissionGroup.FEATURES,
            labelBn = "বাকি খাতা ও কাস্টমার",
            labelEn = "Due Khata & Customers",
            descBn = "কাস্টমার, বাকি তালিকা ও পরিশোধ করতে পারবে",
            descEn = "Can view customers, due list & record payments",
            defaultSalesman = true,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_CASH_LEDGER,
            group = PermissionGroup.FEATURES,
            labelBn = "ক্যাশ ও ব্যাংক জমা",
            labelEn = "Cash & Bank Deposits",
            descBn = "ক্যাশ রেজিস্টার ও ব্যাংক জমা দেখতে/যোগ করতে পারবে",
            descEn = "Can access cash ledger & bank deposits",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = VIEW_FINANCIAL_REPORTS,
            group = PermissionGroup.FEATURES,
            labelBn = "রিপোর্ট ও বিক্রির রিপোর্ট",
            labelEn = "Reports & Sales Report",
            descBn = "বিস্তারিত আর্থিক ও বিক্রির রিপোর্ট দেখতে পারবে",
            descEn = "Can access detailed financial & sales reports",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),
        SalesmanPermissionItem(
            key = MANAGE_EXPENSES,
            group = PermissionGroup.FEATURES,
            labelBn = "খরচ ও আয় পেজ",
            labelEn = "Expenses & Income",
            descBn = "দৈনিক খরচ ও আয় যোগ/দেখতে পারবে",
            descEn = "Can view and record expenses & income",
            defaultSalesman = false,
            defaultManager = true,
            defaultAccountant = true
        ),

        // Settings & Appearance
        SalesmanPermissionItem(
            key = CHANGE_THEME_COLOR,
            group = PermissionGroup.SETTINGS,
            labelBn = "থিমের রঙ ও ডার্ক মোড পরিবর্তন",
            labelEn = "Change Theme Color & Dark Mode",
            descBn = "অ্যাপের রঙ ও ডার্ক মোড পাল্টাতে পারবে",
            descEn = "Can change app accent theme & dark mode",
            defaultSalesman = false,
            defaultManager = false,
            defaultAccountant = false
        ),
        SalesmanPermissionItem(
            key = CHANGE_LOGO,
            group = PermissionGroup.SETTINGS,
            labelBn = "দোকানের লোগো পরিবর্তন",
            labelEn = "Change Shop Logo",
            descBn = "দোকানের লোগো আপলোড বা পরিবর্তন করতে পারবে",
            descEn = "Can upload or change the business logo",
            defaultSalesman = false,
            defaultManager = false,
            defaultAccountant = false
        ),
        SalesmanPermissionItem(
            key = CHANGE_LANGUAGE,
            group = PermissionGroup.SETTINGS,
            labelBn = "ভাষা পরিবর্তন (বাংলা / English)",
            labelEn = "Change Language (BN / EN)",
            descBn = "নিজের পছন্দমতো বাংলা/ইংরেজি ভাষা নিতে পারবে",
            descEn = "Can switch app language between Bangla & English",
            defaultSalesman = true,
            defaultManager = true,
            defaultAccountant = true
        )
    )

    fun defaultSalesmanMap(): Map<String, Boolean> =
        ALL_ITEMS.associate { it.key to it.defaultSalesman }

    fun allEnabledMap(): Map<String, Boolean> =
        ALL_ITEMS.associate { it.key to true }

    fun allDisabledMap(): Map<String, Boolean> =
        ALL_ITEMS.associate { it.key to (it.key == CHANGE_LANGUAGE) }

    fun resolveForRole(roleId: String, custom: Map<String, Boolean>, key: String): Boolean {
        custom[key]?.let { return it }
        val meta = ALL_ITEMS.firstOrNull { it.key == key } ?: return false
        return when (roleId) {
            "business_owner", "super_admin" -> true
            "manager" -> meta.defaultManager
            "accountant" -> meta.defaultAccountant
            else -> meta.defaultSalesman
        }
    }

    fun effectiveMap(roleId: String, custom: Map<String, Boolean>): Map<String, Boolean> =
        ALL_ITEMS.associate { it.key to resolveForRole(roleId, custom, it.key) }

    fun enabledCount(roleId: String, custom: Map<String, Boolean>): Int =
        ALL_ITEMS.count { resolveForRole(roleId, custom, it.key) }
}
