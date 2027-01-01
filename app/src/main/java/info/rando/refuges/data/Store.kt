package info.rando.refuges.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Stockage local en JSON :
 *  - favoris (fiches complètes, consultables hors ligne)
 *  - points téléchargés pour le hors-ligne
 *  - traces GPX importées (copie du fichier, supprimable)
 */
class Store(private val dir: File) {
    private val fFavoris = File(dir, "favoris.json")
    private val fHorsLigne = File(dir, "hors_ligne.json")
    private val dTraces = File(dir, "traces").apply { mkdirs() }

    @Synchronized fun favoris(): List<Point> = lire(fFavoris)
    @Synchronized fun setFavoris(l: List<Point>) = ecrire(fFavoris, l)
    @Synchronized fun horsLigne(): List<Point> = lire(fHorsLigne)
    @Synchronized fun setHorsLigne(l: List<Point>) = ecrire(fHorsLigne, l)

    // ---- traces GPX
    fun traces(): List<Trace> = dTraces.listFiles { f -> f.extension == "gpx" }.orEmpty()
        .sortedByDescending { it.lastModified() }
        .mapNotNull { f ->
            runCatching { Gpx.lire(f.readText(), f.nameWithoutExtension, f.nameWithoutExtension) }.getOrNull()
                ?.let { t -> nomTrace(t.id)?.let { n -> t.copy(nom = n) } ?: t }
        }

    fun ajouterTrace(contenu: String, nomFichier: String): Trace {
        val id = "t" + System.currentTimeMillis()
        val trace = Gpx.lire(contenu, id, nomFichier.removeSuffix(".gpx").removeSuffix(".GPX"))
        File(dTraces, "$id.gpx").writeText(contenu)
        File(dTraces, "$id.nom").writeText(trace.nom)
        return trace
    }

    /** Itinéraires préparés pour le hors-ligne : id de trace → résumé. */
    data class Preparation(val date: Long, val tuiles: Int, val pointsOsm: Int, val refuges: Int, val carte: Int, val margeKm: Double)

    private val fPreparations = File(dir, "preparations.json")

    @Synchronized fun preparations(): Map<String, Preparation> = runCatching {
        val o = JSONObject(fPreparations.readText())
        o.keys().asSequence().associateWith { k ->
            val p = o.getJSONObject(k)
            Preparation(p.getLong("date"), p.getInt("tuiles"), p.getInt("pointsOsm"), p.getInt("refuges"), p.optInt("carte"), p.optDouble("marge", 2.0))
        }
    }.getOrDefault(emptyMap())

    @Synchronized fun setPreparation(id: String, p: Preparation?) {
        val o = runCatching { JSONObject(fPreparations.readText()) }.getOrDefault(JSONObject())
        if (p == null) o.remove(id) else o.put(id, JSONObject().put("date", p.date).put("tuiles", p.tuiles).put("pointsOsm", p.pointsOsm)
            .put("refuges", p.refuges).put("carte", p.carte).put("marge", p.margeKm))
        fPreparations.writeText(o.toString())
    }

    fun nomTrace(id: String): String? = File(dTraces, "$id.nom").takeIf { it.exists() }?.readText()

    /** Réécrit le GPX d'une trace existante (étapes ajoutées, altitudes…). */
    fun remplacerTrace(id: String, contenu: String) {
        File(dTraces, "$id.gpx").writeText(contenu)
    }

    fun supprimerTrace(id: String) {
        File(dTraces, "$id.gpx").delete()
        File(dTraces, "$id.nom").delete()
    }

    // ---- sérialisation
    private fun lire(f: File): List<Point> = runCatching {
        val a = JSONArray(f.readText())
        (0 until a.length()).map { versPoint(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun ecrire(f: File, l: List<Point>) {
        val a = JSONArray()
        l.forEach { a.put(versJson(it)) }
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(f)
    }

    private fun versJson(p: Point) = JSONObject().apply {
        put("id", p.id); put("nom", p.nom); put("lat", p.lat); put("lon", p.lon)
        p.alt?.let { put("alt", it) }
        put("typeId", p.typeId); put("typeNom", p.typeNom); put("lien", p.lien)
        put("etat", p.etat); put("etatId", p.etatId); put("places", p.places); put("proprio", p.proprio)
        put("remarque", p.remarque); put("acces", p.acces)
        put("dateCreation", p.dateCreation); put("dateModif", p.dateModif)
        put("osm", p.osm); put("complet", p.complet)
        put("infos", JSONArray().apply {
            p.infos.forEach { put(JSONObject().put("c", it.cle).put("n", it.nom).put("v", it.valeur)) }
        })
    }

    private fun JSONObject.s(k: String) = if (isNull(k)) null else optString(k).takeIf { it.isNotEmpty() }

    private fun versPoint(o: JSONObject): Point {
        val infos = o.optJSONArray("infos")?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { InfoComp(it.optString("c"), it.optString("n"), it.optString("v")) }
        }.orEmpty()
        return Point(
            id = o.getInt("id"), nom = o.optString("nom"), lat = o.getDouble("lat"), lon = o.getDouble("lon"),
            alt = if (o.has("alt")) o.getInt("alt") else null,
            typeId = o.optInt("typeId"), typeNom = o.optString("typeNom"), lien = o.optString("lien"),
            etat = o.s("etat"), etatId = o.s("etatId"), places = o.s("places"), proprio = o.s("proprio"),
            remarque = o.s("remarque"), acces = o.s("acces"),
            dateCreation = o.s("dateCreation"), dateModif = o.s("dateModif"),
            infos = infos, osm = o.optBoolean("osm"), complet = o.optBoolean("complet"),
        )
    }
}
