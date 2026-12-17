package com.pettagam.app.nav

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.unit.IntOffset
import android.app.Activity
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pettagam.app.lib.haptic
import com.pettagam.app.screens.*
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.BackButton
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.toast

typealias Params = Map<String, String>

/**
 * Navigation with the same paths as the Expo app: `router.push("/transaction-form", "id" to id)`,
 * `router.push("/investment/$id")`, `router.back()`. "/", "/transactions" and "/investments" are tabs.
 */
@Suppress("ClassName")
object router {
  internal var nav: NavHostController? = null
  internal var tab by mutableStateOf("/")
  private var pending: String? = null

  private fun href(path: String, params: Array<out Pair<String, String?>>): String {
    val q = params.filter { it.second != null }.joinToString("&") { "${it.first}=${Uri.encode(it.second)}" }
    return if (q.isEmpty()) path else path + (if ('?' in path) "&" else "?") + q
  }

  fun push(path: String, vararg params: Pair<String, String?>) = go(href(path, params), false)
  fun replace(path: String, vararg params: Pair<String, String?>) = go(href(path, params), true)
  fun back() { nav?.let { if (it.previousBackStackEntry != null) it.popBackStack() } }
  fun canGoBack() = nav?.previousBackStackEntry != null

  private fun go(href: String, replace: Boolean) {
    val n = nav ?: run { pending = href; return } // before the app is ready (welcome, lock): opened once it is
    if (href.substringBefore('?') in TABS) {
      tab = href.substringBefore('?')
      n.popBackStack("tabs", false)
      return
    }
    // Same screen already on top with the same params: a double tap.
    if (!replace && n.currentBackStackEntry?.arguments?.getString("href") == href) return
    if (replace && n.previousBackStackEntry != null) n.popBackStack()
    n.navigate("screen/${Uri.encode(href)}")
  }

  internal fun attach(n: NavHostController) {
    nav = n
    pending?.let { pending = null; go(it, false) }
  }
}

internal val TABS = listOf("/", "/transactions", "/investments")

private class ScreenDef(val title: String, val modal: Boolean = false, val content: @Composable (Params) -> Unit)

private val SCREENS: Map<String, ScreenDef> = mapOf(
  "/transaction-form" to ScreenDef("Transaction", true) { TransactionFormScreen(it) },
  "/account-form" to ScreenDef("Account", true) { AccountFormScreen(it) },
  "/account-type" to ScreenDef("Account", true) { AccountTypeScreen(it) },
  "/investment-form" to ScreenDef("Investment", true) { InvestmentFormScreen(it) },
  "/investment-type" to ScreenDef("Investment", true) { InvestmentTypeScreen(it) },
  "/investment" to ScreenDef("Investment") { InvestmentDetailScreen(it) },
  "/sms-import" to ScreenDef("Import from SMS") { SmsImportScreen(it) },
  "/statement" to ScreenDef("Check a statement") { StatementScreen(it) },
  "/settings/gmail" to ScreenDef("Gmail") { GmailScreen(it) },
  "/settings/kite" to ScreenDef("Zerodha Kite") { KiteScreen(it) },
  "/ask" to ScreenDef("Ask your money") { AskScreen(it) },
  "/ai-tidy" to ScreenDef("Tidy up with AI") { AiTidyScreen(it) },
  "/more" to ScreenDef("More") { MoreScreen(it) },
  "/account" to ScreenDef("Account") { AccountScreen(it) },
  "/accounts" to ScreenDef("Accounts") { AccountsScreen(it) },
  "/reports" to ScreenDef("Reports") { ReportsScreen(it) },
  "/year" to ScreenDef("Year in review") { YearScreen(it) },
  "/categories" to ScreenDef("Categories") { CategoriesScreen(it) },
  "/tags" to ScreenDef("Tags") { TagsScreen(it) },
  "/tag" to ScreenDef("Tag") { TagScreen(it) },
  "/budgets" to ScreenDef("Budgets") { BudgetsScreen(it) },
  "/budget-form" to ScreenDef("Budget", true) { BudgetFormScreen(it) },
  "/category-form" to ScreenDef("Category", true) { CategoryFormScreen(it) },
  "/settings/appearance" to ScreenDef("Appearance") { AppearanceScreen(it) },
  "/settings/ai" to ScreenDef("AI assistant") { AiAssistantScreen(it) },
  "/settings/reset" to ScreenDef("Erase everything") { ResetScreen(it) },
  "/settings/sync" to ScreenDef("Backup") { SyncScreen(it) },
  "/settings/sms" to ScreenDef("Bank SMS alerts") { SmsAlertsScreen(it) },
  "/settings/developer" to ScreenDef("Developer tools") { DeveloperScreen(it) },
  "/settings/sms-card-test" to ScreenDef("New-SMS card") { SmsCardTestScreen(it) },
  "/settings/sms-lab" to ScreenDef("SMS tester") { SmsLabScreen(it) },
  "/settings/security" to ScreenDef("App lock") { SecurityScreen(it) },
  "/settings/reminders" to ScreenDef("Reminders") { RemindersScreen(it) },
  "/garage" to ScreenDef("Garage") { GarageScreen(it) },
  "/vehicle" to ScreenDef("Garage") { GarageScreen(it) }, // a reminder's link: the garage, at this vehicle
  "/vehicle-form" to ScreenDef("Vehicle", true) { VehicleFormScreen(it) },
  "/goals" to ScreenDef("Goals") { GoalsScreen(it) },
  "/goal-form" to ScreenDef("Goal", true) { GoalFormScreen(it) },
  "/export" to ScreenDef("Export") { ExportScreen(it) },
  "/ai-report" to ScreenDef("Report") { AiReportScreen(it) },
)

