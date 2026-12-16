package com.pettagam.app.catalog

// Banks, card issuers, wallets and lenders (docs/money-catalog.md §3 in the Expo app). Bundled logos live in
// assets/banks/<id>.svg; others show a monogram.

data class Bank(
  val id: String,
  val name: String,
  /** Monogram text and the short label in lists. */
  val short: String,
  /** "public" | "private" | "small_finance" | "payments" | "foreign" | "card" | "wallet" | "lender" */
  val kind: String,
  /** Brand colour for the monogram tile. */
  val color: String,
  val domain: String,
  /** Lower-case names people type or SMS use; the full name and short are always matched too. */
  val aliases: List<String> = emptyList(),
  /** Headquartered in Tamil Nadu: listed first for Pettagam's users. */
  val tn: Boolean = false,
)

val BANK_KIND_LABEL: Map<String, String> = linkedMapOf(
  "public" to "Public sector banks",
  "private" to "Private banks",
  "small_finance" to "Small finance banks",
  "payments" to "Payments banks",
  "foreign" to "Foreign banks",
  "card" to "Card issuers",
  "wallet" to "Wallets",
  "lender" to "Lenders (NBFC)",
)

val BANKS: List<Bank> = listOf(
  // Public sector (12)
  Bank("sbi", "State Bank of India", "SBI", "public", "#22409A", "sbi.co.in", listOf("state bank", "sbi bank")),
  Bank("bob", "Bank of Baroda", "BOB", "public", "#F05A28", "bankofbaroda.in", listOf("baroda")),
  Bank("boi", "Bank of India", "BOI", "public", "#0B3D91", "bankofindia.co.in"),
  Bank("bom", "Bank of Maharashtra", "BOM", "public", "#1B4F9C", "bankofmaharashtra.in", listOf("mahabank")),
  Bank("canara", "Canara Bank", "CNB", "public", "#0072BC", "canarabank.com", listOf("canara")),
  Bank("central", "Central Bank of India", "CBI", "public", "#E31E24", "centralbankofindia.co.in", listOf("central bank")),
  Bank("indian", "Indian Bank", "IB", "public", "#0A4A8A", "indianbank.in", tn = true),
  Bank("iob", "Indian Overseas Bank", "IOB", "public", "#1D3E8F", "iob.in", tn = true),
  Bank("psb", "Punjab and Sind Bank", "PSB", "public", "#2E7D32", "punjabandsindbank.co.in", listOf("punjab & sind")),
  Bank("pnb", "Punjab National Bank", "PNB", "public", "#A4123F", "pnbindia.in", listOf("punjab national")),
  Bank("uco", "UCO Bank", "UCO", "public", "#1A4C9C", "ucobank.com"),
  Bank("union", "Union Bank of India", "UBI", "public", "#E2231A", "unionbankofindia.co.in", listOf("union bank")),
  // Private (21)
  Bank("hdfc", "HDFC Bank", "HDFC", "private", "#004C8F", "hdfcbank.com", listOf("hdfc")),
  Bank("icici", "ICICI Bank", "ICICI", "private", "#B02A30", "icicibank.com", listOf("icici")),
  Bank("axis", "Axis Bank", "AXIS", "private", "#97144D", "axisbank.com", listOf("axis", "citi", "citibank")),
  Bank("kotak", "Kotak Mahindra Bank", "KMB", "private", "#ED1C24", "kotak.com", listOf("kotak")),
  Bank("indusind", "IndusInd Bank", "IIB", "private", "#8B1D1D", "indusind.com", listOf("indusind")),
  Bank("yes", "Yes Bank", "YES", "private", "#00518F", "yesbank.in"),
  Bank("idfc", "IDFC First Bank", "IDFC", "private", "#9C1D26", "idfcfirstbank.com", listOf("idfc", "idfc first")),
  Bank("federal", "Federal Bank", "FED", "private", "#1F4E9E", "federalbank.co.in", listOf("federal")),
  Bank("idbi", "IDBI Bank", "IDBI", "private", "#00836C", "idbibank.in", listOf("idbi")),
  Bank("cub", "City Union Bank", "CUB", "private", "#1B3F8B", "cityunionbank.com", listOf("city union"), tn = true),
  Bank("kvb", "Karur Vysya Bank", "KVB", "private", "#0F7A3D", "kvb.co.in", listOf("karur vysya"), tn = true),
  Bank("tmb", "Tamilnad Mercantile Bank", "TMB", "private", "#1C3F94", "tmb.in", listOf("tamilnad mercantile", "tamil nadu mercantile"), tn = true),
  Bank("sib", "South Indian Bank", "SIB", "private", "#ED1C24", "southindianbank.com", listOf("south indian")),
  Bank("rbl", "RBL Bank", "RBL", "private", "#21409A", "rblbank.com", listOf("ratnakar")),
  Bank("bandhan", "Bandhan Bank", "BAN", "private", "#E2231A", "bandhanbank.com", listOf("bandhan")),
  Bank("dcb", "DCB Bank", "DCB", "private", "#2D2A6E", "dcbbank.com"),
  Bank("csb", "CSB Bank", "CSB", "private", "#00703C", "csb.co.in", listOf("catholic syrian")),
  Bank("dhanlaxmi", "Dhanlaxmi Bank", "DLB", "private", "#E31B23", "dhanbank.com", listOf("dhanlaxmi", "dhanlakshmi")),
  Bank("jk", "Jammu & Kashmir Bank", "J&K", "private", "#0E6E3A", "jkbank.com", listOf("j&k bank", "jk bank", "jammu and kashmir")),
  Bank("karnataka", "Karnataka Bank", "KBL", "private", "#A7192E", "karnatakabank.com"),
  Bank("nainital", "Nainital Bank", "NTB", "private", "#0D4C92", "nainitalbank.co.in"),
  // Small finance (11)
  Bank("au", "AU Small Finance Bank", "AU", "small_finance", "#6D2077", "aubank.in", listOf("au bank", "au sfb")),
  Bank("equitas", "Equitas Small Finance Bank", "EQ", "small_finance", "#F58220", "equitasbank.com", listOf("equitas"), tn = true),
  Bank("ujjivan", "Ujjivan Small Finance Bank", "UJ", "small_finance", "#00A0E3", "ujjivansfb.in", listOf("ujjivan")),
  Bank("jana", "Jana Small Finance Bank", "JANA", "small_finance", "#00A651", "janabank.com", listOf("jana")),
  Bank("esaf", "ESAF Small Finance Bank", "ESAF", "small_finance", "#F7941D", "esafbank.com", listOf("esaf")),
  Bank("suryoday", "Suryoday Small Finance Bank", "SUR", "small_finance", "#F15A22", "suryodaybank.com", listOf("suryoday")),
  Bank("utkarsh", "Utkarsh Small Finance Bank", "UTK", "small_finance", "#7A2A90", "utkarsh.bank", listOf("utkarsh")),
  Bank("capital", "Capital Small Finance Bank", "CAP", "small_finance", "#0B5394", "capitalbank.co.in"),
  Bank("shivalik", "Shivalik Small Finance Bank", "SHV", "small_finance", "#C8102E", "shivalikbank.com", listOf("shivalik")),
  Bank("unity", "Unity Small Finance Bank", "UNI", "small_finance", "#1E3A8A", "theunitybank.com", listOf("unity bank")),
  Bank("slice", "Slice Small Finance Bank", "SLC", "small_finance", "#5B2EFF", "sliceit.com", listOf("slice")),
  // Payments banks (5)
  Bank("airtel", "Airtel Payments Bank", "APB", "payments", "#E40000", "airtel.in", listOf("airtel bank")),
  Bank("ippb", "India Post Payments Bank", "IPPB", "payments", "#D0021B", "ippbonline.com", listOf("india post", "post office", "ippb")),
  Bank("fino", "Fino Payments Bank", "FINO", "payments", "#5A2D82", "finobank.com", listOf("fino")),
  Bank("jiopb", "Jio Payments Bank", "JPB", "payments", "#0F3CC9", "jiopaymentsbank.com", listOf("jio bank")),
  Bank("nsdlpb", "NSDL Payments Bank", "NSDL", "payments", "#00539B", "nsdlbank.com"),
  // Foreign banks with retail customers
  Bank("hsbc", "HSBC India", "HSBC", "foreign", "#DB0011", "hsbc.co.in", listOf("hsbc")),
  Bank("sc", "Standard Chartered", "SC", "foreign", "#0473EA", "sc.com", listOf("stanchart", "standard chartered")),
  Bank("dbs", "DBS Bank India", "DBS", "foreign", "#E2001A", "dbs.com", listOf("dbs", "digibank", "lakshmi vilas")),
  Bank("deutsche", "Deutsche Bank", "DB", "foreign", "#0018A8", "db.com"),
  // Card issuers that aren't banks
  Bank("sbicard", "SBI Card", "SBIC", "card", "#22409A", "sbicard.com", listOf("sbi credit card")),
  Bank("amex", "American Express", "AMEX", "card", "#016FD0", "americanexpress.com", listOf("amex")),
  Bank("onecard", "OneCard", "1C", "card", "#111111", "getonecard.app", listOf("one card")),
  Bank("scapia", "Scapia", "SCP", "card", "#5B3DF5", "scapia.cards"),
  // Wallets
  Bank("paytm", "Paytm", "PTM", "wallet", "#00BAF2", "paytm.com"),
  Bank("phonepe", "PhonePe", "PPE", "wallet", "#5F259F", "phonepe.com"),
  Bank("amazonpay", "Amazon Pay", "APAY", "wallet", "#232F3E", "amazon.in", listOf("amazon pay later")),
  Bank("gpay", "Google Pay", "GPAY", "wallet", "#4285F4", "pay.google.com", listOf("gpay")),
  Bank("mobikwik", "MobiKwik", "MBK", "wallet", "#1F4FD9", "mobikwik.com"),
  Bank("freecharge", "Freecharge", "FC", "wallet", "#F26722", "freecharge.in"),
  Bank("pluxee", "Pluxee", "PLX", "wallet", "#1D1D1B", "pluxee.in", listOf("sodexo")),
  // Lenders
  Bank("bajaj", "Bajaj Finance", "BAF", "lender", "#0A5BA8", "bajajfinserv.in", listOf("bajaj finserv", "bajaj")),
  Bank("tatacap", "Tata Capital", "TC", "lender", "#1B5FAA", "tatacapital.com"),
  Bank("hdbfs", "HDB Financial Services", "HDB", "lender", "#004C8F", "hdbfs.com", listOf("hdb")),
  Bank("shriram", "Shriram Finance", "SFL", "lender", "#EE3124", "shriramfinance.in", listOf("shriram"), tn = true),
  Bank("muthoot", "Muthoot Finance", "MF", "lender", "#C8102E", "muthootfinance.com", listOf("muthoot")),
  Bank("manappuram", "Manappuram Finance", "MAN", "lender", "#0C6B37", "manappuram.com", listOf("manappuram")),
  Bank("lic", "LIC", "LIC", "lender", "#0055A5", "licindia.in", listOf("life insurance corporation", "lic housing")),
)

