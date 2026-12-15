package io.github.pizzacatz.randremind.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as Sys
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.pizzacatz.randremind.BuildConfig
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.sched.*
import java.time.format.TextStyle

@Composable
fun SettingsTab(vm: MainModel, d: AppData, bar: @Composable () -> Unit) {
    val c = LocalContext.current
    val s = d.settings
    var dialog by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val close = { dialog = null }
    fun set(f: (Settings) -> Settings) { Store.updateSettings(f) }
    fun timing(f: (Settings) -> Settings) { Engine.launch { Store.updateSettings(f); replanAll() } }
    @Composable fun <T> choice(title: String, options: List<T>, v: T, label: (T) -> String, help: (T) -> String? = { null }, change: (T) -> Unit) = Item(title, label(v)) { dialog = { ChoiceDialog(title, options, v, label, help, close, change) } }
    Page("Settings", bottomBar = bar) { pad ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(pad).padding(bottom = 24.dp)) {
            Section("Reminders")
            Group {
                Item("New reminders start with", "Hours, sound, snooze and more", Icons.Outlined.Tune) { vm.edit(d.defaults) }
                Item("Vibration, icons and places", "Make your own", Icons.Outlined.Palette) { vm.go(Screen.Library(0)) }
                Item("Back up and restore", "Also from the original app", Icons.Outlined.ImportExport) { vm.go(Screen.Backup) }
            }
            Section("Look")
            Group {
                choice("Theme", ThemeMode.entries, s.theme, { it.label }) { v -> set { it.copy(theme = v) } }
                if (Build.VERSION.SDK_INT >= 31) Toggle("Colors from wallpaper", s.dynamicColor) { v -> set { it.copy(dynamicColor = v) } }
                if (!s.dynamicColor || Build.VERSION.SDK_INT < 31) {
                    Item("Main color", colorName(s.primary), trailing = { ColorDot(s.primary) }) { dialog = { ColorDialog("Main color", s.primary, close) { v -> set { it.copy(primary = v) } } } }
                    Item("Accent color", colorName(s.accent), trailing = { ColorDot(s.accent) }) { dialog = { ColorDialog("Accent color", s.accent, close) { v -> set { it.copy(accent = v) } } } }
                }
                Toggle("Open every section when editing", s.alwaysAdvanced) { v -> set { it.copy(alwaysAdvanced = v) } }
            }
            Section("Notifications")
            Group {
                choice("When I tap one", NotifAction.entries, s.clickAction, { it.label }) { v -> set { it.copy(clickAction = v) } }
                Toggle("Tapping also opens the app", s.clickOpensApp) { v -> set { it.copy(clickOpensApp = v) } }
                choice("When I swipe one away", NotifAction.entries, s.swipeAction, { it.label }) { v -> set { it.copy(swipeAction = v) } }
                Toggle("Make them harder to swipe away", s.ongoing, "They may then not reach a watch") { v -> set { it.copy(ongoing = v) } }
                val streams: (Stream) -> String? = { when (it) { Stream.NOTIFICATION -> "Follows the notification volume"; Stream.ALARM -> "Can be heard when the phone is on silent"; Stream.MEDIA -> "Follows the media volume" } }
                choice("Play sounds as", Stream.entries, s.soundStream, { it.label }, streams) { v -> set { it.copy(soundStream = v) } }
                choice("Speak as", Stream.entries, s.speechStream, { it.label }, streams) { v -> set { it.copy(speechStream = v) } }
                Item("Android notification settings", trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null) }) { c.startActivity(Intent(Sys.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Sys.EXTRA_APP_PACKAGE, c.packageName)) }
            }
            Section("Timing")
            Group {
                Toggle("Keep random times secret", s.hideRandomTimes, "Show only the day, so each one is a surprise") { v -> set { it.copy(hideRandomTimes = v) }; Engine.launch { refresh() } }
                val pct = (0..100 step 10).toList()
                val help: (Int) -> String? = { when (it) { 0 -> "Equal gaps"; 100 -> "Anywhere within its share of the day"; else -> null } }
                choice("How random “Random” is", pct, s.randomPct, { "$it%" }, help) { v -> timing { it.copy(randomPct = v) } }
                choice("How random “Loose” is", pct, s.lessRandomPct, { "$it%" }, help) { v -> timing { it.copy(lessRandomPct = v) } }
                choice("How random “Even” is", pct, s.evenPct, { "$it%" }, help) { v -> timing { it.copy(evenPct = v) } }
                choice("Week starts on", (0..7).toList(), s.firstDay, { if (it == 0) "Same as the phone" else Fmt.weekday(it, TextStyle.FULL) }) { v -> timing { it.copy(firstDay = v) } }
            }
            Section("App")
            Group {
                Item("Check for updates", vm.updateStatus.ifEmpty { "You have version ${BuildConfig.VERSION_NAME}" }, Icons.Outlined.SystemUpdate) { vm.check() }
                Toggle("Look for updates by itself", s.autoUpdateCheck) { v -> set { it.copy(autoUpdateCheck = v) } }
                Item("About", "Credits, releases, report a problem", Icons.Outlined.Info) { vm.go(Screen.About) }
            }
        }
    }
    dialog?.invoke()
}

@Composable
fun AboutScreen(vm: MainModel, d: AppData) {
    val c = LocalContext.current
    fun web(u: String) { runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }.onFailure { vm.say("No browser found") } }
    val repo = "https://github.com/${BuildConfig.UPDATE_REPO}"
    Page("About", vm::back) { pad ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(pad).padding(top = 8.dp, bottom = 24.dp)) {
            Group {
                Item("Version ${BuildConfig.VERSION_NAME}", "See what changed in each release") { web("$repo/releases") }
                Item("Report a problem", "Opens GitHub") { web("$repo/issues") }
                Item("Source code", "Apache License 2.0") { web(repo) }
            }
            Section("Credits")
            Group {
                Item("James Morris Studios", "Created the original Randomly RemindMe") { web("https://github.com/jamesmorrisstudios/Randomly-RemindMe") }
                Item("Chad Brewer", "Logo")
                Item("Google", "Material icons")
            }
        }
    }
}
