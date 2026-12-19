package info.rando.refuges.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import info.rando.refuges.BuildConfig
import info.rando.refuges.R
import info.rando.refuges.util.MiseAJour
import kotlinx.coroutines.launch

/** Une source de données ou une bibliothèque à créditer. */
data class Credit(val nom: String, val role: String, val licence: String, val url: String)

val DEPOT_URL = "https://github.com/${BuildConfig.DEPOT_GITHUB}"
val CONFIDENTIALITE_URL = "$DEPOT_URL/blob/main/CONFIDENTIALITE.md"

val creditsDonnees = listOf(
    Credit("refuges.info", "Refuges, cabanes, points d'eau, massifs, commentaires", "CC BY-SA 2.0", "https://www.refuges.info"),
    Credit("OpenStreetMap", "Points d'eau, fontaines, cimetières, abris · © les contributeurs OpenStreetMap", "ODbL 1.0", "https://www.openstreetmap.org/copyright"),
    Credit("Open-Meteo", "Prévisions météo", "CC BY 4.0", "https://open-meteo.com"),
    Credit("IGN Géoplateforme", "Cartes IGN, photos aériennes, pentes", "Licence Ouverte Etalab 2.0", "https://geoservices.ign.fr"),
    Credit("swisstopo", "Carte nationale suisse", "Conditions swisstopo (usage libre avec mention)", "https://www.swisstopo.admin.ch"),
    Credit("OpenTopoMap", "Carte topographique mondiale", "CC BY-SA 3.0", "https://opentopomap.org"),
    Credit("Nominatim", "Recherche de lieux · données OpenStreetMap", "ODbL 1.0", "https://nominatim.org"),
)

val creditsLogiciels = listOf(
    Credit("osmdroid", "Affichage des cartes", "Apache 2.0", "https://github.com/osmdroid/osmdroid"),
    Credit("OkHttp", "Réseau", "Apache 2.0", "https://square.github.io/okhttp/"),
    Credit("Coil", "Images", "Apache 2.0", "https://coil-kt.github.io/coil/"),
    Credit("Jetpack Compose", "Interface", "Apache 2.0", "https://developer.android.com/jetpack/compose"),
    Credit("Lucide", "Icônes", "ISC", "https://lucide.dev"),
    Credit("Inter", "Police de caractères", "SIL OFL 1.1", "https://rsms.me/inter/"),
)

@Composable
fun AProposScreen(retour: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var etat by remember { mutableStateOf<String?>(null) }
    var nouvelle by remember { mutableStateOf<MiseAJour.Version?>(null) }
    AProposContenu(
        retour = retour, lien = { ouvrirLien(ctx, it) }, etatMaj = etat, nouvelle = nouvelle,
        verifier = {
            etat = "Recherche…"
            scope.launch {
                val v = MiseAJour.verifier(ctx, forcer = true)
                nouvelle = v
                etat = if (v == null) "Vous avez la dernière version." else null
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AProposContenu(retour: () -> Unit, lien: (String) -> Unit, etatMaj: String?, nouvelle: MiseAJour.Version?, verifier: () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text("À propos") },
            navigationIcon = { IconButton(retour) { Ico(R.drawable.ic_lu_arrow_left, desc = "Retour") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // En-tête
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(84.dp).clip(RoundedCornerShape(22.dp))
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(0xFF4A6818), androidx.compose.ui.graphics.Color(0xFF2B3D0C))))) {
                    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(12.dp))
                Text("Kataphygiotaku", style = MaterialTheme.typography.headlineSmall)
                Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Refuges, cabanes et points d'eau autour de vous", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (BuildConfig.MAJ_GITHUB) Bloc {
                TitreSection("Mises à jour", R.drawable.ic_lu_download)
                if (nouvelle != null) {
                    Text("Version ${nouvelle.nom} disponible", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Button({ lien(nouvelle.apk) }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) { Text("Télécharger") }
                } else {
                    etatMaj?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    OutlinedButton(verifier, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) { Text("Rechercher une mise à jour") }
                }
            }
            Bloc {
                TitreSection("Vie privée", R.drawable.ic_lu_shield)
                Text("Aucun compte, aucune publicité, aucun traceur. Votre position reste sur votre téléphone : " +
                    "seule la zone affichée est envoyée aux services de cartes et de données pour obtenir les points autour de vous.",
                    style = MaterialTheme.typography.bodyMedium)
                TextButton({ lien(CONFIDENTIALITE_URL) }, contentPadding = PaddingValues(0.dp)) { Text("Politique de confidentialité") }
            }
            Bloc {
                TitreSection("Données", R.drawable.ic_lu_map)
                creditsDonnees.forEach { LigneCredit(it, lien) }
                Text("Les informations proviennent de bénévoles et peuvent être inexactes ou périmées. " +
                    "Vérifiez toujours sur place : un refuge peut être fermé, une source tarie.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Bloc {
                TitreSection("Logiciels libres", R.drawable.ic_lu_code)
                creditsLogiciels.forEach { LigneCredit(it, lien) }
            }
            OutlinedButton({ lien(DEPOT_URL) }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                Ico(R.drawable.ic_lu_external_link, taille = 16.dp); Spacer(Modifier.width(8.dp)); Text("Code source et versions")
            }
        }
    }
}

@Composable
private fun LigneCredit(c: Credit, lien: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickableSimple { lien(c.url) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(c.nom, style = MaterialTheme.typography.titleSmall)
            Text(c.role, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Text(c.licence, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.widthIn(max = 120.dp))
    }
}
