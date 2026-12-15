package io.github.pizzacatz.randremind.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.sched.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

@Composable
fun BackupScreen(vm: MainModel, d: AppData) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var sel by remember { mutableStateOf(d.reminders.map { it.id }.toSet()) }
    var withLog by remember { mutableStateOf(true) }
    var withDefaults by remember { mutableStateOf(true) }
    var incoming by remember { mutableStateOf<BackupFile?>(null) }
    fun write(uri: Uri?, text: () -> String) { if (uri != null) scope.launch {
        val ok = withContext(Dispatchers.IO) { runCatching { c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text().encodeToByteArray()) } } }
        vm.say(if (ok.isSuccess) "Saved to your phone" else "Could not write that file. Try another folder.")
    } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { write(it) { Backup.export(Store.now, sel, withLog, withDefaults) } }
    val saveLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { write(it) { Backup.logCsv(Store.now, sel) } }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch {
        withContext(Dispatchers.IO) { runCatching { Backup.parse(c.contentResolver.openInputStream(uri)!!.use { it.readBytes() }) } }
            .onSuccess { incoming = it }.onFailure { vm.say("That file is not a reminder backup") }
    } }
    incoming?.let { b -> ImportDialog(b, d, { incoming = null }) { ids, replace, defaults ->
        Engine.launch { Backup.import(b, ids, replace, defaults); refresh(); Geo.sync(c.applicationContext) }
        vm.say(if (ids.size == 1) "1 reminder added" else "${ids.size} reminders added")
    } }
    Page("Back up and restore", vm::back) { pad ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(pad).padding(bottom = 24.dp)) {
            Section("Restore")
            Group { Item("Open a backup file", "From this app or from the original Randomly RemindMe", Icons.Default.FileOpen) { load.launch(arrayOf("*/*")) } }
            if (d.reminders.isNotEmpty()) {
                Section("Back up")
                Group {
                    if (d.reminders.size > 1) Check("All reminders", sel.size == d.reminders.size) { sel = if (it) d.reminders.map { r -> r.id }.toSet() else emptySet() }
                    d.reminders.forEach { r -> Check(r.name, r.id in sel) { sel = if (it) sel + r.id else sel - r.id } }
                }
                Group(Modifier.padding(top = 12.dp)) {
                    Check("Include history", withLog) { withLog = it }
                    Check("Include settings", withDefaults) { withDefaults = it }
                }
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button({ save.launch("remindme-${LocalDate.now()}.json") }, enabled = sel.isNotEmpty()) { Text("Save backup") }
                    OutlinedButton({ saveLog.launch("remindme-history-${LocalDate.now()}.csv") }, enabled = sel.isNotEmpty()) { Text("History as CSV") }
                }
            }
        }
    }
}

