package com.pettagam.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.ChestMark
import com.pettagam.app.components.Icon
import com.pettagam.app.lib.haptic
import com.pettagam.app.nav.LightStatusBar
import com.pettagam.app.onboarding.WelcomeSeen
import com.pettagam.app.theme.FontTamil
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.HeroBackdrop
import com.pettagam.app.ui.PressableScale
import com.pettagam.app.ui.RadiusButton
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.tap
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

private class Slide(val title: String, val body: String, val art: @Composable () -> Unit)

private val SLIDES = listOf(
  Slide("Your money,\none strongbox", "Bank accounts, cards, cash, chits, FDs and gold, all in one calm place.") { StrongboxArt() },
  Slide(
    "Spends fill\nthemselves in",
    "Pettagam reads your bank SMS on the phone and adds each spend with its category. You just check and save.",
  ) { SmsArt() },
  Slide("Know what’s due,\nbefore it’s due", "Card bills, FD maturities and chit instalments, always a step ahead.") { DuesArt() },
  Slide("Private\nby design", "No account, no server. Your data stays on your phone, backed up only to your own Google Drive if you choose.") { PrivateArt() },
)

private val WHITE_10 = Color.White.copy(alpha = 0.10f)
private val WHITE_15 = Color.White.copy(alpha = 0.15f)

/** First launch: what Pettagam is, in four swipes, then straight in (no account). Shown once per install. */
@Composable
fun WelcomeScreen() {
  val c = theme
  val pager = rememberPagerState { SLIDES.size }
  val scope = rememberCoroutineScope()
  val page = pager.currentPage
  val last = page == SLIDES.size - 1
  LightStatusBar()

  LaunchedEffect(pager) {
    snapshotFlow { pager.settledPage }.distinctUntilChanged().drop(1).collect { haptic.selection() }
  }

  fun goTo(i: Int) = scope.launch { pager.animateScrollToPage(i) }
  // Marking it seen swaps the welcome screens for the app; Home then opens Backup for "restore".
  fun finish(restore: Boolean) {
    haptic.light()
    WelcomeSeen.markSeen(restore)
  }

  Box(Modifier.fillMaxSize().clipToBounds().background(c.hero)) {
    HeroBackdrop(Modifier.matchParentSize())
    Column(Modifier.fillMaxSize()) {
      // Brand + skip
      Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 12.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.size(36.dp).background(WHITE_10, RoundedCornerShape(10.dp)), Alignment.Center) { ChestMark(22, c.brass) }
          Column {
            Text("Pettagam", variant = Variant.Heading, tone = Tone.OnHero)
            Text("பெட்டகம்", variant = Variant.Caption, color = c.brass, family = FontTamil)
          }
        }
        if (!last) Text("Skip", Modifier.tap { goTo(SLIDES.size - 1) }.padding(4.dp), Variant.Label, color = c.onHeroSoft)
      }

      // Slides
      HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
        val s = SLIDES[i]
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.Center) {
          Box(Modifier.fillMaxWidth().height(260.dp), Alignment.Center) { s.art() }
          Text(
            s.title, Modifier.padding(top = 32.dp).semantics { heading() }, Variant.Display, tone = Tone.OnHero, px = 30, line = 36, letterSpacing = -0.6,
          )
          Text(s.body, Modifier.padding(top = 12.dp).widthIn(max = 330.dp), Variant.Body, line = 21, color = c.onHeroMuted)
        }
      }

      // Dots + actions
      Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 18.dp), Arrangement.spacedBy(16.dp)) {
        Row(Modifier.semantics { contentDescription = "Page ${page + 1} of ${SLIDES.size}" }, Arrangement.spacedBy(6.dp)) {
          // Page dot: stretches into a pill for the current page, following the swipe.
          for (i in SLIDES.indices) {
            val d = abs(pager.currentPage + pager.currentPageOffsetFraction - i).coerceIn(0f, 1f)
            Box(Modifier.alpha(1f - 0.65f * d).width((22 - 15 * d).dp).height(7.dp).background(Color.White, CircleShape))
          }
        }
        PressableScale(
          { if (last) finish(false) else goTo(page + 1) },
          Modifier.clip(RadiusButton).background(Color.White).height(48.dp), outer = Modifier.fillMaxWidth(), hapticKind = "light",
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (last) "Get started" else "Next", weight = 600, size = Size.Xl, color = c.hero)
            Icon("arrowRight", 18, c.hero, 2.2f)
          }
        }
        Text(
          "Restore from Google Drive", Modifier.align(Alignment.CenterHorizontally).tap { finish(true) }.padding(vertical = 4.dp),
          Variant.Label, color = c.onHeroSoft,
        )
      }
    }
  }
}

