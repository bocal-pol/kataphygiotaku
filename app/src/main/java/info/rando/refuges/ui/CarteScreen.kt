package info.rando.refuges.ui

import android.content.Context
import android.graphics.Color as AColor
import android.graphics.Paint
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import info.rando.refuges.R
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.rando.refuges.AppViewModel
import info.rando.refuges.data.*
import info.rando.refuges.util.Geo
import info.rando.refuges.util.Tuiles
import kotlinx.coroutines.launch
import org.osmdroid.events.DelayedMapListener
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.*
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

private data class ClicCarte(val lat: Double, val lon: Double)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarteScreen(vm: AppViewModel, onFiche: (Point) -> Unit, onMassifs: () -> Unit, onItineraires: () -> Unit = {}) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("carte", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    val points by vm.pointsCarte.collectAsStateWithLifecycle()
    val osm by vm.osmCarte.collectAsStateWithLifecycle()
    val filtres by vm.filtres.collectAsStateWithLifecycle()
    val traces by vm.traces.collectAsStateWithLifecycle()
    val visibles by vm.tracesVisibles.collectAsStateWithLifecycle()
    val massifs by vm.massifs.collectAsStateWithLifecycle()
    val coucheMassifs by vm.coucheMassifs.collectAsStateWithLifecycle()
    val coucheOsm by vm.coucheOsm.collectAsStateWithLifecycle()
    val chargement by vm.chargementCarte.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val pos by vm.position.collectAsStateWithLifecycle()
    val boussole by vm.boussole.collectAsStateWithLifecycle()
    val cible by vm.cible.collectAsStateWithLifecycle()
    val horsLigne by vm.modeHorsLigne.collectAsStateWithLifecycle()
    val etatOsm by vm.etatOsm.collectAsStateWithLifecycle()
    val enreg by vm.enregistrement.collectAsStateWithLifecycle()
    val depart by vm.depart.collectAsStateWithLifecycle()
    var departChoisi by remember { mutableStateOf(false) }
    val guidage by vm.guidage.collectAsStateWithLifecycle()
    var guidageChoisi by remember { mutableStateOf(false) }
    val horsTrace = guidage.suivi?.horsTrace == true
    LaunchedEffect(guidage.actif) { if (!guidage.actif) guidageChoisi = false }

    var fond by remember { mutableIntStateOf(prefs.getInt("fond", 0).coerceIn(0, Tuiles.fonds.lastIndex)) }
    var pentes by remember { mutableStateOf(prefs.getBoolean("pentes", false)) }
    // couche des sentiers balisés : masquée par défaut, activée d'un geste par le bouton « Sentiers »
    var sentiers by remember { mutableStateOf(prefs.getBoolean("couche_sentiers", false)) }
    var sentiersClic by remember { mutableStateOf<ClicCarte?>(null) }
    val sentiersIci by vm.sentiersIci.collectAsStateWithLifecycle()
    val sentiersIciChargement by vm.sentiersIciChargement.collectAsStateWithLifecycle()
    val travail by vm.travail.collectAsStateWithLifecycle()
    var clic by remember { mutableStateOf<ClicCarte?>(null) }
    LaunchedEffect(horsTrace) { if (horsTrace) { guidageChoisi = true; vm.selection.value = null; clic = null } }
    var massifChoisi by remember { mutableStateOf<Massif?>(null) }

    // ---------- MapView et calques
    val dossierMassifs = remember { FolderOverlay() }
    val dossierTraces = remember { FolderOverlay() }
    val dossierPoints = remember { FolderOverlay() }
    val dossierOsm = remember { FolderOverlay() }
    val dossierEnreg = remember { FolderOverlay() }
    val couchePentes = remember {
        TilesOverlay(MapTileProviderBasic(ctx.applicationContext, Tuiles.pentes), ctx.applicationContext).apply {
            loadingBackgroundColor = AColor.TRANSPARENT; loadingLineColor = AColor.TRANSPARENT
        }
    }
    val coucheSentiers = remember {
        TilesOverlay(MapTileProviderBasic(ctx.applicationContext, Tuiles.sentiers), ctx.applicationContext).apply {
            loadingBackgroundColor = AColor.TRANSPARENT; loadingLineColor = AColor.TRANSPARENT
        }
    }
    val carte = remember {
        MapView(ctx).apply {
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0; maxZoomLevel = 19.0
            controller.setZoom(prefs.getFloat("zoom", 7f).toDouble())
            controller.setCenter(GeoPoint(prefs.getFloat("lat", 45.3f).toDouble(), prefs.getFloat("lon", 6.4f).toDouble()))
            overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                    val ouvert = vm.selection.value != null || clic != null || massifChoisi != null || departChoisi || guidageChoisi || sentiersClic != null
                    vm.selection.value = null; clic = null; massifChoisi = null; departChoisi = false; guidageChoisi = false
                    if (sentiersClic != null) { sentiersClic = null; vm.fermerSentiersIci() }
                    // couche des sentiers affichée : toucher un chemin montre les randonnées balisées qui y passent
                    if (!ouvert && sentiers && p != null) {
                        if (zoomLevelDouble < 11) { vm.info("Zoomez pour choisir un sentier"); return true }
                        // rayon de tolérance ≈ 20 px à l'écran
                        val mParPixel = 156_543.03 * kotlin.math.cos(Math.toRadians(p.latitude)) / Math.pow(2.0, zoomLevelDouble) / resources.displayMetrics.density
                        val rayon = (mParPixel * 20 * resources.displayMetrics.density).toInt().coerceIn(15, 250)
                        sentiersClic = ClicCarte(p.latitude, p.longitude)
                        vm.chercherSentiersIci(p.latitude, p.longitude, rayon)
                        return true
                    }
                    return false
                }
                override fun longPressHelper(p: GeoPoint): Boolean { clic = ClicCarte(p.latitude, p.longitude); vm.selection.value = null; return true }
            }))
            overlays.add(dossierMassifs)
            overlays.add(dossierTraces)
            overlays.add(dossierOsm)
            overlays.add(dossierEnreg)
            overlays.add(dossierPoints)
            overlays.add(ScaleBarOverlay(this).apply { setAlignBottom(true); setAlignRight(false) })
            overlays.add(MyLocationNewOverlay(GpsMyLocationProvider(ctx), this).apply { enableMyLocation() })
            overlays.add(CopyrightOverlay(ctx).apply { setAlignRight(true) })
        }
    }

    fun signalerZone() {
        val bb = carte.boundingBox
        vm.zoneVisible(Bbox(bb.lonWest, bb.latSouth, bb.lonEast, bb.latNorth), carte.zoomLevelDouble)
        prefs.edit().putFloat("lat", carte.mapCenter.latitude.toFloat()).putFloat("lon", carte.mapCenter.longitude.toFloat())
            .putFloat("zoom", carte.zoomLevelDouble.toFloat()).apply()
    }

    DisposableEffect(Unit) {
        val l = DelayedMapListener(object : MapListener {
            override fun onScroll(e: ScrollEvent?) = true.also { signalerZone() }
            override fun onZoom(e: ZoomEvent?) = true.also { signalerZone() }
        }, 250)
        carte.addMapListener(l)
        carte.post { signalerZone() }
        onDispose { carte.removeMapListener(l) }
    }

    val cycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(cycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) { Lifecycle.Event.ON_RESUME -> carte.onResume(); Lifecycle.Event.ON_PAUSE -> carte.onPause(); else -> {} }
        }
        cycle.addObserver(obs)
        carte.onResume()
        onDispose { cycle.removeObserver(obs); carte.onPause() }
    }

    // Premier lancement : centrer sur la position
    LaunchedEffect(pos != null) {
        if (pos != null && !prefs.getBoolean("centre_init", false)) {
            prefs.edit().putBoolean("centre_init", true).apply()
            carte.controller.animateTo(GeoPoint(pos!!.latitude, pos!!.longitude), 13.0, 800L)
        }
    }
    LaunchedEffect(cible) {
        cible?.let { carte.controller.animateTo(GeoPoint(it.lat, it.lon), it.zoom, 700L); vm.cible.value = null }
    }
    LaunchedEffect(fond) {
        carte.setTileSource(Tuiles.fonds[fond].source)
        prefs.edit().putInt("fond", fond).apply()
    }
    LaunchedEffect(pentes) {
        carte.overlays.remove(couchePentes)
        if (pentes) carte.overlays.add(1, couchePentes)
        prefs.edit().putBoolean("pentes", pentes).apply()
        carte.invalidate()
    }
    LaunchedEffect(sentiers) {
        carte.overlays.remove(coucheSentiers)
        // au-dessus du fond (et des pentes), sous les traces et les points
        if (sentiers) carte.overlays.add(if (carte.overlays.contains(couchePentes)) 2 else 1, coucheSentiers)
        prefs.edit().putBoolean("couche_sentiers", sentiers).apply()
        carte.invalidate()
    }
    LaunchedEffect(coucheOsm) { signalerZone() }

    // Points refuges.info
    LaunchedEffect(points, filtres) {
        dossierPoints.items.clear()
        points.filter { it.categorie in filtres }.forEach { p ->
            dossierPoints.add(marqueur(carte, p) { vm.selection.value = p; clic = null })
        }
        carte.invalidate()
    }
    LaunchedEffect(osm, filtres) {
        dossierOsm.items.clear()
        osm.filter { it.categorie in filtres }.forEach { p -> dossierOsm.add(marqueur(carte, p) { vm.selection.value = p; clic = null }) }
        carte.invalidate()
    }
    // Traces GPX
    LaunchedEffect(traces, visibles) {
        dossierTraces.items.clear()
        traces.filter { it.id in visibles }.forEach { t ->
            t.segments.forEach { seg ->
                dossierTraces.add(Polyline(carte).apply {
                    setPoints(seg.map { GeoPoint(it.lat, it.lon) })
                    outlinePaint.color = AColor.rgb(229, 57, 53); outlinePaint.strokeWidth = 9f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    title = t.nom
                    setOnClickListener { _, _, _ -> vm.info("Trace : ${t.nom}"); true }
                })
            }
            t.waypoints.forEach { w ->
                dossierTraces.add(Marker(carte).apply {
                    position = GeoPoint(w.lat, w.lon); title = w.nom ?: "Waypoint"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                })
            }
            t.points.firstOrNull()?.let { d ->
                dossierTraces.add(Marker(carte).apply { position = GeoPoint(d.lat, d.lon); title = "Départ : ${t.nom}" })
            }
        }
        carte.invalidate()
    }
    // Trace en cours d'enregistrement + point de départ
    val ligneEnreg = remember {
        Polyline(carte).apply {
            outlinePaint.color = CouleurEnreg.toArgb(); outlinePaint.strokeWidth = 11f
            outlinePaint.strokeCap = Paint.Cap.ROUND; outlinePaint.strokeJoin = Paint.Join.ROUND
            setOnClickListener { _, _, _ -> vm.info("Trace en cours : ${Geo.formatDistance(enreg.distance)}"); true }
        }
    }
    LaunchedEffect(enreg.points.size, depart) {
        dossierEnreg.items.clear()
        if (enreg.points.size >= 2) {
            ligneEnreg.setPoints(enreg.points.map { GeoPoint(it.lat, it.lon) })
            dossierEnreg.add(ligneEnreg)
        }
        depart?.let { d ->
            dossierEnreg.add(Marker(carte).apply {
                position = GeoPoint(d.lat, d.lon); title = d.libelle
                icon = IconesCarte.epingle(ctx, android.graphics.Color.rgb(33, 33, 33), R.drawable.ic_lu_flag)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM); setInfoWindow(null)
                setOnMarkerClickListener { _, _ -> departChoisi = true; vm.selection.value = null; clic = null; true }
            })
        }
        carte.invalidate()
    }
    // Massifs
    LaunchedEffect(coucheMassifs) { if (coucheMassifs) vm.chargerMassifs() }
    LaunchedEffect(massifs, coucheMassifs) {
        dossierMassifs.items.clear()
        if (coucheMassifs) massifs.forEach { m ->
            val c = runCatching { AColor.parseColor(m.couleur) }.getOrDefault(AColor.BLUE)
            m.polygones.forEach { anneau ->
                dossierMassifs.add(Polygon(carte).apply {
                    setPoints(anneau.map { GeoPoint(it.first, it.second) })
                    outlinePaint.color = c; outlinePaint.strokeWidth = 4f
                    fillPaint.color = AColor.argb(35, AColor.red(c), AColor.green(c), AColor.blue(c))
                    title = m.nom
                    setOnClickListener { _, _, _ -> massifChoisi = m; true }
                })
            }
        }
        carte.invalidate()
    }

    // ---------- UI
    var panneau by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        AndroidView({ carte }, Modifier.fillMaxSize())

        // Haut : recherche + filtres rapides + états
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BarreRecherche(vm, onLieu = { lat, lon, z -> carte.controller.animateTo(GeoPoint(lat, lon), z, 700L) },
                onPoint = { p -> carte.controller.animateTo(GeoPoint(p.lat, p.lon), 15.0, 700L); vm.selection.value = p },
                actions = {
                    IconButton(onClick = { panneau = true }) { Ico(R.drawable.ic_lu_layers, desc = "Calques et options") }
                })
            FiltresRapides(filtres, sentiers = sentiers, onSentiers = { sentiers = it; if (!it) { sentiersClic = null; vm.fermerSentiersIci() } }) { vm.filtres.value = it }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (guidage.actif) {
                    val sv = guidage.suivi
                    Pilule(R.drawable.ic_lu_navigation_2, when {
                        sv == null -> "Guidage…"
                        sv.arrive -> "Arrivé"
                        sv.horsTrace -> "Hors tracé ${Geo.formatDistance(sv.ecart)}"
                        else -> "Reste ${Geo.formatDistance(sv.restant)}"
                    }, alerte = horsTrace, onClick = { guidageChoisi = true; vm.selection.value = null; clic = null; departChoisi = false })
                }
                if (enreg.actif) Pilule(R.drawable.ic_lu_circle_dot, (if (enreg.pause) "En pause · " else "") + Geo.formatDistance(enreg.distance),
                    alerte = true, onClick = { vm.ongletDemande.value = "traces" })
                depart?.let { d -> pos?.let { p ->
                    Pilule(R.drawable.ic_lu_flag, "Départ " + Geo.formatDistance(Geo.distance(p.latitude, p.longitude, d.lat, d.lon)),
                        onClick = { departChoisi = true; vm.selection.value = null; clic = null; carte.controller.animateTo(GeoPoint(d.lat, d.lon), maxOf(carte.zoomLevelDouble, 14.0), 600L) })
                } }
                travail?.let { Pilule(null, it, chargement = true) }
                if (horsLigne) Pilule(R.drawable.ic_lu_cloud_off, "Hors ligne")
                if (chargement) Pilule(null, "Chargement…", chargement = true)
                etatOsm?.let { e -> Pilule(null, e.removePrefix("💧 ").removePrefix("⚠ "), alerte = e.startsWith("⚠"), onClick = { vm.rechargerOsm() }) }
                if (carte.zoomLevelDouble < 8 && points.isEmpty()) Pilule(R.drawable.ic_lu_search, "Zoomez pour voir les refuges")
            }
        }

        // Boutons flottants
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (guidageChoisi && guidage.actif) 330.dp else if (sentiersClic != null) 260.dp else if (selection != null || clic != null || massifChoisi != null || departChoisi) 196.dp else 16.dp),
            horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
                Column {
                    IconButton({ carte.controller.zoomIn() }) { Ico(R.drawable.ic_lu_plus, desc = "Zoom avant") }
                    HorizontalDivider(Modifier.width(48.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    IconButton({ carte.controller.zoomOut() }) { Ico(R.drawable.ic_lu_minus, desc = "Zoom arrière") }
                }
            }
            FloatingActionButton(
                onClick = {
                    val p = pos
                    if (p != null) carte.controller.animateTo(GeoPoint(p.latitude, p.longitude), maxOf(carte.zoomLevelDouble, 14.0), 600L)
                    else vm.info("Position GPS pas encore disponible")
                },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.large,
            ) { Ico(R.drawable.ic_lu_locate_fixed, taille = 24.dp, desc = "Ma position") }
        }

        // Fiche résumée en bas
        val s = selection
        val cc = clic
        val mc = massifChoisi
        Box(Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
            val dc = depart
            val sc = sentiersClic
            when {
                sc != null -> CarteResume {
                    TitreSection("Randonnées balisées ici", R.drawable.ic_lu_signpost, action = {
                        IconButton({ sentiersClic = null; vm.fermerSentiersIci() }) { Ico(R.drawable.ic_lu_x, desc = "Fermer") }
                    })
                    val l = sentiersIci
                    when {
                        sentiersIciChargement -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        l.isNullOrEmpty() -> Text("Aucun sentier balisé à cet endroit. Touchez précisément une ligne de couleur, ou zoomez.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> Column(Modifier.heightIn(max = 230.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            l.forEach { it ->
                                LigneSentierCarte(it, enCours = travail != null) {
                                    vm.importerItineraire(it, ouvrir = false)
                                    // on ne garde que la rando choisie à l'écran
                                    sentiers = false; sentiersClic = null; vm.fermerSentiersIci()
                                }
                            }
                        }
                    }
                }
                guidageChoisi && guidage.actif -> BlocGuidage(guidage, vm::arreterGuidage, vm::alertesGuidage, compact = true, boussole = boussole,
                    onCarte = { guidage.suivi?.let { sv -> guidage.pts.getOrNull(sv.index) }?.let { p ->
                        carte.controller.animateTo(GeoPoint(p.lat, p.lon), maxOf(carte.zoomLevelDouble, 15.0), 600L) } })
                departChoisi && dc != null -> CarteRetourDepart(dc, pos, boussole, cheminM = if (enreg.actif) enreg.distance else null,
                    onCarte = { carte.controller.animateTo(GeoPoint(dc.lat, dc.lon), maxOf(carte.zoomLevelDouble, 15.0), 600L) },
                    onNaviguer = { naviguerVers(ctx, dc.lat, dc.lon, "Point de départ") },
                    onEffacer = if (enreg.actif) null else ({ vm.effacerDepart(); departChoisi = false }))
                s != null -> CarteResume {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pastille(s, 52.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(s.nom, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(s.typeNom.removeSuffix(" (OSM)").replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        pos?.let { DistanceFleche(it, s.lat, s.lon, s.alt, boussole) }
                    }
                    FaitsPoint(s)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ onFiche(s) }, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                            Ico(R.drawable.ic_lu_info, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Voir la fiche")
                        }
                        OutlinedButton({ naviguerVers(ctx, s.lat, s.lon, s.nom) }, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                            Ico(R.drawable.ic_lu_navigation_2, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Y aller")
                        }
                    }
                }
                cc != null -> CarteResume {
                    TitreSection("Point choisi", R.drawable.ic_lu_map_pin)
                    Text(Geo.decimal(cc.lat, cc.lon), style = MaterialTheme.typography.titleMedium)
                    Text(Geo.dms(cc.lat, cc.lon), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    pos?.let {
                        Text("À ${Geo.formatDistance(Geo.distance(it.latitude, it.longitude, cc.lat, cc.lon))} à vol d'oiseau, direction ${Geo.direction(Geo.cap(it.latitude, it.longitude, cc.lat, cc.lon))}",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ partagerTexte(ctx, "Point : ${Geo.decimal(cc.lat, cc.lon)}\nhttps://www.openstreetmap.org/?mlat=${cc.lat}&mlon=${cc.lon}#map=15/${cc.lat}/${cc.lon}") },
                            Modifier.weight(1f), shape = MaterialTheme.shapes.medium) { Ico(R.drawable.ic_lu_share_2, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Partager") }
                        OutlinedButton({ naviguerVers(ctx, cc.lat, cc.lon, "Point") }, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                            Ico(R.drawable.ic_lu_navigation_2, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Y aller")
                        }
                    }
                    Row {
                        TextButton({ vm.definirDepart(cc.lat, cc.lon); clic = null }, contentPadding = PaddingValues(end = 12.dp)) {
                            Ico(R.drawable.ic_lu_flag, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Point de départ")
                        }
                        TextButton({ vm.itinerairesAutour(cc.lat, cc.lon, "Sentiers passant ici"); clic = null; onItineraires() }, contentPadding = PaddingValues(0.dp)) {
                            Ico(R.drawable.ic_lu_signpost, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Sentiers balisés ici")
                        }
                    }
                }
                mc != null -> CarteResume {
                    TitreSection(mc.nom, R.drawable.ic_lu_mountain)
                    Text("Massif référencé par refuges.info", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button({ vm.telechargerMassif(mc) }, shape = MaterialTheme.shapes.medium) {
                        Ico(R.drawable.ic_lu_download, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Enregistrer hors ligne")
                    }
                }
            }
        }
    }

    if (panneau) PanneauCalques(
        vm = vm, fond = fond, onFond = { fond = it }, pentes = pentes, onPentes = { pentes = it },
        sentiers = sentiers, onSentiers = { sentiers = it }, onItineraires = { panneau = false; onItineraires() },
        onMassifs = { panneau = false; onMassifs() },
        onZone = { val bb = carte.boundingBox; vm.telechargerZone(Bbox(bb.lonWest, bb.latSouth, bb.lonEast, bb.latNorth)) },
        onTuiles = { telechargerTuiles(ctx, carte, Tuiles.fonds[fond].telechargeable, vm) },
        fermer = { panneau = false },
    )
}

@Composable
internal fun CarteResume(contenu: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface, shadowElevation = 10.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = contenu)
    }
}

/** Petite pilule d'état flottante sur la carte. */
@Composable
internal fun Pilule(icone: Int?, texte: String, alerte: Boolean = false, chargement: Boolean = false, onClick: (() -> Unit)? = null) {
    Surface(
        shape = RoundedCornerShape(50), shadowElevation = 3.dp,
        color = if (alerte) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
        modifier = if (onClick != null) Modifier.clickableSimple(onClick) else Modifier,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                chargement -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                icone != null -> Ico(icone, taille = 15.dp, tint = MaterialTheme.colorScheme.primary)
                else -> Ico(if (alerte) R.drawable.ic_lu_refresh_cw else R.drawable.ic_lu_droplet, taille = 15.dp,
                    tint = if (alerte) MaterialTheme.colorScheme.onErrorContainer else Categorie.EAU.couleur)
            }
            Spacer(Modifier.width(6.dp))
            Text(texte, style = MaterialTheme.typography.labelMedium,
                color = if (alerte) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Groupes de filtres rapides sous la recherche. */
private val groupes = listOf(
    Triple("Cabanes", R.drawable.ic_lu_tent, setOf(Categorie.CABANE, Categorie.ABRI)),
    Triple("Refuges", R.drawable.ic_lu_house, setOf(Categorie.REFUGE, Categorie.GITE)),
    Triple("Eau", R.drawable.ic_lu_droplet, setOf(Categorie.EAU, Categorie.NON_POTABLE)),
    Triple("Cimetières", R.drawable.ic_lu_church, setOf(Categorie.CIMETIERE)),
    Triple("Camping", R.drawable.ic_lu_tent_tree, setOf(Categorie.CAMPING, Categorie.BIVOUAC)),
    Triple("Ravito", R.drawable.ic_lu_shopping_basket, setOf(Categorie.RAVITAILLEMENT)),
    Triple("DEA", R.drawable.ic_lu_heart_pulse, setOf(Categorie.DEA)),
    Triple("WC", R.drawable.ic_lu_toilet, setOf(Categorie.TOILETTES)),
    Triple("Gares", R.drawable.ic_lu_train_front, setOf(Categorie.GARE)),
    Triple("Passages", R.drawable.ic_lu_triangle_alert, setOf(Categorie.PASSAGE)),
)

@Composable
internal fun FiltresRapides(filtres: Set<Categorie>, sentiers: Boolean? = null, onSentiers: (Boolean) -> Unit = {}, maj: (Set<Categorie>) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (sentiers != null) Surface(
            shape = RoundedCornerShape(50), shadowElevation = 2.dp,
            color = if (sentiers) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            contentColor = if (sentiers) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.clickableSimple { onSentiers(!sentiers) },
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Ico(R.drawable.ic_lu_signpost, taille = 15.dp); Spacer(Modifier.width(6.dp)); Text("Sentiers", style = MaterialTheme.typography.labelMedium)
            }
        }
        groupes.forEach { (nom, ic, cats) ->
            val actif = cats.all { it in filtres }
            Surface(
                shape = RoundedCornerShape(50), shadowElevation = 2.dp,
                color = if (actif) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (actif) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clickableSimple { maj(if (actif) filtres - cats else filtres + cats) },
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ico(ic, taille = 15.dp); Spacer(Modifier.width(6.dp)); Text(nom, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun marqueur(carte: MapView, p: Point, onClic: () -> Unit) = Marker(carte).apply {
    position = GeoPoint(p.lat, p.lon)
    icon = IconesCarte.pour(carte.context, p)
    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
    title = p.nom
    setInfoWindow(null)
    setOnMarkerClickListener { _, _ -> onClic(); true }
}

private fun telechargerTuiles(ctx: Context, carte: MapView, autorise: Boolean, vm: AppViewModel) {
    if (!autorise) {
        vm.info("Ce fond n'autorise pas le téléchargement en masse : choisissez IGN Plan, IGN Photos ou SwissTopo. Les zones consultées restent en cache.")
        return
    }
    val bb: BoundingBox = carte.boundingBox
    val zMin = carte.zoomLevelDouble.toInt().coerceAtLeast(8)
    val zMax = 16
    val cm = CacheManager(carte)
    val n = cm.possibleTilesInArea(bb, zMin, zMax)
    if (n > 6000) { vm.info("Zone trop grande ($n tuiles) : zoomez davantage avant de télécharger"); return }
    try {
        cm.downloadAreaAsync(ctx, bb, zMin, zMax, object : CacheManager.CacheManagerCallback {
            override fun onTaskComplete() = vm.info("Carte de la zone disponible hors ligne ($n tuiles)")
            override fun onTaskFailed(errors: Int) = vm.info("Téléchargement terminé avec $errors erreurs")
            override fun updateProgress(progress: Int, currentZoomLevel: Int, zoomMin: Int, zoomMax: Int) {}
            override fun downloadStarted() {}
            override fun setPossibleTilesInArea(total: Int) {}
        })
    } catch (e: Exception) { vm.info("Téléchargement impossible : ${e.message}") }
}

/** Panneau « Carte » : fond, couches, types de points, hors-ligne. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PanneauCalques(
    vm: AppViewModel, fond: Int, onFond: (Int) -> Unit, pentes: Boolean, onPentes: (Boolean) -> Unit,
    sentiers: Boolean, onSentiers: (Boolean) -> Unit, onItineraires: () -> Unit,
    onMassifs: () -> Unit, onZone: () -> Unit, onTuiles: () -> Unit, fermer: () -> Unit,
) {
    val filtres by vm.filtres.collectAsStateWithLifecycle()
    val coucheMassifs by vm.coucheMassifs.collectAsStateWithLifecycle()
    val coucheOsm by vm.coucheOsm.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = fermer, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Carte", style = MaterialTheme.typography.titleLarge)
            TitreSection("Fond de carte", R.drawable.ic_lu_map)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                Tuiles.fonds.forEachIndexed { i, f ->
                    val sel = i == fond
                    Surface(
                        Modifier.weight(1f).clickableSimple { onFond(i) },
                        shape = MaterialTheme.shapes.medium,
                        color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = androidx.compose.foundation.BorderStroke(if (sel) 2.dp else 1.dp,
                            if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(f.nom, style = MaterialTheme.typography.labelLarge)
                            Text(f.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                    }
                }
            }
            TitreSection("Couches", R.drawable.ic_lu_layers)
            LigneInterrupteur("Sentiers balisés", "GR, chemins de Compostelle, sentiers régionaux et locaux (Waymarked Trails)", sentiers, onSentiers)
            LigneInterrupteur("Couche OpenStreetMap", "Eau, cimetières, camping, ravitaillement, DEA, toilettes, gares", coucheOsm) { vm.coucheOsm.value = it }
            LigneInterrupteur("Pentes de plus de 30°", "IGN – utile pour le risque d'avalanche", pentes, onPentes)
            LigneInterrupteur("Contours des massifs", "refuges.info", coucheMassifs) { vm.coucheMassifs.value = it }
            TitreSection("Points affichés", R.drawable.ic_lu_list_filter, action = {
                TextButton({ vm.filtres.value = Categorie.entries.toSet() }) { Text("Tout") }
            })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Categorie.entries.filter { it != Categorie.AUTRE }.forEach { c ->
                    val sel = c in filtres
                    FilterChip(sel, { vm.filtres.value = if (sel) filtres - c else filtres + c },
                        label = { Text(c.label) },
                        leadingIcon = { Ico(c.icone(), taille = 16.dp, tint = if (sel) c.couleur else MaterialTheme.colorScheme.onSurfaceVariant) },
                        shape = MaterialTheme.shapes.small)
                }
            }
            TitreSection("Hors ligne", R.drawable.ic_lu_download)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onZone, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) { Text("Points de la zone") }
                OutlinedButton(onTuiles, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) { Text("Carte de la zone") }
            }
            FilledTonalButton(onItineraires, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                Ico(R.drawable.ic_lu_signpost, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Chercher un GR, un chemin de Compostelle…")
            }
            FilledTonalButton(onMassifs, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                Ico(R.drawable.ic_lu_mountain, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Parcourir les massifs")
            }
        }
    }
}

@Composable
private fun LigneInterrupteur(titre: String, sous: String, valeur: Boolean, maj: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickableSimple { maj(!valeur) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titre, style = MaterialTheme.typography.bodyLarge)
            Text(sous, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(valeur, maj)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BarreRecherche(
    vm: AppViewModel,
    onLieu: (Double, Double, Double) -> Unit,
    onPoint: (Point) -> Unit,
    actions: @Composable () -> Unit,
) {
    var q by remember { mutableStateOf("") }
    var lieux by remember { mutableStateOf<List<Lieu>>(emptyList()) }
    var pts by remember { mutableStateOf<List<Point>>(emptyList()) }
    var ouvert by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun chercher() {
        val t = q.trim(); if (t.length < 2) return
        val tl = t.lowercase()
        pts = (vm.pointsCarte.value + vm.favoris.value + vm.horsLigne.value).distinctBy { it.id }
            .filter { tl in it.nom.lowercase() }.take(15)
        ouvert = true
        scope.launch { lieux = runCatching { vm.api.chercherLieu(t) }.getOrDefault(emptyList()) }
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp)) {
                Ico(R.drawable.ic_lu_search, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                TextField(
                    value = q, onValueChange = { q = it },
                    placeholder = { Text("Rechercher un refuge, un lieu…", style = MaterialTheme.typography.bodyLarge) },
                    trailingIcon = { if (q.isNotEmpty()) IconButton({ q = ""; ouvert = false; lieux = emptyList(); pts = emptyList() }) { Ico(R.drawable.ic_lu_x, desc = "Effacer") } },
                    singleLine = true, textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { chercher() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    modifier = Modifier.weight(1f),
                )
                VerticalDivider(Modifier.height(24.dp), color = MaterialTheme.colorScheme.outlineVariant)
                actions()
            }
            if (ouvert && (lieux.isNotEmpty() || pts.isNotEmpty())) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(pts, key = { "p${it.id}" }) { p ->
                        Row(Modifier.fillMaxWidth().clickableSimple { ouvert = false; onPoint(p) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Pastille(p, 36.dp); Spacer(Modifier.width(12.dp))
                            Column { Text(p.nom, style = MaterialTheme.typography.titleSmall); Text(p.typeNom, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    items(lieux) { l ->
                        Row(Modifier.fillMaxWidth().clickableSimple { ouvert = false; onLieu(l.lat, l.lon, 14.0) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                Ico(R.drawable.ic_lu_map_pin, taille = 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(l.nom, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

/** Une randonnée balisée passant au point touché, avec le bouton pour l'ajouter aux traces. */
@Composable
private fun LigneSentierCarte(it: info.rando.refuges.data.Itineraire, enCours: Boolean, onAjouter: () -> Unit) {
    val c = couleurReseau(it.reseau)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(MaterialTheme.shapes.small).background(c.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
            if (it.ref != null && it.ref.length <= 7) Text(it.ref, style = MaterialTheme.typography.labelSmall, color = c, maxLines = 1, softWrap = false)
            else Ico(R.drawable.ic_lu_signpost, tint = c, taille = 18.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(it.titre, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            Text(listOfNotNull(it.niveau, if (it.superroute) "itinéraire complet" else null, it.distanceKm?.let { d -> "${d.toInt()} km" }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = c)
        }
        FilledTonalButton(onAjouter, enabled = !enCours, contentPadding = PaddingValues(horizontal = 12.dp), shape = MaterialTheme.shapes.medium) {
            Ico(R.drawable.ic_lu_plus, taille = 16.dp); Spacer(Modifier.width(4.dp)); Text("Mes traces")
        }
    }
}
