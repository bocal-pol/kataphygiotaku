package info.rando.refuges.ui

import android.content.Intent
import android.location.Location
import android.net.Uri
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.rando.refuges.AppViewModel
import info.rando.refuges.R
import info.rando.refuges.util.Geo
import kotlin.math.roundToInt

@Composable
fun SecuriteScreen(vm: AppViewModel, onAPropos: () -> Unit = {}, onFiche: (info.rando.refuges.data.Point) -> Unit = {}) {
    val pos by vm.position.collectAsStateWithLifecycle()
    val proches by vm.proches.collectAsStateWithLifecycle()
    val boussole by vm.boussole.collectAsStateWithLifecycle()
    LaunchedEffect(pos != null) { if (pos != null && proches.isEmpty()) vm.chargerProches() }
    val dea = proches.firstOrNull { it.categorie == info.rando.refuges.data.Categorie.DEA }
    val ctx = LocalContext.current
    val batterie = remember { (ctx.getSystemService(android.content.Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }
    SecuriteContenu(pos, batterie,
        appeler = { num -> ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + num.replace(" ", "")))) },
        sms = { t -> ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", t)) },
        partager = { t -> partagerTexte(ctx, t) },
        lien = { u -> ouvrirLien(ctx, u) }, onAPropos = onAPropos, dea = dea, boussole = boussole, onDea = onFiche)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuriteContenu(pos: Location?, batterie: Int, appeler: (String) -> Unit, sms: (String) -> Unit, partager: (String) -> Unit, lien: (String) -> Unit, onAPropos: () -> Unit = {},
                    dea: info.rando.refuges.data.Point? = null, boussole: Float? = null, onDea: (info.rando.refuges.data.Point) -> Unit = {}) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LargeTopAppBar(title = { Text("Sécurité") }, actions = { IconButton(onAPropos) { Ico(R.drawable.ic_lu_info, desc = "À propos") } }, colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Appel d'urgence
            Surface(Modifier.fillMaxWidth().clickableSimple { appeler("112") }, shape = MaterialTheme.shapes.large, color = Taku.danger, contentColor = Color.White) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(alpha = .18f)), contentAlignment = Alignment.Center) {
                        Ico(R.drawable.ic_lu_phone, taille = 26.dp, tint = Color.White)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Appeler le 112", style = MaterialTheme.typography.titleLarge)
                        Text("Urgences dans toute l'Europe, même sans carte SIM", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .9f))
                    }
                }
            }
            // Défibrillateur le plus proche
            if (pos != null) Bloc {
                TitreSection("Défibrillateur le plus proche", R.drawable.ic_lu_heart_pulse)
                if (dea == null) Text("Aucun DEA référencé dans OpenStreetMap à proximité. Les secours (112) peuvent vous guider vers le plus proche.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Row(Modifier.fillMaxWidth().clickableSimple { onDea(dea) }, verticalAlignment = Alignment.CenterVertically) {
                    Pastille(dea)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(dea.nom, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                        (dea.info("emplacement")?.valeur ?: dea.info("interieur")?.valeur)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                    }
                    DistanceFleche(pos, dea.lat, dea.lon, dea.alt, boussole)
                }
            }
            // Ma position
            Bloc {
                TitreSection("Ma position", R.drawable.ic_lu_locate_fixed)
                if (pos == null) Text("En attente du GPS…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(Geo.decimal(pos.latitude, pos.longitude), style = MaterialTheme.typography.headlineSmall)
                            Text(Geo.dms(pos.latitude, pos.longitude), style = MaterialTheme.typography.bodyMedium)
                            Text("UTM " + Geo.utm(pos.latitude, pos.longitude), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (pos.hasAltitude()) Fait(R.drawable.ic_lu_mountain_snow, "≈ ${pos.altitude.roundToInt()} m")
                        Fait(R.drawable.ic_lu_locate_fixed, "± ${pos.accuracy.roundToInt()} m")
                    }
                    val texte = "Ma position : ${Geo.decimal(pos.latitude, pos.longitude)} (${Geo.dms(pos.latitude, pos.longitude)})" +
                        (if (pos.hasAltitude()) ", altitude ${pos.altitude.roundToInt()} m" else "") +
                        "\nhttps://www.openstreetmap.org/?mlat=${pos.latitude}&mlon=${pos.longitude}#map=16/${pos.latitude}/${pos.longitude}"
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ sms(texte) }, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                            Ico(R.drawable.ic_lu_message_square, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Envoyer par SMS")
                        }
                        OutlinedButton({ partager(texte) }, shape = MaterialTheme.shapes.medium) { Ico(R.drawable.ic_lu_share_2, taille = 18.dp) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val soleil = pos?.let { Geo.soleil(it.latitude, it.longitude) }
                Tuile(R.drawable.ic_lu_sunset, soleil?.second ?: "—", "Coucher du soleil", Modifier.weight(1f))
                Tuile(R.drawable.ic_lu_battery_medium, "$batterie %", "Batterie", Modifier.weight(1f))
            }
            Text("Arrivez au refuge au moins 1 h avant la nuit. Mode avion + GPS : la carte et les données téléchargées restent utilisables et la batterie dure bien plus longtemps.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Bloc(padding = 8.dp) {
                TitreSection("Numéros utiles", R.drawable.ic_lu_phone, Modifier.padding(start = 8.dp, top = 8.dp))
                listOf(
                    "112" to "Urgences (Europe)",
                    "114" to "Urgences par SMS (France, sourds et malentendants)",
                    "15" to "SAMU (France)",
                    "1414" to "Rega – secours aérien (Suisse)",
                    "+33 4 50 53 16 89" to "PGHM Chamonix",
                ).forEach { (num, nom) ->
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickableSimple { appeler(num) }.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(nom, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(num, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Bloc(padding = 8.dp) {
                TitreSection("Bulletins & conditions", R.drawable.ic_lu_mountain_snow, Modifier.padding(start = 8.dp, top = 8.dp))
                listOf(
                    "Bulletin avalanche – Météo-France" to "https://meteofrance.com/meteo-montagne",
                    "Bulletin avalanche – SLF (Suisse)" to "https://www.slf.ch/fr/bulletin-davalanches-et-situation-nivologique/",
                    "Conditions de courses – camptocamp" to "https://www.camptocamp.org/outings",
                    "Forum refuges.info" to "https://www.refuges.info/forum/",
                ).forEach { (nom, url) ->
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickableSimple { lien(url) }.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(nom, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Ico(R.drawable.ic_lu_external_link, taille = 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Bloc {
                TitreSection("Signaux de détresse", R.drawable.ic_lu_siren)
                Text("Bras levés en Y : « Oui, j'ai besoin d'aide ».", style = MaterialTheme.typography.bodyMedium)
                Text("Un bras levé, l'autre baissé : « Non, tout va bien ».", style = MaterialTheme.typography.bodyMedium)
                Text("Signal sonore ou lumineux : 6 fois par minute, puis 1 minute de pause.", style = MaterialTheme.typography.bodyMedium)
            }
            Text("Données : refuges.info (CC BY-SA), © contributeurs OpenStreetMap (ODbL), Open-Meteo, IGN, swisstopo. " +
                "Les informations sont fournies par la communauté et peuvent être inexactes : vérifiez toujours avant de partir.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Tuile(icone: Int, valeur: String, libelle: String, modifier: Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp)) {
            Ico(icone, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Text(valeur, style = MaterialTheme.typography.headlineSmall)
            Text(libelle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
