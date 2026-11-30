package io.github.botondjani.todo.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.Place
import io.github.botondjani.todo.notify.Reminders
import io.github.botondjani.todo.notify.nextAllowed
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.time.LocalDateTime
import kotlin.coroutines.resume

/** Arrival reminders: one geofence per saved place that has open todos. */
object Geofences {
    fun canUseLocation(context: Context) = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    /** Geofences fire in the background only with "Mindig engedélyezés". */
    fun canWatch(context: Context) = canUseLocation(context) && granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun granted(context: Context, permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, GeofenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE, // the system fills in the event
    )

    /** Places with open todos (the system allows 100 geofences). */
    fun watched(items: List<Item>, places: List<Place>) = places.filter { place -> items.any { it.placeId == place.id } }.take(100)

    @SuppressLint("MissingPermission") // checked by canWatch
    fun sync(context: Context, watched: List<Place>) {
        if (!canWatch(context)) return
        val client = LocationServices.getGeofencingClient(context)
        client.removeGeofences(pendingIntent(context)).addOnCompleteListener {
            if (watched.isEmpty()) return@addOnCompleteListener
            val fences = watched.map { place ->
                Geofence.Builder()
                    .setRequestId(place.id.toString())
                    .setCircularRegion(place.latitude, place.longitude, place.radiusMeters)
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                    .build()
            }
            val request = GeofencingRequest.Builder()
                .setInitialTrigger(0) // not when already inside at registration
                .addGeofences(fences)
                .build()
            client.addGeofences(request, pendingIntent(context))
        }
    }

    @SuppressLint("MissingPermission") // checked by canUseLocation
    suspend fun currentLocation(context: Context): Location? {
        if (!canUseLocation(context)) return null
        val token = CancellationTokenSource()
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { token.cancel() }
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token.token)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
        }
    }
}

/** Arrived at a place: remind about its open todos (not during quiet time or mute). */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError() || event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        val placeIds = event.triggeringGeofences.orEmpty().mapNotNull { it.requestId.toLongOrNull() }
        val app = context.applicationContext as App
        val pending = goAsync()
        app.scope.launch {
            try {
                val now = LocalDateTime.now()
                if (nextAllowed(now, app.settings.current()) != now) return@launch
                val categories = app.db.dao().categories().first().associateBy { it.id }
                placeIds.flatMap { app.db.dao().openTodosAt(it) }.forEach { Reminders.post(context, it, categories[it.categoryId], group = null) }
            } finally {
                pending.finish()
            }
        }
    }
}
