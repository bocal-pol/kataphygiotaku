package info.rando.refuges.ui

import android.location.Location
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.shape.CircleShape
import info.rando.refuges.util.Geo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.rando.refuges.AppViewModel
import info.rando.refuges.R
import info.rando.refuges.data.Categorie
import info.rando.refuges.data.Point
import kotlin.math.roundToInt

private val ABRIS = setOf(Categorie.CABANE, Categorie.REFUGE, Categorie.GITE, Categorie.ABRI)
private val EAUX = setOf(Categorie.EAU)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProchesScreen(vm: AppViewModel, onFiche: (Point) -> Unit, versCarte: (Double, Double) -> Unit) {
    val pos by vm.position.collectAsStateWithLifecycle()
    val boussole by vm.boussole.collectAsStateWithLifecycle()
    val proches by vm.proches.collectAsStateWithLifecycle()
    val chargement by vm.chargementProches.collectAsStateWithLifecycle()
    val rayon by vm.rayonKm.collectAsStateWithLifecycle()
    val osm by vm.coucheOsm.collectAsStateWithLifecycle()
    val etatOsm by vm.etatOsm.collectAsStateWithLifecycle()
    val depart by vm.depart.collectAsStateWithLifecycle()
    val enreg by vm.enregistrement.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(pos != null, rayon, osm) { if (pos != null) vm.chargerProches() }
    ProchesContenu(pos, boussole, proches, chargement, rayon, osm, etatOsm,
        onRayon = { vm.rayonKm.value = it }, onOsm = { vm.coucheOsm.value = it }, onRafraichir = { vm.chargerProches() }, onFiche = onFiche,
        depart = depart, cheminM = if (enreg.actif) enreg.distance else null,
        onDepartCarte = { depart?.let { versCarte(it.lat, it.lon) } },
        onDepartNaviguer = { depart?.let { naviguerVers(ctx, it.lat, it.lon, "Point de départ") } })
}

