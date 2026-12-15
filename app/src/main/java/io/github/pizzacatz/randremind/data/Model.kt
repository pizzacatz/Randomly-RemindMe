package io.github.pizzacatz.randremind.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

open class IsoSerializer<T>(name: String, private val parse: (String) -> T) : KSerializer<T> {
    override val descriptor = PrimitiveSerialDescriptor(name, PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): T = parse(decoder.decodeString())
}
object DateSer : IsoSerializer<LocalDate>("Date", LocalDate::parse)
object TimeSer : IsoSerializer<LocalTime>("Time", LocalTime::parse)
object DateTimeSer : IsoSerializer<LocalDateTime>("DateTime", LocalDateTime::parse)

typealias Date = @Serializable(DateSer::class) LocalDate
typealias Time = @Serializable(TimeSer::class) LocalTime
typealias DateTime = @Serializable(DateTimeSer::class) LocalDateTime

enum class MessageSource(val label: String) { LIST("List"), RSS("RSS feed") }
enum class FilterType(val label: String) { NORMAL("Repeating days"), DATES("Specific dates") }
enum class RepeatUnit(val one: String, val many: String) { DAY("day", "days"), WEEK("week", "weeks"), MONTH("month", "months"), YEAR("year", "years") }
enum class TriggerMode(val label: String, val help: String) {
    RANDOM("Random", "Any moment in your hours. You will not see it coming."),
    LESS_RANDOM("Loose", "Roughly even gaps, give or take"),
    EVEN("Even", "Equal gaps between your hours"),
    SPECIFIC("Set times", "Exactly at the times you pick"),
    INTERVAL("Interval", "Again and again after a fixed gap"),
}
enum class Period(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month") }
enum class Priority(val label: String) { MIN("Minimum"), LOW("Low"), DEFAULT("Default"), HIGH("High"), MAX("Maximum") }
enum class Category(val label: String, val value: String) {
    REMINDER("Reminder", "reminder"), ALARM("Alarm", "alarm"), EVENT("Event", "event"), MESSAGE("Message", "msg"),
    SOCIAL("Social", "social"), RECOMMENDATION("Recommendation", "recommendation"), STATUS("Status", "status"),
}
enum class LedPattern(val label: String, val on: Int, val off: Int) {
    SHORT_SHORT("Short on, short off", 250, 250), SHORT_MEDIUM("Short on, medium off", 250, 1000), SHORT_LONG("Short on, long off", 250, 3000),
    MEDIUM_MEDIUM("Medium on, medium off", 1000, 1000), MEDIUM_LONG("Medium on, long off", 1000, 3000), LONG_LONG("Long on, long off", 3000, 3000),
}
enum class IntentTarget(val label: String) { BROADCAST("Broadcast"), ACTIVITY("Activity"), SERVICE("Service") }
enum class RssOrder(val label: String) { NEWEST("Newest item"), RANDOM("Random item") }

val WEEKS_OF_MONTH = listOf("First", "Second", "Third", "Fourth", "Fifth", "Last")
val SNOOZE_MINUTES = listOf(0, 1, 2, 3, 4, 5, 10, 15, 20, 25, 30, 60)

/**
 * Built-in vibrate patterns: off/on/off/on milliseconds. Custom ones are stored in [AppData].
 * All but Default are exactly those of the original app, so do not adjust them.
 */
val VIBRATIONS: List<Pair<String, List<Long>>> = listOf(
    "Off" to emptyList(),
    // Notifications leave this one to the phone; these steps are Android's usual pattern, for trying it out.
    "Default" to listOf(0, 350, 250, 350),
    "Short" to listOf(50, 200, 100, 200),
    "Medium" to listOf(50, 500, 350, 500),
    "Long" to listOf(50, 1200, 800, 1200),
    "Pattern 1" to listOf(0, 250, 200, 250, 150, 150, 75, 150, 75, 150),
    "Pattern 2" to listOf(0, 150, 50, 75, 50, 75, 50, 150, 50, 75, 50, 75, 50, 300),
    "Pattern 3" to listOf(0, 200, 50, 175, 50, 150, 50, 125, 50, 100, 50, 75, 50, 50, 50, 75, 50, 100, 50, 125, 50, 150, 50, 157, 50, 200),
    "Pattern 4" to listOf(0, 50, 100, 50, 100, 50, 100, 400, 100, 300, 100, 350, 50, 200, 100, 100, 50, 600),
    "Pattern 5" to listOf(0, 500, 110, 500, 110, 450, 110, 200, 110, 170, 40, 450, 110, 200, 110, 170, 40, 500),
    "Pattern 6" to listOf(0, 100, 200, 100, 100, 100, 100, 100, 200, 100, 500, 100, 225, 100),
)

@Serializable data class Sound(val uri: String, val name: String)
@Serializable data class VibratePattern(val id: String = UUID.randomUUID().toString(), val name: String, val timings: List<Long>)
@Serializable data class CustomIcon(val id: String, val name: String)
@Serializable data class Place(
    val id: String = UUID.randomUUID().toString(), val name: String, val lat: Double, val lng: Double,
    val radius: Int = 150, val lingerMinutes: Int = 0,
)
@Serializable data class Watch(val lat: Double, val lng: Double, val radius: Int, val since: Long)
@Serializable data class OutIntent(
    val enabled: Boolean = false, val target: IntentTarget = IntentTarget.BROADCAST, val action: String = "",
    val pkg: String = "", val cls: String = "", val data: String = "", val extras: String = "",
)

@Serializable
data class Reminder(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val enabled: Boolean = true,
    val note: String = "",
    val image: String? = null,
    val showImage: Boolean = false,
    // Messages
    val messageSource: MessageSource = MessageSource.LIST,
    val messages: List<String> = emptyList(),
    val messagesInOrder: Boolean = false,
    val rssUrl: String = "",
    val rssOrder: RssOrder = RssOrder.NEWEST,
    val rssOpensLink: Boolean = false,
    // Which days
    val filter: FilterType = FilterType.NORMAL,
    val startDate: Date = LocalDate.now(),
    val endDate: Date? = null,
    val daysOfWeek: Set<Int> = (1..7).toSet(), // ISO: 1 = Monday
    val daysOfMonth: Set<Int> = (1..31).toSet(),
    val weeksOfMonth: Set<Int> = emptySet(), // indexes into WEEKS_OF_MONTH; empty = every week
    val months: Set<Int> = (1..12).toSet(),
    val repeatCount: Int = 1,
    val repeatUnit: RepeatUnit = RepeatUnit.DAY,
    val dates: List<Date> = emptyList(),
    // When in the day
    val mode: TriggerMode = TriggerMode.RANDOM,
    val startTime: Time = LocalTime.of(9, 0),
    val endTime: Time = LocalTime.of(20, 0),
    val count: Int = 10,
    val period: Period = Period.DAY,
    val times: List<Time> = emptyList(),
    val intervalMinutes: Int = 30,
    // Location rules (place ids)
    val allowAny: Set<String> = emptySet(),
    val allowAll: Set<String> = emptySet(),
    val disallowAny: Set<String> = emptySet(),
    val disallowAll: Set<String> = emptySet(),
    val triggerAny: Set<String> = emptySet(),
    val triggerAll: Set<String> = emptySet(),
    // Notification
    val sounds: List<Sound> = emptyList(),
    val soundsInOrder: Boolean = false,
    val speakTime: Boolean = false,
    val speakTitle: Boolean = false,
    val speakMessage: Boolean = false,
    val vibrate: String = "Short", // built-in name or custom pattern id
    val led: Boolean = true,
    val ledColor: Int = 0xFF0000FF.toInt(),
    val ledPattern: LedPattern = LedPattern.MEDIUM_LONG,
    val icon: Int = 1, // notif_N
    val customIcon: String? = null,
    val accent: Int = 0xFF1565C0.toInt(),
    val priority: Priority = Priority.DEFAULT,
    val category: Category = Category.REMINDER,
    // Snooze, in minutes; 0 = off
    val snooze: Int = 0,
    val autoSnooze: Int = 0,
    // Automation
    val onTrigger: OutIntent = OutIntent(),
    val onClick: OutIntent = OutIntent(),
    val pluginCriteria: Boolean = false,
    val pluginTrigger: Boolean = false,
    val showAdvanced: Boolean = false,
) {
    val name get() = title.ifBlank { "Untitled reminder" }
    val usesPlaces get() = allowAny + allowAll + disallowAny + disallowAll + triggerAny + triggerAll
}

/** Changes on its own as reminders fire; kept apart from the user's configuration. */
@Serializable
data class RunState(
    val plan: List<DateTime> = emptyList(),
    val plannedThrough: Date? = null,
    val message: String = "",
    val link: String? = null,
    val messageIndex: Int = -1,
    val soundIndex: Int = -1,
    /** Time of the notification currently waiting for an answer. */
    val activeSince: Long? = null,
    val snoozeAt: Long? = null,
    val autoSnoozeAt: Long? = null,
    val pluginAllowed: Boolean = true,
    val triggerAllMet: Boolean = false,
    val unseen: Int = 0,
)

enum class ThemeMode(val label: String) { SYSTEM("Follow system"), LIGHT("Light"), DARK("Dark") }
enum class NotifAction(val label: String) { COMPLETE("Mark done"), DISMISS("Skip it"), SNOOZE("Snooze"), NOTHING("Just close it") }
enum class Stream(val label: String) { NOTIFICATION("Notification"), ALARM("Alarm"), MEDIA("Media") }

@Serializable
data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val primary: Int = 0xFF1565C0.toInt(),
    val accent: Int = 0xFF00C853.toInt(),
    val firstDay: Int = 0, // 0 = locale, else ISO day
    val clickAction: NotifAction = NotifAction.COMPLETE,
    val clickOpensApp: Boolean = true,
    val swipeAction: NotifAction = NotifAction.DISMISS,
    val ongoing: Boolean = false,
    val soundStream: Stream = Stream.NOTIFICATION,
    val speechStream: Stream = Stream.NOTIFICATION,
    val randomPct: Int = 100,
    val lessRandomPct: Int = 30,
    val evenPct: Int = 0,
    /** Open every section of the editor. */
    val alwaysAdvanced: Boolean = false,
    /** Do not reveal when random reminders will come. */
    val hideRandomTimes: Boolean = false,
    val autoUpdateCheck: Boolean = true,
    val lastUpdateCheck: Long = 0,
)

