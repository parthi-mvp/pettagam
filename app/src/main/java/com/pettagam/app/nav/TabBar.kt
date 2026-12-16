package com.pettagam.app.nav

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.Icon
import com.pettagam.app.components.QuickAddSheet
import com.pettagam.app.components.VoiceOrb
import com.pettagam.app.components.VoiceOrbit
import com.pettagam.app.lib.haptic
import com.pettagam.app.theme.springSnappy
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.glowEdge
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.shadowFloat

private class TabDef(val route: String, val label: String, val icon: String)

private val TAB_DEFS = listOf(TabDef("/", "Home", "home"), TabDef("/transactions", "Activity", "list"), TabDef("/investments", "Invest", "trend"))

private val BAR = 56.dp
private val NOTCH = 35.dp
/** How far the orb's centre sits below the bar's top edge. */
private val SINK = 3.dp

/** A pill with a smooth bite out of the middle of its top edge, where the orb rests. */
private fun notched(d: Density) = with(d) {
  val corner = 26.dp.toPx(); val r = NOTCH.toPx(); val lip = 11.dp.toPx(); val sink = SINK.toPx()
  GenericShape { size, _ ->
    val cx = size.width / 2
    // The bite is an arc from 20° past the horizontal on each side; a curve rounds the lip into the flat edge.
    val ex = r * 0.94f; val ey = sink + r * 0.342f
    moveTo(corner, 0f)
    lineTo(cx - r - lip, 0f)
    quadraticTo(cx - r, 0f, cx - ex, ey)
    arcTo(Rect(cx - r, sink - r, cx + r, sink + r), 160f, -140f, false)
    quadraticTo(cx + r, 0f, cx + r + lip, 0f)
    lineTo(size.width - corner, 0f)
    arcTo(Rect(size.width - 2 * corner, 0f, size.width, 2 * corner), -90f, 90f, false)
    lineTo(size.width, size.height - corner)
    arcTo(Rect(size.width - 2 * corner, size.height - 2 * corner, size.width, size.height), 0f, 90f, false)
    lineTo(corner, size.height)
    arcTo(Rect(0f, size.height - 2 * corner, 2 * corner, size.height), 90f, 90f, false)
    lineTo(0f, corner)
    arcTo(Rect(0f, 0f, 2 * corner, 2 * corner), 180f, 90f, false)
    close()
  }
}

/** A slim glass bar with the AI orb resting in its notch, and the add button floating above its right end. */
@Composable
fun TabBar(current: String, onSelect: (String) -> Unit) {
  val c = theme
  val quickAdd = rememberSheetRef()
  val density = LocalDensity.current
  val bottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }.coerceAtLeast(10.dp)
  val shape = remember(density) { notched(density) }

  @Composable
  fun RowScope.Item(icon: String, label: String, active: Boolean, role: Role, onPress: () -> Unit) {
    val glow by animateFloatAsState(if (active) 1f else 0f, springSnappy(), label = "tab")
    val light = c.primary
    Column(
      Modifier.weight(1f).fillMaxHeight().pressable(0.92f, label = label, role = role, selected = if (role == Role.Tab) active else null, onPress = onPress)
        .drawBehind { // light pooled under the open tab
          if (glow > 0.01f) drawRect(Brush.radialGradient(listOf(light.copy(alpha = 0.26f * glow.coerceIn(0f, 1f)), Color.Transparent), center.copy(y = size.height), minOf(size.width * 0.5f, size.height * 0.95f)))
        },
      Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
      Icon(icon, 20, if (active) c.primary else c.fgMuted, if (active) 2.1f else 1.7f)
      Text(label, variant = Variant.Caption, weight = if (active) 600 else 400, tone = if (active) Tone.Primary else Tone.Muted, maxLines = 1)
    }
  }

  @Composable
  fun RowScope.Tab(t: TabDef) = Item(t.icon, t.label, current == t.route, Role.Tab) {
    if (current != t.route) haptic.selection()
    onSelect(t.route)
  }

  // Everything around the buttons has no pointer input, so taps there reach the screen.
  Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = bottom)) {
    val add = RoundedCornerShape(17.dp)
    Box(Modifier.align(Alignment.TopEnd).pressable(0.92f, "light", label = "Add") { quickAdd.present() }.shadowFloat(add).clip(add).background(c.primary).size(48.dp), Alignment.Center) {
      Icon("plus", 22, c.onPrimary, 2.2f)
    }
    Row(
      Modifier.padding(top = 60.dp).fillMaxWidth().height(BAR).shadowFloat(shape).clip(shape).background(c.surface.copy(alpha = 0.75f)) /* glass: the page's blur under it shows through */.border(1.dp, glowEdge(0.6f), shape).padding(horizontal = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Tab(TAB_DEFS[0])
      Tab(TAB_DEFS[1])
      Spacer(Modifier.width(NOTCH * 2))
      Tab(TAB_DEFS[2])
      // More isn't a tab: it opens as its own page (back button, no tab bar).
      Item("more", "More", false, Role.Button) { haptic.selection(); router.push("/more") }
    }
    Box(
      Modifier.align(Alignment.TopCenter).padding(top = 60.dp + SINK - 30.dp).pressable(0.9f, "light", label = "Ask AI about your money") { router.push("/ask") }.size(60.dp),
      Alignment.Center,
    ) {
      VoiceOrb("ready", { 0f }, Modifier.requiredSize(76.dp))
      VoiceOrbit(Modifier.matchParentSize())
      Icon("ms:auto_awesome", 22, Color.White)
    }
  }
  QuickAddSheet(quickAdd)
}
