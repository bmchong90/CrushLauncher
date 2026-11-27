package com.crushlauncher.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import com.crushlauncher.apps.AppRepository
import com.crushlauncher.apps.ConfirmDialog
import com.crushlauncher.apps.NameDialog
import com.crushlauncher.apps.deleteRow
import com.crushlauncher.apps.moveItem
import com.crushlauncher.apps.moveRow
import com.crushlauncher.apps.renameRow
import com.crushlauncher.apps.toggleInRow
import com.crushlauncher.content.feed.DEFAULT_SOURCES_JSON
import com.crushlauncher.content.feed.FeedSourcesScreen
import com.crushlauncher.content.feed.parseSources
import com.crushlauncher.content.tvprovider.KEY_HIDDEN
import com.crushlauncher.content.tvprovider.KEY_WATCH_NEXT
import com.crushlauncher.content.tvprovider.TvChannel
import com.crushlauncher.content.tvprovider.TvInfo
import com.crushlauncher.content.tvprovider.isChannelEnabled
import com.crushlauncher.content.tvprovider.rememberTvInfo
import com.crushlauncher.content.tvprovider.rowTitle
import com.crushlauncher.content.tvprovider.saveAppEnabled
import com.crushlauncher.content.tvprovider.saveChannelOverride
import com.crushlauncher.content.tvprovider.saveOrder
import com.crushlauncher.data.AppRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

private const val WATCH_ID = "tv-watch-next" // the ids Home gives these rows (see HomeScreen and buildRows)
private fun channelRowId(ch: TvChannel) = "tv-channel-${ch.id}"

private val StyleOptions = listOf("Default" to "", "Cards" to "cards", "Icons" to "icons")

