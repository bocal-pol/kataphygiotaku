package info.rando.refuges.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Point de départ mémorisé (voiture, gare, début de trace) pour la fonction « Me ramener au départ ». */
data class PointDepart(val lat: Double, val lon: Double, val t: Long, val libelle: String)

object Depart {
    private val _depart = MutableStateFlow<PointDepart?>(null)
    val depart = _depart.asStateFlow()
    private var charge = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("depart", Context.MODE_PRIVATE)

    fun charger(ctx: Context) {
        if (charge) return
        charge = true
        val p = prefs(ctx)
        if (p.contains("lat")) _depart.value = PointDepart(
            p.getFloat("lat", 0f).toDouble().let { java.lang.Double.longBitsToDouble(p.getLong("latb", java.lang.Double.doubleToLongBits(it))) },
            p.getFloat("lon", 0f).toDouble().let { java.lang.Double.longBitsToDouble(p.getLong("lonb", java.lang.Double.doubleToLongBits(it))) },
            p.getLong("t", 0), p.getString("libelle", null) ?: "Point de départ")
    }

    fun definir(ctx: Context, lat: Double, lon: Double, libelle: String) {
        val d = PointDepart(lat, lon, System.currentTimeMillis(), libelle)
        _depart.value = d
        prefs(ctx).edit().putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat())
            .putLong("latb", java.lang.Double.doubleToLongBits(lat)).putLong("lonb", java.lang.Double.doubleToLongBits(lon))
            .putLong("t", d.t).putString("libelle", libelle).apply()
    }

    fun effacer(ctx: Context) { _depart.value = null; prefs(ctx).edit().clear().apply() }
}