/** Contenu sans ViewModel (prévisualisable). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProchesContenu(
    pos: Location?, boussole: Float?, proches: List<Point>, chargement: Boolean, rayon: Double, osm: Boolean, etatOsm: String?,
    onRayon: (Double) -> Unit, onOsm: (Boolean) -> Unit, onRafraichir: () -> Unit, onFiche: (Point) -> Unit,
    depart: info.rando.refuges.util.PointDepart? = null, cheminM: Double? = null,
    onDepartCarte: () -> Unit = {}, onDepartNaviguer: () -> Unit = {},
) {
    var filtre by remember { mutableStateOf<Set<Categorie>>(emptySet()) }
    var seulementEau by remember { mutableStateOf(false) }
    val liste = proches.filter {
        (if (filtre.isEmpty()) it.categorie !in Categorie.SERVICES else it.categorie in filtre) &&
            (!seulementEau || it.categorie == Categorie.EAU || it.categorie == Categorie.CIMETIERE || it.info("eau")?.valeur == "Oui")
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LargeTopAppBar(
            title = {
                Column {
                    Text("Autour de moi")
                    pos?.let {
                        Text("Position à ± ${it.accuracy.roundToInt()} m" + (if (it.hasAltitude()) " · ${it.altitude.roundToInt()} m d'altitude" else ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            actions = { IconButton(onRafraichir, enabled = pos != null) { Ico(R.drawable.ic_lu_refresh_cw, desc = "Actualiser") } },
            colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        if (pos == null) {
            EtatVide(R.drawable.ic_lu_locate_fixed, "Recherche de votre position…",
                "Activez la localisation et autorisez l'application. En extérieur, le GPS peut mettre quelques dizaines de secondes.")
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            // Retour au départ (si un point de départ est mémorisé)
            depart?.let { d ->
                item {
                    CarteRetourDepart(d, pos, boussole, cheminM, onCarte = onDepartCarte, onNaviguer = onDepartNaviguer, onEffacer = null,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                }
            }
            // Les deux essentiels : où dormir, où boire
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Essentiel("Abri le plus proche", R.drawable.ic_lu_tent, proches.firstOrNull { it.categorie in ABRIS && !it.ferme },
                        pos, boussole, Modifier.weight(1f), onFiche)
                    Essentiel("Eau la plus proche", R.drawable.ic_lu_droplet, proches.firstOrNull { it.categorie in EAUX },
                        pos, boussole, Modifier.weight(1f), onFiche)
                }
            }
            item {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        val choix = listOf(2.0, 5.0, 10.0, 20.0)
                        choix.forEachIndexed { i, r ->
                            SegmentedButton(rayon == r, { onRayon(r) }, SegmentedButtonDefaults.itemShape(i, choix.size),
                                icon = {}, label = { Text("${r.toInt()} km") })
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(seulementEau, { seulementEau = !seulementEau }, label = { Text("Eau") },
                            leadingIcon = { Ico(R.drawable.ic_lu_droplet, taille = 16.dp) }, shape = MaterialTheme.shapes.small)
                        listOf(Categorie.CABANE, Categorie.REFUGE, Categorie.GITE, Categorie.ABRI, Categorie.EAU, Categorie.CIMETIERE,
                            Categorie.CAMPING, Categorie.BIVOUAC, Categorie.RAVITAILLEMENT, Categorie.DEA, Categorie.TOILETTES, Categorie.GARE,
                            Categorie.PASSAGE).forEach { c ->
                            val sel = c in filtre
                            FilterChip(sel, { filtre = if (sel) filtre - c else filtre + c }, label = { Text(c.label.substringBefore(" (")) },
                                leadingIcon = { Ico(c.icone(), taille = 16.dp, tint = if (sel) c.couleur else MaterialTheme.colorScheme.onSurfaceVariant) },
                                shape = MaterialTheme.shapes.small)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${liste.size} lieux dans un rayon de ${rayon.toInt()} km", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        if (chargement) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                    if (osm) etatOsm?.let {
                        Text(it.removePrefix("💧 ").removePrefix("⚠ "), style = MaterialTheme.typography.bodySmall,
                            color = if (it.startsWith("⚠")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickableSimple(onRafraichir))
                    }
                }
            }
            if (liste.isEmpty() && !chargement) item {
                EtatVide(R.drawable.ic_lu_search, "Rien à moins de ${rayon.toInt()} km", "Élargissez le rayon ou retirez des filtres.")
            }
            item { Spacer(Modifier.height(8.dp)) }
            items(liste, key = { it.id }) { p ->
                Surface(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
                    LignePoint(p, pos, boussole, onClick = { onFiche(p) })
                }
            }
            item {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Inclure OpenStreetMap (eau, camping, services)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(osm, onOsm)
                }
            }
        }
    }
}

@Composable
private fun Essentiel(titre: String, icone: Int, p: Point?, pos: Location, boussole: Float?, modifier: Modifier, onFiche: (Point) -> Unit) {
    Surface(
        modifier.height(178.dp).then(if (p != null) Modifier.clickableSimple { onFiche(p) } else Modifier),
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ico(icone, taille = 16.dp, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Text(titre, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.weight(1f))
            if (p == null) {
                Text("Aucun dans le rayon", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            } else {
                Text(p.nom, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.height(10.dp))
                val d = Geo.distance(pos.latitude, pos.longitude, p.lat, p.lon)
                val cap = Geo.cap(pos.latitude, pos.longitude, p.lat, p.lon)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Ico(R.drawable.ic_lu_navigation_2, Modifier.rotate((cap - (boussole ?: 0f)).toFloat()),
                            tint = MaterialTheme.colorScheme.onPrimary, taille = 18.dp, desc = "Direction")
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(Geo.formatDistance(d), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
                        Text(Geo.direction(cap), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .75f))
                    }
                }
            }
        }
    }
}
