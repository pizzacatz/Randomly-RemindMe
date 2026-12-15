package io.github.pizzacatz.randremind.sched

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import io.github.pizzacatz.randremind.data.*
import java.util.concurrent.Executors

/** All scheduling work runs on this one thread, so nothing races and the UI never waits on it. */
private val worker = Executors.newSingleThreadExecutor()

fun Engine.launch(work: Engine.() -> Unit) = worker.execute {
    try { work() } catch (e: Exception) { Log.e("Engine", "Background work failed", e) }
}

/** Keep the broadcast, and the CPU, alive until [work] is done. */
private fun BroadcastReceiver.background(context: Context, work: Engine.() -> Unit) {
    val pending = goAsync()
    val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "randremind:work")
    runCatching { lock.acquire(30_000) }
    Engine.launch { try { work() } finally { runCatching { lock.release() }; pending.finish() } }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = background(context) { onAlarm() }
}

class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = background(context) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Geo.sync(context.applicationContext, force = true)
        }
        // Plans are stored as wall-clock times, so a clock or zone change only needs the alarm moved.
        onAlarm()
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        val action = NotifAction.entries.find { it.name == intent.getStringExtra("action") } ?: return
        background(context) { answer(id, action) }
    }
}

/** Notification taps must start from an activity: Android blocks opening one from a broadcast. */
class ClickActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("id")
        val d = Store.now
        val r = d.reminder(id)
        if (r != null) {
            val s = d.stateOf(r.id)
            Engine.launch { answer(r.id, d.settings.clickAction) }
            Outgoing.send(this, r, r.onClick, s.message)
            val link = s.link?.takeIf { r.rssOpensLink }
            runCatching {
                if (link != null) startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                else if (d.settings.clickOpensApp) startActivity(Engine.openAppIntent(this, r.id))
            }.onFailure { Log.w("Click", "Nothing can open this", it) }
        }
        finish()
    }
}

/** Lets automation apps trigger or gate a reminder. The reminder must opt in. Extra "reminder" = its ID or exact title. */
class PluginReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra("reminder") ?: return
        val what = intent.action?.substringAfterLast('.') ?: return
        background(context) {
            Store.now.reminders.filter { it.id == key || it.title == key }.forEach { r ->
                when (what) {
                    "TRIGGER" -> if (r.pluginTrigger && r.enabled && allowed(Store.now, r)) fire(r, again = false)
                    "ALLOW" -> if (r.pluginCriteria) Store.updateState(r.id) { it.copy(pluginAllowed = true) }
                    "DISALLOW" -> if (r.pluginCriteria) Store.updateState(r.id) { it.copy(pluginAllowed = false) }
                }
            }
            refresh()
        }
    }
}

object Outgoing {
    fun send(c: Context, r: Reminder, o: OutIntent, message: String) {
        if (!o.enabled) return
        val i = Intent()
        if (o.action.isNotBlank()) i.action = o.action.trim()
        if (o.data.isNotBlank()) i.data = Uri.parse(o.data.trim())
        if (o.pkg.isNotBlank() && o.cls.isNotBlank()) i.setClassName(o.pkg.trim(), o.cls.trim()) else if (o.pkg.isNotBlank()) i.setPackage(o.pkg.trim())
        i.putExtra("reminder", r.id).putExtra("title", r.title).putExtra("message", message)
        o.extras.lines().forEach { l -> if ('=' in l) i.putExtra(l.substringBefore('=').trim(), l.substringAfter('=').trim()) }
        runCatching {
            when (o.target) {
                IntentTarget.BROADCAST -> c.sendBroadcast(i)
                IntentTarget.ACTIVITY -> c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                IntentTarget.SERVICE -> c.startService(i)
            }
        }.onFailure { Log.w("Outgoing", "Could not send intent", it) }
    }
}