@Composable
fun ImportDialog(b: BackupFile, d: AppData, onDismiss: () -> Unit, onDone: (Set<String>, Boolean, Boolean) -> Unit) {
    var sel by remember { mutableStateOf(b.reminders.map { it.id }.toSet()) }
    var replace by remember { mutableStateOf(true) }
    var defaults by remember { mutableStateOf(false) }
    val clash = b.reminders.any { it.id in sel && d.reminder(it.id) != null }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Restore reminders") }, text = {
        LazyColumn {
            items(b.reminders) { r -> Check(r.name, r.id in sel) { sel = if (it) sel + r.id else sel - r.id } }
            item { HorizontalDivider() }
            if (clash) item { Check("Replace ones I already have", replace, "Otherwise they are added as copies") { replace = it } }
            if (b.defaults != null || b.settings != null) item { Check("Also restore settings", defaults) { defaults = it } }
        }
    }, confirmButton = { TextButton({ onDone(sel, replace, defaults); onDismiss() }, enabled = sel.isNotEmpty() || defaults) { Text("Restore") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
fun LibraryScreen(vm: MainModel, d: AppData, first: Int) {
    val c = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(first) }
    var dialog by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val close = { dialog = null }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importImage(c, uri, 192)?.let { b ->
            val id = UUID.randomUUID().toString()
            Store.iconFile(id).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Store.update { it.copy(icons = it.icons + CustomIcon(id, "Icon ${it.icons.size + 1}")) }
        }
    }
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Engine.launch { Geo.sync(c.applicationContext) } }
    val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Geo.hasPermission(c) && !Geo.hasBackground(c)) background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }
    val grant = { if (Geo.hasPermission(c)) background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
    Page("My patterns, icons, places", vm::back, fab = {
        ExtendedFloatingActionButton({ Text(listOf("New pattern", "Add icon", "New place")[tab]) }, { Icon(Icons.Default.Add, listOf("New pattern", "Add icon", "New place")[tab]) }, {
            when (tab) {
                0 -> dialog = { PatternDialog(null, close) }
                1 -> pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                else -> dialog = { PlaceDialog(null, close) }
            }
        })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            PrimaryTabRow(tab) { listOf("Vibration", "Icons", "Places").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) } }
            val blocked = remember(vm.resumed, d) { !Geo.hasBackground(c) }
            LazyColumn(contentPadding = PaddingValues(top = 16.dp, bottom = 96.dp)) {
                if (tab == 2 && d.places.isNotEmpty() && blocked) item { Box(Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp)) { Notice("Choose “Allow all the time” so places work while the app is closed", "Allow", Icons.Default.LocationOff, grant) } }
                val empty = when (tab) { 0 -> "Make your own buzz, so you know which reminder it is without looking.".takeIf { d.patterns.isEmpty() }; 1 -> "Add your own notification icons. Simple shapes on a transparent background work best.".takeIf { d.icons.isEmpty() }; else -> "Save places such as home or work, then choose in a reminder when they matter.".takeIf { d.places.isEmpty() } }
                if (empty != null) item { Text(empty, Modifier.padding(24.dp, 32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                else item { Group { when (tab) {
                    0 -> d.patterns.forEach { p -> Item(p.name, "Tap to change", trailing = { Row { IconButton({ vibrate(c, p.timings) }) { Icon(Icons.Default.Vibration, "Try ${p.name}") }; Remove(p.name) { Store.update { x -> x.copy(patterns = x.patterns - p) } } } }) { dialog = { PatternDialog(p, close) } } }
                    1 -> d.icons.forEach { i -> Item(i.name, "Tap to rename", trailing = { Row(verticalAlignment = Alignment.CenterVertically) { ReminderIcon(Reminder(customIcon = i.id)); Remove(i.name) { Store.iconFile(i.id).delete(); Store.update { x -> x.copy(icons = x.icons - i, reminders = x.reminders.map { r -> if (r.customIcon == i.id) r.copy(customIcon = null) else r }) } } } }) { dialog = { TextDialog("Name", i.name, valid = { it.isNotBlank() }, onDismiss = close) { n -> Store.update { x -> x.copy(icons = x.icons.map { if (it.id == i.id) it.copy(name = n) else it }) } } } } }
                    else -> d.places.forEach { p -> Item(p.name, "Within ${p.radius} m" + (if (p.lingerMinutes > 0) ", after ${Fmt.minutes(p.lingerMinutes)}" else "") + if (p.id in d.inside) ". You are here" else "", trailing = { Remove(p.name) {
                        Store.update { x -> x.copy(places = x.places - p, inside = x.inside - p.id, reminders = x.reminders.map { r -> r.copy(allowAny = r.allowAny - p.id, allowAll = r.allowAll - p.id, disallowAny = r.disallowAny - p.id, disallowAll = r.disallowAll - p.id, triggerAny = r.triggerAny - p.id, triggerAll = r.triggerAll - p.id) }) }
                        Engine.launch { Geo.sync(c.applicationContext) }
                    } }) { dialog = { PlaceDialog(p, close) } } }
                } } }
            }
        }
    }
    dialog?.invoke()
}

@Composable
fun Remove(name: String, onRemove: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    IconButton({ ask = true }) { Icon(Icons.Default.Delete, "Delete $name") }
    if (ask) Confirm("Delete “$name”?", "Reminders that use it keep working without it.", "Delete", { ask = false }, onRemove)
}

