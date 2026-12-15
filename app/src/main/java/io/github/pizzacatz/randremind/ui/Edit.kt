@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.pizzacatz.randremind.ui

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.sched.*
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

fun problem(r: Reminder): String? = when {
    r.filter == FilterType.DATES && r.dates.isEmpty() -> "Choose at least one date"
    r.filter == FilterType.NORMAL && (r.daysOfWeek.isEmpty() || r.daysOfMonth.isEmpty() || r.months.isEmpty()) -> "Choose at least one day"
    r.endDate?.let { it < r.startDate } == true -> "The end date is before the start date"
    r.mode == TriggerMode.SPECIFIC && r.times.isEmpty() -> "Add at least one time"
    r.messageSource == MessageSource.RSS && r.rssUrl.isBlank() -> "Enter the feed address"
    else -> null
}

@Composable
fun EditScreen(vm: MainModel, d: AppData, r: Reminder) {
    val c = LocalContext.current
    val set: (Reminder) -> Unit = { vm.draft = it }
    val isDefault = r.id == "default"
    val advanced = r.showAdvanced || d.settings.alwaysAdvanced
    var dialog by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val close = { dialog = null }
    var menu by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val leave = { if (vm.draft != vm.original) leaving = true else vm.closeEditor() }
    BackHandler { leave() }
    if (leaving) Confirm("Discard changes?", "Your changes to this reminder will be lost.", "Discard", { leaving = false }) { vm.closeEditor() }

    val image = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importImage(c, uri, 1600)?.let { b ->
            val name = UUID.randomUUID().toString() + ".jpg"
            Store.imageFile(name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
            vm.draft?.let { set(it.copy(image = name, showImage = true)) }
        }
    }
    val tone = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        @Suppress("DEPRECATION")
        val uri = res.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        if (res.resultCode == Activity.RESULT_OK && uri != null) vm.draft?.let { x ->
            val name = runCatching { RingtoneManager.getRingtone(c, uri).getTitle(c) }.getOrNull() ?: "Sound"
            if (x.sounds.none { it.uri == uri.toString() }) set(x.copy(sounds = x.sounds + Sound(uri.toString(), name)))
        }
    }
    val importMessages = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { c.contentResolver.openInputStream(uri)!!.use { it.bufferedReader().readText() } }.onSuccess { t ->
            val lines = (if ("||||" in t) t.split("||||") else t.lines()).map { it.trim() }.filter { it.isNotEmpty() }
            vm.draft?.let { set(it.copy(messages = it.messages + lines)) }
        }
    }

    Page(if (isDefault) "Defaults" else "Edit", leave, actions = {
        IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Preview") }, { menu = false; Engine.launch { preview(r) } })
            DropdownMenuItem({ Text("Import messages") }, { menu = false; importMessages.launch(arrayOf("text/*")) })
            DropdownMenuItem({ Text("Advanced options") }, { menu = false; set(r.copy(showAdvanced = !r.showAdvanced)) }, trailingIcon = { Checkbox(advanced, null) })
        }
    }, fab = { if (problem(r) == null) FloatingActionButton({ vm.saveDraft() }) { Icon(Icons.Default.Check, "Save") } }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
            problem(r)?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
            if (!isDefault) {
                Section("General")
                OutlinedTextField(r.title, { set(r.copy(title = it)) }, Modifier.fillMaxWidth().padding(16.dp, 4.dp), label = { Text("Title") }, singleLine = true)
                OutlinedTextField(r.note, { set(r.copy(note = it)) }, Modifier.fillMaxWidth().padding(16.dp, 4.dp), label = { Text("Note") })
                Item("Image", if (r.image == null) "None" else "Touch to change", trailing = { r.image?.let { IconButton({ set(r.copy(image = null, showImage = false)) }) { Icon(Icons.Default.Close, "Remove image") } } }) { image.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                if (r.image != null) Toggle("Show image in notification", r.showImage) { set(r.copy(showImage = it)) }
                Section("Messages")
                Item("Message source", r.messageSource.label) { dialog = { ChoiceDialog("Message source", MessageSource.entries, r.messageSource, { it.label }, onDismiss = close) { set(r.copy(messageSource = it)) } } }
                if (r.messageSource == MessageSource.LIST) {
                    Item("Ordering", if (r.messagesInOrder) "In order" else "Random") { dialog = { ChoiceDialog("Ordering", listOf(false, true), r.messagesInOrder, { if (it) "In order" else "Random" }, onDismiss = close) { set(r.copy(messagesInOrder = it)) } } }
                    Item("Messages", if (r.messages.isEmpty()) "None" else r.messages.joinToString(" · ").take(120)) { dialog = { TextDialog("One message per line", r.messages.joinToString("\n"), onDismiss = close) { t -> set(r.copy(messages = t.lines().map { it.trim() }.filter { it.isNotEmpty() })) } } }
                } else {
                    Item("Feed address", r.rssUrl.ifBlank { "Not set" }) { dialog = { TextDialog("Feed address", r.rssUrl, "https://…", onDismiss = close) { set(r.copy(rssUrl = it)) } } }
                    Item("Show", r.rssOrder.label) { dialog = { ChoiceDialog("Show", RssOrder.entries, r.rssOrder, { it.label }, onDismiss = close) { set(r.copy(rssOrder = it)) } } }
                    Toggle("Notification opens link", r.rssOpensLink) { set(r.copy(rssOpensLink = it)) }
                }
            }
            Section("Criteria")
            Item("Filter type", r.filter.label) { dialog = { ChoiceDialog("Filter type", FilterType.entries, r.filter, { it.label }, onDismiss = close) { set(r.copy(filter = it)) } } }
            if (r.filter == FilterType.NORMAL) {
                if (!isDefault) {
                    Item("Start date", Fmt.date(r.startDate)) { dialog = { DateDialog(r.startDate, close) { set(r.copy(startDate = it)) } } }
                    if (advanced) Item("End date", r.endDate?.let { Fmt.date(it) } ?: "Forever", trailing = { if (r.endDate != null) IconButton({ set(r.copy(endDate = null)) }) { Icon(Icons.Default.Close, "Remove end date") } }) { dialog = { DateDialog(r.endDate ?: r.startDate.plusMonths(1), close) { set(r.copy(endDate = it)) } } }
                }
                Item("Days of week", Fmt.days(r.daysOfWeek, d.settings)) { dialog = { MultiDialog("Days of week", Fmt.weekOrder(d.settings), r.daysOfWeek, { Fmt.weekday(it, java.time.format.TextStyle.FULL) }, false, close) { set(r.copy(daysOfWeek = it)) } } }
                if (advanced) {
                    Item("Days of month", Fmt.monthDays(r.daysOfMonth)) { dialog = { MultiDialog("Days of month", (1..31).toList(), r.daysOfMonth, { "$it" }, false, close) { set(r.copy(daysOfMonth = it)) } } }
                    Item("Weeks of month", Fmt.weeks(r.weeksOfMonth)) { dialog = { MultiDialog("Weeks of month (none = every week)", WEEKS_OF_MONTH.indices.toList(), r.weeksOfMonth, { WEEKS_OF_MONTH[it] }, true, close) { set(r.copy(weeksOfMonth = it)) } } }
                    Item("Months of year", Fmt.months(r.months)) { dialog = { MultiDialog("Months of year", (1..12).toList(), r.months, { Fmt.month(it, java.time.format.TextStyle.FULL) }, false, close) { set(r.copy(months = it)) } } }
                    Item("Repeat", Fmt.every(r.repeatCount, r.repeatUnit)) { dialog = { CountUnitDialog("Repeat every", r.repeatCount, RepeatUnit.entries, r.repeatUnit, { it.many }, close) { n, u -> set(r.copy(repeatCount = n, repeatUnit = u)) } } }
                }
            } else {
                r.dates.forEach { x -> Item(Fmt.date(x), trailing = { IconButton({ set(r.copy(dates = r.dates - x)) }) { Icon(Icons.Default.Close, "Remove ${Fmt.date(x)}") } }) {} }
                Item("Add date", trailing = { Icon(Icons.Default.Add, null) }) { dialog = { DateDialog(r.dates.maxOrNull()?.plusDays(1) ?: LocalDate.now(), close) { set(r.copy(dates = (r.dates + it).distinct().sorted())) } } }
            }
            Section("Trigger")
            Item("Trigger type", r.mode.label) { dialog = { ChoiceDialog("Trigger type", TriggerMode.entries, r.mode, { it.label }, { it.help }, close) { set(r.copy(mode = it)) } } }
            if (r.mode == TriggerMode.SPECIFIC) {
                r.times.forEach { x -> Item(Fmt.time(c, x), trailing = { IconButton({ set(r.copy(times = r.times - x)) }) { Icon(Icons.Default.Close, "Remove ${Fmt.time(c, x)}") } }) { dialog = { TimeDialog(x, close) { set(r.copy(times = (r.times - x + it).distinct().sorted())) } } } }
                Item("Add time", trailing = { Icon(Icons.Default.Add, null) }) { dialog = { TimeDialog(LocalTime.of(9, 0), close) { set(r.copy(times = (r.times + it).distinct().sorted())) } } }
            } else {
                Item("Start time", Fmt.time(c, r.startTime)) { dialog = { TimeDialog(r.startTime, close) { set(r.copy(startTime = it)) } } }
                Item("End time", Fmt.time(c, r.endTime) + if (r.endTime <= r.startTime) " (next day)" else "") { dialog = { TimeDialog(r.endTime, close) { set(r.copy(endTime = it)) } } }
                if (r.mode == TriggerMode.INTERVAL) Item("Interval", "Every ${Fmt.minutes(r.intervalMinutes)}") {
                    val hours = r.intervalMinutes % 60 == 0
                    dialog = { CountUnitDialog("Repeat every", if (hours) r.intervalMinutes / 60 else r.intervalMinutes, listOf(1, 60), if (hours) 60 else 1, { if (it == 60) "hours" else "minutes" }, close) { n, u -> set(r.copy(intervalMinutes = (n * u).coerceIn(1, 1440))) } }
                } else {
                    Item("Number of reminders", "${r.count}") { dialog = { TextDialog("Number of reminders", "${r.count}", "1 to 200", true, { it.toIntOrNull() in 1..200 }, close) { set(r.copy(count = it.toInt())) } } }
                    Item("Time period", r.period.label) { dialog = { ChoiceDialog("Time period", Period.entries, r.period, { it.label }, onDismiss = close) { set(r.copy(period = it)) } } }
                }
            }
            if (!isDefault) {
                Section("Location")
                @Composable fun places(label: String, v: Set<String>, change: (Set<String>) -> Unit) =
                    Item(label, d.places.filter { it.id in v }.joinToString { it.name }.ifEmpty { "None" }) {
                        if (d.places.isEmpty()) dialog = { Confirm("No locations yet", "Add locations in the Customizer, then choose them here.", "OK", close) {} }
                        else dialog = { MultiDialog(label, d.places.map { it.id }, v, { id -> d.places.first { it.id == id }.name }, true, close, change) }
                    }
                places("Allow if any", r.allowAny) { set(r.copy(allowAny = it)) }
                if (advanced) {
                    places("Allow if all", r.allowAll) { set(r.copy(allowAll = it)) }
                    places("Disallow if any", r.disallowAny) { set(r.copy(disallowAny = it)) }
                    places("Disallow if all", r.disallowAll) { set(r.copy(disallowAll = it)) }
                }
                places("Trigger if any", r.triggerAny) { set(r.copy(triggerAny = it)) }
                if (advanced) places("Trigger if all", r.triggerAll) { set(r.copy(triggerAll = it)) }
            }
            Section("Notification")
            r.sounds.forEach { x -> Item(x.name, "Sound", trailing = { IconButton({ set(r.copy(sounds = r.sounds - x)) }) { Icon(Icons.Default.Close, "Remove ${x.name}") } }) { runCatching { RingtoneManager.getRingtone(c, Uri.parse(x.uri)).play() } } }
            Item("Add sound", if (r.sounds.isEmpty()) "Silent" else null, trailing = { Icon(Icons.Default.Add, null) }) {
                tone.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false))
            }
            if (r.sounds.size > 1) Item("Sound ordering", if (r.soundsInOrder) "In order" else "Random") { set(r.copy(soundsInOrder = !r.soundsInOrder)) }
            if (advanced) {
                Toggle("Speak time", r.speakTime) { set(r.copy(speakTime = it)) }
                Toggle("Speak title", r.speakTitle) { set(r.copy(speakTitle = it)) }
                Toggle("Speak message", r.speakMessage) { set(r.copy(speakMessage = it)) }
            }
            Item("Vibrate", d.vibrationName(r)) {
                val all = VIBRATIONS.map { it.first to it.first } + d.patterns.map { it.id to it.name }
                dialog = { ChoiceDialog("Vibrate", all, all.find { it.first == r.vibrate } ?: all[0], { it.second }, onDismiss = close) { p -> set(r.copy(vibrate = p.first)); vibrate(c, d.patterns.find { it.id == p.first }?.timings ?: VIBRATIONS.find { it.first == p.first }?.second.orEmpty()) } }
            }
            Toggle("LED", r.led) { set(r.copy(led = it)) }
            if (advanced) {
                if (r.led) Item("LED color", colorName(r.ledColor), trailing = { ColorDot(r.ledColor) }) { dialog = { ColorDialog("LED color", r.ledColor, close) { set(r.copy(ledColor = it)) } } }
                Item("Icon", if (r.customIcon != null) "Custom" else null, trailing = { ReminderIcon(r) }) { dialog = { IconDialog(d, r, close, set) } }
                Item("Accent color", colorName(r.accent), trailing = { ColorDot(r.accent) }) { dialog = { ColorDialog("Accent color", r.accent, close) { set(r.copy(accent = it)) } } }
                Item("Priority", r.priority.label) { dialog = { ChoiceDialog("Priority", Priority.entries, r.priority, { it.label }, onDismiss = close) { set(r.copy(priority = it)) } } }
                Item("Category", r.category.label) { dialog = { ChoiceDialog("Category", Category.entries, r.category, { it.label }, onDismiss = close) { set(r.copy(category = it)) } } }
            }
            Section("Snooze")
            Item("Snooze", Fmt.minutes(r.snooze)) { dialog = { ChoiceDialog("Snooze", SNOOZE_MINUTES, r.snooze, Fmt::minutes, onDismiss = close) { set(r.copy(snooze = it)) } } }
            Item("Auto snooze", Fmt.minutes(r.autoSnooze)) { dialog = { ChoiceDialog("Auto snooze", SNOOZE_MINUTES, r.autoSnooze, Fmt::minutes, onDismiss = close) { set(r.copy(autoSnooze = it)) } } }
            if (advanced && !isDefault) {
                Section("App plugin")
                Item("On notification click send intent", if (r.onClick.enabled) r.onClick.action.ifBlank { r.onClick.pkg } else "Disabled") { dialog = { IntentDialog("On click", r.onClick, close) { set(r.copy(onClick = it)) } } }
                Item("On trigger send intent", if (r.onTrigger.enabled) r.onTrigger.action.ifBlank { r.onTrigger.pkg } else "Disabled") { dialog = { IntentDialog("On trigger", r.onTrigger, close) { set(r.copy(onTrigger = it)) } } }
                Toggle("Receive intent criteria", r.pluginCriteria, "Another app can allow or block this reminder") { set(r.copy(pluginCriteria = it)) }
                Toggle("Receive intent trigger", r.pluginTrigger, "Another app can fire this reminder") { set(r.copy(pluginTrigger = it)) }
                if (r.pluginCriteria || r.pluginTrigger) Text("Send a broadcast to package ${c.packageName} with action io.github.pizzacatz.randremind.TRIGGER, .ALLOW or .DISALLOW and the text extra reminder = ${r.title.ifBlank { r.id }}", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    dialog?.invoke()
}

@Composable
fun ReminderIcon(r: Reminder, size: Int = 32) {
    val c = LocalContext.current
    val custom = remember(r.customIcon) { r.customIcon?.let { Store.iconFile(it) }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap() }
    if (custom != null) Icon(custom, null, Modifier.size(size.dp), tint = LocalContentColor.current)
    else Icon(painterResource(iconRes(c, r.icon)), null, Modifier.size(size.dp))
}

@Composable
fun IconDialog(d: AppData, r: Reminder, onDismiss: () -> Unit, set: (Reminder) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text("Choose icon") }, confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
    text = {
        LazyVerticalGrid(GridCells.Adaptive(52.dp), Modifier.heightIn(max = 420.dp)) {
            items(d.icons) { i -> Box(Modifier.size(52.dp).clickable(onClickLabel = i.name) { set(r.copy(customIcon = i.id)); onDismiss() }, Alignment.Center) { ReminderIcon(r.copy(customIcon = i.id), 36) } }
            items((1..72).toList()) { i -> Box(Modifier.size(52.dp).clickable(onClickLabel = "Icon $i") { set(r.copy(icon = i, customIcon = null)); onDismiss() }, Alignment.Center) { ReminderIcon(r.copy(icon = i, customIcon = null), 36) } }
        }
    },
)

