package com.pettagam.app.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pettagam.app.db.Account
import com.pettagam.app.db.Category
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.sms.SmsCandidate
import com.pettagam.app.sms.aiTagSms
import com.pettagam.app.sms.isMail
import com.pettagam.app.sms.timeLabel
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.FormPanel
import com.pettagam.app.ui.FormRow
import com.pettagam.app.ui.GlowOrb
import com.pettagam.app.ui.GroupLabel
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.RadiusCard
import com.pettagam.app.ui.RowDivider
import com.pettagam.app.ui.SegmentedControl
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.TileGrid
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.glow
import com.pettagam.app.ui.pressable

private val KINDS = listOf(Choice("expense", "Expense"), Choice("income", "Income"), Choice("atm", "ATM → Cash"))

/** Category tiles shown before "More". */
private const val QUICK = 7

/**
 * Checking one bank alert before it's saved: the import review (SMS and Gmail) and the new-SMS pop-up. What's nearly
 * always right is in sight and one tap to change; the full category list, tags and the message open in place.
 */
@Composable
fun AlertEditor(
  c: SmsCandidate, accounts: List<Account>, categories: List<Category>, onChange: ((SmsCandidate) -> SmsCandidate) -> Unit, onAccount: (String) -> Unit,
  ai: Boolean, onCategoryCreated: () -> Unit = {},
) = key(c.hash) { // folds, typed text and AI picks belong to one alert
  val kind = if (c.atm) "atm" else c.type
  val income = kind == "income"
  val cat = categories.find { it.id == c.categoryId }
  val tint = if (c.atm) theme.primary else cat?.let { hex(it.color) } ?: theme.primary
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
    Column(Modifier.fillMaxWidth().glow(tint, hero = true).padding(14.dp), Arrangement.spacedBy(12.dp)) {
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        GlowOrb(if (c.atm) "ms:local_atm" else categoryIcon(cat?.name, c.type, cat?.icon), tint, 72)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
          Text(
            "${if (c.atm) "" else if (income) "+" else "−"}${money(c.amount, true)}", Modifier.fillMaxWidth(), weight = 600, px = 32, line = 38, letterSpacing = -0.8,
            family = FontFigures, color = if (income) theme.success else null, fit = true,
          )
          Text("${dateLabel(c.sms.date)}, ${timeLabel(c.sms.date)}", variant = Variant.Small, maxLines = 1)
          if (c.ai) Text("Read with AI · check it", variant = Variant.Caption)
        }
      }
      SegmentedControl(KINDS, kind, { v ->
        onChange { x -> if (v == "atm") x.copy(atm = true, type = "expense", categoryId = null) else x.copy(atm = false, type = v, categoryId = if (v == x.type) x.categoryId else null) }
      })
    }
    if (c.announced) Text("The bank said it would take this card bill, but sent no alert that it did. Check your account, and untick it if it wasn’t paid.", variant = Variant.Small)
    if (c.paysCardId != null && !c.announced) SwitchRow(
      "Paid the ${accounts.find { it.id == c.paysCardId }?.name ?: "card"} bill", true, { onChange { it.copy(paysCardId = null) } },
      description = "The card got the same amount around this day. Turn this off if it was for something else.",
    )
    if (c.cardPayment) Text("Card bill payment: saved as a transfer from your bank to this card, not as income.", variant = Variant.Small)

    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
        GroupLabel(if (income) "Into" else "Paid from")
        if (!c.last4.isNullOrEmpty()) Text("Alert says ••${c.last4}", variant = Variant.Caption)
      }
      AccountStrip(accounts, c.accountId, c.last4, onAccount)
    }

    if (!c.atm && c.paysCardId == null) QuickCategories(c, categories, { id -> onChange { it.copy(categoryId = id) } }, onCategoryCreated)

    FormPanel {
      if (!c.atm) {
        FormRow(if (income) "From" else "Paid to", c.merchant ?: "", { t -> onChange { it.copy(merchant = t.ifEmpty { null }) } }, placeholder = if (income) "Salary, refund…" else "Shop or person", last = true)
        RowDivider()
      }
      val tags = c.tags ?: emptyList()
      Fold("Tags", tags.joinToString(", ").ifEmpty { "Optional" }) {
        TagField(
          value = tags,
          onChange = { t -> onChange { it.copy(tags = t) } },
          aiSuggest = if (ai) { names ->
            val r = aiTagSms(c, categories, names)
            if (r.categoryId != null) onChange { it.copy(categoryId = r.categoryId) }
            r.tags
          } else null,
          context = TagContext(c.categoryId, c.merchant, c.sms.date, listOfNotNull(c.sms.body.ifEmpty { null }, cat?.name).joinToString(" ")),
        )
      }
      RowDivider()
      Fold(if (c.sms.isMail) "Email" else "Message", c.sms.body.replace(Regex("\\s+"), " ").trim()) {
        SelectionContainer { Text(c.sms.body.trim(), variant = Variant.Small, tone = Tone.Default) }
      }
    }
  }
}

