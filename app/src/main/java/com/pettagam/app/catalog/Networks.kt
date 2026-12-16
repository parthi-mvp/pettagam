package com.pettagam.app.catalog

// Card networks (accounts.network).

/** id: "visa" | "mastercard" | "rupay" | "amex" | "diners" | "discover" | "maestro" | "unionpay" */
data class CardNetwork(val id: String, val name: String)

val NETWORKS = listOf(
  CardNetwork("visa", "Visa"),
  CardNetwork("mastercard", "Mastercard"),
  CardNetwork("rupay", "RuPay"),
  CardNetwork("amex", "American Express"),
  CardNetwork("diners", "Diners Club"),
  CardNetwork("discover", "Discover"),
  CardNetwork("maestro", "Maestro"),
  CardNetwork("unionpay", "UnionPay"),
)

fun networkById(id: String?) = NETWORKS.find { it.id == id }

private val NETWORK_RULES = listOf(
  Regex("""\brupay\b""") to "rupay",
  Regex("""\bvisa\b""") to "visa",
  Regex("""\bmaster ?card\b""") to "mastercard",
  Regex("""\bamex\b|american express""") to "amex",
  Regex("""\bdiners\b""") to "diners",
  Regex("""\bmaestro\b""") to "maestro",
  Regex("""\bdiscover\b""") to "discover",
  Regex("""\bunion ?pay\b""") to "unionpay",
)

/** The network an SMS names ("…VISA Card XX8013…", "RuPay Credit Card"), to fill it in when it's not set. */
fun networkFromText(text: String): String? {
  val t = text.lowercase()
  return NETWORK_RULES.firstOrNull { it.first.containsMatchIn(t) }?.second
}
