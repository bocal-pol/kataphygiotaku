package info.rando.refuges.ui

import android.content.Context
import android.graphics.Color as AColor
import android.graphics.DashPathEffect
import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.rando.refuges.AppViewModel
import info.rando.refuges.R
import info.rando.refuges.data.TracePt
import info.rando.refuges.data.TypeParcours
import info.rando.refuges.util.Geo
import info.rando.refuges.util.Tuiles
import kotlinx.coroutines.delay
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.FolderOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Création d'un parcours à la main : on touche la carte pour poser le départ puis les points de passage,
 * le tracé suit les sentiers (ou une ligne droite) ; aller simple, boucle ou aller-retour.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditeurParcoursScreen(vm: AppViewModel, retour: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("carte", Context.MODE_PRIVATE) }
    val pos by vm.position.collectAsStateWithLifecycle()
    val points = remember { mutableStateListOf<TracePt>() }
    var type by remember { mutableStateOf(TypeParcours.ALLER) }
    var sentiers by remember { mutableStateOf(true) }
    var trace by remember { mutableStateOf<List<TracePt>>(emptyList()) }
    var surSentiers by remember { mutableStateOf(true) }
    var calcul by remember { mutableStateOf(false) }
    var choisi by remember { mutableStateOf<Int?>(null) }
    var enregistrer by remember { mutableStateOf(false) }
    var quitter by remember { mutableStateOf(false) }
    val primaire = MaterialTheme.colorScheme.primary.toArgb()
    val fin = { if (points.isEmpty()) retour() else quitter = true }
    BackHandler { fin() }

    // ---------- carte
    val dossier = remember { FolderOverlay() }
    val carte = remember {
        MapView(ctx).apply {
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 4.0; maxZoomLevel = 19.0
            setTileSource(Tuiles.fonds[prefs.getInt("fond", 0).coerceIn(0, Tuiles.fonds.lastIndex)].source)
            controller.setZoom(maxOf(prefs.getFloat("zoom", 13f).toDouble(), 12.0))
            controller.setCenter(GeoPoint(prefs.getFloat("lat", 45.3f).toDouble(), prefs.getFloat("lon", 6.4f).toDouble()))
            overlays.add(TilesOverlay(MapTileProviderBasic(ctx.applicationContext, Tuiles.sentiers), ctx.applicationContext).apply {
                loadingBackgroundColor = AColor.TRANSPARENT; loadingLineColor = AColor.TRANSPARENT
            })
            overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                    if (choisi != null) { choisi = null; return true }
                    points += TracePt(p.latitude, p.longitude, null); return true
                }
                override fun longPressHelper(p: GeoPoint) = false
            }))
            overlays.add(dossier)
            overlays.add(MyLocationNewOverlay(GpsMyLocationProvider(ctx), this).apply { enableMyLocation() })
        }
    }
    val cycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(cycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) { Lifecycle.Event.ON_RESUME -> carte.onResume(); Lifecycle.Event.ON_PAUSE -> carte.onPause(); else -> {} }
        }
        cycle.addObserver(obs); carte.onResume()
        onDispose { cycle.removeObserver(obs); carte.onPause(); carte.onDetach() }
    }

    // ---------- calcul du tracé (après une courte pause pour regrouper les modifications)
    val cle = points.toList()
    LaunchedEffect(cle, type, sentiers) {
        if (cle.size < 2) { trace = emptyList(); calcul = false; return@LaunchedEffect }
        calcul = true
        delay(350)
        val (t, ok) = vm.calculerParcours(cle, sentiers, type)
        trace = t; surSentiers = ok || !sentiers; calcul = false
    }

    // ---------- dessin
    LaunchedEffect(cle, trace, choisi) {
        dossier.items.clear()
        if (trace.size >= 2) dossier.add(Polyline(carte).apply {
            setPoints(trace.map { GeoPoint(it.lat, it.lon) })
            outlinePaint.color = primaire; outlinePaint.strokeWidth = 11f
            outlinePaint.strokeCap = Paint.Cap.ROUND; outlinePaint.strokeJoin = Paint.Join.ROUND
        }) else if (cle.size >= 2) dossier.add(Polyline(carte).apply {
            setPoints(Itin.passagesGeo(cle, type))
            outlinePaint.color = primaire; outlinePaint.strokeWidth = 6f
            outlinePaint.pathEffect = DashPathEffect(floatArrayOf(18f, 14f), 0f)
        })
        cle.forEachIndexed { i, p ->
            val icone = when {
                i == 0 -> R.drawable.ic_lu_circle_dot
                i == cle.lastIndex && type == TypeParcours.ALLER_RETOUR -> R.drawable.ic_lu_repeat
                i == cle.lastIndex && type == TypeParcours.ALLER -> R.drawable.ic_lu_flag
                else -> R.drawable.ic_lu_milestone
            }
            val couleur = if (i == choisi) CouleurEnreg.toArgb() else if (i == 0) AColor.rgb(46, 125, 50) else AColor.rgb(33, 33, 33)
            dossier.add(Marker(carte).apply {
                position = GeoPoint(p.lat, p.lon)
                icon = IconesCarte.epingle(ctx, couleur, icone)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM); setInfoWindow(null)
                isDraggable = true
                setOnMarkerClickListener { _, _ -> choisi = if (choisi == i) null else i; true }
                setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                    override fun onMarkerDrag(m: Marker) {}
                    override fun onMarkerDragStart(m: Marker) {}
                    override fun onMarkerDragEnd(m: Marker) { if (i < points.size) points[i] = points[i].copy(lat = m.position.latitude, lon = m.position.longitude) }
                })
            })
        }
        carte.invalidate()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Nouveau parcours") },
                navigationIcon = { IconButton(fin) { Ico(R.drawable.ic_lu_arrow_left, desc = "Retour") } },
                actions = {
                    IconButton({ if (points.isNotEmpty()) { points.removeAt(points.lastIndex); choisi = null } }, enabled = points.isNotEmpty()) {
                        Ico(R.drawable.ic_lu_undo_2, desc = "Annuler le dernier point")
                    }
                    TextButton({ enregistrer = true }, enabled = trace.size >= 2 && !calcul) { Text("Enregistrer") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                AndroidView({ carte }, Modifier.fillMaxSize())
                Column(Modifier.align(Alignment.TopCenter).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val aide = when {
                        points.isEmpty() -> "Touchez la carte pour placer le départ"
                        points.size == 1 -> "Touchez pour ajouter un point de passage ou l'arrivée"
                        choisi != null -> "Point sélectionné : supprimez-le ci-dessous, ou faites-le glisser"
                        else -> "Ajoutez des points · maintenez un point pour le déplacer"
                    }
                    Pilule(R.drawable.ic_lu_map_pin, aide)
                    if (calcul) { Spacer(Modifier.height(6.dp)); Pilule(null, "Calcul du tracé…", chargement = true) }
                    else if (!surSentiers && trace.isNotEmpty()) { Spacer(Modifier.height(6.dp)); Pilule(null, "Sentiers indisponibles : tracé en ligne droite", alerte = true) }
                }
                Column(Modifier.align(Alignment.BottomEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallFloatingActionButton({
                        val p = pos
                        if (p == null) vm.info("Position GPS pas encore disponible")
                        else if (points.isEmpty()) { points += TracePt(p.latitude, p.longitude, null, "Ma position"); carte.controller.animateTo(GeoPoint(p.latitude, p.longitude), maxOf(carte.zoomLevelDouble, 14.0), 600L) }
                        else carte.controller.animateTo(GeoPoint(p.latitude, p.longitude), maxOf(carte.zoomLevelDouble, 14.0), 600L)
                    }, containerColor = MaterialTheme.colorScheme.surface) { Ico(R.drawable.ic_lu_locate_fixed, desc = "Ma position") }
                }
            }
            PanneauParcours(
                points.size, type, { type = it }, sentiers, { sentiers = it }, trace,
                choisi = choisi, onSupprimer = { i -> if (i < points.size) points.removeAt(i); choisi = null },
                onDepartIci = { i -> if (i in points.indices && i > 0) { val p = points.removeAt(i); points.add(0, p) }; choisi = null },
            )
        }
    }

    if (enregistrer) {
        var nom by remember { mutableStateOf("Parcours du " + SimpleDateFormat("d MMM yyyy", Locale.FRANCE).format(Date())) }
        AlertDialog(
            onDismissRequest = { enregistrer = false },
            icon = { Ico(R.drawable.ic_lu_route) },
            title = { Text("Enregistrer le parcours") },
            text = { OutlinedTextField(nom, { nom = it }, label = { Text("Nom") }, singleLine = true) },
            confirmButton = {
                TextButton({ vm.enregistrerParcours(nom.ifBlank { "Parcours" }, trace, points.toList(), type); enregistrer = false; retour() }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton({ enregistrer = false }) { Text("Annuler") } },
        )
    }
    if (quitter) AlertDialog(
        onDismissRequest = { quitter = false },
        title = { Text("Abandonner ce parcours ?") },
        text = { Text("Les points placés seront perdus.") },
        confirmButton = { TextButton({ quitter = false; retour() }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Abandonner") } },
        dismissButton = { TextButton({ quitter = false }) { Text("Continuer") } },
    )
}

private object Itin {
    fun passagesGeo(pts: List<TracePt>, type: TypeParcours): List<GeoPoint> {
        val p = info.rando.refuges.data.Itineraires.passages(pts, type)
        return p.map { GeoPoint(it.lat, it.lon) }
    }
}

/** Réglages et résumé du parcours en cours de création (sans carte, pour les aperçus). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PanneauParcours(
    nbPoints: Int, type: TypeParcours, onType: (TypeParcours) -> Unit, sentiers: Boolean, onSentiers: (Boolean) -> Unit,
    trace: List<TracePt>, choisi: Int? = null, onSupprimer: (Int) -> Unit = {}, onDepartIci: (Int) -> Unit = {},
) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (choisi != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (choisi == 0) "Départ" else "Point ${choisi + 1}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (choisi > 0) OutlinedButton({ onDepartIci(choisi) }, shape = MaterialTheme.shapes.medium) { Text("En faire le départ") }
                    Button({ onSupprimer(choisi) }, shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                        Ico(R.drawable.ic_lu_trash_2, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Supprimer")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val icones = mapOf(TypeParcours.ALLER to R.drawable.ic_lu_flag, TypeParcours.BOUCLE to R.drawable.ic_lu_refresh_cw, TypeParcours.ALLER_RETOUR to R.drawable.ic_lu_arrow_left_right)
                TypeParcours.entries.forEachIndexed { i, t ->
                    SegmentedButton(type == t, { onType(t) }, SegmentedButtonDefaults.itemShape(i, TypeParcours.entries.size),
                        icon = { Ico(icones.getValue(t), taille = 16.dp) }, label = { Text(t.libelle, maxLines = 1) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Suivre les sentiers", style = MaterialTheme.typography.bodyLarge)
                    Text(if (sentiers) "Le tracé emprunte chemins et sentiers entre vos points" else "Ligne droite entre vos points (hors sentier)",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(sentiers, onSentiers)
            }
            if (trace.size >= 2) {
                val s = remember(trace) { Geo.stats(trace) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Chiffre(Geo.formatDistance(s.distance), "distance")
                    Chiffre("${s.dPlus.roundToInt()} m", "montée")
                    Chiffre("${s.dMoins.roundToInt()} m", "descente")
                    Chiffre(String.format(Locale.FRENCH, "%.1f", s.kmEffort), "km-effort")
                    Chiffre(Geo.formatHeures(s.heures), "marche")
                }
            } else Text(
                if (nbPoints == 0) "Placez au moins deux points. Choisissez « Boucle » pour revenir au départ par un autre chemin, « Aller-retour » pour faire demi-tour au dernier point."
                else "Placez encore un point pour calculer le tracé.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Chiffre(valeur: String, libelle: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(valeur, style = MaterialTheme.typography.titleSmall)
        Text(libelle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
