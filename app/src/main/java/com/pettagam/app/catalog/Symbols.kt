package com.pettagam.app.catalog

// Search over the Material Symbols catalogue. Pure (the data is passed in), so unit tests can run it;
// the app's ready-made index is in SymbolIndex.kt.

data class SymbolEntry(val name: String, val cp: Int, val label: String, val search: String, val aliases: List<String>)

/** Icons worth showing before anyone searches: everyday money categories. Missing names are skipped. */
val POPULAR_SYMBOLS = listOf(
  "restaurant", "lunch_dining", "local_cafe", "local_pizza", "local_bar", "bakery_dining", "shopping_cart", "shopping_bag",
  "storefront", "local_grocery_store", "local_gas_station", "ev_station", "directions_car", "two_wheeler", "local_taxi", "train",
  "directions_bus", "flight", "hotel", "luggage", "home", "apartment", "bolt", "water_drop", "wifi", "smartphone", "tv",
  "subscriptions", "movie", "sports_esports", "music_note", "fitness_center", "sports_cricket", "spa", "content_cut",
  "medical_services", "medication", "local_hospital", "school", "menu_book", "child_care", "pets", "card_giftcard",
  "celebration", "volunteer_activism", "temple_hindu", "savings", "account_balance", "payments", "credit_card",
  "receipt_long", "request_quote", "work", "laptop", "build", "local_laundry_service", "checkroom", "diamond", "handshake",
  "family_restroom", "elderly", "local_shipping", "local_parking", "toll", "security", "policy", "gavel", "park",
)

/** "name:hex[:alias_one alias_two]" lines → entries. Aliases are other official names for the same glyph. */
fun parseSymbols(data: String): List<SymbolEntry> = data.split("\n").map { line ->
  val parts = line.split(":")
  val name = parts[0]
  val rest = parts.getOrElse(2) { "" }
  val aliases = if (rest.isNotEmpty()) rest.split(" ") else emptyList()
  val label = name.replace('_', ' ')
  SymbolEntry(name, parts.getOrElse(1) { "" }.toIntOrNull(16) ?: 0, label, (listOf(label) + aliases.map { it.replace('_', ' ') }).joinToString(" ").lowercase(), aliases)
}

/** Every official name (shown name and aliases) → its entry. */
fun symbolLookup(all: List<SymbolEntry>): Map<String, SymbolEntry> {
  val out = HashMap<String, SymbolEntry>()
  for (s in all) {
    out[s.name] = s
    for (a in s.aliases) out[a] = s
  }
  return out
}

/** Best matches for a typed word: name starts with it, a word starts with it, then anywhere (aliases too). */
fun searchSymbols(all: List<SymbolEntry>, query: String, limit: Int = 48): List<SymbolEntry> {
  val q = query.trim().lowercase().replace('_', ' ')
  if (q.isEmpty()) {
    val byName = symbolLookup(all)
    // Some popular names are aliases of one glyph (local_grocery_store = shopping_cart): show it once.
    return POPULAR_SYMBOLS.mapNotNull { byName[it] }.distinct()
  }
  return all.mapNotNull { s ->
    val r = if (s.label.startsWith(q)) 0 else if (s.search.split(" ").any { it.startsWith(q) }) 1 else if (s.search.contains(q)) 2 else -1
    if (r >= 0) s to r else null
  }.sortedWith(compareBy({ it.second }, { it.first.label.length })).take(limit).map { it.first }
}
