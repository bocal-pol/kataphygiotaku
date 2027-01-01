package info.rando.refuges

import kotlin.math.roundToInt
import info.rando.refuges.data.TypeParcours
import info.rando.refuges.data.Itineraires
import info.rando.refuges.data.Itineraire
import android.app.Application
import android.location.Location
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import info.rando.refuges.data.*
import info.rando.refuges.util.Geo
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Cible(val lat: Double, val lon: Double, val zoom: Double, val n: Long = System.nanoTime())

/** Avancement de la préparation hors ligne d'un itinéraire. */
data class EtatPreparation(val traceId: String, val etape: String, val fait: Int, val total: Int)

data class Fiche(
    val point: Point? = null,
    val chargement: Boolean = true,
    val erreur: String? = null,
    val horsLigne: Boolean = false,
    val commentaires: List<Commentaire>? = null,
    val meteo: Meteo? = null,
    val meteoErreur: String? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val api = Api(app.cacheDir, java.io.File(app.filesDir, "osm_hors_ligne"))
    val store = Store(app.filesDir)

    val position = MutableStateFlow<Location?>(null)
    val boussole = MutableStateFlow<Float?>(null)

    /** Catégories affichées (filtres). */
    val filtres = MutableStateFlow(Categorie.entries.toSet() - Categorie.SERVICES)

    val pointsCarte = MutableStateFlow<List<Point>>(emptyList())
    val osmCarte = MutableStateFlow<List<Point>>(emptyList())
    val chargementCarte = MutableStateFlow(false)
    val coucheOsm = MutableStateFlow(true)
    val coucheMassifs = MutableStateFlow(false)
    /** Texte d'état du chargement des points d'eau OSM (affiché sur la carte et dans « Proches »). */
    val etatOsm = MutableStateFlow<String?>(null)
    private val tuilesOsm = java.util.concurrent.ConcurrentHashMap<Long, List<Point>>()
    private val limiteOsm = kotlinx.coroutines.sync.Semaphore(2) // Overpass : 2 requêtes simultanées max

    val proches = MutableStateFlow<List<Point>>(emptyList())
    val chargementProches = MutableStateFlow(false)
    val rayonKm = MutableStateFlow(5.0)

    val favoris = MutableStateFlow(store.favoris())
    val horsLigne = MutableStateFlow(store.horsLigne())
    val traces = MutableStateFlow<List<Trace>>(emptyList())
    val tracesVisibles = MutableStateFlow<Set<String>>(emptySet())

    val massifs = MutableStateFlow<List<Massif>>(emptyList())
    val chargementMassifs = MutableStateFlow(false)

    val fiche = MutableStateFlow(Fiche())
    val message = MutableStateFlow<String?>(null)
    val cible = MutableStateFlow<Cible?>(null)
    val selection = MutableStateFlow<Point?>(null)
    /** Fiche demandée depuis le widget. */
    val ficheDemandee = MutableStateFlow<Int?>(null)
    /** Onglet demandé depuis une notification (ex. « traces »). */
    val ongletDemande = MutableStateFlow<String?>(null)

    /** Point de départ pour « Me ramener au départ ». */
    val depart = info.rando.refuges.util.Depart.depart
    val enregistrement = info.rando.refuges.enregistrement.Enregistrement.etat
    private var departAuto = false

    // ---- itinéraires balisés et parcours créés à la main
    val itinResultats = MutableStateFlow<List<Itineraire>?>(null)
    val itinChargement = MutableStateFlow(false)
    val itinErreur = MutableStateFlow<String?>(null)
    val itinTitre = MutableStateFlow("")
    /** Texte d'avancement pendant un import / un calcul (null = rien en cours). */
    val travail = MutableStateFlow<String?>(null)
    /** Trace à ouvrir dans l'onglet Traces (après un import ou une création). */
    val traceAOuvrir = MutableStateFlow<String?>(null)
    /** Recherche d'itinéraires demandée depuis la carte (appui long). */
    val itinAutourDemande = MutableStateFlow<Pair<Double, Double>?>(null)
    private var jobItin: Job? = null

    val preparations = MutableStateFlow(store.preparations())
    val preparation = MutableStateFlow<EtatPreparation?>(null)
    private var jobPreparation: Job? = null

    private val _hors = MutableStateFlow(false)
    val modeHorsLigne = _hors.asStateFlow()

    init {
        info.rando.refuges.util.Depart.charger(app)
        // le premier point enregistré devient le point de départ
        viewModelScope.launch {
            enregistrement.collect { e ->
                if (departAuto && e.points.isNotEmpty()) {
                    departAuto = false
                    val p = e.points.first()
                    info.rando.refuges.util.Depart.definir(getApplication(), p.lat, p.lon, "Début de l'enregistrement")
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val t = store.traces()
            traces.value = t
            tracesVisibles.value = t.map { it.id }.toSet()
        }
    }

    fun info(m: String) { message.value = m }

    // ------------------------------------------------------------ carte

    private var jobCarte: Job? = null
    private var jobOsm: Job? = null

    fun zoneVisible(b: Bbox, zoom: Double) {
        jobCarte?.cancel()
        jobCarte = viewModelScope.launch {
            delay(450) // anti-rebond pendant que l'on déplace la carte
            if (zoom < 8) { pointsCarte.value = locaux(b); return@launch }
            chargementCarte.value = true
            try {
                pointsCarte.value = api.pointsBbox(b, nb = if (zoom < 11) 250 else 600)
                _hors.value = false
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                pointsCarte.value = locaux(b)
                if (!_hors.value) info("Pas de réseau : affichage des données hors ligne")
                _hors.value = true
            } finally { chargementCarte.value = false }
        }
        chargerOsm(b, zoom)
    }

    private var derniereZone: Pair<Bbox, Double>? = null

    fun rechargerOsm() { derniereZone?.let { (b, z) -> chargerOsm(b, z) } }

    private fun chargerOsm(b: Bbox, zoom: Double) {
        derniereZone = b to zoom
        jobOsm?.cancel()
        if (!coucheOsm.value) { osmCarte.value = emptyList(); etatOsm.value = null; return }
        if (zoom < 11.5) { osmCarte.value = emptyList(); etatOsm.value = "💧 Zoomez pour voir l'eau et les services"; return }
        val tuiles = tuilesDe(b, (b.sud + b.nord) / 2, (b.ouest + b.est) / 2)
        if (tuiles.size > 16) { etatOsm.value = "💧 Zoomez pour voir l'eau et les services"; return }
        jobOsm = viewModelScope.launch {
            delay(300)
            chargerTuiles(tuiles) { pts -> osmCarte.value = pts }
        }
    }

    /** Tuiles 0,1° couvrant la zone, les plus proches du centre d'abord. */
    private fun tuilesDe(b: Bbox, lat: Double, lon: Double): List<Pair<Int, Int>> {
        val x0 = kotlin.math.floor(b.ouest * 10).toInt(); val x1 = kotlin.math.floor(b.est * 10).toInt()
        val y0 = kotlin.math.floor(b.sud * 10).toInt(); val y1 = kotlin.math.floor(b.nord * 10).toInt()
        val l = mutableListOf<Pair<Int, Int>>()
        for (x in x0..x1) for (y in y0..y1) l += x to y
        return l.sortedBy { (x, y) -> Geo.distance(lat, lon, (y + .5) / 10, (x + .5) / 10) }
    }

    /** Charge les tuiles progressivement ; [maj] reçoit les points déjà disponibles à chaque tuile terminée. */
    private suspend fun chargerTuiles(tuiles: List<Pair<Int, Int>>, maj: (List<Point>) -> Unit) {
        fun cle(t: Pair<Int, Int>) = (t.first.toLong() shl 32) or (t.second.toLong() and 0xffffffffL)
        fun dispo() = tuiles.flatMap { tuilesOsm[cle(it)].orEmpty() }
        val manquantes = tuiles.filter { !tuilesOsm.containsKey(cle(it)) }
        maj(dispo())
        if (manquantes.isEmpty()) { etatOsm.value = "💧 ${dispo().size} points OSM"; return }
        var erreurs = 0; var faites = tuiles.size - manquantes.size
        etatOsm.value = "💧 Chargement des points OSM… $faites/${tuiles.size}"
        kotlinx.coroutines.coroutineScope {
            manquantes.forEach { t ->
                launch {
                    limiteOsm.acquire()
                    try {
                        tuilesOsm[cle(t)] = api.osmTuile(t.first, t.second)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        erreurs++
                    } finally { limiteOsm.release() }
                    faites++
                    maj(dispo())
                    etatOsm.value = "💧 Chargement des points OSM… $faites/${tuiles.size}"
                }
            }
        }
        etatOsm.value = if (erreurs == 0) "💧 ${dispo().size} points OSM"
            else "⚠ OpenStreetMap : serveur indisponible ($erreurs zone(s)) – toucher pour réessayer"
    }

    private fun locaux(b: Bbox): List<Point> =
        (horsLigne.value + favoris.value).distinctBy { it.id }.filter { b.contient(it.lat, it.lon) }

    fun centrer(lat: Double, lon: Double, zoom: Double = 15.0) { cible.value = Cible(lat, lon, zoom) }

    fun chargerMassifs() {
        if (massifs.value.isNotEmpty() || chargementMassifs.value) return
        viewModelScope.launch {
            chargementMassifs.value = true
            try { massifs.value = api.massifs() } catch (e: Exception) { info("Massifs indisponibles : ${e.message}") }
            chargementMassifs.value = false
        }
    }

    // ------------------------------------------------------------ à proximité

    private var jobProchesOsm: Job? = null

    fun chargerProches() {
        val pos = position.value ?: return
        val lat = pos.latitude; val lon = pos.longitude
        val rayonM = rayonKm.value * 1000
        val b = Geo.bboxAutour(lat, lon, rayonKm.value)
        fun trier(l: List<Point>) = l.distinctBy { it.id }
            .filter { Geo.distance(lat, lon, it.lat, it.lon) <= rayonM }
            .sortedBy { Geo.distance(lat, lon, it.lat, it.lon) }
        var wri: List<Point> = emptyList()
        var osm: List<Point> = emptyList()
        jobProchesOsm?.cancel()
        viewModelScope.launch {
            chargementProches.value = true
            wri = try {
                api.pointsBbox(b, nb = 500, complet = true).also { _hors.value = false }
            } catch (e: Exception) {
                _hors.value = true
                info("Pas de réseau : recherche dans les données hors ligne")
                locaux(b)
            }
            proches.value = trier(wri + osm)
            chargementProches.value = false
            TakuWidget.publier(getApplication(), lat, lon, proches.value)
        }
        if (coucheOsm.value) jobProchesOsm = viewModelScope.launch {
            // au-delà de 10 km, l'eau OSM est limitée aux 10 km les plus proches (trop de requêtes sinon)
            val bOsm = Geo.bboxAutour(lat, lon, minOf(rayonKm.value, 10.0))
            chargerTuiles(tuilesDe(bOsm, lat, lon)) { pts -> osm = pts; proches.value = trier(wri + osm) }
            TakuWidget.publier(getApplication(), lat, lon, proches.value)
        } else etatOsm.value = null
    }

    // ------------------------------------------------------------ fiche

    fun ouvrirFiche(p: Point) {
        fiche.value = Fiche(point = p, chargement = !p.osm)
        if (p.osm) { chargerMeteo(p); return }
        viewModelScope.launch {
            val local = (favoris.value + horsLigne.value).firstOrNull { it.id == p.id && it.complet }
            try {
                val complet = api.point(p.id) ?: p
                fiche.update { it.copy(point = complet, chargement = false) }
                // mise à jour du favori avec les données fraîches
                if (favoris.value.any { it.id == p.id }) setFav(favoris.value.map { if (it.id == p.id) complet else it })
            } catch (e: Exception) {
                fiche.update { it.copy(point = local ?: p, chargement = false, horsLigne = true,
                    erreur = if (local == null) "Hors ligne : fiche détaillée indisponible" else null) }
            }
            try {
                val c = api.commentaires(p.id)
                fiche.update { it.copy(commentaires = c) }
            } catch (_: Exception) { fiche.update { it.copy(commentaires = emptyList()) } }
        }
        chargerMeteo(p)
    }

    fun ouvrirFicheId(id: Int) {
        val connu = (pointsCarte.value + proches.value + favoris.value + horsLigne.value).firstOrNull { it.id == id }
        if (connu != null) { ouvrirFiche(connu); return }
        fiche.value = Fiche()
        viewModelScope.launch {
            try { api.point(id)?.let { ouvrirFiche(it) } ?: fiche.update { it.copy(chargement = false, erreur = "Point introuvable") } }
            catch (e: Exception) { fiche.update { it.copy(chargement = false, erreur = "Erreur réseau : ${e.message}") } }
        }
    }

    private fun chargerMeteo(p: Point) = viewModelScope.launch {
        try { val m = api.meteo(p.lat, p.lon, p.alt); fiche.update { if (it.point?.id == p.id) it.copy(meteo = m) else it } }
        catch (e: Exception) { fiche.update { it.copy(meteoErreur = "Météo indisponible hors ligne") } }
    }

    // ------------------------------------------------------------ favoris / hors ligne

    fun estFavori(id: Int) = favoris.value.any { it.id == id }

    fun basculerFavori(p: Point) {
        if (estFavori(p.id)) { setFav(favoris.value.filter { it.id != p.id }); info("Retiré des favoris") }
        else { setFav(favoris.value + p); info("Ajouté aux favoris (disponible hors ligne)") }
    }

    private fun setFav(l: List<Point>) {
        favoris.value = l
        viewModelScope.launch(Dispatchers.IO) { store.setFavoris(l) }
    }

    fun telechargerZone(b: Bbox) {
        viewModelScope.launch {
            info("Téléchargement des points de la zone…")
            try {
                val pts = api.pointsBbox(b, nb = 3000, complet = true)
                val fusion = (pts + horsLigne.value).distinctBy { it.id }
                horsLigne.value = fusion
                withContext(Dispatchers.IO) { store.setHorsLigne(fusion) }
                info("${pts.size} points enregistrés pour le hors-ligne")
            } catch (e: Exception) { info("Échec du téléchargement : ${e.message}") }
        }
    }

    fun telechargerMassif(m: Massif) {
        viewModelScope.launch {
            info("Téléchargement du massif ${m.nom}…")
            try {
                val pts = api.pointsMassif(m.id)
                val fusion = (pts + horsLigne.value).distinctBy { it.id }
                horsLigne.value = fusion
                withContext(Dispatchers.IO) { store.setHorsLigne(fusion) }
                info("${pts.size} points du massif enregistrés hors ligne")
            } catch (e: Exception) { info("Échec : ${e.message}") }
        }
    }

    fun viderHorsLigne() {
        horsLigne.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            java.io.File(getApplication<Application>().filesDir, "osm_hors_ligne").deleteRecursively()
            preparations.value.keys.forEach { store.setPreparation(it, null) }
            preparations.value = emptyMap()
        }
        viewModelScope.launch(Dispatchers.IO) { store.setHorsLigne(emptyList()) }
        info("Données hors ligne supprimées")
    }

    // ------------------------------------------------------------ traces GPX

    fun importerGpx(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            try {
                val (texte, nom) = withContext(Dispatchers.IO) {
                    val n = ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (i >= 0 && c.moveToFirst()) c.getString(i) else null
                    } ?: uri.lastPathSegment ?: "Trace"
                    val t = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                    t to n
                }
                val trace = withContext(Dispatchers.IO) { store.ajouterTrace(texte, nom) }
                traces.value = listOf(trace) + traces.value
                tracesVisibles.update { it + trace.id }
                val pts = trace.points.ifEmpty { trace.waypoints }
                val b = Geo.bboxTrace(pts, 0.0)
                centrer((b.sud + b.nord) / 2, (b.ouest + b.est) / 2, 12.0)
                info("Trace « ${trace.nom} » importée")
            } catch (e: Exception) { info("Import impossible : ${e.message}") }
        }
    }

    fun supprimerTrace(t: Trace) {
        viewModelScope.launch(Dispatchers.IO) { store.supprimerTrace(t.id); store.setPreparation(t.id, null) }
        preparations.update { it - t.id }
        traces.update { l -> l.filter { it.id != t.id } }
        tracesVisibles.update { it - t.id }
        info("Trace « ${t.nom} » supprimée")
    }

    // ------------------------------------------------------------ itinéraires balisés (GR, Compostelle…)

    fun chercherItineraires(q: String) {
        if (q.isBlank()) return
        lancerRechercheItin(if (Itineraires.estCompostelle(q)) "Chemins de Compostelle" else "« ${q.trim()} »") { api.chercherItineraires(q) }
    }

    fun itinerairesAutour(lat: Double, lon: Double, libelle: String = "Autour de vous") =
        lancerRechercheItin(libelle) { api.itinerairesAutour(lat, lon, 1500) }

    fun itinerairesAutourDeMoi() {
        val p = position.value ?: run { info("Position GPS pas encore disponible"); return }
        itinerairesAutour(p.latitude, p.longitude)
    }

    private fun lancerRechercheItin(titre: String, f: suspend () -> List<Itineraire>) {
        jobItin?.cancel()
        itinTitre.value = titre; itinErreur.value = null; itinChargement.value = true
        jobItin = viewModelScope.launch {
            try {
                val l = f()
                val p = position.value
                itinResultats.value = if (p != null) Itineraires.trierParProximite(l, p.latitude, p.longitude) else l
            }
            catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                itinErreur.value = "OpenStreetMap ne répond pas : vérifiez la connexion et réessayez."
                itinResultats.value = null
            } finally { itinChargement.value = false }
        }
    }

    /** Télécharge le tracé d'un itinéraire balisé, ajoute les altitudes et l'enregistre comme trace. */
    // ---- sentiers touchés sur la carte
    val sentiersIci = MutableStateFlow<List<Itineraire>?>(null)
    val sentiersIciChargement = MutableStateFlow(false)
    private var jobSentiersIci: Job? = null

    /** Itinéraires balisés qui passent à moins de [rayonM] du point touché sur la carte. */
    fun chercherSentiersIci(lat: Double, lon: Double, rayonM: Int) {
        jobSentiersIci?.cancel()
        sentiersIci.value = null; sentiersIciChargement.value = true
        jobSentiersIci = viewModelScope.launch {
            try {
                // les plus locaux d'abord : ce sont souvent ceux qu'on cherche en touchant un chemin précis
                sentiersIci.value = api.itinerairesAutour(lat, lon, rayonM)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                sentiersIci.value = emptyList(); info("OpenStreetMap ne répond pas : réessayez dans un instant")
            } finally { sentiersIciChargement.value = false }
        }
    }

    fun fermerSentiersIci() { jobSentiersIci?.cancel(); sentiersIci.value = null; sentiersIciChargement.value = false }

    /**
     * [ouvrir] : afficher ensuite la trace dans l'onglet Traces ; sinon (depuis la carte) on reste sur la carte,
     * centrée sur l'itinéraire ajouté.
     */
    fun importerItineraire(it: Itineraire, ouvrir: Boolean = true) {
        if (travail.value != null) { info("Un téléchargement est déjà en cours"); return }
        viewModelScope.launch {
            try {
                travail.value = "Tracé de « ${it.titre} »…"
                var t = api.traceItineraire(it.id, it.titre)
                if (t.points.size < 2) { info("Cet itinéraire n'a pas encore de tracé dans OpenStreetMap"); return@launch }
                var sansAlt = false
                t = try { api.ajouterAltitudes(t) { n, tot -> travail.value = "Altitudes… ${if (tot > 0) 100 * n / tot else 0} %" } }
                    catch (e: java.io.IOException) { sansAlt = true; t }
                val desc = listOfNotNull(it.ref, it.niveau?.let { n -> "itinéraire $n" }, "balisage OpenStreetMap (© contributeurs OSM)").joinToString(" · ")
                val nv = enregistrerNouvelleTrace(t, desc, ouvrir)
                if (!ouvrir) nv.points.takeIf { it.isNotEmpty() }?.let { p ->
                    val b = Geo.bboxTrace(p, 0.0)
                    val etendue = maxOf(b.nord - b.sud, (b.est - b.ouest) * 0.7)
                    val z = when { etendue > 3 -> 7.0; etendue > 1 -> 9.0; etendue > 0.3 -> 11.0; etendue > 0.1 -> 12.5; else -> 14.0 }
                    centrer((b.sud + b.nord) / 2, (b.ouest + b.est) / 2, z)
                }
                if (sansAlt) info("Altitudes indisponibles pour l'instant : réessayez plus tard avec « Ajouter les altitudes »")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                info("Téléchargement impossible : ${e.message ?: "erreur réseau"}")
            } finally { travail.value = null }
        }
    }

    private suspend fun enregistrerNouvelleTrace(t: Trace, description: String?, ouvrir: Boolean = true): Trace {
        val gpx = Itineraires.ecrireGpx(t, description)
        val nouvelle = withContext(Dispatchers.IO) { store.ajouterTrace(gpx, t.nom.replace(Regex("[\\\\/:*?\"<>|]"), " ").take(80) + ".gpx") }
        traces.update { listOf(nouvelle) + it }
        tracesVisibles.update { it + nouvelle.id }
        val s = Geo.stats(nouvelle.points)
        info("« ${nouvelle.nom} » ajoutée : ${Geo.formatDistance(s.distance)}, ${s.dPlus.roundToInt()} m de montée")
        if (ouvrir) traceAOuvrir.value = nouvelle.id
        return nouvelle
    }

    /**
     * Découpe une longue trace en étapes d'environ [kmParJour] : pour chaque étape, la ville ou le village
     * le plus proche de la trace autour du kilomètre visé devient un point d'étape (waypoint) du GPX.
     */
    fun decouperEtapes(t: Trace, kmParJour: Double) {
        if (travail.value != null) return
        viewModelScope.launch {
            try {
                travail.value = "Recherche des villes et villages le long de la trace…"
                val pts = t.points
                val lieux = api.lieuxLeLong(pts)
                val res = withContext(Dispatchers.Default) { Geo.proposerEtapes(pts, lieux, kmParJour * 1000) }
                if (res.isEmpty()) { info("Aucune localité trouvée le long de la trace"); return@launch }
                val nv = t.copy(waypoints = (t.waypoints.filter { w -> res.none { Geo.distance(it.lat, it.lon, w.lat, w.lon) < 300 } } + res))
                withContext(Dispatchers.IO) { store.remplacerTrace(t.id, Itineraires.ecrireGpx(nv)) }
                traces.update { l -> l.map { if (it.id == t.id) nv else it } }
                info("${res.size} étapes proposées : modifiez-les en important une version retouchée si besoin")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                info("Découpage impossible : ${e.message ?: "erreur réseau"}")
            } finally { travail.value = null }
        }
    }

    /** Altitudes manquantes d'une trace importée (GPX sans <ele>). */
    fun completerAltitudes(t: Trace) {
        if (travail.value != null) return
        viewModelScope.launch {
            try {
                travail.value = "Altitudes…"
                val nv = api.ajouterAltitudes(t) { n, tot -> travail.value = "Altitudes… ${if (tot > 0) 100 * n / tot else 0} %" }
                withContext(Dispatchers.IO) { store.remplacerTrace(t.id, Itineraires.ecrireGpx(nv)) }
                traces.update { l -> l.map { if (it.id == t.id) nv else it } }
                info("Altitudes ajoutées")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                info("Altitudes indisponibles : ${e.message ?: "erreur réseau"}")
            } finally { travail.value = null }
        }
    }

    /** Fusionne les traces [ids] dans cet ordre en une nouvelle trace (les originales sont conservées). */
    fun fusionnerTraces(ids: List<String>, nom: String) {
        val choisies = ids.mapNotNull { id -> traces.value.firstOrNull { it.id == id } }
        if (choisies.size < 2) return
        viewModelScope.launch {
            val (t, trous) = withContext(Dispatchers.Default) { Itineraires.fusionner(choisies, nom) }
            enregistrerNouvelleTrace(t, "Fusion de : " + choisies.joinToString(" + ") { it.nom })
            val grands = trous.withIndex().filter { it.value > 500 }
            if (grands.isNotEmpty()) info(grands.joinToString(" ; ", prefix = "Raccordé en ligne droite : ") {
                "${Geo.formatDistance(it.value)} entre « ${choisies[it.index].nom} » et « ${choisies[it.index + 1].nom} »"
            })
        }
    }

    /** Inverse le sens d'une trace (départ ↔ arrivée). */
    fun inverserTrace(t: Trace) {
        viewModelScope.launch {
            val nv = Itineraires.inverser(t)
            withContext(Dispatchers.IO) { store.remplacerTrace(t.id, Itineraires.ecrireGpx(nv)) }
            traces.update { l -> l.map { if (it.id == t.id) nv else it } }
            info("Sens inversé : le départ est maintenant l'ancienne arrivée")
        }
    }

    // ------------------------------------------------------------ parcours créé à la main

    /**
     * Calcule le tracé d'un parcours dessiné : par les sentiers (BRouter / OSRM) ou en ligne droite,
     * selon le type (aller simple, boucle, aller-retour). Renvoie les points avec altitude.
     */
    suspend fun calculerParcours(points: List<TracePt>, sentiers: Boolean, type: TypeParcours): Pair<List<TracePt>, Boolean> {
        val passages = Itineraires.passages(points, type)
        var surSentiers = false
        var aller = if (sentiers) api.calculerItineraire(passages)?.also { surSentiers = true } else null
        if (aller == null) aller = Itineraires.ligneDroite(passages)
        if (type == TypeParcours.ALLER_RETOUR) aller = Itineraires.allerRetour(aller)
        val avecAlt = if (aller.all { it.ele != null }) aller else runCatching { api.ajouterAltitudes(aller, 60.0) }.getOrDefault(aller)
        return avecAlt to surSentiers
    }

    fun enregistrerParcours(nom: String, trace: List<TracePt>, points: List<TracePt>, type: TypeParcours) {
        viewModelScope.launch {
            val wpts = points.mapIndexed { i, p ->
                p.copy(nom = p.nom ?: when {
                    i == 0 -> "Départ"
                    i == points.lastIndex && type == TypeParcours.ALLER -> "Arrivée"
                    i == points.lastIndex && type == TypeParcours.ALLER_RETOUR -> "Demi-tour"
                    else -> "Point ${i}"
                })
            }
            enregistrerNouvelleTrace(Trace("", nom, listOf(trace), wpts), "Parcours créé avec Kataphygiotaku · ${type.libelle}")
        }
    }

    // ------------------------------------------------------------ préparation hors ligne d'un itinéraire

    /** Estimation avant téléchargement : nombre de zones OSM et de tronçons refuges.info. */
    fun estimerPreparation(t: Trace, margeKm: Double): Pair<Int, Int> {
        val pts = t.points.ifEmpty { t.waypoints }
        return Geo.tuilesLeLong(pts, margeKm).size to Geo.troncons(pts, 25_000.0).size
    }

    /**
     * Télécharge tout ce qu'il faut pour suivre la trace sans réseau :
     * lieux OpenStreetMap (eau, camping, ravitaillement, DEA…) et refuges.info dans une bande de [margeKm],
     * plus, si [carte], le fond IGN (France) et SwissTopo (Suisse) le long du tracé.
     */
    fun preparerHorsLigne(t: Trace, margeKm: Double, carte: Boolean) {
        if (jobPreparation?.isActive == true) { info("Une préparation est déjà en cours"); return }
        val pts = t.points.ifEmpty { t.waypoints }
        if (pts.isEmpty()) { info("Trace vide"); return }
        jobPreparation = viewModelScope.launch {
            val tuiles = Geo.tuilesLeLong(pts, margeKm).toList()
            val troncons = Geo.troncons(pts, 25_000.0)
            val total = tuiles.size + troncons.size
            var fait = 0; var erreurs = 0; var nbOsm = 0
            fun maj(etape: String) { preparation.value = EtatPreparation(t.id, etape, fait, total) }
            maj("Lieux OpenStreetMap…")
            // 1. tuiles OSM (2 requêtes simultanées max, tuiles récentes déjà préparées réutilisées)
            val limite = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
            kotlinx.coroutines.coroutineScope {
                tuiles.forEach { (x, y) ->
                    launch {
                        val f = api.fichierTuile(x, y)
                        try {
                            val l = if (f != null && f.exists() && f.lastModified() > limite) withContext(Dispatchers.IO) { Api.parseOsm(f.readText()) }
                            else { limiteOsm.acquire(); try { api.osmTuile(x, y, sauver = true) } finally { limiteOsm.release() } }
                            nbOsm += l.size
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            erreurs++
                        }
                        fait++; maj("Lieux OpenStreetMap… ${fait}/${tuiles.size} zones")
                    }
                }
            }
            // 2. refuges.info par tronçons de 25 km
            val refuges = mutableListOf<Point>()
            for ((i, tr) in troncons.withIndex()) {
                maj("Refuges… tronçon ${i + 1}/${troncons.size}")
                try {
                    val cand = api.pointsBbox(Geo.bboxTrace(tr, margeKm + 0.2), nb = 1000, complet = true)
                    refuges += withContext(Dispatchers.Default) { cand.filter { Geo.distanceATrace(it.lat, it.lon, tr) <= margeKm * 1000 } }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    erreurs++
                }
                fait++
            }
            val fusion = (refuges + horsLigne.value).distinctBy { it.id }
            horsLigne.value = fusion
            withContext(Dispatchers.IO) { store.setHorsLigne(fusion) }
            // 3. fond de carte IGN / SwissTopo le long du tracé
            var nbCarte = 0
            if (carte) {
                maj("Fond de carte…")
                nbCarte = telechargerFondLeLong(pts) { n, tot -> preparation.value = EtatPreparation(t.id, "Fond de carte… $n/$tot tuiles", n, tot) }
            }
            val p = Store.Preparation(System.currentTimeMillis(), tuiles.size, nbOsm, refuges.distinctBy { it.id }.size, nbCarte, margeKm)
            withContext(Dispatchers.IO) { store.setPreparation(t.id, p) }
            preparations.update { it + (t.id to p) }
            preparation.value = null
            info(if (erreurs == 0) "« ${t.nom} » est prête hors ligne : ${p.pointsOsm} lieux OSM, ${p.refuges} refuges"
                else "Préparation terminée avec $erreurs zone(s) en échec : relancez-la avec une meilleure connexion")
        }
        jobPreparation?.invokeOnCompletion { if (it is kotlinx.coroutines.CancellationException) { preparation.value = null; info("Préparation annulée") } }
    }

    fun annulerPreparation() { jobPreparation?.cancel() }

    /** Fonds autorisant le téléchargement en masse, avec leur zone de couverture approximative. */
    private fun fondsTelechargeables() = listOf(
        info.rando.refuges.util.Tuiles.fonds.first { it.nom == "IGN Plan" }.source to Bbox(-5.5, 41.2, 9.8, 51.2),
        info.rando.refuges.util.Tuiles.fonds.first { it.nom == "SwissTopo" }.source to Bbox(5.9, 45.8, 10.6, 47.9),
    )

    private suspend fun telechargerFondLeLong(pts: List<TracePt>, progres: (Int, Int) -> Unit): Int {
        val ctx = getApplication<Application>()
        var total = 0
        for ((source, zone) in fondsTelechargeables()) {
            // tracé simplifié (un point tous les ~150 m) limité à la zone couverte par ce fond
            val geo = ArrayList<org.osmdroid.util.GeoPoint>(); var acc = 0.0
            for (i in pts.indices) {
                if (i > 0) acc += Geo.distance(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
                if (zone.contient(pts[i].lat, pts[i].lon) && (geo.isEmpty() || acc >= 150)) { geo += org.osmdroid.util.GeoPoint(pts[i].lat, pts[i].lon); acc = 0.0 }
            }
            if (geo.size < 2) continue
            val n = withContext(Dispatchers.Main) {
                kotlinx.coroutines.suspendCancellableCoroutine<Int> { cont ->
                    try {
                        val cm = org.osmdroid.tileprovider.cachemanager.CacheManager(source, org.osmdroid.tileprovider.modules.SqlTileWriter(), 10, 15)
                        val tot = cm.possibleTilesCovered(geo, 10, 15)
                        val tache = cm.downloadAreaAsyncNoUI(ctx, geo, 10, 15, object : org.osmdroid.tileprovider.cachemanager.CacheManager.CacheManagerCallback {
                            override fun onTaskComplete() { if (cont.isActive) cont.resumeWith(Result.success(tot)) }
                            override fun onTaskFailed(errors: Int) { if (cont.isActive) cont.resumeWith(Result.success(tot - errors)) }
                            override fun updateProgress(progress: Int, currentZoomLevel: Int, zoomMin: Int, zoomMax: Int) { progres(total + progress, total + tot) }
                            override fun downloadStarted() {}
                            override fun setPossibleTilesInArea(t: Int) {}
                        })
                        cont.invokeOnCancellation { tache.cancel(true) }
                    } catch (e: Exception) { if (cont.isActive) cont.resumeWith(Result.success(0)) }
                }
            }
            total += n
        }
        return total
    }

    // ------------------------------------------------------------ enregistrement et retour au départ

    // ------------------------------------------------------------ guidage

    val guidage = info.rando.refuges.guidage.Guidage.etat

    /** Lance le guidage le long de [t] (le service de localisation tourne écran éteint). */
    fun demarrerGuidage(t: Trace) {
        val ctx = getApplication<Application>()
        info.rando.refuges.guidage.Guidage.demarrer(ctx, t)
        tracesVisibles.update { it + t.id }
        try {
            if (info.rando.refuges.enregistrement.Enregistrement.etat.value.actif) info.rando.refuges.enregistrement.EnregistrementService.actualiser(ctx)
            else info.rando.refuges.enregistrement.EnregistrementService.lancer(ctx)
        } catch (e: Exception) {
            info.rando.refuges.guidage.Guidage.arreter(ctx); info("Impossible de lancer le guidage : ${e.message}"); return
        }
        info("Guidage lancé : vibration si vous quittez le tracé, même écran éteint")
    }

    fun arreterGuidage() {
        val ctx = getApplication<Application>()
        info.rando.refuges.guidage.Guidage.arreter(ctx)
        info.rando.refuges.enregistrement.EnregistrementService.actualiser(ctx)
    }

    fun alertesGuidage(oui: Boolean) = info.rando.refuges.guidage.Guidage.alertes(getApplication(), oui)

    fun demarrerEnregistrement() {
        val ctx = getApplication<Application>()
        departAuto = true
        try { info.rando.refuges.enregistrement.EnregistrementService.demarrer(ctx) }
        catch (e: Exception) { info.rando.refuges.enregistrement.Enregistrement.terminer(ctx); info("Impossible de lancer l'enregistrement : ${e.message}"); return }
        info("Enregistrement démarré : il continue écran éteint")
    }

    fun pauseEnregistrement() = info.rando.refuges.enregistrement.EnregistrementService.pause(getApplication())
    fun reprendreEnregistrement() = info.rando.refuges.enregistrement.EnregistrementService.reprendre(getApplication())

    /** Arrête l'enregistrement ; [nom] null = abandon sans sauvegarde. */
    fun terminerEnregistrement(nom: String?) {
        val ctx = getApplication<Application>()
        departAuto = false
        val e = info.rando.refuges.enregistrement.Enregistrement.terminer(ctx)
        info.rando.refuges.enregistrement.EnregistrementService.actualiser(ctx)
        if (nom == null) { info("Enregistrement abandonné"); return }
        if (e.points.size < 2) { info("Trace trop courte : rien à enregistrer"); return }
        viewModelScope.launch {
            try {
                val gpx = info.rando.refuges.enregistrement.Enregistrement.gpx(nom, e.points)
                val t = withContext(Dispatchers.IO) { store.ajouterTrace(gpx, "$nom.gpx") }
                traces.value = listOf(t) + traces.value
                tracesVisibles.update { it + t.id }
                info("Trace « $nom » enregistrée (${Geo.formatDistance(e.distance)})")
            } catch (ex: Exception) { info("Échec de l'enregistrement : ${ex.message}") }
        }
    }

    fun definirDepartIci() {
        val p = position.value ?: run { info("Position GPS pas encore disponible"); return }
        info.rando.refuges.util.Depart.definir(getApplication(), p.latitude, p.longitude, "Point de départ")
        info("Point de départ mémorisé")
    }

    fun definirDepart(lat: Double, lon: Double) {
        info.rando.refuges.util.Depart.definir(getApplication(), lat, lon, "Point de départ")
        info("Point de départ mémorisé")
    }

    fun effacerDepart() { info.rando.refuges.util.Depart.effacer(getApplication()); info("Point de départ effacé") }

    fun basculerTrace(id: String) = tracesVisibles.update { if (id in it) it - id else it + id }

    /**
     * Lieux à moins de [margeM] de la trace : refuges.info (par tronçons, ou données hors ligne)
     * et, si l'itinéraire est court ou préparé, lieux OpenStreetMap (eau, camping, ravitaillement…).
     */
    suspend fun pointsLeLongDe(t: Trace, margeM: Double = 1000.0): List<Pair<Point, Double>> {
        val pts = t.points.ifEmpty { t.waypoints }
        if (pts.isEmpty()) return emptyList()
        val candidats = mutableListOf<Point>()
        for (tr in Geo.troncons(pts, 25_000.0)) {
            val b = Geo.bboxTrace(tr, margeM / 1000 + 0.2)
            candidats += try { api.pointsBbox(b, nb = 1000, complet = true) } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                locaux(b)
            }
        }
        val tuiles = Geo.tuilesLeLong(pts, margeM / 1000)
        if (tuiles.size <= 40 || t.id in preparations.value) {
            for ((x, y) in tuiles) {
                candidats += try { limiteOsm.acquire(); try { api.osmTuile(x, y) } finally { limiteOsm.release() } } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    emptyList()
                }
            }
        }
        val exclus = setOf(Categorie.DEA, Categorie.TOILETTES, Categorie.GARE)
        // sous-échantillonnage pour garder le calcul rapide sur les longues traces
        val pas = (pts.size / 4000).coerceAtLeast(1)
        val simp = pts.filterIndexed { i, _ -> i % pas == 0 } + pts.last()
        return withContext(Dispatchers.Default) {
            candidats.distinctBy { it.id }.filter { it.categorie !in exclus }
                .filter { Geo.distanceATrace(it.lat, it.lon, simp) <= margeM }
                .map { it to Geo.kmSurTrace(it.lat, it.lon, simp) }
                .sortedBy { it.second }
        }
    }
}
