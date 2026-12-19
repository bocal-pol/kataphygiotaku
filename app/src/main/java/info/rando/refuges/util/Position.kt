package info.rando.refuges.util

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Position GPS (sans services Google : fonctionne aussi sur téléphones dé-googlisés). */
object Position {
    @SuppressLint("MissingPermission")
    fun suivre(ctx: Context): Flow<Location> = callbackFlow {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var meilleure: Location? = null
        val l = LocationListener { loc ->
            val m = meilleure
            // on garde la nouvelle si plus récente de 20 s ou plus précise
            if (m == null || loc.time - m.time > 20_000 || loc.accuracy <= m.accuracy || loc.provider == m.provider) {
                meilleure = loc; trySend(loc)
            }
        }
        val fournisseurs = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        fournisseurs.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }?.let { meilleure = it; trySend(it) }
        fournisseurs.forEach { runCatching { lm.requestLocationUpdates(it, 3000L, 5f, l, Looper.getMainLooper()) } }
        awaitClose { lm.removeUpdates(l) }
    }

    /** Orientation de la boussole en degrés (0 = nord magnétique). */
    fun boussole(ctx: Context): Flow<Float> = callbackFlow {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val capteur = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (capteur == null) { close(); return@callbackFlow }
        val rot = FloatArray(9); val ori = FloatArray(3)
        var dernier = 0f
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                SensorManager.getOrientation(rot, ori)
                val az = ((Math.toDegrees(ori[0].toDouble()) + 360) % 360).toFloat()
                if (kotlin.math.abs(az - dernier) > 2f) { dernier = az; trySend(az) }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(l, capteur, SensorManager.SENSOR_DELAY_UI)
        awaitClose { sm.unregisterListener(l) }
    }
}