@Composable
fun PatternDialog(p: VibratePattern?, onDismiss: () -> Unit) {
    val c = LocalContext.current
    var name by remember { mutableStateOf(p?.name ?: "My pattern") }
    var steps by remember { mutableStateOf(p?.timings?.drop(1) ?: listOf(200L, 100L, 200L)) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (p == null) "New pattern" else "Edit pattern") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
            steps.forEachIndexed { i, ms ->
                Text((if (i % 2 == 0) "Buzz" else "Pause") + " $ms ms", Modifier.padding(top = 8.dp))
                Slider(ms.toFloat(), { v -> steps = steps.toMutableList().also { it[i] = (v / 50).toLong() * 50 } }, valueRange = 50f..2000f)
            }
            Row { TextButton({ vibrate(c, listOf(0L) + steps) }) { Text("Try it") }; TextButton({ steps = steps + listOf(100L, 200L) }, enabled = steps.size < 15) { Text("Add buzz") }; TextButton({ steps = steps.dropLast(2) }, enabled = steps.size > 2) { Text("Remove") } }
        }
    }, confirmButton = { TextButton({
        val n = VibratePattern(p?.id ?: UUID.randomUUID().toString(), name.trim(), listOf(0L) + steps)
        Store.update { x -> x.copy(patterns = if (p == null) x.patterns + n else x.patterns.map { if (it.id == n.id) n else it }) }; onDismiss()
    }, enabled = name.isNotBlank()) { Text("Save") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Suppress("DEPRECATION")
private fun lookup(c: Context, q: String) = runCatching { Geocoder(c).getFromLocationName(q, 1)?.firstOrNull() }.getOrNull()

@Composable
fun PlaceDialog(p: Place?, onDismiss: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(p?.name ?: "") }
    var search by remember { mutableStateOf("") }
    var lat by remember { mutableStateOf(p?.lat?.toString() ?: "") }
    var lng by remember { mutableStateOf(p?.lng?.toString() ?: "") }
    var radius by remember { mutableFloatStateOf((p?.radius ?: 150).toFloat()) }
    var linger by remember { mutableFloatStateOf((p?.lingerMinutes ?: 0).toFloat()) }
    var status by remember { mutableStateOf("") }
    val here = { Geo.lastLocation(c)?.let { lat = "%.6f".format(java.util.Locale.ROOT, it.latitude); lng = "%.6f".format(java.util.Locale.ROOT, it.longitude); status = "" } ?: run { status = "Your position is not known yet. Open a map app, wait for it to find you, then try again." } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (Geo.hasPermission(c)) here() else status = "Location access was not allowed" }
    val la = lat.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }; val ln = lng.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (p == null) "New place" else "Edit place") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
            OutlinedTextField(search, { search = it }, label = { Text("Find address") }, singleLine = true, trailingIcon = { IconButton({ scope.launch { withContext(Dispatchers.IO) { lookup(c, search) }?.let { lat = "${it.latitude}"; lng = "${it.longitude}"; status = it.getAddressLine(0) ?: "" } ?: run { status = "Address not found" } } }, enabled = search.isNotBlank()) { Icon(Icons.Default.Search, "Find address") } })
            OutlinedButton({ if (Geo.hasPermission(c)) here() else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text("Use current location") }
            if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val k = KeyboardOptions(keyboardType = KeyboardType.Text)
                OutlinedTextField(lat, { lat = it }, Modifier.weight(1f), label = { Text("Latitude") }, isError = lat.isNotEmpty() && la == null, singleLine = true, keyboardOptions = k)
                OutlinedTextField(lng, { lng = it }, Modifier.weight(1f), label = { Text("Longitude") }, isError = lng.isNotEmpty() && ln == null, singleLine = true, keyboardOptions = k)
            }
            if (la != null && ln != null) TextButton({ runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$la,$ln?q=$la,$ln"))) } }) { Text("Check on map") }
            Text("Within ${radius.toInt()} m"); Slider(radius, { radius = (it / 25).toInt() * 25f }, valueRange = 50f..2000f)
            Text(if (linger.toInt() == 0) "Counts as soon as I arrive" else "Counts after I stay ${Fmt.minutes(linger.toInt())}"); Slider(linger, { linger = it.toInt().toFloat() }, valueRange = 0f..60f)
        }
    }, confirmButton = { TextButton({
        val n = Place(p?.id ?: UUID.randomUUID().toString(), name.trim(), la!!, ln!!, radius.toInt(), linger.toInt())
        Store.update { x -> x.copy(places = if (p == null) x.places + n else x.places.map { if (it.id == n.id) n else it }) }
        Engine.launch { Geo.sync(c.applicationContext) }; onDismiss()
    }, enabled = name.isNotBlank() && la != null && ln != null) { Text("Save") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