/** A row that opens in place; closed, it shows the start of what's inside. */
@Composable
private fun Fold(title: String, preview: String, content: @Composable ColumnScope.() -> Unit) {
  var open by remember { mutableStateOf(false) }
  val turn by animateFloatAsState(if (open) 180f else 0f, label = "fold")
  Column(Modifier.fillMaxWidth().animateContentSize()) {
    Row(
      Modifier.fillMaxWidth().pressable(0.99f, "selection", label = "$title: $preview. ${if (open) "Close" else "Open"}") { open = !open }.padding(horizontal = 16.dp, vertical = 14.dp),
      Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
      Text(title, tone = Tone.Muted)
      Text(if (open) "" else preview, Modifier.weight(1f), Variant.Small, maxLines = 1)
      Icon("chevronDown", 16, theme.fgMuted, modifier = Modifier.rotate(turn))
    }
    if (open) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp), content = content)
  }
}

/** Accounts in a row to swipe: the one the alert names first, then the ones you use most. */
@Composable
private fun AccountStrip(accounts: List<Account>, value: String?, digits: String?, onPick: (String) -> Unit) {
  if (accounts.isEmpty()) return Text("Add an account first (More → Accounts).", variant = Variant.Small)
  val usage = useUsage("account_id")
  fun named(a: Account) = !digits.isNullOrEmpty() && (a.last4 == digits || a.cardLast4 == digits)
  // The order it opened in: picking one mustn't move it from under the finger.
  val first = remember { value }
  val sorted = accounts.sortedWith(compareByDescending<Account> { it.id == first }.thenByDescending { named(it) }.thenByDescending { usage[it.id] ?: 0 })
  Row(Modifier.fullBleed(20.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
    for (a in sorted) key(a.id) {
      val on = a.id == value
      val tint = ACCOUNT_TYPE_COLOR[a.type]?.let { hex(it) } ?: theme.primary
      Row(
        Modifier.width(176.dp).pressable(0.97f, role = Role.RadioButton, selected = on, label = "${a.name}${if (named(a)) ", named in the alert" else ""}") {
          haptic.selection()
          onPick(a.id)
        }.glow(tint).let { if (on) it.background(tint.copy(alpha = 0.10f)).border(1.5.dp, tint, RadiusCard) else it }.padding(10.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
      ) {
        BankLogo(institution = a.institution, fallback = ACCOUNT_ICON[a.type] ?: "bank", size = 32)
        Column(Modifier.weight(1f)) {
          Text(a.name, weight = 600, maxLines = 1)
          Text(if (named(a)) "Matches ••$digits" else if (!a.last4.isNullOrEmpty()) "••${a.last4}" else "No number", variant = Variant.Caption, maxLines = 1)
        }
        if (on) Icon("check", 16, tint, 2.6f)
      }
    }
  }
}

/** Your most-used categories, and "More" for all of them with a search, opened in place. */
@Composable
private fun QuickCategories(c: SmsCandidate, categories: List<Category>, onPick: (String) -> Unit, onCreated: () -> Unit) {
  var all by remember(c.type) { mutableStateOf(false) }
  val usage = useUsage("category_id")
  val options = categories.filter { it.kind == c.type }.sortedWith(compareByDescending<Category> { usage[it.id] ?: 0 }.thenBy { it.name.lowercase() }).map { Option(it.id, it.name, it.color, it.icon) }
  // The picked one is always in sight, in place of the last when it isn't among the usual.
  val top = options.take(QUICK)
  val picked = options.find { it.value == c.categoryId }
  val shown = if (picked == null || picked in top) top else top.dropLast(1) + picked
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
      GroupLabel("Category")
      if (all) Text("Show fewer", Modifier.pressable(0.97f) { all = false }, Variant.Small, weight = 600, tone = Tone.Primary)
      else if (picked == null) Text("Not set", variant = Variant.Caption)
    }
    if (all) CategoryGrid(options, c.categoryId, { haptic.selection(); onPick(it); all = false }, createKind = c.type, onCreated = { onCreated() })
    else TileGrid(0.23f) {
      for (o in shown) key(o.value) { CategoryTile(o, o.value == c.categoryId) { haptic.selection(); onPick(o.value) } }
      Column(
        Modifier.fillMaxWidth(0.23f).pressable(0.95f, "selection", label = "All categories") { all = true }.background(theme.surface, RadiusCard)
          .border(1.dp, theme.line, RadiusCard).padding(horizontal = 4.dp, vertical = 8.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
      ) {
        IconTile("search", size = 30)
        Text("More", variant = Variant.Caption, tone = Tone.Default, maxLines = 1)
      }
    }
  }
}
