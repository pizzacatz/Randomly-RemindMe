package io.github.pizzacatz.randremind.sched

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.net.Uri
import io.github.pizzacatz.randremind.R
import io.github.pizzacatz.randremind.data.*

fun Stream.attributes(): AudioAttributes = AudioAttributes.Builder().setUsage(
    when (this) {
        Stream.NOTIFICATION -> AudioAttributes.USAGE_NOTIFICATION
        Stream.ALARM -> AudioAttributes.USAGE_ALARM
        Stream.MEDIA -> AudioAttributes.USAGE_MEDIA
    }
).build()

@SuppressLint("DiscouragedApi")
fun iconRes(c: Context, index: Int): Int =
    c.resources.getIdentifier("notif_$index", "drawable", c.packageName).takeIf { it != 0 } ?: R.drawable.notif_1

/**
 * Android ties sound, vibration and light to a notification channel and freezes them once created. So every
 * reminder gets one channel per sound, named by a hash of those options; changing an option makes a new
 * channel and removes the old one.
 */
object Notifier {
    private const val PREVIEW = "preview"
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)
    private fun prefix(id: String) = "r:$id:"

    private fun channelId(d: AppData, r: Reminder, sound: Sound?) = prefix(r.id) +
        listOf(sound?.uri, d.vibration(r), r.led, r.ledColor, r.priority, d.settings.soundStream).hashCode().toUInt().toString(16)

    private fun channel(c: Context, d: AppData, r: Reminder, sound: Sound?): String {
        val sounds: List<Sound?> = r.sounds.ifEmpty { listOf(null) }
        val wanted = sounds.map { channelId(d, r, it) }.toSet()
        val existing = nm(c).notificationChannels.filter { it.id.startsWith(prefix(r.id)) }
        existing.filter { it.id !in wanted }.forEach { nm(c).deleteNotificationChannel(it.id) }
        val id = channelId(d, r, sound)
        val importance = when (r.priority) {
            Priority.MIN -> NotificationManager.IMPORTANCE_MIN
            Priority.LOW -> NotificationManager.IMPORTANCE_LOW
            Priority.DEFAULT -> NotificationManager.IMPORTANCE_DEFAULT
            Priority.HIGH, Priority.MAX -> NotificationManager.IMPORTANCE_HIGH
        }
        nm(c).createNotificationChannel(NotificationChannel(id, r.name + (sound?.let { " · ${it.name}" } ?: ""), importance).apply {
            setSound(sound?.let { Uri.parse(it.uri) }, if (sound == null) null else d.settings.soundStream.attributes())
            val v = d.vibration(r)
            enableVibration(v.isNotEmpty())
            if (v.isNotEmpty() && r.vibrate != "Default") vibrationPattern = v.toLongArray()
            enableLights(r.led)
            lightColor = r.ledColor
            setShowBadge(true)
        })
        return id
    }

    fun deleteChannels(c: Context, id: String) =
        nm(c).notificationChannels.filter { it.id.startsWith(prefix(id)) }.forEach { nm(c).deleteNotificationChannel(it.id) }

    private fun action(c: Context, id: String, a: NotifAction, tag: String): PendingIntent {
        val i = Intent(c, ActionReceiver::class.java).setAction(tag).setData(Uri.parse("reminder:$id")).putExtra("id", id).putExtra("action", a.name)
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun show(c: Context, d: AppData, r: Reminder, s: RunState, preview: Boolean = false) {
        val sound = r.sounds.getOrNull(s.soundIndex.coerceAtLeast(0))
        val accent = r.accent
        val small = r.customIcon?.let { Store.iconFile(it) }?.takeIf { it.exists() }
            ?.let { BitmapFactory.decodeFile(it.path) }?.let { Icon.createWithBitmap(it) } ?: Icon.createWithResource(c, iconRes(c, r.icon))
        val b = Notification.Builder(c, channel(c, d, r, sound))
            .setSmallIcon(small).setColor(accent)
            .setContentTitle(r.name).setContentText(s.message)
            .setCategory(r.category.value).setNumber(s.unseen)
            .setWhen(s.activeSince ?: System.currentTimeMillis()).setShowWhen(true)
            .setStyle(Notification.BigTextStyle().bigText(s.message))
        if (r.showImage) r.image?.let { BitmapFactory.decodeFile(Store.imageFile(it).path) }?.let {
            b.setLargeIcon(it).setStyle(Notification.BigPictureStyle().bigPicture(it).bigLargeIcon(null as Icon?).setSummaryText(s.message))
        }
        if (preview) {
            b.setAutoCancel(true).setSubText("Test")
            nm(c).notify(PREVIEW, 0, b.build())
            return
        }
        val set = d.settings
        b.setOngoing(set.ongoing).setDeleteIntent(action(c, r.id, set.swipeAction, "swipe"))
        val opensSomething = set.clickOpensApp || (r.rssOpensLink && s.link != null) || r.onClick.enabled
        b.setContentIntent(
            if (!opensSomething) action(c, r.id, set.clickAction, "click")
            else PendingIntent.getActivity(c, 0, Intent(c, ClickActivity::class.java).setData(Uri.parse("reminder:${r.id}")).putExtra("id", r.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        )
        fun button(icon: Int, label: String, a: NotifAction) =
            b.addAction(Notification.Action.Builder(Icon.createWithResource(c, icon), label, action(c, r.id, a, "button-${a.name}")).build())
        button(R.drawable.ic_complete, "Done", NotifAction.COMPLETE)
        if (r.snooze > 0) button(R.drawable.ic_snooze, "Snooze ${r.snooze} min", NotifAction.SNOOZE)
        button(R.drawable.ic_dismiss, "Skip", NotifAction.DISMISS)
        nm(c).notify(r.id, 1, b.build())
    }

    fun cancel(c: Context, id: String) = nm(c).cancel(id, 1)
}
