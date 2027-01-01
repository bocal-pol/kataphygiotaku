package info.rando.refuges.enregistrement

import android.content.Context
import info.rando.refuges.data.TracePt
import info.rando.refuges.util.Geo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.Instant
import java.util.Locale
import kotlin.math.abs

/** Un point enregistré, horodaté. */
data class PtEnreg(val lat: Double, val lon: Double, val ele: Double?, val t: Long)

/** État de l'enregistrement en cours (partagé entre le service et l'interface). */
data class EtatEnreg(
    val actif: Boolean = false,
    val pause: Boolean = false,
    val points: List<PtEnreg> = emptyList(),
    val distance: Double = 0.0,
    val dPlus: Double = 0.0,
    val dMoins: Double = 0.0,
    /** Durée écoulée hors pauses, en ms, jusqu'à [repere]. */
    val dureeMs: Long = 0,
    /** Instant de la dernière reprise (pour calculer la durée en direct), 0 en pause. */
    val repere: Long = 0,
) {
    fun duree(maintenant: Long = System.currentTimeMillis()) = dureeMs + if (actif && !pause && repere > 0) maintenant - repere else 0
    val vitesseKmh: Double get() = duree().let { if (it < 60_000) 0.0 else distance / 1000 / (it / 3_600_000.0) }
}

/**
 * Logique de l'enregistrement, sans dépendance Android (testable) sauf le fichier de sauvegarde.
 * Chaque point est ajouté au fichier au fil de l'eau : rien n'est perdu si le téléphone coupe l'application.
 */
object Enregistrement {
    private val _etat = MutableStateFlow(EtatEnreg())
    val etat = _etat.asStateFlow()

    /** Précision GPS minimale acceptée (m) et déplacement minimal entre deux points (m). */
    const val PRECISION_MAX = 30f
    const val PAS_MIN = 5.0
    private const val SEUIL_DENIVELE = 5.0
    private var eleRef: Double? = null

    private fun fichier(ctx: Context) = File(ctx.filesDir, "enregistrement_en_cours.csv")
    private fun fichierEtat(ctx: Context) = File(ctx.filesDir, "enregistrement_etat.txt")

    fun demarrer(ctx: Context) {
        if (_etat.value.actif) return
        fichier(ctx).delete()
        eleRef = null
        _etat.value = EtatEnreg(actif = true, repere = System.currentTimeMillis())
        sauverEtat(ctx)
    }

    /** Reprend un enregistrement interrompu (application tuée) à partir du fichier. */
    fun restaurer(ctx: Context): Boolean {
        if (_etat.value.actif) return true
        val f = fichier(ctx); val fe = fichierEtat(ctx)
        if (!fe.exists()) return false
        val pts = if (f.exists()) f.readLines().mapNotNull { l ->
            val c = l.split(',')
            if (c.size < 4) null else PtEnreg(c[0].toDouble(), c[1].toDouble(), c[2].toDoubleOrNull(), c[3].toLong())
        } else emptyList()
        val (duree, pause) = fe.readText().split(',').let { (it.getOrNull(0)?.toLongOrNull() ?: 0L) to (it.getOrNull(1) == "pause") }
        eleRef = null
        var e = EtatEnreg(actif = true, pause = true, dureeMs = duree)
        pts.forEach { e = ajouterCalcul(e, it) }
        // on reprend en pause si l'utilisateur était en pause, sinon on relance le chrono
        _etat.value = if (pause) e else e.copy(pause = false, repere = System.currentTimeMillis())
        return true
    }

