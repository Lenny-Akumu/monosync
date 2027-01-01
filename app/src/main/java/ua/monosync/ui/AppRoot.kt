package ua.monosync.ui

import ua.monosync.data.db.extraRow
import ua.monosync.data.db.more
import androidx.activity.compose.BackHandler
import ua.monosync.ui.components.screenWidth
import ua.monosync.ui.components.barsAndCutout
import ua.monosync.ui.components.isWide
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRail
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import ua.monosync.common.Cash
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import ua.monosync.common.MenuIcon
import ua.monosync.common.MenuIcons
import ua.monosync.common.MenuMark
import ua.monosync.ui.components.GlassTab
import ua.monosync.ui.components.GlassTabBar
import ua.monosync.ui.screens.AppearanceScreen
import androidx.compose.runtime.key
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import ua.monosync.ui.components.FinanceMenu
import ua.monosync.ui.components.LocalFinance
import ua.monosync.ui.components.financePages
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import ua.monosync.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ua.monosync.core.Currency
import ua.monosync.data.db.Kind
import ua.monosync.data.db.cur
import ua.monosync.data.db.Source
import ua.monosync.data.db.TransactionEntity
import ua.monosync.ui.components.FitText
import ua.monosync.ui.components.UpdatePrompt
import androidx.compose.material3.NavigationBarItemDefaults
import kotlinx.coroutines.flow.flowOf
import ua.monosync.ui.theme.LocalLook
import ua.monosync.ui.screens.AccountDialog
import ua.monosync.ui.screens.CashDialog
import ua.monosync.ui.screens.AccountScreen
import ua.monosync.ui.screens.InboxScreen
import ua.monosync.ui.screens.ErrorLogScreen
import ua.monosync.ui.screens.Tabs
import ua.monosync.ui.screens.accentFor
import ua.monosync.ui.screens.homeCards
import ua.monosync.ai.aiConfig
import ua.monosync.core.ai.aiProvider
import ua.monosync.ui.screens.AiScreen
import ua.monosync.ui.screens.BanksScreen
import ua.monosync.ui.screens.ChatScreen
import ua.monosync.core.ai.AppAction
import ua.monosync.ui.screens.UaBankScreen
import androidx.lifecycle.repeatOnLifecycle
import ua.monosync.ui.screens.AddBankAppDialog
import ua.monosync.ui.screens.EbScreen
import ua.monosync.ui.screens.bankPresets
import ua.monosync.ui.screens.AccountsScreen
import ua.monosync.ui.screens.AnalyticsScreen
import ua.monosync.ui.screens.BudgetsScreen
import ua.monosync.ui.screens.CategoriesScreen
import ua.monosync.data.db.isCash
import ua.monosync.data.db.isJar
import ua.monosync.ui.screens.HomeScreen
import ua.monosync.ui.screens.JarsScreen
import ua.monosync.ui.screens.otherSide
import ua.monosync.ui.screens.LogScreen
import ua.monosync.ui.screens.MonoScreen
import ua.monosync.ui.screens.NotionScreen
import ua.monosync.ui.screens.PcScreen
import ua.monosync.ui.screens.SettingsScreen
import ua.monosync.ui.screens.SubscriptionsScreen
import ua.monosync.ui.screens.ReceiptTools
import ua.monosync.ui.screens.TransactionSheet
import ua.monosync.ui.screens.TransactionsScreen

private data class Tab(val route: String, val label: String, val icon: MenuIcon)

@Composable
private fun TabMark(icon: MenuIcon, selected: Boolean) {
    val on by androidx.compose.animation.core.animateFloatAsState(if (selected) 1f else 0f, androidx.compose.animation.core.tween(180), label = "tab")
    MenuMark(icon, on, androidx.compose.material3.LocalContentColor.current)
}

private const val FINANCE = "finance"
private val tabs = listOf(
    Tab("home", "Головна", MenuIcons.Home),
    Tab(FINANCE, "Фінанси", MenuIcons.Finance),
    Tab("analytics", "Аналітика", MenuIcons.Analytics),
    Tab("settings", "Налаштування", MenuIcons.Settings),
)

