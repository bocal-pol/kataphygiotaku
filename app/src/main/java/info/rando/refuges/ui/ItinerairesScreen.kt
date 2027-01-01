package info.rando.refuges.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.rando.refuges.AppViewModel
import info.rando.refuges.R
import info.rando.refuges.data.Itineraire
import kotlin.math.roundToInt

/** Couleur conventionnelle par niveau de réseau (proche des cartes de balisage). */
@Composable
internal fun couleurReseau(reseau: String?): Color = when (reseau) {
    "iwn" -> Color(0xFFB71C1C)
    "nwn" -> Color(0xFFD32F2F)
    "rwn" -> Color(0xFFEF6C00)
    "lwn" -> Color(0xFF6A1B9A)
    else -> MaterialTheme.colorScheme.primary
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItinerairesScreen(vm: AppViewModel, retour: () -> Unit, onCreer: () -> Unit) {
    val pos by vm.position.collectAsStateWithLifecycle()
    val resultats by vm.itinResultats.collectAsStateWithLifecycle()
    val chargement by vm.itinChargement.collectAsStateWithLifecycle()
    val erreur by vm.itinErreur.collectAsStateWithLifecycle()
    val titre by vm.itinTitre.collectAsStateWithLifecycle()
    val travail by vm.travail.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    var aImporter by remember { mutableStateOf<Itineraire?>(null) }
    val focus = LocalFocusManager.current
    BackHandler { retour() }
    fun chercher(t: String) { focus.clearFocus(); vm.chercherItineraires(t) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Sentiers balisés") },
                navigationIcon = { IconButton(retour) { Ico(R.drawable.ic_lu_arrow_left, desc = "Retour") } },
                actions = { TextButton(onCreer) { Ico(R.drawable.ic_lu_pencil_line, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Créer") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                OutlinedTextField(
                    q, { q = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text("GR 5, Via Mosana, Compostelle, E3…") },
                    leadingIcon = { Ico(R.drawable.ic_lu_search) },
                    trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }) { Ico(R.drawable.ic_lu_x, desc = "Effacer") } },
                    singleLine = true, shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { chercher(q) }),
                )
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip({ focus.clearFocus(); vm.itinerairesAutourDeMoi() }, { Text("Autour de moi") },
                        leadingIcon = { Ico(R.drawable.ic_lu_locate_fixed, taille = 16.dp) })
                    AssistChip({ q = "Compostelle"; chercher(q) }, { Text("Chemins de Compostelle") },
                        leadingIcon = { Text("🐚") })
                    listOf("GR 5", "GR 10", "GR 20", "GR 34").forEach { g -> AssistChip({ q = g; chercher(g) }, { Text(g) }) }
                }
            }
            travail?.let { t ->
                item {
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(t, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
            val r = resultats
            when {
                chargement -> item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(titre, style = MaterialTheme.typography.titleMedium); LinearProgressIndicator(Modifier.fillMaxWidth()) } }
                erreur != null -> item { Text(erreur!!, color = MaterialTheme.colorScheme.error) }
                r == null -> item { IntroItineraires() }
                r.isEmpty() -> item {
                    EtatVide(R.drawable.ic_lu_signpost, "Aucun itinéraire trouvé",
                        "Essayez le numéro (« GR 654 »), une partie du nom (« Mosana »), ou « Autour de moi ». " +
                            "Vous pouvez aussi créer votre propre parcours.")
                }
                else -> {
                    item {
                        TitreSection("$titre · ${r.size} itinéraire${if (r.size > 1) "s" else ""}", R.drawable.ic_lu_signpost, Modifier.padding(top = 6.dp))
                    }
                    if (titre.contains("Compostelle")) item { ConseilCompostelle() }
                    items(r, key = { it.id }) { it ->
                        val d = pos?.let { p -> it.lat?.let { la -> info.rando.refuges.util.Geo.distance(p.latitude, p.longitude, la, it.lon!!) } }
                        LigneItineraire(it, enCours = travail != null, distanceM = d) { aImporter = it }
                    }
                    item {
                        Text("Données © contributeurs OpenStreetMap. Un même chemin peut être découpé en plusieurs tronçons ou étapes.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    aImporter?.let { it ->
        AlertDialog(
            onDismissRequest = { aImporter = null },
            icon = { Ico(R.drawable.ic_lu_signpost) },
            title = { Text(it.titre) },
            text = {
                Text("Le tracé balisé et ses altitudes vont être téléchargés et ajoutés à vos traces" +
                    (if (it.superroute) ", avec toutes ses étapes" else "") + ". " +
                    "Pour un très long itinéraire, comptez jusqu'à une minute. Ensuite : étapes, kilomètre-effort, préparation hors ligne… comme pour un GPX.")
            },
            confirmButton = { TextButton({ vm.importerItineraire(it); aImporter = null }) { Text("Importer") } },
            dismissButton = { TextButton({ aImporter = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun IntroItineraires() {
    Bloc {
        TitreSection("Tous les sentiers balisés d'Europe", R.drawable.ic_lu_signpost)
        Text("Cherchez un GR, un chemin de Compostelle, une promenade locale… ou les sentiers qui passent près de vous. " +
            "L'itinéraire choisi devient une trace : étapes, dénivelé, kilomètre-effort, points d'eau et refuges le long du parcours, préparation hors ligne.",
            style = MaterialTheme.typography.bodyMedium)
        Text("Astuce : sur la carte, activez la couche « Sentiers balisés » pour voir tous les balisages, et faites un appui long sur un chemin pour savoir lesquels y passent.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ConseilCompostelle() {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Text("🐚 Pour partir de chez vous, importez les chemins bout à bout. Depuis la région liégeoise par exemple : " +
            "Via Mosana (Aix-la-Chapelle → Liège → Namur), puis GR 654 « Voie de Vézelay » (Namur → Vézelay → Gascogne), " +
            "Saint-Jean-Pied-de-Port et le Camino Francés jusqu'à Santiago. Chaque tronçon se découpe ensuite en étapes.",
            Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun LigneItineraire(it: Itineraire, enCours: Boolean, distanceM: Double? = null, onImporter: () -> Unit) {
    val c = couleurReseau(it.reseau)
    Surface(Modifier.fillMaxWidth().clickableSimple(onImporter), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(MaterialTheme.shapes.medium).background(c.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                if (it.ref != null && it.ref.length <= 7) Text(it.ref, style = if (it.ref.length <= 4) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelSmall,
                    color = c, maxLines = 1, softWrap = false)
                else Ico(R.drawable.ic_lu_signpost, tint = c)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(it.titre, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                val infos = listOfNotNull(
                    it.niveau,
                    if (it.superroute) "itinéraire complet" else null,
                    it.distanceKm?.let { d -> "${d.roundToInt()} km" },
                ).joinToString(" · ")
                distanceM?.let { d -> Text("Centre à ${info.rando.refuges.util.Geo.formatDistance(d)} d'ici", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (infos.isNotEmpty()) Text(infos, style = MaterialTheme.typography.bodySmall, color = c)
                if (it.de != null || it.vers != null) Text(listOfNotNull(it.de, it.vers).joinToString(" → "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(onImporter, enabled = !enCours) { Ico(R.drawable.ic_lu_download, desc = "Importer", taille = 18.dp) }
        }
    }
}
