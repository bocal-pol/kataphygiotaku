package info.rando.refuges.guidage

import info.rando.refuges.data.TracePt
import info.rando.refuges.util.Geo
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/** Situation du randonneur par rapport à la trace suivie. */
data class EtatSuivi(
    /** Indice du point de trace le plus proche (dans le sens de la marche). */
    val index: Int,
    /** Écart à la trace, en mètres. */
    val ecart: Double,
    val horsTrace: Boolean,
    /** Distance parcourue le long de la trace (m) depuis le départ. */
    val fait: Double,
    val restant: Double,
    val dPlusRestant: Double,
    val dMoinsRestant: Double,
    val prochaine: Geo.Station?,
    /** Distance jusqu'à la prochaine étape le long de la trace (m). */
    val versProchaine: Double?,
    val dPlusVersProchaine: Double?,
    /** Cap (degrés) vers le point de trace le plus proche, quand on est hors trace. */
    val capRetour: Double?,
    val arrive: Boolean,
) {
    val heuresRestantes get() = Geo.dureeMarche(restant, dPlusRestant, dMoinsRestant)
}

/** Événements à signaler (vibration, notification). */
enum class Evenement { SORTIE, RETOUR, APPROCHE_ETAPE, ARRIVEE }

/**
 * Suivi d'une trace : rattache chaque position GPS au bon endroit de la trace (en privilégiant la suite du parcours,
 * pour les boucles et allers-retours qui repassent au même endroit), détecte les sorties de trace avec hystérésis
 * et calcule ce qui reste à parcourir et à monter.
 */
class SuiviTrace(val pts: List<TracePt>, val stations: List<Geo.Station>) {
    val cumul = DoubleArray(pts.size)
    private val dPlusCumul = DoubleArray(pts.size)
    private val dMoinsCumul = DoubleArray(pts.size)