/** Settings > Home > Rows: every row on Home, in Home order, one detail screen each, and the Add row flow. */
@Composable
internal fun RowsSettings(parent: SubNav, startAdding: Boolean = false) {
    val context = LocalContext.current
    val prefs = rememberPrefs()
    val scope = rememberCoroutineScope()
    val nav = rememberSubNav()
    val repo = remember { AppRepository(context) } // the app list for "Edit apps"; Settings gets none passed
    DisposableEffect(Unit) { onDispose { repo.close() } }
    val apps by repo.apps.collectAsState()
    val tv: TvInfo = rememberTvInfo()
    val favorites by prefs.favorites.collectAsState(emptyList())
    val rows by prefs.appRows.collectAsState(emptyList())
    val recentsOn = prefs.string("home.showRecents", "true").collectAsState("true").value == "true"
    val feedOn = prefs.string("feed.enabled", "false").collectAsState("false").value == "true"
    val sources = parseSources(prefs.string("feed.sources", DEFAULT_SOURCES_JSON).collectAsState(DEFAULT_SOURCES_JSON).value).size
    var naming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<AppRow?>(null) }
    var deleting by remember { mutableStateOf<AppRow?>(null) }
    LaunchedEffect(startAdding) { if (startAdding && nav.current == null) nav.open("add") }

    val ts = tv.settings
    fun on(b: Boolean) = if (b) null else "Hidden" // shown rows say nothing; hidden ones are dimmed and labelled
    fun appOn(pkg: String) = pkg !in ts.disabledApps
    fun perApp(ch: TvChannel) = tv.channels.count { it.pkg == ch.pkg }
    fun chShown(ch: TvChannel) = appOn(ch.pkg) && isChannelEnabled(ch, perApp(ch), ts)
    fun chTitle(ch: TvChannel) = rowTitle(tv.labels[ch.pkg] ?: ch.pkg, ch.name, perApp(ch))
    val watchShown = tv.granted && ts.watchNext
    val offApps = tv.labels.filter { !appOn(it.key) }.entries.sortedBy { it.value.lowercase() }
    // Hidden one by one (the app itself is on); an app that is off hides all of its rows and is listed above instead.
    val hiddenRows = tv.channels.filter { appOn(it.pkg) && !isChannelEnabled(it, perApp(it), ts) }.sortedBy { chTitle(it).lowercase() }

    @Composable
    fun Style(id: String) = PrefSegmented("Style", "row.style.$id", StyleOptions, "")

    @Composable
    fun Details(id: String) = SwitchRow("row.details.$id", "Details under cards", "Title and description of the focused card.")

    @Composable
    fun <T : Any> Move(list: List<T>, item: T, move: (Int) -> Unit) {
        val at = list.indexOf(item)
        if (list.size < 2 || at < 0) return
        // The button that just ended up disabled (an end of the list) would drop focus: park it on the page first.
        fun go(d: Int) { move(d); if (at + d !in 1 until list.lastIndex) runCatching { nav.back.requestFocus() } }
        ActionRow("Move up", { go(-1) }, chevron = false, enabled = at > 0)
        ActionRow("Move down", { go(1) }, chevron = false, enabled = at < list.lastIndex)
    }

    @Composable
    fun Hidden() {
        if (ts.hiddenItems.isNotEmpty()) ActionRow("Show hidden items again", {
            runCatching { nav.back.requestFocus() }
            scope.launch { prefs.setString(KEY_HIDDEN, "[]") }
        }, value = "${ts.hiddenItems.size}", chevron = false)
    }

    @Composable
    fun Detail(id: String) {
        val row = rows.firstOrNull { "row:${it.id}" == id }
        val ch = tv.channels.firstOrNull { "row:ch:${it.id}" == id }
        when {
            id == "row:favorites" -> nav.Screen("Apps") {
                Style("favorites")
                Note("The first row on Home. It always shows.")
            }
            id == "row:recent" -> nav.Screen("Recent apps") {
                SwitchRow("home.showRecents", "Show on Home")
                Style("recent")
            }
            id == "row:feed" -> nav.Screen("News") {
                SwitchRow("feed.enabled", "Show on Home", default = false)
                Details("feed")
                nav.Link("news", "News sources", "$sources")
            }
            id == "row:watch" -> nav.Screen("Continue watching") {
                SwitchRow(KEY_WATCH_NEXT, "Show on Home", "One row with what you started in any app.")
                Details(WATCH_ID)
                Hidden()
            }
            row != null -> nav.Screen(row.name) {
                Style(row.id)
                ActionRow("Edit apps", { nav.open("edit:${row.id}") }, value = "${row.packages.size}")
                ActionRow("Rename", { renaming = row }, chevron = false)
                Move(rows, row) { d -> scope.launch { prefs.setAppRows(moveRow(prefs.appRows.first(), row.id, d)) } }
                ActionRow("Delete row", { deleting = row }, chevron = false)
            }
            ch != null -> nav.Screen(chTitle(ch)) {
                val app = tv.labels[ch.pkg] ?: ch.pkg
                ToggleRow("Rows from $app", appOn(ch.pkg), { v -> scope.launch { saveAppEnabled(prefs, ch.pkg, v) } }, description = "Off hides all of the app's rows.")
                ToggleRow("Show this row", isChannelEnabled(ch, perApp(ch), ts), { v -> scope.launch { saveChannelOverride(prefs, ch.id, v) } })
                Details(channelRowId(ch))
                Move(tv.channels, ch) { d -> scope.launch { saveOrder(prefs, moveItem(tv.channels, ch, d).map { it.id }) } }
                Hidden()
            }
            else -> LaunchedEffect(Unit) { nav.close() }
        }
    }

    // The Rows page owns the "Rows" heading; a nested page swaps it for its own (one heading each).
    parent.Screen("Rows", showTitle = nav.current == null) {
        SubHost(nav, { id ->
            when {
                id == "add" || id == "rows/add" -> nav.Screen("Add row") { // rows/add: the id Sections hands down as the initial sub-screen
                    ActionRow("Apps", { naming = true }, description = "A row of apps you pick.")
                    if (offApps.isNotEmpty() || hiddenRows.isNotEmpty()) ActionRow("From an app", { nav.open("addapp") }, description = "Rows an app publishes, like Continue watching.")
                    if (!feedOn) ActionRow("News", { scope.launch { prefs.setString("feed.enabled", "true") }; nav.open("row:feed") }, description = "Headlines from your sources.")
                    if (tv.granted && !ts.watchNext) ActionRow("Continue watching", { scope.launch { prefs.setString(KEY_WATCH_NEXT, "true") }; nav.close() }, description = "Shows and films you're in the middle of.", chevron = false)
                    if (!recentsOn) ActionRow("Recent apps", { scope.launch { prefs.setString("home.showRecents", "true") }; nav.close() }, description = "Apps you opened lately.", chevron = false)
                }
                id == "addapp" -> nav.Screen("From an app") {
                    BackHandler { nav.open("add") } // registered after Screen's own, so it wins
                    if (hiddenRows.isNotEmpty()) SettingsGroup("Hidden rows") {
                        hiddenRows.forEach { ch ->
                            ActionRow(chTitle(ch), { scope.launch { saveChannelOverride(prefs, ch.id, true) }; nav.close() }, value = "Show", chevron = false)
                        }
                    }
                    if (offApps.isNotEmpty()) SettingsGroup("Apps turned off") {
                        offApps.forEach { (pkg, label) ->
                            ActionRow(label, { scope.launch { saveAppEnabled(prefs, pkg, true) }; nav.close() }, value = "Show", chevron = false)
                        }
                    }
                }
                id == "news" -> FeedSourcesScreen(nav, back = "row:feed")
                id.startsWith("edit:") -> {
                    val row = rows.firstOrNull { it.id == id.removePrefix("edit:") }
                    nav.Screen("Edit apps") {
                        BackHandler { nav.open("row:${row?.id}") }
                        if (row != null) apps.sortedBy { it.label.lowercase() }.forEach { app ->
                            ActionRow(
                                app.label, { scope.launch { prefs.setAppRows(toggleInRow(prefs.appRows.first(), row.id, app.packageName)) } },
                                value = if (app.packageName in row.packages) "✓" else "", chevron = false,
                            )
                        }
                    }
                }
                else -> Detail(id)
            }
        }) {
            SettingsGroup("Your rows") {
                nav.Link("row:favorites", "Apps", "${favorites.size}")
                nav.Link("row:recent", "Recent apps", on(recentsOn), dim = !recentsOn)
                rows.forEach { nav.Link("row:${it.id}", it.name, "${it.packages.size}") }
                nav.Link("row:feed", "News", on(feedOn), dim = !feedOn)
            }
            SettingsGroup("From apps") {
                if (!tv.granted) {
                    Note("Allow access to show Continue watching and app recommendations.")
                    ActionRow("Allow access", tv.request)
                } else {
                    nav.Link("row:watch", "Continue watching", on(watchShown), dim = !watchShown)
                    if (tv.channels.isEmpty()) Note("Other apps' rows appear here once you use them.")
                    tv.channels.forEach { nav.Link("row:ch:${it.id}", chTitle(it), on(chShown(it)), dim = !chShown(it)) } // user order, kept
                }
            }
            SettingsGroup(null) { ActionRow("+ Add row", { nav.open("add") }, Modifier.focusRequester(nav.req("add")), chevron = false) }
        }
    }

    if (naming) NameDialog("New row", "", { name ->
        val id = UUID.randomUUID().toString()
        scope.launch { prefs.setAppRows(prefs.appRows.first() + AppRow(id, name, emptyList())) }
        nav.open("edit:$id") // straight to picking its apps
    }, { naming = false })
    // Edits re-read the stored rows so quick repeated edits never use a stale snapshot.
    renaming?.let { row -> NameDialog("Rename row", row.name, { name -> scope.launch { prefs.setAppRows(renameRow(prefs.appRows.first(), row.id, name)) } }, { renaming = null }) }
    deleting?.let { row ->
        ConfirmDialog("Delete row \"${row.name}\"?", { scope.launch { prefs.setAppRows(deleteRow(prefs.appRows.first(), row.id)) }; nav.close() }, { deleting = null })
    }
}
