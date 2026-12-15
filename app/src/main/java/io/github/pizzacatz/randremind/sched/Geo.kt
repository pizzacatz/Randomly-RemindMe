package io.github.pizzacatz.randremind.sched

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.util.Log
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import io.github.pizzacatz.randremind.data.*

/**
 * Tracks which saved places the phone is inside, using Google's geofencing where
 * present and Android's own proximity alerts (slower: up to 30 minutes) elsewhere.
 */
object Geo {
    private const val SETTLE_MS = 120_000L

    fun hasPermission(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun hasBackground(c: Context) = hasPermission(c) &&
        (Build.VERSION.SDK_INT < 29 || c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED)

    private fun intent(c: Context, id: String) = PendingIntent.getBroadcast(
        c, 0, Intent(c, GeoReceiver::class.java).setData(Uri.parse("place:$id")),
        // Mutable because the system adds the entering/leaving flag; explicit, so it can only reach us.
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
    )

    @SuppressLint("MissingPermission")
    fun lastLocation(c: Context): Location? {
        if (!hasPermission(c)) return null
        val lm = c.getSystemService(LocationManager::class.java)
        return lm.allProviders.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    }

    private fun hasGoogle(c: Context) = GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(c) == ConnectionResult.SUCCESS

    @SuppressLint("MissingPermission")
    private fun watch(c: Context, p: Place) {
        if (hasGoogle(c)) {
            val fence = Geofence.Builder().setRequestId(p.id).setCircularRegion(p.lat, p.lng, p.radius.toFloat()).setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT).build()
            LocationServices.getGeofencingClient(c).addGeofences(
                GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER).addGeofence(fence).build(), intent(c, p.id),
            ).addOnFailureListener { e ->
                // For example "location is off". Forget it, so the next sync tries again.
                Log.w("Geo", "Could not watch a place", e)
                Engine.launch { Store.update { it.copy(watched = it.watched - p.id) } }
            }
        } else c.getSystemService(LocationManager::class.java).addProximityAlert(p.lat, p.lng, p.radius.toFloat(), -1, intent(c, p.id))
    }

    private fun unwatch(c: Context, id: String) {
        if (hasGoogle(c)) LocationServices.getGeofencingClient(c).removeGeofences(listOf(id))
        c.getSystemService(LocationManager::class.java).removeProximityAlert(intent(c, id))
    }

    /** Watch exactly the places used by enabled reminders. [force] re-registers them: the system forgets on reboot. */
    @Synchronized
    fun sync(c: Context, force: Boolean = false) {
        val d = Store.now
        val used = d.reminders.filter { it.enabled }.flatMap { it.usesPlaces }.toSet()
        val wanted = if (hasBackground(c)) d.places.filter { it.id in used } else emptyList()
        val ids = wanted.map { it.id }.toSet()
        (d.watched.keys - ids).forEach { runCatching { unwatch(c, it) } }
        val changed = wanted.filter { p -> d.watched[p.id].let { it == null || it.lat != p.lat || it.lng != p.lng || it.radius != p.radius } }
        Store.update { x ->
            x.copy(watched = x.watched.filterKeys { it in ids } + changed.associate { it.id to Watch(it.lat, it.lng, it.radius, System.currentTimeMillis()) },
                inside = x.inside.filter { i -> i in ids && changed.none { it.id == i } }.toSet(), enteredAt = x.enteredAt.filterKeys { it in ids })
        }
        (if (force) wanted else changed).forEach { p -> runCatching { watch(c, p) }.onFailure { Log.w("Geo", "Could not watch a place", it) } }
    }

    fun onEvent(placeId: String, entering: Boolean) {
        val d = Store.now
        val p = d.places.find { it.id == placeId } ?: return
        if (entering && placeId !in d.inside) {
            // An "enter" right after we start watching means we were already there, not that we arrived.
            val justAdded = d.watched[placeId]?.let { System.currentTimeMillis() - it.since < SETTLE_MS } ?: false
            when {
                justAdded -> Store.update { it.copy(inside = it.inside + placeId) }
                p.lingerMinutes > 0 -> if (placeId !in d.enteredAt) Store.update { it.copy(enteredAt = it.enteredAt + (placeId to System.currentTimeMillis())) }
                else -> arrived(placeId)
            }
        } else if (!entering) {
            Store.update { x ->
                x.copy(inside = x.inside - placeId, enteredAt = x.enteredAt - placeId,
                    state = x.state.mapValues { (id, s) -> if (x.reminder(id)?.triggerAll?.contains(placeId) == true) s.copy(triggerAllMet = false) else s })
            }
        }
    }

    private fun arrived(placeId: String) {
        val d = Store.update { it.copy(inside = it.inside + placeId, enteredAt = it.enteredAt - placeId) }
        d.reminders.filter { it.enabled }.forEach { r ->
            val all = r.triggerAll.isNotEmpty() && placeId in r.triggerAll && d.inside.containsAll(r.triggerAll) && !d.stateOf(r.id).triggerAllMet
            if (all) Store.updateState(r.id) { it.copy(triggerAllMet = true) }
            if ((all || placeId in r.triggerAny) && Engine.allowed(d, r)) Engine.fire(r, again = false)
        }
    }

    fun pendingLingers(d: AppData) = d.enteredAt.mapNotNull { (id, at) -> d.places.find { it.id == id }?.let { at + it.lingerMinutes * 60_000L } }

    fun checkLingers(c: Context) {
        val d = Store.now
        d.enteredAt.forEach { (id, at) ->
            val p = d.places.find { it.id == id }
            if (p == null) Store.update { it.copy(enteredAt = it.enteredAt - id) }
            else if (at + p.lingerMinutes * 60_000L <= System.currentTimeMillis()) arrived(id)
        }
    }
}

class GeoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.schemeSpecificPart ?: return
        val entering = if (intent.hasExtra(LocationManager.KEY_PROXIMITY_ENTERING)) intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false)
        else {
            val e = GeofencingEvent.fromIntent(intent)
            if (e == null || e.hasError()) { // location was switched off; the next alarm or start registers them again
                Engine.launch { Store.update { it.copy(watched = emptyMap()) } }
                return
            }
            e.geofenceTransition == Geofence.GEOFENCE_TRANSITION_ENTER
        }
        val pending = goAsync()
        Engine.launch { try { Geo.onEvent(id, entering); refresh() } finally { pending.finish() } }
    }
}
