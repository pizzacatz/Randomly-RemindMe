@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.pizzacatz.randremind.ui

import android.Manifest
import android.app.Application
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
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
import java.util.UUID

sealed interface Screen {
    data object List : Screen
    data class Summary(val id: String) : Screen
    data object Edit : Screen
    data object Upcoming : Screen
    data object Backup : Screen
    data object Customizer : Screen
    data object Settings : Screen
    data object Help : Screen
}

class MainModel(app: Application) : AndroidViewModel(app) {
    val stack = mutableStateListOf<Screen>(Screen.List)
    /** The reminder being edited, and what it was before. */
    var draft by mutableStateOf<Reminder?>(null)
    var original: Reminder? = null
    var update by mutableStateOf<Release?>(null)
    var updateStatus by mutableStateOf("")
    var progress by mutableStateOf<Float?>(null)

    fun go(s: Screen) { stack += s }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun show(s: Screen) { if (draft != null) return; stack.clear(); stack += Screen.List; stack += s }

    fun edit(r: Reminder) { draft = r; original = r; go(Screen.Edit) }
    fun create() { edit(Store.now.defaults.copy(id = UUID.randomUUID().toString(), startDate = java.time.LocalDate.now(), enabled = true)) }
    fun closeEditor() { draft = null; original = null; back() }
    fun saveDraft() {
        val r = draft ?: return
        if (r.id == "default") Store.update { it.copy(defaults = r) } else Engine.launch { save(r) }
        closeEditor()
    }
    fun duplicate(r: Reminder) = Engine.launch { save(r.copy(id = UUID.randomUUID().toString(), title = r.title + " copy")) }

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
        }.onFailure { if (!silent) updateStatus = "Could not check: ${it.message}" }
    }
    fun install(r: Release) = viewModelScope.launch {
        progress = 0f
        withContext(Dispatchers.IO) { runCatching { Updater.download(getApplication(), r) { progress = it } } }
            .mapCatching { Updater.install(getApplication(), it); update = null }
            .onFailure { updateStatus = "Update failed: ${it.message}" }
        progress = null
    }
}

@Composable
fun Root(vm: MainModel, d: AppData) {
    BackHandler(vm.stack.size > 1) { vm.back() }
    when (val s = vm.stack.last()) {
        Screen.List -> ListScreen(vm, d)
        is Screen.Summary -> d.reminder(s.id)?.let { SummaryScreen(vm, d, it) } ?: LaunchedEffect(s) { vm.back() }
        Screen.Edit -> vm.draft?.let { EditScreen(vm, d, it) } ?: LaunchedEffect(s) { vm.back() }
        Screen.Upcoming -> UpcomingScreen(vm, d)
        Screen.Backup -> BackupScreen(vm, d)
        Screen.Customizer -> CustomizerScreen(vm, d)
        Screen.Settings -> SettingsScreen(vm, d)
        Screen.Help -> HelpScreen(vm, d)
    }
    vm.update?.let { UpdateDialog(vm, it) }
}

@Composable
fun ListScreen(vm: MainModel, d: AppData) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    BackHandler(searching) { searching = false; query = "" }

    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        ModalDrawerSheet {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(56.dp))
                Text("Randomly RemindMe", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge)
            }
            @Composable fun entry(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit) =
                NavigationDrawerItem({ Text(label) }, false, { scope.launch { drawer.close() }; action() }, Modifier.padding(horizontal = 12.dp), icon = { Icon(icon, null) })
            entry("Upcoming", Icons.Outlined.Schedule) { vm.go(Screen.Upcoming) }
            entry("Import/Export", Icons.Outlined.ImportExport) { vm.go(Screen.Backup) }
            entry("Defaults", Icons.Outlined.Tune) { vm.edit(d.defaults) }
            entry("Customizer", Icons.Outlined.Palette) { vm.go(Screen.Customizer) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            entry("Settings", Icons.Outlined.Settings) { vm.go(Screen.Settings) }
            entry("Help & updates", Icons.AutoMirrored.Outlined.HelpOutline) { vm.go(Screen.Help) }
        }
    }) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { if (searching) TextField(query, { query = it }, placeholder = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth()) else Text("RemindMe") },
                    navigationIcon = { IconButton({ scope.launch { drawer.open() } }) { Icon(Icons.Default.Menu, "Menu") } },
                    actions = { IconButton({ searching = !searching; query = "" }) { Icon(if (searching) Icons.Default.Close else Icons.Default.Search, if (searching) "Close search" else "Search") } },
                )
            },
            floatingActionButton = { FloatingActionButton({ vm.create() }) { Icon(Icons.Default.Add, "New reminder") } },
        ) { pad ->
            val shown = d.reminders.filter { it.title.contains(query, true) || it.messages.any { m -> m.contains(query, true) } }
            if (shown.isEmpty()) Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) { Text(if (d.reminders.isEmpty()) "You have no reminders yet" else "No matches") }
            var order by remember(shown) { mutableStateOf(shown) }
            val list = rememberLazyListState()
            val reorder = rememberReorderableLazyListState(list) { from, to -> order = order.toMutableList().apply { add(to.index, removeAt(from.index)) } }
            LazyColumn(Modifier.fillMaxSize().padding(pad), list, contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(order, key = { it.id }) { r ->
                    ReorderableItem(reorder, r.id) {
                        ReminderCard(d, r, Modifier.then(if (query.isEmpty()) Modifier.longPressDraggableHandle(onDragStopped = { val ids = order.map { it.id }; Store.update { x -> x.copy(reminders = x.reminders.sortedBy { ids.indexOf(it.id) }) } }) else Modifier)) { vm.go(Screen.Summary(r.id)) }
                    }
                }
            }
        }
    }
}

@Composable
fun ReminderCard(d: AppData, r: Reminder, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalContext.current
    Card(onClick, modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Engine.nextTime(d, r)?.let { Fmt.relative(c, it) } ?: if (r.enabled) "Nothing scheduled" else "Off", style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    @Composable fun flag(on: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) =
                        Icon(icon, label.takeIf { on }, Modifier.size(20.dp), tint = LocalContentColor.current.copy(alpha = if (on) .8f else .2f))
                    flag(r.sounds.isNotEmpty(), Icons.Default.NotificationsActive, "Sound")
                    flag(r.vibrate != "Off", Icons.Default.Vibration, "Vibrate")
                    flag(r.snooze > 0 || r.autoSnooze > 0, Icons.Default.Snooze, "Snooze")
                    flag(r.usesPlaces.isNotEmpty(), Icons.Default.MyLocation, "Location")
                }
            }
            Switch(r.enabled, { on -> Engine.launch { setEnabled(r.id, on) } })
        }
    }
}

@Composable
fun UpdateDialog(vm: MainModel, r: Release) = AlertDialog(
    onDismissRequest = { if (vm.progress == null) vm.update = null }, title = { Text("Version ${r.version} is available") },
    text = { Column { vm.progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth().padding(bottom = 12.dp)) }; LazyColumn(Modifier.heightIn(max = 320.dp)) { item { Text(r.notes.ifBlank { "No release notes" }) } } } },
    confirmButton = { TextButton({ vm.install(r) }, enabled = vm.progress == null) { Text(if (vm.progress == null) "Update" else "Downloading…") } },
    dismissButton = { TextButton({ vm.update = null }, enabled = vm.progress == null) { Text("Later") } },
)
