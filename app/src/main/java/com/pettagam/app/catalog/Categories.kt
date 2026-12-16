package com.pettagam.app.catalog

/** Default categories (docs/money-catalog.md §5 in the Expo app). */
data class CategorySeed(val name: String, val kind: String, val color: String, val icon: String)

val CATEGORY_CATALOG: List<CategorySeed> = listOf(
  CategorySeed("Food & Dining", "expense", "#E4572E", "ms:restaurant"),
  CategorySeed("Groceries", "expense", "#F3A712", "ms:shopping_cart"),
  CategorySeed("Shopping", "expense", "#A846A0", "ms:shopping_bag"),
  CategorySeed("Fuel & Transport", "expense", "#2E86AB", "ms:local_gas_station"),
  CategorySeed("Bills & Utilities", "expense", "#3D5A80", "ms:receipt_long"),
  CategorySeed("Mobile & Internet", "expense", "#2A9D8F", "ms:mobile"),
  CategorySeed("Subscriptions", "expense", "#6D5DD3", "ms:subscriptions"),
  CategorySeed("Rent & Housing", "expense", "#6C584C", "ms:home"),
  CategorySeed("Health", "expense", "#29BF12", "ms:medical_services"),
  CategorySeed("Insurance", "expense", "#1D6FA3", "ms:health_and_safety"),
  CategorySeed("Personal Care", "expense", "#E76F9A", "ms:spa"),
  CategorySeed("Entertainment", "expense", "#FF5D8F", "ms:movie"),
  CategorySeed("Education", "expense", "#00A6A6", "ms:school"),
  CategorySeed("Family & Kids", "expense", "#F08A4B", "ms:family_restroom"),
  CategorySeed("Domestic Help", "expense", "#8A6F4D", "ms:cleaning_services"),
  CategorySeed("Gifts & Festivals", "expense", "#D1495B", "ms:celebration"),
  CategorySeed("Religious & Charity", "expense", "#C9962F", "ms:temple_hindu"),
  CategorySeed("Travel", "expense", "#4ECDC4", "ms:flight"),
  CategorySeed("EMI & Loans", "expense", "#8D0801", "ms:payment"),
  CategorySeed("Taxes", "expense", "#5E548E", "ms:account_balance"),
  CategorySeed("Fees & Charges", "expense", "#9A8C98", "ms:request_quote"),
  CategorySeed("Pets", "expense", "#B5838D", "ms:pets"),
  CategorySeed("Others", "expense", "#8E8E93", "ms:category"),
  CategorySeed("Salary", "income", "#2A9D8F", "ms:payments"),
  CategorySeed("Bonus & Incentives", "income", "#43AA8B", "ms:workspace_premium"),
  CategorySeed("Business & Freelance", "income", "#277DA1", "ms:work"),
  CategorySeed("Rent Received", "income", "#6C584C", "ms:real_estate_agent"),
  CategorySeed("Interest & Dividends", "income", "#264653", "ms:savings"),
  CategorySeed("Investment Returns", "income", "#577590", "ms:trending_up"),
  CategorySeed("Refund / Cashback", "income", "#7CB518", "ms:currency_exchange"),
  CategorySeed("Reimbursements", "income", "#4D908E", "ms:price_check"),
  CategorySeed("Gifts Received", "income", "#D1495B", "ms:redeem"),
  CategorySeed("Pension", "income", "#3D5A80", "ms:elderly"),
  CategorySeed("Tax Refund", "income", "#5E548E", "ms:account_balance_wallet"),
  CategorySeed("Other Income", "income", "#5E6472", "ms:attach_money"),
)

val INCOME_CATEGORY_NAMES = CATEGORY_CATALOG.filter { it.kind == "income" }.map { it.name }

/** Colours offered for categories you create. */
val CATEGORY_COLORS = listOf("#E4572E", "#F3A712", "#7CB518", "#29BF12", "#2A9D8F", "#00A6A6", "#2E86AB", "#3D5A80", "#A846A0", "#FF5D8F", "#8D0801", "#6C584C")
