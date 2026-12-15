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
import androidx.compose.material.icons.filled.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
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

val LocalSnack = staticCompositionLocalOf { SnackbarHostState() }

/** A screen. Content is held to a readable width on tablets and in landscape. */
@Composable
fun Page(title: String, onBack: (() -> Unit)? = null, close: Boolean = false, actions: @Composable RowScope.() -> Unit = {}, bottomBar: @Composable () -> Unit = {}, fab: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, actions = actions, scrollBehavior = scroll, navigationIcon = {
                if (onBack != null) IconButton(onBack) { if (close) Icon(Icons.Default.Close, "Close") else Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            })
        },
        bottomBar = bottomBar, floatingActionButton = fab, snackbarHost = { SnackbarHost(LocalSnack.current) },
    ) { pad -> Box(Modifier.fillMaxSize().imePadding(), Alignment.TopCenter) { Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) { content(pad) } } }
}

@Composable
fun Section(title: String) = Text(title, Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp).semantics { heading() }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)

/** A rounded block of related rows. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth().padding(horizontal = 16.dp), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainerLow) { Column(content = content) }

private val clear @Composable get() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
fun Item(title: String, value: String? = null, icon: ImageVector? = null, trailing: @Composable (() -> Unit)? = null, onClick: (() -> Unit)? = null) = ListItem(
    headlineContent = { Text(title) }, supportingContent = value?.let { { Text(it) } }, leadingContent = icon?.let { { Icon(it, null) } }, trailingContent = trailing, colors = clear,
    modifier = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick),
)

@Composable
fun Toggle(title: String, value: Boolean, detail: String? = null, icon: ImageVector? = null, onChange: (Boolean) -> Unit) = ListItem(
    headlineContent = { Text(title) }, supportingContent = detail?.let { { Text(it) } }, leadingContent = icon?.let { { Icon(it, null) } }, trailingContent = { Switch(value, null) }, colors = clear,
    modifier = Modifier.toggleable(value = value, role = Role.Switch, onValueChange = onChange),
)

@Composable
fun Check(label: String, on: Boolean, detail: String? = null, change: (Boolean) -> Unit) = ListItem(
    headlineContent = { Text(label) }, supportingContent = detail?.let { { Text(it) } }, leadingContent = { Checkbox(on, null) }, colors = clear,
    modifier = Modifier.toggleable(on, role = Role.Checkbox, onValueChange = change),
)

/** A group that shows a one-line summary until opened. */
@Composable
fun Fold(title: String, summary: String, icon: ImageVector, startOpen: Boolean, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(startOpen) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "arrow")
    Group(Modifier.padding(top = 12.dp)) {
        ListItem(
            headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
            supportingContent = if (open) null else ({ Text(summary, maxLines = 2, overflow = TextOverflow.Ellipsis) }),
            leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }, trailingContent = { Icon(Icons.Default.ExpandMore, null, Modifier.rotate(turn)) }, colors = clear,
            modifier = Modifier.clickable(onClickLabel = if (open) "Collapse" else "Expand", role = Role.Button) { open = !open }.semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
        )
        AnimatedVisibility(open) { Column(Modifier.padding(bottom = 8.dp), content = content) }
    }
}

@Composable
fun Notice(text: String, action: String, icon: ImageVector, onClick: () -> Unit) =
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null); Text(text, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)) { Text(action) }
        }
    }

/** Minus, number, plus. The number can be tapped to type. */
@Composable
fun Stepper(value: Int, range: IntRange, label: String, onChange: (Int) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton({ onChange(value - 1) }, enabled = value > range.first) { Icon(Icons.Default.Remove, "Fewer $label") }
        TextButton({ typing = true }, Modifier.widthIn(min = 56.dp)) { Text("$value", style = MaterialTheme.typography.titleLarge) }
        FilledTonalIconButton({ onChange(value + 1) }, enabled = value < range.last) { Icon(Icons.Default.Add, "More $label") }
    }
    if (typing) TextDialog(label.replaceFirstChar { it.uppercase() }, "$value", "${range.first} to ${range.last}", true, { it.toIntOrNull()?.let { n -> n in range } == true }, { typing = false }) { onChange(it.toInt()) }
}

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

fun Modifier.clickableRow(onClick: () -> Unit) = this.clickable(role = Role.Button, onClick = onClick)