private val NON_WORD = Regex("[^a-z0-9&]+")
private fun norm(s: String) = s.lowercase().replace(NON_WORD, " ").trim()

/** Find the catalogue bank for free text ("hdfc", "State Bank", "KVB savings"). Longest match wins. */
fun matchBank(text: String?): Bank? {
  if (text.isNullOrEmpty()) return null
  val t = " ${norm(text)} "
  var best: Bank? = null
  var bestLen = 0
  for (b in BANKS) {
    for (key in listOf(b.name, b.short) + b.aliases) {
      val k = norm(key)
      if (k.length >= 2 && k.length > bestLen && t.contains(" $k ")) {
        best = b
        bestLen = k.length
      }
    }
  }
  return best
}

// SMS sender headers (the part after "AD-" / "VM-", before any "-S"/"-T") → bank id. Prefixes, so ICICIB and ICICIT both match.
private val SENDERS = listOf(
  "HDFCBK" to "hdfc", "ICICI" to "icici", "SBIINB" to "sbi", "SBIUPI" to "sbi", "SBMSMS" to "sbi", "ATMSBI" to "sbi", "CBSSBI" to "sbi",
  "AXISBK" to "axis", "AXISMR" to "axis", "KOTAKB" to "kotak", "INDUSB" to "indusind", "YESBNK" to "yes", "IDFCFB" to "idfc",
  "FEDBNK" to "federal", "CUBANK" to "cub", "KVBANK" to "kvb", "TMBANK" to "tmb", "RBLBNK" to "rbl", "AUBANK" to "au",
  "CANBNK" to "canara", "BOBTXN" to "bob", "BOBSMS" to "bob", "PNBSMS" to "pnb", "UNIONB" to "union", "IOBCHN" to "iob",
  "IOBBNK" to "iob", "INDBNK" to "indian",
)

