package info.rando.refuges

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
        info.rando.refuges.enregistrement.EnregistrementService.arreter(ctx)
        departAuto = false
        val e = info.rando.refuges.enregistrement.Enregistrement.terminer(ctx)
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
