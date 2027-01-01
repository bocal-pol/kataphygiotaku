package info.rando.refuges.guidage

import android.content.Context
import info.rando.refuges.data.Gpx
import info.rando.refuges.data.Trace
import info.rando.refuges.data.TracePt
import info.rando.refuges.util.Geo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** État du guidage exposé à l'interface. */
data class EtatGuidage(
    val actif: Boolean = false,
    val traceId: String? = null,
    val nom: String = "",
    val pts: List<TracePt> = emptyList(),
    val stations: List<Geo.Station> = emptyList(),
    val suivi: EtatSuivi? = null,
    val alertes: Boolean = true,
)

/**
 * Guidage le long d'une trace : le service de localisation transmet chaque position,
 * l'interface et la notification lisent [etat]. La trace suivie est mémorisée pour reprendre
 * le guidage si le système arrête le service.
 */
object Guidage {
    private val _etat = MutableStateFlow(EtatGuidage())
    val etat = _etat.asStateFlow()
    private var suivi: SuiviTrace? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("guidage", Context.MODE_PRIVATE)

    fun demarrer(ctx: Context, t: Trace) {
        val pts = t.points.ifEmpty { t.waypoints }
        val st = Geo.stations(t)
        suivi = SuiviTrace(pts, st)
        val alertes = prefs(ctx).getBoolean("alertes", true)
        _etat.value = EtatGuidage(true, t.id, t.nom, pts, st, null, alertes)
        prefs(ctx).edit().putString("trace", t.id).apply()
    }

    fun arreter(ctx: Context) {
        suivi = null
        _etat.value = EtatGuidage(alertes = _etat.value.alertes)
        prefs(ctx).edit().remove("trace").apply()
    }

    fun alertes(ctx: Context, oui: Boolean) {
        prefs(ctx).edit().putBoolean("alertes", oui).apply()
        _etat.value = _etat.value.copy(alertes = oui)
    }

    /** Reprend le guidage mémorisé (après un arrêt du service par le système). */
    fun restaurer(ctx: Context): Boolean {
        if (_etat.value.actif) return true
        val id = prefs(ctx).getString("trace", null) ?: return false
        val f = File(File(ctx.filesDir, "traces"), "$id.gpx")
        if (!f.exists()) { prefs(ctx).edit().remove("trace").apply(); return false }
        val nom = File(f.parentFile, "$id.nom").takeIf { it.exists() }?.readText()
        val t = runCatching { Gpx.lire(f.readText(), id, nom ?: id) }.getOrNull() ?: return false
        demarrer(ctx, if (nom != null) t.copy(nom = nom) else t)
        return true
    }

    /** Position reçue du GPS ; renvoie les événements à signaler. */
    fun position(lat: Double, lon: Double, precision: Float): List<Evenement> {
        val s = suivi ?: return emptyList()
        // seuil de sortie adapté à la précision du GPS (jamais sous 40 m)
        val (e, ev) = s.maj(lat, lon, seuil = maxOf(40.0, precision * 1.5))
        _etat.value = _etat.value.copy(suivi = e)
        return ev
    }
}
