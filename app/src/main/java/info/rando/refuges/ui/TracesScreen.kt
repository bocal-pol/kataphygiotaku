package info.rando.refuges.ui

import info.rando.refuges.EtatPreparation
import info.rando.refuges.data.Store
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.rando.refuges.AppViewModel
import info.rando.refuges.R
import info.rando.refuges.data.Point
import info.rando.refuges.data.Trace
import info.rando.refuges.data.TracePt
import info.rando.refuges.util.Geo
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TracesScreen(vm: AppViewModel, onFiche: (Point) -> Unit, versCarte: (Double, Double) -> Unit,
                 onItineraires: () -> Unit = {}, onCreer: () -> Unit = {}) {
    val traces by vm.traces.collectAsStateWithLifecycle()
    val visibles by vm.tracesVisibles.collectAsStateWithLifecycle()
    var ouverteId by remember { mutableStateOf<String?>(null) }
    // la trace ouverte suit la liste (étapes ou altitudes ajoutées)
    val ouverte = traces.firstOrNull { it.id == ouverteId }
    val aOuvrir by vm.traceAOuvrir.collectAsStateWithLifecycle()
    LaunchedEffect(aOuvrir, traces) { aOuvrir?.let { id -> if (traces.any { it.id == id }) { ouverteId = id; vm.traceAOuvrir.value = null } } }
    var aSupprimer by remember { mutableStateOf<Trace?>(null) }
    val enreg by vm.enregistrement.collectAsStateWithLifecycle()
    val depart by vm.depart.collectAsStateWithLifecycle()
    val preparations by vm.preparations.collectAsStateWithLifecycle()
    val preparation by vm.preparation.collectAsStateWithLifecycle()
    val pos by vm.position.collectAsStateWithLifecycle()
    val boussole by vm.boussole.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var finEnreg by remember { mutableStateOf(false) }
    var fusion by remember { mutableStateOf(false) }
    val guidage by vm.guidage.collectAsStateWithLifecycle()
    var actionPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    // permissions : localisation (obligatoire) + notifications (Android 13+, pour voir l'enregistrement en cours)
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val loc = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (loc) actionPermission?.invoke() else vm.info("Cette fonction a besoin de la localisation précise")
        actionPermission = null
    }
    val demanderPermissions = {
        val demandes = buildList {
            add(android.Manifest.permission.ACCESS_FINE_LOCATION); add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
            if (android.os.Build.VERSION.SDK_INT >= 33) add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        permissions.launch(demandes.toTypedArray())
    }
    val demarrer = { actionPermission = { vm.demarrerEnregistrement() }; demanderPermissions() }
    val guider: (Trace) -> Unit = { t -> actionPermission = { vm.demarrerGuidage(t) }; demanderPermissions() }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importerGpx) }
    val lancerImport = { importer.launch(arrayOf("application/gpx+xml", "application/octet-stream", "text/xml", "application/xml", "*/*")) }

    ouverte?.let { t ->
        DetailTrace(vm, t, onFiche, versCarte, retour = { ouverteId = null }, supprimer = { aSupprimer = t }, onGuider = { guider(t) })
    } ?: Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = { LargeTopAppBar(title = { Text("Traces") }, colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)) },
        floatingActionButton = {
            if (traces.isNotEmpty()) ExtendedFloatingActionButton(
                onClick = lancerImport, shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Ico(R.drawable.ic_lu_file_up) }, text = { Text("Importer un GPX") },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (guidage.actif) item {
                BlocGuidage(guidage, vm::arreterGuidage, vm::alertesGuidage, boussole = boussole,
                    onCarte = { guidage.suivi?.let { s -> guidage.pts.getOrNull(s.index) }?.let { p -> versCarte(p.lat, p.lon) } })
            }
            item {
                BlocEnregistrement(enreg, onDemarrer = demarrer, onPause = vm::pauseEnregistrement,
                    onReprendre = vm::reprendreEnregistrement, onArreter = { finEnreg = true })
            }
            item {
                val d = depart
                if (d != null) CarteRetourDepart(d, pos, boussole, cheminM = if (enreg.actif) enreg.distance else null,
                    onCarte = { versCarte(d.lat, d.lon) }, onNaviguer = { naviguerVers(ctx, d.lat, d.lon, "Point de départ") },
                    onEffacer = if (enreg.actif) null else vm::effacerDepart)
                else OutlinedButton(vm::definirDepartIci, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                    Ico(R.drawable.ic_lu_flag, taille = 16.dp); Spacer(Modifier.width(8.dp)); Text("Mémoriser mon point de départ ici")
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onItineraires, Modifier.weight(1f), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)) {
                        Ico(R.drawable.ic_lu_signpost, taille = 18.dp); Spacer(Modifier.width(6.dp)); Text("GR, Compostelle…", maxLines = 1)
                    }
                    FilledTonalButton(onCreer, Modifier.weight(1f), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)) {
                        Ico(R.drawable.ic_lu_pencil_line, taille = 18.dp); Spacer(Modifier.width(6.dp)); Text("Créer un parcours", maxLines = 1)
                    }
                }
            }
            if (traces.isNotEmpty()) item {
                TitreSection("Mes traces", R.drawable.ic_lu_route, Modifier.padding(top = 8.dp), action = if (traces.size >= 2) ({
                    TextButton({ fusion = true }) { Ico(R.drawable.ic_lu_spline, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Fusionner") }
                }) else null)
            }
            if (traces.isEmpty()) item {
                EtatVide(R.drawable.ic_lu_route, "Aucune trace importée",
                    "Importez un fichier GPX, choisissez un sentier balisé ou dessinez votre parcours pour l'afficher sur la carte, " +
                        "voir distance et dénivelé, et trouver refuges et points d'eau le long du parcours.",
                    action = {
                        Button(lancerImport, shape = MaterialTheme.shapes.medium) { Ico(R.drawable.ic_lu_file_up, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Importer un GPX") }
                    })
            }
            items(traces, key = { it.id }) { t ->
                val s = remember(t.id) { Geo.stats(t.points) }
                Surface(Modifier.fillMaxWidth().clickableSimple { ouverteId = t.id }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                                Ico(R.drawable.ic_lu_route, tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(t.nom, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 2)
                            IconButton({ aSupprimer = t }) { Ico(R.drawable.ic_lu_trash_2, desc = "Supprimer", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        StatsTrace(s)
                        if (s.distance > 0) Text("${km1(s.kmEffort)} km-effort · ≈ ${Geo.formatHeures(s.heures)} de marche",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val prep = preparations[t.id]
                        val enCours = preparation?.takeIf { it.traceId == t.id }
                        if (enCours != null) Text(enCours.etape, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        else if (prep != null) Fait(R.drawable.ic_lu_check, "Disponible hors ligne", LocalExtras.current.succes)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Afficher sur la carte", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(t.id in visibles, { vm.basculerTrace(t.id) })
                        }
                    }
                }
            }
        }
    }

    if (fusion) DialogueFusion(traces, onFusionner = { ids, nom -> vm.fusionnerTraces(ids, nom); fusion = false }, fermer = { fusion = false })

    if (finEnreg) DialogueFinEnregistrement(enreg,
        onEnregistrer = { nom -> finEnreg = false; vm.terminerEnregistrement(nom) },
        onAbandonner = { finEnreg = false; vm.terminerEnregistrement(null) },
        onContinuer = { finEnreg = false })

    aSupprimer?.let { t ->
        AlertDialog(
            onDismissRequest = { aSupprimer = null },
            icon = { Ico(R.drawable.ic_lu_trash_2) },
            title = { Text("Supprimer la trace ?") },
            text = { Text("« ${t.nom} » sera retirée de l'application. Le fichier d'origine n'est pas modifié.") },
            confirmButton = {
                TextButton({ vm.supprimerTrace(t); aSupprimer = null; if (ouverteId == t.id) ouverteId = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Supprimer") }
            },
            dismissButton = { TextButton({ aSupprimer = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun StatsTrace(s: Geo.StatsTrace) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stat(R.drawable.ic_lu_ruler, if (s.distance > 0) Geo.formatDistance(s.distance) else "—", "Distance", Modifier.weight(1f))
        Stat(R.drawable.ic_lu_trending_up, "${s.dPlus.roundToInt()} m", "Montée", Modifier.weight(1f))
        Stat(R.drawable.ic_lu_trending_down, "${s.dMoins.roundToInt()} m", "Descente", Modifier.weight(1f))
    }
}

@Composable
private fun Stat(icone: Int, valeur: String, libelle: String, modifier: Modifier) {
    Column(modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(10.dp)) {
        Ico(icone, taille = 16.dp, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        Text(valeur, style = MaterialTheme.typography.titleSmall)
        Text(libelle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailTrace(
    vm: AppViewModel, t: Trace, onFiche: (Point) -> Unit, versCarte: (Double, Double) -> Unit,
    retour: () -> Unit, supprimer: () -> Unit, onGuider: () -> Unit = {},
) {
    val guidage by vm.guidage.collectAsStateWithLifecycle()
    val pos by vm.position.collectAsStateWithLifecycle()
    val boussole by vm.boussole.collectAsStateWithLifecycle()
    val s = remember(t.id) { Geo.stats(t.points) }
    val etapes by produceState(emptyList<Geo.Etape>(), t.id) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Geo.etapes(t) } }
    var marge by remember { mutableDoubleStateOf(1000.0) }
    var leLong by remember { mutableStateOf<List<Pair<Point, Double>>?>(null) }
    LaunchedEffect(t.id, marge) { leLong = null; leLong = vm.pointsLeLongDe(t, marge) }
    BackHandler { retour() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(t.nom, maxLines = 1) },
                navigationIcon = { IconButton(retour) { Ico(R.drawable.ic_lu_arrow_left, desc = "Retour") } },
                actions = {
                    IconButton({ vm.inverserTrace(t) }) { Ico(R.drawable.ic_lu_arrow_left_right, desc = "Inverser le sens") }
                    IconButton(supprimer) { Ico(R.drawable.ic_lu_trash_2, desc = "Supprimer") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (guidage.actif && guidage.traceId == t.id) item {
                BlocGuidage(guidage, vm::arreterGuidage, vm::alertesGuidage, boussole = boussole)
            }
            item {
                Bloc {
                    StatsTrace(s)
                    if (s.altMin != null) Text("Altitude de ${s.altMin.roundToInt()} à ${s.altMax!!.roundToInt()} m", style = MaterialTheme.typography.bodyMedium)
                    if (s.distance > 0) StatsEffort(s)
                    pos?.let { p ->
                        val d = Geo.distanceATrace(p.latitude, p.longitude, t.points.ifEmpty { t.waypoints })
                        Fait(if (d < 150) R.drawable.ic_lu_check else R.drawable.ic_lu_map_pin,
                            if (d < 150) "Vous êtes sur la trace" else "À ${Geo.formatDistance(d)} de la trace",
                            if (d < 150) LocalExtras.current.succes else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button({
                        val pts = t.points.ifEmpty { t.waypoints }
                        val b = Geo.bboxTrace(pts, 0.0)
                        vm.tracesVisibles.value = vm.tracesVisibles.value + t.id
                        vm.centrer((b.sud + b.nord) / 2, (b.ouest + b.est) / 2, 12.0)
                        versCarte((b.sud + b.nord) / 2, (b.ouest + b.est) / 2)
                    }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                        Ico(R.drawable.ic_lu_map, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Voir sur la carte")
                    }
                    if (!(guidage.actif && guidage.traceId == t.id)) FilledTonalButton(onGuider, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                        Ico(R.drawable.ic_lu_navigation_2, taille = 18.dp); Spacer(Modifier.width(8.dp))
                        Text(if (guidage.actif) "Suivre cette trace à la place" else "Suivre cette trace (guidage)")
                    }
                }
            }
            item { OutilsTrace(vm, t, etapes.size) }
            if (etapes.size > 1) item {
                EtapesParcours(etapes) { st -> vm.tracesVisibles.value = vm.tracesVisibles.value + t.id; vm.centrer(st.lat, st.lon, 15.0); versCarte(st.lat, st.lon) }
            }
            item { BlocHorsLigne(vm, t) }
            if (t.points.count { it.ele != null } > 10) item { Profil(t.points) }
            item {
                TitreSection("Le long du parcours", R.drawable.ic_lu_tent, Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val choix = listOf(300.0, 1000.0, 3000.0)
                    choix.forEachIndexed { i, m ->
                        SegmentedButton(marge == m, { marge = m }, SegmentedButtonDefaults.itemShape(i, choix.size), icon = {},
                            label = { Text("< ${Geo.formatDistance(m)}") })
                    }
                }
            }
            val l = leLong
            if (l == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            else if (l.isEmpty()) item { Text("Aucun point trouvé près de la trace.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else items(l, key = { it.first.id }) { (p, km) ->
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
                    LignePoint(p, pos, boussole, onClick = { onFiche(p) }, extra = "km ${String.format(Locale.FRENCH, "%.1f", km)}")
                }
            }
        }
    }
}

@Composable
private fun Profil(pts: List<TracePt>) = Bloc {
    TitreSection("Profil", R.drawable.ic_lu_mountain_snow)
    ProfilTrace(pts)
}

/**
 * Profil d'altitude. En guidage, [faitM] place la position (partie parcourue estompée, point et altitude actuelle)
 * et [stations] marque les étapes.
 */
@Composable
fun ProfilTrace(pts: List<TracePt>, faitM: Double? = null, stations: List<Geo.Station> = emptyList(), hauteur: androidx.compose.ui.unit.Dp = 130.dp) {
    val couleur = MaterialTheme.colorScheme.primary
    val grille = MaterialTheme.colorScheme.outlineVariant
    val passe = MaterialTheme.colorScheme.onSurfaceVariant
    val pos = CouleurEnreg
    val avecAlt = remember(pts) {
        var cumul = 0.0
        pts.mapIndexedNotNull { i, p ->
            if (i > 0) cumul += Geo.distance(pts[i - 1].lat, pts[i - 1].lon, p.lat, p.lon)
            p.ele?.let { cumul to it }
        }
    }
    if (avecAlt.size < 2) return
    val min = avecAlt.minOf { it.second }; val max = avecAlt.maxOf { it.second }; val total = avecAlt.last().first.coerceAtLeast(1.0)
    Row {
        Column(Modifier.height(hauteur), verticalArrangement = Arrangement.SpaceBetween) {
            Text("${max.roundToInt()} m", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${min.roundToInt()} m", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Canvas(Modifier.fillMaxWidth().height(hauteur)) {
            val dz = (max - min).coerceAtLeast(1.0)
            fun x(d: Double) = (d / total * size.width).toFloat()
            fun y(e: Double) = (size.height - (e - min) / dz * size.height * 0.92).toFloat()
            val ligne = Path()
            avecAlt.forEachIndexed { i, (d, e) -> if (i == 0) ligne.moveTo(x(d), y(e)) else ligne.lineTo(x(d), y(e)) }
            val aire = Path().apply { addPath(ligne); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            for (k in 0..3) drawLine(grille, Offset(0f, size.height * k / 3), Offset(size.width, size.height * k / 3), strokeWidth = 1f)
            drawPath(aire, Brush.verticalGradient(listOf(couleur.copy(alpha = .35f), couleur.copy(alpha = .02f))))
            drawPath(ligne, couleur, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
            // étapes
            stations.drop(1).dropLast(1).forEach { st ->
                val sx = x(st.km * 1000)
                drawLine(grille, Offset(sx, 0f), Offset(sx, size.height), strokeWidth = 1.5.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            }
            // position : partie parcourue voilée, repère
            faitM?.let { f ->
                val fx = x(f.coerceIn(0.0, total))
                drawRect(passe.copy(alpha = .12f), Offset(0f, 0f), androidx.compose.ui.geometry.Size(fx, size.height))
                val e = avecAlt.minByOrNull { kotlin.math.abs(it.first - f) }?.second ?: min
                drawLine(pos, Offset(fx, 0f), Offset(fx, size.height), strokeWidth = 2.dp.toPx())
                drawCircle(androidx.compose.ui.graphics.Color.White, 7.dp.toPx(), Offset(fx, y(e)))
                drawCircle(pos, 5.dp.toPx(), Offset(fx, y(e)))
            }
        }
    }
    Text(if (faitM == null) "0 → ${Geo.formatDistance(total)}" else "${Geo.formatDistance(faitM)} parcourus sur ${Geo.formatDistance(total)}",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Préparation hors ligne : tout télécharger le long de la trace avant de partir. */
@Composable
private fun BlocHorsLigne(vm: AppViewModel, t: Trace) {
    val preparations by vm.preparations.collectAsStateWithLifecycle()
    val enCours by vm.preparation.collectAsStateWithLifecycle()
    var dialogue by remember { mutableStateOf(false) }
    BlocHorsLigneContenu(preparations[t.id], enCours?.takeIf { it.traceId == t.id }, { dialogue = true }, vm::annulerPreparation)
    if (dialogue) DialoguePreparation(vm, t, fermer = { dialogue = false })
}

@Composable
fun BlocHorsLigneContenu(prep: Store.Preparation?, e: EtatPreparation?, onPreparer: () -> Unit, onAnnuler: () -> Unit) {
    Bloc {
        TitreSection("Hors ligne", R.drawable.ic_lu_cloud_off)
        when {
            e != null -> {
                Text(e.etape, style = MaterialTheme.typography.bodyMedium)
                if (e.total > 0) LinearProgressIndicator({ e.fait.toFloat() / e.total }, Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton(onAnnuler, contentPadding = PaddingValues(0.dp)) { Text("Annuler") }
            }
            prep != null -> {
                Fait(R.drawable.ic_lu_check, "Itinéraire disponible sans réseau", LocalExtras.current.succes)
                Text("${prep.pointsOsm} lieux OpenStreetMap et ${prep.refuges} refuges dans une bande de ${prep.margeKm.toInt()} km" +
                    (if (prep.carte > 0) ", ${prep.carte} tuiles de carte IGN/SwissTopo" else "") +
                    " · préparé le " + java.text.SimpleDateFormat("d MMM yyyy", Locale.FRANCE).format(java.util.Date(prep.date)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onPreparer, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                    Ico(R.drawable.ic_lu_refresh_cw, taille = 16.dp); Spacer(Modifier.width(8.dp)); Text("Mettre à jour")
                }
            }
            else -> {
                Text("Avant de partir, téléchargez les points d'eau, campings, ravitaillements, refuges… tout le long de la trace : " +
                    "ils resteront disponibles sans réseau, même sur plusieurs pays.",
                    style = MaterialTheme.typography.bodyMedium)
                Button(onPreparer, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                    Ico(R.drawable.ic_lu_download, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Préparer l'itinéraire hors ligne")
                }
            }
        }
    }
}

@Composable
private fun DialoguePreparation(vm: AppViewModel, t: Trace, fermer: () -> Unit) {
    var marge by remember { mutableDoubleStateOf(2.0) }
    var carte by remember { mutableStateOf(true) }
    val (zones, troncons) = remember(marge) { vm.estimerPreparation(t, marge) }
    val km = remember(t.id) { Geo.stats(t.points).distance / 1000 }
    AlertDialog(
        onDismissRequest = fermer,
        icon = { Ico(R.drawable.ic_lu_download) },
        title = { Text("Préparer hors ligne") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Largeur de la bande autour de la trace", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val choix = listOf(1.0, 2.0, 5.0)
                    choix.forEachIndexed { i, m ->
                        SegmentedButton(marge == m, { marge = m }, SegmentedButtonDefaults.itemShape(i, choix.size), icon = {}, label = { Text("${m.toInt()} km") })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Fond de carte", style = MaterialTheme.typography.bodyMedium)
                        Text("IGN (France) et SwissTopo (Suisse) le long du tracé. Ailleurs, seules les zones déjà vues restent en cache.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(carte, { carte = it })
                }
                Text("${km.roundToInt()} km de trace · $zones zones OpenStreetMap · $troncons tronçons refuges.info" +
                    " · environ ${((zones * 40 + troncons * 20) / 1024.0 + if (carte) km * 0.12 else 0.0).let { if (it < 1) "< 1" else it.roundToInt().toString() }} Mo. " +
                    "À faire en wifi, quelques minutes pour un long itinéraire.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton({ vm.preparerHorsLigne(t, marge, carte); fermer() }) { Text("Télécharger") } },
        dismissButton = { TextButton(fermer) { Text("Annuler") } },
    )
}

private fun km1(km: Double) = String.format(Locale.FRENCH, "%.1f", km)

/** Kilomètre-effort et temps de marche estimé. */
@Composable
fun StatsEffort(s: Geo.StatsTrace) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stat(R.drawable.ic_lu_footprints, "${km1(s.kmEffort)} km-e", "Kilomètre-effort", Modifier.weight(1f))
        Stat(R.drawable.ic_lu_clock, Geo.formatHeures(s.heures), "Marche estimée", Modifier.weight(1f))
    }
    Text("Kilomètre-effort = distance + 1 km par 100 m de montée : ${km1(s.distance / 1000)} km + ${s.dPlus.roundToInt()} m ↗ " +
        "équivalent à ${km1(s.kmEffort)} km sur le plat. Temps hors pauses (4 km/h, 300 m/h en montée, 500 m/h en descente).",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Stations du parcours et tronçons qui les relient, en frise verticale. */
@Composable
fun EtapesParcours(etapes: List<Geo.Etape>, onStation: (Geo.Station) -> Unit) {
    val prim = MaterialTheme.colorScheme.primary
    val ligne = MaterialTheme.colorScheme.outlineVariant
    Bloc {
        TitreSection("Étapes du parcours", R.drawable.ic_lu_flag)
        Text("${etapes.size} tronçons · touchez une station pour la voir sur la carte",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Column {
            etapes.forEachIndexed { i, e ->
                if (i == 0) LigneStation(e.de, prim, ligne, premier = true, dernier = false, onStation)
                Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Box(Modifier.width(2.dp).fillMaxHeight().background(ligne))
                    }
                    Surface(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp).fillMaxWidth(), shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${km1(e.stats.distance / 1000)} km", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.width(10.dp))
                                Ico(R.drawable.ic_lu_trending_up, taille = 14.dp, tint = prim); Text(" ${e.stats.dPlus.roundToInt()} m", style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.width(8.dp))
                                Ico(R.drawable.ic_lu_trending_down, taille = 14.dp, tint = prim); Text(" ${e.stats.dMoins.roundToInt()} m", style = MaterialTheme.typography.bodyMedium)
                            }
                            Text("${km1(e.stats.kmEffort)} km-effort · ≈ ${Geo.formatHeures(e.stats.heures)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                LigneStation(e.a, prim, ligne, premier = false, dernier = i == etapes.size - 1, onStation)
            }
        }
    }
}

@Composable
private fun LigneStation(st: Geo.Station, prim: androidx.compose.ui.graphics.Color, ligne: androidx.compose.ui.graphics.Color,
                         premier: Boolean, dernier: Boolean, onStation: (Geo.Station) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onStation(st) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (premier || dernier) prim else MaterialTheme.colorScheme.surface)
            .border(2.dp, prim, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
            if (premier || dernier) Ico(if (premier) R.drawable.ic_lu_circle_dot else R.drawable.ic_lu_flag, taille = 14.dp,
                tint = MaterialTheme.colorScheme.onPrimary)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(st.nom, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            Text("km ${km1(st.km)}" + (st.alt?.let { " · ${it.roundToInt()} m" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Découpage en étapes et altitudes manquantes. */
@Composable
private fun OutilsTrace(vm: AppViewModel, t: Trace, nbEtapes: Int) {
    val travail by vm.travail.collectAsStateWithLifecycle()
    var decoupe by remember { mutableStateOf(false) }
    val sansAlt = remember(t) { t.points.isNotEmpty() && t.points.count { it.ele != null } < t.points.size / 2 }
    val km = remember(t) { Geo.stats(t.points).distance / 1000 }
    if (!sansAlt && km < 30 && travail == null) return
    Bloc {
        travail?.let { w ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
                Text(w, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (sansAlt) {
            Text("Ce fichier ne contient pas d'altitudes : montée, descente et kilomètre-effort sont faussés.", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton({ vm.completerAltitudes(t) }, Modifier.fillMaxWidth(), enabled = travail == null, shape = MaterialTheme.shapes.medium) {
                Ico(R.drawable.ic_lu_mountain, taille = 16.dp); Spacer(Modifier.width(8.dp)); Text("Ajouter les altitudes")
            }
        }
        if (km >= 30) {
            Text(if (nbEtapes > 1) "Redécouper en étapes de la longueur de votre choix, aux villes et villages traversés."
                else "Itinéraire de ${km.roundToInt()} km : découpez-le en étapes, arrêt dans une ville ou un village chaque jour.",
                style = MaterialTheme.typography.bodyMedium)
            Button({ decoupe = true }, Modifier.fillMaxWidth(), enabled = travail == null, shape = MaterialTheme.shapes.medium) {
                Ico(R.drawable.ic_lu_milestone, taille = 16.dp); Spacer(Modifier.width(8.dp)); Text("Proposer des étapes")
            }
        }
    }
    if (decoupe) {
        var km by remember { mutableDoubleStateOf(22.0) }
        AlertDialog(
            onDismissRequest = { decoupe = false },
            icon = { Ico(R.drawable.ic_lu_milestone) },
            title = { Text("Longueur des étapes") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${km.roundToInt()} km par jour environ", style = MaterialTheme.typography.titleMedium)
                    Slider(km.toFloat(), { km = it.toDouble() }, valueRange = 10f..40f, steps = 29)
                    Text("Chaque étape s'arrête dans la localité la plus adaptée autour de cette distance (une ville plutôt qu'un hameau). " +
                        "Les étapes existantes du fichier sont conservées.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton({ vm.decouperEtapes(t, km); decoupe = false }) { Text("Découper") } },
            dismissButton = { TextButton({ decoupe = false }) { Text("Annuler") } },
        )
    }
}

/**
 * Choix des traces à fusionner, dans l'ordre où on les coche (ex. Via Mosana, puis GR 654, puis Camino Francés).
 */
@Composable
fun DialogueFusion(traces: List<Trace>, onFusionner: (List<String>, String) -> Unit, fermer: () -> Unit) {
    val ordre = remember { mutableStateListOf<String>() }
    var nom by remember { mutableStateOf("") }
    var nomModifie by remember { mutableStateOf(false) }
    val choisies = ordre.mapNotNull { id -> traces.firstOrNull { it.id == id } }
    if (!nomModifie) nom = choisies.joinToString(" + ") { it.nom }.take(80)
    val km = remember(ordre.toList()) { choisies.sumOf { Geo.stats(it.points).distance } / 1000 }
    AlertDialog(
        onDismissRequest = fermer,
        icon = { Ico(R.drawable.ic_lu_spline) },
        title = { Text("Fusionner des traces") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Cochez les tronçons dans l'ordre du parcours. Leur sens est ajusté automatiquement pour qu'ils se suivent ; les traces d'origine sont conservées.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    traces.forEach { t ->
                        val rang = ordre.indexOf(t.id)
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                            .clickableSimple { if (rang >= 0) ordre.remove(t.id) else ordre.add(t.id) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(26.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .background(if (rang >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center) {
                                if (rang >= 0) Text("${rang + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(t.nom, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                        }
                    }
                }
                if (choisies.size >= 2) {
                    OutlinedTextField(nom, { nom = it; nomModifie = true }, label = { Text("Nom de la trace fusionnée") }, singleLine = true)
                    Text("≈ ${km.roundToInt()} km au total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton({ onFusionner(ordre.toList(), nom.ifBlank { "Traces fusionnées" }) }, enabled = choisies.size >= 2) { Text("Fusionner") } },
        dismissButton = { TextButton(fermer) { Text("Annuler") } },
    )
}
