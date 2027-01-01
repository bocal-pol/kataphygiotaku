package info.rando.refuges.util

import info.rando.refuges.data.Bbox
import info.rando.refuges.data.TracePt
import java.util.Locale
import kotlin.math.*

object Geo {
    private const val R = 6371008.8

    /** Distance en mètres (haversine). */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * R * asin(min(1.0, sqrt(a)))
    }

    /** Cap initial en degrés (0 = nord). */
    fun cap(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    fun bboxAutour(lat: Double, lon: Double, rayonKm: Double): Bbox {
        val dLat = rayonKm / 111.32
        val dLon = rayonKm / (111.32 * cos(Math.toRadians(lat)).coerceAtLeast(0.01))
        return Bbox(lon - dLon, lat - dLat, lon + dLon, lat + dLat)
    }

    fun direction(cap: Double): String {
        val d = arrayOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
        return d[((cap + 22.5) / 45).toInt() % 8]
    }

    fun formatDistance(m: Double): String = when {
        m < 1000 -> "${m.roundToInt()} m"
        m < 10000 -> String.format(Locale.FRENCH, "%.1f km", m / 1000)
        else -> "${(m / 1000).roundToInt()} km"
    }

    fun decimal(lat: Double, lon: Double) = String.format(Locale.US, "%.5f, %.5f", lat, lon)

    fun dms(lat: Double, lon: Double): String {
        fun f(v: Double, pos: String, neg: String): String {
            val a = abs(v); val d = a.toInt(); val mF = (a - d) * 60; val m = mF.toInt(); val s = (mF - m) * 60
            return String.format(Locale.FRENCH, "%d°%02d'%04.1f\"%s", d, m, s, if (v >= 0) pos else neg)
        }
        return f(lat, "N", "S") + "  " + f(lon, "E", "O")
    }

    /** Coordonnées UTM (WGS84), utiles pour les secours et les cartes papier. */
    fun utm(lat: Double, lon: Double): String {
        val zone = floor((lon + 180) / 6).toInt() + 1
        val a = 6378137.0; val f = 1 / 298.257223563; val k0 = 0.9996
        val e2 = f * (2 - f); val ep2 = e2 / (1 - e2)
        val phi = Math.toRadians(lat); val lam = Math.toRadians(lon)
        val lam0 = Math.toRadians((zone - 1) * 6 - 180 + 3.0)
        val n = a / sqrt(1 - e2 * sin(phi).pow(2))
        val t = tan(phi).pow(2); val c = ep2 * cos(phi).pow(2); val aa = cos(phi) * (lam - lam0)
        val m = a * ((1 - e2 / 4 - 3 * e2 * e2 / 64 - 5 * e2.pow(3) / 256) * phi
                - (3 * e2 / 8 + 3 * e2 * e2 / 32 + 45 * e2.pow(3) / 1024) * sin(2 * phi)
                + (15 * e2 * e2 / 256 + 45 * e2.pow(3) / 1024) * sin(4 * phi)
                - (35 * e2.pow(3) / 3072) * sin(6 * phi))
        val x = k0 * n * (aa + (1 - t + c) * aa.pow(3) / 6 + (5 - 18 * t + t * t + 72 * c - 58 * ep2) * aa.pow(5) / 120) + 500000
        var y = k0 * (m + n * tan(phi) * (aa * aa / 2 + (5 - t + 9 * c + 4 * c * c) * aa.pow(4) / 24
                + (61 - 58 * t + t * t + 600 * c - 330 * ep2) * aa.pow(6) / 720))
        if (lat < 0) y += 10000000
        val bande = "CDEFGHJKLMNPQRSTUVWXX"[((lat + 80) / 8).toInt().coerceIn(0, 20)]
        return "${zone}$bande  E ${x.roundToInt()}  N ${y.roundToInt()}"
    }

    /**
     * Tuiles OSM de 0,1° (mêmes indices que Api.osmTuile : x = floor(lon×10), y = floor(lat×10))
     * qui couvrent une bande de [margeKm] de part et d'autre de la trace.
     */
    fun tuilesLeLong(pts: List<TracePt>, margeKm: Double): Set<Pair<Int, Int>> {
        val res = LinkedHashSet<Pair<Int, Int>>()
        if (pts.isEmpty()) return res
        // échantillonnage tous les ~500 m (les tuiles font ~7 km de large)
        val ech = ArrayList<TracePt>(); var acc = 0.0
        ech += pts.first()
        for (i in 1 until pts.size) {
            acc += distance(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
            if (acc >= 500) { ech += pts[i]; acc = 0.0 }
        }
        ech += pts.last()
        for (p in ech) {
            val dLat = margeKm / 111.0
            val dLon = margeKm / (111.0 * cos(Math.toRadians(p.lat)).coerceAtLeast(0.05))
            for (x in floor((p.lon - dLon) * 10).toInt()..floor((p.lon + dLon) * 10).toInt())
                for (y in floor((p.lat - dLat) * 10).toInt()..floor((p.lat + dLat) * 10).toInt()) res += x to y
        }
        return res
    }

    /** Découpe une trace en tronçons d'environ [longueurM] mètres (pour interroger refuges.info par morceaux). */
    fun troncons(pts: List<TracePt>, longueurM: Double): List<List<TracePt>> {
        if (pts.size < 2) return listOf(pts)
        val res = mutableListOf<List<TracePt>>(); var cur = mutableListOf(pts.first()); var acc = 0.0
        for (i in 1 until pts.size) {
            acc += distance(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
            cur += pts[i]
            if (acc >= longueurM) { res += cur; cur = mutableListOf(pts[i]); acc = 0.0 }
        }
        if (cur.size > 1 || res.isEmpty()) res += cur
        return res
    }

    data class StatsTrace(val distance: Double, val dPlus: Double, val dMoins: Double, val altMin: Double?, val altMax: Double?) {
        /** Kilomètre-effort : distance en km + 1 km par 100 m de montée. */
        val kmEffort get() = kmEffort(distance, dPlus)
        /** Temps de marche estimé en heures, hors pauses. */
        val heures get() = dureeMarche(distance, dPlus, dMoins)
    }

    fun kmEffort(distanceM: Double, dPlus: Double) = distanceM / 1000 + dPlus / 100

    /** Temps de marche (h), méthode DIN 33466 : 4 km/h, 300 m/h en montée, 500 m/h en descente. */
    fun dureeMarche(distanceM: Double, dPlus: Double, dMoins: Double): Double {
        val dh = distanceM / 4000; val v = dPlus / 300 + dMoins / 500
        return maxOf(dh, v) + minOf(dh, v) / 2
    }

    fun formatHeures(h: Double): String {
        val min = (h * 60).roundToInt()
        return if (min < 60) "$min min" else "${min / 60} h ${String.format(Locale.FRENCH, "%02d", min % 60)}"
    }

    /** Lieu jalonnant le parcours : [index] dans la liste des points, [km] cumulé depuis le départ. */
    data class Station(val nom: String, val index: Int, val km: Double, val alt: Double?, val lat: Double, val lon: Double)
    /** Tronçon entre deux stations consécutives. */
    data class Etape(val de: Station, val a: Station, val stats: StatsTrace)

    /**
     * Stations du parcours : départ, points nommés du GPX (waypoints à moins de 500 m de la trace,
     * points de trace nommés), changements de tronçon (plusieurs <trk>/<trkseg>), arrivée.
     */
    fun stations(t: info.rando.refuges.data.Trace): List<Station> {
        val pts = t.points
        if (pts.size < 2) return emptyList()
        val cumul = DoubleArray(pts.size)
        for (i in 1 until pts.size) cumul[i] = cumul[i - 1] + distance(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
        val pas = (pts.size / 5000).coerceAtLeast(1)
        val brut = mutableListOf<Pair<Int, String>>()
        for (w in t.waypoints) {
            var best = -1; var dBest = Double.MAX_VALUE
            var i = 0
            while (i < pts.size) { val d = distance(w.lat, w.lon, pts[i].lat, pts[i].lon); if (d < dBest) { dBest = d; best = i }; i += pas }
            // affinage autour du meilleur point échantillonné
            for (j in (best - pas).coerceAtLeast(0)..(best + pas).coerceAtMost(pts.size - 1)) {
                val d = distance(w.lat, w.lon, pts[j].lat, pts[j].lon); if (d < dBest) { dBest = d; best = j }
            }
            if (dBest <= 500) brut += best to (w.nom?.takeIf { it.isNotBlank() } ?: "Point ${brut.size + 1}")
        }
        pts.forEachIndexed { i, p -> if (i > 0 && i < pts.size - 1 && !p.nom.isNullOrBlank()) brut += i to p.nom }
        if (brut.isEmpty() && t.segments.size > 1) {
            var idx = 0
            t.segments.dropLast(1).forEachIndexed { n, s -> idx += s.size; brut += (idx - 1) to "Fin du tronçon ${n + 1}" }
        }
        val fin = pts.size - 1
        val milieu = brut.filter { it.first in 1 until fin }.sortedBy { it.first }
            // pas deux stations à moins de 100 m l'une de l'autre
            .fold(mutableListOf<Pair<Int, String>>()) { acc, s -> if (acc.isEmpty() || cumul[s.first] - cumul[acc.last().first] >= 100) acc += s; acc }
        val nomDepart = brut.firstOrNull { cumul[it.first] < 100 }?.second ?: "Départ"
        val nomArrivee = brut.lastOrNull { cumul[fin] - cumul[it.first] < 100 }?.second ?: "Arrivée"
        val tous = listOf(0 to nomDepart) + milieu.filter { cumul[it.first] >= 100 && cumul[fin] - cumul[it.first] >= 100 } + listOf(fin to nomArrivee)
        return tous.map { (i, n) -> Station(n, i, cumul[i] / 1000, pts[i].ele, pts[i].lat, pts[i].lon) }
    }

    /**
     * Propose des points d'étape tous les [etapeM] mètres environ, pris parmi les [lieux] (ele = importance,
     * 0 ville … 3 hameau) : autour de chaque kilomètre visé (± 35 %), le meilleur compromis proximité / importance.
     */
    fun proposerEtapes(pts: List<TracePt>, lieux: List<TracePt>, etapeM: Double): List<TracePt> {
        if (pts.size < 2 || lieux.isEmpty()) return emptyList()
        // trace échantillonnée (~200 m) pour projeter rapidement les lieux
        val ech = ArrayList<Pair<TracePt, Double>>(); var cumul = 0.0; var dernier = -1e9
        for (i in pts.indices) {
            if (i > 0) cumul += distance(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
            if (cumul - dernier >= 200 || i == pts.lastIndex) { ech += pts[i] to cumul; dernier = cumul }
        }
        val total = cumul
        val proj = lieux.mapNotNull { l ->
            var best = Double.MAX_VALUE; var km = 0.0; var sur = ech[0].first
            for ((p, c) in ech) { val d = distance(l.lat, l.lon, p.lat, p.lon); if (d < best) { best = d; km = c; sur = p } }
            // le point d'étape est posé sur la trace, au plus près de la localité
            if (best <= 2000) Triple(l.copy(lat = sur.lat, lon = sur.lon), km, best) else null
        }
        val res = mutableListOf<TracePt>()
        var cible = etapeM; var prec = 0.0
        while (total - prec > etapeM * 0.5 && cible < total) {
            val cands = proj.filter { it.second > prec + etapeM * 0.4 && abs(it.second - cible) <= etapeM * 0.35 }
            // 1 km d'écart vaut 1 point ; une ville plutôt qu'un hameau vaut 9 km (hébergement, ravitaillement)
            val choix = cands.minByOrNull { abs(it.second - cible) / 1000 + (it.first.ele ?: 3.0) * 3 + it.third / 500 }
            if (choix == null) { prec = cible; cible += etapeM; continue }
            res += TracePt(choix.first.lat, choix.first.lon, null, choix.first.nom)
            prec = choix.second; cible = prec + etapeM
        }
        return res
    }

    fun etapes(t: info.rando.refuges.data.Trace, st: List<Station> = stations(t)): List<Etape> {
        val pts = t.points
        return st.zipWithNext { a, b -> Etape(a, b, stats(pts.subList(a.index, b.index + 1))) }
    }

    fun stats(pts: List<TracePt>): StatsTrace {
        var d = 0.0; var up = 0.0; var down = 0.0
        var lastEle: Double? = null
        for (i in pts.indices) {
            if (i > 0) d += distance(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
            val e = pts[i].ele ?: continue
            // lissage simple : on ignore les variations < 3 m (bruit GPS)
            if (lastEle == null) lastEle = e
            else if (abs(e - lastEle) >= 3) { if (e > lastEle) up += e - lastEle else down += lastEle - e; lastEle = e }
        }
        val eles = pts.mapNotNull { it.ele }
        return StatsTrace(d, up, down, eles.minOrNull(), eles.maxOrNull())
    }

    /** Distance minimale (m) d'un point à une trace (approx. par les sommets + projection sur segments). */
    fun distanceATrace(lat: Double, lon: Double, pts: List<TracePt>): Double {
        if (pts.isEmpty()) return Double.MAX_VALUE
        if (pts.size == 1) return distance(lat, lon, pts[0].lat, pts[0].lon)
        val kx = 111320 * cos(Math.toRadians(lat)); val ky = 110540.0
        var best = Double.MAX_VALUE
        for (i in 1 until pts.size) {
            val ax = (pts[i - 1].lon - lon) * kx; val ay = (pts[i - 1].lat - lat) * ky
            val bx = (pts[i].lon - lon) * kx; val by = (pts[i].lat - lat) * ky
            val dx = bx - ax; val dy = by - ay
            val l2 = dx * dx + dy * dy
            val t = if (l2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
            val px = ax + t * dx; val py = ay + t * dy
            best = min(best, sqrt(px * px + py * py))
        }
        return best
    }

    /** Position (km cumulés) sur la trace du point le plus proche. */
    fun kmSurTrace(lat: Double, lon: Double, pts: List<TracePt>): Double {
        var cumul = 0.0; var best = Double.MAX_VALUE; var res = 0.0
        for (i in pts.indices) {
            if (i > 0) cumul += distance(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
            val d = distance(lat, lon, pts[i].lat, pts[i].lon)
            if (d < best) { best = d; res = cumul }
        }
        return res / 1000
    }

    fun bboxTrace(pts: List<TracePt>, margeKm: Double): Bbox {
        val b = Bbox(pts.minOf { it.lon }, pts.minOf { it.lat }, pts.maxOf { it.lon }, pts.maxOf { it.lat })
        val dLat = margeKm / 111.32; val dLon = margeKm / (111.32 * cos(Math.toRadians(b.sud)))
        return Bbox(b.ouest - dLon, b.sud - dLat, b.est + dLon, b.nord + dLat)
    }

    /**
     * Heure de coucher du soleil (algorithme NOAA simplifié), en heure locale du téléphone.
     * Calcul local : fonctionne sans réseau.
     */
    fun soleil(lat: Double, lon: Double, date: java.time.LocalDate = java.time.LocalDate.now()): Pair<String, String>? {
        val n = date.dayOfYear
        val gamma = 2 * PI / 365 * (n - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(gamma) - 0.032077 * sin(gamma) - 0.014615 * cos(2 * gamma) - 0.040849 * sin(2 * gamma))
        val decl = 0.006918 - 0.399912 * cos(gamma) + 0.070257 * sin(gamma) - 0.006758 * cos(2 * gamma) +
                0.000907 * sin(2 * gamma) - 0.002697 * cos(3 * gamma) + 0.00148 * sin(3 * gamma)
        val phi = Math.toRadians(lat)
        val cosH = (cos(Math.toRadians(90.833)) / (cos(phi) * cos(decl))) - tan(phi) * tan(decl)
        if (cosH < -1 || cosH > 1) return null
        val ha = Math.toDegrees(acos(cosH))
        val leverUtc = 720 - 4 * (lon + ha) - eqTime
        val coucherUtc = 720 - 4 * (lon - ha) - eqTime
        val zone = java.time.ZoneId.systemDefault()
        fun fmt(minUtc: Double): String {
            val t = date.atStartOfDay(java.time.ZoneOffset.UTC).plusSeconds((minUtc * 60).toLong())
            val loc = t.withZoneSameInstant(zone)
            return String.format(Locale.FRENCH, "%02d:%02d", loc.hour, loc.minute)
        }
        return fmt(leverUtc) to fmt(coucherUtc)
    }

    fun meteoTexte(code: Int?): String = when (code) {
        0 -> "☀️ Ciel clair"; 1 -> "🌤️ Peu nuageux"; 2 -> "⛅ Partiellement nuageux"; 3 -> "☁️ Couvert"
        45, 48 -> "🌫️ Brouillard"
        51, 53, 55, 56, 57 -> "🌦️ Bruine"
        61, 63, 65, 66, 67 -> "🌧️ Pluie"
        71, 73, 75, 77 -> "🌨️ Neige"
        80, 81, 82 -> "🌧️ Averses"
        85, 86 -> "🌨️ Averses de neige"
        95, 96, 99 -> "⛈️ Orage"
        null -> "—"
        else -> "Code $code"
    }
}