/** The bank behind an SMS sender ID ("AD-HDFCBK", "VM-ICICIT-S"), or null for anything else. */
fun bankFromSender(address: String?): Bank? {
  if (address != null && '@' in address) return bankFromMail(address)
  val parts = (address ?: "").uppercase().split("-")
  val core = parts.find { it.length >= 5 } ?: ""
  val hit = SENDERS.find { core.startsWith(it.first) } ?: return null
  return BANKS.find { it.id == hit.second }
}

// Alert addresses that aren't on the bank's own website domain. All banks are also moving to <name>.bank.in.
private val MAIL_DOMAINS = mapOf(
  "hdfc" to listOf("hdfcbank.net"), "bob" to listOf("bankofbaroda.com", "bobcard.co.in"), "pnb" to listOf("pnb.co.in"), "indian" to listOf("indianbank.co.in"),
  "iob" to listOf("iobnet.co.in"), "union" to listOf("unionbankofindia.com", "unionbankofindia.bank"), "kvb" to listOf("kvbmail.com"),
)

/** Where a bank's emails come from. Empty for wallets, shops and lenders: their domains send much more than alerts. */
fun mailDomains(b: Bank): List<String> =
  if (b.kind == "wallet" || b.kind == "lender") emptyList()
  else (listOf(b.domain) + MAIL_DOMAINS[b.id].orEmpty() + listOf(b.id, b.domain.substringBefore('.')).map { "$it.bank.in" }).distinct()

/** The bank behind an email address: its exact domain or one under it, so "hdfcbank.net.evil.com" never counts. */
fun bankFromMail(address: String): Bank? {
  val host = address.substringAfterLast('@').trim().trimEnd('>').lowercase()
  return BANKS.find { b -> mailDomains(b).any { host == it || host.endsWith(".$it") } }
}
