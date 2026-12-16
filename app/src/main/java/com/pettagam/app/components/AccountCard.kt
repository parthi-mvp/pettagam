package com.pettagam.app.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pettagam.app.catalog.matchBank
import com.pettagam.app.catalog.networkById
import com.pettagam.app.db.ACCOUNT_TYPE_LABELS
import com.pettagam.app.db.Account
import com.pettagam.app.db.isCardLike
import com.pettagam.app.db.isLiability
import com.pettagam.app.db.isPersonal
import com.pettagam.app.lib.money
import com.pettagam.app.theme.hex
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import kotlin.math.abs
import kotlin.math.roundToInt

/** A card is 85.6 × 54 mm, like the real thing. */
const val CARD_RATIO = 1.586f
/** How much of each card shows when it sits in the stack: the logo, name and amount row. */
const val CARD_PEEK = 68

// Cards are physical objects, so they stay dark in light mode too; a bank's brand colour tints them.
private val TYPE_TINT = mapOf(
  "bank" to "#1f3a4d", "overdraft" to "#3b2f4f", "credit_card" to "#26262b", "pay_later" to "#3a2a52", "wallet" to "#2f2a5c", "meal_card" to "#4a3518",
  "fastag" to "#1e3d3a", "cash" to "#2c3a24", "loan" to "#4a2323", "lent" to "#2a3c4a", "borrowed" to "#47302a",
)

/** Mix a hex colour with black: 0 = as is, 1 = black. */
private fun shade(hex: String, amount: Double): String {
  val n = hex.substring(1).toInt(16)
  return "#" + listOf(16, 8, 0).joinToString("") { s -> ((n shr s and 255) * (1 - amount)).roundToInt().toString(16).padStart(2, '0') }
}

/** What the amount on a card means, in two words. */
private fun amountLabel(a: Account, bal: Double): String = when {
  a.type == "lent" -> "they owe you"
  a.type == "borrowed" -> "you owe"
  // Below zero the card holds your money (overpaid, refund): say so rather than "nothing due".
  isLiability(a.type) -> if (bal > 0) "outstanding" else if (bal < 0) "in credit" else "nothing due"
  else -> "balance"
}

private val CHIP_LINE = hex("#a87f2b")

/** The little gold contact chip, drawn so it stays crisp at any size. */
@Composable
private fun Chip() = Canvas(Modifier.size(40.dp, 30.dp)) {
  scale(size.width / 40f, pivot = Offset.Zero) {
    drawRoundRect(Brush.linearGradient(listOf(hex("#f3d98b"), hex("#c99a3a")), Offset(0.5f, 0.5f), Offset(39.5f, 29.5f)), Offset(0.5f, 0.5f), Size(39f, 29f), CornerRadius(6f))
    drawRoundRect(CHIP_LINE, Offset(0.5f, 0.5f), Size(39f, 29f), CornerRadius(6f), Stroke(1f))
    drawRect(CHIP_LINE, Offset(14f, 0.5f), Size(12f, 29f), style = Stroke(1f))
    drawRect(CHIP_LINE, Offset(0.5f, 10f), Size(39f, 10f), style = Stroke(1f))
  }
}

private val WHITE70 = Color.White.copy(alpha = 0.7f)

/**
 * One account as a physical-looking card: brand-tinted gradient with soft contour rings, bank mark,
 * digits, the holder line and the amount. `footer` (the front card's button) sits bottom-right.
 * The top CARD_PEEK dp carry the essentials, because that's all a stacked card shows.
 */
@Composable
fun AccountCard(account: Account, balance: Double, width: Dp, footer: (@Composable () -> Unit)? = null) {
  val a = account
  val bank = if (isPersonal(a.type)) null else matchBank(a.institution)
  // Same bank, different product: cards and loans sit darker than the bank account, so two HDFC cards
  // in the stack don't read as one.
  val base = if (!bank?.color.isNullOrEmpty()) shade(bank!!.color, if (isLiability(a.type)) 0.58 else 0.3) else TYPE_TINT[a.type] ?: TYPE_TINT.getValue("bank")
  val height = width / CARD_RATIO
  val digits = a.last4 ?: a.cardLast4
  val cardLike = isCardLike(a.type)
  val used = if (cardLike && a.creditLimit != null && a.creditLimit != 0.0) (balance / a.creditLimit).coerceIn(0.0, 1.0) else null
  val owed = isLiability(a.type) && balance > 0
  val network = networkById(a.network)
  val shape = RoundedCornerShape(20.dp)
  val top = hex(base)
  val bottom = hex(shade(base, 0.55))

  Box(Modifier.size(width, height).clip(shape).background(top).semantics { contentDescription = "${a.name}, ${money(balance)} ${amountLabel(a, balance)}" }) {
    Canvas(Modifier.matchParentSize()) {
      drawRect(Brush.linearGradient(listOf(top, bottom), Offset.Zero, Offset(size.width, size.height)))
      // Contour rings off the bottom-right corner: texture without a busy pattern.
      for (r in listOf(0.35f, 0.55f, 0.75f, 0.95f, 1.15f)) {
        drawCircle(Color.White.copy(alpha = 0.06f), size.width * r, Offset(size.width * 0.95f, size.height * 1.05f), style = Stroke(1.dp.toPx()))
      }
    }
    // Edge: a faint outline plus a brighter top lip, like light catching a card's edge. In the stack it's
    // what separates one card from the one behind it, even when both are the same colour.
    Box(
      Modifier.matchParentSize().border(
        1.dp, Brush.verticalGradient(0f to Color.White.copy(alpha = 0.32f), (1f / height.value).coerceIn(0f, 1f) to Color.White.copy(alpha = 0.10f), 1f to Color.White.copy(alpha = 0.10f)), shape,
      ),
    )

    Column(Modifier.matchParentSize()) {
      // Peek row: what a stacked card shows.
      Row(Modifier.fillMaxWidth().height(CARD_PEEK.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        BankLogo(institution = if (isPersonal(a.type)) null else a.institution, fallback = ACCOUNT_ICON[a.type] ?: "bank", size = 34)
        Column(Modifier.weight(1f)) {
          Text(bank?.short ?: a.institution ?: a.name, weight = 600, color = Color.White, maxLines = 1)
          Text((ACCOUNT_TYPE_LABELS[a.type] ?: a.type).uppercase(), variant = Variant.Caption, color = WHITE70, letterSpacing = 0.6, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(money(abs(balance), true), tabular = true, weight = 700, color = if (owed) hex("#ffc2b8") else Color.White, px = 19, line = 24, maxLines = 1)
          Text(amountLabel(a, balance), variant = Variant.Caption, color = WHITE70)
        }
      }

      Column(Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
          if (cardLike || !a.cardLast4.isNullOrEmpty()) Chip()
          if (!digits.isNullOrEmpty()) Text("•• $digits", tabular = true, weight = 500, color = Color.White.copy(alpha = 0.85f), letterSpacing = 3)
          if (network != null) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.semantics { contentDescription = network.name }) { NetworkMark(network.id, 20) }
          }
        }

        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
          if (used != null) Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))) {
            Box(Modifier.fillMaxWidth(used.toFloat()).fillMaxHeight().background(if (used > 0.8) hex("#ff9a8a") else Color.White, CircleShape))
          }
          Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp, Alignment.End), Alignment.Bottom) {
            Text(a.name.uppercase(), Modifier.weight(1f), weight = 600, color = Color.White, letterSpacing = 2, maxLines = 1)
            footer?.invoke()
          }
        }
      }
    }
  }
}
