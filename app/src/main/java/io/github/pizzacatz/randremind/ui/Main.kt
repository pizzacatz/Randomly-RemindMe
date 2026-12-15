package io.github.pizzacatz.randremind.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings as Sys
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.pizzacatz.randremind.R
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.net.Release
import io.github.pizzacatz.randremind.net.Updater
import io.github.pizzacatz.randremind.sched.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

sealed interface Screen {
    data object Home : Screen
    data class Detail(val id: String) : Screen
    data object Edit : Screen
    data object Backup : Screen
    data class Library(val tab: Int) : Screen
    data object About : Screen
}
class Entry(val screen: Screen) { val key = UUID.randomUUID().toString() }
enum class Tab(val label: String) { REMINDERS("Reminders"), UPCOMING("Upcoming"), SETTINGS("Settings") }

class MainModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    val stack = mutableStateListOf(Entry(Screen.Home))
    var tab by mutableStateOf(Tab.REMINDERS)
    /** The reminder being edited, and what it was before. */
    var draft by mutableStateOf<Reminder?>(null)
    var original: Reminder? = null
    /** Text typed into "Add a message" but not added yet. */
    var pendingMessage by mutableStateOf("")
    var update by mutableStateOf<Release?>(null)
    var updateStatus by mutableStateOf("")
    var progress by mutableStateOf<Float?>(null)
    /** Bumped on every return to the app, so permission notices refresh. */
    var resumed by mutableIntStateOf(0)
    val snack = SnackbarHostState()

    init {
        // An unfinished edit survives Android closing the app in the background.
        saved.get<Bundle>("edit")?.let { b -> runCatching {
            original = AppJson.decodeFromString(Reminder.serializer(), b.getString("original")!!)
            draft = AppJson.decodeFromString(Reminder.serializer(), b.getString("draft")!!)
            stack += Entry(Screen.Edit)
        } }
        saved.setSavedStateProvider("edit") {
            Bundle().apply { draft?.let { putString("draft", AppJson.encodeToString(Reminder.serializer(), it)); putString("original", AppJson.encodeToString(Reminder.serializer(), original!!)) } }
        }
    }

    fun go(s: Screen) { stack += Entry(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun show(s: Screen) { if (draft != null) return; while (stack.size > 1) stack.removeAt(stack.lastIndex); go(s) }

    fun say(text: String, action: String? = null, onAction: () -> Unit = {}) = viewModelScope.launch {
        snack.currentSnackbarData?.dismiss()
        if (snack.showSnackbar(text, action, duration = if (action != null) SnackbarDuration.Long else SnackbarDuration.Short) == SnackbarResult.ActionPerformed) onAction()
    }

    fun edit(r: Reminder) { pendingMessage = ""; draft = r; original = r; go(Screen.Edit) }
    fun create(from: Reminder = Store.now.defaults) = edit(from.copy(id = UUID.randomUUID().toString(), startDate = LocalDate.now(), enabled = true))
    fun closeEditor() { pendingMessage = ""; draft = null; original = null; back() }
    fun saveDraft() {
        val r = draft ?: return
        closeEditor()
        if (r.id == "default") { Store.update { it.copy(defaults = r) }; say("New reminders will start this way"); return }
        Engine.launch {
            save(r)
            val d = Store.now
            val next = nextTime(d, r)
            say(when { !r.enabled -> "Saved, switched off"; next != null -> "Saved. Next: " + Fmt.next(getApplication(), d.settings, r, next); r.usesPlaces.isNotEmpty() || r.pluginTrigger -> "Saved"; else -> "Saved, but no dates are left to show it" })
        }
    }
    fun duplicate(r: Reminder) { Engine.launch { save(r.copy(id = UUID.randomUUID().toString(), title = r.name + " copy")) }; say("Copy added") }
    fun delete(r: Reminder) {
        val at = Store.now.reminders.indexOfFirst { it.id == r.id }
        val log = Store.readLog(r.id)
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        Engine.launch { delete(r.id); Store.clearLog(r.id) }
        say("Deleted “${r.name}”", "Undo") { Engine.launch { restore(r, at, log) } }
    }
    fun move(id: String, by: Int) = Store.update { d ->
        val i = d.reminders.indexOfFirst { it.id == id }; val to = i + by
        if (i < 0 || to !in d.reminders.indices) d else d.copy(reminders = d.reminders.toMutableList().apply { add(to, removeAt(i)) })
    }

    fun autoCheck() {
        val s = Store.now.settings
        if (s.autoUpdateCheck && System.currentTimeMillis() - s.lastUpdateCheck > 12 * 3600_000L) check(silent = true)
    }
    fun check(silent: Boolean = false) = viewModelScope.launch {
        if (!silent) updateStatus = "Checking…"
        val r = withContext(Dispatchers.IO) { runCatching { Updater.check() } }
        r.onSuccess {
            update = it; updateStatus = if (it == null) "You have the latest version" else "Version ${it.version} is available"
            Store.updateSettings { s -> s.copy(lastUpdateCheck = System.currentTimeMillis()) }
        }.onFailure { if (!silent) updateStatus = "Could not reach GitHub. Check your connection and try again." }
    }
    fun install(r: Release) = viewModelScope.launch {
        progress = 0f
        withContext(Dispatchers.IO) { runCatching { Updater.download(getApplication(), r) { progress = it } } }
            .mapCatching { Updater.install(getApplication(), it); update = null }
            .onFailure { update = null; updateStatus = "The update did not download. Try again."; say(updateStatus) }
        progress = null
    }
}

@Composable
fun Root(vm: MainModel, d: AppData) {
    BackHandler(vm.stack.size > 1) { vm.back() }
    BackHandler(vm.stack.size == 1 && vm.tab != Tab.REMINDERS) { vm.tab = Tab.REMINDERS }
    val holder = rememberSaveableStateHolder()
    var depth by remember { mutableIntStateOf(vm.stack.size) }
    val forward = vm.stack.size >= depth
    SideEffect { depth = vm.stack.size }
    CompositionLocalProvider(LocalSnack provides vm.snack) {
        Surface(Modifier.fillMaxSize()) {
            AnimatedContent(vm.stack.last(), contentKey = { it.key }, label = "screen", transitionSpec = {
                val dir = if (forward) 1 else -1
                (fadeIn() + slideInHorizontally { dir * it / 12 }) togetherWith (fadeOut() + slideOutHorizontally { -dir * it / 12 })
            }) { e ->
                holder.SaveableStateProvider(e.key) {
                    when (val s = e.screen) {
                        Screen.Home -> HomeScreen(vm, d)
                        // Keep drawing the last known reminder while the screen animates away.
                        is Screen.Detail -> keep(d.reminder(s.id))?.let { DetailScreen(vm, d, it) }
                        Screen.Edit -> keep(vm.draft)?.let { EditScreen(vm, d, it) }
                        Screen.Backup -> BackupScreen(vm, d)
                        is Screen.Library -> LibraryScreen(vm, d, s.tab)
                        Screen.About -> AboutScreen(vm, d)
                    }
                }
                DisposableEffect(e.key) { onDispose { if (vm.stack.none { it.key == e.key }) holder.removeState(e.key) } }
            }
        }
    }
    vm.update?.let { UpdateDialog(vm, it) }
}

@Composable
private fun <T : Any> keep(v: T?): T? { val last = remember { mutableStateOf(v) }; if (v != null) last.value = v; return v ?: last.value }

@Composable
fun HomeScreen(vm: MainModel, d: AppData) {
    val bar = @Composable { NavigationBar { Tab.entries.forEach { t ->
        val on = vm.tab == t
        NavigationBarItem(on, { vm.tab = t }, { Icon(when (t) { Tab.REMINDERS -> if (on) Icons.Filled.Notifications else Icons.Outlined.Notifications; Tab.UPCOMING -> if (on) Icons.Filled.Schedule else Icons.Outlined.Schedule; Tab.SETTINGS -> if (on) Icons.Filled.Settings else Icons.Outlined.Settings }, null) }, label = { Text(t.label) })
    } } }
    when (vm.tab) { Tab.REMINDERS -> RemindersTab(vm, d, bar); Tab.UPCOMING -> UpcomingTab(vm, d, bar); Tab.SETTINGS -> SettingsTab(vm, d, bar) }
}

fun notificationsOn(c: Context) = c.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

/** Anything that would silently stop reminders from working. */
@Composable
fun Notices(vm: MainModel, d: AppData) {
    val c = LocalContext.current
    val off = remember(vm.resumed, d.reminders.size) { !notificationsOn(c) }
    val settings = { c.startActivity(Intent(Sys.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Sys.EXTRA_APP_PACKAGE, c.packageName)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> vm.resumed++; if (!ok && asked) settings(); asked = true }
    if (off && d.reminders.isNotEmpty()) Notice("Notifications are blocked, so reminders cannot appear", "Allow", Icons.Default.NotificationsOff) { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else settings() }
    // Asked right after the first reminder exists, when the reason is obvious.
    LaunchedEffect(d.reminders.isNotEmpty()) { if (off && !asked && d.reminders.isNotEmpty() && Build.VERSION.SDK_INT >= 33) { ask.launch(Manifest.permission.POST_NOTIFICATIONS); asked = true } }
    val lost = remember(vm.resumed, d.reminders) { d.reminders.any { it.enabled && it.usesPlaces.isNotEmpty() } && !Geo.hasBackground(c) }
    if (lost) Notice("Place rules need location allowed all the time", "Fix", Icons.Default.LocationOff) { vm.go(Screen.Library(2)) }
}

private val starters = listOf(
    Reminder(title = "Drink water", icon = 20, accent = 0xFF039BE5.toInt(), count = 8),
    Reminder(title = "Stand up and stretch", icon = 6, accent = 0xFF00897B.toInt(), count = 5, daysOfWeek = (1..5).toSet(), endTime = LocalTime.of(17, 0)),
    Reminder(title = "Rest your eyes", icon = 5, accent = 0xFF5E35B1.toInt(), mode = TriggerMode.INTERVAL, intervalMinutes = 20, daysOfWeek = (1..5).toSet(), endTime = LocalTime.of(17, 0), messages = listOf("Look at something far away for 20 seconds")),
    Reminder(title = "Take a slow breath", icon = 24, accent = 0xFFD81B60.toInt(), count = 4),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersTab(vm: MainModel, d: AppData, bar: @Composable () -> Unit) {
    val c = LocalContext.current
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val stop = { searching = false; query = "" }
    BackHandler(searching) { stop() }
    Page("Randomly RemindMe", bottomBar = bar, actions = { if (d.reminders.size > 4) IconButton({ if (searching) stop() else searching = true }) { Icon(if (searching) Icons.Default.Close else Icons.Default.Search, if (searching) "Close search" else "Search") } },
        fab = { if (d.reminders.isNotEmpty()) ExtendedFloatingActionButton({ Text("New reminder") }, { Icon(Icons.Default.Add, "New reminder") }, { vm.create() }) }) { pad ->
        val shown = d.reminders.filter { r -> query.isBlank() || listOf(r.title, r.note).plus(r.messages).any { it.contains(query.trim(), true) } }
        var order by remember(shown) { mutableStateOf(shown) }
        val list = rememberLazyListState()
        val reorder = rememberReorderableLazyListState(list) { from, to ->
            order = order.toMutableList().apply { val a = indexOfFirst { it.id == from.key }; val b = indexOfFirst { it.id == to.key }; if (a >= 0 && b >= 0) add(b, removeAt(a)) }
        }
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(16.dp, pad.calculateTopPadding() + 4.dp, 16.dp, pad.calculateBottomPadding() + 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (searching) item("search") {
                val f = remember { FocusRequester() }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(f), placeholder = { Text("Search reminders") }, singleLine = true, shape = MaterialTheme.shapes.extraLarge, leadingIcon = { Icon(Icons.Default.Search, null) })
                LaunchedEffect(Unit) { f.requestFocus() }
            }
            item("notices") { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Notices(vm, d) } }
            if (d.reminders.isEmpty()) item("empty") {
                Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(R.drawable.logo), null, Modifier.size(96.dp))
                    Text("What do you want to be nudged about?", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Text("Pick how often and between which hours. The moments are a surprise.", Modifier.padding(top = 8.dp, bottom = 20.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    starters.forEach { s ->
                        Surface({ vm.create(s) }, Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Badge(s); Column(Modifier.padding(start = 16.dp)) { Text(s.title, style = MaterialTheme.typography.titleMedium); Text(Fmt.summary(c, s, d.settings), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                    Button({ vm.create() }, Modifier.padding(top = 8.dp)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Start from scratch") }
                }
            } else if (shown.isEmpty()) item("none") { Text("No reminders match “$query”", Modifier.padding(16.dp)) }
            items(order, key = { it.id }) { r ->
                ReorderableItem(reorder, r.id) { dragging ->
                    ReminderCard(vm, d, r, if (dragging) 6 else 0, Modifier
                        .then(if (query.isBlank()) Modifier.longPressDraggableHandle(onDragStopped = { val ids = order.map { it.id }; Store.update { x -> x.copy(reminders = x.reminders.sortedBy { ids.indexOf(it.id) }) } }) else Modifier)
                        .semantics { customActions = listOf(CustomAccessibilityAction("Move up") { vm.move(r.id, -1); true }, CustomAccessibilityAction("Move down") { vm.move(r.id, 1); true }) }) { vm.go(Screen.Detail(r.id)) }
                }
            }
        }
    }
}

@Composable
fun ReminderCard(vm: MainModel, d: AppData, r: Reminder, lift: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalContext.current
    Surface(onClick, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = lift.dp) {
        Column {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Badge(r, dim = !r.enabled)
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(Fmt.summary(c, r, d.settings), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    NextLine(d, r)
                }
                Switch(r.enabled, { on -> Engine.launch { setEnabled(r.id, on) } }, Modifier.semantics { contentDescription = r.name })
            }
            Waiting(d, r)
        }
    }
}

@Composable
fun NextLine(d: AppData, r: Reminder) {
    val c = LocalContext.current
    val t = Engine.nextTime(d, r)
    val text = when {
        !r.enabled -> "Off"
        d.stateOf(r.id).snoozeAt != null -> "Snoozed until " + Fmt.relative(c, Engine.local(d.stateOf(r.id).snoozeAt!!))
        t != null -> "Next: " + Fmt.next(c, d.settings, r, t)
        r.triggerAny.isNotEmpty() || r.triggerAll.isNotEmpty() -> "Waiting for a place"
        else -> "No dates left"
    }
    Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge, color = if (r.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A shown reminder nobody has answered yet can be answered here too. */
@Composable
fun Waiting(d: AppData, r: Reminder) {
    val c = LocalContext.current
    val s = d.stateOf(r.id)
    val since = s.activeSince?.takeIf { r.enabled && s.snoozeAt == null && System.currentTimeMillis() - it < 24 * 3600_000L } ?: return
    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text((if (s.message.isBlank()) "" else s.message + "\n") + "Shown " + Fmt.relative(c, Engine.local(since)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            TextButton({ Engine.launch { answer(r.id, NotifAction.DISMISS) } }) { Text("Skip") }
            Button({ Engine.launch { answer(r.id, NotifAction.COMPLETE) } }) { Text("Done") }
        }
    }
}

@Composable
fun UpcomingTab(vm: MainModel, d: AppData, bar: @Composable () -> Unit) {
    val c = LocalContext.current
    Page("Upcoming", bottomBar = bar) { pad ->
        val days = d.reminders.filter { it.enabled }.flatMap { r -> d.stateOf(r.id).plan.map { it to r } }.sortedBy { it.first }.take(200).groupBy { it.first.toLocalDate() }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 24.dp)) {
            if (days.isEmpty()) item { Column(Modifier.fillMaxWidth().padding(32.dp, 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Schedule, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (d.reminders.isEmpty()) "Add a reminder and its times appear here" else "Nothing is scheduled. Switch a reminder on to see its times.", Modifier.padding(top = 16.dp), textAlign = TextAlign.Center)
            } }
            days.forEach { (day, all) ->
                val (secret, open) = all.partition { Fmt.isSecret(d.settings, it.second) }
                item(day.toString()) { Section(Fmt.day(day)) }
                item("$day list") {
                    Group {
                        secret.groupBy { it.second.id }.values.forEach { l -> UpcomingRow("${l.size}×", l[0].second, "Surprise times", { vm.go(Screen.Detail(l[0].second.id)) }, null) }
                        open.forEach { (t, r) -> UpcomingRow(Fmt.time(c, t.toLocalTime()), r, null, { vm.go(Screen.Detail(r.id)) }) {
                            Engine.launch { skip(r.id, t) }; vm.say("Skipped ${r.name} at ${Fmt.time(c, t.toLocalTime())}", "Undo") { Engine.launch { skip(r.id, t, undo = true) } }
                        } }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingRow(time: String, r: Reminder, detail: String?, onClick: () -> Unit, onSkip: (() -> Unit)?) = ListItem(
    headlineContent = { Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, supportingContent = { Text(listOfNotNull(time, detail).joinToString(" · ")) }, leadingContent = { Badge(r, 36) },
    trailingContent = onSkip?.let { { IconButton(it) { Icon(Icons.Default.Close, "Skip ${r.name} at $time") } } }, colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
    modifier = Modifier.clickableRow(onClick),
)

@Composable
fun UpdateDialog(vm: MainModel, r: Release) = AlertDialog(
    onDismissRequest = { if (vm.progress == null) vm.update = null }, title = { Text("Version ${r.version} is ready") },
    text = { Column { vm.progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth().padding(bottom = 12.dp)) }; LazyColumn(Modifier.heightIn(max = 320.dp)) { item { Text(r.notes.replace("**", "").replace(Regex("(?m)^[-*] "), "•  ").ifBlank { "No release notes" }) } } } },
    confirmButton = { Button({ vm.install(r) }, enabled = vm.progress == null) { Text(vm.progress?.let { "Downloading ${(it * 100).toInt()}%" } ?: "Update") } },
    dismissButton = { TextButton({ vm.update = null }, enabled = vm.progress == null) { Text("Later") } },
)