    fun ajouter(ctx: Context, lat: Double, lon: Double, ele: Double?, precision: Float, t: Long) {
        val e = _etat.value
        if (!e.actif || e.pause || precision > PRECISION_MAX) return
        val dernier = e.points.lastOrNull()
        if (dernier != null) {
            val d = Geo.distance(dernier.lat, dernier.lon, lat, lon)
            if (d < maxOf(PAS_MIN, precision / 2.0)) return
            // saut aberrant (> 200 km/h)
            val dt = (t - dernier.t).coerceAtLeast(1) / 1000.0
            if (d / dt > 55) return
        }
        val p = PtEnreg(lat, lon, ele, t)
        _etat.value = ajouterCalcul(e, p)
        runCatching { fichier(ctx).appendText(String.format(Locale.US, "%.7f,%.7f,%s,%d\n", lat, lon, ele?.let { "%.1f".format(Locale.US, it) } ?: "", t)) }
    }

    /** Ajoute un point et met à jour distance et dénivelé (seuil anti-bruit de 5 m sur l'altitude). */
    fun ajouterCalcul(e: EtatEnreg, p: PtEnreg): EtatEnreg {
        val dernier = e.points.lastOrNull()
        val d = if (dernier == null) 0.0 else Geo.distance(dernier.lat, dernier.lon, p.lat, p.lon)
        var up = e.dPlus; var down = e.dMoins
        p.ele?.let { z ->
            val ref = eleRef
            if (ref == null) eleRef = z
            else if (abs(z - ref) >= SEUIL_DENIVELE) { if (z > ref) up += z - ref else down += ref - z; eleRef = z }
        }
        return e.copy(points = e.points + p, distance = e.distance + d, dPlus = up, dMoins = down)
    }

    fun pause(ctx: Context) {
        val e = _etat.value
        if (!e.actif || e.pause) return
        _etat.value = e.copy(pause = true, dureeMs = e.duree(), repere = 0)
        sauverEtat(ctx)
    }

    fun reprendre(ctx: Context) {
        val e = _etat.value
        if (!e.actif || !e.pause) return
        _etat.value = e.copy(pause = false, repere = System.currentTimeMillis())
        sauverEtat(ctx)
    }

    /** Termine l'enregistrement et renvoie les points (le fichier temporaire est supprimé). */
    fun terminer(ctx: Context): EtatEnreg {
        val e = _etat.value.let { it.copy(dureeMs = it.duree(), repere = 0) }
        _etat.value = EtatEnreg()
        fichier(ctx).delete(); fichierEtat(ctx).delete()
        return e
    }

    private fun sauverEtat(ctx: Context) {
        val e = _etat.value
        runCatching { fichierEtat(ctx).writeText("${e.duree()},${if (e.pause) "pause" else "marche"}") }
    }

    /** Sauvegarde régulière de la durée (appelée par le service). */
    fun sauvegarder(ctx: Context) { if (_etat.value.actif) sauverEtat(ctx) }

    fun enTracePts(pts: List<PtEnreg>) = pts.map { TracePt(it.lat, it.lon, it.ele) }

    /** Fichier GPX 1.1 avec horodatage (compatible Strava, Komoot, montres…). */
    fun gpx(nom: String, pts: List<PtEnreg>): String = buildString {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<gpx version="1.1" creator="Kataphygiotaku" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        append("<metadata><name>").append(esc(nom)).append("</name>")
        pts.firstOrNull()?.let { append("<time>").append(Instant.ofEpochMilli(it.t)).append("</time>") }
        append("</metadata>\n<trk><name>").append(esc(nom)).append("</name><type>hiking</type><trkseg>\n")
        for (p in pts) {
            append(String.format(Locale.US, """<trkpt lat="%.7f" lon="%.7f">""", p.lat, p.lon))
            p.ele?.let { append(String.format(Locale.US, "<ele>%.1f</ele>", it)) }
            append("<time>").append(Instant.ofEpochMilli(p.t)).append("</time></trkpt>\n")
        }
        append("</trkseg></trk>\n</gpx>\n")
    }

    fun formatDuree(ms: Long): String {
        val min = ms / 60_000
        return if (min < 60) "$min min" else "${min / 60} h ${"%02d".format(min % 60)}"
    }
}