    init {
        var ref: Double? = null; var up = 0.0; var down = 0.0
        for (i in pts.indices) {
            if (i > 0) cumul[i] = cumul[i - 1] + Geo.distance(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
            pts[i].ele?.let { e ->
                if (ref == null) ref = e
                else if (abs(e - ref!!) >= 3) { if (e > ref!!) up += e - ref!! else down += ref!! - e; ref = e }
            }
            dPlusCumul[i] = up; dMoinsCumul[i] = down
        }
    }

    val longueur get() = if (pts.isEmpty()) 0.0 else cumul.last()

    var index = -1; private set
    /** Distance parcourue (m) au dernier calage, projection sur le segment comprise. */
    private var faitM = 0.0
    private var projLat = 0.0; private var projLon = 0.0
    var horsTrace = false; private set
    private var loinCompteur = 0
    private var arrive = false
    private val etapesAnnoncees = HashSet<Int>()

    /** Écart (m) entre la position et le segment [i, i+1] (projection plane locale) ; [dernierT] reçoit la position relative sur le segment. */
    private var dernierT = 0.0
    private fun ecartSegment(lat: Double, lon: Double, i: Int): Double {
        if (i >= pts.size - 1) { dernierT = 0.0; return Geo.distance(lat, lon, pts[i].lat, pts[i].lon) }
        val kx = 111_320 * cos(Math.toRadians(lat)); val ky = 110_540.0
        val ax = (pts[i].lon - lon) * kx; val ay = (pts[i].lat - lat) * ky
        val bx = (pts[i + 1].lon - lon) * kx; val by = (pts[i + 1].lat - lat) * ky
        val dx = bx - ax; val dy = by - ay
        val l2 = dx * dx + dy * dy
        val t = if (l2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
        val px = ax + t * dx; val py = ay + t * dy
        dernierT = t
        return sqrt(px * px + py * py)
    }

    /**
     * Segment le plus proche entre [de] et [a]. Revenir en arrière par rapport au dernier calage est pénalisé,
     * pour rester sur le bon passage quand la trace repasse au même endroit (aller-retour, boucle en huit).
     */
    private fun plusProche(lat: Double, lon: Double, de: Int, a: Int, penaliserRetour: Boolean): Triple<Int, Double, Double> {
        var best = de; var dBest = Double.MAX_VALUE; var scoreBest = Double.MAX_VALUE; var tBest = 0.0
        for (i in de..a) {
            val d = ecartSegment(lat, lon, i)
            val recul = if (penaliserRetour && index >= 0) (faitM - (cumul[i] + dernierT * segLong(i))).coerceAtLeast(0.0) else 0.0
            val score = d + recul * 0.5
            if (score < scoreBest) { scoreBest = score; dBest = d; best = i; tBest = dernierT }
        }
        return Triple(best, dBest, tBest)
    }

    private fun segLong(i: Int) = if (i < pts.size - 1) cumul[i + 1] - cumul[i] else 0.0

    /**
     * Nouvelle position : met à jour le suivi et renvoie l'état et les événements à signaler.
     * [seuil] : écart (m) au-delà duquel on est hors trace (confirmé sur deux positions), retour sous 60 % du seuil.
     */
    fun maj(lat: Double, lon: Double, seuil: Double = 50.0): Pair<EtatSuivi, List<Evenement>> {
        val ev = mutableListOf<Evenement>()
        if (pts.size < 2) return etat(0, 0.0, null) to ev
        // 1. d'abord la suite du parcours (un peu en arrière, jusqu'à 3 km devant)
        var (i, d, t) = if (index >= 0) {
            var fin = index
            while (fin < pts.size - 1 && cumul[fin] - cumul[index] < 3000) fin++
            var debut = index
            while (debut > 0 && cumul[index] - cumul[debut] < 150) debut--
            plusProche(lat, lon, debut, fin, penaliserRetour = true)
        } else Triple(-1, Double.MAX_VALUE, 0.0)
        // 2. sinon toute la trace (premier calage, raccourci, ou reprise plus loin)
        if (i < 0 || d > seuil * 2) {
            val (gi, gd, gt) = plusProche(lat, lon, 0, pts.size - 1, penaliserRetour = false)
            if (gd < d - 20 || i < 0) { i = gi; d = gd; t = gt }
        }
        index = i
        faitM = cumul[i] + t * segLong(i)
        if (i < pts.size - 1) { projLat = pts[i].lat + (pts[i + 1].lat - pts[i].lat) * t; projLon = pts[i].lon + (pts[i + 1].lon - pts[i].lon) * t }
        else { projLat = pts[i].lat; projLon = pts[i].lon }
        // 3. sortie / retour avec hystérésis
        if (!horsTrace) {
            loinCompteur = if (d > seuil) loinCompteur + 1 else 0
            if (loinCompteur >= 2) { horsTrace = true; ev += Evenement.SORTIE }
        } else if (d < seuil * 0.6) { horsTrace = false; loinCompteur = 0; ev += Evenement.RETOUR }
        // 4. étapes et arrivée
        val fait = faitM
        val prochaine = stations.firstOrNull { it.km * 1000 > fait + 30 }
        if (prochaine != null && !horsTrace) {
            val reste = prochaine.km * 1000 - fait
            if (reste < 300 && etapesAnnoncees.add(prochaine.index) && prochaine.index != pts.size - 1) ev += Evenement.APPROCHE_ETAPE
        }
        if (!arrive && longueur - fait < 40 && d < seuil) { arrive = true; ev += Evenement.ARRIVEE }
        val cap = if (horsTrace) Geo.cap(lat, lon, projLat, projLon) else null
        return etat(i, d, cap) to ev
    }

    private fun etat(i: Int, d: Double, cap: Double?): EtatSuivi {
        val fait = if (pts.isEmpty()) 0.0 else faitM
        val dernier = pts.size - 1
        val prochaine = stations.firstOrNull { it.km * 1000 > fait + 30 }
        return EtatSuivi(
            i, d, horsTrace, fait, (longueur - fait).coerceAtLeast(0.0),
            if (dernier >= 0) dPlusCumul[dernier] - dPlusCumul[i] else 0.0,
            if (dernier >= 0) dMoinsCumul[dernier] - dMoinsCumul[i] else 0.0,
            prochaine, prochaine?.let { it.km * 1000 - fait }, prochaine?.let { dPlusCumul[it.index] - dPlusCumul[i] },
            cap, arrive,
        )
    }
}
