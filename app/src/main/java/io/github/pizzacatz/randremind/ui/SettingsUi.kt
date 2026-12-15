package io.github.pizzacatz.randremind.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as Sys
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.pizzacatz.randremind.BuildConfig
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.sched.*

@Composable
fun SettingsScreen(vm: MainModel, d: AppData) {
    val c = LocalContext.current
    val s = d.settings
    var dialog by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val close = { dialog = null }
    fun set(f: (Settings) -> Settings) { Store.updateSettings(f) }
    @Composable fun <T> choice(title: String, options: List<T>, v: T, label: (T) -> String, change: (T) -> Unit) = Item(title, label(v)) { dialog = { ChoiceDialog(title, options, v, label, onDismiss = close, onPick = change) } }
    Page("Settings", vm::back) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            Section("General")
            Toggle("Always show advanced options", s.alwaysAdvanced, "Turn off to choose per reminder") { v -> set { it.copy(alwaysAdvanced = v) } }
            choice("First day of the week", (0..7).toList(), s.firstDay, { if (it == 0) "Automatic" else Fmt.weekday(it, java.time.format.TextStyle.FULL) }) { v -> set { it.copy(firstDay = v) }; Engine.launch { replanAll() } }
            Section("Theme")
            choice("App theme", ThemeMode.entries, s.theme, { it.label }) { v -> set { it.copy(theme = v) } }
            if (Build.VERSION.SDK_INT >= 31) Toggle("Use wallpaper colors", s.dynamicColor) { v -> set { it.copy(dynamicColor = v) } }
            if (!s.dynamicColor || Build.VERSION.SDK_INT < 31) {
                Item("Primary color", colorName(s.primary), trailing = { ColorDot(s.primary) }) { dialog = { ColorDialog("Primary color", s.primary, close) { v -> set { it.copy(primary = v) } } } }
                Item("Accent color", colorName(s.accent), trailing = { ColorDot(s.accent) }) { dialog = { ColorDialog("Accent color", s.accent, close) { v -> set { it.copy(accent = v) } } } }
            }
            Section("Notification")
            choice("Click action", NotifAction.entries, s.clickAction, { it.label }) { v -> set { it.copy(clickAction = v) } }
            Toggle("Click opens app", s.clickOpensApp) { v -> set { it.copy(clickOpensApp = v) } }
            choice("Swipe action", NotifAction.entries, s.swipeAction, { it.label }) { v -> set { it.copy(swipeAction = v) } }
            Toggle("Ongoing notification", s.ongoing, "Ongoing notifications are not shown on most watches") { v -> set { it.copy(ongoing = v) } }
            choice("Sound plays as", Stream.entries, s.soundStream, { it.label }) { v -> set { it.copy(soundStream = v) } }
            choice("Speech plays as", Stream.entries, s.speechStream, { it.label }) { v -> set { it.copy(speechStream = v) } }
            Item("System notification settings") { c.startActivity(Intent(Sys.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Sys.EXTRA_APP_PACKAGE, c.packageName)) }
            Section("Randomness")
            val pct = (0..100 step 10).toList()
            choice("Random", pct, s.randomPct, { "$it%" }) { v -> set { it.copy(randomPct = v) }; Engine.launch { replanAll() } }
            choice("Less random", pct, s.lessRandomPct, { "$it%" }) { v -> set { it.copy(lessRandomPct = v) }; Engine.launch { replanAll() } }
            choice("Even", pct, s.evenPct, { "$it%" }) { v -> set { it.copy(evenPct = v) }; Engine.launch { replanAll() } }
            Section("Updates")
            Toggle("Check for updates automatically", s.autoUpdateCheck) { v -> set { it.copy(autoUpdateCheck = v) } }
            Spacer(Modifier.height(32.dp))
        }
    }
    dialog?.invoke()
}

@Composable
fun HelpScreen(vm: MainModel, d: AppData) {
    val c = LocalContext.current
    fun web(u: String) { runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } }
    val repo = "https://github.com/${BuildConfig.UPDATE_REPO}"
    Page("Help & updates", vm::back) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            Section("Version ${BuildConfig.VERSION_NAME}")
            Item("Check for updates", vm.updateStatus.ifEmpty { "Installs directly from GitHub" }) { vm.check() }
            Item("All releases") { web("$repo/releases") }
            Item("Report a problem") { web("$repo/issues") }
            Section("About")
            Item("Original app by James Morris Studios", "Randomly RemindMe, Apache License 2.0") { web("https://github.com/jamesmorrisstudios/Randomly-RemindMe") }
            Item("Logo by Chad Brewer", "Apache License 2.0") { web("https://www.apache.org/licenses/LICENSE-2.0") }
        }
    }
}
