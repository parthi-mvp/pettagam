package com.pettagam.app.screens

import com.pettagam.app.components.SplitBar
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.Headline
import com.pettagam.app.ui.Reading
import com.pettagam.app.ui.TextTabs
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.pettagam.app.components.AccountCard
import com.pettagam.app.components.CARD_PEEK
import com.pettagam.app.components.CARD_RATIO
import com.pettagam.app.components.TxnList
import com.pettagam.app.db.Account
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.isCardLike
import com.pettagam.app.db.isLiability
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listTransactions
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Stat
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable

/** The filter strip's groups, in wallet order. */
private data class WalletGroup(val id: String, val label: String, val types: List<String>)

private val GROUPS = listOf(
  WalletGroup("banks", "Banks", listOf("bank", "overdraft")),
  WalletGroup("cards", "Cards", listOf("credit_card", "pay_later")),
  WalletGroup("wallets", "Wallets & cash", listOf("wallet", "meal_card", "fastag", "cash")),
  WalletGroup("loans", "Loans", listOf("loan")),
  WalletGroup("people", "People", listOf("lent", "borrowed")),
)
private val ORDER = GROUPS.flatMap { it.types }

private data class AccountsData(val accounts: List<Account>, val balances: Map<String, Double>)

/** Accounts as a card wallet: totals, a filter strip, and the cards stacked; tap one to open it where it sits. */
@Composable
fun AccountsScreen(p: Params) {
  val screenW = LocalConfiguration.current.screenWidthDp
  val cardWidth = (screenW - 32).dp // Screen's gutters are 16 each side
  val cardHeight = cardWidth / CARD_RATIO.toFloat()
  var group by rememberSaveable { mutableStateOf("all") }
  // The one open card (null = all closed). Cards keep their place; opening one closes the others.
  var openId by rememberSaveable { mutableStateOf<String?>(null) }

  val data = useLiveQuery(listOf("accounts", "transactions")) { db -> AccountsData(listAccounts(db), accountBalances(db)) }.data
  val accounts = (data?.accounts ?: emptyList()).sortedBy { ORDER.indexOf(it.type) }
  fun bal(a: Account) = data?.balances?.get(a.id) ?: 0.0

  // A card or loan below zero holds your money (overpaid), so it counts as yours, not as a negative debt.
  val owed = accounts.filter { isLiability(it.type) }.sumOf { maxOf(0.0, bal(it)) }
  val owned = accounts.filter { !isLiability(it.type) }.sumOf { bal(it) } + accounts.filter { isLiability(it.type) }.sumOf { maxOf(0.0, -bal(it)) }
  val groups = GROUPS.filter { g -> accounts.any { it.type in g.types } }
  val shown = if (group == "all") accounts else accounts.filter { a -> GROUPS.find { it.id == group }?.types?.contains(a.type) == true }
  val open = shown.find { it.id == openId }
  val openKey = open?.id

  val recent = useLiveQuery(listOf("transactions", "accounts", "categories"), openKey) { db ->
    if (openKey != null) listTransactions(db, accountId = openKey, limit = 3) else emptyList()
  }.data

  fun toggle(a: Account) {
    haptic.light()
    openId = if (openId == a.id) null else a.id
  }

  Screen {
    StackOptions(headerRight = { Button("Add", { router.push("/account-type") }, size = ButtonSize.Sm, variant = ButtonVariant.Tinted, icon = "plus") })

    if (data != null && accounts.isEmpty()) {
      Empty("Add your bank accounts, credit cards, wallets and cash. Enter the last 4 digits so SMS alerts get matched automatically.", art = "accounts")
    }

    if (accounts.isNotEmpty()) {
      val net = owned - owed
      Column(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(14.dp)) {
        Headline("Across your accounts", if (net < 0) "−${money(-net)}" else money(net), null, true, null)
        SplitBar(listOf(owned to theme.primary, owed to theme.danger))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Reading("You have", money(owned), Modifier.weight(1f), dot = theme.primary)
          Reading("You owe", money(owed), Modifier.weight(1f), dot = theme.danger)
          Reading("Accounts", "${accounts.size}", Modifier.weight(1f))
        }
      }

      if (groups.size > 1) TextTabs(listOf(Choice("all", "All")) + groups.map { Choice(it.id, it.label) }, group, { group = it }, Modifier.fillMaxWidth())
    }

    if (shown.isNotEmpty()) {
      Column {
        Text(if (open != null) "Tap the open card to close it" else "Tap a card to open it", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp), Variant.Eyebrow)
        shown.forEachIndexed { i, a ->
          val isOpen = a.id == open?.id
          val prevOpen = i > 0 && shown[i - 1].id == open?.id
          // Closed cards overlap the one before so only its top row shows; nothing overlaps an open card
          // or the details under it. The last card is never covered, so it shows in full.
          val target = if (i == 0) 0.dp else if (prevOpen) 14.dp else CARD_PEEK.toFloat().dp - cardHeight
          val marginTop by animateDpAsState(target, spring(dampingRatio = 0.85f, stiffness = 300f), label = "card")
          Column(
            Modifier.zIndex(i + 1f).layout { m, c ->
              val pl = m.measure(c)
              val top = marginTop.roundToPx()
              layout(pl.width, maxOf(0, pl.height + top)) { pl.place(0, top) }
            },
          ) {
            Box(
              Modifier.pressable(0.98f, label = if (isOpen) "Closes this card" else "Opens this card") { toggle(a) }
                // Shadow cast up onto the card behind: each card visibly sits on top of the previous one.
                .dropShadow(RoundedCornerShape(20.dp), Shadow(radius = 15.dp, color = Color.Black.copy(alpha = 0.38f), offset = DpOffset(0.dp, (-8).dp))),
            ) {
              AccountCard(
                account = a, balance = bal(a), width = cardWidth,
                footer = if (isOpen) ({
                  Box(
                    Modifier.pressable(0.95f, label = "Add an entry to ${a.name}") { router.push("/transaction-form", "accountId" to a.id) }
                      .clip(RoundedCornerShape(10.dp)).background(Color.White).height(36.dp).padding(horizontal = 16.dp),
                    Alignment.Center,
                  ) { Text("Add entry", weight = 600, color = Color(0xFF111111)) }
                }) else null,
              )
            }

            // What the card can't say: limit left, statement day, the last few entries.
            AnimatedVisibility(isOpen, enter = fadeIn(tween(200)), exit = ExitTransition.None) {
              Column(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                val limit = a.creditLimit
                if (isCardLike(a.type) && ((limit != null && limit != 0.0) || (a.billingDay != null && a.billingDay != 0))) {
                  Card {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                      if (limit != null && limit != 0.0) {
                        Stat("Available", money(limit - bal(a)), Modifier.weight(1f))
                        Stat("Limit", money(limit), Modifier.weight(1f))
                      }
                      if (a.billingDay != null && a.billingDay != 0) Stat("Statement", "Day ${a.billingDay}", Modifier.weight(1f))
                    }
                  }
                }
                if (!recent.isNullOrEmpty()) TxnList(rows = recent)
                else Text("No entries on this account yet.", Modifier.fillMaxWidth(), Variant.Small, align = TextAlign.Center)
                Button(
                  "Edit account", { router.push("/account-form", "id" to a.id) },
                  size = ButtonSize.Sm, variant = ButtonVariant.Secondary, icon = "settings", fullWidth = true,
                )
              }
            }
          }
        }
      }
    }

    if (accounts.any { it.type == "credit_card" }) {
      Text(
        "Paying a card bill? Add a Transfer from your bank account to the card so both balances stay correct.",
        Modifier.padding(top = 8.dp), Variant.Small,
      )
    }
  }
}
