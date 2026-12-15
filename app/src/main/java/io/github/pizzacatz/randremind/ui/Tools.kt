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
import androidx.compose.foundation.selection.toggleable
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
fun UpcomingScreen(vm: MainModel, d: AppData) {
    val c = LocalContext.current
    val all = d.reminders.filter { it.enabled }.flatMap { r -> d.stateOf(r.id).plan.map { it to r } }.sortedBy { it.first }.take(200)
    Page("Upcoming", vm::back) { pad ->
        if (all.isEmpty()) Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) { Text("Nothing scheduled") }
        LazyColumn(Modifier.padding(pad)) {
            all.groupBy { it.first.toLocalDate() }.forEach { (day, list) ->
                item { Section(Fmt.day(day)) }
                items(list) { (t, r) -> Item(r.name, Fmt.time(c, t.toLocalTime())) { vm.go(Screen.Summary(r.id)) } }
            }
        }
    }
}

@Composable
fun BackupScreen(vm: MainModel, d: AppData) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var sel by remember { mutableStateOf(d.reminders.map { it.id }.toSet()) }
    var withLog by remember { mutableStateOf(true) }
    var withDefaults by remember { mutableStateOf(true) }
    var incoming by remember { mutableStateOf<BackupFile?>(null) }
    fun write(uri: Uri?, text: () -> String) { if (uri != null) scope.launch {
        val ok = withContext(Dispatchers.IO) { runCatching { c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text().encodeToByteArray()) } } }
        snack.showSnackbar(if (ok.isSuccess) "Export complete" else "Export failed: ${ok.exceptionOrNull()?.message}")
    } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { write(it) { Backup.export(Store.now, sel, withLog, withDefaults) } }
    val saveLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { write(it) { Backup.logCsv(Store.now, sel) } }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch {
        withContext(Dispatchers.IO) { runCatching { Backup.parse(c.contentResolver.openInputStream(uri)!!.use { it.readBytes() }) } }
            .onSuccess { incoming = it }.onFailure { snack.showSnackbar("This file is not a reminder backup") }
    } }
    incoming?.let { b -> ImportDialog(b, d, { incoming = null }) { ids, replace, defaults ->
        Engine.launch { Backup.import(b, ids, replace, defaults); refresh(); Geo.sync(c.applicationContext) }
        scope.launch { snack.showSnackbar("Import complete") }
    } }
    Page("Import/Export", vm::back, snackbar = snack) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            Section("Import")
            Item("Import reminders", "From a backup made here or by the original app") { load.launch(arrayOf("*/*")) }
            Section("Export")
            d.reminders.forEach { r -> Check(r.name, r.id in sel) { sel = if (it) sel + r.id else sel - r.id } }
            HorizontalDivider()
            Check("Include log", withLog) { withLog = it }
            Check("Include defaults and settings", withDefaults) { withDefaults = it }
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ save.launch("remindme-${LocalDate.now()}.json") }, enabled = sel.isNotEmpty()) { Text("Export") }
                OutlinedButton({ saveLog.launch("remindme-log-${LocalDate.now()}.csv") }, enabled = sel.isNotEmpty()) { Text("Export log (CSV)") }
            }
        }
    }
}

@Composable
fun Check(label: String, on: Boolean, detail: String? = null, change: (Boolean) -> Unit) =
    ListItem({ Text(label) }, Modifier.toggleable(on, role = androidx.compose.ui.semantics.Role.Checkbox, onValueChange = change), supportingContent = detail?.let { { Text(it) } }, leadingContent = { Checkbox(on, null) })

