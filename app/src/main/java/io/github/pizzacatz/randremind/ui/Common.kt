@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.pizzacatz.randremind.ui

import android.text.format.DateFormat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@Composable
fun Page(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, fab: @Composable () -> Unit = {}, snackbar: SnackbarHostState? = null, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(title) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }, actions = actions) },
        floatingActionButton = fab, snackbarHost = { snackbar?.let { SnackbarHost(it) } }, content = content,
    )
}

@Composable
fun Section(title: String) = Text(title, Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)

@Composable
fun Item(title: String, value: String? = null, trailing: @Composable (() -> Unit)? = null, enabled: Boolean = true, onClick: () -> Unit) = ListItem(
    headlineContent = { Text(title) }, supportingContent = value?.let { { Text(it) } }, trailingContent = trailing,
    modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
)

@Composable
fun Toggle(title: String, value: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) = ListItem(
    headlineContent = { Text(title) }, supportingContent = detail?.let { { Text(it) } }, trailingContent = { Switch(value, null) },
    modifier = Modifier.selectableToggle(value, onChange),
)

fun Modifier.selectableToggle(value: Boolean, onChange: (Boolean) -> Unit) =
    this.then(Modifier.toggleableRow(value, onChange))

private fun Modifier.toggleableRow(value: Boolean, onChange: (Boolean) -> Unit) =
    toggleable(value = value, role = Role.Switch, onValueChange = onChange)

@Composable
fun Confirm(title: String, text: String, yes: String, onDismiss: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton({ onDismiss(); onYes() }) { Text(yes) } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
)

/** Pick one. */
@Composable
fun <T> ChoiceDialog(title: String, options: List<T>, selected: T, label: (T) -> String, help: (T) -> String? = { null }, onDismiss: () -> Unit, onPick: (T) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text(title) }, confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
    text = {
        LazyColumn {
            items(options.size) { i ->
                val o = options[i]
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).selectable(o == selected, role = Role.RadioButton) { onPick(o); onDismiss() }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(o == selected, null)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(label(o), style = MaterialTheme.typography.bodyLarge)
                        help(o)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    },
)

/** Pick any number. */
@Composable
fun <T> MultiDialog(title: String, options: List<T>, selected: Set<T>, label: (T) -> String, allowNone: Boolean = true, onDismiss: () -> Unit, onDone: (Set<T>) -> Unit) {
    var sel by remember { mutableStateOf(selected) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        confirmButton = { TextButton({ onDone(sel); onDismiss() }, enabled = allowNone || sel.isNotEmpty()) { Text("OK") } },
        dismissButton = { TextButton({ sel = if (sel.size == options.size) emptySet() else options.toSet() }) { Text(if (sel.size == options.size) "Select none" else "Select all") } },
        text = {
            LazyColumn {
                items(options.size) { i ->
                    val o = options[i]
                    Row(Modifier.fillMaxWidth().toggleable(o in sel, role = Role.Checkbox) { sel = if (it) sel + o else sel - o }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(o in sel, null); Text(label(o), Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
    )
}

@Composable
fun TextDialog(title: String, value: String, label: String = "", number: Boolean = false, valid: (String) -> Boolean = { true }, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var t by remember { mutableStateOf(value) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), label = { if (label.isNotEmpty()) Text(label) }, isError = !valid(t), keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text)) },
        confirmButton = { TextButton({ onDone(t.trim()); onDismiss() }, enabled = valid(t)) { Text("OK") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun TimeDialog(value: LocalTime, onDismiss: () -> Unit, onDone: (LocalTime) -> Unit) {
    val st = rememberTimePickerState(value.hour, value.minute, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(onDismissRequest = onDismiss, text = { Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), Alignment.Center) { TimePicker(st) } },
        confirmButton = { TextButton({ onDone(LocalTime.of(st.hour, st.minute)); onDismiss() }) { Text("OK") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
fun DateDialog(value: LocalDate, onDismiss: () -> Unit, onDone: (LocalDate) -> Unit) {
    val st = rememberDatePickerState(value.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
    DatePickerDialog(onDismiss, confirmButton = {
        TextButton({ st.selectedDateMillis?.let { onDone(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; onDismiss() }) { Text("OK") }
    }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } }) { DatePicker(st) }
}

@Composable
fun ColorDot(c: Int, size: Int = 28) = Box(Modifier.size(size.dp).clip(CircleShape).background(Color(c)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))

@Composable
fun ColorDialog(title: String, value: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    var hex by remember { mutableStateOf("%06X".format(value and 0xFFFFFF)) }
    val custom = hex.removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column {
                LazyVerticalGrid(GridCells.Adaptive(48.dp), Modifier.heightIn(max = 260.dp)) {
                    items(PALETTE) { (name, c) ->
                        Box(Modifier.size(48.dp).clickable { onPick(c); onDismiss() }.semantics { contentDescription = name }, Alignment.Center) {
                            ColorDot(c, 36)
                            if (c == value) Icon(Icons.Default.Check, "Selected", tint = if (Color(c).luminance() > .4f) Color.Black else Color.White)
                        }
                    }
                }
                OutlinedTextField(hex, { hex = it.take(7) }, Modifier.padding(top = 12.dp), label = { Text("Hex color") }, singleLine = true, isError = custom == null, leadingIcon = { custom?.let { ColorDot(it) } })
            }
        },
        confirmButton = { TextButton({ onPick(custom!!); onDismiss() }, enabled = custom != null) { Text("Use hex") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
