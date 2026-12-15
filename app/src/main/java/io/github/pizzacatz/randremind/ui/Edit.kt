@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package io.github.pizzacatz.randremind.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.sched.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.UUID

/** What stops this reminder from being saved, in words that say how to fix it. */
fun problem(r: Reminder): String? = when {
    r.mode == TriggerMode.SPECIFIC && r.times.isEmpty() -> "Add at least one time"
    r.filter == FilterType.DATES && r.dates.isEmpty() && r.id != "default" -> "Add at least one date"
    r.filter == FilterType.NORMAL && r.daysOfWeek.isEmpty() -> "Pick at least one day of the week"
    r.filter == FilterType.NORMAL && r.endDate?.let { it < r.startDate } == true -> "The end date is before the start date"
    r.messageSource == MessageSource.RSS && r.rssUrl.isBlank() -> "Enter the feed address, or switch back to your own messages"
    else -> null
}

private var playing: Ringtone? = null
private fun play(c: Context, uri: String) { playing?.stop(); playing = runCatching { RingtoneManager.getRingtone(c, Uri.parse(uri)).apply { play() } }.getOrNull() }

@Composable
fun EditScreen(vm: MainModel, d: AppData, r: Reminder) {
    val c = LocalContext.current
    val set: (Reminder) -> Unit = { if (vm.draft != null) vm.draft = it }
    val isDefault = r.id == "default"
    val isNew = !isDefault && d.reminder(r.id) == null
    val openAll = d.settings.alwaysAdvanced
    var dialog by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val close = { dialog = null }
    var leaving by remember { mutableStateOf(false) }
    val leave = { if (vm.draft != null && (vm.draft != vm.original || vm.pendingMessage.isNotBlank())) leaving = true else vm.closeEditor() }
    val save: () -> Unit = {
        // A message still sitting in the text field counts.
        val full = if (vm.pendingMessage.isBlank()) r else r.copy(messages = r.messages + vm.pendingMessage.trim())
        val wrong = problem(full)
        if (wrong != null) vm.say(wrong) else { set(full); vm.pendingMessage = ""; vm.saveDraft() }
    }
    BackHandler { leave() }
    DisposableEffect(Unit) { onDispose { playing?.stop() } }
    if (leaving) AlertDialog({ leaving = false }, title = { Text("Save your changes?") },
        confirmButton = { TextButton({ leaving = false; save() }) { Text("Save") } }, dismissButton = { TextButton({ leaving = false; vm.closeEditor() }) { Text("Discard") } })

    val image = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importImage(c, uri, 1600)?.let { b ->
            val name = UUID.randomUUID().toString() + ".jpg"
            Store.imageFile(name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
            vm.draft?.let { set(it.copy(image = name, showImage = true)) }
        } ?: vm.say("That image could not be opened")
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
            vm.draft?.let { set(it.copy(messages = (it.messages + lines).distinct())) }; vm.say("${lines.size} messages added")
        }
    }

    Page(if (isDefault) "New reminders start with" else if (isNew) "New reminder" else "Edit reminder", leave, close = true, actions = {
        if (!isDefault) IconButton({ test(vm, r) }) { Icon(Icons.Outlined.NotificationsActive, "Send a test notification") }
        Button(save, Modifier.padding(end = 12.dp, start = 4.dp)) { Text("Save") }
    }) { pad ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(pad).padding(top = 4.dp, bottom = 32.dp)) {
            if (!isDefault) Row(Modifier.padding(16.dp, 4.dp, 16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(CircleShape).clickable(onClickLabel = "Change icon", role = Role.Button) { dialog = { IconDialog(d, r, close, set) } }.semantics { contentDescription = "Icon" }) { Badge(r, 56) }
                OutlinedTextField(r.title, { set(r.copy(title = it)) }, Modifier.weight(1f).padding(start = 12.dp), placeholder = { Text("Remind me to…") }, textStyle = MaterialTheme.typography.titleLarge, singleLine = true,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), shape = MaterialTheme.shapes.large)
            }
            TimesCard(d, r, set) { dialog = it }
            DaysCard(d, r, isDefault, set) { dialog = it }
            if (!isDefault) MessagesCard(vm, r, set) { importMessages.launch(arrayOf("text/*")) }

            Fold("Sound and look", listOfNotNull(when (r.sounds.size) { 0 -> "Silent"; 1 -> r.sounds[0].name; else -> "${r.sounds.size} sounds" }, "vibrates".takeIf { d.vibration(r).isNotEmpty() }, "speaks".takeIf { r.speakTime || r.speakTitle || r.speakMessage }, "${r.priority.label.lowercase()} priority").joinToString(", "), Icons.Outlined.NotificationsActive, openAll) {
                r.sounds.forEach { x -> Item(x.name, "Tap to listen", trailing = { IconButton({ playing?.stop(); set(r.copy(sounds = r.sounds - x)) }) { Icon(Icons.Default.Close, "Remove ${x.name}") } }) { play(c, x.uri) } }
                Item(if (r.sounds.isEmpty()) "Choose a sound" else "Add another sound", if (r.sounds.isEmpty()) "Now silent" else null, trailing = { Icon(Icons.Default.Add, null) }) {
                    runCatching { tone.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)) }.onFailure { vm.say("This phone has no sound picker") }
                }
                if (r.sounds.size > 1) Toggle("Play sounds in order", r.soundsInOrder, "Otherwise a random one each time") { set(r.copy(soundsInOrder = it)) }
                Item("Vibration", d.vibrationName(r)) { dialog = { VibrationDialog(d, r, close, set) } }
                Toggle("Say the title", r.speakTitle) { set(r.copy(speakTitle = it)) }
                if (!isDefault) Toggle("Say the message", r.speakMessage) { set(r.copy(speakMessage = it)) }
                Toggle("Say the time", r.speakTime) { set(r.copy(speakTime = it)) }
                Item("Color", colorName(r.accent), trailing = { ColorDot(r.accent) }) { dialog = { ColorDialog("Color", r.accent, close) { set(r.copy(accent = it)) } } }
                if (isDefault) Item("Icon", trailing = { ReminderIcon(r) }) { dialog = { IconDialog(d, r, close, set) } }
                Item("Priority", r.priority.label) { dialog = { ChoiceDialog("Priority", Priority.entries.reversed(), r.priority, { it.label }, { when (it) { Priority.MAX, Priority.HIGH -> "Pops up on screen"; Priority.DEFAULT -> "Makes a sound"; Priority.LOW -> "Silent, in the list"; Priority.MIN -> "Silent and tucked away" } }, close) { set(r.copy(priority = it)) } } }
                Item("Category", r.category.label + ". Do Not Disturb may treat categories differently") { dialog = { ChoiceDialog("Category", Category.entries, r.category, { it.label }, onDismiss = close) { set(r.copy(category = it)) } } }
                Toggle("Notification light", r.led, "Only on phones that have one") { set(r.copy(led = it)) }
                if (r.led) Item("Light color", colorName(r.ledColor), trailing = { ColorDot(r.ledColor) }) { dialog = { ColorDialog("Light color", r.ledColor, close) { set(r.copy(ledColor = it)) } } }
            }
            Fold("Snooze", if (r.snooze == 0 && r.autoSnooze == 0) "Off" else listOfNotNull("button for ${Fmt.minutes(r.snooze)}".takeIf { r.snooze > 0 }, "repeats every ${Fmt.minutes(r.autoSnooze)} until answered".takeIf { r.autoSnooze > 0 }).joinToString(", ").replaceFirstChar { it.uppercase() }, Icons.Outlined.Snooze, openAll) {
                Item("Snooze button", if (r.snooze == 0) "Not shown" else "Comes back after ${Fmt.minutes(r.snooze)}") { dialog = { ChoiceDialog("Snooze button", SNOOZE_MINUTES, r.snooze, Fmt::minutes, onDismiss = close) { set(r.copy(snooze = it)) } } }
                Item("Repeat until answered", if (r.autoSnooze == 0) "Off" else "Every ${Fmt.minutes(r.autoSnooze)}") { dialog = { ChoiceDialog("Repeat until answered", SNOOZE_MINUTES, r.autoSnooze, Fmt::minutes, onDismiss = close) { set(r.copy(autoSnooze = it)) } } }
            }
            if (!isDefault) {
                val used = d.places.filter { it.id in r.usesPlaces }
                Fold("Places", if (used.isEmpty()) "Anywhere" else used.joinToString { it.name }, Icons.Outlined.Place, openAll) {
                    if (d.places.isEmpty()) Item("Add a place first", "Then reminders can depend on where you are", trailing = { Icon(Icons.Default.Add, null) }) { dialog = { PlaceDialog(null, close) } }
                    else {
                        @Composable fun rule(label: String, v: Set<String>, change: (Set<String>) -> Unit) =
                            Item(label, d.places.filter { it.id in v }.joinToString { it.name }.ifEmpty { "No places" }) { dialog = { MultiDialog(label, d.places.map { it.id }, v, { id -> d.places.first { it.id == id }.name }, true, close, change) } }
                        rule("Remind me when I arrive at", r.triggerAny) { set(r.copy(triggerAny = it)) }
                        rule("Only show while I am at any of", r.allowAny) { set(r.copy(allowAny = it)) }
                        rule("Never show while I am at any of", r.disallowAny) { set(r.copy(disallowAny = it)) }
                        // Only meaningful when places can overlap.
                        if (d.places.size > 1 || (r.triggerAll + r.allowAll + r.disallowAll).isNotEmpty()) {
                            Text("For places that overlap", Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            rule("Remind me once I am inside all of", r.triggerAll) { set(r.copy(triggerAll = it)) }
                            rule("Only show while inside all of", r.allowAll) { set(r.copy(allowAll = it)) }
                            rule("Never show while inside all of", r.disallowAll) { set(r.copy(disallowAll = it)) }
                        }
                        Item("Add a place", trailing = { Icon(Icons.Default.Add, null) }) { dialog = { PlaceDialog(null, close) } }
                    }
                }
                Fold("Note and image", listOfNotNull(r.note.takeIf { it.isNotBlank() }, "image".takeIf { r.image != null }).joinToString(", ").ifEmpty { "None" }, Icons.Outlined.Image, openAll) {
                    OutlinedTextField(r.note, { set(r.copy(note = it)) }, Modifier.fillMaxWidth().padding(16.dp, 4.dp), label = { Text("Private note") }, minLines = 2, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
                    Item(if (r.image == null) "Add an image" else "Change image", trailing = { if (r.image != null) IconButton({ set(r.copy(image = null, showImage = false)) }) { Icon(Icons.Default.Close, "Remove image") } else Icon(Icons.Default.Add, null) }) { image.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    if (r.image != null) Toggle("Show image in notification", r.showImage) { set(r.copy(showImage = it)) }
                }
                Fold("Automation", listOfNotNull("sends".takeIf { r.onTrigger.enabled || r.onClick.enabled }, "listens".takeIf { r.pluginCriteria || r.pluginTrigger }).joinToString(" and ").replaceFirstChar { it.uppercase() }.ifEmpty { "For Tasker and similar apps" }, Icons.Outlined.Bolt, openAll) {
                    fun say(o: OutIntent) = if (o.enabled) "Sends " + o.action.ifBlank { o.pkg.ifBlank { "an empty intent" } } else "Does nothing extra"
                    Item("When the reminder appears", say(r.onTrigger)) { dialog = { IntentDialog("When the reminder appears", r.onTrigger, close) { set(r.copy(onTrigger = it)) } } }
                    Item("When I tap the notification", say(r.onClick)) { dialog = { IntentDialog("When I tap the notification", r.onClick, close) { set(r.copy(onClick = it)) } } }
                    Toggle("Let other apps show this reminder", r.pluginTrigger) { set(r.copy(pluginTrigger = it)) }
                    Toggle("Let other apps pause this reminder", r.pluginCriteria) { set(r.copy(pluginCriteria = it)) }
                    if (r.pluginCriteria || r.pluginTrigger) androidx.compose.foundation.text.selection.SelectionContainer {
                        Text("Broadcast to\npackage: ${c.packageName}\nclass: io.github.pizzacatz.randremind.sched.PluginReceiver\naction: io.github.pizzacatz.randremind." + listOfNotNull("TRIGGER".takeIf { r.pluginTrigger }, "ALLOW or DISALLOW".takeIf { r.pluginCriteria }).joinToString(" or ") + "\nextra: reminder = ${r.title.ifBlank { r.id }}", Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    dialog?.invoke()
}

@Composable
private fun CardTitle(t: String) = Text(t, Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp), style = MaterialTheme.typography.titleMedium)

@Composable
private fun TimesCard(d: AppData, r: Reminder, set: (Reminder) -> Unit, show: ((@Composable () -> Unit)?) -> Unit) = Group {
    val c = LocalContext.current
    val close = { show(null) }
    CardTitle("When")
    FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        TriggerMode.entries.forEach { m -> FilterChip(r.mode == m, { set(r.copy(mode = m)) }, { Text(m.label) }) }
    }
    Text(r.mode.help, Modifier.padding(16.dp, 4.dp, 16.dp, 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    when (r.mode) {
        TriggerMode.SPECIFIC -> FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            r.times.forEach { x -> InputChip(false, { show { TimeDialog(x, close) { set(r.copy(times = (r.times - x + it).distinct().sorted())) } } }, { Text(Fmt.time(c, x)) },
                trailingIcon = { Icon(Icons.Default.Close, "Remove ${Fmt.time(c, x)}", Modifier.size(24.dp).clip(CircleShape).clickable { set(r.copy(times = r.times - x)) }.padding(3.dp)) }) }
            AssistChip({ show { TimeDialog(r.times.lastOrNull()?.plusHours(1) ?: LocalTime.of(9, 0), close) { set(r.copy(times = (r.times + it).distinct().sorted())) } } }, { Text("Add time") }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
        }
        TriggerMode.INTERVAL -> Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Every", Modifier.padding(end = 12.dp))
            FilledTonalButton({
                val hours = r.intervalMinutes % 60 == 0
                show { CountUnitDialog("Every", if (hours) r.intervalMinutes / 60 else r.intervalMinutes, listOf(1, 60), if (hours) 60 else 1, { if (it == 60) "hours" else "minutes" }, close) { n, u -> set(r.copy(intervalMinutes = (n * u).coerceIn(1, 1440))) } }
            }) { Text(Fmt.minutes(r.intervalMinutes)) }
        }
        else -> FlowRow(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp), Arrangement.spacedBy(8.dp), Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
            Stepper(r.count, 1..200, "reminders") { set(r.copy(count = it)) }
            Text(if (r.count == 1) "time a" else "times a")
            SingleChoiceSegmentedButtonRow { Period.entries.forEachIndexed { i, p -> SegmentedButton(r.period == p, { set(r.copy(period = p)) }, SegmentedButtonDefaults.itemShape(i, 3), icon = {}) { Text(p.label.lowercase()) } } }
        }
    }
    if (r.mode != TriggerMode.SPECIFIC) FlowRow(Modifier.padding(16.dp, 8.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Text("Between")
        FilledTonalButton({ show { TimeDialog(r.startTime, close) { set(r.copy(startTime = it)) } } }, Modifier.semantics { contentDescription = "Start time, ${Fmt.time(c, r.startTime)}" }) { Text(Fmt.time(c, r.startTime)) }
        Text("and")
        FilledTonalButton({ show { TimeDialog(r.endTime, close) { set(r.copy(endTime = it)) } } }, Modifier.semantics { contentDescription = "End time, ${Fmt.time(c, r.endTime)}" }) { Text(Fmt.time(c, r.endTime)) }
        if (r.endTime < r.startTime) Text("the next day") else if (r.endTime == r.startTime) Text("(all day)")
    }
    if (r.mode != TriggerMode.SPECIFIC || r.times.isNotEmpty()) {
        Text("For example", Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SampleStrip(r, d.settings)
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun DaysCard(d: AppData, r: Reminder, isDefault: Boolean, set: (Reminder) -> Unit, show: ((@Composable () -> Unit)?) -> Unit) = Group(Modifier.padding(top = 12.dp)) {
    val close = { show(null) }
    CardTitle("Days")
    if (!isDefault) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        FilterType.entries.forEachIndexed { i, f -> SegmentedButton(r.filter == f, { set(r.copy(filter = f)) }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(f.label) } }
    }
    if (r.filter == FilterType.DATES) {
        FlowRow(Modifier.padding(16.dp, 8.dp), Arrangement.spacedBy(8.dp)) {
            r.dates.forEach { x -> InputChip(false, { show { DateDialog(x, close) { set(r.copy(dates = (r.dates - x + it).distinct().sorted())) } } }, { Text(Fmt.date(x)) },
                trailingIcon = { Icon(Icons.Default.Close, "Remove ${Fmt.date(x)}", Modifier.size(24.dp).clip(CircleShape).clickable { set(r.copy(dates = r.dates - x)) }.padding(3.dp)) }) }
            AssistChip({ show { DateDialog(r.dates.maxOrNull()?.plusDays(1) ?: LocalDate.now(), close) { set(r.copy(dates = (r.dates + it).distinct().sorted())) } } }, { Text("Add date") }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
        }
        Spacer(Modifier.height(8.dp))
    } else {
        Row(Modifier.fillMaxWidth().padding(12.dp, 12.dp), Arrangement.SpaceBetween) {
            Fmt.weekOrder(d.settings).forEach { i ->
                val on = i in r.daysOfWeek; val name = Fmt.weekday(i, TextStyle.FULL)
                Box(Modifier.weight(1f).padding(2.dp).aspectRatio(1f, true).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .toggleable(on, role = Role.Checkbox) { set(r.copy(daysOfWeek = if (it) r.daysOfWeek + i else r.daysOfWeek - i)) }.semantics { contentDescription = name }, Alignment.Center) {
                    Text(Fmt.weekday(i, TextStyle.NARROW), color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        val plain = Reminder()
        val limited = r.repeatCount > 1 || r.repeatUnit != RepeatUnit.DAY || r.endDate != null || r.daysOfMonth != plain.daysOfMonth || r.months != plain.months || r.weeksOfMonth.isNotEmpty() || r.startDate > LocalDate.now()
        var more by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(limited || d.settings.alwaysAdvanced) }
        if (!more) TextButton({ more = true }, Modifier.padding(start = 4.dp, bottom = 4.dp)) { Text("Start date, end date and repeat rules") }
        else {
            if (!isDefault) {
                Item("Starts", Fmt.day(r.startDate)) { show { DateDialog(r.startDate, close) { set(r.copy(startDate = it)) } } }
                Item("Ends", r.endDate?.let { Fmt.day(it) } ?: "Never", trailing = if (r.endDate != null) ({ IconButton({ set(r.copy(endDate = null)) }) { Icon(Icons.Default.Close, "Remove end date") } }) else null) { show { DateDialog(r.endDate ?: r.startDate.plusMonths(1), close) { set(r.copy(endDate = it)) } } }
            }
            Item("Repeats", Fmt.every(r.repeatCount, r.repeatUnit)) { show { CountUnitDialog("Repeat every", r.repeatCount, RepeatUnit.entries, r.repeatUnit, { it.many }, close) { n, u -> set(r.copy(repeatCount = n, repeatUnit = u)) } } }
            Item("Days of the month", Fmt.monthDays(r.daysOfMonth)) { show { MultiDialog("Days of the month", (1..31).toList(), r.daysOfMonth, { "$it" }, false, close) { set(r.copy(daysOfMonth = it)) } } }
            Item("Weeks of the month", Fmt.weeks(r.weeksOfMonth)) { show { MultiDialog("Weeks of the month", WEEKS_OF_MONTH.indices.toList(), r.weeksOfMonth.ifEmpty { WEEKS_OF_MONTH.indices.toSet() }, { WEEKS_OF_MONTH[it] }, false, close) { set(r.copy(weeksOfMonth = if (it.size == WEEKS_OF_MONTH.size) emptySet() else it)) } } }
            Item("Months", Fmt.months(r.months)) { show { MultiDialog("Months", (1..12).toList(), r.months, { Fmt.month(it, TextStyle.FULL) }, false, close) { set(r.copy(months = it)) } } }
        }
    }
}

@Composable
private fun MessagesCard(vm: MainModel, r: Reminder, set: (Reminder) -> Unit, onImport: () -> Unit) = Group(Modifier.padding(top = 12.dp)) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { CardTitle("Messages") }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Message options") }
            DropdownMenu(menu, { menu = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                DropdownMenuItem({ Text("Add from a text file") }, { menu = false; set(r.copy(messageSource = MessageSource.LIST)); onImport() })
                if (r.messageSource == MessageSource.LIST) DropdownMenuItem({ Text("Use an RSS feed instead") }, { menu = false; set(r.copy(messageSource = MessageSource.RSS)) })
                else DropdownMenuItem({ Text("Use my own messages") }, { menu = false; set(r.copy(messageSource = MessageSource.LIST)) })
            }
        }
    }
    if (r.messageSource == MessageSource.RSS) {
        OutlinedTextField(r.rssUrl, { set(r.copy(rssUrl = it.trim())) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text("Feed address") }, placeholder = { Text("https://…") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) { RssOrder.entries.forEachIndexed { i, o -> SegmentedButton(r.rssOrder == o, { set(r.copy(rssOrder = o)) }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(o.label) } } }
        Toggle("Tapping opens the article", r.rssOpensLink) { set(r.copy(rssOpensLink = it)) }
    } else {
        if (r.messages.isEmpty()) Text("Optional. With several, a different one appears each time.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        var all by remember { mutableStateOf(false) }
        var editing by remember { mutableStateOf<Int?>(null) }
        r.messages.take(if (all) Int.MAX_VALUE else 8).forEachIndexed { i, m ->
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Edit", role = Role.Button) { editing = i }.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m, Modifier.weight(1f)); IconButton({ set(r.copy(messages = r.messages.filterIndexed { j, _ -> j != i })) }) { Icon(Icons.Default.Close, "Remove “$m”") }
            }
        }
        if (!all && r.messages.size > 8) TextButton({ all = true }, Modifier.padding(start = 4.dp)) { Text("Show all ${r.messages.size}") }
        editing?.let { i -> r.messages.getOrNull(i)?.let { m -> TextDialog("Edit message", m, valid = { it.isNotBlank() }, onDismiss = { editing = null }) { t -> set(r.copy(messages = r.messages.mapIndexed { j, x -> if (j == i) t else x })) } } }
        val text = vm.pendingMessage
        val add = { if (text.isNotBlank()) { vm.pendingMessage = ""; set(r.copy(messages = r.messages + text.trim())) } }
        OutlinedTextField(text, { vm.pendingMessage = it }, Modifier.fillMaxWidth().padding(16.dp, 8.dp), placeholder = { Text("Add a message") }, singleLine = true, shape = MaterialTheme.shapes.large,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { add() }, trailingIcon = { if (text.isNotBlank()) IconButton({ add() }) { Icon(Icons.Default.Check, "Add message") } })
        if (r.messages.size > 1) Toggle("Show them in order", r.messagesInOrder, "Otherwise shuffled, never the same twice in a row") { set(r.copy(messagesInOrder = it)) }
    }
    Spacer(Modifier.height(8.dp))
}

/** Tapping plays and picks, and the list stays open so several can be tried. */
@Composable
fun VibrationDialog(d: AppData, r: Reminder, onDismiss: () -> Unit, set: (Reminder) -> Unit) {
    val c = LocalContext.current
    var picked by remember { mutableStateOf(d.vibration(r).let { if (it.isEmpty()) "Off" else r.vibrate }) }
    val groups = remember(d.patterns) {
        listOf("Basic" to VIBRATIONS.map { it.first to it.first }, "Mine" to d.patterns.map { it.id to it.name }).filter { it.second.isNotEmpty() } + TUNES.groupBy { it.group }.map { (g, l) -> g to l.map { it.name to it.name } }
    }
    // Open at the current choice instead of making people scroll to find it.
    val at = remember { var n = 0; var hit = 0; groups.forEach { (_, l) -> n++; l.forEach { if (it.first == picked) hit = n; n++ } }; (hit - 2).coerceAtLeast(0) }
    DisposableEffect(Unit) { onDispose { vibrate(c, emptyList()) } }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Vibration") }, confirmButton = { TextButton({ set(r.copy(vibrate = picked)); onDismiss() }) { Text("OK") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } }, text = {
        Column {
            Text("Tap to feel it", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.weight(1f, false), rememberLazyListState(at)) {
                groups.forEach { (name, list) ->
                    item("group $name") { Text(name, Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall) }
                    items(list, key = { it.first }) { (id, label) ->
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).selectable(id == picked, role = Role.RadioButton) { picked = id; vibrate(c, d.vibration(r.copy(vibrate = id))) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(id == picked, null); Text(label, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge)
                            val ms = remember(id) { d.vibration(r.copy(vibrate = id)).sum() }
                            if (ms > 0) Text("%.1f s".format(ms / 1000f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    })
}

@Composable
fun IconDialog(d: AppData, r: Reminder, onDismiss: () -> Unit, set: (Reminder) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text("Icon") }, confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
    text = {
        LazyVerticalGrid(GridCells.Adaptive(52.dp), Modifier.heightIn(max = 420.dp)) {
            @Composable fun cell(x: Reminder, name: String, on: Boolean) = Box(Modifier.size(52.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                .clickable(role = Role.Button) { set(x); onDismiss() }.semantics { contentDescription = name }, Alignment.Center) { ReminderIcon(x, 34) }
            items(d.icons) { i -> cell(r.copy(customIcon = i.id), i.name, r.customIcon == i.id) }
            items((1..72).toList()) { i -> cell(r.copy(icon = i, customIcon = null), "Icon $i", r.customIcon == null && r.icon == i) }
        }
    },
)

@Composable
fun <T> CountUnitDialog(title: String, count: Int, units: List<T>, unit: T, label: (T) -> String, onDismiss: () -> Unit, onDone: (Int, T) -> Unit) {
    var n by remember { mutableIntStateOf(count) }
    var u by remember { mutableStateOf(unit) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column {
            Stepper(n, 1..999, title) { n = it }
            FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) { units.forEach { x -> FilterChip(u == x, { u = x }, { Text(label(x)) }) } }
        }
    }, confirmButton = { TextButton({ onDone(n, u); onDismiss() }) { Text("OK") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
fun IntentDialog(title: String, value: OutIntent, onDismiss: () -> Unit, onDone: (OutIntent) -> Unit) {
    var v by remember { mutableStateOf(value) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Toggle("Send an intent", v.enabled) { v = v.copy(enabled = it) }
            if (v.enabled) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) { IntentTarget.entries.forEachIndexed { i, t -> SegmentedButton(v.target == t, { v = v.copy(target = t) }, SegmentedButtonDefaults.itemShape(i, 3), icon = {}) { Text(t.label, maxLines = 1) } } }
                @Composable fun f(l: String, s: String, lines: Int = 1, ch: (String) -> Unit) = OutlinedTextField(s, ch, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(l) }, minLines = lines, singleLine = lines == 1)
                f("Action", v.action) { v = v.copy(action = it) }
                f("Package", v.pkg) { v = v.copy(pkg = it) }
                f("Class", v.cls) { v = v.copy(cls = it) }
                f("Data", v.data) { v = v.copy(data = it) }
                f("Extras: name=value, one per line", v.extras, 2) { v = v.copy(extras = it) }
            }
        }
    }, confirmButton = { TextButton({ onDone(v); onDismiss() }) { Text("OK") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