@Composable
fun ImportDialog(b: BackupFile, d: AppData, onDismiss: () -> Unit, onDone: (Set<String>, Boolean, Boolean) -> Unit) {
    var sel by remember { mutableStateOf(b.reminders.map { it.id }.toSet()) }
    var replace by remember { mutableStateOf(true) }
    var defaults by remember { mutableStateOf(false) }
    val clash = b.reminders.any { it.id in sel && d.reminder(it.id) != null }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Import reminders") }, text = {
        LazyColumn {
            items(b.reminders) { r -> Check(r.name, r.id in sel) { sel = if (it) sel + r.id else sel - r.id } }
            item { HorizontalDivider() }
            if (clash) item { Check("Replace existing", replace, "Otherwise a copy is added") { replace = it } }
            if (b.defaults != null || b.settings != null) item { Check("Also import defaults and settings", defaults) { defaults = it } }
        }
    }, confirmButton = { TextButton({ onDone(sel, replace, defaults); onDismiss() }, enabled = sel.isNotEmpty() || defaults) { Text("Import") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
fun CustomizerScreen(vm: MainModel, d: AppData) {
    val c = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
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
    Page("Customizer", vm::back, fab = {
        FloatingActionButton({
            when (tab) {
                0 -> dialog = { PatternDialog(null, close) }
                1 -> pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                else -> dialog = { PlaceDialog(null, close) }
            }
        }) { Icon(Icons.Default.Add, "Add") }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            PrimaryTabRow(tab) { listOf("Vibrate", "Icons", "Locations").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) } }
            val empty = when (tab) { 0 -> d.patterns.isEmpty(); 1 -> d.icons.isEmpty(); else -> d.places.isEmpty() }
            if (empty) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("No items found") }
            else LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                when (tab) {
                    0 -> items(d.patterns, key = { it.id }) { p -> Item(p.name, p.timings.drop(1).joinToString(" · ") { "$it" } + " ms", trailing = { Remove(p.name) { Store.update { x -> x.copy(patterns = x.patterns - p) } } }) { dialog = { PatternDialog(p, close) } } }
                    1 -> items(d.icons, key = { it.id }) { i -> Item(i.name, trailing = { Row(verticalAlignment = Alignment.CenterVertically) { ReminderIcon(Reminder(customIcon = i.id)); Remove(i.name) { Store.iconFile(i.id).delete(); Store.update { x -> x.copy(icons = x.icons - i, reminders = x.reminders.map { r -> if (r.customIcon == i.id) r.copy(customIcon = null) else r }) } } } }) { dialog = { TextDialog("Name", i.name, onDismiss = close) { n -> Store.update { x -> x.copy(icons = x.icons.map { if (it.id == i.id) it.copy(name = n) else it }) } } } } }
                    else -> {
                        if (!Geo.hasBackground(c)) item { Item("Location access needed", "Allow location all the time so places work in the background") { location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) } }
                        items(d.places, key = { it.id }) { p -> Item(p.name, "${p.radius} m" + (if (p.lingerMinutes > 0) ", after ${Fmt.minutes(p.lingerMinutes)}" else "") + if (p.id in d.inside) " · you are here" else "", trailing = { Remove(p.name) {
                            Store.update { x -> x.copy(places = x.places - p, inside = x.inside - p.id, reminders = x.reminders.map { r -> r.copy(allowAny = r.allowAny - p.id, allowAll = r.allowAll - p.id, disallowAny = r.disallowAny - p.id, disallowAll = r.disallowAll - p.id, triggerAny = r.triggerAny - p.id, triggerAll = r.triggerAll - p.id) }) }
                            Engine.launch { Geo.sync(c.applicationContext) }
                        } }) { dialog = { PlaceDialog(p, close) } } }
                    }
                }
            }
        }
    }
    dialog?.invoke()
}

@Composable
fun Remove(name: String, onRemove: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    IconButton({ ask = true }) { Icon(Icons.Default.Delete, "Delete $name") }
    if (ask) Confirm("Delete “$name”?", "Reminders that use it fall back to their standard behavior.", "Delete", { ask = false }, onRemove)
}

@Composable
fun PatternDialog(p: VibratePattern?, onDismiss: () -> Unit) {
    val c = LocalContext.current
    var name by remember { mutableStateOf(p?.name ?: "My pattern") }
    var steps by remember { mutableStateOf(p?.timings?.drop(1) ?: listOf(200L, 100L, 200L)) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Vibrate pattern") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
            steps.forEachIndexed { i, ms ->
                Text((if (i % 2 == 0) "Buzz" else "Pause") + " $ms ms", Modifier.padding(top = 8.dp))
                Slider(ms.toFloat(), { v -> steps = steps.toMutableList().also { it[i] = (v / 50).toLong() * 50 } }, valueRange = 50f..2000f)
            }
            Row { TextButton({ steps = steps + listOf(100L, 200L) }, enabled = steps.size < 15) { Text("Add") }; TextButton({ steps = steps.dropLast(2) }, enabled = steps.size > 2) { Text("Remove") }; TextButton({ vibrate(c, listOf(0L) + steps) }) { Text("Test") } }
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
    val here = { Geo.lastLocation(c)?.let { lat = "%.6f".format(java.util.Locale.ROOT, it.latitude); lng = "%.6f".format(java.util.Locale.ROOT, it.longitude); status = "" } ?: run { status = "No recent position. Open a map app first, then try again." } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (Geo.hasPermission(c)) here() else status = "Location access was not allowed" }
    val la = lat.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }; val ln = lng.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Location") }, text = {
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
            Text("Radius: ${radius.toInt()} m"); Slider(radius, { radius = (it / 25).toInt() * 25f }, valueRange = 50f..2000f)
            Text("Linger time: ${Fmt.minutes(linger.toInt())}"); Slider(linger, { linger = it.toInt().toFloat() }, valueRange = 0f..60f)
        }
    }, confirmButton = { TextButton({
        val n = Place(p?.id ?: UUID.randomUUID().toString(), name.trim(), la!!, ln!!, radius.toInt(), linger.toInt())
        Store.update { x -> x.copy(places = if (p == null) x.places + n else x.places.map { if (it.id == n.id) n else it }) }
        Engine.launch { Geo.sync(c.applicationContext) }; onDismiss()
    }, enabled = name.isNotBlank() && la != null && ln != null) { Text("Save") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