@Serializable
data class AppData(
    val reminders: List<Reminder> = emptyList(),
    val defaults: Reminder = Reminder(id = "default"),
    val state: Map<String, RunState> = emptyMap(),
    val places: List<Place> = emptyList(),
    val inside: Set<String> = emptySet(),
    val enteredAt: Map<String, Long> = emptyMap(),
    /** Places registered with the system, and since when. */
    val watched: Map<String, Watch> = emptyMap(),
    val patterns: List<VibratePattern> = emptyList(),
    val icons: List<CustomIcon> = emptyList(),
    val settings: Settings = Settings(),
) {
    fun reminder(id: String?) = reminders.find { it.id == id }
    fun stateOf(id: String) = state[id] ?: RunState()
    fun vibration(r: Reminder): List<Long> =
        patterns.find { it.id == r.vibrate }?.timings ?: VIBRATIONS.find { it.first == r.vibrate }?.second ?: TUNES.find { it.name == r.vibrate }?.timings ?: emptyList()
    fun vibrationName(r: Reminder) = patterns.find { it.id == r.vibrate }?.name ?: r.vibrate.takeIf { v -> VIBRATIONS.any { it.first == v } || TUNES.any { it.name == v } } ?: "Off"
}

enum class LogType(val label: String) { SHOWN("Shown"), COMPLETED("Done"), SHOWN_AGAIN("Shown again"), SNOOZED("Snoozed"), DISMISSED("Skipped") }
@Serializable data class LogEntry(val at: Long, val type: LogType)
