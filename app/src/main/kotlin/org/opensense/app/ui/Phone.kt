package org.opensense.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.*
import android.location.*
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import org.opensense.app.garage.TripService

/** Everything the screens ask of the phone itself: permissions, other apps, place and direction. */
internal fun Context.has(vararg permissions: String) = permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
internal val LOCATION = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
internal val NOTIFY = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()

/** Asks for what is missing, then carries on with [then]; it is told whether everything asked for was granted. */
@Composable internal fun rememberAsk(vararg permissions: String, then: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current; val latest by rememberUpdatedState(then)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { latest(context.has(*permissions)) }
    return { if (context.has(*permissions)) latest(true) else launcher.launch(arrayOf(*permissions)) }
}
internal fun Context.tryStart(intent: Intent): Boolean = try { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: Exception) { false }
/** Opens the dialer with the number filled in. The user presses call. */
internal fun Context.dial(number: String) = tryStart(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number.filter { it.isDigit() || it in "+*#" }, null)))
internal fun Context.appSettings() = tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
internal fun Context.shareText(title: String, text: String) = tryStart(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title))
internal fun Context.walkTo(latitude: Double, longitude: Double) = tryStart(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$latitude,$longitude&mode=w")).setPackage("com.google.android.apps.maps")) ||
    tryStart(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude(Parked+car)")))

internal fun Context.driveTo(latitude: Double, longitude: Double) = tryStart(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$latitude,$longitude")).setPackage("com.google.android.apps.maps")) ||
    tryStart(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude")))
/** Lets the maps app search round the phone itself, so no place has to be handed over. */
internal fun Context.garagesNearby() = tryStart(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=car+repair")))
internal fun Context.petrolNearby() = tryStart(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=petrol+pump")))

/** The phone's place while this is on screen, and not a moment longer. */
@SuppressLint("MissingPermission") @Composable internal fun rememberPlace(allowed: Boolean): Location? {
    val context = LocalContext.current; var place by remember { mutableStateOf<Location?>(null) }
    LifecycleResumeEffect(allowed) {
        val manager = context.getSystemService(LocationManager::class.java)
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) { val old = place; if (old == null || location.accuracy <= old.accuracy * 1.5f || location.time - old.time > 10_000) place = location }
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        if (allowed && TripService.permitted(context)) for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) runCatching {
            if (manager.isProviderEnabled(provider)) { manager.getLastKnownLocation(provider)?.takeIf { System.currentTimeMillis() - it.time < 120_000 }?.let(listener::onLocationChanged); manager.requestLocationUpdates(provider, 1_500L, 0f, listener, Looper.getMainLooper()) } }
        onPauseOrDispose { runCatching { manager.removeUpdates(listener) } }
    }
    return place
}
/** Which way the top of the phone points, in degrees from true north; null without a compass. */
@Composable internal fun rememberHeading(at: Location?): Float? {
    val context = LocalContext.current; var heading by remember { mutableStateOf<Float?>(null) }
    LifecycleResumeEffect(Unit) {
        val manager = context.getSystemService(SensorManager::class.java); val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val listener = object : SensorEventListener {
            private val matrix = FloatArray(9); private val angles = FloatArray(3)
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(matrix, event.values); SensorManager.getOrientation(matrix, angles)
                val next = Math.toDegrees(angles[0].toDouble()).toFloat(); val old = heading
                // Small shakes of the hand are smoothed; the short way round is taken across north.
                heading = if (old == null) next else old + turn(old, next) * .18f
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onPauseOrDispose { manager?.unregisterListener(listener) }
    }
    val drift = remember(at?.time?.div(600_000)) { at?.let { GeomagneticField(it.latitude.toFloat(), it.longitude.toFloat(), it.altitude.toFloat(), it.time).declination } ?: 0f }
    return heading?.plus(drift)
}
/** Degrees to turn from one direction to another, between -180 and 180. */
internal fun turn(from: Float, to: Float) = ((to - from) % 360 + 540) % 360 - 180
internal fun sideOf(degrees: Float) = when (val a = turn(0f, degrees)) { in -22f..22f -> "Straight ahead"; in 22f..67f -> "Ahead, to your right"; in 67f..112f -> "To your right"; in 112f..157f -> "Behind, to your right"
    in -67f..-22f -> "Ahead, to your left"; in -112f..-67f -> "To your left"; in -157f..-112f -> "Behind, to your left"; else -> if (a.isNaN()) "" else "Behind you" }
internal fun compass(degrees: Float) = listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")[(((degrees % 360 + 360) % 360 + 22.5f) / 45).toInt() % 8]
