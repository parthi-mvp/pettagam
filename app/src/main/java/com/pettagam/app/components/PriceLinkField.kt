package com.pettagam.app.components

import com.pettagam.app.invest.searchNps
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pettagam.app.invest.searchCoins
import com.pettagam.app.invest.searchFunds
import com.pettagam.app.lib.PriceLink
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.OptionRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

fun canLinkPrice(t: String) = t == "mutual_fund" || t == "crypto" || t == "nps"

/** What the user picked: the price link to store and the fund / coin name. */
data class PricePick(val link: PriceLink, val name: String)

private class PriceResult(val key: String, val title: String, val subtitle: String?, val pick: PricePick)

/**
 * Find the fund (AMFI scheme) or coin this holding is, so its price updates on its own. Searching sends
 * only the words typed. Shows the chosen one with a way to change it.
 */
@Composable
fun PriceLinkField(type: String, value: PriceLink, label: String?, onChange: (PricePick?) -> Unit) {
  val fund = type == "mutual_fund"
  val nps = type == "nps"
  var q by rememberSaveable { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  var results by remember { mutableStateOf<List<PriceResult>?>(null) }
  var error by remember { mutableStateOf<String?>(null) }
  val chosen: Any? = if (fund) value.mfScheme else if (nps) value.npsScheme?.ifEmpty { null } else value.coinId?.ifEmpty { null }
  val scope = rememberCoroutineScope()

  fun search() {
    if (q.trim().length < 2) return
    busy = true
    error = null
    scope.launch {
      try {
        results = if (fund) searchFunds(q.trim()).map { f -> PriceResult(f.code.toString(), f.name, "AMFI code ${f.code}", PricePick(PriceLink().apply { mfScheme = f.code }, f.name)) }
        else if (nps) searchNps(q.trim()).map { s -> PriceResult(s.code, s.name, s.code, PricePick(PriceLink().apply { npsScheme = s.code }, s.name)) }
        else searchCoins(q.trim()).map { c -> PriceResult(c.id, c.name, c.symbol.uppercase(), PricePick(PriceLink().apply { coinId = c.id }, c.name)) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        error = "Couldn’t search. Check your internet and try again."
      } finally {
        busy = false
      }
    }
  }

  if (chosen != null && results == null) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      Text(if (fund) "Fund" else if (nps) "Scheme" else "Coin", variant = Variant.Small)
      OptionRow(
        title = label ?: chosen.toString(),
        subtitle = if (fund) "Price: AMFI NAV, code $chosen" else if (nps) "Price: NPS NAV, $chosen" else "Price in ₹ from CoinGecko",
        active = true,
        onPress = { results = emptyList() },
        trailing = { Text("Change", variant = Variant.Caption) },
      ) {}
    }
    return
  }

  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
      Field(
        label = if (fund) "Find the fund (optional)" else if (nps) "Find the scheme (optional)" else "Find the coin (optional)",
        value = q,
        onChange = { q = it },
        modifier = Modifier.weight(1f),
        placeholder = if (fund) "Parag Parikh Flexi Cap Direct" else if (nps) "HDFC E Tier I" else "Bitcoin",
        imeAction = ImeAction.Search,
        onSubmit = { search() },
        autoCorrect = false,
      )
      Button("Search", { search() }, variant = ButtonVariant.Secondary, size = ButtonSize.Md, enabled = !(busy || q.trim().length < 2))
    }
    if (busy) CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterHorizontally), color = theme.fgMuted, strokeWidth = 2.dp)
    error?.let { Text(it, variant = Variant.Small, tone = Tone.Danger) }
    if (results?.isEmpty() == true && !busy && q.isNotEmpty()) Text("Nothing found. Try fewer words.", variant = Variant.Small)
    results?.forEach { r ->
      OptionRow(
        title = r.title,
        subtitle = r.subtitle,
        onPress = {
          onChange(r.pick)
          results = null
          q = ""
        },
      ) {}
    }
    if (chosen != null) Button("Keep the current one", { results = null }, Modifier.fillMaxWidth(), variant = ButtonVariant.Link, size = ButtonSize.Sm)
    Text(
      (if (fund) "Linked funds take the official NAV each day, so the value stays current. Only the search words are sent." else if (nps) "Linked schemes take the NAV each working day. Holding more than one (E, C, G)? Add each as its own investment." else "Linked coins update their price in rupees. Only the search words are sent."),
      variant = Variant.Caption,
    )
  }
}