@Composable
fun <T> CountUnitDialog(title: String, count: Int, units: List<T>, unit: T, label: (T) -> String, onDismiss: () -> Unit, onDone: (Int, T) -> Unit) {
    var n by remember { mutableStateOf("$count") }
    var u by remember { mutableStateOf(unit) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column {
            OutlinedTextField(n, { n = it.filter(Char::isDigit).take(4) }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
            units.forEach { x -> Row(Modifier.fillMaxWidth().clickable { u = x }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(u == x, null); Text(label(x), Modifier.padding(start = 12.dp)) } }
        }
    }, confirmButton = { TextButton({ onDone(n.toInt(), u); onDismiss() }, enabled = (n.toIntOrNull() ?: 0) > 0) { Text("OK") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
fun IntentDialog(title: String, value: OutIntent, onDismiss: () -> Unit, onDone: (OutIntent) -> Unit) {
    var v by remember { mutableStateOf(value) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Toggle("Enabled", v.enabled) { v = v.copy(enabled = it) }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) { IntentTarget.entries.forEachIndexed { i, t -> SegmentedButton(v.target == t, { v = v.copy(target = t) }, SegmentedButtonDefaults.itemShape(i, 3), icon = {}) { Text(t.label, maxLines = 1) } } }
            @Composable fun f(l: String, s: String, lines: Int = 1, ch: (String) -> Unit) = OutlinedTextField(s, ch, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(l) }, minLines = lines)
            f("Action", v.action) { v = v.copy(action = it) }
            f("Package", v.pkg) { v = v.copy(pkg = it) }
            f("Class", v.cls) { v = v.copy(cls = it) }
            f("Data", v.data) { v = v.copy(data = it) }
            f("Extras (name=value, one per line)", v.extras, 2) { v = v.copy(extras = it) }
        }
    }, confirmButton = { TextButton({ onDone(v); onDismiss() }) { Text("OK") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