/* ---------- Slide art: small, calm compositions on frosted tiles ---------- */

@Composable
private fun Glass(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  val shape = RoundedCornerShape(18.dp)
  Column(modifier.clip(shape).background(WHITE_10).border(1.dp, WHITE_10, shape), content = content)
}

@Composable
private fun BoxScope.Orbit(icon: String, align: Alignment, x: Int, y: Int) {
  val shape = RoundedCornerShape(14.dp)
  Box(Modifier.align(align).offset(x.dp, y.dp).size(48.dp).clip(shape).background(WHITE_10).border(1.dp, WHITE_10, shape), Alignment.Center) {
    Icon(icon, 22, Color.White)
  }
}

@Composable
private fun StrongboxArt() {
  Box(Modifier.size(240.dp), Alignment.Center) {
    Box(Modifier.size(124.dp).clip(CircleShape).background(WHITE_10).border(1.dp, WHITE_15, CircleShape), Alignment.Center) { ChestMark(64, theme.brass) }
    Orbit("bank", Alignment.TopStart, 30, 6)
    Orbit("card", Alignment.TopEnd, -16, 18)
    Orbit("coin", Alignment.BottomStart, 6, -22)
    Orbit("chit", Alignment.BottomEnd, -40, -6)
    Orbit("trend", Alignment.TopEnd, 6, 104)
  }
}

@Composable
private fun SmsArt() {
  val c = theme
  Column(Modifier.widthIn(max = 320.dp).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Glass {
      Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text("HDFCBK · SMS", variant = Variant.Caption, color = c.onHeroSoft)
        Text("Sent Rs.390.00 from A/C *9642 to CRAZY SANDWICH on 03/11/26", Modifier.padding(top = 4.dp), Variant.Small, color = c.onHeroMuted)
      }
    }
    Box(Modifier.fillMaxWidth(), Alignment.Center) { Icon("chevronDown", 22, c.brass, 2.4f) }
    Glass(Modifier.fillMaxWidth()) {
      Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(hex("#E4572E33"), RoundedCornerShape(12.dp)), Alignment.Center) { Icon("coffee", 20, hex("#F4A28C")) }
        Column(Modifier.weight(1f)) {
          Text("Crazy Sandwich", weight = 500, tone = Tone.OnHero)
          Text("Food & Dining · HDFC", variant = Variant.Caption, color = c.onHeroSoft)
        }
        Text("−₹390", weight = 500, tone = Tone.OnHero, tabular = true)
        Box(Modifier.size(20.dp).background(c.heroPositive, CircleShape), Alignment.Center) { Icon("check", 12, hex("#0b2422"), 3f) }
      }
    }
  }
}

private class DueRow(val icon: String, val title: String, val sub: String, val right: String, val soon: Boolean = false)

@Composable
private fun DuesArt() {
  val c = theme
  val rows = listOf(
    DueRow("card", "ICICI Amazon card", "Bill due in 3 days", "₹1,999", soon = true),
    DueRow("bank", "SBI fixed deposit", "Matures 12 Dec", "₹1,07,200"),
    DueRow("chit", "Shriram chit", "Instalment on 5th", "₹5,000"),
  )
  Glass(Modifier.widthIn(max = 320.dp).fillMaxWidth()) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
      rows.forEachIndexed { i, r ->
        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(WHITE_10))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
          Box(Modifier.size(36.dp).background(WHITE_10, RoundedCornerShape(10.dp)), Alignment.Center) { Icon(r.icon, 18, Color.White) }
          Column(Modifier.weight(1f)) {
            Text(r.title, weight = 500, tone = Tone.OnHero, maxLines = 1)
            Text(r.sub, variant = Variant.Caption, color = if (r.soon) c.brass else c.onHeroSoft)
          }
          Text(r.right, weight = 500, tone = Tone.OnHero, tabular = true)
        }
      }
    }
  }
}

@Composable
private fun PrivateArt() {
  val c = theme
  val points = listOf("sms" to "SMS read on the phone", "sync" to "Backed up only to your own Google Drive", "lock" to "Works offline")
  Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
    Box(Modifier.size(104.dp).clip(CircleShape).background(WHITE_10).border(1.dp, WHITE_15, CircleShape), Alignment.Center) {
      Icon("lock", 46, c.brass, 1.8f)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      for ((icon, text) in points) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, 16, c.brass)
        Text(text, variant = Variant.Small, color = c.onHeroMuted)
      }
    }
  }
}
