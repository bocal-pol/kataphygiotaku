package info.rando.refuges.data

import info.rando.refuges.util.Geo
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Itinéraire balisé OpenStreetMap (relation route=hiking/foot, ou superroute regroupant des étapes). */
data class Itineraire(
    val id: Long,
    val superroute: Boolean,
    val nom: String,
    val ref: String?,
    val reseau: String?,
    val distanceKm: Double?,
    val de: String?,
    val vers: String?,
    /** Centre approximatif (centre du rectangle englobant), pour trier par proximité. */
    val lat: Double? = null,
    val lon: Double? = null,
) {
    val titre get() = when {
        ref != null && !nom.contains(ref, ignoreCase = true) -> "$ref · $nom"
        else -> nom
    }
    val niveau get() = when (reseau) {
        "iwn" -> "International"
        "nwn" -> "National"
        "rwn" -> "Régional"
        "lwn" -> "Local"
        else -> null
    }
    private val rang get() = when (reseau) { "iwn" -> 0; "nwn" -> 1; "rwn" -> 2; "lwn" -> 3; else -> 4 }
    internal val tri get() = Triple(if (superroute) 0 else 1, rang, nom.lowercase(Locale.FRENCH))
}

/** Type de parcours créé à la main. */
enum class TypeParcours(val libelle: String, val detail: String) {
    ALLER("Aller simple", "Du départ à l'arrivée"),
    BOUCLE("Boucle", "Retour au départ par un autre chemin"),
    ALLER_RETOUR("Aller-retour", "Demi-tour à l'arrivée, même chemin au retour"),
}

/**
 * Itinéraires balisés (GR, chemins de Compostelle, sentiers régionaux et locaux) via Overpass,
 * assemblage de leur tracé, calcul d'itinéraire (BRouter) et altitudes (Open-Meteo).
 * Tout ce qui est ici est pur (sans réseau) pour être testé.
 */
object Itineraires {
    private const val ROUTES = "[route~\"^(hiking|foot)$\"]"

    /** Variantes de nom des chemins de Saint-Jacques dans les langues d'Europe. */
    private const val COMPOSTELLE = "Compostel|Santiago|Saint-Jacques|St-Jacques|St Jacques|Sint-Jacob|Jakobsweg|Jacobsweg|Jakobus|" +
        "Camino|Caminho|Cami de Sant Jaume|Via Podiensis|Lemovicensis|Turonensis|Gebennensis|Arelatensis|Via Mosana|Via Monastica|" +
        "Via Brabantica|Via Tenera|Via Gallia Belgica|Via Scaldea|Via Campaniensis|Via Arduinna|Jacobuspad"

    fun estCompostelle(q: String) = Regex("compostel|santiago|saint[- ]?jacques|st[- ]?jacques|camino|jakobsweg|jacobsweg|sint[- ]?jacob", RegexOption.IGNORE_CASE)
        .containsMatchIn(q)

    /** Échappe un texte pour une expression régulière Overpass entre guillemets. */
    private fun esc(s: String) = s.replace(Regex("""[\\.^$|?*+()\[\]{}"]"""), { m -> if (m.value == "\"") "\\\"" else "\\\\" + m.value })

    /** Requête de recherche par nom ou par numéro (« GR 5 », « GR5 », « E3 », « Via Mosana », « Compostelle »…). */
    fun requeteRecherche(q: String): String {
        val t = q.trim()
        val sel = StringBuilder()
        val numero = Regex("""^(GR|GRP|GR-R|E|LAW|SL|PR|HR|GTA|TMB)\s*-?\s*(\d+[A-Za-z]?)$""", RegexOption.IGNORE_CASE).matchEntire(t)
        if (estCompostelle(t)) {
            sel.append("relation$ROUTES[name~\"$COMPOSTELLE\",i];")
            sel.append("relation[type=superroute][name~\"$COMPOSTELLE\",i];")
            sel.append("relation$ROUTES[ref~\"^GR ?65[0-9]\",i];relation[type=superroute][ref~\"^GR ?65[0-9]\",i];")
        } else if (numero != null) {
            val p = esc(numero.groupValues[1].uppercase()); val n = esc(numero.groupValues[2].uppercase())
            val r = "^$p[ -]?$n$"
            sel.append("relation$ROUTES[ref~\"$r\",i];relation[type=superroute][ref~\"$r\",i];")
            sel.append("relation$ROUTES[name~\"^$p[ -]?$n( |$)\",i];")
        } else {
            val e = esc(t)
            sel.append("relation$ROUTES[name~\"$e\",i];relation[type=superroute][name~\"$e\",i];relation$ROUTES[ref~\"^$e$\",i];")
        }
        return "[out:json][timeout:60];($sel);out tags center 800;"
    }

