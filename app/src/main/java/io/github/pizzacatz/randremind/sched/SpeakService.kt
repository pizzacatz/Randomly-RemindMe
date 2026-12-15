package io.github.pizzacatz.randremind.sched

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.format.DateFormat
import android.util.Log
import io.github.pizzacatz.randremind.R
import io.github.pizzacatz.randremind.data.Reminder
import io.github.pizzacatz.randremind.data.Store
import java.util.Date

/** Reads a reminder aloud, then stops. A short foreground service so Android lets it finish. */
class SpeakService : Service() {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val waiting = ArrayDeque<String>()
    private var speaking = 0

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("speech", "Reading aloud", NotificationManager.IMPORTANCE_MIN))
        val n = Notification.Builder(this, "speech").setSmallIcon(R.drawable.notif_1).setContentTitle("Reading reminder aloud").build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE) else startForeground(2, n)
        val text = intent?.getStringExtra("text")
        if (text.isNullOrBlank()) { if (speaking == 0 && waiting.isEmpty()) stopSelf(); return START_NOT_STICKY }
        waiting += text
        if (tts == null) tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) { ready = true; flush() } else { Log.w("Speak", "No speech engine"); stopSelf() }
        } else if (ready) flush()
        return START_NOT_STICKY
    }

    private fun flush() {
        val t = tts ?: return
        t.setAudioAttributes(Store.now.settings.speechStream.attributes())
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = finished()
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = finished()
        })
        while (waiting.isNotEmpty()) {
            speaking++
            if (t.speak(waiting.removeFirst(), TextToSpeech.QUEUE_ADD, null, "u$speaking") != TextToSpeech.SUCCESS) finished()
        }
    }

    private fun finished() { mainExecutor.execute { if (--speaking <= 0 && waiting.isEmpty()) stopSelf() } }

    override fun onTimeout(startId: Int) = stopSelf()
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }

    companion object {
        fun speak(c: Context, r: Reminder, message: String) {
            val text = listOfNotNull(
                DateFormat.getTimeFormat(c).format(Date()).takeIf { r.speakTime }, r.title.takeIf { r.speakTitle }, message.takeIf { r.speakMessage },
            ).filter { it.isNotBlank() }.joinToString(". ")
            if (text.isBlank()) return
            runCatching { c.startForegroundService(Intent(c, SpeakService::class.java).putExtra("text", text)) }
                .onFailure { Log.w("Speak", "Not allowed to speak from the background now", it) }
        }
    }
}
