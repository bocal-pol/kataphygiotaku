package info.rando.refuges.data

import info.rando.refuges.util.Geo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Accès aux services en ligne :
 *  - refuges.info (API officielle, données CC-BY-SA) : points, fiches, commentaires, massifs
 *  - OpenStreetMap Overpass : sources / fontaines / abris complémentaires
 *  - Nominatim : recherche de lieux
 *  - Open-Meteo : météo de montagne (à l'altitude du point)
 */
class Api(cacheDir: File, private val dossierHorsLigne: File? = null) {
    private val client = OkHttpClient.Builder()
        .cache(Cache(File(cacheDir, "http"), 30L * 1024 * 1024))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body?.string() ?: throw IOException("Réponse vide")
        }
    }

    // ---------------------------------------------------------------- refuges.info

    suspend fun pointsBbox(bbox: Bbox, nb: Int = 400, complet: Boolean = false): List<Point> {
        val url = "$WRI/bbox".toHttpUrl().newBuilder()
            .addQueryParameter("bbox", bbox.toString())
            .addQueryParameter("format", "geojson")
            .addQueryParameter("format_texte", "texte")
            .addQueryParameter("detail", if (complet) "complet" else "simple")
            .addQueryParameter("nb_points", nb.toString())
            .build().toString()
        return parseFeatures(get(url), complet)
    }

    suspend fun pointsMassif(id: Int): List<Point> {
        val url = "$WRI/massif?massif=$id&format=geojson&format_texte=texte&detail=complet&nb_points=all"
        return parseFeatures(get(url), true)
    }

    suspend fun point(id: Int): Point? {
        val url = "$WRI/point?id=$id&format=geojson&format_texte=texte&detail=complet"
        return parseFeatures(get(url), true).firstOrNull()
    }

    suspend fun commentaires(id: Int): List<Commentaire> {
        val o = JSONObject(get("$WRI/commentaires?id_point=$id&format_texte=texte"))
        val res = mutableListOf<Commentaire>()
        for (k in o.keys()) {
            val c = o.optJSONObject(k) ?: continue
            res += Commentaire(
                id = c.optInt("id_commentaire"),
                date = c.optString("date_commentaire"),
                auteur = c.optString("auteur_commentaire").ifBlank { "Anonyme" },
                texte = c.optString("texte_commentaire").trim(),
                photo = c.optString("photo-reduite").ifBlank { c.optString("photo-vignette") }.takeIf { it.isNotBlank() }?.let(::absolu),
                photoGrande = c.optString("photo-originale").takeIf { it.isNotBlank() }?.let(::absolu),
            )
        }
        return res.sortedByDescending { it.date }
    }

    suspend fun massifs(): List<Massif> {
        val o = JSONObject(get("$WRI/polygones?type_polygon=1&format=geojson"))
        val feats = o.optJSONArray("features") ?: return emptyList()
        val res = mutableListOf<Massif>()
        for (i in 0 until feats.length()) {
            val f = feats.getJSONObject(i)
            val p = f.optJSONObject("properties") ?: continue
            val polys = mutableListOf<List<Pair<Double, Double>>>()
            f.optJSONObject("geometry")?.let { g -> collecterAnneaux(g.opt("coordinates"), polys) }
            res += Massif(p.optInt("id"), p.optString("nom"), p.optString("couleur", "#3366cc"), polys)
        }
        return res.sortedBy { it.nom.lowercase(Locale.FRENCH) }
    }

    /** Parcourt récursivement un tableau de coordonnées GeoJSON et en extrait les anneaux (lat, lon). */
    private fun collecterAnneaux(c: Any?, out: MutableList<List<Pair<Double, Double>>>) {
        val arr = c as? JSONArray ?: return
        if (arr.length() == 0) return
        val first = arr.opt(0) as? JSONArray ?: return
        if (first.length() >= 2 && first.opt(0) is Number) {
            out += (0 until arr.length()).mapNotNull { j ->
                arr.optJSONArray(j)?.let { it.optDouble(1) to it.optDouble(0) }
            }
        } else for (j in 0 until arr.length()) collecterAnneaux(arr.opt(j), out)
    }

    private fun absolu(p: String) = if (p.startsWith("http")) p else "https://www.refuges.info" + (if (p.startsWith("/")) p else "/$p")

    // ---------------------------------------------------------------- OpenStreetMap

    /**
     * Client dédié à Overpass : les réponses sont gardées 7 jours dans le cache disque
     * (les points d'eau changent peu) → rechargement instantané et utilisable hors ligne.
     */
    @Volatile private var serveurOsm: String? = null

    private val clientOsm = client.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .cache(Cache(File(cacheDir, "osm"), 40L * 1024 * 1024))
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
            val r = chain.proceed(chain.request())
            if (r.isSuccessful) r.newBuilder().removeHeader("Pragma").removeHeader("Expires")
                .header("Cache-Control", "public, max-age=604800").build() else r
        }
        .build()

    /**
     * Points d'eau et abris OpenStreetMap d'une tuile de 0,1° × 0,1° (≈ 11 × 7 km), partout dans le monde :
     * fontaines, robinets, sources, puits, recharges de gourde (commerces "Refill"),
     * toilettes avec eau potable, cimetières (robinet très fréquent), abris et cabanes.
     * Requête GET identique pour une même tuile → mise en cache.
     */
    /** Copie durable d'une tuile préparée pour le hors-ligne (indépendante du cache HTTP que le système peut vider). */
    fun fichierTuile(ix: Int, iy: Int): File? = dossierHorsLigne?.let { File(it, "${ix}_$iy.json") }
    fun tuilePreparee(ix: Int, iy: Int) = fichierTuile(ix, iy)?.exists() == true

    /**
     * [sauver] : conserve la réponse dans le dossier hors ligne (préparation d'itinéraire).
     * Une tuile déjà préparée est aussi rafraîchie à chaque chargement réussi.
     */
    suspend fun osmTuile(ix: Int, iy: Int, sauver: Boolean = false): List<Point> = withContext(Dispatchers.IO) {
        val bb = String.format(Locale.US, "%.1f,%.1f,%.1f,%.1f", iy / 10.0, ix / 10.0, (iy + 1) / 10.0, (ix + 1) / 10.0)
        val q = "[out:json][timeout:25];(" +
            "node[amenity=drinking_water]($bb);" +
            "node[natural=spring]($bb);" +
            "node[man_made=water_tap]($bb);" +
            "node[man_made=water_well][drinking_water=yes]($bb);" +
            "node[amenity=water_point]($bb);" +
            "node[amenity=fountain][drinking_water=yes]($bb);" +
            "node[\"drinking_water:refill\"=yes]($bb);" +
            "nw[amenity=toilets]($bb);" +
            "nw[tourism=camp_site]($bb);" +
            "nw[shop~\"^(bakery|convenience|supermarket|general|greengrocer|farm|deli|butcher)$\"]($bb);" +
            "node[emergency=defibrillator]($bb);" +
            "node[railway~\"^(station|halt)$\"][station!=subway]($bb);" +
            "way[landuse=cemetery]($bb);" +
            "way[amenity=grave_yard]($bb);" +
            "node[amenity=shelter]($bb);" +
            "nw[tourism=wilderness_hut]($bb);" +
            "nw[tourism=alpine_hut]($bb);" +
            ");out tags center 4000;"
        var derniere: IOException? = null
        // on commence par le dernier serveur qui a fonctionné
        val ordre = OVERPASS.sortedByDescending { it == serveurOsm }
        for (serveur in ordre) {
            val url = serveur.toHttpUrl().newBuilder().addQueryParameter("data", q).build()
            try {
                val txt = clientOsm.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    r.body!!.string()
                }
                // certains serveurs renvoient une page d'erreur HTML avec le code 200
                if (!txt.trimStart().startsWith("{") || !txt.contains("\"elements\"")) throw IOException("réponse invalide")
                serveurOsm = serveur
                fichierTuile(ix, iy)?.let { f ->
                    if (sauver || f.exists()) runCatching { f.parentFile?.mkdirs(); f.writeText(txt) }
                }
                return@withContext parseOsm(txt)
            } catch (e: IOException) { derniere = e }
        }
        // Hors ligne : tuile préparée pour l'itinéraire
        if (!sauver) fichierTuile(ix, iy)?.takeIf { it.exists() }?.let { f ->
            runCatching { return@withContext parseOsm(f.readText()) }
        }
        // Dernier recours : réponse déjà en cache, même ancienne (hors ligne)
        for (serveur in OVERPASS) {
            val url = serveur.toHttpUrl().newBuilder().addQueryParameter("data", q).build()
            runCatching {
                clientOsm.newCall(Request.Builder().url(url).cacheControl(okhttp3.CacheControl.FORCE_CACHE).build()).execute().use { r ->
                    if (r.isSuccessful) {
                        val txt = r.body!!.string()
                        if (sauver) fichierTuile(ix, iy)?.let { f -> runCatching { f.parentFile?.mkdirs(); f.writeText(txt) } }
                        return@withContext parseOsm(txt)
                    }
                }
            }
        }
        throw derniere ?: IOException("Overpass indisponible")
    }

    // ------------------------------------------------------------ itinéraires balisés, calcul d'itinéraire, altitudes

    private val clientLong = client.newBuilder().readTimeout(200, TimeUnit.SECONDS).callTimeout(240, TimeUnit.SECONDS).build()

    /** Requête Overpass sans cache, essayée sur chaque serveur (les itinéraires longs peuvent prendre une minute). */
    private suspend fun overpass(q: String): String = withContext(Dispatchers.IO) {
        var derniere: Exception? = null
        for (serveur in OVERPASS.sortedByDescending { it == serveurOsm }) {
            try {
                // GET (mieux accepté par les serveurs et relais), POST seulement pour les très longues requêtes
                val req = if (q.length < 6000) Request.Builder().url(serveur.toHttpUrl().newBuilder().addQueryParameter("data", q).build()).build()
                    else Request.Builder().url(serveur).post(okhttp3.FormBody.Builder().add("data", q).build()).build()
                var txt = ""
                for (essai in 0..1) {
                    val code = clientLong.newCall(req).execute().use { r -> if (r.isSuccessful) { txt = r.body!!.string(); 200 } else r.code }
                    if (code == 200) break
                    // serveur saturé : on patiente un peu avant de retenter, puis on passe au suivant
                    if ((code == 429 || code == 504) && essai == 0) kotlinx.coroutines.delay(4000) else throw IOException("HTTP $code")
                }
                if (!txt.trimStart().startsWith("{") || !txt.contains("\"elements\"")) throw IOException("réponse invalide")
                serveurOsm = serveur
                return@withContext txt
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                derniere = e
            }
        }
        throw derniere ?: IOException("Overpass indisponible")
    }

    /** Villes, villages et hameaux à moins de 1,5 km de la trace (nom dans TracePt.nom, importance dans ele : 0 ville … 3 hameau). */
    suspend fun lieuxLeLong(pts: List<TracePt>): List<TracePt> {
        val json = overpass(Itineraires.requeteLocalites(pts))
        val els = JSONObject(json).optJSONArray("elements") ?: return emptyList()
        return (0 until els.length()).mapNotNull { i ->
            val e = els.getJSONObject(i); val t = e.optJSONObject("tags") ?: return@mapNotNull null
            val rang = when (t.optString("place")) { "city" -> 0.0; "town" -> 1.0; "village" -> 2.0; else -> 3.0 }
            TracePt(e.getDouble("lat"), e.getDouble("lon"), rang, t.optString("name:fr").ifBlank { t.optString("name") })
        }
    }

    suspend fun chercherItineraires(q: String): List<Itineraire> = Itineraires.parseListe(overpass(Itineraires.requeteRecherche(q)))

    suspend fun itinerairesAutour(lat: Double, lon: Double, rayonM: Int = 1500): List<Itineraire> =
        Itineraires.parseListe(overpass(Itineraires.requeteAutour(lat, lon, rayonM)))

    suspend fun traceItineraire(id: Long, nom: String): Trace {
        val json = overpass(Itineraires.requeteGeometrie(id))
        return withContext(Dispatchers.Default) { Itineraires.assembler(json, id, nom) }
    }

    /**
     * Ajoute les altitudes (modèle de terrain Copernicus via Open-Meteo, 100 points par requête)
     * aux points qui n'en ont pas. [progres] reçoit (fait, total).
     */
    suspend fun ajouterAltitudes(pts: List<TracePt>, pasM: Double = 150.0, progres: (Int, Int) -> Unit = { _, _ -> }): List<TracePt> {
        if (pts.isEmpty() || pts.all { it.ele != null }) return pts
        val idx = withContext(Dispatchers.Default) { Itineraires.echantillon(pts, pasM) }
        val alts = ArrayList<Double?>(idx.size)
        val lots = idx.chunked(100)
        lots.forEachIndexed { n, lot ->
            progres(n, lots.size)
            val r = runCatching { Itineraires.parseAltitudes(get(Itineraires.urlAltitudes(lot.map { pts[it] }))) }.getOrNull()
            // service indisponible (quota, réseau) dès le premier lot : inutile d'insister
            if (n == 0 && (r == null || r.all { it == null })) throw IOException("service d'altitude indisponible")
            alts += if (r != null && r.size == lot.size) r else List(lot.size) { null }
            if (lots.size > 5) kotlinx.coroutines.delay(150) // reste poli avec le service gratuit
        }
        progres(lots.size, lots.size)
        return withContext(Dispatchers.Default) { Itineraires.interpoler(pts, idx, alts) }
    }

    /** Altitudes pour une trace entière (segments et waypoints). */
    suspend fun ajouterAltitudes(t: Trace, progres: (Int, Int) -> Unit = { _, _ -> }): Trace {
        val tous = t.points
        if (tous.isEmpty() || tous.all { it.ele != null }) return t
        // pas adapté à la longueur : au plus ~60 requêtes (6 000 points) même pour une traversée
        val long = Geo.stats(tous).distance
        val pas = maxOf(120.0, long / 6000)
        val avec = ajouterAltitudes(tous, pas, progres)
        var k = 0
        val segs = t.segments.map { s -> s.map { avec[k++] } }
        return t.copy(segments = segs)
    }

    /**
     * Itinéraire à pied entre les points : BRouter (sentiers, profil randonnée, altitudes comprises),
     * sinon OSRM piéton (OpenStreetMap), sinon null.
     */
    suspend fun calculerItineraire(points: List<TracePt>): List<TracePt>? {
        if (points.size < 2) return points
        runCatching { return Itineraires.parseBRouter(get(Itineraires.urlBRouter(points))).takeIf { it.size >= 2 } }
        runCatching { return Itineraires.parseOsrm(get(Itineraires.urlOsrm(points))).takeIf { it.size >= 2 } }
        return null
    }

    suspend fun chercherLieu(q: String): List<Lieu> {
        val url = "https://nominatim.openstreetmap.org/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", q).addQueryParameter("format", "jsonv2")
            .addQueryParameter("limit", "10").addQueryParameter("accept-language", "fr")
            .build().toString()
        val a = JSONArray(get(url))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Lieu(o.optString("display_name"), o.optString("lat").toDouble(), o.optString("lon").toDouble())
        }
    }

    // ---------------------------------------------------------------- Météo

    suspend fun meteo(lat: Double, lon: Double, alt: Int?): Meteo {
        val url = buildString {
            append("https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f".format(Locale.US, lat, lon))
            if (alt != null) append("&elevation=$alt")
            append("&current=temperature_2m,wind_speed_10m,wind_gusts_10m,weather_code")
            append("&hourly=freezing_level_height&forecast_hours=1")
            append("&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,snowfall_sum,wind_gusts_10m_max,sunrise,sunset")
            append("&timezone=auto&forecast_days=5")
        }
        val o = JSONObject(get(url))
        val cur = o.optJSONObject("current")
        val d = o.optJSONObject("daily")
        val jours = mutableListOf<MeteoJour>()
        if (d != null) {
            val dates = d.getJSONArray("time")
            for (i in 0 until dates.length()) jours += MeteoJour(
                date = dates.getString(i),
                code = d.getJSONArray("weather_code").optInt(i),
                tMin = d.getJSONArray("temperature_2m_min").optDouble(i),
                tMax = d.getJSONArray("temperature_2m_max").optDouble(i),
                pluie = d.getJSONArray("precipitation_sum").optDouble(i),
                neige = d.getJSONArray("snowfall_sum").optDouble(i),
                rafales = d.getJSONArray("wind_gusts_10m_max").optDouble(i),
                lever = d.getJSONArray("sunrise").optString(i).substringAfter('T'),
                coucher = d.getJSONArray("sunset").optString(i).substringAfter('T'),
            )
        }
        val iso = o.optJSONObject("hourly")?.optJSONArray("freezing_level_height")?.optDouble(0)
        return Meteo(
            cur?.optDouble("temperature_2m"), cur?.optDouble("wind_speed_10m"),
            cur?.optDouble("wind_gusts_10m"), cur?.optInt("weather_code"),
            iso?.takeIf { !it.isNaN() }, jours,
        )
    }

    companion object {
        const val WRI = "https://www.refuges.info/api"
        /** Serveur principal + miroirs publics, essayés dans l'ordre. */
        val OVERPASS = listOf(
            "https://overpass.openstreetmap.fr/api/interpreter",
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
            "https://overpass.private.coffee/api/interpreter",
        )

        fun parseOsm(txt: String): List<Point> {
            val els = JSONObject(txt).optJSONArray("elements") ?: JSONArray()
            val res = ArrayList<Point>(els.length())
            for (i in 0 until els.length()) {
                val e = els.getJSONObject(i)
                val t = e.optJSONObject("tags") ?: continue
                val lat = if (e.has("lat")) e.optDouble("lat") else e.optJSONObject("center")?.optDouble("lat") ?: continue
                val lon = if (e.has("lon")) e.optDouble("lon") else e.optJSONObject("center")?.optDouble("lon") ?: continue
                fun tag(k: String) = t.optString(k).takeIf { it.isNotBlank() }
                val potable = tag("drinking_water")
                val cimetiere = tag("landuse") == "cemetery" || tag("amenity") == "grave_yard"
                val eau = tag("amenity") in setOf("drinking_water", "water_point", "fountain") || tag("natural") == "spring" ||
                    tag("man_made") in setOf("water_tap", "water_well") || tag("drinking_water:refill") == "yes" ||
                    (tag("amenity") == "toilets" && potable == "yes")
                val (typeId, typeNom) = when {
                    cimetiere -> -1 to "Cimetière"
                    eau && potable == "no" -> -2 to "Eau non potable"
                    tag("drinking_water:refill") == "yes" -> 23 to "Recharge de gourde (commerce)"
                    tag("amenity") == "toilets" && potable == "yes" -> 23 to "Toilettes publiques (eau potable)"
                    tag("amenity") == "toilets" -> -7 to "Toilettes publiques"
                    tag("tourism") == "camp_site" && (tag("backcountry") == "yes" || tag("camp_site") in setOf("basic", "backcountry") ||
                        (tag("fee") == "no" && tag("capacity")?.toIntOrNull()?.let { it <= 10 } == true)) -> -4 to "Aire de bivouac"
                    tag("tourism") == "camp_site" -> -3 to "Camping"
                    tag("shop") != null -> -5 to when (tag("shop")) {
                        "bakery" -> "Boulangerie"; "convenience" -> "Supérette"; "supermarket" -> "Supermarché"
                        "greengrocer" -> "Primeur"; "farm" -> "Vente à la ferme"; "deli" -> "Épicerie fine"
                        "butcher" -> "Boucherie"; else -> "Épicerie"
                    }
                    tag("emergency") == "defibrillator" -> -6 to "Défibrillateur (DEA)"
                    tag("railway") == "halt" -> -8 to "Halte ferroviaire"
                    tag("railway") == "station" -> -8 to "Gare"
                    tag("amenity") == "drinking_water" -> 23 to "Fontaine d'eau potable"
                    tag("amenity") == "fountain" -> 23 to "Fontaine (eau potable)"
                    tag("natural") == "spring" -> 23 to "Source"
                    tag("man_made") == "water_tap" -> 23 to "Robinet"
                    tag("man_made") == "water_well" -> 23 to "Puits (eau potable)"
                    tag("amenity") == "water_point" -> 23 to "Point d'eau"
                    tag("tourism") == "alpine_hut" -> 10 to "Refuge"
                    tag("tourism") == "wilderness_hut" -> 7 to "Cabane"
                    tag("amenity") == "shelter" -> 29 to "Abri"
                    else -> continue
                }
                val infos = buildList {
                    when {
                        cimetiere -> add(InfoComp("potable", "Eau", "Robinet souvent présent (arrosage) – potabilité à vérifier sur place"))
                        potable == "yes" || tag("amenity") == "drinking_water" -> add(InfoComp("potable", "Eau potable", "Oui"))
                        potable == "no" -> add(InfoComp("potable", "Eau potable", "Non – à filtrer / traiter"))
                        potable == "conditional" -> add(InfoComp("potable", "Eau potable", "Sous conditions"))
                        eau -> add(InfoComp("potable", "Eau potable", "Non indiqué – à traiter par précaution"))
                    }
                    tag("defibrillator:location")?.let { add(InfoComp("emplacement", "Emplacement", it)) }
                    tag("indoor")?.let { add(InfoComp("interieur", "À l'intérieur", if (it == "yes") "Oui (accès selon horaires du bâtiment)" else if (it == "no") "Non (accessible en extérieur)" else it)) }
                    tag("tents")?.let { add(InfoComp("tentes", "Tentes", if (it == "yes") "Autorisées" else if (it == "no") "Non" else it)) }
                    tag("toilets:disposal")?.let { add(InfoComp("wc", "Type", it)) }
                    tag("wheelchair")?.let { add(InfoComp("pmr", "Accès fauteuil", if (it == "yes") "Oui" else if (it == "no") "Non" else it)) }
                    tag("website")?.let { add(InfoComp("site", "Site web", it)) }
                    tag("seasonal")?.let { add(InfoComp("saison", "Saisonnier", if (it == "yes") "Oui (coupé en hiver ?)" else it)) }
                    tag("opening_hours")?.let { add(InfoComp("horaires", "Horaires", it)) }
                    tag("fee")?.let { add(InfoComp("payant", "Payant", if (it == "no") "Non" else if (it == "yes") "Oui" else it)) }
                    tag("access")?.let { add(InfoComp("acces", "Accès", it)) }
                    tag("bottle")?.let { add(InfoComp("bouteille", "Remplissage de gourde", if (it == "yes") "Oui" else it)) }
                    tag("capacity")?.let { add(InfoComp("places", "Places", it)) }
                    tag("fireplace")?.let { add(InfoComp("feu", "Foyer", it)) }
                    tag("operator")?.let { add(InfoComp("gestion", "Gestionnaire", it)) }
                }
                val type = e.optString("type", "node")
                val osmId = e.optLong("id")
                val nomCommerce = if (tag("drinking_water:refill") == "yes") tag("name") else null
                res += Point(
                    // identifiant négatif stable pour ne pas entrer en collision avec refuges.info
                    id = -(((type + osmId).hashCode().toLong() and 0x3fffffff).toInt() + 1),
                    nom = tag("name")?.let { if (cimetiere) "Cimetière – $it".replace("Cimetière – Cimetière", "Cimetière") else it }
                        ?: nomCommerce ?: typeNom,
                    lat = lat, lon = lon,
                    alt = tag("ele")?.toDoubleOrNull()?.toInt(),
                    typeId = typeId, typeNom = "$typeNom (OSM)",
                    lien = "https://www.openstreetmap.org/$type/$osmId",
                    remarque = tag("description") ?: tag("note"),
                    infos = infos, osm = true, complet = true,
                )
            }
            return res
        }
        const val USER_AGENT = "Kataphygiotaku-Android/" + info.rando.refuges.BuildConfig.VERSION_NAME

        fun parseFeatures(json: String, complet: Boolean): List<Point> {
            val feats = JSONObject(json).optJSONArray("features") ?: return emptyList()
            val res = ArrayList<Point>(feats.length())
            for (i in 0 until feats.length()) {
                val f = feats.optJSONObject(i) ?: continue
                parseFeature(f, complet)?.let(res::add)
            }
            return res
        }

        private fun JSONObject.valeur(cle: String): String? =
            optJSONObject(cle)?.optString("valeur")?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

        fun parseFeature(f: JSONObject, complet: Boolean): Point? {
            val p = f.optJSONObject("properties") ?: return null
            if (p.has("cluster")) return null
            val c = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return null
            val type = p.optJSONObject("type")
            val coord = p.optJSONObject("coord")
            val id = p.optInt("id", f.optInt("id"))
            val infos = mutableListOf<InfoComp>()
            p.optJSONObject("info_comp")?.let { ic ->
                for (k in ic.keys()) {
                    val v = ic.optJSONObject(k) ?: continue
                    val val_ = v.optString("valeur").trim()
                    if (val_.isNotEmpty()) infos += InfoComp(k, v.optString("nom", k), val_)
                }
            }
            return Point(
                id = id,
                nom = p.optString("nom").ifBlank { "Sans nom" },
                lat = c.optDouble(1), lon = c.optDouble(0),
                alt = coord?.opt("alt")?.toString()?.toDoubleOrNull()?.toInt()?.takeIf { it != 0 },
                typeId = type?.optInt("id") ?: 0,
                typeNom = type?.optString("valeur").orEmpty(),
                lien = p.optString("lien").ifBlank { "https://www.refuges.info/point/$id" },
                etat = p.valeur("etat"),
                etatId = p.optJSONObject("etat")?.optString("id")?.takeIf { it.isNotBlank() && it != "null" },
                places = p.valeur("places"),
                proprio = p.valeur("proprio"),
                remarque = p.valeur("remarque"),
                acces = p.valeur("acces"),
                dateCreation = p.optJSONObject("date")?.optString("creation")?.takeIf { it.isNotBlank() },
                dateModif = p.optJSONObject("date")?.optString("derniere_modif")?.takeIf { it.isNotBlank() },
                infos = infos,
                complet = complet,
            )
        }
    }
}