    fun requeteAutour(lat: Double, lon: Double, rayonM: Int): String =
        String.format(Locale.US, "[out:json][timeout:25];relation$ROUTES(around:%d,%.5f,%.5f);out tags center 200;", rayonM, lat, lon)

    /**
     * Villes, villages et hameaux le long d'une trace : un rectangle (marge 1,5 km) par tronçon de 15 km,
     * beaucoup plus rapide pour Overpass qu'un « around » sur toute la ligne.
     */
    fun requeteLocalites(pts: List<TracePt>): String {
        val zones = Geo.troncons(pts, 15_000.0).joinToString("") { tr ->
            val b = Geo.bboxTrace(tr, 1.5)
            String.format(Locale.US, "node[place~\"^(city|town|village|hamlet)$\"][name](%.4f,%.4f,%.4f,%.4f);", b.sud, b.ouest, b.nord, b.est)
        }
        return "[out:json][timeout:120];($zones);out qt 8000;"
    }

    /** Relation, ses sous-relations (étapes) sur deux niveaux, puis la géométrie de leurs chemins. */
    fun requeteGeometrie(id: Long): String =
        "[out:json][timeout:180];rel($id)->.a;(.a;rel(r.a);)->.b;(.b;rel(r.b);)->.c;.c out body;way(r.c);out geom;"

    /**
     * Tri par proximité quand la position est connue : par tranches de 50 km autour de [lat]/[lon]
     * (le niveau du réseau départage au sein d'une tranche).
     */
    fun trierParProximite(l: List<Itineraire>, lat: Double, lon: Double): List<Itineraire> =
        l.sortedWith(compareBy<Itineraire> { i -> i.lat?.let { (Geo.distance(lat, lon, it, i.lon!!) / 50_000).toInt() } ?: Int.MAX_VALUE }
            .thenBy { it.tri.first }.thenBy { it.tri.second }.thenBy { it.tri.third })

