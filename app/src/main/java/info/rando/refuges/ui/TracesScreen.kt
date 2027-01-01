package info.rando.refuges.ui

import info.rando.refuges.EtatPreparation
import info.rando.refuges.data.Store
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
fun TracesScreen(vm: AppViewModel, onFiche: (Point) -> Unit, versCarte: (Double, Double) -> Unit) {
    val traces by vm.traces.collectAsStateWithLifecycle()
    val visibles by vm.tracesVisibles.collectAsStateWithLifecycle()
    var ouverte by remember { mutableStateOf<Trace?>(null) }
    var aSupprimer by remember { mutableStateOf<Trace?>(null) }
    val enreg by vm.enregistrement.collectAsStateWithLifecycle()
    val depart by vm.depart.collectAsStateWithLifecycle()
    val preparations by vm.preparations.collectAsStateWithLifecycle()
    val preparation by vm.preparation.collectAsStateWithLifecycle()
    val pos by vm.position.collectAsStateWithLifecycle()
    val boussole by vm.boussole.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var finEnreg by remember { mutableStateOf(false) }
    // permissions : localisation (obligatoire) + notifications (Android 13+, pour voir l'enregistrement en cours)
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val loc = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (loc) vm.demarrerEnregistrement() else vm.info("L'enregistrement a besoin de la localisation précise")
    }
    val demarrer = {
        val demandes = buildList {
            add(android.Manifest.permission.ACCESS_FINE_LOCATION); add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
            if (android.os.Build.VERSION.SDK_INT >= 33) add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        permissions.launch(demandes.toTypedArray())
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importerGpx) }
    val lancerImport = { importer.launch(arrayOf("application/gpx+xml", "application/octet-stream", "text/xml", "application/xml", "*/*")) }

    ouverte?.let { t ->
        DetailTrace(vm, t, onFiche, versCarte, retour = { ouverte = null }, supprimer = { aSupprimer = t })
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
            if (traces.isNotEmpty()) item { TitreSection("Mes traces", R.drawable.ic_lu_route, Modifier.padding(top = 8.dp)) }
            if (traces.isEmpty()) item {
                EtatVide(R.drawable.ic_lu_route, "Aucune trace importée",
                    "Importez un fichier GPX (itinéraire préparé, reçu par mail, exporté d'une montre…) pour l'afficher sur la carte, " +
                        "voir distance et dénivelé, et trouver refuges et points d'eau le long du parcours.",
                    action = {
                        Button(lancerImport, shape = MaterialTheme.shapes.medium) { Ico(R.drawable.ic_lu_file_up, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Importer un GPX") }
                    })
            }
            items(traces, key = { it.id }) { t ->
                val s = remember(t.id) { Geo.stats(t.points) }
                Surface(Modifier.fillMaxWidth().clickableSimple { ouverte = t }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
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
                TextButton({ vm.supprimerTrace(t); aSupprimer = null; if (ouverte?.id == t.id) ouverte = null },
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
    retour: () -> Unit, supprimer: () -> Unit,
) {
    val pos by vm.position.collectAsStateWithLifecycle()
    val boussole by vm.boussole.collectAsStateWithLifecycle()
    val s = remember(t.id) { Geo.stats(t.points) }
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
                actions = { IconButton(supprimer) { Ico(R.drawable.ic_lu_trash_2, desc = "Supprimer") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Bloc {
                    StatsTrace(s)
                    if (s.altMin != null) Text("Altitude de ${s.altMin.roundToInt()} à ${s.altMax!!.roundToInt()} m", style = MaterialTheme.typography.bodyMedium)
                    if (s.distance > 0) {
                        // temps de marche, méthode DIN 33466 simplifiée
                        val dh = s.distance / 4000; val v = s.dPlus / 300 + s.dMoins / 500
                        val h = maxOf(dh, v) + minOf(dh, v) / 2
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Ico(R.drawable.ic_lu_clock, taille = 16.dp, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(8.dp))
                            Text("Environ ${h.toInt()} h ${String.format(Locale.FRENCH, "%02d", ((h % 1) * 60).roundToInt())} de marche, hors pauses", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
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
                }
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
private fun Profil(pts: List<TracePt>) {
    val couleur = MaterialTheme.colorScheme.primary
    val grille = MaterialTheme.colorScheme.outlineVariant
    val avecAlt = remember(pts) {
        var cumul = 0.0
        pts.mapIndexedNotNull { i, p ->
            if (i > 0) cumul += Geo.distance(pts[i - 1].lat, pts[i - 1].lon, p.lat, p.lon)
            p.ele?.let { cumul to it }
        }
    }
    val min = avecAlt.minOf { it.second }; val max = avecAlt.maxOf { it.second }; val total = avecAlt.last().first
    Bloc {
        TitreSection("Profil", R.drawable.ic_lu_mountain_snow)
        Row {
            Column(Modifier.height(130.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text("${max.roundToInt()} m", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${min.roundToInt()} m", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Canvas(Modifier.fillMaxWidth().height(130.dp)) {
                val dz = (max - min).coerceAtLeast(1.0)
                val ligne = Path()
                avecAlt.forEachIndexed { i, (d, e) ->
                    val x = (d / total * size.width).toFloat()
                    val y = (size.height - (e - min) / dz * size.height * 0.92).toFloat()
                    if (i == 0) ligne.moveTo(x, y) else ligne.lineTo(x, y)
                }
                val aire = Path().apply { addPath(ligne); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                for (k in 0..3) drawLine(grille, Offset(0f, size.height * k / 3), Offset(size.width, size.height * k / 3), strokeWidth = 1f)
                drawPath(aire, Brush.verticalGradient(listOf(couleur.copy(alpha = .35f), couleur.copy(alpha = .02f))))
                drawPath(ligne, couleur, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Text("0 → ${Geo.formatDistance(total)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