/** What a screen can change in its own header. */
class HeaderState {
  var title by mutableStateOf<String?>(null)
  var shown by mutableStateOf(true)
  var right by mutableStateOf<(@Composable () -> Unit)?>(null)
}

private val LocalHeader = compositionLocalOf { HeaderState() }

/** The Expo app's `<Stack.Screen options={{ title, headerRight, headerShown }} />`, called inside a screen. */
@Composable
fun StackOptions(title: String? = null, headerShown: Boolean = true, headerRight: (@Composable () -> Unit)? = null) {
  val h = LocalHeader.current
  SideEffect {
    if (h.title != title) h.title = title
    if (h.shown != headerShown) h.shown = headerShown
    if (h.right !== headerRight) h.right = headerRight
  }
}

/** Status bar icons for a screen whose top is dark in both modes (hero headers). Restores the theme's on leave. */
@Composable
fun LightStatusBar() {
  val activity = LocalActivity.current
  val dark = theme.dark
  DisposableEffect(activity, dark) {
    activity?.let { setStatusIcons(it, light = true) }
    onDispose { activity?.let { setStatusIcons(it, light = dark) } }
  }
}

fun setStatusIcons(a: Activity, light: Boolean) {
  WindowCompat.getInsetsController(a.window, a.window.decorView).isAppearanceLightStatusBars = !light
}

private fun href(e: NavBackStackEntry) = e.arguments?.getString("href") ?: ""

private fun resolve(href: String): Pair<ScreenDef, Params> {
  val uri = Uri.parse(href)
  val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
  val path = uri.path ?: "/more"
  if (path.startsWith("/investment/")) return SCREENS.getValue("/investment") to params + ("id" to path.removePrefix("/investment/"))
  return (SCREENS[path] ?: SCREENS.getValue("/more")) to params
}

@Composable
fun AppNav() {
  val nav = rememberNavController()
  DisposableEffect(nav) {
    router.attach(nav)
    onDispose { if (router.nav === nav) router.nav = null }
  }
  fun modal(e: NavBackStackEntry) = e.destination.route != "tabs" && resolve(href(e)).first.modal
  // A page moves its whole width and is opaque the whole way; the one beneath drifts a little and dims.
  val ms = 320
  val curve = CubicBezierEasing(0.3f, 0.1f, 0.2f, 1f)
  val slide = tween<IntOffset>(ms, easing = curve)
  val dim = tween<Float>(ms, easing = curve)
  val follow = tween<IntOffset>(ms, easing = LinearEasing)
  val followDim = tween<Float>(ms, easing = LinearEasing)
  NavHost(
    nav, "tabs", Modifier.fillMaxSize().background(theme.canvas),
    enterTransition = { if (modal(targetState)) slideInVertically(slide) { it } else slideInHorizontally(slide) { it } },
    exitTransition = { if (modal(targetState)) fadeOut(dim, 0.5f) else slideOutHorizontally(slide) { -it / 4 } + fadeOut(dim, 0.5f) },
    popEnterTransition = { if (modal(initialState)) fadeIn(dim, 0.5f) else slideInHorizontally(slide) { -it / 4 } + fadeIn(dim, 0.5f) },
    popExitTransition = { if (modal(initialState)) slideOutVertically(slide) { it } else slideOutHorizontally(slide) { it } },
    // The back gesture has its own pair (the library's default shrinks the page to the middle and drops it). Always
    // sideways, linear: the page stays under the finger, whichever way it came in.
    predictivePopEnterTransition = { slideInHorizontally(follow) { -it / 4 } + fadeIn(followDim, 0.5f) },
    predictivePopExitTransition = { slideOutHorizontally(follow) { it } },
  ) {
    composable("tabs") { Tabs() }
    composable("screen/{href}", listOf(navArgument("href") { type = NavType.StringType })) { e ->
      val (def, params) = remember(e) { resolve(href(e)) }
      val header = remember(e) { HeaderState() }
      CompositionLocalProvider(LocalHeader provides header) {
        Column(Modifier.fillMaxSize().background(theme.canvas)) {
          if (header.shown) StackHeader(header.title ?: def.title, header.right)
          Box(Modifier.weight(1f)) { def.content(params) }
        }
      }
    }
  }
}

@Composable
fun StackHeader(title: String, right: (@Composable () -> Unit)? = null) {
  Row(Modifier.background(theme.canvas).statusBarsPadding().fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Box(Modifier.weight(1f)) { BackButton() }
    Text(title, Modifier.widthIn(max = 220.dp).semantics { heading() }, Variant.Body, weight = 500, px = 17, align = TextAlign.Center, maxLines = 1)
    Box(Modifier.weight(1f), Alignment.CenterEnd) { right?.invoke() }
  }
}

@Composable
private fun Tabs() {
  val holder = rememberSaveableStateHolder()
  val activity = LocalActivity.current
  var last by remember { mutableStateOf(0L) }
  // Another tab goes back to Home; on Home the first back press warns and a second within 2 s closes the app.
  BackHandler {
    if (router.tab != "/") router.tab = "/"
    else if (System.currentTimeMillis() - last < 2000) activity?.finish()
    else {
      last = System.currentTimeMillis()
      haptic.light()
      toast.info("Press back again to exit", ms = 2000)
    }
  }
  Box(Modifier.fillMaxSize()) {
    holder.SaveableStateProvider(router.tab) {
      when (router.tab) {
        "/transactions" -> TransactionsScreen()
        "/investments" -> InvestmentsScreen()
        else -> HomeScreen()
      }
    }
    Box(Modifier.align(Alignment.BottomCenter)) { TabBar(router.tab) { router.tab = it } }
  }
}