    fun parseListe(json: String): List<Itineraire> {
        val els = JSONObject(json).optJSONArray("elements") ?: JSONArray()
        val res = LinkedHashMap<Long, Itineraire>()
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            if (e.optString("type") != "relation") continue
            val t = e.optJSONObject("tags") ?: continue
            val nom = t.optString("name:fr").ifBlank { t.optString("name") }.ifBlank { t.optString("ref") }
            if (nom.isBlank()) continue
            val id = e.getLong("id")
            res[id] = Itineraire(
                id, t.optString("type") == "superroute", nom,
                t.optString("ref").ifBlank { null }, t.optString("network").ifBlank { null },
                t.optString("distance").replace(",", ".").substringBefore(" ").toDoubleOrNull(),
                t.optString("from").ifBlank { null }, t.optString("to").ifBlank { null },
                e.optJSONObject("center")?.optDouble("lat"), e.optJSONObject("center")?.optDouble("lon"),
            )
        }
        return res.values.sortedWith(compareBy<Itineraire> { it.tri.first }.thenBy { it.tri.second }.thenBy { it.tri.third })
    }

    /** Rôles de membres qui ne font pas partie du tracé principal. */
    private val rolesIgnores = setOf("alternative", "alternate", "excursion", "approach", "connection", "link", "variant", "detour")

    /**
     * Assemble le tracé d'une relation : parcours des membres dans l'ordre (étapes comprises),
     * chemins retournés pour se raccorder bout à bout ; un trou de plus de 50 m ouvre un nouveau segment.
     * Chaque étape (sous-relation nommée) devient un waypoint à son début.
     */
    fun assembler(json: String, id: Long, nomParDefaut: String): Trace {
        val els = JSONObject(json).optJSONArray("elements") ?: JSONArray()
        val relations = HashMap<Long, JSONObject>()
        val chemins = HashMap<Long, List<TracePt>>()
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            when (e.optString("type")) {
                "relation" -> relations[e.getLong("id")] = e
                "way" -> e.optJSONArray("geometry")?.let { g ->
                    chemins[e.getLong("id")] = (0 until g.length()).map { k -> val p = g.getJSONObject(k); TracePt(p.getDouble("lat"), p.getDouble("lon"), null) }
                }
            }
        }
        val racine = relations[id]
        val nom = racine?.optJSONObject("tags")?.let { t -> t.optString("name:fr").ifBlank { t.optString("name") }.ifBlank { t.optString("ref") } }
            ?.ifBlank { null } ?: nomParDefaut

        // liste ordonnée des chemins, avec le nom de l'étape qui commence à ce chemin
        val ordre = mutableListOf<Pair<List<TracePt>, String?>>()
        val vus = HashSet<Long>()
        fun parcourir(relId: Long, etape: String?) {
            if (!vus.add(relId)) return
            val r = relations[relId] ?: return
            val membres = r.optJSONArray("members") ?: return
            var nomEtape = etape
            for (k in 0 until membres.length()) {
                val m = membres.getJSONObject(k)
                if (m.optString("role").lowercase() in rolesIgnores) continue
                val ref = m.optLong("ref")
                when (m.optString("type")) {
                    "way" -> chemins[ref]?.takeIf { it.size >= 2 }?.let { ordre += it to nomEtape; nomEtape = null }
                    "relation" -> {
                        val tags = relations[ref]?.optJSONObject("tags")
                        val n = tags?.let { it.optString("name:fr").ifBlank { it.optString("name") }.ifBlank { it.optString("ref") } }?.ifBlank { null }
                        parcourir(ref, n)
                    }
                }
            }
        }
        parcourir(id, null)

        val segments = mutableListOf<MutableList<TracePt>>()
        val waypoints = mutableListOf<TracePt>()
        val seuil = 50.0
        fun d(a: TracePt, b: TracePt) = Geo.distance(a.lat, a.lon, b.lat, b.lon)
        var seulPremier = false // le segment courant ne contient qu'un chemin, encore retournable
        var wpDebut: Int? = null // waypoint posé au début de ce chemin unique (à déplacer s'il est retourné)
        for ((pts, etape) in ordre) {
            val cur = segments.lastOrNull()
            var w = pts
            var raccorde = false
            if (cur != null) {
                val fin = cur.last()
                when {
                    d(fin, w.first()) <= seuil -> raccorde = true
                    d(fin, w.last()) <= seuil -> { w = w.reversed(); raccorde = true }
                    seulPremier && d(cur.first(), w.first()) <= seuil -> { cur.reverse(); raccorde = true }
                    seulPremier && d(cur.first(), w.last()) <= seuil -> { cur.reverse(); w = w.reversed(); raccorde = true }
                }
            }
            if (raccorde) {
                val c = cur!!
                if (seulPremier) wpDebut?.let { k -> waypoints[k] = waypoints[k].copy(lat = c.first().lat, lon = c.first().lon) }
                c.addAll(w.drop(1)); seulPremier = false; wpDebut = null
                if (etape != null) waypoints += TracePt(w.first().lat, w.first().lon, null, etape)
            } else {
                segments += w.toMutableList(); seulPremier = true; wpDebut = null
                if (etape != null) { wpDebut = waypoints.size; waypoints += TracePt(w.first().lat, w.first().lon, null, etape) }
            }
        }
        return Trace("osm$id", nom, recoller(segments.filter { it.size >= 2 }), waypoints)
    }

    /**
     * Recolle les morceaux séparés par de petits trous (données OSM incomplètes, passage sur une place…) :
     * chaque morceau est raccordé au précédent, retourné si besoin, quand le trou fait moins de [trouMax] mètres.
     * Les bouts isolés de moins de 300 m (petites boucles, accès) sont retirés.
     */
    fun recoller(segs: List<List<TracePt>>, trouMax: Double = 1000.0): List<List<TracePt>> {
        fun d(a: TracePt, b: TracePt) = Geo.distance(a.lat, a.lon, b.lat, b.lon)
        fun long(s: List<TracePt>) = (1 until s.size).sumOf { d(s[it - 1], s[it]) }
        val tri = if (segs.size > 1) segs.filter { long(it) >= 300 }.ifEmpty { segs } else segs
        val res = mutableListOf<MutableList<TracePt>>()
        for (s in tri) {
            val cur = res.lastOrNull()
            if (cur == null) { res += s.toMutableList(); continue }
            val options = listOf(
                Triple(d(cur.last(), s.first()), false, false), Triple(d(cur.last(), s.last()), false, true),
                Triple(d(cur.first(), s.first()), true, false), Triple(d(cur.first(), s.last()), true, true),
            ).filter { res.size == 1 || !it.second } // on ne retourne le morceau courant que s'il est le premier
            val best = options.minBy { it.first }
            if (best.first <= trouMax) {
                if (best.second) cur.reverse()
                cur.addAll(if (best.third) s.reversed() else s)
            } else res += s.toMutableList()
        }
        return res
    }

    /**
     * Fusionne des traces bout à bout dans l'ordre donné. Chaque trace est retournée si nécessaire pour que sa
     * extrémité la plus proche se raccorde à la fin de la précédente (la première aussi, selon la deuxième).
     * Les waypoints sont conservés ; le début de chaque tronçon devient une étape s'il n'y en a pas déjà une.
     * Renvoie la trace fusionnée et, pour chaque raccord, l'écart (m) comblé en ligne droite.
     */
    fun fusionner(traces: List<Trace>, nom: String): Pair<Trace, List<Double>> {
        fun d(a: TracePt, b: TracePt) = Geo.distance(a.lat, a.lon, b.lat, b.lon)
        val parts = traces.map { it.points.ifEmpty { it.waypoints } }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return Trace("", nom, emptyList(), emptyList()) to emptyList()
        val res = parts[0].toMutableList()
        val trous = mutableListOf<Double>()
        val debuts = mutableListOf<Pair<TracePt, String>>()
        for (k in 1 until parts.size) {
            val p = parts[k]
            val options = buildList {
                add(Triple(d(res.last(), p.first()), false, false)); add(Triple(d(res.last(), p.last()), false, true))
                if (k == 1) { add(Triple(d(res.first(), p.first()), true, false)); add(Triple(d(res.first(), p.last()), true, true)) }
            }
            val (ecart, retournerCourant, retournerSuivant) = options.minBy { it.first }
            if (retournerCourant) res.reverse()
            val suite = if (retournerSuivant) p.reversed() else p
            trous += ecart
            debuts += suite.first() to traces[k].nom
            res.addAll(if (ecart < 5) suite.drop(1) else suite)
        }
        val wpts = traces.flatMap { it.waypoints }.toMutableList()
        for ((pt, n) in debuts) if (wpts.none { d(it, pt) < 300 }) wpts += TracePt(pt.lat, pt.lon, pt.ele, n)
        return Trace("", nom, listOf(res), wpts) to trous
    }

    fun inverser(t: Trace): Trace = t.copy(segments = t.segments.reversed().map { it.reversed() })

    fun ecrireGpx(t: Trace, description: String? = null): String = buildString {
        fun x(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<gpx version="1.1" creator="Kataphygiotaku" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        append("<metadata><name>").append(x(t.nom)).append("</name>")
        description?.let { append("<desc>").append(x(it)).append("</desc>") }
        append("</metadata>\n")
        for (w in t.waypoints) {
            append(String.format(Locale.US, """<wpt lat="%.7f" lon="%.7f">""", w.lat, w.lon))
            w.ele?.let { append(String.format(Locale.US, "<ele>%.1f</ele>", it)) }
            w.nom?.let { append("<name>").append(x(it)).append("</name>") }
            append("</wpt>\n")
        }
        append("<trk><name>").append(x(t.nom)).append("</name><type>hiking</type>\n")
        for (s in t.segments) {
            append("<trkseg>\n")
            for (p in s) {
                append(String.format(Locale.US, """<trkpt lat="%.7f" lon="%.7f">""", p.lat, p.lon))
                p.ele?.let { append(String.format(Locale.US, "<ele>%.1f</ele>", it)) }
                append("</trkpt>\n")
            }
            append("</trkseg>\n")
        }
        append("</trk>\n</gpx>\n")
    }

    // ------------------------------------------------------------ altitudes

    /** Indices des points à interroger : un tous les [pasM] mètres environ, plus le premier et le dernier. */
    fun echantillon(pts: List<TracePt>, pasM: Double): List<Int> {
        if (pts.isEmpty()) return emptyList()
        val res = mutableListOf(0); var acc = 0.0
        for (i in 1 until pts.size) {
            acc += Geo.distance(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
            if (acc >= pasM) { res += i; acc = 0.0 }
        }
        if (res.last() != pts.lastIndex) res += pts.lastIndex
        return res
    }

    /** Affecte une altitude à chaque point, par interpolation linéaire (selon la distance) entre les points échantillonnés. */
    fun interpoler(pts: List<TracePt>, indices: List<Int>, alts: List<Double?>): List<TracePt> {
        val connus = indices.zip(alts).filter { it.second != null }.map { it.first to it.second!! }
        if (connus.isEmpty()) return pts
        val cumul = DoubleArray(pts.size)
        for (i in 1 until pts.size) cumul[i] = cumul[i - 1] + Geo.distance(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
        var k = 0
        return pts.mapIndexed { i, p ->
            while (k < connus.size - 1 && connus[k + 1].first <= i) k++
            val (ia, za) = connus[k]
            val z = if (i <= ia || k == connus.size - 1) za else {
                val (ib, zb) = connus[k + 1]
                val span = cumul[ib] - cumul[ia]
                if (span <= 0) za else za + (zb - za) * (cumul[i] - cumul[ia]) / span
            }
            p.copy(ele = z)
        }
    }

    fun urlAltitudes(pts: List<TracePt>): String =
        "https://api.open-meteo.com/v1/elevation?latitude=" + pts.joinToString(",") { String.format(Locale.US, "%.5f", it.lat) } +
            "&longitude=" + pts.joinToString(",") { String.format(Locale.US, "%.5f", it.lon) }

    fun parseAltitudes(json: String): List<Double?> {
        val a = JSONObject(json).optJSONArray("elevation") ?: return emptyList()
        return (0 until a.length()).map { a.optDouble(it).takeIf { v -> !v.isNaN() } }
    }

    // ------------------------------------------------------------ calcul d'itinéraire

    /** Points de passage effectivement calculés selon le type de parcours. */
    fun passages(points: List<TracePt>, type: TypeParcours): List<TracePt> =
        if (type == TypeParcours.BOUCLE && points.size >= 2) points + points.first() else points

    /** Complète un aller en aller-retour (demi-tour à l'arrivée). */
    fun allerRetour(aller: List<TracePt>): List<TracePt> = if (aller.size < 2) aller else aller + aller.reversed().drop(1)

    fun urlBRouter(points: List<TracePt>, profil: String = "hiking-mountain"): String =
        "https://brouter.de/brouter?lonlats=" + points.joinToString("|") { String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat) } +
            "&profile=$profil&alternativeidx=0&format=geojson"

    /** GeoJSON BRouter : coordonnées [lon, lat, altitude]. */
    fun parseBRouter(json: String): List<TracePt> {
        val f = JSONObject(json).getJSONArray("features").getJSONObject(0)
        val c = f.getJSONObject("geometry").getJSONArray("coordinates")
        return (0 until c.length()).map { i ->
            val p = c.getJSONArray(i)
            TracePt(p.getDouble(1), p.getDouble(0), if (p.length() > 2) p.optDouble(2).takeIf { !it.isNaN() } else null)
        }
    }

    fun urlOsrm(points: List<TracePt>): String =
        "https://routing.openstreetmap.de/routed-foot/route/v1/foot/" +
            points.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat) } + "?overview=full&geometries=geojson"

    fun parseOsrm(json: String): List<TracePt> {
        val c = JSONObject(json).getJSONArray("routes").getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
        return (0 until c.length()).map { i -> val p = c.getJSONArray(i); TracePt(p.getDouble(1), p.getDouble(0), null) }
    }

    /** Ligne droite densifiée (un point tous les ~50 m, pour que les altitudes suivent le relief). */
    fun ligneDroite(points: List<TracePt>): List<TracePt> {
        if (points.size < 2) return points
        val res = mutableListOf(points.first())
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            val n = (Geo.distance(a.lat, a.lon, b.lat, b.lon) / 50).toInt().coerceIn(1, 2000)
            for (k in 1..n) res += TracePt(a.lat + (b.lat - a.lat) * k / n, a.lon + (b.lon - a.lon) * k / n, null)
        }
        return res
    }
}