@Composable
fun AppRoot(vm: MainViewModel, deepLink: DeepLink?, onDeepLinkHandled: () -> Unit) {
    val context = LocalContext.current
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    val settings by vm.settings.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    remember(categories) { ua.monosync.common.CatTints.learn(categories.map { it.groupKey to it.name }) }
    val recent by vm.recent.collectAsStateWithLifecycle()
    val doubles by vm.doubles.collectAsStateWithLifecycle()
    val pending by vm.pendingCount.collectAsStateWithLifecycle()
    val pairing by vm.pairing.collectAsStateWithLifecycle()
    val listener by vm.listenerEnabled.collectAsStateWithLifecycle()
    val monoToken by vm.monoToken.collectAsStateWithLifecycle()
    val notionToken by vm.notionToken.collectAsStateWithLifecycle()
    val monoRunning by vm.monoRunning.collectAsStateWithLifecycle()
    val monoQueued by vm.monoQueued.collectAsStateWithLifecycle()
    val notionRunning by vm.notionRunning.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val aiKeys by vm.aiKeys.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val subscriptions by vm.subscriptions.collectAsStateWithLifecycle()
    val unreadInbox by vm.unreadInbox.collectAsStateWithLifecycle()

    // Ids (not entities) so open sheets and dialogs survive configuration changes.
    var openTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var newTxAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var homeCard by rememberSaveable { mutableStateOf<String?>(null) }
    var newTxFor by rememberSaveable { mutableStateOf<String?>(null) }
    var newTxKind by rememberSaveable { mutableStateOf(Kind.EXPENSE) }
    var cashFor by rememberSaveable { mutableStateOf<String?>(null) }
    var scanNew by rememberSaveable { mutableStateOf(false) }
    var pickNew by rememberSaveable { mutableStateOf(false) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var salaryOpen by rememberSaveable { mutableStateOf(false) }
    var reportOpen by rememberSaveable { mutableStateOf(false) }
    var ratesOpen by rememberSaveable { mutableStateOf(false) }
    var askPhoto by rememberSaveable { mutableStateOf(false) }
    /** What a button in the chat wants to fill in or to find. */
    var newTxFrom by remember { mutableStateOf<AppAction?>(null) }
    var findOps by remember { mutableStateOf<AppAction?>(null) }
    var findDays by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var loanFor by remember { mutableStateOf<ua.monosync.core.Loan?>(null) }
    var loanSub by remember { mutableStateOf<ua.monosync.data.db.SubscriptionEntity?>(null) }
    fun newLoan(title: String = "", payment: Long = 0, currency: Int = ua.monosync.ui.screens.mainCur(accounts, settings.primaryAccountId).iso, first: Long = java.time.LocalDate.now().plusMonths(1).toEpochDay(), parts: Boolean = true) {
        val key = ua.monosync.core.SubscriptionDetector.key(title)
        loanFor = ua.monosync.core.Loan("loan:" + java.util.UUID.randomUUID(), title.take(40), currency, 0, payment, 0, first, parts, match = if (key.isEmpty()) emptySet() else setOf(key))
    }
    var openAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    val storedTx by remember(openTxId) { openTxId?.let { vm.observeTx(it) } ?: flowOf(null) }.collectAsStateWithLifecycle(null)
    val openTx = openTxId?.let { id -> recent.firstOrNull { it.id == id } ?: storedTx?.takeIf { it.id == id && !it.deleted } }
    val openAccount = openAccountId?.let { id -> accounts.firstOrNull { it.id == id } }
    val snackbar = remember { SnackbarHostState() }

    val cloud by vm.drive.collectAsStateWithLifecycle()
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(life) { life.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { vm.followPc() } }
    LaunchedEffect(life) { life.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { vm.followDrive() } }
    val rateBook by vm.rateBook.collectAsStateWithLifecycle()
    val withMono = monoToken != null || accounts.any { it.fromApi }
    val rateCurs = remember(accounts, settings.primaryAccountId) { ua.monosync.ui.screens.homeCards(accounts, settings.primaryAccountId).map { ua.monosync.core.Currency.byIso(it.currency) ?: ua.monosync.core.Currency.UAH }.distinct() }
    LaunchedEffect(life, withMono) { life.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { while (true) { vm.refreshRates(withMono); kotlinx.coroutines.delay(5 * 60_000L) } } }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(ua.monosync.i18n.tr(it))
            vm.consumeMessage()
        }
    }

    /** The page of "Фінанси" that is open, null outside of it. */
    val money = route?.substringBefore('?')?.takeIf { r -> financePages.any { it.route == r } }
    var lastMoney by rememberSaveable { mutableStateOf("transactions") }
    LaunchedEffect(money) { if (money != null) lastMoney = money }
    val tabRoute = if (money != null) FINANCE else route
    val isTab = tabs.any { it.route == tabRoute }
    // Only the state of a tab is kept: anything else would come back in place of the tab under it.
    var cameFrom by rememberSaveable { mutableStateOf<String?>(null) }
    fun openTab(r: String) {
        cameFrom = null
        // A page asked for with its own settings must not come back later in its old state.
        if ('?' in r) runCatching { nav.clearBackStack("budgets?cur={cur}&fill={fill}") }
        nav.navigate(if (r == FINANCE) lastMoney else r) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = isTab }
            launchSingleTop = true
            // The home page is always at the bottom of the stack and has nothing to restore.
            restoreState = '?' !in r && r != "home"
        }
    }
    /** A page that lives in a tab, opened from another page: Back returns there. */
    fun go(r: String) {
        if (r != "settings" && financePages.none { it.route == r.substringBefore('?') }) return nav.navigate(r) { launchSingleTop = true }
        val from = (money ?: route)?.takeIf { it != "home" && '{' !in it && it != r.substringBefore('?') }
        openTab(r)
        cameFrom = from
    }

    val navReady = nav.currentBackStackEntryAsState().value != null
    LaunchedEffect(deepLink, accounts, recent, navReady) {
        if (!navReady) return@LaunchedEffect
        when (deepLink) {
            is DeepLink.Account -> accounts.firstOrNull { it.id == deepLink.id }?.let { openAccountId = it.id; onDeepLinkHandled() }
            is DeepLink.Transaction -> recent.firstOrNull { it.id == deepLink.id }?.let { openTxId = it.id; onDeepLinkHandled() }
            DeepLink.Subscriptions -> { go("subscriptions"); onDeepLinkHandled() }
            is DeepLink.Inbox -> { vm.markInboxRead(deepLink.id); go("inbox"); onDeepLinkHandled() }
            is DeepLink.Open -> if (navReady) {
                openTxId = null; openAccountId = null; cashFor = null; loanFor = null
                newTxAt = null; newTxFor = null; newTxKind = Kind.EXPENSE; newTxFrom = null; askPhoto = false; asked = false
                when (deepLink.what) {
                    "add", "receipt" -> { scanNew = deepLink.what == "receipt"; pickNew = false; asked = scanNew; openTxId = null; newTxAt = System.currentTimeMillis() }
                    "salary" -> salaryOpen = true
                    "rates" -> ratesOpen = true
                    "chat" -> go(if (vm.aiReady()) "chat" else "ai")
                    "ai", "categories", "pc", "budgets", "accounts", "jars", "loans", "marks", "subscriptions", "drive", "settings", "mono", "appearance", "week", "year", "export", "backup", "transactions", "search" -> go(deepLink.what)
                }
                onDeepLinkHandled()
            }
            is DeepLink.Ask -> { 
                vm.setAiKey("claude", "smoke")
                if (deepLink.question == "receipt") vm.smokeReceipt { openTxId = it }
                else { vm.setCash(mapOf(Currency.UAH to 248_055L)) {}; vm.desk.ask(deepLink.question); go("chat") }
                onDeepLinkHandled()
            }
            null -> Unit
        }
    }

    val grantListener = {
        runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        Unit
    }

    var bankApps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }

    val categoryCurrency = settings.budgetCur

    val glass = LocalLook.current.glass
    val glassBackdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    // Sub-screens keep their parent tab selected: the glass bar reports index changes as taps.
    val routeTab = tabs.indexOfFirst { it.route == tabRoute }
    val lastTab = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    if (routeTab >= 0) lastTab.intValue = routeTab
    val tabIndex = androidx.compose.runtime.rememberUpdatedState(if (routeTab >= 0) routeTab else lastTab.intValue)
    val selectedTab = remember { { tabIndex.value } }

    var bankOn by rememberSaveable { mutableStateOf<String?>(null) }
    val bankList = remember(accounts, settings.customBanks) {
        ua.monosync.core.BankOf.choice(accounts.filter { it.confirmed && !it.hidden }.map { it.id }).map { it to ua.monosync.core.BankOf.title(it, settings.customBanks) }
    }
    val bankPick = ua.monosync.ui.screens.BankPick(bankList, bankOn?.takeIf { k -> bankList.any { it.first == k } }) { bankOn = it }
    val hasCards = remember(accounts) { homeCards(accounts, null).isNotEmpty() }
    /** The card shown on the home page is the one to add to, the form can still change it. */
    fun addTx() { newTxFor = homeCard.takeIf { route == "home" }; newTxAt = System.currentTimeMillis() }
    var markOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var debtsOpen by rememberSaveable { mutableStateOf(false) }
    var findMark by rememberSaveable { mutableStateOf<String?>(null) }
    var seekText by rememberSaveable { mutableStateOf("") }
    fun act(a: AppAction) {
        val acc = AppAction.find(accounts.filter { !it.hidden }, a.account) { it.name }
        when (a.verb) {
            AppAction.Verb.ADD, AppAction.Verb.SCAN -> {
                val scan = a.verb == AppAction.Verb.SCAN
                newTxFor = acc?.takeIf { !it.isJar }?.id
                newTxKind = when (a.kind.takeIf { !scan }) { "income" -> Kind.INCOME; "transfer" -> Kind.TRANSFER; else -> Kind.EXPENSE }
                newTxFrom = a; askPhoto = scan; asked = !scan && a.amount != null
                newTxAt = System.currentTimeMillis()
            }
            AppAction.Verb.OPERATIONS -> { findDays = null; findOps = a; openTab("transactions") }
            AppAction.Verb.CARD -> if (acc != null) openAccountId = acc.id else go("accounts")
            AppAction.Verb.BUDGET -> vm.setLimit(a.category, a.amount ?: 0, a.currency)
            AppAction.Verb.SYNC -> vm.syncMono()
            AppAction.Verb.ASK -> vm.desk.ask(a.label)
            AppAction.Verb.OPEN -> when (val p = a.page.orEmpty()) {
                "home", "analytics" -> openTab(p)
                "operations" -> openTab("transactions")
                "cards" -> go("accounts")
                "devices" -> go("pc")
                "rates" -> ratesOpen = true
                "salary" -> salaryOpen = true
                "budgets" -> go(a.currency?.let { "budgets?cur=${it.iso}&fill=false" } ?: "budgets")
                "marks", "debts" -> { markOpen = null; debtsOpen = p == "debts"; go("marks") }
                "jars", "loans", "subscriptions", "categories", "banks", "appearance", "drive", "notion", "ai", "errors", "week", "export", "backup" -> go(p)
                "year" -> go(a.year?.let { "year?y=$it" } ?: "year")
                else -> openTab("settings")
            }
        }
    }
    fun openFound(i: ua.monosync.core.SearchItem) {
        ua.monosync.common.Spot.set(i.spot)
        val id = i.id.substringAfter(':')
        when (i.kind) {
            ua.monosync.core.SearchKind.CARD, ua.monosync.core.SearchKind.JAR -> return go("account/${android.net.Uri.encode(id)}")
            ua.monosync.core.SearchKind.LOAN -> return go("loan/${android.net.Uri.encode(id)}")
            ua.monosync.core.SearchKind.CATEGORY -> if (i.id.startsWith("mark:")) { debtsOpen = false; markOpen = id; return go("marks") } else { findDays = null; findOps = AppAction(AppAction.Verb.OPERATIONS, "", category = i.title); return go("transactions") }
            ua.monosync.core.SearchKind.CHAT -> { vm.desk.chats.firstOrNull { it.id == id }?.let(vm.desk::open); return go("chat") }
            else -> Unit
        }
        when {
            i.go in setOf("mono", "inbox", "log", "chat", "settings", "transactions") || i.go.startsWith("eb/") -> go(i.go)
            i.go == "home" -> openTab("home")
            i.go == "analytics" -> openTab("analytics")
            i.go == "operations" -> go("transactions")
            i.go.startsWith("add:") -> act(AppAction(AppAction.Verb.ADD, "", kind = i.go.substringAfter(':')))
            i.go == "scan" -> act(AppAction(AppAction.Verb.SCAN, ""))
            i.go == "cash" -> cashFor = ""
            i.go == "loan" -> newLoan()
            i.go == "sync" -> act(AppAction(AppAction.Verb.SYNC, ""))
            else -> act(AppAction(AppAction.Verb.OPEN, "", page = i.go))
        }
    }
    val insights by vm.insights.collectAsStateWithLifecycle()
    val door = InsightDoor(insights, settings.calm, { vm.calmOdd(it) }, ::go) { o ->
        val id = o.tx?.toLongOrNull()
        if (id != null) openTxId = id else if (o.kind == ua.monosync.core.OddKind.PRICE) go("subscriptions") else {
            val now = java.time.LocalDate.now()
            findDays = now.withDayOfMonth(1).toEpochDay() to now.toEpochDay()
            findOps = AppAction(AppAction.Verb.OPERATIONS, "", category = o.category, kind = "expense")
            go("transactions")
        }
    }
    val wide = isWide()
    val rail = wide && isTab && !glass
    val barColor = if (LocalLook.current.premium && ua.monosync.ui.screens.isDark()) Color(0xFF151918) else MaterialTheme.colorScheme.surfaceContainer
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    if (rail) SideRail(barColor, tabRoute) { openTab(it) }
    Scaffold(
        // The glass home draws its wallpaper up to the edges and keeps clear of the camera itself.
        modifier = Modifier.weight(1f).then(
            if (wide && !(glass && route == "home")) Modifier.windowInsetsPadding(barsAndCutout.only(if (rail) WindowInsetsSides.End else WindowInsetsSides.Horizontal)) else Modifier,
        ),
        snackbarHost = { SnackbarHost(snackbar, if (glass && isTab) Modifier.padding(bottom = (if (money != null && !wide) 152 else 92).dp) else Modifier) },
        bottomBar = {
            if (isTab && !glass && (!wide || money != null)) Column {
                AnimatedVisibility(money != null) {
                    FinanceMenu(money ?: lastMoney, ::openTab, if (wide) Modifier.background(barColor).navigationBarsPadding() else Modifier, back = barColor)
                }
                if (wide) return@Column
                val bento = LocalLook.current.bento
                val cash = LocalLook.current.premium
                val scheme = MaterialTheme.colorScheme
                NavigationBar(containerColor = barColor) {
                    tabs.forEach { tab ->
                        val selected = tabRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { if (!selected) openTab(tab.route) },
                            icon = { TabMark(tab.icon, selected) },
                            label = { FitText(tab.label) },
                            colors = if (bento) NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                            ) else if (cash) NavigationBarItemDefaults.colors(
                                selectedIconColor = scheme.onPrimaryContainer, selectedTextColor = scheme.onSurface, indicatorColor = scheme.primaryContainer,
                            ) else NavigationBarItemDefaults.colors(),
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(!glass && (route == "home" && !(LocalLook.current.premium && hasCards) || route == "transactions"), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                ExtendedFloatingActionButton(
                    onClick = ::addTx,
                    icon = { Icon(Icons.Rounded.Add, null) },
                    text = { Text("Додати") },
                )
            }
        },
    ) { outer ->
        val padding = if (glass && isTab) PaddingValues(top = outer.calculateTopPadding(), bottom = outer.calculateBottomPadding() + if (money != null && !wide) 152.dp else 92.dp) else outer
        Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().then(
                if (glass) Modifier.layerBackdrop(glassBackdrop).background(MaterialTheme.colorScheme.background) else Modifier,
            ),
        ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalInsights provides door, LocalDoubles provides doubles.keys, ua.monosync.ui.screens.LocalBanks provides bankPick) { NavHost(
            nav, startDestination = "home",
            enterTransition = { fadeIn(tween(220)) }, exitTransition = { fadeOut(tween(140)) },
        ) {
            composable("home") {
                val refreshing by vm.refreshing.collectAsStateWithLifecycle()
                ua.monosync.ui.components.PullBox(refreshing, vm::refresh) {
                    androidx.compose.runtime.CompositionLocalProvider(ua.monosync.ui.screens.LocalSearch provides { seekText = ""; go("search") }, ua.monosync.common.LocalRates provides ua.monosync.common.RateDoor(rateBook, rateCurs, withMono) { ratesOpen = true }) { HomeScreen(
                        settings = settings,
                        accounts = accounts,
                        categories = categories,
                        transactions = recent,
                        pendingCount = pending,
                        listenerEnabled = listener,
                        monoConnected = monoToken != null,
                        monoRunning = monoRunning,
                        monoQueued = monoQueued,
                        contentPadding = padding,
                        onSync = { vm.syncMono(days = it) },
                        onGrantListener = grantListener,
                        onConfirmAccount = { openAccountId = it.id },
                        onOpenCard = { acc, tab -> go("account/${android.net.Uri.encode(acc.id)}?tab=$tab") },
                        onEditCard = { openAccountId = it.id },
                        onJars = { go("jars") },
                        onSetPrimary = { vm.setPrimary(it.id) },
                        onReorder = { vm.reorderAccounts(it) },
                        onOpenTx = { openTxId = it.id },
                        onOpenNotion = { go("notion") },
                        onOpenMono = { go("banks") },
                        onRestore = if (cloud == null) ({ go("drive") }) else null,
                        onSeeAll = { go("transactions") },
                        subscriptions = subscriptions,
                        onBudgets = { go("budgets?cur=${it.iso}&fill=false") },
                        onSalary = { salaryOpen = true },
                        unread = unreadInbox,
                        onOpenInbox = { go("inbox") },
                        onAdd = ::addTx,
                        onCardShown = { homeCard = it },
                        onAnalytics = { openTab("analytics") },
                        onAskAi = if (settings.aiConfig(aiKeys).ready) ({ go("chat") }) else null,
                    ) }
                }
            }
            composable("week") {
                val busy by vm.weekBusy.collectAsStateWithLifecycle()
                ua.monosync.ui.screens.WeekScreen(
                    insights, settings.weekNotes, busy, settings.aiConfig(aiKeys).ready, { vm.askWeek(it) }, { vm.desk.ask(it); go("chat") }, { go("ai") },
                    { w, cat ->
                        findDays = w.from.toEpochDay() to w.to.toEpochDay()
                        findOps = AppAction(AppAction.Verb.OPERATIONS, "", category = cat, kind = "expense")
                        go("transactions")
                    },
                ) { nav.popBackStack() }
            }
            composable("year?y={y}", listOf(navArgument("y") { type = NavType.IntType; defaultValue = 0 })) { e -> ua.monosync.ui.screens.YearScreen(insights, e.arguments?.getInt("y")?.takeIf { it > 0 }, vm.sortBook.collectAsStateWithLifecycle().value.kinds, vm::judge, settings.yearMusic, { vm.setYearMusic(it) }) { nav.popBackStack() } }
            composable("export") {
                val busy by vm.fileBusy.collectAsStateWithLifecycle()
                ua.monosync.ui.screens.ExportScreen(insights, busy, { uri, a, b, pdf -> vm.export(uri, a, b, pdf) }) { nav.popBackStack() }
            }
            composable("backup") {
                val busy by vm.fileBusy.collectAsStateWithLifecycle()
                val copy by vm.copy.collectAsStateWithLifecycle()
                ua.monosync.ui.screens.BackupScreen(busy, copy, { vm.saveCopy(it) }, { vm.openCopy(it) }, { vm.restoreCopy() }, { vm.leaveCopy() }) { nav.popBackStack() }
            }
            composable("errors") {
                val errors by vm.errors.collectAsStateWithLifecycle()
                val failed by vm.failedTx.collectAsStateWithLifecycle()
                ErrorLogScreen(
                    errors = errors,
                    failed = failed,
                    onBack = { nav.popBackStack() },
                    onRetry = { vm.retryFailed() },
                    onClear = { vm.clearErrors() },
                    onOpenTx = { openTxId = it.id },
                    onReport = { reportOpen = true },
                )
            }
            composable("inbox") {
                val items by vm.inbox.collectAsStateWithLifecycle()
                InboxScreen(
                    items = items,
                    onBack = { nav.popBackStack() },
                    onOpen = { item ->
                        vm.markInboxRead(item.id)
                        item.target?.let { go(it) }
                    },
                    onReadAll = { vm.markInboxAllRead() },
                )
            }
            composable(
                "account/{id}?tab={tab}",
                arguments = listOf(
                    navArgument("id") { type = NavType.StringType },
                    navArgument("tab") { type = NavType.StringType; defaultValue = Tabs.ALL },
                ),
            ) { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                val acc = accounts.firstOrNull { it.id == id }
                if (acc == null) {
                    LaunchedEffect(accounts.isEmpty()) { if (accounts.isNotEmpty()) nav.popBackStack() }
                } else {
                    val txs by remember(id) { vm.accountTx(id) }.collectAsStateWithLifecycle(emptyList())
                    AccountScreen(
                        account = acc,
                        accent = accentFor(acc, homeCards(accounts, settings.primaryAccountId)),
                        transactions = txs,
                        accounts = accounts,
                        categories = categories,
                        showSync = settings.notionEnabled,
                        initialTab = entry.arguments?.getString("tab") ?: Tabs.ALL,
                        contentPadding = padding,
                        onBack = { nav.popBackStack() },
                        onEdit = { openAccountId = acc.id },
                        onOpenTx = { openTxId = it.id },
                        onAdd = { newTxFor = acc.id; newTxKind = it; newTxAt = System.currentTimeMillis() },
                        onCash = { cashFor = acc.id },
                    )
                }
            }
            composable("transactions") {
                TransactionsScreen(accounts, categories, vm.history.collectAsStateWithLifecycle().value.ifEmpty { recent }, settings.notionEnabled, padding, findOps, findDays, { findOps = null; findDays = null }, findMark, { findMark = null }, vm.questions.collectAsStateWithLifecycle().value, { vm.acceptSort(it.tx, it.category.id) }, { vm.refuseSort(it.tx, it.category) }) { openTxId = it.id }
            }
            composable("analytics") {
                val month by vm.month.collectAsStateWithLifecycle()
                val monthTx by vm.monthTx.collectAsStateWithLifecycle()
                val prevTx by vm.prevMonthTx.collectAsStateWithLifecycle()
                val halfYear by vm.halfYear.collectAsStateWithLifecycle()
                AnalyticsScreen(
                    month = month,
                    transactions = monthTx,
                    previous = prevTx,
                    accounts = accounts,
                    categories = categories,
                    budgetCurrency = settings.budgetCur,
                    main = ua.monosync.ui.screens.mainCur(accounts, settings.primaryAccountId),
                    halfYear = halfYear,
                    onBudgets = { cur, fill -> go("budgets?cur=${cur.iso}&fill=$fill") },
                    showSync = settings.notionEnabled,
                    contentPadding = padding,
                    onMonth = vm::setMonth,
                    onOpenTx = { openTxId = it.id },
                )
            }
            composable("settings") {
                val drive by vm.drive.collectAsStateWithLifecycle()
                val driveStatus by vm.driveStatus.collectAsStateWithLifecycle()
                SettingsScreen(
                    drive = drive, driveStatus = driveStatus, onDrive = { go("drive") },
                    onAskReceipt = { vm.setAskReceipt(it) },
                    settings = settings,
                    listenerEnabled = listener,
                    monoConnected = monoToken != null,
                    contentPadding = padding,
                    onGrantListener = grantListener,
                    onMono = { go("banks") },
                    onBudgets = { go("budgets") },
                    onCategories = { go("categories") },
                    onNotion = { go("notion") },
                    onAi = { go("ai") },
                    aiConnected = settings.aiConfig(aiKeys).ready,
                    onLog = { go("log") },
                    onPc = { go("pc") },
                    pcName = pairing?.let { it.name.ifBlank { "ПК" } },
                    onErrors = { go("errors") },
                    onReport = { reportOpen = true },
                    onAppearance = { go("appearance") },
                    onDynamicColor = { vm.setDynamicColor(it) },
                    onHomeStyle = { vm.setHomeStyle(it) },
                    onNotifyOnRecord = { vm.setNotifyOnRecord(it) },
                    onBackup = { go("backup") },
                    onExport = { go("export") },
                    onWeekNews = { vm.setWeekNews(it) },
                    onOddNews = { vm.setOddNews(it) },
                    onSnow = { vm.setSnow(it) },
                    salary = insights?.salary,
                    onSalary = { salaryOpen = true },
                    onWinterIcon = { vm.setWinterIcon(it) },
                )
            }
            composable("appearance") {
                AppearanceScreen(
                    settings = settings,
                    onBack = { nav.popBackStack() },
                    onHomeStyle = { vm.setHomeStyle(it) },
                    onCardStyle = { vm.setCardStyle(it) },
                    onTheme = { vm.setTheme(it) },
                    onAccent = { vm.setAccent(it) },
                    onDynamicColor = { vm.setDynamicColor(it) },
                    onSnow = { vm.setSnow(it) },
                    onLogos = { vm.setLogos(it) },
                    onLite = { vm.setLite(it) },
                    onCardLean = { vm.setCardLean(it) },
                    onWinterIcon = { vm.setWinterIcon(it) },
                )
            }
            composable("pc") {
                val pcStatus by vm.pcStatus.collectAsStateWithLifecycle()
                val drive by vm.drive.collectAsStateWithLifecycle()
                PcScreen(
                    pairing, pcStatus, onBack = { nav.popBackStack() }, onPair = { vm.pairPc(it) }, onSync = { vm.syncPc() }, onUnpair = { vm.unpairPc() },
                    drive = drive, onDrive = { go("drive") },
                )
            }
            composable("drive") {
                val drive by vm.drive.collectAsStateWithLifecycle()
                val driveStatus by vm.driveStatus.collectAsStateWithLifecycle()
                val door by vm.driveDoor.collectAsStateWithLifecycle()
                ua.monosync.ui.screens.DriveScreen(
                    drive, driveStatus, door, pairing != null, onBack = { nav.popBackStack() },
                    onAccount = { vm.enterDrive(it) }, onAsked = { vm.driveAsked() }, onAnswer = { vm.driveAnswer(it) },
                    onSync = { vm.syncDrive() }, onLeave = { vm.leaveDrive() }, onFromPc = { vm.askDrive() },
                )
            }
            composable("mono") {
                MonoScreen(
                    settings = settings,
                    connected = monoToken != null,
                    running = monoRunning,
                    queued = monoQueued,
                    busy = busy,
                    onBack = { nav.popBackStack() },
                    onConnect = { vm.connectMono(it) },
                    onDisconnect = { vm.disconnectMono() },
                    onSync = { vm.syncMono(it) },
                    onAutoSync = { vm.setMonoAutoSync(it) },
                    onHistoryDays = { vm.setHistoryDays(it) },
                )
            }
            composable("notion") {
                val discovery by vm.discovery.collectAsStateWithLifecycle()
                val notionParents by vm.notionParents.collectAsStateWithLifecycle()
                NotionScreen(
                    settings = settings,
                    hasToken = notionToken != null,
                    discovery = discovery,
                    pendingCount = pending,
                    running = notionRunning,
                    busy = busy,
                    onBack = { vm.cancelDiscovery(); vm.cancelNotionParents(); nav.popBackStack() },
                    onDiscover = { vm.discoverNotion(it) },
                    onRole = { role, ds -> vm.setRole(role, ds) },
                    onCurrency = { vm.setDiscoveryCurrency(it) },
                    preview = { vm.previewConfig() },
                    onSave = { vm.saveNotion { } },
                    onCancelDiscovery = { vm.cancelDiscovery() },
                    onRefreshLookups = { vm.refreshNotionLookups() },
                    onPush = { vm.pushNotion() },
                    onEnabled = { vm.setNotionEnabled(it) },
                    onIncludeTime = { vm.setNotionIncludeTime(it) },
                    onStartAt = { vm.setNotionStartAt(it) },
                    onDisconnect = { vm.disconnectNotion() },
                    parents = notionParents,
                    defaultCurrency = accounts.firstOrNull { it.id == settings.primaryAccountId }?.cur ?: Currency.UAH,
                    onFindParents = { vm.findNotionParents(it) },
                    onCancelParents = { vm.cancelNotionParents() },
                    onCreateTemplate = { page, cur -> vm.createNotionTemplate(page, cur) },
                )
            }
            composable("accounts") { InFinance(padding) {
                AccountsScreen(settings, accounts, onBack = { nav.popBackStack() }, onOpen = { openAccountId = it.id }, onAddCash = { cashFor = "" }, onBank = { go("banks") }, onOrder = { vm.reorderAccounts(it) })
            } }
            composable("marks") { InFinance(padding) {
                ua.monosync.ui.screens.MarksScreen(
                    vm.insights.collectAsStateWithLifecycle().value?.txs.orEmpty(), settings.marks, settings.debts, markOpen, { markOpen = it }, debtsOpen, { debtsOpen = it },
                    ua.monosync.common.ExtraActions(
                        tx = { openTxId = it.toLongOrNull() }, ops = { findMark = it; go("transactions") }, days = {}, add = { vm.addMark(it) },
                        rename = { a, b -> vm.changeMark(a, b) }, remove = { vm.changeMark(it, null) }, paid = { id, who, on -> id.toLongOrNull()?.let { vm.paidShare(it, who, on) } ?: vm.paidOwed(id, on) }, owe = { id, d -> vm.owe(id, d) },
                    ),
                    onDays = { n, d -> vm.setMarkDays(n, d) }, onBack = { nav.popBackStack() },
                )
            } }
            composable("loans") { InFinance(padding) {
                val loans by vm.loans.collectAsStateWithLifecycle()
                ua.monosync.ui.screens.LoansScreen(
                    loans.first, loans.second, accounts,
                    ua.monosync.common.LoanActions({ newLoan() }, { go("loan/${android.net.Uri.encode(it.id)}") }, { vm.payLoan(it) }, { h -> newLoan(h.title, h.payment, h.currency, h.first, h.parts) }, { vm.saveLoan(ua.monosync.core.Loans.skip(it)) }),
                    onBack = { nav.popBackStack() },
                )
            } }
            composable("loan/{id}", listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                val loans by vm.loans.collectAsStateWithLifecycle()
                val i = loans.first.indexOfFirst { it.loan.id == entry.arguments?.getString("id") }
                if (i < 0) LaunchedEffect(loans.first.isEmpty()) { if (loans.first.isNotEmpty()) nav.popBackStack() }
                else loans.first[i].let { s -> ua.monosync.ui.screens.LoanScreen(s, ua.monosync.common.loanTint(s.loan, i), { nav.popBackStack() }, { loanFor = s.loan }) { vm.payLoan(s) } }
            }
            composable("jars") { InFinance(padding) {
                val halfYear by vm.halfYear.collectAsStateWithLifecycle()
                JarsScreen(accounts, halfYear, settings.jarGlass, vm::setJarGlass, onBack = { nav.popBackStack() }, onTint = { a, skin -> vm.setCardPreset(a, skin) }, onOpen = { go("account/${android.net.Uri.encode(it.id)}") })
            } }
            composable(
                "budgets?cur={cur}&fill={fill}",
                listOf(navArgument("cur") { type = NavType.IntType; defaultValue = 0 }, navArgument("fill") { type = NavType.BoolType; defaultValue = false }),
            ) { entry ->
                val halfYear by vm.halfYear.collectAsStateWithLifecycle()
                BudgetsScreen(
                    categories = categories, accounts = accounts, transactions = halfYear, main = settings.budgetCur,
                    start = Currency.byIso(entry.arguments?.getInt("cur")) ?: ua.monosync.ui.screens.mainCur(accounts, settings.primaryAccountId), fill = entry.arguments?.getBoolean("fill") == true,
                    onBack = { nav.popBackStack() }, onLimits = { c, l -> vm.setLimits(c, l) }, onLeave = { vm.sendLimits(it) },
                    onNewCategory = { go("categories") },
                )
            }
            composable("categories") {
                val rules by vm.rules.collectAsStateWithLifecycle()
                CategoriesScreen(
                    categories = categories,
                    rules = rules,
                    notionConnected = settings.notionConfig != null && settings.notionEnabled,
                    currency = categoryCurrency,
                    onBack = { nav.popBackStack() },
                    onDeleteRule = { vm.deleteRule(it) },
                    onCreate = { name, budget, group, icon -> vm.createCategory(name, budget, group, icon) },
                    onUpdate = { vm.updateCategory(it) },
                    onDelete = { vm.deleteCategory(it) },
                )
            }
            composable("ai") {
                val aiModels by vm.aiModels.collectAsStateWithLifecycle()
                androidx.compose.runtime.LaunchedEffect(Unit) { vm.loadAiModels() }
                AiScreen(
                    settings = settings,
                    connected = settings.aiConfig(aiKeys).ready,
                    hasKey = settings.aiProvider in aiKeys,
                    models = aiModels,
                    phone = vm.phoneAi,
                    onBack = { nav.popBackStack() },
                    onProvider = { vm.setAiProvider(it) },
                    onKey = { vm.setAiKey(settings.aiProvider, it) },
                    onUrl = { vm.setAiUrl(it) },
                    onModel = { vm.setAiModel(settings.aiProvider, it) },
                    onParse = { vm.setAiParse(it) },
                    onSort = { vm.setAiSort(it) },
                    onChat = { if (!nav.popBackStack("chat", false)) go("chat") },
                )
            }
            composable("search") {
                LaunchedEffect(Unit) { vm.desk.load() }
                val loans by vm.loans.collectAsStateWithLifecycle()
                ua.monosync.ui.screens.SearchScreen(
                    seekText, { seekText = it }, accounts, categories, vm.history.collectAsStateWithLifecycle().value.ifEmpty { recent }, subscriptions, loans.first, vm.desk.chats, settings.customBanks, settings.marks.keys,
                    if (settings.aiConfig(aiKeys).ready) vm::seek else null, ::openFound, { openTxId = it.id },
                    { f ->
                        findDays = if (f.from == null && f.to == null) null else (f.from ?: java.time.LocalDate.of(2000, 1, 1)).toEpochDay() to (f.to ?: java.time.LocalDate.now()).toEpochDay()
                        findOps = AppAction(AppAction.Verb.OPERATIONS, "", name = f.query, category = f.category, account = f.account, kind = f.kind)
                        go("transactions")
                    },
                    { q -> go("chat"); vm.desk.ask(q) }, onClose = { nav.popBackStack() },
                )
            }
            composable("chat") {
                ChatScreen(aiProvider(settings.aiProvider).title, vm.desk, accounts, ::act, onBack = { nav.popBackStack() }, onFiles = { vm.attach(it) }, onSay = { vm.say(it) }, onSetup = { go("ai") })
            }
            composable("banks") {
                val ebSession by vm.ebSession.collectAsStateWithLifecycle()
                BanksScreen(
                    settings = settings,
                    monoConnected = monoToken != null,
                    ebConnected = ebSession != null,
                    onBack = { nav.popBackStack() },
                    onMonoEnabled = { vm.setMonoEnabled(it) },
                    onOpenMono = { go("mono") },
                    onOpenEb = { go("eb/" + (it?.key ?: "other")) },
                    onOpenUa = { go("ua/" + android.net.Uri.encode(it)) },
                    onUaBank = { key, on -> vm.setUaBank(key, on); if (on) go("ua/$key") },
                    onAddApp = { bankApps = vm.moneyApps() },
                )
                bankApps?.let { apps ->
                    AddBankAppDialog(
                        apps = apps.filter { (pkg, _) -> pkg !in settings.customBanks && ua.monosync.core.UaBanks.byPackage(pkg) == null },
                        onPick = { pkg, label -> vm.setCustomBank(pkg, label); bankApps = null; go("ua/" + android.net.Uri.encode("app:$pkg")) },
                        onDismiss = { bankApps = null },
                    )
                }
            }
            composable("ua/{source}") { entry ->
                val source = entry.arguments?.getString("source")?.let { android.net.Uri.decode(it) } ?: return@composable
                val pkg = source.removePrefix("app:").takeIf { source.startsWith("app:") }
                val name = pkg?.let { settings.customBanks[it] } ?: ua.monosync.core.UaBanks.byKey(source)?.name ?: source
                val pushes by remember(source) { vm.bankPushes(source) }.collectAsStateWithLifecycle(emptyList())
                UaBankScreen(
                    source = source,
                    name = name,
                    pushes = pushes,
                    listenerEnabled = listener,
                    busy = busy,
                    onBack = { nav.popBackStack() },
                    onGrantListener = grantListener,
                    onImport = { vm.importStatement(it, source, name) },
                    onRemove = {
                        if (pkg != null) vm.setCustomBank(pkg, null) else vm.setUaBank(source, false)
                        nav.popBackStack()
                    },
                )
            }
            composable("eb/{bank}") { entry ->
                val key = entry.arguments?.getString("bank")
                val preset = bankPresets.firstOrNull { it.key == key && it.aspsp != null }
                val ebSession by vm.ebSession.collectAsStateWithLifecycle()
                val ebKey by vm.ebKey.collectAsStateWithLifecycle()
                val ebRunning by vm.ebRunning.collectAsStateWithLifecycle()
                val aspsps by vm.aspsps.collectAsStateWithLifecycle()
                val authUrl by vm.ebAuthUrl.collectAsStateWithLifecycle()
                EbScreen(
                    settings = settings,
                    preset = preset,
                    hasKey = ebKey != null,
                    connected = ebSession != null,
                    running = ebRunning,
                    busy = busy,
                    aspsps = aspsps,
                    authUrl = authUrl,
                    onBack = { nav.popBackStack() },
                    onAppId = { vm.setEbAppId(it) },
                    onRedirect = { vm.setEbRedirect(it) },
                    onImportKey = { vm.importEbKey(it) },
                    onLoadAspsps = { vm.loadAspsps(it) },
                    onBank = { name, country -> vm.setEbBank(name, country) },
                    onLogin = { name, country -> vm.startEbAuth(name, country) },
                    onAuthResult = { vm.finishEbAuth(it) },
                    onCloseAuth = { vm.closeEbAuth() },
                    onSync = { vm.syncEb() },
                    onDisconnect = { vm.disconnectEb() },
                )
            }
            composable("subscriptions") { InFinance(padding) {
                SubscriptionsScreen(
                    settings = settings,
                    main = ua.monosync.ui.screens.mainCur(accounts, settings.primaryAccountId),
                    subscriptions = subscriptions,
                    busy = busy,
                    onBack = { nav.popBackStack() },
                    onRemindersOn = { vm.setSubReminders(it) },
                    onRemindDays = { vm.setSubRemindDays(it) },
                    onRefresh = { vm.refreshSubscriptions() },
                    onUpdate = { vm.updateSubscription(it) },
                    onDismiss = { vm.dismissSubscription(it) },
                    onLoan = { s -> vm.loanOf(s) { loanFor = it; loanSub = s } },
                    transactions = recent,
                    onAdd = { vm.markAsSubscription(it) },
                )
            } }
            composable("log") {
                val log by vm.rawLog.collectAsStateWithLifecycle()
                LogScreen(log, onBack = { nav.popBackStack() }, onClear = { vm.clearLog() })
            }
        } }
        BackHandler(isTab && cameFrom != null) {
            val r = cameFrom ?: return@BackHandler
            if (tabs.any { it.route == r } || financePages.any { it.route == r }) openTab(r) else { cameFrom = null; nav.navigate(r) { launchSingleTop = true } }
        }
        }
        if (glass) androidx.compose.animation.AnimatedVisibility(
            isTab,
            enter = fadeIn() + androidx.compose.animation.slideInVertically { it },
            exit = fadeOut() + androidx.compose.animation.slideOutVertically { it },
            modifier = Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter),
        ) {
            Column {
                AnimatedVisibility(money != null && !wide) {
                    FinanceMenu(money ?: lastMoney, ::openTab, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).widthIn(max = 640.dp), glassBackdrop)
                }
                GlassTabBar(
                    backdrop = glassBackdrop,
                    tabs = tabs.map { GlassTab(it.label, it.icon) },
                    selected = selectedTab,
                    onSelect = { i -> if (isTab) tabs.getOrNull(i)?.let { if (it.route != tabRoute) openTab(it.route) } },
                    action = if (route == "home" || route == "transactions") Icons.Rounded.Add else null,
                    actionLabel = "Додати",
                    onAction = ::addTx,
                    modifier = Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = if (wide) 6.dp else 12.dp).widthIn(max = if (wide) minOf(440, screenWidth() - 290).dp else 640.dp),
                )
            }
        }
        if (glass && wide) androidx.compose.animation.AnimatedVisibility(money != null, Modifier.align(Alignment.BottomStart), enter = fadeIn(), exit = fadeOut()) {
            val width = screenWidth()
            FinanceMenu(money ?: lastMoney, ::openTab, Modifier.navigationBarsPadding().padding(start = 16.dp, bottom = 12.dp).width((width - minOf(440, width - 290) - 90).coerceAtLeast(180).dp), glassBackdrop)
        }
        }
    }
    }

    UpdatePrompt()

    val book by vm.sortBook.collectAsStateWithLifecycle()
    val photoTools = ReceiptTools(vm::readReceipt, vm::addPhoto, vm::photoFile, { vm.dropPhoto(it) }, vm::readSlip, vm::feeOf) { old, t, fee -> vm.setFee(old, t, fee) }
    val sortTools = ua.monosync.ui.screens.SortTools(if (settings.aiSort) book else ua.monosync.core.ai.SortBook(emptyMap()), { t, c -> vm.acceptSort(t, c.id) }, { t, c -> vm.refuseSort(t, c) },
        openTx?.let { t -> insights?.takeIf { it.salary?.currency?.iso == t.currency }?.let { "${t.id}" in it.pays } }, vm::paySay, vm::setFace)

    val past = if (openTx != null || newTxAt != null) vm.history.collectAsStateWithLifecycle().value else emptyList()
    val extraTools = remember(past, recent, settings.marks, settings.debts) {
        val all = past.ifEmpty { recent }
        ua.monosync.ui.screens.ExtraTools(
            (settings.marks.keys + all.flatMap { it.more.marks }).distinct(), (ua.monosync.core.Owed.all(settings.debts).values.map { it.who } + all.flatMap { t -> t.more.shares.map { it.name } }).distinctBy { it.lowercase() },
        ) { t, q -> ua.monosync.core.Extras.choices(all.map { it.extraRow() } + ua.monosync.core.Owed.rows(settings.debts), t.extraRow(), q) }
    }

    openTx?.let { tx -> key(tx.id) {
        TransactionSheet(
            initial = tx,
            twinOf = doubles[tx.id],
            onDouble = { vm.answerDouble(tx, it) },
            otherAmount = remember(tx, recent) { otherSide(tx, accounts, recent) },
            isNew = false,
            accounts = accounts,
            categories = categories,
            notionEnabled = settings.notionEnabled && settings.notionConfig != null,
            onSave = { updated, categoryChanged ->
                if (categoryChanged) vm.setCategory(updated, updated.categoryId) else vm.saveTransaction(updated)
            },
            onDelete = { vm.deleteTransaction(it) },
            onResend = { vm.resend(it) },
            onMarkSubscription = { vm.markAsSubscription(it) },
            onLoan = { t -> newLoan(t.description, -t.amount, t.currency, java.time.Instant.ofEpochMilli(t.time).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()) },
            budgetCurrency = categoryCurrency,
            notionCategories = settings.notionConfig != null && settings.notionEnabled,
            onCreateCategory = { name, budget, group, icon, done -> vm.createCategory(name, budget, group, icon, done) },
            receipts = photoTools,
            sorting = sortTools,
            extras = extraTools,
            onOwnCash = if (accounts.any { it.isCash && !it.hidden }) ({ t -> vm.askCash(t) }) else null,
            onDismiss = { openTxId = null },
        )
    } }
    newTxAt?.let { at -> key(at, accounts.isEmpty()) {
        val draft = remember(at) {
            val acc = accounts.firstOrNull { it.id == newTxFor }
                ?: accounts.firstOrNull { it.id == settings.primaryAccountId && !it.hidden }
                ?: accounts.firstOrNull { it.confirmed && !it.hidden }
            TransactionEntity(
                accountId = acc?.id ?: "",
                time = at,
                amount = newTxFrom?.amount ?: 0,
                currency = acc?.currency ?: Currency.UAH.iso,
                description = newTxFrom?.name.orEmpty(),
                categoryId = AppAction.find(categories, newTxFrom?.category) { it.name }?.id,
                kind = newTxKind,
                source = Source.MANUAL,
            )
        }
        fun closeNew() { newTxAt = null; newTxFor = null; newTxKind = Kind.EXPENSE; newTxFrom = null; askPhoto = false; scanNew = false; pickNew = false; asked = false }
        if ((settings.askReceipt || askPhoto) && !asked && newTxKind == Kind.EXPENSE) {
            val aiOn by androidx.compose.runtime.produceState<Boolean?>(null) { value = vm.aiReady() }
            aiOn?.let { on -> ua.monosync.ui.screens.ReceiptDialog(
                ready = on,
                onDismiss = ::closeNew,
                onNever = { vm.setAskReceipt(false) },
                onPhoto = { camera -> scanNew = camera; pickNew = !camera; asked = true },
                onConnect = { closeNew(); go("ai") },
                onManual = { asked = true },
            ) }
        } else TransactionSheet(
            initial = draft,
            isNew = true,
            accounts = accounts,
            categories = categories,
            notionEnabled = false,
            onSave = { tx, _ -> vm.addManual(tx) },
            onDelete = {},
            onResend = {},
            budgetCurrency = categoryCurrency,
            notionCategories = settings.notionConfig != null && settings.notionEnabled,
            onCreateCategory = { name, budget, group, icon, done -> vm.createCategory(name, budget, group, icon, done) },
            receipts = photoTools,
            sorting = sortTools,
            extras = extraTools,
            onDismiss = ::closeNew,
            scan = scanNew,
            pick = pickNew,
            twin = { vm.twin(it) },
            onTwin = { t, r, photo -> vm.saveTransaction(t.copy(receipt = r.toJson(), photo = photo ?: t.photo)); openTxId = t.id },
            onAddCash = { sums, done -> vm.setCash(sums, done) },
        )
    } }
    if (reportOpen) {
        val errors by vm.errors.collectAsStateWithLifecycle()
        val failed by vm.failedTx.collectAsStateWithLifecycle()
        ua.monosync.ui.screens.ReportDialog(errors.map { "${it.title}: ${it.text}" } + failed.mapNotNull { it.syncError }) { reportOpen = false }
    }
    if (ratesOpen) {
        val busy by vm.rateBusy.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) { vm.refreshRates(withMono) }
        ua.monosync.ui.screens.RatesDialog(rateBook, withMono, rateCurs, busy, { vm.refreshRates(withMono, true) }, { a, b, f -> vm.pickRates(a, b, f) }) { ratesOpen = false }
    }
    if (salaryOpen) insights?.let { d ->
        ua.monosync.ui.screens.SalaryDialog(d.salary, accounts, ua.monosync.ui.screens.mainCur(accounts, settings.primaryAccountId), d::salariesFor, { salaryOpen = false }) { vm.setSalary(it); salaryOpen = false }
    }
    loanFor?.let { l -> key(l.id) {
        val states by vm.loans.collectAsStateWithLifecycle()
        val now = states.first.firstOrNull { it.loan.id == l.id }
        val aiOk by androidx.compose.runtime.produceState(false) { value = vm.aiReady() }
        ua.monosync.ui.screens.LoanDialog(l, now, now != null, accounts, aiOk, vm::readLoan, { loanFor = null; loanSub = null; go("ai") }, { loanFor = null; loanSub = null }) { saved -> vm.saveLoan(saved); loanSub?.let { vm.dismissSubscription(it) } }
    } }
    openAccount?.let { fresh -> key(fresh.id) {
        AccountDialog(
            account = fresh,
            allAccounts = accounts,
            notionAccounts = settings.notionAccounts,
            suggestedNotion = vm.guessNotionAccount(fresh),
            isPrimary = settings.primaryAccountId == fresh.id,
            onConfirm = { name, currency, notionId -> vm.confirmAccount(fresh, name, currency, notionId) },
            onUpdate = { vm.updateAccount(it) },
            onSetPrimary = { vm.setPrimary(fresh.id) },
            onMerge = { vm.mergeAccounts(fresh, it) },
            onDelete = { vm.deleteAccount(fresh) },
            onDismiss = { openAccountId = null },
            onSkin = { vm.setCardSkin(fresh, it) },
            onPreset = { vm.setCardPreset(fresh, it) },
            ownSkins = vm.ownSkins.collectAsStateWithLifecycle().value,
            onForget = { vm.forgetSkin(it) },
            onCash = { cashFor = fresh.id },
            onLimit = { a, b -> vm.noteLimit(fresh, a, b) },
        )
    } }
    val question by vm.cashQuestion.collectAsStateWithLifecycle()
    question?.takeIf { openTxId == null && newTxAt == null }?.let { q -> key(q.tx.id) {
        ua.monosync.ui.screens.CashInDialog(
            q.tx, q.boxes, accounts.firstOrNull { it.id == q.tx.accountId }?.name, accounts.firstOrNull { it.id == q.tx.accountId }?.maskedPan?.takeLast(4), photoTools,
            onTake = { box, given, fee, photo -> vm.fromCash(q.tx, box, given, fee, photo) }, onForeign = { vm.notCash(q.tx) }, onLater = { vm.cashLater() },
        )
    } }
    insights?.missed?.takeIf { openTxId == null && newTxAt == null && question == null && !salaryOpen && !ratesOpen && openAccountId == null && cashFor == null }?.let { (m, alike) -> key(m.id) {
        ua.monosync.ui.screens.SalaryAskDialog(m, alike, accounts, { vm.payThis(m, it) }, { p, v -> vm.payAdd(m, p, v) }, { vm.payLater(m) }, { vm.paySkip(m) })
    } }
    cashFor?.let { id -> CashDialog(accounts.firstOrNull { it.id == id }, accounts, { vm.setCash(it) }, { cashFor = null }) }
}

/** A page that keeps its content above the menus of "Фінанси". */
@Composable
private fun InFinance(padding: PaddingValues, content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(LocalFinance provides padding.calculateBottomPadding(), content = content)

@Composable
private fun SideRail(color: Color, route: String?, onOpen: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val look = LocalLook.current
    NavigationRail(containerColor = color, windowInsets = barsAndCutout.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)) {
        Spacer(Modifier.weight(1f))
        tabs.forEach { tab ->
            val selected = route == tab.route
            NavigationRailItem(
                selected = selected,
                onClick = { if (!selected) onOpen(tab.route) },
                icon = { TabMark(tab.icon, selected) },
                label = { FitText(tab.label, modifier = Modifier.widthIn(max = 74.dp)) },
                colors = if (look.bento) NavigationRailItemDefaults.colors(selectedIconColor = scheme.onPrimary, indicatorColor = scheme.primary)
                else if (look.premium) NavigationRailItemDefaults.colors(
                    selectedIconColor = scheme.onPrimaryContainer, selectedTextColor = scheme.onSurface, indicatorColor = scheme.primaryContainer,
                ) else NavigationRailItemDefaults.colors(),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}
